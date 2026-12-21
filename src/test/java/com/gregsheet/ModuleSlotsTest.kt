package com.gregsheet
import com.gregsheet.core.*
import net.minecraft.nbt.*
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** A module's slots are its page's Overview: what it needs from outside comes in, what is left over goes out. */
class ModuleSlotsTest {
    /** Crusher makes dust and slag from ore; the press turns the dust into plates. */
    class Line(val graph: CoreModelGraph = CoreModelGraph()) {
        val crusher = machine(graph, "Crusher", listOf(item("minecraft:iron_ore", "Ore")), listOf(item("gtceu:iron_dust", "Dust"), item("gtceu:slag", "Slag")))
        val press = machine(graph, "Press", listOf(item("gtceu:iron_dust", "Dust")), listOf(item("gtceu:iron_plate", "Plate")))
        init { graph.addConnection(crusher.id, 0, press.id, 0) }
        fun group() = CoreSolverModules.groupIntoModule(graph, setOf(crusher.id, press.id), "Plates")!!
    }

    @Test
    fun slotsAreWhatThePageNeedsAndHasLeftOver() {
        val line = Line()
        val slagRate = line.crusher.getOutputSlotRate(1, RateBasis.NOMINAL)
        val oreRate = line.crusher.getInputSlotRate(0, RateBasis.NOMINAL)
        val module = line.group()
        assertEquals(listOf("iron_ore"), names(module.inputs))
        assertEquals(listOf("slag", "iron_plate"), names(module.outputs))
        assertEquals(oreRate, module.inputs[0].amount, 1e-6)
        assertEquals(slagRate, module.outputs[0].amount, 1e-6)
    }

    @Test
    fun voidedLeftoverIsNotASlot() {
        val line = Line()
        line.crusher.setOutputPortVoided(1, Toggle.ON)
        assertEquals(listOf("iron_plate"), names(line.group().outputs))
    }

    @Test
    fun wiresStayOnTheirItemWhenThePageChanges() {
        val line = Line()
        val module = line.group()
        val buyer = machine(line.graph, "Buyer", listOf(item("gtceu:iron_plate", "Plate")), listOf())
        line.graph.addConnection(module.id, 1, buyer.id, 0)
        // A new machine inside uses up the slag and makes bricks.
        val inside = module.subGraph!!
        val kiln = machine(inside, "Kiln", listOf(item("gtceu:slag", "Slag")), listOf(item("minecraft:brick", "Brick")))
        inside.addConnection(line.crusher.id, 1, kiln.id, 0)
        CoreSolverModules.syncModule(line.graph, module, inside)
        assertEquals(listOf("iron_plate", "brick"), names(module.outputs))
        val wire = line.graph.connections[0]
        assertEquals(1, line.graph.connections.size)
        assertEquals(0, wire.outputIndex)
        assertEquals(buyer.id, wire.toNodeId)
    }

    /** After a reload the card and its page are one graph again, so a machine added on the page counts in the parent's Overview. */
    @Test
    fun moduleCardSeesItsPageAfterReload() {
        val pages = CoreStorage.pageManager
        pages.resetToDefault()
        val parent = pages.activePage
        val module = Line(parent.graph).group()
        val saved = CompoundTag()
        pages.serializeNBT(saved)
        pages.deserializeNBT(saved)
        val board = pages.getPage(parent.id).orElseThrow().graph
        val page = pages.getPage(board.findNodeById(module.id)!!.subPageId).orElseThrow().graph
        machine(page, "Kiln", listOf(item("gtceu:slag", "Slag")), listOf(item("minecraft:brick", "Brick")))
        assertEquals(3, CoreSolverSummary.computeSummary(board).totalMachineCount)
    }

    /** 0.3 of a module with 8 crushers and a press needs 2.4 crushers, so 3, and a press; a second card of the module counts too. */
    @Test
    fun overviewCountsTheMachinesForTheCardsCount() {
        val line = Line()
        line.crusher.machineCount = 8.0
        val module = line.group()
        module.machineCount = 0.3
        assertEquals(mapOf("Crusher" to 3, "Press" to 1), CoreSolverSummary.computeSummary(line.graph).machineBreakdown)
        CoreStorageNodes.Clipboard.copyInto(line.graph, line.graph, 500.0, 0.0)
        assertEquals(mapOf("Crusher" to 6, "Press" to 2), CoreSolverSummary.computeSummary(line.graph).machineBreakdown)
    }

