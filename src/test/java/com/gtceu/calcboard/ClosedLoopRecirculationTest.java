package com.gtceu.calcboard;
import com.gtceu.calcboard.compat.CompatGregtechAddons;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreSolverBalance.Counts;
import com.gtceu.calcboard.core.CoreSolver.Wiring;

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
        cracker.addAddon(new CompatGregtechAddons.EnergyHatch("gtceu:lv_energy_hatch", "LV Energy Hatch", "", ResourceLocation.tryParse("gtceu:lv_energy_hatch"), CoreModelTypes.Voltage.LV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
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
        graph.addConnection(mixer.id, 0, cracker.id, 0);      // Slurry -> Cracker
        graph.addConnection(heater.id, 0, cracker.id, 1);     // Steam -> Cracker
        graph.addConnection(cracker.id, 0, centrifuge.id, 0); // Cracked Slurry -> Centrifuge

        // Closed-loop recirculation: Centrifuge Water (100 mB/s) back to Mixer (40 mB/s) and Heater (4 mB/s)
        graph.addConnection(centrifuge.id, 1, mixer.id, 1);
        graph.addConnection(centrifuge.id, 1, heater.id, 0);

        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        Assertions.assertEquals(1.0, effMap.get(mixer.id), 0.001);
        Assertions.assertEquals(1.0, effMap.get(heater.id), 0.001);
        Assertions.assertEquals(1.0, effMap.get(cracker.id), 0.001);
        Assertions.assertEquals(1.0, effMap.get(centrifuge.id), 0.001);

        CoreSolver.PortFlowStats mixerWaterIn = graph.getInputPortStats(mixer, 1);
        Assertions.assertEquals(Wiring.WIRED, mixerWaterIn.wiring());
        Assertions.assertFalse(mixerWaterIn.isInputDeficit());
        Assertions.assertTrue(mixerWaterIn.connectedRate() >= 40.0 - 0.001);

        CoreSolver.PortFlowStats heaterWaterIn = graph.getInputPortStats(heater, 0);
        Assertions.assertEquals(Wiring.WIRED, heaterWaterIn.wiring());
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

        graph.addConnection(oreSupplier.id, 0, mixer.id, 0);
        graph.addConnection(mixer.id, 0, centrifuge.id, 0);
        graph.addConnection(centrifuge.id, 0, mixer.id, 1);

        Map<String, Double> effMap = graph.computeNodeEfficiencies();

        Assertions.assertEquals(0.5, effMap.get(mixer.id), 0.01);
        Assertions.assertEquals(0.5, effMap.get(centrifuge.id), 0.01);
    }

    @Test
    @DisplayName("Balance settles a loop that sends 98% back, without a loop warning")
    public void balanceSettlesNearlyClosedLoop() {
        CoreModelGraph graph = new CoreModelGraph();
        CoreModelNode source = CoreModelNode.create("Acid Source", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        source.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:acid"), "Acid", 10.0, 1.0));
        CoreModelNode extractor = CoreModelNode.create("Extractor", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        extractor.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:acid"), "Acid", 100.0, 1.0));
        extractor.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:slurry"), "Slurry", 100.0, 1.0));
        CoreModelNode separator = CoreModelNode.create("Separator", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        separator.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:slurry"), "Slurry", 100.0, 1.0));
        separator.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:acid"), "Acid", 98.0, 1.0));
        separator.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bromine"), "Bromine", 2.0, 1.0));
        for (CoreModelNode n : new CoreModelNode[]{source, extractor, separator}) graph.addNode(n);
        graph.addConnection(source.id, 0, extractor.id, 0);
        graph.addConnection(extractor.id, 0, separator.id, 0);
        graph.addConnection(separator.id, 0, extractor.id, 0);
        CoreSolverBalance.Result result = graph.balanceFromAnchor(source, Counts.FRACTIONAL);
        Assertions.assertFalse(result.hasDivergence(), "loop warning on " + result.divergentNodeIds());
        Assertions.assertEquals(5.0, extractor.getMachineCount(), 1e-3);
        Assertions.assertEquals(5.0, separator.getMachineCount(), 1e-3);
        Assertions.assertEquals(1.0, extractor.getEfficiency(), 1e-3);
    }
}
