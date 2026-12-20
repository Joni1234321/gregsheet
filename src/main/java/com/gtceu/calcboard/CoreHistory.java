package com.gtceu.calcboard;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import com.gtceu.calcboard.CoreModelGraph.ConnectionEdge;
import net.minecraft.nbt.CompoundTag;
/** Manages the per-page Undo and Redo command history using a lightweight vector/delta model. */
public class CoreHistory {
    private static final int MAX_HISTORY = 100;
    private final Deque<Command> undoStack = new ArrayDeque<>();
    private final Deque<Command> redoStack = new ArrayDeque<>();

    public void record(Command command) {
        if (command == null) return;
        undoStack.push(command);
        redoStack.clear();
        while (undoStack.size() > MAX_HISTORY) undoStack.removeLast();
    }

    public Command undo(CoreModelGraph graph) {
        if (undoStack.isEmpty() || graph == null) return null;
        Command cmd = undoStack.pop();
        cmd.undo(graph);
        redoStack.push(cmd);
        return cmd;
    }

    public Command redo(CoreModelGraph graph) {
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

    /** A reversible action on a board; the commands follow below. */
    public interface Command {
        void undo(CoreModelGraph graph);
        void redo(CoreModelGraph graph);
        String getDescription();
    }

    /**
     * Deletes machines, notes and boxes from a board, the same way for the in-game board and the web board.
     * Grouped machines go together with their box, and a module's sub-page goes with the module.
     */
    public static final class Deleter {
        /** {@code command} is null when nothing was deleted. It is already applied, so only record it. */
        public record Result(Command command, List<CoreModelNode> removedNodes) {}
        private Deleter() {}

        public static Result delete(CoreModelGraph graph, Set<String> nodeIds, Set<String> noteIds, Set<String> frameIds) {
            int count = nodeIds.size() + noteIds.size() + frameIds.size();
            List<CoreModelBox> removedFrames = new ArrayList<>();
            Set<String> allTargetNodeIds = new HashSet<>(nodeIds);
            for (CoreModelNode n : graph.getNodes()) {
                if (nodeIds.contains(n.id) && n.isCompoundNode()) {
                    addIds(allTargetNodeIds, graph.findCompoundSiblingNodes(n.getCompoundGroupId()));
                    CoreModelBox cFrame = graph.findCompoundFrame(n.getCompoundGroupId());
                    if (cFrame != null && !frameIds.contains(cFrame.id)) { removedFrames.add(cFrame); }
                }
            }
            for (CoreModelBox frame : graph.getFrames()) {
                if (!frameIds.contains(frame.id)) continue;
                if (!removedFrames.contains(frame)) removedFrames.add(frame);
                if (frame.isCompoundFrame) addIds(allTargetNodeIds, graph.findCompoundSiblingNodes(frame.compoundGroupId));
            }
            List<CoreModelNode> removedNodes = keep(graph.getNodes(), n -> allTargetNodeIds.contains(n.id));
            List<CoreModelGraph.ConnectionEdge> removedEdges = keep(graph.getConnections(), e -> allTargetNodeIds.contains(e.fromNodeId()) || allTargetNodeIds.contains(e.toNodeId()));
            List<CoreModelBox.Note> removedNotes = keep(graph.getStickyNotes(), note -> noteIds.contains(note.id));
            for (CoreModelNode n : removedNodes) {
                graph.removeNode(n.id);
                if (n.isModule() && n.getSubPageId() != null) { CoreSolverModules.removeModuleSubPageSafely(n.getSubPageId()); }
            }
            removedEdges.forEach(graph::removeConnection);
            removedNotes.forEach(graph::removeStickyNote);
            removedFrames.forEach(graph::removeFrame);
            List<Command> commands = new ArrayList<>();
            if (!removedNodes.isEmpty() || !removedEdges.isEmpty()) { commands.add(new CoreHistory.RemoveNodes(removedNodes, removedEdges, "Delete nodes")); }
            if (!removedNotes.isEmpty()) { commands.add(new CoreHistory.RemoveNotes(removedNotes, "Delete notes")); }
            if (!removedFrames.isEmpty()) { commands.add(new CoreHistory.RemoveFrames(removedFrames, "Delete frames")); }
            Command command = commands.isEmpty() ? null : commands.size() == 1 ? commands.get(0) : new CoreHistory.Compound(commands, "Delete " + count + " components");
            return new Result(command, removedNodes);
        }

        private static void addIds(Set<String> ids, List<CoreModelNode> nodes) { for (CoreModelNode n : nodes) ids.add(n.id); }

        private static <T> List<T> keep(Collection<T> all, java.util.function.Predicate<T> test) {
            List<T> out = new ArrayList<>();
            for (T t : all) if (test.test(t)) out.add(t);
            return out;
        }
    }

    /** Undo and redo are the same step, run with the old or the new values. */
    interface TwoWay extends CoreHistory.Command {
        void apply(CoreModelGraph graph, boolean redo);
        @Override default void undo(CoreModelGraph graph) { apply(graph, false); }
        @Override default void redo(CoreModelGraph graph) { apply(graph, true); }
    }

    /** Puts things on the board, or for the Remove commands takes them off, with the opposite on undo. */
    abstract static class Placement<T> implements CoreHistory.Command {
        final List<T> items;
        private final String description;
        private final boolean adds;

        Placement(List<T> items, String description, boolean adds) {
            this.items = new ArrayList<>(items);
            this.description = description;
            this.adds = adds;
        }

        abstract void put(CoreModelGraph graph);
        abstract void take(CoreModelGraph graph);

        @Override public void undo(CoreModelGraph graph) {
            if (adds) take(graph);
            else put(graph);
        }

        @Override public void redo(CoreModelGraph graph) {
            if (adds) put(graph);
            else take(graph);
        }

        @Override public String getDescription() { return description; }
    }

    private static void addMissing(CoreModelGraph graph, CoreModelNode node) { if (!graph.getNodes().contains(node)) graph.addNode(node); }

    public static class AddFrames extends Placement<CoreModelBox> {
        public AddFrames(List<CoreModelBox> frames, String description) { super(frames, description, true); }
        public AddFrames(CoreModelBox frame, String description) { this(List.of(frame), description); }
        AddFrames(List<CoreModelBox> frames, String description, boolean adds) { super(frames, description, adds); }
        @Override void put(CoreModelGraph graph) { items.forEach(graph::addFrame); }
        @Override void take(CoreModelGraph graph) { items.forEach(graph::removeFrame); }
    }

    public static class RemoveFrames extends AddFrames {
        public RemoveFrames(List<CoreModelBox> frames, String description) { super(frames, description, false); }
    }

    public static class AddNotes extends Placement<CoreModelBox.Note> {
        public AddNotes(List<CoreModelBox.Note> notes, String description) { super(notes, description, true); }
        public AddNotes(CoreModelBox.Note note, String description) { this(List.of(note), description); }
        AddNotes(List<CoreModelBox.Note> notes, String description, boolean adds) { super(notes, description, adds); }
        @Override void put(CoreModelGraph graph) { items.forEach(graph::addStickyNote); }
        @Override void take(CoreModelGraph graph) { items.forEach(graph::removeStickyNote); }
    }

    public static class RemoveNotes extends AddNotes {
        public RemoveNotes(List<CoreModelBox.Note> notes, String description) { super(notes, description, false); }
    }

    /** Recipe nodes and their wires. */
    public static class AddNodes extends Placement<CoreModelNode> {
        final List<ConnectionEdge> edges;
        public AddNodes(List<CoreModelNode> nodes, List<ConnectionEdge> edges, String description) { this(nodes, edges, description, true); }
        public AddNodes(CoreModelNode node, String description) { this(List.of(node), List.of(), description); }

        AddNodes(List<CoreModelNode> nodes, List<ConnectionEdge> edges, String description, boolean adds) {
            super(nodes, description, adds);
            this.edges = edges != null ? new ArrayList<>(edges) : List.of();
        }

        @Override void put(CoreModelGraph graph) {
            for (CoreModelNode n : items) addMissing(graph, n);
            edges.forEach(graph::addConnection);
        }

        @Override void take(CoreModelGraph graph) {
            edges.forEach(graph::removeConnection);
            items.forEach(graph::removeNode);
        }
    }

    /** Delete or cut; a deleted module takes its sub-page with it. */
    public static class RemoveNodes extends AddNodes {
        private final List<CoreStoragePages.Page> capturedSubPages = new ArrayList<>();

        public RemoveNodes(List<CoreModelNode> nodes, List<ConnectionEdge> edges, String description) {
            super(nodes, edges, description, false);
            for (CoreModelNode n : nodes) {
                if (n.isModule() && n.getSubPageId() != null) { CoreStorage.getInstance().pageManager.getPage(n.getSubPageId()).ifPresent(capturedSubPages::add); }
            }
        }

        @Override void put(CoreModelGraph graph) {
            super.put(graph);
            for (CoreStoragePages.Page p : capturedSubPages) { if (CoreStorage.getInstance().pageManager.getPage(p.id).isEmpty()) CoreStorage.getInstance().pageManager.addPage(p); }
        }

        @Override void take(CoreModelGraph graph) {
            super.take(graph);
            capturedSubPages.forEach(CoreStorage.getInstance().pageManager::removePage);
        }
    }

    /** Several commands as one step (Balance, auto-connect, Max Flow...). */
    public static class Compound implements CoreHistory.Command {
        private final List<CoreHistory.Command> commands;
        private final String description;

        public Compound(List<CoreHistory.Command> commands, String description) {
            this.commands = new ArrayList<>(commands);
            this.description = description;
        }

        @Override public void undo(CoreModelGraph graph) { for (int i = commands.size() - 1; i >= 0; i--) commands.get(i).undo(graph); }
        @Override public void redo(CoreModelGraph graph) { for (CoreHistory.Command cmd : commands) cmd.redo(graph); }
        @Override public String getDescription() { return description; }
    }

    /** A new wire, optionally with the machine count Shift-drag balanced. */
    public record ConnectWire(ConnectionEdge edge, String scaledNodeId, Double oldMachineCount, Double newMachineCount) implements TwoWay {
        public ConnectWire(ConnectionEdge edge) { this(edge, null, null, null); }

        @Override public void apply(CoreModelGraph graph, boolean redo) {
            if (redo) graph.addConnection(edge);
            else graph.removeConnection(edge);
            Double count = redo ? newMachineCount : oldMachineCount;
            CoreModelNode node = scaledNodeId != null && count != null ? graph.findNodeById(scaledNodeId) : null;
            if (node != null) node.setMachineCount(count);
        }

        @Override public String getDescription() { return "Connect wire"; }
    }

    public record DisconnectWire(ConnectionEdge edge) implements CoreHistory.Command {
        @Override public void undo(CoreModelGraph graph) { graph.addConnection(edge); }
        @Override public void redo(CoreModelGraph graph) { graph.removeConnection(edge); }
        @Override public String getDescription() { return "Disconnect wire"; }
    }

    /** Grouping into a module and expanding one: the module card on one side, its machines, wires, boxes and notes on the other. */
    abstract static class ModuleSwap implements CoreHistory.Command {
        final CoreModelNode moduleNode;
        final List<CoreModelNode> innerNodes;
        final List<ConnectionEdge> innerEdges;
        final List<ConnectionEdge> moduleEdges;
        final List<CoreModelBox> frames;
        final List<CoreModelBox.Note> notes;
        final CoreStoragePages.Page capturedSubPage;

        ModuleSwap(CoreModelNode moduleNode, List<CoreModelNode> innerNodes, List<ConnectionEdge> innerEdges, List<ConnectionEdge> moduleEdges, List<CoreModelBox> frames, List<CoreModelBox.Note> notes, CoreStoragePages.Page capturedSubPage) {
            this.moduleNode = moduleNode;
            this.innerNodes = new ArrayList<>(innerNodes);
            this.innerEdges = new ArrayList<>(innerEdges);
            this.moduleEdges = new ArrayList<>(moduleEdges);
            this.frames = new ArrayList<>(frames);
            this.notes = new ArrayList<>(notes);
            this.capturedSubPage = capturedSubPage != null || moduleNode.getSubPageId() == null ? capturedSubPage : CoreStorage.PageRegistry.resolvePage(moduleNode.getSubPageId());
        }

        void showInside(CoreModelGraph graph) {
            graph.removeNode(moduleNode);
            moduleEdges.forEach(graph::removeConnection);
            for (CoreModelNode n : innerNodes) addMissing(graph, n);
            innerEdges.forEach(graph::addConnection);
            frames.forEach(graph::addFrame);
            notes.forEach(graph::addStickyNote);
        }

        String subPageId() { return capturedSubPage != null ? capturedSubPage.id : moduleNode.getSubPageId(); }
        void restoreSubPage() { if (capturedSubPage != null) CoreStorage.PageRegistry.restoreModuleSubPage(capturedSubPage); }
    }

    public static class ExpandModule extends ModuleSwap {
        public ExpandModule(CoreModelNode moduleNode, List<CoreModelNode> expandedNodes, List<ConnectionEdge> restoredEdges, List<ConnectionEdge> moduleEdges, List<CoreModelBox> expandedFrames, List<CoreModelBox.Note> expandedNotes, CoreStoragePages.Page capturedSubPage) { super(moduleNode, expandedNodes, restoredEdges, moduleEdges, expandedFrames, expandedNotes, capturedSubPage); }

        @Override public void undo(CoreModelGraph graph) {
            innerNodes.forEach(graph::removeNode);
            innerEdges.forEach(graph::removeConnection);
            frames.forEach(graph::removeFrame);
            notes.forEach(graph::removeStickyNote);
            addMissing(graph, moduleNode);
            moduleEdges.forEach(graph::addConnection);
            restoreSubPage();
        }

        @Override public void redo(CoreModelGraph graph) {
            showInside(graph);
            String subPageId = subPageId();
            if (subPageId != null) CoreStorage.PageRegistry.removeModuleSubPage(subPageId);
        }

        @Override public String getDescription() { return "Expand Module into " + innerNodes.size() + " components"; }
    }

    public static class GroupModule extends ModuleSwap {
        public GroupModule(List<CoreModelNode> groupedNodes, CoreModelNode moduleNode, List<ConnectionEdge> originalEdges, List<ConnectionEdge> rewires) { super(moduleNode, groupedNodes, originalEdges, rewires, moduleNode.getSubGraph() != null ? moduleNode.getSubGraph().getFrames() : List.of(), moduleNode.getSubGraph() != null ? moduleNode.getSubGraph().getStickyNotes() : List.of(), null); }

        @Override public void undo(CoreModelGraph graph) {
            showInside(graph);
            String subPageId = subPageId();
            if (subPageId != null) CoreSolverModules.removeModuleSubPageSafely(subPageId);
        }

        @Override public void redo(CoreModelGraph graph) {
            innerNodes.forEach(graph::removeNode);
            addMissing(graph, moduleNode);
            moduleEdges.forEach(graph::addConnection);
            frames.forEach(graph::removeFrame);
            notes.forEach(graph::removeStickyNote);
            restoreSubPage();
        }

        @Override public String getDescription() { return "Group " + innerNodes.size() + " components into Module"; }
    }

    public record FlipNodes(Map<String, Boolean> previousStates, Map<String, Boolean> newStates) implements TwoWay {
        public FlipNodes {
            previousStates = new HashMap<>(previousStates);
            newStates = new HashMap<>(newStates);
        }

        public FlipNodes(CoreModelNode node, boolean previousState, boolean newState) { this(Map.of(node.id, previousState), Map.of(node.id, newState)); }

        @Override public void apply(CoreModelGraph graph, boolean redo) {
            (redo ? newStates : previousStates).forEach((id, flipped) -> {
                CoreModelNode node = graph.findNodeById(id);
                if (node != null) node.isFlipped = flipped;
            });
        }

        @Override public String getDescription() { return "Flip " + newStates.size() + " nodes horizontally"; }
    }

    /** Title and colour of a box. */
    public record ModifyFrame(String frameId, String oldTitle, String newTitle, int oldColor, int newColor) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, boolean redo) {
            CoreModelBox frame = graph.findFrameById(frameId);
            if (frame == null) return;
            frame.setTitle(redo ? newTitle : oldTitle);
            frame.color = redo ? newColor : oldColor;
        }

