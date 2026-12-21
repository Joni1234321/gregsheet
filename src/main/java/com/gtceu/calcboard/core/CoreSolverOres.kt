package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreSolverOres.Items.MaterialChange
import java.util.ArrayDeque
import java.util.TreeMap
import kotlin.math.abs
import kotlin.math.ln
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.ResourceLocation
/**
 * Changes a whole ore processing line from one ore to another.
 *
 * The line is everything joined by wires that carry the old ore in some stage (ore, crushed, purified, ...),
 * so several first machines feeding one washer are swapped together. From the first machines the change is
 * carried downstream: each machine moves to the recipe of its own category that takes the new item.
 */
class CoreSolverOres(val graph: CoreModelGraph, val recipes: RecipeSource) {
    interface RecipeSource {
        fun inCategory(categoryId: ResourceLocation?): List<CoreModelRecipe.Searchable>
        fun build(recipe: CoreModelRecipe.Searchable): CoreModelNode?
    }

    /** A slot that takes an ore. */
    data class OreSlot(val machine: CoreModelNode, val inputIndex: Int) { fun ore() = Items.parse(machine.inputs[inputIndex].id) }
    data class OreChoice(val material: String, val itemId: ResourceLocation)
    /** leftBehind: nodes that lost a wire because they could not follow the new ore. */
    data class Result(val command: CoreHistory.SetNodes, val changedMachines: Int, val leftBehind: Set<String>)
    /**
     * Swap Ore on a module card. Nothing changes when a machine on its page can't follow: [blockedBy] names it. cutOutside: cards on the outer page that lost a
     * wire because they don't take the new item.
     */
    data class ModuleResult(val command: CoreHistory.Command?, val changedMachines: Int, val blockedBy: String?, val cutOutside: Set<String>)
    data class Change(val node: CoreModelNode, val inputIndex: Int, val from: Stack, val to: Stack)
    data class Candidate(val recipe: CoreModelNode, val inputMismatch: Int, val sameCircuit: Toggle, val keptOutputs: Int, val distance: Double)
    /** Where each old slot went; -1 when it is gone. */
    data class SlotMoves(val inputs: IntArray, val outputs: IntArray)
    val before = LinkedHashMap<String, CompoundTag>()
    val changed = LinkedHashMap<String, SlotMoves>()
    val pending = ArrayDeque<Change>()
    var oldEdges: List<ConnectionEdge> = listOf()
    var line: Set<String> = setOf()

    /** Every other ore the first machine of the line can take. */
    fun listOres(clicked: OreSlot): List<OreChoice> {
        val first = firstMachineSlot(clicked)
        val current = first.ore()
        val byMaterial = TreeMap<String, ResourceLocation>()
        for (recipe in recipes.inCategory(first.machine.recipeCategoryId)) {
            if (recipe.isSupported == Toggle.OFF || recipe.inputIds == null) { continue }
            for (id in recipe.inputIds) {
                val ore = Items.parse(id)
                if (ore == null || ore.form != current!!.form || ore.material == current.material) { continue }
                if (!keepsAnOutput(first.machine, recipe, MaterialChange(current.material, ore.material))) { continue }
                byMaterial.merge(ore.material, id) { a, b -> closerRock(a, b, current.stone) }
            }
        }
        return byMaterial.map { (material, id) -> OreChoice(material, id) }
    }

    /** Swaps the line. Returns null, with the board untouched, when no machine could take the new ore. */
    fun swap(clicked: OreSlot, material: String) = carry(findRoots(clicked).mapNotNull { createRootChange(it, material) }, "Swap ore") { listOf() }

    /**
     * Wires an item into a generic card: the card moves to its recipe for that item, the line after it follows as in a swap, and the wire is made.
     * Returns null, with the board untouched, when its machine has no recipe for the item.
     */
    fun adopt(source: CoreModelNode, outputIndex: Int, node: CoreModelNode, inputIndex: Int) = carry(listOf(Change(node, inputIndex, node.inputs[inputIndex].copy(), createStack(stackAt(source, Side.OUTPUT, outputIndex)!!.id!!, node.inputs[inputIndex]))),
        "Wire into a card for any material") {
        listOf(ConnectionEdge(source.id, outputIndex, node.id, slotAfter(changed[node.id]!!.inputs, inputIndex)))
    }

