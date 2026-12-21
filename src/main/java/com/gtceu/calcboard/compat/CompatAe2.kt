package com.gtceu.calcboard.compat
import appeng.api.crafting.*
import appeng.api.stacks.*
import appeng.integration.modules.jeirei.EncodingHelper
import appeng.menu.me.items.PatternEncodingTermMenu
import com.gtceu.calcboard.client.*
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import java.util.Objects
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.nbt.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.inventory.*
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraftforge.client.event.ScreenEvent
import net.minecraftforge.event.entity.player.ItemTooltipEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
/** Applied Energistics 2: pattern pages, pattern-to-page links, and the crafting time estimate. */
object CompatAe2 {
    /** Estimates how long an AE2 crafting plan takes, using the board pages linked to its patterns. */
    object PlanEvaluator {
        /** Crafts needed of one page (or of one unlinked pattern), summed over the plan. */
        class PagePlanDemand(val page: CoreStoragePages.Page?, val patternId: PatternId) {
            var maxBatches = 0L
            var totalCount = 0L
        }

        fun evaluatePatternCounts(patternCounts: Map<PatternId, Long>, coProcessors: Int): PlanResult {
            if (patternCounts.isEmpty()) return PlanResult.EMPTY
            val demandMap = LinkedHashMap<String, PagePlanDemand>()
            // Outputs that a directly linked page makes besides its main one; those patterns are planned last.
            val secondaryByproducts = HashSet<ResourceLocation>()
            for (pid in patternCounts.keys) {
                Patterns.getDirectBoundPage(pid)?.let { page ->
                    for (outId in Patterns.extractAllPageOutputs(page).keys) { if (outId != pid.primaryOutputId) secondaryByproducts.add(outId) }
                }
            }
            val sortedEntries = patternCounts.entries.filter { it.value > 0 }.sortedBy { secondaryByproducts.contains(it.key.primaryOutputId) }
            // Directly linked pages first: their byproducts pay for the rest.
            val byproductPool = HashMap<ResourceLocation, Double>()
            for ((pid, count) in sortedEntries) {
                val direct = Patterns.getDirectBoundPage(pid) ?: continue
                val outId = pid.primaryOutputId
                val netNeeded = netNeeded(count, outId, byproductPool)
                if (netNeeded > 0.0) {
                    val batches = addDemand(demandMap, direct.id, direct, pid, netNeeded, Patterns.findPageBatchOutputAmount(direct, outId))
                    for ((id, amount) in Patterns.extractPageOutputsForPrimary(direct, outId)) {
                        if (id != outId) byproductPool.merge(id, batches * amount) { a, b -> a + b }
                    }
                }
            }
            for ((pid, count) in sortedEntries) {
                if (Patterns.getDirectBoundPage(pid) != null) continue
                val outId = pid.primaryOutputId
                val netNeeded = netNeeded(count, outId, byproductPool)
                if (netNeeded <= 0.0) continue
                val secondary = Patterns.getBoundPage(pid)
                if (secondary != null) { addDemand(demandMap, secondary.id, secondary, pid, netNeeded, Patterns.findPageBatchOutputAmount(secondary, outId)) }
                else {
                    // An unlinked pattern: big counts are assumed to run in batches of 1000.
                    val unlinked = Math.ceil(netNeeded).toLong()
                    val demand = demandMap.computeIfAbsent("fallback:" + pid.key) { PagePlanDemand(null, pid) }
                    demand.maxBatches += if (unlinked >= 100) Math.ceil(unlinked / 1000.0).toLong() else unlinked
                    demand.totalCount += unlinked
                }
            }
            val demands = ArrayList<PagePlanDemand>()
            val steps = ArrayList<PlanStep>()
            for (demand in demandMap.values) {
                if (demand.maxBatches <= 0) continue
                val spec =
                    if (demand.page != null) PageDuration.evaluate(demand.page)
                    else ProcessingSpec(20.0, 1, "", "Standard Crafting", demand.patternId.displayName)
                val batches = Math.ceil(demand.maxBatches.toDouble() / spec.effectiveParallel).toInt()
                demands.add(demand)
                steps.add(PlanStep(spec.primaryOutputName, demand.totalCount, spec.unitDurationTicks, batches * spec.unitDurationTicks, spec.pageId,
                    spec.pageName))
            }
            if (steps.isEmpty()) return PlanResult.EMPTY
            return buildPipelinedResult(demands, steps, coProcessors)
        }

        fun netNeeded(count: Long, outId: ResourceLocation?, byproductPool: Map<ResourceLocation, Double>) =
            Math.max(0.0, count - (if (outId != null) byproductPool.getOrDefault(outId, 0.0) else 0.0))

