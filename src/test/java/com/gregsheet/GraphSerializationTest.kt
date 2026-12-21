package com.gregsheet
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelNode.Anchoring
import com.gregsheet.core.CoreModelRecipe.Stack
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Saving and loading pages, modules, All-Page Totals, and the one-time spread of old layouts. */
class GraphSerializationTest {
    @Test
    fun saveAndLoadGraphNBT() {
        val graph = CoreModelGraph()
        val node1 = graph.machine("Machine A", 100.0, listOf(item("minecraft:iron_ingot", 2.0)), listOf(fluid("gtceu:molten_iron", 288.0)), 2.5)
        node1.targetTier = Voltage.HV
        node1.overclockMode = Overclock.PERFECT
        node1.parallel = 4
        node1.anchoring = Anchoring.ANCHOR
        val node2 = graph.machine("Machine B", 80.0, listOf(fluid("gtceu:molten_iron", 144.0)), tier = Voltage.MV)
        graph.addConnection(node1.id, 0, node2.id, 0)
        val tag = graph.serializeNBT()
        val loaded = CoreModelGraph.deserializeNBT(tag)
        assertEquals(2, loaded.nodes.size)
        assertEquals(1, loaded.connections.size)
        val l1 = loaded.findNodeById(node1.id)!!
        assertEquals(2.5, l1.machineCount, 0.001)
        assertEquals(listOf<Any?>(Voltage.HV, Overclock.PERFECT, 4, Anchoring.ANCHOR, 1, 1), listOf<Any?>(l1.targetTier, l1.overclockMode, l1.parallel, l1.anchoring, l1.inputs.size, l1.outputs.size))
        val page = CoreStoragePages.Page("Moved").apply {
            panX = 120.0
            panY = 80.0
            zoom = 1.5
        }
        assertEquals(listOf(120.0, 80.0, 1.5), CoreStoragePages.Page.deserializeNBT(page.serializeNBT()).let { listOf(it.panX, it.panY, it.zoom) })
    }

    @Test
    fun serializationCompactPayloadAndFidelity() {
        val graph = CoreModelGraph()
        val macerator = CoreModelNode.create("Macerator", 100.0, 30.0, Voltage.LV)
        macerator.recipeCategoryId = rl("gtceu:macerator")
        macerator.addInput(item("minecraft:iron_ore", 1.0))
        macerator.addOutput(item("gtceu:crushed_iron_ore", 2.0))
        graph.addNode(macerator)
        val furnace = CoreModelNode.create("Furnace", 200.0, 120.0, Voltage.MV)
        furnace.recipeCategoryId = rl("gtceu:electric_blast_furnace")
        furnace.setMultiblock(Build.MULTIBLOCK)
        furnace.parallel = 8
        furnace.addInput(item("gtceu:crushed_iron_ore", 2.0))
        furnace.addOutput(item("minecraft:iron_ingot", 2.0))
        graph.addNode(furnace)
        graph.addConnection(macerator.id, 0, furnace.id, 0)
        val imported = CoreModelGraph.deserializeNBT(graph.serializeNBT())
        val m = imported.nodes[0]
        assertEquals(listOf<Any?>("Macerator", Voltage.LV, Voltage.LV, 1.0, 1, false), listOf<Any?>(m.name, m.recipeTier, m.targetTier, m.machineCount, m.parallel, m.isMultiblock))
        val f = imported.nodes[1]
        assertEquals(listOf<Any?>("Furnace", Voltage.MV, 8, true), listOf<Any?>(f.name, f.recipeTier, f.parallel, f.isMultiblock))
    }

    /** A Greenhouse's two stacks of 64 logs become one slot: both wires end up as one, the sapling's wire moves along. A Macerator keeps its slots. */
    @Test
    fun doubleOutputsMergeAndKeepTheirWires() {
        val graph = CoreModelGraph()
        val logs = { item("minecraft:oak_log", 64.0) }
        val greenhouse = graph.machine("Greenhouse", 640.0, outs = listOf(logs(), logs(), item("minecraft:apple", 8.0), item("minecraft:oak_sapling", 4.0)))
        val oven = graph.machine("Oven", 640.0, listOf(item("minecraft:oak_log", 16.0)))
        val compressor = graph.machine("Compressor", 300.0, listOf(item("minecraft:oak_sapling", 8.0)))
        val macerator = graph.machine("Macerator", 200.0, outs = listOf(logs(), logs()))
        macerator.recipeCategoryId = rl("gtceu:macerator")
        greenhouse.setOutputPortVoided(2, Toggle.ON)
        graph.addConnection(greenhouse.id, 0, oven.id, 0)
        graph.addConnection(greenhouse.id, 1, oven.id, 0)
        graph.addConnection(greenhouse.id, 3, compressor.id, 0)
        assertEquals(Toggle.ON, graph.mergeDoubleOutputs())
        assertEquals(listOf(128.0, 8.0, 4.0), greenhouse.outputs.map { it.amount })
        assertEquals(setOf(1), greenhouse.voidedOutputs)
        assertEquals(listOf(0 to oven.id, 2 to compressor.id), graph.connections.map { it.outputIndex to it.toNodeId })
        assertEquals(2, macerator.outputs.size)
        assertEquals(Toggle.OFF, graph.mergeDoubleOutputs())
        val loaded = CoreModelGraph.deserializeNBT(graph.serializeNBT())
        assertEquals(listOf(128.0, 8.0, 4.0), loaded.named("Greenhouse").outputs.map { it.amount })
    }

