package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class StoichiometricBatchViewTest {

    @Test
    public void testElectrolyzerToChemicalReactorStoichiometric1to1() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode electrolyzer = ApiModelNode.create("Electrolyzer", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        electrolyzer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0, 1.0));
        electrolyzer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        electrolyzer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen", 1000.0, 1.0));
        graph.addNode(electrolyzer);

        ApiModelNode reactor = ApiModelNode.create("Chemical Reactor", 30.0, 30.0, ApiModelTypes.Voltage.LV);
        reactor.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        reactor.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:chlorine"), "Chlorine", 1000.0, 1.0));
        reactor.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrochloric_acid"), "Hydrochloric Acid", 2000.0, 1.0));
        graph.addNode(reactor);

        graph.addConnection(electrolyzer.getId(), 0, reactor.getId(), 0);

        ApiSolver.PortFlowStats inStats = graph.getBatchInputPortStats(reactor, 0);
        Assertions.assertTrue(inStats.isConnected());
        Assertions.assertEquals(2000.0, inStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(2000.0, inStats.connectedRate(), 0.001);
        Assertions.assertTrue(inStats.isBalanced());
        Assertions.assertFalse(inStats.isInputDeficit());

        ApiSolver.PortFlowStats outStats = graph.getBatchOutputPortStats(electrolyzer, 0);
        Assertions.assertTrue(outStats.isConnected());
        Assertions.assertEquals(2000.0, outStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(2000.0, outStats.connectedRate(), 0.001);
        Assertions.assertTrue(outStats.isBalanced());
        Assertions.assertFalse(outStats.isOutputDeficit());
    }

    @Test
    public void testBatchPortSplitFanOut() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode electrolyzer = ApiModelNode.create("Electrolyzer", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        electrolyzer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0, 1.0));
        electrolyzer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        electrolyzer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen", 1000.0, 1.0));
        graph.addNode(electrolyzer);

        ApiModelNode reactorA = ApiModelNode.create("Reactor A", 30.0, 30.0, ApiModelTypes.Voltage.LV);
        reactorA.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        reactorA.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrochloric_acid"), "Hydrochloric Acid", 2000.0, 1.0));
        graph.addNode(reactorA);

        ApiModelNode reactorB = ApiModelNode.create("Reactor B", 30.0, 30.0, ApiModelTypes.Voltage.LV);
        reactorB.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        reactorB.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrochloric_acid"), "Hydrochloric Acid", 2000.0, 1.0));
        graph.addNode(reactorB);

        graph.addConnection(electrolyzer.getId(), 0, reactorA.getId(), 0);
        graph.addConnection(electrolyzer.getId(), 0, reactorB.getId(), 0);

        ApiSolver.PortFlowStats statsA = graph.getBatchInputPortStats(reactorA, 0);
        Assertions.assertTrue(statsA.isConnected());
        Assertions.assertEquals(2000.0, statsA.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(1000.0, statsA.connectedRate(), 0.001);
        Assertions.assertTrue(statsA.isInputDeficit());
        Assertions.assertFalse(statsA.isBalanced());

        ApiSolver.PortFlowStats statsB = graph.getBatchInputPortStats(reactorB, 0);
        Assertions.assertTrue(statsB.isConnected());
        Assertions.assertEquals(1000.0, statsB.connectedRate(), 0.001);
        Assertions.assertTrue(statsB.isInputDeficit());
    }

    @Test
    public void testBatchPortThroughReroute() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode electrolyzer = ApiModelNode.create("Electrolyzer", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        electrolyzer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0, 1.0));
        electrolyzer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        graph.addNode(electrolyzer);

        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        graph.addNode(reroute);

        ApiModelNode reactor = ApiModelNode.create("Reactor", 30.0, 30.0, ApiModelTypes.Voltage.LV);
        reactor.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        reactor.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrochloric_acid"), "Hydrochloric Acid", 2000.0, 1.0));
        graph.addNode(reactor);

        graph.addConnection(electrolyzer.getId(), 0, reroute.getId(), 0);
        graph.addConnection(reroute.getId(), 0, reactor.getId(), 0);

        ApiSolver.PortFlowStats reactorStats = graph.getBatchInputPortStats(reactor, 0);
        Assertions.assertTrue(reactorStats.isConnected());
        Assertions.assertEquals(2000.0, reactorStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(2000.0, reactorStats.connectedRate(), 0.001);
        Assertions.assertTrue(reactorStats.isBalanced());
    }

    @Test
    public void testBatchInputPortWithInfiniteSupplyJunction() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        reroute.setSupplyMode(com.gtceu.calcboard.ApiModelTypes.Supply.INFINITE);
        graph.addNode(reroute);

        ApiModelNode reactor = ApiModelNode.create("Reactor", 30.0, 30.0, ApiModelTypes.Voltage.LV);
        reactor.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        graph.addNode(reactor);

        graph.addConnection(reroute.getId(), 0, reactor.getId(), 0);

        ApiSolver.PortFlowStats reactorStats = graph.getBatchInputPortStats(reactor, 0);
        Assertions.assertTrue(reactorStats.isConnected());
        Assertions.assertEquals(2000.0, reactorStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(2000.0, reactorStats.connectedRate(), 0.001);
        Assertions.assertTrue(reactorStats.isBalanced());
        Assertions.assertFalse(reactorStats.isInputDeficit());
    }

    @Test
    public void testBatchInputPortWithFixedRateSupplyJunction() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        reroute.setSupplyMode(com.gtceu.calcboard.ApiModelTypes.Supply.FIXED_RATE);
        reroute.setExternalSupplyRate(2000.0);
        graph.addNode(reroute);

        ApiModelNode reactor = ApiModelNode.create("Reactor", 30.0, 30.0, ApiModelTypes.Voltage.LV);
        reactor.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        graph.addNode(reactor);

        graph.addConnection(reroute.getId(), 0, reactor.getId(), 0);

        ApiSolver.PortFlowStats reactorStats = graph.getBatchInputPortStats(reactor, 0);
        Assertions.assertTrue(reactorStats.isConnected());
        Assertions.assertEquals(2000.0, reactorStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(2000.0, reactorStats.connectedRate(), 0.001);
        Assertions.assertTrue(reactorStats.isBalanced());
        Assertions.assertFalse(reactorStats.isInputDeficit());
    }

    @Test
    public void testBatchInputPortWithRawInflowJunction() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        graph.addNode(reroute);

        ApiModelNode reactor = ApiModelNode.create("Reactor", 30.0, 30.0, ApiModelTypes.Voltage.LV);
        reactor.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0, 1.0));
        graph.addNode(reactor);

        graph.addConnection(reroute.getId(), 0, reactor.getId(), 0);

        ApiSolver.PortFlowStats reactorStats = graph.getBatchInputPortStats(reactor, 0);
        Assertions.assertTrue(reactorStats.isConnected());
        Assertions.assertEquals(2000.0, reactorStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(2000.0, reactorStats.connectedRate(), 0.001);
        Assertions.assertTrue(reactorStats.isBalanced());
        Assertions.assertFalse(reactorStats.isInputDeficit());
    }
}
