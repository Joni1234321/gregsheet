package com.gtceu.calcboard.core
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.block
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
/** Parts list (bill of materials) for the multiblocks on a board. Each mod adapter says which parts its machines need. */
object CoreCatalogParts {
    val EMPTY = Summary(listOf(), listOf(), 0, 0)
    const val MAX_MODULE_DEPTH = 16

    @JvmStatic fun calculateBOM(graph: CoreModelGraph, dualLowerTierEnergyHatches: Toggle?, hatchTierMode: HatchTierMode?): Summary {
        val nodes = ArrayList<CoreModelNode>()
        flatten(graph.nodes, 1.0, "", nodes, 0, Collections.newSetFromMap(IdentityHashMap<CoreModelGraph, Boolean>()))
        if (nodes.isEmpty()) return EMPTY
        // Recipes sharing a machine count it once: the first carries the total, the rest are skipped.
        val sharedMasterCounts = HashMap<String, Int>()
        val sharedSkipped = HashSet<String>()
        for (group in CoreModelGraph.sharedGroups(nodes).values) {
            var totalDuty = 0.0
            for (n in group) { if (n.role.isOperational(null)) totalDuty += n.machineCount }
            sharedMasterCounts[group[0].id] = CoreModelGraph.machinesToBuild(totalDuty)
            for (i in 1 until group.size) sharedSkipped.add(group[i].id)
        }
        val itemMap = LinkedHashMap<ResourceLocation, ItemTotal>()
        val machineContributions = ArrayList<Summary.MachineBOMContribution>()
        var totalMultiblocks = 0
        for (node in nodes) {
            if (sharedSkipped.contains(node.id) || isCoveredByCompoundMaster(node, nodes)) continue
            val adapter = CoreMods.getAdapterForNode(node)
            val resolvedParts = adapter.resolveStructureParts(node, dualLowerTierEnergyHatches, hatchTierMode)
            if (resolvedParts.isEmpty()) continue
            val machineCount = sharedMasterCounts[node.id] ?: Math.max(1, Math.ceil(node.machineCount).toInt())
            totalMultiblocks += adapter.getMultiblockCount(node, machineCount)
            val machineId = firstMachineId(node)
            val machineName = node.name?.takeIf { !it.isBlank() } ?: if (machineId != null) Names.resolve(machineId, "") else "Machine"
            machineContributions.add(Summary.MachineBOMContribution(node, machineName, machineCount, resolvedParts))
            val machineUsage = fmt("%s (x%d)", machineName, machineCount)
            for (part in resolvedParts) {
                if (part.itemId == null || part.itemId.path == "air") continue
                itemMap.computeIfAbsent(part.itemId) { ItemTotal(part.itemId, part.displayName, part.category) }.add(part.amount * machineCount, listOf(machineUsage))
            }
        }
        // Controllers, casings, coils, hatches, other; then most needed first.
        val aggregatedItems = itemMap.values.map { it.toEntry() }.sortedWith(compareBy<Summary.BOMItemEntry> { it.category.ordinal }.thenByDescending { it.totalAmount })
        return Summary(aggregatedItems, machineContributions, totalMultiblocks, aggregatedItems.size)
    }

    fun firstMachineId(node: CoreModelNode) = node.machineIcon ?: node.availableWorkstations.firstOrNull()

