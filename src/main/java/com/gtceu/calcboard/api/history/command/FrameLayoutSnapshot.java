package com.gtceu.calcboard.api.history.command;

import com.gtceu.calcboard.api.model.CanvasGroupFrame;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.PoolViewMode;
import com.gtceu.calcboard.api.model.RecipeNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remembers where a frame and its machines sat on the canvas.
 * <p>
 * A shared machine panel restacks its machines every time it is drawn, which is never recorded in the undo history.
 * Capturing the layout before the panel exists is the only way to put the machines back.
 */
public final class FrameLayoutSnapshot {

    private record NodeBox(double x, double y, int width, int height) {}

    private final String frameId;
    private final PoolViewMode viewMode;
    private final double frameX;
    private final double frameY;
    private final double frameWidth;
    private final double frameHeight;
    private final double savedUnfoldedWidth;
    private final double savedUnfoldedHeight;
    private final Map<String, NodeBox> nodeBoxes = new LinkedHashMap<>();

    private FrameLayoutSnapshot(CanvasGroupFrame frame) {
        this.frameId = frame.getId();
        this.viewMode = frame.getViewMode();
        this.frameX = frame.getPosX();
        this.frameY = frame.getPosY();
        this.frameWidth = frame.getWidth();
        this.frameHeight = frame.getHeight();
        this.savedUnfoldedWidth = frame.getSavedUnfoldedWidth();
        this.savedUnfoldedHeight = frame.getSavedUnfoldedHeight();
    }

    /**
     * Captures the frame plus every machine it owns, either by membership or by sitting inside its bounds.
     */
    public static FrameLayoutSnapshot capture(FlowGraph graph, CanvasGroupFrame frame) {
        FrameLayoutSnapshot snapshot = new FrameLayoutSnapshot(frame);
        for (String nodeId : frame.getContainedNodeIds()) {
            snapshot.remember(graph.findNodeById(nodeId));
        }
        for (RecipeNode node : frame.getEnclosedNodes(graph.getNodes())) {
            snapshot.remember(node);
        }
        return snapshot;
    }

    private void remember(RecipeNode node) {
        if (node == null) return;
        nodeBoxes.put(node.getId(), new NodeBox(node.getPosX(), node.getPosY(), node.getCardWidth(), node.getCardHeight()));
    }

    public void restore(FlowGraph graph) {
        for (Map.Entry<String, NodeBox> entry : nodeBoxes.entrySet()) {
            RecipeNode node = graph.findNodeById(entry.getKey());
            if (node == null) continue;
            NodeBox box = entry.getValue();
            node.setPosX(box.x());
            node.setPosY(box.y());
            node.setCardWidth(box.width());
            node.setCardHeight(box.height());
        }

        CanvasGroupFrame frame = graph.findFrameById(frameId);
        if (frame == null) return;
        frame.setViewMode(viewMode);
        frame.setPos(frameX, frameY);
        frame.setWidth(frameWidth);
        frame.setHeight(frameHeight);
        frame.setSavedUnfoldedWidth(savedUnfoldedWidth);
        frame.setSavedUnfoldedHeight(savedUnfoldedHeight);
    }
}
