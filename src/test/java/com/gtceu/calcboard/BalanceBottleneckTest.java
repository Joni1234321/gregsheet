package com.gtceu.calcboard;
import com.gtceu.calcboard.compat.CompatGregtechAddons;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreSolverBalance.Counts;
import com.gtceu.calcboard.core.CoreModelNode.Anchoring;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class BalanceBottleneckTest {

    @Test
    public void testBalanceResolvesChanceAndUpstreamBottlenecks() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation shardId = ResourceLocation.tryParse("gtceu:lightning_shard");
        ResourceLocation sheetId = ResourceLocation.tryParse("gtceu:nether_star_plate");

        // Extractor: produces Nether Star Plate (1.0/s)
        CoreModelNode extractor = CoreModelNode.create(ResourceLocation.tryParse("gtceu:extractor"), "Extractor", 20, 30, CoreModelTypes.Voltage.LV);
        extractor.outputs.add(CoreModelRecipe.Stack.item(sheetId, "Nether Star Plate", 1.0));
        graph.addNode(extractor);

        // Autoclave: consumes Nether Star Plate (1.0/s) and produces Shard with 50% chance (0.5 shard/s)
        CoreModelNode autoclave = CoreModelNode.create(ResourceLocation.tryParse("gtceu:autoclave"), "Autoclave", 20, 30, CoreModelTypes.Voltage.LV);
        CoreModelRecipe.Stack outShard = CoreModelRecipe.Stack.item(shardId, "Lightning Shard", 1.0, 0.5f);
        autoclave.outputs.add(outShard);
        CoreModelRecipe.Stack inSheet = CoreModelRecipe.Stack.item(sheetId, "Nether Star Plate", 1.0);
        autoclave.inputs.add(inSheet);
        graph.addNode(autoclave);

        // Forming Press (Anchor, Count 1): requires 1.0 Shard per cycle (1 cycle/s = 1.0 shard/s demand)
        CoreModelNode formingPress = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forming_press"), "Forming Press", 20, 30, CoreModelTypes.Voltage.LV);
        formingPress.anchoring = Anchoring.ANCHOR;
        formingPress.setMachineCount(1.0);
        CoreModelRecipe.Stack formingIn = CoreModelRecipe.Stack.item(shardId, "Lightning Shard", 1.0);
        formingPress.inputs.add(formingIn);
        graph.addNode(formingPress);

        // Connect: Extractor -> Autoclave -> Forming Press
        graph.addConnection(extractor.id, 0, autoclave.id, 0);
        graph.addConnection(autoclave.id, 0, formingPress.id, 0);

        // Run balanceFromAnchor starting from Forming Press (Anchor Count = 1.0)
        CoreSolverBalance.balanceFromAnchor(graph, formingPress, Counts.WHOLE);

        // Forming Press requires 1.0 shard/s. Autoclave outputs 0.5 shard/s per machine.
        // Therefore, Autoclave must be scaled to AT LEAST 2 machines (1.0 / 0.5 = 2.0).
        Assertions.assertTrue(autoclave.getMachineCount() >= 2.0,
                "Autoclave must be at least 2 machines to fulfill 50% chance shard demand without bottleneck! Actual: " + autoclave.getMachineCount());

        // Extractor must supply 2 plates/s to feed 2 Autoclaves -> Extractor must be at least 2 machines
        Assertions.assertTrue(extractor.getMachineCount() >= 2.0,
                "Extractor must be at least 2 machines to supply 2 Autoclaves! Actual: " + extractor.getMachineCount());

        // Check node efficiencies: all nodes should be 1.0 (100% operational without input deficiency)
        Map<String, Double> efficiencies = graph.computeNodeEfficiencies();
        Assertions.assertEquals(1.0, efficiencies.getOrDefault(formingPress.id, 0.0), 1e-3, "Forming Press must operate at 100% efficiency without bottleneck");
        Assertions.assertEquals(1.0, efficiencies.getOrDefault(autoclave.id, 0.0), 1e-3, "Autoclave must operate at 100% efficiency without bottleneck");
        Assertions.assertEquals(1.0, efficiencies.getOrDefault(extractor.id, 0.0), 1e-3, "Extractor must operate at 100% efficiency without bottleneck");
    }

    @Test
    public void testMultiSlotLimitingReagentBottleneckResolution() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation itemA = ResourceLocation.tryParse("gtceu:item_a");
        ResourceLocation itemB = ResourceLocation.tryParse("gtceu:item_b");

        // Producer: outputs Item A (50% chance = 0.5/s) and Item B (45% chance = 0.45/s)
        CoreModelNode producer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:autoclave"), "Autoclave", 20, 30, CoreModelTypes.Voltage.LV);
        producer.outputs.add(CoreModelRecipe.Stack.item(itemA, "Item A", 1.0, 0.50f));
        producer.outputs.add(CoreModelRecipe.Stack.item(itemB, "Item B", 1.0, 0.45f));
        graph.addNode(producer);

        // Consumer (Anchor, Count 1): requires 1.0 Item A and 1.0 Item B per second
        CoreModelNode consumer = CoreModelNode.create(ResourceLocation.tryParse("gtceu:forming_press"), "Forming Press", 20, 30, CoreModelTypes.Voltage.LV);
        consumer.anchoring = Anchoring.ANCHOR;
        consumer.setMachineCount(1.0);
        consumer.inputs.add(CoreModelRecipe.Stack.item(itemA, "Item A", 1.0));
        consumer.inputs.add(CoreModelRecipe.Stack.item(itemB, "Item B", 1.0));
        graph.addNode(consumer);

        // Connect both outputs to consumer's respective inputs
        graph.addConnection(producer.id, 0, consumer.id, 0);
        graph.addConnection(producer.id, 1, consumer.id, 1);

        CoreSolverBalance.balanceFromAnchor(graph, consumer, Counts.WHOLE);

        // Item A needs 1.0 / 0.50 = 2.0 machines.
        // Item B (the bottleneck) needs 1.0 / 0.45 = 2.222 machines -> Integer count = 3 machines!
        Assertions.assertTrue(producer.getMachineCount() >= 3.0,
                "Producer must scale up to bottleneck (45% slot) needing 3 machines! Actual: " + producer.getMachineCount());

        Map<String, Double> efficiencies = graph.computeNodeEfficiencies();
        Assertions.assertEquals(1.0, efficiencies.getOrDefault(consumer.id, 0.0), 1e-3, "Consumer must operate at 100% efficiency without bottleneck");
    }

    @Test
    public void testComplexCascadeWithSharedRawMaterialBalance() {
        CoreModelGraph graph = new CoreModelGraph();

        ResourceLocation diamondId = ResourceLocation.tryParse("minecraft:diamond");
        ResourceLocation steam1Id = ResourceLocation.tryParse("gtceu:steam_tier1");
        ResourceLocation steam2Id = ResourceLocation.tryParse("gtceu:steam_tier2");
        ResourceLocation steam3Id = ResourceLocation.tryParse("gtceu:steam_tier3");
        ResourceLocation steam4Id = ResourceLocation.tryParse("gtceu:superhot_steam");

        // Mechanical Sieve: produces Diamond @ 3.2/s
        CoreModelNode sieve = CoreModelNode.create(ResourceLocation.tryParse("gtceu:sieve"), "Mechanical Sieve", 20, 30, CoreModelTypes.Voltage.EV);
        sieve.outputs.add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 3.2));
        sieve.setMachineCount(10.0); // Initial arbitrary count
        graph.addNode(sieve);

        // Diamond junction
        CoreModelNode junction = CoreModelNode.createJunction(0.0, 0.0);
        junction.bindJunctionIngredient(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.0));
        graph.addNode(junction);

        // Lapidary Stage 1 (Anchor): Diamond @ 1.875/s -> Steam1 @ 562.5/s
        CoreModelNode lap1 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_1"), "Lapidary Fuel 1", 20, 30, CoreModelTypes.Voltage.EV);
        lap1.anchoring = Anchoring.ANCHOR;
        lap1.setMachineCount(1.0);
        lap1.inputs.add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap1.outputs.add(CoreModelRecipe.Stack.fluid(steam1Id, "Steam 1", 562.5));
        graph.addNode(lap1);

        // Lapidary Stage 2: Diamond @ 3.75/s, Steam1 @ 140.625/s -> Steam2 @ 562.5/s
        CoreModelNode lap2 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_2"), "Lapidary Fuel 2", 20, 30, CoreModelTypes.Voltage.EV);
        lap2.setMachineCount(1.0);
        lap2.inputs.add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 3.75));
        lap2.inputs.add(CoreModelRecipe.Stack.fluid(steam1Id, "Steam 1", 140.625));
        lap2.outputs.add(CoreModelRecipe.Stack.fluid(steam2Id, "Steam 2", 562.5));
        graph.addNode(lap2);

        // Lapidary Stage 3: Diamond @ 1.875/s, Steam2 @ 70.3125/s -> Steam3 @ 576.0/s
        CoreModelNode lap3 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_3"), "Lapidary Fuel 3", 20, 30, CoreModelTypes.Voltage.EV);
        lap3.setMachineCount(1.0);
        lap3.inputs.add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap3.inputs.add(CoreModelRecipe.Stack.fluid(steam2Id, "Steam 2", 70.3125));
        lap3.outputs.add(CoreModelRecipe.Stack.fluid(steam3Id, "Steam 3", 576.0));
        graph.addNode(lap3);

        // Lapidary Stage 4: Diamond @ 1.875/s, Steam3 @ 70.3125/s -> Steam4 @ 576.0/s
        CoreModelNode lap4 = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lapidary_4"), "Lapidary Fuel 4", 20, 30, CoreModelTypes.Voltage.EV);
        lap4.setMachineCount(1.0);
        lap4.inputs.add(CoreModelRecipe.Stack.item(diamondId, "Diamond", 1.875));
        lap4.inputs.add(CoreModelRecipe.Stack.fluid(steam3Id, "Steam 3", 70.3125));
        lap4.outputs.add(CoreModelRecipe.Stack.fluid(steam4Id, "Superhot Steam", 576.0));
        graph.addNode(lap4);

        // Steam Turbine: Steam4 @ 95.2126/s
        CoreModelNode turbine = CoreModelNode.create(ResourceLocation.tryParse("gtceu:turbine"), "Steam Turbine", 20, 30, CoreModelTypes.Voltage.EV);
        turbine.setMachineCount(1.0);
        turbine.inputs.add(CoreModelRecipe.Stack.fluid(steam4Id, "Superhot Steam", 95.2126));
        graph.addNode(turbine);

        // Connections
        graph.addConnection(sieve.id, 0, junction.id, 0);
        graph.addConnection(junction.id, 0, lap1.id, 0);
        graph.addConnection(junction.id, 0, lap2.id, 0);
        graph.addConnection(junction.id, 0, lap3.id, 0);
        graph.addConnection(junction.id, 0, lap4.id, 0);

        graph.addConnection(lap1.id, 0, lap2.id, 1);
        graph.addConnection(lap2.id, 0, lap3.id, 1);
        graph.addConnection(lap3.id, 0, lap4.id, 1);
        graph.addConnection(lap4.id, 0, turbine.id, 0);

        // Run Balance from Stage 1 (Anchor Count = 1.0)
        CoreSolverBalance.balanceFromAnchor(graph, lap1, Counts.WHOLE);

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
        Map<String, Double> eff = graph.computeNodeEfficiencies();
        Assertions.assertEquals(1.0, eff.getOrDefault(sieve.id, 0.0), 1e-3);
        Assertions.assertEquals(1.0, eff.getOrDefault(lap1.id, 0.0), 1e-3);
        Assertions.assertEquals(1.0, eff.getOrDefault(lap2.id, 0.0), 1e-3);
        Assertions.assertEquals(1.0, eff.getOrDefault(lap3.id, 0.0), 1e-3);
        Assertions.assertEquals(262.144 / 263.0, eff.getOrDefault(lap4.id, 0.0), 1e-3);
        Assertions.assertEquals(1585.872 / turbine.getMachineCount(), eff.getOrDefault(turbine.id, 0.0), 1e-3);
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
        pyro.outputs.add(CoreModelRecipe.Stack.fluid(fluidWoodTar, "Wood Tar", 1.0));
        graph.addNode(pyro);

        CoreModelNode dtHeavy = CoreModelNode.create(idDtHeavy, "DT Heavy", 20, 30, CoreModelTypes.Voltage.EV);
        dtHeavy.inputs.add(CoreModelRecipe.Stack.fluid(fluidWoodTar, "Wood Tar", 1.0));
        dtHeavy.outputs.add(CoreModelRecipe.Stack.fluid(fluidSulfLight, "Sulf Light", 0.24));
        dtHeavy.outputs.add(CoreModelRecipe.Stack.fluid(fluidSulfHeavy, "Sulf Heavy", 0.25));
        dtHeavy.outputs.add(CoreModelRecipe.Stack.fluid(fluidSulfNaphtha, "Sulf Naphtha", 0.50));
        dtHeavy.outputs.add(CoreModelRecipe.Stack.fluid(fluidSulfGas, "Sulf Gas", 0.06));
        graph.addNode(dtHeavy);

        CoreModelNode lcr1 = CoreModelNode.create(idLcr, "LCR Light", 20, 30, CoreModelTypes.Voltage.HV);
        lcr1.inputs.add(CoreModelRecipe.Stack.fluid(fluidSulfLight, "Sulf Light", 0.24));
        lcr1.inputs.add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.1));
        lcr1.outputs.add(CoreModelRecipe.Stack.fluid(fluidLight, "Light Fuel", 0.24));
        lcr1.outputs.add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.1));
        graph.addNode(lcr1);

        CoreModelNode lcr2 = CoreModelNode.create(idLcr, "LCR Heavy", 20, 30, CoreModelTypes.Voltage.HV);
        lcr2.inputs.add(CoreModelRecipe.Stack.fluid(fluidSulfHeavy, "Sulf Heavy", 0.25));
        lcr2.inputs.add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.1));
        lcr2.outputs.add(CoreModelRecipe.Stack.fluid(fluidHeavy, "Heavy Fuel", 0.25));
        lcr2.outputs.add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.1));
        graph.addNode(lcr2);

        CoreModelNode lcr3 = CoreModelNode.create(idLcr, "LCR Naphtha", 20, 30, CoreModelTypes.Voltage.HV);
        lcr3.inputs.add(CoreModelRecipe.Stack.fluid(fluidSulfNaphtha, "Sulf Naphtha", 0.50));
        lcr3.inputs.add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.1));
        lcr3.outputs.add(CoreModelRecipe.Stack.fluid(fluidNaphtha, "Naphtha", 0.50));
        lcr3.outputs.add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.1));
        graph.addNode(lcr3);

        CoreModelNode lcr4 = CoreModelNode.create(idLcr, "LCR Gas", 20, 30, CoreModelTypes.Voltage.HV);
        lcr4.inputs.add(CoreModelRecipe.Stack.fluid(fluidSulfGas, "Sulf Gas", 0.06));
        lcr4.inputs.add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.1));
        lcr4.outputs.add(CoreModelRecipe.Stack.fluid(fluidGas, "Gas", 0.06));
        lcr4.outputs.add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.1));
        graph.addNode(lcr4);

        CoreModelNode elec = CoreModelNode.create(idElec, "Electrolyzer", 20, 30, CoreModelTypes.Voltage.MV);
        elec.inputs.add(CoreModelRecipe.Stack.fluid(fluidH2s, "H2S", 0.4));
        elec.outputs.add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.4));
        graph.addNode(elec);

        CoreModelNode cracker1 = CoreModelNode.create(idCracker, "Cracker Heavy", 20, 30, CoreModelTypes.Voltage.HV);
        cracker1.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        cracker1.inputs.add(CoreModelRecipe.Stack.fluid(fluidHeavy, "Heavy Fuel", 0.25));
        cracker1.inputs.add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.05));
        cracker1.outputs.add(CoreModelRecipe.Stack.fluid(fluidCrackedHeavy, "Cracked Heavy", 0.25));
        graph.addNode(cracker1);

        CoreModelNode cracker2 = CoreModelNode.create(idCracker, "Cracker Light", 20, 30, CoreModelTypes.Voltage.HV);
        cracker2.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        cracker2.inputs.add(CoreModelRecipe.Stack.fluid(fluidLight, "Light Fuel", 0.24));
        cracker2.inputs.add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.05));
        cracker2.outputs.add(CoreModelRecipe.Stack.fluid(fluidCrackedLight, "Cracked Light", 0.24));
        graph.addNode(cracker2);

        CoreModelNode cracker3 = CoreModelNode.create(idCracker, "Cracker Naphtha", 20, 30, CoreModelTypes.Voltage.HV);
        cracker3.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:hv_energy_hatch", "HV Energy Hatch", "", null, CoreModelTypes.Voltage.HV, 1, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        cracker3.inputs.add(CoreModelRecipe.Stack.fluid(fluidNaphtha, "Naphtha", 0.50));
        cracker3.inputs.add(CoreModelRecipe.Stack.fluid(fluidH2, "H2", 0.05));
        cracker3.outputs.add(CoreModelRecipe.Stack.fluid(fluidCrackedNaphtha, "Cracked Naphtha", 0.50));
        graph.addNode(cracker3);

        CoreModelNode end1 = CoreModelNode.create(idDtEnd, "DT End Heavy", 20, 30, CoreModelTypes.Voltage.EV);
        end1.setMachineCount(0.3);
        end1.anchoring = Anchoring.ANCHOR;
        end1.inputs.add(CoreModelRecipe.Stack.fluid(fluidCrackedHeavy, "Cracked Heavy", 0.25));
        graph.addNode(end1);

        CoreModelNode end2 = CoreModelNode.create(idDtEnd, "DT End Light", 20, 30, CoreModelTypes.Voltage.EV);
        end2.setMachineCount(0.3);
        end2.inputs.add(CoreModelRecipe.Stack.fluid(fluidCrackedLight, "Cracked Light", 0.24));
        graph.addNode(end2);

        CoreModelNode end3 = CoreModelNode.create(idDtEnd, "DT End Naphtha", 20, 30, CoreModelTypes.Voltage.EV);
        end3.setMachineCount(0.3);
        end3.inputs.add(CoreModelRecipe.Stack.fluid(fluidCrackedNaphtha, "Cracked Naphtha", 0.50));
        graph.addNode(end3);

        graph.addConnection(pyro.id, 0, dtHeavy.id, 0);
        graph.addConnection(dtHeavy.id, 0, lcr1.id, 0);
        graph.addConnection(dtHeavy.id, 1, lcr2.id, 0);
        graph.addConnection(dtHeavy.id, 2, lcr3.id, 0);
        graph.addConnection(dtHeavy.id, 3, lcr4.id, 0);

        graph.addConnection(lcr1.id, 1, elec.id, 0);
        graph.addConnection(lcr2.id, 1, elec.id, 0);
        graph.addConnection(lcr3.id, 1, elec.id, 0);
        graph.addConnection(lcr4.id, 1, elec.id, 0);

        graph.addConnection(elec.id, 0, lcr1.id, 1);
        graph.addConnection(elec.id, 0, lcr2.id, 1);
        graph.addConnection(elec.id, 0, lcr3.id, 1);
        graph.addConnection(elec.id, 0, lcr4.id, 1);

        graph.addConnection(elec.id, 0, cracker1.id, 1);
        graph.addConnection(elec.id, 0, cracker2.id, 1);
        graph.addConnection(elec.id, 0, cracker3.id, 1);

        graph.addConnection(lcr1.id, 0, cracker2.id, 0);
        graph.addConnection(lcr2.id, 0, cracker1.id, 0);
        graph.addConnection(lcr3.id, 0, cracker3.id, 0);

        graph.addConnection(cracker1.id, 0, end1.id, 0);
        graph.addConnection(cracker2.id, 0, end2.id, 0);
        graph.addConnection(cracker3.id, 0, end3.id, 0);

        CoreSolverBalance.balanceFromAnchor(graph, end1, Counts.WHOLE);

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
}

