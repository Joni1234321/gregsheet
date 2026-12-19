package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * Unit tests verifying RFC-005: Target Batch Production Duration (ETA) Engine,
 * formatting, total energy & raw material accumulation, and NBT serialization.
 */
public class ETACalculationTest {

    @Test
    public void testETAWithSingleProducerAndReroute() {
        ApiModelGraph graph = new ApiModelGraph();

        // Chemical Reactor: 15.00s per cycle (300 ticks), 1 output per cycle -> 1/15 = 0.066666... /s
        ApiModelNode reactor = ApiModelNode.create("Chemical Reactor", 300.0, 30.0, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack woodPlate = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:wood_plate"), "Wood Plate", 1.0);
        ApiModelRecipe.Stack sulfuricAcid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 100.0);
        reactor.getInputs().add(sulfuricAcid);
        reactor.getOutputs().add(woodPlate);
        reactor.setMachineCount(1.0);
        graph.addNode(reactor);

        // Target Reroute Node with 100x goal
        ApiModelNode targetReroute = ApiModelNode.createReroute(200.0, 100.0);
        targetReroute.bindRerouteIngredient(woodPlate);
        targetReroute.setTargetBatchAmount(100.0);
        graph.addNode(targetReroute);

        // Connect reactor output -> targetReroute input
        graph.addConnection(reactor.getId(), 0, targetReroute.getId(), 0);

        double netRate = ApiSolverEta.calculateNetInflowRate(graph, targetReroute, 0);
        Assertions.assertEquals(1.0 / 15.0, netRate, 0.0001);

        double etaSeconds = ApiSolverEta.calculateETA(targetReroute.getTargetBatchAmount(), netRate);
        Assertions.assertEquals(1500.0, etaSeconds, 0.01); // 100 / (1/15) = 1500s = 25m

        String formatted = ClientGuiFormat.formatETA(etaSeconds);
        Assertions.assertEquals("25m", formatted);

        // If rate is ~0.067/s -> 100 / 0.067 = 1492.537s -> "24m 53s"
        double customEta = ApiSolverEta.calculateETA(100.0, 0.067);
        Assertions.assertEquals("24m 53s", ClientGuiFormat.formatETA(customEta));
    }

    @Test
    public void testETAFormatting() {
        Assertions.assertEquals("∞", ClientGuiFormat.formatETA(0.0));
        Assertions.assertEquals("∞", ClientGuiFormat.formatETA(-10.0));
        Assertions.assertEquals("∞", ClientGuiFormat.formatETA(Double.POSITIVE_INFINITY));
        Assertions.assertEquals("∞", ClientGuiFormat.formatETA(Double.NaN));

        Assertions.assertEquals("< 1s", ClientGuiFormat.formatETA(0.4));
        Assertions.assertEquals("< 1s", ClientGuiFormat.formatETA(0.99));

        Assertions.assertEquals("1.5s", ClientGuiFormat.formatETA(1.5));
        Assertions.assertEquals("24.5s", ClientGuiFormat.formatETA(24.5));
        Assertions.assertEquals("52s", ClientGuiFormat.formatETA(52.0));

        Assertions.assertEquals("1m 30s", ClientGuiFormat.formatETA(90.0));
        Assertions.assertEquals("24m 52s", ClientGuiFormat.formatETA(1492.0));
        Assertions.assertEquals("45m", ClientGuiFormat.formatETA(2700.0));

        Assertions.assertEquals("1h 30m", ClientGuiFormat.formatETA(5400.0));
        Assertions.assertEquals("8h 15m", ClientGuiFormat.formatETA(29700.0));

        Assertions.assertEquals("1d 1h", ClientGuiFormat.formatETA(90000.0));
        Assertions.assertEquals("3d 12h", ClientGuiFormat.formatETA(302400.0));
    }