    /** Machines inside modules count times the module's machine count; each module keeps its shared machines to itself. */
    fun flatten(sourceNodes: List<CoreModelNode>, multiplier: Double, scope: String, flatNodes: MutableList<CoreModelNode>, depth: Int, visitedGraphs: MutableSet<CoreModelGraph>) {
        if (depth > MAX_MODULE_DEPTH) return
        for (node in sourceNodes) {
            if (node.isJunction) continue
            if (node.isModule) {
                val subGraph = node.subGraph
                if (subGraph != null && visitedGraphs.add(subGraph)) { flatten(subGraph.nodes, multiplier * Math.max(1.0, node.machineCount), scope + node.id + "/", flatNodes, depth + 1, visitedGraphs) }
                continue
            }
            val shared = node.properties.get(CoreModelProps.SHARED_GROUP)
            val renameShared = !scope.isEmpty() && !shared.isEmpty()
            if (Math.abs(multiplier - 1.0) > EPS || renameShared) {
                val scaled = node.copy()
                scaled.machineCount = node.machineCount * multiplier
                if (renameShared) scaled.properties.set(CoreModelProps.SHARED_GROUP, scope + shared)
                flatNodes.add(scaled)
            }
            else { flatNodes.add(node) }
        }
    }

    /** A compound layer that is not the master is built by the master when it is a multiblock or the same machine. */
    fun isCoveredByCompoundMaster(node: CoreModelNode, nodes: Collection<CoreModelNode>): Boolean {
        if (!node.isCompoundNode || node.isCompoundMaster) return false
        if (node.isMultiblock || CoreCatalogMultiblocks.isMultiblock(node.machineIcon) || CoreCatalogMultiblocks.isMultiblock(node.multiblockWorkstation)) { return true }
        val groupId = node.compoundGroupId
        for (other in nodes) {
            if (groupId == other.compoundGroupId && other.isCompoundMaster) { return node.machineIcon == other.machineIcon }
        }
        return false
    }

    /** Running total for one item across machines or pages. */
    class ItemTotal(val itemId: ResourceLocation, val displayName: String?, val category: Category) {
        var totalAmount = 0
        val usedByMachines = ArrayList<String>()

        fun add(amount: Int, machines: List<String>): ItemTotal {
            totalAmount += amount
            for (m in machines) { if (!usedByMachines.contains(m)) usedByMachines.add(m) }
            return this
        }

        fun toEntry() = Summary.BOMItemEntry(itemId, displayName, totalAmount, totalAmount / 64, totalAmount % 64, category, Collections.unmodifiableList(usedByMachines))
    }

    /** Display names and item stacks for parts. */
    object Names {
        @JvmStatic fun resolveItemStack(itemId: ResourceLocation?): ItemStack {
            if (itemId == null) return ItemStack.EMPTY
            val item = item(itemId)
            return if (item != null) ItemStack(item) else ItemStack.EMPTY
        }

        /** Item name, block name, block or item lang key, the fallback, then the id path in title case. */
        @JvmStatic fun resolve(itemId: ResourceLocation?, fallbackName: String?): String {
            val stack = resolveItemStack(itemId)
            if (!stack.isEmpty) {
                val hoverName = stack.hoverName.string
                if (isValidDisplayName(hoverName)) return hoverName
            }
            if (itemId != null) {
                val blk = block(itemId)
                if (blk != null && blk !== Blocks.AIR) {
                    val bName = blk.name.string
                    if (isValidDisplayName(bName)) return bName
                }
                val blockTrans = Component.translatable(itemId.toLanguageKey("block")).string
                if (isValidDisplayName(blockTrans)) return blockTrans
                val itemTrans = Component.translatable(itemId.toLanguageKey("item")).string
                if (isValidDisplayName(itemTrans)) return itemTrans
            }
            fallbackName?.let { if (isValidDisplayName(it)) return it }
            return if (itemId != null) Structures.formatMachineName(itemId.path) else "Unknown"
        }

        /** False for blank names and untranslated lang keys. */
        @JvmStatic fun isValidDisplayName(name: String?): Boolean {
            if (name == null || name.isBlank()) return false
            return !name.startsWith("block.") && !name.startsWith("item.") && !name.startsWith("tagprefix.") && !name.startsWith("gtceu.") && !name.contains(".gtceu.")
        }
    }

    /** Which tier of input/output buses and hatches the parts list uses. */
    enum class HatchTierMode {
        /** The machine's own tier (default). */
        MATCH_MACHINE,
        /** The lowest tier that has enough slots for the recipe. */
        AUTO_MINIMUM, FORCE_LV, FORCE_MV, FORCE_HV;

