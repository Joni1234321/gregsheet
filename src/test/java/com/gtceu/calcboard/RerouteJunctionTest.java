package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class RerouteJunctionTest {

    @Test
    public void testRerouteNodeCreationAndZeroCost() {
        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 200.0);
        Assertions.assertTrue(reroute.isReroute());
        Assertions.assertEquals(100.0, reroute.getPosX(), 0.001);
        Assertions.assertEquals(200.0, reroute.getPosY(), 0.001);
        Assertions.assertEquals(32, reroute.getCardWidth());
        Assertions.assertEquals(32, reroute.getCardHeight());
        Assertions.assertEquals(0.0, reroute.getBaseEUt(), 0.001);
        Assertions.assertEquals(0.0, reroute.getBaseDurationTicks(), 0.001);

        ApiModelGraph graph = new ApiModelGraph();
        graph.addNode(reroute);

        ApiSolverSummary.Balance summary = graph.computeSummary();
        Assertions.assertEquals(0, summary.totalMachineCount());
        Assertions.assertEquals(0.0, summary.totalEUt(), 0.001);
    }

    @Test
    public void testRerouteDynamicIngredientBinding() {
        ApiModelNode reroute = ApiModelNode.createReroute(50.0, 50.0);
        ApiModelRecipe.Stack dummySteam = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0);

        reroute.bindRerouteIngredient(dummySteam);
        Assertions.assertEquals(1, reroute.getInputs().size());
        Assertions.assertEquals(1, reroute.getOutputs().size());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:steam"), reroute.getInputs().get(0).getId());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:steam"), reroute.getOutputs().get(0).getId());
        Assertions.assertEquals("Steam", reroute.getInputs().get(0).getDisplayName());
        Assertions.assertEquals(500.0, reroute.getInputs().get(0).getAmount(), 0.001);

        reroute.unbindRerouteIngredient();
        Assertions.assertTrue(reroute.getInputs().isEmpty());
        Assertions.assertTrue(reroute.getOutputs().isEmpty());
    }

    @Test
    public void testAutoRatioPropagationThroughReroute() {
        ApiModelGraph graph = new ApiModelGraph();

        // 1. Producer: Produces 100 Steam/s at count = 1.0 (20 ticks per cycle -> 1 cycle/s = 100 Steam/s)
        ApiModelNode producer = ApiModelNode.create("Boiler", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        producer.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 100.0));
        producer.setMachineCount(1.0);
        graph.addNode(producer);

        // 2. Reroute Junction
        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        reroute.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 100.0));
        graph.addNode(reroute);

        // 3. Consumer: Consumes 500 Steam/s at count = 1.0 (20 ticks per cycle -> 1 cycle/s = 500 Steam/s)
        ApiModelNode consumer = ApiModelNode.create("Steam Turbine", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        consumer.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0));
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);

        // Wire producer -> reroute -> consumer
        graph.addConnection(producer.getId(), 0, reroute.getId(), 0);
        graph.addConnection(reroute.getId(), 0, consumer.getId(), 0);

        // Calculate consumer match count starting from producer
        double matchedConsumer = ApiSolver.calculateConsumerMatchCount(graph, producer, 0, reroute, 0);
        Assertions.assertEquals(1.0, matchedConsumer, 0.001);

        // Auto-ratio backwards from consumer (consumer demands 500, producer supplies 100 per machine -> producer should scale to 5.0)
        graph.autoRatioFromAnchor(consumer);
        Assertions.assertEquals(5.0, producer.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, consumer.getMachineCount(), 0.001);
    }

    @Test
    public void testRerouteNbtSerialization() {
        ApiModelNode reroute = ApiModelNode.createReroute(120.0, 240.0);
        reroute.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 4.0));

        CompoundTag tag = reroute.serializeNBT();
        Assertions.assertTrue(tag.getBoolean("isReroute"));

        ApiModelNode deserialized = ApiModelNode.deserializeNBT(tag);
        Assertions.assertTrue(deserialized.isReroute());
        Assertions.assertEquals(120.0, deserialized.getPosX(), 0.001);
        Assertions.assertEquals(240.0, deserialized.getPosY(), 0.001);
        Assertions.assertEquals(ResourceLocation.tryParse("minecraft:iron_ingot"), deserialized.getInputs().get(0).getId());
        Assertions.assertEquals(ResourceLocation.tryParse("minecraft:iron_ingot"), deserialized.getOutputs().get(0).getId());
        Assertions.assertEquals(4.0, deserialized.getInputs().get(0).getAmount(), 0.001);
    }

    @Test
    public void testTargetBatchAmountAndReset() {
        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        Assertions.assertFalse(reroute.hasTargetBatch());
        Assertions.assertEquals(0.0, reroute.getTargetBatchAmount(), 0.001);

        reroute.setTargetBatchAmount(64000.0);
        Assertions.assertTrue(reroute.hasTargetBatch());
        Assertions.assertEquals(64000.0, reroute.getTargetBatchAmount(), 0.001);

        // Reset (e.g. via Shift+RightClick)
        reroute.setTargetBatchAmount(0.0);
        Assertions.assertFalse(reroute.hasTargetBatch());
        Assertions.assertEquals(0.0, reroute.getTargetBatchAmount(), 0.001);
    }

    @Test
    public void testRerouteNodeRemovalInGraph() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode producer = ApiModelNode.create("Producer", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelNode reroute = ApiModelNode.createReroute(50.0, 50.0);
        ApiModelNode consumer = ApiModelNode.create("Consumer", 20.0, 0.0, ApiModelTypes.Voltage.LV);

        graph.addNode(producer);
        graph.addNode(reroute);
        graph.addNode(consumer);

        graph.addConnection(producer.getId(), 0, reroute.getId(), 0);
        graph.addConnection(reroute.getId(), 0, consumer.getId(), 0);

        Assertions.assertEquals(3, graph.getNodes().size());
        Assertions.assertEquals(2, graph.getConnections().size());

        // Remove reroute node
        graph.removeNode(reroute);
        Assertions.assertEquals(2, graph.getNodes().size());
        Assertions.assertNull(graph.findNodeById(reroute.getId()));
        Assertions.assertEquals(0, graph.getConnections().size(), "Connections to/from reroute must be cleaned up");
    }

    @Test
    public void testUnconnectedSourceJunctionSuppliesUnlimitedDemand() {
        ApiModelGraph graph = new ApiModelGraph();

        // Unconnected Source Junction (Raw Diamond provider)
        ApiModelNode diamondJunction = ApiModelNode.createReroute(100.0, 100.0);
        diamondJunction.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:diamond"), "Diamond", 1.0));
        graph.addNode(diamondJunction);

        // 4 downstream consumers demanding arbitrary amounts of diamond (e.g. Boilers)
        ApiModelNode boiler1 = ApiModelNode.create("Boiler 1", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:diamond"), "Diamond", 1.0));
        boiler1.setMachineCount(1.0); // 1.0 diamond/s
        graph.addNode(boiler1);

        ApiModelNode boiler2 = ApiModelNode.create("Boiler 2", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:diamond"), "Diamond", 1.0));
        boiler2.setMachineCount(4.0); // 4.0 diamond/s
        graph.addNode(boiler2);

        ApiModelNode boiler3 = ApiModelNode.create("Boiler 3", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler3.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:diamond"), "Diamond", 1.0));
        boiler3.setMachineCount(16.0); // 16.0 diamond/s
        graph.addNode(boiler3);

        ApiModelNode boiler4 = ApiModelNode.create("Boiler 4", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler4.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:diamond"), "Diamond", 1.0));
        boiler4.setMachineCount(65.0); // 65.0 diamond/s
        graph.addNode(boiler4);

        // Connect junction output (port 0) to all 4 boilers
        graph.addConnection(diamondJunction.getId(), 0, boiler1.getId(), 0);
        graph.addConnection(diamondJunction.getId(), 0, boiler2.getId(), 0);
        graph.addConnection(diamondJunction.getId(), 0, boiler3.getId(), 0);
        graph.addConnection(diamondJunction.getId(), 0, boiler4.getId(), 0);

        // Compute efficiencies: all boilers should operate at 100% without bottleneck/deficit
        var effMap = ApiSolverLinear.Matrix.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, effMap.get(boiler1.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(boiler2.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(boiler3.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(boiler4.getId()), 0.001);

        // Verify port stats
        var inStats1 = graph.getInputPortStats(boiler1, 0);
        Assertions.assertEquals(1.0, inStats1.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(1.0, inStats1.connectedRate(), 0.001);
        Assertions.assertFalse(inStats1.isInputDeficit());

        var inStats4 = graph.getInputPortStats(boiler4, 0);
        Assertions.assertEquals(65.0, inStats4.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(65.0, inStats4.connectedRate(), 0.001);
        Assertions.assertFalse(inStats4.isInputDeficit());

        // Verify junction output port stats
        var outStats = graph.getOutputPortStats(diamondJunction, 0);
        double totalDemand = 1.0 + 4.0 + 16.0 + 65.0; // 86.0 diamond/s
        Assertions.assertEquals(totalDemand, outStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(totalDemand, outStats.connectedRate(), 0.001);

        // Verify summary aggregations
        ApiSolverSummary.Balance summary = graph.computeSummary();
        ApiModelRecipe.Stack diamondKey = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:diamond"), "Diamond", 1.0);
        Assertions.assertTrue(summary.rawInputs().containsKey(diamondKey));
        Assertions.assertEquals(totalDemand, summary.rawInputs().get(diamondKey), 0.001);
    }

    @Test
    public void testShiftConnectAndAutoRatioIntoJunctionAggregatesDownstreamDemands() {
        ApiModelGraph graph = new ApiModelGraph();

        ResourceLocation diamondId = ResourceLocation.tryParse("minecraft:diamond");

        // 1. Junction Node
        ApiModelNode diamondJunction = ApiModelNode.createReroute(100.0, 100.0);
        diamondJunction.bindRerouteIngredient(ApiModelRecipe.Stack.item(diamondId, "Diamond", 1.0));
        graph.addNode(diamondJunction);

        // 2. 4 Boilers demanding 1.0, 4.0, 16.0, 65.0 Diamond/s (total 86.0 Diamond/s)
        ApiModelNode boiler1 = ApiModelNode.create("Boiler 1", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler1.getInputs().add(ApiModelRecipe.Stack.item(diamondId, "Diamond", 1.0));
        boiler1.setMachineCount(1.0);
        graph.addNode(boiler1);

        ApiModelNode boiler2 = ApiModelNode.create("Boiler 2", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler2.getInputs().add(ApiModelRecipe.Stack.item(diamondId, "Diamond", 1.0));
        boiler2.setMachineCount(4.0);
        graph.addNode(boiler2);

        ApiModelNode boiler3 = ApiModelNode.create("Boiler 3", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler3.getInputs().add(ApiModelRecipe.Stack.item(diamondId, "Diamond", 1.0));
        boiler3.setMachineCount(16.0);
        graph.addNode(boiler3);

        ApiModelNode boiler4 = ApiModelNode.create("Boiler 4", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler4.getInputs().add(ApiModelRecipe.Stack.item(diamondId, "Diamond", 1.0));
        boiler4.setMachineCount(65.0);
        graph.addNode(boiler4);

        graph.addConnection(diamondJunction.getId(), 0, boiler1.getId(), 0);
        graph.addConnection(diamondJunction.getId(), 0, boiler2.getId(), 0);
        graph.addConnection(diamondJunction.getId(), 0, boiler3.getId(), 0);
        graph.addConnection(diamondJunction.getId(), 0, boiler4.getId(), 0);

        // 3. Sieve producing 0.4 Diamond/s per machine (duration: 40s = 800 ticks, amount: 16)
        ApiModelNode sieve = ApiModelNode.create("Mechanical Sieve", 800.0, 30.0, ApiModelTypes.Voltage.LV);
        sieve.getOutputs().add(ApiModelRecipe.Stack.item(diamondId, "Diamond", 16.0));
        sieve.setMachineCount(1.0);
        graph.addNode(sieve);

        // Shift-connect sieve -> diamondJunction: calculateProducerMatchCount
        double matchedCount = ApiSolver.calculateProducerMatchCount(graph, sieve, 0, diamondJunction, 0);
        // Total demand is 86.0 / (16.0 / 40.0 = 0.4/s) = 215 machines!
        Assertions.assertEquals(215.0, matchedCount, 0.001);

        sieve.setMachineCount(matchedCount);
        graph.addConnection(sieve.getId(), 0, diamondJunction.getId(), 0);

        // Verify all 4 boilers are 100% satisfied
        var effMap = ApiSolverLinear.Matrix.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, effMap.get(boiler1.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(boiler2.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(boiler3.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(boiler4.getId()), 0.001);

        // Verify sieve output port stats matches junction downstream demand exactly
        var sieveOutStats = graph.getOutputPortStats(sieve, 0);
        Assertions.assertEquals(86.0, sieveOutStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(86.0, sieveOutStats.connectedRate(), 0.001,
                "Sieve output port demanded rate must equal total downstream demand of 86.0/s through junction!");
        Assertions.assertTrue(sieveOutStats.isBalanced());

        var junctionOutStats = graph.getOutputPortStats(diamondJunction, 0);
        Assertions.assertEquals(86.0, junctionOutStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(86.0, junctionOutStats.connectedRate(), 0.001);
    }
}


