package com.gtceu.calcboard;

import java.util.*;

/**
 * Computes node operating efficiencies using fixed-point iterative convergence
 * and precomputed self-sustaining cycle resource balances.
 */
public final class CoreSolverEfficiency {

    private CoreSolverEfficiency() {}

    public record SelfSustainingResource(
            CoreModelRecipe.Stack.Type type,
            net.minecraft.resources.ResourceLocation id
    ) {
        public boolean matches(CoreModelRecipe.Stack stack) {
            if (stack == null) return false;
            return stack.getType() == type && Objects.equals(stack.getId(), id);
        }
    }

    public record SelfSustainingLoop(
            Set<String> nodeIds,
            SelfSustainingResource resource,
            double selfSufficiencyRatio,
            double externalFeedEfficiency
    ) {
        public boolean matches(CoreModelNode node, CoreModelRecipe.Stack stack) {
            return node != null && nodeIds.contains(node.getId()) && resource.matches(stack);
        }
    }

    public record ExternalFeedPort(
            String consumerNodeId,
            int inIdx,
            double nominalRate,
            List<CoreModelGraph.ConnectionEdge> inEdges
    ) {}

    public record PrecomputedLoopMeta(
            Set<String> scc,
            SelfSustainingResource resource,
            double selfSufficiencyRatio,
            List<ExternalFeedPort> externalFeedPorts
    ) {}

    /**
     * Analytical precomputed metadata for damped recirculation loops (ADR-044).
     * Solves infinite geometric series for steady-state supply: S_steady = S_ext / (1 - r).
     */
    public record PrecomputedDampedLoopMeta(
            Set<String> scc,
            SelfSustainingResource resource,
            double recirculationRatio,
            double nominalDemand,
            double nominalProduction,
            List<CoreModelGraph.ConnectionEdge> externalEdges
    ) {
        public double computeExternalSupply(CoreModelGraph graph, Map<String, Double> effMap, CoreSolverEdges.SolverContext context) {
            return computeIncomingSupply(graph, externalEdges, effMap, context);
        }

        public double computeSteadyStateSupply(CoreModelGraph graph, Map<String, Double> effMap, CoreSolverEdges.SolverContext context) {
            double sExt = computeExternalSupply(graph, effMap, context);
            if (recirculationRatio >= 1.0 - 1e-4) {
                return sExt;
            }
            return sExt / (1.0 - recirculationRatio);
        }

        public double computeSteadyStateEfficiency(CoreModelGraph graph, Map<String, Double> effMap, CoreSolverEdges.SolverContext context) {
            if (nominalDemand <= 1e-5) return 1.0;
            double sSteady = computeSteadyStateSupply(graph, effMap, context);
            return Math.min(1.0, sSteady / nominalDemand);
        }

        public boolean matches(CoreModelNode node, CoreModelRecipe.Stack stack) {
            return node != null && scc.contains(node.getId()) && resource.matches(stack);
        }
    }

    public static Map<String, Double> computeNodeEfficiencies(CoreModelGraph graph) {
        Map<String, Double> effMap = new HashMap<>();
        if (graph == null) return effMap;
        graph.cleanupInvalidConnections();

        for (CoreModelNode node : graph.getNodes()) {
            effMap.put(node.getId(), 1.0);
        }

        CoreSolverEdges.SolverContext context = CoreSolverEdges.SolverContext.create(graph);
        List<PrecomputedLoopMeta> loopMetas = precomputeLoopMetas(graph, context);
        List<PrecomputedDampedLoopMeta> dampedLoopMetas = precomputeDampedLoopMetas(graph, context);

        for (int iter = 0; iter < 10; iter++) {
            boolean changed = false;
            List<SelfSustainingLoop> loops = evaluateLoops(graph, loopMetas, effMap, context);

            for (CoreModelNode consumer : graph.getNodes()) {
                double calculatedEff = computeConsumerEfficiency(graph, consumer, loops, dampedLoopMetas, effMap, context);
                double oldEff = effMap.get(consumer.getId());
                if (Math.abs(oldEff - calculatedEff) > 0.0001) {
                    effMap.put(consumer.getId(), calculatedEff);
                    changed = true;
                }
            }

            if (propagateCompoundBottlenecks(graph, effMap)) {
                changed = true;
            }

            if (!changed) break;
        }

        for (CoreModelNode node : graph.getNodes()) {
            Double finalEff = effMap.get(node.getId());
            if (finalEff != null) {
                node.setEfficiency(finalEff);
            }
        }

        graph.invalidatePortStatsCache();

        return effMap;
    }

