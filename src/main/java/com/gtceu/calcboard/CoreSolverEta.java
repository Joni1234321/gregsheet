package com.gtceu.calcboard;

import java.util.*;

/**
 * Pure domain calculation engine for target batch production duration (Estimated Time / ETA),
 * total energy consumption, and raw material demand breakdown.
 */
public final class CoreSolverEta {

    private CoreSolverEta() {}

    /**
     * Calculates the net inflow rate (units per second) into a specific input port of the target node.
     */
    public static double calculateNetInflowRate(CoreModelGraph graph, CoreModelNode targetNode, int inputPortIndex) {
        if (graph == null || targetNode == null) return 0.0;
        if (targetNode.isJunction() && targetNode.isInfiniteSupply()) {
            return Double.POSITIVE_INFINITY;
        }

        double totalIncomingSupply = targetNode.isJunction() && targetNode.isExternalSupply()
                ? targetNode.getExternalSupplyRate()
                : 0.0;

        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(targetNode.id) || edge.inputIndex() != inputPortIndex) {
                continue;
            }
            CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
            if (producer == null) continue;
            if (isInfiniteProducer(graph, producer, new HashSet<>())) {
                return Double.POSITIVE_INFINITY;
            }
            totalIncomingSupply += CoreSolverEdges.getEdgeAllocatedFlow(graph, edge, null);
        }
        return totalIncomingSupply;
    }

    private static boolean isInfiniteProducer(CoreModelGraph graph, CoreModelNode producer, Set<String> visited) {
        if (producer == null || !visited.add(producer.id)) return false;
        if (producer.isInfiniteSupply()) return true;
        if (!producer.isJunction()) return false;
        for (CoreModelGraph.ConnectionEdge inEdge : graph.getConnections()) {
            if (!inEdge.toNodeId().equals(producer.id) || inEdge.inputIndex() != 0) continue;
            CoreModelNode upstream = graph.findNodeById(inEdge.fromNodeId());
            if (isInfiniteProducer(graph, upstream, visited)) return true;
        }
        return false;
    }

    private static final double EPSILON = 1e-7;

    public static double calculateETA(double targetAmount, double netRatePerSec) {
        if (targetAmount <= 0.0) return 0.0;
        if (netRatePerSec <= 1e-9) return Double.POSITIVE_INFINITY;
        return targetAmount / netRatePerSec;
    }

    public static double calculateETA(CoreModelGraph graph, CoreModelNode targetNode, double targetAmount, double netRatePerSec) {
        if (targetAmount <= 0.0) return 0.0;
        if (netRatePerSec <= 1e-9) return Double.POSITIVE_INFINITY;

        double cycleDuration = findUpstreamCycleDuration(graph, targetNode);
        if (cycleDuration > 0.0001) {
            double cycleCapacity = netRatePerSec * cycleDuration;
            if (cycleCapacity > 1e-9) {
                long cycles = (long) Math.ceil((targetAmount / cycleCapacity) - EPSILON);
                return cycles * cycleDuration;
            }
        }
        return targetAmount / netRatePerSec;
    }

    public static double calculateDepletionTime(double supplyAmount, double netOutflowRate) {
        if (supplyAmount <= 0.0) return 0.0;
        if (netOutflowRate <= 1e-9) return Double.POSITIVE_INFINITY;
        return supplyAmount / netOutflowRate;
    }

    public static double calculateDepletionTime(CoreModelGraph graph, CoreModelNode sourceNode, double supplyAmount, double netOutflowRate) {
        if (supplyAmount <= 0.0) return 0.0;
        if (netOutflowRate <= 1e-9) return Double.POSITIVE_INFINITY;

        double cycleDuration = findDownstreamCycleDuration(graph, sourceNode);
        if (cycleDuration > 0.0001) {
            double cycleCapacity = netOutflowRate * cycleDuration;
            if (cycleCapacity > 1e-9) {
                long cycles = (long) Math.ceil((supplyAmount / cycleCapacity) - EPSILON);
                return cycles * cycleDuration;
            }
        }
        return supplyAmount / netOutflowRate;
    }

    public static double findUpstreamCycleDuration(CoreModelGraph graph, CoreModelNode targetNode) {
        if (graph == null || targetNode == null) return 0.0;

        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(targetNode.id);
        visited.add(targetNode.id);

        double maxDuration = 0.0;

        while (!queue.isEmpty()) {
            String currentId = queue.poll();
            maxDuration = Math.max(maxDuration, inspectUpstreamCycleEdges(graph, currentId, visited, queue));
        }
        return maxDuration;
    }

    private static double inspectUpstreamCycleEdges(CoreModelGraph graph, String currentId, Set<String> visited, Queue<String> queue) {
        double maxDuration = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(currentId)) continue;
            CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            if (fromNode == null || !visited.add(fromNode.id)) continue;

            if (fromNode.isJunction()) {
                queue.add(fromNode.id);
            } else {
                maxDuration = Math.max(maxDuration, fromNode.role.getEffectiveDurationSeconds());
            }
        }
        return maxDuration;
    }

    public static double findDownstreamCycleDuration(CoreModelGraph graph, CoreModelNode sourceNode) {
        if (graph == null || sourceNode == null) return 0.0;

        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(sourceNode.id);
        visited.add(sourceNode.id);

        double maxDuration = 0.0;

        while (!queue.isEmpty()) {
            String currentId = queue.poll();
            maxDuration = Math.max(maxDuration, inspectDownstreamCycleEdges(graph, currentId, visited, queue));
        }
        return maxDuration;
    }

    private static double inspectDownstreamCycleEdges(CoreModelGraph graph, String currentId, Set<String> visited, Queue<String> queue) {
        double maxDuration = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.fromNodeId().equals(currentId)) continue;
            CoreModelNode toNode = graph.findNodeById(edge.toNodeId());
            if (toNode == null || !visited.add(toNode.id)) continue;

            if (toNode.isJunction()) {
                queue.add(toNode.id);
            } else {
                maxDuration = Math.max(maxDuration, toNode.role.getEffectiveDurationSeconds());
            }
        }
        return maxDuration;
    }

    private record ConsumerHop(String nodeId, double weight) {}

    public static double calculateNetOutflowRate(CoreModelGraph graph, CoreModelNode sourceNode) {
        if (graph == null || sourceNode == null) return 0.0;

        Queue<ConsumerHop> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();

        queue.add(new ConsumerHop(sourceNode.id, 1.0));
        visited.add(sourceNode.id);

        double totalOutflow = (sourceNode.isFixedDrain() ? sourceNode.getExternalDrainRate() : 0.0);

        while (!queue.isEmpty()) {
            ConsumerHop hop = queue.poll();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (!edge.fromNodeId().equals(hop.nodeId)) {
                    continue;
                }
                totalOutflow += processConsumerEdge(graph, edge, hop, queue, visited);
            }
        }
        return totalOutflow;
    }

    private static double processConsumerEdge(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, ConsumerHop hop, Queue<ConsumerHop> queue, Set<String> visited) {
        CoreModelNode consumer = graph.findNodeById(edge.toNodeId());
        if (consumer == null) return 0.0;

        if (consumer.isJunction()) {
            double drain = consumer.isFixedDrain() ? consumer.getExternalDrainRate() * hop.weight : 0.0;
            if (visited.add(consumer.id)) {
                queue.add(new ConsumerHop(consumer.id, hop.weight));
            }
            return drain;
        }
        if (edge.inputIndex() >= consumer.inputs.size() || !consumer.role.isOperational(graph)) {
            return 0.0;
        }

        CoreModelRecipe.Stack inStack = consumer.inputs.get(edge.inputIndex());
        double cRate = consumer.calculateSingleMachineInputRate(inStack) * consumer.getMachineCount() * consumer.getEfficiency();
        int inDegree = countConsumerPortInDegree(graph, consumer.id, edge.inputIndex());
        return (cRate * hop.weight) / Math.max(1, inDegree);
    }

    private static int countConsumerPortInDegree(CoreModelGraph graph, String consumerId, int inputIndex) {
        int inDegree = 0;
        for (CoreModelGraph.ConnectionEdge inEdge : graph.getConnections()) {
            if (inEdge.toNodeId().equals(consumerId) && inEdge.inputIndex() == inputIndex) {
                inDegree++;
            }
        }
        return inDegree;
    }

    /**
     * Collects all upstream producer nodes feeding into the target node.
     */
    public static Set<CoreModelNode> collectUpstreamNodes(CoreModelGraph graph, CoreModelNode targetNode) {
        Set<CoreModelNode> result = new HashSet<>();
        if (graph == null || targetNode == null) return result;

        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(targetNode.id);
        visited.add(targetNode.id);

        while (!queue.isEmpty()) {
            String currentId = queue.poll();
            collectUpstreamProducerEdges(graph, currentId, visited, queue, result);
        }
        return result;
    }

    private static void collectUpstreamProducerEdges(
            CoreModelGraph graph,
            String currentId,
            Set<String> visited,
            Queue<String> queue,
            Set<CoreModelNode> result
    ) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(currentId)) continue;
            CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            if (fromNode != null && visited.add(fromNode.id)) {
                result.add(fromNode);
                queue.add(fromNode.id);
            }
        }
    }

    /**
     * Calculates the total energy (in EU) consumed by upstream machines during the target batch production.
     */
    public static double calculateTotalEnergyForBatch(CoreModelGraph graph, CoreModelNode targetNode, double targetAmount) {
        return calculateTotalEnergyForBatch(graph, targetNode, 0, targetAmount);
    }

    /**
     * Calculates the total energy (in EU) consumed by upstream machines during the target batch production for a specific port.
     */
    public static double calculateTotalEnergyForBatch(CoreModelGraph graph, CoreModelNode targetNode, int targetPortIndex, double targetAmount) {
        if (graph == null || targetNode == null || targetAmount <= 0.0) return 0.0;
        double netRate = calculateNetInflowRate(graph, targetNode, targetPortIndex);
        double etaSec = calculateETA(graph, targetNode, targetAmount, netRate);
        if (Double.isInfinite(etaSec) || etaSec <= 0.0) return 0.0;

        Set<CoreModelNode> upstreams = collectUpstreamNodes(graph, targetNode);
        double totalEUt = 0.0;
        for (CoreModelNode n : upstreams) {
            if (n.isJunction() || n.isGenerator() || !n.role.isOperational(graph)) continue;
            totalEUt += n.role.getTotalPower() * n.getEfficiency();
        }

        return totalEUt * 20.0 * etaSec;
    }

    /**
     * Calculates total raw materials required across the upstream chain to produce the batch amount.
     */
    public static Map<CoreModelRecipe.Stack, Double> calculateTotalRawMaterialsForBatch(CoreModelGraph graph, CoreModelNode targetNode, double targetAmount) {
        return calculateTotalRawMaterialsForBatch(graph, targetNode, 0, targetAmount);
    }

    /**
     * Calculates total raw materials required across the upstream chain to produce the batch amount for a specific port.
     */
    public static Map<CoreModelRecipe.Stack, Double> calculateTotalRawMaterialsForBatch(CoreModelGraph graph, CoreModelNode targetNode, int targetPortIndex, double targetAmount) {
        Map<CoreModelRecipe.Stack, Double> result = new LinkedHashMap<>();
        if (graph == null || targetNode == null || targetAmount <= 0.0) return result;
        double netRate = calculateNetInflowRate(graph, targetNode, targetPortIndex);
        double etaSec = calculateETA(graph, targetNode, targetAmount, netRate);
        if (Double.isInfinite(etaSec) || etaSec <= 0.0) return result;

        Set<CoreModelNode> upstreams = collectUpstreamNodes(graph, targetNode);
        for (CoreModelNode n : upstreams) {
            if (n.isJunction()) continue;
            processNodeRawMaterialDemands(graph, n, etaSec, result);
        }
        return result;
    }

    private static void processNodeRawMaterialDemands(
            CoreModelGraph graph,
            CoreModelNode node,
            double etaSec,
            Map<CoreModelRecipe.Stack, Double> result
    ) {
        for (int i = 0; i < node.inputs.size(); i++) {
            CoreModelRecipe.Stack inStack = node.inputs.get(i);
            if (inStack == null || hasIncomingEdge(graph, node.id, i)) continue;

            double inputRatePerSec = inStack.amount * node.getNominalCyclesPerSecond();

            accumulateRawMaterialDemand(result, inStack, inputRatePerSec * etaSec);
        }
    }

    private static boolean hasIncomingEdge(CoreModelGraph graph, String nodeId, int inputIndex) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(nodeId) && edge.inputIndex() == inputIndex) {
                return true;
            }
        }
        return false;
    }

    private static void accumulateRawMaterialDemand(Map<CoreModelRecipe.Stack, Double> result, CoreModelRecipe.Stack inStack, double totalNeeded) {
        CoreModelRecipe.Stack canonical = findCanonicalMatchingKey(result.keySet(), inStack);
        if (canonical != null) {
            result.put(canonical, result.get(canonical) + totalNeeded);
        } else {
            result.put(inStack.copy(), totalNeeded);
        }
    }

    private static CoreModelRecipe.Stack findCanonicalMatchingKey(Set<CoreModelRecipe.Stack> keys, CoreModelRecipe.Stack inStack) {
        for (CoreModelRecipe.Stack s : keys) {
            if (s.matchesOrAlternative(inStack)) {
                return s;
            }
        }
        return null;
    }
}