    @Test
    public void testBatchAmountFormatting() {
        Assertions.assertEquals("0", ClientGuiFormat.formatBatchAmount(0.0, false));
        Assertions.assertEquals("100x", ClientGuiFormat.formatBatchAmount(100.0, false));
        Assertions.assertEquals("1,000x", ClientGuiFormat.formatBatchAmount(1000.0, false));
        Assertions.assertEquals("64,000x", ClientGuiFormat.formatBatchAmount(64000.0, false));
        Assertions.assertEquals("1Mx", ClientGuiFormat.formatBatchAmount(1000000.0, false));

        Assertions.assertEquals("500 mB", ClientGuiFormat.formatBatchAmount(500.0, true));
        Assertions.assertEquals("10 B", ClientGuiFormat.formatBatchAmount(10000.0, true));
        Assertions.assertEquals("1M B", ClientGuiFormat.formatBatchAmount(1000000000.0, true));
    }

    @Test
    public void testBatchAmountParsing() {
        // Fluid parsing with B and mB
        Assertions.assertEquals(100100.0, ClientGuiFormat.parseBatchAmount("100.1B", true), 0.001);
        Assertions.assertEquals(100000.0, ClientGuiFormat.parseBatchAmount("100B", true), 0.001);
        Assertions.assertEquals(100000.0, ClientGuiFormat.parseBatchAmount("100 b", true), 0.001);
        Assertions.assertEquals(500.0, ClientGuiFormat.parseBatchAmount("500mB", true), 0.001);
        Assertions.assertEquals(50.0, ClientGuiFormat.parseBatchAmount("50mb", true), 0.001);
        Assertions.assertEquals(1000.0, ClientGuiFormat.parseBatchAmount("1000mb", true), 0.001);
        Assertions.assertEquals(100113.0, ClientGuiFormat.parseBatchAmount("100113", true), 0.001);
        Assertions.assertEquals(2500.0, ClientGuiFormat.parseBatchAmount("2.5 B", true), 0.001);
        Assertions.assertEquals(500.0, ClientGuiFormat.parseBatchAmount(".5B", true), 0.001);
        Assertions.assertEquals(1_000_000.0, ClientGuiFormat.parseBatchAmount("1kB", true), 0.001);
        Assertions.assertEquals(1_000_000_000.0, ClientGuiFormat.parseBatchAmount("1MB", true), 0.001);

        // Item parsing with stacks, x, and numbers
        Assertions.assertEquals(64.0, ClientGuiFormat.parseBatchAmount("1st", false), 0.001);
        Assertions.assertEquals(128.0, ClientGuiFormat.parseBatchAmount("2st", false), 0.001);
        Assertions.assertEquals(640.0, ClientGuiFormat.parseBatchAmount("10stack", false), 0.001);
        Assertions.assertEquals(32.0, ClientGuiFormat.parseBatchAmount("0.5stacks", false), 0.001);
        Assertions.assertEquals(100.0, ClientGuiFormat.parseBatchAmount("100x", false), 0.001);
        Assertions.assertEquals(1000.0, ClientGuiFormat.parseBatchAmount("1k", false), 0.001);
        Assertions.assertEquals(1500000.0, ClientGuiFormat.parseBatchAmount("1.5M", false), 0.001);
        Assertions.assertEquals(100.0, ClientGuiFormat.parseBatchAmount("100", false), 0.001);

        // Invalid or empty inputs
        Assertions.assertEquals(0.0, ClientGuiFormat.parseBatchAmount("", false), 0.001);
        Assertions.assertEquals(0.0, ClientGuiFormat.parseBatchAmount("abc", false), 0.001);
        Assertions.assertEquals(0.0, ClientGuiFormat.parseBatchAmount(null, true), 0.001);
    }

    @Test
    public void testEditAmountFormatting() {
        Assertions.assertEquals("10B", ClientGuiFormat.formatEditAmount(0.0, true));
        Assertions.assertEquals("100", ClientGuiFormat.formatEditAmount(0.0, false));
        Assertions.assertEquals("100B", ClientGuiFormat.formatEditAmount(100000.0, true));
        Assertions.assertEquals("100.1B", ClientGuiFormat.formatEditAmount(100100.0, true));
        Assertions.assertEquals("100.113B", ClientGuiFormat.formatEditAmount(100113.0, true));
        Assertions.assertEquals("500mB", ClientGuiFormat.formatEditAmount(500.0, true));
        Assertions.assertEquals("64", ClientGuiFormat.formatEditAmount(64.0, false));
        Assertions.assertEquals("100", ClientGuiFormat.formatEditAmount(100.0, false));
    }