    /** Carries the changes down the line. newWires: wires to add at the end, part of the same undo step. */
    fun carry(roots: List<Change>, description: String, newWires: () -> List<ConnectionEdge>): Result? {
        before.clear()
        changed.clear()
        pending.clear()
        oldEdges = graph.connections.toList()
        line = findDownstream(roots)
        for (root in roots) { apply(root) }
        while (!pending.isEmpty()) {
            val change = pending.poll()
            if (!isFedFromOutside(change)) { apply(change) }
        }
        val machines = changed.keys.count { isPlainMachine(graph.findNodeById(it)) }
        if (machines == 0) {
            CoreHistory.SetNodes(before, mapOf(), oldEdges, oldEdges, "").undo(graph)
            return null
        }
        val leftBehind = LinkedHashSet<String>()
        val newEdges = rewire(leftBehind)
        graph.clearConnections()
        graph.addConnections(newEdges + newWires())
        graph.invalidatePortStatsCache()
        return Result(CoreHistory.SetNodes.since(graph, before, oldEdges, description), machines, leftBehind)
    }

    // ---------------------------------------------------------------- modules
    /**
     * Swaps the whole line on the module's page (this solver's graph), all or nothing, then refreshes the card's slots.
     * Wires on the outer page follow their slot to the new item when the card at the other end takes it, and are cut otherwise.
     */
    fun swapModule(outer: CoreModelGraph, module: CoreModelNode, clicked: OreSlot, material: String): ModuleResult {
        val old = clicked.ore()!!.material
        val result = swap(clicked, material)
        val blocker = if (result == null) clicked.machine.machineDisplayName else findBlocker(old, result.leftBehind)
        if (blocker != null) {
            result?.command?.undo(graph)
            return ModuleResult(null, 0, blocker, setOf())
        }
        val inputsBefore = copyOf(module.inputs)
        val outputsBefore = copyOf(module.outputs)
        val edgesBefore = outer.connections.toList()
        CoreSolverModules.syncModulePortsFromSubGraph(module, graph)
        val change = MaterialChange(old, material)
        val cut = LinkedHashSet<String>()
        val edgesAfter = ArrayList<ConnectionEdge>()
        for (edge in edgesBefore) {
            val moved = moveModuleWire(outer, module, edge, inputsBefore, outputsBefore, change)
            if (moved != null) { edgesAfter.add(moved) }
            else { cut.add(if (edge.fromNodeId == module.id) edge.toNodeId else edge.fromNodeId) }
        }
        outer.clearConnections()
        outer.addConnections(edgesAfter)
        outer.invalidatePortStatsCache()
        val command = CoreHistory.SwapModuleOre(module.id, result!!.command, inputsBefore, outputsBefore, copyOf(module.inputs), copyOf(module.outputs),
            edgesBefore, edgesAfter)
        return ModuleResult(command, result.changedMachines, null, cut)
    }

    /** The first card that kept the old ore: unwired, still taking it, or a module with it on a slot. */
    fun findBlocker(old: String, leftBehind: Set<String>) = (leftBehind.firstNotNullOfOrNull { graph.findNodeById(it) } ?: graph.nodes.firstOrNull { if (isPlainMachine(it)) findOreInput(it,
        old) >= 0 else it.isModule && (it.inputs.any { s -> isOre(s, old) } || it.outputs.any { s -> isOre(s, old) }) })?.machineDisplayName

    // ---------------------------------------------------------------- finding the line
    /** Slots where the ore enters the line. A junction or module pin is returned with input index 0. */
    fun findRoots(clicked: OreSlot): List<OreSlot> {
        val material = clicked.ore()!!.material
        val members = findMembers(clicked, material)
        val roots = ArrayList<OreSlot>()
        for (id in members) {
            val node = graph.findNodeById(id)
            if (node == null || !canFollow(node, material)) { continue }
            for (i in 0 until (if (isRelay(node)) 1 else node.inputs.size)) {
                if ((isRelay(node) || isOre(node.inputs[i], material)) && !isFedByMember(node, i, members, material)) { roots.add(OreSlot(node, i)) }
            }
        }
        return if (roots.isEmpty()) listOf(clicked) else roots
    }

    fun findMembers(clicked: OreSlot, material: String): Set<String> {
        val members = linkedSetOf(clicked.machine.id)
        val queue = ArrayDeque(listOf(clicked.machine))
        while (!queue.isEmpty()) {
            val node = queue.poll()
            for (edge in graph.connections) {
                val leaves = edge.fromNodeId == node.id
                if (!leaves && edge.toNodeId != node.id) { continue }
                if (!carriesOre(edge, material)) { continue }
                val other = graph.findNodeById(if (leaves) edge.toNodeId else edge.fromNodeId)
                if (other != null && members.add(other.id) && canFollow(other, material)) { queue.add(other) }
            }
        }
        return members
    }

    fun isFedByMember(node: CoreModelNode, inputIndex: Int, members: Set<String>, material: String): Boolean {
        for (edge in graph.connections) {
            if (!entersSlot(edge, node, inputIndex) || edge.fromNodeId == node.id) { continue }
            val feeder = graph.findNodeById(edge.fromNodeId)
            if (feeder != null && members.contains(feeder.id) && carriesOre(edge, material) && canFollow(feeder, material)) { return true }
        }
        return false
    }