        fun addDemand(demandMap: MutableMap<String, PagePlanDemand>, key: String, page: CoreStoragePages.Page, pid: PatternId, netNeeded: Double,
            batchAmount: Double): Long {
            val batches = Math.ceil(netNeeded / Math.max(1.0, batchAmount)).toLong()
            val demand = demandMap.computeIfAbsent(key) { PagePlanDemand(page, pid) }
            demand.maxBatches += batches
            demand.totalCount += Math.ceil(netNeeded).toLong()
            return batches
        }

        /** Steps overlap: each starts once its feeders made one unit. The bottleneck is the longest step. */
        fun buildPipelinedResult(demands: List<PagePlanDemand>, steps: List<PlanStep>, coProcessors: Int): PlanResult {
            val n = steps.size
            val predecessors = (0 until n).map { i ->
                demands[i].page?.let { page -> Patterns.extractAllPageInputs(page).flatMap { reqIn -> (0 until n).filter { j -> i != j && demandProducesInput(demands[j],
                    reqIn) } } } ?: listOf()
            }
            val tStart = DoubleArray(n)
            val tFinish = DoubleArray(n)
            val done = BooleanArray(n)
            val inStack = BooleanArray(n)
            fun timing(i: Int) {
                if (done[i] || inStack[i]) return
                inStack[i] = true
                var maxPredStartPlusUnit = 0.0
                var maxPredFinish = 0.0
                for (p in predecessors[i]) {
                    timing(p)
                    maxPredStartPlusUnit = Math.max(maxPredStartPlusUnit, tStart[p] + steps[p].unitDurationTicks)
                    maxPredFinish = Math.max(maxPredFinish, tFinish[p])
                }
                tStart[i] = maxPredStartPlusUnit
                val selfFinish = tStart[i] + steps[i].totalDurationTicks
                tFinish[i] = if (predecessors[i].isEmpty()) selfFinish else Math.max(selfFinish, maxPredFinish + steps[i].unitDurationTicks)
                inStack[i] = false
                done[i] = true
            }
            for (i in 0 until n) timing(i)
            val finalEtaTicks = Math.ceil(tFinish.fold(0.0) { a, b -> Math.max(a, b) }).toLong()
            val bottleneck = steps.maxByOrNull { it.totalDurationTicks }?.takeIf { it.totalDurationTicks > 0.0 }
            return PlanResult(finalEtaTicks, formatEtaDuration(finalEtaTicks / TICKS_PER_SECOND), bottleneck?.stepName ?: "", bottleneck?.boundPageId ?: "",
                steps, coProcessors)
        }

        fun formatEtaDuration(seconds: Double): String {
            if (seconds <= 0.05) return "< 1s"
            if (seconds < 60.0) return fmt("~%.1fs", seconds)
            val totalSec = Math.round(seconds)
            val hours = totalSec / 3600
            val mins = totalSec % 3600 / 60
            val secs = totalSec % 60
            return if (hours > 0) fmt("~%dh %dm %ds", hours, mins, secs) else fmt("~%dm %ds", mins, secs)
        }

        fun demandProducesInput(demand: PagePlanDemand, reqIn: ResourceLocation) =
            if (demand.page != null) Patterns.pageProducesOutput(demand.page, reqIn)
            else demand.patternId.primaryOutputId == reqIn
    }

    /** How long one run of a page takes and how many run at once: its slowest machine decides. */
    object PageDuration {
        fun evaluate(page: CoreStoragePages.Page): ProcessingSpec {
            if (page.graph.nodes.isEmpty()) return ProcessingSpec(20.0, 1, "", "Standard Crafting", "Item")
            val criticalNode = page.graph.nodes.filter { !it.isJunction }.maxByOrNull { unitTicks(it) / parallel(it) } ?: return ProcessingSpec(20.0, 1,
                page.id, page.name, page.name)
            return ProcessingSpec(unitTicks(criticalNode), parallel(criticalNode), page.id, page.name,
                criticalNode.outputs.firstOrNull()?.displayName ?: criticalNode.machineDisplayName)
        }

        fun unitTicks(node: CoreModelNode) =
            CoreModelNodeLogic.Performance.computeCompoundCycleDurationTicks(node).let { if (it > 0.0) it else Math.max(1.0, node.baseDurationTicks) }
        fun parallel(node: CoreModelNode) = Math.max(1, Math.round(node.totalParallel * node.machineCount).toInt())
    }

    /** Makes a board page for a pattern, with input and output slots, in the "ae2" folder, and links it. */
    object PageGenerator {
        fun createPageFromPatternStack(stack: ItemStack, level: Level?): CoreStoragePages.Page? {
            if (blank(stack)) return null
            val decoded = PatternDetailsHelper.decodePattern(stack, level)
            if (decoded != null) {
                return buildAndRegisterPage(PatternId.of(decoded),
                    decoded.inputs?.mapNotNull { input -> input?.possibleInputs?.firstOrNull()?.let { convertGenericStack(it) } } ?: listOf(),
                    decoded.outputs?.mapNotNull { convertGenericStack(it) } ?: listOf())
            }
            return buildAndRegisterPage(PatternId.of(stack, level), listOf(), listOf(Stack.item(keyOf(stack.item), stack.hoverName.string, 1.0, 1.0)))
        }

