package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Undoing a shared machine frame must put the machines back, not leave them stacked as the panel drew them.
 */
public class SharedFrameUndoLayoutTest {

    private ApiModelGraph graph;
    private ApiHistory history;
    private ApiModelNode left;
    private ApiModelNode right;

    @BeforeEach
    public void setup() {
        graph = new ApiModelGraph();
        history = new ApiHistory();
        left = addCutter("Cutter A", 100, 100);
        right = addCutter("Cutter B", 500, 260);
    }

    private ApiModelNode addCutter(String name, double x, double y) {
        ApiModelNode node = ApiModelNode.create(name, 100, 30, ApiModelTypes.Voltage.LV);
        node.setPos(x, y);
        node.setCardWidth(260);
        node.setCardHeight(120);
        node.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1.0));
        graph.addNode(node);
        return node;
    }

    private void assertOriginalLayout() {
        assertNodeBox(left, 100, 100);
        assertNodeBox(right, 500, 260);
    }

    private static void assertNodeBox(ApiModelNode node, double x, double y) {
        assertEquals(x, node.getPosX(), 0.001);
        assertEquals(y, node.getPosY(), 0.001);
        assertEquals(260, node.getCardWidth());
        assertEquals(120, node.getCardHeight());
    }

    @Test
    public void undoingANewSharedFrameRestoresMachinePositions() {
        ApiModelBox frame = ApiModelBox.createFromNodes("Pool", List.of(left, right), ApiModelBox.COLOR_EMERALD);
        ApiHistoryCommands.LayoutSnapshot before = ApiHistoryCommands.LayoutSnapshot.capture(graph, frame);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);
        history.record(new ApiHistoryCommands.RestoreLayoutOnUndo(new ApiHistoryCommands.AddFrames(frame, "Create Shared Machine Frame"), before));

        frame.relayoutEmbeddedCards(graph);
        assertEquals(left.getPosX(), right.getPosX(), 0.001, "The panel stacks its machines in one column");

        history.undo(graph);
        assertTrue(graph.getFrames().isEmpty());
        assertOriginalLayout();

        history.redo(graph);
        assertEquals(1, graph.getFrames().size());
        frame.relayoutEmbeddedCards(graph);
        history.undo(graph);
        assertOriginalLayout();
    }

    @Test
    public void undoingSharedModeOnAnExistingFrameRestoresFrameAndMachines() {
        ApiModelBox frame = ApiModelBox.createFromNodes("Box", List.of(left, right), ApiModelBox.COLOR_BLUE);
        graph.addFrame(frame);
        double width = frame.getWidth();
        double height = frame.getHeight();

        ApiHistoryCommands.LayoutSnapshot before = ApiHistoryCommands.LayoutSnapshot.capture(graph, frame);
        frame.setSharedMachineFrame(true);
        history.record(new ApiHistoryCommands.RestoreLayoutOnUndo(new ApiHistoryCommands.ModifyFrame(
                frame.getId(), "Box", "Box", frame.getColor(), frame.getColor(), false, true), before));
        frame.relayoutEmbeddedCards(graph);

        history.undo(graph);
        assertFalse(frame.isSharedMachineFrame());
        assertEquals(ApiModelTypes.PoolView.EXPANDED_FRAME, frame.getViewMode());
        assertEquals(width, frame.getWidth(), 0.001);
        assertEquals(height, frame.getHeight(), 0.001);
        assertOriginalLayout();
    }

    @Test
    public void undoingAViewModeChangeRestoresMachinePositions() {
        ApiModelBox frame = ApiModelBox.createFromNodes("Pool", List.of(left, right), ApiModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        frame.setViewMode(ApiModelTypes.PoolView.EXPANDED_FRAME, graph);
        graph.addFrame(frame);

        ApiHistoryCommands.LayoutSnapshot before = ApiHistoryCommands.LayoutSnapshot.capture(graph, frame);
        frame.setViewMode(ApiModelTypes.PoolView.EMBEDDED_PANEL, graph);
        history.record(new ApiHistoryCommands.RestoreLayoutOnUndo(
                new ApiHistoryCommands.SetFrameViewMode(frame.getId(), ApiModelTypes.PoolView.EXPANDED_FRAME, ApiModelTypes.PoolView.EMBEDDED_PANEL), before));

        history.undo(graph);
        assertEquals(ApiModelTypes.PoolView.EXPANDED_FRAME, frame.getViewMode());
        assertOriginalLayout();
    }
}