    fun carriesOre(edge: ConnectionEdge, material: String) = isOre(stackAt(graph.findNodeById(edge.fromNodeId), Side.OUTPUT, edge.outputIndex) ?: stackAt(graph.findNodeById(edge.toNodeId), Side.INPUT, edge.inputIndex),
        material)
    fun firstMachineSlot(clicked: OreSlot) = findRoots(clicked).firstNotNullOfOrNull { toMachineSlot(it, clicked.ore()!!.material) } ?: clicked
    fun toMachineSlot(root: OreSlot, material: String) = if (isRelay(root.machine)) findConsumer(graph, root.machine, 0, material) else root

    fun findDownstream(roots: List<Change>): Set<String> {
        val found = HashSet<String>()
        val queue = ArrayDeque<String>()
        for (root in roots) { if (found.add(root.node.id)) { queue.add(root.node.id) } }
        while (!queue.isEmpty()) {
            val id = queue.poll()
            for (edge in oldEdges) { if (edge.fromNodeId == id && found.add(edge.toNodeId)) { queue.add(edge.toNodeId) } }
        }
        return found
    }

    fun isFedFromOutside(change: Change) = oldEdges.any { entersSlot(it, change.node, change.inputIndex) && !line.contains(it.fromNodeId) }

    // ---------------------------------------------------------------- changing nodes
    fun createRootChange(root: OreSlot, material: String): Change? {
        val from = stackAt(root.machine, Side.INPUT, root.inputIndex)
        val slot = if (isRelay(root.machine)) oreOf(from)?.let { toMachineSlot(root, it.material) } else root
        val newId = slot?.let { findOreItem(it, material) } ?: return null
        return Change(root.machine, root.inputIndex, from!!.copy(), createStack(newId, from))
    }

    fun findOreItem(slot: OreSlot, material: String): ResourceLocation? {
        val current = slot.ore()
        var best: ResourceLocation? = null
        for (recipe in recipes.inCategory(slot.machine.recipeCategoryId)) {
            if (recipe.inputIds == null) { continue }
            for (id in recipe.inputIds) {
                val ore = Items.parse(id)
                if (ore == null || ore.form != current!!.form || ore.material != material) { continue }
                best = if (best == null) id else closerRock(best, id, current.stone)
            }
        }
        return best
    }

    fun apply(change: Change) {
        val node = change.node
        if (changed.containsKey(node.id)) { return }
        if (isRelay(node)) { if (!node.isLinkedJunction) { relabel(change) } }
        else if (isPlainMachine(node)) { switchMachine(change) }
    }

    fun relabel(change: Change) {
        val node = change.node
        remember(node)
        val from = stackAt(node, Side.INPUT, 0)?.copy() ?: change.from
        val bound = createStack(change.to.id!!, from)
        val targetBatch = node.targetBatchAmount
        node.bindJunctionIngredient(bound)
        node.targetBatchAmount = targetBatch
        changed[node.id] = SlotMoves(sameSlots(1), sameSlots(1))
        for (edge in oldEdges) { if (edge.fromNodeId == node.id) { enqueue(edge, from, bound) } }
    }

    fun switchMachine(change: Change) {
        val node = change.node
        if (node.isCompoundNode || change.inputIndex >= node.inputs.size) { return }
        val newId = change.to.id!!
        val oldInputs = copyOf(node.inputs)
        val oldOutputs = copyOf(node.outputs)
        if (oldInputs[change.inputIndex].alternatives.contains(newId)) {
            remember(node)
            node.inputs[change.inputIndex].selectAlternative(newId)
            changed[node.id] = SlotMoves(sameSlots(oldInputs.size), sameSlots(oldOutputs.size))
            return
        }
        val material = Items.changeBetween(change.from.id!!, newId)
        val recipe = chooseRecipe(node, change.inputIndex, newId, material) ?: return
        remember(node)
        val name = node.rawName
        node.circuitNumber = recipe.circuitNumber
        node.recipeTemperature = recipe.recipeTemperature
        graph.switchNodeRecipe(node, withSelected(recipe, newId))
        if (node.naming == Naming.CUSTOM) { node.name = name }
        if (node.genericMaterial.isNotEmpty()) { node.genericMaterial = Items.rename(node.genericMaterial, material) }
        val inputs = matchSlots(oldInputs, node.inputs, material)
        inputs[change.inputIndex] = indexOf(node.inputs, newId)
        val outputs = matchSlots(oldOutputs, node.outputs, material)
        changed[node.id] = SlotMoves(inputs, outputs)
        moveVoided(node, outputs)
        for (edge in oldEdges) {
            if (edge.fromNodeId != node.id) { continue }
            val output = slotAfter(outputs, edge.outputIndex)
            if (output >= 0) { enqueue(edge, oldOutputs[edge.outputIndex], node.outputs[output]) }
        }
    }

