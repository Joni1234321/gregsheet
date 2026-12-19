package com.gtceu.calcboard;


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
        if (anchor == null && !graph.getNodes().isEmpty()) { anchor = graph.getNodes().get(0); }
        if (anchor == null) return;

        for (CoreModelNode n : graph.getNodes()) {
            CoreModelTypes.Voltage baseTier = n.getRecipeTier();
            CoreModelTypes.Voltage targetTier = CoreModelTypes.Voltage.MAX;
            if (targetTier.ordinal() < baseTier.ordinal()) { targetTier = baseTier; }
            n.setTargetTier(targetTier);
        }

        CoreSolverBalance.autoRatioFromAnchor(graph, anchor, integerCounts);

        if (preferParallels || integerCounts) {
            for (CoreModelNode n : graph.getNodes()) {
                if (n == anchor && anchor.isBaseNode) continue;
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
            if (p <= Math.ceil(count)) { bestP = p; }
        }
        return bestP;
    }

    public static double calculateConsumerMatchCount(CoreModelGraph graph, CoreModelNode producer, int outPortIdx, CoreModelNode consumer, int inPortIdx) {
        if (graph == null || producer == null || consumer == null) return 1.0;
        if (consumer.isJunction()) return 1.0;
        if (outPortIdx < 0 || outPortIdx >= producer.outputs.size() || inPortIdx < 0 || inPortIdx >= consumer.inputs.size()) return 1.0;

        double producedRate;
        if (producer.isJunction()) { producedRate = CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, outPortIdx, null); } else {
            CoreModelRecipe.Stack outStack = producer.outputs.get(outPortIdx);
            double prodEff = producer.getEfficiency();
            double effFactor = (prodEff > 0.00001) ? prodEff : 1.0;
            producedRate = producer.calculateSingleMachineOutputRate(outStack) * producer.getMachineCount() * effFactor;
        }

        CoreModelRecipe.Stack inStack = consumer.inputs.get(inPortIdx);
        double singleInRate = consumer.calculateSingleMachineInputRate(inStack);
        if (singleInRate <= 0.0001) return 1.0;

        double existingSupply = calculateAlternateIncomingSupply(graph, consumer, inPortIdx, producer.id);
        double totalAvailableSupply = producedRate + existingSupply;
        boolean isShared = (graph != null && graph.isShared(consumer));
        return CoreSolverBalance.quantizeMachineCount(graph, consumer, totalAvailableSupply / singleInRate, CoreSolverLinear.Matrix.CountRoundingMode.FLOOR, !isShared);
    }

    public static double calculateProducerMatchCount(CoreModelGraph graph, CoreModelNode producer, int outPortIdx, CoreModelNode consumer, int inPortIdx) {
        if (graph == null || producer == null || consumer == null) return 1.0;
        if (producer.isJunction()) return 1.0;
        if (outPortIdx < 0 || outPortIdx >= producer.outputs.size() || inPortIdx < 0 || inPortIdx >= consumer.inputs.size()) return 1.0;

        double totalDemand;
        if (consumer.isJunction()) { totalDemand = CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, inPortIdx); } else {
            CoreModelRecipe.Stack inStack = consumer.inputs.get(inPortIdx);
            totalDemand = consumer.calculateSingleMachineInputRate(inStack) * consumer.getMachineCount();
        }

        double existingSupply = calculateAlternateIncomingSupply(graph, consumer, inPortIdx, producer.id);
        double remainingDemand = Math.max(0.0, totalDemand - existingSupply);
        CoreModelRecipe.Stack outStack = producer.outputs.get(outPortIdx);
        double prodEff = (producer.getEfficiency() > 0.00001) ? producer.getEfficiency() : 1.0;
        double singleOutRate = producer.calculateSingleMachineOutputRate(outStack) * prodEff;
        if (singleOutRate <= 0.0001) return 1.0;

        boolean isShared = (graph != null && graph.isShared(producer));
        return CoreSolverBalance.quantizeMachineCount(graph, producer, remainingDemand / singleOutRate, CoreSolverLinear.Matrix.CountRoundingMode.CEIL, !isShared);
    }

    private static double calculateAlternateIncomingSupply(CoreModelGraph graph, CoreModelNode consumer, int inPortIdx, String excludedProducerId) {
        double existingSupply = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(consumer.id) || edge.inputIndex() != inPortIdx) continue;
            if (edge.fromNodeId().equals(excludedProducerId)) continue;

            CoreModelNode otherProd = graph.findNodeById(edge.fromNodeId());
            if (otherProd == null || edge.outputIndex() < 0 || edge.outputIndex() >= otherProd.outputs.size()) continue;

            double pRate = CoreSolverEdges.getEffectiveProducerOutputRate(graph, otherProd, edge.outputIndex(), null);
            int outDegree = countPortOutDegree(graph, otherProd.id, edge.outputIndex());
            existingSupply += pRate / Math.max(1, outDegree);
        }
        return existingSupply;
    }

    private static int countPortOutDegree(CoreModelGraph graph, String producerId, int outputIndex) {
        int outDegree = 0;
        for (CoreModelGraph.ConnectionEdge outEdge : graph.getConnections()) {
            if (outEdge.fromNodeId().equals(producerId) && outEdge.outputIndex() == outputIndex) { outDegree++; }
        }
        return outDegree;
    }

    public static double findPerfectHarmonizedAnchorCount(CoreModelGraph graph, CoreModelNode anchor) {
        if (graph == null || anchor == null || graph.getNodes().isEmpty()) return 1.0;

        Map<String, Double> originalCounts = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) { originalCounts.put(n.id, n.getMachineCount()); }

        anchor.setMachineCount(1.0);
        CoreSolverBalance.autoRatioFromAnchor(graph, anchor, false);

        Map<String, Double> baseRatios = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) {
            if (!n.isJunction()) { baseRatios.put(n.id, n.getMachineCount()); }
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
            if (isScaleHarmonizedMatch(baseRatios.values(), scale, tolerance)) { return (double) scale; }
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
            if (!isScaledValueTolerable(scaled, tolerance)) { return false; }
        }
        return true;
    }

    private static boolean isScaledValueTolerable(double scaled, double tolerance) {
        if (tolerance <= 1e-5) { return Math.abs(scaled - Math.round(scaled)) <= 0.005; }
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
            if (scaled >= 0.8) { maxMajorError = Math.max(maxMajorError, err); }
            totalError += err;
            totalMachines += nearestInt;
        }

        double tolerancePenalty = (maxMajorError <= tolerance) ? 0.0 : (maxMajorError - tolerance) * 100.0;
        return tolerancePenalty + (totalError * 10.0) + (totalMachines * 0.1);
    }

    public static CoreSolverBalance.Result autoRatioHarmonized(CoreModelGraph graph, CoreModelNode anchor) {
        if (graph == null || anchor == null) { return new CoreSolverBalance.Result(0, Collections.emptySet(), false); }
        double harmonizedAnchorCount = findPerfectHarmonizedAnchorCount(graph, anchor);
        anchor.setMachineCount(harmonizedAnchorCount);
        return CoreSolverBalance.autoRatioFromAnchor(graph, anchor, true);
    }
}
