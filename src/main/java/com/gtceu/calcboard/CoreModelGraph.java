package com.gtceu.calcboard;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** One board: nodes, wires, boxes and notes, and their saving. The maths is in CoreSolver and CoreSolverModules. */
public class CoreModelGraph {
    private final List<CoreModelNode> nodes = new ArrayList<>();
    private final List<ConnectionEdge> connections = new ArrayList<>();
    private final List<CoreModelBox> frames = new ArrayList<>();
    private final List<CoreModelBox.Note> stickyNotes = new ArrayList<>();
    private final Map<String, CoreModelNode> nodeMap = new HashMap<>();
    private final Map<PortKey, CoreSolver.PortFlowStats> portStatsCache = new HashMap<>();
    private final AtomicReference<Snapshot> currentSnapshot = new AtomicReference<>(Snapshot.EMPTY);
    private CoreSolverSummary.Balance cachedSummary = null;
    private boolean summaryDirty = true;

    public Snapshot captureSnapshot() {
        Map<String, CoreModelRoles.CalcSnapshot> map = new HashMap<>();
        for (CoreModelNode node : nodes) {
            if (node.getRole() != null) map.put(node.getId(), node.getRole().captureSnapshot(this));
        }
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
        nodes.forEach(CoreModelNode::markOperationalDirty);
        frames.forEach(CoreModelBox::invalidateFoldedPortCache);
    }

    public void markSummaryDirty() {
        this.summaryDirty = true;
        this.cachedSummary = null;
    }

    public boolean isSummaryDirty() {
        return summaryDirty || cachedSummary == null;
    }

    public CoreSolverSummary.Balance getCachedSummary() {
        return cachedSummary;
    }

    public void setCachedSummary(CoreSolverSummary.Balance cachedSummary) {
        this.cachedSummary = cachedSummary;
        this.summaryDirty = false;
    }

