package com.gtceu.calcboard;
import com.gtceu.calcboard.compat.CompatGregtechAddons;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreSolverBalance.Counts;
import com.gtceu.calcboard.core.CoreModelNode.Anchoring;
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Map;

@ExtendWith(TestMinecraftBootstrap.class)
public class CalculationTest {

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
        generator.setGenerator(PowerFlow.GENERATOR);
        generator.setMachineCount(1.0); // Total generation: 512 EU/t
        graph.addNode(generator);

        CoreSolverSummary.Balance summary = graph.computeSummary();

        // Net EU/t should be 240 - 512 = -272 EU/t (Net Generation)
        Assertions.assertEquals(-272.0, summary.totalEUt(), 0.001);
        Assertions.assertEquals(CoreModelTypes.Voltage.HV, summary.highestVoltageTier());

        // Generator duration must remain constant (no exponential OC) even if tier is raised to ZPM
        generator.setTargetTier(CoreModelTypes.Voltage.ZPM);
        Assertions.assertEquals(100.0 / 20.0, generator.role.getEffectiveDurationSeconds(), 0.001); // 5.0s constant

        // Linear scaling with parallel factor
        generator.setParallel(1152);
        Assertions.assertEquals(512.0 * 1152, generator.role.getTotalPower(), 0.001);
    }

    @Test
    public void testTurbineRotorEfficiencyScaling() {
        // Base: 40 ticks (2.0s), 32 EU/t (LV)
        CoreModelNode turbine = CoreModelNode.create("Large Gas Turbine", 40.0, 32.0, CoreModelTypes.Voltage.LV);
        turbine.setGenerator(PowerFlow.GENERATOR);
        turbine.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrobenzene"), "Nitrobenzene", 1, 1.0));

        // 1. Standard Rotor (100%): 2.0s, 32 EU/t
        Assertions.assertEquals(2.0, turbine.role.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(32.0, turbine.role.getTotalPower(), 0.001);

        // 2. Rhodium-Plated Palladium Rotor (220%): 4.40s duration!
        turbine.setRotorEfficiency(220);
        Assertions.assertEquals(4.40, turbine.role.getEffectiveDurationSeconds(), 0.001);

        // 3. 1,152 Parallels: +36,864 EU/t, 261.82 mB/s consumption
        turbine.setParallel(1152);
        Assertions.assertEquals(36864.0, turbine.role.getTotalPower(), 0.001);
        
        var inputRates = turbine.calculateInputRates();
        CoreModelRecipe.Stack nitrobenzene = turbine.inputs.get(0);
        Assertions.assertEquals(1152.0 / 4.40, inputRates.get(nitrobenzene), 0.01);

        // 4. Enderium Rotor (Efficiency 180%): 3.60s duration, 36,864 EU/t, 320.0 mB/s
        turbine.setRotorEfficiency(180);
        Assertions.assertEquals(3.60, turbine.role.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(32.0 * 1152, turbine.role.getTotalPower(), 0.001);
        
        var enderiumRates = turbine.calculateInputRates();
        Assertions.assertEquals(1152.0 / 3.60, enderiumRates.get(nitrobenzene), 0.01);

        // 5. Auto Parallel Derivation by Rotor Power & Voltage Tier Limit
        turbine.setRotorEfficiency(200);
        turbine.setRotorPower(450);
        
        // IV Rotor Holder (8,192 EU/t base * 4.5 = 36,864 EU/t -> 1,152 parallels!)
        turbine.setTargetTier(CoreModelTypes.Voltage.IV);
        turbine.autoCalculateTurbineParallel();
        Assertions.assertEquals(1152, turbine.getParallel());
        Assertions.assertEquals(36864.0, turbine.role.getTotalPower(), 0.001);
        Assertions.assertEquals(4.40, turbine.role.getEffectiveDurationSeconds(), 0.001);

        var scheeliteRates = turbine.calculateInputRates();
        Assertions.assertEquals(1152.0 / 4.40, scheeliteRates.get(nitrobenzene), 0.01);

        // EV Rotor Holder (4,096 EU/t base * 4.5 = 18,432 EU/t -> 576 parallels)
        turbine.setTargetTier(CoreModelTypes.Voltage.EV);
        turbine.autoCalculateTurbineParallel();
        Assertions.assertEquals(576, turbine.getParallel());
        Assertions.assertEquals(18432.0, turbine.role.getTotalPower(), 0.001);
        Assertions.assertEquals(4.00, turbine.role.getEffectiveDurationSeconds(), 0.001);
    }

    @Test
    public void testPyrolyseAndDistillationTowerFlowBalance() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode pyrolyse = CoreModelNode.create("Pyrolyse Oven (Charcoal)", 320.0, 64.0, CoreModelTypes.Voltage.MV);
        pyrolyse.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        pyrolyse.setTargetTier(CoreModelTypes.Voltage.HV); // 1 OC -> 256 EU/t, 160 ticks (8s -> 0.125 cycles/s)
        pyrolyse.setMachineCount(1.0);
        pyrolyse.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:oak_log"), "Oak Log", 16, 1.0));
        pyrolyse.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:charcoal"), "Charcoal", 20, 1.0));
        pyrolyse.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        graph.addNode(pyrolyse);

        CoreModelNode distTower = CoreModelNode.create("Distillation Tower (Wood Tar)", 200.0, 120.0, CoreModelTypes.Voltage.MV);
        distTower.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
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
        double speedRatio = node.getOverclockMode().speedFactor; // 2.0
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
    public void testBalanceFromAnchorNode() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode pyrolyse = CoreModelNode.create("Pyrolyse Oven", 320.0, 64.0, CoreModelTypes.Voltage.MV);
        pyrolyse.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", null, CoreModelTypes.Voltage.MV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        pyrolyse.setTargetTier(CoreModelTypes.Voltage.MV);
        pyrolyse.setMachineCount(1.0);
        pyrolyse.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        graph.addNode(pyrolyse);

        CoreModelNode distTower = CoreModelNode.create("Distillation Tower", 100.0, 120.0, CoreModelTypes.Voltage.MV);
        distTower.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", null, CoreModelTypes.Voltage.MV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        distTower.setTargetTier(CoreModelTypes.Voltage.MV);
        distTower.setMachineCount(2.0);
        distTower.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        distTower.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:creosote"), "Creosote", 500, 1.0));
        distTower.anchoring = Anchoring.ANCHOR;
        graph.addNode(distTower);

        graph.addConnection(pyrolyse.id, 0, distTower.id, 0);

        graph.balanceFromAnchor(distTower);

        Assertions.assertEquals(7.0, pyrolyse.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, distTower.getMachineCount(), 0.001);

        CoreSolverSummary.Balance summary = graph.computeSummary();
        CoreModelRecipe.Stack woodTar = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0);
        Assertions.assertFalse(summary.rawInputs().containsKey(woodTar));
        Assertions.assertTrue(summary.netOutputs().containsKey(woodTar) || summary.fullyBalanced().containsKey(woodTar));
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

        graph.addConnection(nodeA.id, 0, nodeB.id, 0);
        graph.addConnection(nodeA.id, 1, nodeC.id, 0);
        graph.addConnection(nodeB.id, 0, nodeC.id, 0);

        nodeA.anchoring = Anchoring.ANCHOR;
        graph.balanceFromAnchor(nodeA);

        Assertions.assertEquals(1.0, nodeA.getMachineCount());
        Assertions.assertEquals(1.0, nodeB.getMachineCount());
        Assertions.assertEquals(2.0, nodeC.getMachineCount());

        CoreSolverSummary.Balance summary = graph.computeSummary();
        CoreModelRecipe.Stack woodTar = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0);
        Assertions.assertFalse(summary.rawInputs().containsKey(woodTar));
        Assertions.assertTrue(summary.netOutputs().containsKey(woodTar) || summary.fullyBalanced().containsKey(woodTar));
    }

    @Test
    public void testBidirectionalBalanceFromMiddleAnchor() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode producer = CoreModelNode.create("Producer", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        producer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fuel"), "Fuel", 200.0, 1.0));
        producer.setMachineCount(1.0);
        graph.addNode(producer);

        CoreModelNode middle = CoreModelNode.create("Middle Generator", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        middle.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fuel"), "Fuel", 100.0, 1.0));
        middle.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:exhaust"), "Exhaust", 50.0, 1.0));
        middle.setMachineCount(4.0);
        middle.anchoring = Anchoring.ANCHOR;
        graph.addNode(middle);

        CoreModelNode consumer = CoreModelNode.create("Exhaust Filter", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        consumer.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:exhaust"), "Exhaust", 20.0, 1.0));
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);

        graph.addConnection(producer.id, 0, middle.id, 0);
        graph.addConnection(middle.id, 0, consumer.id, 0);

        graph.balanceFromAnchor(middle, Counts.FRACTIONAL);

        Assertions.assertEquals(4.0, middle.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, producer.getMachineCount(), 0.001);
        Assertions.assertEquals(10.0, consumer.getMachineCount(), 0.001);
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

        graph.addConnection(producer.id, 0, consumer.id, 0);

        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        Assertions.assertEquals(1.0, effMap.get(producer.id), 0.001);
        Assertions.assertEquals(1.0, producer.getEfficiency(), 0.001);

        Assertions.assertEquals(0.80, effMap.get(consumer.id), 0.001);
        Assertions.assertEquals(0.80, consumer.getEfficiency(), 0.001);
        Assertions.assertEquals(40.0, consumer.calculateEffectiveOutputRates().values().iterator().next(), 0.001);
        Assertions.assertEquals(80.0, consumer.getEffectiveTotalEUt(), 0.001);

        CoreModelNode finalNode = CoreModelNode.create("Final C", 20.0, 50.0, CoreModelTypes.Voltage.LV);
        finalNode.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fluid_b"), "Fluid B", 40.0, 1.0));
        finalNode.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 10.0, 1.0));
        finalNode.setMachineCount(1.0);
        graph.addNode(finalNode);

        graph.addConnection(consumer.id, 0, finalNode.id, 0);
        graph.computeNodeEfficiencies();

        Assertions.assertEquals(1.0, finalNode.getEfficiency(), 0.001);
        Assertions.assertEquals(10.0, finalNode.calculateEffectiveOutputRates().values().iterator().next(), 0.001);

        CoreSolverSummary.Balance summary = graph.computeSummary();
        Assertions.assertEquals(160.0, summary.totalEUt(), 0.001);
    }

    @Test
    public void testTierChanceBoostOnOverclock() {
        CoreModelNode centrifuge = CoreModelNode.create("Centrifuge", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        centrifuge.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1.0, 1.0));

        CoreModelRecipe.Stack byprod = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:nickel_dust"), "Nickel Dust", 1.0, 0.50);
        byprod.tierChanceBoost = 0.05;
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
        bonusDust.tierChanceBoost = 0.05;
        rockBreaker.addOutput(cobblestone);
        rockBreaker.addOutput(bonusDust);

        // 1. Target Tier: ULV -> No OC (7 EU/t, 16 ticks, 0.8s, 1.25/s)
        rockBreaker.setTargetTier(CoreModelTypes.Voltage.ULV);
        Assertions.assertEquals(0, rockBreaker.getTierDelta());
        Assertions.assertEquals(7.0, rockBreaker.role.getSingleMachinePower(), 0.001);
        Assertions.assertEquals(0.8, rockBreaker.role.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(1.25, rockBreaker.getEffectiveCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.10, bonusDust.getEffectiveChance(rockBreaker.getTierDelta()), 0.001);

        // 2. Target Tier: LV -> No OC (7 EU/t, 16 ticks, 0.8s, 1.25/s)
        rockBreaker.setTargetTier(CoreModelTypes.Voltage.LV);
        Assertions.assertEquals(0, rockBreaker.getTierDelta());
        Assertions.assertEquals(7.0, rockBreaker.role.getSingleMachinePower(), 0.001);
        Assertions.assertEquals(0.8, rockBreaker.role.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(1.25, rockBreaker.getEffectiveCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.10, bonusDust.getEffectiveChance(rockBreaker.getTierDelta()), 0.001);

        // 3. Target Tier: MV -> 1st OC (28 EU/t, 8 ticks, 0.4s, 2.5/s)
        rockBreaker.setTargetTier(CoreModelTypes.Voltage.MV);
        Assertions.assertEquals(1, rockBreaker.getTierDelta());
        Assertions.assertEquals(28.0, rockBreaker.role.getSingleMachinePower(), 0.001);
        Assertions.assertEquals(0.4, rockBreaker.role.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(2.5, rockBreaker.getEffectiveCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.15, bonusDust.getEffectiveChance(rockBreaker.getTierDelta()), 0.001);

        // 4. Target Tier: HV -> 2nd OC (112 EU/t, 4 ticks, 0.2s, 5.0/s)
        rockBreaker.setTargetTier(CoreModelTypes.Voltage.HV);
        Assertions.assertEquals(2, rockBreaker.getTierDelta());
        Assertions.assertEquals(112.0, rockBreaker.role.getSingleMachinePower(), 0.001);
        Assertions.assertEquals(0.2, rockBreaker.role.getEffectiveDurationSeconds(), 0.001);
        Assertions.assertEquals(5.0, rockBreaker.getEffectiveCyclesPerSecond(), 0.001);
        Assertions.assertEquals(0.20, bonusDust.getEffectiveChance(rockBreaker.getTierDelta()), 0.001);
    }
}