        /** What the pattern terminal is encoding right now. */
        data class TerminalPattern(val patternId: PatternId, val inputs: List<Stack>, val outputs: List<Stack>)

        fun readTerminal(menu: PatternEncodingTermMenu): TerminalPattern {
            val inputs = ArrayList<Stack>()
            val outputs = ArrayList<Stack>()
            var representative = ItemStack.EMPTY
            if (menu.mode == appeng.parts.encoding.EncodingMode.CRAFTING) {
                for (slot in menu.craftingGridSlots) {
                    if (slot != null && slot.hasItem()) slot.item.let { inputs.add(Stack.item(keyOf(it.item), it.hoverName.string, 1.0, 1.0)) }
                }
                val outSlotIdx = menu.craftingGridSlots.size
                representative = if (outSlotIdx < menu.slots.size) menu.getSlot(outSlotIdx).item else ItemStack.EMPTY
                if (!representative.isEmpty) {
                    outputs.add(Stack.item(keyOf(representative.item), representative.hoverName.string, representative.count.toDouble(), 1.0))
                }
            } else {
                readProcessingSlots(menu.processingInputSlots, inputs)
                readProcessingSlots(menu.processingOutputSlots, outputs)
                menu.processingOutputSlots?.firstOrNull { it != null && it.hasItem() }?.let { representative = it.item.copy() }
            }
            return TerminalPattern(PatternId.ofIngredients(inputs, outputs, outputs.firstOrNull()?.displayName ?: "Pattern", representative), inputs, outputs)
        }

        fun readProcessingSlots(slots: Array<out Slot?>?, targetList: MutableList<Stack>) {
            slots?.forEach { if (it != null && it.hasItem()) convertGenericStack(GenericStack.fromItemStack(it.item))?.let { s -> targetList.add(s) } }
        }

        fun buildAndRegisterPage(patternId: PatternId, inputs: List<Stack>, outputs: List<Stack>): CoreStoragePages.Page {
            val name = patternId.displayName.let { if (it.isEmpty() || it == "AE2 Pattern") outputs.firstOrNull()?.displayName ?: "Pattern" else it }
            val page = CoreStoragePages.Page.createDefault("[AE2] $name")
            page.folderPath = "ae2"
            if (!patternId.storedIcon.isEmpty) page.representativeIcon = patternId.outputIcon
            // Input slots down the left, output slots down the right.
            for ((i, stack) in (inputs + outputs).withIndex()) {
                val side = if (i >= inputs.size) Side.OUTPUT else Side.INPUT
                val junction = CoreModelNode.createJunction(if (side == Side.OUTPUT) 560.0 else 60.0,
                    60.0 + (if (side == Side.OUTPUT) i - inputs.size else i) * 45.0)
                junction.bindJunctionIngredient(stack.copy())
                if (side == Side.OUTPUT) junction.setOutputPort(Toggle.ON)
                junction.targetBatchAmount = stack.amount
                page.graph.addNode(junction)
            }
            CoreStorage.pageManager.addPage(page)
            Patterns.bind(patternId, page)
            return page
        }

        fun convertGenericStack(gs: GenericStack?): Stack? = when (val what = gs?.what()) {
            is AEItemKey -> Stack.item(keyOf(what.item), what.item.description.string, gs.amount().toDouble(), 1.0)
            is AEFluidKey -> Stack.fluid(keyOf(what.fluid), what.displayName.string, gs.amount().toInt().toDouble(), 1.0)
            else -> null
        }
    }

    /** A crafting time estimate: the total, the slowest step, and each step. */
    data class PlanResult(val totalDurationTicks: Long, val formattedEta: String, val bottleneckName: String, val bottleneckPageId: String,
        val steps: List<PlanStep>, val coProcessors: Int) {
        companion object { val EMPTY = PlanResult(0L, "0s", "", "", listOf(), 0) }
    }

    /** One step of a crafting estimate: a linked page, or an unlinked pattern. */
    data class PlanStep(val stepName: String, val totalCount: Long, val unitDurationTicks: Double, val totalDurationTicks: Double, val boundPageId: String,
        val boundPageName: String)

    /** How long one run of a page takes and how many run at once. */
    class ProcessingSpec(unitDurationTicks: Double, effectiveParallel: Int, pageId: String?, pageName: String?, primaryOutputName: String?) {
        val unitDurationTicks = Math.max(1.0, unitDurationTicks)
        val effectiveParallel = Math.max(1, effectiveParallel)
        val pageId = pageId ?: ""
        val pageName = pageName ?: "Page"
        val primaryOutputName = primaryOutputName ?: "Output"
    }

