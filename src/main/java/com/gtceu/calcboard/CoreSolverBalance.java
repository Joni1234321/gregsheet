package com.gtceu.calcboard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import net.minecraftforge.common.MinecraftForge;

/**
 * Propagates machine counts across the graph via BFS passes (upstream, downstream, bottleneck resolution),
 * enforcing integer quantization and safety scaling bounds.
 * Delegated to Traverser, Bottlenecks, and Relaxation.
 */
public final class CoreSolverBalance {

    public static final double MAX_SINGLE_SCALE_RATIO = 100.0;
    public static final double MAX_AUTO_RATIO_MACHINE_COUNT = 100_000.0;

    private CoreSolverBalance() {}

    public static double quantizeMachineCount(
            CoreModelGraph graph,
            CoreModelNode node,
            double rawCount,
            CoreSolverLinear.Matrix.CountRoundingMode mode,
            boolean integerCounts
    ) {
        if (graph != null && graph.isNodeInSharedMachineFrame(node)) {
            return Math.max(0.0001, Math.round(rawCount * 10000.0) / 10000.0);
        }
        if (!integerCounts) {
            return Math.max(0.0001, Math.round(rawCount * 10000.0) / 10000.0);
        }
        return switch (mode) {
            case FLOOR -> Math.max(1.0, Math.floor(rawCount + 1e-6));
            case CEIL -> Math.max(1.0, Math.ceil(rawCount - 1e-6));
            case ROUND -> Math.max(1.0, (double) Math.round(rawCount));
        };
    }

    public static Result autoRatioFromAnchor(CoreModelGraph graph, CoreModelNode anchor, boolean integerCounts) {
        if (graph == null || anchor == null || graph.getNodes().isEmpty()) {
            return new Result(0, Collections.emptySet(), false);
        }
        postPreSolveEvent(graph);
        graph.cleanupInvalidConnections();
        CoreSolverStability.clearDivergenceWarnings(graph);

        Map<String, Double> initialBaseNodeCounts = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) {
            if (n.isBaseNode() && !n.getId().equals(anchor.getId())) {
                initialBaseNodeCounts.put(n.getId(), n.getMachineCount());
            }
        }

        double currentAnchorCount = anchor.getMachineCount();
        boolean isAnchorAlreadyFractional = Math.abs(currentAnchorCount - Math.round(currentAnchorCount)) > 1e-4;
        boolean preserveFractional = isAnchorAlreadyFractional && com.gtceu.calcboard.CoreStorage.getInstance().isPreserveFractionalAnchor();

        double targetAnchorCount;
        if (anchor.isReroute()) {
            targetAnchorCount = 1.0;
        } else if (!integerCounts || preserveFractional) {
            targetAnchorCount = Math.max(0.0001, Math.round(currentAnchorCount * 10000.0) / 10000.0);
        } else {
            targetAnchorCount = quantizeMachineCount(graph, anchor, currentAnchorCount, CoreSolverLinear.Matrix.CountRoundingMode.CEIL, true);
        }
        anchor.setMachineCount(targetAnchorCount);
        if (anchor.isCompoundNode()) {
            graph.syncCompoundParameters(anchor);
        }

        CoreSolverStability.DivergenceContext divergenceContext = new CoreSolverStability.DivergenceContext();
        CoreSolverStability.detectConflictingAnchors(graph, initialBaseNodeCounts, divergenceContext);

        if (!divergenceContext.getDivergentNodeIds().isEmpty()) {
            CoreSolverStability.applyDivergenceWarnings(graph, divergenceContext);
            postSolveEvent(graph);
            return new Result(graph.getNodes().size(), Collections.unmodifiableSet(divergenceContext.getDivergentNodeIds()), false);
        }

        var linearResult = com.gtceu.calcboard.CoreSolverLinear.TwoStage.solve(graph, anchor, integerCounts);
        if (linearResult.successful() && !linearResult.underDetermined() && !linearResult.machineCounts().isEmpty()) {
            boolean hasClamp = applyLinearCountsAndCheckClamping(graph, linearResult.machineCounts(), divergenceContext);
            anchor.setMachineCount(targetAnchorCount);
            if (anchor.isCompoundNode()) {
                graph.syncCompoundParameters(anchor);
            }
            optimizeDampedLoopsToSteadyState(graph, integerCounts);
            if (hasClamp) {
                CoreSolverStability.applyDivergenceWarnings(graph, divergenceContext);
            }
            postSolveEvent(graph);
            return new Result(
                    graph.getNodes().size(),
                    Collections.unmodifiableSet(divergenceContext.getDivergentNodeIds()),
                    divergenceContext.isClampedBySafetyLimit()
            );
        }

        Set<String> directAnchorSuppliers = CoreSolverTopology.getDirectSuppliers(graph, anchor.getId());
        Set<String> downstreamNodes = CoreSolverTopology.findDownstreamNodes(graph, anchor.getId(), directAnchorSuppliers);
        Set<String> upstreamNodes = CoreSolverTopology.findUpstreamNodes(graph, anchor.getId(), downstreamNodes);

        divergenceContext = new CoreSolverStability.DivergenceContext();
        CoreSolverStability.detectUnfedDeficitLoops(graph, anchor, divergenceContext);

        CoreSolverEdges.CachedEdgeIndex edgeIndex = CoreSolverEdges.buildEdgeIndex(graph);
        Set<String> cyclicNodes = findCyclicNodeIds(graph, edgeIndex);

        Relaxation.executeRelaxationPasses(
                graph,
                anchor,
                targetAnchorCount,
                upstreamNodes,
                downstreamNodes,
                cyclicNodes,
                false,
                divergenceContext
        );

        resolveBottlenecksPass(graph, anchor, upstreamNodes, downstreamNodes, false, divergenceContext);
        CoreSolverStability.detectConflictingAnchors(graph, initialBaseNodeCounts, divergenceContext);
        anchor.setMachineCount(targetAnchorCount);
        if (anchor.isCompoundNode()) {
            graph.syncCompoundParameters(anchor);
        }
        Relaxation.normalizeNodeCounts(graph, anchor, targetAnchorCount, downstreamNodes, cyclicNodes, integerCounts);

        CoreSolverStability.reconcileLoopDivergences(graph, anchor, divergenceContext, integerCounts);
        optimizeDampedLoopsToSteadyState(graph, integerCounts);
        CoreSolverStability.applyDivergenceWarnings(graph, divergenceContext);
        postSolveEvent(graph);

