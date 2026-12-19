package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

@ExtendWith(TestMinecraftBootstrap.class)
public class SharedPoolFoldedTest {

    @Test
    public void testFoldToggleAndDimensionPreservation() {
        ApiModelBox frame = new ApiModelBox("sp1", "Centrifuges", ApiModelBox.COLOR_BLUE, 100, 100, 450, 320);
        frame.setSharedMachineFrame(true);

        Assertions.assertFalse(frame.isFolded());
        Assertions.assertEquals(450.0, frame.getWidth(), 0.001);
        Assertions.assertEquals(320.0, frame.getHeight(), 0.001);

        frame.setFolded(true);
        Assertions.assertTrue(frame.isFolded());
        Assertions.assertEquals(450.0, frame.getSavedUnfoldedWidth(), 0.001);
        Assertions.assertEquals(320.0, frame.getSavedUnfoldedHeight(), 0.001);
        Assertions.assertEquals(280.0, frame.getWidth(), 0.001);
        Assertions.assertEquals(88.0, frame.getHeight(), 0.001);

        frame.setFolded(false);
        Assertions.assertFalse(frame.isFolded());
        Assertions.assertEquals(450.0, frame.getWidth(), 0.001);
        Assertions.assertEquals(320.0, frame.getHeight(), 0.001);
    }

    @Test
    public void testToggleFrameFoldCommand() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp3", "Mixer Pool", ApiModelBox.COLOR_CYAN, 50, 50, 400, 300);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        Assertions.assertFalse(frame.isFolded());
        var cmd = new com.gtceu.calcboard.ApiHistoryCommands.ToggleFrameFold(frame.getId(), false, true);
        cmd.redo(graph);
        Assertions.assertTrue(frame.isFolded());
        Assertions.assertEquals(88.0, frame.getHeight(), 0.001);

