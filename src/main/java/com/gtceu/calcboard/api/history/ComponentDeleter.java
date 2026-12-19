package com.gtceu.calcboard.api.history;

import com.gtceu.calcboard.api.model.CanvasGroupFrame;
import com.gtceu.calcboard.api.model.CanvasStickyNote;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.solver.FlowGraphModuleHandler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Deletes machines, notes and boxes from a board, the same way for the in-game board and the web board.
 * Grouped machines go together with their box, and a module's sub-page goes with the module.
 */
public final class ComponentDeleter {

    /** {@code command} is null when nothing was deleted. It is already applied, so only record it. */
    public record Result(BoardCommand command, List<RecipeNode> removedNodes) {}

    private ComponentDeleter() {}

    public static Result delete(FlowGraph graph, Set<String> nodeIds, Set<String> noteIds, Set<String> frameIds) {
        int count = nodeIds.size() + noteIds.size() + frameIds.size();
        List<RecipeNode> removedNodes = new ArrayList<>();
        List<FlowGraph.ConnectionEdge> removedEdges = new ArrayList<>();
        List<CanvasStickyNote> removedNotes = new ArrayList<>();
        List<CanvasGroupFrame> removedFrames = new ArrayList<>();

        Set<String> allTargetNodeIds = new HashSet<>(nodeIds);
        for (RecipeNode n : graph.getNodes()) {
            if (nodeIds.contains(n.getId()) && n.isCompoundNode()) {
                for (RecipeNode sib : graph.findCompoundSiblingNodes(n.getCompoundGroupId())) {
                    allTargetNodeIds.add(sib.getId());
                }
                CanvasGroupFrame cFrame = graph.findCompoundFrame(n.getCompoundGroupId());
                if (cFrame != null && !frameIds.contains(cFrame.getId())) {
                    removedFrames.add(cFrame);
                }
            }
        }
        for (CanvasGroupFrame frame : graph.getFrames()) {
            if (!frameIds.contains(frame.getId())) {
                continue;
            }
            if (!removedFrames.contains(frame)) {
                removedFrames.add(frame);
            }
            if (frame.isCompoundFrame()) {
                for (RecipeNode sib : graph.findCompoundSiblingNodes(frame.getCompoundGroupId())) {
                    allTargetNodeIds.add(sib.getId());
                }
            }
        }

        for (RecipeNode n : graph.getNodes()) {
            if (allTargetNodeIds.contains(n.getId())) {
                removedNodes.add(n);
            }
        }
        for (FlowGraph.ConnectionEdge e : graph.getConnections()) {
            if (allTargetNodeIds.contains(e.fromNodeId()) || allTargetNodeIds.contains(e.toNodeId())) {
                removedEdges.add(e);
            }
        }
        for (CanvasStickyNote note : graph.getStickyNotes()) {
            if (noteIds.contains(note.getId())) {
                removedNotes.add(note);
            }
        }

        for (RecipeNode n : removedNodes) {
            graph.removeNode(n.getId());
            if (n.isModule() && n.getSubPageId() != null) {
                FlowGraphModuleHandler.removeModuleSubPageSafely(n.getSubPageId());
            }
        }
        for (FlowGraph.ConnectionEdge e : removedEdges) {
            graph.removeConnection(e);
        }
        for (CanvasStickyNote note : removedNotes) {
            graph.removeStickyNote(note);
        }
        for (CanvasGroupFrame frame : removedFrames) {
            graph.removeFrame(frame);
        }

        List<BoardCommand> commands = new ArrayList<>();
        if (!removedNodes.isEmpty() || !removedEdges.isEmpty()) {
            commands.add(new BoardCommand.RemoveNodesCommand(removedNodes, removedEdges, "Delete nodes"));
        }
        if (!removedNotes.isEmpty()) {
            commands.add(new BoardCommand.RemoveStickyNotesCommand(removedNotes, "Delete notes"));
        }
        if (!removedFrames.isEmpty()) {
            commands.add(new BoardCommand.RemoveFramesCommand(removedFrames, "Delete frames"));
        }

        BoardCommand command = null;
        if (commands.size() == 1) {
            command = commands.get(0);
        } else if (!commands.isEmpty()) {
            command = new BoardCommand.CompoundCommand(commands, "Delete " + count + " components");
        }
        return new Result(command, removedNodes);
    }
}
