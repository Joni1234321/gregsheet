package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class JunctionFixedDrainTest {

    @Test
    public void testFixedDrainSerializationAndProperties() {
        ApiModelNode junction = ApiModelNode.createReroute(100.0, 150.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        junction.setExternalDrainRate(65536.0);

        CompoundTag tag = junction.serializeNBT();
        ApiModelNode deserialized = ApiModelNode.deserializeNBT(tag);

        Assertions.assertTrue(deserialized.isReroute());
        Assertions.assertEquals(ApiModelTypes.Supply.FIXED_DRAIN, deserialized.getSupplyMode());
        Assertions.assertTrue(deserialized.isFixedDrain());
        Assertions.assertFalse(deserialized.isVoidSink());
        Assertions.assertFalse(deserialized.isExternalSupply());
        Assertions.assertFalse(deserialized.isInfiniteSupply());
        Assertions.assertEquals(65536.0, deserialized.getExternalDrainRate(), 0.001);
    }

    @Test
    public void testFixedDrainGeneratesUpstreamDemandWithoutDownstreamConsumer() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode pump = ApiModelNode.create("Pump", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        pump.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        pump.setMachineCount(1.0);
        graph.addNode(pump);

        ApiModelNode junction = ApiModelNode.createReroute(100.0, 100.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        junction.setExternalDrainRate(500.0);
        graph.addNode(junction);

        graph.addConnection(pump.getId(), 0, junction.getId(), 0);

        double upstreamDemand = ApiSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, pump, 0);
        Assertions.assertEquals(500.0, upstreamDemand, 0.001);
    }

    @Test
    public void testFixedDrainAutoRatioScalesUpstreamMachines() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode pump = ApiModelNode.create("Pump", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        pump.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        pump.setMachineCount(1.0);
        graph.addNode(pump);

        ApiModelNode junction = ApiModelNode.createReroute(100.0, 100.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        junction.setExternalDrainRate(350.0);
        graph.addNode(junction);

        graph.addConnection(pump.getId(), 0, junction.getId(), 0);

        ApiSolver.autoRatioFromAnchor(graph, junction, false);

        Assertions.assertEquals(3.5, pump.getMachineCount(), 0.001);
    }

    @Test
    public void testFixedDrainWithBothDrainAndDownstreamConsumer() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode pump = ApiModelNode.create("Pump", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        pump.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        pump.setMachineCount(1.0);
        graph.addNode(pump);

        ApiModelNode junction = ApiModelNode.createReroute(100.0, 100.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        junction.setExternalDrainRate(200.0);
        graph.addNode(junction);

        ApiModelNode reactor = ApiModelNode.create("Reactor", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        reactor.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 300.0));
        reactor.setMachineCount(1.0);
        graph.addNode(reactor);

        graph.addConnection(pump.getId(), 0, junction.getId(), 0);
        graph.addConnection(junction.getId(), 0, reactor.getId(), 0);

        double upstreamDemand = ApiSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, pump, 0);
        Assertions.assertEquals(500.0, upstreamDemand, 0.001);

        ApiSolver.autoRatioFromAnchor(graph, junction, false);
        Assertions.assertEquals(5.0, pump.getMachineCount(), 0.001);
    }

    @Test
    public void testFixedDrainFlowSummaryAggregatorOffsetsProduction() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode pump = ApiModelNode.create("Pump", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        pump.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 250.0));
        pump.setMachineCount(2.0);
        graph.addNode(pump);

        ApiModelNode junction = ApiModelNode.createReroute(100.0, 100.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        junction.setExternalDrainRate(500.0);
        graph.addNode(junction);

        graph.addConnection(pump.getId(), 0, junction.getId(), 0);

        ApiSolverSummary.Balance summary = ApiSolverSummary.computeSummary(graph);
        ResourceLocation waterId = ResourceLocation.tryParse("minecraft:water");

        Double netOutputWater = summary.netOutputs().get(waterId);
        Double rawInputWater = summary.rawInputs().get(waterId);

        Assertions.assertTrue(netOutputWater == null || netOutputWater <= 0.001);
        Assertions.assertTrue(rawInputWater == null || rawInputWater <= 0.001);
    }

    @Test
    public void testFixedDrainOutputPortStatsReflectsDrainDemand() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode slicer = ApiModelNode.create("Quartz Slicing", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        slicer.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:quartz"), "Nether Quartz", 4.0));
        slicer.setMachineCount(0.15);
        graph.addNode(slicer);

        ApiModelNode junction = ApiModelNode.createReroute(100.0, 100.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:quartz"), "Nether Quartz", 1.0));
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        junction.setExternalDrainRate(100.0);
        graph.addNode(junction);

        graph.addConnection(slicer.getId(), 0, junction.getId(), 0);

        ApiSolver.PortFlowStats outStats = graph.getOutputPortStats(slicer, 0);
        Assertions.assertTrue(outStats.isConnected());
        Assertions.assertEquals(0.6, outStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(100.0, outStats.connectedRate(), 0.001);
        Assertions.assertTrue(outStats.isOutputDeficit());
        Assertions.assertFalse(outStats.isOutputSurplus());
        Assertions.assertFalse(outStats.isBalanced());

        ApiSolver.PortFlowStats inStats = graph.getInputPortStats(junction, 0);
        Assertions.assertTrue(inStats.isConnected());
        Assertions.assertEquals(100.0, inStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(0.6, inStats.connectedRate(), 0.001);
        Assertions.assertTrue(inStats.isInputDeficit());
    }
}
