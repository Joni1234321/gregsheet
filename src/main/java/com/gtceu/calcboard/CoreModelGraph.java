package com.gtceu.calcboard;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * Pure graph topology data container for the Calculator Board.
 * Holds nodes, connection edges, and NBT serialization/deserialization.
 * Complex calculation and module algorithms are delegated to CoreSolver and CoreSolverModules.
 */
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

    public Snapshot getSnapshot() {
        Snapshot snap = currentSnapshot.get();
        if (snap == Snapshot.EMPTY && !nodes.isEmpty()) {
            return captureSnapshot();
        }
        return snap;
    }

    public Snapshot captureSnapshot() {
        Map<String, CoreModelRoles.CalcSnapshot> map = new HashMap<>();
        for (CoreModelNode node : nodes) {
            if (node != null && node.getRole() != null) {
                map.put(node.getId(), node.getRole().captureSnapshot(this));
            }
        }
        Snapshot snapshot = new Snapshot(map, System.currentTimeMillis());
        currentSnapshot.set(snapshot);
        return snapshot;
    }

    public CoreModelRoles.CalcSnapshot getNodeSnapshot(String nodeId) {
        return getSnapshot().getNodeSnapshot(nodeId);
    }

    public record PortKey(String nodeId, boolean isInput, int portIndex) {}

    public void invalidatePortStatsCache() {
        portStatsCache.clear();
        markSummaryDirty();
        for (CoreModelNode n : nodes) {
            n.markOperationalDirty();
        }
        for (CoreModelBox frame : frames) {
            frame.invalidateFoldedPortCache();
        }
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
            if (!Double.isFinite(w) || Double.isNaN(w) || w < 0.0) {
                return 1.0;
            }
            return w;
        }

        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex) {
            this(fromNodeId, outputIndex, toNodeId, inputIndex, 0.0, 0, 1.0);
        }

        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double fixedFlowLimit) {
            this(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, 0, 1.0);
        }

        public ConnectionEdge(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double fixedFlowLimit, int priority) {
            this(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, priority, 1.0);
        }

        public boolean hasFixedLimit() {
            return fixedFlowLimit > 0.0001;
        }

        public ConnectionEdge withFixedLimit(double limit) {
            return new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, Math.max(0.0, limit), priority, weight);
        }

        public ConnectionEdge withPriority(int pri) {
            return new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, Math.max(0, Math.min(99, pri)), weight);
        }

        public ConnectionEdge withWeight(double w) {
            return new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, fixedFlowLimit, priority, sanitizeWeight(w));
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("fromNode", fromNodeId);
            tag.putInt("outIdx", outputIndex);
            tag.putString("toNode", toNodeId);
            tag.putInt("inIdx", inputIndex);
            if (hasFixedLimit()) {
                tag.putDouble("fixedLimit", fixedFlowLimit);
            }
            if (priority != 0) {
                tag.putInt("priority", priority);
            }
            if (Math.abs(weight - 1.0) > 0.0001 && weight >= 0.0) {
                tag.putDouble("weight", weight);
            }
            return tag;
        }

        public static ConnectionEdge deserializeNBT(CompoundTag tag) {
            double fixedLimit = tag.contains("fixedLimit") ? tag.getDouble("fixedLimit") : 0.0;
            int priority = tag.contains("priority") ? Math.max(0, Math.min(99, tag.getInt("priority"))) : 0;
            double weight = tag.contains("weight") ? Math.max(0.0, tag.getDouble("weight")) : 1.0;
            return new ConnectionEdge(
                tag.getString("fromNode"),
                tag.getInt("outIdx"),
                tag.getString("toNode"),
                tag.getInt("inIdx"),
                fixedLimit,
                priority,
                weight
            );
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
        if (note != null && !stickyNotes.contains(note)) {
            stickyNotes.add(note);
        }
    }

    public void removeStickyNote(CoreModelBox.Note note) {
        if (note != null) {
            stickyNotes.remove(note);
        }
    }

    public CoreModelBox.Note findStickyNoteById(String id) {
        if (id == null) return null;
        for (CoreModelBox.Note n : stickyNotes) {
            if (n.getId().equals(id)) return n;
        }
        return null;
    }

    public void addFrame(CoreModelBox frame) {
        if (frame != null && !frames.contains(frame)) {
            frames.add(frame);
        }
    }

    public void removeFrame(CoreModelBox frame) {
        if (frame != null) {
            if (frame.isCompoundFrame() && frame.getCompoundGroupId() != null && !frame.getCompoundGroupId().isEmpty()) {
                deleteCompoundGroup(frame.getCompoundGroupId());
            } else {
                frames.remove(frame);
            }
        }
    }

    public CoreModelBox findFrameById(String id) {
        for (CoreModelBox f : frames) {
            if (f.getId().equals(id)) return f;
        }
        return null;
    }

    public CoreModelBox findFrameEnclosingNode(CoreModelNode node) {
        if (node == null || frames.isEmpty()) return null;
        double nw = node.getCardWidth();
        double nh = node.getDisplayHeight();
        double cx = node.getPosX() + nw / 2.0;
        double cy = node.getPosY() + nh / 2.0;

        for (CoreModelBox frame : frames) {
            if (frame != null && (frame.containsNode(node.getId()) || frame.isPointInside(cx, cy))) {
                return frame;
            }
        }
        return null;
    }

    public boolean isNodeInFoldedFrame(String nodeId) {
        if (nodeId == null || frames.isEmpty()) return false;
        for (CoreModelBox frame : frames) {
            if (frame != null && frame.isFolded() && frame.containsNode(nodeId)) {
                return true;
            }
        }
        return false;
    }

    public CoreModelBox getFoldedFrameForNode(String nodeId) {
        if (nodeId == null || frames.isEmpty()) return null;
        for (CoreModelBox frame : frames) {
            if (frame != null && frame.isFolded() && frame.containsNode(nodeId)) {
                return frame;
            }
        }
        return null;
    }

    public boolean isNodeInEmbeddedPanel(String nodeId) {
        if (nodeId == null || frames.isEmpty()) return false;
        for (CoreModelBox frame : frames) {
            if (frame != null && frame.getViewMode() == CoreModelTypes.PoolView.EMBEDDED_PANEL && frame.containsNode(nodeId)) {
                return true;
            }
        }
        return false;
    }

    public CoreModelBox getEmbeddedFrameForNode(String nodeId) {
        if (nodeId == null || frames.isEmpty()) return null;
        for (CoreModelBox frame : frames) {
            if (frame != null && frame.getViewMode() == CoreModelTypes.PoolView.EMBEDDED_PANEL && frame.containsNode(nodeId)) {
                return frame;
            }
        }
        return null;
    }

    public boolean isNodeInFoldedOrEmbeddedFrame(String nodeId) {
        return isNodeInFoldedFrame(nodeId) || isNodeInEmbeddedPanel(nodeId);
    }

    public boolean isNodeInSharedMachineFrame(CoreModelNode node) {
        CoreModelBox frame = findFrameEnclosingNode(node);
        return frame != null && frame.isSharedMachineFrame();
    }

    public void addNode(CoreModelNode node) {
        if (node != null) {
            node.setParentGraph(this);
            nodes.add(node);
            nodeMap.put(node.getId(), node);
            if (node.isCompoundNode()) {
                for (CoreModelNode sib : findCompoundSiblingNodes(node.getCompoundGroupId())) {
                    sib.markOverclockDirty();
                }
            }
            invalidatePortStatsCache();
        }
    }

    public void removeNode(String nodeId) {
        if (nodeId == null) return;
        CoreModelNode node = findNodeById(nodeId);
        if (node != null) {
            removeNode(node);
        }
    }

    public void removeNode(CoreModelNode node) {
        if (node != null) {
            if (node.isCompoundNode()) {
                deleteCompoundGroup(node.getCompoundGroupId());
            } else {
                nodes.remove(node);
                nodeMap.remove(node.getId());
                node.setParentGraph(null);
                connections.removeIf(edge -> edge.fromNodeId.equals(node.getId()) || edge.toNodeId.equals(node.getId()));
                for (CoreModelBox f : frames) {
                    f.removeNode(node.getId());
                }
                invalidatePortStatsCache();
            }
        }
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
            if (compoundGroupId.equals(n.getCompoundGroupId())) {
                siblings.add(n);
            }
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
        for (CoreModelBox f : frames) {
            for (String sId : siblingIds) {
                f.removeNode(sId);
            }
        }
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
                if (!sibling.getId().equals(sourceNode.getId())) {
                    syncSingleCompoundSibling(sourceNode, sibling, groupId);
                }
            }
            refreshCompoundSiblingProjections(siblings);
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

        copyCompoundAddons(sourceNode, sibling);
        sibling.getProperties().copyFrom(sourceNode.getProperties());
        sibling.setCompoundMetadata(groupId, sibLayerIndex, sibTotalLayers, sibMasterId);

        sibling.setMachineCount(sourceNode.getMachineCount());
        sibling.setTargetTier(sourceNode.getTargetTier());
        sibling.setOverclockMode(sourceNode.getOverclockMode());
        sibling.setParallel(sourceNode.getParallel());
        sibling.setCustomParallel(sourceNode.getCustomParallel());
        sibling.setSteamMode(sourceNode.getSteamMode());
    }

    private void refreshCompoundSiblingProjections(List<CoreModelNode> siblings) {
        for (CoreModelNode sibling : siblings) {
            sibling.markOverclockDirty();
            sibling.markOperationalDirty();
            sibling.syncProjectedPorts();
        }
    }

    private void copyCompoundAddons(CoreModelNode sourceNode, CoreModelNode sibling) {
        sibling.getAddons().clear();
        for (com.gtceu.calcboard.CoreCatalogAddon addon : sourceNode.getAddons()) {
            if (addon != null) {
                sibling.getAddons().add(addon.copy());
            }
        }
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
        // Fallback linear scan if map is not synchronized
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
        for (CoreModelNode n : nodes) {
            n.setParentGraph(null);
        }
        nodes.clear();
        connections.clear();
        frames.clear();
        stickyNotes.clear();
        nodeMap.clear();
        invalidatePortStatsCache();
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit) {
        addConnection(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, 0, 1.0);
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit, int priority) {
        addConnection(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, 1.0);
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx, double fixedFlowLimit, int priority, double weight) {
        double safeWeight = ConnectionEdge.sanitizeWeight(weight);
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outIdx
                && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx) {
                if (Math.abs(edge.fixedFlowLimit() - fixedFlowLimit) > 0.0001 || edge.priority() != priority || Math.abs(edge.weight() - safeWeight) > 0.0001) {
                    connections.set(i, new ConnectionEdge(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, safeWeight));
                    invalidatePortStatsCache();
                }
                return;
            }
        }
        connections.add(new ConnectionEdge(fromNodeId, outIdx, toNodeId, inIdx, fixedFlowLimit, priority, safeWeight));
        invalidatePortStatsCache();
    }

    public void addConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx) {
        addConnection(fromNodeId, outIdx, toNodeId, inIdx, 0.0, 0, 1.0);
    }

    public void addConnection(ConnectionEdge edge) {
        if (edge != null) {
            addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight());
        }
    }

    public void addConnections(Collection<ConnectionEdge> edges) {
        if (edges == null || edges.isEmpty()) return;
        for (ConnectionEdge edge : edges) {
            addConnection(edge);
        }
    }

    public boolean removeConnection(ConnectionEdge edge) {
        if (edge == null) return false;
        boolean removed = connections.remove(edge);
        if (removed) {
            invalidatePortStatsCache();
        }
        return removed;
    }

    public boolean removeConnection(String fromNodeId, int outIdx, String toNodeId, int inIdx) {
        boolean removed = connections.removeIf(edge ->
            edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outIdx
            && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx
        );
        if (removed) {
            invalidatePortStatsCache();
        }
        return removed;
    }

    public boolean removeConnectionIf(java.util.function.Predicate<ConnectionEdge> filter) {
        if (filter == null) return false;
        boolean removed = connections.removeIf(filter);
        if (removed) {
            invalidatePortStatsCache();
        }
        return removed;
    }

    public void clearConnections() {
        connections.clear();
        invalidatePortStatsCache();
    }

    public void clearFrames() {
        frames.clear();
    }

    public boolean setConnectionFixedLimit(ConnectionEdge targetEdge, double fixedLimit) {
        if (targetEdge == null) return false;
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(targetEdge.fromNodeId()) && edge.outputIndex() == targetEdge.outputIndex()
                && edge.toNodeId().equals(targetEdge.toNodeId()) && edge.inputIndex() == targetEdge.inputIndex()) {
                connections.set(i, edge.withFixedLimit(fixedLimit));
                invalidatePortStatsCache();
                return true;
            }
        }
        return false;
    }

    public boolean setConnectionPriority(ConnectionEdge targetEdge, int priority) {
        if (targetEdge == null) return false;
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(targetEdge.fromNodeId()) && edge.outputIndex() == targetEdge.outputIndex()
                && edge.toNodeId().equals(targetEdge.toNodeId()) && edge.inputIndex() == targetEdge.inputIndex()) {
                connections.set(i, edge.withPriority(priority));
                invalidatePortStatsCache();
                return true;
            }
        }
        return false;
    }

    public boolean setConnectionWeight(ConnectionEdge targetEdge, double weight) {
        if (targetEdge == null) return false;
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(targetEdge.fromNodeId()) && edge.outputIndex() == targetEdge.outputIndex()
                && edge.toNodeId().equals(targetEdge.toNodeId()) && edge.inputIndex() == targetEdge.inputIndex()) {
                connections.set(i, edge.withWeight(weight));
                invalidatePortStatsCache();
                return true;
            }
        }
        return false;
    }

    public boolean cleanupInvalidConnections() {
        boolean removed = connections.removeIf(edge -> {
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
            if (outStack == null || inStack == null) {
                if (from.isReroute() || to.isReroute()) return false;
                return true;
            }
            if (outStack.getId() == null || inStack.getId() == null) {
                if (from.isReroute() || to.isReroute()) return false;
                return true;
            }

            // Fluid vs Item compatibility check
            if (outStack.isFluid() != inStack.isFluid()) return true;

            // Resource compatibility check
            if (outStack.getId().equals(inStack.getId())) return false;
            if (outStack.matchesOrAlternative(inStack) || inStack.matchesOrAlternative(outStack)) return false;
            if (outStack.isStressUnit() && inStack.isStressUnit()) return false;

            return true;
        });
        if (removed) {
            invalidatePortStatsCache();
        }
        return removed;
    }

    public void copyFrom(CoreModelGraph other) {
        this.clear();
        if (other != null) {
            for (CoreModelNode n : other.nodes) {
                this.addNode(n);
            }
            this.connections.addAll(other.connections);
            for (CoreModelBox f : other.frames) {
                this.frames.add(f.copy());
            }
            for (CoreModelBox.Note sn : other.stickyNotes) {
                this.stickyNotes.add(sn.copy());
            }
        }
    }

    // =========================================================================
    // Solver Delegations (CoreSolver)
    // =========================================================================

    public CoreSolverBalance.Result autoRatioFromAnchor(CoreModelNode anchor) {
        return CoreSolver.autoRatioFromAnchor(this, anchor, true);
    }

    public CoreSolverBalance.Result autoRatioFromAnchor(CoreModelNode anchor, boolean integerCounts) {
        return CoreSolver.autoRatioFromAnchor(this, anchor, integerCounts);
    }

    public CoreSolverBalance.Result autoRatioHarmonized(CoreModelNode anchor) {
        return CoreSolver.autoRatioHarmonized(this, anchor);
    }

    public CoreSolverBalance.Result autoRatioFractional(CoreModelNode anchor) {
        return CoreSolver.autoRatioFractional(this, anchor);
    }

    public Set<String> findUnfedDeficitLoopNodeIds() {
        return CoreSolver.findUnfedDeficitLoopNodeIds(this);
    }

    public int autoRatioFromSharedPool(CoreModelBox poolFrame, double targetMachines, com.gtceu.calcboard.CoreSolverBalance.Mode mode) {
        return CoreSolver.autoRatioFromSharedPool(this, poolFrame, targetMachines, mode);
    }

    public int syncSharedPoolToDemand(CoreModelBox poolFrame) {
        return CoreSolver.syncSharedPoolToDemand(this, poolFrame);
    }

    public int autoRatioFromGroupFrame(CoreModelBox frame, com.gtceu.calcboard.CoreSolverBalance.Mode mode) {
        return CoreSolver.autoRatioFromGroupFrame(this, frame, mode);
    }

    public Map<String, Double> computeNodeEfficiencies() {
        return CoreSolver.computeNodeEfficiencies(this);
    }

    public CoreSolver.PortFlowStats getInputPortStats(CoreModelNode node, int inputIndex) {
        if (node == null) return new CoreSolver.PortFlowStats(0, 0, 0, false);
        PortKey key = new PortKey(node.getId(), true, inputIndex);
        CoreSolver.PortFlowStats stats = portStatsCache.get(key);
        if (stats != null) return stats;
        stats = CoreSolver.getInputPortStats(this, node, inputIndex);
        portStatsCache.put(key, stats);
        return stats;
    }

    public CoreSolver.PortFlowStats getOutputPortStats(CoreModelNode node, int outputIndex) {
        if (node == null) return new CoreSolver.PortFlowStats(0, 0, 0, false);
        PortKey key = new PortKey(node.getId(), false, outputIndex);
        CoreSolver.PortFlowStats stats = portStatsCache.get(key);
        if (stats != null) return stats;
        stats = CoreSolver.getOutputPortStats(this, node, outputIndex);
        portStatsCache.put(key, stats);
        return stats;
    }

    public CoreSolver.PortFlowStats getBatchInputPortStats(CoreModelNode node, int inputIndex) {
        if (node == null) return new CoreSolver.PortFlowStats(0, 0, 0, false);
        return CoreSolver.getBatchInputPortStats(this, node, inputIndex);
    }

    public CoreSolver.PortFlowStats getBatchOutputPortStats(CoreModelNode node, int outputIndex) {
        if (node == null) return new CoreSolver.PortFlowStats(0, 0, 0, false);
        return CoreSolver.getBatchOutputPortStats(this, node, outputIndex);
    }

    public CoreSolverSummary.Balance computeSummary() {
        CoreSolverSummary.Balance summary = CoreSolver.computeSummary(this);
        setCachedSummary(summary);
        return summary;
    }

    public void optimizeMaxThroughput(boolean preferParallels, boolean integerCounts) {
        CoreSolver.optimizeMaxThroughput(this, preferParallels, integerCounts);
    }

    // =========================================================================
    // Module Delegations (CoreSolverModules)
    // =========================================================================

    public CoreModelNode groupIntoModule(String moduleName) {
        return CoreSolverModules.groupIntoModule(this, null, moduleName);
    }

    public CoreModelNode groupIntoModule(Set<String> targetNodeIds, String moduleName) {
        return CoreSolverModules.groupIntoModule(this, targetNodeIds, moduleName, null);
    }

    public CoreModelNode groupIntoModule(Set<String> targetNodeIds, String moduleName, CoreModelBox primaryFrame) {
        return CoreSolverModules.groupIntoModule(this, targetNodeIds, moduleName, primaryFrame);
    }

    public boolean expandModule(CoreModelNode moduleNode) {
        return CoreSolverModules.expandModule(this, moduleNode);
    }

    // =========================================================================
    // NBT Serialization / Deserialization
    // =========================================================================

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

        if (visitedGraphs != null) {
            visitedGraphs.add(this);
        }

        ListTag nodeList = new ListTag();
        for (CoreModelNode n : nodes) {
            nodeList.add(n.serializeNBT(visitedGraphs, depth));
        }
        tag.put("nodes", nodeList);

        ListTag edgeList = new ListTag();
        for (ConnectionEdge edge : connections) {
            edgeList.add(edge.serializeNBT());
        }
        tag.put("connections", edgeList);

        if (!frames.isEmpty()) {
            ListTag frameList = new ListTag();
            for (CoreModelBox f : frames) {
                frameList.add(f.serializeNBT());
            }
            tag.put("frames", frameList);
        }

        if (!stickyNotes.isEmpty()) {
            ListTag noteList = new ListTag();
            for (CoreModelBox.Note sn : stickyNotes) {
                noteList.add(sn.serializeNBT());
            }
            tag.put("stickyNotes", noteList);
        }

        return tag;
    }

    public static CoreModelGraph deserializeNBT(CompoundTag tag) {
        CoreModelGraph graph = new CoreModelGraph();
        if (tag.contains("nodes", Tag.TAG_LIST)) {
            ListTag nodeList = tag.getList("nodes", Tag.TAG_COMPOUND);
            for (int i = 0; i < nodeList.size(); i++) {
                graph.addNode(CoreModelNode.deserializeNBT(nodeList.getCompound(i)));
            }
        }
        if (tag.contains("connections", Tag.TAG_LIST)) {
            ListTag edgeList = tag.getList("connections", Tag.TAG_COMPOUND);
            for (int i = 0; i < edgeList.size(); i++) {
                graph.connections.add(ConnectionEdge.deserializeNBT(edgeList.getCompound(i)));
            }
        }
        if (tag.contains("frames", Tag.TAG_LIST)) {
            ListTag frameList = tag.getList("frames", Tag.TAG_COMPOUND);
            for (int i = 0; i < frameList.size(); i++) {
                graph.frames.add(CoreModelBox.deserializeNBT(frameList.getCompound(i)));
            }
        }
        if (tag.contains("stickyNotes", Tag.TAG_LIST)) {
            ListTag noteList = tag.getList("stickyNotes", Tag.TAG_COMPOUND);
            for (int i = 0; i < noteList.size(); i++) {
                graph.stickyNotes.add(CoreModelBox.Note.deserializeNBT(noteList.getCompound(i)));
            }
        }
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
        for (CoreModelNode n : this.nodes) {
            graph.addNode(n.copy(n.getId(), visitedGraphs, depth));
        }
        graph.connections.addAll(this.connections);
        for (CoreModelBox f : this.frames) {
            graph.frames.add(f.copy());
        }
        for (CoreModelBox.Note sn : this.stickyNotes) {
            graph.stickyNotes.add(sn.copy());
        }
        return graph;
    }

    /**
     * Replaces the active recipe parameters and ports of a node with a new recipe template,
     * intelligently preserving existing wire connections for matching ingredients (by ID and fluid type).
     */
    public com.gtceu.calcboard.CoreHistoryCommands.SwitchRecipe switchNodeRecipe(CoreModelNode targetNode, CoreModelNode newRecipeTemplate) {
        if (targetNode == null || newRecipeTemplate == null) return null;

        String nodeId = targetNode.getId();
        var oldSnapshot = com.gtceu.calcboard.CoreHistoryCommands.SwitchRecipe.RecipeSnapshot.of(targetNode);

        List<ConnectionEdge> oldEdges = new ArrayList<>();
        for (ConnectionEdge e : connections) {
            if (e.fromNodeId().equals(nodeId) || e.toNodeId().equals(nodeId)) {
                oldEdges.add(e);
            }
        }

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

        var newSnapshot = com.gtceu.calcboard.CoreHistoryCommands.SwitchRecipe.RecipeSnapshot.of(targetNode);

        List<ConnectionEdge> newEdges = new ArrayList<>();
        List<CoreModelRecipe.Stack> oldInputs = oldSnapshot.inputs();
        List<CoreModelRecipe.Stack> newInputs = targetNode.getInputs();
        List<CoreModelRecipe.Stack> oldOutputs = oldSnapshot.outputs();
        List<CoreModelRecipe.Stack> newOutputs = targetNode.getOutputs();

        for (ConnectionEdge edge : oldEdges) {
            ConnectionEdge remapped = remapEdgeForSwitchedRecipe(edge, nodeId, oldInputs, newInputs, oldOutputs, newOutputs);
            if (remapped != null) {
                newEdges.add(remapped);
            }
        }

        connections.removeIf(e -> e.fromNodeId().equals(nodeId) || e.toNodeId().equals(nodeId));
        for (ConnectionEdge e : newEdges) {
            if (!connections.contains(e)) {
                connections.add(e);
            }
        }
        invalidatePortStatsCache();

        return new com.gtceu.calcboard.CoreHistoryCommands.SwitchRecipe(nodeId, oldSnapshot, newSnapshot, oldEdges, newEdges);
    }

    private static ConnectionEdge remapEdgeForSwitchedRecipe(
            ConnectionEdge edge,
            String nodeId,
            List<CoreModelRecipe.Stack> oldInputs,
            List<CoreModelRecipe.Stack> newInputs,
            List<CoreModelRecipe.Stack> oldOutputs,
            List<CoreModelRecipe.Stack> newOutputs) {
        if (edge.toNodeId().equals(nodeId)) {
            return remapIncomingEdge(edge, nodeId, oldInputs, newInputs);
        }
        if (edge.fromNodeId().equals(nodeId)) {
            return remapOutgoingEdge(edge, nodeId, oldOutputs, newOutputs);
        }
        return null;
    }

    private static ConnectionEdge remapIncomingEdge(
            ConnectionEdge edge,
            String nodeId,
            List<CoreModelRecipe.Stack> oldInputs,
            List<CoreModelRecipe.Stack> newInputs) {
        int oldInIdx = edge.inputIndex();
        if (oldInIdx < 0 || oldInIdx >= oldInputs.size()) {
            return null;
        }
        int newInIdx = findMatchingPortIndex(newInputs, oldInputs.get(oldInIdx));
        if (newInIdx < 0) {
            return null;
        }
        return new ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), nodeId, newInIdx, edge.fixedFlowLimit(), edge.priority(), edge.weight());
    }

    private static ConnectionEdge remapOutgoingEdge(
            ConnectionEdge edge,
            String nodeId,
            List<CoreModelRecipe.Stack> oldOutputs,
            List<CoreModelRecipe.Stack> newOutputs) {
        int oldOutIdx = edge.outputIndex();
        if (oldOutIdx < 0 || oldOutIdx >= oldOutputs.size()) {
            return null;
        }
        int newOutIdx = findMatchingPortIndex(newOutputs, oldOutputs.get(oldOutIdx));
        if (newOutIdx < 0) {
            return null;
        }
        return new ConnectionEdge(nodeId, newOutIdx, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight());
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

    public boolean setConnectionFixedLimit(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double limit) {
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outputIndex
                    && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inputIndex) {
                connections.set(i, edge.withFixedLimit(limit));
                invalidatePortStatsCache();
                return true;
            }
        }
        return false;
    }

    public boolean setConnectionPriority(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, int priority) {
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outputIndex
                    && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inputIndex) {
                connections.set(i, edge.withPriority(priority));
                invalidatePortStatsCache();
                return true;
            }
        }
        return false;
    }

    public boolean setConnectionWeight(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double weight) {
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outputIndex
                    && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inputIndex) {
                connections.set(i, edge.withWeight(weight));
                invalidatePortStatsCache();
                return true;
            }
        }
        return false;
    }

    public boolean setConnectionProperties(String fromNodeId, int outputIndex, String toNodeId, int inputIndex, double limit, int priority, double weight) {
        double safeWeight = ConnectionEdge.sanitizeWeight(weight);
        for (int i = 0; i < connections.size(); i++) {
            ConnectionEdge edge = connections.get(i);
            if (edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outputIndex
                    && edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inputIndex) {
                connections.set(i, new ConnectionEdge(fromNodeId, outputIndex, toNodeId, inputIndex, Math.max(0.0, limit), Math.max(0, Math.min(99, priority)), safeWeight));
                invalidatePortStatsCache();
                return true;
            }
        }
        return false;
    }

    public CoreModelNode findConnectedBufferNode(CoreModelNode consumer, int inputIndex) {
        return CoreSolver.findConnectedBufferNode(this, consumer, inputIndex);
    }

    /**
     * Immutable snapshot capturing node calculation states across an entire {@link com.gtceu.calcboard.CoreModelGraph}.
     */
    public record Snapshot(
        Map<String, CoreModelRoles.CalcSnapshot> nodeSnapshots,
        long timestamp
    ) {
        public static final Snapshot EMPTY = new Snapshot(Map.of(), 0L);

        public Snapshot {
            nodeSnapshots = nodeSnapshots != null ? Map.copyOf(nodeSnapshots) : Map.of();
        }

        public CoreModelRoles.CalcSnapshot getNodeSnapshot(String nodeId) {
            if (nodeId == null) return CoreModelRoles.CalcSnapshot.EMPTY;
            return nodeSnapshots.getOrDefault(nodeId, CoreModelRoles.CalcSnapshot.EMPTY);
        }
    }
}
