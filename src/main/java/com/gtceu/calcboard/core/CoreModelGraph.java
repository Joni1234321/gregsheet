package com.gtceu.calcboard.core;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreSolver.Wiring;
import com.gtceu.calcboard.core.CoreSolverBalance.Counts;
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow;
import com.gtceu.calcboard.core.CoreModelTypes.Build;
import com.gtceu.calcboard.core.CoreModelBox.BoxKind;
import com.gtceu.calcboard.core.CoreModelNode.Anchoring;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;
import net.minecraft.nbt.*;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.clamp;
import static com.gtceu.calcboard.core.CoreUtil.listTag;
/** One board: nodes, wires, boxes and notes, and their saving. The maths is in CoreSolver and CoreSolverModules. */
public class CoreModelGraph {
    private final List<CoreModelNode> nodes = new ArrayList<>();
    private final List<ConnectionEdge> connections = new ArrayList<>();
    private final List<CoreModelBox> boxes = new ArrayList<>();
    private final List<CoreModelBox.Note> stickyNotes = new ArrayList<>();
    private final Map<String, CoreModelNode> nodeMap = new HashMap<>();
    private final Map<PortKey, CoreSolver.PortFlowStats> portStatsCache = new HashMap<>();
    private final AtomicReference<Snapshot> currentSnapshot = new AtomicReference<>(Snapshot.EMPTY);
    public CoreSolverSummary.Balance cachedSummary = null;

    public Snapshot captureSnapshot() {
        var map = new HashMap<String, CoreModelRoles.CalcSnapshot>();
        for (CoreModelNode node : nodes) map.put(node.id, node.role.captureSnapshot(this));
        Snapshot snapshot = new Snapshot(map, System.currentTimeMillis());
        currentSnapshot.set(snapshot);
        return snapshot;
    }

    public CoreModelRoles.CalcSnapshot getNodeSnapshot(String nodeId) {
        Snapshot snap = currentSnapshot.get();
        return (snap == Snapshot.EMPTY && !nodes.isEmpty() ? captureSnapshot() : snap).getNodeSnapshot(nodeId);
    }

    public record PortKey(String nodeId, Side side, int portIndex) {}

    public void invalidatePortStatsCache() {
        portStatsCache.clear();
        markSummaryDirty();
        nodes.forEach(n -> n.role.markDirty());
    }

    /** The board's worked-out flows; cleared with every change. */
    CoreSolver.Flow flow;

    public void markSummaryDirty() {
        this.cachedSummary = null;
        this.flow = null;
    }

    public boolean isSummaryDirty() { return cachedSummary == null; }
    public void setCachedSummary(CoreSolverSummary.Balance cachedSummary) { this.cachedSummary = cachedSummary; }