    /** Balance around 1/11 of a module, which holds 1 of its 11 crushers, keeps the count exact. */
    @Test
    fun balanceKeepsAModulesPartExact() {
        val line = Line()
        line.crusher.machineCount = 11.0
        line.press.machineCount = 11.0
        val module = line.group()
        val buyer = machine(line.graph, "Buyer", listOf(item("gtceu:iron_plate", "Plate")), listOf())
        line.graph.addConnection(module.id, module.outputs.indexOfFirst { it.id!!.path == "iron_plate" }, buyer.id, 0)
        buyer.machineCount = 5.0
        module.machineCount = 1 / 11.0
        CoreSolverBalance.balanceFromAnchor(line.graph, module, CoreSolverBalance.Counts.WHOLE)
        assertEquals(1 / 11.0, module.machineCount)
        assertEquals(1.0, buyer.machineCount)
    }

    /** Half a module that holds a kiln and 3 of a module with 8 crushers: the list goes on into the inner module, and its counts are for one outer module. */
    @Test
    fun listGoesIntoModulesInside() {
        val line = Line()
        line.crusher.machineCount = 8.0
        val inner = line.group()
        inner.machineCount = 3.0
        val kiln = machine(line.graph, "Kiln", listOf(item("gtceu:slag", "Slag")), listOf(item("minecraft:brick", "Brick")))
        val outer = CoreSolverModules.groupIntoModule(line.graph, setOf(inner.id, kiln.id), "Bricks")!!
        outer.machineCount = 0.5
        val list = CoreSolverModules.inside(outer)
        assertEquals(listOf("Kiln" to 1.0, inner.name to 3.0, "Crusher" to 24.0, "Press" to 3.0), list.map { it.name to it.count })
        assertEquals(listOf(0, 0, 1, 1), list.map { it.path.size })
        assertEquals(mapOf("Kiln" to 1, "Crusher" to 12, "Press" to 2), CoreSolverSummary.computeSummary(line.graph).machineBreakdown)
    }

    /** Oak Saplings left over feed a slot that takes any sapling: only the rest comes in from outside. */
    @Test
    fun leftoversFeedASlotForAnyKind() {
        val graph = CoreModelGraph()
        val mixed = item("minecraft:birch_sapling", "Birch Sapling").withAmount(3.0).apply { addAlternative(ResourceLocation.tryParse("minecraft:oak_sapling")) }
        val oven = machine(graph, "Oven", listOf(mixed), listOf(item("minecraft:charcoal", "Charcoal")))
        val greenhouse = machine(graph, "Greenhouse", listOf(), listOf(item("minecraft:oak_sapling", "Oak Sapling")))
        val taken = oven.getInputSlotRate(0, RateBasis.NOMINAL)
        val left = greenhouse.getOutputSlotRate(0, RateBasis.NOMINAL)
        val module = CoreSolverModules.groupIntoModule(graph, setOf(oven.id, greenhouse.id), "Charcoal")!!
        assertEquals(listOf("birch_sapling"), names(module.inputs))
        assertEquals(taken - left, module.inputs[0].amount, 1e-6)
        assertEquals(listOf("charcoal"), names(module.outputs))
        greenhouse.machineCount = 5.0
        CoreSolverModules.syncModule(graph, module, module.subGraph!!)
        assertEquals(listOf<String>(), names(module.inputs))
        assertEquals(setOf("charcoal", "oak_sapling"), names(module.outputs).toSet())
        assertEquals(5 * left - taken, module.outputs.first { it.id!!.path == "oak_sapling" }.amount, 1e-6)
    }

    /** Two of a module with a generator and a press, beside a crusher: what is made and used inside the module counts, not only what it has left over. */
    @Test
    fun powerMadeInsideAModuleCounts() {
        val line = Line()
        line.press.setGenerator(PowerFlow.GENERATOR)
        line.press.baseEUt = 100.0
        val maker = line.press.role.totalPower
        val user = line.crusher.role.totalPower
        line.group().machineCount = 2.0
        val lathe = machine(line.graph, "Lathe", listOf(item("minecraft:stick", "Stick")), listOf(item("gtceu:rod", "Rod")))
        val pool = CoreSolverSummary.powerPools(line.graph.nodes).first()
        assertEquals(2 * maker, pool.made, 1e-3)
        assertEquals(2 * user + lathe.role.totalPower, pool.used, 1e-3)
    }

