package com.gtceu.calcboard;

import java.util.*;

/**
 * Analyzes graph topology, finding upstream/downstream subgraphs,
 * direct suppliers, and supplier propagation chains.
 */
public final class CoreSolverTopology {

    private CoreSolverTopology() {}

    public static Set<String> getDirectSuppliers(CoreModelGraph graph, String targetNodeId) {
        Set<String> directSuppliers = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        for (String id : collectCompoundGroupIds(graph, targetNodeId)) {
            if (visited.add(id)) { queue.add(id); }
        }

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            collectDirectSuppliersForNode(graph, currId, visited, queue, directSuppliers);
        }
        return directSuppliers;
    }

    private static void collectDirectSuppliersForNode(
            CoreModelGraph graph,
            String currId,
            Set<String> visited,
            Queue<String> queue,
            Set<String> directSuppliers
    ) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(currId)) continue;
            CoreModelNode src = graph.findNodeById(edge.fromNodeId());
            if (src == null || !visited.add(src.id)) continue;

            if (src.isJunction()) { queue.add(src.id); } else { addDirectSupplierAndSiblings(graph, src, visited, directSuppliers); }
        }
    }

    private static void addDirectSupplierAndSiblings(CoreModelGraph graph, CoreModelNode src, Set<String> visited, Set<String> directSuppliers) {
        directSuppliers.add(src.id);
        if (!src.isCompoundNode()) return;
        for (CoreModelNode sibling : graph.findCompoundSiblingNodes(src.getCompoundGroupId())) {
            visited.add(sibling.id);
            directSuppliers.add(sibling.id);
        }
    }

    public static Set<String> findDownstreamNodes(CoreModelGraph graph, String anchorId, Set<String> directAnchorSuppliers) {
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
            CoreModelGraph graph,
            String currId,
            Set<String> anchorGroupIds,
            Set<String> directAnchorSuppliers,
            Set<String> downstream,
            Queue<String> queue
    ) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.fromNodeId().equals(currId)) continue;
            String nextId = edge.toNodeId();
            offerDownstreamNodeAndSiblings(graph, nextId, anchorGroupIds, directAnchorSuppliers, downstream, queue);
        }
    }

    private static void offerDownstreamNodeAndSiblings(
            CoreModelGraph graph,
            String nodeId,
            Set<String> anchorGroupIds,
            Set<String> directAnchorSuppliers,
            Set<String> downstream,
            Queue<String> queue
    ) {
        for (String groupMemberId : collectCompoundGroupIds(graph, nodeId)) {
            if (anchorGroupIds.contains(groupMemberId) || directAnchorSuppliers.contains(groupMemberId)) continue;
            if (downstream.add(groupMemberId)) { queue.add(groupMemberId); }
        }
    }

    public static Set<String> findUpstreamNodes(CoreModelGraph graph, String anchorId, Set<String> downstreamNodes) {
        Set<String> upstream = new LinkedHashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        Set<String> anchorGroupIds = collectCompoundGroupIds(graph, anchorId);
        queue.addAll(anchorGroupIds);
        if (downstreamNodes != null) { queue.addAll(downstreamNodes); }

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            collectUpstreamForNode(graph, currId, anchorGroupIds, downstreamNodes, upstream, queue);
        }
        return upstream;
    }

    private static void collectUpstreamForNode(
            CoreModelGraph graph,
            String currId,
            Set<String> anchorGroupIds,
            Set<String> downstreamNodes,
            Set<String> upstream,
            Queue<String> queue
    ) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(currId)) continue;
            String prevId = edge.fromNodeId();
            offerUpstreamNodeAndSiblings(graph, prevId, anchorGroupIds, downstreamNodes, upstream, queue);
        }
    }

    private static void offerUpstreamNodeAndSiblings(
            CoreModelGraph graph,
            String nodeId,
            Set<String> anchorGroupIds,
            Set<String> downstreamNodes,
            Set<String> upstream,
            Queue<String> queue
    ) {
        for (String groupMemberId : collectCompoundGroupIds(graph, nodeId)) {
            if (anchorGroupIds.contains(groupMemberId)) continue;
            if (downstreamNodes != null && downstreamNodes.contains(groupMemberId)) continue;
            if (upstream.add(groupMemberId)) { queue.add(groupMemberId); }
        }
    }

    public static Set<String> collectCompoundGroupIds(CoreModelGraph graph, String nodeId) {
        if (nodeId == null) return Collections.emptySet();
        if (graph == null) return Set.of(nodeId);
        CoreModelNode node = graph.findNodeById(nodeId);
        if (node == null || !node.isCompoundNode()) { return Set.of(nodeId); }
        Set<String> ids = new LinkedHashSet<>();
        ids.add(nodeId);
        for (CoreModelNode sibling : graph.findCompoundSiblingNodes(node.getCompoundGroupId())) { ids.add(sibling.id); }
        return ids;
    }

    public static void collectFeedingProducers(CoreModelGraph graph, String targetNodeId, int inIdx, Set<CoreModelNode> result) {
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

            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                processFeedingEdge(graph, edge, currNodeId, currInIdx, visited, queue, result);
            }
        }
    }

    private static void processFeedingEdge(
            CoreModelGraph graph,
            CoreModelGraph.ConnectionEdge edge,
            String currNodeId,
            int currInIdx,
            Set<String> visited,
            Queue<String> queue,
            Set<CoreModelNode> result
    ) {
        if (!edge.toNodeId().equals(currNodeId) || edge.inputIndex() != currInIdx) return;
        CoreModelNode src = graph.findNodeById(edge.fromNodeId());
        if (src == null) return;

        if (!src.isJunction()) {
            result.add(src);
            return;
        }

        if (src.isExternalSupply() || src.isInfiniteSupply() || src.isBaseNode) { result.add(src); }
        String nextKey = src.id + ":0";
        if (visited.add(nextKey)) { queue.add(nextKey); }
    }

    public static Set<String> findConnectedComponent(CoreModelGraph graph, Collection<String> startNodeIds) {
        if (graph == null || startNodeIds == null || startNodeIds.isEmpty()) { return Collections.emptySet(); }

        Set<String> connected = new LinkedHashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        for (String id : startNodeIds) {
            if (id != null && connected.add(id)) { queue.add(id); }
        }

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            collectAdjacentNodeIds(graph, currId, connected, queue);
        }
        return connected;
    }

    private static void collectAdjacentNodeIds(CoreModelGraph graph, String currId, Set<String> connected, Queue<String> queue) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(currId)) {
                offerConnectedNode(edge.toNodeId(), connected, queue);
            } else if (edge.toNodeId().equals(currId)) { offerConnectedNode(edge.fromNodeId(), connected, queue); }
        }
        for (String siblingId : collectCompoundGroupIds(graph, currId)) { offerConnectedNode(siblingId, connected, queue); }
    }

    private static void offerConnectedNode(String nodeId, Set<String> connected, Queue<String> queue) {
        if (connected.add(nodeId)) { queue.add(nodeId); }
    }

    public static boolean hasDirectedPath(CoreModelGraph graph, String fromId, String toId) {
        if (graph == null || fromId == null || toId == null) return false;
        if (fromId.equals(toId)) return true;

        Queue<String> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(fromId);
        visited.add(fromId);

        while (!queue.isEmpty()) {
            String currId = queue.poll();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (!edge.fromNodeId().equals(currId)) continue;
                String nextId = edge.toNodeId();
                if (nextId.equals(toId)) return true;
                if (visited.add(nextId)) { queue.add(nextId); }
            }
        }
        return false;
    }

    public static List<CoreModelGraph.ConnectionEdge> findExternalBoundaryEdges(CoreModelGraph graph, CoreModelBox frame) {
        if (graph == null || frame == null) return Collections.emptyList();
        Set<String> enclosedIds = new HashSet<>(frame.containedNodeIds);
        for (CoreModelNode n : frame.getEnclosedNodes(graph)) { enclosedIds.add(n.id); }
        List<CoreModelGraph.ConnectionEdge> boundaryEdges = new ArrayList<>();
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromInside = enclosedIds.contains(edge.fromNodeId());
            boolean toInside = enclosedIds.contains(edge.toNodeId());
            if (fromInside ^ toInside) { boundaryEdges.add(edge); }
        }
        return boundaryEdges;
    }

    /**
     * Fast O(V + E) directed cycle detector for CoreModelGraph canvas connections using 3-color DFS.
     */
    public static final class Cycles {

        private enum Color {
            WHITE,
            GRAY,
            BLACK
        }

        private Cycles() {}

        public static boolean hasCycle(CoreModelGraph graph) {
            if (graph == null || graph.getNodes().isEmpty() || graph.getConnections().isEmpty()) { return false; }

            Map<String, List<String>> adj = buildAdjacencyMap(graph);
            Map<String, Color> colors = initColorMap(graph.getNodes());

            for (CoreModelNode startNode : graph.getNodes()) {
                if (colors.get(startNode.id) == Color.WHITE && traverseComponent(startNode.id, adj, colors)) { return true; }
            }
            return false;
        }

        private static Map<String, List<String>> buildAdjacencyMap(CoreModelGraph graph) {
            Map<String, List<String>> adj = new HashMap<>();
            for (CoreModelNode node : graph.getNodes()) { adj.put(node.id, new ArrayList<>()); }
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                List<String> neighbors = adj.get(edge.fromNodeId());
                if (neighbors != null && adj.containsKey(edge.toNodeId())) { neighbors.add(edge.toNodeId()); }
            }
            return adj;
        }

        private static Map<String, Color> initColorMap(List<CoreModelNode> nodes) {
            Map<String, Color> colors = new HashMap<>();
            for (CoreModelNode node : nodes) { colors.put(node.id, Color.WHITE); }
            return colors;
        }

        private static boolean traverseComponent(String startId, Map<String, List<String>> adj, Map<String, Color> colors) {
            Deque<String> stack = new ArrayDeque<>();
            stack.push(startId);

            while (!stack.isEmpty()) {
                if (processCurrentNode(stack, adj, colors)) { return true; }
            }
            return false;
        }

        private static boolean processCurrentNode(Deque<String> stack, Map<String, List<String>> adj, Map<String, Color> colors) {
            String curr = stack.peek();
            if (colors.get(curr) == Color.WHITE) { colors.put(curr, Color.GRAY); }

            List<String> neighbors = adj.getOrDefault(curr, Collections.emptyList());
            for (String next : neighbors) {
                Color nextColor = colors.get(next);
                if (nextColor == Color.GRAY) { return true; }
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
