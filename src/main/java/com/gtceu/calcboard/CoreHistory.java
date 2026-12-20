package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
import com.gtceu.calcboard.CoreModelNode.Facing;
import com.gtceu.calcboard.CoreModelNode.Anchoring;
import com.gtceu.calcboard.CoreModelBox.BoxKind;
import com.gtceu.calcboard.CoreModelTypes.Side;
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

        public static Result delete(CoreModelGraph graph, Set<String> nodeIds, Set<String> noteIds, Set<String> boxIds) {
            int count = nodeIds.size() + noteIds.size() + boxIds.size();
            var removedBoxes = new ArrayList<CoreModelBox>();
            Set<String> allTargetNodeIds = new HashSet<>(nodeIds);
            for (CoreModelNode n : graph.getNodes()) {
                if (nodeIds.contains(n.id) && n.isCompoundNode()) {
                    addIds(allTargetNodeIds, graph.findCompoundSiblingNodes(n.getCompoundGroupId()));
                    CoreModelBox cBox = graph.findCompoundBox(n.getCompoundGroupId());
                    if (cBox != null && !boxIds.contains(cBox.id)) { removedBoxes.add(cBox); }
                }
            }
            for (CoreModelBox box : graph.getBoxes()) {
                if (!boxIds.contains(box.id)) continue;
                if (!removedBoxes.contains(box)) removedBoxes.add(box);
                if (box.boxKind == BoxKind.COMPOUND) addIds(allTargetNodeIds, graph.findCompoundSiblingNodes(box.compoundGroupId));
            }
            var removedNodes = keep(graph.getNodes(), n -> allTargetNodeIds.contains(n.id));
            var removedEdges = keep(graph.getConnections(), e -> allTargetNodeIds.contains(e.fromNodeId()) || allTargetNodeIds.contains(e.toNodeId()));
            var removedNotes = keep(graph.getStickyNotes(), note -> noteIds.contains(note.id));
            for (CoreModelNode n : removedNodes) {
                graph.removeNode(n.id);
                if (n.isModule() && n.getSubPageId() != null) { CoreSolverModules.removeModuleSubPageSafely(n.getSubPageId()); }
            }
            removedEdges.forEach(graph::removeConnection);
            removedNotes.forEach(graph::removeStickyNote);
            removedBoxes.forEach(graph::removeBox);
            var commands = new ArrayList<Command>();
            if (!removedNodes.isEmpty() || !removedEdges.isEmpty()) { commands.add(new CoreHistory.RemoveNodes(removedNodes, removedEdges, "Delete nodes")); }
            if (!removedNotes.isEmpty()) { commands.add(new CoreHistory.RemoveNotes(removedNotes, "Delete notes")); }
            if (!removedBoxes.isEmpty()) { commands.add(new CoreHistory.RemoveBoxes(removedBoxes, "Delete frames")); }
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

    /** Which way a command is played. */
    public enum Replay { UNDO, REDO }

    /** Whether a placement command put its items on the board or took them off. */
    public enum Placing { ADD, REMOVE }

    /** Undo and redo are the same step, run with the old or the new values. */
    interface TwoWay extends CoreHistory.Command {
        void apply(CoreModelGraph graph, Replay replay);
        @Override default void undo(CoreModelGraph graph) { apply(graph, Replay.UNDO); }
        @Override default void redo(CoreModelGraph graph) { apply(graph, Replay.REDO); }
    }

    /** Puts things on the board, or for the Remove commands takes them off, with the opposite on undo. */
    abstract static class Placement<T> implements CoreHistory.Command {
        final List<T> items;
        private final String description;
        private final Placing placing;

        Placement(List<T> items, String description, Placing placing) {
            this.items = new ArrayList<>(items);
            this.description = description;
            this.placing = placing;
        }

        abstract void put(CoreModelGraph graph);
        abstract void take(CoreModelGraph graph);

        @Override public void undo(CoreModelGraph graph) {
            if (placing == Placing.ADD) take(graph);
            else put(graph);
        }

        @Override public void redo(CoreModelGraph graph) {
            if (placing == Placing.ADD) put(graph);
            else take(graph);
        }

        @Override public String getDescription() { return description; }
    }

    private static void addMissing(CoreModelGraph graph, CoreModelNode node) { if (!graph.getNodes().contains(node)) graph.addNode(node); }

    public static class AddBoxes extends Placement<CoreModelBox> {
        public AddBoxes(List<CoreModelBox> boxes, String description) { super(boxes, description, Placing.ADD); }
        public AddBoxes(CoreModelBox box, String description) { this(List.of(box), description); }
        AddBoxes(List<CoreModelBox> boxes, String description, Placing placing) { super(boxes, description, placing); }
        @Override void put(CoreModelGraph graph) { items.forEach(graph::addBox); }
        @Override void take(CoreModelGraph graph) { items.forEach(graph::removeBox); }
    }

    public static class RemoveBoxes extends AddBoxes {
        public RemoveBoxes(List<CoreModelBox> boxes, String description) { super(boxes, description, Placing.REMOVE); }
    }

    public static class AddNotes extends Placement<CoreModelBox.Note> {
        public AddNotes(List<CoreModelBox.Note> notes, String description) { super(notes, description, Placing.ADD); }
        public AddNotes(CoreModelBox.Note note, String description) { this(List.of(note), description); }
        AddNotes(List<CoreModelBox.Note> notes, String description, Placing placing) { super(notes, description, placing); }
        @Override void put(CoreModelGraph graph) { items.forEach(graph::addStickyNote); }
        @Override void take(CoreModelGraph graph) { items.forEach(graph::removeStickyNote); }
    }

    public static class RemoveNotes extends AddNotes {
        public RemoveNotes(List<CoreModelBox.Note> notes, String description) { super(notes, description, Placing.REMOVE); }
    }

    /** Recipe nodes and their wires. */
    public static class AddNodes extends Placement<CoreModelNode> {
        final List<ConnectionEdge> edges;
        public AddNodes(List<CoreModelNode> nodes, List<ConnectionEdge> edges, String description) { this(nodes, edges, description, Placing.ADD); }
        public AddNodes(CoreModelNode node, String description) { this(List.of(node), List.of(), description); }

        AddNodes(List<CoreModelNode> nodes, List<ConnectionEdge> edges, String description, Placing placing) {
            super(nodes, description, placing);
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
            super(nodes, edges, description, Placing.REMOVE);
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

        @Override public void apply(CoreModelGraph graph, Replay replay) {
            if (replay == Replay.REDO) graph.addConnection(edge);
            else graph.removeConnection(edge);
            Double count = replay == Replay.REDO ? newMachineCount : oldMachineCount;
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

    /** Grouping into a module and unpacking it: the card on one side, its contents on the other. */
    abstract static class ModuleSwap implements CoreHistory.Command {
        final CoreModelNode moduleNode;
        final List<CoreModelNode> innerNodes;
        final List<ConnectionEdge> innerEdges;
        final List<ConnectionEdge> moduleEdges;
        final List<CoreModelBox> boxes;
        final List<CoreModelBox.Note> notes;
        final CoreStoragePages.Page capturedSubPage;

        ModuleSwap(CoreModelNode moduleNode, List<CoreModelNode> innerNodes, List<ConnectionEdge> innerEdges, List<ConnectionEdge> moduleEdges, List<CoreModelBox> boxes, List<CoreModelBox.Note> notes, CoreStoragePages.Page capturedSubPage) {
            this.moduleNode = moduleNode;
            this.innerNodes = new ArrayList<>(innerNodes);
            this.innerEdges = new ArrayList<>(innerEdges);
            this.moduleEdges = new ArrayList<>(moduleEdges);
            this.boxes = new ArrayList<>(boxes);
            this.notes = new ArrayList<>(notes);
            this.capturedSubPage = capturedSubPage != null || moduleNode.getSubPageId() == null ? capturedSubPage : CoreStorage.PageRegistry.resolvePage(moduleNode.getSubPageId());
        }

        void showInside(CoreModelGraph graph) {
            graph.removeNode(moduleNode);
            moduleEdges.forEach(graph::removeConnection);
            for (CoreModelNode n : innerNodes) addMissing(graph, n);
            innerEdges.forEach(graph::addConnection);
            boxes.forEach(graph::addBox);
            notes.forEach(graph::addStickyNote);
        }

        String subPageId() { return capturedSubPage != null ? capturedSubPage.id : moduleNode.getSubPageId(); }
        void restoreSubPage() { if (capturedSubPage != null) CoreStorage.PageRegistry.restoreModuleSubPage(capturedSubPage); }
    }

    public static class ExpandModule extends ModuleSwap {
        public ExpandModule(CoreModelNode moduleNode, List<CoreModelNode> expandedNodes, List<ConnectionEdge> restoredEdges, List<ConnectionEdge> moduleEdges, List<CoreModelBox> expandedBoxes, List<CoreModelBox.Note> expandedNotes, CoreStoragePages.Page capturedSubPage) { super(moduleNode, expandedNodes, restoredEdges, moduleEdges, expandedBoxes, expandedNotes, capturedSubPage); }

        @Override public void undo(CoreModelGraph graph) {
            innerNodes.forEach(graph::removeNode);
            innerEdges.forEach(graph::removeConnection);
            boxes.forEach(graph::removeBox);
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
        public GroupModule(List<CoreModelNode> groupedNodes, CoreModelNode moduleNode, List<ConnectionEdge> originalEdges, List<ConnectionEdge> rewires) { super(moduleNode, groupedNodes, originalEdges, rewires, moduleNode.getSubGraph() != null ? moduleNode.getSubGraph().getBoxes() : List.of(), moduleNode.getSubGraph() != null ? moduleNode.getSubGraph().getStickyNotes() : List.of(), null); }

        @Override public void undo(CoreModelGraph graph) {
            showInside(graph);
            String subPageId = subPageId();
            if (subPageId != null) CoreSolverModules.removeModuleSubPageSafely(subPageId);
        }

        @Override public void redo(CoreModelGraph graph) {
            innerNodes.forEach(graph::removeNode);
            addMissing(graph, moduleNode);
            moduleEdges.forEach(graph::addConnection);
            boxes.forEach(graph::removeBox);
            notes.forEach(graph::removeStickyNote);
            restoreSubPage();
        }

        @Override public String getDescription() { return "Group " + innerNodes.size() + " components into Module"; }
    }

    public record FlipNodes(Map<String, Facing> previousStates, Map<String, Facing> newStates) implements TwoWay {
        public FlipNodes {
            previousStates = new HashMap<>(previousStates);
            newStates = new HashMap<>(newStates);
        }

        public FlipNodes(CoreModelNode node, Facing previousState, Facing newState) { this(Map.of(node.id, previousState), Map.of(node.id, newState)); }

        @Override public void apply(CoreModelGraph graph, Replay replay) {
            (replay == Replay.REDO ? newStates : previousStates).forEach((id, facing) -> {
                CoreModelNode node = graph.findNodeById(id);
                if (node != null) node.facing = facing;
            });
        }

        @Override public String getDescription() { return "Flip " + newStates.size() + " nodes horizontally"; }
    }

    /** Title and colour of a box. */
    public record ModifyBox(String boxId, String oldTitle, String newTitle, int oldColor, int newColor) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, Replay replay) {
            CoreModelBox box = graph.findBoxById(boxId);
            if (box == null) return;
            box.setTitle(replay == Replay.REDO ? newTitle : oldTitle);
            box.color = replay == Replay.REDO ? newColor : oldColor;
        }

        @Override public String getDescription() { return "Modify Frame Properties"; }
    }

    public record ModifyNote(String noteId, String oldTitle, String newTitle, String oldContent, String newContent, int oldColor, int newColor)

            implements TwoWay {
        @Override public void apply(CoreModelGraph graph, Replay replay) {
            CoreModelBox.Note note = graph.findStickyNoteById(noteId);
            if (note == null) return;
            note.setTitle(replay == Replay.REDO ? newTitle : oldTitle);
            note.setContent(replay == Replay.REDO ? newContent : oldContent);
            note.color = replay == Replay.REDO ? newColor : oldColor;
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
        public static ModifyProperty<Anchoring> baseAnchor(String nodeId, Anchoring oldVal, Anchoring newVal) {
            return new ModifyProperty<>(nodeId, "base anchor", oldVal, newVal, (g, n, v) -> {
                if (v == Anchoring.FREE) n.anchoring = Anchoring.FREE;
                else for (CoreModelNode other : g.getNodes()) other.anchoring = other.id.equals(nodeId) ? Anchoring.ANCHOR : Anchoring.FREE;
            });
        }

        @Override public void apply(CoreModelGraph graph, Replay replay) {
            T val = replay == Replay.REDO ? newValue : oldValue;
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
        @Override public void apply(CoreModelGraph graph, Replay replay) { (replay == Replay.REDO ? after : before).restore(graph); }
        @Override public String getDescription() { return "Arrange"; }
    }

    /** Moves nodes, notes and Boxes by {dx, dy}. */
    public record MoveComponents(Map<String, double[]> nodeDeltas, Map<String, double[]> noteDeltas, Map<String, double[]> boxDeltas)

            implements TwoWay {
        public MoveComponents {
            nodeDeltas = nodeDeltas != null ? new HashMap<>(nodeDeltas) : Map.of();
            noteDeltas = noteDeltas != null ? new HashMap<>(noteDeltas) : Map.of();
            boxDeltas = boxDeltas != null ? new HashMap<>(boxDeltas) : Map.of();
        }
        public MoveComponents(Map<String, double[]> nodeDeltas) { this(nodeDeltas, Map.of(), Map.of()); }
        @Override public void apply(CoreModelGraph graph, Replay replay) {
            double s = replay == Replay.REDO ? 1 : -1;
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
            boxDeltas.forEach((id, d) -> {
                CoreModelBox box = graph.findBoxById(id);
                if (box != null) box.moveBy(s * d[0], s * d[1]);
            });
        }
        @Override public String getDescription() { return "Move " + (nodeDeltas.size() + noteDeltas.size() + boxDeltas.size()) + " components"; }
    }

    public record ResizeBox(String boxId, double oldX, double oldY, double oldW, double oldH, double newX, double newY, double newW, double newH, String description) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, Replay replay) {
            CoreModelBox box = graph.findBoxById(boxId);
            if (box == null) return;
            box.posX = replay == Replay.REDO ? newX : oldX;
            box.posY = replay == Replay.REDO ? newY : oldY;
            box.setWidth(replay == Replay.REDO ? newW : oldW);
            box.setHeight(replay == Replay.REDO ? newH : oldH);
        }

        @Override public String getDescription() { return description; }
    }

    public record ResizeNote(String noteId, double oldW, double oldH, double newW, double newH, String description) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, Replay replay) {
            CoreModelBox.Note note = graph.findStickyNoteById(noteId);
            if (note == null) return;
            note.setWidth(replay == Replay.REDO ? newW : oldW);
            note.setHeight(replay == Replay.REDO ? newH : oldH);
        }

        @Override public String getDescription() { return description; }
    }

    /** Picks an alternative ingredient on a slot. */
    public record SelectAlternative(String nodeId, int slotIndex, Side side, ResourceLocation oldAlternativeId, ResourceLocation newAlternativeId)

            implements TwoWay {
        @Override public void apply(CoreModelGraph graph, Replay replay) {
            CoreModelNode node = graph.findNodeById(nodeId);
            if (node == null) return;
            List<CoreModelRecipe.Stack> list = side == Side.INPUT ? node.inputs : node.outputs;
            if (slotIndex >= 0 && slotIndex < list.size()) list.get(slotIndex).selectAlternative(replay == Replay.REDO ? newAlternativeId : oldAlternativeId);
        }
        @Override public String getDescription() { return "Select alternative ingredient"; }
    }

    /** Swap Ore on a module card, its slots and outer wires, as one undo step. */
    public record SwapModuleOre(String moduleId, Command onPage, List<CoreModelRecipe.Stack> inputsBefore, List<CoreModelRecipe.Stack> outputsBefore, List<CoreModelRecipe.Stack> inputsAfter, List<CoreModelRecipe.Stack> outputsAfter, List<ConnectionEdge> edgesBefore, List<ConnectionEdge> edgesAfter) implements TwoWay {
        @Override public void apply(CoreModelGraph graph, Replay replay) {
            CoreModelNode module = graph.findNodeById(moduleId);
            CoreModelGraph page = module != null ? CoreSolverModules.pageGraph(module) : null;
            if (page == null) return;
            if (replay == Replay.REDO) { onPage.redo(page); }
            else { onPage.undo(page); }
            // The card's slots first in their old order, so the sync keeps it and the saved wires point at the right slots.
            module.inputs.clear();
            module.outputs.clear();
            for (CoreModelRecipe.Stack s : replay == Replay.REDO ? inputsAfter : inputsBefore) module.inputs.add(s.copy());
            for (CoreModelRecipe.Stack s : replay == Replay.REDO ? outputsAfter : outputsBefore) module.outputs.add(s.copy());
            CoreSolverModules.syncModulePortsFromSubGraph(module, page);
            graph.clearConnections();
            graph.addConnections(replay == Replay.REDO ? edgesAfter : edgesBefore);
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
            var saved = new LinkedHashMap<String, CompoundTag>();
            for (CoreModelNode n : nodes) save(saved, n);
            return saved;
        }

        /** Adds the node, and a compound machine's other layers, unless they are saved already. */
        public static void save(Map<String, CompoundTag> saved, CoreModelNode node) {
            List<CoreModelNode> layers = node.isCompoundNode() && node.parentGraph != null ? node.parentGraph.findCompoundSiblingNodes(node.getCompoundGroupId()) : List.of(node);
            for (CoreModelNode n : layers) saved.computeIfAbsent(n.id, id -> n.serializeNBT());
        }

        /** The step from {@code before} to now. {@code edgesBefore} is every wire before, or null if wires did not change. */
        public static SetNodes since(CoreModelGraph graph, Map<String, CompoundTag> before, List<ConnectionEdge> edgesBefore, String description) {
            var after = new LinkedHashMap<String, CompoundTag>();
            for (String id : before.keySet()) { if (graph.findNodeById(id) != null) after.put(id, graph.findNodeById(id).serializeNBT()); }
            return new SetNodes(before, after, edgesBefore, edgesBefore != null ? graph.getConnections() : null, description);
        }

        private static List<ConnectionEdge> touching(List<ConnectionEdge> edges, Set<String> ids) { return edges.stream().filter(e -> ids.contains(e.fromNodeId()) || ids.contains(e.toNodeId())).toList(); }

        @Override public void apply(CoreModelGraph graph, Replay replay) {
            for (CompoundTag tag : (replay == Replay.REDO ? after : before).values()) {
                CoreModelNode node = graph.findNodeById(tag.getString("id"));
                CoreModelNode saved = node != null ? CoreModelNode.deserializeNBT(tag) : null;
                if (saved == null) continue;
                double x = node.posX, y = node.posY;
                node.copyFieldsFrom(saved, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
                node.setPos(x, y);
            }
            List<ConnectionEdge> edges = replay == Replay.REDO ? edgesAfter : edgesBefore;
            if (edges != null) {
                graph.removeConnectionIf(e -> before.containsKey(e.fromNodeId()) || before.containsKey(e.toNodeId()));
                graph.addConnections(edges);
            }
            graph.invalidatePortStatsCache();
        }

        @Override public String getDescription() { return description; }
    }
}