    public record ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double fixedFlowLimit, int priority, double weight) {
        public ConnectionEdge {
            weight = sanitizeWeight(weight);
            fixedFlowLimit = Double.isFinite(fixedFlowLimit) ? Math.max(0.0, fixedFlowLimit) : 0.0;
            priority = clamp(priority, 0, 99);
        }

        public static double sanitizeWeight(double w) { return Double.isFinite(w) && w >= 0.0 ? w : 1.0; }
        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex) { this(fromNodeId, outputIndex, toNodeId, inputIndex, 0.0, 0, 1.0); }
        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double fixedFlowLimit, int priority) { this(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, priority, 1.0); }
        public boolean hasFixedLimit() { return fixedFlowLimit > EPS; }
        // The constructor clamps the priority.
        public ConnectionEdge withPriority(int pri) { return new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, pri, weight); }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("fromNode", fromNodeId);
            tag.putInt("outIdx", outputIndex);
            tag.putString("toNode", toNodeId);
            tag.putInt("inIdx", inputIndex);
            if (hasFixedLimit()) tag.putDouble("fixedLimit", fixedFlowLimit);
            if (priority != 0) tag.putInt("priority", priority);
            if (Math.abs(weight - 1.0) > EPS) tag.putDouble("weight", weight);
            return tag;
        }

        public static ConnectionEdge deserializeNBT(CompoundTag tag) {
            // A missing key reads as 0; a negative weight loads as 0, not as the default 1.
            double weight = tag.contains("weight") ? Math.max(0.0, tag.getDouble("weight")) : 1.0;
            return new ConnectionEdge(tag.getString("fromNode"), tag.getInt("outIdx"), tag.getString("toNode"), tag.getInt("inIdx"), tag.getDouble("fixedLimit"), tag.getInt("priority"), weight);
        }
    }

    public List<CoreModelNode> getNodes() { return Collections.unmodifiableList(nodes); }
    public List<ConnectionEdge> getConnections() { return Collections.unmodifiableList(connections); }
    public List<CoreModelBox> getBoxes() { return Collections.unmodifiableList(boxes); }
    public List<CoreModelBox.Note> getStickyNotes() { return Collections.unmodifiableList(stickyNotes); }
    public void addStickyNote(CoreModelBox.Note note) { if (!stickyNotes.contains(note)) stickyNotes.add(note); }
    public void removeStickyNote(CoreModelBox.Note note) { stickyNotes.remove(note); }

    public CoreModelBox.Note findStickyNoteById(String id) {
        for (CoreModelBox.Note n : stickyNotes) { if (n.id.equals(id)) return n; }
        return null;
    }

    public void addBox(CoreModelBox box) { if (!boxes.contains(box)) boxes.add(box); }

    public void removeBox(CoreModelBox box) {
        if (box.boxKind == BoxKind.COMPOUND && !box.compoundGroupId.isEmpty()) { deleteCompoundGroup(box.compoundGroupId); }
        else { boxes.remove(box); }
    }

    public CoreModelBox findBoxById(String id) {
        for (CoreModelBox f : boxes) { if (f.id.equals(id)) return f; }
        return null;
    }

    public CoreModelBox findBoxEnclosingNode(CoreModelNode node) {
        double cx = node.posX + node.getCardWidth() / 2.0;
        double cy = node.posY + node.getDisplayHeight() / 2.0;
        for (CoreModelBox box : boxes) { if (box.containsNode(node.id) || box.isPointInside(cx, cy)) return box; }
        return null;
    }

    // ---------------------------------------------------------------- shared machines
    /** The recipes sharing this node's machine, itself included, in board order. */
    public List<CoreModelNode> sharedGroup(CoreModelNode node) {
        String group = node.properties.get(CoreModelProps.SHARED_GROUP);
        if (group.isEmpty() || node.isJunction()) return List.of(node);
        var result = new ArrayList<CoreModelNode>();
        for (CoreModelNode n : nodes) { if (!n.isJunction() && group.equals(n.properties.get(CoreModelProps.SHARED_GROUP))) result.add(n); }
        return result;
    }

    /** Whether the node takes turns in one machine with at least one other recipe on this page. */
    public boolean isShared(CoreModelNode node) { return sharedGroup(node).size() > 1; }
    /** Every group of two or more recipes sharing a machine, by group id. */
    public Map<String, List<CoreModelNode>> sharedGroups() { return sharedGroups(nodes); }

    public static Map<String, List<CoreModelNode>> sharedGroups(Collection<CoreModelNode> from) {
        var groups = new LinkedHashMap<String, List<CoreModelNode>>();
        for (CoreModelNode n : from) {
            String group = n.properties.get(CoreModelProps.SHARED_GROUP);
            if (!group.isEmpty() && !n.isJunction()) groups.computeIfAbsent(group, k -> new ArrayList<>()).add(n);
        }
        groups.values().removeIf(g -> g.size() < 2);
        return groups;
    }

    /** How busy the one shared machine is: the machine counts of the working recipes added up. */
    public double sharedBusy(List<CoreModelNode> group) {
        double total = 0.0;
        for (CoreModelNode n : group) { if (n.role.isOperational(this)) total += n.getMachineCount(); }
        return total;
    }

    /** Whole machines needed for that much work. */
    public static int machinesToBuild(double busy) { return Math.max(1, (int) Math.ceil(busy - 0.00001)); }
    /** How much of the time those machines are working, 0 to 1. */
    public static double sharedLoad(double busy) { return busy / machinesToBuild(busy); }

    /** Copies the source's machine, tier and settings to its shared group (circuits stay). */
    public void syncSharedHardware(CoreModelNode source) { for (CoreModelNode target : sharedGroup(source)) { if (target != source) copyHardware(source, target); } }

    /** A recipe's machine and its settings, for shared machines and compound layers. New machine settings go here. */
    private static void copyHardware(CoreModelNode from, CoreModelNode to) {
        if (from.getMachineIcon() != null) to.setMachineIcon(from.getMachineIcon());
        to.setMultiblock(from.isMultiblock() ? Build.MULTIBLOCK : Build.SINGLEBLOCK);
        to.getAddons().clear();
        for (CoreCatalogAddon addon : from.getAddons()) to.getAddons().add(addon.copy());
        to.setTargetTier(from.getTargetTier());
        to.setSteamMode(from.getSteamMode());
        to.setOverclockMode(from.getOverclockMode());
        to.setParallel(from.getParallel());
        to.setCustomParallel(from.getCustomParallel());
        to.setRotorName(from.getRotorName());
        to.setRotorEfficiency(from.getRotorEfficiency());
        to.setRotorPower(from.getRotorPower());
        to.setBoilerThrottle(from.getBoilerThrottle());
        to.markOverclockDirty();
    }

    public void addNode(CoreModelNode node) {
        if (node == null) return;
        node.setParentGraph(this);
        nodes.add(node);
        nodeMap.put(node.id, node);
        if (node.isCompoundNode()) findCompoundSiblingNodes(node.getCompoundGroupId()).forEach(CoreModelNode::markOverclockDirty);
        invalidatePortStatsCache();
    }

    /** A throwaway graph of the given nodes and the wires between them, for sums. The nodes still belong to this graph. */
    public CoreModelGraph subset(Set<String> ids) {
        CoreModelGraph sub = new CoreModelGraph();
        for (CoreModelNode n : nodes) {
            if (!ids.contains(n.id)) continue;
            sub.nodes.add(n);
            sub.nodeMap.put(n.id, n);
        }
        for (ConnectionEdge e : connections) { if (ids.contains(e.fromNodeId) && ids.contains(e.toNodeId)) sub.connections.add(e); }
        return sub;
    }

    public void removeNode(String nodeId) { removeNode(findNodeById(nodeId)); }

    public void removeNode(CoreModelNode node) {
        if (node == null) return;
        if (node.isCompoundNode()) {
            deleteCompoundGroup(node.getCompoundGroupId());
            return;
        }
        nodes.remove(node);
        nodeMap.remove(node.id);
        node.setParentGraph(null);
        connections.removeIf(edge -> edge.fromNodeId.equals(node.id) || edge.toNodeId.equals(node.id));
        for (CoreModelBox f : boxes) f.removeNode(node.id);
        invalidatePortStatsCache();
    }

    public void bringNodeToFront(CoreModelNode node) { if (nodes.remove(node)) nodes.add(node); }

    public List<CoreModelNode> findCompoundSiblingNodes(String compoundGroupId) {
        if (compoundGroupId.isEmpty()) return Collections.emptyList();
        var siblings = new ArrayList<CoreModelNode>();
        for (CoreModelNode n : nodes) { if (compoundGroupId.equals(n.getCompoundGroupId())) siblings.add(n); }
        repairCompoundGroupIndices(siblings, compoundGroupId);
        return siblings;
    }

    public CoreModelBox findCompoundBox(String compoundGroupId) {
        if (compoundGroupId.isEmpty()) return null;
        for (CoreModelBox f : boxes) {
            if (f.boxKind == BoxKind.COMPOUND && compoundGroupId.equals(f.compoundGroupId)) { return f; }
        }
        return null;
    }

    public void deleteCompoundGroup(String compoundGroupId) {
        if (compoundGroupId.isEmpty()) return;
        var siblings = findCompoundSiblingNodes(compoundGroupId);
        Set<String> siblingIds = new HashSet<>();
        for (CoreModelNode n : siblings) {
            siblingIds.add(n.id);
            nodes.remove(n);
            nodeMap.remove(n.id);
            n.setParentGraph(null);
        }
        connections.removeIf(edge -> siblingIds.contains(edge.fromNodeId) || siblingIds.contains(edge.toNodeId));
        boxes.removeIf(f -> f.boxKind == BoxKind.COMPOUND && compoundGroupId.equals(f.compoundGroupId));
        for (CoreModelBox f : boxes) siblingIds.forEach(f::removeNode);
        invalidatePortStatsCache();
    }

    private transient Toggle syncingCompound = Toggle.OFF;

    public void markCompoundGroupRolesDirty(String compoundGroupId) {
        for (CoreModelNode n : nodes) { if (compoundGroupId.equals(n.getCompoundGroupId())) n.role.markDirty(); }
    }

    public void syncCompoundParameters(CoreModelNode sourceNode) {
        if (syncingCompound == Toggle.ON || !sourceNode.isCompoundNode()) return;
        String groupId = sourceNode.getCompoundGroupId();
        var siblings = findCompoundSiblingNodes(groupId);
        syncingCompound = Toggle.ON;
        try {
            for (CoreModelNode sibling : siblings) { if (!sibling.id.equals(sourceNode.id)) syncSingleCompoundSibling(sourceNode, sibling, groupId); }
            for (CoreModelNode sibling : siblings) sibling.syncProjectedPorts();
        } finally { syncingCompound = Toggle.OFF; }
        invalidatePortStatsCache();
    }

    private void syncSingleCompoundSibling(CoreModelNode sourceNode, CoreModelNode sibling, String groupId) {
        int sibLayerIndex = sibling.getCompoundLayerIndex();
        int sibTotalLayers = sibling.getCompoundTotalLayers();
        String sibMasterId = sibling.getCompoundMasterNodeId();
        sibling.setGenerator(sourceNode.isGenerator() ? PowerFlow.GENERATOR : PowerFlow.CONSUMER);
        sibling.properties.copyFrom(sourceNode.properties);
        sibling.setCompoundMetadata(groupId, sibLayerIndex, sibTotalLayers, sibMasterId);
        sibling.setMachineCount(sourceNode.getMachineCount());
        copyHardware(sourceNode, sibling);
    }

    private void repairCompoundGroupIndices(List<CoreModelNode> siblings, String groupId) {
        if (siblings.size() <= 1 || !hasCorruptedCompoundIndices(siblings)) return;
        String masterId = resolveCompoundMasterId(siblings);
        int totalLayers = Math.max(siblings.size(), siblings.get(0).getCompoundTotalLayers());
        int nextIdx = 1;
        for (CoreModelNode sibling : siblings) {
            int assignedIdx = sibling.id.equals(masterId) ? 0 : nextIdx++;
            sibling.setCompoundMetadata(groupId, assignedIdx, totalLayers, masterId);
        }
    }

    private boolean hasCorruptedCompoundIndices(List<CoreModelNode> siblings) {
        var seenIndices = new HashSet<Integer>();
        boolean hasZeroIndex = false;
        for (CoreModelNode sibling : siblings) {
            int idx = sibling.getCompoundLayerIndex();
            if (!seenIndices.add(idx)) return true;
            if (idx == 0) hasZeroIndex = true;
        }
        return !hasZeroIndex;
    }

    private String resolveCompoundMasterId(List<CoreModelNode> siblings) {
        for (CoreModelNode sibling : siblings) {
            String masterId = sibling.getCompoundMasterNodeId();
            if (!masterId.isEmpty() && sibling.id.equals(masterId)) return masterId;
        }
        return siblings.get(0).id;
    }

    public CoreModelNode findNodeById(String id) {
        if (id == null) return null;
        CoreModelNode cached = nodeMap.get(id);
        if (cached != null) return cached;
        // The map can miss nodes added straight to the list.
        for (CoreModelNode n : nodes) {
            if (n.id.equals(id)) {
                nodeMap.put(id, n);
                return n;
            }
        }
        return null;
    }

    public CoreModelNode findBaseNode() {
        for (CoreModelNode n : nodes) { if (n.anchoring == Anchoring.ANCHOR) return n; }
        return null;
    }

    public void setBaseNode(CoreModelNode target) {
        for (CoreModelNode n : nodes) { n.anchoring = n == target ? Anchoring.ANCHOR : Anchoring.FREE; }
    }

    public void clear() {
        for (CoreModelNode n : nodes) n.setParentGraph(null);
        nodes.clear();
        connections.clear();
        boxes.clear();
        stickyNotes.clear();
        nodeMap.clear();
        invalidatePortStatsCache();
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit, int priority) { addConnection(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, 1.0); }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit, int priority, double weight) {
        ConnectionEdge wanted = new ConnectionEdge(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, weight);
        int i = indexOf(fromNodeId, outIdx, toNodeId, inIdx);
        if (i < 0) { connections.add(wanted); }
        else {
            ConnectionEdge edge = connections.get(i);
            if (Math.abs(edge.fixedFlowLimit() - fixedFlowLimit) <= EPS && edge.priority() == priority && Math.abs(edge.weight() - wanted.weight()) <= EPS) return;
            connections.set(i, wanted);
        }
        invalidatePortStatsCache();
    }

    private int indexOf(String fromNodeId, int outIdx, String toNodeId, int inIdx) {
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outIdx && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx) return i;
        }
        return -1;
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx) { addConnection(fromNodeId, outIdx, toNodeId, inIdx, 0.0, 0, 1.0); }
    public void addConnection(ConnectionEdge edge) { addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight()); }
    public void addConnections(Collection<ConnectionEdge> edges) { edges.forEach(this::addConnection); }

    public boolean removeConnection(ConnectionEdge edge) {
        if (!connections.remove(edge)) return false;
        invalidatePortStatsCache();
        return true;
    }

    public boolean removeConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx) { return removeConnectionIf(edge -> edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outIdx && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx); }

    public boolean removeConnectionIf(Predicate<ConnectionEdge> filter) {
        if (!connections.removeIf(filter)) return false;
        invalidatePortStatsCache();
        return true;
    }

    public void clearConnections() {
        connections.clear();
        invalidatePortStatsCache();
    }

    public void clearBoxes() { boxes.clear(); }

    public boolean cleanupInvalidConnections() {
        return removeConnectionIf(edge -> {
            CoreModelNode from = findNodeById(edge.fromNodeId());
            CoreModelNode to = findNodeById(edge.toNodeId());
            if (from == null || to == null) return true;
            if (edge.outputIndex() < 0 || (!from.isJunction() && edge.outputIndex() >= from.outputs.size())) return true;
            if (edge.inputIndex() < 0 || (!to.isJunction() && edge.inputIndex() >= to.inputs.size())) return true;
            CoreModelRecipe.Stack outStack = from.isJunction() ? (from.outputs.isEmpty() ? null : from.outputs.get(0)) : from.outputs.get(edge.outputIndex());
            CoreModelRecipe.Stack inStack = to.isJunction() ? (to.inputs.isEmpty() ? null : to.inputs.get(0)) : to.inputs.get(edge.inputIndex());
            // A junction with no ingredient yet keeps its wires.
            if (outStack == null || inStack == null || outStack.id == null || inStack.id == null) { return !from.isJunction() && !to.isJunction(); }
            if (outStack.isFluid() != inStack.isFluid()) return true;
            return !(outStack.id.equals(inStack.id) || outStack.matchesOrAlternative(inStack) || inStack.matchesOrAlternative(outStack) || (outStack.isStressUnit() && inStack.isStressUnit()));
        });
    }

    public void copyFrom(CoreModelGraph other) {
        clear();
        other.nodes.forEach(this::addNode);
        copyWiresAndBoxes(other);
    }

    private void copyWiresAndBoxes(CoreModelGraph other) {
        connections.addAll(other.connections);
        for (CoreModelBox f : other.boxes) boxes.add(f.copy());
        for (CoreModelBox.Note sn : other.stickyNotes) stickyNotes.add(sn.copy());
    }

    // ---------------------------------------------------------------- solver calls
    public CoreSolverBalance.Result balanceFromAnchor(CoreModelNode anchor) { return CoreSolverBalance.balanceFromAnchor(this, anchor, Counts.WHOLE); }
    public CoreSolverBalance.Result balanceFromAnchor(CoreModelNode anchor, Counts counts) { return CoreSolverBalance.balanceFromAnchor(this, anchor, counts); }
    public Map<String, Double> computeNodeEfficiencies() { return CoreSolver.solve(this); }
    public CoreSolverBalance.Result balanceHarmonized(CoreModelNode anchor) { return CoreSolverBalance.balanceHarmonized(this, anchor); }
    public double getEdgeFlow(ConnectionEdge edge) { return CoreSolver.edgeFlow(this, edge); }
    /** A wire that carries power (steam to a steam machine or turbine), drawn on the power rail. */
    public boolean isPowerWire(ConnectionEdge edge) {
        CoreModelNode to = findNodeById(edge.toNodeId());
        return to != null && to.isPowerInput(edge.inputIndex());
    }

    public CoreSolver.PortFlowStats getInputPortStats(CoreModelNode node, int inputIndex) { return cachedPortStats(node, Side.INPUT, inputIndex); }
    public CoreSolver.PortFlowStats getOutputPortStats(CoreModelNode node, int outputIndex) { return cachedPortStats(node, Side.OUTPUT, outputIndex); }

    private CoreSolver.PortFlowStats cachedPortStats(CoreModelNode node, Side side, int index) {
        if (node == null) return new CoreSolver.PortFlowStats(0, 0, 0, Wiring.UNWIRED);
        PortKey key = new PortKey(node.id, side, index);
        CoreSolver.PortFlowStats stats = portStatsCache.get(key);
        if (stats == null) {
            stats = side == Side.INPUT ? CoreSolverSummary.getInputPortStats(this, node, index) : CoreSolverSummary.getOutputPortStats(this, node, index);
            portStatsCache.put(key, stats);
        }
        return stats;
    }

    public CoreSolver.PortFlowStats getBatchInputPortStats(CoreModelNode node, int inputIndex) { return node == null ? new CoreSolver.PortFlowStats(0, 0, 0, Wiring.UNWIRED) : CoreSolverSummary.getBatchInputPortStats(this, node, inputIndex); }
    public CoreSolver.PortFlowStats getBatchOutputPortStats(CoreModelNode node, int outputIndex) { return node == null ? new CoreSolver.PortFlowStats(0, 0, 0, Wiring.UNWIRED) : CoreSolverSummary.getBatchOutputPortStats(this, node, outputIndex); }

    public CoreSolverSummary.Balance computeSummary() {
        CoreSolverSummary.Balance summary = CoreSolverSummary.computeSummary(this);
        setCachedSummary(summary);
        return summary;
    }

    // ---------------------------------------------------------------- modules
    public CoreModelNode groupIntoModule(String moduleName) { return CoreSolverModules.groupIntoModule(this, null, moduleName); }
    public CoreModelNode groupIntoModule(Set<String> targetNodeIds, String moduleName) { return groupIntoModule(targetNodeIds, moduleName, null); }
    public CoreModelNode groupIntoModule(Set<String> targetNodeIds, String moduleName, CoreModelBox primaryBox) { return CoreSolverModules.groupIntoModule(this, targetNodeIds, moduleName, primaryBox); }
    // ---------------------------------------------------------------- saving
    public CompoundTag serializeNBT() { return serializeNBT(0, 0, 1.0); }
    public CompoundTag serializeNBT(double panX, double panY, double zoom) { return serializeNBT(panX, panY, zoom, Collections.newSetFromMap(new IdentityHashMap<>()), 0); }

    public CompoundTag serializeNBT(double panX, double panY, double zoom, Set<CoreModelGraph> visitedGraphs, int depth) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("panX", panX);
        tag.putDouble("panY", panY);
        tag.putDouble("zoom", zoom);
        visitedGraphs.add(this);
        tag.put("nodes", listTag(nodes, n -> n.serializeNBT(visitedGraphs, depth)));
        tag.put("connections", listTag(connections, ConnectionEdge::serializeNBT));
        if (!boxes.isEmpty()) tag.put("frames", listTag(boxes, CoreModelBox::serializeNBT));
        if (!stickyNotes.isEmpty()) tag.put("stickyNotes", listTag(stickyNotes, CoreModelBox.Note::serializeNBT));
        return tag;
    }

    private static void readList(CompoundTag tag, String key, Consumer<CompoundTag> read) {
        if (!tag.contains(key, Tag.TAG_LIST)) return;
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) read.accept(list.getCompound(i));
    }

    public static CoreModelGraph deserializeNBT(CompoundTag tag) {
        CoreModelGraph graph = new CoreModelGraph();
        readList(tag, "nodes", t -> graph.addNode(CoreModelNode.deserializeNBT(t)));
        readList(tag, "connections", t -> graph.connections.add(ConnectionEdge.deserializeNBT(t)));
        graph.connections.removeIf(e -> !graph.nodeMap.containsKey(e.fromNodeId()) || !graph.nodeMap.containsKey(e.toNodeId()));
        readList(tag, "frames", t -> graph.readBox(CoreModelBox.deserializeNBT(t)));
        readList(tag, "stickyNotes", t -> graph.stickyNotes.add(CoreModelBox.Note.deserializeNBT(t)));
        return graph;
    }

    /** An old shared machine box becomes a shared group of its recipes, with normal cards and no box. */
    private void readBox(CoreModelBox box) {
        if (!box.legacySharedMachine) {
            boxes.add(box);
            return;
        }
        List<CoreModelNode> members = new ArrayList<>();
        for (String id : box.containedNodeIds) {
            CoreModelNode n = findNodeById(id);
            if (n != null) members.add(n);
        }
        if (members.isEmpty()) members = box.getEnclosedNodes(nodes);
        for (CoreModelNode n : members) {
            if (n.isJunction()) continue;
            n.properties.set(CoreModelProps.SHARED_GROUP, box.id);
            n.setCardWidth(CoreModelNode.DEFAULT_CARD_WIDTH);
            n.setCardHeight(0);
        }
    }

    public CoreModelGraph copy() { return copy(Collections.newSetFromMap(new IdentityHashMap<>()), 0); }

    public CoreModelGraph copy(Set<CoreModelGraph> visitedGraphs, int depth) {
        if (depth >= 10 || !visitedGraphs.add(this)) return null;
        CoreModelGraph graph = new CoreModelGraph();
        for (CoreModelNode n : nodes) graph.addNode(n.copy(n.id, visitedGraphs, depth));
        graph.copyWiresAndBoxes(this);
        return graph;
    }

    /** Puts another recipe on a node, keeping the wires whose ingredient (same id, fluid or not) is still there. */
    public CoreHistory.SetNodes switchNodeRecipe(CoreModelNode targetNode, CoreModelNode newRecipeTemplate) {
        String nodeId = targetNode.id;
        Predicate<ConnectionEdge> touches = e -> e.fromNodeId().equals(nodeId) || e.toNodeId().equals(nodeId);
        var before = CoreHistory.SetNodes.save(List.of(targetNode));
        var edgesBefore = List.copyOf(connections);
        var oldEdges = edgesBefore.stream().filter(touches).toList();
        List<CoreModelRecipe.Stack> oldInputs = new ArrayList<>(targetNode.inputs), oldOutputs = new ArrayList<>(targetNode.outputs);
        targetNode.setName(newRecipeTemplate.getRawName());
        targetNode.setBaseDurationTicks(newRecipeTemplate.getBaseDurationTicks());
        targetNode.setBaseEUt(newRecipeTemplate.getBaseEUt());
        targetNode.setRecipeTier(newRecipeTemplate.getRecipeTier());
        targetNode.setRecipeCategoryId(newRecipeTemplate.getRecipeCategoryId());
        CoreModelRecipe.Spec incomingSpec = newRecipeTemplate.getBaseSpec();
        if (incomingSpec.baseInputs().isEmpty() && incomingSpec.baseOutputs().isEmpty()) { incomingSpec = CoreModelRecipe.Spec.of(targetNode.id, newRecipeTemplate.getRecipeCategoryId(), newRecipeTemplate.getBaseDurationTicks(), newRecipeTemplate.getBaseEUt(), newRecipeTemplate.inputs, newRecipeTemplate.outputs); }
        targetNode.setBaseSpec(incomingSpec);
        CoreModelNodeLogic.HardwareSync.reconcileForRecipe(targetNode, newRecipeTemplate);
        targetNode.syncProjectedPorts();
        var newEdges = new ArrayList<ConnectionEdge>();
        for (ConnectionEdge edge : oldEdges) {
            boolean incoming = edge.toNodeId().equals(nodeId);
            List<CoreModelRecipe.Stack> oldPorts = incoming ? oldInputs : oldOutputs;
            int oldIdx = incoming ? edge.inputIndex() : edge.outputIndex();
            if (oldIdx < 0 || oldIdx >= oldPorts.size()) continue;
            int newIdx = findMatchingPortIndex(incoming ? targetNode.inputs : targetNode.outputs, oldPorts.get(oldIdx));
            if (newIdx < 0) continue;
            newEdges.add(incoming ? new ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), nodeId, newIdx, edge.fixedFlowLimit(), edge.priority(), edge.weight()) : new ConnectionEdge(nodeId, newIdx, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight()));
        }
        connections.removeIf(touches);
        for (ConnectionEdge e : newEdges) { if (!connections.contains(e)) connections.add(e); }
        invalidatePortStatsCache();
        return CoreHistory.SetNodes.since(this, before, edgesBefore, "Switch recipe to " + targetNode.getRawName());
    }

    private static int findMatchingPortIndex(List<CoreModelRecipe.Stack> ports, CoreModelRecipe.Stack target) {
        if (target.id == null) return -1;
        for (int i = 0; i < ports.size(); i++) {
            CoreModelRecipe.Stack p = ports.get(i);
            if (target.id.equals(p.id) && p.isFluid() == target.isFluid()) { return i; }
        }
        return -1;
    }

    private boolean replaceEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, UnaryOperator<ConnectionEdge> change) {
        int i = indexOf(fromNodeId, outputIndex, toNodeId, inputIndex);
        if (i < 0) return false;
        connections.set(i, change.apply(connections.get(i)));
        invalidatePortStatsCache();
        return true;
    }

    public boolean setConnectionPriority(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, int priority) { return replaceEdge(fromNodeId, outputIndex, toNodeId, inputIndex, e -> e.withPriority(priority)); }
    public boolean setConnectionProperties(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double limit, int priority, double weight) { return replaceEdge(fromNodeId, outputIndex, toNodeId, inputIndex, e -> new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, limit, priority, weight)); }

    /** The calculation state of every node on a board. */
    public record Snapshot(Map<String, CoreModelRoles.CalcSnapshot> nodeSnapshots, long timestamp) {
        public static final Snapshot EMPTY = new Snapshot(Map.of(), 0L);
        public Snapshot { nodeSnapshots = Map.copyOf(nodeSnapshots); }
        public CoreModelRoles.CalcSnapshot getNodeSnapshot(String nodeId) { return nodeSnapshots.getOrDefault(nodeId, CoreModelRoles.CalcSnapshot.EMPTY); }
    }
}
