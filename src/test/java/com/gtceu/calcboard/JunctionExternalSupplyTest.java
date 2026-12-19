package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class JunctionExternalSupplyTest {

    @Test
    public void testSupplyModeAndCustomParallelSerialization() {
        ApiModelNode junction = ApiModelNode.createReroute(100.0, 150.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_RATE);
        junction.setExternalSupplyRate(250.5);

        ApiModelNode machine = ApiModelNode.create("Assembler", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        machine.setCustomParallel(7);

        CompoundTag jTag = junction.serializeNBT();
        CompoundTag mTag = machine.serializeNBT();

        ApiModelNode deserializedJunction = ApiModelNode.deserializeNBT(jTag);
        ApiModelNode deserializedMachine = ApiModelNode.deserializeNBT(mTag);

        Assertions.assertTrue(deserializedJunction.isReroute());
        Assertions.assertEquals(ApiModelTypes.Supply.FIXED_RATE, deserializedJunction.getSupplyMode());
        Assertions.assertEquals(250.5, deserializedJunction.getExternalSupplyRate(), 0.001);
        Assertions.assertTrue(deserializedJunction.isExternalSupply());
        Assertions.assertFalse(deserializedJunction.isInfiniteSupply());

        Assertions.assertEquals(7, deserializedMachine.getCustomParallel());
        Assertions.assertEquals(7, deserializedMachine.getTotalParallel());
    }

    @Test
    public void testInfiniteSupplyBlocksUpstreamDemandAndEliminatesDeficit() {
        ApiModelGraph graph = new ApiModelGraph();

        // 1. Upstream Pump (Produces 100 Water/s at count = 1.0)
        ApiModelNode pump = ApiModelNode.create("Pump", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        pump.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        pump.setMachineCount(1.0);
        graph.addNode(pump);

        // 2. Infinite Junction (e.g. Infinite Water Hatch / Creative Source)
        ApiModelNode junction = ApiModelNode.createReroute(100.0, 100.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        junction.setSupplyMode(ApiModelTypes.Supply.INFINITE);
        graph.addNode(junction);

        // 3. Consumer Machine (Demands 500 Water/s at count = 1.0)
        ApiModelNode chemicalReactor = ApiModelNode.create("Chemical Reactor", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        chemicalReactor.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 500.0));
        chemicalReactor.setMachineCount(1.0);
        graph.addNode(chemicalReactor);

        // Wire: Pump -> Junction -> Reactor
        graph.addConnection(pump.getId(), 0, junction.getId(), 0);
        graph.addConnection(junction.getId(), 0, chemicalReactor.getId(), 0);

        // 1) Upstream Demand Check: Junction is INFINITE -> Upstream demanded from Pump should be 0.0
        double upstreamDemand = ApiSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, pump, 0);
        Assertions.assertEquals(0.0, upstreamDemand, 0.001);

        // 2) Consumer Effective Inflow: Junction provides full 500.0 Water/s to Reactor
        double effectiveInflow = ApiSolverLinear.Matrix.getEffectiveProducerOutputRate(graph, junction, 0);
        Assertions.assertEquals(500.0, effectiveInflow, 0.001);

        // 3) Balance Summary: Net raw input deficit for water should be 0.0
        ApiSolverSummary.Balance summary = ApiSolverSummary.computeSummary(graph);
        ResourceLocation waterId = ResourceLocation.tryParse("minecraft:water");
        Double rawWaterDeficit = summary.rawInputs().get(waterId);
        Assertions.assertTrue(rawWaterDeficit == null || rawWaterDeficit <= 0.001, "Infinite supply must offset raw water deficit completely!");
    }

    @Test
    public void testFixedRateSupplySubtractedFromUpstreamDemand() {
        ApiModelGraph graph = new ApiModelGraph();

        // 1. Upstream Pump
        ApiModelNode pump = ApiModelNode.create("Pump", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        pump.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        pump.setMachineCount(1.0);
        graph.addNode(pump);

        // 2. Fixed Rate Junction: Provides 200 Water/s externally
        ApiModelNode junction = ApiModelNode.createReroute(100.0, 100.0);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_RATE);
        junction.setExternalSupplyRate(200.0);
        graph.addNode(junction);

        // 3. Consumer: Demands 500 Water/s
        ApiModelNode chemicalReactor = ApiModelNode.create("Chemical Reactor", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        chemicalReactor.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 500.0));
        chemicalReactor.setMachineCount(1.0);
        graph.addNode(chemicalReactor);

        // Wire: Pump -> Junction -> Reactor
        graph.addConnection(pump.getId(), 0, junction.getId(), 0);
        graph.addConnection(junction.getId(), 0, chemicalReactor.getId(), 0);

        // Upstream demand from Pump should be 500 - 200 = 300 Water/s
        double upstreamDemand = ApiSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, pump, 0);
        Assertions.assertEquals(300.0, upstreamDemand, 0.001);
    }
}