    /** A pattern linked to a board page. Saved with the boards. */
    data class Binding(val patternId: PatternId, val pageId: String, val pageName: String, val boundTimestamp: Long) {
        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.put("patternId", patternId.serializeNBT())
            tag.putString("pageId", pageId)
            tag.putString("pageName", pageName)
            tag.putLong("timestamp", boundTimestamp)
            return tag
        }

        companion object {
            fun deserializeNBT(tag: CompoundTag) =
                Binding(PatternId.deserializeNBT(tag.getCompound("patternId")), tag.getString("pageId"), tag.getString("pageName"), tag.getLong("timestamp"))
        }
    }

    /** Identifies a pattern by what it makes from what. Two ids are equal when their keys are. */
    class PatternId(@get:JvmName("key") val key: String, displayName: String?, outputIcon: ItemStack?,
        @get:JvmName("primaryOutputId") val primaryOutputId: ResourceLocation?) {
        @get:JvmName("displayName") val displayName = displayName ?: "AE2 Pattern"
        val storedIcon: ItemStack = outputIcon?.copy() ?: ItemStack.EMPTY
        /** A copy, so callers can't change the stored icon. */
        @get:JvmName("outputIcon") val outputIcon: ItemStack get() = storedIcon.copy()

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("key", key)
            tag.putString("displayName", displayName)
            if (!storedIcon.isEmpty) tag.put("icon", storedIcon.save(CompoundTag()))
            if (primaryOutputId != null) tag.putString("outputId", primaryOutputId.toString())
            return tag
        }

        override fun equals(other: Any?) = this === other || (other is PatternId && key == other.key)
        override fun hashCode() = Objects.hash(key)
        override fun toString() = "PatternId[$key ($displayName)]"

        companion object {
            fun ofKey(key: String, displayName: String?, outputIcon: ItemStack?) =
                PatternId(key, displayName, outputIcon, (if (!blank(outputIcon)) keyOf(outputIcon!!.item) else null) ?: if (!blank(key)) id(key) else null)

            fun of(pattern: IPatternDetails): PatternId {
                val primaryOut = pattern.primaryOutput
                var icon = ItemStack.EMPTY
                var name = "AE2 Pattern"
                var outputId: ResourceLocation? = null
                when (val what = primaryOut?.what()) {
                    is AEItemKey -> {
                        icon = what.toStack(Math.max(1L, primaryOut.amount()).toInt())
                        name = icon.hoverName.string
                        outputId = keyOf(icon.item)
                    }
                    is AEFluidKey -> {
                        name = what.displayName.string
                        outputId = keyOf(what.fluid)
                    }
                }
                return PatternId(computePatternSignature(pattern), name, icon, outputId)
            }

            fun of(patternStack: ItemStack?, level: Level? = null): PatternId {
                if (blank(patternStack)) return ofKey("empty", "Empty Pattern", ItemStack.EMPTY)
                PatternDetailsHelper.decodePattern(patternStack!!, level ?: resolveClientLevel())?.let { return of(it) }
                val itemId = keyOf(patternStack.item)
                val tag = patternStack.tag
                return PatternId(if (tag != null) "tag:" + tag.toString().hashCode() else "item:$itemId", patternStack.hoverName.string, patternStack, itemId)
            }

            fun ofIngredients(inputs: List<Stack>, outputs: List<Stack>, displayName: String, representative: ItemStack) = PatternId(listOf("out:" to outputs, "in:" to inputs).joinToString("") { (prefix, stacks) -> stacks.filter { it.id != null }.joinToString("") { prefix + it.id + "x" + it.amount.toLong() + ";" } }.ifEmpty { "empty" },
                displayName, representative, outputs.firstOrNull()?.id)
            fun appendGeneric(sb: StringBuilder, prefix: String, s: GenericStack?) {
                if (s?.what() != null) sb.append(prefix).append(s.what().id).append("x").append(s.amount()).append(";")
            }

            fun computePatternSignature(pattern: IPatternDetails): String {
                val sb = StringBuilder()
                pattern.outputs?.forEach { appendGeneric(sb, "out:", it) }
                pattern.inputs?.forEach { input -> input?.possibleInputs?.firstOrNull()?.let { appendGeneric(sb, "in:", it) } }
                if (sb.isNotEmpty()) return sb.toString()
                return pattern.definition?.toString() ?: ("pattern:" + pattern.hashCode())
            }

            fun resolveClientLevel(): Level? =
                if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
                    net.minecraft.client.Minecraft.getInstance().level
                }
                else null

            fun deserializeNBT(tag: CompoundTag) = PatternId(tag.getString("key"), tag.getString("displayName"),
                if (tag.contains("icon")) ItemStack.of(tag.getCompound("icon")) else ItemStack.EMPTY,
                if (tag.contains("outputId")) id(tag.getString("outputId")) else null)
        }
    }

    /** The pattern-to-page links, one page per pattern, saved with the boards. Also reads what a page makes and uses. */
    object Patterns {
        val bindingsByPatternKey: MutableMap<String, Binding> = ConcurrentHashMap()
        val pageIdToPatternKey: MutableMap<String, String> = ConcurrentHashMap()

        /** Keeps the links with the board: saved in its file, dropped with a removed page. Called once, when the game starts. */
        fun start() {
            CoreStorage.pageManager.addPageLifecycleListener(object : CoreStorage.PageListener {
                override fun onPageRemoved(removedPage: CoreStoragePages.Page, oldIndex: Int) { unbindPage(removedPage.id) }
            })
            CoreStorage.registerStorageExtension("ae2Bindings", object : CoreStorage.Extension {
                override fun onReset() { clear() }

                override fun serialize(): CompoundTag {
                    val tag = CompoundTag()
                    tag.put("bindings", listTag(bindingsByPatternKey.values) { it.serializeNBT() })
                    return tag
                }

                override fun deserialize(tag: CompoundTag) {
                    clear()
                    if (!tag.contains("bindings", Tag.TAG_LIST.toInt())) return
                    val list = tag.getList("bindings", Tag.TAG_COMPOUND.toInt())
                    for (i in 0 until list.size) {
                        val entry = Binding.deserializeNBT(list.getCompound(i))
                        bindingsByPatternKey[entry.patternId.key] = entry
                        pageIdToPatternKey[entry.pageId] = entry.patternId.key
                    }
                }
            })
        }

        /** Links the pattern to the page, dropping any older link of either. */
        fun bind(patternId: PatternId, page: CoreStoragePages.Page) {
            if (blank(page.id)) return
            bindingsByPatternKey[patternId.key]?.let { pageIdToPatternKey.remove(it.pageId) }
            pageIdToPatternKey[page.id]?.let { bindingsByPatternKey.remove(it) }
            bindingsByPatternKey[patternId.key] = Binding(patternId, page.id, page.name, System.currentTimeMillis())
            pageIdToPatternKey[page.id] = patternId.key
        }

        fun unbindPage(pageId: String?) {
            if (pageId.isNullOrEmpty()) return
            pageIdToPatternKey.remove(pageId)?.let { bindingsByPatternKey.remove(it) }
        }

        /** The page linked to this pattern, or else to another pattern with the same main output. */
        fun getDirectBoundPage(patternId: PatternId): CoreStoragePages.Page? {
            val entry = bindingsByPatternKey[patternId.key] ?: patternId.primaryOutputId?.let { out -> bindingsByPatternKey.values.firstOrNull { it.patternId.primaryOutputId == out } } ?: return null
            return CoreStorage.pageManager.getPage(entry.pageId).orElse(null)
        }

        /** As [getDirectBoundPage], or else any linked page that makes the main output. */
        fun getBoundPage(patternId: PatternId): CoreStoragePages.Page? {
            getDirectBoundPage(patternId)?.let { return it }
            val outId = patternId.primaryOutputId ?: return null
            return bindingsByPatternKey.values.firstNotNullOfOrNull { b ->
                CoreStorage.pageManager.getPage(b.pageId).orElse(null)?.takeIf { pageProducesOutput(it, outId) }
            }
        }

        fun getBindingForPage(pageId: String?): Optional<Binding> =
            if (pageId.isNullOrEmpty()) Optional.empty()
            else Optional.ofNullable(pageIdToPatternKey[pageId]?.let { bindingsByPatternKey[it] })
        fun isPageBound(pageId: String?) = !pageId.isNullOrEmpty() && pageIdToPatternKey.containsKey(pageId)

        fun clear() {
            bindingsByPatternKey.clear()
            pageIdToPatternKey.clear()
        }

        /** A slot with wires coming in and none going out: an output of the page. */
        fun isOutputJunction(graph: CoreModelGraph, node: CoreModelNode) =
            node.isJunction && graph.connections.any { it.toNodeId == node.id } && graph.connections.none { it.fromNodeId == node.id }
        fun isOutputSlotFor(graph: CoreModelGraph, node: CoreModelNode, outputId: ResourceLocation) =
            node.isJunction && node.junctionIngredient?.id == outputId && isOutputJunction(graph, node)
        fun pageProducesOutput(page: CoreStoragePages.Page, outputId: ResourceLocation) =
            page.graph.nodes.any { node -> if (node.isJunction) isOutputSlotFor(page.graph, node, outputId) else node.outputs.any { outputId == it.id } }

        /** How much one run of the page makes: from its output slot, else from the machine making it, else 1. */
        fun findPageBatchOutputAmount(page: CoreStoragePages.Page, outputId: ResourceLocation?): Double {
            if (outputId == null) return 1.0
            for (node in page.graph.nodes) {
                if (!isOutputSlotFor(page.graph, node, outputId)) continue
                val amount = if (node.targetBatchAmount > 0) node.targetBatchAmount else Math.max(0.0, node.junctionIngredient!!.amount)
                if (amount > 0.0) return amount
            }
            for (node in page.graph.nodes) {
                if (!node.isJunction) { node.outputs.firstOrNull { outputId == it.id && it.amount > 0 }?.let { return it.amount } }
            }
            return 1.0
        }

        /** The page's output slots, or when it has none, everything its machines make. */
        fun extractAllPageOutputs(page: CoreStoragePages.Page): Map<ResourceLocation, Double> {
            val junctionOutputs = HashMap<ResourceLocation, Double>()
            val machineOutputs = HashMap<ResourceLocation, Double>()
            for (node in page.graph.nodes) {
                if (node.isJunction) {
                    val ingredient = node.junctionIngredient
                    if (ingredient == null || !isOutputJunction(page.graph, node)) continue
                    val outId = ingredient.id ?: continue
                    junctionOutputs.merge(outId, if (node.targetBatchAmount > 0) node.targetBatchAmount else Math.max(1.0, ingredient.amount)) { a, b -> a + b }
                }
                else { for (out in node.outputs) out.id?.let { machineOutputs.merge(it, Math.max(1.0, out.amount)) { a, b -> a + b } } }
            }
            return if (junctionOutputs.isNotEmpty()) junctionOutputs else machineOutputs
        }

        /** Everything the machine making this output makes, or the whole page's outputs. */
        fun extractPageOutputsForPrimary(page: CoreStoragePages.Page, primaryId: ResourceLocation?): Map<ResourceLocation, Double> {
            val node = page.graph.nodes.firstOrNull { !it.isJunction && it.outputs.any { out -> out.id == primaryId } } ?: return extractAllPageOutputs(page)
            val outputs = HashMap<ResourceLocation, Double>()
            for (out in node.outputs) out.id?.let { outputs[it] = Math.max(1.0, out.amount) }
            return outputs
        }

        /** The page's input slots and everything its machines use. */
        fun extractAllPageInputs(page: CoreStoragePages.Page): Set<ResourceLocation> {
            val inputs = HashSet<ResourceLocation>()
            for (node in page.graph.nodes) {
                if (node.isJunction) { node.junctionIngredient?.id?.let { if (!isOutputJunction(page.graph, node)) inputs.add(it) } }
                else { for (input in node.inputs) input.id?.let { inputs.add(it) } }
            }
            return inputs
        }
    }
}

