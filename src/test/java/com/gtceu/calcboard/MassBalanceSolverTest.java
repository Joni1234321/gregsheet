package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


/**
 * Verifies RFC-005: Closed-Loop Mass-Conservative Linear Solver, Cycle Detection, and Multi-port ETA.
 */
public class MassBalanceSolverTest {

    @Test
    @DisplayName("RFC-005: Closed-loop sulfuric acid feedback cycle solves exact stoichiometric ratios")
    void testMassBalanceSolverClosedLoopSulfuricAcid() {
        CoreModelGraph graph = new CoreModelGraph();

        // Node A: 2 SO2 + 1 O2 -> 2 SO3 (Duration: 20 ticks = 1 sec, CPS = 1.0)
        CoreModelNode nodeA = CoreModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Oxidizer", 20, 30, null);
        nodeA.getInputs().add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_dioxide"), "SO2", 2000.0));
        nodeA.getInputs().add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "O2", 1000.0));
        nodeA.getOutputs().add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_trioxide"), "SO3", 2000.0));

        // Node B: 1 SO3 + 1 H2O -> 1 H2SO4 (Duration: 20 ticks = 1 sec, CPS = 1.0)
        CoreModelNode nodeB = CoreModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Hydrator", 20, 30, null);
        nodeB.getInputs().add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_trioxide"), "SO3", 2000.0));
        nodeB.getInputs().add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));
        nodeB.getOutputs().add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "H2SO4", 1000.0));
        nodeB.getOutputs().add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_dioxide"), "SO2 Recycle", 1000.0)); // 50% SO2 feedback

        graph.addNode(nodeA);
        graph.addNode(nodeB);

        // Forward connection: Node A Output 0 (SO3) -> Node B Input 0 (SO3)
        graph.addConnection(new CoreModelGraph.ConnectionEdge(nodeA.getId(), 0, nodeB.getId(), 0));

        // Feedback connection: Node B Output 1 (SO2 Recycle) -> Node A Input 0 (SO2)
        graph.addConnection(new CoreModelGraph.ConnectionEdge(nodeB.getId(), 1, nodeA.getId(), 0));

        Assertions.assertTrue(CoreSolverTopology.Cycles.hasCycle(graph));

        // Solve with Node B as anchor = 2 machines
        nodeB.setMachineCount(2.0);
        CoreSolver.autoRatioFromAnchor(graph, nodeB, false);

        // Node B (2 machines) produces 2000 SO3/s -> Node A needs to produce 4000 SO3/s
        // Node A produces 2000 SO3/s per machine -> Node A should be 2.0 machines
        Assertions.assertEquals(2.0, nodeB.getMachineCount(), 0.01);
        Assertions.assertEquals(2.0, nodeA.getMachineCount(), 0.01);
    }
}
