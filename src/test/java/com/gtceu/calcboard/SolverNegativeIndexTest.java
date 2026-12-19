package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class SolverNegativeIndexTest {

    private ApiModelNode createProducer() {
        ApiModelNode producer = ApiModelNode.create("Test Producer", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        producer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 4.0, 1.0));
        producer.setMachineCount(1.0);
        return producer;
    }

    private ApiModelNode createConsumer() {
        ApiModelNode consumer = ApiModelNode.create("Test Consumer", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 2.0, 1.0));
        consumer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_plate"), "Iron Plate", 1.0, 1.0));
        consumer.setMachineCount(1.0);
        return consumer;
    }

    @Test
    @DisplayName("RFC-058: ApiSolverLinear.TwoStage safely skips edges with negative port indices without IOOBE")
    public void testTwoStageLinearFlowSolverNegativeIndex() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode p = createProducer();
        ApiModelNode c = createConsumer();
        graph.addNode(p);
        graph.addNode(c);

        graph.addConnection(p.getId(), -1, c.getId(), 0);
        graph.addConnection(p.getId(), 0, c.getId(), -1);

        Assertions.assertDoesNotThrow(() -> {
            ApiSolverLinear.TwoStage.SolveResult res = ApiSolverLinear.TwoStage.solve(graph, c, true);
            Assertions.assertNotNull(res);
        });
    }

    @Test
    @DisplayName("RFC-058: ApiSolverHarmonize returns default ratio on negative port indices without IOOBE")
    public void testHarmonizedRatioOptimizerNegativeIndex() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode p = createProducer();
        ApiModelNode p2 = createProducer();
        ApiModelNode c = createConsumer();
        graph.addNode(p);
        graph.addNode(p2);
        graph.addNode(c);

        // Edge with negative port index from alternate producer p2
        graph.addConnection(p2.getId(), -1, c.getId(), 0);

        Assertions.assertDoesNotThrow(() -> {
            double r1 = ApiSolverHarmonize.calculateConsumerMatchCount(graph, p, -1, c, 0);
            Assertions.assertEquals(1.0, r1);

            double r2 = ApiSolverHarmonize.calculateConsumerMatchCount(graph, p, 0, c, -1);
            Assertions.assertEquals(1.0, r2);

            // Valid indices but graph contains corrupted edge on p2 -> tests calculateAlternateIncomingSupply guard
            double rValid = ApiSolverHarmonize.calculateConsumerMatchCount(graph, p, 0, c, 0);
            Assertions.assertTrue(rValid > 0.0);

            double r3 = ApiSolverHarmonize.calculateProducerMatchCount(graph, p, -1, c, 0);
            Assertions.assertEquals(1.0, r3);

            double r4 = ApiSolverHarmonize.calculateProducerMatchCount(graph, p, 0, c, -1);
            Assertions.assertEquals(1.0, r4);
        });
    }

    @Test
    @DisplayName("RFC-058: ApiSolverBalance and ApiSolverBalance.Traverser handle negative indices without IOOBE")
    public void testAutoRatioFlowTraverserNegativeIndex() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode p = createProducer();
        ApiModelNode c = createConsumer();
        graph.addNode(p);
        graph.addNode(c);

        graph.addConnection(p.getId(), -1, c.getId(), 0);
        graph.addConnection(p.getId(), 0, c.getId(), -1);

        Assertions.assertDoesNotThrow(() -> {
            double demand = ApiSolverBalance.Traverser.calculateTotalConnectedPortDemand(graph, p, 0);
            Assertions.assertTrue(demand >= 0.0);

            // Test direct negative port query
            double negativeDemand = ApiSolverBalance.Traverser.calculateTotalConnectedPortDemand(graph, p, -1);
            Assertions.assertEquals(0.0, negativeDemand);

            double supply = ApiSolverBalance.Traverser.calculateEffectiveIncomingSupply(graph, c, 0, null);
            Assertions.assertTrue(supply >= 0.0);

            // Test direct negative port query
            double negativeSupply = ApiSolverBalance.Traverser.calculateEffectiveIncomingSupply(graph, c, -1, null);
            Assertions.assertEquals(0.0, negativeSupply);
        });
    }

    @Test
    @DisplayName("RFC-058: ApiSolverLinear.MassBalance handles negative indices without IOOBE")
    public void testMassBalanceSolverNegativeIndex() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode p = createProducer();
        ApiModelNode c = createConsumer();
        graph.addNode(p);
        graph.addNode(c);

        graph.addConnection(p.getId(), -1, c.getId(), 0);
        graph.addConnection(p.getId(), 0, c.getId(), -1);

        Assertions.assertDoesNotThrow(() -> {
            Map<String, Double> res = ApiSolverLinear.MassBalance.solve(graph, c, 1.0);
        });
    }
}
