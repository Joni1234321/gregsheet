package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Set;

@ExtendWith(TestMinecraftBootstrap.class)
public class SharedPoolEmbeddedPanelTest {

    @Test
    public void testDefaultViewModeAndStateTransitions() {
        ApiModelBox frame = new ApiModelBox("sp_test_1", "Centrifuge Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);

        Assertions.assertEquals(ApiModelTypes.PoolView.EMBEDDED_PANEL, frame.getViewMode());
        Assertions.assertFalse(frame.isFolded());

        ApiModelGraph graph = new ApiModelGraph();
        graph.addFrame(frame);

        frame.setViewMode(ApiModelTypes.PoolView.FOLDED_CARD, graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.FOLDED_CARD, frame.getViewMode());
        Assertions.assertTrue(frame.isFolded());

        frame.setViewMode(ApiModelTypes.PoolView.EMBEDDED_PANEL, graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.EMBEDDED_PANEL, frame.getViewMode());
        Assertions.assertFalse(frame.isFolded());

        frame.setViewMode(ApiModelTypes.PoolView.EXPANDED_FRAME, graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.EXPANDED_FRAME, frame.getViewMode());
        Assertions.assertFalse(frame.isFolded());
    }

    @Test
    public void testSetFrameViewModeCommandUndoRedo() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_cmd_1", "Thermal Pool", ApiModelBox.COLOR_AMBER, 50, 50, 340, 220);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        Assertions.assertEquals(ApiModelTypes.PoolView.EMBEDDED_PANEL, frame.getViewMode());

        var cmd = new ApiHistoryCommands.SetFrameViewMode(frame.getId(), ApiModelTypes.PoolView.EMBEDDED_PANEL, ApiModelTypes.PoolView.FOLDED_CARD);
        cmd.redo(graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.FOLDED_CARD, frame.getViewMode());
        Assertions.assertTrue(frame.isFolded());

        cmd.undo(graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.EMBEDDED_PANEL, frame.getViewMode());
        Assertions.assertFalse(frame.isFolded());
    }

    @Test
    public void testNbtSerializationWithViewModeAndCompatibility() {
        ApiModelBox frame = new ApiModelBox("sp_nbt_1", "Mixer Pool", ApiModelBox.COLOR_PURPLE, 200, 150, 360, 240);
        frame.setSharedMachineFrame(true);
        frame.setSharedMachineId(ResourceLocation.tryParse("gtceu:mixer"));
        frame.setSharedTier(ApiModelTypes.Voltage.HV);
        frame.setViewMode(ApiModelTypes.PoolView.EMBEDDED_PANEL);

        CompoundTag tag = frame.serializeNBT();
        Assertions.assertEquals("EMBEDDED_PANEL", tag.getString("poolViewMode"));
        Assertions.assertEquals("gtceu:mixer", tag.getString("sharedMachineId"));
        Assertions.assertEquals("HV", tag.getString("sharedTier"));

        ApiModelBox restored = ApiModelBox.deserializeNBT(tag);
        Assertions.assertTrue(restored.isSharedMachineFrame());
        Assertions.assertEquals(ApiModelTypes.PoolView.EMBEDDED_PANEL, restored.getViewMode());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:mixer"), restored.getSharedMachineId());
        Assertions.assertEquals(ApiModelTypes.Voltage.HV, restored.getSharedTier());

        // Backward compatibility fallback test
        tag.remove("poolViewMode");
        tag.putBoolean("isFolded", false);
        ApiModelBox legacyRestored = ApiModelBox.deserializeNBT(tag);
        Assertions.assertEquals(ApiModelTypes.PoolView.EXPANDED_FRAME, legacyRestored.getViewMode());

        tag.putBoolean("isFolded", true);
        ApiModelBox legacyFolded = ApiModelBox.deserializeNBT(tag);
        Assertions.assertEquals(ApiModelTypes.PoolView.FOLDED_CARD, legacyFolded.getViewMode());
    }

    @Test
    public void testInlineAddRecipeDutyProvisioning() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_duty_1", "Chemical Reactor Pool", ApiModelBox.COLOR_EMERALD, 100, 100, 360, 200);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(2.0);
        graph.addFrame(frame);

        ApiModelNode r1 = ApiModelNode.create("Recipe 1", 100, 20, ApiModelTypes.Voltage.MV);
        graph.addNode(r1);
        frame.addRecipeInline(r1, graph);
        // Initially empty pool with capacity 2.0: remaining 2.0, max 1.0 assigned
        Assertions.assertEquals(1.0, r1.getMachineCount(), 0.001);

        r1.setMachineCount(0.5);

