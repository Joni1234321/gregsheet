package com.gtceu.calcboard;

import net.minecraftforge.common.MinecraftForge;

import java.util.*;

/**
 * Optimizes graph throughput, calculates single/parallel match ratios,
 * and harmonizes integer machine counts and shared machine pool capacity scaling.
 */
public final class ApiSolverHarmonize {

    private ApiSolverHarmonize() {}

    public static void optimizeMaxThroughput(ApiModelGraph graph, boolean preferParallels, boolean integerCounts) {
        if (graph == null) return;
        ApiModelNode anchor = graph.findBaseNode();
        if (anchor == null && !graph.getNodes().isEmpty()) {
            anchor = graph.getNodes().get(0);
        }
        if (anchor == null) return;

        for (ApiModelNode n : graph.getNodes()) {
            ApiModelTypes.Voltage baseTier = n.getRecipeTier();
            ApiModelTypes.Voltage targetTier = ApiModelTypes.Voltage.MAX;
            if (targetTier.ordinal() < baseTier.ordinal()) {
                targetTier = baseTier;
            }
            n.setTargetTier(targetTier);
        }

        ApiSolverBalance.autoRatioFromAnchor(graph, anchor, integerCounts);

        if (preferParallels || integerCounts) {
            for (ApiModelNode n : graph.getNodes()) {
                if (n == anchor && anchor.isBaseNode()) continue;
                applyParallelOptimization(graph, n, preferParallels, integerCounts);
            }
        }
    }

    private static void applyParallelOptimization(ApiModelGraph graph, ApiModelNode n, boolean preferParallels, boolean integerCounts) {
        double count = n.getMachineCount();
        if (preferParallels && count > 1.0) {
            int bestP = findBestParallel(count);
            if (bestP > 1) {
                n.setParallel(bestP);
                count = count / bestP;
                n.setMachineCount(Math.round(count * 100.0) / 100.0);
            }
        }
        n.setMachineCount(ApiSolverBalance.quantizeMachineCount(graph, n, n.getMachineCount(), ApiSolverLinear.Matrix.CountRoundingMode.CEIL, integerCounts));
    }

    private static int findBestParallel(double count) {
        int[] standardParallels = {1, 2, 4, 8, 16, 64, 128, 256};
        int bestP = 1;
        for (int p : standardParallels) {
            if (p <= Math.ceil(count)) {
                bestP = p;
            }
        }
        return bestP;
    }

    public static double calculateConsumerMatchCount(ApiModelGraph graph, ApiModelNode producer, int outPortIdx, ApiModelNode consumer, int inPortIdx) {
        if (graph == null || producer == null || consumer == null) return 1.0;
        if (consumer.isReroute() || consumer.isBoundaryPin()) return 1.0;
        if (outPortIdx < 0 || outPortIdx >= producer.getOutputs().size() || inPortIdx < 0 || inPortIdx >= consumer.getInputs().size()) return 1.0;

        double producedRate;
        if (producer.isReroute()) {
            producedRate = ApiSolverEdges.getEffectiveProducerOutputRate(graph, producer, outPortIdx, null);
        } else {
            ApiModelRecipe.Stack outStack = producer.getOutputs().get(outPortIdx);
            double prodEff = producer.getEfficiency();
            double effFactor = (prodEff > 0.00001) ? prodEff : 1.0;
            producedRate = producer.calculateSingleMachineOutputRate(outStack) * producer.getMachineCount() * effFactor;
        }

        ApiModelRecipe.Stack inStack = consumer.getInputs().get(inPortIdx);
        double singleInRate = consumer.calculateSingleMachineInputRate(inStack);
        if (singleInRate <= 0.0001) return 1.0;

        double existingSupply = calculateAlternateIncomingSupply(graph, consumer, inPortIdx, producer.getId());
        double totalAvailableSupply = producedRate + existingSupply;
        boolean isShared = (graph != null && graph.isNodeInSharedMachineFrame(consumer));
        return ApiSolverBalance.quantizeMachineCount(graph, consumer, totalAvailableSupply / singleInRate, ApiSolverLinear.Matrix.CountRoundingMode.FLOOR, !isShared);
    }