    fun enqueue(edge: ConnectionEdge, from: Stack, to: Stack) {
        val target = graph.findNodeById(edge.toNodeId)
        if (target != null && from.id != to.id) { pending.add(Change(target, edge.inputIndex, from.copy(), to.copy())) }
    }

    fun remember(node: CoreModelNode) { CoreHistory.SetNodes.save(before, node) }

    // ---------------------------------------------------------------- choosing a recipe
    fun chooseRecipe(node: CoreModelNode, inputIndex: Int, newId: ResourceLocation, material: MaterialChange): CoreModelNode? {
        val otherInputs = ArrayList(node.inputs)
        otherInputs.removeAt(inputIndex)
        val matches = ArrayList<CoreModelRecipe.Searchable>()
        for (recipe in recipes.inCategory(node.recipeCategoryId)) {
            if (recipe.isSupported == Toggle.ON && recipe.hasExactInput(newId) && keepsAnOutput(node, recipe, material)) { matches.add(recipe) }
        }
        matches.sortBy { recipe -> -otherInputs.count { recipe.hasExactInput(it.id) } }
        val candidates = ArrayList<Candidate>()
        for (match in matches.take(MAX_BUILT_CANDIDATES)) {
            val recipe = recipes.build(match)
            if (recipe != null && node.recipeCategoryId == recipe.recipeCategoryId && indexOf(recipe.inputs, newId) >= 0) {
                candidates.add(rate(node, inputIndex, otherInputs, recipe, newId, material))
            }
        }
        if (!namesItsOutputs(node, material)) {
            // The outputs give no hint (smelting magnetite makes iron), so only an unmistakable recipe will do.
            candidates.removeIf { it.inputMismatch > 0 }
            if (candidates.map { outputIds(it.recipe) }.distinct().size > 1) { candidates.removeIf { it.keptOutputs == 0 } }
        }
        return candidates.minWithOrNull(compareBy<Candidate> { it.inputMismatch }.thenBy { it.sameCircuit == Toggle.OFF }.thenBy { -it.keptOutputs }.thenBy { it.distance })?.recipe
    }

    // ---------------------------------------------------------------- slots and wires
    fun rewire(leftBehind: MutableSet<String>): List<ConnectionEdge> {
        val edges = ArrayList<ConnectionEdge>()
        for (edge in oldEdges) {
            val from = changed[edge.fromNodeId]
            val to = changed[edge.toNodeId]
            val moved = if (from == null && to == null) edge else move(edge, from, to)
            if (moved != null) { edges.add(moved) }
            else { leftBehind.add(if (to != null && from == null) edge.fromNodeId else edge.toNodeId) }
        }
        return edges
    }

    fun move(edge: ConnectionEdge, from: SlotMoves?, to: SlotMoves?): ConnectionEdge? {
        val source = graph.findNodeById(edge.fromNodeId)
        val target = graph.findNodeById(edge.toNodeId)
        val output = if (from != null) slotAfter(from.outputs, edge.outputIndex) else edge.outputIndex
        if (source == null || target == null || output < 0) { return null }
        var input = if (to != null) slotAfter(to.inputs, edge.inputIndex) else edge.inputIndex
        val item = stackAt(source, Side.OUTPUT, output)
        if (!accepts(target, input, item)) { input = if (to == null) -1 else target.inputs.indices.firstOrNull { accepts(target, it, item) } ?: -1 }
        if (input < 0) { return null }
        val slot = stackAt(target, Side.INPUT, input)
        if (item != null && slot != null && slot.id != item.id && slot.alternatives.contains(item.id)) {
            remember(target)
            slot.selectAlternative(item.id)
        }
        return ConnectionEdge(edge.fromNodeId, output, edge.toNodeId, input, edge.fixedFlowLimit, edge.priority, edge.weight)
    }

