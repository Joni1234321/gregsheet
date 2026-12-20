package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

public class CrossPageJunctionFlowTest {

    private CoreModelNode createJunction(String id, String name) {
        CoreModelNode node = CoreModelNode.create(ResourceLocation.tryParse("gtceu:junction"), name, 20, 0, CoreModelTypes.Voltage.LV);
        node.id = id;
        node.setJunction(Toggle.ON);
        node.bindJunctionIngredient(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:oak_log"), "Oak Log", 1));
        return node;
    }

    private CoreModelNode createConsumer(String id, String name, double requiredRate) {
        CoreModelNode node = CoreModelNode.create(ResourceLocation.tryParse("gtceu:consumer"), name, 20, 30, CoreModelTypes.Voltage.LV);
        node.id = id;
        node.inputs.add(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:oak_log"), "Oak Log", requiredRate));
        return node;
    }

    @Test
    @DisplayName("RFC-064: Multi-page priority cascade allocation (P2 -> P1)")
    void testMultiPagePriorityCascade() {
        CoreStoragePages.Page pageA = new CoreStoragePages.Page("page_a", "Timber Farm", new CoreModelGraph());
        CoreModelNode producerJunction = createJunction("prod_junc", "Wood Out");
        producerJunction.setSupplyMode(CoreModelTypes.Supply.FIXED_RATE);
        producerJunction.setExternalSupplyRate(100.0);
        producerJunction.addExportTarget(new CoreModelTypes.Ports.CrossPageTarget("page_b", 2, 0.0));
        producerJunction.addExportTarget(new CoreModelTypes.Ports.CrossPageTarget("page_c", 1, 0.0));
        pageA.graph.addNode(producerJunction);

        CoreStoragePages.Page pageB = new CoreStoragePages.Page("page_b", "Creosote Plant", new CoreModelGraph());
        CoreModelNode consumerB = createJunction("cons_b", "Wood In B");
        consumerB.setSupplyMode(CoreModelTypes.Supply.LINKED_JUNCTION);
        consumerB.setLinkedSourcePageId("page_a");
        consumerB.setLinkedSourceNodeId("prod_junc");
        CoreModelNode machineB = createConsumer("mach_b", "Machine B", 60.0);
        pageB.graph.addNode(consumerB);
        pageB.graph.addNode(machineB);
        pageB.graph.addConnection(new CoreModelGraph.ConnectionEdge(consumerB.id, 0, machineB.id, 0));

        CoreStoragePages.Page pageC = new CoreStoragePages.Page("page_c", "Charcoal Plant", new CoreModelGraph());
        CoreModelNode consumerC = createJunction("cons_c", "Wood In C");
        consumerC.setSupplyMode(CoreModelTypes.Supply.LINKED_JUNCTION);
        consumerC.setLinkedSourcePageId("page_a");
        consumerC.setLinkedSourceNodeId("prod_junc");
        CoreModelNode machineC = createConsumer("mach_c", "Machine C", 60.0);
        pageC.graph.addNode(consumerC);
        pageC.graph.addNode(machineC);
        pageC.graph.addConnection(new CoreModelGraph.ConnectionEdge(consumerC.id, 0, machineC.id, 0));

        CoreSolverWorkspace.WorkspaceFlowResult result = CoreSolverWorkspace.coordinate(List.of(pageA, pageB, pageC));

        Assertions.assertFalse(result.hasCycles());
        Assertions.assertEquals(60.0, result.getAllocatedRate("cons_b"), 0.001);
        Assertions.assertEquals(40.0, result.getAllocatedRate("cons_c"), 0.001);
        Assertions.assertFalse(result.isStarved("cons_b"));
        Assertions.assertTrue(result.isStarved("cons_c"));
        Assertions.assertEquals(60.0, consumerB.getExternalSupplyRate(), 0.001);
        Assertions.assertEquals(40.0, consumerC.getExternalSupplyRate(), 0.001);
    }

    @Test
    @DisplayName("RFC-064: Multi-page equal split mode")
    void testMultiPageEqualSplit() {
        CoreStoragePages.Page pageA = new CoreStoragePages.Page("page_a", "Supply Page", new CoreModelGraph());
        CoreModelNode producer = createJunction("prod_junc", "Wood Out");
        producer.setSupplyMode(CoreModelTypes.Supply.FIXED_RATE);
        producer.setExternalSupplyRate(90.0);
        producer.setJunctionSplitMode(CoreModelTypes.SplitMode.EQUAL);
        producer.addExportTarget(new CoreModelTypes.Ports.CrossPageTarget("page_b", 0, 0.0));
        producer.addExportTarget(new CoreModelTypes.Ports.CrossPageTarget("page_c", 0, 0.0));
        pageA.graph.addNode(producer);

        CoreStoragePages.Page pageB = new CoreStoragePages.Page("page_b", "Consumer B", new CoreModelGraph());
        CoreModelNode consumerB = createJunction("cons_b", "Wood In B");
        consumerB.setSupplyMode(CoreModelTypes.Supply.LINKED_JUNCTION);
        consumerB.setLinkedSourcePageId("page_a");
        consumerB.setLinkedSourceNodeId("prod_junc");
        CoreModelNode machineB = createConsumer("mach_b", "Machine B", 100.0);
        pageB.graph.addNode(consumerB);
        pageB.graph.addNode(machineB);
        pageB.graph.addConnection(new CoreModelGraph.ConnectionEdge(consumerB.id, 0, machineB.id, 0));

        CoreStoragePages.Page pageC = new CoreStoragePages.Page("page_c", "Consumer C", new CoreModelGraph());
        CoreModelNode consumerC = createJunction("cons_c", "Wood In C");
        consumerC.setSupplyMode(CoreModelTypes.Supply.LINKED_JUNCTION);
        consumerC.setLinkedSourcePageId("page_a");
        consumerC.setLinkedSourceNodeId("prod_junc");
        CoreModelNode machineC = createConsumer("mach_c", "Machine C", 100.0);
        pageC.graph.addNode(consumerC);
        pageC.graph.addNode(machineC);
        pageC.graph.addConnection(new CoreModelGraph.ConnectionEdge(consumerC.id, 0, machineC.id, 0));

        CoreSolverWorkspace.WorkspaceFlowResult result = CoreSolverWorkspace.coordinate(List.of(pageA, pageB, pageC));

        Assertions.assertEquals(45.0, result.getAllocatedRate("cons_b"), 0.001);
        Assertions.assertEquals(45.0, result.getAllocatedRate("cons_c"), 0.001);
    }

    @Test
    @DisplayName("RFC-064: Circular dependency Tarjan SCC detection and flow clamping")
    void testCircularDependencyDetection() {
        CoreStoragePages.Page pageA = new CoreStoragePages.Page("page_a", "Page A", new CoreModelGraph());
        CoreModelNode junctionA = createJunction("junc_a", "Junction A");
        junctionA.setSupplyMode(CoreModelTypes.Supply.LINKED_JUNCTION);
        junctionA.setLinkedSourcePageId("page_b");
        junctionA.setLinkedSourceNodeId("junc_b");
        junctionA.addExportTarget(new CoreModelTypes.Ports.CrossPageTarget("page_b", 0, 0.0));
        pageA.graph.addNode(junctionA);

        CoreStoragePages.Page pageB = new CoreStoragePages.Page("page_b", "Page B", new CoreModelGraph());
        CoreModelNode junctionB = createJunction("junc_b", "Junction B");
        junctionB.setSupplyMode(CoreModelTypes.Supply.LINKED_JUNCTION);
        junctionB.setLinkedSourcePageId("page_a");
        junctionB.setLinkedSourceNodeId("junc_a");
        junctionB.addExportTarget(new CoreModelTypes.Ports.CrossPageTarget("page_a", 0, 0.0));
        pageB.graph.addNode(junctionB);

        CoreSolverWorkspace.WorkspaceFlowResult result = CoreSolverWorkspace.coordinate(List.of(pageA, pageB));

        Assertions.assertTrue(result.hasCycles());
        Assertions.assertTrue(result.circularPageIds().contains("page_a"));
        Assertions.assertTrue(result.circularPageIds().contains("page_b"));
        Assertions.assertTrue(result.isCircular("junc_a"));
        Assertions.assertTrue(result.isCircular("junc_b"));
        Assertions.assertEquals(0.0, result.getAllocatedRate("junc_a"), 0.001);
        Assertions.assertEquals(0.0, result.getAllocatedRate("junc_b"), 0.001);
    }

    @Test
    @DisplayName("RFC-064: Joint local and cross-page allocation prevents double dipping")
    void testJointLocalAndCrossPageAllocation() {
        CoreStoragePages.Page pageA = new CoreStoragePages.Page("page_a", "Page A", new CoreModelGraph());
        CoreModelNode producer = createJunction("prod_junc", "Producer Junction");
        producer.setSupplyMode(CoreModelTypes.Supply.FIXED_RATE);
        producer.setExternalSupplyRate(100.0);
        producer.addExportTarget(new CoreModelTypes.Ports.CrossPageTarget("page_b", 2, 0.0));

        CoreModelNode localMach = createConsumer("local_mach", "Local Machine", 50.0);
        pageA.graph.addNode(producer);
        pageA.graph.addNode(localMach);
        CoreModelGraph.ConnectionEdge localEdge = new CoreModelGraph.ConnectionEdge(producer.id, 0, localMach.id, 0, 0.0, 1, 1.0);
        pageA.graph.addConnection(localEdge);

        CoreStoragePages.Page pageB = new CoreStoragePages.Page("page_b", "Page B", new CoreModelGraph());
        CoreModelNode consB = createJunction("cons_b", "Remote Consumer");
        consB.setSupplyMode(CoreModelTypes.Supply.LINKED_JUNCTION);
        consB.setLinkedSource("page_a", "prod_junc");
        CoreModelNode remoteMach = createConsumer("remote_mach", "Remote Machine", 80.0);
        pageB.graph.addNode(consB);
        pageB.graph.addNode(remoteMach);
        pageB.graph.addConnection(new CoreModelGraph.ConnectionEdge(consB.id, 0, remoteMach.id, 0));

        CoreSolverWorkspace.WorkspaceFlowResult result = CoreSolverWorkspace.coordinate(List.of(pageA, pageB));

        Assertions.assertEquals(80.0, result.getAllocatedRate("cons_b"), 0.001);
        Assertions.assertEquals(80.0, consB.getAllocatedInputRate(), 0.001);

        double localFlow = pageA.graph.getEdgeFlow(localEdge);
        Assertions.assertEquals(20.0, localFlow, 0.001);
    }

    @Test
    @DisplayName("RFC-064: Sync junction ingredient persists and synchronizes across reload")
    void testCrossPageJunctionIngredientPersistenceOnReload() {
        CoreModelRecipe.Stack sandStack = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:sand"), "Sand", 1.0);

        CoreStoragePages.Page pageA = new CoreStoragePages.Page("page_a", "Producer Page", new CoreModelGraph());
        CoreModelNode producerJunc = createJunction("prod_junc", "Producer Junction");
        producerJunc.setSupplyMode(CoreModelTypes.Supply.FIXED_RATE);
        producerJunc.setExternalSupplyRate(4.0);
        producerJunc.bindJunctionIngredient(sandStack.copy());
        pageA.graph.addNode(producerJunc);

        CoreStoragePages.Page pageB = new CoreStoragePages.Page("page_b", "Consumer Page", new CoreModelGraph());
        CoreModelNode syncJunc = createJunction("sync_junc", "Sync Junction");
        syncJunc.setSupplyMode(CoreModelTypes.Supply.LINKED_JUNCTION);
        syncJunc.setLinkedSource("page_a", "prod_junc");
        CoreModelNode consumerMachine = createConsumer("consumer_mach", "Consumer Machine", 2.0);
        pageB.graph.addNode(syncJunc);
        pageB.graph.addNode(consumerMachine);
        pageB.graph.addConnection(new CoreModelGraph.ConnectionEdge(syncJunc.id, 0, consumerMachine.id, 0));

        CoreSolverWorkspace.coordinate(List.of(pageA, pageB));

        Assertions.assertNotNull(syncJunc.getJunctionIngredient());
        Assertions.assertEquals("Sand", syncJunc.getJunctionIngredient().getDisplayName());

        CompoundTag tagA = CoreStorageNodes.serialize(producerJunc);
        CompoundTag tagB = CoreStorageNodes.serialize(syncJunc);

        CoreModelNode loadedProd = CoreStorageNodes.deserialize(tagA);
        CoreModelNode loadedSync = CoreStorageNodes.deserialize(tagB);

        Assertions.assertNotNull(loadedProd.getJunctionIngredient());
        Assertions.assertEquals("Sand", loadedProd.getJunctionIngredient().getDisplayName());

        Assertions.assertNotNull(loadedSync.getJunctionIngredient());
        Assertions.assertEquals("Sand", loadedSync.getJunctionIngredient().getDisplayName());
        Assertions.assertEquals(1, loadedSync.inputs.size());
        Assertions.assertEquals("Sand", loadedSync.inputs.get(0).getDisplayName());
        Assertions.assertEquals(1, loadedSync.outputs.size());
        Assertions.assertEquals("Sand", loadedSync.outputs.get(0).getDisplayName());
    }
}