    public record ConnectionEdge(
        String fromNodeId,
        int outputIndex,
        String toNodeId,
        int inputIndex,
        double fixedFlowLimit,
        int priority,
        double weight
    ) {
        public ConnectionEdge {
            weight = sanitizeWeight(weight);
            fixedFlowLimit = Double.isFinite(fixedFlowLimit) ? Math.max(0.0, fixedFlowLimit) : 0.0;
            priority = Math.max(0, Math.min(99, priority));
        }

        public static double sanitizeWeight(double w) {
            return Double.isFinite(w) && w >= 0.0 ? w : 1.0;
        }

        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex) {
            this(fromNodeId, outputIndex, toNodeId, inputIndex, 0.0, 0, 1.0);
        }

        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double fixedFlowLimit, int priority) {
            this(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, priority, 1.0);
        }

        public boolean hasFixedLimit() {
            return fixedFlowLimit > 0.0001;
        }

        // The constructor clamps the limit and priority.
        public ConnectionEdge withFixedLimit(double limit) {
            return new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, limit, priority, weight);
        }

        public ConnectionEdge withPriority(int pri) {
            return new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, pri, weight);
        }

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
            return new ConnectionEdge(tag.getString("fromNode"), tag.getInt("outIdx"), tag.getString("toNode"), tag.getInt("inIdx"),
                    tag.getDouble("fixedLimit"), tag.getInt("priority"), weight);
        }
    }

    public List<CoreModelNode> getNodes() {
        return Collections.unmodifiableList(nodes);
    }

    public List<ConnectionEdge> getConnections() {
        return Collections.unmodifiableList(connections);
    }

    public List<CoreModelBox> getFrames() {
        return Collections.unmodifiableList(frames);
    }

    public List<CoreModelBox.Note> getStickyNotes() {
        return Collections.unmodifiableList(stickyNotes);
    }

    public void addStickyNote(CoreModelBox.Note note) {
        if (note != null && !stickyNotes.contains(note)) stickyNotes.add(note);
    }

    public void removeStickyNote(CoreModelBox.Note note) {
        stickyNotes.remove(note);
    }

    public CoreModelBox.Note findStickyNoteById(String id) {
        for (CoreModelBox.Note n : stickyNotes) {
            if (n.getId().equals(id)) return n;
        }
        return null;
    }

    public void addFrame(CoreModelBox frame) {
        if (frame != null && !frames.contains(frame)) frames.add(frame);
    }

    public void removeFrame(CoreModelBox frame) {
        if (frame == null) return;
        if (frame.isCompoundFrame() && frame.getCompoundGroupId() != null && !frame.getCompoundGroupId().isEmpty()) {
            deleteCompoundGroup(frame.getCompoundGroupId());
        } else {
            frames.remove(frame);
        }
    }

    public CoreModelBox findFrameById(String id) {
        for (CoreModelBox f : frames) {
            if (f.getId().equals(id)) return f;
        }
        return null;
    }

    public CoreModelBox findFrameEnclosingNode(CoreModelNode node) {
        if (node == null) return null;
        double cx = node.getPosX() + node.getCardWidth() / 2.0;
        double cy = node.getPosY() + node.getDisplayHeight() / 2.0;
        for (CoreModelBox frame : frames) {
            if (frame.containsNode(node.getId()) || frame.isPointInside(cx, cy)) return frame;
        }
        return null;
    }

    private CoreModelBox frameHolding(String nodeId, Predicate<CoreModelBox> kind) {
        if (nodeId == null) return null;
        for (CoreModelBox frame : frames) {
            if (kind.test(frame) && frame.containsNode(nodeId)) return frame;
        }
        return null;
    }

    public CoreModelBox getFoldedFrameForNode(String nodeId) {
        return frameHolding(nodeId, CoreModelBox::isFolded);
    }

    public boolean isNodeInFoldedFrame(String nodeId) {
        return getFoldedFrameForNode(nodeId) != null;
    }

    public CoreModelBox getEmbeddedFrameForNode(String nodeId) {
        return frameHolding(nodeId, f -> f.getViewMode() == CoreModelTypes.PoolView.EMBEDDED_PANEL);
    }

    public boolean isNodeInEmbeddedPanel(String nodeId) {
        return getEmbeddedFrameForNode(nodeId) != null;
    }

    public boolean isNodeInFoldedOrEmbeddedFrame(String nodeId) {
        return isNodeInFoldedFrame(nodeId) || isNodeInEmbeddedPanel(nodeId);
    }

    public boolean isNodeInSharedMachineFrame(CoreModelNode node) {
        CoreModelBox frame = findFrameEnclosingNode(node);
        return frame != null && frame.isSharedMachineFrame();
    }

    public void addNode(CoreModelNode node) {
        if (node == null) return;
        node.setParentGraph(this);
        nodes.add(node);
        nodeMap.put(node.getId(), node);
        if (node.isCompoundNode()) findCompoundSiblingNodes(node.getCompoundGroupId()).forEach(CoreModelNode::markOverclockDirty);
        invalidatePortStatsCache();
    }

    public void removeNode(String nodeId) {
        removeNode(findNodeById(nodeId));
    }

    public void removeNode(CoreModelNode node) {
        if (node == null) return;
        if (node.isCompoundNode()) {
            deleteCompoundGroup(node.getCompoundGroupId());
            return;
        }
        nodes.remove(node);
        nodeMap.remove(node.getId());
        node.setParentGraph(null);
        connections.removeIf(edge -> edge.fromNodeId.equals(node.getId()) || edge.toNodeId.equals(node.getId()));
        for (CoreModelBox f : frames) f.removeNode(node.getId());
        invalidatePortStatsCache();
    }

    public void bringNodeToFront(CoreModelNode node) {
        if (node != null && nodes.remove(node)) {
            nodes.add(node);
        }
    }

    public List<CoreModelNode> findCompoundSiblingNodes(String compoundGroupId) {
        if (compoundGroupId == null || compoundGroupId.isEmpty()) return Collections.emptyList();
        List<CoreModelNode> siblings = new ArrayList<>();
        for (CoreModelNode n : nodes) {
            if (compoundGroupId.equals(n.getCompoundGroupId())) siblings.add(n);
        }
        repairCompoundGroupIndices(siblings, compoundGroupId);
        return siblings;
    }

    public CoreModelBox findCompoundFrame(String compoundGroupId) {
        if (compoundGroupId == null || compoundGroupId.isEmpty()) return null;
        for (CoreModelBox f : frames) {
            if (f.isCompoundFrame() && compoundGroupId.equals(f.getCompoundGroupId())) {
                return f;
            }
        }
        return null;
    }

    public void deleteCompoundGroup(String compoundGroupId) {
        if (compoundGroupId == null || compoundGroupId.isEmpty()) return;
        List<CoreModelNode> siblings = findCompoundSiblingNodes(compoundGroupId);
        Set<String> siblingIds = new HashSet<>();
        for (CoreModelNode n : siblings) {
            siblingIds.add(n.getId());
            nodes.remove(n);
            nodeMap.remove(n.getId());
            n.setParentGraph(null);
        }

        connections.removeIf(edge -> siblingIds.contains(edge.fromNodeId) || siblingIds.contains(edge.toNodeId));

        frames.removeIf(f -> f.isCompoundFrame() && compoundGroupId.equals(f.getCompoundGroupId()));
        for (CoreModelBox f : frames) siblingIds.forEach(f::removeNode);
        invalidatePortStatsCache();
    }

    private transient boolean syncingCompound = false;

    public void markCompoundGroupRolesDirty(String compoundGroupId) {
        if (compoundGroupId == null || compoundGroupId.isEmpty()) return;
        for (CoreModelNode n : nodes) {
            if (compoundGroupId.equals(n.getCompoundGroupId()) && n.getRole() != null) {
                n.getRole().markDirty();
            }
        }
    }

    public void syncCompoundParameters(CoreModelNode sourceNode) {
        if (syncingCompound || sourceNode == null || !sourceNode.isCompoundNode()) return;
        String groupId = sourceNode.getCompoundGroupId();
        List<CoreModelNode> siblings = findCompoundSiblingNodes(groupId);
        syncingCompound = true;
        try {
            for (CoreModelNode sibling : siblings) {
                if (!sibling.getId().equals(sourceNode.getId())) syncSingleCompoundSibling(sourceNode, sibling, groupId);
            }
            for (CoreModelNode sibling : siblings) {
                sibling.markOverclockDirty();
                sibling.markOperationalDirty();
                sibling.syncProjectedPorts();
            }
        } finally {
            syncingCompound = false;
        }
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
        for (CoreCatalogAddon addon : sourceNode.getAddons()) {
            if (addon != null) sibling.getAddons().add(addon.copy());
        }
        sibling.getProperties().copyFrom(sourceNode.getProperties());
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
            int assignedIdx = sibling.getId().equals(masterId) ? 0 : nextIdx++;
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
            if (!masterId.isEmpty() && sibling.getId().equals(masterId)) {
                return masterId;
            }
        }
        return siblings.get(0).getId();
    }



    public CoreModelNode findNodeById(String id) {
        if (id == null) return null;
        CoreModelNode cached = nodeMap.get(id);
        if (cached != null) return cached;
        // The map can miss nodes added straight to the list.
        for (CoreModelNode n : nodes) {
            if (n.getId().equals(id)) {
                nodeMap.put(id, n);
                return n;
            }
        }
        return null;
    }

    public CoreModelNode getNode(String id) {
        return findNodeById(id);
    }

    public CoreModelNode findBaseNode() {
        for (CoreModelNode n : nodes) {
            if (n.isBaseNode()) return n;
        }
        return null;
    }

    public void setBaseNode(CoreModelNode target) {
        for (CoreModelNode n : nodes) {
            n.setBaseNode(n == target);
        }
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

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit, int priority) {
        addConnection(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, 1.0);
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit, int priority, double weight) {
        ConnectionEdge wanted = new ConnectionEdge(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, weight);
        int i = indexOf(fromNodeId, outIdx, toNodeId, inIdx);
        if (i < 0) {
            connections.add(wanted);
        } else {
            ConnectionEdge edge = connections.get(i);
            if (Math.abs(edge.fixedFlowLimit() - fixedFlowLimit) <= 0.0001 && edge.priority() == priority
                    && Math.abs(edge.weight() - wanted.weight()) <= 0.0001) return;
            connections.set(i, wanted);
        }
        invalidatePortStatsCache();
    }

    private int indexOf(String fromNodeId, int outIdx, String toNodeId, int inIdx) {
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outIdx
                    && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx) return i;
        }
        return -1;
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx) {
        addConnection(fromNodeId, outIdx, toNodeId, inIdx, 0.0, 0, 1.0);
    }

    public void addConnection(ConnectionEdge edge) {
        if (edge != null) addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight());
    }

    public void addConnections(Collection<ConnectionEdge> edges) {
        if (edges != null) edges.forEach(this::addConnection);
    }

    public boolean removeConnection(ConnectionEdge edge) {
        if (edge == null || !connections.remove(edge)) return false;
        invalidatePortStatsCache();
        return true;
    }

    public boolean removeConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx) {
        return removeConnectionIf(edge -> edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outIdx
                && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx);
    }

    public boolean removeConnectionIf(Predicate<ConnectionEdge> filter) {
        if (filter == null || !connections.removeIf(filter)) return false;
        invalidatePortStatsCache();
        return true;
    }

    public void clearConnections() {
        connections.clear();
        invalidatePortStatsCache();
    }

    public void clearFrames() {
        frames.clear();
    }

    public boolean setConnectionPriority(ConnectionEdge targetEdge, int priority) {
        return targetEdge != null && setConnectionPriority(targetEdge.fromNodeId(), targetEdge.outputIndex(), targetEdge.toNodeId(), targetEdge.inputIndex(), priority);
    }

    public boolean cleanupInvalidConnections() {
        return removeConnectionIf(edge -> {
            CoreModelNode from = findNodeById(edge.fromNodeId());
            CoreModelNode to = findNodeById(edge.toNodeId());
            if (from == null || to == null) return true;
            if (edge.outputIndex() < 0 || (!from.isReroute() && edge.outputIndex() >= from.getOutputs().size())) return true;
            if (edge.inputIndex() < 0 || (!to.isReroute() && edge.inputIndex() >= to.getInputs().size())) return true;

            CoreModelRecipe.Stack outStack = from.isReroute()
                    ? (from.getOutputs().isEmpty() ? null : from.getOutputs().get(0))
                    : from.getOutputs().get(edge.outputIndex());
            CoreModelRecipe.Stack inStack = to.isReroute()
                    ? (to.getInputs().isEmpty() ? null : to.getInputs().get(0))
                    : to.getInputs().get(edge.inputIndex());
            // A junction with no ingredient yet keeps its wires.
            if (outStack == null || inStack == null || outStack.getId() == null || inStack.getId() == null) {
                return !from.isReroute() && !to.isReroute();
            }
            if (outStack.isFluid() != inStack.isFluid()) return true;
            return !(outStack.getId().equals(inStack.getId()) || outStack.matchesOrAlternative(inStack)
                    || inStack.matchesOrAlternative(outStack) || (outStack.isStressUnit() && inStack.isStressUnit()));
        });
    }

    public void copyFrom(CoreModelGraph other) {
        clear();
        if (other == null) return;
        other.nodes.forEach(this::addNode);
        copyWiresAndBoxes(other);
    }

    private void copyWiresAndBoxes(CoreModelGraph other) {
        connections.addAll(other.connections);
        for (CoreModelBox f : other.frames) frames.add(f.copy());
        for (CoreModelBox.Note sn : other.stickyNotes) stickyNotes.add(sn.copy());
    }

    // ---------------------------------------------------------------- solver calls

    public CoreSolverBalance.Result autoRatioFromAnchor(CoreModelNode anchor) { return CoreSolver.autoRatioFromAnchor(this, anchor, true); }
    public CoreSolverBalance.Result autoRatioFromAnchor(CoreModelNode anchor, boolean integerCounts) { return CoreSolver.autoRatioFromAnchor(this, anchor, integerCounts); }
    public CoreSolverBalance.Result autoRatioHarmonized(CoreModelNode anchor) { return CoreSolver.autoRatioHarmonized(this, anchor); }
    public CoreSolverBalance.Result autoRatioFractional(CoreModelNode anchor) { return CoreSolver.autoRatioFractional(this, anchor); }
    public Map<String, Double> computeNodeEfficiencies() { return CoreSolver.computeNodeEfficiencies(this); }

    public CoreSolver.PortFlowStats getInputPortStats(CoreModelNode node, int inputIndex) {
        return cachedPortStats(node, true, inputIndex);
    }

    public CoreSolver.PortFlowStats getOutputPortStats(CoreModelNode node, int outputIndex) {
        return cachedPortStats(node, false, outputIndex);
    }

    private CoreSolver.PortFlowStats cachedPortStats(CoreModelNode node, boolean input, int index) {
        if (node == null) return new CoreSolver.PortFlowStats(0, 0, 0, false);
        PortKey key = new PortKey(node.getId(), input, index);
        CoreSolver.PortFlowStats stats = portStatsCache.get(key);
        if (stats == null) {
            stats = input ? CoreSolver.getInputPortStats(this, node, index) : CoreSolver.getOutputPortStats(this, node, index);
            portStatsCache.put(key, stats);
        }
        return stats;
    }

    public CoreSolver.PortFlowStats getBatchInputPortStats(CoreModelNode node, int inputIndex) {
        return node == null ? new CoreSolver.PortFlowStats(0, 0, 0, false) : CoreSolver.getBatchInputPortStats(this, node, inputIndex);
    }

    public CoreSolver.PortFlowStats getBatchOutputPortStats(CoreModelNode node, int outputIndex) {
        return node == null ? new CoreSolver.PortFlowStats(0, 0, 0, false) : CoreSolver.getBatchOutputPortStats(this, node, outputIndex);
    }

    public CoreSolverSummary.Balance computeSummary() {
        CoreSolverSummary.Balance summary = CoreSolver.computeSummary(this);
        setCachedSummary(summary);
        return summary;
    }

    public void optimizeMaxThroughput(boolean preferParallels, boolean integerCounts) { CoreSolver.optimizeMaxThroughput(this, preferParallels, integerCounts); }

    // ---------------------------------------------------------------- modules

    public CoreModelNode groupIntoModule(String moduleName) { return CoreSolverModules.groupIntoModule(this, null, moduleName); }
    public CoreModelNode groupIntoModule(Set<String> targetNodeIds, String moduleName) { return groupIntoModule(targetNodeIds, moduleName, null); }
    public CoreModelNode groupIntoModule(Set<String> targetNodeIds, String moduleName, CoreModelBox primaryFrame) {
        return CoreSolverModules.groupIntoModule(this, targetNodeIds, moduleName, primaryFrame);
    }
    public boolean expandModule(CoreModelNode moduleNode) { return CoreSolverModules.expandModule(this, moduleNode); }

    // ---------------------------------------------------------------- saving

    public CompoundTag serializeNBT() {
        return serializeNBT(0, 0, 1.0);
    }

    public CompoundTag serializeNBT(double panX, double panY, double zoom) {
        return serializeNBT(panX, panY, zoom, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    public CompoundTag serializeNBT(double panX, double panY, double zoom, Set<CoreModelGraph> visitedGraphs, int depth) {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("panX", panX);
        tag.putDouble("panY", panY);
        tag.putDouble("zoom", zoom);
        if (visitedGraphs != null) visitedGraphs.add(this);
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
        readList(tag, "frames", t -> graph.frames.add(CoreModelBox.deserializeNBT(t)));
        readList(tag, "stickyNotes", t -> graph.stickyNotes.add(CoreModelBox.Note.deserializeNBT(t)));
        return graph;
    }

    public CoreModelGraph copy() {
        return copy(Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    public CoreModelGraph copy(Set<CoreModelGraph> visitedGraphs, int depth) {
        if (depth >= 10 || (visitedGraphs != null && !visitedGraphs.add(this))) {
            return null;
        }
        CoreModelGraph graph = new CoreModelGraph();
        for (CoreModelNode n : nodes) graph.addNode(n.copy(n.getId(), visitedGraphs, depth));
        graph.copyWiresAndBoxes(this);
        return graph;
    }

    /** Puts another recipe on a node, keeping the wires whose ingredient (same id, fluid or not) is still there. */
    public CoreHistoryCommands.SwitchRecipe switchNodeRecipe(CoreModelNode targetNode, CoreModelNode newRecipeTemplate) {
        if (targetNode == null || newRecipeTemplate == null) return null;

        String nodeId = targetNode.getId();
        Predicate<ConnectionEdge> touches = e -> e.fromNodeId().equals(nodeId) || e.toNodeId().equals(nodeId);
        var oldSnapshot = CoreHistoryCommands.SwitchRecipe.RecipeSnapshot.of(targetNode);
        List<ConnectionEdge> oldEdges = new ArrayList<>(connections.stream().filter(touches).toList());

        targetNode.setName(newRecipeTemplate.getRawName());
        targetNode.setBaseDurationTicks(newRecipeTemplate.getBaseDurationTicks());
        targetNode.setBaseEUt(newRecipeTemplate.getBaseEUt());
        targetNode.setRecipeTier(newRecipeTemplate.getRecipeTier());
        targetNode.setRecipeCategoryId(newRecipeTemplate.getRecipeCategoryId());

        CoreModelRecipe.Spec incomingSpec = newRecipeTemplate.getBaseSpec();
        if (incomingSpec == null || (incomingSpec.baseInputs().isEmpty() && incomingSpec.baseOutputs().isEmpty())) {
            incomingSpec = CoreModelRecipe.Spec.of(
                    targetNode.getId(),
                    newRecipeTemplate.getRecipeCategoryId(),
                    newRecipeTemplate.getBaseDurationTicks(),
                    newRecipeTemplate.getBaseEUt(),
                    newRecipeTemplate.getInputs(),
                    newRecipeTemplate.getOutputs()
            );
        }
        targetNode.setBaseSpec(incomingSpec);

        CoreModelNodeLogic.HardwareSync.reconcileForRecipe(targetNode, newRecipeTemplate);
        targetNode.syncProjectedPorts();

        var newSnapshot = CoreHistoryCommands.SwitchRecipe.RecipeSnapshot.of(targetNode);

        List<ConnectionEdge> newEdges = new ArrayList<>();
        for (ConnectionEdge edge : oldEdges) {
            boolean incoming = edge.toNodeId().equals(nodeId);
            List<CoreModelRecipe.Stack> oldPorts = incoming ? oldSnapshot.inputs() : oldSnapshot.outputs();
            int oldIdx = incoming ? edge.inputIndex() : edge.outputIndex();
            if (oldIdx < 0 || oldIdx >= oldPorts.size()) continue;
            int newIdx = findMatchingPortIndex(incoming ? targetNode.getInputs() : targetNode.getOutputs(), oldPorts.get(oldIdx));
            if (newIdx < 0) continue;
            newEdges.add(incoming
                    ? new ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), nodeId, newIdx, edge.fixedFlowLimit(), edge.priority(), edge.weight())
                    : new ConnectionEdge(nodeId, newIdx, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight()));
        }

        connections.removeIf(touches);
        for (ConnectionEdge e : newEdges) {
            if (!connections.contains(e)) connections.add(e);
        }
        invalidatePortStatsCache();
        return new CoreHistoryCommands.SwitchRecipe(nodeId, oldSnapshot, newSnapshot, oldEdges, newEdges);
    }

    private static int findMatchingPortIndex(List<CoreModelRecipe.Stack> ports, CoreModelRecipe.Stack target) {
        if (ports == null || target == null || target.getId() == null) return -1;
        for (int i = 0; i < ports.size(); i++) {
            CoreModelRecipe.Stack p = ports.get(i);
            if (p != null && p.getId() != null && p.getId().equals(target.getId()) && p.isFluid() == target.isFluid()) {
                return i;
            }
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

    public boolean setConnectionPriority(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, int priority) {
        return replaceEdge(fromNodeId, outputIndex, toNodeId, inputIndex, e -> e.withPriority(priority));
    }

    public boolean setConnectionProperties(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double limit, int priority, double weight) {
        return replaceEdge(fromNodeId, outputIndex, toNodeId, inputIndex,
                e -> new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, limit, priority, weight));
    }

    public CoreModelNode findConnectedBufferNode(CoreModelNode consumer, int inputIndex) {
        return CoreSolver.findConnectedBufferNode(this, consumer, inputIndex);
    }

    /** The calculation state of every node on a board. */
    public record Snapshot(
        Map<String, CoreModelRoles.CalcSnapshot> nodeSnapshots,
        long timestamp
    ) {
        public static final Snapshot EMPTY = new Snapshot(Map.of(), 0L);

        public Snapshot {
            nodeSnapshots = nodeSnapshots != null ? Map.copyOf(nodeSnapshots) : Map.of();
        }

        public CoreModelRoles.CalcSnapshot getNodeSnapshot(String nodeId) {
            return nodeId == null ? CoreModelRoles.CalcSnapshot.EMPTY : nodeSnapshots.getOrDefault(nodeId, CoreModelRoles.CalcSnapshot.EMPTY);
        }
    }
}