    companion object {
        /** Building a machine from a recipe is slow, so only the closest recipes are built and compared. */
        const val MAX_BUILT_CANDIDATES = 16
        /** How far back a generic card looks for a real item before it gives up (a loop of generic cards). */
        const val GENERIC_DEPTH = 32

        /** The ore slot behind a clicked slot, or null. An output leads to its machine's ore input or its target. */
        fun findOreSlot(graph: CoreModelGraph, node: CoreModelNode, side: Side, portIndex: Int): OreSlot? {
            if (!isPlainMachine(node)) { return null }
            val ports = node.slots(side)
            if (portIndex < 0 || portIndex >= ports.size) { return null }
            val ore = oreOf(ports[portIndex]) ?: return null
            if (side == Side.INPUT) { return OreSlot(node, portIndex) }
            val ownInput = findOreInput(node, ore.material)
            if (ownInput >= 0) { return OreSlot(node, ownInput) }
            return findConsumer(graph, node, portIndex, ore.material)
        }

        /**
         * Whether a generic card's slot would take this item by moving to its recipe for it: the same kind of item of another material (Crushed Gold Ore into
         * "Crushed Ore").
         */
        fun adoptable(node: CoreModelNode, slot: Stack, item: Stack): Boolean {
            val material = node.genericMaterial
            if (material.isEmpty() || slot.id == null || item.id == null || slot.type != item.type || slot.id == item.id
                || !Items.mentions(slot.id, material)) { return false }
            val ore = oreOf(slot)
            val other = oreOf(item)
            if (ore != null || other != null) { return ore?.form == other?.form }
            val change = Items.changeBetween(slot.id!!, item.id!!)
            return change.from.isNotEmpty() && change.to.isNotEmpty() && "_${material}_".contains("_${change.from}_")
                && Items.rename(slot.id!!.path, change) == item.id!!.path
        }

        /** A generic card shows as one until a real item is wired in: every wire into a slot that names its material must come from another generic card. */
        fun showsGeneric(graph: CoreModelGraph, node: CoreModelNode, depth: Int = 0): Boolean = node.genericMaterial.isNotEmpty()
            && (depth > GENERIC_DEPTH || graph.connections.none { it.toNodeId == node.id && Items.mentions(node.inputs.getOrNull(it.inputIndex)?.id,
                node.genericMaterial) && !passesGeneric(graph, graph.findNodeById(it.fromNodeId), depth + 1) })
        /** A junction passes on what it gets; one with nothing wired in is a real supply. */
        fun passesGeneric(graph: CoreModelGraph, source: CoreModelNode?, depth: Int): Boolean = source != null && if (isRelay(source)) depth <= GENERIC_DEPTH
            && graph.connections.any { it.toNodeId == source.id }
            && graph.connections.none { it.toNodeId == source.id && !passesGeneric(graph, graph.findNodeById(it.fromNodeId),
                depth + 1) } else showsGeneric(graph, source, depth)

        /**
         * What a card's slot is called: on a card that shows as generic the material is left out ("Crushed Ore"), and an output without it is a byproduct that
         * depends on the material.
         */
        fun slotName(node: CoreModelNode, stack: Stack, side: Side): String {
            val graph = node.parentGraph
            if (graph == null || stack.id == null || !showsGeneric(graph, node)) { return stack.displayName }
            return when {
                Items.mentions(stack.id, node.genericMaterial) -> CoreModelRecipe.Families.words(CoreModelRecipe.Families.blanked(stack.id!!.path,
                    node.genericMaterial, ""))
                side == Side.OUTPUT -> tr("generic.byproduct")
                else -> stack.displayName
            }
        }

        /** "Ore Washer (any Crushed Ore)" for a card that shows as generic and was not renamed; else its own name. */
        fun cardName(graph: CoreModelGraph?, node: CoreModelNode): String? {
            if (graph == null || node.naming == Naming.CUSTOM) { return node.name }
            if (!showsGeneric(graph, node)) { return tagCardName(graph, node) }
            return tr("generic.card_name", node.machineDisplayName,
                slotName(node, node.inputs.first { Items.mentions(it.id, node.genericMaterial) }, Side.INPUT))
        }

        /** The head row's name: the machine alone ("Mixer"), since the tiles show the recipe; a renamed card or a module keeps its own. */
        fun headName(node: CoreModelNode) = if (node.naming == Naming.CUSTOM || node.isModule) node.name else node.machineDisplayName

        /** A card named after one choice of an unwired slot that takes a whole tag reads the tag instead: "Pyrolyse Oven (Logs)", not "(Dark Oak Log)". */
        fun tagCardName(graph: CoreModelGraph, node: CoreModelNode): String? {
            val name = node.name ?: return null
            if (!name.endsWith(")") || !name.contains(" (")) { return name }
            val named = name.substringAfterLast(" (").removeSuffix(")")
            val slot = node.inputs.withIndex().firstOrNull { (i, stack) -> stack.tagName != null && graph.connections.none { it.toNodeId == node.id && it.inputIndex == i } && stack.alternatives.any { Stack.item(it,
                null, 1.0).displayName == named } } ?: return name
            return name.substringBeforeLast(" (") + " (" + slot.value.tagName + ")"
        }

        /** A machine on a module's page taking the ore on a module slot, or null. */
        fun findModuleOreSlot(module: CoreModelNode, side: Side, portIndex: Int): OreSlot? {
            val ports = module.slots(side)
            val page = if (module.isModule) CoreSolverModules.pageGraph(module) else null
            val ore = (if (page != null && portIndex >= 0 && portIndex < ports.size) oreOf(ports[portIndex]) else null) ?: return null
            for (node in page!!.nodes) {
                val input = if (isPlainMachine(node)) findOreInput(node, ore.material) else -1
                if (input >= 0) { return OreSlot(node, input) }
            }
            return null
        }

        fun moveModuleWire(outer: CoreModelGraph, module: CoreModelNode, edge: ConnectionEdge, inputsBefore: List<Stack>, outputsBefore: List<Stack>,
            change: MaterialChange): ConnectionEdge? {
            val into = edge.toNodeId == module.id
            val outOf = edge.fromNodeId == module.id
            if (!into && !outOf) { return edge }
            val input = if (into) movedSlot(inputsBefore, edge.inputIndex, module.inputs, change) else edge.inputIndex
            val output = if (outOf) movedSlot(outputsBefore, edge.outputIndex, module.outputs, change) else edge.outputIndex
            if (input < 0 || output < 0) { return null }
            val renamed =
                if (into) !inputsBefore[edge.inputIndex].matches(module.inputs[input])
                else !outputsBefore[edge.outputIndex].matches(module.outputs[output])
            if (renamed
                && !accepts(outer.findNodeById(edge.toNodeId), input, stackAt(outer.findNodeById(edge.fromNodeId), Side.OUTPUT, output))) { return null }
            return ConnectionEdge(edge.fromNodeId, output, edge.toNodeId, input, edge.fixedFlowLimit, edge.priority, edge.weight)
        }

        /** Where a module slot went: the same item, else its counterpart of the new ore. */
        fun movedSlot(before: List<Stack>, index: Int, after: List<Stack>, change: MaterialChange): Int {
            if (index < 0 || index >= before.size) { return -1 }
            val same = after.indexOfFirst { before[index].matches(it) }
            return if (same >= 0) same else after.indexOfFirst { isRenamed(before[index], it, change) }
        }

        /** A machine that makes ore from something else (a miner) is stuck on its ore. */
        fun canFollow(node: CoreModelNode, material: String) =
            if (isRelay(node)) !node.isLinkedJunction
            else isPlainMachine(node) && findOreInput(node, material) >= 0

        /** Follows a wire through junctions to the first machine that takes the ore. */
        fun findConsumer(graph: CoreModelGraph, source: CoreModelNode, outputIndex: Int, material: String): OreSlot? {
            val seen = hashSetOf(source.id)
            val queue = ArrayDeque(listOf(source))
            while (!queue.isEmpty()) {
                val node = queue.poll()
                for (edge in graph.connections) {
                    if (edge.fromNodeId != node.id) { continue }
                    if (node === source && !isRelay(node) && edge.outputIndex != outputIndex) { continue }
                    val target = graph.findNodeById(edge.toNodeId) ?: continue
                    if (isRelay(target)) { if (seen.add(target.id)) { queue.add(target) } }
                    else if (isPlainMachine(target) && isOre(stackAt(target, Side.INPUT, edge.inputIndex), material)) {
                        return OreSlot(target, edge.inputIndex)
                    }
                }
            }
            return null
        }

        fun moveVoided(node: CoreModelNode, outputs: IntArray) {
            val old = node.voidedOutputs.toList()
            node.voidedOutputs.clear()
            for (i in old) { if (i in outputs.indices && outputs[i] >= 0) node.setOutputPortVoided(outputs[i], Toggle.ON) }
        }

        fun rate(node: CoreModelNode, inputIndex: Int, otherInputs: List<Stack>, recipe: CoreModelNode, newId: ResourceLocation,
            material: MaterialChange): Candidate {
            val unmatched = ArrayList(recipe.inputs)
            val newInput = unmatched.removeAt(indexOf(unmatched, newId))
            var missing = 0
            for (old in otherInputs) {
                val match = unmatched.indexOfFirst { isSameIngredient(old, it) || isRenamed(old, it, material) }
                if (match >= 0) { unmatched.removeAt(match) }
                else { missing++ }
            }
            val kept = matchNamedSlots(node.outputs, recipe.outputs, material).count { it >= 0 }
            val distance = ratio(node.baseDurationTicks, recipe.baseDurationTicks) + ratio(node.baseEUt, recipe.baseEUt) +
                ratio(node.inputs[inputIndex].amount, newInput.amount)
            return Candidate(recipe, missing + unmatched.size, toggle(node.circuitNumber == recipe.circuitNumber), kept, distance)
        }

        fun ratio(a: Double, b: Double) = abs(ln((abs(a) + 1.0) / (abs(b) + 1.0)))

        /** A recipe continues the line only if it makes the counterpart of an old output; else any copper recipe would match. */
        fun keepsAnOutput(node: CoreModelNode, recipe: CoreModelRecipe.Searchable, material: MaterialChange) = !namesItsOutputs(node, material)
            || node.outputs.any {
            Items.mentions(it.id, material.from) && (recipe.hasExactOutput(it.id) || recipe.hasOutputPath(Items.rename(it.id!!.path, material)))
        }
        fun namesItsOutputs(node: CoreModelNode, material: MaterialChange) = node.outputs.any { Items.mentions(it.id, material.from) }
        fun outputIds(node: CoreModelNode) = node.outputs.mapTo(HashSet()) { it.id }

        /** The picked item has to be part of the recipe itself, because ports are rebuilt from it. */
        fun withSelected(recipe: CoreModelNode, inputId: ResourceLocation): CoreModelNode {
            val spec = recipe.baseSpec
            val inputs = copyOf(spec.baseInputs)
            val index = indexOf(inputs, inputId)
            if (index >= 0) { inputs[index].selectAlternative(inputId) }
            recipe.setBaseSpec(CoreModelRecipe.Spec(spec.recipeId, spec.categoryId, spec.baseDurationTicks, spec.baseEUt, inputs, spec.baseOutputs))
            return recipe
        }

        fun accepts(target: CoreModelNode?, input: Int, item: Stack?): Boolean {
            if (input < 0) { return false }
            if (target!!.isJunction && target.junctionIngredient == null) { return true }
            val slot = stackAt(target, Side.INPUT, input)
            return item != null && slot != null && isSameIngredient(slot, item)
        }

        fun slotAfter(moves: IntArray, index: Int) = if (index >= 0 && index < moves.size) moves[index] else -1

        /** Pairs slots by item first. By-products differ between ores, so what is left is paired in order. */
        fun matchSlots(before: List<Stack>, after: List<Stack>, material: MaterialChange): IntArray {
            val moves = matchNamedSlots(before, after, material)
            val used = moves.toHashSet()
            for (i in moves.indices) { if (moves[i] < 0) { moves[i] = after.indices.firstOrNull { after[it].type == before[i].type && used.add(it) } ?: -1 } }
            return moves
        }

        fun matchNamedSlots(before: List<Stack>, after: List<Stack>, material: MaterialChange): IntArray {
            val moves = IntArray(before.size) { -1 }
            val used = HashSet<Int>()
            for (renamed in booleanArrayOf(false, true)) {
                for (i in moves.indices) {
                    if (moves[i] < 0) {
                        moves[i] = after.indices.firstOrNull { (if (renamed) isRenamed(before[i], after[it],
                            material) else before[i].matches(after[it])) && used.add(it) } ?: -1
                    }
                }
            }
            return moves
        }

        fun isSameIngredient(a: Stack, b: Stack) = a.matchesOrAlternative(b) || b.matchesOrAlternative(a)
        fun isRenamed(before: Stack, after: Stack, material: MaterialChange) = before.type == after.type && after.id != null
            && Items.mentions(before.id, material.from) && Items.rename(before.id!!.path, material) == after.id!!.path
        fun sameSlots(count: Int) = IntArray(count) { it }
        fun indexOf(stacks: List<Stack>, id: ResourceLocation) = stacks.indexOfFirst { id == it.id || it.alternatives.contains(id) }

        fun stackAt(node: CoreModelNode?, side: Side, index: Int): Stack? {
            if (node == null) { return null }
            if (node.isJunction) { return node.junctionIngredient }
            return node.slots(side).getOrNull(index)
        }

        fun entersSlot(edge: ConnectionEdge, node: CoreModelNode, inputIndex: Int) =
            edge.toNodeId == node.id && (isRelay(node) || edge.inputIndex == inputIndex)

        fun createStack(id: ResourceLocation, like: Stack): Stack {
            val name = id.path.replace('_', ' ')
            return if (like.isFluid) Stack.fluid(id, name, like.amount, like.chance) else Stack.item(id, name, like.amount, like.chance)
        }

        fun copyOf(stacks: List<Stack>) = stacks.map { it.copy() }
        /** Prefers the rock the old ore was in, then plain stone. */
        fun closerRock(a: ResourceLocation, b: ResourceLocation, stone: String) = if (rockDistance(b, stone) < rockDistance(a, stone)) b else a

        fun rockDistance(id: ResourceLocation, stone: String): Int {
            val rock = Items.parse(id)!!.stone
            return when {
                rock == stone -> 0
                rock.isEmpty() -> 1
                else -> 2
            }
        }

        fun findOreInput(node: CoreModelNode, material: String) = node.inputs.indexOfFirst { isOre(it, material) }
        fun isOre(stack: Stack?, material: String) = oreOf(stack)?.material == material
        fun oreOf(stack: Stack?) = if (stack != null && stack.isItem) Items.parse(stack.id) else null
        /** Junctions pass an item on without changing it. */
        fun isRelay(node: CoreModelNode) = node.isJunction
        fun isPlainMachine(node: CoreModelNode?) = node != null && !isRelay(node) && !node.isModule
    }

