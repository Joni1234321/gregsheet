package com.gtceu.calcboard;

import net.minecraftforge.common.MinecraftForge;

import java.util.*;

/**
 * Optimizes graph throughput, calculates single/parallel match ratios,
 * and harmonizes integer machine counts and shared machine pool capacity scaling.
 */
public final class CoreSolverHarmonize {

    private CoreSolverHarmonize() {}

    public static void optimizeMaxThroughput(CoreModelGraph graph, boolean preferParallels, boolean integerCounts) {
        if (graph == null) return;
        CoreModelNode anchor = graph.findBaseNode();
        if (anchor == null && !graph.getNodes().isEmpty()) {
            anchor = graph.getNodes().get(0);
        }
        if (anchor == null) return;

        for (CoreModelNode n : graph.getNodes()) {
            CoreModelTypes.Voltage baseTier = n.getRecipeTier();
            CoreModelTypes.Voltage targetTier = CoreModelTypes.Voltage.MAX;
            if (targetTier.ordinal() < baseTier.ordinal()) {
                targetTier = baseTier;
            }
            n.setTargetTier(targetTier);
        }

        CoreSolverBalance.autoRatioFromAnchor(graph, anchor, integerCounts);

        if (preferParallels || integerCounts) {
            for (CoreModelNode n : graph.getNodes()) {
                if (n == anchor && anchor.isBaseNode()) continue;
                applyParallelOptimization(graph, n, preferParallels, integerCounts);
            }
        }
    }

    private static void applyParallelOptimization(CoreModelGraph graph, CoreModelNode n, boolean preferParallels, boolean integerCounts) {
        double count = n.getMachineCount();
        if (preferParallels && count > 1.0) {
            int bestP = findBestParallel(count);
            if (bestP > 1) {
                n.setParallel(bestP);
                count = count / bestP;
                n.setMachineCount(Math.round(count * 100.0) / 100.0);
            }
        }
        n.setMachineCount(CoreSolverBalance.quantizeMachineCount(graph, n, n.getMachineCount(), CoreSolverLinear.Matrix.CountRoundingMode.CEIL, integerCounts));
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

    public static double calculateConsumerMatchCount(CoreModelGraph graph, CoreModelNode producer, int outPortIdx, CoreModelNode consumer, int inPortIdx) {
        if (graph == null || producer == null || consumer == null) return 1.0;
        if (consumer.isReroute() || consumer.isBoundaryPin()) return 1.0;
        if (outPortIdx < 0 || outPortIdx >= producer.getOutputs().size() || inPortIdx < 0 || inPortIdx >= consumer.getInputs().size()) return 1.0;

        double producedRate;
        if (producer.isReroute()) {
            producedRate = CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, outPortIdx, null);
        } else {
            CoreModelRecipe.Stack outStack = producer.getOutputs().get(outPortIdx);
            double prodEff = producer.getEfficiency();
            double effFactor = (prodEff > 0.00001) ? prodEff : 1.0;
            producedRate = producer.calculateSingleMachineOutputRate(outStack) * producer.getMachineCount() * effFactor;
        }

        CoreModelRecipe.Stack inStack = consumer.getInputs().get(inPortIdx);
        double singleInRate = consumer.calculateSingleMachineInputRate(inStack);
        if (singleInRate <= 0.0001) return 1.0;

        double existingSupply = calculateAlternateIncomingSupply(graph, consumer, inPortIdx, producer.getId());
        double totalAvailableSupply = producedRate + existingSupply;
        boolean isShared = (graph != null && graph.isNodeInSharedMachineFrame(consumer));
        return CoreSolverBalance.quantizeMachineCount(graph, consumer, totalAvailableSupply / singleInRate, CoreSolverLinear.Matrix.CountRoundingMode.FLOOR, !isShared);
    }

