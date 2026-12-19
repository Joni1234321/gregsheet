package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class HistoryTest {

    private ApiModelGraph graph;
    private ApiHistory historyManager;

    @BeforeEach
    public void setup() {
        graph = new ApiModelGraph();
        historyManager = new ApiHistory();
    }

    @Test
    public void testMoveNodesUndoRedo() {
        ApiModelNode node = ApiModelNode.create("Test Node", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setPos(50.0, 50.0);
        graph.addNode(node);

        // Record a move delta of (+20, +30)
        Map<String, double[]> deltas = Map.of(node.getId(), new double[]{20.0, 30.0});
        node.setPos(70.0, 80.0);
        historyManager.record(new ApiHistoryCommands.MoveNodes(deltas));

        assertEquals(70.0, node.getPosX(), 0.001);
        assertEquals(80.0, node.getPosY(), 0.001);

        // Undo
        historyManager.undo(graph);
        assertEquals(50.0, node.getPosX(), 0.001);
        assertEquals(50.0, node.getPosY(), 0.001);

        // Redo
        historyManager.redo(graph);
        assertEquals(70.0, node.getPosX(), 0.001);
        assertEquals(80.0, node.getPosY(), 0.001);
    }

    @Test
    public void testAddRemoveNodesUndoRedo() {
        ApiModelNode node1 = ApiModelNode.create("Node 1", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        ApiModelNode node2 = ApiModelNode.create("Node 2", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));
        node2.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));

        graph.addNode(node1);
        graph.addNode(node2);
        graph.addConnection(node1.getId(), 0, node2.getId(), 0);

        // Remove node2 with its wire
        ApiModelGraph.ConnectionEdge edge = graph.getConnections().get(0);
        graph.removeNode(node2);
        historyManager.record(new ApiHistoryCommands.RemoveNodes(List.of(node2), List.of(edge), "Remove Node 2"));

        assertEquals(1, graph.getNodes().size());
        assertEquals(0, graph.getConnections().size());

        // Undo -> node2 and edge restored
        historyManager.undo(graph);
        assertEquals(2, graph.getNodes().size());
        assertEquals(1, graph.getConnections().size());
        assertEquals(node1.getId(), graph.getConnections().get(0).fromNodeId());

        // Redo -> removed again
        historyManager.redo(graph);
        assertEquals(1, graph.getNodes().size());
        assertEquals(0, graph.getConnections().size());
    }

    @Test
    public void testWireConnectWithShiftScalingUndoRedo() {
        ApiModelNode producer = ApiModelNode.create("Producer", 100.0, 20.0, ApiModelTypes.Voltage.LV);
        ApiModelNode consumer = ApiModelNode.create("Consumer", 100.0, 20.0, ApiModelTypes.Voltage.LV);
        producer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
        consumer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 100.0, 1.0));
        consumer.setMachineCount(1.0);

        graph.addNode(producer);
        graph.addNode(consumer);

        // Shift Connect: scale consumer to 5.0
        ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(producer.getId(), 0, consumer.getId(), 0);
        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);
        consumer.setMachineCount(5.0);
        historyManager.record(new ApiHistoryCommands.ConnectWire(edge, consumer.getId(), 1.0, 5.0));

        assertEquals(1, graph.getConnections().size());
        assertEquals(5.0, consumer.getMachineCount(), 0.001);

        // Undo -> wire removed and count restored to 1.0
        historyManager.undo(graph);
        assertEquals(0, graph.getConnections().size());
        assertEquals(1.0, consumer.getMachineCount(), 0.001);

        // Redo -> wire reconnected and count restored to 5.0
        historyManager.redo(graph);
        assertEquals(1, graph.getConnections().size());
        assertEquals(5.0, consumer.getMachineCount(), 0.001);
    }

    @Test
    public void testPropertyModificationUndoRedo() {
        ApiModelNode node = ApiModelNode.create("Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        graph.addNode(node);

        // Modify Machine Count (1.0 -> 8.0)
        node.setMachineCount(8.0);
        historyManager.record(ApiHistoryCommands.ModifyProperty.machineCount(node.getId(), 1.0, 8.0));

        // Modify Custom Name
        node.setName("Sulfuric Acid Line 1");
        historyManager.record(ApiHistoryCommands.ModifyProperty.customName(node.getId(), "Chemical Reactor", "Sulfuric Acid Line 1"));

        // Modify Tier (LV -> HV)
        node.setTargetTier(ApiModelTypes.Voltage.HV);
        historyManager.record(ApiHistoryCommands.ModifyProperty.targetTier(node.getId(), ApiModelTypes.Voltage.LV, ApiModelTypes.Voltage.HV));

        // Modify ApiModelTypes.Overclock (STANDARD -> PERFECT)
        node.setOverclockMode(com.gtceu.calcboard.ApiModelTypes.Overclock.PERFECT);
        historyManager.record(ApiHistoryCommands.ModifyProperty.overclockMode(node.getId(), com.gtceu.calcboard.ApiModelTypes.Overclock.STANDARD, com.gtceu.calcboard.ApiModelTypes.Overclock.PERFECT));

        // Modify Parallel (1 -> 16)
        node.setParallel(16);
        historyManager.record(ApiHistoryCommands.ModifyProperty.parallel(node.getId(), 1, 16));

        // Modify Base Anchor (false -> true)
        node.setBaseNode(true);
        historyManager.record(ApiHistoryCommands.ModifyProperty.baseAnchor(node.getId(), false, true));

        // Modify Rotor Efficiency (100 -> 220)
        node.setRotorEfficiency(220);
        historyManager.record(ApiHistoryCommands.ModifyProperty.rotorEfficiency(node.getId(), 100, 220));

        assertEquals(220, node.getRotorEfficiency());
        assertTrue(node.isBaseNode());
        assertEquals(16, node.getParallel());
        assertEquals(com.gtceu.calcboard.ApiModelTypes.Overclock.PERFECT, node.getOverclockMode());
        assertEquals(ApiModelTypes.Voltage.HV, node.getTargetTier());
        assertEquals("Sulfuric Acid Line 1", node.getName());
        assertEquals(8.0, node.getMachineCount(), 0.001);

        // Undo Rotor
        historyManager.undo(graph);
        assertEquals(100, node.getRotorEfficiency());

        // Undo Base Anchor
        historyManager.undo(graph);
        assertFalse(node.isBaseNode());

        // Undo Parallel
        historyManager.undo(graph);
        assertEquals(1, node.getParallel());

        // Undo OC
        historyManager.undo(graph);
        assertEquals(com.gtceu.calcboard.ApiModelTypes.Overclock.STANDARD, node.getOverclockMode());

        // Undo Tier
        historyManager.undo(graph);
        assertEquals(ApiModelTypes.Voltage.LV, node.getTargetTier());

        // Undo Name
        historyManager.undo(graph);
        assertEquals("Chemical Reactor", node.getName());
        assertEquals(8.0, node.getMachineCount(), 0.001);

        // Undo Count
        historyManager.undo(graph);
        assertEquals("Chemical Reactor", node.getName());
        assertEquals(1.0, node.getMachineCount(), 0.001);

        // Redo all
        historyManager.redo(graph); // Count
        assertEquals(8.0, node.getMachineCount(), 0.001);

        historyManager.redo(graph); // Name
        assertEquals("Sulfuric Acid Line 1", node.getName());

        historyManager.redo(graph); // Tier
        assertEquals(ApiModelTypes.Voltage.HV, node.getTargetTier());

        historyManager.redo(graph); // OC
        assertEquals(com.gtceu.calcboard.ApiModelTypes.Overclock.PERFECT, node.getOverclockMode());

        historyManager.redo(graph); // Parallel
        assertEquals(16, node.getParallel());

        historyManager.redo(graph); // Base Anchor
        assertTrue(node.isBaseNode());

        historyManager.redo(graph); // Rotor
        assertEquals(220, node.getRotorEfficiency());
    }

    @Test
    public void testGroupAndExpandModuleUndoRedo() {
        ApiModelNode nodeA = ApiModelNode.create("Node A", 100.0, 20.0, ApiModelTypes.Voltage.LV);
        ApiModelNode nodeB = ApiModelNode.create("Node B", 100.0, 20.0, ApiModelTypes.Voltage.LV);
        nodeA.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:raw_a"), "Raw A", 10.0, 1.0));
        nodeB.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:raw_a"), "Raw A", 10.0, 1.0));
        nodeB.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:final_b"), "Final B", 5.0, 1.0));

        graph.addNode(nodeA);
        graph.addNode(nodeB);
        graph.addConnection(nodeA.getId(), 0, nodeB.getId(), 0);

        List<ApiModelNode> origNodes = new ArrayList<>(graph.getNodes());
        List<ApiModelGraph.ConnectionEdge> origEdges = new ArrayList<>(graph.getConnections());

        ApiModelNode module = graph.groupIntoModule("Compound Process");
        assertNotNull(module);
        assertEquals(1, graph.getNodes().size());

        historyManager.record(new ApiHistoryCommands.GroupModule(origNodes, module, origEdges, List.of()));

        // Undo Module grouping -> restores Node A and Node B
        historyManager.undo(graph);
        assertEquals(2, graph.getNodes().size());
        assertEquals(1, graph.getConnections().size());
        assertFalse(graph.getNodes().get(0).isModule());

        // Redo Module grouping -> back to single module
        historyManager.redo(graph);
        assertEquals(1, graph.getNodes().size());
        assertTrue(graph.getNodes().get(0).isModule());
    }

    @Test
    public void testPerTabHistoryIndependence() {
        ApiStoragePages.Page page1 = ApiStoragePages.Page.createDefault("Page 1");
        ApiStoragePages.Page page2 = ApiStoragePages.Page.createDefault("Page 2");

        ApiModelNode node1 = ApiModelNode.create("Node in P1", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        page1.getGraph().addNode(node1);
        page1.getHistoryManager().record(new ApiHistoryCommands.AddNodes(node1, "Add to P1"));

        ApiModelNode node2 = ApiModelNode.create("Node in P2", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        page2.getGraph().addNode(node2);
        page2.getHistoryManager().record(new ApiHistoryCommands.AddNodes(node2, "Add to P2"));

        // Undo in Page 1 -> only affects Page 1
        page1.getHistoryManager().undo(page1.getGraph());
        assertEquals(0, page1.getGraph().getNodes().size());
        assertEquals(1, page2.getGraph().getNodes().size());

        // Page 2 undo -> only affects Page 2
        page2.getHistoryManager().undo(page2.getGraph());
        assertEquals(0, page2.getGraph().getNodes().size());
    }

    @Test
    public void testTierChangePreservesMachineCountAndSupportsUndo() {
        ApiModelNode node = ApiModelNode.create("Large Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMachineCount(1.0);
        graph.addNode(node);

        // Change Tier from LV to LuV (should NOT modify machine count)
        ApiModelTypes.Voltage oldTier = node.getTargetTier();
        ApiModelTypes.Voltage newTier = ApiModelTypes.Voltage.LuV;
        node.setTargetTier(newTier);
        historyManager.record(ApiHistoryCommands.ModifyProperty.targetTier(node.getId(), oldTier, newTier));

        assertEquals(1.0, node.getMachineCount(), 0.0001, "Machine count must not be halved or altered when changing voltage tier");
        assertEquals(ApiModelTypes.Voltage.LuV, node.getTargetTier());

        // Undo
        historyManager.undo(graph);
        assertEquals(ApiModelTypes.Voltage.LV, node.getTargetTier());
        assertEquals(1.0, node.getMachineCount(), 0.0001);

        // Redo
        historyManager.redo(graph);
        assertEquals(ApiModelTypes.Voltage.LuV, node.getTargetTier());
        assertEquals(1.0, node.getMachineCount(), 0.0001);
    }

    @Test
    public void testSetMachineIconCommandUndoRedo() {
        ResourceLocation singleWs = ResourceLocation.tryParse("gtceu:lv_chemical_reactor");
        ResourceLocation multiWs = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ApiModelNode node = ApiModelNode.create(singleWs, "Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.getAvailableWorkstations().add(multiWs);
        node.setMultiblock(false);
        node.setParallel(1);
        graph.addNode(node);

        // Record switching from singleblock to multiblock controller
        ResourceLocation oldIcon = node.getMachineIcon();
        boolean oldMb = node.isMultiblock();
        int oldPar = node.getParallel();
        var oldSteam = node.getSteamMode();
        var oldTier = node.getTargetTier();

        node.setMachineIcon(multiWs);
        node.setMultiblock(true);
        node.setParallel(8);

        historyManager.record(new ApiHistoryCommands.SetMachineIcon(node, oldIcon, multiWs, oldMb, oldPar, oldSteam, oldTier));

        assertEquals(multiWs, node.getMachineIcon());
        assertTrue(node.isMultiblock());
        assertEquals(8, node.getParallel());

        // Undo
        historyManager.undo(graph);
        assertEquals(singleWs, node.getMachineIcon());
        assertFalse(node.isMultiblock());
        assertEquals(1, node.getParallel());

        // Redo
        historyManager.redo(graph);
        assertEquals(multiWs, node.getMachineIcon());
        assertTrue(node.isMultiblock());
        assertEquals(8, node.getParallel());
    }

    @Test
    public void testDisconnectWireUndoRedo() {
        ApiModelNode node1 = ApiModelNode.create("Node 1", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        ApiModelNode node2 = ApiModelNode.create("Node 2", 200.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));
        node2.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0, 1.0));

        graph.addNode(node1);
        graph.addNode(node2);
        graph.addConnection(node1.getId(), 0, node2.getId(), 0);
        assertEquals(1, graph.getConnections().size());

        ApiModelGraph.ConnectionEdge edge = graph.getConnections().get(0);
        graph.removeConnection(edge);
        historyManager.record(new ApiHistoryCommands.DisconnectWire(edge));
        assertEquals(0, graph.getConnections().size());

        historyManager.undo(graph);
        assertEquals(1, graph.getConnections().size());
        assertEquals(edge, graph.getConnections().get(0));

        historyManager.redo(graph);
        assertEquals(0, graph.getConnections().size());
    }

    @Test
    public void testGroupFrameCreationUndoRedo() {
        ApiModelBox frame = new ApiModelBox("frame1", "Group A", ApiModelBox.COLOR_BLUE, 100, 100, 300, 200);
        graph.addFrame(frame);
        historyManager.record(new ApiHistoryCommands.AddFrames(frame, "Create Group Frame"));
        assertEquals(1, graph.getFrames().size());

        historyManager.undo(graph);
        assertEquals(0, graph.getFrames().size());

        historyManager.redo(graph);
        assertEquals(1, graph.getFrames().size());
        assertEquals("frame1", graph.getFrames().get(0).getId());
    }

    @Test
    public void testStickyNoteCreationUndoRedo() {
        ApiModelBox.Note note = ApiModelBox.Note.create("Note 1", "Content", ApiModelBox.Note.COLOR_AMBER, 50, 50);
        graph.addStickyNote(note);
        historyManager.record(new ApiHistoryCommands.AddNotes(note, "Create Sticky Note"));
        assertEquals(1, graph.getStickyNotes().size());

        historyManager.undo(graph);
        assertEquals(0, graph.getStickyNotes().size());

        historyManager.redo(graph);
        assertEquals(1, graph.getStickyNotes().size());
        assertEquals(note.getId(), graph.getStickyNotes().get(0).getId());
    }

    @Test
    public void testModifyFramePropertiesUndoRedo() {
        ApiModelBox frame = new ApiModelBox("f1", "Initial Title", ApiModelBox.COLOR_BLUE, 0, 0, 200, 150);
        frame.setSharedMachineFrame(false);
        graph.addFrame(frame);

        frame.setTitle("Updated Title");
        frame.setColor(ApiModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);

        historyManager.record(new ApiHistoryCommands.ModifyFrame(
                "f1",
                "Initial Title", "Updated Title",
                ApiModelBox.COLOR_BLUE, ApiModelBox.COLOR_EMERALD,
                false, true
        ));

        assertEquals("Updated Title", frame.getTitle());
        assertEquals(ApiModelBox.COLOR_EMERALD, frame.getColor());
        assertTrue(frame.isSharedMachineFrame());

        historyManager.undo(graph);
        assertEquals("Initial Title", frame.getTitle());
        assertEquals(ApiModelBox.COLOR_BLUE, frame.getColor());
        assertFalse(frame.isSharedMachineFrame());

        historyManager.redo(graph);
        assertEquals("Updated Title", frame.getTitle());
        assertEquals(ApiModelBox.COLOR_EMERALD, frame.getColor());
        assertTrue(frame.isSharedMachineFrame());
    }

    @Test
    public void testModifyNotePropertiesUndoRedo() {
        ApiModelBox.Note note = ApiModelBox.Note.create("Old Title", "Old Text", ApiModelBox.Note.COLOR_AMBER, 10, 10);
        graph.addStickyNote(note);

        note.setTitle("New Title");
        note.setContent("New Text");
        note.setColor(ApiModelBox.Note.COLOR_ROSE);

        historyManager.record(new ApiHistoryCommands.ModifyNote(
                note.getId(),
                "Old Title", "New Title",
                "Old Text", "New Text",
                ApiModelBox.Note.COLOR_AMBER, ApiModelBox.Note.COLOR_ROSE
        ));

        assertEquals("New Title", note.getTitle());
        assertEquals("New Text", note.getContent());
        assertEquals(ApiModelBox.Note.COLOR_ROSE, note.getColor());

        historyManager.undo(graph);
        assertEquals("Old Title", note.getTitle());
        assertEquals("Old Text", note.getContent());
        assertEquals(ApiModelBox.Note.COLOR_AMBER, note.getColor());

        historyManager.redo(graph);
        assertEquals("New Title", note.getTitle());
        assertEquals("New Text", note.getContent());
        assertEquals(ApiModelBox.Note.COLOR_ROSE, note.getColor());
    }

    @Test
    public void testGroupModulePreservesEnclosedFramesAndNotesOnUndoRedo() {
        ApiModelNode node1 = ApiModelNode.create("Machine 1", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.setPos(100, 100);
        node1.setCardWidth(180);
        node1.setCardHeight(100);
        ApiModelNode node2 = ApiModelNode.create("Machine 2", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node2.setPos(300, 100);
        node2.setCardWidth(180);
        node2.setCardHeight(100);

        graph.addNode(node1);
        graph.addNode(node2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Group Frame", List.of(node1, node2), ApiModelBox.COLOR_BLUE);
        graph.addFrame(frame);

        ApiModelBox.Note note = ApiModelBox.Note.create("Note", "Info", ApiModelBox.Note.COLOR_CYAN, 120, 120);
        graph.addStickyNote(note);

        List<ApiModelNode> origNodes = new ArrayList<>(graph.getNodes());
        List<ApiModelGraph.ConnectionEdge> origEdges = new ArrayList<>(graph.getConnections());

        ApiModelNode moduleNode = graph.groupIntoModule(Set.of(node1.getId(), node2.getId()), "Test Module", frame);
        assertNotNull(moduleNode);
        assertTrue(moduleNode.isModule());

        List<ApiModelNode> groupedNodes = new ArrayList<>();
        for (ApiModelNode n : origNodes) {
            if (!graph.getNodes().contains(n)) groupedNodes.add(n);
        }
        List<ApiModelGraph.ConnectionEdge> rewires = new ArrayList<>(graph.getConnections());

        historyManager.record(new ApiHistoryCommands.GroupModule(groupedNodes, moduleNode, origEdges, rewires));

        assertEquals(0, graph.getFrames().size());
        assertEquals(0, graph.getStickyNotes().size());
        assertEquals(1, graph.getNodes().size());
        assertEquals(moduleNode.getId(), graph.getNodes().get(0).getId());

        historyManager.undo(graph);

        assertEquals(1, graph.getFrames().size());
        assertEquals(frame.getId(), graph.getFrames().get(0).getId());
        assertEquals(1, graph.getStickyNotes().size());
        assertEquals(note.getId(), graph.getStickyNotes().get(0).getId());
        assertEquals(2, graph.getNodes().size());
        assertFalse(graph.getNodes().contains(moduleNode));

        historyManager.redo(graph);

        assertEquals(0, graph.getFrames().size());
        assertEquals(0, graph.getStickyNotes().size());
        assertEquals(1, graph.getNodes().size());
        assertEquals(moduleNode.getId(), graph.getNodes().get(0).getId());
    }

    @Test
    public void testExpandModulePreservesEnclosedFramesAndNotesOnUndoRedo() {
        ApiModelNode node1 = ApiModelNode.create("Machine 1", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.setPos(100, 100);
        node1.setCardWidth(180);
        node1.setCardHeight(100);
        ApiModelNode node2 = ApiModelNode.create("Machine 2", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node2.setPos(300, 100);
        node2.setCardWidth(180);
        node2.setCardHeight(100);

        graph.addNode(node1);
        graph.addNode(node2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Group Frame", List.of(node1, node2), ApiModelBox.COLOR_BLUE);
        graph.addFrame(frame);

        ApiModelBox.Note note = ApiModelBox.Note.create("Note", "Info", ApiModelBox.Note.COLOR_CYAN, 120, 120);
        graph.addStickyNote(note);

        ApiModelNode moduleNode = graph.groupIntoModule(Set.of(node1.getId(), node2.getId()), "Test Module", frame);
        assertNotNull(moduleNode);

        List<ApiModelGraph.ConnectionEdge> moduleEdges = new ArrayList<>();
        for (ApiModelGraph.ConnectionEdge e : graph.getConnections()) {
            if (e.fromNodeId().equals(moduleNode.getId()) || e.toNodeId().equals(moduleNode.getId())) {
                moduleEdges.add(e);
            }
        }
        List<ApiModelNode> subNodes = new ArrayList<>(moduleNode.getSubGraph().getNodes());
        List<ApiModelGraph.ConnectionEdge> subEdges = new ArrayList<>(moduleNode.getSubGraph().getConnections());
        List<ApiModelBox> subFrames = new ArrayList<>(moduleNode.getSubGraph().getFrames());
        List<ApiModelBox.Note> subNotes = new ArrayList<>(moduleNode.getSubGraph().getStickyNotes());

        boolean expanded = graph.expandModule(moduleNode);
        assertTrue(expanded);

        historyManager.record(new ApiHistoryCommands.ExpandModule(moduleNode, subNodes, subEdges, moduleEdges, subFrames, subNotes));

        assertEquals(1, graph.getFrames().size());
        assertEquals(1, graph.getStickyNotes().size());
        assertEquals(2, graph.getNodes().size());
        assertFalse(graph.getNodes().contains(moduleNode));

        historyManager.undo(graph);

        assertEquals(0, graph.getFrames().size());
        assertEquals(0, graph.getStickyNotes().size());
        assertEquals(1, graph.getNodes().size());
        assertEquals(moduleNode.getId(), graph.getNodes().get(0).getId());

        historyManager.redo(graph);

        assertEquals(1, graph.getFrames().size());
        assertEquals(1, graph.getStickyNotes().size());
        assertEquals(2, graph.getNodes().size());
        assertFalse(graph.getNodes().contains(moduleNode));
    }
}



