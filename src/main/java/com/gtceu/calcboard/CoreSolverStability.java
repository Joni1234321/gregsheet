package com.gtceu.calcboard;

import java.util.*;

/**
 * Analyzes process flow stability, cycle gain ratios, pre-solve deficit loops,
 * conflicting anchor constraints, and divergence contextual categorization.
 */
public final class CoreSolverStability {

    public static final class DivergenceContext {
        private final Set<String> divergentNodeIds = new LinkedHashSet<>();
        private final Map<String, String> nodeReasons = new LinkedHashMap<>();
        private boolean clampedBySafetyLimit = false;

        public void recordSuppressedRecirculation(String consumerId, Collection<CoreModelNode> cyclicProducers) {
            recordNodes(consumerId, cyclicProducers, "recirculation_loop");
        }

        public void recordPositiveFeedback(String consumerId, Collection<CoreModelNode> cyclicProducers) {
            recordNodes(consumerId, cyclicProducers, "positive_feedback");
        }

        public void recordCatalystDecay(String consumerId, Collection<CoreModelNode> cyclicProducers) {
            recordNodes(consumerId, cyclicProducers, "catalyst_decay");
        }

        public void recordAnchorConflict(String nodeId) {
            if (nodeId != null) {
                divergentNodeIds.add(nodeId);
                nodeReasons.put(nodeId, "anchor_conflict");
            }
        }

        public void clearNodeDivergence(String nodeId) {
            if (nodeId != null) {
                divergentNodeIds.remove(nodeId);
                nodeReasons.remove(nodeId);
            }
        }

        public void recordSafetyClamp(String nodeId) {
            if (nodeId != null) {
                divergentNodeIds.add(nodeId);
                nodeReasons.put(nodeId, "safety_clamp");
            }
            clampedBySafetyLimit = true;
        }

        public void recordMicroYieldClamp(String nodeId) {
            if (nodeId != null) {
                divergentNodeIds.add(nodeId);
                nodeReasons.put(nodeId, "micro_yield_clamp");
            }
            clampedBySafetyLimit = true;
        }

        private void recordNodes(String consumerId, Collection<CoreModelNode> cyclicProducers, String reason) {
            if (consumerId != null) {
                divergentNodeIds.add(consumerId);
                nodeReasons.putIfAbsent(consumerId, reason);
            }
            if (cyclicProducers != null) {
                for (CoreModelNode p : cyclicProducers) {
                    if (p != null) {
                        divergentNodeIds.add(p.getId());
                        nodeReasons.putIfAbsent(p.getId(), reason);
                    }
                }
            }
        }

        public Set<String> getDivergentNodeIds() {
            return divergentNodeIds;
        }

        public String getReason(String nodeId) {
            return nodeReasons.getOrDefault(nodeId, clampedBySafetyLimit ? "safety_clamp" : "recirculation_loop");
        }

        public boolean isClampedBySafetyLimit() {
            return clampedBySafetyLimit;
        }
    }

    private CoreSolverStability() {}

    public static Set<String> findUnfedDeficitLoopNodeIds(CoreModelGraph graph) {
        if (graph == null) return Collections.emptySet();
        DivergenceContext ctx = new DivergenceContext();
        detectUnfedDeficitLoops(graph, null, ctx);
        return Collections.unmodifiableSet(ctx.getDivergentNodeIds());
    }

    public static void detectUnfedDeficitLoops(
            CoreModelGraph graph,
            CoreModelNode anchor,
            DivergenceContext divergenceContext
    ) {
        if (graph == null || divergenceContext == null) return;
        CoreSolverEdges.CachedEdgeIndex edgeIndex = CoreSolverEdges.buildEdgeIndex(graph);
        List<Set<String>> sccs = findStronglyConnectedComponents(graph, edgeIndex);

        for (Set<String> scc : sccs) {
            if (scc.size() < 2 && !hasSelfLoop(graph, scc, edgeIndex)) {
                continue;
            }
            analyzeSccCycles(graph, scc, anchor, divergenceContext);
        }
    }