    @Test
    public void testBatchTotalEnergyAndRawMaterials() {
        ApiModelGraph graph = new ApiModelGraph();

        // 30 EU/t machine, 20 ticks (1s) cycle, produces 1 item/s, consumes 100 mB water/s
        ApiModelNode machine = ApiModelNode.create("Extractor", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack water = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0);
        ApiModelRecipe.Stack rubber = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:rubber_bar"), "Rubber", 1.0);
        machine.getInputs().add(water);
        machine.getOutputs().add(rubber);
        machine.setMachineCount(1.0);
        graph.addNode(machine);

        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 50.0);
        reroute.bindRerouteIngredient(rubber);
        reroute.setTargetBatchAmount(60.0); // 60 items target
        graph.addNode(reroute);

        graph.addConnection(machine.getId(), 0, reroute.getId(), 0);

        // Net rate = 1.0 item/s -> ETA = 60s
        double etaSec = ApiSolverEta.calculateETA(60.0, ApiSolverEta.calculateNetInflowRate(graph, reroute, 0));
        Assertions.assertEquals(60.0, etaSec, 0.001);

        // Total EU = 30 EU/t * 20 t/s * 60s = 36,000 EU
        double totalEU = ApiSolverEta.calculateTotalEnergyForBatch(graph, reroute, 60.0);
        Assertions.assertEquals(36000.0, totalEU, 0.001);

