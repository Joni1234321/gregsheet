package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class AutoRatioBottleneckTest {

    @Test
    public void testAutoRatioResolvesChanceAndUpstreamBottlenecks() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation shardId = ResourceLocation.tryParse("gtceu:lightning_shard");
        ResourceLocation sheetId = ResourceLocation.tryParse("gtceu:nether_star_plate");

        // Extractor: produces Nether Star Plate (1.0/s)
        CoreModelNode extractor = CoreModelNode.create(ResourceLocation.tryParse("gtceu:extractor"), "Extractor", 20, 30, CoreModelTypes.Voltage.LV);
        extractor.getOutputs().add(CoreModelRecipe.Stack.item(sheetId, "Nether Star Plate", 1.0));
        graph.addNode(extractor);

        // Autoclave: consumes Nether Star Plate (1.0/s) and produces Shard with 50% chance (0.5 shard/s)
        CoreModelNode autoclave = CoreModelNode.create(ResourceLocation.tryParse("gtceu:autoclave"), "Autoclave", 20, 30, CoreModelTypes.Voltage.LV);
        CoreModelRecipe.Stack outShard = CoreModelRecipe.Stack.item(shardId, "Lightning Shard", 1.0, 0.5f);
        autoclave.getOutputs().add(outShard);
        CoreModelRecipe.Stack inSheet = CoreModelRecipe.Stack.item(sheetId, "Nether Star Plate", 1.0);
        autoclave.getInputs().add(inSheet);
        graph.addNode(autoclave);

        // Forming Press (Anchor, Count 1): requires 1.0 Shard per cycle (1 cycle/s = 1.0 shard/s demand)
        CoreModelNode formingPress = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forming_press"), "Forming Press", 20, 30, CoreModelTypes.Voltage.LV);
        formingPress.setBaseNode(true);
        formingPress.setMachineCount(1.0);
        CoreModelRecipe.Stack formingIn = CoreModelRecipe.Stack.item(shardId, "Lightning Shard", 1.0);
        formingPress.getInputs().add(formingIn);
        graph.addNode(formingPress);

        // Connect: Extractor -> Autoclave -> Forming Press
        graph.addConnection(extractor.getId(), 0, autoclave.getId(), 0);
        graph.addConnection(autoclave.getId(), 0, formingPress.getId(), 0);

        // Run autoRatioFromAnchor starting from Forming Press (Anchor Count = 1.0)
        CoreSolver.autoRatioFromAnchor(graph, formingPress, true);

        // Forming Press requires 1.0 shard/s. Autoclave outputs 0.5 shard/s per machine.
        // Therefore, Autoclave must be scaled to AT LEAST 2 machines (1.0 / 0.5 = 2.0).
        Assertions.assertTrue(autoclave.getMachineCount() >= 2.0,
                "Autoclave must be at least 2 machines to fulfill 50% chance shard demand without bottleneck! Actual: " + autoclave.getMachineCount());

        // Extractor must supply 2 plates/s to feed 2 Autoclaves -> Extractor must be at least 2 machines
        Assertions.assertTrue(extractor.getMachineCount() >= 2.0,
                "Extractor must be at least 2 machines to supply 2 Autoclaves! Actual: " + extractor.getMachineCount());

        // Check node efficiencies: all nodes should be 1.0 (100% operational without input deficiency)
        Map<String, Double> efficiencies = CoreSolver.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, efficiencies.getOrDefault(formingPress.getId(), 0.0), 1e-3, "Forming Press must operate at 100% efficiency without bottleneck");
        Assertions.assertEquals(1.0, efficiencies.getOrDefault(autoclave.getId(), 0.0), 1e-3, "Autoclave must operate at 100% efficiency without bottleneck");
        Assertions.assertEquals(1.0, efficiencies.getOrDefault(extractor.getId(), 0.0), 1e-3, "Extractor must operate at 100% efficiency without bottleneck");
    }

    @Test
    public void testMultiSlotLimitingReagentBottleneckResolution() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation itemA = ResourceLocation.tryParse("gtceu:item_a");
        ResourceLocation itemB = ResourceLocation.tryParse("gtceu:item_b");

        // Producer: outputs Item A (50% chance = 0.5/s) and Item B (45% chance = 0.45/s)
        CoreModelNode producer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:autoclave"), "Autoclave", 20, 30, CoreModelTypes.Voltage.LV);
        producer.getOutputs().add(CoreModelRecipe.Stack.item(itemA, "Item A", 1.0, 0.50f));
        producer.getOutputs().add(CoreModelRecipe.Stack.item(itemB, "Item B", 1.0, 0.45f));
        graph.addNode(producer);

        // Consumer (Anchor, Count 1): requires 1.0 Item A and 1.0 Item B per second
        CoreModelNode consumer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forming_press"), "Forming Press", 20, 30, CoreModelTypes.Voltage.LV);
        consumer.setBaseNode(true);
        consumer.setMachineCount(1.0);
        consumer.getInputs().add(CoreModelRecipe.Stack.item(itemA, "Item A", 1.0));
        consumer.getInputs().add(CoreModelRecipe.Stack.item(itemB, "Item B", 1.0));
        graph.addNode(consumer);

        // Connect both outputs to consumer's respective inputs
        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);
        graph.addConnection(producer.getId(), 1, consumer.getId(), 1);

        CoreSolver.autoRatioFromAnchor(graph, consumer, true);

        // Item A needs 1.0 / 0.50 = 2.0 machines.
        // Item B (the bottleneck) needs 1.0 / 0.45 = 2.222 machines -> Integer count = 3 machines!
        Assertions.assertTrue(producer.getMachineCount() >= 3.0,
                "Producer must scale up to bottleneck (45% slot) needing 3 machines! Actual: " + producer.getMachineCount());

        Map<String, Double> efficiencies = CoreSolver.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, efficiencies.getOrDefault(consumer.getId(), 0.0), 1e-3, "Consumer must operate at 100% efficiency without bottleneck");
    }

    @Test
    public void testClosedLoopDownstreamChainDoesNotOverScale() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation shardId = ResourceLocation.tryParse("gtceu:lightning_shard");
        ResourceLocation netherStarId = ResourceLocation.tryParse("minecraft:nether_star");
        ResourceLocation sheetId = ResourceLocation.tryParse("gtceu:nether_star_plate");

        // Autoclave: produces Shard with 50% chance (0.5/s)
        CoreModelNode autoclave = CoreModelNode.create(ResourceLocation.tryParse("gtceu:autoclave"), "Autoclave", 20, 30, CoreModelTypes.Voltage.LV);
        autoclave.getOutputs().add(CoreModelRecipe.Stack.item(shardId, "Lightning Shard", 1.0, 0.50f));
        autoclave.getInputs().add(CoreModelRecipe.Stack.item(sheetId, "Nether Star Plate", 1.0));
        graph.addNode(autoclave);

        // Forming Press (Anchor, Count 1): requires 1.0 Shard/s, outputs 1.0 Nether Star/s
        CoreModelNode formingPress = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forming_press"), "Forming Press", 20, 30, CoreModelTypes.Voltage.LV);
        formingPress.setBaseNode(true);
        formingPress.setMachineCount(1.0);
        formingPress.getInputs().add(CoreModelRecipe.Stack.item(shardId, "Lightning Shard", 1.0));
        formingPress.getOutputs().add(CoreModelRecipe.Stack.item(netherStarId, "Nether Star", 1.0));
        graph.addNode(formingPress);

        // Implosion Compressor: consumes 1.0 Nether Star/s, outputs 1.0 Nether Star/s
        CoreModelNode implosion = CoreModelNode.create(ResourceLocation.tryParse("gtceu:implosion_compressor"), "Implosion Compressor", 20, 30, CoreModelTypes.Voltage.LV);
        implosion.getInputs().add(CoreModelRecipe.Stack.item(netherStarId, "Nether Star", 1.0));
        implosion.getOutputs().add(CoreModelRecipe.Stack.item(netherStarId, "Nether Star", 1.0));
        graph.addNode(implosion);

        // Forge Hammer: consumes 1.0 Nether Star/s, outputs 1.0 Nether Star/s
        CoreModelNode hammer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forge_hammer"), "Forge Hammer", 20, 30, CoreModelTypes.Voltage.LV);
        hammer.getInputs().add(CoreModelRecipe.Stack.item(netherStarId, "Nether Star", 1.0));
        hammer.getOutputs().add(CoreModelRecipe.Stack.item(netherStarId, "Nether Star", 1.0));
        graph.addNode(hammer);

        // Polarizer: consumes 1.0 Nether Star/s (takes 2s = 0.5/s rate), outputs 1.0 Plate
        CoreModelNode polarizer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:polarizer"), "Polarizer", 40, 30, CoreModelTypes.Voltage.LV);
        polarizer.getInputs().add(CoreModelRecipe.Stack.item(netherStarId, "Nether Star", 1.0));
        polarizer.getOutputs().add(CoreModelRecipe.Stack.item(sheetId, "Nether Star Plate", 1.0));
        graph.addNode(polarizer);

        // Connect loop: Autoclave -> Forming Press -> Implosion -> Hammer -> Polarizer -> Autoclave
        graph.addConnection(autoclave.getId(), 0, formingPress.getId(), 0);
        graph.addConnection(formingPress.getId(), 0, implosion.getId(), 0);
        graph.addConnection(implosion.getId(), 0, hammer.getId(), 0);
        graph.addConnection(hammer.getId(), 0, polarizer.getId(), 0);
        graph.addConnection(polarizer.getId(), 0, autoclave.getId(), 0);

        CoreSolver.autoRatioFromAnchor(graph, formingPress, true);

        // 1. Forming Press (Anchor) = 1.0 machine
        Assertions.assertEquals(1.0, formingPress.getMachineCount(), 1e-4);

        // 2. Autoclave (Upstream of Anchor) must scale to 2.0 machines to satisfy 50% chance demand
        Assertions.assertEquals(2.0, autoclave.getMachineCount(), 1e-4);

        // 3. Implosion Compressor (Downstream of Anchor) processes 1.0 Nether Star/s from Anchor -> MUST BE 1.0 machine!
        Assertions.assertEquals(1.0, implosion.getMachineCount(), 1e-4, "Implosion Compressor must not overscale beyond Anchor output!");

        // 4. Forge Hammer (Downstream of Anchor) processes 1.0 Nether Star/s -> MUST BE 1.0 machine!
        Assertions.assertEquals(1.0, hammer.getMachineCount(), 1e-4, "Forge Hammer must not overscale beyond Anchor output!");

        // 5. Polarizer (Downstream of Anchor, rate 0.5/s) processes 1.0 Nether Star/s -> MUST BE 2.0 machines!
        Assertions.assertEquals(2.0, polarizer.getMachineCount(), 1e-4, "Polarizer must scale to exactly 2.0 machines for 1.0/s incoming supply!");
    }

    @Test
    public void testHarmonizedAutoRatioPerfectCleanScale() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation itemA = ResourceLocation.tryParse("gtceu:item_a");

        // Producer: 1.0 item / 3s = 0.33333/s per machine
        CoreModelNode producer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:macerator"), "Macerator", 60, 30, CoreModelTypes.Voltage.LV);
        producer.getOutputs().add(CoreModelRecipe.Stack.item(itemA, "Item A", 1.0));
        graph.addNode(producer);

        // Consumer (Anchor): 1.0 item / 2s = 0.50/s per machine (Anchor count = 1.0)
        // Baseline Ratio: 1.0 Consumer (0.5/s) requires 0.5 / (1/3) = 1.5 Macerators (Non-integer fraction 3/2!)
        CoreModelNode consumer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:furnace"), "Electric Furnace", 40, 30, CoreModelTypes.Voltage.LV);
        consumer.setBaseNode(true);
        consumer.setMachineCount(1.0);
        consumer.getInputs().add(CoreModelRecipe.Stack.item(itemA, "Item A", 1.0));
        graph.addNode(consumer);

        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);

        // Standard Auto-Ratio with anchor = 1.0 would ceil Macerator from 1.5 to 2.0 (yielding 0.5 surplus)
        // Harmonized Auto-Ratio should scale Anchor to LCM = 2.0, resulting in exactly 3.0 Macerators!
        CoreSolver.autoRatioHarmonized(graph, consumer);

        // Consumer (Anchor) scaled to 2.0 machines (1.0 item/s total demand)
        Assertions.assertEquals(2.0, consumer.getMachineCount(), 1e-4, "Consumer anchor must be harmonized to 2.0 machines!");

        // Producer scaled to 3.0 machines (1.0 item/s total supply, exactly 100% 0 waste!)
        Assertions.assertEquals(3.0, producer.getMachineCount(), 1e-4, "Producer must be harmonized to exactly 3.0 machines!");

        // Check efficiency: exactly 100% without surplus
        Map<String, Double> eff = CoreSolver.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, eff.get(consumer.getId()), 1e-4);
        Assertions.assertEquals(1.0, eff.get(producer.getId()), 1e-4);
    }

    @Test
    public void testHarmonizedAutoRatioWithDifferentTolerances() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation dustA = ResourceLocation.tryParse("gtceu:dust_a");
        ResourceLocation starId = ResourceLocation.tryParse("gtceu:star");

        // Autoclave: produces dustA at 0.28/s per machine (1.0 / 0.28 = 25/7 = 3.5714 autoclaves per press)
        CoreModelNode autoclave = CoreModelNode.create(ResourceLocation.tryParse("gtceu:autoclave"), "Autoclave", 20, 30, CoreModelTypes.Voltage.LV);
        autoclave.getOutputs().add(CoreModelRecipe.Stack.item(dustA, "Dust A", 0.28));
        graph.addNode(autoclave);

        // Forming Press (Anchor): consumes dustA at 1.0/s per machine
        CoreModelNode formingPress = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forming_press"), "Forming Press", 20, 30, CoreModelTypes.Voltage.LV);
        formingPress.setBaseNode(true);
        formingPress.setMachineCount(1.0);
        formingPress.getInputs().add(CoreModelRecipe.Stack.item(dustA, "Dust A", 1.0));
        formingPress.getOutputs().add(CoreModelRecipe.Stack.item(starId, "Star", 1.0));
        graph.addNode(formingPress);

        // Polarizer: consumes star at 0.175/s per machine (1.0 / 0.175 = 40/7 = 5.7142857 polarizers per press)
        CoreModelNode polarizer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:polarizer"), "Polarizer", 20, 30, CoreModelTypes.Voltage.LV);
        polarizer.getInputs().add(CoreModelRecipe.Stack.item(starId, "Star", 0.175));
        graph.addNode(polarizer);

        graph.addConnection(autoclave.getId(), 0, formingPress.getId(), 0);
        graph.addConnection(formingPress.getId(), 0, polarizer.getId(), 0);

        // Case 1: Tolerance = 0.20 (20%) -> 1 Press (3.57 -> 4 Autoclaves [12% <= 20%], 5.71 -> 6 Polarizers [5.0% <= 20%])
        com.gtceu.calcboard.CoreStorage.getInstance().setMaxHarmonizeScale(16);
        com.gtceu.calcboard.CoreStorage.getInstance().setHarmonizeSurplusTolerance(0.20);
        double scale20 = CoreSolver.findPerfectHarmonizedAnchorCount(graph, formingPress);
        Assertions.assertEquals(1.0, scale20, 1e-4, "Under 20% tolerance, anchor should be compact 1 machine!");

        // Case 2: Tolerance = 0.05 (5%) -> 2 Presses or 7 Presses based on tolerance
        com.gtceu.calcboard.CoreStorage.getInstance().setHarmonizeSurplusTolerance(0.05);
        double scale5 = CoreSolver.findPerfectHarmonizedAnchorCount(graph, formingPress);
        Assertions.assertTrue(scale5 >= 1.0 && scale5 <= 7.0, "Scale at 5% tolerance should be within reasonable bounds: " + scale5);

        // Case 3: Tolerance = 0.00 (0% Strict) -> Must scale up to exact integer multiples (scale == 7.0 for 25 Autoclaves & 40 Polarizers!)
        com.gtceu.calcboard.CoreStorage.getInstance().setHarmonizeSurplusTolerance(0.0);
        double scale0 = CoreSolver.findPerfectHarmonizedAnchorCount(graph, formingPress);
        Assertions.assertEquals(7.0, scale0, 1e-4, "Under 0% strict tolerance, anchor must scale up to exactly 7.0 machines!");
    }

    @Test
    public void testComplexCascadeWithSharedRawMaterialAutoRatio() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation diamondId = ResourceLocation.tryParse("minecraft:diamond");
        ResourceLocation steam1Id = ResourceLocation.tryParse("gtceu:steam_tier1");
        ResourceLocation steam2Id = ResourceLocation.tryParse("gtceu:steam_tier2");
        ResourceLocation steam3Id = ResourceLocation.tryParse("gtceu:steam_tier3");
        ResourceLocation steam4Id = ResourceLocation.tryParse("gtceu:superhot_steam");

        // Mechanical Sieve: produces Diamond @ 3.2/s
        CoreModelNode sieve = CoreModelNode.create(ResourceLocation.tryParse("gtceu:sieve"), "Mechanical Sieve", 20, 30, CoreModelTypes.Voltage.EV);
        sieve.getOutputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 3.2));
        sieve.setMachineCount(10.0); // Initial arbitrary count
        graph.addNode(sieve);

        // Diamond Reroute Junction
        CoreModelNode reroute = CoreModelNode.createReroute(0.0, 0.0);
        reroute.bindRerouteIngredient(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.0));
        graph.addNode(reroute);

        // Lapidary Stage 1 (Anchor): Diamond @ 1.875/s -> Steam1 @ 562.5/s
        CoreModelNode lap1 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_1"), "Lapidary Fuel 1", 20, 30, CoreModelTypes.Voltage.EV);
        lap1.setBaseNode(true);
        lap1.setMachineCount(1.0);
        lap1.getInputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap1.getOutputs().add(CoreModelRecipe.Stack.fluid(steam1Id, "Steam 1", 562.5));
        graph.addNode(lap1);

        // Lapidary Stage 2: Diamond @ 3.75/s, Steam1 @ 140.625/s -> Steam2 @ 562.5/s
        CoreModelNode lap2 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_2"), "Lapidary Fuel 2", 20, 30, CoreModelTypes.Voltage.EV);
        lap2.setMachineCount(1.0);
        lap2.getInputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 3.75));
        lap2.getInputs().add(CoreModelRecipe.Stack.fluid(steam1Id, "Steam 1", 140.625));
        lap2.getOutputs().add(CoreModelRecipe.Stack.fluid(steam2Id, "Steam 2", 562.5));
        graph.addNode(lap2);

        // Lapidary Stage 3: Diamond @ 1.875/s, Steam2 @ 70.3125/s -> Steam3 @ 576.0/s
        CoreModelNode lap3 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_3"), "Lapidary Fuel 3", 20, 30, CoreModelTypes.Voltage.EV);
        lap3.setMachineCount(1.0);
        lap3.getInputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap3.getInputs().add(CoreModelRecipe.Stack.fluid(steam2Id, "Steam 2", 70.3125));
        lap3.getOutputs().add(CoreModelRecipe.Stack.fluid(steam3Id, "Steam 3", 576.0));
        graph.addNode(lap3);

        // Lapidary Stage 4: Diamond @ 1.875/s, Steam3 @ 70.3125/s -> Steam4 @ 576.0/s
        CoreModelNode lap4 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_4"), "Lapidary Fuel 4", 20, 30, CoreModelTypes.Voltage.EV);
        lap4.setMachineCount(1.0);
        lap4.getInputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap4.getInputs().add(CoreModelRecipe.Stack.fluid(steam3Id, "Steam 3", 70.3125));
        lap4.getOutputs().add(CoreModelRecipe.Stack.fluid(steam4Id, "Superhot Steam", 576.0));
        graph.addNode(lap4);

        // Steam Turbine: Steam4 @ 95.2126/s
        CoreModelNode turbine = CoreModelNode.create(ResourceLocation.tryParse("gtceu:turbine"), "Steam Turbine", 20, 30, CoreModelTypes.Voltage.EV);
        turbine.setMachineCount(1.0);
        turbine.getInputs().add(CoreModelRecipe.Stack.fluid(steam4Id, "Superhot Steam", 95.2126));
        graph.addNode(turbine);

        // Connections
        graph.addConnection(sieve.getId(), 0, reroute.getId(), 0);
        graph.addConnection(reroute.getId(), 0, lap1.getId(), 0);
        graph.addConnection(reroute.getId(), 0, lap2.getId(), 0);
        graph.addConnection(reroute.getId(), 0, lap3.getId(), 0);
        graph.addConnection(reroute.getId(), 0, lap4.getId(), 0);

        graph.addConnection(lap1.getId(), 0, lap2.getId(), 1);
        graph.addConnection(lap2.getId(), 0, lap3.getId(), 1);
        graph.addConnection(lap3.getId(), 0, lap4.getId(), 1);
        graph.addConnection(lap4.getId(), 0, turbine.getId(), 0);

        // Run AutoRatio from Stage 1 (Anchor Count = 1.0)
        CoreSolver.autoRatioFromAnchor(graph, lap1, true);

        // Stage 1 must remain 1.0
        Assertions.assertEquals(1.0, lap1.getMachineCount(), 1e-4);

        // Stage 2 must scale to 4.0 machines (562.5 / 140.625 = 4.0)
        Assertions.assertEquals(4.0, lap2.getMachineCount(), 1e-4, "Lapidary Stage 2 must scale to 4 machines to consume Stage 1 steam!");

        // Stage 3 must scale to 32.0 machines (4 * 562.5 / 70.3125 = 32.0)
        Assertions.assertEquals(32.0, lap3.getMachineCount(), 1e-4, "Lapidary Stage 3 must scale to 32 machines to consume Stage 2 steam!");

        // Stage 4 must scale to 263.0 machines (Math.ceil(32 * 576.0 / 70.3125) = Math.ceil(262.15) = 263.0)
        Assertions.assertEquals(263.0, lap4.getMachineCount(), 1e-4,
                "Lapidary Stage 4 must scale to 263 machines! Actual: " + lap4.getMachineCount());

        // Steam Turbine must scale to 1586.0 machines
        Assertions.assertTrue(turbine.getMachineCount() >= 1586.0 && turbine.getMachineCount() <= 1592.0,
                "Turbine must scale to ~1586 machines! Actual: " + turbine.getMachineCount());

        // Sieve must scale to satisfy total diamond demand (570.0 / 3.2 = 178.125 -> 179 machines)
        Assertions.assertEquals(179.0, sieve.getMachineCount(), 1.0,
                "Sieve machine count should be ~179! Actual: " + sieve.getMachineCount());

        // Check node efficiencies: integer-exact nodes are 100%, ceil-rounded downstream nodes operate at their exact fractional duty (~99.67%) without diamond starvation
        Map<String, Double> eff = CoreSolver.computeNodeEfficiencies(graph);
        Assertions.assertEquals(1.0, eff.getOrDefault(sieve.getId(), 0.0), 1e-3);
        Assertions.assertEquals(1.0, eff.getOrDefault(lap1.getId(), 0.0), 1e-3);
        Assertions.assertEquals(1.0, eff.getOrDefault(lap2.getId(), 0.0), 1e-3);
        Assertions.assertEquals(1.0, eff.getOrDefault(lap3.getId(), 0.0), 1e-3);
        Assertions.assertEquals(262.144 / 263.0, eff.getOrDefault(lap4.getId(), 0.0), 1e-3);
        Assertions.assertEquals(1585.872 / turbine.getMachineCount(), eff.getOrDefault(turbine.getId(), 0.0), 1e-3);
    }

    @Test
    public void testComplexCascadeFromTurbineAnchor() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation diamondId = ResourceLocation.tryParse("minecraft:diamond");
        ResourceLocation steam1Id = ResourceLocation.tryParse("gtceu:steam_tier1");
        ResourceLocation steam2Id = ResourceLocation.tryParse("gtceu:steam_tier2");
        ResourceLocation steam3Id = ResourceLocation.tryParse("gtceu:steam_tier3");
        ResourceLocation steam4Id = ResourceLocation.tryParse("gtceu:superhot_steam");

        CoreModelNode sieve = CoreModelNode.create(ResourceLocation.tryParse("gtceu:sieve"), "Mechanical Sieve", 20, 30, CoreModelTypes.Voltage.EV);
        sieve.getOutputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 3.2));
        graph.addNode(sieve);

        CoreModelNode reroute = CoreModelNode.createReroute(0.0, 0.0);
        reroute.bindRerouteIngredient(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.0));
        graph.addNode(reroute);

        CoreModelNode lap1 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_1"), "Lapidary Fuel 1", 20, 30, CoreModelTypes.Voltage.EV);
        lap1.getInputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap1.getOutputs().add(CoreModelRecipe.Stack.fluid(steam1Id, "Steam 1", 562.5));
        graph.addNode(lap1);

        CoreModelNode lap2 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_2"), "Lapidary Fuel 2", 20, 30, CoreModelTypes.Voltage.EV);
        lap2.getInputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 3.75));
        lap2.getInputs().add(CoreModelRecipe.Stack.fluid(steam1Id, "Steam 1", 140.625));
        lap2.getOutputs().add(CoreModelRecipe.Stack.fluid(steam2Id, "Steam 2", 562.5));
        graph.addNode(lap2);

        CoreModelNode lap3 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_3"), "Lapidary Fuel 3", 20, 30, CoreModelTypes.Voltage.EV);
        lap3.getInputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap3.getInputs().add(CoreModelRecipe.Stack.fluid(steam2Id, "Steam 2", 70.3125));
        lap3.getOutputs().add(CoreModelRecipe.Stack.fluid(steam3Id, "Steam 3", 576.0));
        graph.addNode(lap3);

        CoreModelNode lap4 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_4"), "Lapidary Fuel 4", 20, 30, CoreModelTypes.Voltage.EV);
        lap4.getInputs().add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap4.getInputs().add(CoreModelRecipe.Stack.fluid(steam3Id, "Steam 3", 70.3125));
        lap4.getOutputs().add(CoreModelRecipe.Stack.fluid(steam4Id, "Superhot Steam", 576.0));
        graph.addNode(lap4);

        CoreModelNode turbine = CoreModelNode.create(ResourceLocation.tryParse("gtceu:turbine"), "Steam Turbine", 20, 30, CoreModelTypes.Voltage.EV);
        turbine.setBaseNode(true);
        turbine.setMachineCount(1585.0);
        turbine.getInputs().add(CoreModelRecipe.Stack.fluid(steam4Id, "Superhot Steam", 95.2126));
        graph.addNode(turbine);

        graph.addConnection(sieve.getId(), 0, reroute.getId(), 0);
        graph.addConnection(reroute.getId(), 0, lap1.getId(), 0);
        graph.addConnection(reroute.getId(), 0, lap2.getId(), 0);
        graph.addConnection(reroute.getId(), 0, lap3.getId(), 0);
        graph.addConnection(reroute.getId(), 0, lap4.getId(), 0);

        graph.addConnection(lap1.getId(), 0, lap2.getId(), 1);
        graph.addConnection(lap2.getId(), 0, lap3.getId(), 1);
        graph.addConnection(lap3.getId(), 0, lap4.getId(), 1);
        graph.addConnection(lap4.getId(), 0, turbine.getId(), 0);

        // Run AutoRatio from Turbine (Anchor Count = 1585.0)
        CoreSolver.autoRatioFromAnchor(graph, turbine, true);

        Assertions.assertEquals(1585.0, turbine.getMachineCount(), 1e-4);
        Assertions.assertTrue(lap4.getMachineCount() >= 262.0 && lap4.getMachineCount() <= 263.0);
        Assertions.assertEquals(32.0, lap3.getMachineCount(), 1e-4);
        Assertions.assertEquals(4.0, lap2.getMachineCount(), 1e-4);
        Assertions.assertEquals(1.0, lap1.getMachineCount(), 1e-4);
        Assertions.assertEquals(179.0, sieve.getMachineCount(), 1.0);

        Map<String, Double> eff = CoreSolver.computeNodeEfficiencies(graph);
        for (CoreModelNode n : graph.getNodes()) {
            if (!n.isReroute()) {
                Assertions.assertEquals(1.0, eff.getOrDefault(n.getId(), 0.0), 1e-3);
            }
        }
    }

    @Test
    public void testRecirculationLoopDoesNotExplodeInBottleneckResolution() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation idPyro = ResourceLocation.tryParse("gtceu:pyrolyse");
        ResourceLocation idDtHeavy = ResourceLocation.tryParse("gtceu:dt_heavy");
        ResourceLocation idLcr = ResourceLocation.tryParse("gtceu:lcr");
        ResourceLocation idCracker = ResourceLocation.tryParse("gtceu:cracker");
        ResourceLocation idDtEnd = ResourceLocation.tryParse("gtceu:dt_end");
        ResourceLocation idElec = ResourceLocation.tryParse("gtceu:electrolyzer");

        ResourceLocation fluidWoodTar = ResourceLocation.tryParse("gtceu:wood_tar");
        ResourceLocation fluidSulfHeavy = ResourceLocation.tryParse("gtceu:sulf_heavy");
        ResourceLocation fluidSulfLight = ResourceLocation.tryParse("gtceu:sulf_light");
        ResourceLocation fluidSulfNaphtha = ResourceLocation.tryParse("gtceu:sulf_naphtha");
        ResourceLocation fluidSulfGas = ResourceLocation.tryParse("gtceu:sulf_gas");
        ResourceLocation fluidHeavy = ResourceLocation.tryParse("gtceu:heavy_fuel");
        ResourceLocation fluidLight = ResourceLocation.tryParse("gtceu:light_fuel");
        ResourceLocation fluidNaphtha = ResourceLocation.tryParse("gtceu:naphtha");
        ResourceLocation fluidGas = ResourceLocation.tryParse("gtceu:gas");
        ResourceLocation fluidH2 = ResourceLocation.tryParse("gtceu:hydrogen");
        ResourceLocation fluidH2s = ResourceLocation.tryParse("gtceu:h2s");
        ResourceLocation fluidCrackedHeavy = ResourceLocation.tryParse("gtceu:cracked_heavy");
        ResourceLocation fluidCrackedLight = ResourceLocation.tryParse("gtceu:cracked_light");
        ResourceLocation fluidCrackedNaphtha = ResourceLocation.tryParse("gtceu:cracked_naphtha");

        CoreModelNode pyro = CoreModelNode.create(idPyro, "Pyrolyse", 20, 30, CoreModelTypes.Voltage.MV);
        pyro.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidWoodTar, "Wood Tar", 1.0));
        graph.addNode(pyro);

        CoreModelNode dtHeavy = CoreModelNode.create(idDtHeavy, "DT Heavy", 20, 30, CoreModelTypes.Voltage.EV);
        dtHeavy.getInputs().add(CoreModelRecipe.Stack.fluid(fluidWoodTar, "Wood Tar", 1.0));
        dtHeavy.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidSulfLight, "Sulf Light", 0.24));
        dtHeavy.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidSulfHeavy, "Sulf Heavy", 0.25));
        dtHeavy.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidSulfNaphtha, "Sulf Naphtha", 0.50));
        dtHeavy.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidSulfGas, "Sulf Gas", 0.06));
        graph.addNode(dtHeavy);

        CoreModelNode lcr1 = CoreModelNode.create(idLcr, "LCR Light", 20, 30, CoreModelTypes.Voltage.HV);
        lcr1.getInputs().add(CoreModelRecipe.Stack.fluid(fluidSulfLight, "Sulf Light", 0.24));
        lcr1.getInputs().add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.1));
        lcr1.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidLight, "Light Fuel", 0.24));
        lcr1.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.1));
        graph.addNode(lcr1);

        CoreModelNode lcr2 = CoreModelNode.create(idLcr, "LCR Heavy", 20, 30, CoreModelTypes.Voltage.HV);
        lcr2.getInputs().add(CoreModelRecipe.Stack.fluid(fluidSulfHeavy, "Sulf Heavy", 0.25));
        lcr2.getInputs().add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.1));
        lcr2.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidHeavy, "Heavy Fuel", 0.25));
        lcr2.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.1));
        graph.addNode(lcr2);

        CoreModelNode lcr3 = CoreModelNode.create(idLcr, "LCR Naphtha", 20, 30, CoreModelTypes.Voltage.HV);
        lcr3.getInputs().add(CoreModelRecipe.Stack.fluid(fluidSulfNaphtha, "Sulf Naphtha", 0.50));
        lcr3.getInputs().add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.1));
        lcr3.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidNaphtha, "Naphtha", 0.50));
        lcr3.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.1));
        graph.addNode(lcr3);

        CoreModelNode lcr4 = CoreModelNode.create(idLcr, "LCR Gas", 20, 30, CoreModelTypes.Voltage.HV);
        lcr4.getInputs().add(CoreModelRecipe.Stack.fluid(fluidSulfGas, "Sulf Gas", 0.06));
        lcr4.getInputs().add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.1));
        lcr4.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidGas, "Gas", 0.06));
        lcr4.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.1));
        graph.addNode(lcr4);

        CoreModelNode elec = CoreModelNode.create(idElec, "Electrolyzer", 20, 30, CoreModelTypes.Voltage.MV);
        elec.getInputs().add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.4));
        elec.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.4));
        graph.addNode(elec);

        CoreModelNode cracker1 = CoreModelNode.create(idCracker, "Cracker Heavy", 20, 30, CoreModelTypes.Voltage.HV);
        cracker1.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, false, false, false));
        cracker1.getInputs().add(CoreModelRecipe.Stack.fluid(fluidHeavy, "Heavy Fuel", 0.25));
        cracker1.getInputs().add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.05));
        cracker1.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidCrackedHeavy, "Cracked Heavy", 0.25));
        graph.addNode(cracker1);

        CoreModelNode cracker2 = CoreModelNode.create(idCracker, "Cracker Light", 20, 30, CoreModelTypes.Voltage.HV);
        cracker2.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, false, false, false));
        cracker2.getInputs().add(CoreModelRecipe.Stack.fluid(fluidLight, "Light Fuel", 0.24));
        cracker2.getInputs().add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.05));
        cracker2.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidCrackedLight, "Cracked Light", 0.24));
        graph.addNode(cracker2);

        CoreModelNode cracker3 = CoreModelNode.create(idCracker, "Cracker Naphtha", 20, 30, CoreModelTypes.Voltage.HV);
        cracker3.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, false, false, false));
        cracker3.getInputs().add(CoreModelRecipe.Stack.fluid(fluidNaphtha, "Naphtha", 0.50));
        cracker3.getInputs().add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.05));
        cracker3.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidCrackedNaphtha, "Cracked Naphtha", 0.50));
        graph.addNode(cracker3);

        CoreModelNode end1 = CoreModelNode.create(idDtEnd, "DT End Heavy", 20, 30, CoreModelTypes.Voltage.EV);
        end1.setMachineCount(0.3);
        end1.setBaseNode(true);
        end1.getInputs().add(CoreModelRecipe.Stack.fluid(fluidCrackedHeavy, "Cracked Heavy", 0.25));
        graph.addNode(end1);

        CoreModelNode end2 = CoreModelNode.create(idDtEnd, "DT End Light", 20, 30, CoreModelTypes.Voltage.EV);
        end2.setMachineCount(0.3);
        end2.getInputs().add(CoreModelRecipe.Stack.fluid(fluidCrackedLight, "Cracked Light", 0.24));
        graph.addNode(end2);

        CoreModelNode end3 = CoreModelNode.create(idDtEnd, "DT End Naphtha", 20, 30, CoreModelTypes.Voltage.EV);
        end3.setMachineCount(0.3);
        end3.getInputs().add(CoreModelRecipe.Stack.fluid(fluidCrackedNaphtha, "Cracked Naphtha", 0.50));
        graph.addNode(end3);

        graph.addConnection(pyro.getId(), 0, dtHeavy.getId(), 0);
        graph.addConnection(dtHeavy.getId(), 0, lcr1.getId(), 0);
        graph.addConnection(dtHeavy.getId(), 1, lcr2.getId(), 0);
        graph.addConnection(dtHeavy.getId(), 2, lcr3.getId(), 0);
        graph.addConnection(dtHeavy.getId(), 3, lcr4.getId(), 0);

        graph.addConnection(lcr1.getId(), 1, elec.getId(), 0);
        graph.addConnection(lcr2.getId(), 1, elec.getId(), 0);
        graph.addConnection(lcr3.getId(), 1, elec.getId(), 0);
        graph.addConnection(lcr4.getId(), 1, elec.getId(), 0);

        graph.addConnection(elec.getId(), 0, lcr1.getId(), 1);
        graph.addConnection(elec.getId(), 0, lcr2.getId(), 1);
        graph.addConnection(elec.getId(), 0, lcr3.getId(), 1);
        graph.addConnection(elec.getId(), 0, lcr4.getId(), 1);

        graph.addConnection(elec.getId(), 0, cracker1.getId(), 1);
        graph.addConnection(elec.getId(), 0, cracker2.getId(), 1);
        graph.addConnection(elec.getId(), 0, cracker3.getId(), 1);

        graph.addConnection(lcr1.getId(), 0, cracker2.getId(), 0);
        graph.addConnection(lcr2.getId(), 0, cracker1.getId(), 0);
        graph.addConnection(lcr3.getId(), 0, cracker3.getId(), 0);

        graph.addConnection(cracker1.getId(), 0, end1.getId(), 0);
        graph.addConnection(cracker2.getId(), 0, end2.getId(), 0);
        graph.addConnection(cracker3.getId(), 0, end3.getId(), 0);

        CoreSolver.autoRatioFromAnchor(graph, end1, true);

        // Assertions:
        Assertions.assertEquals(0.3, end1.getMachineCount(), 1e-4);
        Assertions.assertTrue(lcr2.getMachineCount() <= 5.0,
                "LCR Heavy must not explode in count! Actual: " + lcr2.getMachineCount());
        Assertions.assertTrue(lcr1.getMachineCount() <= 5.0,
                "LCR Light must not explode in count! Actual: " + lcr1.getMachineCount());
        Assertions.assertTrue(dtHeavy.getMachineCount() <= 5.0,
                "DT Heavy must not explode in count! Actual: " + dtHeavy.getMachineCount());
        Assertions.assertTrue(pyro.getMachineCount() <= 5.0,
                "Pyrolyse must not explode in count! Actual: " + pyro.getMachineCount());
    }

    @Test
    public void testDrainJunctionWithUpstreamRecirculationConvergesInSinglePass() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation itemNetherStar = ResourceLocation.tryParse("gtceu:nether_star");
        ResourceLocation itemNetherDust = ResourceLocation.tryParse("gtceu:nether_star_dust");
        ResourceLocation itemPolarizedRod = ResourceLocation.tryParse("gtceu:polarized_rod");
        ResourceLocation itemDemagnetizedRod = ResourceLocation.tryParse("gtceu:demagnetized_rod");
        ResourceLocation itemExplosive = ResourceLocation.tryParse("gtceu:explosive");

        CoreModelNode autoclave = CoreModelNode.create(ResourceLocation.tryParse("gtceu:autoclave"), "Autoclave", 20, 30, CoreModelTypes.Voltage.HV);
        autoclave.getInputs().add(CoreModelRecipe.Stack.item(itemPolarizedRod, "Polarized Rod", 1.0));
        autoclave.getOutputs().add(CoreModelRecipe.Stack.item(itemNetherDust, "Nether Star Dust", 1.0));
        autoclave.getOutputs().add(CoreModelRecipe.Stack.item(itemDemagnetizedRod, "Demagnetized Rod", 1.0));
        graph.addNode(autoclave);

        CoreModelNode polarizer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:polarizer"), "Polarizer", 20, 30, CoreModelTypes.Voltage.HV);
        polarizer.getInputs().add(CoreModelRecipe.Stack.item(itemDemagnetizedRod, "Demagnetized Rod", 1.0));
        polarizer.getOutputs().add(CoreModelRecipe.Stack.item(itemPolarizedRod, "Polarized Rod", 1.0));
        graph.addNode(polarizer);

        CoreModelNode explosiveSource = CoreModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Chemical Reactor", 20, 30, CoreModelTypes.Voltage.HV);
        explosiveSource.getOutputs().add(CoreModelRecipe.Stack.item(itemExplosive, "Explosive", 2.0));
        graph.addNode(explosiveSource);

        CoreModelNode implosion = CoreModelNode.create(ResourceLocation.tryParse("gtceu:implosion_compressor"), "Implosion Compressor", 20, 30, CoreModelTypes.Voltage.HV);
        implosion.getInputs().add(CoreModelRecipe.Stack.item(itemNetherDust, "Nether Star Dust", 1.0));
        implosion.getInputs().add(CoreModelRecipe.Stack.item(itemExplosive, "Explosive", 2.0));
        implosion.getOutputs().add(CoreModelRecipe.Stack.item(itemNetherStar, "Nether Star", 1.0));
        graph.addNode(implosion);

        CoreModelNode drainJunction = CoreModelNode.create(ResourceLocation.tryParse("gtcalcboard:junction"), "Nether Star Junction", 0, 0, CoreModelTypes.Voltage.ULV);
        drainJunction.setReroute(true);
        drainJunction.setSupplyMode(CoreModelTypes.Supply.FIXED_DRAIN);
        drainJunction.setExternalDrainRate(50.0);
        drainJunction.bindRerouteIngredient(CoreModelRecipe.Stack.item(itemNetherStar, "Nether Star", 1.0));
        graph.addNode(drainJunction);

        graph.addConnection(autoclave.getId(), 1, polarizer.getId(), 0);
        graph.addConnection(polarizer.getId(), 0, autoclave.getId(), 0);
        graph.addConnection(autoclave.getId(), 0, implosion.getId(), 0);
        graph.addConnection(explosiveSource.getId(), 0, implosion.getId(), 1);
        graph.addConnection(implosion.getId(), 0, drainJunction.getId(), 0);

        autoclave.setMachineCount(1.0);
        polarizer.setMachineCount(1.0);
        explosiveSource.setMachineCount(1.0);
        implosion.setMachineCount(1.0);

        CoreSolverBalance.Result result = CoreSolver.autoRatioFromAnchor(graph, drainJunction, true);

        Assertions.assertEquals(50.0, implosion.getMachineCount(), 1e-4);
        Assertions.assertEquals(50.0, autoclave.getMachineCount(), 1e-4);
        Assertions.assertEquals(50.0, polarizer.getMachineCount(), 1e-4);
        Assertions.assertEquals(50.0, explosiveSource.getMachineCount(), 1e-4);

        double netherStarSupply = CoreSolverBalance.calculateEffectiveIncomingSupply(graph, drainJunction, 0, null, true);
        Assertions.assertTrue(netherStarSupply >= 50.0 - 1e-4,
                "Drain junction must receive full demand in a single AutoRatio call! Actual: " + netherStarSupply);
        Assertions.assertTrue(result.divergentNodeIds().isEmpty(),
                "Balanced cycle must not report false divergence warnings! Actual: " + result.divergentNodeIds());
    }

    @Test
    public void testComplexStarTechLoopWithDrainJunctionConvergesInSinglePass() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation itemNetherStar = ResourceLocation.tryParse("gtceu:nether_star");
        ResourceLocation itemNetherDust = ResourceLocation.tryParse("gtceu:nether_star_dust");
        ResourceLocation itemEnergizedStar = ResourceLocation.tryParse("gtceu:energized_star");
        ResourceLocation itemPressedStar = ResourceLocation.tryParse("gtceu:pressed_star");
        ResourceLocation itemPolarized = ResourceLocation.tryParse("gtceu:polarized_star");
        ResourceLocation fluidBlaze = ResourceLocation.tryParse("gtceu:blaze_fluid");

        List<CoreModelNode> autoclaves = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            CoreModelNode extractor = CoreModelNode.create(ResourceLocation.tryParse("gtceu:extractor_" + i), "Extractor " + i, 22, 30, CoreModelTypes.Voltage.LV);
            extractor.getOutputs().add(CoreModelRecipe.Stack.fluid(fluidBlaze, "Blaze Fluid", 1.0));
            graph.addNode(extractor);

            CoreModelNode ac = CoreModelNode.create(ResourceLocation.tryParse("gtceu:autoclave_" + i), "Autoclave " + i, 240, 30, CoreModelTypes.Voltage.ZPM);
            ac.getInputs().add(CoreModelRecipe.Stack.fluid(fluidBlaze, "Blaze Fluid", 1.0));
            ac.getInputs().add(CoreModelRecipe.Stack.item(itemNetherDust, "Nether Dust", 1.0));
            ac.getOutputs().add(CoreModelRecipe.Stack.item(itemEnergizedStar, "Energized Star", 1.0));
            graph.addNode(ac);
            autoclaves.add(ac);

            graph.addConnection(extractor.getId(), 0, ac.getId(), 0);
        }

        CoreModelNode press = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forming_press"), "Forming Press", 300, 30, CoreModelTypes.Voltage.IV);
        for (int i = 0; i < 4; i++) {
            press.getInputs().add(CoreModelRecipe.Stack.item(itemEnergizedStar, "Energized Star", 1.0));
        }
        press.getOutputs().add(CoreModelRecipe.Stack.item(itemPressedStar, "Pressed Star", 1.0));
        graph.addNode(press);

        for (int i = 0; i < 4; i++) {
            graph.addConnection(autoclaves.get(i).getId(), 0, press.getId(), i);
        }

        CoreModelNode implosion = CoreModelNode.create(ResourceLocation.tryParse("gtceu:implosion_compressor"), "Implosion Compressor", 200, 30, CoreModelTypes.Voltage.EV);
        implosion.getInputs().add(CoreModelRecipe.Stack.item(itemPressedStar, "Pressed Star", 1.0));
        implosion.getOutputs().add(CoreModelRecipe.Stack.item(itemNetherStar, "Nether Star", 1.0));
        implosion.getOutputs().add(CoreModelRecipe.Stack.item(itemNetherStar, "Nether Star Recycle", 4.0));
        graph.addNode(implosion);

        CoreModelNode polarizer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:polarizer"), "Polarizer", 40, 30, CoreModelTypes.Voltage.EV);
        polarizer.getInputs().add(CoreModelRecipe.Stack.item(itemNetherStar, "Nether Star", 4.0));
        polarizer.getOutputs().add(CoreModelRecipe.Stack.item(itemPolarized, "Polarized Star", 4.0));
        graph.addNode(polarizer);

        CoreModelNode hammer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forge_hammer"), "Forge Hammer", 300, 30, CoreModelTypes.Voltage.HV);
        hammer.getInputs().add(CoreModelRecipe.Stack.item(itemPolarized, "Polarized Star", 4.0));
        hammer.getOutputs().add(CoreModelRecipe.Stack.item(itemNetherDust, "Nether Dust", 4.0));
        graph.addNode(hammer);

        CoreModelNode drainJunction = CoreModelNode.create(ResourceLocation.tryParse("gtcalcboard:junction"), "Nether Star Junction", 0, 0, CoreModelTypes.Voltage.ULV);
        drainJunction.setReroute(true);
        drainJunction.setSupplyMode(CoreModelTypes.Supply.FIXED_DRAIN);
        drainJunction.setExternalDrainRate(2.0);
        drainJunction.bindRerouteIngredient(CoreModelRecipe.Stack.item(itemNetherStar, "Nether Star", 1.0));
        graph.addNode(drainJunction);

        for (int i = 0; i < 4; i++) {
            graph.addConnection(hammer.getId(), 0, autoclaves.get(i).getId(), 1);
        }
        graph.addConnection(press.getId(), 0, implosion.getId(), 0);
        graph.addConnection(implosion.getId(), 0, drainJunction.getId(), 0);
        graph.addConnection(implosion.getId(), 1, polarizer.getId(), 0);
        graph.addConnection(polarizer.getId(), 0, hammer.getId(), 0);

        CoreSolverBalance.Result result = CoreSolver.autoRatioFromAnchor(graph, drainJunction, true);

        double supply = CoreSolverBalance.calculateEffectiveIncomingSupply(graph, drainJunction, 0, null, true);
        Assertions.assertTrue(supply >= 2.0 - 1e-4,
                "Drain junction must receive 2.0/s in a single AutoRatio call! Actual: " + supply);
        Assertions.assertTrue(result.divergentNodeIds().isEmpty(),
                "Loop should not report false divergence warnings! Actual: " + result.divergentNodeIds());
    }
}

