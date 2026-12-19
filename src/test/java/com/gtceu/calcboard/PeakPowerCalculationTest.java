package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(TestMinecraftBootstrap.class)
public class PeakPowerCalculationTest {

    @Test
    public void testBottleneckedAverageVsPeakPower() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.Stack item = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:rubber_drop"), "Rubber Drop", 1, 1.0);

        ApiModelNode producer = ApiModelNode.create("Extractor", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        producer.addOutput(item);
        producer.setMachineCount(1.0);
        graph.addNode(producer);

        ApiModelNode consumer = ApiModelNode.create("Chemical Reactor", 20.0, 60.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:rubber_drop"), "Rubber Drop", 2, 1.0));
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(producer.getId(), 0, consumer.getId(), 0));

        ApiSolverSummary.Balance summary = graph.computeSummary();

        Assertions.assertEquals(0.5, consumer.getEfficiency(), 0.001);
        Assertions.assertEquals(60.0, summary.totalEUt(), 0.001);
        Assertions.assertEquals(90.0, summary.peakEUt(), 0.001);
    }

    @Test
    public void testUnlinkedFullEfficiencyEqualPower() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode machine1 = ApiModelNode.create("Macerator", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        machine1.setMachineCount(2.0);
        graph.addNode(machine1);

        ApiModelNode machine2 = ApiModelNode.create("Furnace", 20.0, 16.0, ApiModelTypes.Voltage.LV);
        machine2.setMachineCount(1.0);
        graph.addNode(machine2);

        ApiSolverSummary.Balance summary = graph.computeSummary();

        double expectedPower = 32.0 * 2.0 + 16.0;
        Assertions.assertEquals(expectedPower, summary.totalEUt(), 0.001);
        Assertions.assertEquals(expectedPower, summary.peakEUt(), 0.001);
    }

    @Test
    public void testGeneratorPeakPowerWithBottleneck() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.Stack fuel = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fuel"), "Fuel", 50, 1.0);

        ApiModelNode supplier = ApiModelNode.create("Fuel Supplier", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        supplier.addOutput(fuel);
        supplier.setMachineCount(1.0);
        graph.addNode(supplier);

        ApiModelNode generator = ApiModelNode.create("Basic Generator", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        generator.setGenerator(true);
        generator.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:fuel"), "Fuel", 100, 1.0));
        generator.setMachineCount(1.0);
        graph.addNode(generator);

        ApiModelNode consumer = ApiModelNode.create("Centrifuge", 20.0, 10.0, ApiModelTypes.Voltage.LV);
        consumer.setMachineCount(1.0);
        graph.addNode(consumer);

        graph.addConnection(new ApiModelGraph.ConnectionEdge(supplier.getId(), 0, generator.getId(), 0));

        ApiSolverSummary.Balance summary = graph.computeSummary();

        Assertions.assertEquals(0.5, generator.getEfficiency(), 0.001);
        Assertions.assertEquals(-6.0, summary.totalEUt(), 0.001);
        Assertions.assertEquals(-22.0, summary.peakEUt(), 0.001);
    }
}
