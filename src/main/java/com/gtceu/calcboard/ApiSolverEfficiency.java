package com.gtceu.calcboard;

import java.util.*;

/**
 * Computes node operating efficiencies using fixed-point iterative convergence
 * and precomputed self-sustaining cycle resource balances.
 */
public final class ApiSolverEfficiency {

    private ApiSolverEfficiency() {}

    public record SelfSustainingResource(
            ApiModelRecipe.Stack.Type type,
            net.minecraft.resources.ResourceLocation id
    ) {
        public boolean matches(ApiModelRecipe.Stack stack) {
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
        public boolean matches(ApiModelNode node, ApiModelRecipe.Stack stack) {
            return node != null && nodeIds.contains(node.getId()) && resource.matches(stack);
        }
    }

    public record ExternalFeedPort(
            String consumerNodeId,
            int inIdx,
            double nominalRate,
            List<ApiModelGraph.ConnectionEdge> inEdges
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
            List<ApiModelGraph.ConnectionEdge> externalEdges
    ) {
        public double computeExternalSupply(ApiModelGraph graph, Map<String, Double> effMap, ApiSolverEdges.SolverContext context) {
            return computeIncomingSupply(graph, externalEdges, effMap, context);
        }

        public double computeSteadyStateSupply(ApiModelGraph graph, Map<String, Double> effMap, ApiSolverEdges.SolverContext context) {
            double sExt = computeExternalSupply(graph, effMap, context);
            if (recirculationRatio >= 1.0 - 1e-4) {
                return sExt;
            }
            return sExt / (1.0 - recirculationRatio);
        }

        public double computeSteadyStateEfficiency(ApiModelGraph graph, Map<String, Double> effMap, ApiSolverEdges.SolverContext context) {
            if (nominalDemand <= 1e-5) return 1.0;
            double sSteady = computeSteadyStateSupply(graph, effMap, context);
            return Math.min(1.0, sSteady / nominalDemand);
        }

        public boolean matches(ApiModelNode node, ApiModelRecipe.Stack stack) {
            return node != null && scc.contains(node.getId()) && resource.matches(stack);
        }
    }

    public static Map<String, Double> computeNodeEfficiencies(ApiModelGraph graph) {
        Map<String, Double> effMap = new HashMap<>();
        if (graph == null) return effMap;
        graph.cleanupInvalidConnections();

        for (ApiModelNode node : graph.getNodes()) {
            effMap.put(node.getId(), 1.0);
        }

        ApiSolverEdges.SolverContext context = ApiSolverEdges.SolverContext.create(graph);
        List<PrecomputedLoopMeta> loopMetas = precomputeLoopMetas(graph, context);
        List<PrecomputedDampedLoopMeta> dampedLoopMetas = precomputeDampedLoopMetas(graph, context);

        for (int iter = 0; iter < 10; iter++) {
            boolean changed = false;
            List<SelfSustainingLoop> loops = evaluateLoops(graph, loopMetas, effMap, context);

            for (ApiModelNode consumer : graph.getNodes()) {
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

        for (ApiModelNode node : graph.getNodes()) {
            Double finalEff = effMap.get(node.getId());
            if (finalEff != null) {
                node.setEfficiency(finalEff);
            }
        }

        graph.invalidatePortStatsCache();

        return effMap;
    }

    private static boolean propagateCompoundBottlenecks(ApiModelGraph graph, Map<String, Double> effMap) {
        boolean changed = false;
        for (ApiModelNode node : graph.getNodes()) {
            if (!node.isCompoundNode() || node.getCompoundLayerIndex() <= 0) {
                continue;
            }
            String groupId = node.getCompoundGroupId();
            int myLayer = node.getCompoundLayerIndex();
            ApiModelNode prevLayer = null;
            for (ApiModelNode other : graph.getNodes()) {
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
            ApiModelGraph graph,
            List<PrecomputedLoopMeta> loopMetas,
            Map<String, Double> effMap,
            ApiSolverEdges.SolverContext context
    ) {
        List<SelfSustainingLoop> result = new ArrayList<>(loopMetas.size());
        for (PrecomputedLoopMeta meta : loopMetas) {
            double feedEff = computeLoopFeedEfficiency(graph, meta, effMap, context);
            result.add(new SelfSustainingLoop(meta.scc(), meta.resource(), meta.selfSufficiencyRatio(), feedEff));
        }
        return result;
    }

    private static double computeLoopFeedEfficiency(
            ApiModelGraph graph,
            PrecomputedLoopMeta meta,
            Map<String, Double> effMap,
            ApiSolverEdges.SolverContext context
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
            ApiModelGraph graph,
            ApiModelNode consumer,
            List<SelfSustainingLoop> loops,
            List<PrecomputedDampedLoopMeta> dampedLoopMetas,
            Map<String, Double> effMap,
            ApiSolverEdges.SolverContext context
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
            ApiModelGraph graph,
            ApiModelNode consumer,
            int inIdx,
            List<SelfSustainingLoop> loops,
            List<PrecomputedDampedLoopMeta> dampedLoopMetas,
            Map<String, Double> effMap,
            ApiSolverEdges.SolverContext context
    ) {
        ApiSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : null;
        List<ApiModelGraph.ConnectionEdge> inEdges = findIncomingEdges(graph, consumer.getId(), inIdx, edgeIndex);
        if (inEdges.isEmpty()) {
            return -1.0;
        }
        ApiModelRecipe.Stack inStack = consumer.getInputs().get(inIdx);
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
            ApiModelNode consumer,
            ApiModelRecipe.Stack inStack,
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
            ApiModelNode consumer,
            ApiModelRecipe.Stack inStack,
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

    public static List<ApiModelGraph.ConnectionEdge> findIncomingEdges(ApiModelGraph graph, String nodeId, int inputIndex, ApiSolverEdges.CachedEdgeIndex edgeIndex) {
        if (edgeIndex != null) {
            return edgeIndex.getInPortEdges(nodeId, inputIndex);
        }
        List<ApiModelGraph.ConnectionEdge> inEdges = new ArrayList<>();
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(nodeId) && edge.inputIndex() == inputIndex) {
                inEdges.add(edge);
            }
        }
        return inEdges;
    }

    public static double computeIncomingSupply(
            ApiModelGraph graph,
            List<ApiModelGraph.ConnectionEdge> inEdges,
            Map<String, Double> effMap,
            ApiSolverEdges.SolverContext context
    ) {
        double totalIncomingSupply = 0.0;
        for (ApiModelGraph.ConnectionEdge edge : inEdges) {
            ApiModelNode producer = graph.findNodeById(edge.fromNodeId());
            if (producer == null) continue;
            if (!producer.isReroute() && edge.outputIndex() >= producer.getOutputs().size()) continue;
            totalIncomingSupply += ApiSolverEdges.getEdgeAllocatedFlow(graph, edge, effMap, new HashSet<>(), context);
        }
        return totalIncomingSupply;
    }

    public static List<PrecomputedLoopMeta> precomputeLoopMetas(ApiModelGraph graph, ApiSolverEdges.SolverContext context) {
        List<PrecomputedLoopMeta> result = new ArrayList<>();
        if (graph == null || graph.getNodes().isEmpty() || graph.getConnections().isEmpty()) {
            return result;
        }

        ApiSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : ApiSolverEdges.buildEdgeIndex(graph);
        List<Set<String>> sccs = ApiSolverStability.findStronglyConnectedComponents(graph, edgeIndex);
        for (Set<String> scc : sccs) {
            if (scc.size() < 2 && !ApiSolverStability.hasSelfLoop(graph, scc, edgeIndex)) {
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

    public static List<PrecomputedDampedLoopMeta> precomputeDampedLoopMetas(ApiModelGraph graph, ApiSolverEdges.SolverContext context) {
        List<PrecomputedDampedLoopMeta> result = new ArrayList<>();
        if (graph == null || graph.getNodes().isEmpty() || graph.getConnections().isEmpty()) {
            return result;
        }

        ApiSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : ApiSolverEdges.buildEdgeIndex(graph);
        List<Set<String>> sccs = ApiSolverStability.findStronglyConnectedComponents(graph, edgeIndex);
        for (Set<String> scc : sccs) {
            if (scc.size() < 2 && !ApiSolverStability.hasSelfLoop(graph, scc, edgeIndex)) {
                continue;
            }
            collectDampedMetasForScc(graph, scc, edgeIndex, context, result);
        }
        return result;
    }

    private static Map<SelfSustainingResource, List<ApiModelGraph.ConnectionEdge>> findExternalEdgesMap(
            ApiModelGraph graph,
            Set<String> scc,
            Set<SelfSustainingResource> resources,
            ApiSolverEdges.CachedEdgeIndex edgeIndex
    ) {
        Map<SelfSustainingResource, List<ApiModelGraph.ConnectionEdge>> map = new HashMap<>();
        for (SelfSustainingResource res : resources) {
            map.put(res, findExternalEdgesForResource(graph, scc, res, edgeIndex));
        }
        return map;
    }

    private static void collectDampedMetasForScc(
            ApiModelGraph graph,
            Set<String> scc,
            ApiSolverEdges.CachedEdgeIndex edgeIndex,
            ApiSolverEdges.SolverContext context,
            List<PrecomputedDampedLoopMeta> result
    ) {
        Map<SelfSustainingResource, Double> prodTotals = new HashMap<>();
        Map<SelfSustainingResource, Double> demTotals = new HashMap<>();
        accumulateLoopResourceTotals(graph, scc, prodTotals, demTotals, context);

        if (!isStrictlyDampedScc(prodTotals, demTotals)) {
            return;
        }

        double loopGain = computeSccLoopGain(prodTotals, demTotals);
        Map<SelfSustainingResource, List<ApiModelGraph.ConnectionEdge>> extEdgesMap = findExternalEdgesMap(graph, scc, demTotals.keySet(), edgeIndex);
        long feedCount = extEdgesMap.values().stream().filter(edges -> !edges.isEmpty()).count();
        if (feedCount > 1) {
            return;
        }

        boolean hasAnyExternalFeed = feedCount > 0;

        for (Map.Entry<SelfSustainingResource, Double> entry : demTotals.entrySet()) {
            SelfSustainingResource res = entry.getKey();
            double dem = entry.getValue();
            if (dem <= 0.0001) continue;

            List<ApiModelGraph.ConnectionEdge> extEdges = extEdgesMap.getOrDefault(res, List.of());
            if (hasAnyExternalFeed && extEdges.isEmpty()) {
                continue;
            }

            double prod = prodTotals.getOrDefault(res, 0.0);
            result.add(new PrecomputedDampedLoopMeta(scc, res, loopGain, dem, prod, extEdges));
        }
    }

    public static List<ApiModelGraph.ConnectionEdge> findExternalEdgesForResource(
            ApiModelGraph graph,
            Set<String> scc,
            SelfSustainingResource res,
            ApiSolverEdges.CachedEdgeIndex edgeIndex
    ) {
        List<ApiModelGraph.ConnectionEdge> extEdges = new ArrayList<>();
        for (String nodeId : scc) {
            ApiModelNode node = graph.findNodeById(nodeId);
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
            ApiModelGraph graph,
            ApiModelNode junction,
            Set<String> scc,
            SelfSustainingResource res,
            ApiSolverEdges.CachedEdgeIndex edgeIndex,
            List<ApiModelGraph.ConnectionEdge> extEdges
    ) {
        ApiModelRecipe.Stack rStack = junction.getRerouteIngredient();
        if (rStack == null && !junction.getInputs().isEmpty()) {
            rStack = junction.getInputs().get(0);
        }
        if (rStack == null || !res.matches(rStack)) {
            return;
        }
        List<ApiModelGraph.ConnectionEdge> inEdges = findIncomingEdges(graph, junction.getId(), 0, edgeIndex);
        for (ApiModelGraph.ConnectionEdge edge : inEdges) {
            if (!scc.contains(edge.fromNodeId())) {
                extEdges.add(edge);
            }
        }
    }

    private static void collectExternalEdgesForNode(
            ApiModelGraph graph,
            ApiModelNode node,
            Set<String> scc,
            SelfSustainingResource res,
            ApiSolverEdges.CachedEdgeIndex edgeIndex,
            List<ApiModelGraph.ConnectionEdge> extEdges
    ) {
        for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
            ApiModelRecipe.Stack inStack = node.getInputs().get(inIdx);
            if (!res.matches(inStack)) continue;
            List<ApiModelGraph.ConnectionEdge> inEdges = findIncomingEdges(graph, node.getId(), inIdx, edgeIndex);
            for (ApiModelGraph.ConnectionEdge edge : inEdges) {
                if (!scc.contains(edge.fromNodeId())) {
                    extEdges.add(edge);
                }
            }
        }
    }

    public static PrecomputedDampedLoopMeta findDampedLoopMeta(ApiModelGraph graph, ApiModelNode node, int inIdx) {
        if (graph == null || node == null || node.isReroute() || inIdx < 0 || inIdx >= node.getInputs().size()) {
            return null;
        }
        ApiModelRecipe.Stack stack = node.getInputs().get(inIdx);
        List<PrecomputedDampedLoopMeta> metas = precomputeDampedLoopMetas(graph, null);
        for (PrecomputedDampedLoopMeta meta : metas) {
            if (meta.matches(node, stack)) {
                return meta;
            }
        }
        return null;
    }

    public static PrecomputedDampedLoopMeta findDampedLoopMetaForNode(ApiModelGraph graph, ApiModelNode node) {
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
            ApiModelGraph graph,
            Set<String> scc,
            SelfSustainingResource recirculatedRes,
            ApiSolverEdges.SolverContext context
    ) {
        List<ExternalFeedPort> extPorts = new ArrayList<>();
        ApiSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : null;
        for (String nodeId : scc) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node == null || node.isReroute()) continue;

            for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
                ApiModelRecipe.Stack inStack = node.getInputs().get(inIdx);
                if (recirculatedRes.matches(inStack)) {
                    continue;
                }
                double nomRate = context != null ? context.getInputRate(node, inIdx) : node.getInputSlotRate(inIdx, false);
                if (nomRate <= 0.0001) continue;

                List<ApiModelGraph.ConnectionEdge> inEdges = findIncomingEdges(graph, nodeId, inIdx, edgeIndex);
                List<ApiModelGraph.ConnectionEdge> externalEdges = filterExternalFeedEdges(inEdges, scc);
                if (!externalEdges.isEmpty()) {
                    extPorts.add(new ExternalFeedPort(nodeId, inIdx, nomRate, externalEdges));
                }
            }
        }
        return extPorts;
    }

    private static List<ApiModelGraph.ConnectionEdge> filterExternalFeedEdges(
            List<ApiModelGraph.ConnectionEdge> inEdges,
            Set<String> scc
    ) {
        List<ApiModelGraph.ConnectionEdge> externalEdges = new ArrayList<>();
        for (ApiModelGraph.ConnectionEdge edge : inEdges) {
            if (!scc.contains(edge.fromNodeId())) {
                externalEdges.add(edge);
            }
        }
        return externalEdges;
    }

    private static void accumulateLoopResourceTotals(
            ApiModelGraph graph,
            Set<String> scc,
            Map<SelfSustainingResource, Double> prodTotals,
            Map<SelfSustainingResource, Double> demTotals,
            ApiSolverEdges.SolverContext context
    ) {
        ApiSolverEdges.CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : null;
        for (String nodeId : scc) {
            List<ApiModelGraph.ConnectionEdge> outEdges = edgeIndex != null
                    ? edgeIndex.getOutEdges(nodeId)
                    : graph.getConnections();
            for (ApiModelGraph.ConnectionEdge edge : outEdges) {
                if (!scc.contains(edge.toNodeId())) continue;
                ApiModelNode producer = graph.findNodeById(edge.fromNodeId());
                if (producer != null && edge.outputIndex() < producer.getOutputs().size()) {
                    ApiModelRecipe.Stack outStack = producer.getOutputs().get(edge.outputIndex());
                    SelfSustainingResource res = new SelfSustainingResource(outStack.getType(), outStack.getId());
                    prodTotals.putIfAbsent(res, 0.0);
                    demTotals.putIfAbsent(res, 0.0);
                }
            }
        }

        for (String nodeId : scc) {
            ApiModelNode node = graph.findNodeById(nodeId);
            if (node == null || node.isReroute()) continue;
            accumulatePortTotals(node, prodTotals, demTotals, context);
        }
    }

    private static void accumulatePortTotals(
            ApiModelNode node,
            Map<SelfSustainingResource, Double> prodTotals,
            Map<SelfSustainingResource, Double> demTotals,
            ApiSolverEdges.SolverContext context
    ) {
        for (int outIdx = 0; outIdx < node.getOutputs().size(); outIdx++) {
            ApiModelRecipe.Stack out = node.getOutputs().get(outIdx);
            SelfSustainingResource res = new SelfSustainingResource(out.getType(), out.getId());
            if (prodTotals.containsKey(res)) {
                double rate = context != null ? context.getOutputRate(node, outIdx) : node.getOutputSlotRate(outIdx, false);
                prodTotals.put(res, prodTotals.get(res) + rate);
            }
        }
        for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
            ApiModelRecipe.Stack in = node.getInputs().get(inIdx);
            SelfSustainingResource res = new SelfSustainingResource(in.getType(), in.getId());
            if (demTotals.containsKey(res)) {
                double rate = context != null ? context.getInputRate(node, inIdx) : node.getInputSlotRate(inIdx, false);
                demTotals.put(res, demTotals.get(res) + rate);
            }
        }
    }
}
