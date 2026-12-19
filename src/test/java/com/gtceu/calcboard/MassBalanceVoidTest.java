package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(TestMinecraftBootstrap.class)
public class MassBalanceVoidTest {

    @Test
    @DisplayName("RFC-019: Junction VOID_SINK absorbs surplus byproducts and clears them from netOutputs")
    void testJunctionVoidSinkAbsorbsSurplus() {
        ApiModelGraph graph = new ApiModelGraph();

        // 1. Reactor producing Sulfuric Acid (Main) and Sulfur Dioxide (Byproduct)
        // 20 ticks (1s), 1 machine -> 1 cycle/s
        ApiModelNode reactor = ApiModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Chemical Reactor", 20, 30, ApiModelTypes.Voltage.LV);
        reactor.setMachineCount(1.0);
        ApiModelRecipe.Stack sulfur = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:sulfur_dust"), "Sulfur", 1);
        ApiModelRecipe.Stack water = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000);
        ApiModelRecipe.Stack sulfuricAcid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 500);
        ApiModelRecipe.Stack sulfurDioxide = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_dioxide"), "Sulfur Dioxide", 67);

        reactor.getInputs().add(sulfur);
        reactor.getInputs().add(water);
        reactor.getOutputs().add(sulfuricAcid);
        reactor.getOutputs().add(sulfurDioxide);
        graph.addNode(reactor);

        // Without void sink: both Sulfuric Acid and Sulfur Dioxide should be in netOutputs
        ApiSolverSummary.Balance summaryInitial = ApiSolverSummary.computeSummary(graph);
        Assertions.assertTrue(summaryInitial.netOutputs().containsKey(sulfuricAcid));
        Assertions.assertTrue(summaryInitial.netOutputs().containsKey(sulfurDioxide));
        Assertions.assertFalse(summaryInitial.hasVoidedOutputs());

        // 2. Add Reroute Junction as VOID_SINK connected to Sulfur Dioxide (output index 1)
        ApiModelNode sinkJunction = ApiModelNode.createReroute(100, 100);
        sinkJunction.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        sinkJunction.getInputs().add(sulfurDioxide);
        sinkJunction.getOutputs().add(sulfurDioxide);
        graph.addNode(sinkJunction);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(reactor.getId(), 1, sinkJunction.getId(), 0));

        // Recompute summary
        ApiSolverSummary.Balance summaryWithSink = ApiSolverSummary.computeSummary(graph);

        // Sulfuric Acid remains in Net Products
        Assertions.assertTrue(summaryWithSink.netOutputs().containsKey(sulfuricAcid));
        Assertions.assertEquals(500.0, summaryWithSink.netOutputs().get(sulfuricAcid), 0.01);

        // Sulfur Dioxide must NOT be in Net Products, but in voidedOutputs
        Assertions.assertFalse(summaryWithSink.netOutputs().containsKey(sulfurDioxide), "Voided byproduct should be removed from Net Products");
        Assertions.assertTrue(summaryWithSink.hasVoidedOutputs());
        Assertions.assertTrue(summaryWithSink.voidedOutputs().containsKey(sulfurDioxide));
        Assertions.assertEquals(67.0, summaryWithSink.voidedOutputs().get(sulfurDioxide), 0.01);
    }

    @Test
    @DisplayName("RFC-019: Direct port void marking removes byproduct from Net Products and moves to voidedOutputs")
    void testDirectPortVoidMarking() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode reactor = ApiModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Chemical Reactor", 20, 30, ApiModelTypes.Voltage.LV);
        reactor.setMachineCount(1.0);
        ApiModelRecipe.Stack sulfuricAcid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 500);
        ApiModelRecipe.Stack sulfurTrioxide = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_trioxide"), "Sulfur Trioxide", 100);

        reactor.getOutputs().add(sulfuricAcid);
        reactor.getOutputs().add(sulfurTrioxide);
        graph.addNode(reactor);

        // Mark output 1 (Sulfur Trioxide) as voided
        reactor.setOutputPortVoided(1, true);
        Assertions.assertTrue(reactor.isOutputPortVoided(1));
        Assertions.assertFalse(reactor.isOutputPortVoided(0));

        ApiSolverSummary.Balance summary = ApiSolverSummary.computeSummary(graph);

        Assertions.assertTrue(summary.netOutputs().containsKey(sulfuricAcid));
        Assertions.assertEquals(500.0, summary.netOutputs().get(sulfuricAcid), 0.01);

        Assertions.assertFalse(summary.netOutputs().containsKey(sulfurTrioxide));
        Assertions.assertTrue(summary.hasVoidedOutputs());
        Assertions.assertEquals(100.0, summary.voidedOutputs().get(sulfurTrioxide), 0.01);
    }

    @Test
    @DisplayName("RFC-019: Partial downstream consumption leaves only surplus in voidedOutputs")
    void testPartialConsumptionAndVoidRemainder() {
        ApiModelGraph graph = new ApiModelGraph();

        // Producer outputs 100/s oxygen
        ApiModelNode producer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:electrolyzer"), "Electrolyzer", 20, 30, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack oxygen = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen", 100);
        producer.getOutputs().add(oxygen);
        producer.setOutputPortVoided(0, true); // Mark port as voided!
        graph.addNode(producer);

        // Consumer requires 40/s oxygen
        ApiModelNode consumer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Chemical Reactor", 20, 30, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack oxygenIn = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen", 40);
        consumer.getInputs().add(oxygenIn);
        graph.addNode(consumer);

        // Connect producer -> consumer
        graph.addConnection(new ApiModelGraph.ConnectionEdge(producer.getId(), 0, consumer.getId(), 0));

        ApiSolverSummary.Balance summary = ApiSolverSummary.computeSummary(graph);

        // Consumption (40) is satisfied, remainder (60) is voided
        Assertions.assertFalse(summary.netOutputs().containsKey(oxygen));
        Assertions.assertEquals(60.0, summary.voidedOutputs().get(oxygen), 0.01);
    }

    @Test
    @DisplayName("RFC-019: NBT serialization and deserialization preserves voidedOutputs and VOID_SINK supply mode")
    void testNbtRoundTripWithVoidState() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Chemical Reactor", 20, 30, ApiModelTypes.Voltage.LV);
        node.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 500));
        node.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_dioxide"), "Sulfur Dioxide", 67));
        node.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_trioxide"), "Sulfur Trioxide", 100));

        node.setOutputPortVoided(1, true);
        node.setOutputPortVoided(2, true);

        ApiModelNode junction = ApiModelNode.createReroute(50, 50);
        junction.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);

        CompoundTag nodeTag = node.serializeNBT();
        CompoundTag junctionTag = junction.serializeNBT();

        ApiModelNode deserializedNode = ApiModelNode.deserializeNBT(nodeTag);
        ApiModelNode deserializedJunction = ApiModelNode.deserializeNBT(junctionTag);

        Assertions.assertTrue(deserializedNode.isOutputPortVoided(1));
        Assertions.assertTrue(deserializedNode.isOutputPortVoided(2));
        Assertions.assertFalse(deserializedNode.isOutputPortVoided(0));
        Assertions.assertEquals(2, deserializedNode.getVoidedOutputCount());

        Assertions.assertTrue(deserializedJunction.isVoidSink());
        Assertions.assertEquals(ApiModelTypes.Supply.VOID_SINK, deserializedJunction.getSupplyMode());
    }

    @Test
    @DisplayName("RFC-019: In 1:N split, VOID_SINK has lowest priority and never starves normal consumer nodes")
    void testOneToManySplitVoidSinkHasLowestPriority() {
        ApiModelGraph graph = new ApiModelGraph();

        // Producer: Electrolyzer producing 100/s Oxygen
        ApiModelNode producer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:electrolyzer"), "Electrolyzer", 20, 30, ApiModelTypes.Voltage.LV);
        producer.setMachineCount(1.0);
        ApiModelRecipe.Stack oxygen = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen", 100);
        producer.getOutputs().add(oxygen);
        graph.addNode(producer);

        // Consumer: Chemical Reactor requiring 40/s Oxygen
        ApiModelNode consumer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Chemical Reactor", 20, 30, ApiModelTypes.Voltage.LV);
        consumer.setMachineCount(1.0);
        consumer.getInputs().add(oxygen); // requires 100 per recipe * (20/20) = 100/s? wait, let's create 40/s
        ApiModelRecipe.Stack oxygenIn = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen", 40);
        consumer.getInputs().set(0, oxygenIn);
        graph.addNode(consumer);

        // Junction VOID_SINK
        ApiModelNode sinkJunction = ApiModelNode.createReroute(150, 150);
        sinkJunction.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        sinkJunction.getInputs().add(oxygen);
        sinkJunction.getOutputs().add(oxygen);
        graph.addNode(sinkJunction);

        // 1:N Split from producer output 0:
        // Wire 1: producer -> consumer
        graph.addConnection(new ApiModelGraph.ConnectionEdge(producer.getId(), 0, consumer.getId(), 0));
        // Wire 2: producer -> VOID_SINK junction
        graph.addConnection(new ApiModelGraph.ConnectionEdge(producer.getId(), 0, sinkJunction.getId(), 0));

        // 1. Verify consumer input port stats: must be 100% satisfied (not starved by sink!)
        ApiSolver.PortFlowStats inStats = graph.getInputPortStats(consumer, 0);
        Assertions.assertEquals(40.0, inStats.requiredOrProducedRate(), 0.01, "Consumer demands 40/s");
        Assertions.assertTrue(inStats.connectedRate() >= 40.0, "Consumer must receive at least 40/s");
        Assertions.assertTrue(inStats.connectedRate() / inStats.requiredOrProducedRate() >= 1.0, "Consumer must not be starved (saturation >= 100%)");

        // 2. Verify producer output port stats: demand must only count normal consumer (40/s), not infinite void demand
        ApiSolver.PortFlowStats outStats = graph.getOutputPortStats(producer, 0);
        Assertions.assertEquals(100.0, outStats.requiredOrProducedRate(), 0.01, "Producer outputs 100/s");
        Assertions.assertEquals(40.0, outStats.connectedRate(), 0.01, "Connected demand should only be normal consumer (40/s)");
        Assertions.assertTrue(outStats.isOutputSurplus(), "Producer should show surplus of 60/s");

        // 3. Verify overall flow balance summary
        ApiSolverSummary.Balance summary = ApiSolverSummary.computeSummary(graph);
        Assertions.assertFalse(summary.netOutputs().containsKey(oxygen), "Oxygen surplus should be completely voided, leaving 0 net output");
        Assertions.assertTrue(summary.hasVoidedOutputs(), "Summary must contain voided outputs");
        Assertions.assertEquals(60.0, summary.voidedOutputs().get(oxygen), 0.01, "Exactly 60/s surplus must be voided");
    }
}
