package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

public class AutoConnectUndoTest {

    @Test
    public void testAddNodesCommandUndoRemovesEdges() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode n1 = new ApiModelNode("n1", "Node 1", 100, 100, ApiModelTypes.Voltage.LV);
        n1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));

        ApiModelNode n2 = new ApiModelNode("n2", "Node 2", 100, 100, ApiModelTypes.Voltage.LV);
        n2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));

        graph.addNode(n1);
        graph.addNode(n2);

        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge("n1", 0, "n2", 0);
        graph.addConnection("n1", 0, "n2", 0);

        Assertions.assertEquals(1, graph.getConnections().size());

        ApiHistoryCommands.AddNodes cmd = new ApiHistoryCommands.AddNodes(Collections.emptyList(), List.of(edge), "Auto Connect 1 wires");

        // Undo
        cmd.undo(graph);
        Assertions.assertEquals(0, graph.getConnections().size(), "Undo must remove added connection edges!");

        // Redo
        cmd.redo(graph);
        Assertions.assertEquals(1, graph.getConnections().size(), "Redo must restore added connection edges!");
    }

    @Test
    public void testAutoConnectPreservesRerouteJunctionsAndPreventsBypassDuplicateWires() {
        ApiModelGraph graph = new ApiModelGraph();

        // 3 Producers producing Aluminium Dust at output 1
        ApiModelNode p1 = new ApiModelNode("p1", "Macerator", 100, 100, ApiModelTypes.Voltage.LV);
        p1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_ore"), "Crushed Ore", 1.0));
        p1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:aluminium_dust"), "Aluminium Dust", 1.0));
        graph.addNode(p1);

        ApiModelNode p2 = new ApiModelNode("p2", "Impure Dust", 100, 100, ApiModelTypes.Voltage.LV);
        p2.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:impure_dust"), "Impure Dust", 1.0));
        p2.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:aluminium_dust"), "Aluminium Dust", 1.0));
        graph.addNode(p2);

        ApiModelNode p3 = new ApiModelNode("p3", "Pure Dust", 100, 100, ApiModelTypes.Voltage.LV);
        p3.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:pure_dust"), "Pure Dust", 1.0));
        p3.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:aluminium_dust"), "Aluminium Dust", 1.0));
        graph.addNode(p3);

        // 1 Reroute Junction for Aluminium Dust
        ApiModelNode reroute = ApiModelNode.createReroute(0, 0);
        reroute.setId("reroute_1");
        reroute.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:aluminium_dust"), "Aluminium Dust", 1.0));
        graph.addNode(reroute);

        // 1 Consumer (Blast Furnace) taking Aluminium Dust at input 0
        ApiModelNode consumer = new ApiModelNode("c1", "Aluminium Ingot", 100, 100, ApiModelTypes.Voltage.MV);
        consumer.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:aluminium_dust"), "Aluminium Dust", 1.0));
        graph.addNode(consumer);

        // Initial setup: p1, p2, p3 connected to reroute, reroute connected to consumer
        graph.addConnection("p1", 1, "reroute_1", 0);
        graph.addConnection("p2", 1, "reroute_1", 0);
        graph.addConnection("p3", 1, "reroute_1", 0);
        graph.addConnection("reroute_1", 0, "c1", 0);

        Assertions.assertEquals(4, graph.getConnections().size());

        // Perform Auto Connect
        List<ApiModelGraph.ConnectionEdge> added = com.gtceu.calcboard.ClientGuiToolbar.autoConnect(graph, null);

        // Must NOT add any duplicate or bypass edges
        Assertions.assertEquals(0, added.size(), "Auto Connect must not add bypass duplicate wires when nodes are already connected through a reroute junction!");
        Assertions.assertEquals(4, graph.getConnections().size());
    }
}