    private static boolean propagateCompoundBottlenecks(CoreModelGraph graph, Map<String, Double> effMap) {
        boolean changed = false;
        for (CoreModelNode node : graph.getNodes()) {
            if (!node.isCompoundNode() || node.getCompoundLayerIndex() <= 0) {
                continue;
            }
            String groupId = node.getCompoundGroupId();
            int myLayer = node.getCompoundLayerIndex();
            CoreModelNode prevLayer = null;
            for (CoreModelNode other : graph.getNodes()) {
                if (other.isCompoundNode() && groupId.equals(other.getCompoundGroupId()) && other.getCompoundLayerIndex() == myLayer - 1) {
                    prevLayer = other;
                    break;
                }
            }
            if (prevLayer != null) {
                double prevEff = effMap.getOrDefault(prevLayer.getId(), 1.0);
                double currentEff = effMap.getOrDefault(node.getId(), 1.0);
                if (prevEff < currentEff - 0.0001) {
                    effMap.put(node.getId(), prevEff);
                    node.setEfficiency(prevEff);
                    changed = true;
                }
            }
        }
        return changed;
    }

    private static List<SelfSustainingLoop> evaluateLoops(
            CoreModelGraph graph,
            List<PrecomputedLoopMeta> loopMetas,
            Map<String, Double> effMap,
            CoreSolverEdges.SolverContext context
    ) {
        List<SelfSustainingLoop> result = new ArrayList<>(loopMetas.size());
        for (PrecomputedLoopMeta meta : loopMetas) {
            double feedEff = computeLoopFeedEfficiency(graph, meta, effMap, context);
            result.add(new SelfSustainingLoop(meta.scc(), meta.resource(), meta.selfSufficiencyRatio(), feedEff));
        }
        return result;
    }

    private static double computeLoopFeedEfficiency(
            CoreModelGraph graph,
            PrecomputedLoopMeta meta,
            Map<String, Double> effMap,
            CoreSolverEdges.SolverContext context
    ) {
        if (meta.externalFeedPorts().isEmpty()) {
            return 1.0;
        }
        double minFeedEff = 1.0;
        for (ExternalFeedPort p : meta.externalFeedPorts()) {
            double supply = computeIncomingSupply(graph, p.inEdges(), effMap, context);
            double feedRatio = Math.max(0.0, Math.min(1.0, supply / p.nominalRate()));
            minFeedEff = Math.min(minFeedEff, feedRatio);
        }
        return minFeedEff;
    }

    private static double computeConsumerEfficiency(
            CoreModelGraph graph,
            CoreModelNode consumer,
            List<SelfSustainingLoop> loops,
            List<PrecomputedDampedLoopMeta> dampedLoopMetas,
            Map<String, Double> effMap,
            CoreSolverEdges.SolverContext context
    ) {
        double minRatio = 1.0;
        boolean hasConnectedInput = false;

        for (int inIdx = 0; inIdx < consumer.getInputs().size(); inIdx++) {
            double portRatio = computePortRatio(graph, consumer, inIdx, loops, dampedLoopMetas, effMap, context);
            if (portRatio < 0.0) {
                continue;
            }
            hasConnectedInput = true;
            minRatio = Math.min(minRatio, portRatio);
        }

        return hasConnectedInput ? Math.max(0.0, Math.min(1.0, minRatio)) : 1.0;
    }

