package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class SelectionAutoConnectTest {

    @BeforeEach
    @AfterEach
    public void cleanup() {
        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    public void testAutoConnectOnlyConnectsNodesWithinTargetSet() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation ironId = ResourceLocation.tryParse("minecraft:iron_ingot");

        ApiModelNode p1 = new ApiModelNode("p1", "Iron Producer", 100, 100, ApiModelTypes.Voltage.LV);
        p1.getOutputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(p1);

        ApiModelNode c1 = new ApiModelNode("c1", "Target Consumer", 100, 100, ApiModelTypes.Voltage.LV);
        c1.getInputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(c1);

        ApiModelNode c2 = new ApiModelNode("c2", "External Consumer", 100, 100, ApiModelTypes.Voltage.LV);
        c2.getInputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(c2);

        List<ApiHistory.Command> subCommands = new ArrayList<>();
        List<ApiModelGraph.ConnectionEdge> added = ClientGuiToolbar.autoConnect(graph, subCommands, null, Set.of("p1", "c1"));

        Assertions.assertEquals(1, added.size());
        Assertions.assertEquals("p1", added.get(0).fromNodeId());
        Assertions.assertEquals("c1", added.get(0).toNodeId());
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testAutoConnectNullTargetConnectsAll() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation ironId = ResourceLocation.tryParse("minecraft:iron_ingot");

        ApiModelNode p1 = new ApiModelNode("p1", "Iron Producer", 100, 100, ApiModelTypes.Voltage.LV);
        p1.getOutputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(p1);

        ApiModelNode c1 = new ApiModelNode("c1", "Consumer 1", 100, 100, ApiModelTypes.Voltage.LV);
        c1.getInputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(c1);

        ApiModelNode c2 = new ApiModelNode("c2", "Consumer 2", 100, 100, ApiModelTypes.Voltage.LV);
        c2.getInputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(c2);

        List<ApiHistory.Command> subCommands = new ArrayList<>();
        List<ApiModelGraph.ConnectionEdge> added = ClientGuiToolbar.autoConnect(graph, subCommands, null, null);

        Assertions.assertEquals(2, added.size());
        Assertions.assertEquals(2, graph.getConnections().size());
    }

    @Test
    public void testRerouteJunctionOutsideSelectionDoesNotLeak() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation copperId = ResourceLocation.tryParse("gtceu:copper_ingot");

        ApiModelNode p1 = new ApiModelNode("p1", "Producer 1", 100, 100, ApiModelTypes.Voltage.LV);
        p1.getOutputs().add(ApiModelRecipe.Stack.item(copperId, "Copper", 1.0));
        graph.addNode(p1);

        ApiModelNode reroute = ApiModelNode.createReroute(0, 0);
        reroute.setId("reroute_ext");
        reroute.bindRerouteIngredient(ApiModelRecipe.Stack.item(copperId, "Copper", 1.0));
        graph.addNode(reroute);

        ApiModelNode c1 = new ApiModelNode("c1", "Consumer", 100, 100, ApiModelTypes.Voltage.LV);
        c1.getInputs().add(ApiModelRecipe.Stack.item(copperId, "Copper", 1.0));
        graph.addNode(c1);

        graph.addConnection("reroute_ext", 0, "c1", 0);

        ApiModelNode p2 = new ApiModelNode("p2", "Producer 2", 100, 100, ApiModelTypes.Voltage.LV);
        p2.getOutputs().add(ApiModelRecipe.Stack.item(copperId, "Copper", 1.0));
        graph.addNode(p2);

        List<ApiHistory.Command> subCommands = new ArrayList<>();
        List<ApiModelGraph.ConnectionEdge> added = ClientGuiToolbar.autoConnect(graph, subCommands, null, Set.of("p2", "c1"));

        Assertions.assertEquals(0, added.size());
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testRerouteJunctionInsideSelectionConnectsSuccessfully() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation copperId = ResourceLocation.tryParse("gtceu:copper_ingot");

        ApiModelNode p1 = new ApiModelNode("p1", "Producer 1", 100, 100, ApiModelTypes.Voltage.LV);
        p1.getOutputs().add(ApiModelRecipe.Stack.item(copperId, "Copper", 1.0));
        graph.addNode(p1);

        ApiModelNode reroute = ApiModelNode.createReroute(0, 0);
        reroute.setId("reroute_in");
        reroute.bindRerouteIngredient(ApiModelRecipe.Stack.item(copperId, "Copper", 1.0));
        graph.addNode(reroute);

        ApiModelNode c1 = new ApiModelNode("c1", "Consumer", 100, 100, ApiModelTypes.Voltage.LV);
        c1.getInputs().add(ApiModelRecipe.Stack.item(copperId, "Copper", 1.0));
        graph.addNode(c1);

        graph.addConnection("reroute_in", 0, "c1", 0);

        List<ApiHistory.Command> subCommands = new ArrayList<>();
        List<ApiModelGraph.ConnectionEdge> added = ClientGuiToolbar.autoConnect(graph, subCommands, null, Set.of("p1", "reroute_in"));

        Assertions.assertEquals(1, added.size());
        Assertions.assertEquals("p1", added.get(0).fromNodeId());
        Assertions.assertEquals("reroute_in", added.get(0).toNodeId());
    }

    @Test
    public void testSelectionAutoConnectUndoRollback() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiModelGraph graph = screen.getGraph();
        ResourceLocation tinId = ResourceLocation.tryParse("gtceu:tin_ingot");

        ApiModelNode p = new ApiModelNode("p", "Tin Producer", 100, 100, ApiModelTypes.Voltage.LV);
        p.getOutputs().add(ApiModelRecipe.Stack.item(tinId, "Tin Ingot", 1.0));
        graph.addNode(p);

        ApiModelNode c = new ApiModelNode("c", "Tin Consumer", 100, 100, ApiModelTypes.Voltage.LV);
        c.getInputs().add(ApiModelRecipe.Stack.item(tinId, "Tin Ingot", 1.0));
        graph.addNode(c);

        ClientGuiActions.Toolbar.performAutoConnectForSelection(screen, Set.of("p", "c"));
        Assertions.assertEquals(1, graph.getConnections().size());

        screen.undo();
        Assertions.assertEquals(0, graph.getConnections().size());

        screen.redo();
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testSelectionAutoConnectGuardsLessThanTwoNodes() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiModelGraph graph = screen.getGraph();
        ResourceLocation goldId = ResourceLocation.tryParse("minecraft:gold_ingot");

        ApiModelNode p = new ApiModelNode("p", "Gold Producer", 100, 100, ApiModelTypes.Voltage.LV);
        p.getOutputs().add(ApiModelRecipe.Stack.item(goldId, "Gold Ingot", 1.0));
        graph.addNode(p);

        ClientGuiActions.Toolbar.performAutoConnectForSelection(screen, Set.of("p"));
        Assertions.assertEquals(0, graph.getConnections().size());

        ClientGuiActions.Toolbar.performAutoConnectForSelection(screen, Set.of());
        Assertions.assertEquals(0, graph.getConnections().size());
    }

    @Test
    public void testProducerFeedingExternalRerouteStillConnectsToSelectedConsumer() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation ironId = ResourceLocation.tryParse("minecraft:iron_ingot");

        ApiModelNode p1 = new ApiModelNode("p1", "Iron Producer", 100, 100, ApiModelTypes.Voltage.LV);
        p1.getOutputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(p1);

        ApiModelNode rerouteExt = ApiModelNode.createReroute(0, 0);
        rerouteExt.setId("reroute_ext");
        rerouteExt.bindRerouteIngredient(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(rerouteExt);

        graph.addConnection("p1", 0, "reroute_ext", 0);

        ApiModelNode c1 = new ApiModelNode("c1", "Selected Consumer", 100, 100, ApiModelTypes.Voltage.LV);
        c1.getInputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(c1);

        List<ApiHistory.Command> subCommands = new ArrayList<>();
        List<ApiModelGraph.ConnectionEdge> added = ClientGuiToolbar.autoConnect(graph, subCommands, null, Set.of("p1", "c1"));

        Assertions.assertEquals(1, added.size());
        Assertions.assertEquals("p1", added.get(0).fromNodeId());
        Assertions.assertEquals("c1", added.get(0).toNodeId());
        Assertions.assertEquals(2, graph.getConnections().size());
    }

    @Test
    public void testSelectedRerouteJunctionPreventsBypassDuplicateWire() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation ironId = ResourceLocation.tryParse("minecraft:iron_ingot");

        ApiModelNode p1 = new ApiModelNode("p1", "Producer", 100, 100, ApiModelTypes.Voltage.LV);
        p1.getOutputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(p1);

        ApiModelNode rerouteIn = ApiModelNode.createReroute(0, 0);
        rerouteIn.setId("reroute_in");
        rerouteIn.bindRerouteIngredient(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(rerouteIn);

        ApiModelNode c1 = new ApiModelNode("c1", "Consumer", 100, 100, ApiModelTypes.Voltage.LV);
        c1.getInputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(c1);

        List<ApiHistory.Command> subCommands = new ArrayList<>();
        List<ApiModelGraph.ConnectionEdge> added = ClientGuiToolbar.autoConnect(graph, subCommands, null, Set.of("p1", "reroute_in", "c1"));

        Assertions.assertEquals(2, added.size());
        boolean hasDirectBypass = added.stream().anyMatch(e -> e.fromNodeId().equals("p1") && e.toNodeId().equals("c1"));
        Assertions.assertFalse(hasDirectBypass);
        Assertions.assertTrue(added.stream().anyMatch(e -> e.fromNodeId().equals("p1") && e.toNodeId().equals("reroute_in")));
        Assertions.assertTrue(added.stream().anyMatch(e -> e.fromNodeId().equals("reroute_in") && e.toNodeId().equals("c1")));
    }

    @Test
    public void testAlternativeSelectionWithinSelectionAndUndo() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiModelGraph graph = screen.getGraph();
        ResourceLocation primaryId = ResourceLocation.tryParse("minecraft:charcoal");
        ResourceLocation altId = ResourceLocation.tryParse("minecraft:coal");

        ApiModelNode p = new ApiModelNode("p", "Coal Producer", 100, 100, ApiModelTypes.Voltage.LV);
        p.getOutputs().add(ApiModelRecipe.Stack.item(altId, "Coal", 1.0));
        graph.addNode(p);

        ApiModelNode c = new ApiModelNode("c", "Fuel Consumer", 100, 100, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack inputWithAlt = ApiModelRecipe.Stack.item(primaryId, "Charcoal", 1.0);
        inputWithAlt.setAlternatives(List.of(primaryId, altId));
        c.getInputs().add(inputWithAlt);
        graph.addNode(c);

        ClientGuiActions.Toolbar.performAutoConnectForSelection(screen, Set.of("p", "c"));
        Assertions.assertEquals(1, graph.getConnections().size());
        Assertions.assertEquals(altId, c.getInputs().get(0).getId());

        screen.undo();
        Assertions.assertEquals(0, graph.getConnections().size());
        Assertions.assertEquals(primaryId, c.getInputs().get(0).getId());

        screen.redo();
        Assertions.assertEquals(1, graph.getConnections().size());
        Assertions.assertEquals(altId, c.getInputs().get(0).getId());
    }

    @Test
    public void testSelectionAutoConnectNullGraphSafety() {
        ClientGuiScreen nullGraphScreen = new ClientGuiScreen() {
            @Override
            public ApiModelGraph getGraph() {
                return null;
            }
        };
        Assertions.assertDoesNotThrow(() -> ClientGuiActions.Toolbar.performAutoConnectForSelection(nullGraphScreen, Set.of("n1", "n2")));
    }

    @Test
    public void testSharedMachinePoolEmbeddedNodesAutoConnectWithExternalNode() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiModelGraph graph = screen.getGraph();
        ResourceLocation ironId = ResourceLocation.tryParse("minecraft:iron_ingot");

        ApiModelNode externalProducer = new ApiModelNode("ext_p", "Iron Producer", 100, 100, ApiModelTypes.Voltage.LV);
        externalProducer.getOutputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(externalProducer);

        com.gtceu.calcboard.ApiModelBox poolFrame = new com.gtceu.calcboard.ApiModelBox(
                "pool_1", "Shared Pool", 0, 0, 300, 200, 0xFF3B82F6
        );
        poolFrame.setSharedMachineFrame(true);
        poolFrame.setViewMode(com.gtceu.calcboard.ApiModelTypes.PoolView.EMBEDDED_PANEL);

        ApiModelNode embeddedConsumer = new ApiModelNode("embed_c", "Iron Consumer", 10, 10, ApiModelTypes.Voltage.LV);
        embeddedConsumer.getInputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(embeddedConsumer);

        poolFrame.addNode("embed_c");
        graph.addFrame(poolFrame);

        screen.getSelectedNodeIds().add("ext_p");
        screen.getSelectedFrameIds().add("pool_1");

        Assertions.assertEquals(Set.of("ext_p", "embed_c"), screen.getEffectiveSelectedNodeIds());

        screen.performAutoConnectForSelection();

        Assertions.assertEquals(1, graph.getConnections().size());
        ApiModelGraph.ConnectionEdge edge = graph.getConnections().get(0);
        Assertions.assertEquals("ext_p", edge.fromNodeId());
        Assertions.assertEquals("embed_c", edge.toNodeId());

        screen.undo();
        Assertions.assertEquals(0, graph.getConnections().size());

        screen.redo();
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testSharedMachinePoolInternalAutoConnectWhenOnlyFrameSelected() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiModelGraph graph = screen.getGraph();
        ResourceLocation copperId = ResourceLocation.tryParse("gtceu:copper_ingot");

        com.gtceu.calcboard.ApiModelBox poolFrame = new com.gtceu.calcboard.ApiModelBox(
                "pool_1", "Shared Pool", 0, 0, 300, 200, 0xFF3B82F6
        );
        poolFrame.setSharedMachineFrame(true);
        poolFrame.setViewMode(com.gtceu.calcboard.ApiModelTypes.PoolView.EMBEDDED_PANEL);

        ApiModelNode embeddedProducer = new ApiModelNode("embed_p", "Copper Producer", 10, 10, ApiModelTypes.Voltage.LV);
        embeddedProducer.getOutputs().add(ApiModelRecipe.Stack.item(copperId, "Copper Ingot", 1.0));
        graph.addNode(embeddedProducer);

        ApiModelNode embeddedConsumer = new ApiModelNode("embed_c", "Copper Consumer", 20, 20, ApiModelTypes.Voltage.LV);
        embeddedConsumer.getInputs().add(ApiModelRecipe.Stack.item(copperId, "Copper Ingot", 1.0));
        graph.addNode(embeddedConsumer);

        poolFrame.addNode("embed_p");
        poolFrame.addNode("embed_c");
        graph.addFrame(poolFrame);

        screen.getSelectedFrameIds().add("pool_1");

        Assertions.assertEquals(Set.of("embed_p", "embed_c"), screen.getEffectiveSelectedNodeIds());

        screen.performAutoConnectForSelection();

        Assertions.assertEquals(1, graph.getConnections().size());
        ApiModelGraph.ConnectionEdge edge = graph.getConnections().get(0);
        Assertions.assertEquals("embed_p", edge.fromNodeId());
        Assertions.assertEquals("embed_c", edge.toNodeId());

        screen.undo();
        Assertions.assertEquals(0, graph.getConnections().size());

        screen.redo();
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testSharedMachinePoolWithEmptyContainedNodesDoesNotConnect() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiModelGraph graph = screen.getGraph();
        ResourceLocation ironId = ResourceLocation.tryParse("minecraft:iron_ingot");

        ApiModelNode singleNode = new ApiModelNode("single_p", "Iron Producer", 100, 100, ApiModelTypes.Voltage.LV);
        singleNode.getOutputs().add(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1.0));
        graph.addNode(singleNode);

        com.gtceu.calcboard.ApiModelBox emptyFrame = new com.gtceu.calcboard.ApiModelBox(
                "empty_frame", "Empty Pool", 0, 0, 300, 200, 0xFF3B82F6
        );
        graph.addFrame(emptyFrame);

        screen.getSelectedNodeIds().add("single_p");
        screen.getSelectedFrameIds().add("empty_frame");

        Assertions.assertEquals(Set.of("single_p"), screen.getEffectiveSelectedNodeIds());

        screen.performAutoConnectForSelection();

        Assertions.assertEquals(0, graph.getConnections().size());
    }
}