    /**
     * Reads the material out of ore item names, so a line for one ore can be translated to another.
     * Only paths are compared: vanilla and GregTech items of the same material live in different namespaces.
     */
    object Items {
        const val ORE_SUFFIX = "_ore"
        /** Rocks an ore can sit in. Longest first, so "red_granite_" wins over "granite_". */
        val STONES = listOf("deepslate", "netherrack", "nether", "endstone", "end", "stone", "granite", "red_granite", "diorite", "andesite", "marble",
            "basalt", "blackstone", "tuff", "sand", "red_sand", "gravel", "moon", "mars", "mercury", "venus", "glacio").sortedByDescending { it.length }
        enum class Form { ORE, RAW, RAW_BLOCK, CRUSHED, PURIFIED, REFINED }
        /** stone: the rock around the ore, or empty. */
        data class OreItem(val form: Form, val material: String, val stone: String)
        /** The words that differ between an item and its counterpart of another material. */
        data class MaterialChange(val from: String, val to: String)

        /** Returns null when the item is not a stage of ore processing. */
        fun parse(id: ResourceLocation?): OreItem? {
            if (id == null) { return null }
            val path = id.path
            if (path.startsWith("raw_")) { return parseRaw(path.removePrefix("raw_")) }
            if (!path.endsWith(ORE_SUFFIX)) { return null }
            val name = path.removeSuffix(ORE_SUFFIX)
            if (name.startsWith("crushed_")) { return of(Form.CRUSHED, name.removePrefix("crushed_"), "") }
            if (name.startsWith("purified_")) { return of(Form.PURIFIED, name.removePrefix("purified_"), "") }
            if (name.startsWith("refined_")) { return of(Form.REFINED, name.removePrefix("refined_"), "") }
            // "nether" belongs to the material here, not to the rock.
            if (name == "nether_quartz") { return of(Form.ORE, name, "") }
            for (stone in STONES) { if (name.startsWith(stone + "_")) { return of(Form.ORE, name.substring(stone.length + 1), stone) } }
            return of(Form.ORE, name, "")
        }