    public static double calculateProducerMatchCount(ApiModelGraph graph, ApiModelNode producer, int outPortIdx, ApiModelNode consumer, int inPortIdx) {
        if (graph == null || producer == null || consumer == null) return 1.0;
        if (producer.isReroute() || producer.isBoundaryPin()) return 1.0;
        if (outPortIdx < 0 || outPortIdx >= producer.getOutputs().size() || inPortIdx < 0 || inPortIdx >= consumer.getInputs().size()) return 1.0;

        double totalDemand;
        if (consumer.isReroute()) {
            totalDemand = ApiSolverEdges.getConnectedConsumerDemand(graph, consumer, inPortIdx);
        } else {
            ApiModelRecipe.Stack inStack = consumer.getInputs().get(inPortIdx);
            totalDemand = consumer.calculateSingleMachineInputRate(inStack) * consumer.getMachineCount();
        }

        double existingSupply = calculateAlternateIncomingSupply(graph, consumer, inPortIdx, producer.getId());
        double remainingDemand = Math.max(0.0, totalDemand - existingSupply);
        ApiModelRecipe.Stack outStack = producer.getOutputs().get(outPortIdx);
        double prodEff = (producer.getEfficiency() > 0.00001) ? producer.getEfficiency() : 1.0;
        double singleOutRate = producer.calculateSingleMachineOutputRate(outStack) * prodEff;
        if (singleOutRate <= 0.0001) return 1.0;

        boolean isShared = (graph != null && graph.isNodeInSharedMachineFrame(producer));
        return ApiSolverBalance.quantizeMachineCount(graph, producer, remainingDemand / singleOutRate, ApiSolverLinear.Matrix.CountRoundingMode.CEIL, !isShared);
    }

    private static double calculateAlternateIncomingSupply(ApiModelGraph graph, ApiModelNode consumer, int inPortIdx, String excludedProducerId) {
        double existingSupply = 0.0;
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(consumer.getId()) || edge.inputIndex() != inPortIdx) continue;
            if (edge.fromNodeId().equals(excludedProducerId)) continue;

            ApiModelNode otherProd = graph.findNodeById(edge.fromNodeId());
            if (otherProd == null || edge.outputIndex() < 0 || edge.outputIndex() >= otherProd.getOutputs().size()) continue;

