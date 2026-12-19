package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Set;

@ExtendWith(TestMinecraftBootstrap.class)
public class SelectionSummaryCalculationTest {

    @Test
    public void testSubsetPowerAndMachineCount() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode m1 = ApiModelNode.create("Macerator 1", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        m1.setMachineCount(1.0);
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create("Macerator 2", 20.0, 60.0, ApiModelTypes.Voltage.LV);
        m2.setMachineCount(1.0);
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create("Furnace 1", 20.0, 120.0, ApiModelTypes.Voltage.MV);
        m3.setMachineCount(1.0);
        graph.addNode(m3);

        ApiModelNode m4 = ApiModelNode.create("Furnace 2", 20.0, 240.0, ApiModelTypes.Voltage.MV);
        m4.setMachineCount(1.0);
        graph.addNode(m4);

        ApiSolverSummary.Balance fullSummary = graph.computeSummary();
        Assertions.assertEquals(450.0, fullSummary.totalEUt(), 0.001);
        Assertions.assertEquals(4, fullSummary.totalMachineCount());
        Assertions.assertEquals(ApiModelTypes.Voltage.MV, fullSummary.highestVoltageTier());

        ApiSolverSummary.Balance subsetSummary = ApiSolver.computeSubsetSummary(graph, Set.of(m1.getId(), m2.getId()));
        Assertions.assertEquals(90.0, subsetSummary.totalEUt(), 0.001);
        Assertions.assertEquals(90.0, subsetSummary.peakEUt(), 0.001);
        Assertions.assertEquals(2, subsetSummary.totalMachineCount());
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, subsetSummary.highestVoltageTier());
        Assertions.assertEquals(2, subsetSummary.machineBreakdown().size());
    }

    @Test
    public void testSubsetMaterialInternalBalance() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.Stack itemX = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_ore"), "Crushed Ore", 1, 1.0);
        ApiModelRecipe.Stack itemY = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:purified_ore"), "Purified Ore", 1, 1.0);

        ApiModelNode nodeA = ApiModelNode.create("Node A", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        nodeA.addOutput(itemX);
        nodeA.setMachineCount(1.0);
        graph.addNode(nodeA);

        ApiModelNode nodeB = ApiModelNode.create("Node B", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        nodeB.addInput(itemX);
        nodeB.addOutput(itemY);
        nodeB.setMachineCount(1.0);
        graph.addNode(nodeB);

        ApiModelNode nodeC = ApiModelNode.create("Node C", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        nodeC.addInput(itemY);
        nodeC.setMachineCount(1.0);
        graph.addNode(nodeC);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(nodeA.getId(), 0, nodeB.getId(), 0));
        graph.addConnection(new ApiModelGraph.ConnectionEdge(nodeB.getId(), 0, nodeC.getId(), 0));

        graph.computeSummary();

        ApiSolverSummary.Balance abSubset = ApiSolver.computeSubsetSummary(graph, Set.of(nodeA.getId(), nodeB.getId()));
        Assertions.assertEquals(60.0, abSubset.totalEUt(), 0.001);
        Assertions.assertTrue(abSubset.rawInputs().isEmpty());
        Assertions.assertEquals(1, abSubset.netOutputs().size());
        Assertions.assertTrue(abSubset.netOutputs().containsKey(itemY));

        ApiSolverSummary.Balance bcSubset = ApiSolver.computeSubsetSummary(graph, Set.of(nodeB.getId(), nodeC.getId()));
        Assertions.assertEquals(60.0, bcSubset.totalEUt(), 0.001);
        Assertions.assertEquals(1, bcSubset.rawInputs().size());
        Assertions.assertTrue(bcSubset.rawInputs().containsKey(itemX));
        Assertions.assertTrue(bcSubset.netOutputs().isEmpty());
    }

    @Test
    public void testEmptyOrFullSelectionFallback() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode n1 = ApiModelNode.create("Node 1", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        n1.setMachineCount(1.0);
        graph.addNode(n1);

        ApiModelNode n2 = ApiModelNode.create("Node 2", 20.0, 64.0, ApiModelTypes.Voltage.LV);
        n2.setMachineCount(1.0);
        graph.addNode(n2);

        ApiSolverSummary.Balance fullSummary = graph.computeSummary();

        ApiSolverSummary.Balance emptySubset = ApiSolver.computeSubsetSummary(graph, Set.of());
        Assertions.assertEquals(fullSummary.totalEUt(), emptySubset.totalEUt(), 0.001);
        Assertions.assertEquals(fullSummary.totalMachineCount(), emptySubset.totalMachineCount());

        ApiSolverSummary.Balance allSubset = ApiSolver.computeSubsetSummary(graph, Set.of(n1.getId(), n2.getId()));
        Assertions.assertEquals(fullSummary.totalEUt(), allSubset.totalEUt(), 0.001);
        Assertions.assertEquals(fullSummary.totalMachineCount(), allSubset.totalMachineCount());
    }
}
