package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.resources.ResourceLocation;

/**
 * Manages the per-page Undo and Redo command history using a lightweight vector/delta model.
 */
public class ApiHistory {
    private static final int MAX_HISTORY = 100;

    private final Deque<Command> undoStack = new ArrayDeque<>();
    private final Deque<Command> redoStack = new ArrayDeque<>();

    public void record(Command command) {
        if (command == null) return;
        undoStack.push(command);
        redoStack.clear();
        while (undoStack.size() > MAX_HISTORY) {
            undoStack.removeLast();
        }
    }

    public Command undo(ApiModelGraph graph) {
        if (undoStack.isEmpty() || graph == null) return null;
        Command cmd = undoStack.pop();
        cmd.undo(graph);
        redoStack.push(cmd);
        return cmd;
    }

    public Command redo(ApiModelGraph graph) {
        if (redoStack.isEmpty() || graph == null) return null;
        Command cmd = redoStack.pop();
        cmd.redo(graph);
        undoStack.push(cmd);
        return cmd;
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }

    /**
     * Represents a lightweight, vector/delta-based reversible action on a Calculator Board ApiModelGraph.
     * Concrete command implementations are located in {@link com.gtceu.calcboard.api.history.command}.
     */
    public interface Command {

        void undo(ApiModelGraph graph);

        void redo(ApiModelGraph graph);

        String getDescription();
    }

    /**
     * Deletes machines, notes and boxes from a board, the same way for the in-game board and the web board.
     * Grouped machines go together with their box, and a module's sub-page goes with the module.
     */
    public static final class Deleter {

        /** {@code command} is null when nothing was deleted. It is already applied, so only record it. */
        public record Result(Command command, List<ApiModelNode> removedNodes) {}

        private Deleter() {}

        public static Result delete(ApiModelGraph graph, Set<String> nodeIds, Set<String> noteIds, Set<String> frameIds) {
            int count = nodeIds.size() + noteIds.size() + frameIds.size();
            List<ApiModelNode> removedNodes = new ArrayList<>();
            List<ApiModelGraph.ConnectionEdge> removedEdges = new ArrayList<>();
            List<ApiModelBox.Note> removedNotes = new ArrayList<>();
            List<ApiModelBox> removedFrames = new ArrayList<>();

            Set<String> allTargetNodeIds = new HashSet<>(nodeIds);
            for (ApiModelNode n : graph.getNodes()) {
                if (nodeIds.contains(n.getId()) && n.isCompoundNode()) {
                    for (ApiModelNode sib : graph.findCompoundSiblingNodes(n.getCompoundGroupId())) {
                        allTargetNodeIds.add(sib.getId());
                    }
                    ApiModelBox cFrame = graph.findCompoundFrame(n.getCompoundGroupId());
                    if (cFrame != null && !frameIds.contains(cFrame.getId())) {
                        removedFrames.add(cFrame);
                    }
                }
            }
            for (ApiModelBox frame : graph.getFrames()) {
                if (!frameIds.contains(frame.getId())) {
                    continue;
                }
                if (!removedFrames.contains(frame)) {
                    removedFrames.add(frame);
                }
                if (frame.isCompoundFrame()) {
                    for (ApiModelNode sib : graph.findCompoundSiblingNodes(frame.getCompoundGroupId())) {
                        allTargetNodeIds.add(sib.getId());
                    }
                }
            }

            for (ApiModelNode n : graph.getNodes()) {
                if (allTargetNodeIds.contains(n.getId())) {
                    removedNodes.add(n);
                }
            }
            for (ApiModelGraph.ConnectionEdge e : graph.getConnections()) {
                if (allTargetNodeIds.contains(e.fromNodeId()) || allTargetNodeIds.contains(e.toNodeId())) {
                    removedEdges.add(e);
                }
            }
            for (ApiModelBox.Note note : graph.getStickyNotes()) {
                if (noteIds.contains(note.getId())) {
                    removedNotes.add(note);
                }
            }

            for (ApiModelNode n : removedNodes) {
                graph.removeNode(n.getId());
                if (n.isModule() && n.getSubPageId() != null) {
                    ApiSolverModules.removeModuleSubPageSafely(n.getSubPageId());
                }
            }
            for (ApiModelGraph.ConnectionEdge e : removedEdges) {
                graph.removeConnection(e);
            }
            for (ApiModelBox.Note note : removedNotes) {
                graph.removeStickyNote(note);
            }
            for (ApiModelBox frame : removedFrames) {
                graph.removeFrame(frame);
            }

            List<Command> commands = new ArrayList<>();
            if (!removedNodes.isEmpty() || !removedEdges.isEmpty()) {
                commands.add(new ApiHistoryCommands.RemoveNodes(removedNodes, removedEdges, "Delete nodes"));
            }
            if (!removedNotes.isEmpty()) {
                commands.add(new ApiHistoryCommands.RemoveNotes(removedNotes, "Delete notes"));
            }
            if (!removedFrames.isEmpty()) {
                commands.add(new ApiHistoryCommands.RemoveFrames(removedFrames, "Delete frames"));
            }

            Command command = null;
            if (commands.size() == 1) {
                command = commands.get(0);
            } else if (!commands.isEmpty()) {
                command = new ApiHistoryCommands.Compound(commands, "Delete " + count + " components");
            }
            return new Result(command, removedNodes);
        }
    }
}