        fun next() = entries[(ordinal + 1) % entries.size]
        fun previous() = entries[(ordinal - 1 + entries.size) % entries.size]
    }

    @JvmRecord data class Summary(val aggregatedItems: List<BOMItemEntry>, val machineContributions: List<MachineBOMContribution>, val totalMultiblockCount: Int, val totalUniqueItemTypes: Int) {
        /** The same list without the items marked as prepared. */
        fun filterPrepared(preparedIds: Set<ResourceLocation>): Summary {
            if (preparedIds.isEmpty()) return this
            val remaining = aggregatedItems.filter { !preparedIds.contains(it.itemId) }
            return Summary(remaining, machineContributions, totalMultiblockCount, remaining.size)
        }

        fun getPreparedItems(preparedIds: Set<ResourceLocation>) = aggregatedItems.filter { preparedIds.contains(it.itemId) }

        /** displayName() gives the resolved name; rawDisplayName is the one it was made with. */
        @JvmRecord data class BOMItemEntry(val itemId: ResourceLocation, val rawDisplayName: String?, val totalAmount: Int, val stackCount: Int, val remainder: Int, val category: Category, val usedByMachines: List<String>) {
            @get:JvmName("displayName") val displayName: String get() = Names.resolve(itemId, rawDisplayName)

            fun formatStackCount(): String {
                if (totalAmount <= 0) return "0"
                if (stackCount > 0 && remainder > 0) return fmt("%d stacks + %d (%d)", stackCount, remainder, totalAmount)
                if (stackCount > 0) return fmt("%d stacks (%d)", stackCount, totalAmount)
                return fmt("%d items", totalAmount)
            }

            fun resolveItemStack() = Names.resolveItemStack(itemId)
        }

        @JvmRecord data class MachineBOMContribution(val node: CoreModelNode, val machineName: String, val physicalMachineCount: Int, val requiredParts: List<StructurePart>)

        companion object {
            /** Adds up several pages' lists. */
            @JvmStatic fun merge(summaries: Collection<Summary>): Summary {
                if (summaries.isEmpty()) return EMPTY
                if (summaries.size == 1) return summaries.iterator().next()
                val itemMap = LinkedHashMap<ResourceLocation, ItemTotal>()
                val contributions = ArrayList<MachineBOMContribution>()
                var totalMultiblocks = 0
                for (s in summaries) {
                    totalMultiblocks += s.totalMultiblockCount
                    contributions.addAll(s.machineContributions)
                    for (item in s.aggregatedItems) { itemMap.computeIfAbsent(item.itemId) { ItemTotal(item.itemId, item.displayName, item.category) }.add(item.totalAmount, item.usedByMachines) }
                }
                val aggregated = itemMap.values.map { it.toEntry() }
                return Summary(aggregated, Collections.unmodifiableList(contributions), totalMultiblocks, aggregated.size)
            }
        }
    }

    /** Multiblock shapes by controller id, from the mod adapters and recipe viewers. */
    object Structures {
        val STRUCTURES: MutableMap<ResourceLocation, StructureDef> = ConcurrentHashMap()
        val STRUCTURE_VARIANTS: MutableMap<ResourceLocation, List<StructureDef>> = ConcurrentHashMap()
        val NEGATIVE_CACHE: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
        @Volatile @JvmField var initialized = Toggle.OFF
        @Volatile var initializing = Toggle.OFF

        @JvmStatic fun clear() {
            STRUCTURES.clear()
            STRUCTURE_VARIANTS.clear()
            NEGATIVE_CACHE.clear()
            initialized = Toggle.OFF
            initializing = Toggle.OFF
        }

        @JvmStatic fun invalidateTextCaches() {
            clear()
            for (adapter in CoreMods.getAllLoadedAdapters()) adapter.invalidateTextCaches()
        }