/** AE2 screens: the crafting time banner, pattern tooltips, Shift+A pattern pages, and parts list to pattern. */
object CompatAe2Gui {
    /** AE2 Crafting Confirm banner: time and slowest step (click opens its page); also a pattern tooltip line. */
    object CraftConfirm {
        /** Holds the link to the slowest step's page, as drawn last frame. */
        val kit = Kit()
        val craftConfirmScreenClass = Reflect.cls("appeng.client.gui.me.crafting.CraftConfirmScreen", "appeng.client.gui.me.CraftConfirmScreen")
        val menuClass = Reflect.cls("appeng.menu.me.crafting.CraftConfirmMenu")
        val getCpuCoProcessorsMethod = Reflect.method(menuClass, "getCpuCoProcessors")
        val getPlanMethod = Reflect.method(menuClass, "getPlan")
        val getEntriesMethod = Reflect.method(Reflect.cls("appeng.menu.me.crafting.CraftingPlanSummary"), "getEntries")
        val entryClass = Reflect.cls("appeng.menu.me.crafting.CraftingPlanSummaryEntry")
        val getCraftAmountMethod = Reflect.method(entryClass, "getCraftAmount")
        val getWhatMethod = Reflect.method(entryClass, "getWhat")
        var lastEvaluatedPlan: Any? = null
        var cachedPlanResult: CompatAe2.PlanResult? = null
        fun isCraftConfirmScreen(screen: Screen?) = craftConfirmScreenClass?.isInstance(screen) == true

