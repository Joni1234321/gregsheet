package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

public class CanvasGroupFrameTest {

    @Test
    public void testFrameCreationAndPalette() {
        ApiModelBox frame = new ApiModelBox("f1", "Smelting Area", ApiModelBox.COLOR_BLUE, 50, 60, 300, 200);
        Assertions.assertEquals("f1", frame.getId());
        Assertions.assertEquals("Smelting Area", frame.getTitle());
        Assertions.assertEquals(ApiModelBox.COLOR_BLUE, frame.getColor());
        Assertions.assertEquals(50, frame.getPosX(), 0.001);
        Assertions.assertEquals(60, frame.getPosY(), 0.001);
        Assertions.assertEquals(300, frame.getWidth(), 0.001);
        Assertions.assertEquals(200, frame.getHeight(), 0.001);

        frame.cycleColor();
        Assertions.assertEquals(ApiModelBox.COLOR_EMERALD, frame.getColor());

        frame.setNote("Keep oxygen supply above 1000L");
        Assertions.assertEquals("Keep oxygen supply above 1000L", frame.getNote());
    }

    @Test
    public void testFrameCreationFromNodes() {
        ApiModelNode n1 = ApiModelNode.create("Arc Furnace", 100, 30, ApiModelTypes.Voltage.LV);
        n1.setPos(100, 100);
        n1.setCardWidth(200);
        n1.setCardHeight(150);

        ApiModelNode n2 = ApiModelNode.create("Macerator", 100, 30, ApiModelTypes.Voltage.LV);
        n2.setPos(400, 200);
        n2.setCardWidth(200);
        n2.setCardHeight(150);

        ApiModelBox frame = ApiModelBox.createFromNodes("Ore Processing", List.of(n1, n2), ApiModelBox.COLOR_AMBER);
        Assertions.assertEquals("Ore Processing", frame.getTitle());
        Assertions.assertEquals(2, frame.getContainedNodeIds().size());
        Assertions.assertTrue(frame.getContainedNodeIds().contains(n1.getId()));
        Assertions.assertTrue(frame.getContainedNodeIds().contains(n2.getId()));

        // minX = 100 - 24 = 76, minY = 100 - 24 - 24(HEADER_HEIGHT) = 52
        Assertions.assertEquals(76, frame.getPosX(), 0.001);
        Assertions.assertEquals(52, frame.getPosY(), 0.001);
    }

    @Test
    public void testFlowGraphFrameNbtSerialization() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode n1 = ApiModelNode.create("Chemical Reactor", 100, 120, ApiModelTypes.Voltage.MV);
        n1.setPos(50, 50);
        graph.addNode(n1);

        ApiModelBox frame = new ApiModelBox("f1", "Petrochem Line", ApiModelBox.COLOR_EMERALD, 40, 40, 350, 250);
        frame.setNote("Warning: high ethylene throughput");
        frame.getContainedNodeIds().add(n1.getId());
        graph.addFrame(frame);

        CompoundTag tag = graph.serializeNBT();
        ApiModelGraph restored = ApiModelGraph.deserializeNBT(tag);

