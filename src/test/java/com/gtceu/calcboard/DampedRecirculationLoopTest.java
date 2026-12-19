package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class DampedRecirculationLoopTest {

    private CoreModelGraph createBromineDampedLoop(double extFeedRate) {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode extractor = CoreModelNode.create("Acid Extractor", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        extractor.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:acid"), "Acid", 133.5, 1.0));
        extractor.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:rich_slurry"), "Rich Slurry", 133.5, 1.0));
        extractor.setMachineCount(1.0);
        graph.addNode(extractor);

        CoreModelNode separator = CoreModelNode.create("Slurry Separator", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        separator.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:rich_slurry"), "Rich Slurry", 133.5, 1.0));
        separator.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:acid"), "Acid", 89.0, 1.0));
        separator.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bromine"), "Bromine", 44.5, 1.0));
        separator.setMachineCount(1.0);
        graph.addNode(separator);

        graph.addConnection(extractor.getId(), 0, separator.getId(), 0);
        graph.addConnection(separator.getId(), 0, extractor.getId(), 0);

        if (extFeedRate > 0.0) {
            CoreModelNode feed = CoreModelNode.create("External Acid Source", 20.0, 30.0, CoreModelTypes.Voltage.LV);
            feed.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:acid"), "Acid", extFeedRate, 1.0));
            feed.setMachineCount(1.0);
            graph.addNode(feed);
            graph.addConnection(feed.getId(), 0, extractor.getId(), 0);
        }

        return graph;
    }

    @Test
    @DisplayName("US-1: Damped recirculation loop converges analytically to steady-state efficiency")
    public void testClosedFormAnalyticalConvergence() {
        CoreModelGraph graph = createBromineDampedLoop(10.0);

        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        CoreModelNode extractor = graph.getNodes().stream().filter(n -> n.getName().contains("Extractor")).findFirst().orElseThrow();
        CoreModelNode separator = graph.getNodes().stream().filter(n -> n.getName().contains("Separator")).findFirst().orElseThrow();

        double expectedEff = 30.0 / 133.5;

        Assertions.assertEquals(expectedEff, effMap.get(extractor.getId()), 0.005);
        Assertions.assertEquals(expectedEff, effMap.get(separator.getId()), 0.005);
    }

    @Test
    @DisplayName("US-3: One-click scaling resizes loop machines to steady-state capacity")
    public void testScaleLoopToSteadyState() {
        CoreModelGraph graph = createBromineDampedLoop(10.0);
        graph.computeNodeEfficiencies();

        CoreModelNode extractor = graph.getNodes().stream().filter(n -> n.getName().contains("Extractor")).findFirst().orElseThrow();
        CoreModelNode separator = graph.getNodes().stream().filter(n -> n.getName().contains("Separator")).findFirst().orElseThrow();

        int changed = CoreSolverLinear.Matrix.scaleLoopToSteadyState(graph, extractor.getId());
        Assertions.assertEquals(2, changed);

        double expectedScaledCount = Math.round(1.0 * (30.0 / 133.5) * 1000.0) / 1000.0;
        Assertions.assertEquals(expectedScaledCount, extractor.getMachineCount(), 0.001);
        Assertions.assertEquals(expectedScaledCount, separator.getMachineCount(), 0.001);

        Map<String, Double> newEffMap = graph.computeNodeEfficiencies();
        Assertions.assertEquals(1.0, newEffMap.get(extractor.getId()), 0.01);
        Assertions.assertEquals(1.0, newEffMap.get(separator.getId()), 0.01);

        CoreSolver.PortFlowStats scaledStats = graph.getInputPortStats(extractor, 0);
        Assertions.assertTrue(scaledStats.isBalanced());
        Assertions.assertFalse(scaledStats.isSteadyStateRecirculating());
    }

    private CoreModelGraph createThreeMachineLoop(double extFeedRate) {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode topMachine = CoreModelNode.create("Top Machine", 5.0, 30.0, CoreModelTypes.Voltage.LV);
        topMachine.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:light_brown"), "Light Brown", 1000.0, 1.0));
        topMachine.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:brown"), "Brown", 1000.0, 1.0));
        topMachine.setMachineCount(1.0);
        graph.addNode(topMachine);

        CoreModelNode bottomLeftMachine = CoreModelNode.create("Bottom Left Machine", 2.0, 30.0, CoreModelTypes.Voltage.LV);
        bottomLeftMachine.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:brown"), "Brown", 2000.0, 1.0));
        bottomLeftMachine.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:yellow"), "Yellow", 2000.0, 1.0));
        bottomLeftMachine.setMachineCount(1.0);
        graph.addNode(bottomLeftMachine);

        CoreModelNode bottomRightMachine = CoreModelNode.create("Bottom Right Machine", 2.0, 30.0, CoreModelTypes.Voltage.LV);
        bottomRightMachine.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:yellow"), "Yellow", 3000.0, 1.0));
        bottomRightMachine.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:light_brown"), "Light Brown", 2000.0, 1.0));
        bottomRightMachine.setMachineCount(1.0);
        graph.addNode(bottomRightMachine);

        graph.addConnection(topMachine.getId(), 0, bottomLeftMachine.getId(), 0);
        graph.addConnection(bottomLeftMachine.getId(), 0, bottomRightMachine.getId(), 0);
        graph.addConnection(bottomRightMachine.getId(), 0, topMachine.getId(), 0);

        if (extFeedRate > 0.0) {
            CoreModelNode feed = CoreModelNode.create("External Light Brown Source", 20.0, 30.0, CoreModelTypes.Voltage.LV);
            feed.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:light_brown"), "Light Brown", extFeedRate, 1.0));
            feed.setMachineCount(1.0);
            graph.addNode(feed);
            graph.addConnection(feed.getId(), 0, topMachine.getId(), 0);
        }

        return graph;
    }

    @Test
    @DisplayName("Regression: Three-machine multi-resource damped loop without feed converges to 0% and flags unfed")
    public void testThreeMachineDampedLoopWithoutFeedExtinguishes() {
        CoreModelGraph graph = createThreeMachineLoop(0.0);
        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        CoreModelNode topMachine = graph.getNodes().stream().filter(n -> n.getName().equals("Top Machine")).findFirst().orElseThrow();
        CoreModelNode bottomLeftMachine = graph.getNodes().stream().filter(n -> n.getName().equals("Bottom Left Machine")).findFirst().orElseThrow();
        CoreModelNode bottomRightMachine = graph.getNodes().stream().filter(n -> n.getName().equals("Bottom Right Machine")).findFirst().orElseThrow();

        Assertions.assertEquals(0.0, effMap.get(topMachine.getId()), 0.001);
        Assertions.assertEquals(0.0, effMap.get(bottomLeftMachine.getId()), 0.001);
        Assertions.assertEquals(0.0, effMap.get(bottomRightMachine.getId()), 0.001);

        CoreSolver.PortFlowStats topStats = graph.getInputPortStats(topMachine, 0);
        Assertions.assertTrue(topStats.isUnfedDampedLoop());
        Assertions.assertFalse(topStats.isSteadyStateRecirculating());
        Assertions.assertTrue(topStats.isInputDeficit());

        CoreSolver.PortFlowStats bottomLeftStats = graph.getInputPortStats(bottomLeftMachine, 0);
        Assertions.assertTrue(bottomLeftStats.isUnfedDampedLoop());
        Assertions.assertFalse(bottomLeftStats.isSteadyStateRecirculating());
        Assertions.assertTrue(bottomLeftStats.isInputDeficit());

        CoreSolver.PortFlowStats bottomRightStats = graph.getInputPortStats(bottomRightMachine, 0);
        Assertions.assertTrue(bottomRightStats.isUnfedDampedLoop());
        Assertions.assertFalse(bottomRightStats.isSteadyStateRecirculating());
        Assertions.assertTrue(bottomRightStats.isInputDeficit());
    }

    @Test
    @DisplayName("Regression: Three-machine multi-resource damped loop with external feed reaches steady-state")
    public void testThreeMachineDampedLoopWithFeedReachesSteadyState() {
        double extFeed = 1000.0;
        CoreModelGraph graph = createThreeMachineLoop(extFeed);
        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        CoreModelNode topMachine = graph.getNodes().stream().filter(n -> n.getName().equals("Top Machine")).findFirst().orElseThrow();
        CoreModelNode bottomLeftMachine = graph.getNodes().stream().filter(n -> n.getName().equals("Bottom Left Machine")).findFirst().orElseThrow();
        CoreModelNode bottomRightMachine = graph.getNodes().stream().filter(n -> n.getName().equals("Bottom Right Machine")).findFirst().orElseThrow();

        Assertions.assertEquals(0.75, effMap.get(topMachine.getId()), 0.01);
        Assertions.assertEquals(0.15, effMap.get(bottomLeftMachine.getId()), 0.01);
        Assertions.assertEquals(0.10, effMap.get(bottomRightMachine.getId()), 0.01);

        CoreSolver.PortFlowStats topStats = graph.getInputPortStats(topMachine, 0);
        Assertions.assertTrue(topStats.isConnected());
        Assertions.assertFalse(topStats.isInputDeficit());
        Assertions.assertTrue(topStats.isSteadyStateRecirculating());
        Assertions.assertEquals(3000.0, topStats.connectedRate(), 1.0);
        Assertions.assertEquals(1000.0, topStats.externalSupplyRate(), 1.0);
        Assertions.assertEquals(2000.0, topStats.loopSupplyRate(), 1.0);
        Assertions.assertEquals(2.0 / 3.0, topStats.recirculationRatio(), 0.001);

        CoreSolver.PortFlowStats bottomLeftStats = graph.getInputPortStats(bottomLeftMachine, 0);
        Assertions.assertTrue(bottomLeftStats.isInputDeficit());
        Assertions.assertEquals(3000.0, bottomLeftStats.connectedRate(), 1.0);
        Assertions.assertEquals(20000.0, bottomLeftStats.requiredOrProducedRate(), 1.0);

        CoreSolver.PortFlowStats bottomRightStats = graph.getInputPortStats(bottomRightMachine, 0);
        Assertions.assertTrue(bottomRightStats.isInputDeficit());
        Assertions.assertEquals(3000.0, bottomRightStats.connectedRate(), 1.0);
        Assertions.assertEquals(30000.0, bottomRightStats.requiredOrProducedRate(), 1.0);

        CoreModelGraph fullFeedGraph = createThreeMachineLoop(4000.0 / 3.0);
        CoreModelNode fullTopMachine = fullFeedGraph.getNodes().stream().filter(n -> n.getName().equals("Top Machine")).findFirst().orElseThrow();
        CoreModelNode fullBottomLeft = fullFeedGraph.getNodes().stream().filter(n -> n.getName().equals("Bottom Left Machine")).findFirst().orElseThrow();
        CoreModelNode fullBottomRight = fullFeedGraph.getNodes().stream().filter(n -> n.getName().equals("Bottom Right Machine")).findFirst().orElseThrow();
        Map<String, Double> fullEffMap = fullFeedGraph.computeNodeEfficiencies();

        Assertions.assertEquals(1.0, fullEffMap.get(fullTopMachine.getId()), 0.01);
        Assertions.assertEquals(0.20, fullEffMap.get(fullBottomLeft.getId()), 0.01);
        Assertions.assertEquals(2.0 / 15.0, fullEffMap.get(fullBottomRight.getId()), 0.01);

        CoreSolver.PortFlowStats fullTopStats = fullFeedGraph.getInputPortStats(fullTopMachine, 0);
        Assertions.assertTrue(fullTopStats.isBalanced() || fullTopStats.isSteadyStateRecirculating());
        Assertions.assertFalse(fullTopStats.isInputDeficit());
    }
}

