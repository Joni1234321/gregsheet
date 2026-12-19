package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Manages component selection state, bounding box marquee selection,
 * and bulk operations (delete, copy, cut, paste, duplicate) for ClientGuiScreen.
 */
public class ClientGuiSelection {
    private final Set<String> selectedNodeIds = new HashSet<>();
    private final Set<String> selectedNoteIds = new HashSet<>();
    private final Set<String> selectedFrameIds = new HashSet<>();
    private final Set<ClientGui.PortRef> selectedPorts = new HashSet<>();
    private ClientGui.PortRef lastSelectedPort = null;

    public Set<String> getSelectedNodeIds() {
        return selectedNodeIds;
    }

    public Set<String> getSelectedNoteIds() {
        return selectedNoteIds;
    }

    public Set<String> getSelectedFrameIds() {
        return selectedFrameIds;
    }

    public Set<ClientGui.PortRef> getSelectedPorts() {
        return selectedPorts;
    }

    public boolean isSelected(String id) {
        return id != null && (selectedNodeIds.contains(id) || selectedNoteIds.contains(id) || selectedFrameIds.contains(id));
    }

    public boolean isNodeSelected(String id) {
        return id != null && selectedNodeIds.contains(id);
    }

    public boolean isNoteSelected(String id) {
        return id != null && selectedNoteIds.contains(id);
    }

    public boolean isFrameSelected(String id) {
        return id != null && selectedFrameIds.contains(id);
    }

    public boolean isPortSelected(String nodeId, boolean isInput, int portIndex) {
        return nodeId != null && selectedPorts.contains(ClientGui.PortRef.of(nodeId, isInput, portIndex));
    }

    public boolean isPortSelected(ClientGui.PortRef port) {
        return port != null && selectedPorts.contains(port);
    }

    public boolean hasSelectedPorts() {
        return !selectedPorts.isEmpty();
    }

    public boolean isEmpty() {
        return selectedNodeIds.isEmpty() && selectedNoteIds.isEmpty() && selectedFrameIds.isEmpty() && selectedPorts.isEmpty();
    }

    public int size() {
        return selectedNodeIds.size() + selectedNoteIds.size() + selectedFrameIds.size() + selectedPorts.size();
    }

    public void select(String id, boolean multi) {
        if (!multi) {
            clear();
        }
        if (id != null) {
            selectedNodeIds.add(id);
        }
    }

    public void selectNote(String id, boolean multi) {
        if (!multi) {
            clear();
        }
        if (id != null) {
            selectedNoteIds.add(id);
        }
    }

    public void selectFrame(String id, boolean multi) {
        if (!multi) {
            clear();
        }
        if (id != null) {
            selectedFrameIds.add(id);
        }
    }

    public void deselectNode(String id) {
        if (id == null) return;
        selectedNodeIds.remove(id);
        selectedPorts.removeIf(p -> p.nodeId().equals(id));
    }

    public void toggle(String id) {
        if (id == null) return;
        if (selectedNodeIds.contains(id)) {
            selectedNodeIds.remove(id);
        } else {
            selectedNodeIds.add(id);
        }
    }

    public void toggleNote(String id) {
        if (id == null) return;
        if (selectedNoteIds.contains(id)) {
            selectedNoteIds.remove(id);
        } else {
            selectedNoteIds.add(id);
        }
    }

    public void toggleFrame(String id) {
        if (id == null) return;
        if (selectedFrameIds.contains(id)) {
            selectedFrameIds.remove(id);
        } else {
            selectedFrameIds.add(id);
        }
    }

    public void selectPort(String nodeId, boolean isInput, int portIndex, boolean multi) {
        if (!multi) {
            clear();
        }
        if (nodeId != null) {
            ClientGui.PortRef ref = ClientGui.PortRef.of(nodeId, isInput, portIndex);
            selectedPorts.add(ref);
            lastSelectedPort = ref;
        }
    }

    public void togglePort(String nodeId, boolean isInput, int portIndex) {
        if (nodeId == null) return;
        ClientGui.PortRef ref = ClientGui.PortRef.of(nodeId, isInput, portIndex);
        if (selectedPorts.contains(ref)) {
            selectedPorts.remove(ref);
            if (Objects.equals(lastSelectedPort, ref)) {
                lastSelectedPort = null;
            }
        } else {
            selectedPorts.add(ref);
            lastSelectedPort = ref;
        }
    }

