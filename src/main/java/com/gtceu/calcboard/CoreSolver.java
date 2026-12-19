package com.gtceu.calcboard;

import java.util.Map;
import java.util.Set;

/**
 * Pure calculation & graph algorithm solver facade for Calculator Board.
 * Delegates specialized operations to:
 * - {@link CoreSolverTopology}: Topology traversal, upstream/downstream subgraph analysis
 * - {@link CoreSolverLinear.Matrix}: AutoRatio BFS propagation, bottleneck solving, fixed-point efficiency, harmonized scaling
 * - {@link CoreSolverSummary}: Balance summary computation, port flow statistics, total energy deltas
 */
public final class CoreSolver {

    private CoreSolver() {}

    /**
     * Port flow statistics record for inputs and outputs.
     */
    public record PortFlowStats(
        double requiredOrProducedRate,
        double connectedRate,
        int connectionCount,
        boolean isConnected,
        double effectiveRate,
        boolean isUpstreamThrottled,
        boolean isSteadyStateRecirculating,
        double externalSupplyRate,
        double loopSupplyRate,
        double recirculationRatio,
        boolean isUnfedDampedLoop
    ) {
        public PortFlowStats(double requiredOrProducedRate, double connectedRate, int connectionCount, boolean isConnected) {
            this(requiredOrProducedRate, connectedRate, connectionCount, isConnected, requiredOrProducedRate, false, false, 0.0, 0.0, 0.0, false);
        }

        public PortFlowStats(double requiredOrProducedRate, double connectedRate, int connectionCount, boolean isConnected, double effectiveRate, boolean isUpstreamThrottled) {
            this(requiredOrProducedRate, connectedRate, connectionCount, isConnected, effectiveRate, isUpstreamThrottled, false, 0.0, 0.0, 0.0, false);
        }

        public PortFlowStats(double requiredOrProducedRate, double connectedRate, int connectionCount, boolean isConnected, double effectiveRate, boolean isUpstreamThrottled, boolean isSteadyStateRecirculating) {
            this(requiredOrProducedRate, connectedRate, connectionCount, isConnected, effectiveRate, isUpstreamThrottled, isSteadyStateRecirculating, 0.0, 0.0, 0.0, false);
        }

        public PortFlowStats(double requiredOrProducedRate, double connectedRate, int connectionCount, boolean isConnected, double effectiveRate, boolean isUpstreamThrottled, boolean isSteadyStateRecirculating, double externalSupplyRate, double loopSupplyRate, double recirculationRatio) {
            this(requiredOrProducedRate, connectedRate, connectionCount, isConnected, effectiveRate, isUpstreamThrottled, isSteadyStateRecirculating, externalSupplyRate, loopSupplyRate, recirculationRatio, false);
        }

        public double getRatio() {
            if (requiredOrProducedRate <= 0.0001) return 1.0;
            return connectedRate / requiredOrProducedRate;
        }

        public double getPercent() {
            return getRatio() * 100.0;
        }

        public double surplusRate() {
            return Math.max(0.0, requiredOrProducedRate - connectedRate);
        }

        public boolean isBalanced() {
            return isConnected && Math.abs(connectedRate - requiredOrProducedRate) <= 0.001;
        }

        public boolean isInputDeficit() {
            if (!isConnected || isSteadyStateRecirculating) return false;
            double effectiveReq = effectiveRate > 0.0001 ? effectiveRate : requiredOrProducedRate;
            return connectedRate < requiredOrProducedRate - 0.001 && connectedRate <= effectiveReq + 0.001;
        }

        public boolean isNominalDeficit() {
            if (!isConnected || isSteadyStateRecirculating) return false;
            return connectedRate < requiredOrProducedRate - 0.001;
        }

        public boolean isUpstreamThrottled() {
            return isConnected
                    && (effectiveRate < requiredOrProducedRate - 0.001)
                    && (connectedRate > effectiveRate + 0.001);
        }

        public boolean isInputSurplus() {
            if (!isConnected) return false;
            double effectiveReq = effectiveRate > 0.0001 ? effectiveRate : requiredOrProducedRate;
            return connectedRate > effectiveReq + 0.001;
        }

        public boolean isOutputSurplus() {
            return isConnected && connectedRate < requiredOrProducedRate - 0.001;
        }

        public boolean isOutputDeficit() {
            return isConnected && connectedRate > requiredOrProducedRate + 0.001;
        }

        public boolean isDeficit() {
            return isInputDeficit();
        }

        public boolean isSurplus() {
            return isInputSurplus();
        }
    }

    /**
     * Propagates machine counts across the graph starting from the anchor node.
     */
    public static CoreSolverBalance.Result autoRatioFromAnchor(CoreModelGraph graph, CoreModelNode anchor, boolean integerCounts) {
        return CoreSolverLinear.Matrix.autoRatioFromAnchor(graph, anchor, integerCounts);
    }

    public static CoreSolverBalance.Result autoRatioFractional(CoreModelGraph graph, CoreModelNode anchor) {
        return CoreSolverLinear.Matrix.autoRatioFromAnchor(graph, anchor, false);
    }