    public static double calculateProducerMatchCount(CoreModelGraph graph, CoreModelNode producer, int outPortIdx, CoreModelNode consumer, int inPortIdx) {
        if (graph == null || producer == null || consumer == null) return 1.0;
        if (producer.isReroute() || producer.isBoundaryPin()) return 1.0;
        if (outPortIdx < 0 || outPortIdx >= producer.getOutputs().size() || inPortIdx < 0 || inPortIdx >= consumer.getInputs().size()) return 1.0;

        double totalDemand;
        if (consumer.isReroute()) {
            totalDemand = CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, inPortIdx);
        } else {
            CoreModelRecipe.Stack inStack = consumer.getInputs().get(inPortIdx);
            totalDemand = consumer.calculateSingleMachineInputRate(inStack) * consumer.getMachineCount();
        }

        double existingSupply = calculateAlternateIncomingSupply(graph, consumer, inPortIdx, producer.getId());
        double remainingDemand = Math.max(0.0, totalDemand - existingSupply);
        CoreModelRecipe.Stack outStack = producer.getOutputs().get(outPortIdx);
        double prodEff = (producer.getEfficiency() > 0.00001) ? producer.getEfficiency() : 1.0;
        double singleOutRate = producer.calculateSingleMachineOutputRate(outStack) * prodEff;
        if (singleOutRate <= 0.0001) return 1.0;