        fun parseRaw(name: String): OreItem? {
            if (name.endsWith("_block")) { return of(Form.RAW_BLOCK, name.removeSuffix("_block"), "") }
            if (name.endsWith("_dust") || name.endsWith("_ingot")) { return null }
            return of(Form.RAW, name, "")
        }

        fun of(form: Form, material: String, stone: String) = if (material.isEmpty()) null else OreItem(form, material, stone)

        /**
         * Finds what was replaced between two names, e.g. "nickel" and "gold" for nickel_dust and gold_dust. Split drops trailing empty words, as Java's did.
         */
        fun changeBetween(from: ResourceLocation, to: ResourceLocation): MaterialChange {
            val fromOre = parse(from)
            val toOre = parse(to)
            if (fromOre != null && toOre != null) { return MaterialChange(fromOre.material, toOre.material) }
            val a = from.path.split("_").dropLastWhile { it.isEmpty() }
            val b = to.path.split("_").dropLastWhile { it.isEmpty() }
            val shortest = minOf(a.size, b.size)
            var end = 0
            while (end < shortest - 1 && a[a.size - 1 - end] == b[b.size - 1 - end]) { end++ }
            var start = 0
            while (start < shortest - 1 - end && a[start] == b[start]) { start++ }
            return MaterialChange(join(a, start, a.size - end), join(b, start, b.size - end))
        }

        fun join(words: List<String>, from: Int, to: Int) = words.subList(from, to).joinToString("_")
        fun mentions(id: ResourceLocation?, material: String) = id != null && material.isNotEmpty() && "_${id.path}_".contains("_${material}_")

        /** Swaps the material inside an item name. Only whole words count, so "tin" leaves "platinum" alone. */
        fun rename(path: String, change: MaterialChange): String {
            if (change.from.isEmpty()) { return path }
            val renamed = "_${path}_".replace("_${change.from}_", "_${change.to}_")
            return renamed.substring(1, renamed.length - 1)
        }
    }
}
