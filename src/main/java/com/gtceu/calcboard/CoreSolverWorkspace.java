package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelGraph.ConnectionEdge;
import java.util.*;
/**
 * Junctions linked across pages. A source junction shares its flow over its wires and its links to other pages; each
 * linked junction then supplies what it was given. Pages are worked out source first; pages that link in a circle get nothing over those links.
 */
public final class CoreSolverWorkspace {
    private CoreSolverWorkspace() {}
    public record InterPageLink(String sourcePageId, String sourceNodeId, String targetPageId, String targetNodeId, int priority, double fixedLimit) {}
    public record WorkspaceFlowResult(List<String> topologicalOrder, Set<String> circularPageIds, Set<String> circularNodeIds, Set<String> brokenLinkNodeIds, Set<String> starvedNodeIds,
                                      Map<String, Double> allocatedRates, Map<String, Double> demandRates) {
        public static final WorkspaceFlowResult EMPTY = new WorkspaceFlowResult(List.of(), Set.of(), Set.of(), Set.of(), Set.of(), Map.of(), Map.of());
        public boolean hasCycles() { return !circularPageIds.isEmpty(); }
        public boolean isBroken(String nodeId) { return brokenLinkNodeIds.contains(nodeId); }
        public boolean isCircular(String nodeId) { return circularNodeIds.contains(nodeId); }
        public boolean isStarved(String nodeId) { return starvedNodeIds.contains(nodeId); }
        public double getAllocatedRate(String nodeId) { return allocatedRates.getOrDefault(nodeId, 0.0); }
        public double getDemandRate(String nodeId) { return demandRates.getOrDefault(nodeId, 0.0); }
    }
    public record SourceJunctionMetrics(double totalProduction, double localDemand, double remoteExport, double totalUsage, double availableSurplus) {
        public static final SourceJunctionMetrics EMPTY = new SourceJunctionMetrics(0.0, 0.0, 0.0, 0.0, 0.0);
    }
    public static volatile WorkspaceFlowResult lastResult = WorkspaceFlowResult.EMPTY;
    private static volatile Map<String, CoreStoragePages.Page> lastPageMap = Map.of();
    private static volatile List<InterPageLink> lastLinks = List.of();
    public static void invalidate() {
        lastResult = WorkspaceFlowResult.EMPTY;
        lastPageMap = Map.of();
        lastLinks = List.of();
    }
    public static SourceJunctionMetrics calculateSourceJunctionMetrics(CoreStoragePages.Page page, CoreModelNode node) {
        if (page == null || node == null || page.graph == null) return SourceJunctionMetrics.EMPTY;
        double made = calculateJunctionProduction(node, page.graph);
        double local = CoreSolver.portDemand(page.graph, node, 0, true) + (node.isFixedDrain() ? node.getExternalDrainRate() : 0.0);
        double used = local + node.getAllocatedExportRate();
        return new SourceJunctionMetrics(made, local, node.getAllocatedExportRate(), used, Double.isInfinite(made) ? Double.POSITIVE_INFINITY : Math.max(0.0, made - used));
    }
    public static double calculateJunctionProduction(CoreModelNode node, CoreModelGraph graph) {
        if (node == null) return 0.0;
        if (node.isInfiniteSupply()) return Double.POSITIVE_INFINITY;
        if (node.isExternalSupply()) return node.getExternalSupplyRate();
        if (graph == null || graph.getConnections().stream().noneMatch(e -> e.toNodeId().equals(node.id) && e.inputIndex() == 0)) return 0.0;
        return CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0);
    }
    /** The highest wire priority after a node, looking through junctions on unprioritised wires. */
    public static int getOutgoingMaxPriority(CoreModelGraph graph, CoreModelNode node) { return maxPriority(graph, node, new HashSet<>()); }
    private static int maxPriority(CoreModelGraph graph, CoreModelNode node, Set<String> seen) {
        if (graph == null || node == null || !seen.add(node.id)) return 0;
        int max = 0;
        for (ConnectionEdge e : graph.getConnections()) {
            if (!e.fromNodeId().equals(node.id) || e.outputIndex() != 0) continue;
            max = Math.max(max, e.priority());
            CoreModelNode next = graph.findNodeById(e.toNodeId());
            if (next != null && next.isJunction() && e.priority() == 0) max = Math.max(max, maxPriority(graph, next, seen));
        }
        return max;
    }
    public static CoreStoragePages.Page getPage(String pageId) {
        if (pageId == null) return null;
        CoreStoragePages.Page page = lastPageMap.get(pageId);
        return page != null ? page : CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null);
    }
    public static String findPageIdForGraph(CoreModelGraph graph) {
        if (graph == null) return null;
        for (Map.Entry<String, CoreStoragePages.Page> e : lastPageMap.entrySet()) if (e.getValue().graph == graph) return e.getKey();
        for (CoreStoragePages.Page p : CoreStorage.getInstance().pageManager.getPages()) if (p.graph == graph) return p.id;
        return null;
    }
    /** The links of a source junction to other pages, as extra wires with what each linked page asks for, for sharing its flow. */
    static Map<ConnectionEdge, Double> virtualDemands(CoreModelGraph graph, CoreModelNode junction) {
        if (junction.getExportTargets().isEmpty() && lastLinks.isEmpty()) return Map.of();
        String pageId = findPageIdForGraph(graph);
        Map<ConnectionEdge, Double> out = new LinkedHashMap<>();
        Set<String> done = new HashSet<>();
        for (CoreModelTypes.Ports.CrossPageTarget t : junction.getExportTargets()) {
            done.add(t.targetPageId());
            CoreStoragePages.Page dst = getPage(t.targetPageId());
            CoreModelNode consumer = findConsumerNode(dst, pageId, junction.id);
            int priority = consumer != null ? Math.max(t.priority(), getOutgoingMaxPriority(dst.graph, consumer)) : t.priority();
            double demand = consumer != null ? lastResult.getDemandRate(consumer.id) : t.hasFixedLimit() ? t.fixedLimit() : 0.0;
            out.put(new ConnectionEdge(junction.id, 0, "__cross_page__:" + t.targetPageId(), 0, t.fixedLimit(), priority, 1.0), demand);
        }
        for (InterPageLink link : lastLinks) {
            if (!link.sourceNodeId().equals(junction.id) || !link.sourcePageId().equals(pageId) || !done.add(link.targetPageId())) continue;
            CoreStoragePages.Page dst = getPage(link.targetPageId());
            CoreModelNode consumer = dst == null ? null : link.targetNodeId().isBlank() ? findConsumerNode(dst, pageId, junction.id) : dst.graph.findNodeById(link.targetNodeId());
            out.put(new ConnectionEdge(junction.id, 0, "__cross_page__:" + link.targetPageId(), 0, link.fixedLimit(), link.priority(), 1.0), consumer != null ? lastResult.getDemandRate(consumer.id) : 0.0);
        }
        return out;
    }
    public static WorkspaceFlowResult coordinate() { return coordinate(CoreStorage.getInstance().pageManager.getPages()); }
    public static WorkspaceFlowResult coordinate(List<CoreStoragePages.Page> pages) {
        Map<String, CoreStoragePages.Page> pageMap = new LinkedHashMap<>();
        if (pages != null) for (CoreStoragePages.Page p : pages) if (p != null && p.id != null) pageMap.put(p.id, p);
        lastPageMap = Collections.unmodifiableMap(pageMap);
        Set<String> broken = new HashSet<>(), brokenPages = new HashSet<>();
        List<InterPageLink> links = collectLinks(pageMap, broken, brokenPages);
        lastLinks = Collections.unmodifiableList(links);
        if (links.isEmpty() && broken.isEmpty()) {
            if (!lastResult.allocatedRates().isEmpty() || !lastResult.demandRates().isEmpty()) pageMap.values().forEach(CoreSolverWorkspace::resetRates);
            lastResult = WorkspaceFlowResult.EMPTY;
            return lastResult;
        }
        Set<String> involved = new LinkedHashSet<>(brokenPages);
        for (InterPageLink l : links) {
            involved.add(l.sourcePageId());
            involved.add(l.targetPageId());
        }
        Map<String, Set<String>> next = new LinkedHashMap<>();
        for (String id : involved) next.put(id, new LinkedHashSet<>());
        for (InterPageLink l : links) next.get(l.sourcePageId()).add(l.targetPageId());
        Set<String> circular = new HashSet<>(), circularNodes = new HashSet<>();
        for (Set<String> part : CoreSolver.stronglyConnected(involved, next)) {
            String only = part.iterator().next();
            if (part.size() < 2 && !next.get(only).contains(only)) continue;
            circular.addAll(part);
            for (InterPageLink l : links) {
                if (!part.contains(l.sourcePageId()) || !part.contains(l.targetPageId())) continue;
                circularNodes.add(l.sourceNodeId());
                if (!l.targetNodeId().isBlank()) circularNodes.add(l.targetNodeId());
            }
        }
        List<String> order = order(involved, next, circular);
        for (String id : involved) resetRates(pageMap.get(id));
        Map<String, Double> allocated = new LinkedHashMap<>(), demands = new LinkedHashMap<>();
        Set<String> starved = new HashSet<>();
        for (String id : order) {
            CoreStoragePages.Page page = pageMap.get(id);
            if (page == null || page.graph == null) continue;
            page.graph.setCachedSummary(CoreSolverSummary.computeSummary(page.graph));
            for (CoreModelNode n : page.graph.getNodes()) if (n.isJunction()) shareOut(page, n, pageMap, links, circular, broken, allocated, demands, starved);
        }
        for (String id : circularNodes) { allocated.put(id, 0.0); demands.put(id, 0.0); }
        for (String id : broken) { allocated.put(id, 0.0); demands.put(id, 0.0); }
        lastResult = new WorkspaceFlowResult(order, Collections.unmodifiableSet(circular), Collections.unmodifiableSet(circularNodes), Collections.unmodifiableSet(broken),
                Collections.unmodifiableSet(starved), Collections.unmodifiableMap(allocated), Collections.unmodifiableMap(demands));
        // Worked out again now that the source pages know what their links ask for.
        for (String id : involved) {
            CoreStoragePages.Page page = pageMap.get(id);
            if (page != null && page.graph != null) page.graph.setCachedSummary(CoreSolverSummary.computeSummary(page.graph));
        }
        return lastResult;
    }
    /** Pages in an order where every source comes before the pages it feeds; pages in a circle keep their place at the end. */
    private static List<String> order(Set<String> pages, Map<String, Set<String>> next, Set<String> circular) {
        Map<String, Integer> waiting = new LinkedHashMap<>();
        for (String p : pages) waiting.put(p, 0);
        next.forEach((u, vs) -> vs.forEach(v -> { if (!(circular.contains(u) && circular.contains(v))) waiting.merge(v, 1, Integer::sum); }));
        Deque<String> ready = new ArrayDeque<>();
        waiting.forEach((p, n) -> { if (n == 0) ready.add(p); });
        List<String> order = new ArrayList<>();
        while (!ready.isEmpty()) {
            String u = ready.poll();
            order.add(u);
            for (String v : next.getOrDefault(u, Set.of())) {
                if (circular.contains(u) && circular.contains(v)) continue;
                if (waiting.merge(v, -1, Integer::sum) == 0) ready.add(v);
            }
        }
        for (String p : pages) if (!order.contains(p)) order.add(p);
        return order;
    }
    private static List<InterPageLink> collectLinks(Map<String, CoreStoragePages.Page> pageMap, Set<String> broken, Set<String> brokenPages) {
        List<InterPageLink> links = new ArrayList<>();
        for (CoreStoragePages.Page page : pageMap.values()) {
            if (page.graph == null) continue;
            for (CoreModelNode n : page.graph.getNodes()) {
                if (!n.isJunction()) continue;
                for (CoreModelTypes.Ports.CrossPageTarget t : n.getExportTargets()) {
                    CoreStoragePages.Page dst = pageMap.get(t.targetPageId());
                    if (dst == null) {
                        broken.add(n.id);
                        brokenPages.add(page.id);
                        continue;
                    }
                    CoreModelNode consumer = findConsumerNode(dst, page.id, n.id);
                    int priority = consumer != null && dst.graph != null ? Math.max(t.priority(), getOutgoingMaxPriority(dst.graph, consumer)) : t.priority();
                    links.add(new InterPageLink(page.id, n.id, t.targetPageId(), consumer != null ? consumer.id : "", priority, t.fixedLimit()));
                }
                if (!n.isLinkedJunction() || n.getLinkedSourcePageId().isBlank()) continue;
                CoreStoragePages.Page src = pageMap.get(n.getLinkedSourcePageId());
                CoreModelNode srcNode = src == null ? null : src.graph.findNodeById(n.getLinkedSourceNodeId());
                if (srcNode == null || !srcNode.isJunction()) {
                    broken.add(n.id);
                    brokenPages.add(page.id);
                } else if (srcNode.getExportTargets().stream().noneMatch(t -> t.targetPageId().equals(page.id))) {
                    links.add(new InterPageLink(src.id, srcNode.id, page.id, n.id, getOutgoingMaxPriority(page.graph, n), 0.0));
                }
            }
        }
        return links;
    }
    /** Shares a source junction's flow over its own wires and its links, and hands each linked junction its part. */
    private static void shareOut(CoreStoragePages.Page page, CoreModelNode node, Map<String, CoreStoragePages.Page> pageMap, List<InterPageLink> links, Set<String> circular,
                                 Set<String> broken, Map<String, Double> allocated, Map<String, Double> demands, Set<String> starved) {
        Map<CoreModelTypes.Ports.CrossPageTarget, CoreModelNode> consumers = new LinkedHashMap<>();
        Map<CoreModelTypes.Ports.CrossPageTarget, Double> asked = new LinkedHashMap<>();
        for (CoreModelTypes.Ports.CrossPageTarget t : node.getExportTargets()) {
            CoreStoragePages.Page dst = pageMap.get(t.targetPageId());
            if (dst == null) {
                broken.add(node.id);
                continue;
            }
            CoreModelNode consumer = findConsumerNode(dst, page.id, node.id);
            CoreModelTypes.Ports.CrossPageTarget target = t;
            if (consumer != null && getOutgoingMaxPriority(dst.graph, consumer) > t.priority()) target = new CoreModelTypes.Ports.CrossPageTarget(t.targetPageId(), getOutgoingMaxPriority(dst.graph, consumer), t.fixedLimit());
            if (consumer != null) link(node, consumer, target, consumers);
            boolean inCircle = circular.contains(page.id) && circular.contains(t.targetPageId());
            if (inCircle && consumer != null) consumer.asJunction().setAllocatedInputRate(0.0);
            double demand = consumer == null || inCircle ? 0.0 : demandOf(dst.graph, consumer);
            asked.put(target, demand);
            if (consumer != null && !inCircle) demands.put(consumer.id, demand);
        }
        for (InterPageLink l : links) {
            if (!l.sourcePageId().equals(page.id) || !l.sourceNodeId().equals(node.id) || pageMap.get(l.targetPageId()) == null) continue;
            CoreStoragePages.Page dst = pageMap.get(l.targetPageId());
            CoreModelNode consumer = !l.targetNodeId().isBlank() && dst.graph.findNodeById(l.targetNodeId()) != null ? dst.graph.findNodeById(l.targetNodeId()) : findConsumerNode(dst, page.id, node.id);
            if (consumer == null) continue;
            CoreModelTypes.Ports.CrossPageTarget target = new CoreModelTypes.Ports.CrossPageTarget(l.targetPageId(), Math.max(l.priority(), getOutgoingMaxPriority(dst.graph, consumer)), l.fixedLimit());
            if (asked.containsKey(target)) continue;
            link(node, consumer, target, consumers);
            double demand = demandOf(dst.graph, consumer);
            asked.put(target, demand);
            demands.put(consumer.id, demand);
        }
        if (asked.isEmpty()) return;
        CoreSolver.Flow flow = CoreSolver.flow(page.graph);
        double total = flow.output(node, 0), exported = 0;
        Map<ConnectionEdge, CoreModelTypes.Ports.CrossPageTarget> byWire = new LinkedHashMap<>();
        Map<ConnectionEdge, Double> virtual = new LinkedHashMap<>();
        asked.forEach((t, d) -> {
            double demand = Math.max(0.0, d);
            ConnectionEdge e = new ConnectionEdge(node.id, 0, "__cross_page__:" + t.targetPageId(), 0, t.hasFixedLimit() ? Math.min(demand, t.fixedLimit()) : 0.0, t.priority(), 1.0);
            byWire.put(e, t);
            virtual.put(e, demand);
        });
        List<ConnectionEdge> wires = new ArrayList<>(flow.outs(node.id, 0));
        wires.addAll(virtual.keySet());
        Map<ConnectionEdge, Double> shares = total <= 0.00001 ? Map.of() : flow.allocate(node, wires, total, virtual);
        for (Map.Entry<ConnectionEdge, CoreModelTypes.Ports.CrossPageTarget> e : byWire.entrySet()) {
            CoreModelTypes.Ports.CrossPageTarget t = e.getValue();
            double share = circular.contains(page.id) && circular.contains(t.targetPageId()) ? 0.0 : shares.getOrDefault(e.getKey(), 0.0);
            exported += shares.getOrDefault(e.getKey(), 0.0);
            CoreModelNode consumer = consumers.get(t);
            if (consumer == null) continue;
            consumer.asJunction().setAllocatedInputRate(share);
            allocated.put(consumer.id, share);
            if (asked.get(t) > 0.0001 && share < asked.get(t) - 0.001) starved.add(consumer.id);
        }
        node.asJunction().setAllocatedExportRate(exported);
    }
    private static void link(CoreModelNode source, CoreModelNode consumer, CoreModelTypes.Ports.CrossPageTarget target, Map<CoreModelTypes.Ports.CrossPageTarget, CoreModelNode> consumers) {
        consumers.put(target, consumer);
        CoreModelRecipe.Stack item = source.getRerouteIngredient();
        if (consumer.isLinkedJunction() && item != null && !item.equals(consumer.getRerouteIngredient())) consumer.bindRerouteIngredient(item.copy());
    }
    /** What a linked junction asks for: what follows it, or without limit when nothing but junctions follows it. */
    private static double demandOf(CoreModelGraph graph, CoreModelNode consumer) {
        double demand = CoreSolver.demand(graph, consumer, 0);
        if (demand > 0.0001) return demand;
        return openEnded(graph, consumer, new HashSet<>()) ? Double.MAX_VALUE : 0.0;
    }
    private static boolean openEnded(CoreModelGraph graph, CoreModelNode n, Set<String> seen) {
        if (n == null || !n.isJunction() || n.isVoidSink() || !seen.add(n.id)) return false;
        List<ConnectionEdge> outs = graph.getConnections().stream().filter(e -> e.fromNodeId().equals(n.id) && e.outputIndex() == 0).toList();
        return outs.isEmpty() || outs.stream().anyMatch(e -> openEnded(graph, graph.findNodeById(e.toNodeId()), seen));
    }
    /** The linked junction on a page that takes from this source junction; one without a source node set is a fallback. */
    public static CoreModelNode findConsumerNode(CoreStoragePages.Page page, String srcPageId, String srcNodeId) {
        if (page == null || page.graph == null) return null;
        CoreModelNode fallback = null;
        for (CoreModelNode n : page.graph.getNodes()) {
            if (!n.isJunction() || n.getSupplyMode() != CoreModelTypes.Supply.LINKED_JUNCTION) continue;
            if (srcPageId != null && !srcPageId.isBlank() && !srcPageId.equals(n.getLinkedSourcePageId())) continue;
            String linked = n.getLinkedSourceNodeId();
            if (srcNodeId == null || srcNodeId.isBlank() || srcNodeId.equals(linked)) return n;
            if ((linked == null || linked.isBlank()) && fallback == null) fallback = n;
        }
        return fallback;
    }
    private static void resetRates(CoreStoragePages.Page page) {
        if (page == null || page.graph == null) return;
        for (CoreModelNode n : page.graph.getNodes()) {
            if (!n.isJunction()) continue;
            if (n.isLinkedJunction()) n.asJunction().setAllocatedInputRate(0.0);
            n.asJunction().setAllocatedExportRate(0.0);
        }
    }
}
