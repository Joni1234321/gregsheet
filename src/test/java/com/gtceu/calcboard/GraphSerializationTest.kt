package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Saving and loading pages and blueprints, modules, All-Page Totals, and the one-time spread of old layouts. */
class GraphSerializationTest {
    @Test
    fun saveAndLoadGraphNBT() {
        val graph = CoreModelGraph()
        val node1 = graph.machine("Machine A", 100.0, listOf(item("minecraft:iron_ingot", 2.0)), listOf(fluid("gtceu:molten_iron", 288.0)), 2.5)
        node1.targetTier = Voltage.HV
        node1.overclockMode = CoreModelTypes.Overclock.PERFECT
        node1.parallel = 4
        val node2 = graph.machine("Machine B", 80.0, listOf(fluid("gtceu:molten_iron", 144.0)), tier = Voltage.MV)
        graph.addConnection(node1.id, 0, node2.id, 0)
        val tag = graph.serializeNBT(120.0, 80.0, 1.5)
        val loaded = CoreModelGraph.deserializeNBT(tag)
        assertEquals(2, loaded.nodes.size)
        assertEquals(1, loaded.connections.size)
        val l1 = loaded.findNodeById(node1.id)!!
        assertEquals(2.5, l1.machineCount, 0.001)
        assertEquals(listOf<Any?>(Voltage.HV, CoreModelTypes.Overclock.PERFECT, 4, 1, 1), listOf<Any?>(l1.targetTier, l1.overclockMode, l1.parallel, l1.inputs.size, l1.outputs.size))
        assertEquals(listOf(120.0, 80.0, 1.5), listOf(tag.getDouble("panX"), tag.getDouble("panY"), tag.getDouble("zoom")))
    }

    /** A crusher and a furnace, wired. */
    fun line(): Pair<CoreModelGraph, CoreModelNode> {
        val graph = CoreModelGraph()
        val macerator = graph.machine("Macerator", 100.0, listOf(item("minecraft:iron_ore", 1.0)), listOf(item("gtceu:crushed_iron_ore", 2.0)))
        val furnace = graph.machine("Electric Furnace", 60.0, listOf(item("gtceu:crushed_iron_ore", 1.0)), listOf(item("minecraft:iron_ingot", 1.0)))
        graph.addConnection(macerator.id, 0, furnace.id, 0)
        return graph to furnace
    }

    /** Exports to a blueprint code and imports it, with the view; returns the imported page. */
    fun roundTrip(graph: CoreModelGraph, x: Double, y: Double, zoom: Double): CoreModelGraph {
        val code = CoreStorageBlueprints.Codec.exportToString(graph, x, y, zoom)!!
        assertTrue(code.startsWith("GTBOARD:") && code.length > 20)
        val viewport = DoubleArray(3)
        val imported = CoreStorageBlueprints.Codec.importFromString(code, viewport)!!
        assertEquals(listOf(x, y, zoom), viewport.toList())
        assertEquals(2, imported.nodes.size)
        assertEquals(1, imported.connections.size)
        return imported
    }

    @Test
    fun blueprintExportAndImportRoundTrip() {
        val (graph, _) = line()
        val macerator = graph.nodes[0]
        macerator.machineCount = 3.5
        macerator.anchoring = Anchoring.ANCHOR
        val loaded = roundTrip(graph, 120.0, 80.0, 1.25).nodes[0]
        assertEquals("Macerator", loaded.name)
        assertEquals(3.5, loaded.machineCount, 0.001)
        assertEquals(Anchoring.ANCHOR, loaded.anchoring)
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
        val imported = roundTrip(graph, 100.0, 200.0, 1.25)
        val m = imported.nodes[0]
        assertEquals(listOf<Any?>("Macerator", Voltage.LV, Voltage.LV, 1.0, 1, false), listOf<Any?>(m.name, m.recipeTier, m.targetTier, m.machineCount, m.parallel, m.isMultiblock))
        val f = imported.nodes[1]
        assertEquals(listOf<Any?>("Furnace", Voltage.MV, 8, true), listOf<Any?>(f.name, f.recipeTier, f.parallel, f.isMultiblock))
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
        assertTrue(CoreSolverModules.expandModule(graph, module))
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
        assertEquals(23000.0, summary.netPower, 0.001)
        assertTrue(summary.isPowerSurplus)
        assertFalse(summary.isPowerDeficit)
        assertEquals(200.0, summary.netOutputs[ethylene]!!, 0.001)
        assertFalse(summary.rawInputs.containsKey(ethylene))
        assertEquals(100.0, summary.netOutputs[polyethylene]!!, 0.001)
        assertEquals(2, summary.getContributionsFor(ethylene).size)
    }

    /** A page saved for the old 120-wide cards is spread out once when read, round its top left, and its Box is fitted round the machine it held. */
    @Test
    fun oldLayoutIsSpreadOnce() {
        val graph = CoreModelGraph()
        val a = graph.machine("Machine A", 20.0)
        val b = graph.machine("Machine B", 20.0)
        a.setPos(100.0, 50.0)
        b.setPos(260.0, 150.0)
        graph.addBox(CoreModelBox("box", "Box", 0, 220.0, 120.0, 200.0, 120.0))
        val tag = graph.serializeNBT()
        tag.remove("layoutVersion")
        val loaded = CoreModelGraph.deserializeNBT(tag)
        val la = loaded.findNodeById(a.id)!!
        val lb = loaded.findNodeById(b.id)!!
        assertEquals(listOf(100.0, 50.0, 100 + 160 * 2.5, 50 + 100 * 1.4), listOf(la.posX, la.posY, lb.posX, lb.posY))
        val box = loaded.findBoxById("box")!!
        assertTrue(box.posX < lb.posX && box.posX + box.width > lb.posX + lb.cardWidth && box.posY < lb.posY && box.posY + box.height > lb.posY + lb.displayHeight)
        assertFalse(box.posX < la.posX + la.cardWidth && box.posY < la.posY + la.displayHeight)
        val again = CoreModelGraph.deserializeNBT(loaded.serializeNBT()).findNodeById(b.id)!!
        assertEquals(listOf(lb.posX, lb.posY), listOf(again.posX, again.posY))
    }
}