    public void selectPortRange(String nodeId, boolean isInput, int targetPortIndex) {
        if (nodeId == null) return;
        if (lastSelectedPort != null && lastSelectedPort.nodeId().equals(nodeId) && lastSelectedPort.isInput() == isInput) {
            int start = Math.min(lastSelectedPort.portIndex(), targetPortIndex);
            int end = Math.max(lastSelectedPort.portIndex(), targetPortIndex);
            for (int i = start; i <= end; i++) {
                selectedPorts.add(ClientGui.PortRef.of(nodeId, isInput, i));
            }
        } else {
            selectPort(nodeId, isInput, targetPortIndex, true);
        }
    }

    public void clearPorts() {
        selectedPorts.clear();
        lastSelectedPort = null;
    }

    public void clear() {
        selectedNodeIds.clear();
        selectedNoteIds.clear();
        selectedFrameIds.clear();
        selectedPorts.clear();
        lastSelectedPort = null;
    }

    public void selectAll(ClientGui.ScreenContext screen) {
        clear();
        ApiModelGraph graph = screen.getGraph();
        if (graph != null) {
            for (ApiModelNode n : graph.getNodes()) {
                if (!graph.isNodeInFoldedOrEmbeddedFrame(n.getId())) {
                    selectedNodeIds.add(n.getId());
                }
            }
            for (ApiModelBox.Note note : graph.getStickyNotes()) {
                selectedNoteIds.add(note.getId());
            }
            for (ApiModelBox frame : graph.getFrames()) {
                selectedFrameIds.add(frame.getId());
            }
        }
        ClientTutorial.getInstance().onSelectAll();
    }

