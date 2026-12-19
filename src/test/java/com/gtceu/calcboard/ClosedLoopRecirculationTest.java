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
        CoreModelGraph graph = new CoreModelGraph();

        // 1. Mixer: Consumes Bauxite 1.0/s and Water 40 mB/s, Produces Slurry 40 mB/s (1 sec recipe)
        CoreModelNode mixer = CoreModelNode.create("Mixer", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        mixer.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:bauxite_ore"), "Bauxite", 1.0, 1.0));
        mixer.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 40.0, 1.0));
        mixer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bauxite_slurry"), "Bauxite Slurry", 40.0, 1.0));
        mixer.setMachineCount(1.0);
        graph.addNode(mixer);

        // 2. Fluid Heater: Consumes Water 4 mB/s, Produces Steam 4 mB/s (1 sec recipe)
        CoreModelNode heater = CoreModelNode.create("Fluid Heater", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        heater.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 4.0, 1.0));
        heater.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 4.0, 1.0));
        heater.setMachineCount(1.0);
        graph.addNode(heater);

        // 3. Cracker: Consumes Slurry 40 mB/s and Steam 4 mB/s, Produces Cracked Slurry 40 mB/s (1 sec recipe)
        CoreModelNode cracker = CoreModelNode.create("Cracker", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        cracker.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:lv_energy_hatch", "LV Energy Hatch", "", ResourceLocation.tryParse("gtceu:lv_energy_hatch"), CoreModelTypes.Voltage.LV, 1, false, false, false));
        cracker.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bauxite_slurry"), "Bauxite Slurry", 40.0, 1.0));
        cracker.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 4.0, 1.0));
        cracker.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:cracked_slurry"), "Cracked Slurry", 40.0, 1.0));
        cracker.setMachineCount(1.0);
        graph.addNode(cracker);

        // 4. Centrifuge: Consumes Cracked Slurry 40 mB/s, Produces Alumina 1.0/s and Water 100 mB/s (1 sec recipe)
        CoreModelNode centrifuge = CoreModelNode.create("Centrifuge", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        centrifuge.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:cracked_slurry"), "Cracked Slurry", 40.0, 1.0));
        centrifuge.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:alumina"), "Alumina", 1.0, 1.0));
        centrifuge.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));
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

        CoreSolver.PortFlowStats mixerWaterIn = graph.getInputPortStats(mixer, 1);
        Assertions.assertTrue(mixerWaterIn.isConnected());
        Assertions.assertFalse(mixerWaterIn.isInputDeficit());
        Assertions.assertTrue(mixerWaterIn.connectedRate() >= 40.0 - 0.001);

        CoreSolver.PortFlowStats heaterWaterIn = graph.getInputPortStats(heater, 0);
        Assertions.assertTrue(heaterWaterIn.isConnected());
        Assertions.assertFalse(heaterWaterIn.isInputDeficit());
        Assertions.assertTrue(heaterWaterIn.connectedRate() >= 4.0 - 0.001);
    }

    @Test
    @DisplayName("RFC-022: Closed-loop throttles proportionally when external feed is constrained")
    public void testClosedLoopExternalFeedThrottling() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode oreSupplier = CoreModelNode.create("Ore Supplier", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        oreSupplier.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:bauxite_ore"), "Bauxite", 0.5, 1.0)); // 50% feed
        oreSupplier.setMachineCount(1.0);
        graph.addNode(oreSupplier);

        CoreModelNode mixer = CoreModelNode.create("Mixer", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        mixer.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:bauxite_ore"), "Bauxite", 1.0, 1.0));
        mixer.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 40.0, 1.0));
        mixer.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bauxite_slurry"), "Bauxite Slurry", 40.0, 1.0));
        mixer.setMachineCount(1.0);
        graph.addNode(mixer);

        CoreModelNode centrifuge = CoreModelNode.create("Centrifuge", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        centrifuge.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bauxite_slurry"), "Bauxite Slurry", 40.0, 1.0));
        centrifuge.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));
        centrifuge.setMachineCount(1.0);
        graph.addNode(centrifuge);

        graph.addConnection(oreSupplier.getId(), 0, mixer.getId(), 0);
        graph.addConnection(mixer.getId(), 0, centrifuge.getId(), 0);
        graph.addConnection(centrifuge.getId(), 0, mixer.getId(), 1);

        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        Assertions.assertEquals(0.5, effMap.get(mixer.getId()), 0.01);
        Assertions.assertEquals(0.5, effMap.get(centrifuge.getId()), 0.01);
    }
}