        // Total Raw Materials: 100 mB/s * 60s = 6,000 mB Water
        Map<ApiModelRecipe.Stack, Double> rawMaterials = ApiSolverEta.calculateTotalRawMaterialsForBatch(graph, reroute, 60.0);
        Assertions.assertEquals(1, rawMaterials.size());
        Map.Entry<ApiModelRecipe.Stack, Double> entry = rawMaterials.entrySet().iterator().next();
        Assertions.assertEquals("Water", entry.getKey().getDisplayName());
        Assertions.assertEquals(6000.0, entry.getValue(), 0.001);
    }

    @Test
    public void testTargetBatchNbtSerialization() {
        ApiModelNode node = ApiModelNode.createReroute(150.0, 250.0);
        node.setTargetBatchAmount(500.0);
        node.setTargetBatchTimeSec(120.0);

        CompoundTag tag = ApiStorageNodes.serialize(node);
        ApiModelNode deserialized = ApiStorageNodes.deserialize(tag);

        Assertions.assertNotNull(deserialized);
        Assertions.assertTrue(deserialized.isReroute());
        Assertions.assertEquals(500.0, deserialized.getTargetBatchAmount(), 0.001);
        Assertions.assertEquals(120.0, deserialized.getTargetBatchTimeSec(), 0.001);
        Assertions.assertTrue(deserialized.hasTargetBatch());
    }

    @Test
    public void testInputSourceJunctionDepletionTimeCalculation() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode freezer = ApiModelNode.create("Vacuum Freezer", 375.0, 491520.0, ApiModelTypes.Voltage.UV);
        ApiModelRecipe.Stack hotIngot = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hot_ingot"), "Hot Ingot", 1.0);
        ApiModelRecipe.Stack liquidHelium = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:liquid_helium"), "Liquid Helium", 500.0);
        freezer.getInputs().add(hotIngot);
        freezer.getInputs().add(liquidHelium);
        freezer.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:ingot"), "Ingot", 1.0));
        freezer.setMachineCount(1.0);
        graph.addNode(freezer);

        ApiModelNode inputJunctionIngot = ApiModelNode.createReroute(100.0, 50.0);
        inputJunctionIngot.bindRerouteIngredient(hotIngot);
        inputJunctionIngot.setTargetBatchAmount(10.0);
        graph.addNode(inputJunctionIngot);

        ApiModelNode inputJunctionHelium = ApiModelNode.createReroute(100.0, 100.0);
        inputJunctionHelium.bindRerouteIngredient(liquidHelium);
        inputJunctionHelium.setTargetBatchAmount(5000.0);
        graph.addNode(inputJunctionHelium);

        graph.addConnection(inputJunctionIngot.getId(), 0, freezer.getId(), 0);
        graph.addConnection(inputJunctionHelium.getId(), 0, freezer.getId(), 1);

        double drainRateIngot = ApiSolverEta.calculateNetOutflowRate(graph, inputJunctionIngot);
        Assertions.assertEquals(1.0 / 18.75, drainRateIngot, 0.0001);

        double dtIngot = ApiSolverEta.calculateDepletionTime(inputJunctionIngot.getTargetBatchAmount(), drainRateIngot);
        Assertions.assertEquals(187.5, dtIngot, 0.01);
        Assertions.assertEquals("3m 8s", ClientGuiFormat.formatETA(dtIngot));

        double drainRateHelium = ApiSolverEta.calculateNetOutflowRate(graph, inputJunctionHelium);
        Assertions.assertEquals(500.0 / 18.75, drainRateHelium, 0.0001);

        double dtHelium = ApiSolverEta.calculateDepletionTime(inputJunctionHelium.getTargetBatchAmount(), drainRateHelium);
        Assertions.assertEquals(187.5, dtHelium, 0.01);
        Assertions.assertEquals("3m 8s", ClientGuiFormat.formatETA(dtHelium));
    }

    @Test
    public void testDiscreteMachineCycleMismatchETAndDT() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 600.0, 120.0, ApiModelTypes.Voltage.UXV);
        ebf.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:uxv_energy_hatch", "UXV Energy Hatch", "", ResourceLocation.tryParse("gtceu:uxv_energy_hatch"), ApiModelTypes.Voltage.UXV, 1, false, false, false));
        ApiModelRecipe.Stack inPowder = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:purple_powder"), "Purple Powder", 1.0);
        ApiModelRecipe.Stack outIngot = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hot_ingot"), "Hot Ingot", 1.0);
        ebf.getInputs().add(inPowder);
        ebf.getOutputs().add(outIngot);
        ebf.setMachineCount(2.0);
        graph.addNode(ebf);

        ApiModelNode inJunc = ApiModelNode.createReroute(60, 60);
        inJunc.bindRerouteIngredient(inPowder);
        inJunc.setTargetBatchAmount(1.0);
        graph.addNode(inJunc);
        graph.addConnection(inJunc.getId(), 0, ebf.getId(), 0);

        ApiModelNode outJunc = ApiModelNode.createReroute(560, 60);
        outJunc.bindRerouteIngredient(outIngot);
        outJunc.setTargetBatchAmount(1.0);
        graph.addNode(outJunc);
        graph.addConnection(ebf.getId(), 0, outJunc.getId(), 0);

        double drainRate = ApiSolverEta.calculateNetOutflowRate(graph, inJunc);
        double dt1 = ApiSolverEta.calculateDepletionTime(graph, inJunc, 1.0, drainRate);
        Assertions.assertEquals(30.0, dt1, 0.01);

        double netRate = ApiSolverEta.calculateNetInflowRate(graph, outJunc, 0);
        double et1 = ApiSolverEta.calculateETA(graph, outJunc, 1.0, netRate);
        Assertions.assertEquals(30.0, et1, 0.01);

        double et2 = ApiSolverEta.calculateETA(graph, outJunc, 2.0, netRate);
        Assertions.assertEquals(30.0, et2, 0.01);

        double et3 = ApiSolverEta.calculateETA(graph, outJunc, 3.0, netRate);
        Assertions.assertEquals(60.0, et3, 0.01);
    }

    @Test
    public void testDiscreteMachineCycleMatchETAndDT() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 600.0, 120.0, ApiModelTypes.Voltage.UXV);
        ebf.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:uxv_energy_hatch", "UXV Energy Hatch", "", ResourceLocation.tryParse("gtceu:uxv_energy_hatch"), ApiModelTypes.Voltage.UXV, 1, false, false, false));
        ApiModelRecipe.Stack inPowder = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:purple_powder"), "Purple Powder", 1.0);
        ApiModelRecipe.Stack outIngot = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hot_ingot"), "Hot Ingot", 1.0);
        ebf.getInputs().add(inPowder);
        ebf.getOutputs().add(outIngot);
        ebf.setMachineCount(8.0);
        graph.addNode(ebf);

        ApiModelNode inJunc = ApiModelNode.createReroute(60, 60);
        inJunc.bindRerouteIngredient(inPowder);
        inJunc.setTargetBatchAmount(8.0);
        graph.addNode(inJunc);
        graph.addConnection(inJunc.getId(), 0, ebf.getId(), 0);

        ApiModelNode outJunc = ApiModelNode.createReroute(560, 60);
        outJunc.bindRerouteIngredient(outIngot);
        outJunc.setTargetBatchAmount(8.0);
        graph.addNode(outJunc);
        graph.addConnection(ebf.getId(), 0, outJunc.getId(), 0);

        double drainRate = ApiSolverEta.calculateNetOutflowRate(graph, inJunc);
        double dt8 = ApiSolverEta.calculateDepletionTime(graph, inJunc, 8.0, drainRate);
        Assertions.assertEquals(30.0, dt8, 0.01);

        double netRate = ApiSolverEta.calculateNetInflowRate(graph, outJunc, 0);
        double et8 = ApiSolverEta.calculateETA(graph, outJunc, 8.0, netRate);
        Assertions.assertEquals(30.0, et8, 0.01);
    }

    @Test
    public void testETAWithUpstreamSupplyBottleneck() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode upstreamSupplier = ApiModelNode.create("Liquid Supplier", 100.0, 30.0, ApiModelTypes.Voltage.IV);
        ApiModelRecipe.Stack moltenFluid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:molten_alloy"), "Molten Alloy", 100.0);
        upstreamSupplier.getOutputs().add(moltenFluid);
        upstreamSupplier.setMachineCount(1.0);
        graph.addNode(upstreamSupplier);

        ApiModelNode freezer = ApiModelNode.create("Vacuum Freezer", 100.0, 1000.0, ApiModelTypes.Voltage.IV);
        ApiModelRecipe.Stack finishedIngot = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:finished_ingot"), "Finished Ingot", 1.0);
        freezer.getInputs().add(moltenFluid);
        freezer.getOutputs().add(finishedIngot);
        freezer.setMachineCount(2.0);
        graph.addNode(freezer);

        ApiModelNode outJunction = ApiModelNode.createReroute(300.0, 100.0);
        outJunction.bindRerouteIngredient(finishedIngot);
        outJunction.setTargetBatchAmount(20.0);
        graph.addNode(outJunction);

        graph.addConnection(upstreamSupplier.getId(), 0, freezer.getId(), 0);
        graph.addConnection(freezer.getId(), 0, outJunction.getId(), 0);

        graph.computeSummary();

        Assertions.assertEquals(0.5, freezer.getEfficiency(), 0.001);

        double netInflow = ApiSolverEta.calculateNetInflowRate(graph, outJunction, 0);
        Assertions.assertEquals(0.2, netInflow, 0.0001);

        double etaSeconds = ApiSolverEta.calculateETA(graph, outJunction, 20.0, netInflow);
        Assertions.assertEquals(100.0, etaSeconds, 0.01);
        Assertions.assertEquals("1m 40s", ClientGuiFormat.formatETA(etaSeconds));

        double totalBatchEnergy = ApiSolverEta.calculateTotalEnergyForBatch(graph, outJunction, 20.0);
        Assertions.assertTrue(totalBatchEnergy > 0.0);
    }

    @Test
    public void testExternalSupplyJunctionInflowAndETA() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.Stack ethylene = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:ethylene"), "Ethylene", 1000.0);
        ApiModelNode supplyJunction = ApiModelNode.createReroute(100.0, 100.0);
        supplyJunction.bindRerouteIngredient(ethylene);
        supplyJunction.setSupplyMode(com.gtceu.calcboard.ApiModelTypes.Supply.FIXED_RATE);
        supplyJunction.setExternalSupplyRate(31.25);
        supplyJunction.setTargetBatchAmount(1000.0);
        graph.addNode(supplyJunction);

        Assertions.assertFalse(com.gtceu.calcboard.ClientRenderCard.isInputSourceJunction(graph, supplyJunction),
                "External supply junction must NOT be classified as input source (raw stock buffer)!");

        double inflow = ApiSolverEta.calculateNetInflowRate(graph, supplyJunction, 0);
        Assertions.assertEquals(31.25, inflow, 0.001);

        double etaSeconds = ApiSolverEta.calculateETA(graph, supplyJunction, 1000.0, inflow);
        Assertions.assertEquals(32.0, etaSeconds, 0.01);
        Assertions.assertEquals("32s", ClientGuiFormat.formatETA(etaSeconds));

        // Connect to consumer
        ApiModelNode consumer = ApiModelNode.create("Polymerization", 20.0, 120.0, ApiModelTypes.Voltage.EV);
        consumer.getInputs().add(ethylene);
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);
        graph.addConnection(supplyJunction.getId(), 0, consumer.getId(), 0);

        double consumerInflow = ApiSolverEta.calculateNetInflowRate(graph, consumer, 0);
        Assertions.assertEquals(31.25, consumerInflow, 0.001);

        // Infinite supply
        supplyJunction.setSupplyMode(com.gtceu.calcboard.ApiModelTypes.Supply.INFINITE);
        Assertions.assertTrue(Double.isInfinite(ApiSolverEta.calculateNetInflowRate(graph, supplyJunction, 0)));
        Assertions.assertTrue(Double.isInfinite(ApiSolverEta.calculateNetInflowRate(graph, consumer, 0)));
    }

    @Test
    public void testDiscreteCycleFloatingPointEpsilonPrecision() {
        ApiModelGraph graph = new ApiModelGraph();

        // 16.20s duration (324 ticks), 960 EU/t, producing 1000 mB
        ApiModelNode lcr = ApiModelNode.create("Large Chemical Reactor", 324.0, 960.0, ApiModelTypes.Voltage.EV);
        lcr.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:ev_energy_hatch", "EV Energy Hatch", "", ResourceLocation.tryParse("gtceu:ev_energy_hatch"), ApiModelTypes.Voltage.EV, 1, false, false, false));
        ApiModelRecipe.Stack dibromoethane = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:dibromoethane"), "1,2-Dibromoethane", 1000.0);
        lcr.getOutputs().add(dibromoethane);
        lcr.setMachineCount(1.0);
        graph.addNode(lcr);

        ApiModelNode outJunction = ApiModelNode.createReroute(200.0, 100.0);
        outJunction.bindRerouteIngredient(dibromoethane);
        outJunction.setTargetBatchAmount(1000.0);
        graph.addNode(outJunction);
        graph.addConnection(lcr.getId(), 0, outJunction.getId(), 0);

        double netInflow = ApiSolverEta.calculateNetInflowRate(graph, outJunction, 0);
        Assertions.assertEquals(1000.0 / 16.20, netInflow, 1e-6);

        // Without EPSILON, 1000.0 / ( (1000.0/16.2) * 16.2 ) = 1.0000000000000002 -> Math.ceil = 2 cycles (32.4s)
        // With EPSILON, it must resolve to exactly 1 cycle (16.2s)
        double etaSeconds = ApiSolverEta.calculateETA(graph, outJunction, 1000.0, netInflow);
        Assertions.assertEquals(16.20, etaSeconds, 1e-4);
        Assertions.assertEquals("16.2s", ClientGuiFormat.formatETA(etaSeconds));

        double totalEnergy = ApiSolverEta.calculateTotalEnergyForBatch(graph, outJunction, 1000.0);
        Assertions.assertEquals(960.0 * 20.0 * 16.20, totalEnergy, 1.0);
    }
}