        @SubscribeEvent @JvmStatic fun onScreenRender(event: ScreenEvent.Render.Post) {
            if (!ModCompat.isAe2Loaded() || !isCraftConfirmScreen(event.screen)) return
            val screen = event.screen as AbstractContainerScreen<*>
            val eta = evaluateFromMenu(screen.menu)
            val k = kit.begin(event.guiGraphics, event.mouseX, event.mouseY)
            if (eta != null && eta.totalDurationTicks > 0) renderEtaPanel(k, screen, eta)
        }

        @SubscribeEvent @JvmStatic fun onScreenMouseClicked(event: ScreenEvent.MouseButtonPressed.Pre) {
            if (!ModCompat.isAe2Loaded() || !isCraftConfirmScreen(event.screen)) return
            if (kit.click(event.mouseX, event.mouseY)) event.setCanceled(true)
        }

        @SubscribeEvent @JvmStatic fun onItemTooltip(event: ItemTooltipEvent) {
            if (!ModCompat.isAe2Loaded()) return
            val stack = event.itemStack
            try { if (stack.isEmpty || !PatternDetailsHelper.isEncodedPattern(stack)) return } catch (ignored: Throwable) { return }
            val bound = CompatAe2.Patterns.getDirectBoundPage(CompatAe2.PatternId.of(stack))
            event.toolTip.add(if (bound != null) line(Theme.INPUT, tr("ae2.tooltip.linked_page", bound.name))
                else line(Theme.MUTED, tr("ae2.tooltip.create_hint")))
        }

