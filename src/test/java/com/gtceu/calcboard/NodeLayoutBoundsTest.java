package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class NodeLayoutBoundsTest {

    private ApiModelNode createSampleMachineNode(double x, double y) {
        ApiModelNode node = new ApiModelNode("test_machine", "Chemical Reactor", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:chemical_reactor"));
        node.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        node.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold Ingot", 1.0));
        node.setPosX(x);
        node.setPosY(y);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        return node;
    }

    @Test
    public void testSlimModeGhostHitboxPrevention() {
        ApiModelNode node = createSampleMachineNode(0, 0);
        ClientGuiLayout.Bounds bounds = ClientGuiLayout.compute(node, true, 20, false);

        Assertions.assertFalse(bounds.hasRow2Controls());
        Assertions.assertTrue(bounds.getTierBtnBounds().isEmpty());
        Assertions.assertTrue(bounds.getSecondaryBtnBounds().isEmpty());
        Assertions.assertTrue(bounds.getConfigBtnBounds().isEmpty());

        Assertions.assertEquals(46, bounds.getContentStartY());

        var inputPort = bounds.findPort(true, 0);
        Assertions.assertNotNull(inputPort);

        double testX = 10.0;
        double testY = 46.0;

        Assertions.assertEquals(0, bounds.getHoveredInputPortIndex(testX, testY));
        Assertions.assertFalse(bounds.isTierButtonHovered(testX, testY));
    }

    @Test
    public void testNormalModeControlsAndPortSeparation() {
        ApiModelNode node = createSampleMachineNode(0, 0);
        ClientGuiLayout.Bounds bounds = ClientGuiLayout.compute(node, false, 20, false);

        Assertions.assertTrue(bounds.hasRow2Controls());
        Assertions.assertFalse(bounds.getTierBtnBounds().isEmpty());
        Assertions.assertEquals(80, bounds.getContentStartY());

        double row2X = 10.0;
        double row2Y = 46.0;

        Assertions.assertTrue(bounds.isTierButtonHovered(row2X, row2Y));
        Assertions.assertEquals(-1, bounds.getHoveredInputPortIndex(row2X, row2Y));

        double portY = 80.0;
        Assertions.assertEquals(0, bounds.getHoveredInputPortIndex(10.0, portY));
        Assertions.assertFalse(bounds.isTierButtonHovered(10.0, portY));
    }

    @Test
    public void testRerouteNodeLayoutBounds() {
        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        ClientGuiLayout.Bounds bounds = ClientGuiLayout.compute(reroute, false, 20, false);

        Assertions.assertEquals(32, bounds.getCardBounds().width());
        Assertions.assertEquals(32, bounds.getCardBounds().height());
        Assertions.assertFalse(bounds.hasRow2Controls());
        Assertions.assertEquals(1, bounds.getInputPorts().size());
        Assertions.assertEquals(1, bounds.getOutputPorts().size());

        var inPort = bounds.getInputPorts().get(0);
        var outPort = bounds.getOutputPorts().get(0);

        Assertions.assertEquals(100.0f, inPort.anchorX());
        Assertions.assertEquals(116.0f, inPort.anchorY());
        Assertions.assertEquals(132.0f, outPort.anchorX());
        Assertions.assertEquals(116.0f, outPort.anchorY());

        // Reroute body is draggable header, but port hitboxes are not
        Assertions.assertTrue(bounds.isHeaderHovered(116.0, 116.0));
        Assertions.assertFalse(bounds.isHeaderHovered(inPort.hitBox().x() + 2, inPort.hitBox().y() + 2));
        Assertions.assertFalse(bounds.isHeaderHovered(outPort.hitBox().x() + 2, outPort.hitBox().y() + 2));
    }

    @Test
    public void testRerouteNodeTargetBatchBadgeExcludesHeaderHover() {
        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        reroute.setTargetBatchAmount(64.0);
        ClientGuiLayout.Bounds bounds = ClientGuiLayout.compute(reroute, false, 20, false);

        Assertions.assertFalse(bounds.getTargetBatchBadgeBounds().isEmpty());
        double badgeX = bounds.getTargetBatchBadgeBounds().x() + 2;
        double badgeY = bounds.getTargetBatchBadgeBounds().y() + 2;

        Assertions.assertTrue(bounds.isTargetBatchBadgeHovered(badgeX, badgeY));
        Assertions.assertFalse(bounds.isHeaderHovered(badgeX, badgeY));
    }

    @Test
    public void testPortAnchorAndClampedHitbox() {
        ApiModelNode node = createSampleMachineNode(50.0, 100.0);
        ClientGuiLayout.Bounds bounds = ClientGuiLayout.compute(node, true, 20, false);

        var inPort = bounds.findPort(true, 0);
        var outPort = bounds.findPort(false, 0);
        Assertions.assertNotNull(inPort);
        Assertions.assertNotNull(outPort);

        Assertions.assertEquals(56.0f, inPort.anchorX());
        Assertions.assertEquals(100.0f + 46.0f + 8.0f, inPort.anchorY());

        Assertions.assertEquals(50.0f + node.getCardWidth() - 6.0f, outPort.anchorX());
        Assertions.assertEquals(100.0f + 46.0f + 8.0f, outPort.anchorY());

        Assertions.assertEquals(22, inPort.hitBox().height());
        Assertions.assertEquals(22, outPort.hitBox().height());
    }

    @Test
    public void testBoundaryPinInputLayoutBounds() {
        ApiModelRecipe.Stack stack = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 1000);
        ApiModelPorts.ModuleInput inPin = new ApiModelPorts.ModuleInput("in_pin_1", "Water Feed", stack);
        inPin.setPos(100.0, 100.0);

        ClientGuiLayout.Bounds bounds = ClientGuiLayout.compute(inPin, false, 20, false);
        Assertions.assertEquals(32, bounds.getCardBounds().width());
        Assertions.assertEquals(32, bounds.getCardBounds().height());
        Assertions.assertEquals(0, bounds.getInputPorts().size());
        Assertions.assertEquals(1, bounds.getOutputPorts().size());

        var outPort = bounds.getOutputPorts().get(0);
        Assertions.assertEquals(132.0f, outPort.anchorX());
        Assertions.assertEquals(116.0f, outPort.anchorY());

        Assertions.assertTrue(bounds.isCloseButtonHovered(104.0, 104.0));
        Assertions.assertFalse(bounds.isHeaderHovered(104.0, 104.0));
        Assertions.assertTrue(bounds.isHeaderHovered(116.0, 116.0));
        Assertions.assertFalse(bounds.isHeaderHovered(132.0, 116.0));

        inPin.setFlipped(true);
        ClientGuiLayout.Bounds flippedBounds = ClientGuiLayout.compute(inPin, false, 20, false);
        var flippedOutPort = flippedBounds.getOutputPorts().get(0);
        Assertions.assertEquals(100.0f, flippedOutPort.anchorX());
        Assertions.assertEquals(116.0f, flippedOutPort.anchorY());
        Assertions.assertTrue(flippedBounds.isCloseButtonHovered(123.0, 104.0));
    }

    @Test
    public void testBoundaryPinOutputLayoutBounds() {
        ApiModelRecipe.Stack stack = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 10);
        ApiModelPorts.ModuleOutput outPin = new ApiModelPorts.ModuleOutput("out_pin_1", "Iron Collector", stack);
        outPin.setPos(200.0, 200.0);

        ClientGuiLayout.Bounds bounds = ClientGuiLayout.compute(outPin, false, 20, false);
        Assertions.assertEquals(32, bounds.getCardBounds().width());
        Assertions.assertEquals(32, bounds.getCardBounds().height());
        Assertions.assertEquals(1, bounds.getInputPorts().size());
        Assertions.assertEquals(0, bounds.getOutputPorts().size());

        var inPort = bounds.getInputPorts().get(0);
        Assertions.assertEquals(200.0f, inPort.anchorX());
        Assertions.assertEquals(216.0f, inPort.anchorY());

        Assertions.assertTrue(bounds.isCloseButtonHovered(223.0, 204.0));
        Assertions.assertFalse(bounds.isHeaderHovered(223.0, 204.0));
        Assertions.assertTrue(bounds.isHeaderHovered(216.0, 216.0));
        Assertions.assertFalse(bounds.isHeaderHovered(200.0, 216.0));

        outPin.setFlipped(true);
        ClientGuiLayout.Bounds flippedBounds = ClientGuiLayout.compute(outPin, false, 20, false);
        var flippedInPort = flippedBounds.getInputPorts().get(0);
        Assertions.assertEquals(232.0f, flippedInPort.anchorX());
        Assertions.assertEquals(216.0f, flippedInPort.anchorY());
        Assertions.assertTrue(flippedBounds.isCloseButtonHovered(204.0, 204.0));
    }

    @Test
    public void testBoundaryPinWireEndpointsFallback() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelRecipe.Stack stack = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 10);
        ApiModelPorts.ModuleInput inPin = new ApiModelPorts.ModuleInput("in_pin_1", "Iron Source", stack);
        inPin.setPos(50.0, 100.0);
        ApiModelPorts.ModuleOutput outPin = new ApiModelPorts.ModuleOutput("out_pin_1", "Iron Sink", stack);
        outPin.setPos(300.0, 100.0);

        graph.addNode(inPin);
        graph.addNode(outPin);
        graph.addConnection(inPin.getId(), 0, outPin.getId(), 0);
        ApiModelGraph.ConnectionEdge edge = graph.getConnections().get(0);

        ClientRender.Wires.ResolvedWireEndpoints pts = ClientRender.Wires.resolveWireEndpoints(graph, null, edge);
        Assertions.assertNotNull(pts);
        Assertions.assertEquals(82.0f, pts.x1());
        Assertions.assertEquals(116.0f, pts.y1());
        Assertions.assertEquals(300.0f, pts.x2());
        Assertions.assertEquals(116.0f, pts.y2());

        inPin.setFlipped(true);
        outPin.setFlipped(true);
        ClientRender.Wires.ResolvedWireEndpoints flippedPts = ClientRender.Wires.resolveWireEndpoints(graph, null, edge);
        Assertions.assertNotNull(flippedPts);
        Assertions.assertEquals(50.0f, flippedPts.x1());
        Assertions.assertEquals(116.0f, flippedPts.y1());
        Assertions.assertEquals(332.0f, flippedPts.x2());
        Assertions.assertEquals(116.0f, flippedPts.y2());
    }

    @Test
    public void testHarmonizedRatioOptimizerExcludesBoundaryPins() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelRecipe.Stack stack = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 10);
        ApiModelPorts.ModuleInput inPin = new ApiModelPorts.ModuleInput("in_pin_1", "Iron Source", stack);
        ApiModelNode machine = createSampleMachineNode(150.0, 100.0);
        ApiModelPorts.ModuleOutput outPin = new ApiModelPorts.ModuleOutput("out_pin_1", "Gold Sink", stack);

        graph.addNode(inPin);
        graph.addNode(machine);
        graph.addNode(outPin);

        double consumerMatch = ApiSolverHarmonize.calculateConsumerMatchCount(graph, machine, 0, outPin, 0);
        Assertions.assertEquals(1.0, consumerMatch, 0.0001);

        double producerMatch = ApiSolverHarmonize.calculateProducerMatchCount(graph, inPin, 0, machine, 0);
        Assertions.assertEquals(1.0, producerMatch, 0.0001);
    }

    @Test
    public void testCircuitIconBoundsCalculationAndHover() {
        ApiModelNode node = createSampleMachineNode(100, 100);
        ClientGuiLayout.Bounds noCircuitBounds = ClientGuiLayout.compute(node, false, 20, false);
        Assertions.assertTrue(noCircuitBounds.getCircuitIconBounds().isEmpty());
        Assertions.assertFalse(noCircuitBounds.isCircuitIconHovered(150, 125));

        node.setCircuitNumber(24);
        ClientGuiLayout.Bounds circuitBounds = ClientGuiLayout.compute(node, false, 20, false);
        Assertions.assertFalse(circuitBounds.getCircuitIconBounds().isEmpty());
        Assertions.assertEquals(16, circuitBounds.getCircuitIconBounds().width());
        Assertions.assertEquals(16, circuitBounds.getCircuitIconBounds().height());

        int cx = circuitBounds.getCircuitIconBounds().x();
        int cy = circuitBounds.getCircuitIconBounds().y();
        Assertions.assertTrue(circuitBounds.isCircuitIconHovered(cx + 4, cy + 4));
        Assertions.assertFalse(circuitBounds.isCircuitIconHovered(cx - 10, cy));

        ClientGuiLayout.Bounds slimBounds = ClientGuiLayout.compute(node, true, 20, false);
        Assertions.assertFalse(slimBounds.getCircuitIconBounds().isEmpty());
        Assertions.assertEquals(16, slimBounds.getCircuitIconBounds().width());
    }
}