    private static double computePortRatio(
            CoreModelGraph graph,
            CoreModelNode consumer,
            int inIdx,
            List<SelfSustainingLoop> loops,
            List<PrecomputedDampedLoopMeta> dampedLoopMetas,
            Map<String, Double> effMap,
            CoreSolverEdges.SolverContext context
    ) {
        CoreSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : null;
        List<CoreModelGraph.ConnectionEdge> inEdges = findIncomingEdges(graph, consumer.getId(), inIdx, edgeIndex);
        if (inEdges.isEmpty()) {
            return -1.0;
        }
        CoreModelRecipe.Stack inStack = consumer.getInputs().get(inIdx);
        double nominalInRate = context != null ? context.getInputRate(consumer, inIdx) : consumer.getInputSlotRate(inIdx, false);
        if (nominalInRate <= 0.00001) {
            return -1.0;
        }

        PrecomputedDampedLoopMeta matchingDampedMeta = findMatchingDampedLoop(consumer, inStack, dampedLoopMetas);
        double portRatio;
        if (matchingDampedMeta != null) {
            double totalIncomingSupply = computeIncomingSupply(graph, inEdges, effMap, context);
            double actualRatio = totalIncomingSupply / nominalInRate;
            double sExt = matchingDampedMeta.computeExternalSupply(graph, effMap, context);
            double sSteady = matchingDampedMeta.recirculationRatio() < 1.0 - 1e-4
                    ? sExt / (1.0 - matchingDampedMeta.recirculationRatio())
                    : sExt;
            double steadyRatio = matchingDampedMeta.nominalDemand() > 1e-5
                    ? (sSteady / matchingDampedMeta.nominalDemand())
                    : 1.0;
            portRatio = Math.min(steadyRatio, actualRatio);
        } else {
            double totalIncomingSupply = computeIncomingSupply(graph, inEdges, effMap, context);
            portRatio = totalIncomingSupply / nominalInRate;
            portRatio = applyLoopRelaxation(consumer, inStack, portRatio, loops);
        }

        if (inStack.isStressUnit() && portRatio < 0.9999) {
            return 0.0;
        }
        return portRatio;
    }

    private static PrecomputedDampedLoopMeta findMatchingDampedLoop(
            CoreModelNode consumer,
            CoreModelRecipe.Stack inStack,
            List<PrecomputedDampedLoopMeta> dampedLoopMetas
    ) {
        if (dampedLoopMetas == null || dampedLoopMetas.isEmpty()) return null;
        for (PrecomputedDampedLoopMeta meta : dampedLoopMetas) {
            if (meta.matches(consumer, inStack)) {
                return meta;
            }
        }
        return null;
    }

    private static double applyLoopRelaxation(
            CoreModelNode consumer,
            CoreModelRecipe.Stack inStack,
            double baseRatio,
            List<SelfSustainingLoop> loops
    ) {
        double ratio = baseRatio;
        for (SelfSustainingLoop loop : loops) {
            if (loop.matches(consumer, inStack)) {
                double loopBound = Math.min(1.0, loop.selfSufficiencyRatio()) * loop.externalFeedEfficiency();
                ratio = Math.max(ratio, loopBound);
            }
        }
        return ratio;
    }

