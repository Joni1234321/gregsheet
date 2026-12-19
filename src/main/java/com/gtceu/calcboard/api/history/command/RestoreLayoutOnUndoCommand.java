package com.gtceu.calcboard.api.history.command;

import com.gtceu.calcboard.api.history.BoardCommand;
import com.gtceu.calcboard.api.model.FlowGraph;

/**
 * Wraps a command that makes a frame rearrange its machines, so undoing it also puts every machine back where it was.
 */
public class RestoreLayoutOnUndoCommand implements BoardCommand {
    private final BoardCommand delegate;
    private final FrameLayoutSnapshot layoutBefore;

    public RestoreLayoutOnUndoCommand(BoardCommand delegate, FrameLayoutSnapshot layoutBefore) {
        this.delegate = delegate;
        this.layoutBefore = layoutBefore;
    }

    @Override
    public void undo(FlowGraph graph) {
        if (graph == null) return;
        delegate.undo(graph);
        layoutBefore.restore(graph);
    }

    @Override
    public void redo(FlowGraph graph) {
        if (graph == null) return;
        delegate.redo(graph);
    }

    @Override
    public String getDescription() {
        return delegate.getDescription();
    }
}