        /** Reads the plan from AE2's menu by reflection; the estimate is cached until the plan changes. */
        fun evaluateFromMenu(menu: AbstractContainerMenu?): CompatAe2.PlanResult? {
            if (menu == null || getPlanMethod == null || getEntriesMethod == null) return null
            try {
                val planSummary = getPlanMethod.invoke(menu)
                if (planSummary != null && planSummary === lastEvaluatedPlan && cachedPlanResult != null) return cachedPlanResult
                lastEvaluatedPlan = planSummary
                cachedPlanResult = null
                if (planSummary == null) return null
                val coProcessors = if (getCpuCoProcessorsMethod != null) getCpuCoProcessorsMethod.invoke(menu) as Int else 0
                val entries = getEntriesMethod.invoke(planSummary) as List<*>?
                if (blank(entries)) return null
                val patternCounts = HashMap<CompatAe2.PatternId, Long>()
                for (entry in entries!!) { if (entry != null) addEntry(entry, patternCounts) }
                cachedPlanResult = CompatAe2.PlanEvaluator.evaluatePatternCounts(patternCounts, coProcessors)
                return cachedPlanResult
            } catch (t: Throwable) { return null }
        }

        fun addEntry(entry: Any, map: MutableMap<CompatAe2.PatternId, Long>) {
            try {
                val craftAmountMethod = getCraftAmountMethod ?: entry.javaClass.getMethod("getCraftAmount")
                val whatMethod = getWhatMethod ?: entry.javaClass.getMethod("getWhat")
                val craftAmount = craftAmountMethod.invoke(entry) as Long
                if (craftAmount <= 0) return
                when (val aeKey = whatMethod.invoke(entry)) {
                    is AEItemKey -> {
                        val itemId = keyOf(aeKey.item)
                        val icon = aeKey.toStack(1)
                        map[CompatAe2.PatternId(itemId.toString(), icon.hoverName.string, icon, itemId)] = craftAmount
                    }
                    is AEFluidKey -> {
                        val fluidId = keyOf(aeKey.fluid)
                        map[CompatAe2.PatternId(fluidId.toString(), aeKey.displayName.string, ItemStack.EMPTY, fluidId)] = craftAmount
                    }
                    null -> {}
                    else -> map[CompatAe2.PatternId.ofKey(aeKey.toString(), aeKey.toString(), null)] = craftAmount
                }
            } catch (ignored: Throwable) {}
        }

        fun isLinked(pageId: String) = pageId.isNotEmpty() && CompatAe2.Patterns.isPageBound(pageId)

        fun renderEtaPanel(k: Kit, screen: AbstractContainerScreen<*>, eta: CompatAe2.PlanResult) {
            val top = screen.guiTop
            val linked = eta.steps.count { isLinked(it.boundPageId) }
            val x = screen.guiLeft
            val y = if (top >= 28) top - 28 else top + screen.ySize + 2
            val w = Math.max(220, screen.xSize)
            k.panel(x, y, w, 26)
            val title = tr("ae2.eta.title", eta.formattedEta)
            k.text(title, x + 6, y + 4, Theme.TEXT)
            if (linked > 0) k.textRight("$linked " + tr("ae2.badge.linked_short"), x + w - 6, y + 4, Theme.MUTED)
            renderSlowestStep(k, x + 4, y + 13, w - 8, eta)
            if (k.hover(x, y, w, 12)) {
                val lines = arrayListOf<Component>(line(Theme.TEXT, title))
                if (eta.coProcessors > 0) lines.add(line(Theme.MUTED, tr("ae2.eta.coprocessors", eta.coProcessors)))
                for (step in eta.steps) {
                    val stepLinked = isLinked(step.boundPageId)
                    lines.add(line(Theme.MUTED,
                        step.stepName + " x" + step.totalCount + ": " + CompatAe2.PlanEvaluator.formatEtaDuration(step.totalDurationTicks / TICKS_PER_SECOND)).append(line(if (stepLinked) Theme.INPUT else Theme.FAINT, " (" + (if (stepLinked) step.boundPageName else tr("ae2.eta.standard")) + ")")))
                }
                lines.add(line(Theme.FAINT, tr("ae2.eta.disclaimer")))
                k.g.renderComponentTooltip(font, lines, k.mouseX, k.mouseY)
            }
        }