    public static int autoRatioFromSharedPool(CoreModelGraph graph, CoreModelBox poolFrame, double targetMachines, CoreSolverBalance.Mode mode) {
        return CoreSolverLinear.Matrix.autoRatioFromSharedPool(graph, poolFrame, targetMachines, mode);
    }

    public static int syncSharedPoolToDemand(CoreModelGraph graph, CoreModelBox poolFrame) {
        return CoreSolverLinear.Matrix.syncSharedPoolToDemand(graph, poolFrame);
    }

    public static int autoRatioFromGroupFrame(CoreModelGraph graph, CoreModelBox frame, CoreSolverBalance.Mode mode) {
        return CoreSolverBalance.Group.executeGroupAutoRatio(graph, frame, mode);
    }

    /**
     * Computes the bottleneck-constrained operating efficiency for every node in the graph.
     */
    public static Map<String, Double> computeNodeEfficiencies(CoreModelGraph graph) {
        return CoreSolverLinear.Matrix.computeNodeEfficiencies(graph);
    }

    /**
     * Obtains input port flow statistics.
     */
    public static PortFlowStats getInputPortStats(CoreModelGraph graph, CoreModelNode node, int inputIndex) {
        return CoreSolverSummary.getInputPortStats(graph, node, inputIndex);
    }

    public static PortFlowStats getOutputPortStats(CoreModelGraph graph, CoreModelNode node, int outputIndex) {
        return CoreSolverSummary.getOutputPortStats(graph, node, outputIndex);
    }

    public static PortFlowStats getBatchInputPortStats(CoreModelGraph graph, CoreModelNode node, int inputIndex) {
        return CoreSolverSummary.getBatchInputPortStats(graph, node, inputIndex);
    }

    public static PortFlowStats getBatchOutputPortStats(CoreModelGraph graph, CoreModelNode node, int outputIndex) {
        return CoreSolverSummary.getBatchOutputPortStats(graph, node, outputIndex);
    }

    /**
     * Solves the overall graph and computes total power, raw ingredients, net outputs, and byproducts.
     */
    public static CoreSolverSummary.Balance computeSummary(CoreModelGraph graph) {
        return CoreSolverSummary.computeSummary(graph);
    }

    /**
     * Computes the balance summary using existing node efficiencies and port states without re-evaluating efficiencies.
     */
    public static CoreSolverSummary.Balance computeSummaryPreservingEfficiencies(CoreModelGraph graph) {
        return CoreSolverSummary.computeSummaryPreservingEfficiencies(graph);
    }

    public static CoreSolverSummary.Balance computeSubsetSummary(CoreModelGraph graph, Set<String> nodeIds) {
        return CoreSolverSummary.computeSubsetSummary(graph, nodeIds);
    }

    /**
     * Optimizes all node tiers and machine counts for maximum throughput.
     */
    public static void optimizeMaxThroughput(CoreModelGraph graph, boolean preferParallels, boolean integerCounts) {
        CoreSolverLinear.Matrix.optimizeMaxThroughput(graph, preferParallels, integerCounts);
    }

    /**
     * Calculates the optimal consumer machine count for Shift-Drag connection (Floor matching).
     */
    public static double calculateConsumerMatchCount(CoreModelGraph graph, CoreModelNode producer, int outPortIdx, CoreModelNode consumer, int inPortIdx) {
        return CoreSolverLinear.Matrix.calculateConsumerMatchCount(graph, producer, outPortIdx, consumer, inPortIdx);
    }

    /**
     * Calculates the optimal producer machine count for Shift-Drag connection (Ceil matching).
     */
    public static double calculateProducerMatchCount(CoreModelGraph graph, CoreModelNode producer, int outPortIdx, CoreModelNode consumer, int inPortIdx) {
        return CoreSolverLinear.Matrix.calculateProducerMatchCount(graph, producer, outPortIdx, consumer, inPortIdx);
    }

    /**
     * Finds a practical, compact anchor machine count (capped at 16x) that minimizes rounding inefficiency.
     */
    public static double findPerfectHarmonizedAnchorCount(CoreModelGraph graph, CoreModelNode anchor) {
        return CoreSolverLinear.Matrix.findPerfectHarmonizedAnchorCount(graph, anchor);
    }

    /**
     * Executes Harmonized Auto-Ratio: scales the anchor and all upstream/downstream machines
     * to the minimal clean integer ratio with zero waste/bottleneck.
     */
    public static CoreSolverBalance.Result autoRatioHarmonized(CoreModelGraph graph, CoreModelNode anchor) {
        return CoreSolverLinear.Matrix.autoRatioHarmonized(graph, anchor);
    }

    public static Set<String> findUnfedDeficitLoopNodeIds(CoreModelGraph graph) {
        return CoreSolverLinear.Matrix.findUnfedDeficitLoopNodeIds(graph);
    }

    /**
     * Finds any connected upstream buffer node for a specific consumer input port.
     */
    public static CoreModelNode findConnectedBufferNode(CoreModelGraph graph, CoreModelNode consumer, int inputIndex) {
        if (graph == null || consumer == null) return null;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(consumer.getId()) && edge.inputIndex() == inputIndex) {
                CoreModelNode p = graph.findNodeById(edge.fromNodeId());
                if (p != null && p.isJunctionBuffer()) {
                    return p;
                }
            }
        }
        return null;
    }
}


