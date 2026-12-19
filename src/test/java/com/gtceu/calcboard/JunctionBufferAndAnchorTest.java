package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class JunctionBufferAndAnchorTest {

    @Test
    public void testVoidSinkSpillwayPriority() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation ironId = ResourceLocation.tryParse("minecraft:iron_ingot");

        ApiModelNode producer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:macerator"), "Producer", 20, 30, ApiModelTypes.Voltage.LV);
        producer.getOutputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(producer);

        ApiModelNode consumer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:furnace"), "Consumer", 20, 30, ApiModelTypes.Voltage.LV);
        consumer.getInputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 0.8));
        graph.addNode(consumer);

        ApiModelNode voidSink = ApiModelNode.createReroute(100, 100);
        voidSink.bindRerouteIngredient(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        voidSink.setSupplyMode(ApiModelTypes.Supply.VOID_SINK);
        graph.addNode(voidSink);

        ApiModelGraph.ConnectionEdge edgeToConsumer = new ApiModelGraph.ConnectionEdge(producer.getId(), 0, consumer.getId(), 0);
        ApiModelGraph.ConnectionEdge edgeToVoid = new ApiModelGraph.ConnectionEdge(producer.getId(), 0, voidSink.getId(), 0);
        graph.addConnection(edgeToConsumer);
        graph.addConnection(edgeToVoid);

        Map<ApiModelGraph.ConnectionEdge, Double> allocations = ApiSolverEdges.calculateOutgoingEdgeAllocations(
                graph, producer, 0, 1.0, null, (ApiSolverEdges.CachedEdgeIndex) null
        );

        Assertions.assertEquals(0.8, allocations.getOrDefault(edgeToConsumer, 0.0), 1e-4);
        Assertions.assertEquals(0.2, allocations.getOrDefault(edgeToVoid, 0.0), 1e-4);

        Map<ApiModelGraph.ConnectionEdge, Double> starvedAllocations = ApiSolverEdges.calculateOutgoingEdgeAllocations(
                graph, producer, 0, 0.5, null, (ApiSolverEdges.CachedEdgeIndex) null
        );

        Assertions.assertEquals(0.5, starvedAllocations.getOrDefault(edgeToConsumer, 0.0), 1e-4);
        Assertions.assertEquals(0.0, starvedAllocations.getOrDefault(edgeToVoid, 0.0), 1e-4);
    }

    @Test
    public void testSupplyJunctionAnchorDownstreamScaling() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation waterId = ResourceLocation.tryParse("minecraft:water");

        ApiModelNode supplyJunction = ApiModelNode.createReroute(50, 50);
        supplyJunction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(waterId, "Water", 1000.0));
        supplyJunction.setSupplyMode(ApiModelTypes.Supply.FIXED_RATE);
        supplyJunction.setExternalSupplyRate(1000.0);
        supplyJunction.setBaseNode(true);
        graph.addNode(supplyJunction);

        ApiModelNode boiler = ApiModelNode.create(ResourceLocation.tryParse("gtceu:boiler"), "Boiler", 20, 30, ApiModelTypes.Voltage.LV);
        boiler.getInputs().add(ApiModelRecipe.Stack.fluid(waterId, "Water", 250.0));
        boiler.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 250.0));
        boiler.setMachineCount(1.0);
        graph.addNode(boiler);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(supplyJunction.getId(), 0, boiler.getId(), 0));

        ApiSolverBalance.autoRatioFromAnchor(graph, supplyJunction, true);

        Assertions.assertEquals(1.0, supplyJunction.getMachineCount(), 1e-4);
        Assertions.assertEquals(4.0, boiler.getMachineCount(), 1e-4);
    }

    @Test
    public void testDrainJunctionAnchorUpstreamScaling() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation quartzId = ResourceLocation.tryParse("minecraft:quartz");

        ApiModelNode producer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:sifter"), "Sifter", 20, 30, ApiModelTypes.Voltage.LV);
        producer.getOutputs().add(ApiModelRecipe.Stack.item(quartzId, "Quartz", 0.5));
        producer.setMachineCount(1.0);
        graph.addNode(producer);

        ApiModelNode drainJunction = ApiModelNode.createReroute(120, 120);
        drainJunction.bindRerouteIngredient(ApiModelRecipe.Stack.item(quartzId, "Quartz", 1.0));
        drainJunction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        drainJunction.setExternalDrainRate(2.0);
        drainJunction.setBaseNode(true);
        graph.addNode(drainJunction);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(producer.getId(), 0, drainJunction.getId(), 0));

        ApiSolverBalance.autoRatioFromAnchor(graph, drainJunction, true);

        Assertions.assertEquals(1.0, drainJunction.getMachineCount(), 1e-4);
        Assertions.assertEquals(4.0, producer.getMachineCount(), 1e-4);
    }

    @Test
    public void testPolarizerBranchWithFixedDrainAllocationAndNetSurplus() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation shardId = ResourceLocation.tryParse("gtceu:nether_star_shard");

        ApiModelNode polarizer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:polarizer"), "Polarizer", 20, 30, ApiModelTypes.Voltage.LV);
        polarizer.getOutputs().add(ApiModelRecipe.Stack.item(shardId, "Shard", 1.0));
        polarizer.setMachineCount(1.0);
        graph.addNode(polarizer);

        double singleDemand = 0.8333 / 4.0;
        for (int i = 0; i < 4; i++) {
            ApiModelNode consumer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:assembler"), "Consumer " + i, 20, 30, ApiModelTypes.Voltage.LV);
            consumer.getInputs().add(ApiModelRecipe.Stack.item(shardId, "Shard", singleDemand));
            consumer.setMachineCount(1.0);
            graph.addNode(consumer);
            graph.addConnection(new ApiModelGraph.ConnectionEdge(polarizer.getId(), 0, consumer.getId(), 0));
        }

        ApiModelNode drainJunction = ApiModelNode.createReroute(200, 200);
        drainJunction.bindRerouteIngredient(ApiModelRecipe.Stack.item(shardId, "Shard", 1.0));
        drainJunction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        drainJunction.setExternalDrainRate(0.1667);
        graph.addNode(drainJunction);
        ApiModelGraph.ConnectionEdge drainEdge = new ApiModelGraph.ConnectionEdge(polarizer.getId(), 0, drainJunction.getId(), 0);
        graph.addConnection(drainEdge);

        Map<ApiModelGraph.ConnectionEdge, Double> allocations = ApiSolverEdges.calculateOutgoingEdgeAllocations(
                graph, polarizer, 0, 1.0, null, (ApiSolverEdges.CachedEdgeIndex) null
        );

        Assertions.assertEquals(0.1667, allocations.getOrDefault(drainEdge, 0.0), 1e-4);

        double inflow = ApiSolverEta.calculateNetInflowRate(graph, drainJunction, 0);
        Assertions.assertEquals(0.1667, inflow, 1e-4);

        double netSurplus = inflow - drainJunction.getExternalDrainRate();
        Assertions.assertEquals(0.0, netSurplus, 1e-4);
    }
}
