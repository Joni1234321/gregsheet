package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class PrecisionCacheInvalidationTest {

    @Test
    public void testFindFrameEnclosingNodeDirectAABB() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelBox frame = new ApiModelBox("frame1", "Processing Group", 0xFF2196F3, 100.0, 100.0, 300.0, 200.0);
        graph.addFrame(frame);

        ApiModelNode insideNode = new ApiModelNode("node1", "Inside Node", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        insideNode.setPosX(150.0);
        insideNode.setPosY(150.0);
        graph.addNode(insideNode);

        ApiModelNode outsideNode = new ApiModelNode("node2", "Outside Node", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        outsideNode.setPosX(500.0);
        outsideNode.setPosY(500.0);
        graph.addNode(outsideNode);

        Assertions.assertSame(frame, graph.findFrameEnclosingNode(insideNode));
        Assertions.assertNull(graph.findFrameEnclosingNode(outsideNode));
    }

    @Test
    public void testFlowGraphSummaryCachingAndInvalidation() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode node = new ApiModelNode("node1", "Smelter", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        node.setMachineCount(1.0);
        node.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        graph.addNode(node);

        Assertions.assertTrue(graph.isSummaryDirty());

        ApiSolverSummary.Balance firstSummary = graph.computeSummary();
        Assertions.assertNotNull(firstSummary);
        Assertions.assertFalse(graph.isSummaryDirty());
        Assertions.assertSame(firstSummary, graph.getCachedSummary());

        ApiSolverSummary.Balance secondSummary = graph.computeSummary();
        Assertions.assertEquals(firstSummary, secondSummary);

        graph.invalidatePortStatsCache();
        Assertions.assertTrue(graph.isSummaryDirty());
        Assertions.assertNull(graph.getCachedSummary());
    }

    @Test
    public void testStickyNoteDoesNotInvalidateGraphSummary() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode node = new ApiModelNode("node1", "Machine", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        graph.addNode(node);

        ApiSolverSummary.Balance summary = graph.computeSummary();
        Assertions.assertNotNull(summary);
        Assertions.assertFalse(graph.isSummaryDirty());

        ApiModelBox.Note note = ApiModelBox.Note.create("Note", "Content", ApiModelBox.Note.COLOR_AMBER, 50, 50);
        graph.addStickyNote(note);
        note.moveBy(10, 20);
        note.cycleColor();

        Assertions.assertFalse(graph.isSummaryDirty());
        Assertions.assertSame(summary, graph.getCachedSummary());
    }

    @Test
    public void testGlobalBalanceAggregatorCacheReuse() {
        ApiStoragePages.Page page1 = ApiStoragePages.Page.createDefault("Page 1");
        ApiModelNode node1 = new ApiModelNode("n1", "Extractor", 20.0, 16.0, ApiModelTypes.Voltage.LV);
        node1.setMachineCount(2.0);
        node1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 2.0));
        page1.getGraph().addNode(node1);

        ApiSolverSummary.GlobalSummary summary1 = ApiSolverSummary.Global.compute(List.of(page1));
        Assertions.assertNotNull(summary1);
        Assertions.assertFalse(page1.getGraph().isSummaryDirty());
        ApiSolverSummary.Balance cachedPageSummary = page1.getGraph().getCachedSummary();
        Assertions.assertNotNull(cachedPageSummary);

        ApiSolverSummary.GlobalSummary summary2 = ApiSolverSummary.Global.compute(List.of(page1));
        Assertions.assertNotNull(summary2);
        Assertions.assertSame(cachedPageSummary, page1.getGraph().getCachedSummary());
    }

    @Test
    public void testAutoConnectConnectsUnconnectedPorts() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.Stack iron = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0);

        ApiModelNode producer = new ApiModelNode("prod", "Producer", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        producer.getOutputs().add(iron);
        graph.addNode(producer);

        ApiModelNode consumer = new ApiModelNode("cons", "Consumer", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        consumer.getInputs().add(iron);
        graph.addNode(consumer);

        List<ApiModelGraph.ConnectionEdge> added = ClientGuiToolbar.autoConnect(graph, null);
        Assertions.assertEquals(1, added.size());
        Assertions.assertEquals(1, graph.getConnections().size());

        ApiModelGraph.ConnectionEdge edge = graph.getConnections().get(0);
        Assertions.assertEquals("prod", edge.fromNodeId());
        Assertions.assertEquals(0, edge.outputIndex());
        Assertions.assertEquals("cons", edge.toNodeId());
        Assertions.assertEquals(0, edge.inputIndex());

        List<ApiModelGraph.ConnectionEdge> secondPass = ClientGuiToolbar.autoConnect(graph, null);
        Assertions.assertEquals(0, secondPass.size());
        Assertions.assertEquals(1, graph.getConnections().size());
    }
}
