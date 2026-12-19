package com.gtceu.calcboard;

import java.util.*;

public final class CoreSolverLinear {
    private CoreSolverLinear() {}

    /**
     * High-level facade for flow balance calculations, AutoRatio BFS propagation,
     * divergence defense, edge allocation, and harmonized ratio optimization.
     * Delegates specialized operations to:
     * <ul>
     *     <li>{@link CoreSolverBalance}: BFS propagation, upstream/downstream passes, bottleneck solving</li>
     *     <li>{@link CoreSolverStability}: Cycle gain analysis, divergence detection, contextual guidance</li>
     *     <li>{@link CoreSolverEdges}: Outgoing edge allocation, effective port flow rates, graph indexing</li>
     *     <li>{@link CoreSolverEfficiency}: Iterative efficiency convergence and loop self-sufficiency</li>
     *     <li>{@link CoreSolverHarmonize}: Harmonized integer scaling and shared machine pool ratios</li>
     * </ul>
     */
    public static final class Matrix {

        public enum CountRoundingMode {
            FLOOR,
            CEIL,
            ROUND
        }

        public static final class DivergenceContext {
            private final CoreSolverStability.DivergenceContext delegate = new CoreSolverStability.DivergenceContext();

            public void recordSuppressedRecirculation(String consumerId, Collection<CoreModelNode> cyclicProducers) {
                delegate.recordSuppressedRecirculation(consumerId, cyclicProducers);
            }

            public void recordPositiveFeedback(String consumerId, Collection<CoreModelNode> cyclicProducers) {
                delegate.recordPositiveFeedback(consumerId, cyclicProducers);
            }

            public void recordCatalystDecay(String consumerId, Collection<CoreModelNode> cyclicProducers) {
                delegate.recordCatalystDecay(consumerId, cyclicProducers);
            }

            public void recordAnchorConflict(String nodeId) {
                delegate.recordAnchorConflict(nodeId);
            }

            public void clearNodeDivergence(String nodeId) {
                delegate.clearNodeDivergence(nodeId);
            }

            public void recordSafetyClamp(String nodeId) {
                delegate.recordSafetyClamp(nodeId);
            }

            public void recordMicroYieldClamp(String nodeId) {
                delegate.recordMicroYieldClamp(nodeId);
            }

            public Set<String> getDivergentNodeIds() {
                return delegate.getDivergentNodeIds();
            }

            public String getReason(String nodeId) {
                return delegate.getReason(nodeId);
            }

            public boolean isClampedBySafetyLimit() {
                return delegate.isClampedBySafetyLimit();
            }

            public CoreSolverStability.DivergenceContext getInternalDelegate() {
                return delegate;
            }
        }

        public static final double MAX_SINGLE_SCALE_RATIO = CoreSolverBalance.MAX_SINGLE_SCALE_RATIO;
        public static final double MAX_AUTO_RATIO_MACHINE_COUNT = CoreSolverBalance.MAX_AUTO_RATIO_MACHINE_COUNT;

        private Matrix() {}

        public static double quantizeMachineCount(
                CoreModelGraph graph,
                CoreModelNode node,
                double rawCount,
                CountRoundingMode mode,
                boolean integerCounts
        ) {
            return CoreSolverBalance.quantizeMachineCount(graph, node, rawCount, mode, integerCounts);
        }

        public static CoreSolverBalance.Result autoRatioFromAnchor(CoreModelGraph graph, CoreModelNode anchor, boolean integerCounts) {
            return CoreSolverBalance.autoRatioFromAnchor(graph, anchor, integerCounts);
        }

        public static void solveUpstreamPassRestricted(CoreModelGraph graph, CoreModelNode anchor, Map<String, Double> countsMap, Set<String> allowedUpstreamNodes, boolean integerCounts) {
            CoreSolverBalance.solveUpstreamPassRestricted(graph, anchor, countsMap, allowedUpstreamNodes, integerCounts);
        }

        public static void solveUpstreamPassRestricted(CoreModelGraph graph, CoreModelNode anchor, Map<String, Double> countsMap, Set<String> allowedUpstreamNodes, Set<String> downstreamNodes, boolean integerCounts) {
            CoreSolverBalance.solveUpstreamPassRestricted(graph, anchor, countsMap, allowedUpstreamNodes, downstreamNodes, integerCounts);
        }

        public static void solveUpstreamPassRestricted(
                CoreModelGraph graph,
                CoreModelNode anchor,
                Map<String, Double> countsMap,
                Set<String> allowedUpstreamNodes,
                Set<String> downstreamNodes,
                boolean integerCounts,
                DivergenceContext divergenceContext
        ) {
            CoreSolverBalance.solveUpstreamPassRestricted(
                    graph,
                    anchor,
                    countsMap,
                    allowedUpstreamNodes,
                    downstreamNodes,
                    integerCounts,
                    divergenceContext != null ? divergenceContext.getInternalDelegate() : null
            );
        }

        public static double calculateTotalConnectedPortDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex) {
            return CoreSolverBalance.calculateTotalConnectedPortDemand(graph, producer, outputIndex);
        }

        public static double calculateTotalConnectedPortDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex, Map<String, Double> countsMap) {
            return CoreSolverBalance.calculateTotalConnectedPortDemand(graph, producer, outputIndex, countsMap);
        }

        public static double calculateTotalConnectedPortEffectiveDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex) {
            return CoreSolverBalance.calculateTotalConnectedPortEffectiveDemand(graph, producer, outputIndex);
        }

        public static double calculateEffectiveIncomingSupply(CoreModelGraph graph, CoreModelNode consumer, int inIdx, Map<String, Double> countsMap) {
            return CoreSolverBalance.calculateEffectiveIncomingSupply(graph, consumer, inIdx, countsMap);
        }

        public static double calculateEffectiveIncomingSupply(CoreModelGraph graph, CoreModelNode consumer, int inIdx, Map<String, Double> countsMap, boolean demandProportional) {
            return CoreSolverBalance.calculateEffectiveIncomingSupply(graph, consumer, inIdx, countsMap, demandProportional);
        }

        public static boolean isPortDrivenByDownstreamChain(CoreModelGraph graph, String consumerId, int inIdx, String anchorId, Map<String, Double> countsMap) {
            return CoreSolverBalance.isPortDrivenByDownstreamChain(graph, consumerId, inIdx, anchorId, countsMap);
        }

        public static void solveDownstreamPassRestricted(CoreModelGraph graph, CoreModelNode anchor, Map<String, Double> countsMap, Set<String> allowedDownstreamNodes, boolean integerCounts) {
            CoreSolverBalance.solveDownstreamPassRestricted(graph, anchor, countsMap, allowedDownstreamNodes, integerCounts);
        }

        public static void resolveBottlenecksPass(CoreModelGraph graph, CoreModelNode anchor, Set<String> upstreamNodes, Set<String> downstreamNodes, boolean integerCounts) {
            CoreSolverBalance.resolveBottlenecksPass(graph, anchor, upstreamNodes, downstreamNodes, integerCounts);
        }

        public static void resolveBottlenecksPass(
                CoreModelGraph graph,
                CoreModelNode anchor,
                Set<String> upstreamNodes,
                Set<String> downstreamNodes,
                boolean integerCounts,
                DivergenceContext divergenceContext
        ) {
            CoreSolverBalance.resolveBottlenecksPass(
                    graph,
                    anchor,
                    upstreamNodes,
                    downstreamNodes,
                    integerCounts,
                    divergenceContext != null ? divergenceContext.getInternalDelegate() : null
            );
        }

        public static Set<String> findUnfedDeficitLoopNodeIds(CoreModelGraph graph) {
            return CoreSolverStability.findUnfedDeficitLoopNodeIds(graph);
        }

        public static void detectUnfedDeficitLoops(
                CoreModelGraph graph,
                CoreModelNode anchor,
                DivergenceContext divergenceContext
        ) {
            CoreSolverStability.detectUnfedDeficitLoops(
                    graph,
                    anchor,
                    divergenceContext != null ? divergenceContext.getInternalDelegate() : null
            );
        }

        public static double getEffectiveProducerOutputRate(CoreModelGraph graph, CoreModelNode producer, int outputIndex) {
            return CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, outputIndex);
        }

        public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
                CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate) {
            return CoreSolverEdges.calculateOutgoingEdgeAllocations(graph, producer, outputIndex, totalProducerRate);
        }

        public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
                CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate, Map<String, Double> effMap) {
            return CoreSolverEdges.calculateOutgoingEdgeAllocations(graph, producer, outputIndex, totalProducerRate, effMap);
        }

        public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
                CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate, Map<String, Double> effMap, CoreSolverEdges.CachedEdgeIndex edgeIndex) {
            return CoreSolverEdges.calculateOutgoingEdgeAllocations(graph, producer, outputIndex, totalProducerRate, effMap, edgeIndex);
        }

        public static Map<CoreModelGraph.ConnectionEdge, Double> calculateOutgoingEdgeAllocations(
                CoreModelGraph graph, CoreModelNode producer, int outputIndex, double totalProducerRate, Map<String, Double> effMap, CoreSolverEdges.SolverContext context) {
            return CoreSolverEdges.calculateOutgoingEdgeAllocations(graph, producer, outputIndex, totalProducerRate, effMap, context);
        }

        public static double getEdgeAllocatedFlow(CoreModelGraph graph, CoreModelGraph.ConnectionEdge targetEdge, Map<String, Double> effMap) {
            return CoreSolverEdges.getEdgeAllocatedFlow(graph, targetEdge, effMap);
        }

        public static double getEdgeAllocatedFlow(CoreModelGraph graph, CoreModelGraph.ConnectionEdge targetEdge, Map<String, Double> effMap, Set<String> visited) {
            return CoreSolverEdges.getEdgeAllocatedFlow(graph, targetEdge, effMap, visited);
        }

        public static double getEdgeAllocatedFlow(
                CoreModelGraph graph,
                CoreModelGraph.ConnectionEdge targetEdge,
                Map<String, Double> effMap,
                Set<String> visited,
                CoreSolverEdges.CachedEdgeIndex edgeIndex
        ) {
            return CoreSolverEdges.getEdgeAllocatedFlow(graph, targetEdge, effMap, visited, edgeIndex);
        }

        public static double getEdgeAllocatedFlow(
                CoreModelGraph graph,
                CoreModelGraph.ConnectionEdge targetEdge,
                Map<String, Double> effMap,
                Set<String> visited,
                CoreSolverEdges.SolverContext context
        ) {
            return CoreSolverEdges.getEdgeAllocatedFlow(graph, targetEdge, effMap, visited, context);
        }

        public static double getEffectiveProducerOutputRate(CoreModelGraph graph, CoreModelNode producer, int outputIndex, Map<String, Double> effMap) {
            return CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, outputIndex, effMap);
        }

        public static double getEffectiveProducerOutputRate(CoreModelGraph graph, CoreModelNode producer, int outputIndex, Map<String, Double> effMap, Set<String> visited) {
            return CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, outputIndex, effMap, visited);
        }

        public static double getEffectiveProducerOutputRate(
                CoreModelGraph graph,
                CoreModelNode producer,
                int outputIndex,
                Map<String, Double> effMap,
                Set<String> visited,
                CoreSolverEdges.CachedEdgeIndex edgeIndex
        ) {
            return CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, outputIndex, effMap, visited, edgeIndex);
        }

        public static double getEffectiveProducerOutputRate(
                CoreModelGraph graph,
                CoreModelNode producer,
                int outputIndex,
                Map<String, Double> effMap,
                Set<String> visited,
                CoreSolverEdges.SolverContext context
        ) {
            return CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, outputIndex, effMap, visited, context);
        }

        public static double getConnectedConsumerDemand(CoreModelGraph graph, CoreModelNode consumer, int inputIndex) {
            return CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, inputIndex);
        }

        public static double getConnectedConsumerDemand(CoreModelGraph graph, CoreModelNode consumer, int inputIndex, Map<String, Double> effMap) {
            return CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, inputIndex, effMap);
        }

        public static double getConnectedConsumerDemand(CoreModelGraph graph, CoreModelNode consumer, int inputIndex, Map<String, Double> effMap, CoreSolverEdges.SolverContext context) {
            return CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, inputIndex, effMap, context);
        }

        public static CoreSolverEdges.CachedEdgeIndex buildEdgeIndex(CoreModelGraph graph) {
            return CoreSolverEdges.buildEdgeIndex(graph);
        }

        public static CoreSolverEdges.CachedPortRates buildPortRates(CoreModelGraph graph) {
            return CoreSolverEdges.buildPortRates(graph);
        }

        public static Map<String, Double> computeNodeEfficiencies(CoreModelGraph graph) {
            return CoreSolverEfficiency.computeNodeEfficiencies(graph);
        }

        public static void optimizeMaxThroughput(CoreModelGraph graph, boolean preferParallels, boolean integerCounts) {
            CoreSolverHarmonize.optimizeMaxThroughput(graph, preferParallels, integerCounts);
        }

        public static double calculateConsumerMatchCount(CoreModelGraph graph, CoreModelNode producer, int outPortIdx, CoreModelNode consumer, int inPortIdx) {
            return CoreSolverHarmonize.calculateConsumerMatchCount(graph, producer, outPortIdx, consumer, inPortIdx);
        }

        public static double calculateProducerMatchCount(CoreModelGraph graph, CoreModelNode producer, int outPortIdx, CoreModelNode consumer, int inPortIdx) {
            return CoreSolverHarmonize.calculateProducerMatchCount(graph, producer, outPortIdx, consumer, inPortIdx);
        }

        public static double findPerfectHarmonizedAnchorCount(CoreModelGraph graph, CoreModelNode anchor) {
            return CoreSolverHarmonize.findPerfectHarmonizedAnchorCount(graph, anchor);
        }

        public static CoreSolverBalance.Result autoRatioHarmonized(CoreModelGraph graph, CoreModelNode anchor) {
            return CoreSolverHarmonize.autoRatioHarmonized(graph, anchor);
        }

        public static int autoRatioFromSharedPool(CoreModelGraph graph, CoreModelBox poolFrame, double targetMachines, CoreSolverBalance.Mode mode) {
            return CoreSolverHarmonize.autoRatioFromSharedPool(graph, poolFrame, targetMachines, mode);
        }

        public static int syncSharedPoolToDemand(CoreModelGraph graph, CoreModelBox poolFrame) {
            return CoreSolverHarmonize.syncSharedPoolToDemand(graph, poolFrame);
        }

        public static CoreSolverEfficiency.PrecomputedDampedLoopMeta findDampedLoopMeta(CoreModelGraph graph, CoreModelNode node, int inputIndex) {
            return CoreSolverEfficiency.findDampedLoopMeta(graph, node, inputIndex);
        }

        public static CoreSolverEfficiency.PrecomputedDampedLoopMeta findDampedLoopMetaForNode(CoreModelGraph graph, CoreModelNode node) {
            return CoreSolverEfficiency.findDampedLoopMetaForNode(graph, node);
        }

        public static int scaleLoopToSteadyState(CoreModelGraph graph, String targetNodeId) {
            if (graph == null || targetNodeId == null) return 0;
            CoreModelNode targetNode = graph.findNodeById(targetNodeId);
            if (targetNode == null) return 0;

            CoreSolverEfficiency.PrecomputedDampedLoopMeta meta = CoreSolverEfficiency.findDampedLoopMetaForNode(graph, targetNode);
            if (meta == null) return 0;

            double targetEfficiency = meta.computeSteadyStateEfficiency(graph, null, null);
            if (targetEfficiency <= 0.0001 || targetEfficiency >= 0.9999) return 0;

            int changedCount = 0;
            for (String nodeId : meta.scc()) {
                CoreModelNode n = graph.findNodeById(nodeId);
                if (n == null || n.isReroute()) continue;
                double oldCount = n.getMachineCount();
                double newCount = Math.max(0.001, oldCount * targetEfficiency);
                if (Math.abs(oldCount - newCount) > 0.0001) {
                    n.setMachineCount(newCount);
                    changedCount++;
                }
            }
            return changedCount;
        }
    }

    /**
     * Mass-conservative linear equation system solver (A x = b) for closed-loop / cyclic chemical networks.
     * Uses Gauss-Jordan elimination with partial pivoting.
     */
    public static final class MassBalance {

        private static final double EPSILON = 1e-9;

        private MassBalance() {}

        /**
         * Solves the mass balance equations for all active machines connected in the graph
         * to satisfy the anchor machine's target count and closed-loop material flows.
         *
         * @param graph The canvas flow graph.
         * @param anchor The anchor recipe node.
         * @param targetAnchorCount The target count of the anchor node.
         * @return Map of NodeId to required machine count, or null if system is inconsistent/singular.
         */
        public static Map<String, Double> solve(CoreModelGraph graph, CoreModelNode anchor, double targetAnchorCount) {
            if (graph == null || anchor == null || graph.getNodes().isEmpty()) {
                return null;
            }

            // 1. Collect active non-reroute nodes
            List<CoreModelNode> activeNodes = new ArrayList<>();
            Map<String, Integer> nodeIndices = new HashMap<>();
            for (CoreModelNode node : graph.getNodes()) {
                if (!node.isReroute()) {
                    nodeIndices.put(node.getId(), activeNodes.size());
                    activeNodes.add(node);
                }
            }

            int n = activeNodes.size();
            if (n == 0 || !nodeIndices.containsKey(anchor.getId())) {
                return null;
            }

            int anchorIdx = nodeIndices.get(anchor.getId());

            // 2. Identify unique connected internal materials across connections
            // Material Key -> List of connected (producer/consumer) rate contributions
            Set<String> connectedMaterialKeys = new LinkedHashSet<>();
            Map<String, List<CoreModelGraph.ConnectionEdge>> materialEdges = new LinkedHashMap<>();

            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
                CoreModelNode consumer = graph.findNodeById(edge.toNodeId());
                if (producer == null || consumer == null) continue;

                // Resolve real producer/consumer across reroutes
                List<ResolvedEdge> resolvedList = resolveReroutes(graph, edge);
                for (ResolvedEdge re : resolvedList) {
                    if (re.producer.isReroute() || re.consumer.isReroute()) continue;
                    if (re.outputIndex >= 0 && re.outputIndex < re.producer.getOutputs().size() && re.inputIndex >= 0 && re.inputIndex < re.consumer.getInputs().size()) {
                        CoreModelRecipe.Stack outStack = re.producer.getOutputs().get(re.outputIndex);
                        String matKey = getMaterialKey(outStack);
                        connectedMaterialKeys.add(matKey);
                        materialEdges.computeIfAbsent(matKey, k -> new ArrayList<>()).add(edge);
                    }
                }
            }

            List<String> materials = new ArrayList<>(connectedMaterialKeys);
            int m = materials.size();

            // 3. Build Augmented Matrix [A | b] of size (m + 1) rows x (n + 1) cols
            // Rows 0..m-1: Mass balance for each connected material (Production - Consumption = 0)
            // Row m: Anchor constraint (x_anchor = targetAnchorCount)
            int totalRows = m + 1;
            int totalCols = n + 1;
            double[][] matrix = new double[totalRows][totalCols];

            for (int k = 0; k < m; k++) {
                String matKey = materials.get(k);

                for (int j = 0; j < n; j++) {
                    CoreModelNode node = activeNodes.get(j);
                    double prodRate = calculateProductionContribution(graph, node, matKey);
                    double consRate = calculateConsumptionContribution(graph, node, matKey);
                    matrix[k][j] = prodRate - consRate;
                }
                matrix[k][n] = 0.0; // b[k] = 0 (balanced intermediate flow)
            }

            // Anchor constraint row
            matrix[m][anchorIdx] = 1.0;
            matrix[m][n] = targetAnchorCount;

            // 4. Gauss-Jordan Elimination with Partial Pivoting
            boolean solved = gaussJordan(matrix, totalRows, n);
            if (!solved) {
                return null; // Singular or inconsistent system
            }

            // 5. Extract solution and validate
            double[] x = new double[n];
            boolean[] hasRowForVar = new boolean[n];

            for (int r = 0; r < totalRows; r++) {
                int leadCol = findLeadingVariableColumn(matrix, r, n);
                if (leadCol >= 0) {
                    x[leadCol] = matrix[r][n];
                    hasRowForVar[leadCol] = true;
                } else if (isRowInconsistent(matrix, r, n)) {
                    return null; // Inconsistent system
                }
            }

            // Any unconstrained free variable defaults to at least 1.0 or connected proportion
            for (int j = 0; j < n; j++) {
                if (!hasRowForVar[j] || Double.isNaN(x[j]) || Double.isInfinite(x[j]) || x[j] < 0.0) {
                    if (j == anchorIdx) {
                        x[j] = targetAnchorCount;
                    } else {
                        x[j] = Math.max(0.01, activeNodes.get(j).getMachineCount());
                    }
                }
            }

            Map<String, Double> resultMap = new LinkedHashMap<>();
            for (int j = 0; j < n; j++) {
                resultMap.put(activeNodes.get(j).getId(), x[j]);
            }

            return resultMap;
        }

        private static boolean gaussJordan(double[][] a, int rows, int cols) {
            int r = 0;
            for (int c = 0; c < cols && r < rows; c++) {
                // Find pivot in column c from row r onwards
                int maxRow = r;
                double maxVal = Math.abs(a[r][c]);
                for (int i = r + 1; i < rows; i++) {
                    double val = Math.abs(a[i][c]);
                    if (val > maxVal) {
                        maxVal = val;
                        maxRow = i;
                    }
                }

                if (maxVal < EPSILON) {
                    continue; // Column is linearly dependent, skip
                }

                // Swap current row with pivot row
                if (maxRow != r) {
                    double[] temp = a[r];
                    a[r] = a[maxRow];
                    a[maxRow] = temp;
                }

                // Scale pivot row so pivot element is 1.0
                double pivot = a[r][c];
                for (int j = c; j <= cols; j++) {
                    a[r][j] /= pivot;
                }

                // Eliminate column c in all other rows
                for (int i = 0; i < rows; i++) {
                    if (i != r) {
                        eliminateRow(a, i, r, c, cols);
                    }
                }

                r++;
            }

            return true;
        }

        private static String getMaterialKey(CoreModelRecipe.Stack stack) {
            if (stack == null || stack.getId() == null) return "unknown";
            return (stack.isFluid() ? "fluid:" : "item:") + stack.getId().toString();
        }

        private static boolean isPortConnected(CoreModelGraph graph, String nodeId, int portIndex, boolean isOutput) {
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (isOutput) {
                    if (edge.fromNodeId().equals(nodeId) && edge.outputIndex() == portIndex) {
                        return true;
                    }
                } else {
                    if (edge.toNodeId().equals(nodeId) && edge.inputIndex() == portIndex) {
                        return true;
                    }
                }
            }
            return false;
        }

        private record ResolvedEdge(CoreModelNode producer, int outputIndex, CoreModelNode consumer, int inputIndex) {}

        private static List<ResolvedEdge> resolveReroutes(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge) {
            List<ResolvedEdge> list = new ArrayList<>();
            CoreModelNode from = graph.findNodeById(edge.fromNodeId());
            CoreModelNode to = graph.findNodeById(edge.toNodeId());
            if (from == null || to == null) return list;

            List<CoreModelNode> actualProducers = new ArrayList<>();
            List<Integer> actualOutIndices = new ArrayList<>();
            if (from.isReroute()) {
                findUpstreamProducers(graph, from.getId(), actualProducers, actualOutIndices);
            } else {
                actualProducers.add(from);
                actualOutIndices.add(edge.outputIndex());
            }

            List<CoreModelNode> actualConsumers = new ArrayList<>();
            List<Integer> actualInIndices = new ArrayList<>();
            if (to.isReroute()) {
                findDownstreamConsumers(graph, to.getId(), actualConsumers, actualInIndices);
            } else {
                actualConsumers.add(to);
                actualInIndices.add(edge.inputIndex());
            }

            for (int p = 0; p < actualProducers.size(); p++) {
                for (int c = 0; c < actualConsumers.size(); c++) {
                    list.add(new ResolvedEdge(actualProducers.get(p), actualOutIndices.get(p), actualConsumers.get(c), actualInIndices.get(c)));
                }
            }
            return list;
        }

        private static void findUpstreamProducers(CoreModelGraph graph, String startRerouteId, List<CoreModelNode> producers, List<Integer> outIndices) {
            Queue<String> queue = new ArrayDeque<>();
            Set<String> visited = new HashSet<>();
            queue.add(startRerouteId);
            visited.add(startRerouteId);

            while (!queue.isEmpty()) {
                String currId = queue.poll();
                for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    if (!edge.toNodeId().equals(currId)) continue;
                    CoreModelNode src = graph.findNodeById(edge.fromNodeId());
                    if (src == null) continue;
                    if (src.isReroute() && visited.add(src.getId())) {
                        queue.add(src.getId());
                    } else if (!src.isReroute()) {
                        producers.add(src);
                        outIndices.add(edge.outputIndex());
                    }
                }
            }
        }

        private static void findDownstreamConsumers(CoreModelGraph graph, String startRerouteId, List<CoreModelNode> consumers, List<Integer> inIndices) {
            Queue<String> queue = new ArrayDeque<>();
            Set<String> visited = new HashSet<>();
            queue.add(startRerouteId);
            visited.add(startRerouteId);

            while (!queue.isEmpty()) {
                String currId = queue.poll();
                for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    if (!edge.fromNodeId().equals(currId)) continue;
                    CoreModelNode dst = graph.findNodeById(edge.toNodeId());
                    if (dst == null) continue;
                    if (dst.isReroute() && visited.add(dst.getId())) {
                        queue.add(dst.getId());
                    } else if (!dst.isReroute()) {
                        consumers.add(dst);
                        inIndices.add(edge.inputIndex());
                    }
                }
            }
        }

        private static double calculateProductionContribution(CoreModelGraph graph, CoreModelNode node, String matKey) {
            double prodRate = 0.0;
            for (int oIdx = 0; oIdx < node.getOutputs().size(); oIdx++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(oIdx);
                if (getMaterialKey(out).equals(matKey) && isPortConnected(graph, node.getId(), oIdx, true)) {
                    prodRate += node.calculateSingleMachineOutputRate(out);
                }
            }
            return prodRate;
        }

        private static double calculateConsumptionContribution(CoreModelGraph graph, CoreModelNode node, String matKey) {
            double consRate = 0.0;
            for (int iIdx = 0; iIdx < node.getInputs().size(); iIdx++) {
                CoreModelRecipe.Stack in = node.getInputs().get(iIdx);
                if (getMaterialKey(in).equals(matKey) && isPortConnected(graph, node.getId(), iIdx, false)) {
                    consRate += node.calculateSingleMachineInputRate(in);
                }
            }
            return consRate;
        }

        private static int findLeadingVariableColumn(double[][] matrix, int r, int n) {
            for (int c = 0; c < n; c++) {
                if (Math.abs(matrix[r][c] - 1.0) < 1e-5 && areAllOtherColumnsZero(matrix, r, n, c)) {
                    return c;
                }
            }
            return -1;
        }

        private static boolean areAllOtherColumnsZero(double[][] matrix, int r, int n, int excludeCol) {
            for (int c2 = 0; c2 < n; c2++) {
                if (c2 != excludeCol && Math.abs(matrix[r][c2]) > 1e-5) {
                    return false;
                }
            }
            return true;
        }

        private static boolean isRowInconsistent(double[][] matrix, int r, int n) {
            for (int c = 0; c < n; c++) {
                if (Math.abs(matrix[r][c]) > EPSILON) {
                    return false;
                }
            }
            return Math.abs(matrix[r][n]) > 1e-4;
        }

        private static void eliminateRow(double[][] a, int targetRow, int pivotRow, int col, int cols) {
            double factor = a[targetRow][col];
            if (Math.abs(factor) <= EPSILON) return;
            for (int j = col; j <= cols; j++) {
                a[targetRow][j] -= factor * a[pivotRow][j];
            }
        }
    }

    /**
     * Pure Java Gauss-Jordan elimination solver with partial pivoting for linear equation systems.
     * Solves augmented matrix systems without any external math library dependencies.
     */
    public static final class GaussJordan {

        private static final double EPSILON = 1e-9;

        public enum ResultStatus {
            SOLVED,
            UNDER_DETERMINED,
            INFEASIBLE
        }

        public record Solution(
                ResultStatus status,
                double[] values,
                int infeasibleRowIndex
        ) {
            public static Solution solved(double[] values) {
                return new Solution(ResultStatus.SOLVED, values, -1);
            }

            public static Solution underDetermined(double[] values) {
                return new Solution(ResultStatus.UNDER_DETERMINED, values, -1);
            }

            public static Solution infeasible(int rowIndex) {
                return new Solution(ResultStatus.INFEASIBLE, null, rowIndex);
            }
        }

        private GaussJordan() {}

        public static Solution solve(double[][] a, double[] b) {
            return solve(a, b, false);
        }

        public static Solution solve(double[][] a, double[] b, boolean allowSurplus) {
            if (a == null || b == null || a.length == 0 || b.length == 0 || a.length != b.length) {
                return Solution.infeasible(-1);
            }

            int rowCount = a.length;
            int colCount = a[0].length;
            double[][] augmented = buildAugmentedMatrix(a, b, rowCount, colCount);

            int pivotRow = 0;
            int[] pivotColToRow = new int[colCount];
            Arrays.fill(pivotColToRow, -1);
            int[] rowMapping = new int[rowCount];
            for (int i = 0; i < rowCount; i++) {
                rowMapping[i] = i;
            }

            for (int col = 0; col < colCount && pivotRow < rowCount; col++) {
                int maxRow = findMaxPivotRow(augmented, pivotRow, rowCount, col);
                if (Math.abs(augmented[maxRow][col]) < EPSILON) {
                    continue;
                }

                swapRows(augmented, rowMapping, pivotRow, maxRow);
                normalizePivotRow(augmented, pivotRow, colCount, col);
                eliminateOtherRows(augmented, pivotRow, rowCount, colCount, col);

                pivotColToRow[col] = pivotRow;
                pivotRow++;
            }

            int contradictionRow = findFirstContradictoryRow(augmented, rowCount, colCount, allowSurplus);
            if (contradictionRow >= 0) {
                return Solution.infeasible(rowMapping[contradictionRow]);
            }

            int negPivotRow = findFirstNegativePivotRow(augmented, pivotColToRow, colCount);
            if (negPivotRow >= 0) {
                return Solution.infeasible(rowMapping[negPivotRow]);
            }

            double[] result = extractSolutionValues(augmented, pivotColToRow, colCount);

            if (hasUnboundVariables(pivotColToRow)) {
                return Solution.underDetermined(result);
            }

            return Solution.solved(result);
        }

        private static double[][] buildAugmentedMatrix(double[][] a, double[] b, int rowCount, int colCount) {
            double[][] augmented = new double[rowCount][colCount + 1];
            for (int r = 0; r < rowCount; r++) {
                System.arraycopy(a[r], 0, augmented[r], 0, colCount);
                augmented[r][colCount] = b[r];
            }
            return augmented;
        }

        private static int findMaxPivotRow(double[][] augmented, int startRow, int rowCount, int col) {
            int maxRow = startRow;
            double maxValue = Math.abs(augmented[startRow][col]);
            for (int r = startRow + 1; r < rowCount; r++) {
                double val = Math.abs(augmented[r][col]);
                if (val > maxValue) {
                    maxValue = val;
                    maxRow = r;
                }
            }
            return maxRow;
        }

        private static void swapRows(double[][] augmented, int[] rowMapping, int r1, int r2) {
            if (r1 == r2) return;
            double[] temp = augmented[r1];
            augmented[r1] = augmented[r2];
            augmented[r2] = temp;
            int tempMap = rowMapping[r1];
            rowMapping[r1] = rowMapping[r2];
            rowMapping[r2] = tempMap;
        }

        private static void normalizePivotRow(double[][] augmented, int pivotRow, int colCount, int col) {
            double pivot = augmented[pivotRow][col];
            for (int c = col; c <= colCount; c++) {
                augmented[pivotRow][c] /= pivot;
            }
        }

        private static void eliminateOtherRows(double[][] augmented, int pivotRow, int rowCount, int colCount, int col) {
            for (int r = 0; r < rowCount; r++) {
                if (r == pivotRow) continue;
                double factor = augmented[r][col];
                if (Math.abs(factor) < EPSILON) continue;
                for (int c = col; c <= colCount; c++) {
                    augmented[r][c] -= factor * augmented[pivotRow][c];
                }
            }
        }

        private static int findFirstContradictoryRow(double[][] augmented, int rowCount, int colCount, boolean allowSurplus) {
            for (int r = 0; r < rowCount; r++) {
                if (isRowZeroCoefficients(augmented[r], colCount) && isContradictoryRhs(augmented[r][colCount], allowSurplus)) {
                    return r;
                }
            }
            return -1;
        }

        private static boolean isRowZeroCoefficients(double[] row, int colCount) {
            for (int c = 0; c < colCount; c++) {
                if (Math.abs(row[c]) > EPSILON) {
                    return false;
                }
            }
            return true;
        }

        private static boolean isContradictoryRhs(double rhs, boolean allowSurplus) {
            return allowSurplus ? (rhs > EPSILON) : (Math.abs(rhs) > EPSILON);
        }

        private static double[] extractSolutionValues(double[][] augmented, int[] pivotColToRow, int colCount) {
            double[] result = new double[colCount];
            for (int c = 0; c < colCount; c++) {
                int r = pivotColToRow[c];
                if (r >= 0) {
                    result[c] = Math.max(0.0, augmented[r][colCount]);
                } else {
                    result[c] = 0.0;
                }
            }
            return result;
        }

        private static int findFirstNegativePivotRow(double[][] augmented, int[] pivotColToRow, int colCount) {
            for (int c = 0; c < colCount; c++) {
                int r = pivotColToRow[c];
                if (r >= 0 && augmented[r][colCount] < -EPSILON) {
                    return r;
                }
            }
            return -1;
        }

        private static boolean hasUnboundVariables(int[] pivotColToRow) {
            for (int row : pivotColToRow) {
                if (row < 0) return true;
            }
            return false;
        }
    }

    /**
     * Builds linear equation systems (A * x = b) representing material balance conservation,
     * anchor constraints, and shared machine pool capacity bounds across a flow graph.
     */
    public static final class Equations {

        private final List<String> variableNodeIds = new ArrayList<>();
        private final Map<String, Integer> nodeIndexMap = new HashMap<>();
        private final List<double[]> equationsA = new ArrayList<>();
        private final List<Double> equationsB = new ArrayList<>();
        private final List<String> equationLabels = new ArrayList<>();

        public Equations(CoreModelGraph graph) {
            this(graph, null);
        }

        public Equations(CoreModelGraph graph, CoreModelNode anchor) {
            if (graph == null) return;

            Set<String> orderedNodeIds = new LinkedHashSet<>();
            if (anchor != null) {
                if (anchor.isMachine() || anchor.isModule()) {
                    orderedNodeIds.add(anchor.getId());
                }
                Set<String> directSuppliers = com.gtceu.calcboard.CoreSolverTopology.getDirectSuppliers(graph, anchor.getId());
                Set<String> down = com.gtceu.calcboard.CoreSolverTopology.findDownstreamNodes(graph, anchor.getId(), directSuppliers);
                if (down != null) orderedNodeIds.addAll(down);
                Set<String> up = com.gtceu.calcboard.CoreSolverTopology.findUpstreamNodes(graph, anchor.getId(), down);
                if (up != null) orderedNodeIds.addAll(up);
                includeCompoundSiblings(graph, orderedNodeIds);
                includeIntersectingSharedPools(graph, orderedNodeIds);
            } else {
                for (CoreModelNode node : graph.getNodes()) {
                    if (node == null || (!node.isMachine() && !node.isModule())) continue;
                    orderedNodeIds.add(node.getId());
                }
            }

            for (String id : orderedNodeIds) {
                CoreModelNode n = graph.findNodeById(id);
                if (n != null && (n.isMachine() || n.isModule())) {
                    nodeIndexMap.put(id, variableNodeIds.size());
                    variableNodeIds.add(id);
                }
            }
        }

        private void includeCompoundSiblings(CoreModelGraph graph, Set<String> orderedNodeIds) {
            List<String> snapshot = new ArrayList<>(orderedNodeIds);
            for (String id : snapshot) {
                orderedNodeIds.addAll(com.gtceu.calcboard.CoreSolverTopology.collectCompoundGroupIds(graph, id));
            }
        }

        private void includeIntersectingSharedPools(CoreModelGraph graph, Set<String> orderedNodeIds) {
            if (graph.getFrames() == null) return;
            for (CoreModelBox frame : graph.getFrames()) {
                if (!frame.isSharedMachineFrame()) continue;
                if (frameIntersectsNodes(frame, orderedNodeIds)) {
                    addFrameMachines(graph, frame, orderedNodeIds);
                }
            }
        }

        private boolean frameIntersectsNodes(CoreModelBox frame, Set<String> nodeIds) {
            for (String id : nodeIds) {
                if (frame.containsNode(id)) return true;
            }
            return false;
        }

        private void addFrameMachines(CoreModelGraph graph, CoreModelBox frame, Set<String> orderedNodeIds) {
            for (CoreModelNode n : graph.getNodes()) {
                if (frame.containsNode(n.getId()) && (n.isMachine() || n.isModule())) {
                    orderedNodeIds.add(n.getId());
                }
            }
        }

        public List<String> getVariableNodeIds() {
            return Collections.unmodifiableList(variableNodeIds);
        }

        public int getVariableCount() {
            return variableNodeIds.size();
        }

        public void addConservationEquation(String resourceLabel, Map<String, Double> coefficients, double constant) {
            if (coefficients == null || coefficients.isEmpty()) return;
            double[] row = new double[variableNodeIds.size()];
            boolean hasNonZero = false;
            for (Map.Entry<String, Double> entry : coefficients.entrySet()) {
                Integer idx = nodeIndexMap.get(entry.getKey());
                if (idx == null) continue;
                row[idx] = entry.getValue();
                if (Math.abs(entry.getValue()) > 1e-9) {
                    hasNonZero = true;
                }
            }
            if (hasNonZero || Math.abs(constant) > 1e-9) {
                equationsA.add(row);
                equationsB.add(constant);
                equationLabels.add(resourceLabel);
            }
        }

        public void addFixedAnchorEquation(String nodeId, double fixedCount) {
            Integer idx = nodeIndexMap.get(nodeId);
            if (idx == null) return;
            double[] row = new double[variableNodeIds.size()];
            row[idx] = 1.0;
            equationsA.add(row);
            equationsB.add(fixedCount);
            equationLabels.add("anchor:" + nodeId);
        }

        public void addSharedPoolCapacityEquation(Collection<String> poolNodeIds, double totalCapacity) {
            if (poolNodeIds == null || poolNodeIds.isEmpty()) return;
            double[] row = new double[variableNodeIds.size()];
            boolean found = false;
            for (String id : poolNodeIds) {
                Integer idx = nodeIndexMap.get(id);
                if (idx != null) {
                    row[idx] = 1.0;
                    found = true;
                }
            }
            if (found) {
                equationsA.add(row);
                equationsB.add(totalCapacity);
                equationLabels.add("shared_pool");
            }
        }

        public void addCompoundSiblingEquation(String masterId, String siblingId) {
            Integer masterIdx = nodeIndexMap.get(masterId);
            Integer siblingIdx = nodeIndexMap.get(siblingId);
            if (masterIdx == null || siblingIdx == null || masterIdx.equals(siblingIdx)) return;
            double[] row = new double[variableNodeIds.size()];
            row[masterIdx] = 1.0;
            row[siblingIdx] = -1.0;
            equationsA.add(row);
            equationsB.add(0.0);
            equationLabels.add("compound:" + masterId + "=" + siblingId);
        }

        public double[][] buildMatrixA() {
            return equationsA.toArray(new double[0][]);
        }

        public double[] buildVectorB() {
            double[] b = new double[equationsB.size()];
            for (int i = 0; i < equationsB.size(); i++) {
                b[i] = equationsB.get(i);
            }
            return b;
        }

        public String getEquationLabel(int index) {
            if (index >= 0 && index < equationLabels.size()) {
                return equationLabels.get(index);
            }
            return "unknown";
        }

        public String getNodeId(int index) {
            if (index >= 0 && index < variableNodeIds.size()) {
                return variableNodeIds.get(index);
            }
            return null;
        }
    }

    /**
     * Two-stage linear flow balance solver.
     * Stage 1: Formulates graph material balances as a linear system (A * x = b) and solves continuous machine rates.
     * Stage 2: Quantizes continuous rates into integer machine counts and balances buffer surpluses.
     */
    public static final class TwoStage {

        public record SolveResult(
                boolean successful,
                Map<String, Double> machineCounts,
                String infeasibleResourceLabel,
                boolean underDetermined
        ) {
            public static SolveResult solved(Map<String, Double> counts) {
                return new SolveResult(true, counts, null, false);
            }

            public static SolveResult underDetermined(Map<String, Double> counts) {
                return new SolveResult(true, counts, null, true);
            }

            public static SolveResult infeasible(String resourceLabel) {
                return new SolveResult(false, Collections.emptyMap(), resourceLabel, false);
            }
        }

        private TwoStage() {}

        public static SolveResult solve(CoreModelGraph graph, CoreModelNode anchor, boolean integerCounts) {
            if (graph == null || anchor == null || graph.getNodes().isEmpty()) {
                return SolveResult.infeasible("empty_graph");
            }

            Equations system = new Equations(graph, anchor);
            if (system.getVariableCount() == 0) {
                return SolveResult.infeasible("no_machine_nodes");
            }

            buildConservationEquations(graph, system);
            buildAnchorEquation(graph, anchor, system);
            buildSharedPoolEquations(graph, system);
            buildCompoundGroupEquations(graph, system);

            GaussJordan.Solution solution = GaussJordan.solve(
                    system.buildMatrixA(),
                    system.buildVectorB(),
                    true
            );

            if (solution.status() == GaussJordan.ResultStatus.INFEASIBLE) {
                String label = system.getEquationLabel(solution.infeasibleRowIndex());
                return SolveResult.infeasible(label);
            }

            Map<String, Double> continuousRates = extractContinuousRates(system, solution.values());
            Map<String, Double> finalCounts = quantizeRates(graph, anchor, continuousRates, integerCounts);

            if (solution.status() == GaussJordan.ResultStatus.UNDER_DETERMINED) {
                return SolveResult.underDetermined(finalCounts);
            }

            return SolveResult.solved(finalCounts);
        }

        private static void buildConservationEquations(CoreModelGraph graph, Equations system) {
            List<ResourceNet> nets = groupConnectedResourceNets(graph);
            for (ResourceNet net : nets) {
                Map<String, Double> coeffs = new HashMap<>();
                double constant = 0.0;

                for (ProducerPort pp : net.producers) {
                    CoreModelNode p = graph.findNodeById(pp.nodeId);
                    if (p == null || pp.outputIndex < 0 || pp.outputIndex >= p.getOutputs().size()) continue;
                    CoreModelRecipe.Stack outStack = p.getOutputs().get(pp.outputIndex);
                    double singleRate = p.calculateSingleMachineOutputRate(outStack);
                    coeffs.merge(p.getId(), singleRate, Double::sum);
                }

                for (ConsumerPort cp : net.consumers) {
                    CoreModelNode c = graph.findNodeById(cp.nodeId);
                    if (c == null || cp.inputIndex < 0 || cp.inputIndex >= c.getInputs().size()) continue;
                    CoreModelRecipe.Stack inStack = c.getInputs().get(cp.inputIndex);
                    double singleRate = c.calculateSingleMachineInputRate(inStack);
                    coeffs.merge(c.getId(), -singleRate, Double::sum);
                }

                for (CoreModelNode reroute : net.reroutes) {
                    constant += calculateRerouteNetConstant(reroute);
                }

                if (!coeffs.isEmpty()) {
                    system.addConservationEquation(net.resourceKey, coeffs, constant);
                }
            }
        }

        private static double calculateRerouteNetConstant(CoreModelNode reroute) {
            if (reroute == null || !reroute.isJunction()) return 0.0;
            var junction = reroute.asJunction();
            if (junction.isFixedDrain() && junction.getExternalDrainRate() > 0.0) {
                return junction.getExternalDrainRate();
            }
            if (junction.isExternalSupply() && junction.getExternalSupplyRate() > 0.0) {
                return -junction.getExternalSupplyRate();
            }
            return 0.0;
        }

        private static void buildAnchorEquation(CoreModelGraph graph, CoreModelNode anchor, Equations system) {
            if (anchor.isMachine() || anchor.isModule()) {
                double target = anchor.getMachineCount() > 0.0001 ? anchor.getMachineCount() : 1.0;
                system.addFixedAnchorEquation(anchor.getId(), target);
            }
        }

        private static void buildSharedPoolEquations(CoreModelGraph graph, Equations system) {
            if (graph.getFrames() == null) return;
            for (CoreModelBox frame : graph.getFrames()) {
                if (!frame.isSharedMachineFrame()) continue;
                List<String> poolNodeIds = new ArrayList<>();
                for (CoreModelNode n : graph.getNodes()) {
                    if (frame.containsNode(n.getId()) && !n.isReroute()) {
                        poolNodeIds.add(n.getId());
                    }
                }
                if (!poolNodeIds.isEmpty()) {
                    system.addSharedPoolCapacityEquation(poolNodeIds, frame.getTargetPoolCapacity());
                }
            }
        }

        private static void buildCompoundGroupEquations(CoreModelGraph graph, Equations system) {
            Map<String, String> groupRepresentativeMap = new HashMap<>();
            for (String nodeId : system.getVariableNodeIds()) {
                CoreModelNode node = graph.findNodeById(nodeId);
                if (node == null || !node.isCompoundNode()) continue;
                String groupId = node.getCompoundGroupId();
                String repId = groupRepresentativeMap.putIfAbsent(groupId, nodeId);
                if (repId != null && !repId.equals(nodeId)) {
                    system.addCompoundSiblingEquation(repId, nodeId);
                }
            }
        }

        private static Map<String, Double> extractContinuousRates(Equations system, double[] values) {
            Map<String, Double> rates = new LinkedHashMap<>();
            if (values == null) return rates;
            for (int i = 0; i < system.getVariableCount(); i++) {
                String nodeId = system.getNodeId(i);
                if (nodeId != null && i < values.length) {
                    rates.put(nodeId, values[i]);
                }
            }
            return rates;
        }

        private static Map<String, Double> quantizeRates(CoreModelGraph graph, CoreModelNode anchor, Map<String, Double> continuousRates, boolean integerCounts) {
            Map<String, Double> quantized = new LinkedHashMap<>();

            for (Map.Entry<String, Double> entry : continuousRates.entrySet()) {
                CoreModelNode node = graph.findNodeById(entry.getKey());
                if (node == null) continue;
                double count = entry.getValue();

                double finalCount = Matrix.quantizeMachineCount(
                        graph,
                        node,
                        count,
                        Matrix.CountRoundingMode.CEIL,
                        integerCounts
                );
                quantized.put(entry.getKey(), finalCount);
            }
            return quantized;
        }

        private record PortRef(String nodeId, boolean isOutput, int portIndex) {}
        private record ProducerPort(String nodeId, int outputIndex) {}
        private record ConsumerPort(String nodeId, int inputIndex) {}

        private static class ResourceNet {
            final String resourceKey;
            final Set<ProducerPort> producers = new LinkedHashSet<>();
            final Set<ConsumerPort> consumers = new LinkedHashSet<>();
            final Set<CoreModelNode> reroutes = new LinkedHashSet<>();

            ResourceNet(String resourceKey) {
                this.resourceKey = resourceKey;
            }
        }

        private static class PortDisjointSet {
            private final Map<PortRef, PortRef> parent = new HashMap<>();

            PortRef find(PortRef p) {
                PortRef par = parent.computeIfAbsent(p, k -> k);
                if (par.equals(p)) return p;
                PortRef root = find(par);
                parent.put(p, root);
                return root;
            }

            void union(PortRef p1, PortRef p2) {
                PortRef r1 = find(p1);
                PortRef r2 = find(p2);
                if (!r1.equals(r2)) {
                    parent.put(r1, r2);
                }
            }
        }

        private static List<ResourceNet> groupConnectedResourceNets(CoreModelGraph graph) {
            PortDisjointSet dsu = new PortDisjointSet();

            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.outputIndex() < 0 || edge.inputIndex() < 0) continue;
                PortRef srcPort = new PortRef(edge.fromNodeId(), true, edge.outputIndex());
                PortRef dstPort = new PortRef(edge.toNodeId(), false, edge.inputIndex());
                dsu.union(srcPort, dstPort);
            }

            for (CoreModelNode node : graph.getNodes()) {
                if (node.isReroute()) {
                    PortRef inPort = new PortRef(node.getId(), false, 0);
                    PortRef outPort = new PortRef(node.getId(), true, 0);
                    dsu.union(inPort, outPort);
                }
            }

            Map<PortRef, ResourceNet> netMap = new LinkedHashMap<>();

            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.outputIndex() < 0 || edge.inputIndex() < 0) continue;
                CoreModelNode src = graph.findNodeById(edge.fromNodeId());
                CoreModelNode dst = graph.findNodeById(edge.toNodeId());
                if (src == null || dst == null) continue;

                PortRef srcPort = new PortRef(edge.fromNodeId(), true, edge.outputIndex());
                PortRef root = dsu.find(srcPort);

                String resourceKey = resolveEdgeResourceKey(src, edge.outputIndex(), dst, edge.inputIndex());
                if (resourceKey == null) continue;

                ResourceNet net = netMap.computeIfAbsent(root, r -> new ResourceNet(resourceKey));
                registerPortInNet(src, true, edge.outputIndex(), net);
                registerPortInNet(dst, false, edge.inputIndex(), net);
            }

            return new ArrayList<>(netMap.values());
        }

        private static void registerPortInNet(CoreModelNode node, boolean isOutput, int portIndex, ResourceNet net) {
            if (node.isReroute()) {
                net.reroutes.add(node);
            } else if (isOutput) {
                net.producers.add(new ProducerPort(node.getId(), portIndex));
            } else {
                net.consumers.add(new ConsumerPort(node.getId(), portIndex));
            }
        }

        private static String resolveEdgeResourceKey(CoreModelNode src, int outIdx, CoreModelNode dst, int inIdx) {
            if (!src.isReroute() && outIdx >= 0 && outIdx < src.getOutputs().size()) {
                CoreModelRecipe.Stack stack = src.getOutputs().get(outIdx);
                return stack.getType() + ":" + stack.getId();
            }
            if (!dst.isReroute() && inIdx >= 0 && inIdx < dst.getInputs().size()) {
                CoreModelRecipe.Stack stack = dst.getInputs().get(inIdx);
                return stack.getType() + ":" + stack.getId();
            }
            return null;
        }
    }
}
