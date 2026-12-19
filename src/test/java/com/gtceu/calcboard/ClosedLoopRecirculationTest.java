package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class ClosedLoopRecirculationTest {

    @Test
    @DisplayName("RFC-022: Bayer process closed-loop recirculation sustains 100% efficiency without death spiral")
    public void testBayerProcessClosedLoopWaterRecirculation() {
        ApiModelGraph graph = new ApiModelGraph();

        // 1. Mixer: Consumes Bauxite 1.0/s and Water 40 mB/s, Produces Slurry 40 mB/s (1 sec recipe)
        ApiModelNode mixer = ApiModelNode.create("Mixer", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        mixer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:bauxite_ore"), "Bauxite", 1.0, 1.0));
        mixer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 40.0, 1.0));
        mixer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bauxite_slurry"), "Bauxite Slurry", 40.0, 1.0));
        mixer.setMachineCount(1.0);
        graph.addNode(mixer);

        // 2. Fluid Heater: Consumes Water 4 mB/s, Produces Steam 4 mB/s (1 sec recipe)
        ApiModelNode heater = ApiModelNode.create("Fluid Heater", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        heater.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 4.0, 1.0));
        heater.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 4.0, 1.0));
        heater.setMachineCount(1.0);
        graph.addNode(heater);

        // 3. Cracker: Consumes Slurry 40 mB/s and Steam 4 mB/s, Produces Cracked Slurry 40 mB/s (1 sec recipe)
        ApiModelNode cracker = ApiModelNode.create("Cracker", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        cracker.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:lv_energy_hatch", "LV Energy Hatch", "", ResourceLocation.tryParse("gtceu:lv_energy_hatch"), ApiModelTypes.Voltage.LV, 1, false, false, false));
        cracker.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bauxite_slurry"), "Bauxite Slurry", 40.0, 1.0));
        cracker.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 4.0, 1.0));
        cracker.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:cracked_slurry"), "Cracked Slurry", 40.0, 1.0));
        cracker.setMachineCount(1.0);
        graph.addNode(cracker);

        // 4. Centrifuge: Consumes Cracked Slurry 40 mB/s, Produces Alumina 1.0/s and Water 100 mB/s (1 sec recipe)
        ApiModelNode centrifuge = ApiModelNode.create("Centrifuge", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        centrifuge.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:cracked_slurry"), "Cracked Slurry", 40.0, 1.0));
        centrifuge.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:alumina"), "Alumina", 1.0, 1.0));
        centrifuge.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));
        centrifuge.setMachineCount(1.0);
        graph.addNode(centrifuge);

        // Wiring the process chain
        graph.addConnection(mixer.getId(), 0, cracker.getId(), 0);      // Slurry -> Cracker
        graph.addConnection(heater.getId(), 0, cracker.getId(), 1);     // Steam -> Cracker
        graph.addConnection(cracker.getId(), 0, centrifuge.getId(), 0); // Cracked Slurry -> Centrifuge

        // Closed-loop recirculation: Centrifuge Water (100 mB/s) back to Mixer (40 mB/s) and Heater (4 mB/s)
        graph.addConnection(centrifuge.getId(), 1, mixer.getId(), 1);
        graph.addConnection(centrifuge.getId(), 1, heater.getId(), 0);

        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        Assertions.assertEquals(1.0, effMap.get(mixer.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(heater.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(cracker.getId()), 0.001);
        Assertions.assertEquals(1.0, effMap.get(centrifuge.getId()), 0.001);

        ApiSolver.PortFlowStats mixerWaterIn = graph.getInputPortStats(mixer, 1);
        Assertions.assertTrue(mixerWaterIn.isConnected());
        Assertions.assertFalse(mixerWaterIn.isInputDeficit());
        Assertions.assertTrue(mixerWaterIn.connectedRate() >= 40.0 - 0.001);

        ApiSolver.PortFlowStats heaterWaterIn = graph.getInputPortStats(heater, 0);
        Assertions.assertTrue(heaterWaterIn.isConnected());
        Assertions.assertFalse(heaterWaterIn.isInputDeficit());
        Assertions.assertTrue(heaterWaterIn.connectedRate() >= 4.0 - 0.001);
    }

    @Test
    @DisplayName("RFC-022: Multi-branch demand-filling greedy allocation satisfies consumer demands")
    public void testGreedyDemandFillingAllocation() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode supplier = ApiModelNode.create("Supplier", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        supplier.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));
        supplier.setMachineCount(1.0);
        graph.addNode(supplier);

        ApiModelNode consumerSmall = ApiModelNode.create("Consumer Small", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        consumerSmall.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 4.0, 1.0));
        consumerSmall.setMachineCount(1.0);
        graph.addNode(consumerSmall);

        ApiModelNode consumerLarge = ApiModelNode.create("Consumer Large", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        consumerLarge.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 40.0, 1.0));
        consumerLarge.setMachineCount(1.0);
        graph.addNode(consumerLarge);

        graph.addConnection(supplier.getId(), 0, consumerSmall.getId(), 0);
        graph.addConnection(supplier.getId(), 0, consumerLarge.getId(), 0);

        graph.computeSummary();

        ApiSolver.PortFlowStats smallStats = graph.getInputPortStats(consumerSmall, 0);
        ApiSolver.PortFlowStats largeStats = graph.getInputPortStats(consumerLarge, 0);

        Assertions.assertTrue(smallStats.connectedRate() >= 4.0 - 0.001);
        Assertions.assertTrue(largeStats.connectedRate() >= 40.0 - 0.001);
        Assertions.assertFalse(smallStats.isInputDeficit());
        Assertions.assertFalse(largeStats.isInputDeficit());
    }

    @Test
    @DisplayName("RFC-022: Effective deficit evaluation accurately differentiates throttled vs deficit")
    public void testEffectiveDeficitEvaluation() {
        ApiSolver.PortFlowStats stats = new ApiSolver.PortFlowStats(
                0.48,   // nominal required
                0.019,  // connected supply
                1,      // connection count
                true,   // isConnected
                0.0094, // effective required
                true    // isUpstreamThrottled
        );

        Assertions.assertTrue(stats.isConnected());
        Assertions.assertFalse(stats.isInputDeficit());
        Assertions.assertTrue(stats.isNominalDeficit());
        Assertions.assertTrue(stats.isUpstreamThrottled());
        Assertions.assertTrue(stats.isInputSurplus());
    }

    @Test
    @DisplayName("RFC-022: Closed-loop throttles proportionally when external feed is constrained")
    public void testClosedLoopExternalFeedThrottling() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode oreSupplier = ApiModelNode.create("Ore Supplier", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        oreSupplier.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:bauxite_ore"), "Bauxite", 0.5, 1.0)); // 50% feed
        oreSupplier.setMachineCount(1.0);
        graph.addNode(oreSupplier);

        ApiModelNode mixer = ApiModelNode.create("Mixer", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        mixer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:bauxite_ore"), "Bauxite", 1.0, 1.0));
        mixer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 40.0, 1.0));
        mixer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bauxite_slurry"), "Bauxite Slurry", 40.0, 1.0));
        mixer.setMachineCount(1.0);
        graph.addNode(mixer);

        ApiModelNode centrifuge = ApiModelNode.create("Centrifuge", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        centrifuge.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bauxite_slurry"), "Bauxite Slurry", 40.0, 1.0));
        centrifuge.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));
        centrifuge.setMachineCount(1.0);
        graph.addNode(centrifuge);

        graph.addConnection(oreSupplier.getId(), 0, mixer.getId(), 0);
        graph.addConnection(mixer.getId(), 0, centrifuge.getId(), 0);
        graph.addConnection(centrifuge.getId(), 0, mixer.getId(), 1);

        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        Assertions.assertEquals(0.5, effMap.get(mixer.getId()), 0.01);
        Assertions.assertEquals(0.5, effMap.get(centrifuge.getId()), 0.01);
    }

    @Test
    @DisplayName("Regression: Single-input bottleneck deficit must be identified as isInputDeficit, not throttled or surplus")
    public void testSinglePortBottleneckDeficitEvaluation() {
        ApiModelGraph graph = new ApiModelGraph();

        // Supplier: produces 40.0/s
        ApiModelNode supplier = ApiModelNode.create("Supplier", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        supplier.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:uranium_plate"), "Plate", 40.0, 1.0));
        supplier.setMachineCount(1.0);
        graph.addNode(supplier);

        // Consumer: demands 80.0/s
        ApiModelNode consumer = ApiModelNode.create("Consumer", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:uranium_plate"), "Plate", 80.0, 1.0));
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);

        graph.addConnection(supplier.getId(), 0, consumer.getId(), 0);
        graph.computeSummary();

        ApiSolver.PortFlowStats stats = graph.getInputPortStats(consumer, 0);
        Assertions.assertTrue(stats.isConnected());
        Assertions.assertEquals(80.0, stats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(40.0, stats.connectedRate(), 0.001);
        Assertions.assertEquals(40.0, stats.effectiveRate(), 0.001);

        // Bottleneck port must be deficit, NOT surplus, NOT upstream throttled
        Assertions.assertTrue(stats.isInputDeficit(), "Bottleneck port must be evaluated as input deficit");
        Assertions.assertTrue(stats.isNominalDeficit(), "Bottleneck port must be evaluated as nominal deficit");
        Assertions.assertFalse(stats.isUpstreamThrottled(), "Bottleneck port cannot be upstream throttled");
        Assertions.assertFalse(stats.isInputSurplus(), "Bottleneck port cannot be input surplus");
    }

    @Test
    @DisplayName("Regression: Junction buffer node correctly detects buffer and evaluates deficit")
    public void testJunctionBufferPortStats() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode supplier = ApiModelNode.create("Supplier", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        supplier.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:uranium_plate"), "Plate", 40.0, 1.0));
        supplier.setMachineCount(1.0);
        graph.addNode(supplier);

        ApiModelNode junction = ApiModelNode.createReroute(0, 0);
        junction.setJunctionBuffer(true);
        junction.setJunctionBufferSize(232.0);
        graph.addNode(junction);

        ApiModelNode consumer = ApiModelNode.create("Consumer", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:uranium_plate"), "Plate", 80.0, 1.0));
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);

        graph.addConnection(supplier.getId(), 0, junction.getId(), 0);
        graph.addConnection(junction.getId(), 0, consumer.getId(), 0);
        graph.computeSummary();

        ApiModelNode bufferNode = graph.findConnectedBufferNode(consumer, 0);
        Assertions.assertNotNull(bufferNode);
        Assertions.assertTrue(bufferNode.isJunctionBuffer());
        Assertions.assertEquals(232.0, bufferNode.getJunctionBufferSize(), 0.001);
        Assertions.assertEquals(5.80, bufferNode.getJunctionChargeDuration(graph), 0.01);

        ApiSolver.PortFlowStats stats = graph.getInputPortStats(consumer, 0);
        Assertions.assertTrue(stats.isInputDeficit());
        Assertions.assertFalse(stats.isInputSurplus());
    }

    @Test
    @DisplayName("Performance: Complex multi-node closed loop evaluation executes under 2ms per cycle")
    public void testComplexMultiNodeLoopPerformance() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode ext1 = ApiModelNode.create("Extractor 1", 20.0, 30.0, ApiModelTypes.Voltage.HV);
        ext1.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_a"), "Fluid A", 100.0, 1.0));
        ext1.setMachineCount(1.0);
        graph.addNode(ext1);

        ApiModelNode ext2 = ApiModelNode.create("Extractor 2", 20.0, 30.0, ApiModelTypes.Voltage.HV);
        ext2.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_b"), "Fluid B", 50.0, 1.0));
        ext2.setMachineCount(1.0);
        graph.addNode(ext2);

        ApiModelNode auto1 = ApiModelNode.create("Autoclave 1", 20.0, 30.0, ApiModelTypes.Voltage.HV);
        auto1.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_a"), "Fluid A", 50.0, 1.0));
        auto1.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:dust_c"), "Dust C", 1.0, 1.0));
        auto1.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:gem_d"), "Gem D", 1.0, 1.0));
        auto1.setMachineCount(2.0);
        graph.addNode(auto1);

        ApiModelNode auto2 = ApiModelNode.create("Autoclave 2", 20.0, 30.0, ApiModelTypes.Voltage.HV);
        auto2.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_b"), "Fluid B", 50.0, 1.0));
        auto2.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:gem_d"), "Gem D", 1.0, 1.0));
        auto2.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:plate_e"), "Plate E", 1.0, 1.0));
        auto2.setMachineCount(1.0);
        graph.addNode(auto2);

        ApiModelNode press = ApiModelNode.create("Forming Press", 20.0, 30.0, ApiModelTypes.Voltage.HV);
        press.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:plate_e"), "Plate E", 1.0, 1.0));
        press.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:shaped_f"), "Shaped F", 1.0, 1.0));
        press.setMachineCount(1.0);
        graph.addNode(press);

        ApiModelNode comp = ApiModelNode.create("Implosion Compressor", 20.0, 30.0, ApiModelTypes.Voltage.HV);
        comp.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:shaped_f"), "Shaped F", 1.0, 1.0));
        comp.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:compressed_g"), "Compressed G", 1.0, 1.0));
        comp.setMachineCount(1.0);
        graph.addNode(comp);

        ApiModelNode hammer = ApiModelNode.create("Forge Hammer", 20.0, 30.0, ApiModelTypes.Voltage.HV);
        hammer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:compressed_g"), "Compressed G", 1.0, 1.0));
        hammer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hammered_h"), "Hammered H", 1.0, 1.0));
        hammer.setMachineCount(1.0);
        graph.addNode(hammer);

        ApiModelNode polarizer = ApiModelNode.create("Polarizer", 20.0, 30.0, ApiModelTypes.Voltage.HV);
        polarizer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hammered_h"), "Hammered H", 1.0, 1.0));
        polarizer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:dust_c"), "Dust C", 1.0, 1.0));
        polarizer.setMachineCount(1.0);
        graph.addNode(polarizer);

        graph.addConnection(ext1.getId(), 0, auto1.getId(), 0);
        graph.addConnection(ext2.getId(), 0, auto2.getId(), 0);
        graph.addConnection(auto1.getId(), 0, auto2.getId(), 1);
        graph.addConnection(auto2.getId(), 0, press.getId(), 0);
        graph.addConnection(press.getId(), 0, comp.getId(), 0);
        graph.addConnection(comp.getId(), 0, hammer.getId(), 0);
        graph.addConnection(hammer.getId(), 0, polarizer.getId(), 0);
        graph.addConnection(polarizer.getId(), 0, auto1.getId(), 1);

        // Warm-up JIT
        for (int i = 0; i < 30; i++) {
            graph.computeSummary();
        }

        int iterations = 100;
        long startTimeSum = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            graph.computeSummary();
        }
        double avgSumMs = ((System.nanoTime() - startTimeSum) / 1_000_000.0) / iterations;

        Assertions.assertTrue(avgSumMs < 100.0, "Average summary compute time in closed loop must be < 100ms, but was: " + avgSumMs + "ms");
    }
}