    private static void analyzeSccCycles(
            CoreModelGraph graph,
            Set<String> sccNodeIds,
            CoreModelNode anchor,
            DivergenceContext divergenceContext
    ) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!sccNodeIds.contains(edge.fromNodeId()) || !sccNodeIds.contains(edge.toNodeId())) {
                continue;
            }
            CoreModelNode src = graph.findNodeById(edge.fromNodeId());
            CoreModelNode dst = graph.findNodeById(edge.toNodeId());
            if (src == null || dst == null || src.isReroute()) {
                continue;
            }

            List<CoreModelGraph.ConnectionEdge> cycleEdges = findCycleEdges(graph, dst.getId(), src.getId(), edge, sccNodeIds);
            if (!cycleEdges.isEmpty()) {
                checkCycleForDeficit(graph, cycleEdges, sccNodeIds, anchor, divergenceContext);
            }
        }
    }

    private static List<CoreModelGraph.ConnectionEdge> findCycleEdges(
            CoreModelGraph graph,
            String fromId,
            String toId,
            CoreModelGraph.ConnectionEdge closingEdge,
            Set<String> sccNodeIds
    ) {
        if (fromId.equals(toId)) {
            return Collections.singletonList(closingEdge);
        }

        Map<String, CoreModelGraph.ConnectionEdge> prevEdge = new HashMap<>();
        Queue<String> queue = new ArrayDeque<>();
        queue.add(fromId);

        while (!queue.isEmpty()) {
            String curr = queue.poll();
            if (curr.equals(toId)) break;

            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (!edge.fromNodeId().equals(curr)) continue;
                String next = edge.toNodeId();
                if (!sccNodeIds.contains(next) && !isRerouteInGraph(graph, next)) continue;
                if (!prevEdge.containsKey(next)) {
                    prevEdge.put(next, edge);
                    queue.add(next);
                }
            }
        }

        if (!prevEdge.containsKey(toId)) {
            return Collections.emptyList();
        }

        List<CoreModelGraph.ConnectionEdge> pathFromDstToSrc = new ArrayList<>();
        String curr = toId;
        while (!curr.equals(fromId)) {
            CoreModelGraph.ConnectionEdge edge = prevEdge.get(curr);
            if (edge == null) break;
            pathFromDstToSrc.add(edge);
            curr = edge.fromNodeId();
        }
        Collections.reverse(pathFromDstToSrc);

        List<CoreModelGraph.ConnectionEdge> cycle = new ArrayList<>();
        cycle.add(closingEdge);
        cycle.addAll(pathFromDstToSrc);
        return cycle;
    }

    private record MachineTransition(
            CoreModelNode producer,
            int outputIndex,
            CoreModelNode consumer,
            int inputIndex,
            CoreModelGraph.ConnectionEdge finalEdge,
            double retentionFactor
    ) {}

    private static void checkCycleForDeficit(
            CoreModelGraph graph,
            List<CoreModelGraph.ConnectionEdge> cycleEdges,
            Set<String> sccNodeIds,
            CoreModelNode anchor,
            DivergenceContext divergenceContext
    ) {
        List<MachineTransition> transitions = extractMachineTransitions(graph, cycleEdges, sccNodeIds);
        if (transitions.isEmpty()) {
            return;
        }

        double cycleReturnRatio = 1.0;
        List<CoreModelGraph.ConnectionEdge> deficitEdges = new ArrayList<>();

        for (MachineTransition trans : transitions) {
            double singleRate = trans.producer.calculateSingleMachineOutputRate(trans.producer.getOutputs().get(trans.outputIndex));
            double outRate = singleRate * trans.retentionFactor;
            double inRate = trans.consumer.calculateSingleMachineInputRate(trans.consumer.getInputs().get(trans.inputIndex));
            if (inRate <= 1e-5) continue;

            double stepRatio = outRate / inRate;
            cycleReturnRatio *= stepRatio;
            if (stepRatio < 1.0 - 1e-4) {
                deficitEdges.add(trans.finalEdge);
            }
        }

        Set<CoreModelNode> cycleNodes = collectCycleNodes(graph, cycleEdges);

        if (cycleReturnRatio > 1.0 + 1e-4) {
            if (!hasExternalSink(graph, cycleNodes, cycleEdges, sccNodeIds)) {
                for (CoreModelNode n : cycleNodes) {
                    divergenceContext.recordPositiveFeedback(n.getId(), cycleNodes);
                }
            }
            return;
        }

        if (cycleReturnRatio >= 1.0 - 1e-4 || deficitEdges.isEmpty()) {
            return;
        }

        if (hasUnfedDeficitTransition(graph, deficitEdges, sccNodeIds)) {
            boolean isCatalystDecay = (cycleReturnRatio >= 0.95);
            for (CoreModelNode n : cycleNodes) {
                if (isCatalystDecay) {
                    divergenceContext.recordCatalystDecay(n.getId(), cycleNodes);
                } else {
                    divergenceContext.recordSuppressedRecirculation(n.getId(), cycleNodes);
                }
            }
        }
    }

    private static List<MachineTransition> extractMachineTransitions(
            CoreModelGraph graph,
            List<CoreModelGraph.ConnectionEdge> cycleEdges,
            Set<String> sccNodeIds
    ) {
        List<MachineTransition> transitions = new ArrayList<>();
        int n = cycleEdges.size();
        if (n == 0) return transitions;

        int startIdx = findFirstMachineEdgeIndex(graph, cycleEdges);
        if (startIdx == -1) return transitions;

        CoreModelNode currentProducer = null;
        int currentOutputIndex = -1;
        double currentRetention = 1.0;

        for (int step = 0; step < n; step++) {
            int idx = (startIdx + step) % n;
            CoreModelGraph.ConnectionEdge edge = cycleEdges.get(idx);
            CoreModelNode src = graph.findNodeById(edge.fromNodeId());
            CoreModelNode dst = graph.findNodeById(edge.toNodeId());
            if (src == null || dst == null) break;

            if (!src.isReroute()) {
                currentProducer = src;
                currentOutputIndex = edge.outputIndex();
                currentRetention = calculateNodeRetention(graph, src.getId(), edge.outputIndex(), sccNodeIds);
            } else {
                currentRetention *= calculateNodeRetention(graph, src.getId(), edge.outputIndex(), sccNodeIds);
            }

            if (!dst.isReroute()) {
                if (currentProducer != null
                        && currentOutputIndex < currentProducer.getOutputs().size()
                        && edge.inputIndex() < dst.getInputs().size()) {
                    transitions.add(new MachineTransition(
                            currentProducer,
                            currentOutputIndex,
                            dst,
                            edge.inputIndex(),
                            edge,
                            currentRetention
                    ));
                }
                currentProducer = null;
            }
        }
        return transitions;
    }

    private static int findFirstMachineEdgeIndex(CoreModelGraph graph, List<CoreModelGraph.ConnectionEdge> cycleEdges) {
        for (int i = 0; i < cycleEdges.size(); i++) {
            CoreModelNode producer = graph.findNodeById(cycleEdges.get(i).fromNodeId());
            if (producer != null && !producer.isReroute()) {
                return i;
            }
        }
        return -1;
    }

    private static double calculateNodeRetention(CoreModelGraph graph, String nodeId, int outIdx, Set<String> sccNodeIds) {
        int totalOut = countPortOutDegree(graph, nodeId, outIdx);
        int outsideOut = countPortOutsideDegree(graph, nodeId, outIdx, sccNodeIds);
        return totalOut > 0 ? (double) (totalOut - outsideOut) / totalOut : 1.0;
    }

    private static Set<CoreModelNode> collectCycleNodes(CoreModelGraph graph, List<CoreModelGraph.ConnectionEdge> cycleEdges) {
        Set<CoreModelNode> cycleNodes = new LinkedHashSet<>();
        for (CoreModelGraph.ConnectionEdge edge : cycleEdges) {
            CoreModelNode src = graph.findNodeById(edge.fromNodeId());
            if (src != null && !src.isReroute()) {
                cycleNodes.add(src);
            }
        }
        return cycleNodes;
    }

    private static boolean hasExternalSink(
            CoreModelGraph graph,
            Set<CoreModelNode> cycleNodes,
            List<CoreModelGraph.ConnectionEdge> cycleEdges,
            Set<String> sccNodeIds
    ) {
        Set<CoreModelRecipe.Stack> cycleResources = new HashSet<>();
        for (CoreModelGraph.ConnectionEdge cEdge : cycleEdges) {
            CoreModelNode src = graph.findNodeById(cEdge.fromNodeId());
            if (src == null) continue;
            if (src.isReroute()) {
                CoreModelRecipe.Stack rStack = src.getRerouteIngredient();
                if (rStack != null) cycleResources.add(rStack);
            } else if (cEdge.outputIndex() < src.getOutputs().size()) {
                cycleResources.add(src.getOutputs().get(cEdge.outputIndex()));
            }
        }

        Set<String> nodesToCheck = new HashSet<>();
        for (CoreModelNode n : cycleNodes) {
            nodesToCheck.add(n.getId());
        }
        for (CoreModelGraph.ConnectionEdge cEdge : cycleEdges) {
            nodesToCheck.add(cEdge.fromNodeId());
            nodesToCheck.add(cEdge.toNodeId());
        }

        for (String nodeId : nodesToCheck) {
            CoreModelNode n = graph.findNodeById(nodeId);
            if (n == null) continue;
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (!edge.fromNodeId().equals(n.getId())) continue;
                CoreModelRecipe.Stack outStack = n.isReroute()
                        ? n.getRerouteIngredient()
                        : (edge.outputIndex() < n.getOutputs().size() ? n.getOutputs().get(edge.outputIndex()) : null);
                if (outStack == null || !cycleResources.contains(outStack)) continue;

                CoreModelNode target = graph.findNodeById(edge.toNodeId());
                if (target != null && (target.isVoidSink() || !sccNodeIds.contains(target.getId()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasUnfedDeficitTransition(CoreModelGraph graph, List<CoreModelGraph.ConnectionEdge> deficitEdges, Set<String> sccNodeIds) {
        for (CoreModelGraph.ConnectionEdge defEdge : deficitEdges) {
            CoreModelNode consumer = graph.findNodeById(defEdge.toNodeId());
            if (consumer == null) continue;

            Set<CoreModelNode> feeders = new HashSet<>();
            CoreSolverTopology.collectFeedingProducers(graph, consumer.getId(), defEdge.inputIndex(), feeders);
            boolean hasExternalFeed = feeders.stream().anyMatch(f -> !sccNodeIds.contains(f.getId()));
            if (!hasExternalFeed) {
                return true;
            }
        }
        return false;
    }

    private static int countPortOutDegree(CoreModelGraph graph, String srcId, int outIdx) {
        int count = 0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(srcId) && edge.outputIndex() == outIdx) {
                count++;
            }
        }
        return Math.max(1, count);
    }

    private static int countPortOutsideDegree(CoreModelGraph graph, String srcId, int outIdx, Set<String> sccNodeIds) {
        int count = 0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(srcId) && edge.outputIndex() == outIdx) {
                if (sccNodeIds != null && !sccNodeIds.contains(edge.toNodeId())) {
                    count++;
                }
            }
        }
        return count;
    }

    public static boolean isMicroYieldProducer(CoreModelNode p) {
        if (p == null || p.getOutputs().isEmpty()) return false;
        for (CoreModelRecipe.Stack out : p.getOutputs()) {
            if (p.calculateSingleMachineOutputRate(out) < 1e-4) {
                return true;
            }
        }
        return false;
    }

    public static void detectConflictingAnchors(
            CoreModelGraph graph,
            Map<String, Double> initialBaseNodeCounts,
            DivergenceContext divergenceContext
    ) {
        if (graph == null || initialBaseNodeCounts == null || divergenceContext == null) return;
        for (Map.Entry<String, Double> entry : initialBaseNodeCounts.entrySet()) {
            CoreModelNode other = graph.findNodeById(entry.getKey());
            if (other == null) continue;
            if (other.isReroute()) {
                if (other.isFixedDrain() && hasUnmetIncomingDemand(graph, other)) {
                    divergenceContext.recordAnchorConflict(other.getId());
                }
                continue;
            }
            if (Math.abs(entry.getValue() - other.getMachineCount()) > 1e-3) {
                divergenceContext.recordAnchorConflict(other.getId());
                continue;
            }
            if (hasUnmetIncomingDemand(graph, other)) {
                divergenceContext.recordAnchorConflict(other.getId());
            }
        }
    }

    public static boolean hasUnmetIncomingDemand(CoreModelGraph graph, CoreModelNode node) {
        return hasUnmetIncomingDemand(graph, node, 1.0 - 1e-4);
    }

    public static boolean hasUnmetIncomingDemand(CoreModelGraph graph, CoreModelNode node, double satisfactionThreshold) {
        if (node.isReroute()) {
            if (node.isFixedDrain() && node.getExternalDrainRate() > 0.0) {
                double supply = CoreSolverBalance.calculateEffectiveIncomingSupply(graph, node, 0, null, true);
                return supply < node.getExternalDrainRate() * satisfactionThreshold - 1e-4;
            }
            return false;
        }
        for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
            if (!hasIncomingConnection(graph, node.getId(), inIdx)) continue;
            CoreModelRecipe.Stack inStack = node.getInputs().get(inIdx);
            double singleIn = node.calculateSingleMachineInputRate(inStack);
            double required = singleIn * node.getMachineCount();
            if (required <= 1e-5) continue;
            double supply = CoreSolverBalance.calculateEffectiveIncomingSupply(graph, node, inIdx, null, true);
            if (supply < required * satisfactionThreshold - 1e-4) {
                return true;
            }
        }
        return false;
    }

    private static boolean isRerouteInGraph(CoreModelGraph graph, String nodeId) {
        CoreModelNode n = graph.findNodeById(nodeId);
        return n != null && n.isReroute();
    }

    public static void checkUnresolvedLoopBottlenecks(
            CoreModelGraph graph,
            CoreModelNode anchor,
            Set<String> upstreamNodes,
            Set<String> downstreamNodes,
            Set<String> cyclicNodes,
            DivergenceContext divergenceContext
    ) {
        for (CoreModelNode consumer : graph.getNodes()) {
            if (!isEligibleBottleneckConsumer(consumer, anchor, upstreamNodes, downstreamNodes)) {
                continue;
            }
            checkConsumerLoopBottlenecks(graph, consumer, anchor, downstreamNodes, cyclicNodes, divergenceContext);
        }
    }

    private static void checkConsumerLoopBottlenecks(
            CoreModelGraph graph,
            CoreModelNode consumer,
            CoreModelNode anchor,
            Set<String> downstreamNodes,
            Set<String> cyclicNodes,
            DivergenceContext divergenceContext
    ) {
        int inputCount = consumer.isReroute() ? 1 : consumer.getInputs().size();
        for (int inIdx = 0; inIdx < inputCount; inIdx++) {
            checkPortLoopBottleneck(graph, consumer, inIdx, anchor, downstreamNodes, cyclicNodes, divergenceContext);
        }
    }

    private static void checkPortLoopBottleneck(
            CoreModelGraph graph,
            CoreModelNode consumer,
            int inIdx,
            CoreModelNode anchor,
            Set<String> downstreamNodes,
            Set<String> cyclicNodes,
            DivergenceContext divergenceContext
    ) {
        if (!hasIncomingConnection(graph, consumer.getId(), inIdx)) {
            return;
        }
        double singleInRate = getConsumerPortInputRate(consumer, inIdx);
        double requiredDemand = getConsumerPortDemand(consumer, inIdx);
        if (requiredDemand <= 1e-5) {
            return;
        }

        double incomingSupply = CoreSolverBalance.calculateEffectiveIncomingSupply(graph, consumer, inIdx, null, true);
        if (incomingSupply >= requiredDemand - 1e-4) {
            return;
        }
        Set<CoreModelNode> cyclicSuppliers = new LinkedHashSet<>();
        findBottleneckProducers(graph, consumer, inIdx, anchor, downstreamNodes, cyclicNodes, cyclicSuppliers);
        if (!cyclicSuppliers.isEmpty() && !isIntegerRoundingDeficit(consumer, singleInRate, incomingSupply, requiredDemand)) {
            divergenceContext.recordSuppressedRecirculation(consumer.getId(), cyclicSuppliers);
        }
    }

    public static double getConsumerPortInputRate(CoreModelNode consumer, int inIdx) {
        if (consumer == null) return 0.0;
        if (consumer.isReroute()) {
            return consumer.isFixedDrain() ? consumer.getExternalDrainRate() : 0.0;
        }
        if (inIdx < 0 || inIdx >= consumer.getInputs().size()) return 0.0;
        return consumer.calculateSingleMachineInputRate(consumer.getInputs().get(inIdx));
    }

    public static double getConsumerPortDemand(CoreModelNode consumer, int inIdx) {
        if (consumer == null) return 0.0;
        if (consumer.isReroute()) {
            return consumer.isFixedDrain() ? consumer.getExternalDrainRate() : 0.0;
        }
        double singleInRate = getConsumerPortInputRate(consumer, inIdx);
        return singleInRate * consumer.getMachineCount();
    }

    public static boolean isIntegerRoundingDeficit(CoreModelNode consumer, double singleInRate, double incomingSupply, double requiredDemand) {
        if (consumer == null) return false;
        if (consumer.isReroute()) {
            return incomingSupply >= requiredDemand * 0.95;
        }
        if (consumer.getMachineCount() <= 0.0) return false;
        if (consumer.getMachineCount() > 1.0 + 1e-4) {
            return incomingSupply >= singleInRate * (consumer.getMachineCount() - 1.0) - 1e-4;
        }
        return incomingSupply >= requiredDemand * 0.95;
    }

    public static boolean isEligibleBottleneckConsumer(CoreModelNode consumer, CoreModelNode anchor, Set<String> upstreamNodes, Set<String> downstreamNodes) {
        if (consumer == null) return false;
        if (consumer.isReroute()) {
            if (!consumer.isFixedDrain() || consumer.getExternalDrainRate() <= 0.0) {
                return false;
            }
        }
        if (consumer.getId().equals(anchor.getId())) return true;
        if (upstreamNodes != null && upstreamNodes.contains(consumer.getId())) return true;
        return downstreamNodes != null && downstreamNodes.contains(consumer.getId());
    }

    public static boolean hasIncomingConnection(CoreModelGraph graph, String consumerId, int inIdx) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(consumerId) && edge.inputIndex() == inIdx) {
                return true;
            }
        }
        return false;
    }

    public static List<CoreModelNode> findBottleneckProducers(
            CoreModelGraph graph,
            CoreModelNode consumer,
            int inIdx,
            CoreModelNode anchor,
            Set<String> downstreamNodes,
            Set<String> cyclicNodes,
            Set<CoreModelNode> skippedCyclicProducers
    ) {
        Set<CoreModelNode> feedingProducers = new LinkedHashSet<>();
        CoreSolverTopology.collectFeedingProducers(graph, consumer.getId(), inIdx, feedingProducers);

        List<CoreModelNode> validProducers = new ArrayList<>();
        for (CoreModelNode p : feedingProducers) {
            if (p.isReroute()) continue;
            boolean isAnchor = p.getId().equals(anchor.getId());
            if (isAnchor) {
                continue;
            }
            boolean isCyclic = (cyclicNodes != null && cyclicNodes.contains(p.getId()))
                    || (downstreamNodes != null && downstreamNodes.contains(p.getId()))
                    || CoreSolverTopology.hasDirectedPath(graph, consumer.getId(), p.getId());

            if (isCyclic) {
                if (skippedCyclicProducers != null) {
                    skippedCyclicProducers.add(p);
                }
                continue;
            }
            validProducers.add(p);
        }
        return validProducers;
    }

    public static List<Set<String>> findStronglyConnectedComponents(CoreModelGraph graph, CoreSolverEdges.CachedEdgeIndex edgeIndex) {
        List<Set<String>> sccs = new ArrayList<>();
        Map<String, Integer> indices = new HashMap<>();
        Map<String, Integer> lowlinks = new HashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        Set<String> onStack = new HashSet<>();
        int[] index = {0};

        for (CoreModelNode node : graph.getNodes()) {
            if (!indices.containsKey(node.getId())) {
                strongConnect(node.getId(), edgeIndex.outEdges(), indices, lowlinks, stack, onStack, index, sccs);
            }
        }
        return sccs;
    }

    private static void strongConnect(
            String u,
            Map<String, List<CoreModelGraph.ConnectionEdge>> outEdges,
            Map<String, Integer> indices,
            Map<String, Integer> lowlinks,
            Deque<String> stack,
            Set<String> onStack,
            int[] index,
            List<Set<String>> sccs
    ) {
        indices.put(u, index[0]);
        lowlinks.put(u, index[0]);
        index[0]++;
        stack.push(u);
        onStack.add(u);

        for (CoreModelGraph.ConnectionEdge edge : outEdges.getOrDefault(u, Collections.emptyList())) {
            String v = edge.toNodeId();
            if (!indices.containsKey(v)) {
                strongConnect(v, outEdges, indices, lowlinks, stack, onStack, index, sccs);
                lowlinks.put(u, Math.min(lowlinks.get(u), lowlinks.get(v)));
            } else if (onStack.contains(v)) {
                lowlinks.put(u, Math.min(lowlinks.get(u), indices.get(v)));
            }
        }

        if (lowlinks.get(u).equals(indices.get(u))) {
            Set<String> scc = new HashSet<>();
            String w;
            do {
                w = stack.pop();
                onStack.remove(w);
                scc.add(w);
            } while (!u.equals(w));
            sccs.add(scc);
        }
    }

    public static boolean hasSelfLoop(CoreModelGraph graph, Set<String> singleNodeScc, CoreSolverEdges.CachedEdgeIndex edgeIndex) {
        if (singleNodeScc.size() != 1) return false;
        String nodeId = singleNodeScc.iterator().next();
        List<CoreModelGraph.ConnectionEdge> candidates = edgeIndex != null
                ? edgeIndex.getOutEdges(nodeId)
                : graph.getConnections();
        for (CoreModelGraph.ConnectionEdge edge : candidates) {
            if (edge.fromNodeId().equals(nodeId) && edge.toNodeId().equals(nodeId)) {
                return true;
            }
        }
        return false;
    }

    public static void reconcileLoopDivergences(
            CoreModelGraph graph,
            CoreModelNode anchor,
            DivergenceContext divergenceContext,
            boolean integerCounts
    ) {
        if (graph == null || divergenceContext == null) return;

        CoreSolverEdges.CachedEdgeIndex edgeIndex = CoreSolverEdges.buildEdgeIndex(graph);
        List<Set<String>> sccs = findStronglyConnectedComponents(graph, edgeIndex);

        for (Set<String> scc : sccs) {
            if (scc.size() < 2 && !hasSelfLoop(graph, scc, edgeIndex)) continue;
            if (isSccSatisfied(graph, scc, divergenceContext, integerCounts)) {
                clearSccDivergences(scc, divergenceContext);
            }
        }
    }

    private static boolean isSccSatisfied(CoreModelGraph graph, Set<String> scc, DivergenceContext ctx, boolean integerCounts) {
        for (String nodeId : scc) {
            CoreModelNode node = graph.findNodeById(nodeId);
            if (node == null || node.isReroute()) continue;
            String reason = ctx.getReason(nodeId);
            boolean isCatalyst = "catalyst_decay".equals(reason);
            double threshold = isCatalyst ? (1.0 - 1e-4) : 0.95;
            if (hasUnmetIncomingDemand(graph, node, threshold)) {
                return false;
            }
        }
        return true;
    }

    private static void clearSccDivergences(Set<String> scc, DivergenceContext ctx) {
        for (String nodeId : scc) {
            String reason = ctx.getReason(nodeId);
            if ("recirculation_loop".equals(reason) || "catalyst_decay".equals(reason)) {
                ctx.clearNodeDivergence(nodeId);
            }
        }
    }

    public static void clearDivergenceWarnings(CoreModelGraph graph) {
        if (graph == null) return;
        for (CoreModelNode n : graph.getNodes()) {
            n.getProperties().remove(CoreModelProps.DIVERGENCE_WARNING);
            n.getProperties().remove(CoreModelProps.DIVERGENCE_REASON);
            n.getProperties().remove(CoreModelProps.DIVERGENCE_DETAIL);
        }
    }

    public static void applyDivergenceWarnings(CoreModelGraph graph, DivergenceContext ctx) {
        if (graph == null || ctx == null) return;
        for (String nodeId : ctx.getDivergentNodeIds()) {
            CoreModelNode node = graph.findNodeById(nodeId);
            if (node != null) {
                node.getProperties().set(CoreModelProps.DIVERGENCE_WARNING, true);
                node.getProperties().set(CoreModelProps.DIVERGENCE_REASON, ctx.getReason(nodeId));
            }
        }
    }
}
