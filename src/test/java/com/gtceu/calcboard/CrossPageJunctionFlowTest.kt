package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Ports.CrossPageTarget
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Junctions linked across pages share the source's flow by priority or equally, find loops between pages, and keep their item when saved. */
class CrossPageJunctionFlowTest {
    fun junction(id: String, name: String): CoreModelNode {
        val node = CoreModelNode.create(rl("gtceu:junction"), name, 20.0, 0.0, CoreModelTypes.Voltage.LV)
        node.id = id
        node.setRole(CoreModelRoles.Junction())
        node.bindJunctionIngredient(CoreModelRecipe.Stack.item(rl("minecraft:oak_log"), "Oak Log", 1.0))
        return node
    }

    fun consumer(id: String, name: String, rate: Double): CoreModelNode {
        val node = CoreModelNode.create(rl("gtceu:consumer"), name, 20.0, 30.0, CoreModelTypes.Voltage.LV)
        node.id = id
        node.inputs.add(CoreModelRecipe.Stack.item(rl("minecraft:oak_log"), "Oak Log", rate))
        return node
    }

    /** A source junction on its own page, giving a fixed rate. */
    fun source(rate: Double, vararg targets: CrossPageTarget): Pair<CoreStoragePages.Page, CoreModelNode> {
        val page = CoreStoragePages.Page("page_a", "Supply", CoreModelGraph())
        val junction = junction("prod_junc", "Wood Out")
        junction.supplyMode = Supply.FIXED_RATE
        junction.externalSupplyRate = rate
        targets.forEach { junction.addExportTarget(it) }
        page.graph.addNode(junction)
        return page to junction
    }

    /** A page whose junction takes from the source and feeds one machine. */
    fun taker(pageId: String, junctionId: String, rate: Double): Pair<CoreStoragePages.Page, CoreModelNode> {
        val page = CoreStoragePages.Page(pageId, pageId, CoreModelGraph())
        val junction = junction(junctionId, "Wood In")
        junction.supplyMode = Supply.LINKED_JUNCTION
        junction.setLinkedSource("page_a", "prod_junc")
        val machine = consumer("mach_$pageId", "Machine", rate)
        page.graph.addNode(junction)
        page.graph.addNode(machine)
        page.graph.addConnection(CoreModelGraph.ConnectionEdge(junction.id, 0, machine.id, 0))
        return page to junction
    }

    /** Priority 2 is fed first, priority 1 gets the rest. */
    @Test
    fun multiPagePriorityCascade() {
        val (a, _) = source(100.0, CrossPageTarget("page_b", 2, 0.0), CrossPageTarget("page_c", 1, 0.0))
        val (b, consumerB) = taker("page_b", "cons_b", 60.0)
        val (c, consumerC) = taker("page_c", "cons_c", 60.0)
        val result = CoreSolverWorkspace.coordinate(listOf(a, b, c))
        assertFalse(result.circularPageIds.isNotEmpty())
        assertEquals(60.0, (result.allocatedRates["cons_b"] ?: 0.0), 0.001)
        assertEquals(40.0, (result.allocatedRates["cons_c"] ?: 0.0), 0.001)
        assertFalse(result.isStarved("cons_b"))
        assertTrue(result.isStarved("cons_c"))
        assertEquals(60.0, consumerB.externalSupplyRate, 0.001)
        assertEquals(40.0, consumerC.externalSupplyRate, 0.001)
    }

    @Test
    fun multiPageEqualSplit() {
        val (a, producer) = source(90.0, CrossPageTarget("page_b", 0, 0.0), CrossPageTarget("page_c", 0, 0.0))
        producer.junctionSplitMode = CoreModelTypes.SplitMode.EQUAL
        val result = CoreSolverWorkspace.coordinate(listOf(a, taker("page_b", "cons_b", 100.0).first, taker("page_c", "cons_c", 100.0).first))
        assertEquals(45.0, (result.allocatedRates["cons_b"] ?: 0.0), 0.001)
        assertEquals(45.0, (result.allocatedRates["cons_c"] ?: 0.0), 0.001)
    }

    /** Two pages taking from each other are a loop: both are marked and get nothing. */
    @Test
    fun circularDependencyDetection() {
        fun linked(page: String, id: String, fromPage: String, fromId: String): CoreStoragePages.Page {
            val p = CoreStoragePages.Page(page, page, CoreModelGraph())
            val j = junction(id, id)
            j.supplyMode = Supply.LINKED_JUNCTION
            j.setLinkedSource(fromPage, fromId)
            j.addExportTarget(CrossPageTarget(fromPage, 0, 0.0))
            p.graph.addNode(j)
            return p
        }
        val result = CoreSolverWorkspace.coordinate(listOf(linked("page_a", "junc_a", "page_b", "junc_b"), linked("page_b", "junc_b", "page_a", "junc_a")))
        assertTrue(result.circularPageIds.isNotEmpty())
        assertTrue(result.circularPageIds.containsAll(listOf("page_a", "page_b")))
        assertTrue(result.isCircular("junc_a"))
        assertTrue(result.isCircular("junc_b"))
        assertEquals(0.0, (result.allocatedRates["junc_a"] ?: 0.0), 0.001)
        assertEquals(0.0, (result.allocatedRates["junc_b"] ?: 0.0), 0.001)
    }

    /** The other page's share comes first (priority 2), and the wire on the source's own page gets only what is left. */
    @Test
    fun jointLocalAndCrossPageAllocation() {
        val (a, producer) = source(100.0, CrossPageTarget("page_b", 2, 0.0))
        val local = consumer("local_mach", "Local Machine", 50.0)
        a.graph.addNode(local)
        val localEdge = CoreModelGraph.ConnectionEdge(producer.id, 0, local.id, 0, 0.0, 1, 1.0)
        a.graph.addConnection(localEdge)
        val (b, consB) = taker("page_b", "cons_b", 80.0)
        val result = CoreSolverWorkspace.coordinate(listOf(a, b))
        assertEquals(80.0, (result.allocatedRates["cons_b"] ?: 0.0), 0.001)
        assertEquals(80.0, consB.allocatedInputRate, 0.001)
        assertEquals(20.0, CoreSolver.edgeFlow(a.graph, localEdge), 0.001)
    }

    /** A linked junction takes its source's item, and both keep it through saving and loading. */
    @Test
    fun crossPageJunctionIngredientPersistenceOnReload() {
        val (a, producer) = source(4.0)
        producer.bindJunctionIngredient(CoreModelRecipe.Stack.item(rl("minecraft:sand"), "Sand", 1.0))
        val (b, sync) = taker("page_b", "sync_junc", 2.0)
        CoreSolverWorkspace.coordinate(listOf(a, b))
        assertEquals("Sand", sync.junctionIngredient?.displayName)
        val loadedProd = CoreStorageNodes.deserialize(CoreStorageNodes.serialize(producer))!!
        val loadedSync = CoreStorageNodes.deserialize(CoreStorageNodes.serialize(sync))!!
        assertEquals("Sand", loadedProd.junctionIngredient?.displayName)
        assertEquals("Sand", loadedSync.junctionIngredient?.displayName)
        assertEquals(listOf("Sand"), loadedSync.inputs.map { it.displayName })
        assertEquals(listOf("Sand"), loadedSync.outputs.map { it.displayName })
    }
}
