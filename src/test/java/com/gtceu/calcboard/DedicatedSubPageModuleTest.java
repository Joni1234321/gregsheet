package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

public class DedicatedSubPageModuleTest {

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().getPageManager().resetToDefault();
        ApiStorage.getInstance().getPageManager().getPages().get(0).setName("Main Factory");
    }

    @Test
    public void testDedicatedSubPageCreationAndBoundaryPins() {
        ApiStoragePages.Page mainPage = ApiStorage.getInstance().getPageManager().getActivePage();
        ApiModelGraph graph = mainPage.getGraph();

        ApiModelNode n1 = ApiModelNode.create("Chemical Reactor 1", 100, 20, ApiModelTypes.Voltage.MV);
        n1.setPos(200, 100);
        ApiModelRecipe.Stack acid = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 250);
        ApiModelRecipe.Stack intermediate = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:diluted_acid"), "Diluted Acid", 250);
        n1.getInputs().add(acid);
        n1.getOutputs().add(intermediate);

        ApiModelNode n2 = ApiModelNode.create("Chemical Reactor 2", 100, 20, ApiModelTypes.Voltage.MV);
        n2.setPos(200, 300);
        ApiModelRecipe.Stack glycerol = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:glycerol"), "Glycerol", 500);
        ApiModelRecipe.Stack resin = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:epoxy_resin"), "Epoxy Resin", 1000);
        n2.getInputs().add(intermediate);
        n2.getInputs().add(glycerol);
        n2.getOutputs().add(resin);

        graph.addNode(n1);
        graph.addNode(n2);
        graph.addConnection(n1.getId(), 0, n2.getId(), 0);

        // Group into Module
        ApiModelNode moduleNode = graph.groupIntoModule(Set.of(n1.getId(), n2.getId()), "Epoxy Process Module");
        Assertions.assertNotNull(moduleNode);
        Assertions.assertTrue(moduleNode.isModule());

        // 1:1 SubPage Verification (RFC-043)
        String subPageId = moduleNode.getSubPageId();
        Assertions.assertNotNull(subPageId);
        Assertions.assertFalse(subPageId.isEmpty());

        ApiStoragePages.Page subPage = ApiStorage.getInstance().getPageManager().getPage(subPageId).orElse(null);
        Assertions.assertNotNull(subPage);
        Assertions.assertEquals(ApiStorage.PageType.MODULE, subPage.getPageType());
        Assertions.assertTrue(subPage.isModuleSubPage());
        Assertions.assertEquals(mainPage.getId(), subPage.getParentPageId());
        Assertions.assertEquals(moduleNode.getId(), subPage.getParentModuleNodeId());

        // Boundary Pins Verification
        ApiModelGraph subGraph = subPage.getGraph();
        List<ApiModelPorts.ModuleInput> inPins = subGraph.getNodes().stream()
                .filter(n -> n instanceof ApiModelPorts.ModuleInput)
                .map(n -> (ApiModelPorts.ModuleInput) n)
                .toList();
        List<ApiModelPorts.ModuleOutput> outPins = subGraph.getNodes().stream()
                .filter(n -> n instanceof ApiModelPorts.ModuleOutput)
                .map(n -> (ApiModelPorts.ModuleOutput) n)
                .toList();

        Assertions.assertEquals(2, inPins.size());
        Assertions.assertEquals(1, outPins.size());

        Assertions.assertEquals(2, moduleNode.getContainedMachineCount());
        com.gtceu.calcboard.ApiSolverSummary.Balance subSummary = com.gtceu.calcboard.ApiSolver.computeSummaryPreservingEfficiencies(subGraph);
        Assertions.assertEquals(2, subSummary.totalMachineCount());
        Assertions.assertFalse(subSummary.machineBreakdown().containsKey("Input Pin"));
        Assertions.assertFalse(subSummary.machineBreakdown().containsKey("Output Pin"));

        ApiModelPorts.ModuleInput pin0 = inPins.get(0);
        Assertions.assertTrue(pin0.isBoundaryPin());
        Assertions.assertEquals(32, pin0.getCardWidth());
        Assertions.assertEquals(32, pin0.getCardHeight());
        Assertions.assertEquals(32, outPins.get(0).getCardWidth());
        Assertions.assertEquals(32, outPins.get(0).getCardHeight());
        pin0.setName("Custom Sulfuric Feed");
        Assertions.assertEquals("Custom Sulfuric Feed", pin0.getPinLabel());
        pin0.setPinLabel("Updated Feed Label");
        Assertions.assertEquals("Updated Feed Label", pin0.getName());

        com.gtceu.calcboard.ApiSolverSummary.GlobalSummary globalSummary = com.gtceu.calcboard.ApiSolverSummary.Global.compute(List.of(mainPage, subPage));
        Assertions.assertEquals(2, globalSummary.totalMachineCount());

        // Deterministic Y-order sorting
        Assertions.assertTrue(inPins.get(0).getPosY() <= inPins.get(1).getPosY());

        // SubPage scaling
        ApiSolverModules.scaleModuleSubPage(moduleNode, 2.0);
        for (ApiModelNode sn : subGraph.getNodes()) {
            if (!(sn instanceof ApiModelPorts.BoundaryPin)) {
                Assertions.assertEquals(2.0, sn.getMachineCount(), 0.001);
            }
        }

        // Expand module: boundary pins must not pollute the main graph
        boolean expanded = graph.expandModule(moduleNode);
        Assertions.assertTrue(expanded);

        for (ApiModelNode n : graph.getNodes()) {
            Assertions.assertFalse(n instanceof ApiModelPorts.BoundaryPin, "ApiModelPorts.BoundaryPin must be excluded when expanding module");
        }
        Assertions.assertTrue(ApiStorage.getInstance().getPageManager().getPage(subPageId).isEmpty(), "SubPage must be removed from ApiStorage upon expanding");
    }

    @Test
    public void testRecursionGuardMaxDepth() {
        ApiStoragePages.Page page = ApiStorage.getInstance().getPageManager().getActivePage();
        ApiModelNode n1 = ApiModelNode.create("Machine 1", 100, 20, ApiModelTypes.Voltage.LV);
        page.getGraph().addNode(n1);

        // Simulated nesting depth check
        int depth0 = ApiSolverModules.calculateNestingDepth(page);
        Assertions.assertEquals(0, depth0);

        ApiModelNode m1 = page.getGraph().groupIntoModule(Set.of(n1.getId()), "Level 1 Module");
        ApiStoragePages.Page sub1 = ApiStorage.getInstance().getPageManager().getPage(m1.getSubPageId()).orElse(null);
        Assertions.assertNotNull(sub1);
        int depth1 = ApiSolverModules.calculateNestingDepth(sub1);
        Assertions.assertEquals(1, depth1);
    }
}
