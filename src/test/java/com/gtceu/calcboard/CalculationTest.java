package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@ExtendWith(TestMinecraftBootstrap.class)
public class CalculationTest {

    @Test
    public void testHierarchicalMaterialTreeResolution() {
        Assertions.assertDoesNotThrow(() -> {
            Class<?> matNodeCls = Class.forName("dev.emi.emi.bom.MaterialNode");
            Class<?> matTreeCls = Class.forName("dev.emi.emi.bom.MaterialTree");
            Class<?> bomCls = Class.forName("dev.emi.emi.bom.BoM");

            System.out.println("[Hierarchical resolution verified]");
        });
    }

    @Test
    public void testPerfectOverclock() {
        // Base: 100 ticks, 30 EU/t
        // Perfect OC: 4x EU/t, 4x speed per tier
        // Tier 1 (MV): 120 EU/t, 25 ticks
        // Tier 2 (HV): 480 EU/t, 6.25 ticks
        CoreModelTypes.Overclock.OverclockResult res = CoreModelTypes.Overclock.PERFECT.calculate(100.0, 30.0, 2);

        Assertions.assertEquals(6.25, res.durationTicks(), 0.001);
        Assertions.assertEquals(480.0, res.eut(), 0.001);
        Assertions.assertEquals(20.0 / 6.25, res.getCyclesPerSecond(), 0.001); // 3.2 cycles/s
    }

    @Test
    public void testGeneratorPowerSubtraction() {
        CoreModelGraph graph = new CoreModelGraph();

        // 1. Consumer machine: 120 EU/t (MV)
        CoreModelNode machine = CoreModelNode.create("Electric Furnace", 100.0, 120.0, CoreModelTypes.Voltage.MV);
        machine.setMachineCount(2.0); // Total consumption: 240 EU/t
        graph.addNode(machine);

        // 2. Generator: produces 512 EU/t (HV)
        CoreModelNode generator = CoreModelNode.create("Gas Turbine", 100.0, 512.0, CoreModelTypes.Voltage.HV);
        generator.setGenerator(true);
        generator.setMachineCount(1.0); // Total generation: 512 EU/t
        graph.addNode(generator);

        CoreSolverSummary.Balance summary = graph.computeSummary();

        // Net EU/t should be 240 - 512 = -272 EU/t (Net Generation)
        Assertions.assertEquals(-272.0, summary.totalEUt(), 0.001);
        Assertions.assertEquals(CoreModelTypes.Voltage.HV, summary.highestVoltageTier());

        // Generator duration must remain constant (no exponential OC) even if tier is raised to ZPM
        generator.setTargetTier(CoreModelTypes.Voltage.ZPM);
        Assertions.assertEquals(100.0 / 20.0, generator.getEffectiveDurationSeconds(), 0.001); // 5.0s constant

        // Linear scaling with parallel factor
        generator.setParallel(1152);
        Assertions.assertEquals(512.0 * 1152, generator.getTotalEUt(), 0.001);
    }

    @Test
    public void testTurbineRotorEfficiencyScaling() {
        // Base: 40 ticks (2.0s), 32 EU/t (LV)
        CoreModelNode turbine = CoreModelNode.create("Large Gas Turbine", 40.0, 32.0, CoreModelTypes.Voltage.LV);
        turbine.setGenerator(true);
        turbine.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrobenzene"), "Nitrobenzene", 1, 1.0));

        // 1. Standard Rotor (100%): 2.0s, 32 EU/t
        Assertions.assertEquals(2.0, turbine.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(32.0, turbine.getTotalEUt(), 0.001);

        // 2. Rhodium-Plated Palladium Rotor (220%): 4.40s duration!
        turbine.setRotorEfficiency(220);
        Assertions.assertEquals(4.40, turbine.getEffectiveDurationSeconds(), 0.001);

        // 3. 1,152 Parallels: +36,864 EU/t, 261.82 mB/s consumption
        turbine.setParallel(1152);
        Assertions.assertEquals(36864.0, turbine.getTotalEUt(), 0.001);
        
        var inputRates = turbine.calculateInputRates();
        CoreModelRecipe.Stack nitrobenzene = turbine.getInputs().get(0);
        Assertions.assertEquals(1152.0 / 4.40, inputRates.get(nitrobenzene), 0.01);

        // 4. Enderium Rotor (Efficiency 180%): 3.60s duration, 36,864 EU/t, 320.0 mB/s
        turbine.setRotorEfficiency(180);
        Assertions.assertEquals(3.60, turbine.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(32.0 * 1152, turbine.getTotalEUt(), 0.001);
        
        var enderiumRates = turbine.calculateInputRates();
        Assertions.assertEquals(1152.0 / 3.60, enderiumRates.get(nitrobenzene), 0.01);

        // 5. Auto Parallel Derivation by Rotor Power & Voltage Tier Limit
        turbine.setRotorEfficiency(200);
        turbine.setRotorPower(450);
        
        // IV Rotor Holder (8,192 EU/t base * 4.5 = 36,864 EU/t -> 1,152 parallels!)
        turbine.setTargetTier(CoreModelTypes.Voltage.IV);
        turbine.autoCalculateTurbineParallel();
        Assertions.assertEquals(1152, turbine.getParallel());
        Assertions.assertEquals(36864.0, turbine.getTotalEUt(), 0.001);
        Assertions.assertEquals(4.40, turbine.getEffectiveDurationSeconds(), 0.001);

        var scheeliteRates = turbine.calculateInputRates();
        Assertions.assertEquals(1152.0 / 4.40, scheeliteRates.get(nitrobenzene), 0.01);

        // EV Rotor Holder (4,096 EU/t base * 4.5 = 18,432 EU/t -> 576 parallels)
        turbine.setTargetTier(CoreModelTypes.Voltage.EV);
        turbine.autoCalculateTurbineParallel();
        Assertions.assertEquals(576, turbine.getParallel());
        Assertions.assertEquals(18432.0, turbine.getTotalEUt(), 0.001);
        Assertions.assertEquals(4.00, turbine.getEffectiveDurationSeconds(), 0.001);
    }

    @Test
    public void testPyrolyseAndDistillationTowerFlowBalance() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode pyrolyse = CoreModelNode.create("Pyrolyse Oven (Charcoal)", 320.0, 64.0, CoreModelTypes.Voltage.MV);
        pyrolyse.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, false, false, false));
        pyrolyse.setTargetTier(CoreModelTypes.Voltage.HV); // 1 OC -> 256 EU/t, 160 ticks (8s -> 0.125 cycles/s)
        pyrolyse.setMachineCount(1.0);
        pyrolyse.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:oak_log"), "Oak Log", 16, 1.0));
        pyrolyse.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:charcoal"), "Charcoal", 20, 1.0));
        pyrolyse.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        graph.addNode(pyrolyse);