        @Override public String getDescription() { return "Modify Frame Properties"; }
    }

    public record ModifyNote(String noteId, String oldTitle, String newTitle, String oldContent, String newContent, int oldColor, int newColor)

            implements TwoWay {
        @Override public void apply(CoreModelGraph graph, boolean redo) {
            CoreModelBox.Note note = graph.findStickyNoteById(noteId);
            if (note == null) return;
            note.setTitle(redo ? newTitle : oldTitle);
            note.setContent(redo ? newContent : oldContent);
            note.color = redo ? newColor : oldColor;
        }
        @Override public String getDescription() { return "Modify Note Properties"; }
    }

    /** One setting of a node: count, tier, overclock, parallel, name or Balance anchor. */
    public record ModifyProperty<T>(String nodeId, String label, T oldValue, T newValue, Setter<T> setter) implements TwoWay {
        interface Setter<T> { void set(CoreModelGraph graph, CoreModelNode node, T value); }
        public static ModifyProperty<Double> machineCount(String nodeId, double oldVal, double newVal) { return new ModifyProperty<>(nodeId, "machine count", oldVal, newVal, (g, n, v) -> n.setMachineCount(v)); }
        public static ModifyProperty<CoreModelTypes.Voltage> targetTier(String nodeId, CoreModelTypes.Voltage oldVal, CoreModelTypes.Voltage newVal) { return new ModifyProperty<>(nodeId, "target tier", oldVal, newVal, (g, n, v) -> n.setTargetTier(v)); }
        public static ModifyProperty<CoreModelTypes.Overclock> overclockMode(String nodeId, CoreModelTypes.Overclock oldVal, CoreModelTypes.Overclock newVal) { return new ModifyProperty<>(nodeId, "overclock mode", oldVal, newVal, (g, n, v) -> n.setOverclockMode(v)); }
        public static ModifyProperty<Integer> parallel(String nodeId, int oldVal, int newVal) { return new ModifyProperty<>(nodeId, "parallel", oldVal, newVal, (g, n, v) -> n.setParallel(v)); }
        public static ModifyProperty<String> customName(String nodeId, String oldVal, String newVal) { return new ModifyProperty<>(nodeId, "custom name", oldVal, newVal, (g, n, v) -> n.setName(v)); }

        /** Turning the anchor on takes it off every other node. */
        public static ModifyProperty<Boolean> baseAnchor(String nodeId, boolean oldVal, boolean newVal) {
            return new ModifyProperty<>(nodeId, "base anchor", oldVal, newVal, (g, n, v) -> {
                if (!v) n.isBaseNode = false;
                else for (CoreModelNode other : g.getNodes()) other.isBaseNode = other.id.equals(nodeId);
            });
        }

        @Override public void apply(CoreModelGraph graph, boolean redo) {
            T val = redo ? newValue : oldValue;
            CoreModelNode node = graph.findNodeById(nodeId);
            if (node == null || val == null) return;
            setter.set(graph, node, val);
            if (node.isCompoundNode()) graph.syncCompoundParameters(node);
            if (graph.isShared(node)) graph.syncSharedHardware(node);
        }

        @Override public String getDescription() { return "Modify " + label; }
    }

    /** Arrange, as one undo step: every position and box size before and after. */
    public record ArrangeBoard(CoreLayout.Positions before, CoreLayout.Positions after) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, boolean redo) { (redo ? after : before).restore(graph); }
        @Override public String getDescription() { return "Arrange"; }
    }

    /** Moves nodes, notes and frames by {dx, dy}. */
    public record MoveComponents(Map<String, double[]> nodeDeltas, Map<String, double[]> noteDeltas, Map<String, double[]> frameDeltas)

            implements TwoWay {
        public MoveComponents {
            nodeDeltas = nodeDeltas != null ? new HashMap<>(nodeDeltas) : Map.of();
            noteDeltas = noteDeltas != null ? new HashMap<>(noteDeltas) : Map.of();
            frameDeltas = frameDeltas != null ? new HashMap<>(frameDeltas) : Map.of();
        }
        public MoveComponents(Map<String, double[]> nodeDeltas) { this(nodeDeltas, Map.of(), Map.of()); }
        @Override public void apply(CoreModelGraph graph, boolean redo) {
            double s = redo ? 1 : -1;
            nodeDeltas.forEach((id, d) -> {
                CoreModelNode node = graph.findNodeById(id);
                if (node == null) return;
                node.posX = node.posX + s * d[0];
                node.posY = node.posY + s * d[1];
            });
            noteDeltas.forEach((id, d) -> {
                CoreModelBox.Note note = graph.findStickyNoteById(id);
                if (note != null) note.moveBy(s * d[0], s * d[1]);
            });
            frameDeltas.forEach((id, d) -> {
                CoreModelBox frame = graph.findFrameById(id);
                if (frame != null) frame.moveBy(s * d[0], s * d[1]);
            });
        }
        @Override public String getDescription() { return "Move " + (nodeDeltas.size() + noteDeltas.size() + frameDeltas.size()) + " components"; }
    }

    public record ResizeFrame(String frameId, double oldX, double oldY, double oldW, double oldH, double newX, double newY, double newW, double newH, String description) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, boolean redo) {
            CoreModelBox frame = graph.findFrameById(frameId);
            if (frame == null) return;
            frame.posX = redo ? newX : oldX;
            frame.posY = redo ? newY : oldY;
            frame.setWidth(redo ? newW : oldW);
            frame.setHeight(redo ? newH : oldH);
        }

        @Override public String getDescription() { return description; }
    }

    public record ResizeNote(String noteId, double oldW, double oldH, double newW, double newH, String description) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, boolean redo) {
            CoreModelBox.Note note = graph.findStickyNoteById(noteId);
            if (note == null) return;
            note.setWidth(redo ? newW : oldW);
            note.setHeight(redo ? newH : oldH);
        }

        @Override public String getDescription() { return description; }
    }

    /** Picks an alternative ingredient on a slot. */
    public record SelectAlternative(String nodeId, int slotIndex, boolean isInput, ResourceLocation oldAlternativeId, ResourceLocation newAlternativeId)

            implements TwoWay {
        @Override public void apply(CoreModelGraph graph, boolean redo) {
            CoreModelNode node = graph.findNodeById(nodeId);
            if (node == null) return;
            List<CoreModelRecipe.Stack> list = isInput ? node.inputs : node.outputs;
            if (slotIndex >= 0 && slotIndex < list.size()) list.get(slotIndex).selectAlternative(redo ? newAlternativeId : oldAlternativeId);
        }
        @Override public String getDescription() { return "Select alternative ingredient"; }
    }

    /** Swap Ore on a module card: the swap on its page, the card's slots and the wires on the page the card sits on, as one undo step. */
    public record SwapModuleOre(String moduleId, Command onPage, List<CoreModelRecipe.Stack> inputsBefore, List<CoreModelRecipe.Stack> outputsBefore, List<CoreModelRecipe.Stack> inputsAfter, List<CoreModelRecipe.Stack> outputsAfter, List<ConnectionEdge> edgesBefore, List<ConnectionEdge> edgesAfter) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, boolean redo) {
            CoreModelNode module = graph.findNodeById(moduleId);
            CoreModelGraph page = module != null ? CoreSolverModules.pageGraph(module) : null;
            if (page == null) return;
            if (redo) { onPage.redo(page); } else { onPage.undo(page); }
            // The card's slots first in their old order, so the sync keeps it and the saved wires point at the right slots.
            module.inputs.clear();
            module.outputs.clear();
            for (CoreModelRecipe.Stack s : redo ? inputsAfter : inputsBefore) module.inputs.add(s.copy());
            for (CoreModelRecipe.Stack s : redo ? outputsAfter : outputsBefore) module.outputs.add(s.copy());
            CoreSolverModules.syncModulePortsFromSubGraph(module, page);
            graph.clearConnections();
            graph.addConnections(redo ? edgesAfter : edgesBefore);
            graph.invalidatePortStatsCache();
        }

        @Override public String getDescription() { return "Swap ore in module"; }
    }

    /**
     * Any change to the machine, settings or recipe of some nodes, as one undo step: each node's saved data before and after,
     * put back on the node with the same id, which keeps its place on the board. With wires given, the wires touching those nodes are put back too.
     */
    public record SetNodes(Map<String, CompoundTag> before, Map<String, CompoundTag> after, List<ConnectionEdge> edgesBefore, List<ConnectionEdge> edgesAfter, String description) implements TwoWay {
        public SetNodes {
            before = new LinkedHashMap<>(before);
            after = new LinkedHashMap<>(after);
            edgesBefore = edgesBefore != null ? touching(edgesBefore, before.keySet()) : null;
            edgesAfter = edgesAfter != null ? touching(edgesAfter, before.keySet()) : null;
        }

        /** The nodes' data as it is now, a compound machine's other layers included. */
        public static Map<String, CompoundTag> save(Collection<CoreModelNode> nodes) {
            Map<String, CompoundTag> saved = new LinkedHashMap<>();
            for (CoreModelNode n : nodes) save(saved, n);
            return saved;
        }

        /** Adds the node, and a compound machine's other layers, unless they are saved already. */
        public static void save(Map<String, CompoundTag> saved, CoreModelNode node) {
            List<CoreModelNode> layers = node.isCompoundNode() && node.parentGraph != null ? node.parentGraph.findCompoundSiblingNodes(node.getCompoundGroupId()) : List.of(node);
            for (CoreModelNode n : layers) saved.computeIfAbsent(n.id, id -> n.serializeNBT());
        }

        /** The step from {@code before} to now. {@code edgesBefore} is every wire before the change, or null when the change left the wires alone. */
        public static SetNodes since(CoreModelGraph graph, Map<String, CompoundTag> before, List<ConnectionEdge> edgesBefore, String description) {
            Map<String, CompoundTag> after = new LinkedHashMap<>();
            for (String id : before.keySet()) { if (graph.findNodeById(id) != null) after.put(id, graph.findNodeById(id).serializeNBT()); }
            return new SetNodes(before, after, edgesBefore, edgesBefore != null ? graph.getConnections() : null, description);
        }

        private static List<ConnectionEdge> touching(List<ConnectionEdge> edges, Set<String> ids) { return edges.stream().filter(e -> ids.contains(e.fromNodeId()) || ids.contains(e.toNodeId())).toList(); }

        @Override public void apply(CoreModelGraph graph, boolean redo) {
            for (CompoundTag tag : (redo ? after : before).values()) {
                CoreModelNode node = graph.findNodeById(tag.getString("id"));
                CoreModelNode saved = node != null ? CoreModelNode.deserializeNBT(tag) : null;
                if (saved == null) continue;
                double x = node.posX, y = node.posY;
                node.copyFieldsFrom(saved, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
                node.setPos(x, y);
            }
            List<ConnectionEdge> edges = redo ? edgesAfter : edgesBefore;
            if (edges != null) {
                graph.removeConnectionIf(e -> before.containsKey(e.fromNodeId()) || before.containsKey(e.toNodeId()));
                graph.addConnections(edges);
            }
            graph.invalidatePortStatsCache();
        }

        @Override public String getDescription() { return description; }
    }
}
