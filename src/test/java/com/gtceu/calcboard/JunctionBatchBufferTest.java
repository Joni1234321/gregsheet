package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Verifies RFC-020 Section 3.2.4: Junction Batch Accumulator Buffer Formulation.
 */
public class JunctionBatchBufferTest {

    @Test
    @DisplayName("RFC-020: ApiModelNode correctly sets and gets buffer properties")
    void testBufferPropertiesAccess() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junction"), "Junction", 20, 0, ApiModelTypes.Voltage.LV);
        node.setReroute(true);

        Assertions.assertFalse(node.isJunctionBuffer());
        Assertions.assertEquals(0.0, node.getJunctionBufferSize(), 0.001);

        node.setJunctionBuffer(true);
        node.setJunctionBufferSize(500.0);

        Assertions.assertTrue(node.isJunctionBuffer());
        Assertions.assertEquals(500.0, node.getJunctionBufferSize(), 0.001);
    }

    @Test
    @DisplayName("RFC-020: Junction charge duration accurately computes T_charge = B / Q_in")
    void testJunctionChargeDurationCalculation() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode producer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:continuous_producer"), "Producer", 20, 30, ApiModelTypes.Voltage.LV);
        producer.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 200));
        graph.addNode(producer);

        ApiModelNode junction = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junction"), "Junction Buffer", 20, 0, ApiModelTypes.Voltage.LV);
        junction.setReroute(true);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1));
        junction.setJunctionBuffer(true);
        junction.setJunctionBufferSize(500.0);
        graph.addNode(junction);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(producer.getId(), 0, junction.getId(), 0));

        // Inflow = 200 items/s, Buffer = 500 items -> T_charge = 500 / 200 = 2.5s
        double chargeDuration = junction.getJunctionChargeDuration(graph);
        Assertions.assertEquals(2.5, chargeDuration, 0.001);
    }

    @Test
    @DisplayName("RFC-020: Downstream batch consumer efficiency matches mass conservation eta = min(1.0, Q_in / Q_demand)")
    void testDownstreamBatchEfficiencyResolution() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode producer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:continuous_producer"), "Producer", 20, 30, ApiModelTypes.Voltage.LV);
        producer.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 200));
        graph.addNode(producer);

        ApiModelNode junction = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junction"), "Junction Buffer", 20, 0, ApiModelTypes.Voltage.LV);
        junction.setReroute(true);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1));
        junction.setJunctionBuffer(true);
        junction.setJunctionBufferSize(500.0);
        graph.addNode(junction);

        ApiModelNode consumer = ApiModelNode.create(ResourceLocation.tryParse("gtceu:batch_consumer"), "Batch Consumer", 20, 30, ApiModelTypes.Voltage.LV);
        consumer.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 200));
        graph.addNode(consumer);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(producer.getId(), 0, junction.getId(), 0));
        graph.addConnection(new ApiModelGraph.ConnectionEdge(junction.getId(), 0, consumer.getId(), 0));

        Map<String, Double> effMap = ApiSolverLinear.Matrix.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, effMap.get(consumer.getId()), 0.001, "Downstream batch consumer should operate at 100% efficiency without false starvation");
    }

    @Test
    @DisplayName("RFC-020: ApiStorageNodes serializes and restores junction buffer properties")
    void testBufferPropertiesNBTSerialization() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junction"), "Junction Buffer", 20, 0, ApiModelTypes.Voltage.LV);
        node.setReroute(true);
        node.setJunctionBuffer(true);
        node.setJunctionBufferSize(640.0);

        CompoundTag tag = ApiStorageNodes.serialize(node);
        ApiModelNode deserialized = ApiStorageNodes.deserialize(tag);

        Assertions.assertNotNull(deserialized);
        Assertions.assertTrue(deserialized.isJunctionBuffer());
        Assertions.assertEquals(640.0, deserialized.getJunctionBufferSize(), 0.001);
    }
}
