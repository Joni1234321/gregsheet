package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

public class CrossPageJunctionCombineBugTest {

    private ApiModelNode createJunction(String id, String name) {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:junction"), name, 20, 0, ApiModelTypes.Voltage.LV);
        node.setId(id);
        node.setReroute(true);
        node.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen Gas", 1));
        return node;
    }

    private ApiModelNode createProducer(String id, String name, double rate) {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:producer"), name, 20, 30, ApiModelTypes.Voltage.LV);
        node.setId(id);
        node.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen Gas", rate));
        return node;
    }

    private ApiModelNode createConsumer(String id, String name, double requiredRate) {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:consumer"), name, 20, 30, ApiModelTypes.Voltage.LV);
        node.setId(id);
        node.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:other"), "Other Fluid", 100.0));
        node.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen Gas", requiredRate));
        return node;
    }

    @Test
    @DisplayName("Cross-page junction combined with local producer into intermediate relay and downstream machine")
    void testCrossPageJunctionCombinedWithLocalProducerIntoDownstreamMachine() {
        ApiStoragePages.Page pageA = new ApiStoragePages.Page("page_a", "Biotite Electrolyzer", new ApiModelGraph());
        ApiModelNode electrolyzer = createProducer("electrolyzer", "Biotite Electrolyzer", 34.0);
        ApiModelNode sourceJunc = createJunction("src_oxygen", "Oxygen Gas");
        sourceJunc.setSupplyMode(ApiModelTypes.Supply.NONE);
        pageA.getGraph().addNode(electrolyzer);
        pageA.getGraph().addNode(sourceJunc);
        pageA.getGraph().addConnection(new ApiModelGraph.ConnectionEdge(electrolyzer.getId(), 0, sourceJunc.getId(), 0));

        ApiStoragePages.Page pageB = new ApiStoragePages.Page("page_b", "Main Page", new ApiModelGraph());
        ApiModelNode centrifuge = createProducer("centrifuge", "Centrifuge (Air)", 700.0);
        ApiModelNode crossPageJunc = createJunction("cross_junc", "Oxygen Cross-Page In");
        crossPageJunc.setSupplyMode(ApiModelTypes.Supply.LINKED_JUNCTION);
        crossPageJunc.setLinkedSource("page_a", "src_oxygen");

        ApiModelNode rightmostJunc = createJunction("rightmost_junc", "Oxygen Combined Relay");
        rightmostJunc.setSupplyMode(ApiModelTypes.Supply.NONE);

        ApiModelNode machine = createConsumer("reactor", "Large Chemical Reactor", 80000.0);

        pageB.getGraph().addNode(centrifuge);
        pageB.getGraph().addNode(crossPageJunc);
        pageB.getGraph().addNode(rightmostJunc);
        pageB.getGraph().addNode(machine);

        pageB.getGraph().addConnection(new ApiModelGraph.ConnectionEdge(centrifuge.getId(), 0, rightmostJunc.getId(), 0));
        pageB.getGraph().addConnection(new ApiModelGraph.ConnectionEdge(crossPageJunc.getId(), 0, rightmostJunc.getId(), 0));
        pageB.getGraph().addConnection(new ApiModelGraph.ConnectionEdge(rightmostJunc.getId(), 0, machine.getId(), 1));

        ApiSolverWorkspace.coordinate(List.of(pageA, pageB));

        Assertions.assertEquals(34.0, crossPageJunc.getAllocatedInputRate(), 0.001);
        double inflow = ApiSolverEta.calculateNetInflowRate(pageB.getGraph(), rightmostJunc, 0);
        Assertions.assertEquals(734.0, inflow, 0.001);
    }

    @Test
    @DisplayName("Cross-page junction combined with local producer into terminal batch junction without downstream machine")
    void testCrossPageJunctionCombinedIntoTerminalJunction() {
        ApiStoragePages.Page pageA = new ApiStoragePages.Page("page_a", "Biotite Electrolyzer", new ApiModelGraph());
        ApiModelNode electrolyzer = createProducer("electrolyzer", "Biotite Electrolyzer", 34.0);
        ApiModelNode sourceJunc = createJunction("src_oxygen", "Oxygen Gas");
        sourceJunc.setSupplyMode(ApiModelTypes.Supply.NONE);
        pageA.getGraph().addNode(electrolyzer);
        pageA.getGraph().addNode(sourceJunc);
        pageA.getGraph().addConnection(new ApiModelGraph.ConnectionEdge(electrolyzer.getId(), 0, sourceJunc.getId(), 0));

        ApiStoragePages.Page pageB = new ApiStoragePages.Page("page_b", "Main Page", new ApiModelGraph());
        ApiModelNode centrifuge = createProducer("centrifuge", "Centrifuge (Air)", 700.0);
        ApiModelNode crossPageJunc = createJunction("cross_junc", "Oxygen Cross-Page In");
        crossPageJunc.setSupplyMode(ApiModelTypes.Supply.LINKED_JUNCTION);
        crossPageJunc.setLinkedSource("page_a", "src_oxygen");

        ApiModelNode terminalJunc = createJunction("terminal_junc", "Oxygen Batch Buffer");
        terminalJunc.setSupplyMode(ApiModelTypes.Supply.NONE);
        terminalJunc.setTargetBatchAmount(10.0);

        pageB.getGraph().addNode(centrifuge);
        pageB.getGraph().addNode(crossPageJunc);
        pageB.getGraph().addNode(terminalJunc);

        pageB.getGraph().addConnection(new ApiModelGraph.ConnectionEdge(centrifuge.getId(), 0, terminalJunc.getId(), 0));
        pageB.getGraph().addConnection(new ApiModelGraph.ConnectionEdge(crossPageJunc.getId(), 0, terminalJunc.getId(), 0));

        ApiSolverWorkspace.coordinate(List.of(pageA, pageB));

        Assertions.assertEquals(34.0, crossPageJunc.getAllocatedInputRate(), 0.001);
        double inflow = ApiSolverEta.calculateNetInflowRate(pageB.getGraph(), terminalJunc, 0);
        Assertions.assertEquals(734.0, inflow, 0.001);
    }
}