    public static List<CoreModelGraph.ConnectionEdge> findIncomingEdges(CoreModelGraph graph, String nodeId, int inputIndex, CoreSolverEdges.CachedEdgeIndex edgeIndex) {
        if (edgeIndex != null) {
            return edgeIndex.getInPortEdges(nodeId, inputIndex);
        }
        List<CoreModelGraph.ConnectionEdge> inEdges = new ArrayList<>();
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(nodeId) && edge.inputIndex() == inputIndex) {
                inEdges.add(edge);
            }
        }
        return inEdges;
    }

    public static double computeIncomingSupply(
            CoreModelGraph graph,
            List<CoreModelGraph.ConnectionEdge> inEdges,
            Map<String, Double> effMap,
            CoreSolverEdges.SolverContext context
    ) {
        double totalIncomingSupply = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : inEdges) {
            CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
            if (producer == null) continue;
            if (!producer.isReroute() && edge.outputIndex() >= producer.getOutputs().size()) continue;
            totalIncomingSupply += CoreSolverEdges.getEdgeAllocatedFlow(graph, edge, effMap, new HashSet<>(), context);
        }
        return totalIncomingSupply;
    }

    public static List<PrecomputedLoopMeta> precomputeLoopMetas(CoreModelGraph graph, CoreSolverEdges.SolverContext context) {
        List<PrecomputedLoopMeta> result = new ArrayList<>();
        if (graph == null || graph.getNodes().isEmpty() || graph.getConnections().isEmpty()) {
            return result;
        }

        CoreSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : CoreSolverEdges.buildEdgeIndex(graph);
        List<Set<String>> sccs = CoreSolverStability.findStronglyConnectedComponents(graph, edgeIndex);
        for (Set<String> scc : sccs) {
            if (scc.size() < 2 && !CoreSolverStability.hasSelfLoop(graph, scc, edgeIndex)) {
                continue;
            }
            Map<SelfSustainingResource, Double> prodTotals = new HashMap<>();
            Map<SelfSustainingResource, Double> demTotals = new HashMap<>();

            accumulateLoopResourceTotals(graph, scc, prodTotals, demTotals, context);
            if (isStrictlyDampedScc(prodTotals, demTotals)) {
                continue;
            }

            if (!areAllResourcesSelfSustaining(prodTotals, demTotals)) {
                continue;
            }

            for (Map.Entry<SelfSustainingResource, Double> entry : demTotals.entrySet()) {
                SelfSustainingResource res = entry.getKey();
                double dem = entry.getValue();
                double prod = prodTotals.getOrDefault(res, 0.0);
                if (dem > 0.0001 && prod >= dem - 0.001) {
                    double ratio = prod / dem;
                    List<ExternalFeedPort> extPorts = findExternalFeedPorts(graph, scc, res, context);
                    result.add(new PrecomputedLoopMeta(scc, res, ratio, extPorts));
                }
            }
        }
        return result;
    }

    private static boolean areAllResourcesSelfSustaining(
            Map<SelfSustainingResource, Double> prodTotals,
            Map<SelfSustainingResource, Double> demTotals
    ) {
        for (Map.Entry<SelfSustainingResource, Double> entry : demTotals.entrySet()) {
            double dem = entry.getValue();
            double prod = prodTotals.getOrDefault(entry.getKey(), 0.0);
            if (dem > 0.0001 && prod < dem - 0.001) {
                return false;
            }
        }
        return true;
    }

    private static double computeSccLoopGain(
            Map<SelfSustainingResource, Double> prodTotals,
            Map<SelfSustainingResource, Double> demTotals
    ) {
        if (demTotals.isEmpty()) return 1.0;
        double gain = 1.0;
        for (Map.Entry<SelfSustainingResource, Double> entry : demTotals.entrySet()) {
            double dem = entry.getValue();
            if (dem <= 0.0001) continue;
            double prod = prodTotals.getOrDefault(entry.getKey(), 0.0);
            gain *= (prod / dem);
        }
        return gain;
    }

    private static boolean isStrictlyDampedScc(
            Map<SelfSustainingResource, Double> prodTotals,
            Map<SelfSustainingResource, Double> demTotals
    ) {
        if (demTotals.isEmpty()) return false;
        double loopGain = computeSccLoopGain(prodTotals, demTotals);
        return (loopGain < 1.0 - 1e-4) && (loopGain > 1e-5);
    }

    public static List<PrecomputedDampedLoopMeta> precomputeDampedLoopMetas(CoreModelGraph graph, CoreSolverEdges.SolverContext context) {
        List<PrecomputedDampedLoopMeta> result = new ArrayList<>();
        if (graph == null || graph.getNodes().isEmpty() || graph.getConnections().isEmpty()) {
            return result;
        }

        CoreSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : CoreSolverEdges.buildEdgeIndex(graph);
        List<Set<String>> sccs = CoreSolverStability.findStronglyConnectedComponents(graph, edgeIndex);
        for (Set<String> scc : sccs) {
            if (scc.size() < 2 && !CoreSolverStability.hasSelfLoop(graph, scc, edgeIndex)) {
                continue;
            }
            collectDampedMetasForScc(graph, scc, edgeIndex, context, result);
        }
        return result;
    }

    private static Map<SelfSustainingResource, List<CoreModelGraph.ConnectionEdge>> findExternalEdgesMap(
            CoreModelGraph graph,
            Set<String> scc,
            Set<SelfSustainingResource> resources,
            CoreSolverEdges.CachedEdgeIndex edgeIndex
    ) {
        Map<SelfSustainingResource, List<CoreModelGraph.ConnectionEdge>> map = new HashMap<>();
        for (SelfSustainingResource res : resources) {
            map.put(res, findExternalEdgesForResource(graph, scc, res, edgeIndex));
        }
        return map;
    }

    private static void collectDampedMetasForScc(
            CoreModelGraph graph,
            Set<String> scc,
            CoreSolverEdges.CachedEdgeIndex edgeIndex,
            CoreSolverEdges.SolverContext context,
            List<PrecomputedDampedLoopMeta> result
    ) {
        Map<SelfSustainingResource, Double> prodTotals = new HashMap<>();
        Map<SelfSustainingResource, Double> demTotals = new HashMap<>();
        accumulateLoopResourceTotals(graph, scc, prodTotals, demTotals, context);

        if (!isStrictlyDampedScc(prodTotals, demTotals)) {
            return;
        }

        double loopGain = computeSccLoopGain(prodTotals, demTotals);
        Map<SelfSustainingResource, List<CoreModelGraph.ConnectionEdge>> extEdgesMap = findExternalEdgesMap(graph, scc, demTotals.keySet(), edgeIndex);
        long feedCount = extEdgesMap.values().stream().filter(edges -> !edges.isEmpty()).count();
        if (feedCount > 1) {
            return;
        }

        boolean hasAnyExternalFeed = feedCount > 0;

        for (Map.Entry<SelfSustainingResource, Double> entry : demTotals.entrySet()) {
            SelfSustainingResource res = entry.getKey();
            double dem = entry.getValue();
            if (dem <= 0.0001) continue;

            List<CoreModelGraph.ConnectionEdge> extEdges = extEdgesMap.getOrDefault(res, List.of());
            if (hasAnyExternalFeed && extEdges.isEmpty()) {
                continue;
            }

            double prod = prodTotals.getOrDefault(res, 0.0);
            result.add(new PrecomputedDampedLoopMeta(scc, res, loopGain, dem, prod, extEdges));
        }
    }

    public static List<CoreModelGraph.ConnectionEdge> findExternalEdgesForResource(
            CoreModelGraph graph,
            Set<String> scc,
            SelfSustainingResource res,
            CoreSolverEdges.CachedEdgeIndex edgeIndex
    ) {
        List<CoreModelGraph.ConnectionEdge> extEdges = new ArrayList<>();
        for (String nodeId : scc) {
            CoreModelNode node = graph.findNodeById(nodeId);
            if (node == null) continue;
            if (node.isReroute()) {
                collectExternalEdgesForJunction(graph, node, scc, res, edgeIndex, extEdges);
                continue;
            }
            collectExternalEdgesForNode(graph, node, scc, res, edgeIndex, extEdges);
        }
        return extEdges;
    }

    private static void collectExternalEdgesForJunction(
            CoreModelGraph graph,
            CoreModelNode junction,
            Set<String> scc,
            SelfSustainingResource res,
            CoreSolverEdges.CachedEdgeIndex edgeIndex,
            List<CoreModelGraph.ConnectionEdge> extEdges
    ) {
        CoreModelRecipe.Stack rStack = junction.getRerouteIngredient();
        if (rStack == null && !junction.getInputs().isEmpty()) {
            rStack = junction.getInputs().get(0);
        }
        if (rStack == null || !res.matches(rStack)) {
            return;
        }
        List<CoreModelGraph.ConnectionEdge> inEdges = findIncomingEdges(graph, junction.getId(), 0, edgeIndex);
        for (CoreModelGraph.ConnectionEdge edge : inEdges) {
            if (!scc.contains(edge.fromNodeId())) {
                extEdges.add(edge);
            }
        }
    }

    private static void collectExternalEdgesForNode(
            CoreModelGraph graph,
            CoreModelNode node,
            Set<String> scc,
            SelfSustainingResource res,
            CoreSolverEdges.CachedEdgeIndex edgeIndex,
            List<CoreModelGraph.ConnectionEdge> extEdges
    ) {
        for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
            CoreModelRecipe.Stack inStack = node.getInputs().get(inIdx);
            if (!res.matches(inStack)) continue;
            List<CoreModelGraph.ConnectionEdge> inEdges = findIncomingEdges(graph, node.getId(), inIdx, edgeIndex);
            for (CoreModelGraph.ConnectionEdge edge : inEdges) {
                if (!scc.contains(edge.fromNodeId())) {
                    extEdges.add(edge);
                }
            }
        }
    }

    public static PrecomputedDampedLoopMeta findDampedLoopMeta(CoreModelGraph graph, CoreModelNode node, int inIdx) {
        if (graph == null || node == null || node.isReroute() || inIdx < 0 || inIdx >= node.getInputs().size()) {
            return null;
        }
        CoreModelRecipe.Stack stack = node.getInputs().get(inIdx);
        List<PrecomputedDampedLoopMeta> metas = precomputeDampedLoopMetas(graph, null);
        for (PrecomputedDampedLoopMeta meta : metas) {
            if (meta.matches(node, stack)) {
                return meta;
            }
        }
        return null;
    }

    public static PrecomputedDampedLoopMeta findDampedLoopMetaForNode(CoreModelGraph graph, CoreModelNode node) {
        if (graph == null || node == null || node.isReroute()) {
            return null;
        }
        List<PrecomputedDampedLoopMeta> metas = precomputeDampedLoopMetas(graph, null);
        for (PrecomputedDampedLoopMeta meta : metas) {
            if (meta.scc().contains(node.getId())) {
                return meta;
            }
        }
        return null;
    }

    private static List<ExternalFeedPort> findExternalFeedPorts(
            CoreModelGraph graph,
            Set<String> scc,
            SelfSustainingResource recirculatedRes,
            CoreSolverEdges.SolverContext context
    ) {
        List<ExternalFeedPort> extPorts = new ArrayList<>();
        CoreSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : null;
        for (String nodeId : scc) {
            CoreModelNode node = graph.findNodeById(nodeId);
            if (node == null || node.isReroute()) continue;

            for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
                CoreModelRecipe.Stack inStack = node.getInputs().get(inIdx);
                if (recirculatedRes.matches(inStack)) {
                    continue;
                }
                double nomRate = context != null ? context.getInputRate(node, inIdx) : node.getInputSlotRate(inIdx, false);
                if (nomRate <= 0.0001) continue;

                List<CoreModelGraph.ConnectionEdge> inEdges = findIncomingEdges(graph, nodeId, inIdx, edgeIndex);
                List<CoreModelGraph.ConnectionEdge> externalEdges = filterExternalFeedEdges(inEdges, scc);
                if (!externalEdges.isEmpty()) {
                    extPorts.add(new ExternalFeedPort(nodeId, inIdx, nomRate, externalEdges));
                }
            }
        }
        return extPorts;
    }

    private static List<CoreModelGraph.ConnectionEdge> filterExternalFeedEdges(
            List<CoreModelGraph.ConnectionEdge> inEdges,
            Set<String> scc
    ) {
        List<CoreModelGraph.ConnectionEdge> externalEdges = new ArrayList<>();
        for (CoreModelGraph.ConnectionEdge edge : inEdges) {
            if (!scc.contains(edge.fromNodeId())) {
                externalEdges.add(edge);
            }
        }
        return externalEdges;
    }

    private static void accumulateLoopResourceTotals(
            CoreModelGraph graph,
            Set<String> scc,
            Map<SelfSustainingResource, Double> prodTotals,
            Map<SelfSustainingResource, Double> demTotals,
            CoreSolverEdges.SolverContext context
    ) {
        CoreSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : null;
        for (String nodeId : scc) {
            List<CoreModelGraph.ConnectionEdge> outEdges = edgeIndex != null
                    ? edgeIndex.getOutEdges(nodeId)
                    : graph.getConnections();
            for (CoreModelGraph.ConnectionEdge edge : outEdges) {
                if (!scc.contains(edge.toNodeId())) continue;
                CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
                if (producer != null && edge.outputIndex() < producer.getOutputs().size()) {
                    CoreModelRecipe.Stack outStack = producer.getOutputs().get(edge.outputIndex());
                    SelfSustainingResource res = new SelfSustainingResource(outStack.getType(), outStack.getId());
                    prodTotals.putIfAbsent(res, 0.0);
                    demTotals.putIfAbsent(res, 0.0);
                }
            }
        }

        for (String nodeId : scc) {
            CoreModelNode node = graph.findNodeById(nodeId);
            if (node == null || node.isReroute()) continue;
            accumulatePortTotals(node, prodTotals, demTotals, context);
        }
    }

    private static void accumulatePortTotals(
            CoreModelNode node,
            Map<SelfSustainingResource, Double> prodTotals,
            Map<SelfSustainingResource, Double> demTotals,
            CoreSolverEdges.SolverContext context
    ) {
        for (int outIdx = 0; outIdx < node.getOutputs().size(); outIdx++) {
            CoreModelRecipe.Stack out = node.getOutputs().get(outIdx);
            SelfSustainingResource res = new SelfSustainingResource(out.getType(), out.getId());
            if (prodTotals.containsKey(res)) {
                double rate = context != null ? context.getOutputRate(node, outIdx) : node.getOutputSlotRate(outIdx, false);
                prodTotals.put(res, prodTotals.get(res) + rate);
            }
        }
        for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
            CoreModelRecipe.Stack in = node.getInputs().get(inIdx);
            SelfSustainingResource res = new SelfSustainingResource(in.getType(), in.getId());
            if (demTotals.containsKey(res)) {
                double rate = context != null ? context.getInputRate(node, inIdx) : node.getInputSlotRate(inIdx, false);
                demTotals.put(res, demTotals.get(res) + rate);
            }
        }
    }
}
