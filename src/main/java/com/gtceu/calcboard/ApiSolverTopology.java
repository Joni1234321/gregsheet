package com.gtceu.calcboard;

import java.util.*;

/**
 * Analyzes graph topology, finding upstream/downstream subgraphs,
 * direct suppliers, and supplier propagation chains.
 */
public final class ApiSolverTopology {

    private ApiSolverTopology() {}

    public static Set<String> getDirectSuppliers(ApiModelGraph graph, String targetNodeId) {
        Set<String> directSuppliers = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        for (String id : collectCompoundGroupIds(graph, targetNodeId)) {
            if (visited.add(id)) {
                queue.add(id);
            }
        }

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            collectDirectSuppliersForNode(graph, currId, visited, queue, directSuppliers);
        }
        return directSuppliers;
    }

    private static void collectDirectSuppliersForNode(
            ApiModelGraph graph,
            String currId,
            Set<String> visited,
            Queue<String> queue,
            Set<String> directSuppliers
    ) {
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(currId)) continue;
            ApiModelNode src = graph.findNodeById(edge.fromNodeId());
            if (src == null || !visited.add(src.getId())) continue;

            if (src.isReroute()) {
                queue.add(src.getId());
            } else {
                addDirectSupplierAndSiblings(graph, src, visited, directSuppliers);
            }
        }
    }

    private static void addDirectSupplierAndSiblings(
            ApiModelGraph graph,
            ApiModelNode src,
            Set<String> visited,
            Set<String> directSuppliers
    ) {
        directSuppliers.add(src.getId());
        if (!src.isCompoundNode()) return;
        for (ApiModelNode sibling : graph.findCompoundSiblingNodes(src.getCompoundGroupId())) {
            visited.add(sibling.getId());
            directSuppliers.add(sibling.getId());
        }
    }

    public static Set<String> findDownstreamNodes(ApiModelGraph graph, String anchorId, Set<String> directAnchorSuppliers) {
        Set<String> downstream = new LinkedHashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        Set<String> anchorGroupIds = collectCompoundGroupIds(graph, anchorId);
        queue.addAll(anchorGroupIds);

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            collectDownstreamForNode(graph, currId, anchorGroupIds, directAnchorSuppliers, downstream, queue);
        }
        return downstream;
    }

    private static void collectDownstreamForNode(
            ApiModelGraph graph,
            String currId,
            Set<String> anchorGroupIds,
            Set<String> directAnchorSuppliers,
            Set<String> downstream,
            Queue<String> queue
    ) {
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.fromNodeId().equals(currId)) continue;
            String nextId = edge.toNodeId();
            offerDownstreamNodeAndSiblings(graph, nextId, anchorGroupIds, directAnchorSuppliers, downstream, queue);
        }
    }

    private static void offerDownstreamNodeAndSiblings(
            ApiModelGraph graph,
            String nodeId,
            Set<String> anchorGroupIds,
            Set<String> directAnchorSuppliers,
            Set<String> downstream,
            Queue<String> queue
    ) {
        for (String groupMemberId : collectCompoundGroupIds(graph, nodeId)) {
            if (anchorGroupIds.contains(groupMemberId) || directAnchorSuppliers.contains(groupMemberId)) continue;
            if (downstream.add(groupMemberId)) {
                queue.add(groupMemberId);
            }
        }
    }

    public static Set<String> findUpstreamNodes(ApiModelGraph graph, String anchorId, Set<String> downstreamNodes) {
        Set<String> upstream = new LinkedHashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        Set<String> anchorGroupIds = collectCompoundGroupIds(graph, anchorId);
        queue.addAll(anchorGroupIds);
        if (downstreamNodes != null) {
            queue.addAll(downstreamNodes);
        }

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            collectUpstreamForNode(graph, currId, anchorGroupIds, downstreamNodes, upstream, queue);
        }
        return upstream;
    }

    private static void collectUpstreamForNode(
            ApiModelGraph graph,
            String currId,
            Set<String> anchorGroupIds,
            Set<String> downstreamNodes,
            Set<String> upstream,
            Queue<String> queue
    ) {
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(currId)) continue;
            String prevId = edge.fromNodeId();
            offerUpstreamNodeAndSiblings(graph, prevId, anchorGroupIds, downstreamNodes, upstream, queue);
        }
    }

    private static void offerUpstreamNodeAndSiblings(
            ApiModelGraph graph,
            String nodeId,
            Set<String> anchorGroupIds,
            Set<String> downstreamNodes,
            Set<String> upstream,
            Queue<String> queue
    ) {
        for (String groupMemberId : collectCompoundGroupIds(graph, nodeId)) {
            if (anchorGroupIds.contains(groupMemberId)) continue;
            if (downstreamNodes != null && downstreamNodes.contains(groupMemberId)) continue;
            if (upstream.add(groupMemberId)) {
                queue.add(groupMemberId);
            }
        }
    }

    public static Set<String> collectCompoundGroupIds(ApiModelGraph graph, String nodeId) {
        if (nodeId == null) return Collections.emptySet();
        if (graph == null) return Set.of(nodeId);
        ApiModelNode node = graph.findNodeById(nodeId);
        if (node == null || !node.isCompoundNode()) {
            return Set.of(nodeId);
        }
        Set<String> ids = new LinkedHashSet<>();
        ids.add(nodeId);
        for (ApiModelNode sibling : graph.findCompoundSiblingNodes(node.getCompoundGroupId())) {
            ids.add(sibling.getId());
        }
        return ids;
    }

    public static void collectFeedingProducers(ApiModelGraph graph, String targetNodeId, int inIdx, Set<ApiModelNode> result) {
        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(targetNodeId + ":" + inIdx);
        visited.add(targetNodeId + ":" + inIdx);

        while (!queue.isEmpty()) {
            String curr = queue.poll();
            int colonIdx = curr.indexOf(':');
            if (colonIdx < 0) continue;
            String currNodeId = curr.substring(0, colonIdx);
            int currInIdx = Integer.parseInt(curr.substring(colonIdx + 1));

            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                processFeedingEdge(graph, edge, currNodeId, currInIdx, visited, queue, result);
            }
        }
    }

    private static void processFeedingEdge(
            ApiModelGraph graph,
            ApiModelGraph.ConnectionEdge edge,
            String currNodeId,
            int currInIdx,
            Set<String> visited,
            Queue<String> queue,
            Set<ApiModelNode> result
    ) {
        if (!edge.toNodeId().equals(currNodeId) || edge.inputIndex() != currInIdx) return;
        ApiModelNode src = graph.findNodeById(edge.fromNodeId());
        if (src == null) return;

        if (!src.isReroute()) {
            result.add(src);
            return;
        }

        if (src.isExternalSupply() || src.isInfiniteSupply() || src.isBaseNode()) {
            result.add(src);
        }
        String nextKey = src.getId() + ":0";
        if (visited.add(nextKey)) {
            queue.add(nextKey);
        }
    }

    public static Set<String> findConnectedComponent(ApiModelGraph graph, Collection<String> startNodeIds) {
        if (graph == null || startNodeIds == null || startNodeIds.isEmpty()) {
            return Collections.emptySet();
        }

        Set<String> connected = new LinkedHashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        for (String id : startNodeIds) {
            if (id != null && connected.add(id)) {
                queue.add(id);
            }
        }

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            collectAdjacentNodeIds(graph, currId, connected, queue);
        }
        return connected;
    }

    private static void collectAdjacentNodeIds(ApiModelGraph graph, String currId, Set<String> connected, Queue<String> queue) {
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(currId)) {
                offerConnectedNode(edge.toNodeId(), connected, queue);
            } else if (edge.toNodeId().equals(currId)) {
                offerConnectedNode(edge.fromNodeId(), connected, queue);
            }
        }
        for (String siblingId : collectCompoundGroupIds(graph, currId)) {
            offerConnectedNode(siblingId, connected, queue);
        }
    }

    private static void offerConnectedNode(String nodeId, Set<String> connected, Queue<String> queue) {
        if (connected.add(nodeId)) {
            queue.add(nodeId);
        }
    }

    public static boolean hasDirectedPath(ApiModelGraph graph, String fromId, String toId) {
        if (graph == null || fromId == null || toId == null) return false;
        if (fromId.equals(toId)) return true;

        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(fromId);
        visited.add(fromId);

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (!edge.fromNodeId().equals(currId)) continue;
                String nextId = edge.toNodeId();
                if (nextId.equals(toId)) return true;
                if (visited.add(nextId)) {
                    queue.add(nextId);
                }
            }
        }
        return false;
    }

    public static List<ApiModelGraph.ConnectionEdge> findExternalBoundaryEdges(ApiModelGraph graph, ApiModelBox frame) {
        if (graph == null || frame == null) return Collections.emptyList();
        Set<String> enclosedIds = new HashSet<>(frame.getContainedNodeIds());
        for (ApiModelNode n : frame.getEnclosedNodes(graph)) {
            enclosedIds.add(n.getId());
        }
        List<ApiModelGraph.ConnectionEdge> boundaryEdges = new ArrayList<>();
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromInside = enclosedIds.contains(edge.fromNodeId());
            boolean toInside = enclosedIds.contains(edge.toNodeId());
            if (fromInside ^ toInside) {
                boundaryEdges.add(edge);
            }
        }
        return boundaryEdges;
    }

    /**
     * Aggregates boundary I/O ports across all operational nodes enclosed within a folded group frame.
     *
     * @param graph the flow graph containing the nodes
     * @param frame the folded group frame
     * @return the aggregated port summary containing grouped input and output ports
     */
    public static FoldedPortSummary aggregateFoldedPorts(ApiModelGraph graph, ApiModelBox frame) {
        if (graph == null || frame == null) {
            return new FoldedPortSummary(Collections.emptyList(), Collections.emptyList());
        }
        FoldedPortSummary cached = frame.getCachedFoldedPortSummary();
        if (cached != null) {
            return cached;
        }

        Map<String, AggregatedFoldedPortBuilder> inputBuilders = new LinkedHashMap<>();
        Map<String, AggregatedFoldedPortBuilder> outputBuilders = new LinkedHashMap<>();

        for (ApiModelNode node : frame.getEnclosedNodes(graph)) {
            if (node == null || node.isReroute() || !node.isOperational(graph)) continue;

            for (int i = 0; i < node.getInputs().size(); i++) {
                ApiModelRecipe.Stack stack = node.getInputs().get(i);
                if (stack == null || stack.getAmount() <= 0.0) continue;
                String key = (stack.isFluid() ? "F:" : "I:") + (stack.getId() != null ? stack.getId().toString() : "null");
                double nominal = node.getInputSlotRate(i, false);
                double actual = node.getInputSlotRate(i, true);
                inputBuilders.computeIfAbsent(key, k -> new AggregatedFoldedPortBuilder(stack, true))
                        .add(nominal, actual, new ApiModelNode.PortOrigin(node.getId(), i));
            }

            for (int i = 0; i < node.getOutputs().size(); i++) {
                ApiModelRecipe.Stack stack = node.getOutputs().get(i);
                if (stack == null || stack.getAmount() <= 0.0) continue;
                String key = (stack.isFluid() ? "F:" : "I:") + (stack.getId() != null ? stack.getId().toString() : "null");
                double nominal = node.getOutputSlotRate(i, false);
                double actual = node.getOutputSlotRate(i, true);
                outputBuilders.computeIfAbsent(key, k -> new AggregatedFoldedPortBuilder(stack, false))
                        .add(nominal, actual, new ApiModelNode.PortOrigin(node.getId(), i));
            }
        }

        List<AggregatedFoldedPort> inputs = new ArrayList<>(inputBuilders.size());
        for (AggregatedFoldedPortBuilder b : inputBuilders.values()) {
            inputs.add(b.build());
        }

        List<AggregatedFoldedPort> outputs = new ArrayList<>(outputBuilders.size());
        for (AggregatedFoldedPortBuilder b : outputBuilders.values()) {
            outputs.add(b.build());
        }

        FoldedPortSummary summary = new FoldedPortSummary(inputs, outputs);
        frame.setCachedFoldedPortSummary(summary);
        return summary;
    }

    /**
     * Represents a single aggregated virtual port on a folded shared pool card.
     */
    public record AggregatedFoldedPort(
            ApiModelRecipe.Stack ingredient,
            double nominalRate,
            double actualRate,
            boolean isInput,
            boolean hasDeficit,
            List<ApiModelNode.PortOrigin> internalOrigins
    ) {}

    /**
     * Container holding all aggregated input and output ports for a folded frame.
     */
    public record FoldedPortSummary(
            List<AggregatedFoldedPort> inputs,
            List<AggregatedFoldedPort> outputs,
            Map<ApiModelNode.PortOrigin, Integer> inputOriginMap,
            Map<ApiModelNode.PortOrigin, Integer> outputOriginMap
    ) {
        public FoldedPortSummary(List<AggregatedFoldedPort> inputs, List<AggregatedFoldedPort> outputs) {
            this(inputs, outputs, buildOriginMap(inputs), buildOriginMap(outputs));
        }

        private static Map<ApiModelNode.PortOrigin, Integer> buildOriginMap(List<AggregatedFoldedPort> ports) {
            if (ports == null || ports.isEmpty()) return Collections.emptyMap();
            Map<ApiModelNode.PortOrigin, Integer> map = new HashMap<>();
            for (int i = 0; i < ports.size(); i++) {
                for (ApiModelNode.PortOrigin origin : ports.get(i).internalOrigins()) {
                    map.putIfAbsent(origin, i);
                }
            }
            return map;
        }

        public int maxPortCount() {
            return Math.max(inputs.size(), outputs.size());
        }

        public int findInputIndexForOrigin(String nodeId, int portIndex) {
            if (inputOriginMap != null && nodeId != null) {
                Integer idx = inputOriginMap.get(new ApiModelNode.PortOrigin(nodeId, portIndex));
                if (idx != null) return idx;
            }
            return -1;
        }

        public int findOutputIndexForOrigin(String nodeId, int portIndex) {
            if (outputOriginMap != null && nodeId != null) {
                Integer idx = outputOriginMap.get(new ApiModelNode.PortOrigin(nodeId, portIndex));
                if (idx != null) return idx;
            }
            return -1;
        }
    }

    private static class AggregatedFoldedPortBuilder {
        private final ApiModelRecipe.Stack baseStack;
        private final boolean isInput;
        private double nominalRate = 0.0;
        private double actualRate = 0.0;
        private final List<ApiModelNode.PortOrigin> origins = new ArrayList<>();

        public AggregatedFoldedPortBuilder(ApiModelRecipe.Stack baseStack, boolean isInput) {
            this.baseStack = baseStack;
            this.isInput = isInput;
        }

        public void add(double nominal, double actual, ApiModelNode.PortOrigin origin) {
            this.nominalRate += nominal;
            this.actualRate += actual;
            this.origins.add(origin);
        }

        public AggregatedFoldedPort build() {
            ApiModelRecipe.Stack displayStack = baseStack.withAmount(nominalRate);
            boolean hasDeficit = isInput && (actualRate < nominalRate - 0.001);
            return new AggregatedFoldedPort(displayStack, nominalRate, actualRate, isInput, hasDeficit, origins);
        }
    }

    /**
     * Fast O(V + E) directed cycle detector for ApiModelGraph canvas connections using 3-color DFS.
     */
    public static final class Cycles {

        private enum Color {
            WHITE,
            GRAY,
            BLACK
        }

        private Cycles() {}

        public static boolean hasCycle(ApiModelGraph graph) {
            if (graph == null || graph.getNodes().isEmpty() || graph.getConnections().isEmpty()) {
                return false;
            }

            Map<String, List<String>> adj = buildAdjacencyMap(graph);
            Map<String, Color> colors = initColorMap(graph.getNodes());

            for (ApiModelNode startNode : graph.getNodes()) {
                if (colors.get(startNode.getId()) == Color.WHITE && traverseComponent(startNode.getId(), adj, colors)) {
                    return true;
                }
            }
            return false;
        }

        private static Map<String, List<String>> buildAdjacencyMap(ApiModelGraph graph) {
            Map<String, List<String>> adj = new HashMap<>();
            for (ApiModelNode node : graph.getNodes()) {
                adj.put(node.getId(), new ArrayList<>());
            }
            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                List<String> neighbors = adj.get(edge.fromNodeId());
                if (neighbors != null && adj.containsKey(edge.toNodeId())) {
                    neighbors.add(edge.toNodeId());
                }
            }
            return adj;
        }

        private static Map<String, Color> initColorMap(List<ApiModelNode> nodes) {
            Map<String, Color> colors = new HashMap<>();
            for (ApiModelNode node : nodes) {
                colors.put(node.getId(), Color.WHITE);
            }
            return colors;
        }

        private static boolean traverseComponent(String startId, Map<String, List<String>> adj, Map<String, Color> colors) {
            Deque<String> stack = new ArrayDeque<>();
            stack.push(startId);

            while (!stack.isEmpty()) {
                if (processCurrentNode(stack, adj, colors)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean processCurrentNode(Deque<String> stack, Map<String, List<String>> adj, Map<String, Color> colors) {
            String curr = stack.peek();
            if (colors.get(curr) == Color.WHITE) {
                colors.put(curr, Color.GRAY);
            }

            List<String> neighbors = adj.getOrDefault(curr, Collections.emptyList());
            for (String next : neighbors) {
                Color nextColor = colors.get(next);
                if (nextColor == Color.GRAY) {
                    return true;
                }
                if (nextColor == Color.WHITE) {
                    stack.push(next);
                    return false;
                }
            }

            stack.pop();
            colors.put(curr, Color.BLACK);
            return false;
        }
    }
}