        /** The slowest step's name; a click opens its linked page, if it has one. */
        fun renderSlowestStep(k: Kit, x: Int, y: Int, w: Int, eta: CompatAe2.PlanResult) {
            val label = ClientDialogAddons.ellipsize(tr("ae2.eta.slowest", eta.bottleneckName.ifEmpty { tr("ae2.eta.standard") }), w - 4)
            val page = if (isLinked(eta.bottleneckPageId)) CoreStorage.pageManager.getPage(eta.bottleneckPageId).orElse(null) else null
            if (page == null) {
                k.text(label, x + 2, y + 2, Theme.MUTED)
                return
            }
            val linkW = font.width(label) + 4
            if (k.hit(x, y, linkW, 11) { if (CoreStorage.pageManager.openPage(page.id)) ClientGuiScreen.openScreen(Minecraft.getInstance().screen) }) {
                Theme.hoverBox(k.g, x, y, linkW, 11)
                k.g.renderComponentTooltip(font, listOf<Component>(line(Theme.TEXT, page.name), line(Theme.MUTED, tr("ae2.eta.bottleneck.click"))), k.mouseX,
                    k.mouseY)
            }
            k.text(label, x + 2, y + 2, Theme.INPUT)
        }
    }

    /** Shift+A on a pattern or in the Pattern Encoding Terminal opens its page, making one first if needed. */
    object PatternTerm {
        val patternTermScreenClass = Reflect.cls("appeng.client.gui.me.items.PatternEncodingTermScreen", "appeng.client.gui.me.PatternEncodingTermScreen")

        fun tryHandlePatternShortcut(screen: Screen?, mouseX: Double, mouseY: Double): Boolean {
            if (!ModCompat.isAe2Loaded() || screen !is AbstractContainerScreen<*>) return false
            val hoveredSlot = screen.slotUnderMouse
            if (hoveredSlot != null && hoveredSlot.hasItem() && PatternDetailsHelper.isEncodedPattern(hoveredSlot.item)) {
                val stack = hoveredSlot.item
                CompatAe2.Patterns.getBoundPage(CompatAe2.PatternId.of(stack))?.let {
                    switchToPage(it, screen)
                    return true
                }
                CompatAe2.PageGenerator.createPageFromPatternStack(stack, Minecraft.getInstance().level)?.let {
                    announce(it, screen, "gui.gtcalcboard.ae2.pattern_page_created")
                    return true
                }
            }
            val termMenu = screen.menu as? PatternEncodingTermMenu
            if (!isPatternEncodingScreen(screen) || termMenu == null) return false
            val pattern = CompatAe2.PageGenerator.readTerminal(termMenu)
            val existing = CompatAe2.Patterns.getBoundPage(pattern.patternId)
            if (existing != null) switchToPage(existing, screen)
            else announce(CompatAe2.PageGenerator.buildAndRegisterPage(pattern.patternId, pattern.inputs, pattern.outputs), screen,
                "gui.gtcalcboard.ae2.pattern_page_created")
            return true
        }

        fun switchToPage(page: CoreStoragePages.Page, screen: Screen) {
            CoreStorage.pageManager.openPage(page.id)
            announce(page, screen, "gui.gtcalcboard.toast.switched_to_page")
        }

        /** Clicks, says in chat which page it is, and opens the board. */
        fun announce(page: CoreStoragePages.Page, screen: Screen, messageKey: String) {
            val mc = Minecraft.getInstance()
            mc.player?.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.6f, 1.0f)
            mc.player?.sendSystemMessage(Component.translatable(messageKey, page.name))
            ClientGuiScreen.openScreen(screen)
        }

        fun isPatternEncodingScreen(screen: Screen?) = patternTermScreenClass?.isInstance(screen) == true
    }

    /** Puts the parts list (minus the parts marked ready) into the open Pattern Encoding Terminal as a processing pattern. */
    object Transfer {
        fun transferBoMToPatternTerminal(screen: Screen?, summary: CoreCatalogParts.Summary, preparedItemIds: Set<ResourceLocation>): Boolean {
            if (!ModCompat.isAe2Loaded()) return false
            val termMenu = (screen as? AbstractContainerScreen<*>)?.menu as? PatternEncodingTermMenu ?: return false
            val remaining = summary.filterPrepared(preparedItemIds)
            if (remaining.aggregatedItems.isEmpty()) return false
            EncodingHelper.encodeProcessingRecipe(termMenu,
                remaining.aggregatedItems.mapNotNull { item -> item.resolveItemStack().takeIf { !it.isEmpty }?.let { listOf(GenericStack(AEItemKey.of(it),
                    item.totalAmount.toLong())) } },
                listOf())
            return true
        }
    }
}
