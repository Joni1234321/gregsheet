package com.gtceu.calcboard;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;
import net.minecraft.nbt.*;
/** One board: nodes, wires, boxes and notes, and their saving. The maths is in CoreSolver and CoreSolverModules. */
public class CoreModelGraph {
    private final List<CoreModelNode> nodes = new ArrayList<>();
    private final List<ConnectionEdge> connections = new ArrayList<>();
    private final List<CoreModelBox> frames = new ArrayList<>();
    private final List<CoreModelBox.Note> stickyNotes = new ArrayList<>();
    private final Map<String, CoreModelNode> nodeMap = new HashMap<>();
    private final Map<PortKey, CoreSolver.PortFlowStats> portStatsCache = new HashMap<>();
    private final AtomicReference<Snapshot> currentSnapshot = new AtomicReference<>(Snapshot.EMPTY);
    public CoreSolverSummary.Balance cachedSummary = null;

    public Snapshot captureSnapshot() {
        Map<String, CoreModelRoles.CalcSnapshot> map = new HashMap<>();
        for (CoreModelNode node : nodes) map.put(node.id, node.role.captureSnapshot(this));
        Snapshot snapshot = new Snapshot(map, System.currentTimeMillis());
        currentSnapshot.set(snapshot);
        return snapshot;
    }

    public CoreModelRoles.CalcSnapshot getNodeSnapshot(String nodeId) {
        Snapshot snap = currentSnapshot.get();
        return (snap == Snapshot.EMPTY && !nodes.isEmpty() ? captureSnapshot() : snap).getNodeSnapshot(nodeId);
    }