        boolean isShared = (graph != null && graph.isNodeInSharedMachineFrame(producer));
        return CoreSolverBalance.quantizeMachineCount(graph, producer, remainingDemand / singleOutRate, CoreSolverLinear.Matrix.CountRoundingMode.CEIL, !isShared);
    }

    private static double calculateAlternateIncomingSupply(CoreModelGraph graph, CoreModelNode consumer, int inPortIdx, String excludedProducerId) {
        double existingSupply = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(consumer.getId()) || edge.inputIndex() != inPortIdx) continue;
            if (edge.fromNodeId().equals(excludedProducerId)) continue;

            CoreModelNode otherProd = graph.findNodeById(edge.fromNodeId());
            if (otherProd == null || edge.outputIndex() < 0 || edge.outputIndex() >= otherProd.getOutputs().size()) continue;

            double pRate = CoreSolverEdges.getEffectiveProducerOutputRate(graph, otherProd, edge.outputIndex(), null);
            int outDegree = countPortOutDegree(graph, otherProd.getId(), edge.outputIndex());
            existingSupply += pRate / Math.max(1, outDegree);
        }
        return existingSupply;
    }

    private static int countPortOutDegree(CoreModelGraph graph, String producerId, int outputIndex) {
        int outDegree = 0;
        for (CoreModelGraph.ConnectionEdge outEdge : graph.getConnections()) {
            if (outEdge.fromNodeId().equals(producerId) && outEdge.outputIndex() == outputIndex) {
                outDegree++;
            }
        }
        return outDegree;
    }

    public static double findPerfectHarmonizedAnchorCount(CoreModelGraph graph, CoreModelNode anchor) {
        if (graph == null || anchor == null || graph.getNodes().isEmpty()) return 1.0;

        Map<String, Double> originalCounts = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) {
            originalCounts.put(n.getId(), n.getMachineCount());
        }

        anchor.setMachineCount(1.0);
        CoreSolverBalance.autoRatioFromAnchor(graph, anchor, false);

        Map<String, Double> baseRatios = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) {
            if (!n.isReroute()) {
                baseRatios.put(n.getId(), n.getMachineCount());
            }
        }

        for (Map.Entry<String, Double> e : originalCounts.entrySet()) {
            CoreModelNode n = graph.findNodeById(e.getKey());
            if (n != null) n.setMachineCount(e.getValue());
        }

        int configuredMaxScale = 16;
        double configuredTolerance = 0.02;
        try {
            configuredMaxScale = CoreStorage.getInstance().getMaxHarmonizeScale();
            configuredTolerance = CoreStorage.getInstance().getHarmonizeSurplusTolerance();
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

    public static CoreSolverBalance.Result autoRatioHarmonized(CoreModelGraph graph, CoreModelNode anchor) {
        if (graph == null || anchor == null) {
            return new CoreSolverBalance.Result(0, Collections.emptySet(), false);
        }
        double harmonizedAnchorCount = findPerfectHarmonizedAnchorCount(graph, anchor);
        anchor.setMachineCount(harmonizedAnchorCount);
        return CoreSolverBalance.autoRatioFromAnchor(graph, anchor, true);
    }

    public static int autoRatioFromSharedPool(CoreModelGraph graph, CoreModelBox poolFrame, double targetMachines, CoreSolverBalance.Mode mode) {
        if (graph == null || poolFrame == null || graph.getNodes().isEmpty()) return 0;
        if (!poolFrame.isSharedMachineFrame()) return 0;

        List<CoreModelNode> poolNodes = getOperationalPoolNodes(graph, poolFrame);
        if (poolNodes.isEmpty()) return 0;

        double currentDuty = computePoolDuty(poolNodes);
        if (currentDuty <= 0.00001) return 0;

        double target = Math.max(0.01, targetMachines);
        double scale = target / currentDuty;

        List<String> poolNodeIds = poolNodes.stream().map(CoreModelNode::getId).toList();
        Set<String> connectedIds = CoreSolverTopology.findConnectedComponent(graph, poolNodeIds);
        if (connectedIds.isEmpty()) return 0;

        CoreSolverBalance.Mode effectiveMode = mode != null ? mode : CoreSolverBalance.Mode.INTEGER_CEIL;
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
    public static int syncSharedPoolToDemand(CoreModelGraph graph, CoreModelBox poolFrame) {
        if (graph == null || poolFrame == null || graph.getNodes().isEmpty()) return 0;
        if (!poolFrame.isSharedMachineFrame()) return 0;

        List<CoreModelNode> subNodes = poolFrame.getSubNodes(graph);
        if (subNodes.isEmpty()) return 0;

        int changed = 0;
        for (CoreModelNode sub : subNodes) {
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

    private static double computeSubNodeDemandMatch(CoreModelGraph graph, CoreModelBox poolFrame, CoreModelNode sub) {
        List<CoreModelGraph.ConnectionEdge> externalOutEdges = new ArrayList<>();
        List<CoreModelGraph.ConnectionEdge> externalInEdges = new ArrayList<>();

        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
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

    private static double computeDemandFromOutputs(CoreModelGraph graph, CoreModelNode sub, List<CoreModelGraph.ConnectionEdge> outEdges) {
        Map<Integer, Double> portRemainingDemands = new HashMap<>();
        for (CoreModelGraph.ConnectionEdge edge : outEdges) {
            int outIdx = edge.outputIndex();
            CoreModelNode consumer = graph.findNodeById(edge.toNodeId());
            if (consumer == null) continue;

            double remaining = calculateConsumerRemainingDemand(graph, sub.getId(), consumer, edge.inputIndex());
            portRemainingDemands.merge(outIdx, remaining, Double::sum);
        }

        double maxCount = 0.0;
        double prodEff = sub.getEfficiency() > 0.00001 ? sub.getEfficiency() : 1.0;

        for (Map.Entry<Integer, Double> entry : portRemainingDemands.entrySet()) {
            int outIdx = entry.getKey();
            if (outIdx < 0 || outIdx >= sub.getOutputs().size()) continue;

            CoreModelRecipe.Stack outStack = sub.getOutputs().get(outIdx);
            double singleOutRate = sub.calculateSingleMachineOutputRate(outStack) * prodEff;
            if (singleOutRate <= 0.0001) continue;

            double required = entry.getValue() / singleOutRate;
            maxCount = Math.max(maxCount, required);
        }

        if (maxCount <= 0.0) return -1.0;
        return CoreSolverBalance.quantizeMachineCount(graph, sub, maxCount, CoreSolverLinear.Matrix.CountRoundingMode.CEIL, false);
    }

    private static double calculateConsumerRemainingDemand(CoreModelGraph graph, String producerId, CoreModelNode consumer, int inPortIdx) {
        double totalDemand;
        if (consumer.isReroute()) {
            totalDemand = CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, inPortIdx);
        } else {
            if (inPortIdx < 0 || inPortIdx >= consumer.getInputs().size()) return 0.0;
            CoreModelRecipe.Stack inStack = consumer.getInputs().get(inPortIdx);
            totalDemand = consumer.calculateSingleMachineInputRate(inStack) * consumer.getMachineCount();
        }

        double existingSupply = calculateAlternateIncomingSupply(graph, consumer, inPortIdx, producerId);
        return Math.max(0.0, totalDemand - existingSupply);
    }

    private static double computeSupplyFromInputs(CoreModelGraph graph, CoreModelNode sub, List<CoreModelGraph.ConnectionEdge> inEdges) {
        Map<Integer, Double> portSupplies = new HashMap<>();
        for (CoreModelGraph.ConnectionEdge edge : inEdges) {
            int inIdx = edge.inputIndex();
            CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
            if (producer == null) continue;

            double rate = calculateIncomingSupplyRate(graph, producer, edge.outputIndex());
            int outDegree = countPortOutDegree(graph, producer.getId(), edge.outputIndex());
            portSupplies.merge(inIdx, rate / Math.max(1, outDegree), Double::sum);
        }

        double maxCount = 0.0;
        for (Map.Entry<Integer, Double> entry : portSupplies.entrySet()) {
            int inIdx = entry.getKey();
            if (inIdx < 0 || inIdx >= sub.getInputs().size()) continue;

            CoreModelRecipe.Stack inStack = sub.getInputs().get(inIdx);
            double singleInRate = sub.calculateSingleMachineInputRate(inStack);
            if (singleInRate <= 0.0001) continue;

            double required = entry.getValue() / singleInRate;
            maxCount = Math.max(maxCount, required);
        }

        if (maxCount <= 0.0) return -1.0;
        return CoreSolverBalance.quantizeMachineCount(graph, sub, maxCount, CoreSolverLinear.Matrix.CountRoundingMode.FLOOR, false);
    }

    private static double calculateIncomingSupplyRate(CoreModelGraph graph, CoreModelNode producer, int outIdx) {
        if (producer.isReroute()) {
            return CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, outIdx, null);
        }
        if (outIdx < 0 || outIdx >= producer.getOutputs().size()) return 0.0;
        CoreModelRecipe.Stack outStack = producer.getOutputs().get(outIdx);
        double prodEff = producer.getEfficiency() > 0.00001 ? producer.getEfficiency() : 1.0;
        return producer.calculateSingleMachineOutputRate(outStack) * producer.getMachineCount() * prodEff;
    }

    private static List<CoreModelNode> getOperationalPoolNodes(CoreModelGraph graph, CoreModelBox poolFrame) {
        List<CoreModelNode> enclosed = poolFrame.getEnclosedNodes(graph);
        List<CoreModelNode> operational = new ArrayList<>();
        for (CoreModelNode n : enclosed) {
            if (n != null && !n.isReroute() && n.isOperational(graph)) {
                operational.add(n);
            }
        }
        return operational;
    }

    private static double computePoolDuty(List<CoreModelNode> poolNodes) {
        double duty = 0.0;
        for (CoreModelNode n : poolNodes) {
            duty += n.getMachineCount();
        }
        return duty;
    }

    private static int applyPoolScaling(CoreModelGraph graph, CoreModelBox poolFrame, Set<String> connectedIds, double scale, CoreSolverBalance.Mode mode) {
        return switch (mode) {
            case FRACTIONAL -> applyFractionalPoolScaling(graph, connectedIds, scale);
            case INTEGER_CEIL -> applyIntegerCeilPoolScaling(graph, poolFrame, connectedIds, scale);
            case HARMONIZED -> applyHarmonizedPoolScaling(graph, poolFrame, connectedIds, scale);
        };
    }

    private static int applyFractionalPoolScaling(CoreModelGraph graph, Set<String> connectedIds, double scale) {
        int changed = 0;
        for (String id : connectedIds) {
            CoreModelNode n = graph.findNodeById(id);
            if (n != null && !n.isReroute() && updateNodeCount(n, roundFractional(n.getMachineCount() * scale))) {
                changed++;
            }
        }
        return changed;
    }

    private static int applyIntegerCeilPoolScaling(CoreModelGraph graph, CoreModelBox poolFrame, Set<String> connectedIds, double scale) {
        int changed = 0;
        for (String id : connectedIds) {
            CoreModelNode n = graph.findNodeById(id);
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

    private static int applyHarmonizedPoolScaling(CoreModelGraph graph, CoreModelBox poolFrame, Set<String> connectedIds, double baseScale) {
        int multiplier = findBestHarmonizedMultiplier(graph, poolFrame, connectedIds, baseScale);
        double effectiveScale = baseScale * multiplier;

        int changed = 0;
        for (String id : connectedIds) {
            CoreModelNode n = graph.findNodeById(id);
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

    private static boolean isNodeInPool(CoreModelBox poolFrame, CoreModelNode node) {
        return poolFrame.containsNode(node.getId()) || poolFrame.isPointInside(node.getPosX(), node.getPosY());
    }

    private static double roundFractional(double value) {
        return Math.max(0.0001, Math.round(value * 10000.0) / 10000.0);
    }

    private static boolean updateNodeCount(CoreModelNode node, double newCount) {
        double oldCount = node.getMachineCount();
        if (Math.abs(oldCount - newCount) > 0.0001) {
            node.setMachineCount(newCount);
            return true;
        }
        return false;
    }

    private static int findBestHarmonizedMultiplier(CoreModelGraph graph, CoreModelBox poolFrame, Set<String> connectedIds, double baseScale) {
        int maxScale = 16;
        double tolerance = 0.02;
        try {
            maxScale = Math.max(1, CoreStorage.getInstance().getMaxHarmonizeScale());
            tolerance = Math.max(0.0, CoreStorage.getInstance().getHarmonizeSurplusTolerance());
        } catch (Throwable ignored) {}

        List<CoreModelNode> externalNodes = getExternalOperationalNodes(graph, poolFrame, connectedIds);
        if (externalNodes.isEmpty()) return 1;

        for (int k = 1; k <= maxScale; k++) {
            if (isHarmonizedMatch(externalNodes, baseScale * k, tolerance)) {
                return k;
            }
        }
        return findBestScoredMultiplier(externalNodes, baseScale, maxScale, tolerance);
    }

    private static List<CoreModelNode> getExternalOperationalNodes(CoreModelGraph graph, CoreModelBox poolFrame, Set<String> connectedIds) {
        List<CoreModelNode> external = new ArrayList<>();
        for (String id : connectedIds) {
            CoreModelNode n = graph.findNodeById(id);
            if (n != null && !n.isReroute() && !isNodeInPool(poolFrame, n)) {
                external.add(n);
            }
        }
        return external;
    }

    private static boolean isHarmonizedMatch(List<CoreModelNode> nodes, double scale, double tolerance) {
        for (CoreModelNode n : nodes) {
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

    private static int findBestScoredMultiplier(List<CoreModelNode> nodes, double baseScale, int maxScale, double tolerance) {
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

    private static double evaluateHarmonizeMultiplierScore(List<CoreModelNode> nodes, double scale, double tolerance) {
        double totalError = 0.0;
        double maxMajorError = 0.0;
        double totalMachines = 0.0;

        for (CoreModelNode n : nodes) {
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

    private static void postSolveEvent(CoreModelGraph graph) {
        try {
            MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Graph.PostSolve(graph));
        } catch (Throwable ignored) {}
    }
}
