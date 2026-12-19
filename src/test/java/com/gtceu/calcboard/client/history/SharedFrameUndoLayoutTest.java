package com.gtceu.calcboard.client.history;

import com.gtceu.calcboard.api.history.BoardCommand;
import com.gtceu.calcboard.api.history.HistoryManager;
import com.gtceu.calcboard.api.history.command.FrameLayoutSnapshot;
import com.gtceu.calcboard.api.history.command.RestoreLayoutOnUndoCommand;
import com.gtceu.calcboard.api.history.command.SetFrameViewModeCommand;
import com.gtceu.calcboard.api.model.CanvasGroupFrame;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.IngredientStack;
import com.gtceu.calcboard.api.model.PoolViewMode;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.type.GTVoltageTier;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Undoing a shared machine frame must put the machines back, not leave them stacked as the panel drew them.
 */
public class SharedFrameUndoLayoutTest {

    private FlowGraph graph;
    private HistoryManager history;
    private RecipeNode left;
    private RecipeNode right;

    @BeforeEach
    public void setup() {
        graph = new FlowGraph();
        history = new HistoryManager();
        left = addCutter("Cutter A", 100, 100);
        right = addCutter("Cutter B", 500, 260);
    }

    private RecipeNode addCutter(String name, double x, double y) {
        RecipeNode node = RecipeNode.create(name, 100, 30, GTVoltageTier.LV);
        node.setPos(x, y);
        node.setCardWidth(260);
        node.setCardHeight(120);
        node.addInput(IngredientStack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1.0));
        graph.addNode(node);
        return node;
    }

    private void assertOriginalLayout() {
        assertNodeBox(left, 100, 100);
        assertNodeBox(right, 500, 260);
    }

    private static void assertNodeBox(RecipeNode node, double x, double y) {
        assertEquals(x, node.getPosX(), 0.001);
        assertEquals(y, node.getPosY(), 0.001);
        assertEquals(260, node.getCardWidth());
        assertEquals(120, node.getCardHeight());
    }

    @Test
    public void undoingANewSharedFrameRestoresMachinePositions() {
        CanvasGroupFrame frame = CanvasGroupFrame.createFromNodes("Pool", List.of(left, right), CanvasGroupFrame.COLOR_EMERALD);
        FrameLayoutSnapshot before = FrameLayoutSnapshot.capture(graph, frame);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);
        history.record(new RestoreLayoutOnUndoCommand(new BoardCommand.AddFramesCommand(frame, "Create Shared Machine Frame"), before));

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
        CanvasGroupFrame frame = CanvasGroupFrame.createFromNodes("Box", List.of(left, right), CanvasGroupFrame.COLOR_BLUE);
        graph.addFrame(frame);
        double width = frame.getWidth();
        double height = frame.getHeight();

        FrameLayoutSnapshot before = FrameLayoutSnapshot.capture(graph, frame);
        frame.setSharedMachineFrame(true);
        history.record(new RestoreLayoutOnUndoCommand(new BoardCommand.ModifyFramePropertiesCommand(
                frame.getId(), "Box", "Box", frame.getColor(), frame.getColor(), false, true), before));
        frame.relayoutEmbeddedCards(graph);

        history.undo(graph);
        assertFalse(frame.isSharedMachineFrame());
        assertEquals(PoolViewMode.EXPANDED_FRAME, frame.getViewMode());
        assertEquals(width, frame.getWidth(), 0.001);
        assertEquals(height, frame.getHeight(), 0.001);
        assertOriginalLayout();
    }

    @Test
    public void undoingAViewModeChangeRestoresMachinePositions() {
        CanvasGroupFrame frame = CanvasGroupFrame.createFromNodes("Pool", List.of(left, right), CanvasGroupFrame.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        frame.setViewMode(PoolViewMode.EXPANDED_FRAME, graph);
        graph.addFrame(frame);

        FrameLayoutSnapshot before = FrameLayoutSnapshot.capture(graph, frame);
        frame.setViewMode(PoolViewMode.EMBEDDED_PANEL, graph);
        history.record(new RestoreLayoutOnUndoCommand(
                new SetFrameViewModeCommand(frame.getId(), PoolViewMode.EXPANDED_FRAME, PoolViewMode.EMBEDDED_PANEL), before));

        history.undo(graph);
        assertEquals(PoolViewMode.EXPANDED_FRAME, frame.getViewMode());
        assertOriginalLayout();
    }
}
