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
     * Finds any connected upstream buffer node for a specific consumer input port.
     */
    public static CoreModelNode findConnectedBufferNode(CoreModelGraph graph, CoreModelNode consumer, int inputIndex) {
        if (graph == null || consumer == null) return null;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(consumer.id) && edge.inputIndex() == inputIndex) {
                CoreModelNode p = graph.findNodeById(edge.fromNodeId());
                if (p != null && p.isJunctionBuffer()) {
                    return p;
                }
            }
        }
        return null;
    }
}