        @JvmStatic fun initialize() {
            if (initialized == Toggle.ON) return
            synchronized(this) {
                if (initialized == Toggle.ON || initializing == Toggle.ON) return
                initializing = Toggle.ON
                try {
                    for (adapter in CoreMods.getAllLoadedAdapters()) {
                        try { adapter.scanMultiblockStructures() } catch (t: Throwable) {
                            CalcBoardMod.LOGGER.warn("[GTCalcBoard] [Structures] Adapter '{}' scanMultiblockStructures failed: {}", adapter.modId, t.message)
                        }
                    }
                    CoreMods.ViewerBridges.getActiveBridges().forEach { b -> b.discoverMultiblockStructures { def -> STRUCTURES[def.controllerId] = mergeStructureDefs(STRUCTURES[def.controllerId], def) } }
                } catch (ignored: Throwable) {
                } finally {
                    initialized = Toggle.ON
                    initializing = Toggle.OFF
                    try { net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(CoreModelTypes.Events.CatalogLifecycle.MultiblocksReady(STRUCTURES.size)) } catch (ignored: Throwable) {}
                }
            }
        }

        @JvmStatic fun initializeAsync(): CompletableFuture<Void> {
            if (initialized == Toggle.ON || initializing == Toggle.ON) return CompletableFuture.completedFuture(null)
            return CompletableFuture.runAsync({ initialize() }, net.minecraft.Util.backgroundExecutor())
        }

        /** Registers under the controller id and under its "multiblock_info/" alias. */
        @JvmStatic fun registerStructure(canonicalDef: StructureDef, variants: List<StructureDef>) {
            val controllerId = canonicalDef.controllerId
            for (rl in arrayOf(controllerId, id(controllerId.namespace + ":multiblock_info/" + controllerId.path)!!)) {
                NEGATIVE_CACHE.remove(rl)
                STRUCTURES[rl] = canonicalDef
                STRUCTURE_VARIANTS[rl] = variants
            }
        }

        /** "ns:a/b/name" becomes "ns:name"; null if there is no slash. */
        fun withoutFolder(rl: ResourceLocation): ResourceLocation? {
            val path = rl.path
            return if (path.contains("/")) id(rl.namespace + ":" + path.substring(path.lastIndexOf('/') + 1)) else null
        }

        @JvmStatic fun getStructureCached(machineId: ResourceLocation): StructureDef? = STRUCTURES[machineId] ?: withoutFolder(machineId)?.let { STRUCTURES[it] }

        /** Asks the adapters for shapes not seen yet, and remembers misses. */
        @JvmStatic fun getStructure(machineId: ResourceLocation?): StructureDef? {
            if (initialized == Toggle.OFF && initializing == Toggle.OFF) initializeAsync()
            if (machineId == null) return null
            getStructureCached(machineId)?.let { return it }
            if (NEGATIVE_CACHE.contains(machineId)) return null
            for (adapter in CoreMods.getAllLoadedAdapters()) {
                try {
                    val scanned = adapter.scanMultiblockStructure(machineId)
                    if (scanned != null) {
                        STRUCTURES[machineId] = scanned
                        return scanned
                    }
                } catch (ignored: Throwable) {}
            }
            NEGATIVE_CACHE.add(machineId)
            return null
        }

        /** The first shape variant with enough hatch and bus slots, else the last (largest) one. */
        @JvmStatic fun getMatchingStructure(machineId: ResourceLocation, requiredFluidOut: Int, requiredItemOut: Int, requiredFluidIn: Int, requiredItemIn: Int): StructureDef? {
            if (initialized == Toggle.OFF && initializing == Toggle.OFF) initializeAsync()
            val variants = STRUCTURE_VARIANTS[machineId] ?: withoutFolder(machineId)?.let { STRUCTURE_VARIANTS[it] } ?: return getStructure(machineId)
            for (def in variants) {
                if (def.outputHatchSlotCount >= requiredFluidOut && def.outputBusSlotCount >= requiredItemOut && def.inputHatchSlotCount >= requiredFluidIn && def.inputBusSlotCount >= requiredItemIn) { return def }
            }
            return variants[variants.size - 1]
        }