        cmd.undo(graph);
        Assertions.assertFalse(frame.isFolded());
        Assertions.assertEquals(300.0, frame.getHeight(), 0.001);
    }

    @Test
    public void testNbtSerializationOfFoldedFrame() {
        ApiModelBox frame = new ApiModelBox("sp2", "Chemical Pool", ApiModelBox.COLOR_PURPLE, 200, 150, 500, 350);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(3.0);
        frame.addNode("node_chem_1");
        frame.addNode("node_chem_2");
        frame.setFolded(true);

        CompoundTag tag = frame.serializeNBT();
        ApiModelBox restored = ApiModelBox.deserializeNBT(tag);

        Assertions.assertTrue(restored.isSharedMachineFrame());
        Assertions.assertTrue(restored.isFolded());
        Assertions.assertEquals(3.0, restored.getTargetPoolCapacity(), 0.001);
        Assertions.assertEquals(500.0, restored.getSavedUnfoldedWidth(), 0.001);
        Assertions.assertEquals(350.0, restored.getSavedUnfoldedHeight(), 0.001);
        Assertions.assertEquals(2, restored.getContainedNodeIds().size());
        Assertions.assertTrue(restored.getContainedNodeIds().contains("node_chem_1"));
        Assertions.assertTrue(restored.getContainedNodeIds().contains("node_chem_2"));

        restored.setFolded(false);
        Assertions.assertEquals(500.0, restored.getWidth(), 0.001);
        Assertions.assertEquals(350.0, restored.getHeight(), 0.001);
    }

    @Test
    public void testEnclosedNodesProportionalScaling() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode n1 = ApiModelNode.create("Recipe 1", 100, 20, ApiModelTypes.Voltage.LV);
        n1.setMachineCount(0.25);
        ApiModelNode n2 = ApiModelNode.create("Recipe 2", 100, 20, ApiModelTypes.Voltage.LV);
        n2.setMachineCount(0.50);
        ApiModelNode n3 = ApiModelNode.create("Recipe 3", 100, 20, ApiModelTypes.Voltage.LV);
        n3.setMachineCount(0.50);

        graph.addNode(n1);
        graph.addNode(n2);
        graph.addNode(n3);

        ApiModelBox frame = ApiModelBox.createFromNodes("Shared Pool", List.of(n1, n2, n3), ApiModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        double initialTotal = frame.computeTotalMachineDuty(graph);
        Assertions.assertEquals(1.25, initialTotal, 0.001);

        frame.scaleEnclosedNodes(graph, 2.0);

        Assertions.assertEquals(0.50, n1.getMachineCount(), 0.001);
        Assertions.assertEquals(1.00, n2.getMachineCount(), 0.001);
        Assertions.assertEquals(1.00, n3.getMachineCount(), 0.001);

        double newTotal = frame.computeTotalMachineDuty(graph);
        Assertions.assertEquals(2.50, newTotal, 0.001);

        double ratio1to2 = n1.getMachineCount() / n2.getMachineCount();
        double ratio2to3 = n2.getMachineCount() / n3.getMachineCount();
        Assertions.assertEquals(0.5, ratio1to2, 0.001);
        Assertions.assertEquals(1.0, ratio2to3, 0.001);
    }

    @Test
    public void testBoundaryEdgeDetectionAndInternalCulling() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode extSupplier = ApiModelNode.create("External Supplier", 50, 10, ApiModelTypes.Voltage.LV);
        extSupplier.setPos(0, 0);
        ApiModelNode in1 = ApiModelNode.create("Inner 1", 100, 20, ApiModelTypes.Voltage.LV);
        in1.setPos(200, 200);
        ApiModelNode in2 = ApiModelNode.create("Inner 2", 100, 20, ApiModelTypes.Voltage.LV);
        in2.setPos(350, 200);

        ApiModelRecipe.Stack ore = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_ore"), "Iron Ore", 10);
        extSupplier.getOutputs().add(ore);
        in1.getInputs().add(ore);
        in1.getOutputs().add(ore);
        in2.getInputs().add(ore);

        graph.addNode(extSupplier);
        graph.addNode(in1);
        graph.addNode(in2);

        ApiModelGraph.ConnectionEdge edgeExt = new ApiModelGraph.ConnectionEdge(extSupplier.getId(), 0, in1.getId(), 0);
        ApiModelGraph.ConnectionEdge edgeInt = new ApiModelGraph.ConnectionEdge(in1.getId(), 0, in2.getId(), 0);
        graph.addConnection(edgeExt);
        graph.addConnection(edgeInt);

        ApiModelBox frame = ApiModelBox.createFromNodes("Shared Centrifuge", List.of(in1, in2), ApiModelBox.COLOR_CYAN);
        frame.setSharedMachineFrame(true);
        frame.setFolded(true, graph);
        graph.addFrame(frame);

        List<ApiModelGraph.ConnectionEdge> boundaryEdges = ApiSolverTopology.findExternalBoundaryEdges(graph, frame);
        Assertions.assertEquals(1, boundaryEdges.size());
        Assertions.assertTrue(boundaryEdges.contains(edgeExt));
        Assertions.assertFalse(boundaryEdges.contains(edgeInt));

        var endpointsInt = ClientRender.Wires.resolveWireEndpoints(graph, null, edgeInt);
        Assertions.assertNotNull(endpointsInt);
        Assertions.assertTrue(endpointsInt.isInternalCull());

        var endpointsExt = ClientRender.Wires.resolveWireEndpoints(graph, null, edgeExt);
        Assertions.assertNotNull(endpointsExt);
        Assertions.assertFalse(endpointsExt.isInternalCull());
        Assertions.assertEquals(frame.getPosX() + 5.0, endpointsExt.x2(), 0.001);
    }

    @Test
    public void testPortAggregationAndDeficitIndicator() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode n1 = ApiModelNode.create("Centrifuge A", 20, 128, ApiModelTypes.Voltage.MV);
        n1.setMachineCount(1.0);
        ApiModelRecipe.Stack ore = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:chromite_ore"), "Chromite Ore", 10);
        ApiModelRecipe.Stack chromite = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:chromite_dust"), "Chromite Dust", 10);
        n1.getInputs().add(ore);
        n1.getOutputs().add(chromite);
        n1.setEfficiency(0.5);

        ApiModelNode n2 = ApiModelNode.create("Centrifuge B", 20, 128, ApiModelTypes.Voltage.MV);
        n2.setMachineCount(1.0);
        ApiModelRecipe.Stack mag = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:magnesium_dust"), "Magnesium Dust", 5);
        n2.getOutputs().add(mag);

        graph.addNode(n1);
        graph.addNode(n2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Centrifuge Pool", List.of(n1, n2), ApiModelBox.COLOR_BLUE);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiSolverTopology.FoldedPortSummary summary = ApiSolverTopology.aggregateFoldedPorts(graph, frame);

        Assertions.assertEquals(1, summary.inputs().size());
        ApiSolverTopology.AggregatedFoldedPort inPort = summary.inputs().get(0);
        Assertions.assertEquals("gtceu:chromite_ore", inPort.ingredient().getId().toString());
        Assertions.assertTrue(inPort.hasDeficit());
        Assertions.assertEquals(10.0, inPort.nominalRate(), 0.001);
        Assertions.assertEquals(5.0, inPort.actualRate(), 0.001);

        Assertions.assertEquals(2, summary.outputs().size());
    }

    @Test
    public void testFoldedSharedMachineIconResolution() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation furnaceId = ResourceLocation.tryParse("minecraft:furnace");
        ApiModelNode node1 = ApiModelNode.create(furnaceId, "Smelting Glass", 20.0, 10.0, ApiModelTypes.Voltage.LV);
        ApiModelNode node2 = ApiModelNode.create(furnaceId, "Smelting Iron", 20.0, 10.0, ApiModelTypes.Voltage.LV);
        graph.addNode(node1);
        graph.addNode(node2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Smelting Pool", List.of(node1, node2), ApiModelBox.COLOR_CYAN);
        frame.setSharedMachineFrame(true);
        frame.setFolded(true, graph);
        graph.addFrame(frame);

        ResourceLocation resolvedIcon = frame.getSharedMachineIcon(graph);
        Assertions.assertEquals(furnaceId, resolvedIcon);

        ItemStack iconStack = ClientRenderCard.getOrCreateMachineIcon(resolvedIcon);
        Assertions.assertNotNull(iconStack);
        Assertions.assertFalse(iconStack.isEmpty());

        ItemStack emptyStack = ClientRenderCard.getOrCreateMachineIcon(null);
        Assertions.assertNotNull(emptyStack);
        Assertions.assertTrue(emptyStack.isEmpty());
    }

    @Test
    public void testFoldedPortHitDetection() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode n1 = ApiModelNode.create("Centrifuge A", 20, 128, ApiModelTypes.Voltage.MV);
        n1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:chromite_ore"), "Chromite Ore", 10));
        n1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:magnesium_dust"), "Magnesium Dust", 5));
        graph.addNode(n1);

        ApiModelBox frame = ApiModelBox.createFromNodes("Centrifuge Pool", List.of(n1), ApiModelBox.COLOR_BLUE);
        frame.setPosX(100.0);
        frame.setPosY(100.0);
        frame.setSharedMachineFrame(true);
        frame.setFolded(true, graph);
        graph.addFrame(frame);

        ClientRenderBox.FoldedPortHit inHit = ClientRenderBox.findHoveredFoldedPort(graph, 110.0, 168.0);
        Assertions.assertNotNull(inHit);
        Assertions.assertTrue(inHit.isInput());
        Assertions.assertEquals(0, inHit.portIndex());
        Assertions.assertEquals("gtceu:chromite_ore", inHit.port().ingredient().getId().toString());

        ClientRenderBox.FoldedPortHit outHit = ClientRenderBox.findHoveredFoldedPort(graph, 100.0 + frame.getWidth() - 10.0, 168.0);
        Assertions.assertNotNull(outHit);
        Assertions.assertFalse(outHit.isInput());
        Assertions.assertEquals(0, outHit.portIndex());
        Assertions.assertEquals("gtceu:magnesium_dust", outHit.port().ingredient().getId().toString());

        ClientRenderBox.FoldedPortHit centerHit = ClientRenderBox.findHoveredFoldedPort(graph, 200.0, 168.0);
        Assertions.assertNull(centerHit);

        ClientRenderBox.FoldedPortHit outsideHit = ClientRenderBox.findHoveredFoldedPort(graph, 50.0, 50.0);
        Assertions.assertNull(outsideHit);

        frame.setFolded(false, graph);
        Assertions.assertNull(ClientRenderBox.findHoveredFoldedPort(graph, 110.0, 168.0));
    }

    @Test
    public void testFoldedFrameNodesExcludedFromSelection() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode n1 = ApiModelNode.create("Node 1", 20, 10, ApiModelTypes.Voltage.LV);
        ApiModelNode n2 = ApiModelNode.create("Node 2", 20, 10, ApiModelTypes.Voltage.LV);
        ApiModelNode ext = ApiModelNode.create("External", 20, 10, ApiModelTypes.Voltage.LV);
        ext.setPosX(1000.0);
        ext.setPosY(1000.0);
        graph.addNode(n1);
        graph.addNode(n2);
        graph.addNode(ext);

        ApiModelBox frame = ApiModelBox.createFromNodes("Pool", List.of(n1, n2), ApiModelBox.COLOR_BLUE);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        Assertions.assertFalse(graph.isNodeInFoldedFrame(n1.getId()));
        Assertions.assertFalse(graph.isNodeInFoldedFrame(n2.getId()));
        Assertions.assertFalse(graph.isNodeInFoldedFrame(ext.getId()));

        frame.setFolded(true, graph);
        Assertions.assertTrue(graph.isNodeInFoldedFrame(n1.getId()));
        Assertions.assertTrue(graph.isNodeInFoldedFrame(n2.getId()));
        Assertions.assertFalse(graph.isNodeInFoldedFrame(ext.getId()));

        ClientGuiSelection selectionModel = new ClientGuiSelection();
        selectionModel.select(n1.getId(), true);
        selectionModel.select(ext.getId(), true);
        Assertions.assertTrue(selectionModel.isNodeSelected(n1.getId()));
        Assertions.assertTrue(selectionModel.isNodeSelected(ext.getId()));

        selectionModel.deselectNode(n1.getId());
        Assertions.assertFalse(selectionModel.isNodeSelected(n1.getId()));
        Assertions.assertTrue(selectionModel.isNodeSelected(ext.getId()));

        frame.setFolded(false, graph);
        Assertions.assertFalse(graph.isNodeInFoldedFrame(n1.getId()));
        Assertions.assertFalse(graph.isNodeInFoldedFrame(n2.getId()));
    }

    @Test
    public void testFoldedPortSummaryCacheLifecycleAndWireResolutionPerformance() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode n1 = ApiModelNode.create("Centrifuge A", 20, 128, ApiModelTypes.Voltage.MV);
        n1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_dust"), "Iron Dust", 1));
        n1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_dust"), "Copper Dust", 1));

        ApiModelNode n2 = ApiModelNode.create("Centrifuge B", 20, 128, ApiModelTypes.Voltage.MV);
        n2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:gold_dust"), "Gold Dust", 1));
        n2.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_dust"), "Copper Dust", 2));

        graph.addNode(n1);
        graph.addNode(n2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Centrifuge Pool", List.of(n1, n2), ApiModelBox.COLOR_BLUE);
        frame.setSharedMachineFrame(true);
        frame.setFolded(true, graph);
        graph.addFrame(frame);

        ApiSolverTopology.FoldedPortSummary summary1 = ApiSolverTopology.aggregateFoldedPorts(graph, frame);
        ApiSolverTopology.FoldedPortSummary summary2 = ApiSolverTopology.aggregateFoldedPorts(graph, frame);
        Assertions.assertSame(summary1, summary2);

        graph.invalidatePortStatsCache();
        Assertions.assertNull(frame.getCachedFoldedPortSummary());
        ApiSolverTopology.FoldedPortSummary summary3 = ApiSolverTopology.aggregateFoldedPorts(graph, frame);
        Assertions.assertNotSame(summary1, summary3);
        Assertions.assertEquals(summary1.inputs().size(), summary3.inputs().size());
        Assertions.assertEquals(summary1.outputs().size(), summary3.outputs().size());

        List<ApiModelGraph.ConnectionEdge> testEdges = new ArrayList<>(200);
        for (int i = 0; i < 200; i++) {
            ApiModelNode ext = ApiModelNode.create("Ext " + i, 20, 10, ApiModelTypes.Voltage.LV);
            ext.setPosX(i * 10.0);
            ext.setPosY(500.0);
            ext.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_dust"), "Copper Dust", 1));
            graph.addNode(ext);

            ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(n1.getId(), 0, ext.getId(), 0);
            graph.addConnection(edge);
            testEdges.add(edge);
        }

        long start = System.nanoTime();
        for (ApiModelGraph.ConnectionEdge edge : testEdges) {
            var endpoints = ClientRender.Wires.resolveWireEndpoints(graph, null, edge);
            Assertions.assertNotNull(endpoints);
            Assertions.assertFalse(endpoints.isInternalCull());
            Assertions.assertEquals(frame.getPosX() + frame.getWidth() - 5.0, endpoints.x1(), 0.001);
        }
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        Assertions.assertTrue(durationMs < 50, "Resolving 200 cached wire endpoints should take less than 50ms, took " + durationMs + "ms");
    }
}
