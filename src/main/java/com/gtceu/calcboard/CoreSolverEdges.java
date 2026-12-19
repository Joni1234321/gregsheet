package com.gtceu.calcboard;

import java.util.*;

/**
 * Calculates outgoing edge flow allocations, demand-weighted splitting,
 * effective producer/consumer port rates, and cached graph edge indexing.
 */
public final class CoreSolverEdges {

    private CoreSolverEdges() {}

    public record CachedEdgeIndex(
            Map<String, List<CoreModelGraph.ConnectionEdge>> inEdges,
            Map<String, List<CoreModelGraph.ConnectionEdge>> outEdges,
            Map<CoreModelGraph.PortKey, List<CoreModelGraph.ConnectionEdge>> inPortEdges,
            Map<CoreModelGraph.PortKey, List<CoreModelGraph.ConnectionEdge>> outPortEdges
    ) {
        public List<CoreModelGraph.ConnectionEdge> getInEdges(String nodeId) {
            return inEdges.getOrDefault(nodeId, Collections.emptyList());
        }

        public List<CoreModelGraph.ConnectionEdge> getOutEdges(String nodeId) {
            return outEdges.getOrDefault(nodeId, Collections.emptyList());
        }

        public List<CoreModelGraph.ConnectionEdge> getInPortEdges(String nodeId, int inputIndex) {
            return inPortEdges.getOrDefault(new CoreModelGraph.PortKey(nodeId, true, inputIndex), Collections.emptyList());
        }

        public List<CoreModelGraph.ConnectionEdge> getOutPortEdges(String nodeId, int outputIndex) {
            return outPortEdges.getOrDefault(new CoreModelGraph.PortKey(nodeId, false, outputIndex), Collections.emptyList());
        }
    }

    public record CachedPortRates(
            Map<String, double[]> inputRates,
            Map<String, double[]> outputRates
    ) {
        public double getInputRate(CoreModelNode node, int inIdx) {
            if (node == null || inIdx < 0) return 0.0;
            double[] rates = inputRates.get(node.getId());
            if (rates != null && inIdx < rates.length) {
                return rates[inIdx];
            }
            return node.getInputSlotRate(inIdx, false);
        }

        public double getOutputRate(CoreModelNode node, int outIdx) {
            if (node == null || outIdx < 0) return 0.0;
            double[] rates = outputRates.get(node.getId());
            if (rates != null && outIdx < rates.length) {
                return rates[outIdx];
            }
            return node.getOutputSlotRate(outIdx, false);
        }
    }

    public record SolverContext(
            CachedEdgeIndex edgeIndex,
            CachedPortRates portRates
    ) {
        public static SolverContext create(CoreModelGraph graph) {
            return new SolverContext(buildEdgeIndex(graph), buildPortRates(graph));
        }

        public List<CoreModelGraph.ConnectionEdge> getInEdges(String nodeId) {
            return edgeIndex != null ? edgeIndex.getInEdges(nodeId) : Collections.emptyList();
        }

        public List<CoreModelGraph.ConnectionEdge> getOutEdges(String nodeId) {
            return edgeIndex != null ? edgeIndex.getOutEdges(nodeId) : Collections.emptyList();
        }

        public double getInputRate(CoreModelNode node, int inIdx) {
            return portRates != null ? portRates.getInputRate(node, inIdx) : (node != null ? node.getInputSlotRate(inIdx, false) : 0.0);
        }

        public double getOutputRate(CoreModelNode node, int outIdx) {
            return portRates != null ? portRates.getOutputRate(node, outIdx) : (node != null ? node.getOutputSlotRate(outIdx, false) : 0.0);
        }
    }

    public static CachedEdgeIndex buildEdgeIndex(CoreModelGraph graph) {
        if (graph == null) {
            return new CachedEdgeIndex(Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap());
        }
        Map<String, List<CoreModelGraph.ConnectionEdge>> inEdges = new HashMap<>();
        Map<String, List<CoreModelGraph.ConnectionEdge>> outEdges = new HashMap<>();
        Map<CoreModelGraph.PortKey, List<CoreModelGraph.ConnectionEdge>> inPortEdges = new HashMap<>();
        Map<CoreModelGraph.PortKey, List<CoreModelGraph.ConnectionEdge>> outPortEdges = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) {
            inEdges.put(n.getId(), new ArrayList<>());
            outEdges.put(n.getId(), new ArrayList<>());
        }
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            List<CoreModelGraph.ConnectionEdge> ins = inEdges.get(edge.toNodeId());
            if (ins != null) ins.add(edge);
            List<CoreModelGraph.ConnectionEdge> outs = outEdges.get(edge.fromNodeId());
            if (outs != null) outs.add(edge);

            CoreModelGraph.PortKey inKey = new CoreModelGraph.PortKey(edge.toNodeId(), true, edge.inputIndex());
            inPortEdges.computeIfAbsent(inKey, k -> new ArrayList<>(2)).add(edge);

