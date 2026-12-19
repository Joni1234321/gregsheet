package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.resources.ResourceLocation;

public final class ApiHistoryCommands {
    private ApiHistoryCommands() {}

    /**
     * Addition of one or more group frames.
     */
    public static class AddFrames implements ApiHistory.Command {
        private final List<ApiModelBox> frames;
        private final String description;

        public AddFrames(List<ApiModelBox> frames, String description) {
            this.frames = new ArrayList<>(frames);
            this.description = description;
        }

        public AddFrames(ApiModelBox frame, String description) {
            this(List.of(frame), description);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (ApiModelBox frame : frames) {
                graph.removeFrame(frame);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (ApiModelBox frame : frames) {
                if (!graph.getFrames().contains(frame)) {
                    graph.addFrame(frame);
                }
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Add " + frames.size() + " frames";
        }
    }

    /**
     * Addition of one or more recipe nodes and their internal connections.
     */
    public static class AddNodes implements ApiHistory.Command {
        private final List<ApiModelNode> nodes;
        private final List<ApiModelGraph.ConnectionEdge> edges;
        private final String description;

        public AddNodes(List<ApiModelNode> nodes, List<ApiModelGraph.ConnectionEdge> edges, String description) {
            this.nodes = new ArrayList<>(nodes);
            this.edges = edges != null ? new ArrayList<>(edges) : Collections.emptyList();
            this.description = description;
        }

        public AddNodes(ApiModelNode node, String description) {
            this(List.of(node), Collections.emptyList(), description);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (ApiModelGraph.ConnectionEdge e : edges) {
                graph.removeConnection(e);
            }
            for (ApiModelNode n : nodes) {
                graph.removeNode(n);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (ApiModelNode n : nodes) {
                if (!graph.getNodes().contains(n)) {
                    graph.addNode(n);
                }
            }
            for (ApiModelGraph.ConnectionEdge e : edges) {
                graph.addConnection(e);
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Add " + nodes.size() + " components";
        }
    }

    public static class AddRecipeToSharedFrame implements ApiHistory.Command {
        private final String frameId;
        private final ApiModelNode node;
        private final double assignedMachineCount;
        private final String description;

        public AddRecipeToSharedFrame(String frameId, ApiModelNode node, double assignedMachineCount, String description) {
            this.frameId = frameId;
            this.node = node;
            this.assignedMachineCount = assignedMachineCount;
            this.description = description;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            if (graph == null) return;
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.removeRecipe(node.getId(), graph);
            } else {
                graph.removeNode(node);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            if (graph == null) return;
            if (!graph.getNodes().contains(node)) {
                graph.addNode(node);
            }
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.addRecipeInline(node, graph);
                node.setMachineCount(assignedMachineCount);
                if (frame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL) {
                    frame.relayoutEmbeddedCards(graph);
                }
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Add Recipe to Shared Frame";
        }
    }

    /**
     * Addition of one or more sticky notes.
     */
    public static class AddNotes implements ApiHistory.Command {
        private final List<ApiModelBox.Note> notes;
        private final String description;

        public AddNotes(List<ApiModelBox.Note> notes, String description) {
            this.notes = new ArrayList<>(notes);
            this.description = description;
        }

        public AddNotes(ApiModelBox.Note note, String description) {
            this(List.of(note), description);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (ApiModelBox.Note note : notes) {
                graph.removeStickyNote(note);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (ApiModelBox.Note note : notes) {
                if (!graph.getStickyNotes().contains(note)) {
                    graph.addStickyNote(note);
                }
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Add " + notes.size() + " sticky notes";
        }
    }

    public static class ChangeTiers implements ApiHistory.Command {

        public record NodeTierSnapshot(
                String nodeId,
                ApiModelTypes.Voltage targetTier,
                ResourceLocation machineIcon,
                List<ApiCatalogAddon> addons
        ) {
            public static NodeTierSnapshot of(ApiModelNode node) {
                List<ApiCatalogAddon> addonCopies = new ArrayList<>();
                for (ApiCatalogAddon a : node.getAddons()) {
                    addonCopies.add(a.copy());
                }
                return new NodeTierSnapshot(node.getId(), node.getTargetTier(), node.getMachineIcon(), addonCopies);
            }

            public void applyTo(ApiModelNode node) {
                node.getAddons().clear();
                for (ApiCatalogAddon a : addons) {
                    node.getAddons().add(a.copy());
                }
                ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
                if (adapter != null) {
                    adapter.onAddonsUpdated(node);
                }
                node.setTargetTier(targetTier);
                if (machineIcon != null) {
                    node.setMachineIcon(machineIcon);
                }
                node.markOverclockDirty();
            }
        }

        private final List<NodeTierSnapshot> previousSnapshots;
        private final List<NodeTierSnapshot> newSnapshots;
        private final ApiModelTypes.Voltage targetTier;

        public ChangeTiers(
                List<NodeTierSnapshot> previousSnapshots,
                List<NodeTierSnapshot> newSnapshots,
                ApiModelTypes.Voltage targetTier
        ) {
            this.previousSnapshots = Collections.unmodifiableList(new ArrayList<>(previousSnapshots));
            this.newSnapshots = Collections.unmodifiableList(new ArrayList<>(newSnapshots));
            this.targetTier = targetTier;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            applySnapshots(graph, previousSnapshots);
        }

        @Override
        public void redo(ApiModelGraph graph) {
            applySnapshots(graph, newSnapshots);
        }

        private void applySnapshots(ApiModelGraph graph, List<NodeTierSnapshot> snapshots) {
            for (NodeTierSnapshot snap : snapshots) {
                ApiModelNode node = graph.findNodeById(snap.nodeId());
                if (node == null) continue;
                snap.applyTo(node);
                if (node.isCompoundNode()) {
                    graph.syncCompoundParameters(node);
                }
            }
            graph.invalidatePortStatsCache();
        }

        @Override
        public String getDescription() {
            return "Batch apply " + (targetTier != null ? targetTier.getName() : "tier") + " to " + newSnapshots.size() + " nodes";
        }

        public ApiModelTypes.Voltage getTargetTier() {
            return targetTier;
        }
    }

    /**
     * Batch command aggregating multiple individual commands (e.g. Auto Ratio, Auto Connect, Max Flow).
     */
    public static class Compound implements ApiHistory.Command {
        private final List<ApiHistory.Command> commands;
        private final String description;

        public Compound(List<ApiHistory.Command> commands, String description) {
            this.commands = new ArrayList<>(commands);
            this.description = description;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (int i = commands.size() - 1; i >= 0; i--) {
                commands.get(i).undo(graph);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (ApiHistory.Command cmd : commands) {
                cmd.redo(graph);
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Batch operation (" + commands.size() + " actions)";
        }
    }

    /**
     * Wire connection creation (with optional machine count delta for Shift-drag balance).
     */
    public static class ConnectWire implements ApiHistory.Command {
        private final ApiModelGraph.ConnectionEdge edge;
        private final String scaledNodeId;
        private final Double oldMachineCount;
        private final Double newMachineCount;

        public ConnectWire(ApiModelGraph.ConnectionEdge edge, String scaledNodeId, Double oldMachineCount, Double newMachineCount) {
            this.edge = edge;
            this.scaledNodeId = scaledNodeId;
            this.oldMachineCount = oldMachineCount;
            this.newMachineCount = newMachineCount;
        }

        public ConnectWire(ApiModelGraph.ConnectionEdge edge) {
            this(edge, null, null, null);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            graph.removeConnection(edge);
            if (scaledNodeId != null && oldMachineCount != null) {
                ApiModelNode node = graph.findNodeById(scaledNodeId);
                if (node != null) {
                    node.setMachineCount(oldMachineCount);
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            graph.addConnection(edge);
            if (scaledNodeId != null && newMachineCount != null) {
                ApiModelNode node = graph.findNodeById(scaledNodeId);
                if (node != null) {
                    node.setMachineCount(newMachineCount);
                }
            }
        }

        @Override
        public String getDescription() {
            return "Connect wire";
        }
    }

    /**
     * Wire severance / disconnection.
     */
    public static class DisconnectWire implements ApiHistory.Command {
        private final ApiModelGraph.ConnectionEdge edge;

        public DisconnectWire(ApiModelGraph.ConnectionEdge edge) {
            this.edge = edge;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            graph.addConnection(edge);
        }

        @Override
        public void redo(ApiModelGraph graph) {
            graph.removeConnection(edge);
        }

        @Override
        public String getDescription() {
            return "Disconnect wire";
        }
    }

    /**
     * Expansion of a compound module back into its constituent machines.
     */
    public static class ExpandModule implements ApiHistory.Command {
        private final ApiModelNode moduleNode;
        private final List<ApiModelNode> expandedNodes;
        private final List<ApiModelGraph.ConnectionEdge> restoredEdges;
        private final List<ApiModelGraph.ConnectionEdge> moduleEdges;
        private final List<ApiModelBox> expandedFrames;
        private final List<ApiModelBox.Note> expandedNotes;
        private final ApiStoragePages.Page capturedSubPage;

        public ExpandModule(
                ApiModelNode moduleNode,
                List<ApiModelNode> expandedNodes,
                List<ApiModelGraph.ConnectionEdge> restoredEdges,
                List<ApiModelGraph.ConnectionEdge> moduleEdges,
                List<ApiModelBox> expandedFrames,
                List<ApiModelBox.Note> expandedNotes,
                ApiStoragePages.Page capturedSubPage
        ) {
            this.moduleNode = moduleNode;
            this.expandedNodes = new ArrayList<>(expandedNodes);
            this.restoredEdges = new ArrayList<>(restoredEdges);
            this.moduleEdges = new ArrayList<>(moduleEdges);
            this.expandedFrames = expandedFrames != null ? new ArrayList<>(expandedFrames) : Collections.emptyList();
            this.expandedNotes = expandedNotes != null ? new ArrayList<>(expandedNotes) : Collections.emptyList();
            this.capturedSubPage = capturedSubPage != null ? capturedSubPage
                    : ((moduleNode != null && moduleNode.getSubPageId() != null)
                            ? com.gtceu.calcboard.ApiStorage.PageRegistry.resolvePage(moduleNode.getSubPageId())
                            : null);
        }

        public ExpandModule(
                ApiModelNode moduleNode,
                List<ApiModelNode> expandedNodes,
                List<ApiModelGraph.ConnectionEdge> restoredEdges,
                List<ApiModelGraph.ConnectionEdge> moduleEdges,
                List<ApiModelBox> expandedFrames,
                List<ApiModelBox.Note> expandedNotes
        ) {
            this(moduleNode, expandedNodes, restoredEdges, moduleEdges, expandedFrames, expandedNotes, null);
        }

        public ExpandModule(ApiModelNode moduleNode, List<ApiModelNode> expandedNodes, List<ApiModelGraph.ConnectionEdge> restoredEdges, List<ApiModelGraph.ConnectionEdge> moduleEdges) {
            this(moduleNode, expandedNodes, restoredEdges, moduleEdges,
                    moduleNode != null && moduleNode.getSubGraph() != null ? moduleNode.getSubGraph().getFrames() : Collections.emptyList(),
                    moduleNode != null && moduleNode.getSubGraph() != null ? moduleNode.getSubGraph().getStickyNotes() : Collections.emptyList(),
                    null);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (ApiModelNode n : expandedNodes) {
                graph.removeNode(n);
            }
            for (ApiModelGraph.ConnectionEdge e : restoredEdges) {
                graph.removeConnection(e);
            }
            for (ApiModelBox f : expandedFrames) {
                graph.removeFrame(f);
            }
            for (ApiModelBox.Note note : expandedNotes) {
                graph.removeStickyNote(note);
            }
            if (!graph.getNodes().contains(moduleNode)) {
                graph.addNode(moduleNode);
            }
            for (ApiModelGraph.ConnectionEdge e : moduleEdges) {
                graph.addConnection(e);
            }
            restoreSubPage();
        }

        @Override
        public void redo(ApiModelGraph graph) {
            graph.removeNode(moduleNode);
            for (ApiModelGraph.ConnectionEdge e : moduleEdges) {
                graph.removeConnection(e);
            }
            for (ApiModelNode n : expandedNodes) {
                if (!graph.getNodes().contains(n)) {
                    graph.addNode(n);
                }
            }
            for (ApiModelGraph.ConnectionEdge e : restoredEdges) {
                graph.addConnection(e);
            }
            for (ApiModelBox f : expandedFrames) {
                if (!graph.getFrames().contains(f)) {
                    graph.addFrame(f);
                }
            }
            for (ApiModelBox.Note note : expandedNotes) {
                if (!graph.getStickyNotes().contains(note)) {
                    graph.addStickyNote(note);
                }
            }
            cleanUpSubPage();
        }

        private void restoreSubPage() {
            if (capturedSubPage == null) return;
            com.gtceu.calcboard.ApiStorage.PageRegistry.restoreModuleSubPage(capturedSubPage);
        }

        private void cleanUpSubPage() {
            String subPageId = capturedSubPage != null ? capturedSubPage.getId() : (moduleNode != null ? moduleNode.getSubPageId() : null);
            if (subPageId != null) {
                com.gtceu.calcboard.ApiStorage.PageRegistry.removeModuleSubPage(subPageId);
            }
        }

        @Override
        public String getDescription() {
            return "Expand Module into " + expandedNodes.size() + " components";
        }
    }

    /**
     * Reversible command for flipping the horizontal orientation of a group frame
     * and all of its enclosed member nodes.
     */
    public static class FlipFrame implements ApiHistory.Command {

        private final String frameId;
        private final boolean previousFlipped;
        private final boolean newFlipped;

        /**
         * Constructs a new frame flipping command.
         *
         * @param frameId         target frame unique identifier
         * @param previousFlipped horizontal flip state before execution
         * @param newFlipped      horizontal flip state after execution
         */
        public FlipFrame(String frameId, boolean previousFlipped, boolean newFlipped) {
            this.frameId = frameId;
            this.previousFlipped = previousFlipped;
            this.newFlipped = newFlipped;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            if (graph == null) return;
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setFlipped(previousFlipped);
                for (ApiModelNode sub : frame.getSubNodes(graph)) {
                    if (sub != null) {
                        sub.setFlipped(previousFlipped);
                    }
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            if (graph == null) return;
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setFlipped(newFlipped);
                for (ApiModelNode sub : frame.getSubNodes(graph)) {
                    if (sub != null) {
                        sub.setFlipped(newFlipped);
                    }
                }
            }
        }

        @Override
        public String getDescription() {
            return "Flip Frame " + (newFlipped ? "RTL" : "LTR");
        }
    }

    /**
     * Reversible command for horizontally flipping one or more nodes.
     */
    public static class FlipNodes implements ApiHistory.Command {
        private final Map<String, Boolean> previousStates;
        private final Map<String, Boolean> newStates;

        public FlipNodes(Map<String, Boolean> previousStates, Map<String, Boolean> newStates) {
            this.previousStates = new HashMap<>(previousStates);
            this.newStates = new HashMap<>(newStates);
        }

        public FlipNodes(ApiModelNode node, boolean previousState, boolean newState) {
            this(Map.of(node.getId(), previousState), Map.of(node.getId(), newState));
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (Map.Entry<String, Boolean> entry : previousStates.entrySet()) {
                ApiModelNode node = graph.findNodeById(entry.getKey());
                if (node != null) {
                    node.setFlipped(entry.getValue());
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (Map.Entry<String, Boolean> entry : newStates.entrySet()) {
                ApiModelNode node = graph.findNodeById(entry.getKey());
                if (node != null) {
                    node.setFlipped(entry.getValue());
                }
            }
        }

        @Override
        public String getDescription() {
            return "Flip " + newStates.size() + " nodes horizontally";
        }
    }

    /**
     * Remembers where a frame and its machines sat on the canvas.
     * <p>
     * A shared machine panel restacks its machines every time it is drawn, which is never recorded in the undo history.
     * Capturing the layout before the panel exists is the only way to put the machines back.
     */
    public static final class LayoutSnapshot {

        private record NodeBox(double x, double y, int width, int height) {}

        private final String frameId;
        private final ApiModelTypes.PoolView viewMode;
        private final double frameX;
        private final double frameY;
        private final double frameWidth;
        private final double frameHeight;
        private final double savedUnfoldedWidth;
        private final double savedUnfoldedHeight;
        private final Map<String, NodeBox> nodeBoxes = new LinkedHashMap<>();

        private LayoutSnapshot(ApiModelBox frame) {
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
        public static LayoutSnapshot capture(ApiModelGraph graph, ApiModelBox frame) {
            LayoutSnapshot snapshot = new LayoutSnapshot(frame);
            for (String nodeId : frame.getContainedNodeIds()) {
                snapshot.remember(graph.findNodeById(nodeId));
            }
            for (ApiModelNode node : frame.getEnclosedNodes(graph.getNodes())) {
                snapshot.remember(node);
            }
            return snapshot;
        }

        private void remember(ApiModelNode node) {
            if (node == null) return;
            nodeBoxes.put(node.getId(), new NodeBox(node.getPosX(), node.getPosY(), node.getCardWidth(), node.getCardHeight()));
        }

        public void restore(ApiModelGraph graph) {
            for (Map.Entry<String, NodeBox> entry : nodeBoxes.entrySet()) {
                ApiModelNode node = graph.findNodeById(entry.getKey());
                if (node == null) continue;
                NodeBox box = entry.getValue();
                node.setPosX(box.x());
                node.setPosY(box.y());
                node.setCardWidth(box.width());
                node.setCardHeight(box.height());
            }

            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame == null) return;
            frame.setViewMode(viewMode);
            frame.setPos(frameX, frameY);
            frame.setWidth(frameWidth);
            frame.setHeight(frameHeight);
            frame.setSavedUnfoldedWidth(savedUnfoldedWidth);
            frame.setSavedUnfoldedHeight(savedUnfoldedHeight);
        }
    }

    /**
     * Compound grouping of multiple nodes into a single compound module.
     */
    public static class GroupModule implements ApiHistory.Command {
        private final List<ApiModelNode> groupedNodes;
        private final ApiModelNode moduleNode;
        private final List<ApiModelGraph.ConnectionEdge> originalEdges;
        private final List<ApiModelGraph.ConnectionEdge> rewires;
        private final List<ApiModelBox> capturedFrames;
        private final List<ApiModelBox.Note> capturedNotes;
        private final ApiStoragePages.Page capturedSubPage;

        public GroupModule(
                List<ApiModelNode> groupedNodes,
                ApiModelNode moduleNode,
                List<ApiModelGraph.ConnectionEdge> originalEdges,
                List<ApiModelGraph.ConnectionEdge> rewires,
                List<ApiModelBox> capturedFrames,
                List<ApiModelBox.Note> capturedNotes,
                ApiStoragePages.Page capturedSubPage
        ) {
            this.groupedNodes = new ArrayList<>(groupedNodes);
            this.moduleNode = moduleNode;
            this.originalEdges = new ArrayList<>(originalEdges);
            this.rewires = new ArrayList<>(rewires);
            this.capturedFrames = capturedFrames != null ? new ArrayList<>(capturedFrames) : Collections.emptyList();
            this.capturedNotes = capturedNotes != null ? new ArrayList<>(capturedNotes) : Collections.emptyList();
            this.capturedSubPage = capturedSubPage != null ? capturedSubPage
                    : ((moduleNode != null && moduleNode.getSubPageId() != null)
                            ? com.gtceu.calcboard.ApiStorage.PageRegistry.resolvePage(moduleNode.getSubPageId())
                            : null);
        }

        public GroupModule(
                List<ApiModelNode> groupedNodes,
                ApiModelNode moduleNode,
                List<ApiModelGraph.ConnectionEdge> originalEdges,
                List<ApiModelGraph.ConnectionEdge> rewires,
                List<ApiModelBox> capturedFrames,
                List<ApiModelBox.Note> capturedNotes
        ) {
            this(groupedNodes, moduleNode, originalEdges, rewires, capturedFrames, capturedNotes, null);
        }

        public GroupModule(List<ApiModelNode> groupedNodes, ApiModelNode moduleNode, List<ApiModelGraph.ConnectionEdge> originalEdges, List<ApiModelGraph.ConnectionEdge> rewires) {
            this(groupedNodes, moduleNode, originalEdges, rewires,
                    moduleNode != null && moduleNode.getSubGraph() != null ? moduleNode.getSubGraph().getFrames() : Collections.emptyList(),
                    moduleNode != null && moduleNode.getSubGraph() != null ? moduleNode.getSubGraph().getStickyNotes() : Collections.emptyList(),
                    null);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            graph.removeNode(moduleNode);
            for (ApiModelGraph.ConnectionEdge r : rewires) {
                graph.removeConnection(r);
            }
            for (ApiModelNode n : groupedNodes) {
                if (!graph.getNodes().contains(n)) {
                    graph.addNode(n);
                }
            }
            for (ApiModelGraph.ConnectionEdge e : originalEdges) {
                graph.addConnection(e);
            }
            for (ApiModelBox f : capturedFrames) {
                if (!graph.getFrames().contains(f)) {
                    graph.addFrame(f);
                }
            }
            for (ApiModelBox.Note note : capturedNotes) {
                if (!graph.getStickyNotes().contains(note)) {
                    graph.addStickyNote(note);
                }
            }
            cleanUpSubPage();
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (ApiModelNode n : groupedNodes) {
                graph.removeNode(n);
            }
            if (!graph.getNodes().contains(moduleNode)) {
                graph.addNode(moduleNode);
            }
            for (ApiModelGraph.ConnectionEdge r : rewires) {
                graph.addConnection(r);
            }
            for (ApiModelBox f : capturedFrames) {
                graph.removeFrame(f);
            }
            for (ApiModelBox.Note note : capturedNotes) {
                graph.removeStickyNote(note);
            }
            restoreSubPage();
        }

        private void cleanUpSubPage() {
            String subPageId = capturedSubPage != null ? capturedSubPage.getId() : (moduleNode != null ? moduleNode.getSubPageId() : null);
            if (subPageId != null) {
                com.gtceu.calcboard.ApiSolverModules.removeModuleSubPageSafely(subPageId);
            }
        }

        private void restoreSubPage() {
            if (capturedSubPage == null) return;
            com.gtceu.calcboard.ApiStorage.PageRegistry.restoreModuleSubPage(capturedSubPage);
        }

        @Override
        public String getDescription() {
            return "Group " + groupedNodes.size() + " components into Module";
        }
    }

    /**
     * Modification of frame properties (title, color, shared machine mode).
     */
    public static class ModifyFrame implements ApiHistory.Command {
        private final String frameId;
        private final String oldTitle;
        private final String newTitle;
        private final int oldColor;
        private final int newColor;
        private final boolean oldShared;
        private final boolean newShared;
        private final double oldTargetCapacity;
        private final double newTargetCapacity;

        public ModifyFrame(
                String frameId,
                String oldTitle, String newTitle,
                int oldColor, int newColor,
                boolean oldShared, boolean newShared
        ) {
            this(frameId, oldTitle, newTitle, oldColor, newColor, oldShared, newShared, 1.0, 1.0);
        }

        public ModifyFrame(
                String frameId,
                String oldTitle, String newTitle,
                int oldColor, int newColor,
                boolean oldShared, boolean newShared,
                double oldTargetCapacity, double newTargetCapacity
        ) {
            this.frameId = frameId;
            this.oldTitle = oldTitle;
            this.newTitle = newTitle;
            this.oldColor = oldColor;
            this.newColor = newColor;
            this.oldShared = oldShared;
            this.newShared = newShared;
            this.oldTargetCapacity = oldTargetCapacity;
            this.newTargetCapacity = newTargetCapacity;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setTitle(oldTitle);
                frame.setColor(oldColor);
                frame.setSharedMachineFrame(oldShared);
                frame.setTargetPoolCapacity(oldTargetCapacity);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setTitle(newTitle);
                frame.setColor(newColor);
                frame.setSharedMachineFrame(newShared);
                frame.setTargetPoolCapacity(newTargetCapacity);
            }
        }

        @Override
        public String getDescription() {
            return "Modify Frame Properties";
        }
    }

    /**
     * Modification of sticky note properties (title, content, color).
     */
    public static class ModifyNote implements ApiHistory.Command {
        private final String noteId;
        private final String oldTitle;
        private final String newTitle;
        private final String oldContent;
        private final String newContent;
        private final int oldColor;
        private final int newColor;

        public ModifyNote(
                String noteId,
                String oldTitle, String newTitle,
                String oldContent, String newContent,
                int oldColor, int newColor
        ) {
            this.noteId = noteId;
            this.oldTitle = oldTitle;
            this.newTitle = newTitle;
            this.oldContent = oldContent;
            this.newContent = newContent;
            this.oldColor = oldColor;
            this.newColor = newColor;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            ApiModelBox.Note note = graph.findStickyNoteById(noteId);
            if (note != null) {
                note.setTitle(oldTitle);
                note.setContent(oldContent);
                note.setColor(oldColor);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            ApiModelBox.Note note = graph.findStickyNoteById(noteId);
            if (note != null) {
                note.setTitle(newTitle);
                note.setContent(newContent);
                note.setColor(newColor);
            }
        }

        @Override
        public String getDescription() {
            return "Modify Note Properties";
        }
    }

    /**
     * Node property modification (Count, Tier, OC, Parallel, Rotor, Title, Anchor).
     */
    public static class ModifyProperty<T> implements ApiHistory.Command {
        public enum Property {
            MACHINE_COUNT,
            TARGET_TIER,
            OVERCLOCK_MODE,
            PARALLEL,
            CUSTOM_NAME,
            BASE_ANCHOR,
            ROTOR_EFFICIENCY,
            ROTOR_POWER,
            ROTOR_NAME
        }

        private final String nodeId;
        private final Property property;
        private final T oldValue;
        private final T newValue;

        public ModifyProperty(String nodeId, Property property, T oldValue, T newValue) {
            this.nodeId = nodeId;
            this.property = property;
            this.oldValue = oldValue;
            this.newValue = newValue;
        }

        public static ModifyProperty<Double> machineCount(String nodeId, double oldVal, double newVal) {
            return new ModifyProperty<>(nodeId, Property.MACHINE_COUNT, oldVal, newVal);
        }

        public static ModifyProperty<com.gtceu.calcboard.ApiModelTypes.Voltage> targetTier(String nodeId, com.gtceu.calcboard.ApiModelTypes.Voltage oldVal, com.gtceu.calcboard.ApiModelTypes.Voltage newVal) {
            return new ModifyProperty<>(nodeId, Property.TARGET_TIER, oldVal, newVal);
        }

        public static ModifyProperty<com.gtceu.calcboard.ApiModelTypes.Overclock> overclockMode(String nodeId, com.gtceu.calcboard.ApiModelTypes.Overclock oldVal, com.gtceu.calcboard.ApiModelTypes.Overclock newVal) {
            return new ModifyProperty<>(nodeId, Property.OVERCLOCK_MODE, oldVal, newVal);
        }

        public static ModifyProperty<Integer> parallel(String nodeId, int oldVal, int newVal) {
            return new ModifyProperty<>(nodeId, Property.PARALLEL, oldVal, newVal);
        }

        public static ModifyProperty<String> customName(String nodeId, String oldVal, String newVal) {
            return new ModifyProperty<>(nodeId, Property.CUSTOM_NAME, oldVal, newVal);
        }

        public static ModifyProperty<Boolean> baseAnchor(String nodeId, boolean oldVal, boolean newVal) {
            return new ModifyProperty<>(nodeId, Property.BASE_ANCHOR, oldVal, newVal);
        }

        public static ModifyProperty<Integer> rotorEfficiency(String nodeId, int oldVal, int newVal) {
            return new ModifyProperty<>(nodeId, Property.ROTOR_EFFICIENCY, oldVal, newVal);
        }

        public static ModifyProperty<Integer> rotorPower(String nodeId, int oldVal, int newVal) {
            return new ModifyProperty<>(nodeId, Property.ROTOR_POWER, oldVal, newVal);
        }

        public static ModifyProperty<String> rotorName(String nodeId, String oldVal, String newVal) {
            return new ModifyProperty<>(nodeId, Property.ROTOR_NAME, oldVal, newVal);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            applyValue(graph, oldValue);
        }

        @Override
        public void redo(ApiModelGraph graph) {
            applyValue(graph, newValue);
        }

        private void applyValue(ApiModelGraph graph, T val) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node == null || val == null) return;

            switch (property) {
                case MACHINE_COUNT -> {
                    if (val instanceof Number n) node.setMachineCount(n.doubleValue());
                }
                case TARGET_TIER -> {
                    if (val instanceof com.gtceu.calcboard.ApiModelTypes.Voltage t) node.setTargetTier(t);
                }
                case OVERCLOCK_MODE -> {
                    if (val instanceof com.gtceu.calcboard.ApiModelTypes.Overclock m) node.setOverclockMode(m);
                }
                case PARALLEL -> {
                    if (val instanceof Number n) node.setParallel(n.intValue());
                }
                case CUSTOM_NAME -> {
                    if (val instanceof String s) node.setName(s);
                }
                case BASE_ANCHOR -> updateBaseAnchor(graph, node, val);
                case ROTOR_EFFICIENCY -> {
                    if (val instanceof Number n) node.setRotorEfficiency(n.intValue());
                }
                case ROTOR_POWER -> {
                    if (val instanceof Number n) node.setRotorPower(n.intValue());
                }
                case ROTOR_NAME -> {
                    if (val instanceof String s) node.setRotorName(s);
                }
            }
            if (node.isCompoundNode()) {
                graph.syncCompoundParameters(node);
            }
        }

        private void updateBaseAnchor(ApiModelGraph graph, ApiModelNode node, T val) {
            if (!(val instanceof Boolean b)) return;
            if (!b) {
                node.setBaseNode(false);
                return;
            }
            for (ApiModelNode n : graph.getNodes()) {
                n.setBaseNode(n.getId().equals(nodeId));
            }
        }

        @Override
        public String getDescription() {
            return "Modify " + property.name().toLowerCase().replace('_', ' ');
        }
    }

    /** Arrange, as one undo step: every position and box size before and after. */
    public static class ArrangeBoard implements ApiHistory.Command {
        private final ApiLayout.Positions before;
        private final ApiLayout.Positions after;

        public ArrangeBoard(ApiLayout.Positions before, ApiLayout.Positions after) {
            this.before = before;
            this.after = after;
        }

        @Override public void undo(ApiModelGraph graph) { before.restore(graph); }

        @Override public void redo(ApiModelGraph graph) { after.restore(graph); }

        @Override public String getDescription() { return "Arrange"; }
    }

    /**
     * Vector translation command for moving nodes, sticky notes, and frames by (dx, dy).
     */
    public static class MoveComponents implements ApiHistory.Command {
        private final Map<String, double[]> nodeDeltas;
        private final Map<String, double[]> noteDeltas;
        private final Map<String, double[]> frameDeltas;

        public MoveComponents(Map<String, double[]> nodeDeltas, Map<String, double[]> noteDeltas, Map<String, double[]> frameDeltas) {
            this.nodeDeltas = nodeDeltas != null ? new HashMap<>(nodeDeltas) : Collections.emptyMap();
            this.noteDeltas = noteDeltas != null ? new HashMap<>(noteDeltas) : Collections.emptyMap();
            this.frameDeltas = frameDeltas != null ? new HashMap<>(frameDeltas) : Collections.emptyMap();
        }

        public MoveComponents(Map<String, double[]> nodeDeltas) {
            this(nodeDeltas, Collections.emptyMap(), Collections.emptyMap());
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (Map.Entry<String, double[]> entry : nodeDeltas.entrySet()) {
                ApiModelNode node = graph.findNodeById(entry.getKey());
                if (node != null) {
                    node.setPosX(node.getPosX() - entry.getValue()[0]);
                    node.setPosY(node.getPosY() - entry.getValue()[1]);
                }
            }
            for (Map.Entry<String, double[]> entry : noteDeltas.entrySet()) {
                ApiModelBox.Note note = graph.findStickyNoteById(entry.getKey());
                if (note != null) {
                    note.moveBy(-entry.getValue()[0], -entry.getValue()[1]);
                }
            }
            for (Map.Entry<String, double[]> entry : frameDeltas.entrySet()) {
                ApiModelBox frame = graph.findFrameById(entry.getKey());
                if (frame != null) {
                    frame.moveBy(-entry.getValue()[0], -entry.getValue()[1]);
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (Map.Entry<String, double[]> entry : nodeDeltas.entrySet()) {
                ApiModelNode node = graph.findNodeById(entry.getKey());
                if (node != null) {
                    node.setPosX(node.getPosX() + entry.getValue()[0]);
                    node.setPosY(node.getPosY() + entry.getValue()[1]);
                }
            }
            for (Map.Entry<String, double[]> entry : noteDeltas.entrySet()) {
                ApiModelBox.Note note = graph.findStickyNoteById(entry.getKey());
                if (note != null) {
                    note.moveBy(entry.getValue()[0], entry.getValue()[1]);
                }
            }
            for (Map.Entry<String, double[]> entry : frameDeltas.entrySet()) {
                ApiModelBox frame = graph.findFrameById(entry.getKey());
                if (frame != null) {
                    frame.moveBy(entry.getValue()[0], entry.getValue()[1]);
                }
            }
        }

        @Override
        public String getDescription() {
            int total = nodeDeltas.size() + noteDeltas.size() + frameDeltas.size();
            return "Move " + total + " components";
        }
    }

    /**
     * Vector translation command for moving one or more nodes by (dx, dy).
     */
    public static class MoveNodes implements ApiHistory.Command {
        private final Map<String, double[]> deltas; // nodeId -> [dx, dy]

        public MoveNodes(Map<String, double[]> deltas) {
            this.deltas = new HashMap<>(deltas);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (Map.Entry<String, double[]> entry : deltas.entrySet()) {
                ApiModelNode node = graph.findNodeById(entry.getKey());
                if (node != null) {
                    node.setPosX(node.getPosX() - entry.getValue()[0]);
                    node.setPosY(node.getPosY() - entry.getValue()[1]);
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (Map.Entry<String, double[]> entry : deltas.entrySet()) {
                ApiModelNode node = graph.findNodeById(entry.getKey());
                if (node != null) {
                    node.setPosX(node.getPosX() + entry.getValue()[0]);
                    node.setPosY(node.getPosY() + entry.getValue()[1]);
                }
            }
        }

        @Override
        public String getDescription() {
            return "Move " + deltas.size() + " components";
        }
    }

    /**
     * Removal of one or more group frames.
     */
    public static class RemoveFrames implements ApiHistory.Command {
        private final List<ApiModelBox> frames;
        private final String description;

        public RemoveFrames(List<ApiModelBox> frames, String description) {
            this.frames = new ArrayList<>(frames);
            this.description = description;
        }

        public RemoveFrames(ApiModelBox frame, String description) {
            this(List.of(frame), description);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (ApiModelBox frame : frames) {
                if (!graph.getFrames().contains(frame)) {
                    graph.addFrame(frame);
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (ApiModelBox frame : frames) {
                graph.removeFrame(frame);
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Remove " + frames.size() + " frames";
        }
    }

    /**
     * Removal (Delete / Cut) of one or more recipe nodes and their associated wires.
     */
    public static class RemoveNodes implements ApiHistory.Command {
        private final List<ApiModelNode> nodes;
        private final List<ApiModelGraph.ConnectionEdge> edges;
        private final String description;
        private final List<ApiStoragePages.Page> capturedSubPages;

        public RemoveNodes(List<ApiModelNode> nodes, List<ApiModelGraph.ConnectionEdge> edges, String description, List<ApiStoragePages.Page> capturedSubPages) {
            this.nodes = new ArrayList<>(nodes);
            this.edges = new ArrayList<>(edges);
            this.description = description;
            if (capturedSubPages != null) {
                this.capturedSubPages = new ArrayList<>(capturedSubPages);
            } else {
                List<ApiStoragePages.Page> list = new ArrayList<>();
                for (ApiModelNode n : nodes) {
                    if (n.isModule() && n.getSubPageId() != null) {
                        ApiStorage.getInstance().getPage(n.getSubPageId()).ifPresent(list::add);
                    }
                }
                this.capturedSubPages = list;
            }
        }

        public RemoveNodes(List<ApiModelNode> nodes, List<ApiModelGraph.ConnectionEdge> edges, String description) {
            this(nodes, edges, description, null);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (ApiModelNode n : nodes) {
                if (!graph.getNodes().contains(n)) {
                    graph.addNode(n);
                }
            }
            for (ApiModelGraph.ConnectionEdge e : edges) {
                graph.addConnection(e);
            }
            for (ApiStoragePages.Page p : capturedSubPages) {
                if (ApiStorage.getInstance().getPage(p.getId()).isEmpty()) {
                    ApiStorage.getInstance().getPageManager().addPage(p);
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (ApiModelGraph.ConnectionEdge e : edges) {
                graph.removeConnection(e);
            }
            for (ApiModelNode n : nodes) {
                graph.removeNode(n);
            }
            for (ApiStoragePages.Page p : capturedSubPages) {
                ApiStorage.getInstance().removePage(p);
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Remove " + nodes.size() + " components";
        }
    }

    public static class RemoveRecipeFromSharedFrame implements ApiHistory.Command {
        private final String frameId;
        private final ApiModelNode node;
        private final double savedMachineCount;
        private final List<ApiModelGraph.ConnectionEdge> edges;
        private final String description;

        public RemoveRecipeFromSharedFrame(String frameId, ApiModelNode node, List<ApiModelGraph.ConnectionEdge> edges, String description) {
            this.frameId = frameId;
            this.node = node;
            this.savedMachineCount = node != null ? node.getMachineCount() : 1.0;
            this.edges = edges != null ? new ArrayList<>(edges) : Collections.emptyList();
            this.description = description;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            if (graph == null) return;
            if (!graph.getNodes().contains(node)) {
                graph.addNode(node);
            }
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.addRecipeInline(node, graph);
                node.setMachineCount(savedMachineCount);
            }
            for (ApiModelGraph.ConnectionEdge e : edges) {
                graph.addConnection(e);
            }
            if (frame != null && frame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL) {
                frame.relayoutEmbeddedCards(graph);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            if (graph == null) return;
            for (ApiModelGraph.ConnectionEdge e : edges) {
                graph.removeConnection(e);
            }
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.removeRecipe(node.getId(), graph);
            } else {
                graph.removeNode(node);
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Remove Recipe from Shared Frame";
        }
    }

    /**
     * Removal of one or more sticky notes.
     */
    public static class RemoveNotes implements ApiHistory.Command {
        private final List<ApiModelBox.Note> notes;
        private final String description;

        public RemoveNotes(List<ApiModelBox.Note> notes, String description) {
            this.notes = new ArrayList<>(notes);
            this.description = description;
        }

        public RemoveNotes(ApiModelBox.Note note, String description) {
            this(List.of(note), description);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            for (ApiModelBox.Note note : notes) {
                if (!graph.getStickyNotes().contains(note)) {
                    graph.addStickyNote(note);
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            for (ApiModelBox.Note note : notes) {
                graph.removeStickyNote(note);
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Remove " + notes.size() + " sticky notes";
        }
    }

    /**
     * Resizing and repositioning of a group frame.
     */
    public static class ResizeFrame implements ApiHistory.Command {
        private final String frameId;
        private final double oldX, oldY, oldW, oldH;
        private final double newX, newY, newW, newH;
        private final String description;

        public ResizeFrame(String frameId, double oldX, double oldY, double oldW, double oldH, double newX, double newY, double newW, double newH, String description) {
            this.frameId = frameId;
            this.oldX = oldX;
            this.oldY = oldY;
            this.oldW = oldW;
            this.oldH = oldH;
            this.newX = newX;
            this.newY = newY;
            this.newW = newW;
            this.newH = newH;
            this.description = description;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setPosX(oldX);
                frame.setPosY(oldY);
                frame.setWidth(oldW);
                frame.setHeight(oldH);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setPosX(newX);
                frame.setPosY(newY);
                frame.setWidth(newW);
                frame.setHeight(newH);
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Resize Frame";
        }
    }

    /**
     * Resizing of a sticky note.
     */
    public static class ResizeNote implements ApiHistory.Command {
        private final String noteId;
        private final double oldW;
        private final double oldH;
        private final double newW;
        private final double newH;
        private final String description;

        public ResizeNote(String noteId, double oldW, double oldH, double newW, double newH, String description) {
            this.noteId = noteId;
            this.oldW = oldW;
            this.oldH = oldH;
            this.newW = newW;
            this.newH = newH;
            this.description = description;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            ApiModelBox.Note note = graph.findStickyNoteById(noteId);
            if (note != null) {
                note.setWidth(oldW);
                note.setHeight(oldH);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            ApiModelBox.Note note = graph.findStickyNoteById(noteId);
            if (note != null) {
                note.setWidth(newW);
                note.setHeight(newH);
            }
        }

        @Override
        public String getDescription() {
            return description != null ? description : "Resize Sticky Note";
        }
    }

    /**
     * Wraps a command that makes a frame rearrange its machines, so undoing it also puts every machine back where it was.
     */
    public static class RestoreLayoutOnUndo implements ApiHistory.Command {
        private final ApiHistory.Command delegate;
        private final LayoutSnapshot layoutBefore;

        public RestoreLayoutOnUndo(ApiHistory.Command delegate, LayoutSnapshot layoutBefore) {
            this.delegate = delegate;
            this.layoutBefore = layoutBefore;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            if (graph == null) return;
            delegate.undo(graph);
            layoutBefore.restore(graph);
        }

        @Override
        public void redo(ApiModelGraph graph) {
            if (graph == null) return;
            delegate.redo(graph);
        }

        @Override
        public String getDescription() {
            return delegate.getDescription();
        }
    }

    /**
     * Toggling or selecting an alternative ingredient on an input/output slot.
     */
    public static class SelectAlternative implements ApiHistory.Command {
        private final String nodeId;
        private final int slotIndex;
        private final boolean isInput;
        private final ResourceLocation oldAlternativeId;
        private final ResourceLocation newAlternativeId;

        public SelectAlternative(String nodeId, int slotIndex, boolean isInput, ResourceLocation oldAlternativeId, ResourceLocation newAlternativeId) {
            this.nodeId = nodeId;
            this.slotIndex = slotIndex;
            this.isInput = isInput;
            this.oldAlternativeId = oldAlternativeId;
            this.newAlternativeId = newAlternativeId;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node != null) {
                List<ApiModelRecipe.Stack> list = isInput ? node.getInputs() : node.getOutputs();
                if (slotIndex >= 0 && slotIndex < list.size()) {
                    list.get(slotIndex).selectAlternative(oldAlternativeId);
                }
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node != null) {
                List<ApiModelRecipe.Stack> list = isInput ? node.getInputs() : node.getOutputs();
                if (slotIndex >= 0 && slotIndex < list.size()) {
                    list.get(slotIndex).selectAlternative(newAlternativeId);
                }
            }
        }

        @Override
        public String getDescription() {
            return "Select alternative ingredient";
        }
    }

    public static class SetFrameViewMode implements ApiHistory.Command {
        private final String frameId;
        private final ApiModelTypes.PoolView previousMode;
        private final ApiModelTypes.PoolView newMode;

        public SetFrameViewMode(String frameId, ApiModelTypes.PoolView previousMode, ApiModelTypes.PoolView newMode) {
            this.frameId = frameId;
            this.previousMode = previousMode;
            this.newMode = newMode;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            if (graph == null) return;
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setViewMode(previousMode, graph);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            if (graph == null) return;
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setViewMode(newMode, graph);
            }
        }

        @Override
        public String getDescription() {
            return "Change Pool View Mode to " + newMode;
        }
    }

    /**
     * Reversible command for switching a ApiModelNode's machine workstation/controller icon and its associated traits.
     */
    public static class SetMachineIcon implements ApiHistory.Command {
        private final String nodeId;
        private final ResourceLocation oldIcon;
        private final ResourceLocation newIcon;
        private final boolean oldMultiblock;
        private final boolean newMultiblock;
        private final int oldParallel;
        private final int newParallel;
        private final com.gtceu.calcboard.ApiModelTypes.SteamMode oldSteamMode;
        private final com.gtceu.calcboard.ApiModelTypes.SteamMode newSteamMode;
        private final com.gtceu.calcboard.ApiModelTypes.Voltage oldTier;
        private final com.gtceu.calcboard.ApiModelTypes.Voltage newTier;
        private final String oldName;
        private final String newName;
        private final List<com.gtceu.calcboard.ApiCatalogAddon> oldAddons;
        private final List<com.gtceu.calcboard.ApiCatalogAddon> newAddons;

        public SetMachineIcon(ApiModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon,
                                     boolean oldMultiblock, int oldParallel, com.gtceu.calcboard.ApiModelTypes.SteamMode oldSteamMode, com.gtceu.calcboard.ApiModelTypes.Voltage oldTier) {
            this(node, oldIcon, newIcon, oldMultiblock, oldParallel, oldSteamMode, oldTier, null, null, Collections.emptyList());
        }

        public SetMachineIcon(ApiModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon,
                                     boolean oldMultiblock, int oldParallel, com.gtceu.calcboard.ApiModelTypes.SteamMode oldSteamMode, com.gtceu.calcboard.ApiModelTypes.Voltage oldTier,
                                     String oldName, String newName) {
            this(node, oldIcon, newIcon, oldMultiblock, oldParallel, oldSteamMode, oldTier, oldName, newName, Collections.emptyList());
        }

        public SetMachineIcon(ApiModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon,
                                     boolean oldMultiblock, int oldParallel, com.gtceu.calcboard.ApiModelTypes.SteamMode oldSteamMode, com.gtceu.calcboard.ApiModelTypes.Voltage oldTier,
                                     String oldName, String newName, List<com.gtceu.calcboard.ApiCatalogAddon> oldAddons) {
            this.nodeId = node.getId();
            this.oldIcon = oldIcon;
            this.newIcon = newIcon;
            this.oldMultiblock = oldMultiblock;
            this.newMultiblock = node.isMultiblock();
            this.oldParallel = oldParallel;
            this.newParallel = node.getParallel();
            this.oldSteamMode = oldSteamMode;
            this.newSteamMode = node.getSteamMode();
            this.oldTier = oldTier;
            this.newTier = node.getTargetTier();
            this.oldName = oldName;
            this.newName = newName;
            this.oldAddons = oldAddons != null ? oldAddons.stream().map(com.gtceu.calcboard.ApiCatalogAddon::copy).toList() : Collections.emptyList();
            this.newAddons = node.getAddons().stream().map(com.gtceu.calcboard.ApiCatalogAddon::copy).toList();
        }

        @Override
        public void undo(ApiModelGraph graph) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node == null) return;
            node.setMachineIcon(oldIcon);
            node.setMultiblock(oldMultiblock);
            restoreAddons(node, oldAddons);
            node.setParallel(oldParallel);
            node.setSteamMode(oldSteamMode);
            node.setTargetTier(oldTier);
            if (oldName != null) {
                node.setName(oldName);
            }
            node.markOverclockDirty();
            node.markOperationalDirty();
            if (node.isCompoundNode()) {
                graph.syncCompoundParameters(node);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node == null) return;
            node.setMachineIcon(newIcon);
            node.setMultiblock(newMultiblock);
            restoreAddons(node, newAddons);
            node.setParallel(newParallel);
            node.setSteamMode(newSteamMode);
            node.setTargetTier(newTier);
            if (newName != null) {
                node.setName(newName);
            }
            node.markOverclockDirty();
            node.markOperationalDirty();
            if (node.isCompoundNode()) {
                graph.syncCompoundParameters(node);
            }
        }

        private void restoreAddons(ApiModelNode node, List<com.gtceu.calcboard.ApiCatalogAddon> addons) {
            node.getAddons().clear();
            for (com.gtceu.calcboard.ApiCatalogAddon addon : addons) {
                node.getAddons().add(addon.copy());
            }
        }

        @Override
        public String getDescription() {
            return "Switch machine icon to " + (newIcon != null ? newIcon.getPath() : "none");
        }
    }

    /**
     * Changes every machine, junction and module pin of an ore line at once, as a single undo step.
     */
    public static class SwapOre implements ApiHistory.Command {

        /**
         * Everything a swap can change on one node.
         */
        public interface NodeState {
            void restore(ApiModelNode node);

            static NodeState of(ApiModelNode node) {
                if (node.isBoundaryPin()) {
                    return new PinState(node.getRawName(), copyOf(node.asBoundaryPin().getBoundIngredient()), copyOf(node.getInputs()), copyOf(node.getOutputs()));
                }
                if (node.isJunction()) {
                    return new JunctionState(node.getRawName(), copyOf(node.getRerouteIngredient()), node.getTargetBatchAmount());
                }
                ApiModelNodeLogic.PortVisibility visibility = new ApiModelNodeLogic.PortVisibility();
                visibility.copyFrom(node.getPortVisibility());
                return new MachineState(SwitchRecipe.RecipeSnapshot.of(node), visibility);
            }
        }

        private record MachineState(SwitchRecipe.RecipeSnapshot recipe, ApiModelNodeLogic.PortVisibility visibility) implements NodeState {
            @Override
            public void restore(ApiModelNode node) {
                recipe.applyTo(node);
                // Ports are rebuilt from the recipe, which forgets which alternative was picked.
                int count = Math.min(node.getInputs().size(), recipe.inputs().size());
                for (int i = 0; i < count; i++) {
                    node.getInputs().get(i).selectAlternative(recipe.inputs().get(i).getId());
                }
                node.getPortVisibility().copyFrom(visibility);
            }
        }

        private record JunctionState(String name, ApiModelRecipe.Stack ingredient, double targetBatch) implements NodeState {
            @Override
            public void restore(ApiModelNode node) {
                if (ingredient == null) {
                    node.unbindRerouteIngredient();
                } else {
                    node.bindRerouteIngredient(ingredient.copy());
                }
                node.setName(name);
                node.setTargetBatchAmount(targetBatch);
            }
        }

        private record PinState(String name, ApiModelRecipe.Stack ingredient, List<ApiModelRecipe.Stack> inputs, List<ApiModelRecipe.Stack> outputs) implements NodeState {
            @Override
            public void restore(ApiModelNode node) {
                node.asBoundaryPin().setBoundIngredient(ingredient);
                node.getInputs().clear();
                node.getInputs().addAll(copyOf(inputs));
                node.getOutputs().clear();
                node.getOutputs().addAll(copyOf(outputs));
                node.setBaseSpecOnly(null);
                node.setName(name);
            }
        }

        private final Map<String, NodeState> before;
        private final Map<String, NodeState> after;
        private final List<ApiModelGraph.ConnectionEdge> edgesBefore;
        private final List<ApiModelGraph.ConnectionEdge> edgesAfter;

        public SwapOre(
                Map<String, NodeState> before,
                Map<String, NodeState> after,
                List<ApiModelGraph.ConnectionEdge> edgesBefore,
                List<ApiModelGraph.ConnectionEdge> edgesAfter
        ) {
            this.before = new LinkedHashMap<>(before);
            this.after = new LinkedHashMap<>(after);
            this.edgesBefore = new ArrayList<>(edgesBefore);
            this.edgesAfter = new ArrayList<>(edgesAfter);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            apply(graph, before, edgesBefore);
        }

        @Override
        public void redo(ApiModelGraph graph) {
            apply(graph, after, edgesAfter);
        }

        private static void apply(ApiModelGraph graph, Map<String, NodeState> states, List<ApiModelGraph.ConnectionEdge> edges) {
            states.forEach((id, state) -> {
                ApiModelNode node = graph.findNodeById(id);
                if (node != null) state.restore(node);
            });
            graph.clearConnections();
            graph.addConnections(edges);
            graph.invalidatePortStatsCache();
        }

        @Override
        public String getDescription() {
            return "Swap ore";
        }

        private static ApiModelRecipe.Stack copyOf(ApiModelRecipe.Stack stack) {
            return stack != null ? stack.copy() : null;
        }

        private static List<ApiModelRecipe.Stack> copyOf(List<ApiModelRecipe.Stack> stacks) {
            List<ApiModelRecipe.Stack> copy = new ArrayList<>();
            for (ApiModelRecipe.Stack stack : stacks) copy.add(stack.copy());
            return copy;
        }
    }

    /**
     * In-place recipe switching for an existing node with smart wire preservation.
     */
    public static class SwitchRecipe implements ApiHistory.Command {
        public record RecipeSnapshot(
                String name,
                double baseDurationTicks,
                double baseEUt,
                com.gtceu.calcboard.ApiModelTypes.Voltage recipeTier,
                ResourceLocation recipeCategoryId,
                List<ApiModelRecipe.Stack> inputs,
                List<ApiModelRecipe.Stack> outputs,
                ResourceLocation machineIcon,
                boolean isMultiblock,
                com.gtceu.calcboard.ApiModelTypes.Voltage targetTier,
                List<com.gtceu.calcboard.ApiCatalogAddon> addons,
                List<ResourceLocation> availableWorkstations,
                int parallel,
                int customParallel,
                ApiModelTypes.SteamMode steamMode,
                ApiModelTypes.Overclock overclockMode,
                boolean isGenerator,
                com.gtceu.calcboard.ApiModelProps.Store properties,
                com.gtceu.calcboard.ApiModelRecipe.Spec baseSpec
        ) {
            public RecipeSnapshot(
                    String name,
                    double baseDurationTicks,
                    double baseEUt,
                    com.gtceu.calcboard.ApiModelTypes.Voltage recipeTier,
                    ResourceLocation recipeCategoryId,
                    List<ApiModelRecipe.Stack> inputs,
                    List<ApiModelRecipe.Stack> outputs,
                    ResourceLocation machineIcon,
                    boolean isMultiblock,
                    com.gtceu.calcboard.ApiModelTypes.Voltage targetTier,
                    List<com.gtceu.calcboard.ApiCatalogAddon> addons,
                    List<ResourceLocation> availableWorkstations,
                    int parallel,
                    int customParallel,
                    ApiModelTypes.SteamMode steamMode,
                    ApiModelTypes.Overclock overclockMode,
                    boolean isGenerator,
                    com.gtceu.calcboard.ApiModelProps.Store properties
            ) {
                this(name, baseDurationTicks, baseEUt, recipeTier, recipeCategoryId, inputs, outputs,
                        machineIcon, isMultiblock, targetTier, addons, availableWorkstations,
                        parallel, customParallel, steamMode, overclockMode, isGenerator, properties, null);
            }

            public RecipeSnapshot(
                    String name,
                    double baseDurationTicks,
                    double baseEUt,
                    com.gtceu.calcboard.ApiModelTypes.Voltage recipeTier,
                    ResourceLocation recipeCategoryId,
                    List<ApiModelRecipe.Stack> inputs,
                    List<ApiModelRecipe.Stack> outputs
            ) {
                this(name, baseDurationTicks, baseEUt, recipeTier, recipeCategoryId, inputs, outputs,
                        null, false, recipeTier, Collections.emptyList(), Collections.emptyList(),
                        1, 0, ApiModelTypes.SteamMode.NONE, ApiModelTypes.Overclock.STANDARD, false, new com.gtceu.calcboard.ApiModelProps.Store(), null);
            }

            public static RecipeSnapshot of(ApiModelNode node) {
                List<ApiModelRecipe.Stack> inList = new ArrayList<>();
                for (ApiModelRecipe.Stack in : node.getInputs()) {
                    inList.add(in.copy());
                }
                List<ApiModelRecipe.Stack> outList = new ArrayList<>();
                for (ApiModelRecipe.Stack out : node.getOutputs()) {
                    outList.add(out.copy());
                }
                List<com.gtceu.calcboard.ApiCatalogAddon> addonList = new ArrayList<>();
                for (com.gtceu.calcboard.ApiCatalogAddon a : node.getAddons()) {
                    addonList.add(a.copy());
                }
                List<ResourceLocation> wsList = new ArrayList<>(node.getAvailableWorkstations());
                com.gtceu.calcboard.ApiModelProps.Store propsCopy = node.getProperties().copy();

                return new RecipeSnapshot(
                        node.getRawName(),
                        node.getBaseDurationTicks(),
                        node.getBaseEUt(),
                        node.getRecipeTier(),
                        node.getRecipeCategoryId(),
                        inList,
                        outList,
                        node.getMachineIcon(),
                        node.isMultiblock(),
                        node.getTargetTier(),
                        addonList,
                        wsList,
                        node.getParallel(),
                        node.getCustomParallel(),
                        node.getSteamMode(),
                        node.getOverclockMode(),
                        node.isGenerator(),
                        propsCopy,
                        node.getBaseSpec()
                );
            }

            public void applyTo(ApiModelNode node) {
                ApiMods.Adapter oldAdapter = ApiMods.getAdapterForNode(node);

                if (baseSpec != null) {
                    node.setBaseSpec(baseSpec);
                } else {
                    node.setBaseSpecOnly(null);
                    node.getInputs().clear();
                    for (ApiModelRecipe.Stack in : inputs) {
                        node.getInputs().add(in.copy());
                    }
                    node.getOutputs().clear();
                    for (ApiModelRecipe.Stack out : outputs) {
                        node.getOutputs().add(out.copy());
                    }
                    node.markPortsDirty();
                }

                node.setName(name);
                node.setBaseDurationTicks(baseDurationTicks);
                node.setBaseEUt(baseEUt);
                node.setRecipeTier(recipeTier);
                node.setRecipeCategoryId(recipeCategoryId);

                node.setMachineIcon(machineIcon);
                node.setMultiblock(isMultiblock);
                node.setTargetTier(targetTier);
                node.setParallel(parallel);
                node.setCustomParallel(customParallel);
                node.setSteamMode(steamMode);
                node.setOverclockMode(overclockMode);
                node.setGenerator(isGenerator);

                if (availableWorkstations != null) {
                    node.getAvailableWorkstations().clear();
                    node.getAvailableWorkstations().addAll(availableWorkstations);
                }

                node.getAddons().clear();
                if (addons != null) {
                    for (com.gtceu.calcboard.ApiCatalogAddon a : addons) {
                        node.getAddons().add(a.copy());
                    }
                }

                if (properties != null) {
                    node.getProperties().copyFrom(properties);
                }

                ApiMods.Adapter newAdapter = ApiMods.getAdapterForNode(node);
                if (oldAdapter != null && oldAdapter != newAdapter) {
                    oldAdapter.onDetach(node);
                    if (newAdapter != null) {
                        newAdapter.onAttach(node);
                    }
                }

                if (baseSpec != null) {
                    node.syncProjectedPorts();
                } else {
                    node.markPortsDirty();
                }
                node.markOverclockDirty();
                node.markOperationalDirty();
            }
        }

        private final String nodeId;
        private final RecipeSnapshot oldRecipe;
        private final RecipeSnapshot newRecipe;
        private final List<ApiModelGraph.ConnectionEdge> oldEdges;
        private final List<ApiModelGraph.ConnectionEdge> newEdges;

        public SwitchRecipe(
                String nodeId,
                RecipeSnapshot oldRecipe,
                RecipeSnapshot newRecipe,
                List<ApiModelGraph.ConnectionEdge> oldEdges,
                List<ApiModelGraph.ConnectionEdge> newEdges
        ) {
            this.nodeId = nodeId;
            this.oldRecipe = oldRecipe;
            this.newRecipe = newRecipe;
            this.oldEdges = new ArrayList<>(oldEdges);
            this.newEdges = new ArrayList<>(newEdges);
        }

        @Override
        public void undo(ApiModelGraph graph) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node != null) {
                oldRecipe.applyTo(node);
            }
            graph.removeConnectionIf(e -> e.fromNodeId().equals(nodeId) || e.toNodeId().equals(nodeId));
            for (ApiModelGraph.ConnectionEdge e : oldEdges) {
                graph.addConnection(e);
            }
            graph.invalidatePortStatsCache();
        }

        @Override
        public void redo(ApiModelGraph graph) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node != null) {
                newRecipe.applyTo(node);
            }
            graph.removeConnectionIf(e -> e.fromNodeId().equals(nodeId) || e.toNodeId().equals(nodeId));
            for (ApiModelGraph.ConnectionEdge e : newEdges) {
                graph.addConnection(e);
            }
            graph.invalidatePortStatsCache();
        }

        @Override
        public String getDescription() {
            return "Switch recipe for " + (newRecipe != null ? newRecipe.name() : "node");
        }
    }

    public static class ToggleFrameFold implements ApiHistory.Command {
        private final String frameId;
        private final boolean previousFolded;
        private final boolean newFolded;

        public ToggleFrameFold(String frameId, boolean previousFolded, boolean newFolded) {
            this.frameId = frameId;
            this.previousFolded = previousFolded;
            this.newFolded = newFolded;
        }

        @Override
        public void undo(ApiModelGraph graph) {
            if (graph == null) return;
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setFolded(previousFolded, graph);
            }
        }

        @Override
        public void redo(ApiModelGraph graph) {
            if (graph == null) return;
            ApiModelBox frame = graph.findFrameById(frameId);
            if (frame != null) {
                frame.setFolded(newFolded, graph);
            }
        }

        @Override
        public String getDescription() {
            return newFolded ? "Fold Frame" : "Unfold Frame";
        }
    }
}
