package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
        addAfterClear(selectedNodeIds, id, multi);
    }

    public void selectNote(String id, boolean multi) {
        addAfterClear(selectedNoteIds, id, multi);
    }

    public void selectFrame(String id, boolean multi) {
        addAfterClear(selectedFrameIds, id, multi);
    }

    private void addAfterClear(Set<String> set, String id, boolean multi) {
        if (!multi) clear();
        if (id != null) set.add(id);
    }

    public void deselectNode(String id) {
        if (id == null) return;
        selectedNodeIds.remove(id);
        selectedPorts.removeIf(p -> p.nodeId().equals(id));
    }

    public void toggle(String id) {
        flip(selectedNodeIds, id);
    }

    public void toggleNote(String id) {
        flip(selectedNoteIds, id);
    }

    public void toggleFrame(String id) {
        flip(selectedFrameIds, id);
    }

    private static void flip(Set<String> set, String id) {
        if (id != null && !set.remove(id)) set.add(id);
    }

    public void selectPort(String nodeId, boolean isInput, int portIndex, boolean multi) {
        if (!multi) clear();
        if (nodeId != null) {
            lastSelectedPort = ClientGui.PortRef.of(nodeId, isInput, portIndex);
            selectedPorts.add(lastSelectedPort);
        }
    }

    public void togglePort(String nodeId, boolean isInput, int portIndex) {
        if (nodeId == null) return;
        ClientGui.PortRef ref = ClientGui.PortRef.of(nodeId, isInput, portIndex);
        if (selectedPorts.remove(ref)) {
            if (ref.equals(lastSelectedPort)) lastSelectedPort = null;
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
        CoreModelGraph graph = screen.getGraph();
        if (graph != null) {
            for (CoreModelNode n : graph.getNodes()) {
                if (!graph.isNodeInFoldedOrEmbeddedFrame(n.getId())) selectedNodeIds.add(n.getId());
            }
            graph.getStickyNotes().forEach(note -> selectedNoteIds.add(note.getId()));
            graph.getFrames().forEach(frame -> selectedFrameIds.add(frame.getId()));
        }
        ClientTutorial.getInstance().onSelectAll();
    }

    public void deleteSelection(ClientGui.ScreenContext screen) {
        if (isEmpty()) return;
        CoreModelGraph graph = screen.getGraph();
        if (graph == null) return;

        int count = size();
        CoreHistory.Deleter.Result result = CoreHistory.Deleter.delete(graph, selectedNodeIds, selectedNoteIds, selectedFrameIds);
        if (result.command() != null) screen.recordCommand(result.command());

        clear();
        screen.rebuildBoardWidgets();
        screen.markSummaryDirty();

        result.removedNodes().forEach(ClientTutorial.getInstance()::onNodeRemoved);

        screen.showToast(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.deleted_components", String.valueOf(count))));
    }

    public void copySelection(ClientGui.ScreenContext screen) {
        if (isEmpty()) {
            screen.getToolbarWidget().copyBlueprintToClipboard();
            return;
        }
        CoreModelGraph graph = screen.getGraph();
        if (graph == null) return;

        int count = size();
        CoreStorageNodes.Clipboard.getInstance().copy(graph, selectedNodeIds, selectedNoteIds, selectedFrameIds);
        screen.showToast(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.copied_components", String.valueOf(count))));
    }

    public void pasteSelection(ClientGui.ScreenContext screen, double canvasX, double canvasY) {
        CoreModelGraph graph = screen.getGraph();
        if (graph == null) return;

        if (!CoreStorageNodes.Clipboard.getInstance().hasContent()) {
            screen.getToolbarWidget().importBlueprintFromClipboard();
            return;
        }

        CoreStorageNodes.Clipboard.PasteResult res = CoreStorageNodes.Clipboard.getInstance().paste(graph, canvasX, canvasY);
        if (res.isEmpty()) return;

        List<CoreHistory.Command> commands = new ArrayList<>();
        if (!res.nodes().isEmpty() || !res.edges().isEmpty()) {
            commands.add(new CoreHistoryCommands.AddNodes(res.nodes(), res.edges(), "Paste nodes"));
        }
        if (!res.notes().isEmpty()) {
            commands.add(new CoreHistoryCommands.AddNotes(res.notes(), "Paste sticky notes"));
        }
        if (!res.frames().isEmpty()) {
            commands.add(new CoreHistoryCommands.AddFrames(res.frames(), "Paste frames"));
        }

        recordAll(screen, commands, "Paste " + res.size() + " components");

        clear();
        res.nodes().forEach(n -> selectedNodeIds.add(n.getId()));
        res.notes().forEach(note -> selectedNoteIds.add(note.getId()));
        res.frames().forEach(frame -> selectedFrameIds.add(frame.getId()));

        screen.rebuildBoardWidgets();
        screen.markSummaryDirty();
        ClientTutorial.getInstance().onPasted();

        screen.showToast(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.pasted_components", String.valueOf(res.size()))));
    }

    public void cutSelection(ClientGui.ScreenContext screen) {
        if (isEmpty()) return;
        CoreModelGraph graph = screen.getGraph();
        if (graph == null) return;

        int count = size();
        CoreStorageNodes.Clipboard.getInstance().copy(graph, selectedNodeIds, selectedNoteIds, selectedFrameIds);

        List<CoreModelNode> removedNodes = graph.getNodes().stream()
                .filter(n -> selectedNodeIds.contains(n.getId())).toList();
        List<CoreModelGraph.ConnectionEdge> removedEdges = graph.getConnections().stream()
                .filter(e -> selectedNodeIds.contains(e.fromNodeId()) || selectedNodeIds.contains(e.toNodeId())).toList();
        List<CoreModelBox.Note> removedNotes = graph.getStickyNotes().stream()
                .filter(note -> selectedNoteIds.contains(note.getId())).toList();
        List<CoreModelBox> removedFrames = graph.getFrames().stream()
                .filter(frame -> selectedFrameIds.contains(frame.getId())).toList();

        for (CoreModelNode n : removedNodes) {
            graph.removeNode(n.getId());
            if (n.isModule() && n.getSubPageId() != null) {
                CoreSolverModules.removeModuleSubPageSafely(n.getSubPageId());
            }
        }
        removedEdges.forEach(graph::removeConnection);
        removedNotes.forEach(graph::removeStickyNote);
        removedFrames.forEach(graph::removeFrame);

        List<CoreHistory.Command> commands = new ArrayList<>();
        if (!removedNodes.isEmpty() || !removedEdges.isEmpty()) {
            commands.add(new CoreHistoryCommands.RemoveNodes(removedNodes, removedEdges, "Cut nodes"));
        }
        if (!removedNotes.isEmpty()) {
            commands.add(new CoreHistoryCommands.RemoveNotes(removedNotes, "Cut sticky notes"));
        }
        if (!removedFrames.isEmpty()) {
            commands.add(new CoreHistoryCommands.RemoveFrames(removedFrames, "Cut frames"));
        }

        recordAll(screen, commands, "Cut " + count + " components");

        clear();
        screen.rebuildBoardWidgets();
        screen.markSummaryDirty();
        ClientTutorial.getInstance().onCut();

        screen.showToast(Component.literal("§6✂ ").append(Component.translatable("message.gtcalcboard.cut_components", String.valueOf(count))));
    }

    public void duplicateSelection(ClientGui.ScreenContext screen, double mouseX, double mouseY) {
        if (isEmpty()) return;
        CoreModelGraph graph = screen.getGraph();
        if (graph == null) return;

        CoreStorageNodes.Clipboard.getInstance().copy(graph, selectedNodeIds, selectedNoteIds, selectedFrameIds);
        pasteSelection(screen, screen.toCanvasX(mouseX) + 30.0, screen.toCanvasY(mouseY) + 30.0);
    }

    private static void recordAll(ClientGui.ScreenContext screen, List<CoreHistory.Command> commands, String label) {
        if (commands.size() == 1) {
            screen.recordCommand(commands.get(0));
        } else if (!commands.isEmpty()) {
            screen.recordCommand(new CoreHistoryCommands.Compound(commands, label));
        }
    }
}
