package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class JunctionWeightedSplitTest {

    @Test
    @DisplayName("RFC-042: Basic weight ratio splitting (2:5:3 scenario)")
    void testBasicWeightRatioSplitting() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        junction.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "Machine 1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 200));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "Machine 2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 200));
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "Machine 3", 20, 30, ApiModelTypes.Voltage.LV);
        m3.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 200));
        graph.addNode(m3);

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 0, 2.0);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 0, 5.0);
        ApiModelGraph.ConnectionEdge edge3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0, 0.0, 0, 3.0);
        graph.addConnection(edge1);
        graph.addConnection(edge2);
        graph.addConnection(edge3);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc100 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(20.0, alloc100.get(edge1), 0.001);
        Assertions.assertEquals(50.0, alloc100.get(edge2), 0.001);
        Assertions.assertEquals(30.0, alloc100.get(edge3), 0.001);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc150 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 150.0);
        Assertions.assertEquals(30.0, alloc150.get(edge1), 0.001);
        Assertions.assertEquals(75.0, alloc150.get(edge2), 0.001);
        Assertions.assertEquals(45.0, alloc150.get(edge3), 0.001);
    }

    @Test
    @DisplayName("RFC-042: Weighted splitting with fixed limit caps (water-filling)")
    void testWeightedSplitWithFixedLimitCaps() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        junction.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "Machine 1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 200));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "Machine 2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 200));
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "Machine 3", 20, 30, ApiModelTypes.Voltage.LV);
        m3.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 200));
        graph.addNode(m3);

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 25.0, 0, 2.0);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 0, 5.0);
        ApiModelGraph.ConnectionEdge edge3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0, 0.0, 0, 3.0);
        graph.addConnection(edge1);
        graph.addConnection(edge2);
        graph.addConnection(edge3);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc100 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(20.0, alloc100.get(edge1), 0.001);
        Assertions.assertEquals(50.0, alloc100.get(edge2), 0.001);
        Assertions.assertEquals(30.0, alloc100.get(edge3), 0.001);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc150 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 150.0);
        Assertions.assertEquals(25.0, alloc150.get(edge1), 0.001);
        Assertions.assertEquals(78.125, alloc150.get(edge2), 0.001);
        Assertions.assertEquals(46.875, alloc150.get(edge3), 0.001);
    }

    @Test
    @DisplayName("RFC-042: Weighted splitting within priority tiers")
    void testWeightedSplitWithinPriorityTiers() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "Machine 1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "Machine 2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "Machine 3", 20, 30, ApiModelTypes.Voltage.LV);
        m3.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m3);

        ApiModelNode m4 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m4"), "Machine 4", 20, 30, ApiModelTypes.Voltage.LV);
        m4.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m4);

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 2, 1.0);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 1, 2.0);
        ApiModelGraph.ConnectionEdge edge3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0, 0.0, 1, 1.0);
        ApiModelGraph.ConnectionEdge edge4 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m4.getId(), 0, 0.0, 0, 1.0);
        graph.addConnection(edge1);
        graph.addConnection(edge2);
        graph.addConnection(edge3);
        graph.addConnection(edge4);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc100 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(60.0, alloc100.get(edge1), 0.001);
        Assertions.assertEquals(40.0 * 2.0 / 3.0, alloc100.get(edge2), 0.001);
        Assertions.assertEquals(40.0 * 1.0 / 3.0, alloc100.get(edge3), 0.001);
        Assertions.assertEquals(0.0, alloc100.get(edge4), 0.001);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc180 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 180.0);
        Assertions.assertEquals(60.0, alloc180.get(edge1), 0.001);
        Assertions.assertEquals(60.0, alloc180.get(edge2), 0.001);
        Assertions.assertEquals(60.0, alloc180.get(edge3), 0.001);
        Assertions.assertEquals(0.0, alloc180.get(edge4), 0.001);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc200 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 200.0);
        Assertions.assertEquals(60.0, alloc200.get(edge1), 0.001);
        Assertions.assertEquals(60.0, alloc200.get(edge2), 0.001);
        Assertions.assertEquals(60.0, alloc200.get(edge3), 0.001);
        Assertions.assertEquals(20.0, alloc200.get(edge4), 0.001);
    }

    @Test
    @DisplayName("RFC-042: Weighted splitting with void sinks and surplus")
    void testWeightedSplitWithVoidSink() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:stone"), "Stone", 1));
        graph.addNode(junction);

        ApiModelNode normalConsumer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:stone_consumer"), "Consumer", 20, 30, ApiModelTypes.Voltage.LV);
        normalConsumer.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:stone"), "Stone", 50));
        graph.addNode(normalConsumer);

        ApiModelNode voidSink1 = ApiModelNode.createReroute(0, 0);
        voidSink1.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        voidSink1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:stone"), "Stone", 1));
        graph.addNode(voidSink1);

        ApiModelNode voidSink2 = ApiModelNode.createReroute(0, 0);
        voidSink2.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        voidSink2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:stone"), "Stone", 1));
        graph.addNode(voidSink2);

        ApiModelGraph.ConnectionEdge normalEdge = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, normalConsumer.getId(), 0, 0.0, 0, 2.0);
        ApiModelGraph.ConnectionEdge voidEdge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, voidSink1.getId(), 0, 0.0, 0, 1.0);
        ApiModelGraph.ConnectionEdge voidEdge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, voidSink2.getId(), 0, 0.0, 0, 3.0);
        graph.addConnection(normalEdge);
        graph.addConnection(voidEdge1);
        graph.addConnection(voidEdge2);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc90 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 90.0);
        Assertions.assertEquals(50.0, alloc90.get(normalEdge), 0.001);
        Assertions.assertEquals(10.0, alloc90.get(voidEdge1), 0.001);
        Assertions.assertEquals(30.0, alloc90.get(voidEdge2), 0.001);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc30 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 30.0);
        Assertions.assertEquals(30.0, alloc30.get(normalEdge), 0.001);
        Assertions.assertEquals(0.0, alloc30.get(voidEdge1), 0.001);
        Assertions.assertEquals(0.0, alloc30.get(voidEdge2), 0.001);
    }

    @Test
    @DisplayName("RFC-042: Zero weight edges and fallback when all weights zero")
    void testZeroAndFallbackWeights() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        junction.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:lava"), "Lava", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "Machine 1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:lava"), "Lava", 100));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "Machine 2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:lava"), "Lava", 100));
        graph.addNode(m2);

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 0, 0.0);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 0, 4.0);
        graph.addConnection(edge1);
        graph.addConnection(edge2);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 80.0);
        Assertions.assertEquals(0.0, alloc.get(edge1), 0.001);
        Assertions.assertEquals(80.0, alloc.get(edge2), 0.001);

        graph.setConnectionWeight(edge2, 0.0);
        ApiModelGraph.ConnectionEdge updatedEdge2 = graph.getConnections().stream()
                .filter(e -> e.toNodeId().equals(m2.getId()))
                .findFirst().orElseThrow();
        Assertions.assertEquals(0.0, updatedEdge2.weight(), 0.001);

        Map<ApiModelGraph.ConnectionEdge, Double> allocAllZero = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 80.0);
        ApiModelGraph.ConnectionEdge liveEdge1 = graph.getConnections().stream().filter(e -> e.toNodeId().equals(m1.getId())).findFirst().orElseThrow();
        ApiModelGraph.ConnectionEdge liveEdge2 = graph.getConnections().stream().filter(e -> e.toNodeId().equals(m2.getId())).findFirst().orElseThrow();
        Assertions.assertEquals(40.0, allocAllZero.get(liveEdge1), 0.001);
        Assertions.assertEquals(40.0, allocAllZero.get(liveEdge2), 0.001);
    }

    @Test
    @DisplayName("RFC-042: ConnectionEdge NBT serialization preserves custom weight")
    void testConnectionEdgeSerialization() {
        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge("fromNode", 0, "toNode", 1, 45.0, 3, 7.5);
        CompoundTag tag = edge.serializeNBT();

        ApiModelGraph.ConnectionEdge restored = ApiModelGraph.ConnectionEdge.deserializeNBT(tag);
        Assertions.assertEquals("fromNode", restored.fromNodeId());
        Assertions.assertEquals(0, restored.outputIndex());
        Assertions.assertEquals("toNode", restored.toNodeId());
        Assertions.assertEquals(1, restored.inputIndex());
        Assertions.assertEquals(45.0, restored.fixedFlowLimit(), 0.001);
        Assertions.assertEquals(3, restored.priority());
        Assertions.assertEquals(7.5, restored.weight(), 0.001);

        ApiModelGraph.ConnectionEdge defaultEdge = new ApiModelGraph.ConnectionEdge("a", 0, "b", 0);
        CompoundTag defTag = defaultEdge.serializeNBT();
        Assertions.assertFalse(defTag.contains("weight"));
        ApiModelGraph.ConnectionEdge defRestored = ApiModelGraph.ConnectionEdge.deserializeNBT(defTag);
        Assertions.assertEquals(1.0, defRestored.weight(), 0.001);
    }

    @Test
    @DisplayName("RFC-042: ApiModelGraph setConnectionWeight and setConnectionProperties")
    void testFlowGraphConnectionWeightModifications() {
        ApiModelGraph graph = new ApiModelGraph();
        graph.addConnection("src", 0, "dst", 0, 10.0, 1, 2.0);

        ApiModelGraph.ConnectionEdge initial = graph.getConnections().get(0);
        Assertions.assertEquals(2.0, initial.weight(), 0.001);

        boolean updatedW = graph.setConnectionWeight("src", 0, "dst", 0, 5.5);
        Assertions.assertTrue(updatedW);
        Assertions.assertEquals(5.5, graph.getConnections().get(0).weight(), 0.001);

        boolean updatedAll = graph.setConnectionProperties("src", 0, "dst", 0, 20.0, 4, 8.0);
        Assertions.assertTrue(updatedAll);
        ApiModelGraph.ConnectionEdge updated = graph.getConnections().get(0);
        Assertions.assertEquals(20.0, updated.fixedFlowLimit(), 0.001);
        Assertions.assertEquals(4, updated.priority());
        Assertions.assertEquals(8.0, updated.weight(), 0.001);
    }

    @Test
    @DisplayName("RFC-042: ApiModelNode ApiModelTypes.SplitMode WEIGHTED property serialization")
    void testRecipeNodeFlowSplitModeSerialization() {
        ApiModelNode node = ApiModelNode.createReroute(10, 20);
        Assertions.assertEquals(ApiModelTypes.SplitMode.PROPORTIONAL, node.getJunctionSplitMode());

        node.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        Assertions.assertEquals(ApiModelTypes.SplitMode.WEIGHTED, node.getJunctionSplitMode());

        CompoundTag tag = node.serializeNBT();
        ApiModelNode restored = ApiModelNode.deserializeNBT(tag);
        Assertions.assertEquals(ApiModelTypes.SplitMode.WEIGHTED, restored.getJunctionSplitMode());
    }

    @Test
    @DisplayName("Regression: Uncapped consumer alongside void sink does not receive Double.MAX_VALUE")
    void testUncappedConsumerWithVoidSinkDoesNotAssignDoubleMax() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        junction.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1));
        graph.addNode(junction);

        ApiModelNode normalWithDemand = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m_demand"), "With Demand", 20, 30, ApiModelTypes.Voltage.LV);
        normalWithDemand.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 40));
        graph.addNode(normalWithDemand);

        ApiModelNode normalUncapped = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m_uncapped"), "Uncapped", 20, 30, ApiModelTypes.Voltage.LV);
        graph.addNode(normalUncapped);

        ApiModelNode voidSink = ApiModelNode.createReroute(0, 0);
        voidSink.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        voidSink.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1));
        graph.addNode(voidSink);

        ApiModelGraph.ConnectionEdge edgeDemand = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, normalWithDemand.getId(), 0, 0.0, 0, 1.0);
        ApiModelGraph.ConnectionEdge edgeUncapped = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, normalUncapped.getId(), 0, 0.0, 0, 1.0);
        ApiModelGraph.ConnectionEdge edgeVoid = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, voidSink.getId(), 0, 0.0, 0, 1.0);
        graph.addConnection(edgeDemand);
        graph.addConnection(edgeUncapped);
        graph.addConnection(edgeVoid);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertTrue(Double.isFinite(alloc.get(edgeUncapped)), "Allocation must be finite, not Double.MAX_VALUE");
        Assertions.assertEquals(40.0, alloc.get(edgeDemand), 0.001);
        Assertions.assertEquals(60.0, alloc.get(edgeUncapped), 0.001);
        Assertions.assertEquals(0.0, alloc.get(edgeVoid), 0.001);
    }

    @Test
    @DisplayName("Regression: Simultaneous multi-edge capping in waterfilling algorithm")
    void testSimultaneousMultiEdgeWaterfilling() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 200));
        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 200));
        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "M3", 20, 30, ApiModelTypes.Voltage.LV);
        m3.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 200));
        graph.addNode(m1);
        graph.addNode(m2);
        graph.addNode(m3);

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 10.0, 0, 1.0);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 12.0, 0, 1.0);
        ApiModelGraph.ConnectionEdge edge3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0, 0.0, 0, 1.0);
        graph.addConnection(edge1);
        graph.addConnection(edge2);
        graph.addConnection(edge3);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 50.0);
        Assertions.assertEquals(10.0, alloc.get(edge1), 0.001);
        Assertions.assertEquals(12.0, alloc.get(edge2), 0.001);
        Assertions.assertEquals(28.0, alloc.get(edge3), 0.001);
    }

    @Test
    @DisplayName("Regression: Multi-stage cascaded junction pipeline with different weights")
    void testMultiStageJunctionPipeline() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode producer = ApiModelNode.createReroute(0, 0);
        producer.setSupplyMode(ApiModelTypes.Supply.FIXED_RATE);
        producer.setExternalSupplyRate(100.0);
        producer.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1));
        graph.addNode(producer);

        ApiModelNode j1 = ApiModelNode.createReroute(0, 0);
        j1.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        j1.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1));
        graph.addNode(j1);

        ApiModelNode j2 = ApiModelNode.createReroute(0, 0);
        j2.setJunctionSplitMode(ApiModelTypes.SplitMode.WEIGHTED);
        j2.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1));
        graph.addNode(j2);

        ApiModelNode mA = ApiModelNode.create(ResourceLocation.tryParse("gtceu:mA"), "Machine A", 20, 30, ApiModelTypes.Voltage.LV);
        mA.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100));
        ApiModelNode mB = ApiModelNode.create(ResourceLocation.tryParse("gtceu:mB"), "Machine B", 20, 30, ApiModelTypes.Voltage.LV);
        mB.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100));
        ApiModelNode mC = ApiModelNode.create(ResourceLocation.tryParse("gtceu:mC"), "Machine C", 20, 30, ApiModelTypes.Voltage.LV);
        mC.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100));
        graph.addNode(mA);
        graph.addNode(mB);
        graph.addNode(mC);

        ApiModelGraph.ConnectionEdge prodToJ1 = new ApiModelGraph.ConnectionEdge(producer.getId(), 0, j1.getId(), 0);
        ApiModelGraph.ConnectionEdge j1ToA = new ApiModelGraph.ConnectionEdge(j1.getId(), 0, mA.getId(), 0, 0.0, 0, 1.0);
        ApiModelGraph.ConnectionEdge j1ToJ2 = new ApiModelGraph.ConnectionEdge(j1.getId(), 0, j2.getId(), 0, 0.0, 0, 3.0);
        ApiModelGraph.ConnectionEdge j2ToB = new ApiModelGraph.ConnectionEdge(j2.getId(), 0, mB.getId(), 0, 0.0, 0, 2.0);
        ApiModelGraph.ConnectionEdge j2ToC = new ApiModelGraph.ConnectionEdge(j2.getId(), 0, mC.getId(), 0, 0.0, 0, 1.0);

        graph.addConnection(prodToJ1);
        graph.addConnection(j1ToA);
        graph.addConnection(j1ToJ2);
        graph.addConnection(j2ToB);
        graph.addConnection(j2ToC);

        double flowA = ApiSolverEdges.getEdgeAllocatedFlow(graph, j1ToA, null);
        double flowJ2 = ApiSolverEdges.getEdgeAllocatedFlow(graph, j1ToJ2, null);
        double flowB = ApiSolverEdges.getEdgeAllocatedFlow(graph, j2ToB, null);
        double flowC = ApiSolverEdges.getEdgeAllocatedFlow(graph, j2ToC, null);

        Assertions.assertEquals(25.0, flowA, 0.001);
        Assertions.assertEquals(75.0, flowJ2, 0.001);
        Assertions.assertEquals(50.0, flowB, 0.001);
        Assertions.assertEquals(25.0, flowC, 0.001);
    }

    @Test
    @DisplayName("Robustness: NaN, Infinity, and negative weights are sanitized to valid defaults")
    void testRobustnessAgainstNaNAndInfinityWeights() {
        ApiModelGraph.ConnectionEdge edgeNaN = new ApiModelGraph.ConnectionEdge("src", 0, "dst", 0, 0.0, 0, Double.NaN);
        Assertions.assertEquals(1.0, edgeNaN.weight(), 0.001);

        ApiModelGraph.ConnectionEdge edgeInf = new ApiModelGraph.ConnectionEdge("src", 0, "dst", 0, 0.0, 0, Double.POSITIVE_INFINITY);
        Assertions.assertEquals(1.0, edgeInf.weight(), 0.001);

        ApiModelGraph.ConnectionEdge edgeNeg = new ApiModelGraph.ConnectionEdge("src", 0, "dst", 0, 0.0, 0, -10.0);
        Assertions.assertEquals(1.0, edgeNeg.weight(), 0.001);

        ApiModelGraph.ConnectionEdge edgeZero = new ApiModelGraph.ConnectionEdge("src", 0, "dst", 0, 0.0, 0, 0.0);
        Assertions.assertEquals(0.0, edgeZero.weight(), 0.001);

        ApiModelGraph graph = new ApiModelGraph();
        graph.addConnection("src", 0, "dst", 0, 0.0, 0, Double.NaN);
        Assertions.assertEquals(1.0, graph.getConnections().get(0).weight(), 0.001);

        graph.setConnectionProperties("src", 0, "dst", 0, 0.0, 0, Double.POSITIVE_INFINITY);
        Assertions.assertEquals(1.0, graph.getConnections().get(0).weight(), 0.001);
    }
}