            CoreModelGraph.PortKey outKey = new CoreModelGraph.PortKey(edge.fromNodeId(), false, edge.outputIndex());
            outPortEdges.computeIfAbsent(outKey, k -> new ArrayList<>(2)).add(edge);
        }
        return new CachedEdgeIndex(inEdges, outEdges, inPortEdges, outPortEdges);
    }

    public static CachedPortRates buildPortRates(CoreModelGraph graph) {
        if (graph == null) {
            return new CachedPortRates(Collections.emptyMap(), Collections.emptyMap());
        }
        Map<String, double[]> inRates = new HashMap<>(graph.getNodes().size() * 2);
        Map<String, double[]> outRates = new HashMap<>(graph.getNodes().size() * 2);
        for (CoreModelNode node : graph.getNodes()) {
            if (node == null || node.isReroute()) continue;
            int inCount = node.getInputs().size();
            double[] ins = new double[inCount];
            for (int i = 0; i < inCount; i++) {
                ins[i] = node.getInputSlotRate(i, false);
            }
            inRates.put(node.getId(), ins);

            int outCount = node.getOutputs().size();
            double[] outs = new double[outCount];
            for (int i = 0; i < outCount; i++) {
                outs[i] = node.getOutputSlotRate(i, false);
            }
            outRates.put(node.getId(), outs);
        }
        return new CachedPortRates(inRates, outRates);
    }

    public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
            CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate) {
        return calculateOutgoingEdgeAllocations(graph, producer, outputIndex, totalProducerRate, null, (SolverContext) null);
    }

    public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
            CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate, Map<String, Double> effMap) {
        return calculateOutgoingEdgeAllocations(graph, producer, outputIndex, totalProducerRate, effMap, (SolverContext) null);
    }

    public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
            CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate, Map<String, Double> effMap, CachedEdgeIndex edgeIndex) {
        return calculateOutgoingEdgeAllocations(graph, producer, outputIndex, totalProducerRate, effMap, edgeIndex != null ? new SolverContext(edgeIndex, null) : null);
    }

    public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
            CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate, Map<String, Double> effMap, SolverContext context) {
        return calculateOutgoingEdgeAllocations(graph, producer, outputIndex, totalProducerRate, effMap, context, null, null);
    }

    public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
            CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate, Map<String, Double> effMap, SolverContext context,
            List<CoreModelGraph.ConnectionEdge> extraEdges, Map<CoreModelGraph.ConnectionEdge, Double> extraDemands) {
        Map<CoreModelGraph.ConnectionEdge, Double> allocations = new LinkedHashMap<>();
        if ((graph == null && (extraEdges == null || extraEdges.isEmpty())) || producer == null || totalProducerRate <= 0.00001) {
            return allocations;
        }

        List<CoreModelGraph.ConnectionEdge> outEdges = new ArrayList<>();
        if (graph != null) {
            outEdges.addAll(collectOutgoingEdgesForPort(graph, producer.getId(), outputIndex, context != null ? context.edgeIndex() : null));
        }
        if (extraEdges != null) {
            outEdges.addAll(extraEdges);
        }
        if (outEdges.isEmpty()) return allocations;

        if (outEdges.size() == 1 && !outEdges.get(0).hasFixedLimit()) {
            if (extraDemands != null && extraDemands.containsKey(outEdges.get(0))) {
                double demand = extraDemands.get(outEdges.get(0));
                allocations.put(outEdges.get(0), Math.min(totalProducerRate, demand));
                return allocations;
            }
            allocations.put(outEdges.get(0), totalProducerRate);
            return allocations;
        }

        CoreModelTypes.SplitMode splitMode = (producer != null && producer.isReroute())
                ? producer.getJunctionSplitMode()
                : CoreModelTypes.SplitMode.PROPORTIONAL;
        if (splitMode == null) {
            splitMode = CoreModelTypes.SplitMode.PROPORTIONAL;
        }

        if (hasCustomPriority(outEdges)) {
            allocateHierarchicalPriorityEdges(graph, outEdges, totalProducerRate, effMap, allocations, splitMode, context, extraDemands);
            return allocations;
        }

        if (splitMode == CoreModelTypes.SplitMode.EQUAL) {
            allocateEqualEdges(graph, outEdges, totalProducerRate, effMap, allocations, context, extraDemands);
            return allocations;
        }

        if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) {
            allocateWeightedEdges(graph, outEdges, totalProducerRate, effMap, allocations, context, extraDemands);
            return allocations;
        }

        double remainingFlow = totalProducerRate;
        List<CoreModelGraph.ConnectionEdge> variableEdges = new ArrayList<>(outEdges.size());
        for (CoreModelGraph.ConnectionEdge edge : outEdges) {
            if (edge.hasFixedLimit()) {
                double alloc = Math.min(edge.fixedFlowLimit(), remainingFlow);
                allocations.put(edge, alloc);
                remainingFlow = Math.max(0.0, remainingFlow - alloc);
            } else {
                variableEdges.add(edge);
            }
        }

        if (variableEdges.isEmpty()) {
            return allocations;
        }

        if (variableEdges.size() == 1) {
            allocations.put(variableEdges.get(0), remainingFlow);
            return allocations;
        }

        allocateProportionalEdges(graph, variableEdges, remainingFlow, effMap, allocations, context, extraDemands);
        return allocations;
    }

    public static Map<CoreModelPorts.CrossPageTarget, Double> calculateCrossPageAllocations(
            CoreModelGraph producerGraph,
            CoreModelNode producerNode,
            double totalProducerRate,
            Map<CoreModelPorts.CrossPageTarget, Double> targetDemands
    ) {
        if (producerNode == null || totalProducerRate <= 0.00001 || targetDemands == null || targetDemands.isEmpty()) {
            Map<CoreModelPorts.CrossPageTarget, Double> zero = new LinkedHashMap<>();
            if (targetDemands != null) {
                for (CoreModelPorts.CrossPageTarget t : targetDemands.keySet()) {
                    zero.put(t, 0.0);
                }
            }
            return zero;
        }

        Map<CoreModelGraph.ConnectionEdge, CoreModelPorts.CrossPageTarget> edgeToTarget = new LinkedHashMap<>();
        List<CoreModelGraph.ConnectionEdge> extraEdges = new ArrayList<>(targetDemands.size());
        Map<CoreModelGraph.ConnectionEdge, Double> extraDemands = new LinkedHashMap<>();

        for (Map.Entry<CoreModelPorts.CrossPageTarget, Double> entry : targetDemands.entrySet()) {
            CoreModelPorts.CrossPageTarget target = entry.getKey();
            double demand = Math.max(0.0, entry.getValue());
            double limit = target.hasFixedLimit() ? Math.min(demand, target.fixedLimit()) : 0.0;
            CoreModelGraph.ConnectionEdge edge = new CoreModelGraph.ConnectionEdge(
                    producerNode.getId(),
                    0,
                    "__cross_page__:" + target.targetPageId(),
                    0,
                    limit,
                    target.priority(),
                    1.0
            );
            edgeToTarget.put(edge, target);
            extraEdges.add(edge);
            extraDemands.put(edge, demand);
        }

        Map<CoreModelGraph.ConnectionEdge, Double> allAllocations = calculateOutgoingEdgeAllocations(
                producerGraph, producerNode, 0, totalProducerRate, null, null, extraEdges, extraDemands
        );

        Map<CoreModelPorts.CrossPageTarget, Double> result = new LinkedHashMap<>();
        for (Map.Entry<CoreModelGraph.ConnectionEdge, CoreModelPorts.CrossPageTarget> entry : edgeToTarget.entrySet()) {
            result.put(entry.getValue(), allAllocations.getOrDefault(entry.getKey(), 0.0));
        }
        return result;
    }

    private static boolean hasCustomPriority(List<CoreModelGraph.ConnectionEdge> outEdges) {
        if (outEdges == null) return false;
        for (CoreModelGraph.ConnectionEdge edge : outEdges) {
            if (edge.priority() != 0) {
                return true;
            }
        }
        return false;
    }

    public static List<CoreModelGraph.ConnectionEdge> collectOutgoingEdgesForPort(
            CoreModelGraph graph, String producerId, int outputIndex, CachedEdgeIndex edgeIndex) {
        if (edgeIndex != null) {
            return edgeIndex.getOutPortEdges(producerId, outputIndex);
        }
        List<CoreModelGraph.ConnectionEdge> result = new ArrayList<>();
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(producerId) && edge.outputIndex() == outputIndex) {
                result.add(edge);
            }
        }
        return result;
    }

    private static double getEdgeDemand(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, Map<String, Double> effMap, SolverContext context, Map<CoreModelGraph.ConnectionEdge, Double> extraDemands) {
        if (extraDemands != null && extraDemands.containsKey(edge)) {
            return extraDemands.get(edge);
        }
        if (graph == null) return 0.0;
        CoreModelNode consumer = graph.findNodeById(edge.toNodeId());
        return getConnectedConsumerDemand(graph, consumer, edge.inputIndex(), effMap, context);
    }

    private static boolean isEdgeVoidSink(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, Map<CoreModelGraph.ConnectionEdge, Double> extraDemands) {
        if (extraDemands != null && extraDemands.containsKey(edge)) {
            return false;
        }
        if (graph == null) return false;
        CoreModelNode consumer = graph.findNodeById(edge.toNodeId());
        return consumer != null && consumer.isVoidSink();
    }

    private static boolean isEdgeFixedCapped(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, Map<CoreModelGraph.ConnectionEdge, Double> extraDemands) {
        if (extraDemands != null && extraDemands.containsKey(edge)) {
            return true;
        }
        if (graph == null) return false;
        return isFixedCappedConsumer(graph, graph.findNodeById(edge.toNodeId()));
    }

    private static void allocateProportionalEdges(
            CoreModelGraph graph,
            List<CoreModelGraph.ConnectionEdge> variableEdges,
            double remainingFlow,
            Map<String, Double> effMap,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations,
            SolverContext context,
            Map<CoreModelGraph.ConnectionEdge, Double> extraDemands
    ) {
        List<CoreModelGraph.ConnectionEdge> normalEdges = new ArrayList<>();
        List<CoreModelGraph.ConnectionEdge> voidEdges = new ArrayList<>();
        Map<CoreModelGraph.ConnectionEdge, Double> demandMap = new LinkedHashMap<>();
        double totalNormalDemand = 0.0;

        for (CoreModelGraph.ConnectionEdge edge : variableEdges) {
            if (isEdgeVoidSink(graph, edge, extraDemands)) {
                voidEdges.add(edge);
                demandMap.put(edge, 0.0);
            } else {
                normalEdges.add(edge);
                double demand = getEdgeDemand(graph, edge, effMap, context, extraDemands);
                demandMap.put(edge, demand);
                totalNormalDemand += demand;
            }
        }

        if (totalNormalDemand <= 0.0001) {
            if (!voidEdges.isEmpty()) {
                distributeEvenly(voidEdges, remainingFlow, allocations);
                distributeEvenly(normalEdges, 0.0, allocations);
            } else {
                distributeEvenly(variableEdges, remainingFlow, allocations);
            }
            return;
        }

        if (remainingFlow >= totalNormalDemand - 0.0001) {
            double surplus = remainingFlow - totalNormalDemand;
            double shareableDemand = 0.0;
            for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
                if (!isEdgeFixedCapped(graph, edge, extraDemands)) {
                    shareableDemand += demandMap.get(edge);
                }
            }
            for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
                double demand = demandMap.get(edge);
                boolean isFixedCapped = isEdgeFixedCapped(graph, edge, extraDemands);
                double surplusShare = (!isFixedCapped && voidEdges.isEmpty() && shareableDemand > 0.0001)
                        ? surplus * (demand / shareableDemand)
                        : 0.0;
                allocations.put(edge, demand + surplusShare);
            }
            distributeEvenly(voidEdges, voidEdges.isEmpty() ? 0.0 : surplus, allocations);
            return;
        }

        for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
            allocations.put(edge, remainingFlow * (demandMap.get(edge) / totalNormalDemand));
        }
        distributeEvenly(voidEdges, 0.0, allocations);
    }

    private static void allocateEqualEdges(
            CoreModelGraph graph,
            List<CoreModelGraph.ConnectionEdge> outEdges,
            double totalProducerRate,
            Map<String, Double> effMap,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations,
            SolverContext context,
            Map<CoreModelGraph.ConnectionEdge, Double> extraDemands
    ) {
        List<CoreModelGraph.ConnectionEdge> normalEdges = new ArrayList<>();
        List<CoreModelGraph.ConnectionEdge> voidEdges = new ArrayList<>();
        Map<CoreModelGraph.ConnectionEdge, Double> capMap = new LinkedHashMap<>();
        double totalNormalCap = 0.0;

        boolean hasUncapped = false;
        for (CoreModelGraph.ConnectionEdge edge : outEdges) {
            if (isEdgeVoidSink(graph, edge, extraDemands)) {
                voidEdges.add(edge);
            } else {
                normalEdges.add(edge);
                double demand = getEdgeDemand(graph, edge, effMap, context, extraDemands);
                double cap = edge.hasFixedLimit()
                        ? (demand > 0.0001 ? Math.min(demand, edge.fixedFlowLimit()) : edge.fixedFlowLimit())
                        : (demand > 0.0001 ? demand : Double.MAX_VALUE);
                capMap.put(edge, cap);
                if (cap < Double.MAX_VALUE) {
                    totalNormalCap += cap;
                } else {
                    hasUncapped = true;
                }
            }
        }

        distributeEvenly(voidEdges, 0.0, allocations);
        if (normalEdges.isEmpty()) {
            distributeEvenly(voidEdges, totalProducerRate, allocations);
            return;
        }

        if (voidEdges.isEmpty()) {
            allocateEqualWithoutVoidSink(normalEdges, totalProducerRate, allocations);
            return;
        }

        allocateEqualWithVoidSink(normalEdges, voidEdges, capMap, totalNormalCap, hasUncapped, totalProducerRate, allocations);
    }

    private static void allocateEqualWithoutVoidSink(
            List<CoreModelGraph.ConnectionEdge> normalEdges,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        Map<CoreModelGraph.ConnectionEdge, Double> limits = new LinkedHashMap<>();
        for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
            limits.put(edge, edge.hasFixedLimit() ? edge.fixedFlowLimit() : Double.MAX_VALUE);
        }
        allocateEqualWithCaps(normalEdges, limits, flow, allocations);
    }

    private static void allocateEqualWithVoidSink(
            List<CoreModelGraph.ConnectionEdge> normalEdges,
            List<CoreModelGraph.ConnectionEdge> voidEdges,
            Map<CoreModelGraph.ConnectionEdge, Double> capMap,
            double totalNormalCap,
            boolean hasUncappedNormalEdge,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        if (hasUncappedNormalEdge) {
            allocateEqualWithCaps(normalEdges, capMap, flow, allocations);
            return;
        }

        if (totalNormalCap <= 0.0001) {
            distributeEvenly(voidEdges, flow, allocations);
            for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
                allocations.put(edge, 0.0);
            }
            return;
        }

        if (flow >= totalNormalCap - 0.0001) {
            for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
                allocations.put(edge, capMap.getOrDefault(edge, 0.0));
            }
            double surplus = Math.max(0.0, flow - totalNormalCap);
            distributeEvenly(voidEdges, surplus, allocations);
            return;
        }

        allocateEqualWithCaps(normalEdges, capMap, flow, allocations);
    }

    private static void allocateEqualWithCaps(
            List<CoreModelGraph.ConnectionEdge> edges,
            Map<CoreModelGraph.ConnectionEdge, Double> caps,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        if (edges == null || edges.isEmpty()) return;
        List<CoreModelGraph.ConnectionEdge> active = new ArrayList<>(edges);
        double remaining = flow;

        while (!active.isEmpty() && remaining > 0.0001) {
            double share = remaining / active.size();
            List<CoreModelGraph.ConnectionEdge> cappedThisPass = new ArrayList<>();

            for (CoreModelGraph.ConnectionEdge edge : active) {
                double cap = caps.getOrDefault(edge, Double.MAX_VALUE);
                if (cap <= share + 0.000001) {
                    cappedThisPass.add(edge);
                }
            }

            if (cappedThisPass.isEmpty()) {
                for (CoreModelGraph.ConnectionEdge edge : active) {
                    allocations.put(edge, share);
                }
                return;
            }

            for (CoreModelGraph.ConnectionEdge edge : cappedThisPass) {
                double cap = caps.getOrDefault(edge, Double.MAX_VALUE);
                allocations.put(edge, cap);
                remaining = Math.max(0.0, remaining - cap);
                active.remove(edge);
            }
        }

        for (CoreModelGraph.ConnectionEdge edge : active) {
            allocations.put(edge, 0.0);
        }
    }

    private static void allocateWeightedEdges(
            CoreModelGraph graph,
            List<CoreModelGraph.ConnectionEdge> outEdges,
            double totalProducerRate,
            Map<String, Double> effMap,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations,
            SolverContext context,
            Map<CoreModelGraph.ConnectionEdge, Double> extraDemands
    ) {
        List<CoreModelGraph.ConnectionEdge> normalEdges = new ArrayList<>();
        List<CoreModelGraph.ConnectionEdge> voidEdges = new ArrayList<>();
        Map<CoreModelGraph.ConnectionEdge, Double> capMap = new LinkedHashMap<>();
        double totalNormalCap = 0.0;

        boolean hasUncapped = false;
        for (CoreModelGraph.ConnectionEdge edge : outEdges) {
            if (isEdgeVoidSink(graph, edge, extraDemands)) {
                voidEdges.add(edge);
            } else {
                normalEdges.add(edge);
                double demand = getEdgeDemand(graph, edge, effMap, context, extraDemands);
                double cap = edge.hasFixedLimit()
                        ? (demand > 0.0001 ? Math.min(demand, edge.fixedFlowLimit()) : edge.fixedFlowLimit())
                        : (demand > 0.0001 ? demand : Double.MAX_VALUE);
                capMap.put(edge, cap);
                if (cap < Double.MAX_VALUE) {
                    totalNormalCap += cap;
                } else {
                    hasUncapped = true;
                }
            }
        }

        distributeWeighted(voidEdges, 0.0, allocations);
        if (normalEdges.isEmpty()) {
            distributeWeighted(voidEdges, totalProducerRate, allocations);
            return;
        }

        if (voidEdges.isEmpty()) {
            allocateWeightedWithoutVoidSink(normalEdges, totalProducerRate, allocations);
            return;
        }

        allocateWeightedWithVoidSink(normalEdges, voidEdges, capMap, totalNormalCap, hasUncapped, totalProducerRate, allocations);
    }

    private static void allocateWeightedWithoutVoidSink(
            List<CoreModelGraph.ConnectionEdge> normalEdges,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        Map<CoreModelGraph.ConnectionEdge, Double> limits = new LinkedHashMap<>();
        for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
            limits.put(edge, edge.hasFixedLimit() ? edge.fixedFlowLimit() : Double.MAX_VALUE);
        }
        allocateWeightedWithCaps(normalEdges, limits, flow, allocations);
    }

    private static void allocateWeightedWithVoidSink(
            List<CoreModelGraph.ConnectionEdge> normalEdges,
            List<CoreModelGraph.ConnectionEdge> voidEdges,
            Map<CoreModelGraph.ConnectionEdge, Double> capMap,
            double totalNormalCap,
            boolean hasUncappedNormalEdge,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        if (hasUncappedNormalEdge) {
            allocateWeightedWithCaps(normalEdges, capMap, flow, allocations);
            return;
        }

        if (totalNormalCap <= 0.0001) {
            distributeWeighted(voidEdges, flow, allocations);
            for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
                allocations.put(edge, 0.0);
            }
            return;
        }

        if (flow >= totalNormalCap - 0.0001) {
            for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
                allocations.put(edge, capMap.getOrDefault(edge, 0.0));
            }
            double surplus = Math.max(0.0, flow - totalNormalCap);
            distributeWeighted(voidEdges, surplus, allocations);
            return;
        }

        allocateWeightedWithCaps(normalEdges, capMap, flow, allocations);
    }

    private static void allocateWeightedWithCaps(
            List<CoreModelGraph.ConnectionEdge> edges,
            Map<CoreModelGraph.ConnectionEdge, Double> caps,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        if (edges == null || edges.isEmpty()) return;
        List<CoreModelGraph.ConnectionEdge> active = new ArrayList<>(edges);
        double remaining = flow;

        while (!active.isEmpty() && remaining > 0.0001) {
            double totalWeight = 0.0;
            for (CoreModelGraph.ConnectionEdge edge : active) {
                totalWeight += getEdgeWeight(edge);
            }

            boolean useEqual = (totalWeight <= 0.000001);
            List<CoreModelGraph.ConnectionEdge> cappedThisPass = new ArrayList<>();

            for (CoreModelGraph.ConnectionEdge edge : active) {
                double share = useEqual
                        ? (remaining / active.size())
                        : (remaining * (getEdgeWeight(edge) / totalWeight));
                double cap = caps.getOrDefault(edge, Double.MAX_VALUE);
                if (cap <= share + 0.000001) {
                    cappedThisPass.add(edge);
                }
            }

            if (cappedThisPass.isEmpty()) {
                for (CoreModelGraph.ConnectionEdge edge : active) {
                    double share = useEqual
                            ? (remaining / active.size())
                            : (remaining * (getEdgeWeight(edge) / totalWeight));
                    allocations.put(edge, share);
                }
                return;
            }

            for (CoreModelGraph.ConnectionEdge edge : cappedThisPass) {
                double cap = caps.getOrDefault(edge, Double.MAX_VALUE);
                allocations.put(edge, cap);
                remaining = Math.max(0.0, remaining - cap);
                active.remove(edge);
            }
        }

        for (CoreModelGraph.ConnectionEdge edge : active) {
            allocations.put(edge, 0.0);
        }
    }

    public static double getEdgeWeight(CoreModelGraph.ConnectionEdge edge) {
        if (edge == null) return 1.0;
        return CoreModelGraph.ConnectionEdge.sanitizeWeight(edge.weight());
    }

    private static void distributeWeighted(
            List<CoreModelGraph.ConnectionEdge> edges,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        if (edges == null || edges.isEmpty()) return;
        if (flow <= 0.000001) {
            for (CoreModelGraph.ConnectionEdge edge : edges) {
                allocations.put(edge, 0.0);
            }
            return;
        }
        double totalWeight = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : edges) {
            totalWeight += getEdgeWeight(edge);
        }
        if (totalWeight <= 0.000001) {
            distributeEvenly(edges, flow, allocations);
            return;
        }
        for (CoreModelGraph.ConnectionEdge edge : edges) {
            allocations.put(edge, flow * (getEdgeWeight(edge) / totalWeight));
        }
    }

    private static void allocateHierarchicalPriorityEdges(
            CoreModelGraph graph,
            List<CoreModelGraph.ConnectionEdge> outEdges,
            double totalProducerRate,
            Map<String, Double> effMap,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations,
            CoreModelTypes.SplitMode splitMode,
            SolverContext context,
            Map<CoreModelGraph.ConnectionEdge, Double> extraDemands
    ) {
        List<CoreModelGraph.ConnectionEdge> normalEdges = new ArrayList<>();
        List<CoreModelGraph.ConnectionEdge> voidEdges = new ArrayList<>();
        Map<CoreModelGraph.ConnectionEdge, Double> demandMap = new LinkedHashMap<>();
        Map<CoreModelGraph.ConnectionEdge, Double> capMap = new LinkedHashMap<>();
        double totalNormalCap = 0.0;

        for (CoreModelGraph.ConnectionEdge edge : outEdges) {
            if (isEdgeVoidSink(graph, edge, extraDemands)) {
                voidEdges.add(edge);
                demandMap.put(edge, 0.0);
                capMap.put(edge, 0.0);
            } else {
                normalEdges.add(edge);
                double demand = getEdgeDemand(graph, edge, effMap, context, extraDemands);
                demandMap.put(edge, demand);
                double cap = edge.hasFixedLimit()
                        ? (demand > 0.0001 ? Math.min(demand, edge.fixedFlowLimit()) : edge.fixedFlowLimit())
                        : demand;
                capMap.put(edge, cap);
                totalNormalCap += cap;
            }
        }

        distributeEvenly(voidEdges, 0.0, allocations);

        if (normalEdges.isEmpty()) {
            if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) {
                distributeWeighted(voidEdges, totalProducerRate, allocations);
            } else {
                distributeEvenly(voidEdges, totalProducerRate, allocations);
            }
            return;
        }

        Map<Integer, List<CoreModelGraph.ConnectionEdge>> priorityTiers = new TreeMap<>(Collections.reverseOrder());
        for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
            priorityTiers.computeIfAbsent(edge.priority(), p -> new ArrayList<>()).add(edge);
        }

        if (totalNormalCap <= 0.0001) {
            if (!voidEdges.isEmpty()) {
                if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) {
                    distributeWeighted(voidEdges, totalProducerRate, allocations);
                } else {
                    distributeEvenly(voidEdges, totalProducerRate, allocations);
                }
                distributeEvenly(normalEdges, 0.0, allocations);
            } else {
                allocateZeroDemandPriorityTiers(priorityTiers, totalProducerRate, allocations, splitMode);
            }
            return;
        }

        double currentFlow = totalProducerRate;
        for (Map.Entry<Integer, List<CoreModelGraph.ConnectionEdge>> entry : priorityTiers.entrySet()) {
            currentFlow = allocateSinglePriorityTier(entry.getValue(), capMap, currentFlow, splitMode, allocations);
        }

        if (currentFlow > 0.0001) {
            handlePrioritySurplus(graph, normalEdges, voidEdges, demandMap, currentFlow, allocations, splitMode, extraDemands);
        }
    }

    private static double allocateSinglePriorityTier(
            List<CoreModelGraph.ConnectionEdge> tierEdges,
            Map<CoreModelGraph.ConnectionEdge, Double> capMap,
            double currentFlow,
            CoreModelTypes.SplitMode splitMode,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        if (currentFlow <= 0.000001) {
            distributeEvenly(tierEdges, 0.0, allocations);
            return 0.0;
        }

        double tierDemand = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : tierEdges) {
            tierDemand += capMap.getOrDefault(edge, 0.0);
        }

        if (tierDemand <= 0.0001) {
            distributeEvenly(tierEdges, 0.0, allocations);
            return currentFlow;
        }

        if (currentFlow >= tierDemand - 0.0001) {
            for (CoreModelGraph.ConnectionEdge edge : tierEdges) {
                allocations.put(edge, capMap.get(edge));
            }
            return Math.max(0.0, currentFlow - tierDemand);
        }

        if (splitMode == CoreModelTypes.SplitMode.EQUAL) {
            allocateEqualWithCaps(tierEdges, capMap, currentFlow, allocations);
        } else if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) {
            allocateWeightedWithCaps(tierEdges, capMap, currentFlow, allocations);
        } else {
            for (CoreModelGraph.ConnectionEdge edge : tierEdges) {
                allocations.put(edge, currentFlow * (capMap.get(edge) / tierDemand));
            }
        }
        return 0.0;
    }

    private static void allocateZeroDemandPriorityTiers(
            Map<Integer, List<CoreModelGraph.ConnectionEdge>> priorityTiers,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations,
            CoreModelTypes.SplitMode splitMode
    ) {
        boolean firstTier = true;
        for (List<CoreModelGraph.ConnectionEdge> tierEdges : priorityTiers.values()) {
            if (firstTier) {
                if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) {
                    distributeWeighted(tierEdges, flow, allocations);
                } else {
                    distributeEvenly(tierEdges, flow, allocations);
                }
                firstTier = false;
            } else {
                distributeEvenly(tierEdges, 0.0, allocations);
            }
        }
    }

    private static void handlePrioritySurplus(
            CoreModelGraph graph,
            List<CoreModelGraph.ConnectionEdge> normalEdges,
            List<CoreModelGraph.ConnectionEdge> voidEdges,
            Map<CoreModelGraph.ConnectionEdge, Double> demandMap,
            double surplus,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations,
            CoreModelTypes.SplitMode splitMode,
            Map<CoreModelGraph.ConnectionEdge, Double> extraDemands
    ) {
        if (!voidEdges.isEmpty()) {
            if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) {
                distributeWeighted(voidEdges, surplus, allocations);
            } else {
                distributeEvenly(voidEdges, surplus, allocations);
            }
            return;
        }

        List<CoreModelGraph.ConnectionEdge> shareableEdges = new ArrayList<>();
        double shareableDemand = 0.0;
        double shareableWeight = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : normalEdges) {
            if (!edge.hasFixedLimit() && !isEdgeFixedCapped(graph, edge, extraDemands)) {
                shareableEdges.add(edge);
                shareableDemand += demandMap.getOrDefault(edge, 0.0);
                shareableWeight += getEdgeWeight(edge);
            }
        }

        if (shareableEdges.isEmpty()) {
            return;
        }

        if (splitMode == CoreModelTypes.SplitMode.WEIGHTED) {
            if (shareableWeight <= 0.0001) {
                double split = surplus / shareableEdges.size();
                for (CoreModelGraph.ConnectionEdge edge : shareableEdges) {
                    allocations.put(edge, allocations.getOrDefault(edge, 0.0) + split);
                }
            } else {
                for (CoreModelGraph.ConnectionEdge edge : shareableEdges) {
                    double edgeWeight = getEdgeWeight(edge);
                    allocations.put(edge, allocations.getOrDefault(edge, 0.0) + surplus * (edgeWeight / shareableWeight));
                }
            }
        } else if (splitMode == CoreModelTypes.SplitMode.EQUAL || shareableDemand <= 0.0001) {
            double split = surplus / shareableEdges.size();
            for (CoreModelGraph.ConnectionEdge edge : shareableEdges) {
                allocations.put(edge, allocations.getOrDefault(edge, 0.0) + split);
            }
        } else {
            for (CoreModelGraph.ConnectionEdge edge : shareableEdges) {
                double demand = demandMap.get(edge);
                double currentAlloc = allocations.getOrDefault(edge, demand);
                allocations.put(edge, currentAlloc + surplus * (demand / shareableDemand));
            }
        }
    }

    private static void distributeEvenly(
            List<CoreModelGraph.ConnectionEdge> edges,
            double flow,
            Map<CoreModelGraph.ConnectionEdge, Double> allocations
    ) {
        if (edges.isEmpty()) return;
        double split = flow / edges.size();
        for (CoreModelGraph.ConnectionEdge edge : edges) {
            allocations.put(edge, split);
        }
    }

    private static boolean isFixedCappedConsumer(CoreModelGraph graph, CoreModelNode consumer) {
        if (consumer == null || !consumer.isFixedDrain()) return false;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(consumer.getId())) {
                return false;
            }
        }
        return true;
    }

    public static double getEdgeAllocatedFlow(CoreModelGraph graph, CoreModelGraph.ConnectionEdge targetEdge, Map<String, Double> effMap) {
        return getEdgeAllocatedFlow(graph, targetEdge, effMap, new HashSet<>(), (SolverContext) null);
    }

    public static double getEdgeAllocatedFlow(CoreModelGraph graph, CoreModelGraph.ConnectionEdge targetEdge, Map<String, Double> effMap, Set<String> visited) {
        return getEdgeAllocatedFlow(graph, targetEdge, effMap, visited, (SolverContext) null);
    }

    public static double getEdgeAllocatedFlow(
            CoreModelGraph graph,
            CoreModelGraph.ConnectionEdge targetEdge,
            Map<String, Double> effMap,
            Set<String> visited,
            CachedEdgeIndex edgeIndex
    ) {
        return getEdgeAllocatedFlow(graph, targetEdge, effMap, visited, edgeIndex != null ? new SolverContext(edgeIndex, null) : null);
    }

    public static double getEdgeAllocatedFlow(
            CoreModelGraph graph,
            CoreModelGraph.ConnectionEdge targetEdge,
            Map<String, Double> effMap,
            Set<String> visited,
            SolverContext context
    ) {
        if (graph == null || targetEdge == null) return 0.0;
        CoreModelNode producer = graph.findNodeById(targetEdge.fromNodeId());
        if (producer == null || targetEdge.outputIndex() < 0 || (!producer.isReroute() && targetEdge.outputIndex() >= producer.getOutputs().size())) {
            return 0.0;
        }
        double prodActualRate = getEffectiveProducerOutputRate(graph, producer, targetEdge.outputIndex(), effMap, visited, context);
        if (prodActualRate <= 0.00001) {
            return 0.0;
        }

        CachedEdgeIndex edgeIndex = context != null ? context.edgeIndex() : null;
        List<CoreModelGraph.ConnectionEdge> outEdges = edgeIndex != null
                ? edgeIndex.getOutPortEdges(producer.getId(), targetEdge.outputIndex())
                : collectOutgoingEdgesForPort(graph, producer.getId(), targetEdge.outputIndex(), null);

        String srcPageId = CoreSolverWorkspace.findPageIdForGraph(graph);
        List<CoreSolverWorkspace.InterPageLink> activeLinks = (srcPageId != null && producer.isReroute())
                ? CoreSolverWorkspace.getLinksForSource(srcPageId, producer.getId())
                : Collections.emptyList();
        boolean hasVirtualTargets = producer.isReroute() && (!producer.getExportTargets().isEmpty() || !activeLinks.isEmpty());
        if (outEdges.size() == 1 && !outEdges.get(0).hasFixedLimit() && !hasVirtualTargets) {
            return prodActualRate;
        }

        List<CoreModelGraph.ConnectionEdge> extraEdges = null;
        Map<CoreModelGraph.ConnectionEdge, Double> extraDemands = null;
        if (hasVirtualTargets) {
            extraEdges = new ArrayList<>();
            extraDemands = new LinkedHashMap<>();
            collectVirtualExportEdges(graph, producer, extraEdges, extraDemands, activeLinks);
        }

        Map<CoreModelGraph.ConnectionEdge, Double> allocations = calculateOutgoingEdgeAllocations(
                graph, producer, targetEdge.outputIndex(), prodActualRate, effMap, context, extraEdges, extraDemands
        );
        return allocations.getOrDefault(targetEdge, 0.0);
    }

    private static void collectVirtualExportEdges(
            CoreModelGraph graph,
            CoreModelNode producer,
            List<CoreModelGraph.ConnectionEdge> extraEdges,
            Map<CoreModelGraph.ConnectionEdge, Double> extraDemands,
            List<CoreSolverWorkspace.InterPageLink> activeLinks
    ) {
        CoreSolverWorkspace.WorkspaceFlowResult flowResult = CoreSolverWorkspace.getLastResult();
        String srcPageId = CoreSolverWorkspace.findPageIdForGraph(graph);
        Set<String> processedPages = new HashSet<>();

        for (CoreModelPorts.CrossPageTarget target : producer.getExportTargets()) {
            processedPages.add(target.targetPageId());
            int pri = target.priority();
            CoreStoragePages.Page dstPage = CoreSolverWorkspace.getPage(target.targetPageId());
            if (dstPage != null && dstPage.getGraph() != null) {
                CoreModelNode consumer = CoreSolverWorkspace.findConsumerNode(dstPage, srcPageId, producer.getId());
                if (consumer != null) {
                    pri = Math.max(pri, CoreSolverWorkspace.getOutgoingMaxPriority(dstPage.getGraph(), consumer));
                }
            }
            CoreModelGraph.ConnectionEdge edge = new CoreModelGraph.ConnectionEdge(
                    producer.getId(),
                    0,
                    "__cross_page__:" + target.targetPageId(),
                    0,
                    target.fixedLimit(),
                    pri,
                    1.0
            );
            extraEdges.add(edge);
            double demand = resolveVirtualTargetDemand(flowResult, srcPageId, producer.getId(), target);
            extraDemands.put(edge, demand);
        }

        for (CoreSolverWorkspace.InterPageLink link : activeLinks) {
            if (processedPages.contains(link.targetPageId())) continue;
            processedPages.add(link.targetPageId());
            double demand = resolveLinkTargetDemand(flowResult, srcPageId, producer.getId(), link);
            CoreModelGraph.ConnectionEdge edge = new CoreModelGraph.ConnectionEdge(
                    producer.getId(),
                    0,
                    "__cross_page__:" + link.targetPageId(),
                    0,
                    link.fixedLimit(),
                    link.priority(),
                    1.0
            );
            extraEdges.add(edge);
            extraDemands.put(edge, demand);
        }
    }

    private static double resolveLinkTargetDemand(
            CoreSolverWorkspace.WorkspaceFlowResult flowResult,
            String srcPageId,
            String producerId,
            CoreSolverWorkspace.InterPageLink link
    ) {
        CoreStoragePages.Page dstPage = CoreSolverWorkspace.getPage(link.targetPageId());
        if (dstPage == null || dstPage.getGraph() == null) return 0.0;
        CoreModelNode consumer = (link.targetNodeId() != null && !link.targetNodeId().isBlank())
                ? dstPage.getGraph().findNodeById(link.targetNodeId())
                : CoreSolverWorkspace.findConsumerNode(dstPage, srcPageId, producerId);
        if (consumer == null) return 0.0;
        if (flowResult != null && flowResult.getDemandRate(consumer.getId()) > 0.0001) {
            return flowResult.getDemandRate(consumer.getId());
        }
        return getConnectedConsumerDemand(dstPage.getGraph(), consumer, 0);
    }

    private static double resolveVirtualTargetDemand(
            CoreSolverWorkspace.WorkspaceFlowResult flowResult,
            String srcPageId,
            String producerId,
            CoreModelPorts.CrossPageTarget target
    ) {
        CoreStoragePages.Page dstPage = CoreSolverWorkspace.getPage(target.targetPageId());
        if (dstPage == null) return target.hasFixedLimit() ? target.fixedLimit() : 0.0;
        CoreModelNode consumer = CoreSolverWorkspace.findConsumerNode(dstPage, srcPageId, producerId);
        if (consumer == null) return target.hasFixedLimit() ? target.fixedLimit() : 0.0;
        if (flowResult != null && flowResult.getDemandRate(consumer.getId()) > 0.0001) {
            return flowResult.getDemandRate(consumer.getId());
        }
        return getConnectedConsumerDemand(dstPage.getGraph(), consumer, 0);
    }

    public static double getEffectiveProducerOutputRate(CoreModelGraph graph, CoreModelNode producer, int outputIndex) {
        return getEffectiveProducerOutputRate(graph, producer, outputIndex, null);
    }

    public static double getEffectiveProducerOutputRate(CoreModelGraph graph, CoreModelNode producer, int outputIndex, Map<String, Double> effMap) {
        return getEffectiveProducerOutputRate(graph, producer, outputIndex, effMap, new HashSet<>(), (SolverContext) null);
    }

    public static double getEffectiveProducerOutputRate(CoreModelGraph graph, CoreModelNode producer, int outputIndex, Map<String, Double> effMap, Set<String> visited) {
        return getEffectiveProducerOutputRate(graph, producer, outputIndex, effMap, visited, (SolverContext) null);
    }

    public static double getEffectiveProducerOutputRate(
            CoreModelGraph graph,
            CoreModelNode producer,
            int outputIndex,
            Map<String, Double> effMap,
            Set<String> visited,
            CachedEdgeIndex edgeIndex
    ) {
        return getEffectiveProducerOutputRate(graph, producer, outputIndex, effMap, visited, edgeIndex != null ? new SolverContext(edgeIndex, null) : null);
    }

    public static double getEffectiveProducerOutputRate(
            CoreModelGraph graph,
            CoreModelNode producer,
            int outputIndex,
            Map<String, Double> effMap,
            Set<String> visited,
            SolverContext context
    ) {
        if (graph == null || producer == null || outputIndex < 0 || (!producer.isReroute() && outputIndex >= producer.getOutputs().size())) return 0.0;
        if (!visited.add(producer.getId())) return 0.0;

        try {
            if (!producer.isReroute()) {
                double prodEff = effMap != null ? effMap.getOrDefault(producer.getId(), producer.getEfficiency()) : producer.getEfficiency();
                double prodNominalRate = context != null ? context.getOutputRate(producer, outputIndex) : producer.getOutputSlotRate(outputIndex, false);
                return prodNominalRate * prodEff;
            }

            boolean hasIncoming = false;
            double incomingSupply = 0.0;
            List<CoreModelGraph.ConnectionEdge> inCandidates = context != null
                    ? context.getInEdges(producer.getId())
                    : graph.getConnections();
            for (CoreModelGraph.ConnectionEdge inEdge : inCandidates) {
                if (inEdge.toNodeId().equals(producer.getId()) && inEdge.inputIndex() == 0) {
                    hasIncoming = true;
                    incomingSupply += getEdgeAllocatedFlow(graph, inEdge, effMap, visited, context);
                }
            }

            if (producer.isInfiniteSupply()) {
                return calculateTotalConnectedDemand(graph, producer, outputIndex, effMap, context);
            }

            if (producer.isExternalSupply() && producer.getExternalSupplyRate() > 0.0) {
                return incomingSupply + producer.getExternalSupplyRate();
            }

            if (producer.isFixedDrain() && producer.getExternalDrainRate() > 0.0) {
                return Math.max(0.0, incomingSupply - producer.getExternalDrainRate());
            }

            if (!hasIncoming) {
                return calculateTotalConnectedDemand(graph, producer, outputIndex, effMap, context);
            }

            return incomingSupply;
        } finally {
            visited.remove(producer.getId());
        }
    }

    private static double calculateTotalConnectedDemand(
            CoreModelGraph graph,
            CoreModelNode producer,
            int outputIndex,
            Map<String, Double> effMap,
            SolverContext context
    ) {
        double totalPortDemand = 0.0;
        List<CoreModelGraph.ConnectionEdge> outCandidates = context != null
                ? context.getOutEdges(producer.getId())
                : graph.getConnections();
        for (CoreModelGraph.ConnectionEdge outEdge : outCandidates) {
            if (outEdge.fromNodeId().equals(producer.getId()) && outEdge.outputIndex() == outputIndex) {
                CoreModelNode c = graph.findNodeById(outEdge.toNodeId());
                totalPortDemand += getConnectedConsumerDemand(graph, c, outEdge.inputIndex(), effMap, context);
            }
        }
        return totalPortDemand;
    }

    public static double getConnectedConsumerDemand(CoreModelGraph graph, CoreModelNode consumer, int inputIndex) {
        return getConnectedConsumerDemand(graph, consumer, inputIndex, null, null);
    }

    public static double getConnectedConsumerDemand(CoreModelGraph graph, CoreModelNode consumer, int inputIndex, Map<String, Double> effMap) {
        return getConnectedConsumerDemand(graph, consumer, inputIndex, effMap, null);
    }

    public static double getConnectedConsumerDemand(CoreModelGraph graph, CoreModelNode consumer, int inputIndex, Map<String, Double> effMap, SolverContext context) {
        return getConnectedConsumerDemand(graph, consumer, inputIndex, effMap, context, new HashSet<>());
    }

    public static double getConnectedConsumerDemand(
            CoreModelGraph graph,
            CoreModelNode consumer,
            int inputIndex,
            Map<String, Double> effMap,
            SolverContext context,
            Set<String> visited
    ) {
        if (consumer == null || consumer.isVoidSink()) return 0.0;
        if (!visited.add(consumer.getId())) return 0.0;
        try {
            if (consumer.isReroute()) {
                double drain = consumer.isFixedDrain() ? consumer.getExternalDrainRate() : 0.0;
                double downstream = calculateTotalRerouteOutputDemand(graph, consumer, effMap, context, visited);
                return drain + downstream;
            }
            if (inputIndex < consumer.getInputs().size()) {
                double nominalRate = context != null ? context.getInputRate(consumer, inputIndex) : consumer.getInputSlotRate(inputIndex, false);
                if (effMap != null && effMap.containsKey(consumer.getId())) {
                    return nominalRate * effMap.get(consumer.getId());
                }
                return nominalRate * consumer.getEfficiency();
            }
            return 0.0;
        } finally {
            visited.remove(consumer.getId());
        }
    }

    private static double calculateTotalRerouteOutputDemand(
            CoreModelGraph graph,
            CoreModelNode rerouteNode,
            Map<String, Double> effMap,
            SolverContext context,
            Set<String> visited
    ) {
        double total = 0.0;
        List<CoreModelGraph.ConnectionEdge> outCandidates = context != null
                ? context.getOutEdges(rerouteNode.getId())
                : graph.getConnections();
        for (CoreModelGraph.ConnectionEdge edge : outCandidates) {
            if (edge.fromNodeId().equals(rerouteNode.getId()) && edge.outputIndex() == 0) {
                CoreModelNode target = graph.findNodeById(edge.toNodeId());
                if (target != null) {
                    double targetDemand = getConnectedConsumerDemand(graph, target, edge.inputIndex(), effMap, context, visited);
                    int inDegree = countTargetInDegree(graph, target.getId(), edge.inputIndex(), context);
                    total += targetDemand / Math.max(1, inDegree);
                }
            }
        }
        return total;
    }

    private static int countTargetInDegree(CoreModelGraph graph, String targetId, int inputIndex, SolverContext context) {
        if (context != null && context.edgeIndex() != null) {
            return context.edgeIndex().getInPortEdges(targetId, inputIndex).size();
        }
        int count = 0;
        for (CoreModelGraph.ConnectionEdge inEdge : graph.getConnections()) {
            if (inEdge.toNodeId().equals(targetId) && inEdge.inputIndex() == inputIndex) {
                count++;
            }
        }
        return count;
    }
}
