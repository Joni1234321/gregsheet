package com.gtceu.calcboard;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.List;

class InteractionScenarioTest {

    private ApiStoragePages.Page page;
    private TestCanvasHarness harness;

    @BeforeEach
    void setUp() {
        ApiStorage.getInstance().resetToDefault();
        page = ApiStoragePages.Page.createDefault("Scenario Page");
        harness = new TestCanvasHarness(page);
    }

    @AfterEach
    void tearDown() {
        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    void testNodeDragAndCancelWithEscape() {
        ApiModelNode node = createStandardNode("node-1", "Chemical Reactor", 100, 100);
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        harness.startDragNode("node-1");
        harness.assertState(ClientGuiInput.NodeDragging.class);

        harness.mouseDrag(250, 300, 0, 120, 190);
        Assertions.assertEquals(220, node.getPosX(), 0.001);
        Assertions.assertEquals(290, node.getPosY(), 0.001);

        harness.pressKey(GLFW.GLFW_KEY_ESCAPE);
        harness.assertIdle();
        Assertions.assertEquals(100, node.getPosX(), 0.001);
        Assertions.assertEquals(100, node.getPosY(), 0.001);
        Assertions.assertTrue(harness.getContext().getDragStartPositions().isEmpty());
    }

    @Test
    void testNodeDragAndCommit() {
        ApiModelNode node = createStandardNode("node-1", "Centrifuge", 100, 100);
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        harness.dragNode("node-1", 120, 80);
        harness.assertIdle();
        Assertions.assertEquals(220, node.getPosX(), 0.001);
        Assertions.assertEquals(180, node.getPosY(), 0.001);
        Assertions.assertTrue(harness.getContext().getDragStartPositions().isEmpty());
    }

    @Test
    void testWireConnectionAndCancelWithEscape() {
        ApiModelNode nodeA = createStandardNode("nodeA", "Generator", 50, 50);
        page.getGraph().addNode(nodeA);
        harness.getContext().rebuildWidgets();

        harness.startWire("nodeA", 0, false);
        harness.assertState(ClientGuiInput.WireConnecting.class);
        Assertions.assertTrue(harness.getContext().getWireHandler().isDraggingWire());

        harness.pressKey(GLFW.GLFW_KEY_ESCAPE);
        harness.assertIdle();
        Assertions.assertFalse(harness.getContext().getWireHandler().isDraggingWire());
        Assertions.assertTrue(page.getGraph().getConnections().isEmpty());
    }

    @Test
    void testWireConnectionAndCancelWithRightClick() {
        ApiModelNode nodeA = createStandardNode("nodeA", "Producer", 50, 50);
        page.getGraph().addNode(nodeA);
        harness.getContext().rebuildWidgets();

        harness.startWire("nodeA", 0, false);
        harness.assertState(ClientGuiInput.WireConnecting.class);

        harness.mouseDown(200, 200, 1);
        harness.assertIdle();
        Assertions.assertFalse(harness.getContext().getWireHandler().isDraggingWire());
    }

    @Test
    void testWireConnectionSuccess() {
        ApiModelNode nodeA = createStandardNode("nodeA", "Source", 50, 50);
        ApiModelNode nodeB = createStandardNode("nodeB", "Consumer", 300, 50);
        page.getGraph().addNode(nodeA);
        page.getGraph().addNode(nodeB);
        harness.getContext().rebuildWidgets();

        harness.connectWire("nodeA", 0, "nodeB", 0);
        harness.assertIdle();

        List<ApiModelGraph.ConnectionEdge> edges = page.getGraph().getConnections();
        Assertions.assertEquals(1, edges.size());
        ApiModelGraph.ConnectionEdge edge = edges.get(0);
        Assertions.assertEquals("nodeA", edge.fromNodeId());
        Assertions.assertEquals(0, edge.outputIndex());
        Assertions.assertEquals("nodeB", edge.toNodeId());
        Assertions.assertEquals(0, edge.inputIndex());
    }

    @Test
    void testBoxSelectionAndCancelWithEscape() {
        ApiModelNode nodeA = createStandardNode("nodeA", "Node A", 60, 60);
        page.getGraph().addNode(nodeA);
        harness.getContext().rebuildWidgets();

        harness.mouseDown(10, 10, 0);
        harness.assertState(ClientGuiInput.BoxSelecting.class);
        harness.mouseDrag(200, 200, 0, 190, 190);
        Assertions.assertTrue(harness.getContext().getSelectionHandler().isBoxSelecting());

        harness.pressKey(GLFW.GLFW_KEY_ESCAPE);
        harness.assertIdle();
        Assertions.assertFalse(harness.getContext().getSelectionHandler().isBoxSelecting());
    }

    @Test
    void testBoxSelectionSuccess() {
        ApiModelNode nodeA = createStandardNode("nodeA", "Node Inside", 50, 50);
        ApiModelNode nodeB = createStandardNode("nodeB", "Node Outside", 600, 600);
        page.getGraph().addNode(nodeA);
        page.getGraph().addNode(nodeB);
        harness.getContext().rebuildWidgets();

        harness.boxSelect(20, 20, 350, 250);
        harness.assertIdle();
        Assertions.assertTrue(harness.getScreen().isNodeSelected("nodeA"));
        Assertions.assertFalse(harness.getScreen().isNodeSelected("nodeB"));
    }

    @Test
    void testReverseWireConnectionSuccess() {
        ApiModelNode nodeA = createStandardNode("nodeA", "Producer", 50, 50);
        ApiModelNode nodeB = createStandardNode("nodeB", "Consumer", 300, 50);
        page.getGraph().addNode(nodeA);
        page.getGraph().addNode(nodeB);
        harness.getContext().rebuildWidgets();

        harness.startWire("nodeB", 0, true);
        harness.assertState(ClientGuiInput.WireConnecting.class);

        double[] outPort = harness.getPortCenter("nodeA", false, 0);
        harness.mouseDrag(outPort[0], outPort[1], 0, 10, 10);
        harness.mouseUp(outPort[0], outPort[1], 0);
        harness.assertIdle();

        List<ApiModelGraph.ConnectionEdge> edges = page.getGraph().getConnections();
        Assertions.assertEquals(1, edges.size());
        ApiModelGraph.ConnectionEdge edge = edges.get(0);
        Assertions.assertEquals("nodeA", edge.fromNodeId());
        Assertions.assertEquals(0, edge.outputIndex());
        Assertions.assertEquals("nodeB", edge.toNodeId());
        Assertions.assertEquals(0, edge.inputIndex());
    }

    @Test
    void testMultiNodeDragAndCancelWithEscape() {
        ApiModelNode nodeA = createStandardNode("nodeA", "First", 100, 100);
        ApiModelNode nodeB = createStandardNode("nodeB", "Second", 300, 100);
        page.getGraph().addNode(nodeA);
        page.getGraph().addNode(nodeB);
        harness.getContext().rebuildWidgets();

        harness.getScreen().selectNode("nodeA", false);
        harness.getScreen().selectNode("nodeB", true);
        Assertions.assertTrue(harness.getScreen().isNodeSelected("nodeA"));
        Assertions.assertTrue(harness.getScreen().isNodeSelected("nodeB"));

        harness.startDragNode("nodeA");
        harness.assertState(ClientGuiInput.NodeDragging.class);

        harness.mouseDrag(200, 250, 0, 70, 140);
        Assertions.assertEquals(170, nodeA.getPosX(), 0.001);
        Assertions.assertEquals(240, nodeA.getPosY(), 0.001);
        Assertions.assertEquals(370, nodeB.getPosX(), 0.001);
        Assertions.assertEquals(240, nodeB.getPosY(), 0.001);

        harness.pressKey(GLFW.GLFW_KEY_ESCAPE);
        harness.assertIdle();
        Assertions.assertEquals(100, nodeA.getPosX(), 0.001);
        Assertions.assertEquals(100, nodeA.getPosY(), 0.001);
        Assertions.assertEquals(300, nodeB.getPosX(), 0.001);
        Assertions.assertEquals(100, nodeB.getPosY(), 0.001);
        Assertions.assertTrue(harness.getContext().getDragStartPositions().isEmpty());
    }

    @Test
    void testNodeResizeAndCancelWithEscape() {
        ApiModelNode nodeA = createStandardNode("nodeA", "Resizable", 100, 100);
        nodeA.setCardWidth(260);
        nodeA.setCardHeight(90);
        page.getGraph().addNode(nodeA);
        harness.getContext().rebuildWidgets();

        var widget = harness.getWidget("nodeA");
        Assertions.assertNotNull(widget);
        int origW = nodeA.getCardWidth();
        int origH = nodeA.getCardHeight();

        double rx = widget.getNode().getPosX() + widget.getWidth() - 4;
        double ry = widget.getNode().getPosY() + widget.getHeight() - 4;
        harness.mouseDown(rx, ry, 0);
        harness.assertState(ClientGuiInput.NodeResizing.class);

        harness.mouseDrag(rx + 60, ry + 40, 0, 60, 40);
        Assertions.assertNotEquals(origW, nodeA.getCardWidth());

        harness.pressKey(GLFW.GLFW_KEY_ESCAPE);
        harness.assertIdle();
        Assertions.assertEquals(origW, nodeA.getCardWidth());
        Assertions.assertEquals(origH, nodeA.getCardHeight());
        Assertions.assertNull(harness.getContext().getResizingNode());
    }

    @Test
    void testNodeResizeAndCommit() {
        ApiModelNode nodeA = createStandardNode("nodeA", "Resizable", 100, 100);
        nodeA.setCardWidth(260);
        nodeA.setCardHeight(90);
        page.getGraph().addNode(nodeA);
        harness.getContext().rebuildWidgets();

        var widget = harness.getWidget("nodeA");
        Assertions.assertNotNull(widget);

        double rx = widget.getNode().getPosX() + widget.getWidth() - 4;
        double ry = widget.getNode().getPosY() + widget.getHeight() - 4;
        harness.mouseDown(rx, ry, 0);
        harness.assertState(ClientGuiInput.NodeResizing.class);

        harness.mouseDrag(rx + 60, ry + 40, 0, 60, 40);
        harness.mouseUp(rx + 60, ry + 40, 0);
        harness.assertIdle();
        Assertions.assertEquals(320, nodeA.getCardWidth());
        Assertions.assertEquals(146, nodeA.getCardHeight());
        Assertions.assertNull(harness.getContext().getResizingNode());
    }

    private ApiModelNode createStandardNode(String id, String name, double x, double y) {
        ApiModelNode node = new ApiModelNode(id, name, 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setPosX(x);
        node.setPosY(y);
        node.getInputs().add(com.gtceu.calcboard.TestFixtures.item("minecraft:iron_ingot", "Iron Ingot", 1.0));
        node.getOutputs().add(com.gtceu.calcboard.TestFixtures.item("minecraft:iron_nugget", "Iron Nugget", 9.0));
        return node;
    }
}
