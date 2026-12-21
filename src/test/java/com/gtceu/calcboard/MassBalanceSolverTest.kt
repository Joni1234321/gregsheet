package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreSolverBalance.Counts
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** A closed sulfuric acid loop balances to exact ratios. */
class MassBalanceSolverTest {
    @Test
    fun closedLoopSulfuricAcid() {
        val graph = CoreModelGraph()
        // A: 2 SO2 + 1 O2 -> 2 SO3, one cycle a second
        val nodeA = CoreModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Oxidizer", 20.0, 30.0, CoreModelTypes.Voltage.ULV)
        nodeA.inputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_dioxide"), "SO2", 2000.0))
        nodeA.inputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "O2", 1000.0))
        nodeA.outputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_trioxide"), "SO3", 2000.0))
        // B: 1 SO3 + 1 H2O -> 1 H2SO4, and half the SO2 back
        val nodeB = CoreModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Hydrator", 20.0, 30.0, CoreModelTypes.Voltage.ULV)
        nodeB.inputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_trioxide"), "SO3", 2000.0))
        nodeB.inputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0))
        nodeB.outputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "H2SO4", 1000.0))
        nodeB.outputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_dioxide"), "SO2 Recycle", 1000.0))
        graph.addNode(nodeA)
        graph.addNode(nodeB)
        graph.addConnection(CoreModelGraph.ConnectionEdge(nodeA.id, 0, nodeB.id, 0))
        graph.addConnection(CoreModelGraph.ConnectionEdge(nodeB.id, 1, nodeA.id, 0))
        assertTrue(CoreSolver.loops(graph).isNotEmpty())
        nodeB.machineCount = 2.0
        CoreSolverBalance.balanceFromAnchor(graph, nodeB, Counts.FRACTIONAL)
        // B (2 machines) takes 4000 SO3/s, so A runs 2 machines.
        assertEquals(2.0, nodeB.machineCount, 0.01)
        assertEquals(2.0, nodeA.machineCount, 0.01)
    }
}