    public void deleteSelection(ClientGui.ScreenContext screen) {
        if (isEmpty()) return;
        ApiModelGraph graph = screen.getGraph();
        if (graph == null) return;

        int count = size();
        ApiHistory.Deleter.Result result = ApiHistory.Deleter.delete(graph, selectedNodeIds, selectedNoteIds, selectedFrameIds);
        if (result.command() != null) {
            screen.recordCommand(result.command());
        }

        clear();
        screen.rebuildBoardWidgets();
        screen.markSummaryDirty();

        for (ApiModelNode n : result.removedNodes()) {
            ClientTutorial.getInstance().onNodeRemoved(n);
        }

        screen.showToast(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.deleted_components", String.valueOf(count))));
    }

    public void copySelection(ClientGui.ScreenContext screen) {
        if (isEmpty()) {
            screen.getToolbarWidget().copyBlueprintToClipboard();
            return;
        }
        ApiModelGraph graph = screen.getGraph();
        if (graph == null) return;

        int count = size();
        ApiStorageNodes.Clipboard.getInstance().copy(graph, selectedNodeIds, selectedNoteIds, selectedFrameIds);
        screen.showToast(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.copied_components", String.valueOf(count))));
    }

    public void pasteSelection(ClientGui.ScreenContext screen, double canvasX, double canvasY) {
        ApiModelGraph graph = screen.getGraph();
        if (graph == null) return;

        if (!ApiStorageNodes.Clipboard.getInstance().hasContent()) {
            screen.getToolbarWidget().importBlueprintFromClipboard();
            return;
        }

        ApiStorageNodes.Clipboard.PasteResult res = ApiStorageNodes.Clipboard.getInstance().paste(graph, canvasX, canvasY);
        if (res.isEmpty()) return;

        List<ApiHistory.Command> commands = new ArrayList<>();
        if (!res.nodes().isEmpty() || !res.edges().isEmpty()) {
            commands.add(new ApiHistoryCommands.AddNodes(res.nodes(), res.edges(), "Paste nodes"));
        }
        if (!res.notes().isEmpty()) {
            commands.add(new ApiHistoryCommands.AddNotes(res.notes(), "Paste sticky notes"));
        }
        if (!res.frames().isEmpty()) {
            commands.add(new ApiHistoryCommands.AddFrames(res.frames(), "Paste frames"));
        }

        if (!commands.isEmpty()) {
            if (commands.size() == 1) {
                screen.recordCommand(commands.get(0));
            } else {
                screen.recordCommand(new ApiHistoryCommands.Compound(commands, "Paste " + res.size() + " components"));
            }
        }

        clear();
        for (ApiModelNode n : res.nodes()) {
            selectedNodeIds.add(n.getId());
        }
        for (ApiModelBox.Note note : res.notes()) {
            selectedNoteIds.add(note.getId());
        }
        for (ApiModelBox frame : res.frames()) {
            selectedFrameIds.add(frame.getId());
        }

        screen.rebuildBoardWidgets();
        screen.markSummaryDirty();
        ClientTutorial.getInstance().onPasted();

        screen.showToast(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.pasted_components", String.valueOf(res.size()))));
    }

    public void cutSelection(ClientGui.ScreenContext screen) {
        if (isEmpty()) return;
        ApiModelGraph graph = screen.getGraph();
        if (graph == null) return;

        int count = size();
        ApiStorageNodes.Clipboard.getInstance().copy(graph, selectedNodeIds, selectedNoteIds, selectedFrameIds);

        List<ApiModelNode> removedNodes = new ArrayList<>();
        List<ApiModelGraph.ConnectionEdge> removedEdges = new ArrayList<>();
        List<ApiModelBox.Note> removedNotes = new ArrayList<>();
        List<ApiModelBox> removedFrames = new ArrayList<>();

        for (ApiModelNode n : graph.getNodes()) {
            if (selectedNodeIds.contains(n.getId())) {
                removedNodes.add(n);
            }
        }
        for (ApiModelGraph.ConnectionEdge e : graph.getConnections()) {
            if (selectedNodeIds.contains(e.fromNodeId()) || selectedNodeIds.contains(e.toNodeId())) {
                removedEdges.add(e);
            }
        }
        for (ApiModelBox.Note note : graph.getStickyNotes()) {
            if (selectedNoteIds.contains(note.getId())) {
                removedNotes.add(note);
            }
        }
        for (ApiModelBox frame : graph.getFrames()) {
            if (selectedFrameIds.contains(frame.getId())) {
                removedFrames.add(frame);
            }
        }

        for (ApiModelNode n : removedNodes) {
            graph.removeNode(n.getId());
            if (n.isModule() && n.getSubPageId() != null) {
                com.gtceu.calcboard.ApiSolverModules.removeModuleSubPageSafely(n.getSubPageId());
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

        List<ApiHistory.Command> commands = new ArrayList<>();
        if (!removedNodes.isEmpty() || !removedEdges.isEmpty()) {
            commands.add(new ApiHistoryCommands.RemoveNodes(removedNodes, removedEdges, "Cut nodes"));
        }
        if (!removedNotes.isEmpty()) {
            commands.add(new ApiHistoryCommands.RemoveNotes(removedNotes, "Cut sticky notes"));
        }
        if (!removedFrames.isEmpty()) {
            commands.add(new ApiHistoryCommands.RemoveFrames(removedFrames, "Cut frames"));
        }

        if (!commands.isEmpty()) {
            if (commands.size() == 1) {
                screen.recordCommand(commands.get(0));
            } else {
                screen.recordCommand(new ApiHistoryCommands.Compound(commands, "Cut " + count + " components"));
            }
        }

        clear();
        screen.rebuildBoardWidgets();
        screen.markSummaryDirty();
        ClientTutorial.getInstance().onCut();

        screen.showToast(Component.literal("§6✂ ").append(Component.translatable("message.gtcalcboard.cut_components", String.valueOf(count))));
    }

    public void duplicateSelection(ClientGui.ScreenContext screen, double mouseX, double mouseY) {
        if (isEmpty()) return;
        ApiModelGraph graph = screen.getGraph();
        if (graph == null) return;

        ApiStorageNodes.Clipboard.getInstance().copy(graph, selectedNodeIds, selectedNoteIds, selectedFrameIds);
        double canvasX = screen.toCanvasX(mouseX) + 30.0;
        double canvasY = screen.toCanvasY(mouseY) + 30.0;
        pasteSelection(screen, canvasX, canvasY);
    }
}



