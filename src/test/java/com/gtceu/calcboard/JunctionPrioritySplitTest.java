package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Verifies RFC-020 Section 3.2.3: Junction Node Fixed Priority Flow Split.
 */
public class JunctionPrioritySplitTest {

    @Test
    @DisplayName("RFC-020: 2-Stage Allocation assigns fixed limit first, then distributes remainder proportionally")
    void testTwoStageFixedPrioritySplit() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junction"), "Junction", 20, 0, ApiModelTypes.Voltage.LV);
        junction.setReroute(true);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        junction.setExternalSupplyRate(100.0);
        graph.addNode(junction);

        ApiModelNode consumerA = ApiModelNode.create(ResourceLocation.tryParse("gtceu:machine_a"), "Machine A", 20, 30, ApiModelTypes.Voltage.LV);
        consumerA.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 50));
        graph.addNode(consumerA);

        ApiModelNode consumerB = ApiModelNode.create(ResourceLocation.tryParse("gtceu:machine_b"), "Machine B", 20, 30, ApiModelTypes.Voltage.LV);
        consumerB.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 50));
        graph.addNode(consumerB);

        ApiModelGraph.ConnectionEdge edgeA = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, consumerA.getId(), 0, 30.0);
        ApiModelGraph.ConnectionEdge edgeB = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, consumerB.getId(), 0, 0.0);
        graph.addConnection(edgeA);
        graph.addConnection(edgeB);

        Map<ApiModelGraph.ConnectionEdge, Double> allocations = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(30.0, allocations.get(edgeA), 0.001, "Priority fixed edge A should receive exactly 30.0");
        Assertions.assertEquals(70.0, allocations.get(edgeB), 0.001, "Variable edge B should receive full remaining 70.0");
    }

    @Test
    @DisplayName("RFC-020: Multi-branch fixed split distributes remainder weighted by consumer demand")
    void testMultiBranchWeightedRemainder() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junction"), "Junction", 20, 0, ApiModelTypes.Voltage.LV);
        junction.setReroute(true);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1));
        junction.setExternalSupplyRate(100.0);
        graph.addNode(junction);

        ApiModelNode consumer1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:machine_1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        consumer1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 40));
        graph.addNode(consumer1);

        ApiModelNode consumer2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:machine_2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        consumer2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 60));
        graph.addNode(consumer2);

        ApiModelNode consumer3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:machine_3"), "M3", 20, 30, ApiModelTypes.Voltage.LV);
        consumer3.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 30));
        graph.addNode(consumer3);

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, consumer1.getId(), 0, 20.0);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, consumer2.getId(), 0, 0.0);
        ApiModelGraph.ConnectionEdge edge3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, consumer3.getId(), 0, 0.0);
        graph.addConnection(edge1);
        graph.addConnection(edge2);
        graph.addConnection(edge3);

        Map<ApiModelGraph.ConnectionEdge, Double> allocations = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(20.0, allocations.get(edge1), 0.001);

        // Remaining 80.0 is divided 2:1 between M2 (60) and M3 (30)
        Assertions.assertEquals(80.0 * (60.0 / 90.0), allocations.get(edge2), 0.001);
        Assertions.assertEquals(80.0 * (30.0 / 90.0), allocations.get(edge3), 0.001);
    }

    @Test
    @DisplayName("RFC-020: Insufficient inflow satisfies priority fixed lines in sequence until exhausted")
    void testInsufficientInflowSequentialExhaustion() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junction"), "Junction", 20, 0, ApiModelTypes.Voltage.LV);
        junction.setReroute(true);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 1));
        graph.addNode(junction);

        ApiModelNode cA = ApiModelNode.create(ResourceLocation.tryParse("gtceu:a"), "A", 20, 30, ApiModelTypes.Voltage.LV);
        cA.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 50));
        graph.addNode(cA);

        ApiModelNode cB = ApiModelNode.create(ResourceLocation.tryParse("gtceu:b"), "B", 20, 30, ApiModelTypes.Voltage.LV);
        cB.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 50));
        graph.addNode(cB);

        ApiModelNode cC = ApiModelNode.create(ResourceLocation.tryParse("gtceu:c"), "C", 20, 30, ApiModelTypes.Voltage.LV);
        cC.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 50));
        graph.addNode(cC);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, cA.getId(), 0, 30.0);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, cB.getId(), 0, 30.0);
        ApiModelGraph.ConnectionEdge e3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, cC.getId(), 0, 0.0);
        graph.addConnection(e1);
        graph.addConnection(e2);
        graph.addConnection(e3);

        Map<ApiModelGraph.ConnectionEdge, Double> allocations = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 45.0);
        Assertions.assertEquals(30.0, allocations.get(e1), 0.001);
        Assertions.assertEquals(15.0, allocations.get(e2), 0.001);
        Assertions.assertEquals(0.0, allocations.get(e3), 0.001);
    }

    @Test
    @DisplayName("RFC-020: ApiModelGraph setConnectionFixedLimit dynamically modifies edge limit")
    void testSetConnectionFixedLimit() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge("j1", 0, "m1", 0);
        graph.addConnection(edge);
        Assertions.assertFalse(graph.getConnections().get(0).hasFixedLimit());

        boolean updated = graph.setConnectionFixedLimit("j1", 0, "m1", 0, 42.5);
        Assertions.assertTrue(updated);
        Assertions.assertTrue(graph.getConnections().get(0).hasFixedLimit());
        Assertions.assertEquals(42.5, graph.getConnections().get(0).fixedFlowLimit(), 0.001);
    }

    @Test
    @DisplayName("RFC-020: ConnectionEdge NBT serialization preserves fixedFlowLimit")
    void testConnectionEdgeSerialization() {
        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge("src", 1, "dst", 2, 75.0);
        CompoundTag tag = edge.serializeNBT();
        ApiModelGraph.ConnectionEdge deserialized = ApiModelGraph.ConnectionEdge.deserializeNBT(tag);

        Assertions.assertEquals("src", deserialized.fromNodeId());
        Assertions.assertEquals(1, deserialized.outputIndex());
        Assertions.assertEquals("dst", deserialized.toNodeId());
        Assertions.assertEquals(2, deserialized.inputIndex());
        Assertions.assertTrue(deserialized.hasFixedLimit());
        Assertions.assertEquals(75.0, deserialized.fixedFlowLimit(), 0.001);
    }

    @Test
    @DisplayName("RFC-020: Diamond converging flow evaluates correctly without false cycle deficit")
    void testDiamondConvergentFlowWithoutFalseDeficit() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode root = ApiModelNode.create(ResourceLocation.tryParse("gtceu:root"), "Root", 20, 30, ApiModelTypes.Voltage.LV);
        root.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 100));
        graph.addNode(root);

        ApiModelNode juncA = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junc_a"), "Junc A", 20, 0, ApiModelTypes.Voltage.LV);
        juncA.setReroute(true);
        juncA.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        graph.addNode(juncA);

        ApiModelNode juncB = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junc_b"), "Junc B", 20, 0, ApiModelTypes.Voltage.LV);
        juncB.setReroute(true);
        juncB.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        graph.addNode(juncB);

        ApiModelNode juncMerge = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junc_merge"), "Junc Merge", 20, 0, ApiModelTypes.Voltage.LV);
        juncMerge.setReroute(true);
        juncMerge.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        graph.addNode(juncMerge);

        ApiModelNode consumer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:consumer"), "Consumer", 20, 30, ApiModelTypes.Voltage.LV);
        consumer.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 100));
        graph.addNode(consumer);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(root.getId(), 0, juncA.getId(), 0, 40.0));
        graph.addConnection(new ApiModelGraph.ConnectionEdge(root.getId(), 0, juncB.getId(), 0, 0.0));
        graph.addConnection(new ApiModelGraph.ConnectionEdge(juncA.getId(), 0, juncMerge.getId(), 0));
        graph.addConnection(new ApiModelGraph.ConnectionEdge(juncB.getId(), 0, juncMerge.getId(), 0));
        graph.addConnection(new ApiModelGraph.ConnectionEdge(juncMerge.getId(), 0, consumer.getId(), 0));

        Map<String, Double> effMap = ApiSolverLinear.Matrix.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, effMap.get(consumer.getId()), 0.001, "Consumer should operate at 100% efficiency in diamond converging flow");
    }

    @Test
    @DisplayName("RFC-020: Unbound reroute node routes flow correctly even with empty outputs list")
    void testUnboundRerouteNodePassThrough() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode producer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:producer"), "Producer", 20, 30, ApiModelTypes.Voltage.LV);
        producer.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 50));
        graph.addNode(producer);

        ApiModelNode reroute = ApiModelNode.create(ResourceLocation.tryParse("gtceu:reroute"), "Reroute", 20, 0, ApiModelTypes.Voltage.LV);
        reroute.setReroute(true);
        // Do not bind any ingredient: outputs is empty
        Assertions.assertTrue(reroute.getOutputs().isEmpty());
        graph.addNode(reroute);

        ApiModelNode consumer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:consumer"), "Consumer", 20, 30, ApiModelTypes.Voltage.LV);
        consumer.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 50));
        graph.addNode(consumer);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(producer.getId(), 0, reroute.getId(), 0));
        graph.addConnection(new ApiModelGraph.ConnectionEdge(reroute.getId(), 0, consumer.getId(), 0));

        Map<String, Double> effMap = ApiSolverLinear.Matrix.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, effMap.get(consumer.getId()), 0.001, "Consumer should operate at 100% efficiency through unbound reroute node");
    }
}