            double pRate = ApiSolverEdges.getEffectiveProducerOutputRate(graph, otherProd, edge.outputIndex(), null);
            int outDegree = countPortOutDegree(graph, otherProd.getId(), edge.outputIndex());
            existingSupply += pRate / Math.max(1, outDegree);
        }
        return existingSupply;
    }

    private static int countPortOutDegree(ApiModelGraph graph, String producerId, int outputIndex) {
        int outDegree = 0;
        for (ApiModelGraph.ConnectionEdge outEdge : graph.getConnections()) {
            if (outEdge.fromNodeId().equals(producerId) && outEdge.outputIndex() == outputIndex) {
                outDegree++;
            }
        }
        return outDegree;
    }

    public static double findPerfectHarmonizedAnchorCount(ApiModelGraph graph, ApiModelNode anchor) {
        if (graph == null || anchor == null || graph.getNodes().isEmpty()) return 1.0;

        Map<String, Double> originalCounts = new HashMap<>();
        for (ApiModelNode n : graph.getNodes()) {
            originalCounts.put(n.getId(), n.getMachineCount());
        }

        anchor.setMachineCount(1.0);
        ApiSolverBalance.autoRatioFromAnchor(graph, anchor, false);

        Map<String, Double> baseRatios = new HashMap<>();
        for (ApiModelNode n : graph.getNodes()) {
            if (!n.isReroute()) {
                baseRatios.put(n.getId(), n.getMachineCount());
            }
        }

        for (Map.Entry<String, Double> e : originalCounts.entrySet()) {
            ApiModelNode n = graph.findNodeById(e.getKey());
            if (n != null) n.setMachineCount(e.getValue());
        }

        int configuredMaxScale = 16;
        double configuredTolerance = 0.02;
        try {
            configuredMaxScale = ApiStorage.getInstance().getMaxHarmonizeScale();
            configuredTolerance = ApiStorage.getInstance().getHarmonizeSurplusTolerance();
        } catch (Throwable ignored) {}

        int maxScale = Math.max(1, configuredMaxScale);
        double tolerance = Math.max(0.0, configuredTolerance);

        for (int scale = 1; scale <= maxScale; scale++) {
            if (isScaleHarmonizedMatch(baseRatios.values(), scale, tolerance)) {
                return (double) scale;
            }
        }

        int bestScale = 1;
        double bestScore = Double.MAX_VALUE;

        for (int scale = 1; scale <= maxScale; scale++) {
            double score = computeScaleScore(baseRatios.values(), scale, tolerance);
            if (score < bestScore) {
                bestScore = score;
                bestScale = scale;
            }
        }

        return (double) bestScale;
    }

    private static boolean isScaleHarmonizedMatch(Collection<Double> baseRatios, int scale, double tolerance) {
        for (double r : baseRatios) {
            if (r <= 1e-4) continue;
            double scaled = r * scale;
            if (!isScaledValueTolerable(scaled, tolerance)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isScaledValueTolerable(double scaled, double tolerance) {
        if (tolerance <= 1e-5) {
            return Math.abs(scaled - Math.round(scaled)) <= 0.005;
        }
        if (scaled < 0.8) return true;
        double nearestInt = Math.max(1.0, Math.round(scaled));
        return Math.abs(scaled - nearestInt) / scaled <= tolerance;
    }

    private static double computeScaleScore(Collection<Double> baseRatios, int scale, double tolerance) {
        double totalError = 0.0;
        double maxMajorError = 0.0;
        double totalMachines = 0.0;

        for (double r : baseRatios) {
            if (r <= 1e-4) continue;
            double scaled = r * scale;
            double nearestInt = Math.max(1.0, Math.round(scaled));
            double err = Math.abs(scaled - nearestInt) / Math.max(1.0, scaled);
            if (scaled >= 0.8) {
                maxMajorError = Math.max(maxMajorError, err);
            }
            totalError += err;
            totalMachines += nearestInt;
        }

        double tolerancePenalty = (maxMajorError <= tolerance) ? 0.0 : (maxMajorError - tolerance) * 100.0;
        return tolerancePenalty + (totalError * 10.0) + (totalMachines * 0.1);
    }

    public static ApiSolverBalance.Result autoRatioHarmonized(ApiModelGraph graph, ApiModelNode anchor) {
        if (graph == null || anchor == null) {
            return new ApiSolverBalance.Result(0, Collections.emptySet(), false);
        }
        double harmonizedAnchorCount = findPerfectHarmonizedAnchorCount(graph, anchor);
        anchor.setMachineCount(harmonizedAnchorCount);
        return ApiSolverBalance.autoRatioFromAnchor(graph, anchor, true);
    }

    public static int autoRatioFromSharedPool(ApiModelGraph graph, ApiModelBox poolFrame, double targetMachines, ApiSolverBalance.Mode mode) {
        if (graph == null || poolFrame == null || graph.getNodes().isEmpty()) return 0;
        if (!poolFrame.isSharedMachineFrame()) return 0;

        List<ApiModelNode> poolNodes = getOperationalPoolNodes(graph, poolFrame);
        if (poolNodes.isEmpty()) return 0;

        double currentDuty = computePoolDuty(poolNodes);
        if (currentDuty <= 0.00001) return 0;

        double target = Math.max(0.01, targetMachines);
        double scale = target / currentDuty;

        List<String> poolNodeIds = poolNodes.stream().map(ApiModelNode::getId).toList();
        Set<String> connectedIds = ApiSolverTopology.findConnectedComponent(graph, poolNodeIds);
        if (connectedIds.isEmpty()) return 0;

        ApiSolverBalance.Mode effectiveMode = mode != null ? mode : ApiSolverBalance.Mode.INTEGER_CEIL;
        int changedCount = applyPoolScaling(graph, poolFrame, connectedIds, scale, effectiveMode);

        if (changedCount > 0) {
            postSolveEvent(graph);
        }
        return changedCount;
    }

    /**
     * Synchronizes operating machine counts of all recipes inside a shared machine pool
     * to match connected external supply and demand flows.
     *
     * @param graph     active flow graph containing the pool and connections
     * @param poolFrame target shared machine pool frame
     * @return number of internal sub-nodes whose machine counts were modified
     */
    public static int syncSharedPoolToDemand(ApiModelGraph graph, ApiModelBox poolFrame) {
        if (graph == null || poolFrame == null || graph.getNodes().isEmpty()) return 0;
        if (!poolFrame.isSharedMachineFrame()) return 0;

        List<ApiModelNode> subNodes = poolFrame.getSubNodes(graph);
        if (subNodes.isEmpty()) return 0;

        int changed = 0;
        for (ApiModelNode sub : subNodes) {
            if (sub == null || sub.isReroute() || !sub.isOperational(graph)) continue;
            double target = computeSubNodeDemandMatch(graph, poolFrame, sub);
            if (target > 0.0 && Math.abs(sub.getMachineCount() - target) > 0.0001) {
                sub.setMachineCount(target);
                changed++;
            }
        }

        if (changed > 0) {
            postSolveEvent(graph);
        }
        return changed;
    }

    private static double computeSubNodeDemandMatch(ApiModelGraph graph, ApiModelBox poolFrame, ApiModelNode sub) {
        List<ApiModelGraph.ConnectionEdge> externalOutEdges = new ArrayList<>();
        List<ApiModelGraph.ConnectionEdge> externalInEdges = new ArrayList<>();

        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(sub.getId()) && !poolFrame.containsNode(edge.toNodeId())) {
                externalOutEdges.add(edge);
            } else if (edge.toNodeId().equals(sub.getId()) && !poolFrame.containsNode(edge.fromNodeId())) {
                externalInEdges.add(edge);
            }
        }

        if (!externalOutEdges.isEmpty()) {
            return computeDemandFromOutputs(graph, sub, externalOutEdges);
        }
        if (!externalInEdges.isEmpty()) {
            return computeSupplyFromInputs(graph, sub, externalInEdges);
        }
        return -1.0;
    }

    private static double computeDemandFromOutputs(ApiModelGraph graph, ApiModelNode sub, List<ApiModelGraph.ConnectionEdge> outEdges) {
        Map<Integer, Double> portRemainingDemands = new HashMap<>();
        for (ApiModelGraph.ConnectionEdge edge : outEdges) {
            int outIdx = edge.outputIndex();
            ApiModelNode consumer = graph.findNodeById(edge.toNodeId());
            if (consumer == null) continue;

            double remaining = calculateConsumerRemainingDemand(graph, sub.getId(), consumer, edge.inputIndex());
            portRemainingDemands.merge(outIdx, remaining, Double::sum);
        }

        double maxCount = 0.0;
        double prodEff = sub.getEfficiency() > 0.00001 ? sub.getEfficiency() : 1.0;

        for (Map.Entry<Integer, Double> entry : portRemainingDemands.entrySet()) {
            int outIdx = entry.getKey();
            if (outIdx < 0 || outIdx >= sub.getOutputs().size()) continue;

            ApiModelRecipe.Stack outStack = sub.getOutputs().get(outIdx);
            double singleOutRate = sub.calculateSingleMachineOutputRate(outStack) * prodEff;
            if (singleOutRate <= 0.0001) continue;

            double required = entry.getValue() / singleOutRate;
            maxCount = Math.max(maxCount, required);
        }

        if (maxCount <= 0.0) return -1.0;
        return ApiSolverBalance.quantizeMachineCount(graph, sub, maxCount, ApiSolverLinear.Matrix.CountRoundingMode.CEIL, false);
    }

    private static double calculateConsumerRemainingDemand(ApiModelGraph graph, String producerId, ApiModelNode consumer, int inPortIdx) {
        double totalDemand;
        if (consumer.isReroute()) {
            totalDemand = ApiSolverEdges.getConnectedConsumerDemand(graph, consumer, inPortIdx);
        } else {
            if (inPortIdx < 0 || inPortIdx >= consumer.getInputs().size()) return 0.0;
            ApiModelRecipe.Stack inStack = consumer.getInputs().get(inPortIdx);
            totalDemand = consumer.calculateSingleMachineInputRate(inStack) * consumer.getMachineCount();
        }

        double existingSupply = calculateAlternateIncomingSupply(graph, consumer, inPortIdx, producerId);
        return Math.max(0.0, totalDemand - existingSupply);
    }

    private static double computeSupplyFromInputs(ApiModelGraph graph, ApiModelNode sub, List<ApiModelGraph.ConnectionEdge> inEdges) {
        Map<Integer, Double> portSupplies = new HashMap<>();
        for (ApiModelGraph.ConnectionEdge edge : inEdges) {
            int inIdx = edge.inputIndex();
            ApiModelNode producer = graph.findNodeById(edge.fromNodeId());
            if (producer == null) continue;

            double rate = calculateIncomingSupplyRate(graph, producer, edge.outputIndex());
            int outDegree = countPortOutDegree(graph, producer.getId(), edge.outputIndex());
            portSupplies.merge(inIdx, rate / Math.max(1, outDegree), Double::sum);
        }

        double maxCount = 0.0;
        for (Map.Entry<Integer, Double> entry : portSupplies.entrySet()) {
            int inIdx = entry.getKey();
            if (inIdx < 0 || inIdx >= sub.getInputs().size()) continue;

            ApiModelRecipe.Stack inStack = sub.getInputs().get(inIdx);
            double singleInRate = sub.calculateSingleMachineInputRate(inStack);
            if (singleInRate <= 0.0001) continue;

            double required = entry.getValue() / singleInRate;
            maxCount = Math.max(maxCount, required);
        }

        if (maxCount <= 0.0) return -1.0;
        return ApiSolverBalance.quantizeMachineCount(graph, sub, maxCount, ApiSolverLinear.Matrix.CountRoundingMode.FLOOR, false);
    }

    private static double calculateIncomingSupplyRate(ApiModelGraph graph, ApiModelNode producer, int outIdx) {
        if (producer.isReroute()) {
            return ApiSolverEdges.getEffectiveProducerOutputRate(graph, producer, outIdx, null);
        }
        if (outIdx < 0 || outIdx >= producer.getOutputs().size()) return 0.0;
        ApiModelRecipe.Stack outStack = producer.getOutputs().get(outIdx);
        double prodEff = producer.getEfficiency() > 0.00001 ? producer.getEfficiency() : 1.0;
        return producer.calculateSingleMachineOutputRate(outStack) * producer.getMachineCount() * prodEff;
    }

    private static List<ApiModelNode> getOperationalPoolNodes(ApiModelGraph graph, ApiModelBox poolFrame) {
        List<ApiModelNode> enclosed = poolFrame.getEnclosedNodes(graph);
        List<ApiModelNode> operational = new ArrayList<>();
        for (ApiModelNode n : enclosed) {
            if (n != null && !n.isReroute() && n.isOperational(graph)) {
                operational.add(n);
            }
        }
        return operational;
    }

    private static double computePoolDuty(List<ApiModelNode> poolNodes) {
        double duty = 0.0;
        for (ApiModelNode n : poolNodes) {
            duty += n.getMachineCount();
        }
        return duty;
    }

    private static int applyPoolScaling(ApiModelGraph graph, ApiModelBox poolFrame, Set<String> connectedIds, double scale, ApiSolverBalance.Mode mode) {
        return switch (mode) {
            case FRACTIONAL -> applyFractionalPoolScaling(graph, connectedIds, scale);
            case INTEGER_CEIL -> applyIntegerCeilPoolScaling(graph, poolFrame, connectedIds, scale);
            case HARMONIZED -> applyHarmonizedPoolScaling(graph, poolFrame, connectedIds, scale);
        };
    }

    private static int applyFractionalPoolScaling(ApiModelGraph graph, Set<String> connectedIds, double scale) {
        int changed = 0;
        for (String id : connectedIds) {
            ApiModelNode n = graph.findNodeById(id);
            if (n != null && !n.isReroute() && updateNodeCount(n, roundFractional(n.getMachineCount() * scale))) {
                changed++;
            }
        }
        return changed;
    }

    private static int applyIntegerCeilPoolScaling(ApiModelGraph graph, ApiModelBox poolFrame, Set<String> connectedIds, double scale) {
        int changed = 0;
        for (String id : connectedIds) {
            ApiModelNode n = graph.findNodeById(id);
            if (n == null || n.isReroute()) continue;

            double targetCount = isNodeInPool(poolFrame, n)
                    ? roundFractional(n.getMachineCount() * scale)
                    : Math.max(1.0, Math.ceil(n.getMachineCount() * scale - 0.00001));

            if (updateNodeCount(n, targetCount)) {
                changed++;
            }
        }
        return changed;
    }

    private static int applyHarmonizedPoolScaling(ApiModelGraph graph, ApiModelBox poolFrame, Set<String> connectedIds, double baseScale) {
        int multiplier = findBestHarmonizedMultiplier(graph, poolFrame, connectedIds, baseScale);
        double effectiveScale = baseScale * multiplier;

        int changed = 0;
        for (String id : connectedIds) {
            ApiModelNode n = graph.findNodeById(id);
            if (n == null || n.isReroute()) continue;

            double targetCount = isNodeInPool(poolFrame, n)
                    ? roundFractional(n.getMachineCount() * effectiveScale)
                    : Math.max(1.0, (double) Math.round(n.getMachineCount() * effectiveScale));

            if (updateNodeCount(n, targetCount)) {
                changed++;
            }
        }
        return changed;
    }

    private static boolean isNodeInPool(ApiModelBox poolFrame, ApiModelNode node) {
        return poolFrame.containsNode(node.getId()) || poolFrame.isPointInside(node.getPosX(), node.getPosY());
    }

    private static double roundFractional(double value) {
        return Math.max(0.0001, Math.round(value * 10000.0) / 10000.0);
    }

    private static boolean updateNodeCount(ApiModelNode node, double newCount) {
        double oldCount = node.getMachineCount();
        if (Math.abs(oldCount - newCount) > 0.0001) {
            node.setMachineCount(newCount);
            return true;
        }
        return false;
    }

    private static int findBestHarmonizedMultiplier(ApiModelGraph graph, ApiModelBox poolFrame, Set<String> connectedIds, double baseScale) {
        int maxScale = 16;
        double tolerance = 0.02;
        try {
            maxScale = Math.max(1, ApiStorage.getInstance().getMaxHarmonizeScale());
            tolerance = Math.max(0.0, ApiStorage.getInstance().getHarmonizeSurplusTolerance());
        } catch (Throwable ignored) {}

        List<ApiModelNode> externalNodes = getExternalOperationalNodes(graph, poolFrame, connectedIds);
        if (externalNodes.isEmpty()) return 1;

        for (int k = 1; k <= maxScale; k++) {
            if (isHarmonizedMatch(externalNodes, baseScale * k, tolerance)) {
                return k;
            }
        }
        return findBestScoredMultiplier(externalNodes, baseScale, maxScale, tolerance);
    }

    private static List<ApiModelNode> getExternalOperationalNodes(ApiModelGraph graph, ApiModelBox poolFrame, Set<String> connectedIds) {
        List<ApiModelNode> external = new ArrayList<>();
        for (String id : connectedIds) {
            ApiModelNode n = graph.findNodeById(id);
            if (n != null && !n.isReroute() && !isNodeInPool(poolFrame, n)) {
                external.add(n);
            }
        }
        return external;
    }

    private static boolean isHarmonizedMatch(List<ApiModelNode> nodes, double scale, double tolerance) {
        for (ApiModelNode n : nodes) {
            double scaled = n.getMachineCount() * scale;
            if (scaled <= 1e-4) continue;
            if (tolerance <= 1e-5) {
                if (Math.abs(scaled - Math.round(scaled)) > 0.005) return false;
            } else if (scaled >= 0.8) {
                double nearestInt = Math.max(1.0, Math.round(scaled));
                if (Math.abs(scaled - nearestInt) / scaled > tolerance) return false;
            }
        }
        return true;
    }

    private static int findBestScoredMultiplier(List<ApiModelNode> nodes, double baseScale, int maxScale, double tolerance) {
        int bestScale = 1;
        double bestScore = Double.MAX_VALUE;

        for (int k = 1; k <= maxScale; k++) {
            double score = evaluateHarmonizeMultiplierScore(nodes, baseScale * k, tolerance);
            if (score < bestScore) {
                bestScore = score;
                bestScale = k;
            }
        }
        return bestScale;
    }

    private static double evaluateHarmonizeMultiplierScore(List<ApiModelNode> nodes, double scale, double tolerance) {
        double totalError = 0.0;
        double maxMajorError = 0.0;
        double totalMachines = 0.0;

        for (ApiModelNode n : nodes) {
            double scaled = n.getMachineCount() * scale;
            if (scaled <= 1e-4) continue;

            double nearestInt = Math.max(1.0, Math.round(scaled));
            double err = Math.abs(scaled - nearestInt) / Math.max(1.0, scaled);
            if (scaled >= 0.8) {
                maxMajorError = Math.max(maxMajorError, err);
            }
            totalError += err;
            totalMachines += nearestInt;
        }

        double tolerancePenalty = (maxMajorError <= tolerance) ? 0.0 : (maxMajorError - tolerance) * 100.0;
        return tolerancePenalty + (totalError * 10.0) + (totalMachines * 0.1);
    }

    private static void postSolveEvent(ApiModelGraph graph) {
        try {
            MinecraftForge.EVENT_BUS.post(new ApiModelEvents.Graph.PostSolve(graph));
        } catch (Throwable ignored) {}
    }
}