    /** Refreshing a module's card, saving and loading it never adds slots; a card saved with doubled slots is repaired. */
    @Test
    fun moduleSlotsStaySingle() {
        val graph = CoreModelGraph()
        graph.machine("Plant", 100.0, listOf(item("minecraft:sand", 1.0)), listOf(item("minecraft:dirt", 1.0), item("minecraft:clay", 1.0)), 1.0)
        var module = graph.groupIntoModule("Line")!!
        val page = module.subGraph!!
        module.voidedOutputs.add(module.outputs.indexOfFirst { it.id == rl("minecraft:clay") })
        repeat(3) {
            CoreSolverModules.syncModulePortsFromSubGraph(module, page)
            module = CoreModelNode.deserializeNBT(module.serializeNBT())!!
            module.syncProjectedPorts()
        }
        assertEquals(listOf(1, 2), listOf(module.inputs.size, module.outputs.size))
        assertEquals(listOf(rl("minecraft:clay")), module.voidedOutputs.map { module.outputs[it].id })
        module.outputs.toList().forEach { module.addOutput(it.copy()) }
        assertTrue(CoreSolverModules.pointsAtMissingNodes(module, page))
        CoreSolverModules.syncModulePortsFromSubGraph(module, page)
        module.syncProjectedPorts()
        assertEquals(2, module.outputs.size)
    }

    /** A module without a card is named after what it makes when its page is left, also after saving, until a name is typed. */
    @Test
    fun moduleWithoutCardNamesItself() {
        CoreStorage.PageRegistry.addModuleSubPage("cardless", "New Module", CoreModelGraph(), null, null)
        val page = CoreStorage.PageRegistry.resolvePage("cardless")!!
        try {
            page.naming = CoreModelNode.Naming.AUTO
            CoreSolverModules.syncParentModule(page)
            assertEquals("New Module", page.name)
            page.graph.machine("Plant", 100.0, listOf(item("minecraft:sand", 1.0)), listOf(item("minecraft:dirt", 1.0)), 1.0)
            CoreSolverModules.syncParentModule(page)
            assertEquals(CoreSolverModules.autoName(CoreSolverModules.card(page)), page.name)
            assertTrue(page.name != "New Module")
            assertEquals(CoreModelNode.Naming.AUTO, CoreStoragePages.Page.deserializeNBT(page.serializeNBT()).naming)
            CoreSolverModules.rename(page, "Mine")
            CoreSolverModules.syncParentModule(page)
            assertEquals(listOf("Mine", "Mine"), listOf(page.name, CoreSolverModules.card(page).name))
        } finally { CoreStorage.pageManager.removePage(page) }
    }

    /** A module is named after the end of its line, not a side product, unless one is picked; the pick is saved. */
    @Test
    fun moduleMainProduct() {
        val graph = CoreModelGraph()
        val oven = graph.machine("Oven", 100.0, listOf(item("minecraft:oak_log", 1.0)), listOf(item("minecraft:charcoal", 5.0), fluid("gtceu:wood_tar", 100.0)), 1.0)
        val still = graph.machine("Still", 100.0, listOf(fluid("gtceu:wood_tar", 100.0)), listOf(fluid("gtceu:benzene", 40.0)), 1.0)
        graph.addConnection(oven.id, 1, still.id, 0)
        CoreStorage.PageRegistry.addModuleSubPage("mainslot", "Line", graph, null, null)
        val page = CoreStorage.PageRegistry.resolvePage("mainslot")!!
        try {
            val card = CoreSolverModules.card(page)
            fun main() = CoreSolverModules.main(card, Side.OUTPUT)!!.id
            assertEquals(rl("gtceu:benzene"), main())
            page.mainOutput = rl("minecraft:charcoal")
            assertEquals(rl("minecraft:charcoal"), main())
            assertEquals(page.mainOutput, CoreStoragePages.Page.deserializeNBT(page.serializeNBT()).mainOutput)
            page.mainOutput = rl("minecraft:gone")
            assertEquals(rl("gtceu:benzene"), main())
        } finally { CoreStorage.pageManager.removePage(page) }
    }