    public record PortKey(String nodeId, boolean isInput, int portIndex) {}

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
            priority = Math.max(0, Math.min(99, priority));
        }

        public static double sanitizeWeight(double w) { return Double.isFinite(w) && w >= 0.0 ? w : 1.0; }
        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex) { this(fromNodeId, outputIndex, toNodeId, inputIndex, 0.0, 0, 1.0); }
        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double fixedFlowLimit, int priority) { this(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, priority, 1.0); }
        public boolean hasFixedLimit() { return fixedFlowLimit > 0.0001; }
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
            if (Math.abs(weight - 1.0) > 0.0001) tag.putDouble("weight", weight);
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
    public List<CoreModelBox> getFrames() { return Collections.unmodifiableList(frames); }
    public List<CoreModelBox.Note> getStickyNotes() { return Collections.unmodifiableList(stickyNotes); }
    public void addStickyNote(CoreModelBox.Note note) { if (!stickyNotes.contains(note)) stickyNotes.add(note); }
    public void removeStickyNote(CoreModelBox.Note note) { stickyNotes.remove(note); }

    public CoreModelBox.Note findStickyNoteById(String id) {
        for (CoreModelBox.Note n : stickyNotes) { if (n.id.equals(id)) return n; }
        return null;
    }

    public void addFrame(CoreModelBox frame) { if (!frames.contains(frame)) frames.add(frame); }

    public void removeFrame(CoreModelBox frame) {
        if (frame.isCompoundFrame && !frame.compoundGroupId.isEmpty()) { deleteCompoundGroup(frame.compoundGroupId); } else { frames.remove(frame); }
    }

    public CoreModelBox findFrameById(String id) {
        for (CoreModelBox f : frames) { if (f.id.equals(id)) return f; }
        return null;
    }

    public CoreModelBox findFrameEnclosingNode(CoreModelNode node) {
        double cx = node.posX + node.getCardWidth() / 2.0;
        double cy = node.posY + node.getDisplayHeight() / 2.0;
        for (CoreModelBox frame : frames) { if (frame.containsNode(node.id) || frame.isPointInside(cx, cy)) return frame; }
        return null;
    }

    // ---------------------------------------------------------------- shared machines
    /** The recipes taking turns in this node's machine, itself included, in board order; just itself when it is not shared. */
    public List<CoreModelNode> sharedGroup(CoreModelNode node) {
        String group = node.properties.get(CoreModelProps.SHARED_GROUP);
        if (group.isEmpty() || node.isJunction()) return List.of(node);
        List<CoreModelNode> result = new ArrayList<>();
        for (CoreModelNode n : nodes) { if (!n.isJunction() && group.equals(n.properties.get(CoreModelProps.SHARED_GROUP))) result.add(n); }
        return result;
    }

    /** Whether the node takes turns in one machine with at least one other recipe on this page. */
    public boolean isShared(CoreModelNode node) { return sharedGroup(node).size() > 1; }
    /** Every group of two or more recipes sharing a machine, by group id. */
    public Map<String, List<CoreModelNode>> sharedGroups() { return sharedGroups(nodes); }

    public static Map<String, List<CoreModelNode>> sharedGroups(Collection<CoreModelNode> from) {
        Map<String, List<CoreModelNode>> groups = new LinkedHashMap<>();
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

    /** Gives the other recipes in the source's group its machine, tier and machine settings (recipe values such as the circuit stay). */
    public void syncSharedHardware(CoreModelNode source) {
        for (CoreModelNode target : sharedGroup(source)) {
            if (target == source) continue;
            if (source.getMachineIcon() != null) target.setMachineIcon(source.getMachineIcon());
            target.setMultiblock(source.isMultiblock());
            target.getAddons().clear();
            for (CoreCatalogAddon addon : source.getAddons()) target.getAddons().add(addon.copy());
            target.setTargetTier(source.getTargetTier());
            target.setSteamMode(source.getSteamMode());
            target.setOverclockMode(source.getOverclockMode());
            target.setParallel(source.getParallel());
            target.setRotorName(source.getRotorName());
            target.setRotorEfficiency(source.getRotorEfficiency());
            target.setRotorPower(source.getRotorPower());
            target.setBoilerThrottle(source.getBoilerThrottle());
            target.markOverclockDirty();
        }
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
        for (CoreModelBox f : frames) f.removeNode(node.id);
        invalidatePortStatsCache();
    }

    public void bringNodeToFront(CoreModelNode node) { if (nodes.remove(node)) nodes.add(node); }

    public List<CoreModelNode> findCompoundSiblingNodes(String compoundGroupId) {
        if (compoundGroupId.isEmpty()) return Collections.emptyList();
        List<CoreModelNode> siblings = new ArrayList<>();
        for (CoreModelNode n : nodes) { if (compoundGroupId.equals(n.getCompoundGroupId())) siblings.add(n); }
        repairCompoundGroupIndices(siblings, compoundGroupId);
        return siblings;
    }

    public CoreModelBox findCompoundFrame(String compoundGroupId) {
        if (compoundGroupId.isEmpty()) return null;
        for (CoreModelBox f : frames) {
            if (f.isCompoundFrame && compoundGroupId.equals(f.compoundGroupId)) { return f; }
        }
        return null;
    }

    public void deleteCompoundGroup(String compoundGroupId) {
        if (compoundGroupId.isEmpty()) return;
        List<CoreModelNode> siblings = findCompoundSiblingNodes(compoundGroupId);
        Set<String> siblingIds = new HashSet<>();
        for (CoreModelNode n : siblings) {
            siblingIds.add(n.id);
            nodes.remove(n);
            nodeMap.remove(n.id);
            n.setParentGraph(null);
        }
        connections.removeIf(edge -> siblingIds.contains(edge.fromNodeId) || siblingIds.contains(edge.toNodeId));
        frames.removeIf(f -> f.isCompoundFrame && compoundGroupId.equals(f.compoundGroupId));
        for (CoreModelBox f : frames) siblingIds.forEach(f::removeNode);
        invalidatePortStatsCache();
    }

    private transient boolean syncingCompound = false;

    public void markCompoundGroupRolesDirty(String compoundGroupId) {
        for (CoreModelNode n : nodes) { if (compoundGroupId.equals(n.getCompoundGroupId())) n.role.markDirty(); }
    }

    public void syncCompoundParameters(CoreModelNode sourceNode) {
        if (syncingCompound || !sourceNode.isCompoundNode()) return;
        String groupId = sourceNode.getCompoundGroupId();
        List<CoreModelNode> siblings = findCompoundSiblingNodes(groupId);
        syncingCompound = true;
        try {
            for (CoreModelNode sibling : siblings) { if (!sibling.id.equals(sourceNode.id)) syncSingleCompoundSibling(sourceNode, sibling, groupId); }
            for (CoreModelNode sibling : siblings) sibling.syncProjectedPorts();
        } finally { syncingCompound = false; }
        invalidatePortStatsCache();
    }

    private void syncSingleCompoundSibling(CoreModelNode sourceNode, CoreModelNode sibling, String groupId) {
        int sibLayerIndex = sibling.getCompoundLayerIndex();
        int sibTotalLayers = sibling.getCompoundTotalLayers();
        String sibMasterId = sibling.getCompoundMasterNodeId();
        sibling.setMachineIcon(sourceNode.getMachineIcon());
        sibling.setMultiblock(sourceNode.isMultiblock());
        sibling.setGenerator(sourceNode.isGenerator());
        sibling.getAddons().clear();
        for (CoreCatalogAddon addon : sourceNode.getAddons()) sibling.getAddons().add(addon.copy());
        sibling.properties.copyFrom(sourceNode.properties);
        sibling.setCompoundMetadata(groupId, sibLayerIndex, sibTotalLayers, sibMasterId);
        sibling.setMachineCount(sourceNode.getMachineCount());
        sibling.setTargetTier(sourceNode.getTargetTier());
        sibling.setOverclockMode(sourceNode.getOverclockMode());
        sibling.setParallel(sourceNode.getParallel());
        sibling.setCustomParallel(sourceNode.getCustomParallel());
        sibling.setSteamMode(sourceNode.getSteamMode());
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
        Set<Integer> seenIndices = new HashSet<>();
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
        for (CoreModelNode n : nodes) { if (n.isBaseNode) return n; }
        return null;
    }

    public void setBaseNode(CoreModelNode target) {
        for (CoreModelNode n : nodes) { n.isBaseNode = n == target; }
    }

    public void clear() {
        for (CoreModelNode n : nodes) n.setParentGraph(null);
        nodes.clear();
        connections.clear();
        frames.clear();
        stickyNotes.clear();
        nodeMap.clear();
        invalidatePortStatsCache();
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit, int priority) { addConnection(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, 1.0); }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit, int priority, double weight) {
        ConnectionEdge wanted = new ConnectionEdge(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, weight);
        int i = indexOf(fromNodeId, outIdx, toNodeId, inIdx);
        if (i < 0) { connections.add(wanted); } else {
            ConnectionEdge edge = connections.get(i);
            if (Math.abs(edge.fixedFlowLimit() - fixedFlowLimit) <= 0.0001 && edge.priority() == priority && Math.abs(edge.weight() - wanted.weight()) <= 0.0001) return;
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

    public void clearFrames() { frames.clear(); }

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
        for (CoreModelBox f : other.frames) frames.add(f.copy());
        for (CoreModelBox.Note sn : other.stickyNotes) stickyNotes.add(sn.copy());
    }

    // ---------------------------------------------------------------- solver calls
    public CoreSolverBalance.Result autoRatioFromAnchor(CoreModelNode anchor) { return CoreSolverBalance.autoRatioFromAnchor(this, anchor, true); }
    public CoreSolverBalance.Result autoRatioFromAnchor(CoreModelNode anchor, boolean integerCounts) { return CoreSolverBalance.autoRatioFromAnchor(this, anchor, integerCounts); }
    public Map<String, Double> computeNodeEfficiencies() { return CoreSolver.solve(this); }
    public CoreSolverBalance.Result autoRatioHarmonized(CoreModelNode anchor) { return CoreSolverBalance.autoRatioHarmonized(this, anchor); }
    public double getEdgeFlow(ConnectionEdge edge) { return CoreSolver.edgeFlow(this, edge); }
    public CoreSolver.PortFlowStats getInputPortStats(CoreModelNode node, int inputIndex) { return cachedPortStats(node, true, inputIndex); }
    public CoreSolver.PortFlowStats getOutputPortStats(CoreModelNode node, int outputIndex) { return cachedPortStats(node, false, outputIndex); }

    private CoreSolver.PortFlowStats cachedPortStats(CoreModelNode node, boolean input, int index) {
        if (node == null) return new CoreSolver.PortFlowStats(0, 0, 0, false);
        PortKey key = new PortKey(node.id, input, index);
        CoreSolver.PortFlowStats stats = portStatsCache.get(key);
        if (stats == null) {
            stats = input ? CoreSolverSummary.getInputPortStats(this, node, index) : CoreSolverSummary.getOutputPortStats(this, node, index);
            portStatsCache.put(key, stats);
        }
        return stats;
    }

    public CoreSolver.PortFlowStats getBatchInputPortStats(CoreModelNode node, int inputIndex) { return node == null ? new CoreSolver.PortFlowStats(0, 0, 0, false) : CoreSolverSummary.getBatchInputPortStats(this, node, inputIndex); }
    public CoreSolver.PortFlowStats getBatchOutputPortStats(CoreModelNode node, int outputIndex) { return node == null ? new CoreSolver.PortFlowStats(0, 0, 0, false) : CoreSolverSummary.getBatchOutputPortStats(this, node, outputIndex); }

    public CoreSolverSummary.Balance computeSummary() {
        CoreSolverSummary.Balance summary = CoreSolverSummary.computeSummary(this);
        setCachedSummary(summary);
        return summary;
    }

    // ---------------------------------------------------------------- modules
    public CoreModelNode groupIntoModule(String moduleName) { return CoreSolverModules.groupIntoModule(this, null, moduleName); }
    public CoreModelNode groupIntoModule(Set<String> targetNodeIds, String moduleName) { return groupIntoModule(targetNodeIds, moduleName, null); }
    public CoreModelNode groupIntoModule(Set<String> targetNodeIds, String moduleName, CoreModelBox primaryFrame) { return CoreSolverModules.groupIntoModule(this, targetNodeIds, moduleName, primaryFrame); }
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
        if (!frames.isEmpty()) tag.put("frames", listTag(frames, CoreModelBox::serializeNBT));
        if (!stickyNotes.isEmpty()) tag.put("stickyNotes", listTag(stickyNotes, CoreModelBox.Note::serializeNBT));
        return tag;
    }

    private static <T> ListTag listTag(List<T> items, Function<T, CompoundTag> save) {
        ListTag list = new ListTag();
        for (T item : items) list.add(save.apply(item));
        return list;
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
            frames.add(box);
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
    public CoreHistory.SwitchRecipe switchNodeRecipe(CoreModelNode targetNode, CoreModelNode newRecipeTemplate) {
        String nodeId = targetNode.id;
        Predicate<ConnectionEdge> touches = e -> e.fromNodeId().equals(nodeId) || e.toNodeId().equals(nodeId);
        var oldSnapshot = CoreHistory.SwitchRecipe.RecipeSnapshot.of(targetNode);
        List<ConnectionEdge> oldEdges = new ArrayList<>(connections.stream().filter(touches).toList());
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
        var newSnapshot = CoreHistory.SwitchRecipe.RecipeSnapshot.of(targetNode);
        List<ConnectionEdge> newEdges = new ArrayList<>();
        for (ConnectionEdge edge : oldEdges) {
            boolean incoming = edge.toNodeId().equals(nodeId);
            List<CoreModelRecipe.Stack> oldPorts = incoming ? oldSnapshot.inputs() : oldSnapshot.outputs();
            int oldIdx = incoming ? edge.inputIndex() : edge.outputIndex();
            if (oldIdx < 0 || oldIdx >= oldPorts.size()) continue;
            int newIdx = findMatchingPortIndex(incoming ? targetNode.inputs : targetNode.outputs, oldPorts.get(oldIdx));
            if (newIdx < 0) continue;
            newEdges.add(incoming ? new ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), nodeId, newIdx, edge.fixedFlowLimit(), edge.priority(), edge.weight()) : new ConnectionEdge(nodeId, newIdx, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight()));
        }
        connections.removeIf(touches);
        for (ConnectionEdge e : newEdges) { if (!connections.contains(e)) connections.add(e); }
        invalidatePortStatsCache();
        return new CoreHistory.SwitchRecipe(nodeId, oldSnapshot, newSnapshot, oldEdges, newEdges);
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