        fun mergeStructureDefs(existing: StructureDef?, emiDef: StructureDef): StructureDef {
            if (existing == null) return emiDef
            val mergedAbilities = HashSet(existing.allowedAbilities)
            mergedAbilities.addAll(emiDef.allowedAbilities)
            val mergedCandidates = HashSet(existing.candidateBlocks)
            mergedCandidates.addAll(emiDef.candidateBlocks)
            return StructureDef(existing.controllerId, existing.controllerName, if (existing.parts.size >= emiDef.parts.size) existing.parts else emiDef.parts, Math.max(existing.coilSlotCount, emiDef.coilSlotCount), Math.max(existing.energyHatchSlotCount, emiDef.energyHatchSlotCount), Math.max(existing.inputBusSlotCount, emiDef.inputBusSlotCount), Math.max(existing.outputBusSlotCount, emiDef.outputBusSlotCount), Math.max(existing.inputHatchSlotCount, emiDef.inputHatchSlotCount), Math.max(existing.outputHatchSlotCount, emiDef.outputHatchSlotCount), Math.max(existing.maintenanceSlotCount, emiDef.maintenanceSlotCount), Collections.unmodifiableSet(mergedAbilities), Collections.unmodifiableSet(mergedCandidates))
        }

        class StructureSlotCounts {
            @JvmField var coilSlots = 0
            @JvmField var energyHatchSlots = 0
            @JvmField var inputBusSlots = 0
            @JvmField var outputBusSlots = 0
            @JvmField var inputHatchSlots = 0
            @JvmField var outputHatchSlots = 0
            @JvmField var maintenanceSlots = 0
        }

        /** "large_chemical_reactor" becomes "Large Chemical Reactor". */
        @JvmStatic fun formatMachineName(raw: String) = raw.split("_").filter { !it.isEmpty() }.joinToString(" ") { it.replaceFirstChar { c -> c.uppercaseChar() } }
    }

    /** A multiblock's parts and how many hatch/bus/coil slots it has. */
    @JvmRecord data class StructureDef @JvmOverloads constructor(val controllerId: ResourceLocation, val controllerName: String?, val parts: List<StructurePart>, val coilSlotCount: Int, val energyHatchSlotCount: Int, val inputBusSlotCount: Int, val outputBusSlotCount: Int, val inputHatchSlotCount: Int, val outputHatchSlotCount: Int, val maintenanceSlotCount: Int, val allowedAbilities: Set<String> = emptySet(), val candidateBlocks: Set<ResourceLocation> = emptySet()) {
        /** STEAM and STEAM_IMPORT_FLUIDS count as the same ability. */
        fun supportsAbility(abilityName: String): Boolean {
            val upper = abilityName.uppercase()
            return allowedAbilities.contains(upper) || ("STEAM_IMPORT_FLUIDS" == upper && allowedAbilities.contains("STEAM")) || ("STEAM" == upper && allowedAbilities.contains("STEAM_IMPORT_FLUIDS"))
        }

        fun isCandidateBlock(blockId: ResourceLocation?) = blockId != null && candidateBlocks.contains(blockId)
    }

    /** One part of a multiblock and how many are needed. displayName() gives the resolved name; rawDisplayName is the one it was made with. */
    @JvmRecord data class StructurePart(val itemId: ResourceLocation?, val rawDisplayName: String?, val amount: Int, val category: Category) {
        fun resolveItemStack() = Names.resolveItemStack(itemId)
        @get:JvmName("displayName") val displayName: String get() = Names.resolve(itemId, rawDisplayName)
    }

    enum class Category {
        CASING,
        COIL,
        HATCH_BUS,
        CONTROLLER,
        OTHER
    }
}
