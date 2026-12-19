package com.gtceu.calcboard;

import java.util.Map;
import java.util.Set;

/**
 * Pure calculation & graph algorithm solver facade for Calculator Board.
 * Delegates specialized operations to:
 * - {@link ApiSolverTopology}: Topology traversal, upstream/downstream subgraph analysis
 * - {@link ApiSolverLinear.Matrix}: AutoRatio BFS propagation, bottleneck solving, fixed-point efficiency, harmonized scaling
 * - {@link ApiSolverSummary}: Balance summary computation, port flow statistics, total energy deltas
 */
public final class ApiSolver {

    private ApiSolver() {}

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
    public static ApiSolverBalance.Result autoRatioFromAnchor(ApiModelGraph graph, ApiModelNode anchor, boolean integerCounts) {
        return ApiSolverLinear.Matrix.autoRatioFromAnchor(graph, anchor, integerCounts);
    }

    public static ApiSolverBalance.Result autoRatioFractional(ApiModelGraph graph, ApiModelNode anchor) {
        return ApiSolverLinear.Matrix.autoRatioFromAnchor(graph, anchor, false);
    }

    public static int autoRatioFromSharedPool(ApiModelGraph graph, ApiModelBox poolFrame, double targetMachines, ApiSolverBalance.Mode mode) {
        return ApiSolverLinear.Matrix.autoRatioFromSharedPool(graph, poolFrame, targetMachines, mode);
    }

    public static int syncSharedPoolToDemand(ApiModelGraph graph, ApiModelBox poolFrame) {
        return ApiSolverLinear.Matrix.syncSharedPoolToDemand(graph, poolFrame);
    }

    public static int autoRatioFromGroupFrame(ApiModelGraph graph, ApiModelBox frame, ApiSolverBalance.Mode mode) {
        return ApiSolverBalance.Group.executeGroupAutoRatio(graph, frame, mode);
    }

    /**
     * Computes the bottleneck-constrained operating efficiency for every node in the graph.
     */
    public static Map<String, Double> computeNodeEfficiencies(ApiModelGraph graph) {
        return ApiSolverLinear.Matrix.computeNodeEfficiencies(graph);
    }

    /**
     * Obtains input port flow statistics.
     */
    public static PortFlowStats getInputPortStats(ApiModelGraph graph, ApiModelNode node, int inputIndex) {
        return ApiSolverSummary.getInputPortStats(graph, node, inputIndex);
    }

    public static PortFlowStats getOutputPortStats(ApiModelGraph graph, ApiModelNode node, int outputIndex) {
        return ApiSolverSummary.getOutputPortStats(graph, node, outputIndex);
    }

    public static PortFlowStats getBatchInputPortStats(ApiModelGraph graph, ApiModelNode node, int inputIndex) {
        return ApiSolverSummary.getBatchInputPortStats(graph, node, inputIndex);
    }

    public static PortFlowStats getBatchOutputPortStats(ApiModelGraph graph, ApiModelNode node, int outputIndex) {
        return ApiSolverSummary.getBatchOutputPortStats(graph, node, outputIndex);
    }

    /**
     * Solves the overall graph and computes total power, raw ingredients, net outputs, and byproducts.
     */
    public static ApiSolverSummary.Balance computeSummary(ApiModelGraph graph) {
        return ApiSolverSummary.computeSummary(graph);
    }

    /**
     * Computes the balance summary using existing node efficiencies and port states without re-evaluating efficiencies.
     */
    public static ApiSolverSummary.Balance computeSummaryPreservingEfficiencies(ApiModelGraph graph) {
        return ApiSolverSummary.computeSummaryPreservingEfficiencies(graph);
    }

    public static ApiSolverSummary.Balance computeSubsetSummary(ApiModelGraph graph, Set<String> nodeIds) {
        return ApiSolverSummary.computeSubsetSummary(graph, nodeIds);
    }

    /**
     * Optimizes all node tiers and machine counts for maximum throughput.
     */
    public static void optimizeMaxThroughput(ApiModelGraph graph, boolean preferParallels, boolean integerCounts) {
        ApiSolverLinear.Matrix.optimizeMaxThroughput(graph, preferParallels, integerCounts);
    }

    /**
     * Calculates the optimal consumer machine count for Shift-Drag connection (Floor matching).
     */
    public static double calculateConsumerMatchCount(ApiModelGraph graph, ApiModelNode producer, int outPortIdx, ApiModelNode consumer, int inPortIdx) {
        return ApiSolverLinear.Matrix.calculateConsumerMatchCount(graph, producer, outPortIdx, consumer, inPortIdx);
    }

    /**
     * Calculates the optimal producer machine count for Shift-Drag connection (Ceil matching).
     */
    public static double calculateProducerMatchCount(ApiModelGraph graph, ApiModelNode producer, int outPortIdx, ApiModelNode consumer, int inPortIdx) {
        return ApiSolverLinear.Matrix.calculateProducerMatchCount(graph, producer, outPortIdx, consumer, inPortIdx);
    }

    /**
     * Finds a practical, compact anchor machine count (capped at 16x) that minimizes rounding inefficiency.
     */
    public static double findPerfectHarmonizedAnchorCount(ApiModelGraph graph, ApiModelNode anchor) {
        return ApiSolverLinear.Matrix.findPerfectHarmonizedAnchorCount(graph, anchor);
    }

    /**
     * Executes Harmonized Auto-Ratio: scales the anchor and all upstream/downstream machines
     * to the minimal clean integer ratio with zero waste/bottleneck.
     */
    public static ApiSolverBalance.Result autoRatioHarmonized(ApiModelGraph graph, ApiModelNode anchor) {
        return ApiSolverLinear.Matrix.autoRatioHarmonized(graph, anchor);
    }

    public static Set<String> findUnfedDeficitLoopNodeIds(ApiModelGraph graph) {
        return ApiSolverLinear.Matrix.findUnfedDeficitLoopNodeIds(graph);
    }

    /**
     * Finds any connected upstream buffer node for a specific consumer input port.
     */
    public static ApiModelNode findConnectedBufferNode(ApiModelGraph graph, ApiModelNode consumer, int inputIndex) {
        if (graph == null || consumer == null) return null;
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(consumer.getId()) && edge.inputIndex() == inputIndex) {
                ApiModelNode p = graph.findNodeById(edge.fromNodeId());
                if (p != null && p.isJunctionBuffer()) {
                    return p;
                }
            }
        }
        return null;
    }
}