        return new Result(
                graph.getNodes().size(),
                Collections.unmodifiableSet(divergenceContext.getDivergentNodeIds()),
                divergenceContext.isClampedBySafetyLimit()
        );
    }

    private static boolean applyLinearCountsAndCheckClamping(
            CoreModelGraph graph,
            Map<String, Double> machineCounts,
            CoreSolverStability.DivergenceContext divergenceContext
    ) {
        boolean hasClamp = false;
        for (Map.Entry<String, Double> entry : machineCounts.entrySet()) {
            CoreModelNode n = graph.findNodeById(entry.getKey());
            if (n == null) continue;
            double count = entry.getValue();
            if (count >= MAX_AUTO_RATIO_MACHINE_COUNT - 1e-4) {
                hasClamp = true;
                recordClampDivergence(n, divergenceContext);
                count = MAX_AUTO_RATIO_MACHINE_COUNT;
            }
            n.setMachineCount(count);
        }
        return hasClamp;
    }

    private static void recordClampDivergence(CoreModelNode node, CoreSolverStability.DivergenceContext divergenceContext) {
        if (CoreSolverStability.isMicroYieldProducer(node)) {
            divergenceContext.recordMicroYieldClamp(node.getId());
        } else {
            divergenceContext.recordSafetyClamp(node.getId());
        }
    }

    public static void solveUpstreamPassRestricted(CoreModelGraph graph, CoreModelNode anchor, Map<String, Double> countsMap, Set<String> allowedUpstreamNodes, boolean integerCounts) {
        solveUpstreamPassRestricted(graph, anchor, countsMap, allowedUpstreamNodes, null, integerCounts, null);
    }

    public static void solveUpstreamPassRestricted(CoreModelGraph graph, CoreModelNode anchor, Map<String, Double> countsMap, Set<String> allowedUpstreamNodes, Set<String> downstreamNodes, boolean integerCounts) {
        solveUpstreamPassRestricted(graph, anchor, countsMap, allowedUpstreamNodes, downstreamNodes, integerCounts, null);
    }

    public static void solveUpstreamPassRestricted(
            CoreModelGraph graph,
            CoreModelNode anchor,
            Map<String, Double> countsMap,
            Set<String> allowedUpstreamNodes,
            Set<String> downstreamNodes,
            boolean integerCounts,
            CoreSolverStability.DivergenceContext divergenceContext
    ) {
        Queue<CoreModelNode> upQueue = new ArrayDeque<>();
        seedQueueWithNodeAndCompoundSiblings(graph, anchor, upQueue);
        if (downstreamNodes != null) {
            for (String downId : downstreamNodes) {
                CoreModelNode dn = graph.findNodeById(downId);
                if (dn != null && (!dn.isReroute() || (dn.isFixedDrain() && dn.getExternalDrainRate() > 0.0))) {
                    upQueue.add(dn);
                }
            }
        }

        int maxUpstreamIterations = Math.max(50, graph.getNodes().size() * 5);
        int upIterations = 0;
        Map<String, Integer> upVisitCounts = new HashMap<>();

        while (!upQueue.isEmpty() && upIterations < maxUpstreamIterations) {
            upIterations++;
            CoreModelNode consumer = upQueue.poll();
            if (consumer == null) continue;

            int inputCount = consumer.isReroute() ? 1 : consumer.getInputs().size();
            for (int inIdx = 0; inIdx < inputCount; inIdx++) {
                List<CoreModelGraph.ConnectionEdge> inEdges = Traverser.findPortIncomingEdges(graph, consumer.getId(), inIdx);
                if (inEdges.isEmpty()) continue;

                for (CoreModelGraph.ConnectionEdge edge : inEdges) {
                    processUpstreamEdge(graph, edge, anchor, countsMap, allowedUpstreamNodes, integerCounts, upVisitCounts, upQueue, divergenceContext);
                }
            }
        }
    }

    private static void seedQueueWithNodeAndCompoundSiblings(CoreModelGraph graph, CoreModelNode node, Queue<CoreModelNode> queue) {
        if (node == null) return;
        queue.add(node);
        if (!node.isCompoundNode() || graph == null) return;
        for (CoreModelNode sibling : graph.findCompoundSiblingNodes(node.getCompoundGroupId())) {
            if (!sibling.getId().equals(node.getId())) {
                queue.add(sibling);
            }
        }
    }

    private static void processUpstreamEdge(
            CoreModelGraph graph,
            CoreModelGraph.ConnectionEdge edge,
            CoreModelNode anchor,
            Map<String, Double> countsMap,
            Set<String> allowedUpstreamNodes,
            boolean integerCounts,
            Map<String, Integer> upVisitCounts,
            Queue<CoreModelNode> upQueue,
            CoreSolverStability.DivergenceContext divergenceContext
    ) {
        CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
        if (producer == null) return;

        if (producer.isReroute()) {
            upQueue.add(producer);
            return;
        }

        if (isSameNodeOrCompoundGroup(anchor, producer)) return;
        if (allowedUpstreamNodes != null && !allowedUpstreamNodes.contains(producer.getId())) return;

        if (edge.outputIndex() >= 0 && edge.outputIndex() < producer.getOutputs().size()) {
            scaleUpstreamProducerNode(graph, producer, edge.outputIndex(), countsMap, integerCounts, upVisitCounts, upQueue, divergenceContext);
        }
    }

    private static boolean isSameNodeOrCompoundGroup(CoreModelNode a, CoreModelNode b) {
        if (a == null || b == null) return false;
        if (a.getId().equals(b.getId())) return true;
        return a.isCompoundNode() && b.isCompoundNode() && a.getCompoundGroupId().equals(b.getCompoundGroupId());
    }

    private static void scaleUpstreamProducerNode(
            CoreModelGraph graph,
            CoreModelNode producer,
            int outputIndex,
            Map<String, Double> countsMap,
            boolean integerCounts,
            Map<String, Integer> upVisitCounts,
            Queue<CoreModelNode> upQueue,
            CoreSolverStability.DivergenceContext divergenceContext
    ) {
        CoreModelRecipe.Stack outStack = producer.getOutputs().get(outputIndex);
        double singleRate = producer.calculateSingleMachineOutputRate(outStack);
        if (singleRate <= 0.0001) return;

        double totalPortDemand = calculateTotalConnectedPortDemand(graph, producer, outputIndex, countsMap);
        double neededCount = quantizeMachineCount(graph, producer, totalPortDemand / singleRate, CoreSolverLinear.Matrix.CountRoundingMode.CEIL, integerCounts);

        if (neededCount >= MAX_AUTO_RATIO_MACHINE_COUNT - 1e-4 && divergenceContext != null) {
            if (CoreSolverStability.isMicroYieldProducer(producer)) {
                divergenceContext.recordMicroYieldClamp(producer.getId());
            } else {
                divergenceContext.recordSafetyClamp(producer.getId());
            }
        }
        neededCount = Math.min(MAX_AUTO_RATIO_MACHINE_COUNT, neededCount);

        double prevCount = countsMap.getOrDefault(producer.getId(), 0.0);
        int visits = upVisitCounts.getOrDefault(producer.getId(), 0);

        if (neededCount > prevCount + 0.0001 && visits < 3) {
            applyCountAndEnqueueWithSiblings(graph, producer, neededCount, visits + 1, countsMap, upVisitCounts, upQueue);
        }
    }

    private static void applyCountAndEnqueueWithSiblings(
            CoreModelGraph graph,
            CoreModelNode node,
            double count,
            int nextVisitCount,
            Map<String, Double> countsMap,
            Map<String, Integer> visitCounts,
            Queue<CoreModelNode> queue
    ) {
        countsMap.put(node.getId(), count);
        node.setMachineCount(count);
        visitCounts.put(node.getId(), nextVisitCount);
        queue.add(node);
        if (!node.isCompoundNode() || graph == null) return;
        for (CoreModelNode sibling : graph.findCompoundSiblingNodes(node.getCompoundGroupId())) {
            if (sibling.getId().equals(node.getId())) continue;
            countsMap.put(sibling.getId(), count);
            sibling.setMachineCount(count);
            visitCounts.put(sibling.getId(), nextVisitCount);
            queue.add(sibling);
        }
    }

    public static double calculateTotalConnectedPortDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex) {
        return Traverser.calculateTotalConnectedPortDemand(graph, producer, outputIndex);
    }

    public static double calculateTotalConnectedPortDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex, Map<String, Double> countsMap) {
        return Traverser.calculateTotalConnectedPortDemand(graph, producer, outputIndex, countsMap);
    }

    public static double calculateTotalConnectedPortEffectiveDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex) {
        return Traverser.calculateTotalConnectedPortDemand(graph, producer, outputIndex, null, true);
    }

    public static double calculateEffectiveIncomingSupply(CoreModelGraph graph, CoreModelNode consumer, int inIdx, Map<String, Double> countsMap) {
        return Traverser.calculateEffectiveIncomingSupply(graph, consumer, inIdx, countsMap);
    }

    public static double calculateEffectiveIncomingSupply(CoreModelGraph graph, CoreModelNode consumer, int inIdx, Map<String, Double> countsMap, boolean demandProportional) {
        return Traverser.calculateEffectiveIncomingSupply(graph, consumer, inIdx, countsMap, demandProportional);
    }

    public static boolean isPortDrivenByDownstreamChain(CoreModelGraph graph, String consumerId, int inIdx, String anchorId, Map<String, Double> countsMap) {
        return Traverser.isPortDrivenByDownstreamChain(graph, consumerId, inIdx, anchorId, countsMap);
    }

    public static void solveDownstreamPassRestricted(CoreModelGraph graph, CoreModelNode anchor, Map<String, Double> countsMap, Set<String> allowedDownstreamNodes, boolean integerCounts) {
        Queue<CoreModelNode> downQueue = new ArrayDeque<>();
        seedQueueWithNodeAndCompoundSiblings(graph, anchor, downQueue);

        int maxDownstreamIterations = Math.max(50, graph.getNodes().size() * 5);
        int downIterations = 0;
        Map<String, Integer> downVisitCounts = new HashMap<>();

        while (!downQueue.isEmpty() && downIterations < maxDownstreamIterations) {
            downIterations++;
            CoreModelNode producer = downQueue.poll();
            if (producer == null) continue;

            Set<CoreModelNode> nextConsumers = findEligibleDownstreamConsumers(graph, producer, anchor, allowedDownstreamNodes);
            for (CoreModelNode consumer : nextConsumers) {
                processDownstreamConsumer(graph, consumer, anchor, countsMap, integerCounts, downVisitCounts, downQueue);
            }
        }
    }

    private static Set<CoreModelNode> findEligibleDownstreamConsumers(CoreModelGraph graph, CoreModelNode producer, CoreModelNode anchor, Set<String> allowedDownstreamNodes) {
        Set<CoreModelNode> nextConsumers = new LinkedHashSet<>();
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.fromNodeId().equals(producer.getId())) continue;
            CoreModelNode consumer = graph.findNodeById(edge.toNodeId());
            if (consumer == null || isSameNodeOrCompoundGroup(anchor, consumer)) continue;
            if (consumer.isReroute() || allowedDownstreamNodes.contains(consumer.getId())) {
                nextConsumers.add(consumer);
            }
        }
        return nextConsumers;
    }

    private static void processDownstreamConsumer(
            CoreModelGraph graph,
            CoreModelNode consumer,
            CoreModelNode anchor,
            Map<String, Double> countsMap,
            boolean integerCounts,
            Map<String, Integer> downVisitCounts,
            Queue<CoreModelNode> downQueue
    ) {
        if (consumer.isReroute()) {
            downQueue.add(consumer);
            return;
        }

        double requiredConsumerCount = calculateRequiredDownstreamConsumerCount(graph, consumer, anchor, countsMap);
        if (requiredConsumerCount <= 0.0001) return;

        double finalConsumerCount = quantizeMachineCount(graph, consumer, requiredConsumerCount, CoreSolverLinear.Matrix.CountRoundingMode.CEIL, integerCounts);
        int v = downVisitCounts.getOrDefault(consumer.getId(), 0);
        if (v < 3) {
            applyCountAndEnqueueWithSiblings(graph, consumer, finalConsumerCount, v + 1, countsMap, downVisitCounts, downQueue);
        } else {
            countsMap.put(consumer.getId(), finalConsumerCount);
            consumer.setMachineCount(finalConsumerCount);
        }
    }

    private static double calculateRequiredDownstreamConsumerCount(CoreModelGraph graph, CoreModelNode consumer, CoreModelNode anchor, Map<String, Double> countsMap) {
        double requiredConsumerCount = 0.0;
        boolean hasDownstreamDrivingInput = false;

        for (int inIdx = 0; inIdx < consumer.getInputs().size(); inIdx++) {
            if (!isPortDrivenByDownstreamChain(graph, consumer.getId(), inIdx, anchor.getId(), countsMap)) {
                continue;
            }

            CoreModelRecipe.Stack inStack = consumer.getInputs().get(inIdx);
            double singleInRate = consumer.calculateSingleMachineInputRate(inStack);
            if (singleInRate <= 0.0001) continue;

            double totalIncomingSupply = calculateEffectiveIncomingSupply(graph, consumer, inIdx, countsMap);
            if (totalIncomingSupply > 0.0001) {
                hasDownstreamDrivingInput = true;
                double portConsumerCount = totalIncomingSupply / singleInRate;
                requiredConsumerCount = Math.max(requiredConsumerCount, portConsumerCount);
            }
        }

        return hasDownstreamDrivingInput ? requiredConsumerCount : 0.0;
    }

    public static void resolveBottlenecksPass(CoreModelGraph graph, CoreModelNode anchor, Set<String> upstreamNodes, Set<String> downstreamNodes, boolean integerCounts) {
        Bottlenecks.resolveBottlenecksPass(graph, anchor, upstreamNodes, downstreamNodes, integerCounts, null);
    }

    public static void resolveBottlenecksPass(
            CoreModelGraph graph,
            CoreModelNode anchor,
            Set<String> upstreamNodes,
            Set<String> downstreamNodes,
            boolean integerCounts,
            CoreSolverStability.DivergenceContext divergenceContext
    ) {
        Bottlenecks.resolveBottlenecksPass(graph, anchor, upstreamNodes, downstreamNodes, integerCounts, divergenceContext);
    }

    public static Set<String> findCyclicNodeIds(CoreModelGraph graph, CoreSolverEdges.CachedEdgeIndex edgeIndex) {
        return Bottlenecks.findCyclicNodeIds(graph, edgeIndex);
    }

    private static void postPreSolveEvent(CoreModelGraph graph) {
        try {
            MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Graph.PreSolve(graph));
        } catch (Throwable ignored) {}
    }

    private static void postSolveEvent(CoreModelGraph graph) {
        try {
            MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Graph.PostSolve(graph));
        } catch (Throwable ignored) {}
    }

    private static void optimizeDampedLoopsToSteadyState(CoreModelGraph graph, boolean integerCounts) {
        if (graph == null || graph.getNodes().isEmpty()) return;
        List<CoreSolverEfficiency.PrecomputedDampedLoopMeta> dampedMetas =
                CoreSolverEfficiency.precomputeDampedLoopMetas(graph, null);
        if (dampedMetas.isEmpty()) return;

        Set<String> processedSccs = new java.util.HashSet<>();
        for (CoreSolverEfficiency.PrecomputedDampedLoopMeta meta : dampedMetas) {
            String sccKey = meta.scc().toString();
            if (!processedSccs.add(sccKey)) continue;

            double targetEff = meta.computeSteadyStateEfficiency(graph, null, null);
            if (targetEff <= 0.0001 || targetEff >= 0.9999) continue;

            scaleSccNodesToSteadyState(graph, meta.scc(), targetEff, integerCounts);
        }
    }

    private static void scaleSccNodesToSteadyState(CoreModelGraph graph, Set<String> scc, double targetEff, boolean integerCounts) {
        for (String nodeId : scc) {
            CoreModelNode n = graph.findNodeById(nodeId);
            if (n == null || n.isReroute() || n.isBaseNode()) continue;
            double scaledCount = n.getMachineCount() * targetEff;
            double newCount = integerCounts
                    ? quantizeMachineCount(graph, n, scaledCount, CoreSolverLinear.Matrix.CountRoundingMode.CEIL, true)
                    : Math.max(0.0001, Math.round(scaledCount * 10000.0) / 10000.0);
            n.setMachineCount(newCount);
        }
    }

    /**
     * Identifies and scales bottleneck producer nodes in flow graphs to satisfy consumer demands.
     */
    public static final class Bottlenecks {

        public static final double MAX_SINGLE_SCALE_RATIO = 100.0;
        public static final double MAX_AUTO_RATIO_MACHINE_COUNT = 100_000.0;

        private Bottlenecks() {}

        public static void resolveBottlenecksPass(
                CoreModelGraph graph,
                CoreModelNode anchor,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                boolean integerCounts,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            CoreSolverEdges.CachedEdgeIndex edgeIndex = CoreSolverEdges.buildEdgeIndex(graph);
            Set<String> cyclicNodes = findCyclicNodeIds(graph, edgeIndex);

            int maxPasses = 10;
            for (int pass = 0; pass < maxPasses; pass++) {
                boolean changed = resolveGraphBottlenecks(graph, anchor, upstreamNodes, downstreamNodes, cyclicNodes, integerCounts, divergenceContext);
                if (!changed) {
                    break;
                }
            }
            if (divergenceContext != null) {
                CoreSolverStability.checkUnresolvedLoopBottlenecks(graph, anchor, upstreamNodes, downstreamNodes, cyclicNodes, divergenceContext);
            }
        }

        private static boolean resolveGraphBottlenecks(
                CoreModelGraph graph,
                CoreModelNode anchor,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                Set<String> cyclicNodes,
                boolean integerCounts,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            boolean changed = false;
            for (CoreModelNode consumer : graph.getNodes()) {
                if (resolveConsumerBottlenecks(graph, consumer, anchor, upstreamNodes, downstreamNodes, cyclicNodes, integerCounts, divergenceContext)) {
                    changed = true;
                }
            }
            return changed;
        }

        private static boolean resolveConsumerBottlenecks(
                CoreModelGraph graph,
                CoreModelNode consumer,
                CoreModelNode anchor,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                Set<String> cyclicNodes,
                boolean integerCounts,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            if (!CoreSolverStability.isEligibleBottleneckConsumer(consumer, anchor, upstreamNodes, downstreamNodes)) {
                return false;
            }
            boolean changed = false;
            int inputCount = consumer.isReroute() ? 1 : consumer.getInputs().size();
            for (int inIdx = 0; inIdx < inputCount; inIdx++) {
                if (resolvePortBottleneck(graph, consumer, inIdx, anchor, upstreamNodes, downstreamNodes, cyclicNodes, integerCounts, divergenceContext)) {
                    changed = true;
                }
            }
            return changed;
        }

        private static boolean resolvePortBottleneck(
                CoreModelGraph graph,
                CoreModelNode consumer,
                int inIdx,
                CoreModelNode anchor,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                Set<String> cyclicNodes,
                boolean integerCounts,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            if (!CoreSolverStability.hasIncomingConnection(graph, consumer.getId(), inIdx)) {
                return false;
            }

            double singleInRate = CoreSolverStability.getConsumerPortInputRate(consumer, inIdx);
            double requiredDemand = CoreSolverStability.getConsumerPortDemand(consumer, inIdx);
            if (requiredDemand <= 1e-5) {
                return false;
            }

            double incomingSupply = Traverser.calculateEffectiveIncomingSupply(graph, consumer, inIdx, null, true);
            if (incomingSupply >= requiredDemand - 1e-4) {
                return false;
            }

            Set<CoreModelNode> skippedCyclicProducers = new LinkedHashSet<>();
            List<CoreModelNode> validProducers = CoreSolverStability.findBottleneckProducers(graph, consumer, inIdx, anchor, downstreamNodes, cyclicNodes, skippedCyclicProducers);
            if (validProducers.isEmpty()) {
                if (!skippedCyclicProducers.isEmpty() && divergenceContext != null) {
                    if (!CoreSolverStability.isIntegerRoundingDeficit(consumer, singleInRate, incomingSupply, requiredDemand)) {
                        divergenceContext.recordSuppressedRecirculation(consumer.getId(), skippedCyclicProducers);
                    }
                }
                return false;
            }

            double scaleRatio = (incomingSupply > 1e-6)
                    ? Math.min(MAX_SINGLE_SCALE_RATIO, requiredDemand / incomingSupply)
                    : 2.0;

            return applyBottleneckScaling(graph, validProducers, scaleRatio, anchor, upstreamNodes, downstreamNodes, cyclicNodes, integerCounts, divergenceContext);
        }

        private static boolean applyBottleneckScaling(
                CoreModelGraph graph,
                List<CoreModelNode> validProducers,
                double scaleRatio,
                CoreModelNode anchor,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                Set<String> cyclicNodes,
                boolean integerCounts,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            boolean changed = false;
            for (CoreModelNode p : validProducers) {
                double currentCount = p.getMachineCount();
                double rawScaled = currentCount * scaleRatio;
                if (rawScaled >= MAX_AUTO_RATIO_MACHINE_COUNT - 1e-4 && divergenceContext != null) {
                    if (CoreSolverStability.isMicroYieldProducer(p)) {
                        divergenceContext.recordMicroYieldClamp(p.getId());
                    } else {
                        divergenceContext.recordSafetyClamp(p.getId());
                    }
                }
                double targetCount = Math.min(MAX_AUTO_RATIO_MACHINE_COUNT, rawScaled);
                double newCount = CoreSolverBalance.quantizeMachineCount(graph, p, targetCount, CoreSolverLinear.Matrix.CountRoundingMode.CEIL, integerCounts);

                if (newCount <= currentCount + 1e-4) continue;

                p.setMachineCount(newCount);
                if (p.isCompoundNode()) {
                    graph.syncCompoundParameters(p);
                }
                changed = true;

                propagateBottleneckUpstream(graph, p, newCount, anchor, upstreamNodes, downstreamNodes, cyclicNodes, integerCounts, divergenceContext);
            }
            return changed;
        }

        private static void propagateBottleneckUpstream(
                CoreModelGraph graph,
                CoreModelNode p,
                double newCount,
                CoreModelNode anchor,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                Set<String> cyclicNodes,
                boolean integerCounts,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            Map<String, Double> upCounts = new HashMap<>();
            upCounts.put(p.getId(), newCount);
            CoreSolverBalance.solveUpstreamPassRestricted(graph, p, upCounts, upstreamNodes, downstreamNodes, integerCounts, divergenceContext);
            for (Map.Entry<String, Double> e : upCounts.entrySet()) {
                CoreModelNode un = graph.findNodeById(e.getKey());
                if (un == null || un.getId().equals(anchor.getId())) continue;
                if (downstreamNodes != null && downstreamNodes.contains(un.getId())) continue;
                if (cyclicNodes != null && cyclicNodes.contains(un.getId())) continue;
                if (e.getValue() >= MAX_AUTO_RATIO_MACHINE_COUNT - 1e-4 && divergenceContext != null) {
                    if (CoreSolverStability.isMicroYieldProducer(un)) {
                        divergenceContext.recordMicroYieldClamp(un.getId());
                    } else {
                        divergenceContext.recordSafetyClamp(un.getId());
                    }
                }
                un.setMachineCount(Math.min(MAX_AUTO_RATIO_MACHINE_COUNT, e.getValue()));
                if (un.isCompoundNode()) {
                    graph.syncCompoundParameters(un);
                }
            }
        }

        public static Set<String> findCyclicNodeIds(CoreModelGraph graph, CoreSolverEdges.CachedEdgeIndex edgeIndex) {
            Set<String> cyclicNodes = new HashSet<>();
            List<Set<String>> sccs = CoreSolverStability.findStronglyConnectedComponents(graph, edgeIndex);
            for (Set<String> scc : sccs) {
                if (scc.size() > 1 || CoreSolverStability.hasSelfLoop(graph, scc, edgeIndex)) {
                    cyclicNodes.addAll(scc);
                }
            }
            return cyclicNodes;
        }
    }

    /**
     * Traverses flow graph connections to compute port demands and effective incoming supplies.
     */
    public static final class Traverser {

        private Traverser() {}

        private record DemandHop(String nodeId, int outputIndex, double weight) {}
        private record SupplyHop(String nodeId, int inIdx, double weight) {}

        public static List<CoreModelGraph.ConnectionEdge> findPortIncomingEdges(CoreModelGraph graph, String consumerId, int inIdx) {
            List<CoreModelGraph.ConnectionEdge> inEdges = new ArrayList<>();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.toNodeId().equals(consumerId) && edge.inputIndex() == inIdx) {
                    inEdges.add(edge);
                }
            }
            return inEdges;
        }

        public static double calculateTotalConnectedPortDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex) {
            return calculateTotalConnectedPortDemand(graph, producer, outputIndex, null, false);
        }

        public static double calculateTotalConnectedPortDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex, Map<String, Double> countsMap) {
            return calculateTotalConnectedPortDemand(graph, producer, outputIndex, countsMap, false);
        }

        public static double calculateTotalConnectedPortDemand(
                CoreModelGraph graph,
                CoreModelNode producer,
                int outputIndex,
                Map<String, Double> countsMap,
                boolean effective
        ) {
            if (producer == null || producer.isVoidSink() || outputIndex < 0) return 0.0;

            Queue<DemandHop> queue = new ArrayDeque<>();
            Set<String> visited = new HashSet<>();

            queue.add(new DemandHop(producer.getId(), outputIndex, 1.0));
            visited.add(producer.getId() + ":" + outputIndex);

            double totalPortDemand = 0.0;

            while (!queue.isEmpty()) {
                DemandHop hop = queue.poll();
                for (CoreModelGraph.ConnectionEdge outEdge : graph.getConnections()) {
                    if (!outEdge.fromNodeId().equals(hop.nodeId) || outEdge.outputIndex() != hop.outputIndex) {
                        continue;
                    }
                    CoreModelNode cNode = graph.findNodeById(outEdge.toNodeId());
                    if (cNode == null) continue;

                    if (cNode.isReroute()) {
                        totalPortDemand += computeRerouteDrainDemand(cNode, hop);
                        processRerouteDemandHop(graph, cNode, hop, countsMap, effective, queue, visited);
                    } else if (outEdge.inputIndex() >= 0 && outEdge.inputIndex() < cNode.getInputs().size()) {
                        totalPortDemand += computeDirectPortDemand(graph, cNode, outEdge, hop, countsMap, effective);
                    }
                }
            }
            return totalPortDemand;
        }

        private static double computeRerouteDrainDemand(CoreModelNode node, DemandHop hop) {
            double demand = 0.0;
            if (node.isFixedDrain() && node.getExternalDrainRate() > 0.0) {
                demand += node.getExternalDrainRate();
            }
            if (node.getAllocatedExportRate() > 0.0) {
                demand += node.getAllocatedExportRate();
            }
            return demand * hop.weight;
        }

        private static void processRerouteDemandHop(
                CoreModelGraph graph,
                CoreModelNode cNode,
                DemandHop hop,
                Map<String, Double> countsMap,
                boolean effective,
                Queue<DemandHop> queue,
                Set<String> visited
        ) {
            if (cNode.isInfiniteSupply() || cNode.isVoidSink()) {
                return;
            }
            if (!visited.add(cNode.getId() + ":0")) {
                return;
            }
            int inDegree = countPortInDegree(graph, cNode.getId(), 0);
            double nextWeight = hop.weight / Math.max(1, inDegree);
            if (cNode.isExternalSupply() && cNode.getExternalSupplyRate() > 0.0) {
                double downstreamDemand = calculateTotalConnectedPortDemand(graph, cNode, 0, countsMap, effective);
                double netDemand = Math.max(0.0, downstreamDemand - cNode.getExternalSupplyRate());
                double factor = downstreamDemand > 0.0001 ? Math.min(1.0, netDemand / downstreamDemand) : 0.0;
                nextWeight *= factor;
            }
            if (nextWeight > 0.00001) {
                queue.add(new DemandHop(cNode.getId(), 0, nextWeight));
            }
        }

        private static double computeDirectPortDemand(
                CoreModelGraph graph,
                CoreModelNode cNode,
                CoreModelGraph.ConnectionEdge outEdge,
                DemandHop hop,
                Map<String, Double> countsMap,
                boolean effective
        ) {
            double cReq;
            if (effective) {
                cReq = cNode.getInputSlotRate(outEdge.inputIndex(), true);
            } else {
                double cCount = countsMap != null ? countsMap.getOrDefault(cNode.getId(), cNode.getMachineCount()) : cNode.getMachineCount();
                CoreModelRecipe.Stack inStack = cNode.getInputs().get(outEdge.inputIndex());
                double singleInRate = cNode.calculateSingleMachineInputRate(inStack);
                cReq = singleInRate * cCount;
            }
            if (outEdge.hasFixedLimit()) {
                cReq = Math.min(cReq, outEdge.fixedFlowLimit());
            }

            int inDegree = countPortInDegree(graph, cNode.getId(), outEdge.inputIndex());
            return (cReq * hop.weight) / Math.max(1, inDegree);
        }

        public static int countPortInDegree(CoreModelGraph graph, String consumerId, int inputIndex) {
            int inDegree = 0;
            for (CoreModelGraph.ConnectionEdge inEdge : graph.getConnections()) {
                if (inEdge.toNodeId().equals(consumerId) && inEdge.inputIndex() == inputIndex) {
                    inDegree++;
                }
            }
            return inDegree;
        }

        public static int countPortOutDegree(CoreModelGraph graph, String producerId, int outputIndex) {
            int outDegree = 0;
            for (CoreModelGraph.ConnectionEdge outEdge : graph.getConnections()) {
                if (outEdge.fromNodeId().equals(producerId) && outEdge.outputIndex() == outputIndex) {
                    outDegree++;
                }
            }
            return outDegree;
        }

        public static double calculateEffectiveIncomingSupply(CoreModelGraph graph, CoreModelNode consumer, int inIdx, Map<String, Double> countsMap) {
            return calculateEffectiveIncomingSupply(graph, consumer, inIdx, countsMap, false);
        }

        public static double calculateEffectiveIncomingSupply(CoreModelGraph graph, CoreModelNode consumer, int inIdx, Map<String, Double> countsMap, boolean demandProportional) {
            if (consumer == null || inIdx < 0) return 0.0;

            Queue<SupplyHop> queue = new ArrayDeque<>();
            Set<String> visited = new HashSet<>();

            queue.add(new SupplyHop(consumer.getId(), inIdx, 1.0));
            visited.add(consumer.getId() + ":" + inIdx);

            double totalIncomingSupply = 0.0;

            while (!queue.isEmpty()) {
                SupplyHop hop = queue.poll();
                for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    if (!edge.toNodeId().equals(hop.nodeId) || edge.inputIndex() != hop.inIdx) {
                        continue;
                    }
                    CoreModelNode p = graph.findNodeById(edge.fromNodeId());
                    if (p == null) continue;

                    if (p.isReroute()) {
                        totalIncomingSupply += computeRerouteExternalSupply(graph, p, edge.outputIndex(), hop.weight);
                        processRerouteHop(graph, p, hop, demandProportional, visited, queue);
                    } else if (edge.outputIndex() >= 0 && edge.outputIndex() < p.getOutputs().size()) {
                        totalIncomingSupply += computeProducerIncomingSupply(graph, p, edge, consumer, inIdx, hop.weight, countsMap, demandProportional);
                    }
                }
            }
            return totalIncomingSupply;
        }

        private static double computeRerouteExternalSupply(CoreModelGraph graph, CoreModelNode p, int outputIndex, double weight) {
            if (!p.isExternalSupply() || p.getExternalSupplyRate() <= 0.0) return 0.0;
            int outDegree = countPortOutDegree(graph, p.getId(), outputIndex);
            return (p.getExternalSupplyRate() * weight) / Math.max(1, outDegree);
        }

        private static void processRerouteHop(
                CoreModelGraph graph,
                CoreModelNode p,
                SupplyHop hop,
                boolean demandProportional,
                Set<String> visited,
                Queue<SupplyHop> queue
        ) {
            int outDegree = countPortOutDegree(graph, p.getId(), 0);
            double nextWeight = hop.weight / Math.max(1, outDegree);

            if (visited.add(p.getId() + ":0")) {
                queue.add(new SupplyHop(p.getId(), 0, nextWeight));
            }
        }

        private static double getEffectiveConsumerPortDemand(CoreModelNode consumer, int inIdx, Map<String, Double> countsMap) {
            if (consumer == null) return 0.0;
            if (consumer.isReroute()) {
                return consumer.isFixedDrain() ? consumer.getExternalDrainRate() : 0.0;
            }
            if (inIdx < 0 || inIdx >= consumer.getInputs().size()) return 0.0;
            CoreModelRecipe.Stack inStack = consumer.getInputs().get(inIdx);
            double cC = countsMap != null ? countsMap.getOrDefault(consumer.getId(), consumer.getMachineCount()) : consumer.getMachineCount();
            return consumer.calculateSingleMachineInputRate(inStack) * cC;
        }

        private static double computeProducerIncomingSupply(
                CoreModelGraph graph,
                CoreModelNode p,
                CoreModelGraph.ConnectionEdge edge,
                CoreModelNode consumer,
                int inIdx,
                double weight,
                Map<String, Double> countsMap,
                boolean demandProportional
        ) {
            double pC = countsMap != null ? countsMap.getOrDefault(p.getId(), p.getMachineCount()) : p.getMachineCount();
            CoreModelRecipe.Stack outStack = p.getOutputs().get(edge.outputIndex());
            double pRate = p.calculateSingleMachineOutputRate(outStack) * pC;

            if (demandProportional) {
                double consumerDemand = getEffectiveConsumerPortDemand(consumer, inIdx, countsMap);
                double totalPortDemand = calculateTotalConnectedPortDemand(graph, p, edge.outputIndex(), countsMap);

                if (totalPortDemand > 0.0001 && consumerDemand > 0.0001) {
                    double allocated = (totalPortDemand <= pRate + 0.0001)
                            ? consumerDemand
                            : (pRate * (consumerDemand / totalPortDemand));
                    return allocated * weight;
                }
            }

            int outDegree = countPortOutDegree(graph, p.getId(), edge.outputIndex());
            return (pRate * weight) / Math.max(1, outDegree);
        }

        public static boolean isPortDrivenByDownstreamChain(CoreModelGraph graph, String consumerId, int inIdx, String anchorId, Map<String, Double> countsMap) {
            Set<CoreModelNode> feeders = new HashSet<>();
            CoreSolverTopology.collectFeedingProducers(graph, consumerId, inIdx, feeders);
            Set<String> anchorGroupIds = CoreSolverTopology.collectCompoundGroupIds(graph, anchorId);
            for (CoreModelNode feeder : feeders) {
                if (anchorGroupIds.contains(feeder.getId()) || countsMap.containsKey(feeder.getId())) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Quantization and scaling policy for Auto Ratio algorithms.
     */
    public enum Mode {
        FRACTIONAL,
        INTEGER_CEIL,
        HARMONIZED
    }

    /**
     * Executes iterative relaxation passes and cycle divergence checks for flow graphs.
     */
    public static final class Relaxation {

        private Relaxation() {}

        public static void executeRelaxationPasses(
                CoreModelGraph graph,
                CoreModelNode anchor,
                double targetAnchorCount,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                Set<String> cyclicNodes,
                boolean integerCounts,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            boolean isEligible = isAnchorCycleRelaxationEligible(graph, anchor, downstreamNodes, upstreamNodes, cyclicNodes, divergenceContext);
            int maxPasses = isEligible ? Math.max(25, (cyclicNodes != null ? cyclicNodes.size() : 5) * 4) : 1;
            double prevDelta = Double.MAX_VALUE;
            int compoundingExplosionCount = 0;

            for (int pass = 0; pass < maxPasses; pass++) {
                Map<String, Double> countsBeforePass = captureNodeCounts(graph);

                executeSingleRelaxationPass(graph, anchor, targetAnchorCount, upstreamNodes, downstreamNodes, integerCounts, divergenceContext);

                if (!isEligible || (divergenceContext != null && divergenceContext.isClampedBySafetyLimit())) {
                    break;
                }

                double currentDelta = computeMaxDelta(graph, countsBeforePass);
                if (currentDelta < 1e-4) {
                    break;
                }

                if (isDeltaExploding(currentDelta, prevDelta)) {
                    compoundingExplosionCount++;
                    if (compoundingExplosionCount >= 3) {
                        recordExpandingDivergence(graph, cyclicNodes, divergenceContext);
                        break;
                    }
                } else {
                    compoundingExplosionCount = 0;
                }

                prevDelta = currentDelta;
            }
        }

        private static boolean isAnchorCycleRelaxationEligible(
                CoreModelGraph graph,
                CoreModelNode anchor,
                Set<String> downstreamNodes,
                Set<String> upstreamNodes,
                Set<String> cyclicNodes,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            if (cyclicNodes == null || cyclicNodes.isEmpty()) {
                return false;
            }
            if (cyclicNodes.contains(anchor.getId())) {
                return true;
            }
            if (hasBalancedCycleNode(upstreamNodes, cyclicNodes, divergenceContext)) {
                return true;
            }
            if (hasBalancedCycleNode(downstreamNodes, cyclicNodes, divergenceContext)) {
                return true;
            }
            return hasCrossCouplingCycle(graph, anchor, downstreamNodes, upstreamNodes);
        }

        private static boolean hasBalancedCycleNode(
                Set<String> nodeIds,
                Set<String> cyclicNodes,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            if (nodeIds == null || cyclicNodes == null) return false;
            for (String id : nodeIds) {
                if (!cyclicNodes.contains(id)) continue;
                if (divergenceContext != null && divergenceContext.getDivergentNodeIds().contains(id)) continue;
                return true;
            }
            return false;
        }

        private static boolean hasCrossCouplingCycle(
                CoreModelGraph graph,
                CoreModelNode anchor,
                Set<String> downstreamNodes,
                Set<String> upstreamNodes
        ) {
            if (downstreamNodes == null || downstreamNodes.isEmpty()) {
                return false;
            }
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (downstreamNodes.contains(edge.fromNodeId())) {
                    String toId = edge.toNodeId();
                    if (toId.equals(anchor.getId()) || (upstreamNodes != null && upstreamNodes.contains(toId))) {
                        return true;
                    }
                }
            }
            return false;
        }

        private static void executeSingleRelaxationPass(
                CoreModelGraph graph,
                CoreModelNode anchor,
                double targetAnchorCount,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                boolean integerCounts,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            Map<String, Double> countsMap = new HashMap<>();
            for (String anchorGroupId : CoreSolverTopology.collectCompoundGroupIds(graph, anchor.getId())) {
                countsMap.put(anchorGroupId, targetAnchorCount);
            }

            CoreSolverBalance.solveDownstreamPassRestricted(graph, anchor, countsMap, downstreamNodes, integerCounts);
            applyCalculatedCounts(graph, countsMap, downstreamNodes);

            CoreSolverBalance.solveUpstreamPassRestricted(graph, anchor, countsMap, upstreamNodes, downstreamNodes, integerCounts, divergenceContext);
            applyCalculatedCounts(graph, countsMap, upstreamNodes);

            anchor.setMachineCount(targetAnchorCount);
            if (anchor.isCompoundNode()) {
                graph.syncCompoundParameters(anchor);
            }
        }

        private static void applyCalculatedCounts(CoreModelGraph graph, Map<String, Double> countsMap, Set<String> targetNodeIds) {
            if (targetNodeIds == null || countsMap == null) return;
            for (String id : targetNodeIds) {
                CoreModelNode n = graph.findNodeById(id);
                if (n != null && countsMap.containsKey(id)) {
                    n.setMachineCount(countsMap.get(id));
                }
            }
        }

        private static Map<String, Double> captureNodeCounts(CoreModelGraph graph) {
            Map<String, Double> snapshot = new HashMap<>();
            for (CoreModelNode n : graph.getNodes()) {
                snapshot.put(n.getId(), n.getMachineCount());
            }
            return snapshot;
        }

        private static double computeMaxDelta(CoreModelGraph graph, Map<String, Double> previousCounts) {
            double maxDelta = 0.0;
            for (CoreModelNode n : graph.getNodes()) {
                double prev = previousCounts.getOrDefault(n.getId(), 0.0);
                double delta = Math.abs(n.getMachineCount() - prev);
                if (delta > maxDelta) {
                    maxDelta = delta;
                }
            }
            return maxDelta;
        }

        private static boolean isDeltaExploding(double currentDelta, double prevDelta) {
            return currentDelta > 200.0 && currentDelta > prevDelta * 2.0;
        }

        private static void recordExpandingDivergence(
                CoreModelGraph graph,
                Set<String> cyclicNodes,
                CoreSolverStability.DivergenceContext divergenceContext
        ) {
            if (divergenceContext == null || cyclicNodes == null || cyclicNodes.isEmpty()) return;
            List<CoreModelNode> cyclicList = new ArrayList<>();
            for (String id : cyclicNodes) {
                CoreModelNode n = graph.findNodeById(id);
                if (n != null) cyclicList.add(n);
            }
            if (cyclicList.isEmpty()) return;
            divergenceContext.recordPositiveFeedback(cyclicList.get(0).getId(), cyclicList);
        }

        public static void normalizeNodeCounts(CoreModelGraph graph, CoreModelNode anchor, double targetAnchorCount, boolean integerCounts) {
            normalizeNodeCounts(graph, anchor, targetAnchorCount, null, null, integerCounts);
        }

        public static void normalizeNodeCounts(
                CoreModelGraph graph,
                CoreModelNode anchor,
                double targetAnchorCount,
                Set<String> downstreamNodes,
                Set<String> cyclicNodes,
                boolean integerCounts
        ) {
            for (CoreModelNode n : graph.getNodes()) {
                if (n.getId().equals(anchor.getId())) {
                    n.setMachineCount(targetAnchorCount);
                    continue;
                }
                if (n.isReroute()) {
                    n.setMachineCount(1.0);
                    continue;
                }
                n.setMachineCount(CoreSolverBalance.quantizeMachineCount(
                        graph,
                        n,
                        n.getMachineCount(),
                        CoreSolverLinear.Matrix.CountRoundingMode.CEIL,
                        integerCounts
                ));
            }
            anchor.setMachineCount(targetAnchorCount);
            if (anchor.isCompoundNode()) {
                graph.syncCompoundParameters(anchor);
            }
        }
    }

    /**
     * Immutable execution result summary of an Auto-Ratio solver pass.
     *
     * @param totalNodesUpdated Number of machine counts mutated during the pass.
     * @param divergentNodeIds Node IDs where runaway scaling was suppressed.
     * @param clampedBySafetyLimit True if any machine hit the hard safety ceiling.
     */
    public record Result(
            int totalNodesUpdated,
            Set<String> divergentNodeIds,
            boolean clampedBySafetyLimit
    ) {
        public static final Result EMPTY = new Result(0, Collections.emptySet(), false);

        public boolean hasDivergence() {
            return (divergentNodeIds != null && !divergentNodeIds.isEmpty()) || clampedBySafetyLimit;
        }
    }

    public static final class Group {

        private Group() {}

        public static int executeGroupAutoRatio(CoreModelGraph graph, CoreModelBox frame, Mode mode) {
            if (graph == null || frame == null || graph.getNodes().isEmpty()) {
                return 0;
            }

            Set<String> enclosedIds = collectOperationalNodeIds(graph, frame);
            if (enclosedIds.isEmpty() || !hasExternalConnections(graph, enclosedIds)) {
                return 0;
            }

            CoreModelGraph cloned = graph.copy();
            if (cloned == null) {
                return 0;
            }

            CoreModelNode virtualModule = CoreSolverModules.compressToVirtualModule(cloned, enclosedIds, frame.getTitle());
            if (virtualModule == null) {
                return 0;
            }

            virtualModule.setMachineCount(1.0);
            executeRatioAlgorithm(cloned, virtualModule, mode);

            int changedCount = applyCalculatedCounts(graph, cloned, enclosedIds);
            if (changedCount > 0) {
                CoreSolver.computeSummary(graph);
            }
            return changedCount;
        }

        private static Set<String> collectOperationalNodeIds(CoreModelGraph graph, CoreModelBox frame) {
            List<CoreModelNode> enclosedNodes = frame.getEnclosedNodes(graph);
            Set<String> operationalIds = new LinkedHashSet<>();
            for (CoreModelNode n : enclosedNodes) {
                if (n != null && !n.isReroute() && n.isOperational(graph)) {
                    operationalIds.add(n.getId());
                }
            }
            return operationalIds;
        }

        private static boolean hasExternalConnections(CoreModelGraph graph, Set<String> enclosedIds) {
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                boolean fromIn = enclosedIds.contains(edge.fromNodeId());
                boolean toIn = enclosedIds.contains(edge.toNodeId());
                if (fromIn != toIn) {
                    return true;
                }
            }
            return false;
        }

        private static void executeRatioAlgorithm(CoreModelGraph clonedGraph, CoreModelNode virtualModule, Mode mode) {
            Mode effectiveMode = mode != null ? mode : Mode.INTEGER_CEIL;
            switch (effectiveMode) {
                case FRACTIONAL -> CoreSolver.autoRatioFractional(clonedGraph, virtualModule);
                case HARMONIZED -> CoreSolver.autoRatioHarmonized(clonedGraph, virtualModule);
                case INTEGER_CEIL -> CoreSolver.autoRatioFromAnchor(clonedGraph, virtualModule, true);
            }
        }

        private static int applyCalculatedCounts(CoreModelGraph graph, CoreModelGraph clonedGraph, Set<String> enclosedIds) {
            int changedCount = 0;
            for (CoreModelNode n : graph.getNodes()) {
                if (enclosedIds.contains(n.getId()) || n.isReroute()) {
                    continue;
                }
                CoreModelNode clonedNode = clonedGraph.findNodeById(n.getId());
                if (clonedNode == null) {
                    continue;
                }
                double oldVal = n.getMachineCount();
                double newVal = clonedNode.getMachineCount();
                if (Math.abs(oldVal - newVal) > 1e-4) {
                    n.setMachineCount(newVal);
                    changedCount++;
                }
            }
            return changedCount;
        }
    }
}