    /** A module with an LV crusher and an HV generator, beside an MV lathe: the module counts at both of its tiers, and the tiers add up to the page. */
    @Test
    fun powerByTierLooksInsideModules() {
        val line = Line()
        line.press.setGenerator(PowerFlow.GENERATOR)
        line.press.baseEUt = 100.0
        line.press.targetTier = Voltage.HV
        val maker = line.press.role.totalPower
        val user = line.crusher.role.totalPower
        line.group().machineCount = 2.0
        assertEquals(listOf(Voltage.LV, Voltage.HV), CoreSolverSummary.powerByTier(line.graph.nodes).map { it.tier })
        val lathe = machine(line.graph, "Lathe", listOf(item("minecraft:stick", "Stick")), listOf(item("gtceu:rod", "Rod")))
        lathe.targetTier = Voltage.MV
        val tiers = CoreSolverSummary.powerByTier(line.graph.nodes).associate { it.tier to it.left }
        assertEquals(setOf(Voltage.LV, Voltage.MV, Voltage.HV), tiers.keys)
        assertEquals(-2 * user, tiers[Voltage.LV]!!, 1e-3)
        assertEquals(-lathe.role.totalPower, tiers[Voltage.MV]!!, 1e-3)
        // The crusher feeds a fifth of what the press takes at HV.
        assertEquals(2 * maker * 0.2, tiers[Voltage.HV]!!, 1e-3)
        assertEquals(CoreSolverSummary.powerPools(line.graph.nodes).first().left, tiers.values.sum(), 1e-3)
    }

    /** One in about three hours is slow, not nothing. */
    @Test
    fun verySlowLeftoversAreListed() {
        val graph = CoreModelGraph()
        val crusher = machine(graph, "Crusher", listOf(item("minecraft:iron_ore", "Ore").withAmount(0.005)),
            listOf(item("gtceu:slag", "Slag").withAmount(0.005)))
        crusher.setOutputPortVoided(0, Toggle.ON)
        crusher.machineCount = 0.01
        val summary = CoreSolverSummary.computeSummary(graph)
        assertTrue(crusher.getOutputSlotRate(0, RateBasis.NOMINAL) < EPS)
        assertEquals(listOf("slag"), names(summary.voidedOutputs.keys.toList()))
        assertEquals(listOf("iron_ore"), names(summary.rawInputs.keys.toList()))
    }

    @Test
    fun oldPinCardsAreDroppedOnLoad() {
        val graph = CoreModelGraph()
        val press = machine(graph, "Press", listOf(item("gtceu:iron_dust", "Dust")), listOf(item("gtceu:iron_plate", "Plate")))
        val tag = graph.serializeNBT()
        val pin = CompoundTag()
        pin.putString("id", "old-pin")
        pin.putString("name", "Dust")
        pin.putString("roleType", "BOUNDARY_PIN")
        tag.getList("nodes", Tag.TAG_COMPOUND.toInt()).add(pin)
        tag.put("connections", ListTag().apply { add(CoreModelGraph.ConnectionEdge("old-pin", 0, press.id, 0).serializeNBT()) })
        val loaded = CoreModelGraph.deserializeNBT(tag)
        assertEquals(1, loaded.nodes.size)
        assertTrue(loaded.connections.isEmpty())
    }

    companion object {
        fun item(id: String, name: String) = CoreModelRecipe.Stack.item(ResourceLocation.tryParse(id), name, 1.0)

        fun machine(graph: CoreModelGraph, name: String, ins: List<CoreModelRecipe.Stack>, outs: List<CoreModelRecipe.Stack>): CoreModelNode {
            val node = CoreModelNode.create(name, 20.0, 30.0, Voltage.LV)
            ins.forEach { node.addInput(it) }
            outs.forEach { node.addOutput(it) }
            graph.addNode(node)
            return node
        }

        fun names(stacks: List<CoreModelRecipe.Stack>) = stacks.map { it.id!!.path }
    }

    /** ×1 = 1 per second: the page makes 1 a second, the card keeps its rate through the change, a reload and undo. */
    @Test
    fun perSecondMakesACardsCountItsRate() {
        val pages = CoreStorage.pageManager
        pages.resetToDefault()
        val parent = pages.activePage
        val module = Line(parent.graph).group()
        module.machineCount = 3.0
        val page = module.dedicatedSubPage!!
        fun rate() = module.outputs[1].amount * module.machineCount
        val before = rate()
        val factor = CoreSolverModules.toOnePerSecond(page)!!
        val inside = page.graph.nodes.map { CoreHistory.ModifyProperty.machineCount(it.id, it.machineCount, it.machineCount * factor) }
        val step = CoreHistory.PerSecond(page.id, Toggle.ON, inside, mapOf(module.id to (3.0 to 3.0 / factor)))
        step.redo(parent.graph)
        assertEquals(1.0, CoreSolverModules.main(module, Side.OUTPUT)!!.amount, 1e-6)
        assertEquals(before, rate(), 1e-6)
        assertTrue(CoreSolverModules.keepPerSecond(page).isEmpty())
        page.note = "Goes round"
        assertEquals(Toggle.ON, CoreStoragePages.Page.deserializeNBT(page.serializeNBT()).perSecond)
        assertEquals("Goes round", CoreStoragePages.Page.deserializeNBT(page.serializeNBT()).note)
        step.undo(parent.graph)
        assertEquals(3.0, module.machineCount, 1e-9)
        assertEquals(before, rate(), 1e-6)
    }
}