        Assertions.assertEquals(1, restored.getFrames().size());
        ApiModelBox restoredFrame = restored.getFrames().get(0);
        Assertions.assertEquals("f1", restoredFrame.getId());
        Assertions.assertEquals("Petrochem Line", restoredFrame.getTitle());
        Assertions.assertEquals(ApiModelBox.COLOR_EMERALD, restoredFrame.getColor());
        Assertions.assertEquals("Warning: high ethylene throughput", restoredFrame.getNote());
        Assertions.assertTrue(restoredFrame.getContainedNodeIds().contains(n1.getId()));
    }

    @Test
    public void testModuleGroupingPreservesFramesAndNNWiring() {
        ApiModelGraph graph = new ApiModelGraph();

        // 1. External Source: Produces Iron
        ApiModelNode extSource = ApiModelNode.create("Miner", 100, 30, ApiModelTypes.Voltage.LV);
        extSource.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1.0));
        graph.addNode(extSource);

        // 2. Internal Node 1 (Macerator)
        ApiModelNode internal1 = ApiModelNode.create("Macerator", 100, 30, ApiModelTypes.Voltage.LV);
        internal1.setPos(200, 100);
        internal1.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1.0));
        internal1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 2.0));
        graph.addNode(internal1);

        // 3. Internal Node 2 (Furnace)
        ApiModelNode internal2 = ApiModelNode.create("Furnace", 100, 30, ApiModelTypes.Voltage.LV);
        internal2.setPos(500, 100);
        internal2.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 2.0));
        internal2.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 2.0));
        graph.addNode(internal2);

        // 4. External Sink
        ApiModelNode extSink = ApiModelNode.create("Assembler", 100, 30, ApiModelTypes.Voltage.LV);
        extSink.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 2.0));
        graph.addNode(extSink);

        // Connections: extSource -> internal1 -> internal2 -> extSink
        graph.addConnection(extSource.getId(), 0, internal1.getId(), 0);
        graph.addConnection(internal1.getId(), 0, internal2.getId(), 0);
        graph.addConnection(internal2.getId(), 0, extSink.getId(), 0);

        // Add a Frame around internal1 and internal2
        ApiModelBox frame = ApiModelBox.createFromNodes("Inner Refinement", List.of(internal1, internal2), ApiModelBox.COLOR_CYAN);
        graph.addFrame(frame);

        // Group internal1 and internal2 into Module
        ApiModelNode module = graph.groupIntoModule(Set.of(internal1.getId(), internal2.getId()), "Iron Processing Unit");
        Assertions.assertNotNull(module);
        Assertions.assertTrue(module.isModule());

        // Verify that the frame was preserved in module's subGraph
        Assertions.assertEquals(0, graph.getFrames().size());
        Assertions.assertNotNull(module.getSubGraph());
        Assertions.assertEquals(1, module.getSubGraph().getFrames().size());
        Assertions.assertEquals("Inner Refinement", module.getSubGraph().getFrames().get(0).getTitle());

        // Verify module external connections: extSource -> module -> extSink
        Assertions.assertEquals(2, graph.getConnections().size());

        // Now Expand the Module
        boolean expanded = graph.expandModule(module);
        Assertions.assertTrue(expanded);

        // Verify that the frame is restored to the outer graph
        Assertions.assertEquals(1, graph.getFrames().size());
        Assertions.assertEquals("Inner Refinement", graph.getFrames().get(0).getTitle());

        // Verify that the original N:N connections are fully restored!
        Assertions.assertEquals(3, graph.getConnections().size());

        ApiModelGraph.ConnectionEdge wire1 = graph.getConnections().stream()
            .filter(c -> c.fromNodeId().equals(extSource.getId()))
            .findFirst().orElse(null);
        Assertions.assertNotNull(wire1);
        Assertions.assertEquals(internal1.getId(), wire1.toNodeId());

        ApiModelGraph.ConnectionEdge wire2 = graph.getConnections().stream()
            .filter(c -> c.fromNodeId().equals(internal1.getId()))
            .findFirst().orElse(null);
        Assertions.assertNotNull(wire2);
        Assertions.assertEquals(internal2.getId(), wire2.toNodeId());

        ApiModelGraph.ConnectionEdge wire3 = graph.getConnections().stream()
            .filter(c -> c.fromNodeId().equals(internal2.getId()))
            .findFirst().orElse(null);
        Assertions.assertNotNull(wire3);
        Assertions.assertEquals(extSink.getId(), wire3.toNodeId());
    }

    @Test
    public void testNestedFrameCollapsePreservesOuterFrame() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode n1 = ApiModelNode.create("Boiler", 20, 0, ApiModelTypes.Voltage.LV);
        n1.setPos(100, 100);
        graph.addNode(n1);

        ApiModelNode n2 = ApiModelNode.create("Turbine", 20, 32, ApiModelTypes.Voltage.LV);
        n2.setPos(300, 100);
        graph.addNode(n2);

        // Inner Frame around n1 and n2
        ApiModelBox innerFrame = new ApiModelBox("inner", "Inner Frame", ApiModelBox.COLOR_BLUE, 80, 80, 450, 200);
        innerFrame.getContainedNodeIds().addAll(List.of(n1.getId(), n2.getId()));
        graph.addFrame(innerFrame);

        // Outer Frame enclosing innerFrame and larger space
        ApiModelBox outerFrame = new ApiModelBox("outer", "Outer Frame", ApiModelBox.COLOR_PURPLE, 20, 20, 700, 400);
        outerFrame.getContainedNodeIds().addAll(List.of(n1.getId(), n2.getId()));
        graph.addFrame(outerFrame);

        Assertions.assertEquals(2, graph.getFrames().size());

        // Collapse specifically the inner frame
        ApiModelNode module = ApiSolverModules.groupIntoModule(graph, Set.of(n1.getId(), n2.getId()), "Inner Frame", innerFrame);
        Assertions.assertNotNull(module);
        Assertions.assertTrue(module.isModule());

        // Outer frame MUST remain on the main graph
        Assertions.assertEquals(1, graph.getFrames().size());
        Assertions.assertEquals("outer", graph.getFrames().get(0).getId());
        Assertions.assertEquals("Outer Frame", graph.getFrames().get(0).getTitle());

        // Inner frame MUST be captured into subGraph
        Assertions.assertNotNull(module.getSubGraph());
        Assertions.assertEquals(1, module.getSubGraph().getFrames().size());
        Assertions.assertEquals("inner", module.getSubGraph().getFrames().get(0).getId());
        Assertions.assertEquals("Inner Frame", module.getSubGraph().getFrames().get(0).getTitle());
    }

    @Test
    public void testMultiEdgeResizeGeometry() {
        ApiModelBox frame = new ApiModelBox("f1", "Resize Test", ApiModelBox.COLOR_BLUE, 100, 100, 300, 200);

        // 1. Expand West (Left): drag deltaX = -50 (moves left to posX = 50, width = 350)
        double origX = frame.getPosX();
        double origW = frame.getWidth();
        double deltaX = -50;
        double clampedDeltaX = Math.min(deltaX, origW - ApiModelBox.MIN_WIDTH);
        frame.setPosX(origX + clampedDeltaX);
        frame.setWidth(origW - clampedDeltaX);

        Assertions.assertEquals(50, frame.getPosX(), 0.001);
        Assertions.assertEquals(350, frame.getWidth(), 0.001);

        // 2. Expand North (Top): drag deltaY = -40 (moves up to posY = 60, height = 240)
        double origY = frame.getPosY();
        double origH = frame.getHeight();
        double deltaY = -40;
        double clampedDeltaY = Math.min(deltaY, origH - ApiModelBox.MIN_HEIGHT);
        frame.setPosY(origY + clampedDeltaY);
        frame.setHeight(origH - clampedDeltaY);

        Assertions.assertEquals(60, frame.getPosY(), 0.001);
        Assertions.assertEquals(240, frame.getHeight(), 0.001);

        // 3. Shrink West with clamp: trying to shrink deltaX = +300 (width would be 50 < MIN_WIDTH 120)
        origX = frame.getPosX();
        origW = frame.getWidth();
        deltaX = 300;
        clampedDeltaX = Math.min(deltaX, origW - ApiModelBox.MIN_WIDTH); // 350 - 120 = 230
        frame.setPosX(origX + clampedDeltaX);
        frame.setWidth(origW - clampedDeltaX);

        Assertions.assertEquals(50 + 230, frame.getPosX(), 0.001);
        Assertions.assertEquals(ApiModelBox.MIN_WIDTH, frame.getWidth(), 0.001);
    }

    @Test
    public void testFrameSelectionModel() {
        com.gtceu.calcboard.ClientGuiSelection model = new com.gtceu.calcboard.ClientGuiSelection();
        Assertions.assertTrue(model.isEmpty());

        model.selectFrame("f1", false);
        Assertions.assertEquals(1, model.size());
        Assertions.assertTrue(model.isFrameSelected("f1"));
        Assertions.assertTrue(model.isSelected("f1"));
        Assertions.assertFalse(model.isNodeSelected("f1"));
        Assertions.assertFalse(model.isNoteSelected("f1"));

        // Multi-select note and node
        model.select("n1", true);
        model.selectNote("note1", true);
        Assertions.assertEquals(3, model.size());
        Assertions.assertTrue(model.isFrameSelected("f1"));
        Assertions.assertTrue(model.isSelected("n1"));
        Assertions.assertTrue(model.isNoteSelected("note1"));

        // Toggle frame
        model.toggleFrame("f1");
        Assertions.assertFalse(model.isFrameSelected("f1"));
        Assertions.assertEquals(2, model.size());

        model.clear();
        Assertions.assertTrue(model.isEmpty());
    }

    @Test
    public void testFrameClipboardCopyPaste() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode n1 = ApiModelNode.create("Centrifuge", 100, 30, ApiModelTypes.Voltage.LV);
        n1.setPos(50, 50);
        graph.addNode(n1);

        ApiModelBox.Note note = new ApiModelBox.Note("note1", "Title", "Memo", ApiModelBox.Note.COLOR_AMBER, 50, 200, 160, 100);
        graph.addStickyNote(note);

        ApiModelBox frame = new ApiModelBox("f1", "Frame 1", ApiModelBox.COLOR_PURPLE, 40, 40, 300, 280);
        graph.addFrame(frame);

        // Copy all
        ApiStorageNodes.Clipboard.getInstance().copy(graph, Set.of(n1.getId()), Set.of(note.getId()), Set.of(frame.getId()));
        Assertions.assertTrue(ApiStorageNodes.Clipboard.getInstance().hasContent());

        // Paste into new graph at offset target
        ApiModelGraph targetGraph = new ApiModelGraph();
        ApiStorageNodes.Clipboard.PasteResult res = ApiStorageNodes.Clipboard.getInstance().paste(targetGraph, 200, 200);

        Assertions.assertEquals(1, res.nodes().size());
        Assertions.assertEquals(1, res.notes().size());
        Assertions.assertEquals(1, res.frames().size());

        ApiModelBox pastedFrame = res.frames().get(0);
        Assertions.assertNotEquals("f1", pastedFrame.getId());
        Assertions.assertEquals("Frame 1", pastedFrame.getTitle());
        Assertions.assertEquals(ApiModelBox.COLOR_PURPLE, pastedFrame.getColor());
        Assertions.assertEquals(1, targetGraph.getFrames().size());
        Assertions.assertEquals(1, targetGraph.getNodes().size());
        Assertions.assertEquals(1, targetGraph.getStickyNotes().size());
    }

    @Test
    public void testFrameCommandsUndoRedo() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox frame = new ApiModelBox("f1", "Frame 1", ApiModelBox.COLOR_ROSE, 10, 10, 200, 150);
        graph.addFrame(frame);

        // 1. Remove command
        com.gtceu.calcboard.ApiHistoryCommands.RemoveFrames removeCmd =
                new com.gtceu.calcboard.ApiHistoryCommands.RemoveFrames(frame, "Delete frame");
        removeCmd.redo(graph);
        Assertions.assertEquals(0, graph.getFrames().size());

        removeCmd.undo(graph);
        Assertions.assertEquals(1, graph.getFrames().size());
        Assertions.assertEquals("f1", graph.getFrames().get(0).getId());

        // 2. Add command
        ApiModelBox frame2 = new ApiModelBox("f2", "Frame 2", ApiModelBox.COLOR_AMBER, 20, 20, 200, 150);
        com.gtceu.calcboard.ApiHistoryCommands.AddFrames addCmd =
                new com.gtceu.calcboard.ApiHistoryCommands.AddFrames(frame2, "Add frame");
        addCmd.redo(graph);
        Assertions.assertEquals(2, graph.getFrames().size());

        addCmd.undo(graph);
        Assertions.assertEquals(1, graph.getFrames().size());

        // 3. ApiHistoryCommands.MoveComponents test (Nodes + StickyNotes + Frames)
        ApiModelNode node = ApiModelNode.create("Centrifuge", 100, 30, ApiModelTypes.Voltage.LV);
        node.setPos(50, 60);
        graph.addNode(node);

        ApiModelBox.Note note = new ApiModelBox.Note("n1", "Note", "Content", ApiModelBox.Note.COLOR_CYAN, 70, 80, 100, 80);
        graph.addStickyNote(note);

        com.gtceu.calcboard.ApiHistoryCommands.MoveComponents moveCmd =
                new com.gtceu.calcboard.ApiHistoryCommands.MoveComponents(
                        java.util.Map.of(node.getId(), new double[]{20.0, 30.0}),
                        java.util.Map.of(note.getId(), new double[]{20.0, 30.0}),
                        java.util.Map.of(frame.getId(), new double[]{20.0, 30.0})
                );

        // Apply movement
        node.setPos(node.getPosX() + 20, node.getPosY() + 30);
        note.moveBy(20, 30);
        frame.moveBy(20, 30);

        Assertions.assertEquals(70, node.getPosX(), 0.001);
        Assertions.assertEquals(90, node.getPosY(), 0.001);
        Assertions.assertEquals(90, note.getPosX(), 0.001);
        Assertions.assertEquals(110, note.getPosY(), 0.001);
        Assertions.assertEquals(30, frame.getPosX(), 0.001);
        Assertions.assertEquals(40, frame.getPosY(), 0.001);

        // Undo
        moveCmd.undo(graph);
        Assertions.assertEquals(50, node.getPosX(), 0.001);
        Assertions.assertEquals(60, node.getPosY(), 0.001);
        Assertions.assertEquals(70, note.getPosX(), 0.001);
        Assertions.assertEquals(80, note.getPosY(), 0.001);
        Assertions.assertEquals(10, frame.getPosX(), 0.001);
        Assertions.assertEquals(10, frame.getPosY(), 0.001);

        // Redo
        moveCmd.redo(graph);
        Assertions.assertEquals(70, node.getPosX(), 0.001);
        Assertions.assertEquals(90, node.getPosY(), 0.001);
        Assertions.assertEquals(90, note.getPosX(), 0.001);
        Assertions.assertEquals(110, note.getPosY(), 0.001);
        Assertions.assertEquals(30, frame.getPosX(), 0.001);
        Assertions.assertEquals(40, frame.getPosY(), 0.001);
    }

    @Test
    public void testSharedMachineFrameRequiredMachinesAndMinimumWidth() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode n1 = ApiModelNode.create("Gas Turbine (Benzene)", 40, 32, ApiModelTypes.Voltage.EV);
        n1.setPos(50, 50);
        n1.setCardWidth(180);
        n1.setCardHeight(100);
        n1.setMachineCount(1.0);
        graph.addNode(n1);

        ApiModelNode n2 = ApiModelNode.create("Gas Turbine (Nitrobenzene)", 40, 32, ApiModelTypes.Voltage.EV);
        n2.setPos(50, 180); // Vertically stacked in 1 column
        n2.setCardWidth(180);
        n2.setCardHeight(100);
        n2.setMachineCount(1.0);
        graph.addNode(n2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Shared Machine Pool", List.of(n1, n2), ApiModelBox.COLOR_CYAN);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        // Required machines: 1.0 + 1.0 = 2.0 -> 2 physical machines
        Assertions.assertEquals(2.0, frame.computeTotalMachineDuty(graph), 0.001);
        Assertions.assertEquals(2, frame.computeRequiredMachines(graph));

        // Auto-fit should enforce MIN_SHARED_FRAME_WIDTH (250px) even though nodes are only 180px wide
        frame.autoFit(graph, 16.0);
        Assertions.assertTrue(frame.getWidth() >= ApiModelBox.MIN_SHARED_FRAME_WIDTH,
                "Shared frame width must be at least " + ApiModelBox.MIN_SHARED_FRAME_WIDTH + ", but was " + frame.getWidth());
    }

    @Test
    public void testClosedLoopModuleGroupingPreservesRatesAndPower() {
        ApiModelGraph graph = new ApiModelGraph();

        // 1. External Supplier: feeds raw Chlorine (100 mB/s)
        ApiModelNode extSupplier = ApiModelNode.create("Electrolyzer", 20, 30, ApiModelTypes.Voltage.LV);
        extSupplier.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:chlorine"), "Chlorine", 100.0, 1.0));
        graph.addNode(extSupplier);

        // 2. Internal Node 1: Chemical Reactor
        // Inputs: Chlorine (100 mB/s), Recycle Fluid (50 mB/s)
        // Outputs: Intermediate Mix (100 mB/s)
        ApiModelNode internal1 = ApiModelNode.create("Chemical Reactor", 20, 120, ApiModelTypes.Voltage.MV);
        internal1.setPos(200, 100);
        internal1.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:chlorine"), "Chlorine", 100.0, 1.0));
        internal1.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:recycle_fluid"), "Recycle Fluid", 50.0, 1.0));
        internal1.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:intermediate_mix"), "Intermediate Mix", 100.0, 1.0));
        graph.addNode(internal1);

        // 3. Internal Node 2: Distillation Tower
        // Inputs: Intermediate Mix (100 mB/s)
        // Outputs: Final Product (50 mB/s), Recycle Fluid (50 mB/s)
        ApiModelNode internal2 = ApiModelNode.create("Distillation Tower", 20, 240, ApiModelTypes.Voltage.HV);
        internal2.setPos(500, 100);
        internal2.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:intermediate_mix"), "Intermediate Mix", 100.0, 1.0));
        internal2.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:final_product"), "Final Product", 50.0, 1.0));
        internal2.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:recycle_fluid"), "Recycle Fluid", 50.0, 1.0));
        graph.addNode(internal2);

        // 4. External Consumer: consumes Final Product (50 mB/s)
        ApiModelNode extConsumer = ApiModelNode.create("Packer", 20, 30, ApiModelTypes.Voltage.LV);
        extConsumer.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:final_product"), "Final Product", 50.0, 1.0));
        graph.addNode(extConsumer);

        // Connections:
        // extSupplier -> internal1 (Chlorine)
        graph.addConnection(extSupplier.getId(), 0, internal1.getId(), 0);
        // internal1 -> internal2 (Intermediate Mix)
        graph.addConnection(internal1.getId(), 0, internal2.getId(), 0);
        // internal2 -> internal1 (Recycle Fluid - internal closed loop)
        graph.addConnection(internal2.getId(), 1, internal1.getId(), 1);
        // internal2 -> extConsumer (Final Product)
        graph.addConnection(internal2.getId(), 0, extConsumer.getId(), 0);

        // Pre-group summary: verify expected power and rates
        com.gtceu.calcboard.ApiSolverSummary.Balance preSummary = com.gtceu.calcboard.ApiSolver.computeSummary(graph);
        double expectedTotalPower = preSummary.totalEUt();
        Assertions.assertTrue(expectedTotalPower > 400.0, "Pre-group power should be sum of all 4 machines");

        // Group internal1 and internal2 into Module
        ApiModelNode module = graph.groupIntoModule(Set.of(internal1.getId(), internal2.getId()), "Chemical Complex");
        Assertions.assertNotNull(module);
        Assertions.assertTrue(module.isModule());

        // External connections on graph should be 2: extSupplier -> module, module -> extConsumer
        Assertions.assertEquals(2, graph.getConnections().size(), "External connections should be rewired to module");

        // Post-group summary: power and flow rates MUST be preserved!
        com.gtceu.calcboard.ApiSolverSummary.Balance postSummary = com.gtceu.calcboard.ApiSolver.computeSummary(graph);
        Assertions.assertEquals(expectedTotalPower, postSummary.totalEUt(), 0.1, "Total power must be preserved after grouping into module");

        // Expand module back: verify roundtrip
        boolean expanded = graph.expandModule(module);
        Assertions.assertTrue(expanded);
        Assertions.assertEquals(4, graph.getConnections().size(), "All 4 connections including loop must be restored");

        com.gtceu.calcboard.ApiSolverSummary.Balance restoredSummary = com.gtceu.calcboard.ApiSolver.computeSummary(graph);
        Assertions.assertEquals(expectedTotalPower, restoredSummary.totalEUt(), 0.1, "Total power must be preserved after expanding module");
    }

    @Test
    public void testGroupFrameCollapseAndExpandPreservesJunctionPortAllocation() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation benzene = ResourceLocation.tryParse("gtceu:benzene");

        ApiModelNode supplier = ApiModelNode.create("Distillation Tower", 20.0, 100.0, ApiModelTypes.Voltage.MV);
        supplier.addOutput(ApiModelRecipe.Stack.fluid(benzene, "Benzene", 100.0));
        supplier.setPos(50, 100);

        ApiModelNode junction = ApiModelNode.createReroute(200, 100);
        junction.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(benzene, "Benzene", 100.0));

        ApiModelNode turbine1 = ApiModelNode.create("Gas Turbine 1", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        turbine1.addInput(ApiModelRecipe.Stack.fluid(benzene, "Benzene", 2.0));
        turbine1.setPos(400, 50);

        ApiModelNode turbine2 = ApiModelNode.create("Gas Turbine 2", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        turbine2.addInput(ApiModelRecipe.Stack.fluid(benzene, "Benzene", 2.0));
        turbine2.setPos(400, 150);

        graph.addNode(supplier);
        graph.addNode(junction);
        graph.addNode(turbine1);
        graph.addNode(turbine2);

        graph.addConnection(supplier.getId(), 0, junction.getId(), 0);
        graph.addConnection(junction.getId(), 0, turbine1.getId(), 0, 2.0);
        graph.addConnection(junction.getId(), 0, turbine2.getId(), 0, 2.0);

        ApiModelBox frame = ApiModelBox.createFromNodes("Group Frame", List.of(junction, turbine1, turbine2), ApiModelBox.COLOR_PURPLE);
        graph.addFrame(frame);

        ApiModelNode module = graph.groupIntoModule(Set.of(junction.getId(), turbine1.getId(), turbine2.getId()), "Group Frame", frame);
        Assertions.assertNotNull(module);
        Assertions.assertTrue(module.isModule());

        ApiModelGraph subGraph = module.getSubGraph();
        Assertions.assertNotNull(subGraph);

        List<ApiModelGraph.ConnectionEdge> junctionEdges = subGraph.getConnections().stream()
                .filter(ApiModelGraph.ConnectionEdge::hasFixedLimit)
                .toList();
        Assertions.assertEquals(2, junctionEdges.size());
        for (ApiModelGraph.ConnectionEdge edge : junctionEdges) {
            Assertions.assertEquals(junction.getId(), edge.fromNodeId());
            Assertions.assertEquals(2.0, edge.fixedFlowLimit(), 0.001);
            Assertions.assertTrue(edge.hasFixedLimit());
        }

        boolean expanded = graph.expandModule(module);
        Assertions.assertTrue(expanded);
        Assertions.assertEquals(3, graph.getConnections().size());

        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(junction.getId())) {
                Assertions.assertEquals(2.0, edge.fixedFlowLimit(), 0.001);
                Assertions.assertTrue(edge.hasFixedLimit());
            }
        }
    }

    @Test
    public void testClipboardPastePreservesFixedFlowLimitAndSharedPoolProperties() {
        ApiModelGraph sourceGraph = new ApiModelGraph();
        ResourceLocation fluidId = ResourceLocation.tryParse("gtceu:lubricant");

        ApiModelNode junc = ApiModelNode.createReroute(100, 100);
        ApiModelNode consumer = ApiModelNode.create("Cutter", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.fluid(fluidId, "Lubricant", 10.0));
        consumer.setPos(300, 100);

        sourceGraph.addNode(junc);
        sourceGraph.addNode(consumer);
        sourceGraph.addConnection(junc.getId(), 0, consumer.getId(), 0, 5.5);

        ApiModelBox frame = new ApiModelBox("shared_pool", "Shared Cutter Pool", ApiModelBox.COLOR_EMERALD, 80, 80, 400, 250);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(8.0);
        frame.addNode(consumer.getId());
        sourceGraph.addFrame(frame);

        ApiStorageNodes.Clipboard.getInstance().copy(sourceGraph, Set.of(junc.getId(), consumer.getId()), java.util.Collections.emptySet(), Set.of(frame.getId()));

        ApiModelGraph destGraph = new ApiModelGraph();
        ApiStorageNodes.Clipboard.PasteResult result = ApiStorageNodes.Clipboard.getInstance().paste(destGraph, 500, 500);

        Assertions.assertEquals(2, result.nodes().size());
        Assertions.assertEquals(1, result.frames().size());
        Assertions.assertEquals(1, result.edges().size());

        ApiModelBox pastedFrame = result.frames().get(0);
        Assertions.assertTrue(pastedFrame.isSharedMachineFrame());
        Assertions.assertEquals(8.0, pastedFrame.getTargetPoolCapacity(), 0.001);

        ApiModelGraph.ConnectionEdge pastedEdge = result.edges().get(0);
        Assertions.assertEquals(5.5, pastedEdge.fixedFlowLimit(), 0.001);
        Assertions.assertTrue(pastedEdge.hasFixedLimit());
    }
}