        ApiModelNode r2 = ApiModelNode.create("Recipe 2", 100, 20, ApiModelTypes.Voltage.MV);
        graph.addNode(r2);
        frame.addRecipeInline(r2, graph);
        // Remaining capacity: 2.0 - 0.5 = 1.5, max 1.0
        Assertions.assertEquals(1.0, r2.getMachineCount(), 0.001);

        ApiModelNode r3 = ApiModelNode.create("Recipe 3", 100, 20, ApiModelTypes.Voltage.MV);
        graph.addNode(r3);
        frame.addRecipeInline(r3, graph);
        // Current duty: 0.5 + 1.0 = 1.5. Remaining: 0.5
        Assertions.assertEquals(0.5, r3.getMachineCount(), 0.001);

        ApiModelNode r4 = ApiModelNode.create("Recipe 4", 100, 20, ApiModelTypes.Voltage.MV);
        graph.addNode(r4);
        frame.addRecipeInline(r4, graph);
        // Fully saturated (2.0 >= 2.0), should provision minimum 0.1
        Assertions.assertEquals(0.1, r4.getMachineCount(), 0.001);
    }

    @Test
    public void testEmbeddedLayoutAndPortHitDetection() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_layout_1", "Wiremill Pool", ApiModelBox.COLOR_BLUE, 100, 100, 360, 200);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode sub1 = ApiModelNode.create("Sub 1", 100, 20, ApiModelTypes.Voltage.LV);
        sub1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1.0));
        sub1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_single_wire"), "Copper Wire", 2.0));
        graph.addNode(sub1);
        frame.addRecipeInline(sub1, graph);

        frame.relayoutEmbeddedCards(graph);

        double[] inputAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, sub1, 0, true);
        double[] outputAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, sub1, 0, false);

        Assertions.assertTrue(inputAnchor[0] < outputAnchor[0]);
        Assertions.assertEquals(inputAnchor[1], outputAnchor[1], 0.001);

        var hitInput = ClientRenderPanel.findHoveredEmbeddedPort(graph, inputAnchor[0], inputAnchor[1]);
        Assertions.assertNotNull(hitInput);
        Assertions.assertTrue(hitInput.isInput());
        Assertions.assertEquals(0, hitInput.portIndex());
        Assertions.assertEquals(sub1.getId(), hitInput.subNode().getId());

        var hitOutput = ClientRenderPanel.findHoveredEmbeddedPort(graph, outputAnchor[0], outputAnchor[1]);
        Assertions.assertNotNull(hitOutput);
        Assertions.assertFalse(hitOutput.isInput());
        Assertions.assertEquals(0, hitOutput.portIndex());
        Assertions.assertEquals(sub1.getId(), hitOutput.subNode().getId());
    }

    @Test
    public void testWireEndpointsRoutingToEmbeddedPortAnchor() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode upstream = ApiModelNode.create("Furnace", 100, 20, ApiModelTypes.Voltage.LV);
        upstream.setPos(0, 0);
        upstream.setCardWidth(180);
        upstream.setCardHeight(160);
        upstream.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1.0));
        graph.addNode(upstream);

        ApiModelBox frame = new ApiModelBox("sp_wire_1", "Wiremill Pool", ApiModelBox.COLOR_BLUE, 300, 100, 360, 200);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode sub = ApiModelNode.create("Sub Wire", 100, 20, ApiModelTypes.Voltage.LV);
        sub.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1.0));
        graph.addNode(sub);
        frame.addRecipeInline(sub, graph);

        frame.relayoutEmbeddedCards(graph);

        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(upstream.getId(), 0, sub.getId(), 0);
        graph.addConnection(upstream.getId(), 0, sub.getId(), 0);

        Assertions.assertTrue(graph.isNodeInEmbeddedPanel(sub.getId()));

        double[] subAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, sub, 0, true);
        ClientRender.Wires.ResolvedWireEndpoints endpoints = ClientRender.Wires.resolveWireEndpointsForWidgets(graph, n -> null, edge);

        Assertions.assertNotNull(endpoints);
        Assertions.assertEquals((float) subAnchor[0], endpoints.x2(), 0.001f);
        Assertions.assertEquals((float) subAnchor[1], endpoints.y2(), 0.001f);
    }

    @Test
    public void testResolvePortAnchorForEmbeddedPanelAndFoldedFrame() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelBox frame = new ApiModelBox("sp_anchor_test", "Wiremill Pool", ApiModelBox.COLOR_BLUE, 300, 100, 360, 200);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode sub = ApiModelNode.create("Sub Wire", 100, 20, ApiModelTypes.Voltage.LV);
        sub.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1.0));
        sub.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_wire"), "Copper Wire", 2.0));
        graph.addNode(sub);
        frame.addRecipeInline(sub, graph);
        frame.relayoutEmbeddedCards(graph);

        double[] expectedInAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, sub, 0, true);
        double[] expectedOutAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, sub, 0, false);

        ClientRender.Wires.PortAnchor inAnchor = ClientRender.Wires.resolvePortAnchor(graph, n -> null, sub, 0, true);
        ClientRender.Wires.PortAnchor outAnchor = ClientRender.Wires.resolvePortAnchor(graph, n -> null, sub, 0, false);

        Assertions.assertEquals((float) expectedInAnchor[0], inAnchor.x(), 0.001f);
        Assertions.assertEquals((float) expectedInAnchor[1], inAnchor.y(), 0.001f);
        Assertions.assertEquals(-1.0f, inAnchor.dirX(), 0.001f);

        Assertions.assertEquals((float) expectedOutAnchor[0], outAnchor.x(), 0.001f);
        Assertions.assertEquals((float) expectedOutAnchor[1], outAnchor.y(), 0.001f);
        Assertions.assertEquals(1.0f, outAnchor.dirX(), 0.001f);

        frame.setViewMode(ApiModelTypes.PoolView.FOLDED_CARD, graph);
        ClientRender.Wires.PortAnchor foldedOutAnchor = ClientRender.Wires.resolvePortAnchor(graph, n -> null, sub, 0, false);
        Assertions.assertEquals((float) (frame.getPosX() + frame.getWidth() - 5.0), foldedOutAnchor.x(), 0.001f);
        Assertions.assertEquals(1.0f, foldedOutAnchor.dirX(), 0.001f);
    }

    @Test
    public void testExpandedToEmbeddedAndFoldedStateMachineTransitions() {
        ApiModelBox frame = new ApiModelBox("sp_sm_trans", "Centrifuge Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);
        ApiModelGraph graph = new ApiModelGraph();
        graph.addFrame(frame);

        frame.setViewMode(ApiModelTypes.PoolView.EXPANDED_FRAME, graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.EXPANDED_FRAME, frame.getViewMode());

        ApiModelTypes.PoolView target1 = (frame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL) ? ApiModelTypes.PoolView.FOLDED_CARD : ApiModelTypes.PoolView.EMBEDDED_PANEL;
        frame.setViewMode(target1, graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.EMBEDDED_PANEL, frame.getViewMode());

        ApiModelTypes.PoolView target2 = (frame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL) ? ApiModelTypes.PoolView.FOLDED_CARD : ApiModelTypes.PoolView.EMBEDDED_PANEL;
        frame.setViewMode(target2, graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.FOLDED_CARD, frame.getViewMode());

        ApiModelTypes.PoolView target3 = (frame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL) ? ApiModelTypes.PoolView.FOLDED_CARD : ApiModelTypes.PoolView.EMBEDDED_PANEL;
        frame.setViewMode(target3, graph);
        Assertions.assertEquals(ApiModelTypes.PoolView.EMBEDDED_PANEL, frame.getViewMode());
    }

    @Test
    public void testAddAndRemoveRecipeToSharedFrameCommandUndoRedo() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_cmd_add_rem", "Electrolyzer Pool", ApiModelBox.COLOR_AMBER, 100, 100, 360, 220);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(2.0);
        graph.addFrame(frame);

        ApiModelNode subNode = ApiModelNode.create("Electrolyze Water", 100, 20, ApiModelTypes.Voltage.LV);
        subNode.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));
        subNode.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0));
        subNode.setMachineCount(0.35);

        ApiHistoryCommands.AddRecipeToSharedFrame addCmd = new ApiHistoryCommands.AddRecipeToSharedFrame(frame.getId(), subNode, 0.35, "Add Electrolyze Water");
        addCmd.redo(graph);

        Assertions.assertTrue(frame.containsNode(subNode.getId()));
        Assertions.assertEquals(0.35, subNode.getMachineCount(), 0.001);

        ApiModelNode upstream = ApiModelNode.create("Pump", 50, 10, ApiModelTypes.Voltage.LV);
        upstream.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));
        graph.addNode(upstream);

        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(upstream.getId(), 0, subNode.getId(), 0);
        graph.addConnection(edge);
        Assertions.assertEquals(1, graph.getConnections().size());

        ApiHistoryCommands.RemoveRecipeFromSharedFrame remCmd = new ApiHistoryCommands.RemoveRecipeFromSharedFrame(
                frame.getId(), subNode, List.of(edge), "Remove Electrolyze Water"
        );
        remCmd.redo(graph);

        Assertions.assertFalse(frame.containsNode(subNode.getId()));
        Assertions.assertNull(graph.findNodeById(subNode.getId()));
        Assertions.assertEquals(0, graph.getConnections().size());

        remCmd.undo(graph);
        Assertions.assertTrue(frame.containsNode(subNode.getId()));
        Assertions.assertNotNull(graph.findNodeById(subNode.getId()));
        Assertions.assertEquals(0.35, subNode.getMachineCount(), 0.001);
        Assertions.assertEquals(1, graph.getConnections().size());

        addCmd.undo(graph);
        Assertions.assertFalse(frame.containsNode(subNode.getId()));
        Assertions.assertNull(graph.findNodeById(subNode.getId()));
    }

    @Test
    public void testEmbeddedNodeIsolationFromSelectionModel() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode standalone = ApiModelNode.create("Standalone Furnace", 100, 20, ApiModelTypes.Voltage.LV);
        graph.addNode(standalone);

        ApiModelBox frame = new ApiModelBox("sp_iso_frame", "Chemical Pool", ApiModelBox.COLOR_PURPLE, 200, 200, 360, 220);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode enclosed = ApiModelNode.create("Enclosed Reactor", 100, 20, ApiModelTypes.Voltage.MV);
        graph.addNode(enclosed);
        frame.addRecipeInline(enclosed, graph);

        Assertions.assertTrue(graph.isNodeInEmbeddedPanel(enclosed.getId()));
        Assertions.assertTrue(graph.isNodeInFoldedOrEmbeddedFrame(enclosed.getId()));
        Assertions.assertFalse(graph.isNodeInFoldedOrEmbeddedFrame(standalone.getId()));

        ClientGuiSelection selectionModel = new ClientGuiSelection();
        ClientGui.ScreenContext mockContext = (ClientGui.ScreenContext) Proxy.newProxyInstance(
                ClientGui.ScreenContext.class.getClassLoader(),
                new Class<?>[]{ClientGui.ScreenContext.class},
                (proxy, method, args) -> "getGraph".equals(method.getName()) ? graph : null
        );

        selectionModel.selectAll(mockContext);
        Assertions.assertTrue(selectionModel.isNodeSelected(standalone.getId()));
        Assertions.assertFalse(selectionModel.isNodeSelected(enclosed.getId()));
        Assertions.assertTrue(selectionModel.isFrameSelected(frame.getId()));
    }

    @Test
    public void testEmbeddedPanelCapacityScaling() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_scale_test", "Mixer Pool", ApiModelBox.COLOR_EMERALD, 50, 50, 360, 200);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(2.0);
        graph.addFrame(frame);

        ApiModelNode r1 = ApiModelNode.create("Recipe 1", 100, 20, ApiModelTypes.Voltage.MV);
        ApiModelNode r2 = ApiModelNode.create("Recipe 2", 100, 20, ApiModelTypes.Voltage.MV);
        graph.addNode(r1);
        graph.addNode(r2);
        frame.addRecipeInline(r1, graph);
        frame.addRecipeInline(r2, graph);

        r1.setMachineCount(0.5);
        r2.setMachineCount(0.5);
        Assertions.assertEquals(1.0, frame.computeTotalMachineDuty(graph), 0.001);

        double oldCap = frame.getTargetPoolCapacity();
        double newCap = 4.0;
        frame.setTargetPoolCapacity(newCap);
        double factor = newCap / oldCap;
        frame.scaleEnclosedNodes(graph, factor);

        Assertions.assertEquals(1.0, r1.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, r2.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, frame.computeTotalMachineDuty(graph), 0.001);
        Assertions.assertEquals(4.0, frame.getTargetPoolCapacity(), 0.001);
    }

    @Test
    public void testSharedFrameRecipeCategorySynchronizationAndNbt() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_sync_cat", "Cutter Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 200);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        Assertions.assertNull(frame.getSharedRecipeCategoryId());

        ApiModelNode cutterNode = ApiModelNode.create("Bolt Recipe", 100, 20, ApiModelTypes.Voltage.MV);
        cutterNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:cutter"));
        cutterNode.setMachineIcon(ResourceLocation.tryParse("gtceu:mv_cutter"));
        graph.addNode(cutterNode);

        frame.addRecipeInline(cutterNode, graph);

        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:cutter"), frame.getSharedRecipeCategoryId());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:mv_cutter"), frame.getSharedMachineId());
        Assertions.assertEquals(ApiModelTypes.Voltage.MV, frame.getSharedTier());

        CompoundTag tag = frame.serializeNBT();
        Assertions.assertEquals("gtceu:cutter", tag.getString("sharedRecipeCategoryId"));
        Assertions.assertEquals("gtceu:mv_cutter", tag.getString("sharedMachineId"));

        ApiModelBox restored = ApiModelBox.deserializeNBT(tag);
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:cutter"), restored.getSharedRecipeCategoryId());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:mv_cutter"), restored.getSharedMachineId());

        ApiModelNode newMaster = ApiModelNode.create("Laser Cutter Recipe", 200, 40, ApiModelTypes.Voltage.HV);
        newMaster.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:laser_cutter"));
        newMaster.setMachineIcon(ResourceLocation.tryParse("gtceu:hv_laser_cutter"));
        graph.addNode(newMaster);
        frame.syncHardwareConfig(newMaster, graph);

        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:laser_cutter"), frame.getSharedRecipeCategoryId());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:hv_laser_cutter"), frame.getSharedMachineId());
        Assertions.assertEquals(ApiModelTypes.Voltage.HV, frame.getSharedTier());
    }

    @Test
    public void testSharedFrameCategoryResolutionForRecipeSearch() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_search_prefill", "Advanced Cutter Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 200);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode subNode = ApiModelNode.create("Cutter Sub", 100, 20, ApiModelTypes.Voltage.MV);
        subNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:cutter"));
        subNode.setMachineIcon(ResourceLocation.tryParse("gtceu:mv_cutter"));
        graph.addNode(subNode);
        frame.addRecipeInline(subNode, graph);

        ResourceLocation resolvedCat = frame.getSharedRecipeCategoryId(graph);
        ResourceLocation resolvedIcon = frame.getSharedMachineIcon(graph);

        Assertions.assertNotNull(resolvedCat);
        Assertions.assertEquals("cutter", resolvedCat.getPath());
        Assertions.assertEquals("mv_cutter", resolvedIcon.getPath());

        String categoryPrefill = "[" + resolvedCat.getPath() + "] ";
        Assertions.assertEquals("[cutter] ", categoryPrefill);

        var parsedCatQuery = com.gtceu.calcboard.ClientSearch.parseQuery(categoryPrefill.trim());
        var parsedIconQuery = com.gtceu.calcboard.ClientSearch.parseQuery("[" + resolvedIcon.getPath() + "]");

        com.gtceu.calcboard.ApiModelRecipe.Searchable sampleRecipe = new com.gtceu.calcboard.ApiModelRecipe.Searchable(
                "dummy",
                ResourceLocation.tryParse("gtceu:cut_bolt"),
                "Cut Bolt",
                "gtceu",
                "gtceu:cutter",
                "Cutter",
                "rod",
                "bolt",
                null,
                null,
                new String[]{"Iron Rod"},
                new String[]{"Iron Bolt"},
                true
        );

        Assertions.assertTrue(com.gtceu.calcboard.ClientSearch.matches(sampleRecipe, parsedCatQuery));
        Assertions.assertFalse(com.gtceu.calcboard.ClientSearch.matches(sampleRecipe, parsedIconQuery));
    }

    @Test
    public void testEmbeddedPanelResizeDirectionAndAction() {
        ApiModelBox frame = new ApiModelBox("sp_resize_test", "Cutter Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 200);
        frame.setSharedMachineFrame(true);

        Assertions.assertEquals(ApiModelTypes.PoolView.EMBEDDED_PANEL, frame.getViewMode());

        // Test right edge resize hover
        var eastDir = com.gtceu.calcboard.ClientRenderBox.getResizeDirection(frame, 460.0, 150.0);
        Assertions.assertEquals(com.gtceu.calcboard.ClientRenderBox.ResizeDirection.EAST, eastDir);

        // Test south-east corner resize hover
        var seDir = com.gtceu.calcboard.ClientRenderBox.getResizeDirection(frame, 460.0, 300.0);
        Assertions.assertEquals(com.gtceu.calcboard.ClientRenderBox.ResizeDirection.SOUTH_EAST, seDir);

        // Test getClickedAction returns RESIZE
        var action = com.gtceu.calcboard.ClientRenderBox.getClickedAction(frame, 460.0, 150.0);
        Assertions.assertEquals(com.gtceu.calcboard.ClientRenderBox.FrameAction.RESIZE, action);

        // Folded card must NOT allow resize
        frame.setViewMode(ApiModelTypes.PoolView.FOLDED_CARD);
        var foldedDir = com.gtceu.calcboard.ClientRenderBox.getResizeDirection(frame, 460.0, 150.0);
        Assertions.assertEquals(com.gtceu.calcboard.ClientRenderBox.ResizeDirection.NONE, foldedDir);
    }

    @Test
    public void testEmbeddedPanelHeightPreservationAndExpansion() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_height_test", "LCR Pool", ApiModelBox.COLOR_EMERALD, 100, 100, 360, 80);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode r1 = ApiModelNode.create("Recipe 1", 100, 20, ApiModelTypes.Voltage.HV);
        r1.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));
        r1.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0));
        graph.addNode(r1);
        frame.addRecipeInline(r1, graph);

        frame.relayoutEmbeddedCards(graph);
        double minH = frame.computeMinEmbeddedHeight(graph);
        Assertions.assertEquals(minH, frame.getHeight(), 0.001);

        // User resizes frame height larger
        frame.setHeight(minH + 100.0);
        frame.relayoutEmbeddedCards(graph);
        Assertions.assertEquals(minH + 100.0, frame.getHeight(), 0.001);

        // autoFit resets height back to minRequired
        boolean fitted = frame.autoFit(graph, ApiModelBox.DEFAULT_PADDING);
        Assertions.assertTrue(fitted);
        Assertions.assertEquals(minH, frame.getHeight(), 0.001);
    }

    @Test
    public void testContextualWireLinkingToSharedFrameSubNode() {
        com.gtceu.calcboard.ApiStorage.getInstance().resetToDefault();
        ApiModelGraph graph = com.gtceu.calcboard.ApiStorage.getInstance().getActiveGraph();

        ApiModelNode srcNode = ApiModelNode.create("Distillation Tower", 100, 20, ApiModelTypes.Voltage.HV);
        srcNode.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:heavy_oil"), "Heavy Oil", 480.0));
        graph.addNode(srcNode);

        ApiModelBox frame = new ApiModelBox("sp_wire_drop", "LCR Pool", ApiModelBox.COLOR_EMERALD, 300, 100, 360, 200);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode lcrSub = ApiModelNode.create("Heavy Oil Cracking", 100, 20, ApiModelTypes.Voltage.HV);
        lcrSub.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:heavy_oil"), "Heavy Oil", 120.0));
        lcrSub.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:cracked_heavy_oil"), "Cracked Heavy Oil", 100.0));
        graph.addNode(lcrSub);
        frame.addRecipeInline(lcrSub, graph);

        // Contextual wire target from srcNode output port 0
        com.gtceu.calcboard.ClientSearchDialog.ContextualWireTarget target =
                new com.gtceu.calcboard.ClientSearchDialog.ContextualWireTarget(
                        srcNode, 0, false, srcNode.getOutputs().get(0), 300, 150, false
                );

        ClientGuiScreen screen = new ClientGuiScreen();
        com.gtceu.calcboard.ClientSearchDialog.Spawner.linkContextualWire(screen, target, lcrSub);

        boolean connected = graph.getConnections().stream().anyMatch(e ->
                e.fromNodeId().equals(srcNode.getId()) && e.outputIndex() == 0 &&
                e.toNodeId().equals(lcrSub.getId()) && e.inputIndex() == 0
        );
        Assertions.assertTrue(connected);
    }

    @Test
    public void testSinglePortDropOnSharedFrameAutoConnectsToExistingSubNode() {
        ApiStorage.getInstance().resetToDefault();
        ApiModelGraph graph = ApiStorage.getInstance().getActiveGraph();

        ApiModelNode srcNode = ApiModelNode.create("Distillation Tower", 100, 20, ApiModelTypes.Voltage.HV);
        srcNode.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:heavy_oil"), "Heavy Oil", 100.0));
        graph.addNode(srcNode);

        ApiModelBox frame = new ApiModelBox("sp_auto_conn", "LCR Pool", ApiModelBox.COLOR_EMERALD, 300, 100, 360, 200);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode lcrSub = ApiModelNode.create("Heavy Oil Cracking", 100, 20, ApiModelTypes.Voltage.HV);
        lcrSub.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:heavy_oil"), "Heavy Oil", 120.0));
        lcrSub.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:cracked_heavy_oil"), "Cracked Heavy Oil", 100.0));
        graph.addNode(lcrSub);
        frame.addRecipeInline(lcrSub, graph);

        ClientGuiScreen screen = new ClientGuiScreen();

        ClientGui.PortRef portRef = new ClientGui.PortRef(srcNode.getId(), false, 0);
        boolean handled = ClientGuiWires.Bundle.handleBundleConnectToFrame(frame, Set.of(portRef), screen);
        Assertions.assertTrue(handled);

        boolean connected = graph.getConnections().stream().anyMatch(e ->
                e.fromNodeId().equals(srcNode.getId()) && e.outputIndex() == 0 &&
                e.toNodeId().equals(lcrSub.getId()) && e.inputIndex() == 0
        );
        Assertions.assertTrue(connected);
    }

    @Test
    public void testEmbeddedPortTooltipRateRespectsTimeUnit() {
        ApiStorage.getInstance().resetToDefault();
        ApiModelNode node = ApiModelNode.create("Centrifuge", 20, 100, ApiModelTypes.Voltage.LV);
        node.setMachineCount(1.0);
        ApiModelRecipe.Stack out = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_blue_topaz_ore"), "Crushed Blue Topaz Ore", 1.0);
        node.getOutputs().add(out);

        double rate = node.getOutputSlotRate(0, true);
        Assertions.assertEquals(1.0, rate, 0.001);

        ApiStorage.getInstance().setTimeUnit(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_SECOND);
        Assertions.assertEquals("1/s", ClientGuiFormat.formatRate(rate, out));

        ApiStorage.getInstance().setTimeUnit(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_MINUTE);
        Assertions.assertEquals("60/min", ClientGuiFormat.formatRate(rate, out));

        ApiStorage.getInstance().setTimeUnit(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_TICK);
        Assertions.assertEquals("0.05/t", ClientGuiFormat.formatRate(rate, out));

        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    public void testSharedPoolFlipLayoutAndAnchors() {
        ApiStorage.getInstance().resetToDefault();
        ApiModelGraph graph = ApiStorage.getInstance().getActiveGraph();

        ApiModelBox frame = new ApiModelBox("sp_flip_test", "Centrifuge Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode subNode = ApiModelNode.create("Centrifuge Sub", 20, 100, ApiModelTypes.Voltage.LV);
        subNode.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1.0));
        subNode.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        graph.addNode(subNode);
        frame.addRecipeInline(subNode, graph);

        Assertions.assertFalse(frame.isFlipped());

        double[] normalInAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, subNode, 0, true);
        double[] normalOutAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, subNode, 0, false);
        Assertions.assertTrue(normalInAnchor[0] < normalOutAnchor[0]);

        frame.setFlipped(true);
        Assertions.assertTrue(frame.isFlipped());

        double[] flippedInAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, subNode, 0, true);
        double[] flippedOutAnchor = ClientRenderPanel.getEmbeddedPortAnchor(frame, subNode, 0, false);
        Assertions.assertTrue(flippedInAnchor[0] > flippedOutAnchor[0]);

        var inAnchor = ClientRender.Wires.resolvePortAnchor(graph, null, subNode, 0, true);
        var outAnchor = ClientRender.Wires.resolvePortAnchor(graph, null, subNode, 0, false);
        Assertions.assertEquals(1.0f, inAnchor.dirX(), 0.001f);
        Assertions.assertEquals(-1.0f, outAnchor.dirX(), 0.001f);

        CompoundTag tag = frame.serializeNBT();
        Assertions.assertTrue(tag.getBoolean("isFlipped"));

        ApiModelBox restored = ApiModelBox.deserializeNBT(tag);
        Assertions.assertTrue(restored.isFlipped());
    }

    @Test
    public void testFlipFrameCommandUndoRedo() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_cmd_flip", "Centrifuge Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode subNode = ApiModelNode.create("Sub 1", 20, 100, ApiModelTypes.Voltage.LV);
        graph.addNode(subNode);
        frame.addRecipeInline(subNode, graph);

        Assertions.assertFalse(frame.isFlipped());
        Assertions.assertFalse(subNode.isFlipped());

        com.gtceu.calcboard.ApiHistoryCommands.FlipFrame cmd =
                new com.gtceu.calcboard.ApiHistoryCommands.FlipFrame(frame.getId(), false, true);

        cmd.redo(graph);
        Assertions.assertTrue(frame.isFlipped());
        Assertions.assertTrue(subNode.isFlipped());

        cmd.undo(graph);
        Assertions.assertFalse(frame.isFlipped());
        Assertions.assertFalse(subNode.isFlipped());
    }

    @Test
    public void testSharedPoolDemandSyncWithExternalConsumers() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_demand", "Large Cutter Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode sub1 = ApiModelNode.create("Cutting Titanium", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        ApiModelRecipe.Stack titOre = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:titanium_rod"), "Titanium Rod", 1);
        sub1.getOutputs().add(titOre);
        sub1.setMachineCount(1.0);
        graph.addNode(sub1);
        frame.addRecipeInline(sub1, graph);

        ApiModelNode sub2 = ApiModelNode.create("Cutting Tungstensteel", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        ApiModelRecipe.Stack tsOre = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:tungstensteel_rod"), "Tungstensteel Rod", 1);
        sub2.getOutputs().add(tsOre);
        sub2.setMachineCount(1.0);
        graph.addNode(sub2);
        frame.addRecipeInline(sub2, graph);

        ApiModelNode c1 = ApiModelNode.create("Assembler 1", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        c1.getInputs().add(titOre);
        c1.setMachineCount(0.1);
        graph.addNode(c1);

        ApiModelNode c2 = ApiModelNode.create("Assembler 2", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        c2.getInputs().add(tsOre);
        c2.setMachineCount(0.2);
        graph.addNode(c2);

        graph.addConnection(sub1.getId(), 0, c1.getId(), 0);
        graph.addConnection(sub2.getId(), 0, c2.getId(), 0);

        int changed = ApiSolver.syncSharedPoolToDemand(graph, frame);
        Assertions.assertEquals(2, changed);
        Assertions.assertEquals(0.1, sub1.getMachineCount(), 0.001);
        Assertions.assertEquals(0.2, sub2.getMachineCount(), 0.001);
        Assertions.assertEquals(0.3, frame.computeTotalMachineDuty(graph), 0.001);
    }

    @Test
    public void testSharedPoolDemandSyncWithMultipleConsumersOnSamePort() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_multi_c", "Cutter Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode sub1 = ApiModelNode.create("Cutting Titanium", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        ApiModelRecipe.Stack titOre = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:titanium_rod"), "Titanium Rod", 1);
        sub1.getOutputs().add(titOre);
        sub1.setMachineCount(1.0);
        graph.addNode(sub1);
        frame.addRecipeInline(sub1, graph);

        ApiModelNode c1 = ApiModelNode.create("Consumer 1", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        c1.getInputs().add(titOre);
        c1.setMachineCount(0.1);
        graph.addNode(c1);

        ApiModelNode c2 = ApiModelNode.create("Consumer 2", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        c2.getInputs().add(titOre);
        c2.setMachineCount(0.2);
        graph.addNode(c2);

        graph.addConnection(sub1.getId(), 0, c1.getId(), 0);
        graph.addConnection(sub1.getId(), 0, c2.getId(), 0);

        int changed = ApiSolver.syncSharedPoolToDemand(graph, frame);
        Assertions.assertEquals(1, changed);
        Assertions.assertEquals(0.3, sub1.getMachineCount(), 0.001);
    }

    @Test
    public void testSharedPoolDemandSyncWithExternalProducer() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_producer", "Waste Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode sub1 = ApiModelNode.create("Waste Burner", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        ApiModelRecipe.Stack waste = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:waste"), "Waste", 1);
        sub1.getInputs().add(waste);
        sub1.setMachineCount(1.0);
        graph.addNode(sub1);
        frame.addRecipeInline(sub1, graph);

        ApiModelNode prod = ApiModelNode.create("Producer", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        prod.getOutputs().add(waste);
        prod.setMachineCount(0.25);
        graph.addNode(prod);

        graph.addConnection(prod.getId(), 0, sub1.getId(), 0);

        int changed = ApiSolver.syncSharedPoolToDemand(graph, frame);
        Assertions.assertEquals(1, changed);
        Assertions.assertEquals(0.25, sub1.getMachineCount(), 0.001);
    }

    @Test
    public void testSharedPoolDemandSyncNoConnections() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_isolated", "Isolated Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiModelNode sub1 = ApiModelNode.create("Sub 1", 20.0, 10.0, ApiModelTypes.Voltage.HV);
        sub1.setMachineCount(1.0);
        graph.addNode(sub1);
        frame.addRecipeInline(sub1, graph);

        int changed = ApiSolver.syncSharedPoolToDemand(graph, frame);
        Assertions.assertEquals(0, changed);
        Assertions.assertEquals(1.0, sub1.getMachineCount(), 0.001);
    }

    @Test
    public void testEmbeddedPanelSyncButtonHitDetection() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("sp_hit", "Hit Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 240);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        double sumY = frame.getPosY() + ApiModelBox.HEADER_HEIGHT;
        Assertions.assertFalse(ClientRenderPanel.isMouseOverSyncButton(frame, graph, null, 100, sumY - 10));

        double countMinusX = frame.getPosX() + 40;
        double countBoxX = countMinusX + 16;
        String countText = String.format(java.util.Locale.ROOT, "%.2f", frame.getTargetPoolCapacity());
        double countBoxW = Math.max(30, countText.length() * 6 + 6);
        double countPlusX = countBoxX + countBoxW + 2;
        double dutyX = countPlusX + 54;
        String dutyStr = String.format(java.util.Locale.ROOT, "%.1f%% (%dx)", frame.computeTotalMachineDuty(graph) * 100.0, frame.computeRequiredMachines(graph));
        double syncBtnX = dutyX + dutyStr.length() * 6 + 6;

        Assertions.assertTrue(ClientRenderPanel.isMouseOverSyncButton(frame, graph, null, syncBtnX + 2, sumY + 5));
        Assertions.assertFalse(ClientRenderPanel.isMouseOverSyncButton(frame, graph, null, syncBtnX - 10, sumY + 5));
    }
}