    @Test
    fun groupIntoModuleAndExpand() {
        val graph = CoreModelGraph()
        val a = graph.machine("Plant A", 100.0, listOf(Stack.fluid(rl("gtceu:sulfur_trioxide"), "Sulfur Trioxide", 1000.0)), listOf(fluid("gtceu:diluted_sulfuric_acid", 1000.0)), 2.0)
        val b = graph.machine("Plant B", 100.0, listOf(fluid("gtceu:diluted_sulfuric_acid", 1000.0)), listOf(Stack.fluid(rl("gtceu:sulfuric_acid"), "Sulfuric Acid", 1000.0)), 2.0)
        a.setPos(100.0, 100.0)
        b.setPos(300.0, 100.0)
        graph.addConnection(a.id, 0, b.id, 0)
        val module = graph.groupIntoModule("Sulfuric Acid Line")!!
        assertTrue(module.isModule)
        assertEquals(1, graph.nodes.size)
        assertEquals(4, module.containedMachineCount)
        assertEquals(listOf("Sulfur Trioxide"), module.inputs.map { it.displayName })
        assertEquals(listOf("Sulfuric Acid"), module.outputs.map { it.displayName })
        assertEquals(2, CoreSolverModules.expandModule(graph, module)!!.size)
        assertEquals(2, graph.nodes.size)
        assertEquals(1, graph.connections.size)
    }

    @Test
    fun multiPagePresetSerialization() {
        for ((page, machine) in listOf("Sulfuric Acid Line" to "Distillation", "Polyethylene Line" to "Polymerization")) {
            val p = CoreStoragePages.Page.createDefault(page)
            p.graph.addNode(CoreModelNode.create(machine, 100.0, 120.0, Voltage.MV))
            val loaded = CoreStoragePages.Page.deserializeNBT(p.serializeNBT())!!
            assertEquals(page, loaded.name)
            assertEquals(listOf(machine), loaded.graph.nodes.map { it.name })
        }
    }

    /** All-Page Totals add up what pages make and use, and their power. */
    @Test
    fun globalBalanceMultiPageMaterialAndPowerAggregation() {
        val ethylene = fluid("gtceu:ethylene", 500.0)
        val polyethylene = item("gtceu:polyethylene_plate", 100.0)
        val refinery = CoreStoragePages.Page.createDefault("Oil Refinery")
        val cracker = CoreModelNode.create("Steam Cracker", 20.0, 2000.0, Voltage.HV)
        cracker.addOutput(ethylene)
        refinery.graph.addNode(cracker)
        val plastics = CoreStoragePages.Page.createDefault("Plastics Plant")
        val poly = CoreModelNode.create("Polymerizer", 20.0, 5000.0, Voltage.EV)
        poly.addInput(fluid("gtceu:ethylene", 300.0))
        poly.addOutput(polyethylene)
        plastics.graph.addNode(poly)
        val power = CoreStoragePages.Page.createDefault("Turbine Power Station")
        val turbine = CoreModelNode.create("Large Gas Turbine", 20.0, 30000.0, Voltage.EV)
        turbine.setMultiblock(Build.MULTIBLOCK)
        turbine.setGenerator(PowerFlow.GENERATOR)
        power.graph.addNode(turbine)
        val summary = CoreSolverSummary.Global.compute(listOf(refinery, plastics, power))
        assertEquals(3, summary.totalMachineCount)
        assertEquals(Voltage.EV, summary.highestVoltageTier)
        assertEquals(30000.0, summary.totalGeneratedEUt, 0.001)
        assertEquals(7000.0, summary.totalConsumedEUt, 0.001)
        assertEquals(-23000.0, summary.netEUt, 0.001)
        assertEquals(23000.0, summary.totalGeneratedEUt - summary.totalConsumedEUt, 0.001)
        assertEquals(200.0, summary.netOutputs[ethylene]!!, 0.001)
        assertFalse(summary.rawInputs.containsKey(ethylene))
        assertEquals(100.0, summary.netOutputs[polyethylene]!!, 0.001)
        assertEquals(2, summary.getContributionsFor(ethylene).size)
    }

    /** A page saved for the old 120-wide cards is spread out once when read, round its top left. */
    @Test
    fun oldLayoutIsSpreadOnce() {
        val graph = CoreModelGraph()
        val a = graph.machine("Machine A", 20.0)
        val b = graph.machine("Machine B", 20.0)
        a.setPos(100.0, 50.0)
        b.setPos(260.0, 150.0)
        val tag = graph.serializeNBT()
        tag.remove("layoutVersion")
        val loaded = CoreModelGraph.deserializeNBT(tag)
        val la = loaded.findNodeById(a.id)!!
        val lb = loaded.findNodeById(b.id)!!
        assertEquals(listOf(100.0, 50.0, 100 + 160 * 2.5, 50 + 100 * 1.4), listOf(la.posX, la.posY, lb.posX, lb.posY))
        val again = CoreModelGraph.deserializeNBT(loaded.serializeNBT()).findNodeById(b.id)!!
        assertEquals(listOf(lb.posX, lb.posY), listOf(again.posX, again.posY))
    }
}
