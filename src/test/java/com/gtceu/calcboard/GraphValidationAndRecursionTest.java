package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class GraphValidationAndRecursionTest {

    @Test
    public void testCleanupConnectionsPreservesAlternativeMatches() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode producer = ApiModelNode.create("Producer", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        producer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_plate"), "Iron Plate", 1.0));
        graph.addNode(producer);

        ApiModelNode consumer = ApiModelNode.create("Consumer", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack tagInput = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("forge:plates/iron"), "Iron Plates Tag", 1.0);
        tagInput.setAlternatives(List.of(ResourceLocation.tryParse("gtceu:iron_plate"), ResourceLocation.tryParse("minecraft:iron_ingot")));
        consumer.addInput(tagInput);
        graph.addNode(consumer);

        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);
        Assertions.assertEquals(1, graph.getConnections().size());

        boolean removed = graph.cleanupInvalidConnections();
        Assertions.assertFalse(removed);
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testCleanupConnectionsPreservesUnboundReroute() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode producer = ApiModelNode.create("Producer", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        producer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        graph.addNode(producer);

        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        graph.addNode(reroute);

        graph.addConnection(producer.getId(), 0, reroute.getId(), 0);
        Assertions.assertEquals(1, graph.getConnections().size());

        boolean removed = graph.cleanupInvalidConnections();
        Assertions.assertFalse(removed);
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testCleanupConnectionsPreservesStressUnits() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode motor = ApiModelNode.create("Motor", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        motor.addOutput(ApiModelRecipe.Stack.stressUnit(256.0));
        graph.addNode(motor);

        ApiModelNode mill = ApiModelNode.create("Mill", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        mill.addInput(ApiModelRecipe.Stack.stressUnit(256.0));
        graph.addNode(mill);

        graph.addConnection(motor.getId(), 0, mill.getId(), 0);
        Assertions.assertEquals(1, graph.getConnections().size());

        boolean removed = graph.cleanupInvalidConnections();
        Assertions.assertFalse(removed);
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testCleanupConnectionsRemovesIncompatible() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode producer = ApiModelNode.create("Producer", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        producer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        graph.addNode(producer);

        ApiModelNode consumer = ApiModelNode.create("Consumer", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold Ingot", 1.0));
        graph.addNode(consumer);

        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);
        Assertions.assertEquals(1, graph.getConnections().size());

        boolean removed = graph.cleanupInvalidConnections();
        Assertions.assertTrue(removed);
        Assertions.assertEquals(0, graph.getConnections().size());
    }

    @Test
    public void testCircularSubGraphSerializationTerminatesSafely() {
        ApiModelGraph graphA = new ApiModelGraph();
        ApiModelNode moduleA = ApiModelNode.create("Module A", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        moduleA.setModule(true);
        graphA.addNode(moduleA);

        ApiModelGraph graphB = new ApiModelGraph();
        ApiModelNode moduleB = ApiModelNode.create("Module B", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        moduleB.setModule(true);
        graphB.addNode(moduleB);

        moduleA.setSubGraph(graphB);
        moduleB.setSubGraph(graphA);

        Assertions.assertDoesNotThrow(() -> {
            CompoundTag tag = graphA.serializeNBT();
            Assertions.assertNotNull(tag);
        });

        Assertions.assertDoesNotThrow(() -> {
            ApiModelNode copy = moduleA.copy();
            Assertions.assertNotNull(copy);
        });
    }

    @Test
    public void testCircularSubGraphSummaryTerminatesSafely() {
        ApiModelGraph graphA = new ApiModelGraph();
        ApiModelNode moduleA = ApiModelNode.create("Module A", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        moduleA.setModule(true);
        graphA.addNode(moduleA);

        ApiModelGraph graphB = new ApiModelGraph();
        ApiModelNode moduleB = ApiModelNode.create("Module B", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        moduleB.setModule(true);
        graphB.addNode(moduleB);

        moduleA.setSubGraph(graphB);
        moduleB.setSubGraph(graphA);

        Assertions.assertDoesNotThrow(() -> {
            ApiSolverSummary.Balance summary = ApiSolverSummary.computeSummary(graphA, false);
            Assertions.assertNotNull(summary);
        });
    }

    @Test
    public void testCircularSubGraphBOMTerminatesSafely() {
        ApiModelGraph graphA = new ApiModelGraph();
        ApiModelNode moduleA = ApiModelNode.create("Module A", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        moduleA.setModule(true);
        graphA.addNode(moduleA);

        ApiModelGraph graphB = new ApiModelGraph();
        ApiModelNode moduleB = ApiModelNode.create("Module B", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        moduleB.setModule(true);
        graphB.addNode(moduleB);

        moduleA.setSubGraph(graphB);
        moduleB.setSubGraph(graphA);

        Assertions.assertDoesNotThrow(() -> {
            ApiCatalogParts.Summary bom = ApiCatalogParts.calculateBOM(graphA, false);
            Assertions.assertNotNull(bom);
        });
    }

    @Test
    public void testDeepSubGraphTerminatesAtDepthLimit() {
        ApiModelGraph root = new ApiModelGraph();
        ApiModelGraph current = root;

        for (int i = 0; i < 25; i++) {
            ApiModelNode module = ApiModelNode.create("Sub " + i, 100.0, 32.0, ApiModelTypes.Voltage.LV);
            module.setModule(true);
            ApiModelGraph next = new ApiModelGraph();
            module.setSubGraph(next);
            current.addNode(module);
            current = next;
        }

        Assertions.assertDoesNotThrow(() -> {
            CompoundTag tag = root.serializeNBT();
            Assertions.assertNotNull(tag);
        });

        Assertions.assertDoesNotThrow(() -> {
            ApiSolverSummary.Balance summary = ApiSolverSummary.computeSummary(root, false);
            Assertions.assertNotNull(summary);
        });

        Assertions.assertDoesNotThrow(() -> {
            ApiCatalogParts.Summary bom = ApiCatalogParts.calculateBOM(root, false);
            Assertions.assertNotNull(bom);
        });
    }
}
