package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class JunctionEqualAndPrioritySplitTest {

    @Test
    @DisplayName("RFC-041: Priority split cascades flow sequentially based on edge priority (User Scenario)")
    void testPrioritySplitCascadeSequential() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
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

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 2);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 1);
        ApiModelGraph.ConnectionEdge edge3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0, 0.0, 0);
        graph.addConnection(edge1);
        graph.addConnection(edge2);
        graph.addConnection(edge3);

        // Case 1: Inflow = 100/s -> M1 gets 60, M2 gets 40, M3 gets 0
        Map<ApiModelGraph.ConnectionEdge, Double> alloc100 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(60.0, alloc100.get(edge1), 0.001);
        Assertions.assertEquals(40.0, alloc100.get(edge2), 0.001);
        Assertions.assertEquals(0.0, alloc100.get(edge3), 0.001);

        // Case 2: Inflow = 150/s -> M1 gets 60, M2 gets 60, M3 gets 30
        Map<ApiModelGraph.ConnectionEdge, Double> alloc150 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 150.0);
        Assertions.assertEquals(60.0, alloc150.get(edge1), 0.001);
        Assertions.assertEquals(60.0, alloc150.get(edge2), 0.001);
        Assertions.assertEquals(30.0, alloc150.get(edge3), 0.001);

        // Case 3: Inflow = 180/s -> M1 gets 60, M2 gets 60, M3 gets 60
        Map<ApiModelGraph.ConnectionEdge, Double> alloc180 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 180.0);
        Assertions.assertEquals(60.0, alloc180.get(edge1), 0.001);
        Assertions.assertEquals(60.0, alloc180.get(edge2), 0.001);
        Assertions.assertEquals(60.0, alloc180.get(edge3), 0.001);

        // Case 4: Inflow = 40/s -> M1 gets 40, M2 gets 0, M3 gets 0
        Map<ApiModelGraph.ConnectionEdge, Double> alloc40 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 40.0);
        Assertions.assertEquals(40.0, alloc40.get(edge1), 0.001);
        Assertions.assertEquals(0.0, alloc40.get(edge2), 0.001);
        Assertions.assertEquals(0.0, alloc40.get(edge3), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Priority split divides tier flow proportionally when edges share the same priority")
    void testPrioritySplitSamePriorityTies() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "Machine 1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 60));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "Machine 2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 60));
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "Machine 3", 20, 30, ApiModelTypes.Voltage.LV);
        m3.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 60));
        graph.addNode(m3);

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 2);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 1);
        ApiModelGraph.ConnectionEdge edge3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0, 0.0, 1);
        graph.addConnection(edge1);
        graph.addConnection(edge2);
        graph.addConnection(edge3);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 120.0);
        Assertions.assertEquals(60.0, alloc.get(edge1), 0.001);
        Assertions.assertEquals(30.0, alloc.get(edge2), 0.001);
        Assertions.assertEquals(30.0, alloc.get(edge3), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Priority split directs leftover surplus to Void Sink")
    void testPrioritySplitSurplusWithVoidSink() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 60));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 60));
        graph.addNode(m2);

        ApiModelNode voidSink = ApiModelNode.createReroute(0, 0);
        voidSink.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        graph.addNode(voidSink);

        ApiModelGraph.ConnectionEdge edge1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 2);
        ApiModelGraph.ConnectionEdge edge2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 1);
        ApiModelGraph.ConnectionEdge edgeVoid = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, voidSink.getId(), 0, 0.0, 0);
        graph.addConnection(edge1);
        graph.addConnection(edge2);
        graph.addConnection(edgeVoid);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 150.0);
        Assertions.assertEquals(60.0, alloc.get(edge1), 0.001);
        Assertions.assertEquals(60.0, alloc.get(edge2), 0.001);
        Assertions.assertEquals(30.0, alloc.get(edgeVoid), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Priority split assigns full flow to highest priority when downstream demand is zero")
    void testPrioritySplitZeroDemandDownstream() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        graph.addNode(junction);

        ApiModelNode r1 = ApiModelNode.createReroute(0, 0);
        graph.addNode(r1);
        ApiModelNode r2 = ApiModelNode.createReroute(0, 0);
        graph.addNode(r2);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, r1.getId(), 0, 0.0, 10);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, r2.getId(), 0, 0.0, 5);
        graph.addConnection(e1);
        graph.addConnection(e2);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 50.0);
        Assertions.assertEquals(50.0, alloc.get(e1), 0.001);
        Assertions.assertEquals(0.0, alloc.get(e2), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Equal split divides available flow evenly across active outgoing lines")
    void testEqualSplitUncapped() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 1));
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.EQUAL);
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 60));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 60));
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "M3", 20, 30, ApiModelTypes.Voltage.LV);
        m3.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 60));
        graph.addNode(m3);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0);
        ApiModelGraph.ConnectionEdge e3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0);
        graph.addConnection(e1);
        graph.addConnection(e2);
        graph.addConnection(e3);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc100 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(100.0 / 3.0, alloc100.get(e1), 0.001);
        Assertions.assertEquals(100.0 / 3.0, alloc100.get(e2), 0.001);
        Assertions.assertEquals(100.0 / 3.0, alloc100.get(e3), 0.001);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc150 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 150.0);
        Assertions.assertEquals(50.0, alloc150.get(e1), 0.001);
        Assertions.assertEquals(50.0, alloc150.get(e2), 0.001);
        Assertions.assertEquals(50.0, alloc150.get(e3), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Equal split routes excess surplus to Void Sink after demands are met")
    void testEqualSplitSurplusWithVoidSink() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 1));
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.EQUAL);
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 50));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 50));
        graph.addNode(m2);

        ApiModelNode voidSink = ApiModelNode.createReroute(0, 0);
        voidSink.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        graph.addNode(voidSink);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0);
        ApiModelGraph.ConnectionEdge eVoid = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, voidSink.getId(), 0);
        graph.addConnection(e1);
        graph.addConnection(e2);
        graph.addConnection(eVoid);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 150.0);
        Assertions.assertEquals(50.0, alloc.get(e1), 0.001);
        Assertions.assertEquals(50.0, alloc.get(e2), 0.001);
        Assertions.assertEquals(50.0, alloc.get(eVoid), 0.001);
    }

    @Test
    @DisplayName("RFC-041: ConnectionEdge NBT serialization preserves priority and fixed limit")
    void testConnectionEdgeSerializationWithPriority() {
        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge("src", 0, "dst", 1, 25.5, 7);
        CompoundTag tag = edge.serializeNBT();
        ApiModelGraph.ConnectionEdge deserialized = ApiModelGraph.ConnectionEdge.deserializeNBT(tag);

        Assertions.assertEquals("src", deserialized.fromNodeId());
        Assertions.assertEquals(0, deserialized.outputIndex());
        Assertions.assertEquals("dst", deserialized.toNodeId());
        Assertions.assertEquals(1, deserialized.inputIndex());
        Assertions.assertEquals(25.5, deserialized.fixedFlowLimit(), 0.001);
        Assertions.assertEquals(7, deserialized.priority());
    }

    @Test
    @DisplayName("RFC-041: ApiModelGraph setConnectionPriority modifies priority dynamically")
    void testFlowGraphSetConnectionPriority() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge("junc", 0, "mach", 0, 0.0, 0);
        graph.addConnection(edge);

        Assertions.assertEquals(0, graph.getConnections().get(0).priority());
        boolean updated = graph.setConnectionPriority("junc", 0, "mach", 0, 5);
        Assertions.assertTrue(updated);
        Assertions.assertEquals(5, graph.getConnections().get(0).priority());
    }

    @Test
    @DisplayName("RFC-041: ApiModelNode property serialization preserves ApiModelTypes.SplitMode")
    void testJunctionSplitModeSerialization() {
        ApiModelNode node = ApiModelNode.createReroute(0, 0);
        Assertions.assertEquals(ApiModelTypes.SplitMode.PROPORTIONAL, node.getJunctionSplitMode());

        node.setJunctionSplitMode(ApiModelTypes.SplitMode.EQUAL);
        Assertions.assertEquals(ApiModelTypes.SplitMode.EQUAL, node.getJunctionSplitMode());

        CompoundTag tag = node.getProperties().serializeNBT();
        ApiModelNode restored = ApiModelNode.createReroute(0, 0);
        restored.getProperties().deserializeNBT(tag);
        Assertions.assertEquals(ApiModelTypes.SplitMode.EQUAL, restored.getJunctionSplitMode());
    }

    @Test
    @DisplayName("RFC-041: Equal split divides flow equally across lines without demand jump discontinuity")
    void testEqualSplitUnequalDemands() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1));
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.EQUAL);
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 20));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 80));
        graph.addNode(m2);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0);
        graph.addConnection(e1);
        graph.addConnection(e2);

        // Inflow 80 -> 40.0 each
        Map<ApiModelGraph.ConnectionEdge, Double> alloc80 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 80.0);
        Assertions.assertEquals(40.0, alloc80.get(e1), 0.001);
        Assertions.assertEquals(40.0, alloc80.get(e2), 0.001);

        // Inflow 100 -> 50.0 each (no sudden drop for M1!)
        Map<ApiModelGraph.ConnectionEdge, Double> alloc100 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(50.0, alloc100.get(e1), 0.001);
        Assertions.assertEquals(50.0, alloc100.get(e2), 0.001);

        // Inflow 110 -> 55.0 each
        Map<ApiModelGraph.ConnectionEdge, Double> alloc110 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 110.0);
        Assertions.assertEquals(55.0, alloc110.get(e1), 0.001);
        Assertions.assertEquals(55.0, alloc110.get(e2), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Equal split with Void Sink absorbs surplus after unequal demands are satisfied")
    void testEqualSplitUnequalDemandsWithVoidSink() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1));
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.EQUAL);
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 20));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 80));
        graph.addNode(m2);

        ApiModelNode voidSink = ApiModelNode.createReroute(0, 0);
        voidSink.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        graph.addNode(voidSink);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0);
        ApiModelGraph.ConnectionEdge eVoid = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, voidSink.getId(), 0);
        graph.addConnection(e1);
        graph.addConnection(e2);
        graph.addConnection(eVoid);

        // Inflow 30 -> 15 each, void 0
        Map<ApiModelGraph.ConnectionEdge, Double> alloc30 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 30.0);
        Assertions.assertEquals(15.0, alloc30.get(e1), 0.001);
        Assertions.assertEquals(15.0, alloc30.get(e2), 0.001);
        Assertions.assertEquals(0.0, alloc30.get(eVoid), 0.001);

        // Inflow 60 -> M1 satisfied at 20, M2 gets remaining 40, void 0
        Map<ApiModelGraph.ConnectionEdge, Double> alloc60 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 60.0);
        Assertions.assertEquals(20.0, alloc60.get(e1), 0.001);
        Assertions.assertEquals(40.0, alloc60.get(e2), 0.001);
        Assertions.assertEquals(0.0, alloc60.get(eVoid), 0.001);

        // Inflow 100 -> M1 gets 20, M2 gets 80, void 0
        Map<ApiModelGraph.ConnectionEdge, Double> alloc100 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(20.0, alloc100.get(e1), 0.001);
        Assertions.assertEquals(80.0, alloc100.get(e2), 0.001);
        Assertions.assertEquals(0.0, alloc100.get(eVoid), 0.001);

        // Inflow 140 -> M1 gets 20, M2 gets 80, void absorbs surplus 40
        Map<ApiModelGraph.ConnectionEdge, Double> alloc140 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 140.0);
        Assertions.assertEquals(20.0, alloc140.get(e1), 0.001);
        Assertions.assertEquals(80.0, alloc140.get(e2), 0.001);
        Assertions.assertEquals(40.0, alloc140.get(eVoid), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Priority split honors priority over fixed limits (lower priority cannot steal flow)")
    void testPrioritySplitFixedLimitDoesNotStealFromHigherPriority() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 50));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 50));
        graph.addNode(m2);

        // Lower priority edge M2 has a fixed limit, higher priority M1 has no limit
        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 2);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 40.0, 1);
        graph.addConnection(e2); // Insert e2 first to test insertion order independence
        graph.addConnection(e1);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 40.0);
        Assertions.assertEquals(40.0, alloc.get(e1), 0.001, "Higher priority line must receive flow first despite lower priority having fixed limit");
        Assertions.assertEquals(0.0, alloc.get(e2), 0.001, "Lower priority line must not receive flow until higher priority is satisfied");
    }

    @Test
    @DisplayName("RFC-041: Priority split with Cap restricts line capacity and cascades remainder")
    void testPrioritySplitWithCapAndCascade() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 60));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 60));
        graph.addNode(m2);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 30.0, 2);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 1);
        graph.addConnection(e1);
        graph.addConnection(e2);

        // Inflow 50 -> M1 capped at 30, M2 receives remaining 20
        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 50.0);
        Assertions.assertEquals(30.0, alloc.get(e1), 0.001);
        Assertions.assertEquals(20.0, alloc.get(e2), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Priority split surplus does not exceed fixed cap limits")
    void testPrioritySplitSurplusDoesNotExceedCap() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1));
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 40));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 40));
        graph.addNode(m2);

        // M1 has cap 40. M2 is uncapped.
        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 40.0, 2);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 1);
        graph.addConnection(e1);
        graph.addConnection(e2);

        // Inflow 100 -> M1 gets 40 (cap enforced), uncapped M2 absorbs 20 surplus -> 60
        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(40.0, alloc.get(e1), 0.001);
        Assertions.assertEquals(60.0, alloc.get(e2), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Equal split with fixed limits caps lines and redistributes flow fairly")
    void testEqualSplitWithFixedLimits() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 1));
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.EQUAL);
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 100));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 100));
        graph.addNode(m2);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 30.0, 0);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 0);
        graph.addConnection(e1);
        graph.addConnection(e2);

        // Inflow 40 -> 20 each (20 <= 30)
        Map<ApiModelGraph.ConnectionEdge, Double> alloc40 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 40.0);
        Assertions.assertEquals(20.0, alloc40.get(e1), 0.001);
        Assertions.assertEquals(20.0, alloc40.get(e2), 0.001);

        // Inflow 80 -> M1 capped at 30, M2 receives 50
        Map<ApiModelGraph.ConnectionEdge, Double> alloc80 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 80.0);
        Assertions.assertEquals(30.0, alloc80.get(e1), 0.001);
        Assertions.assertEquals(50.0, alloc80.get(e2), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Regular machine outputs with custom priorities automatically activate priority splitting")
    void testRegularMachineOutputPrioritySplit() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode reactor = ApiModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Reactor", 20, 30, ApiModelTypes.Voltage.MV);
        reactor.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrobenzene"), "Nitrobenzene", 100));
        graph.addNode(reactor);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "Engine 1", 20, 30, ApiModelTypes.Voltage.MV);
        m1.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrobenzene"), "Nitrobenzene", 60));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "Engine 2", 20, 30, ApiModelTypes.Voltage.MV);
        m2.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrobenzene"), "Nitrobenzene", 60));
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "Engine 3", 20, 30, ApiModelTypes.Voltage.MV);
        m3.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrobenzene"), "Nitrobenzene", 60));
        graph.addNode(m3);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(reactor.getId(), 0, m1.getId(), 0, 0.0, 2);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(reactor.getId(), 0, m2.getId(), 0, 0.0, 1);
        ApiModelGraph.ConnectionEdge e3 = new ApiModelGraph.ConnectionEdge(reactor.getId(), 0, m3.getId(), 0, 0.0, 0);
        graph.addConnection(e1);
        graph.addConnection(e2);
        graph.addConnection(e3);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc100 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, reactor, 0, 100.0);
        Assertions.assertEquals(60.0, alloc100.get(e1), 0.001);
        Assertions.assertEquals(40.0, alloc100.get(e2), 0.001);
        Assertions.assertEquals(0.0, alloc100.get(e3), 0.001);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc150 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, reactor, 0, 150.0);
        Assertions.assertEquals(60.0, alloc150.get(e1), 0.001);
        Assertions.assertEquals(60.0, alloc150.get(e2), 0.001);
        Assertions.assertEquals(30.0, alloc150.get(e3), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Edge priority clamping and dynamic update preserves priority bounds")
    void testPriorityWheelScrollStep() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge("src", 0, "dst", 0, 0.0, 0);
        graph.addConnection(edge);

        int pri = edge.priority();
        int scrolledUp = Math.max(0, Math.min(99, pri + 1));
        graph.setConnectionPriority("src", 0, "dst", 0, scrolledUp);
        Assertions.assertEquals(1, graph.getConnections().get(0).priority());

        int scrolledDownBelowZero = Math.max(0, Math.min(99, 0 - 1));
        Assertions.assertEquals(0, scrolledDownBelowZero);
    }

    @Test
    @DisplayName("RFC-041: Junction in EQUAL split mode with priority tiers satisfies higher tier first and splits equal within tier")
    void testEqualSplitWithPriorityTiers() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.EQUAL);
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "M3", 20, 30, ApiModelTypes.Voltage.LV);
        m3.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m3);

        ApiModelNode m4 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m4"), "M4", 20, 30, ApiModelTypes.Voltage.LV);
        m4.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m4);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 2);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 1);
        ApiModelGraph.ConnectionEdge e3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0, 0.0, 1);
        ApiModelGraph.ConnectionEdge e4 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m4.getId(), 0, 0.0, 0);
        graph.addConnection(e1);
        graph.addConnection(e2);
        graph.addConnection(e3);
        graph.addConnection(e4);

        // Inflow 120 -> M1 (pri 2) gets 60. Remaining 60 divided equally between M2 (pri 1) and M3 (pri 1) -> 30 each. M4 gets 0.
        Map<ApiModelGraph.ConnectionEdge, Double> alloc120 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 120.0);
        Assertions.assertEquals(60.0, alloc120.get(e1), 0.001);
        Assertions.assertEquals(30.0, alloc120.get(e2), 0.001);
        Assertions.assertEquals(30.0, alloc120.get(e3), 0.001);
        Assertions.assertEquals(0.0, alloc120.get(e4), 0.001);

        // Inflow 160 -> M1 gets 60. Remaining 100 divided equally between M2 and M3 -> 50 each. M4 gets 0.
        Map<ApiModelGraph.ConnectionEdge, Double> alloc160 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 160.0);
        Assertions.assertEquals(60.0, alloc160.get(e1), 0.001);
        Assertions.assertEquals(50.0, alloc160.get(e2), 0.001);
        Assertions.assertEquals(50.0, alloc160.get(e3), 0.001);
        Assertions.assertEquals(0.0, alloc160.get(e4), 0.001);

        // Inflow 200 -> M1 gets 60. M2 and M3 fully satisfied at 60 each (120 total). Remaining 20 cascades to M4 (pri 0) -> 20.
        Map<ApiModelGraph.ConnectionEdge, Double> alloc200 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 200.0);
        Assertions.assertEquals(60.0, alloc200.get(e1), 0.001);
        Assertions.assertEquals(60.0, alloc200.get(e2), 0.001);
        Assertions.assertEquals(60.0, alloc200.get(e3), 0.001);
        Assertions.assertEquals(20.0, alloc200.get(e4), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Junction in EQUAL split mode with unequal demands within a priority tier")
    void testEqualSplitWithPriorityTiersUnequalDemands() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        junction.setJunctionSplitMode(ApiModelTypes.SplitMode.EQUAL);
        graph.addNode(junction);

        ApiModelNode m1 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m1"), "M1", 20, 30, ApiModelTypes.Voltage.LV);
        m1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m1);

        ApiModelNode m2 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m2"), "M2", 20, 30, ApiModelTypes.Voltage.LV);
        m2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 20));
        graph.addNode(m2);

        ApiModelNode m3 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m3"), "M3", 20, 30, ApiModelTypes.Voltage.LV);
        m3.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 80));
        graph.addNode(m3);

        ApiModelNode m4 = ApiModelNode.create(ResourceLocation.tryParse("gtceu:m4"), "M4", 20, 30, ApiModelTypes.Voltage.LV);
        m4.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 60));
        graph.addNode(m4);

        ApiModelGraph.ConnectionEdge e1 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m1.getId(), 0, 0.0, 2);
        ApiModelGraph.ConnectionEdge e2 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m2.getId(), 0, 0.0, 1);
        ApiModelGraph.ConnectionEdge e3 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m3.getId(), 0, 0.0, 1);
        ApiModelGraph.ConnectionEdge e4 = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, m4.getId(), 0, 0.0, 0);
        graph.addConnection(e1);
        graph.addConnection(e2);
        graph.addConnection(e3);
        graph.addConnection(e4);

        // Inflow 120 -> M1 gets 60. Remaining 60 to Tier 1 (M2 demand 20, M3 demand 80).
        // Equal split with caps: 60/2 = 30 > 20 -> M2 capped at 20. Remaining 40 to M3. M4 gets 0.
        Map<ApiModelGraph.ConnectionEdge, Double> alloc120 = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 120.0);
        Assertions.assertEquals(60.0, alloc120.get(e1), 0.001);
        Assertions.assertEquals(20.0, alloc120.get(e2), 0.001);
        Assertions.assertEquals(40.0, alloc120.get(e3), 0.001);
        Assertions.assertEquals(0.0, alloc120.get(e4), 0.001);
    }

    @Test
    @DisplayName("RFC-041: Void Sink absorbs all flow when normal priority edges have zero demand")
    void testPrioritySplitZeroDemandWithVoidSinkAbsorbsAll() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1));
        graph.addNode(junction);

        ApiModelNode idleMachine = ApiModelNode.create(ResourceLocation.tryParse("gtceu:idle"), "Idle", 20, 30, ApiModelTypes.Voltage.LV);
        graph.addNode(idleMachine);

        ApiModelNode voidSink = ApiModelNode.createReroute(0, 0);
        voidSink.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        graph.addNode(voidSink);

        ApiModelGraph.ConnectionEdge edgeIdle = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, idleMachine.getId(), 0, 0.0, 5);
        ApiModelGraph.ConnectionEdge edgeVoid = new ApiModelGraph.ConnectionEdge(junction.getId(), 0, voidSink.getId(), 0, 0.0, 0);
        graph.addConnection(edgeIdle);
        graph.addConnection(edgeVoid);

        Map<ApiModelGraph.ConnectionEdge, Double> alloc = ApiSolverLinear.Matrix.calculateOutgoingEdgeAllocations(graph, junction, 0, 100.0);
        Assertions.assertEquals(0.0, alloc.get(edgeIdle), 0.001, "Idle machine with 0 demand must not receive flow when void sink is present");
        Assertions.assertEquals(100.0, alloc.get(edgeVoid), 0.001, "Void sink must absorb 100% of flow when normal edges have zero demand");
    }

    @Test
    @DisplayName("RFC-041: Priority clamping guarantees priority remains in valid [0, 99] range")
    void testPriorityClampingBounds() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge("src", 0, "dst", 0, 0.0, 0);
        graph.addConnection(edge);

        ApiModelGraph.ConnectionEdge clampedNegative = edge.withPriority(-10);
        Assertions.assertEquals(0, clampedNegative.priority());

        ApiModelGraph.ConnectionEdge clampedHigh = edge.withPriority(250);
        Assertions.assertEquals(99, clampedHigh.priority());

        graph.setConnectionPriority("src", 0, "dst", 0, -5);
        Assertions.assertEquals(0, graph.getConnections().get(0).priority());

        graph.setConnectionPriority("src", 0, "dst", 0, 150);
        Assertions.assertEquals(99, graph.getConnections().get(0).priority());

        CompoundTag tag = new CompoundTag();
        tag.putString("fromNode", "src");
        tag.putInt("outIdx", 0);
        tag.putString("toNode", "dst");
        tag.putInt("inIdx", 0);
        tag.putInt("priority", -20);
        ApiModelGraph.ConnectionEdge deserializedNegative = ApiModelGraph.ConnectionEdge.deserializeNBT(tag);
        Assertions.assertEquals(0, deserializedNegative.priority());

        tag.putInt("priority", 500);
        ApiModelGraph.ConnectionEdge deserializedHigh = ApiModelGraph.ConnectionEdge.deserializeNBT(tag);
        Assertions.assertEquals(99, deserializedHigh.priority());
    }
}