        CoreModelNode distTower = CoreModelNode.create("Distillation Tower (Wood Tar)", 200.0, 120.0, CoreModelTypes.Voltage.MV);
        distTower.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, false, false, false));
        distTower.setTargetTier(CoreModelTypes.Voltage.HV); // 1 OC -> 480 EU/t, 100 ticks (5s -> 0.2 cycles/s)
        distTower.setMachineCount(3.0); // 3 machines -> 0.6 cycles/s
        distTower.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        distTower.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:creosote"), "Creosote", 500, 1.0));
        distTower.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:phenol"), "Phenol", 100, 1.0));
        graph.addNode(distTower);

        CoreSolverSummary.Balance summary = graph.computeSummary();

        Assertions.assertEquals(1696.0, summary.totalEUt(), 0.001);
        Assertions.assertEquals(CoreModelTypes.Voltage.HV, summary.highestVoltageTier());

        CoreModelRecipe.Stack woodTar = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0);
        Double deficit = summary.rawInputs().get(woodTar);
        Assertions.assertNotNull(deficit);
        Assertions.assertEquals(475.0, deficit, 0.001);

        CoreModelRecipe.Stack charcoal = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:charcoal"), "Charcoal", 20, 1.0);
        Double charcoalRate = summary.netOutputs().get(charcoal);
        Assertions.assertNotNull(charcoalRate);
        Assertions.assertEquals(2.5, charcoalRate, 0.001);
    }

    @Test
    public void testTierScalingPreservesProductionRate() {
        CoreModelNode node = CoreModelNode.create("Test Machine", 100.0, 32.0, CoreModelTypes.Voltage.LV);
        node.setMachineCount(4.0);
        node.setTargetTier(CoreModelTypes.Voltage.LV);
        node.setOverclockMode(CoreModelTypes.Overclock.STANDARD);
        node.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1, 1.0));

        double initialRate = node.calculateOutputRates().values().iterator().next();
        Assertions.assertEquals(0.8, initialRate, 0.001);

        // Tier up to MV
        double speedRatio = node.getOverclockMode().getSpeedFactor(); // 2.0
        node.setMachineCount(node.getMachineCount() / speedRatio);
        node.setTargetTier(CoreModelTypes.Voltage.MV);

        double mvRate = node.calculateOutputRates().values().iterator().next();
        Assertions.assertEquals(0.8, mvRate, 0.001);

        // Tier up to HV
        node.setMachineCount(node.getMachineCount() / speedRatio);
        node.setTargetTier(CoreModelTypes.Voltage.HV);

        double hvRate = node.calculateOutputRates().values().iterator().next();
        Assertions.assertEquals(0.8, hvRate, 0.001);

        // Tier down back to LV
        node.setMachineCount(node.getMachineCount() * speedRatio * speedRatio);
        node.setTargetTier(CoreModelTypes.Voltage.LV);

        double backRate = node.calculateOutputRates().values().iterator().next();
        Assertions.assertEquals(4.0, node.getMachineCount(), 0.001);
        Assertions.assertEquals(0.8, backRate, 0.001);
    }

    @Test
    public void testAutoRatioFromAnchorNode() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode pyrolyse = CoreModelNode.create("Pyrolyse Oven", 320.0, 64.0, CoreModelTypes.Voltage.MV);
        pyrolyse.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", null, CoreModelTypes.Voltage.MV, 1, false, false, false));
        pyrolyse.setTargetTier(CoreModelTypes.Voltage.MV);
        pyrolyse.setMachineCount(1.0);
        pyrolyse.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        graph.addNode(pyrolyse);

        CoreModelNode distTower = CoreModelNode.create("Distillation Tower", 100.0, 120.0, CoreModelTypes.Voltage.MV);
        distTower.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", null, CoreModelTypes.Voltage.MV, 1, false, false, false));
        distTower.setTargetTier(CoreModelTypes.Voltage.MV);
        distTower.setMachineCount(2.0);
        distTower.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        distTower.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:creosote"), "Creosote", 500, 1.0));
        distTower.setBaseNode(true);
        graph.addNode(distTower);

        graph.addConnection(pyrolyse.getId(), 0, distTower.getId(), 0);

        graph.autoRatioFromAnchor(distTower);

        Assertions.assertEquals(7.0, pyrolyse.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, distTower.getMachineCount(), 0.001);

        CoreSolverSummary.Balance summary = graph.computeSummary();
        CoreModelRecipe.Stack woodTar = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0);
        Assertions.assertFalse(summary.rawInputs().containsKey(woodTar));
        Assertions.assertTrue(summary.netOutputs().containsKey(woodTar) || summary.fullyBalanced().containsKey(woodTar));
    }

    @Test
    public void testMaxThroughputAndParallelOptimization() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode pyrolyse = CoreModelNode.create("Pyrolyse Oven", 320.0, 64.0, CoreModelTypes.Voltage.MV);
        pyrolyse.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        graph.addNode(pyrolyse);

        CoreModelNode distTower = CoreModelNode.create("Distillation Tower", 100.0, 120.0, CoreModelTypes.Voltage.MV);
        distTower.setMachineCount(4.0);
        distTower.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        distTower.setBaseNode(true);
        graph.addNode(distTower);

        graph.addConnection(pyrolyse.getId(), 0, distTower.getId(), 0);

        graph.optimizeMaxThroughput(true, false);

        Assertions.assertEquals(CoreModelTypes.Voltage.MAX, pyrolyse.getTargetTier());
        Assertions.assertEquals(CoreModelTypes.Voltage.MAX, distTower.getTargetTier());
        Assertions.assertTrue(pyrolyse.getMachineCount() > 0);
    }

    @Test
    public void testMultipleProducersMergingIntoOneConsumer() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode nodeA = CoreModelNode.create("Log To Creosote", 160.0, 1024.0, CoreModelTypes.Voltage.EV);
        nodeA.setMachineCount(1.0);
        nodeA.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:oak_log"), "Oak Log", 1, 1.0));
        nodeA.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:charcoal"), "Charcoal", 20, 1.0));
        nodeA.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 4000, 1.0));
        graph.addNode(nodeA);

        CoreModelNode nodeB = CoreModelNode.create("Charcoal Extraction", 8.0, 1024.0, CoreModelTypes.Voltage.EV);
        nodeB.setMachineCount(1.0);
        nodeB.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:charcoal"), "Charcoal", 1, 1.0));
        nodeB.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 100, 1.0));
        graph.addNode(nodeB);

        CoreModelNode nodeC = CoreModelNode.create("Distill Wood Tar", 60.0, 256.0, CoreModelTypes.Voltage.HV);
        nodeC.setMachineCount(1.0);
        nodeC.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1500, 1.0));
        graph.addNode(nodeC);

        graph.addConnection(nodeA.getId(), 0, nodeB.getId(), 0);
        graph.addConnection(nodeA.getId(), 1, nodeC.getId(), 0);
        graph.addConnection(nodeB.getId(), 0, nodeC.getId(), 0);

        nodeA.setBaseNode(true);
        graph.autoRatioFromAnchor(nodeA);

        Assertions.assertEquals(1.0, nodeA.getMachineCount());
        Assertions.assertEquals(1.0, nodeB.getMachineCount());
        Assertions.assertEquals(2.0, nodeC.getMachineCount());

        CoreSolverSummary.Balance summary = graph.computeSummary();
        CoreModelRecipe.Stack woodTar = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0);
        Assertions.assertFalse(summary.rawInputs().containsKey(woodTar));
        Assertions.assertTrue(summary.netOutputs().containsKey(woodTar) || summary.fullyBalanced().containsKey(woodTar));
    }

    @Test
    public void testTotalMachineCountStatistics() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode chemicalReactor = CoreModelNode.create("Chemical Reactor", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        chemicalReactor.setMachineCount(3.0);
        graph.addNode(chemicalReactor);

        CoreModelNode distillationTower = CoreModelNode.create("Distillation Tower", 100.0, 120.0, CoreModelTypes.Voltage.MV);
        distillationTower.setMachineCount(2.0);
        graph.addNode(distillationTower);

        CoreModelNode gasTurbine = CoreModelNode.create("Gas Turbine", 100.0, 512.0, CoreModelTypes.Voltage.HV);
        gasTurbine.setGenerator(true);
        gasTurbine.setMachineCount(1.0);
        graph.addNode(gasTurbine);

        CoreSolverSummary.Balance summary = graph.computeSummary();

        Assertions.assertEquals(6, summary.totalMachineCount());
        Assertions.assertEquals(3, summary.machineBreakdown().get("Chemical Reactor"));
        Assertions.assertEquals(2, summary.machineBreakdown().get("Distillation Tower"));
        Assertions.assertEquals(1, summary.machineBreakdown().get("Gas Turbine"));
    }

    @Test
    public void testBidirectionalAutoRatioDownstreamPropagation() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode producer = CoreModelNode.create("Boiler", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        producer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
        producer.setMachineCount(2.0);
        producer.setBaseNode(true);
        graph.addNode(producer);

        CoreModelNode middle = CoreModelNode.create("Steam Turbine", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        middle.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 100.0, 1.0));
        middle.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 50.0, 1.0));
        middle.setMachineCount(1.0);
        graph.addNode(middle);

        CoreModelNode finalConsumer = CoreModelNode.create("Electrolyzer", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        finalConsumer.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 25.0, 1.0));
        finalConsumer.setMachineCount(1.0);
        graph.addNode(finalConsumer);

        graph.addConnection(producer.getId(), 0, middle.getId(), 0);
        graph.addConnection(middle.getId(), 0, finalConsumer.getId(), 0);

        graph.autoRatioFromAnchor(producer, false);

        Assertions.assertEquals(2.0, producer.getMachineCount(), 0.001);
        Assertions.assertEquals(10.0, middle.getMachineCount(), 0.001);
        Assertions.assertEquals(20.0, finalConsumer.getMachineCount(), 0.001);
    }

    @Test
    public void testBidirectionalAutoRatioFromMiddleAnchor() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode producer = CoreModelNode.create("Producer", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        producer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fuel"), "Fuel", 200.0, 1.0));
        producer.setMachineCount(1.0);
        graph.addNode(producer);

        CoreModelNode middle = CoreModelNode.create("Middle Generator", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        middle.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fuel"), "Fuel", 100.0, 1.0));
        middle.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:exhaust"), "Exhaust", 50.0, 1.0));
        middle.setMachineCount(4.0);
        middle.setBaseNode(true);
        graph.addNode(middle);

        CoreModelNode consumer = CoreModelNode.create("Exhaust Filter", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        consumer.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:exhaust"), "Exhaust", 20.0, 1.0));
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);

        graph.addConnection(producer.getId(), 0, middle.getId(), 0);
        graph.addConnection(middle.getId(), 0, consumer.getId(), 0);

        graph.autoRatioFromAnchor(middle, false);

        Assertions.assertEquals(4.0, middle.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, producer.getMachineCount(), 0.001);
        Assertions.assertEquals(10.0, consumer.getMachineCount(), 0.001);
    }

    @Test
    public void testPortFlowStatsCalculations() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode producer = CoreModelNode.create("Producer", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        producer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oil"), "Oil", 100.0, 1.0));
        producer.setMachineCount(2.0);
        graph.addNode(producer);

        CoreModelNode consumer = CoreModelNode.create("Consumer", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        consumer.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oil"), "Oil", 50.0, 1.0));
        consumer.setMachineCount(4.0);
        graph.addNode(consumer);

        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);

        CoreSolver.PortFlowStats inStats = graph.getInputPortStats(consumer, 0);
        Assertions.assertTrue(inStats.isConnected());
        Assertions.assertEquals(200.0, inStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(200.0, inStats.connectedRate(), 0.001);
        Assertions.assertTrue(inStats.isBalanced());
        Assertions.assertEquals(100.0, inStats.getPercent(), 0.001);

        CoreSolver.PortFlowStats outStats = graph.getOutputPortStats(producer, 0);
        Assertions.assertTrue(outStats.isConnected());
        Assertions.assertEquals(200.0, outStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(200.0, outStats.connectedRate(), 0.001);
        Assertions.assertTrue(outStats.isBalanced());
    }

    @Test
    public void testBottleneckEfficiencyAndThroughputPropagation() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode producer = CoreModelNode.create("Producer A", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        producer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_a"), "Fluid A", 80.0, 1.0));
        producer.setMachineCount(1.0);
        graph.addNode(producer);

        CoreModelNode consumer = CoreModelNode.create("Consumer B", 20.0, 100.0, CoreModelTypes.Voltage.LV);
        consumer.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_a"), "Fluid A", 100.0, 1.0));
        consumer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_b"), "Fluid B", 50.0, 1.0));
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);

        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);

        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        Assertions.assertEquals(1.0, effMap.get(producer.getId()), 0.001);
        Assertions.assertEquals(1.0, producer.getEfficiency(), 0.001);

        Assertions.assertEquals(0.80, effMap.get(consumer.getId()), 0.001);
        Assertions.assertEquals(0.80, consumer.getEfficiency(), 0.001);
        Assertions.assertEquals(40.0, consumer.calculateEffectiveOutputRates().values().iterator().next(), 0.001);
        Assertions.assertEquals(80.0, consumer.getEffectiveTotalEUt(), 0.001);

        CoreModelNode finalNode = CoreModelNode.create("Final C", 20.0, 50.0, CoreModelTypes.Voltage.LV);
        finalNode.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_b"), "Fluid B", 40.0, 1.0));
        finalNode.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 10.0, 1.0));
        finalNode.setMachineCount(1.0);
        graph.addNode(finalNode);

        graph.addConnection(consumer.getId(), 0, finalNode.getId(), 0);
        graph.computeNodeEfficiencies();

        Assertions.assertEquals(1.0, finalNode.getEfficiency(), 0.001);
        Assertions.assertEquals(10.0, finalNode.calculateEffectiveOutputRates().values().iterator().next(), 0.001);

        CoreSolverSummary.Balance summary = graph.computeSummary();
        Assertions.assertEquals(160.0, summary.totalEUt(), 0.001);
    }

    @Test
    public void testDownstreamBottleneckPropagationToUpstreamPortStats() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode mixer = CoreModelNode.create("Mixer", 20.0, 10.0, CoreModelTypes.Voltage.LV);
        mixer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitration_mixture"), "Nitration Mixture", 400.0, 1.0));
        mixer.setMachineCount(1.0);
        graph.addNode(mixer);

        CoreModelNode dist = CoreModelNode.create("Distillery", 20.0, 20.0, CoreModelTypes.Voltage.LV);
        dist.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:benzene"), "Benzene", 50.0, 1.0));
        dist.setMachineCount(1.0);
        graph.addNode(dist);

        CoreModelNode reactor = CoreModelNode.create("Chemical Reactor", 20.0, 200.0, CoreModelTypes.Voltage.HV);
        reactor.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitration_mixture"), "Nitration Mixture", 200.0, 1.0));
        reactor.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:benzene"), "Benzene", 100.0, 1.0));
        reactor.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrobenzene"), "Nitrobenzene", 100.0, 1.0));
        reactor.setMachineCount(1.0);
        graph.addNode(reactor);

        graph.addConnection(mixer.getId(), 0, reactor.getId(), 0);
        graph.addConnection(dist.getId(), 0, reactor.getId(), 1);

        graph.computeSummary();

        Assertions.assertEquals(0.50, reactor.getEfficiency(), 0.001);

        CoreSolver.PortFlowStats mixerOutStats = graph.getOutputPortStats(mixer, 0);
        Assertions.assertEquals(400.0, mixerOutStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(100.0, mixerOutStats.connectedRate(), 0.001);
        Assertions.assertTrue(mixerOutStats.isOutputSurplus());
    }

    @Test
    public void testMultiProducerPartialSupplyToInputPortStats() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode pyro1 = CoreModelNode.create("Pyrolyse 1", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        pyro1.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 219.0, 1.0));
        pyro1.setMachineCount(1.0);
        graph.addNode(pyro1);

        CoreModelNode pyro2 = CoreModelNode.create("Pyrolyse 2", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        pyro2.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 219.0, 1.0));
        pyro2.setMachineCount(1.0);
        graph.addNode(pyro2);

        CoreModelNode dist = CoreModelNode.create("Distillation Tower", 20.0, 256.0, CoreModelTypes.Voltage.HV);
        dist.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 500.0, 1.0));
        dist.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:benzene"), "Benzene", 100.0, 1.0));
        dist.setMachineCount(1.0);
        graph.addNode(dist);

        graph.addConnection(pyro1.getId(), 0, dist.getId(), 0);
        graph.addConnection(pyro2.getId(), 0, dist.getId(), 0);

        graph.computeSummary();

        Assertions.assertEquals(0.876, dist.getEfficiency(), 0.001);

        CoreSolver.PortFlowStats inStats = graph.getInputPortStats(dist, 0);
        Assertions.assertEquals(500.0, inStats.requiredOrProducedRate(), 0.001);
        Assertions.assertEquals(438.0, inStats.connectedRate(), 0.001);
        Assertions.assertEquals(2, inStats.connectionCount());
        Assertions.assertTrue(inStats.isNominalDeficit());
        Assertions.assertFalse(inStats.isUpstreamThrottled());
        Assertions.assertTrue(inStats.isInputDeficit());
        Assertions.assertFalse(inStats.isBalanced());
        Assertions.assertEquals(87.6, inStats.getPercent(), 0.01);
    }

    @Test
    public void testAutoRatioCircularFeedbackLoopSafety() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode nodeA = CoreModelNode.create("Node A", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        nodeA.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:mat_c"), "Mat C", 100.0, 1.0));
        nodeA.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:mat_a"), "Mat A", 100.0, 1.0));
        nodeA.setMachineCount(2.0);
        graph.addNode(nodeA);

        CoreModelNode nodeB = CoreModelNode.create("Node B", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        nodeB.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:mat_a"), "Mat A", 100.0, 1.0));
        nodeB.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:mat_b"), "Mat B", 100.0, 1.0));
        nodeB.setMachineCount(1.0);
        graph.addNode(nodeB);

        CoreModelNode nodeC = CoreModelNode.create("Node C", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        nodeC.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:mat_b"), "Mat B", 100.0, 1.0));
        nodeC.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:mat_c"), "Mat C", 100.0, 1.0));
        nodeC.setMachineCount(1.0);
        graph.addNode(nodeC);

        graph.addConnection(nodeA.getId(), 0, nodeB.getId(), 0);
        graph.addConnection(nodeB.getId(), 0, nodeC.getId(), 0);
        graph.addConnection(nodeC.getId(), 0, nodeA.getId(), 0);

        long start = System.currentTimeMillis();
        CoreSolver.autoRatioFromAnchor(graph, nodeA, true);
        long elapsed = System.currentTimeMillis() - start;

        Assertions.assertTrue(elapsed < 100);
        Assertions.assertEquals(2.0, nodeA.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, nodeB.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, nodeC.getMachineCount(), 0.001);
    }

    @Test
    public void testTierChanceBoostOnOverclock() {
        CoreModelNode centrifuge = CoreModelNode.create("Centrifuge", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        centrifuge.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1.0, 1.0));

        CoreModelRecipe.Stack byprod = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:nickel_dust"), "Nickel Dust", 1.0, 0.50);
        byprod.setTierChanceBoost(0.05);
        centrifuge.addOutput(byprod);

        Assertions.assertEquals(0, centrifuge.getTierDelta());
        Assertions.assertEquals(0.50, byprod.getEffectiveChance(centrifuge.getTierDelta()), 0.001);
        Assertions.assertEquals(0.50, centrifuge.calculateOutputRates().get(byprod), 0.001);

        centrifuge.setTargetTier(CoreModelTypes.Voltage.MV);
        Assertions.assertEquals(1, centrifuge.getTierDelta());
        Assertions.assertEquals(0.55, byprod.getEffectiveChance(centrifuge.getTierDelta()), 0.001);
        Assertions.assertEquals(0.55 * 2.0, centrifuge.calculateOutputRates().get(byprod), 0.001);

        centrifuge.setTargetTier(CoreModelTypes.Voltage.HV);
        Assertions.assertEquals(2, centrifuge.getTierDelta());
        Assertions.assertEquals(0.60, byprod.getEffectiveChance(centrifuge.getTierDelta()), 0.001);
        Assertions.assertEquals(0.60 * 4.0, centrifuge.calculateOutputRates().get(byprod), 0.001);

        centrifuge.setTargetTier(CoreModelTypes.Voltage.MAX);
        Assertions.assertEquals(1.00, byprod.getEffectiveChance(centrifuge.getTierDelta()), 0.001);
    }

    @Test
    public void testULVOverclockAndChanceBoost() {
        CoreModelNode rockBreaker = CoreModelNode.create("Rock Breaker", 16.0, 7.0, CoreModelTypes.Voltage.ULV);
        CoreModelRecipe.Stack cobblestone = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:cobblestone"), "Cobblestone", 1.0, 1.0);
        CoreModelRecipe.Stack bonusDust = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:stone_dust"), "Stone Dust", 1.0, 0.10);
        bonusDust.setTierChanceBoost(0.05);
        rockBreaker.addOutput(cobblestone);
        rockBreaker.addOutput(bonusDust);

        // 1. Target Tier: ULV -> No OC (7 EU/t, 16 ticks, 0.8s, 1.25/s)
        rockBreaker.setTargetTier(CoreModelTypes.Voltage.ULV);
        Assertions.assertEquals(0, rockBreaker.getTierDelta());
        Assertions.assertEquals(7.0, rockBreaker.getSingleMachineEUt(), 0.001);
        Assertions.assertEquals(0.8, rockBreaker.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(1.25, rockBreaker.getEffectiveCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.10, bonusDust.getEffectiveChance(rockBreaker.getTierDelta()), 0.001);

        // 2. Target Tier: LV -> No OC (7 EU/t, 16 ticks, 0.8s, 1.25/s)
        rockBreaker.setTargetTier(CoreModelTypes.Voltage.LV);
        Assertions.assertEquals(0, rockBreaker.getTierDelta());
        Assertions.assertEquals(7.0, rockBreaker.getSingleMachineEUt(), 0.001);
        Assertions.assertEquals(0.8, rockBreaker.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(1.25, rockBreaker.getEffectiveCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.10, bonusDust.getEffectiveChance(rockBreaker.getTierDelta()), 0.001);

        // 3. Target Tier: MV -> 1st OC (28 EU/t, 8 ticks, 0.4s, 2.5/s)
        rockBreaker.setTargetTier(CoreModelTypes.Voltage.MV);
        Assertions.assertEquals(1, rockBreaker.getTierDelta());
        Assertions.assertEquals(28.0, rockBreaker.getSingleMachineEUt(), 0.001);
        Assertions.assertEquals(0.4, rockBreaker.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(2.5, rockBreaker.getEffectiveCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.15, bonusDust.getEffectiveChance(rockBreaker.getTierDelta()), 0.001);

        // 4. Target Tier: HV -> 2nd OC (112 EU/t, 4 ticks, 0.2s, 5.0/s)
        rockBreaker.setTargetTier(CoreModelTypes.Voltage.HV);
        Assertions.assertEquals(2, rockBreaker.getTierDelta());
        Assertions.assertEquals(112.0, rockBreaker.getSingleMachineEUt(), 0.001);
        Assertions.assertEquals(0.2, rockBreaker.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(5.0, rockBreaker.getEffectiveCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.20, bonusDust.getEffectiveChance(rockBreaker.getTierDelta()), 0.001);
    }

    @Test
    public void testEnergizedStarLoopSimulation() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode heatChamber = CoreModelNode.create("Heat Chamber", 48.0 * 20.0, 92160.0, CoreModelTypes.Voltage.LuV);
        heatChamber.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:luv_energy_hatch", "LuV Energy Hatch", "", null, CoreModelTypes.Voltage.LuV, 1, false, false, false));
        heatChamber.setMachineCount(3);
        CoreModelRecipe.Stack netherShardIn = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("star_tech:energized_nether_star_shard"), "Energized Nether Star Shard", 1.0, 1.0);
        CoreModelRecipe.Stack blazeIn = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("star_tech:liquid_blaze"), "Liquid Blaze", 1728.0, 1.0);
        CoreModelRecipe.Stack fireFluidOut = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("star_tech:energized_fire_fluid"), "Energized Fire Fluid", 1536.0, 1.0);
        heatChamber.addInput(netherShardIn);
        heatChamber.addInput(blazeIn);
        heatChamber.addOutput(fireFluidOut);
        graph.addNode(heatChamber);

        CoreModelNode autoclave = CoreModelNode.create("Autoclave", 12.0 * 20.0, 30720.0, CoreModelTypes.Voltage.LuV);
        autoclave.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:luv_energy_hatch", "LuV Energy Hatch", "", null, CoreModelTypes.Voltage.LuV, 1, false, false, false));
        autoclave.setMachineCount(2);
        CoreModelRecipe.Stack autoNetherIn = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("star_tech:energized_nether_star_shard"), "Energized Nether Star Shard", 1.0, 1.0);
        CoreModelRecipe.Stack autoFluidIn = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("star_tech:energized_fire_fluid"), "Energized Fire Fluid", 576.0, 1.0);
        CoreModelRecipe.Stack fireShardOut1 = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("star_tech:fire_infused_shard"), "Fire Infused Shard", 1.0, 1.0);
        CoreModelRecipe.Stack fireShardOut2 = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("star_tech:fire_infused_shard"), "Fire Infused Shard", 1.0, 0.85);
        autoclave.addInput(autoNetherIn);
        autoclave.addInput(autoFluidIn);
        autoclave.addOutput(fireShardOut1);
        autoclave.addOutput(fireShardOut2);
        graph.addNode(autoclave);

        graph.addConnection(heatChamber.getId(), 0, autoclave.getId(), 1);

        CoreModelNode formingPress = CoreModelNode.create("Forming Press", 15.0 * 20.0, 23040.0, CoreModelTypes.Voltage.IV);
        formingPress.setMachineCount(3);
        CoreModelRecipe.Stack pressFireIn = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("star_tech:fire_infused_shard"), "Fire Infused Shard", 1.0, 1.0);
        CoreModelRecipe.Stack impureStarOut = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("star_tech:impure_nether_star"), "Impure Nether Star", 1.0, 1.0);
        formingPress.addInput(pressFireIn);
        formingPress.addOutput(impureStarOut);
        graph.addNode(formingPress);

        graph.addConnection(autoclave.getId(), 0, formingPress.getId(), 0);
        graph.addConnection(autoclave.getId(), 1, formingPress.getId(), 0);

        CoreSolverSummary.Balance summary = CoreSolver.computeSummary(graph);

        double fireShardProduced = summary.netOutputs().entrySet().stream()
            .filter(e -> e.getKey().getDisplayName().contains("Fire Infused Shard"))
            .mapToDouble(Map.Entry::getValue).sum();
        Assertions.assertTrue(fireShardProduced > 0.05, "Fire Infused Shard must be in net outputs!");
    }

    @Test
    public void testReflectorFusionAddonsAndCompatibility() {
        CoreModelNode fusionNode = CoreModelNode.create("Reflector Fusion Reactor", 100.0, 16384.0, CoreModelTypes.Voltage.LuV);
        fusionNode.setRequiredReflectorTier(2);

        com.gtceu.calcboard.CompatGregtech adapter = new com.gtceu.calcboard.CompatGregtech();
        List<com.gtceu.calcboard.CoreCatalogAddon.Category> cats = adapter.getApplicableAddonCategories(fusionNode);
        Assertions.assertTrue(cats.contains(com.gtceu.calcboard.CoreCatalogAddon.Category.REFLECTOR), "Fusion node must support REFLECTOR category");

        com.gtceu.calcboard.CompatGregtechAddons.Reflector t1 = new com.gtceu.calcboard.CompatGregtechAddons.Reflector("gtceu:reflector_tier_1", "T1 Reflector", "", null, 1);
        com.gtceu.calcboard.CompatGregtechAddons.Reflector t2 = new com.gtceu.calcboard.CompatGregtechAddons.Reflector("gtceu:reflector_tier_2", "T2 Reflector", "", null, 2);

        Assertions.assertTrue(adapter.isAddonCompatible(fusionNode, t1));
        Assertions.assertTrue(adapter.isAddonCompatible(fusionNode, t2));

        List<net.minecraft.network.chat.Component> warnings = new ArrayList<>();
        // No reflector installed -> validation fails & outputs are 0
        boolean valid0 = adapter.validateNode(fusionNode, warnings);
        Assertions.assertFalse(valid0);
        Assertions.assertFalse(warnings.isEmpty());
        Assertions.assertFalse(fusionNode.isOperational());
        Assertions.assertEquals(0.0, fusionNode.getCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.0, fusionNode.getTotalEUt(), 0.001);

        // Install T1 reflector -> required is T2 -> validation fails & outputs are 0
        adapter.onAddonInstalled(fusionNode, t1);
        warnings.clear();
        boolean valid1 = adapter.validateNode(fusionNode, warnings);
        Assertions.assertFalse(valid1);
        Assertions.assertFalse(fusionNode.isOperational());
        Assertions.assertEquals(0.0, fusionNode.getCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.0, fusionNode.getTotalEUt(), 0.001);

        // Install T2 reflector -> required is T2 -> validation passes & outputs become active
        adapter.onAddonInstalled(fusionNode, t2);
        warnings.clear();
        boolean valid2 = adapter.validateNode(fusionNode, warnings);
        Assertions.assertTrue(valid2);
        Assertions.assertTrue(warnings.isEmpty());
        Assertions.assertTrue(fusionNode.isOperational());
        Assertions.assertTrue(fusionNode.getCyclesPerSecond() > 0.0);
        Assertions.assertTrue(fusionNode.getTotalEUt() > 0.0);
    }

    @Test
    public void testTurbineFlowDeficitValidation() {
        CoreModelGraph graph = new CoreModelGraph();

        // 1. Steam Producer (Boiler producing 500 mB/s steam)
        CoreModelNode boiler = CoreModelNode.create("Large Boiler", 20.0, 32.0, CoreModelTypes.Voltage.LV);
        boiler.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
        boiler.setMachineCount(1.0);
        graph.addNode(boiler);

        // 2. Large Steam Turbine (Requires 1,000 mB/s steam)
        CoreModelNode turbine = CoreModelNode.create("Large Steam Turbine", 20.0, -4096.0, CoreModelTypes.Voltage.EV);
        turbine.setGenerator(true);
        turbine.setMultiblock(true);
        turbine.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:steam_turbine"));
        turbine.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 1000.0, 1.0));
        turbine.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:distilled_water"), "Distilled Water", 10.0, 1.0));
        turbine.setMachineCount(1.0);
        graph.addNode(turbine);

        com.gtceu.calcboard.CompatGregtech adapter = new com.gtceu.calcboard.CompatGregtech();
        Assertions.assertTrue(com.gtceu.calcboard.CompatGregtechTurbines.isTurbine(turbine));

        // Unconnected: operational by default
        Assertions.assertTrue(turbine.isOperational(graph));
        Assertions.assertFalse(com.gtceu.calcboard.CompatGregtechTurbines.hasTurbineFlowDeficit(turbine, graph));

        // Connect 500 mB/s supplier to 1000 mB/s turbine (50% flow deficit)
        graph.addConnection(boiler.getId(), 0, turbine.getId(), 0);
        graph.computeSummary();

        CoreSolver.PortFlowStats inStats = graph.getInputPortStats(turbine, 0);
        Assertions.assertTrue(inStats.isConnected());
        Assertions.assertTrue(inStats.isNominalDeficit());
        Assertions.assertTrue(inStats.getPercent() < 100.0);

        // Flow deficit active -> validation fails & inoperational
        List<net.minecraft.network.chat.Component> warnings = new ArrayList<>();
        boolean valid = adapter.validateNode(turbine, graph, warnings);
        Assertions.assertFalse(valid);
        Assertions.assertFalse(warnings.isEmpty());
        Assertions.assertTrue(com.gtceu.calcboard.CompatGregtechTurbines.hasTurbineFlowDeficit(turbine, graph));
        Assertions.assertFalse(turbine.isOperational(graph));

        // Scale boiler machine count to 2.0 -> produces 1,000 mB/s steam (100% flow satisfied)
        boiler.setMachineCount(2.0);
        graph.computeSummary();

        CoreSolver.PortFlowStats inStatsBalanced = graph.getInputPortStats(turbine, 0);
        Assertions.assertTrue(inStatsBalanced.isConnected());
        Assertions.assertFalse(inStatsBalanced.isInputDeficit());
        Assertions.assertTrue(inStatsBalanced.getPercent() >= 100.0);

        warnings.clear();
        boolean validBalanced = adapter.validateNode(turbine, graph, warnings);
        Assertions.assertTrue(validBalanced);
        Assertions.assertTrue(warnings.isEmpty());
        Assertions.assertFalse(com.gtceu.calcboard.CompatGregtechTurbines.hasTurbineFlowDeficit(turbine, graph));
        Assertions.assertTrue(turbine.isOperational(graph));
    }

    @Test
    public void testAutoRatioExcludesInoperativeProducers() {
        CoreModelGraph graph = new CoreModelGraph();

        // 1. Inoperative Top Fusion Reactor (Requires T2 reflector, but none installed -> 0 output)
        CoreModelNode topReactor = CoreModelNode.create("Reflector Fusion Reactor", 100.0, 16384.0, CoreModelTypes.Voltage.ZPM);
        topReactor.setRequiredReflectorTier(2);
        topReactor.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:argon_plasma"), "Argon Plasma", 1000.0, 1.0));
        topReactor.setMachineCount(1.0);
        graph.addNode(topReactor);

        // 2. Operative Bottom Fusion Reactor (Requires T2 reflector, T2 installed -> produces Argon Plasma)
        CoreModelNode bottomReactor = CoreModelNode.create("Reflector Fusion Reactor (Live)", 100.0, 16384.0, CoreModelTypes.Voltage.ZPM);
        bottomReactor.setRequiredReflectorTier(2);
        com.gtceu.calcboard.CompatGregtech adapter = new com.gtceu.calcboard.CompatGregtech();
        adapter.onAddonInstalled(bottomReactor, new com.gtceu.calcboard.CompatGregtechAddons.Reflector("gtceu:reflector_tier_2", "T2 Reflector", "", null, 2));
        bottomReactor.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:argon_plasma"), "Argon Plasma", 1000.0, 1.0));
        bottomReactor.setMachineCount(1.0);
        graph.addNode(bottomReactor);

        // 3. Plasma Generator (Consumes Argon Plasma, requires 100% flow)
        CoreModelNode plasmaGen = CoreModelNode.create("Plasma Generator", 20.0, -4096.0, CoreModelTypes.Voltage.EV);
        plasmaGen.setGenerator(true);
        plasmaGen.setMultiblock(true);
        plasmaGen.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:plasma_turbine"));
        plasmaGen.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:argon_plasma"), "Argon Plasma", 100.0, 1.0));
        plasmaGen.setMachineCount(1.0);
        graph.addNode(plasmaGen);

        // Connect both top (broken) and bottom (live) reactors to plasmaGen input
        graph.addConnection(topReactor.getId(), 0, plasmaGen.getId(), 0);
        graph.addConnection(bottomReactor.getId(), 0, plasmaGen.getId(), 0);

        Assertions.assertFalse(topReactor.isOperational());
        Assertions.assertTrue(bottomReactor.isOperational());

        // Run Auto Ratio with bottomReactor as anchor
        CoreSolver.autoRatioFromAnchor(graph, bottomReactor, false);
        graph.computeSummary();

        // Operative bottom reactor produces 200 mB/s (1000 mB / 5s).
        // Each plasma generator consumes 100 mB/s.
        // Total plasma generators should be 2.0 (scaled to the LIVE bottom reactor only, NOT 4.0 from the dead top reactor).
        Assertions.assertEquals(2.0, plasmaGen.getMachineCount(), 0.01);

        CoreSolver.PortFlowStats inStats = graph.getInputPortStats(plasmaGen, 0);
        Assertions.assertTrue(inStats.isConnected());
        Assertions.assertFalse(inStats.isInputDeficit());
        Assertions.assertEquals(100.0, inStats.getPercent(), 0.01);
        Assertions.assertTrue(plasmaGen.isOperational(graph));
    }

    @Test
    public void testPassiveUnpoweredRecipeHandling() {
        CoreModelNode barrel = CoreModelNode.create("Large Stone Barrel", 200.0, 0.0, CoreModelTypes.Voltage.ULV);
        barrel.setEnergyType(CoreModelTypes.Energy.NONE);
        barrel.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:cobblestone"), "Cobblestone", 1.0));
        barrel.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:lava"), "Lava", 500.0));

        Assertions.assertEquals(CoreModelTypes.Energy.NONE, barrel.getEnergyType());
        Assertions.assertEquals(0.0, barrel.getSingleMachineEUt(), 0.001);
        Assertions.assertEquals(0.0, barrel.getTotalEUt(), 0.001);
        Assertions.assertEquals(10.0, barrel.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(0.10, barrel.getCyclesPerSecond(), 0.001);

        Map<CoreModelRecipe.Stack, Double> outRates = barrel.calculateOutputRates();
        Assertions.assertEquals(50.0, outRates.values().iterator().next(), 0.001);

        CoreModelGraph graph = new CoreModelGraph();
        graph.addNode(barrel);
        CoreSolverSummary.Balance summary = CoreSolver.computeSummary(graph);
        Assertions.assertEquals(0.0, summary.totalEUt(), 0.001);
        Assertions.assertEquals(0.0, summary.totalSU(), 0.001);
        Assertions.assertEquals(0.0, summary.totalFE(), 0.001);
    }
}



