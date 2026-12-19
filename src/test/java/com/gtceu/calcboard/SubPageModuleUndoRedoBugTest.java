package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class SubPageModuleUndoRedoBugTest {

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().getPageManager().resetToDefault();
        ApiStorage.getInstance().getPageManager().getPages().get(0).setName("Main Factory");
    }

    @Test
    public void testUndoCollapseRemovesSubPageAndPreventsProliferation() {
        ApiStoragePages.Page mainPage = ApiStorage.getInstance().getPageManager().getActivePage();
        ApiModelGraph graph = mainPage.getGraph();
        ApiHistory historyManager = mainPage.getHistoryManager();

        int initialPageCount = ApiStorage.getInstance().getPages().size();
        Assertions.assertEquals(1, initialPageCount);

        ApiModelNode n1 = ApiModelNode.create("Chemical Reactor 1", 100, 20, ApiModelTypes.Voltage.MV);
        n1.setPos(100, 100);
        ApiModelRecipe.Stack acid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 250);
        ApiModelRecipe.Stack intermediate = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:diluted_acid"), "Diluted Acid", 250);
        n1.getInputs().add(acid);
        n1.getOutputs().add(intermediate);

        ApiModelNode n2 = ApiModelNode.create("Chemical Reactor 2", 100, 20, ApiModelTypes.Voltage.MV);
        n2.setPos(300, 100);
        ApiModelRecipe.Stack resin = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:epoxy_resin"), "Epoxy Resin", 1000);
        n2.getInputs().add(intermediate);
        n2.getOutputs().add(resin);

        graph.addNode(n1);
        graph.addNode(n2);
        graph.addConnection(n1.getId(), 0, n2.getId(), 0);

        List<ApiModelNode> origNodes = new ArrayList<>(graph.getNodes());
        List<ApiModelGraph.ConnectionEdge> origEdges = new ArrayList<>(graph.getConnections());

        // First Collapse: Group into Module
        ApiModelNode moduleNode1 = graph.groupIntoModule(Set.of(n1.getId(), n2.getId()), "Epoxy Module 1");
        Assertions.assertNotNull(moduleNode1);
        String subPageId1 = moduleNode1.getSubPageId();
        Assertions.assertNotNull(subPageId1);

        List<ApiModelNode> groupedNodes1 = new ArrayList<>();
        for (ApiModelNode n : origNodes) {
            if (!graph.getNodes().contains(n)) groupedNodes1.add(n);
        }
        List<ApiModelGraph.ConnectionEdge> rewires1 = new ArrayList<>(graph.getConnections());

        historyManager.record(new ApiHistoryCommands.GroupModule(groupedNodes1, moduleNode1, origEdges, rewires1));

        Assertions.assertEquals(2, ApiStorage.getInstance().getPages().size(), "SubPage must be added on collapse");
        Assertions.assertTrue(ApiStorage.getInstance().getPage(subPageId1).isPresent());

        // Undo First Collapse
        historyManager.undo(graph);

        // SubPage must be cleaned up from ApiStorage on undo, preventing orphan page accumulation
        Assertions.assertTrue(
                ApiStorage.getInstance().getPage(subPageId1).isEmpty(),
                "SubPage must be removed from ApiStorage upon undoing module collapse"
        );
        Assertions.assertEquals(
                initialPageCount,
                ApiStorage.getInstance().getPages().size(),
                "Total page count must return to initial state on undo"
        );

        // Second Collapse and Undo to verify no proliferation
        origNodes = new ArrayList<>(graph.getNodes());
        origEdges = new ArrayList<>(graph.getConnections());
        ApiModelNode moduleNode2 = graph.groupIntoModule(Set.of(n1.getId(), n2.getId()), "Epoxy Module 2");
        Assertions.assertNotNull(moduleNode2);
        String subPageId2 = moduleNode2.getSubPageId();

        List<ApiModelNode> groupedNodes2 = new ArrayList<>();
        for (ApiModelNode n : origNodes) {
            if (!graph.getNodes().contains(n)) groupedNodes2.add(n);
        }
        List<ApiModelGraph.ConnectionEdge> rewires2 = new ArrayList<>(graph.getConnections());

        historyManager.record(new ApiHistoryCommands.GroupModule(groupedNodes2, moduleNode2, origEdges, rewires2));
        Assertions.assertEquals(2, ApiStorage.getInstance().getPages().size());

        historyManager.undo(graph);
        Assertions.assertEquals(
                initialPageCount,
                ApiStorage.getInstance().getPages().size(),
                "Repeated undo must prevent subpage proliferation"
        );

        // Redo Second Collapse
        historyManager.redo(graph);
        Assertions.assertEquals(
                2,
                ApiStorage.getInstance().getPages().size(),
                "Redo must restore the module SubPage in ApiStorage"
        );
        Assertions.assertTrue(
                ApiStorage.getInstance().getPage(subPageId2).isPresent(),
                "SubPage must be restored upon redo"
        );
    }
}
