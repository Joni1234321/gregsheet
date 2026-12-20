package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelGraph.ConnectionEdge;
import java.util.*;
import net.minecraftforge.common.MinecraftForge;
/**
 * Balance: machine counts that make every wire carry what its consumer needs, starting from one anchor machine.
 * Machines that feed the anchor (upstream) grow to what is asked of them; machines it feeds (downstream) grow to use what
 * reaches them. The counts are spread without rounding until they stop changing, then rounded up once.
 */
public final class CoreSolverBalance {
    public static final double MAX_AUTO_RATIO_MACHINE_COUNT = 100_000.0;
    private CoreSolverBalance() {}
    public enum Mode { FRACTIONAL, INTEGER_CEIL, HARMONIZED }
    /** @param divergentNodeIds machines with a warning badge; @param clampedBySafetyLimit some count hit the 100,000 ceiling. */
    public record Result(int totalNodesUpdated, Set<String> divergentNodeIds, boolean clampedBySafetyLimit) {
        public static final Result EMPTY = new Result(0, Set.of(), false);
        public boolean hasDivergence() { return !divergentNodeIds.isEmpty() || clampedBySafetyLimit; }
    }
    /** Whole machines are rounded up (or down), shared machines and the exact mode keep four decimals. */
    public static double quantize(CoreModelGraph graph, CoreModelNode node, double raw, boolean whole, boolean down) {
        if (!whole || graph != null && graph.isShared(node)) return Math.max(0.0001, Math.round(raw * 10000.0) / 10000.0);
        return Math.max(1.0, down ? Math.floor(raw + 1e-6) : Math.ceil(raw - 1e-6));
    }
    public static Result autoRatioFromAnchor(CoreModelGraph graph, CoreModelNode anchor, boolean integerCounts) {
        if (graph == null || anchor == null || graph.getNodes().isEmpty()) return Result.EMPTY;
        post(new CoreModelTypes.Events.Graph.PreSolve(graph));
        graph.cleanupInvalidConnections();
        for (CoreModelNode n : graph.getNodes()) {
            n.properties.remove(CoreModelProps.DIVERGENCE_WARNING);
            n.properties.remove(CoreModelProps.DIVERGENCE_REASON);
            n.properties.remove(CoreModelProps.DIVERGENCE_DETAIL);
        }
        Map<String, String> warnings = new LinkedHashMap<>();
        boolean[] clamped = {false};
        Map<String, Double> otherAnchors = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) if (n.isBaseNode && n != anchor) otherAnchors.put(n.id, n.getMachineCount());
        double count = anchor.getMachineCount();
        boolean keepFraction = !integerCounts || Math.abs(count - Math.round(count)) > 1e-4 && CoreStorage.getInstance().isPreserveFractionalAnchor();
        double target = anchor.isJunction() ? 1.0 : keepFraction ? Math.max(0.0001, Math.round(count * 10000.0) / 10000.0) : quantize(graph, anchor, count, true, false);
        setCount(graph, anchor, target);
        for (String id : otherAnchors.keySet()) if (hasUnmetDemand(graph, graph.findNodeById(id))) warnings.put(id, "anchor_conflict");
        if (warnings.isEmpty()) {
            Map<String, Double> counts = spread(graph, anchor, warnings, clamped);
            for (Map.Entry<String, Double> e : counts.entrySet()) {
                CoreModelNode n = graph.findNodeById(e.getKey());
                if (!n.isJunction() && !groupOf(graph, anchor).contains(n.id)) setCount(graph, n, quantize(graph, n, e.getValue(), integerCounts, false));
            }
            setCount(graph, anchor, target);
            otherAnchors.forEach((id, before) -> {
                CoreModelNode n = graph.findNodeById(id);
                if (Math.abs(n.getMachineCount() - before) > 1e-3 || hasUnmetDemand(graph, n)) warnings.put(id, "anchor_conflict");
            });
            // A loop that still cannot run at full speed after balancing gets a warning on its machines.
            CoreSolver.solve(graph);
            for (CoreSolver.Loop loop : CoreSolver.loops(graph)) {
                if (loop.speed() >= 0.95) continue;
                for (String id : loop.nodeIds()) if (!graph.findNodeById(id).isJunction()) warnings.putIfAbsent(id, loop.gain() > 1.0 + 1e-4 ? "positive_feedback" : "recirculation_loop");
            }
        }
        warnings.forEach((id, reason) -> {
            CoreModelNode n = graph.findNodeById(id);
            n.properties.set(CoreModelProps.DIVERGENCE_WARNING, true);
            n.properties.set(CoreModelProps.DIVERGENCE_REASON, reason);
        });
        post(new CoreModelTypes.Events.Graph.PostSolve(graph));
        return new Result(graph.getNodes().size(), Collections.unmodifiableSet(warnings.keySet()), clamped[0]);
    }
    private static void post(net.minecraftforge.eventbus.api.Event event) {
        try { MinecraftForge.EVENT_BUS.post(event); } catch (Throwable ignored) {}
    }
    private static void setCount(CoreModelGraph graph, CoreModelNode n, double count) {
        n.setMachineCount(count);
        if (n.isCompoundNode()) graph.syncCompoundParameters(n);
    }
    /** The anchor and the other layers of its compound recipe. */
    private static Set<String> groupOf(CoreModelGraph graph, CoreModelNode n) {
        Set<String> ids = new LinkedHashSet<>(List.of(n.id));
        if (n.isCompoundNode()) for (CoreModelNode s : graph.findCompoundSiblingNodes(n.getCompoundGroupId())) ids.add(s.id);
        return ids;
    }
    /**
     * Unrounded counts for everything linked to the anchor. If they keep growing (a loop that cannot feed itself), it runs again with
     * demand from inside a loop no longer sizing that loop's own producers, and the loop's machines get a warning.
     */
    static Map<String, Double> spread(CoreModelGraph graph, CoreModelNode anchor, Map<String, String> warnings, boolean[] clamped) {
        Spread s = new Spread(graph, anchor, false, warnings, clamped);
        if (s.run()) return s.counts;
        Spread again = new Spread(graph, anchor, true, warnings, clamped);
        again.run();
        for (String id : again.counts.keySet()) if (again.loop.containsKey(id) && !again.anchors.contains(id)) warnings.putIfAbsent(id, "recirculation_loop");
        return again.counts;
    }
    /** One Balance run's view of the board: wires by slot, the counts so far, and the loops. */
    private static final class Spread {
        final CoreModelGraph g;
        final Map<String, List<ConnectionEdge>> ins = new HashMap<>(), outs = new HashMap<>();
        final Map<String, Double> counts = new LinkedHashMap<>();
        final Map<String, Set<String>> loop = new HashMap<>();
        final Set<String> anchors, down, up = new LinkedHashSet<>();
        final boolean ignoreLoops;
        final Map<String, String> warnings;
        final boolean[] clamped;
        Spread(CoreModelGraph g, CoreModelNode anchor, boolean ignoreLoops, Map<String, String> warnings, boolean[] clamped) {
            this.g = g;
            this.ignoreLoops = ignoreLoops;
            this.warnings = warnings;
            this.clamped = clamped;
            for (ConnectionEdge e : g.getConnections()) {
                ins.computeIfAbsent(e.toNodeId() + ":" + e.inputIndex(), k -> new ArrayList<>()).add(e);
                ins.computeIfAbsent(e.toNodeId(), k -> new ArrayList<>()).add(e);
                outs.computeIfAbsent(e.fromNodeId() + ":" + e.outputIndex(), k -> new ArrayList<>()).add(e);
                outs.computeIfAbsent(e.fromNodeId(), k -> new ArrayList<>()).add(e);
            }
            for (Set<String> part : CoreSolver.stronglyConnected(g)) {
                if (part.size() > 1 || outs(part.iterator().next()).stream().anyMatch(e -> part.contains(e.toNodeId()))) for (String id : part) loop.put(id, part);
            }
            anchors = groupOf(g, anchor);
            Set<String> suppliers = new HashSet<>();
            for (String id : anchors) feeders(id, null, suppliers, false);
            down = reach(anchors, true, id -> !anchors.contains(id) && !suppliers.contains(id));
            Set<String> from = new LinkedHashSet<>(anchors);
            from.addAll(down);
            up.addAll(reach(from, false, id -> !anchors.contains(id) && !down.contains(id)));
            for (String id : anchors) counts.put(id, g.findNodeById(id).getMachineCount());
        }
        List<ConnectionEdge> ins(String key) { return ins.getOrDefault(key, List.of()); }
        List<ConnectionEdge> outs(String key) { return outs.getOrDefault(key, List.of()); }
        CoreModelNode node(String id) { return g.findNodeById(id); }
        double count(String id) { return counts.getOrDefault(id, node(id).getMachineCount()); }
        /** Repeats both passes until nothing moves; false if the counts were still moving at the end. */
        boolean run() {
            for (int pass = 0; pass < 500; pass++) {
                double moved = 0;
                for (String id : down) {
                    CoreModelNode n = node(id);
                    if (n.isJunction()) continue;
                    double need = Double.MAX_VALUE;
                    for (int in = 0; in < n.inputs.size(); in++) {
                        // Each wire into a slot covers an even part of it; only the wires from the anchor's side size this machine.
                        double supply = 0;
                        int driven = 0;
                        List<ConnectionEdge> wires = ins(id + ":" + in);
                        for (ConnectionEdge e : wires) {
                            Set<String> from = new HashSet<>();
                            CoreModelNode p = node(e.fromNodeId());
                            if (p.isJunction()) {
                                feeders(p.id, 0, from, true);
                                if (p.isExternalSupply() || p.isInfiniteSupply() || p.isBaseNode) from.add(p.id);
                            } else { from.addAll(groupOf(g, p)); }
                            if (from.stream().noneMatch(f -> anchors.contains(f) || down.contains(f))) continue;
                            driven++;
                            supply += reaching(e, id + ":" + in, new HashSet<>());
                        }
                        double single = n.calculateSingleMachineInputRate(n.inputs.get(in));
                        if (driven > 0 && single > 1e-4) need = Math.min(need, supply * wires.size() / driven / single);
                    }
                    if (need != Double.MAX_VALUE && need > 1e-4) moved = Math.max(moved, put(n, need));
                }
                for (String id : up) {
                    CoreModelNode n = node(id);
                    if (n.isJunction()) continue;
                    double need = 0;
                    for (int out = 0; out < n.outputs.size(); out++) {
                        double single = n.calculateSingleMachineOutputRate(n.outputs.get(out));
                        if (single > 1e-4) need = Math.max(need, demandOn(id, out, 1.0, new HashSet<>(), null) / single);
                    }
                    if (need > 1e-4) moved = Math.max(moved, put(n, need));
                }
                if (moved < 1e-12) return true;
            }
            return false;
        }
        /** Sets a count (and its compound layers), at most the safety ceiling; returns how far it moved, relative to its size. */
        double put(CoreModelNode n, double count) {
            if (count >= MAX_AUTO_RATIO_MACHINE_COUNT - 1e-4) {
                warnings.put(n.id, n.outputs.stream().anyMatch(o -> n.calculateSingleMachineOutputRate(o) < 1e-4) ? "micro_yield_clamp" : "safety_clamp");
                clamped[0] = true;
                count = MAX_AUTO_RATIO_MACHINE_COUNT;
            }
            double moved = 0;
            for (String id : groupOf(g, n)) {
                Double old = counts.put(id, count);
                moved = Math.max(moved, old == null ? 1.0 : Math.abs(old - count) / Math.max(1.0, count));
            }
            return moved;
        }
        double supplyTo(String id, int in) {
            double total = 0;
            for (ConnectionEdge e : ins(id + ":" + in)) total += reaching(e, id + ":" + in, new HashSet<>());
            return total;
        }
        /** The part of a wire's source that ends up in the target slot, following junctions back to the machines and supplies before them. */
        double reaching(ConnectionEdge e, String target, Set<String> seen) {
            CoreModelNode p = node(e.fromNodeId());
            if (!p.isJunction()) {
                if (e.outputIndex() >= p.outputs.size()) return 0.0;
                return p.calculateSingleMachineOutputRate(p.outputs.get(e.outputIndex())) * count(p.id) * shareOf(p.id, e.outputIndex(), target);
            }
            if (!seen.add(p.id)) return 0.0;
            double share = shareOf(p.id, 0, target), total = p.isExternalSupply() && p.getExternalSupplyRate() > 0.0 ? p.getExternalSupplyRate() * share : 0.0;
            if (share > 1e-9) for (ConnectionEdge w : ins(p.id + ":0")) total += reaching(w, p.id + ":0", seen) * share;
            return total;
        }
        /** What part of a producer slot's output goes to one target slot: its part of what is asked, or an even part when nothing is asked. */
        double shareOf(String id, int out, String target) {
            double all = demandOn(id, out, 1.0, new HashSet<>(), null);
            if (all > 1e-9) return demandOn(id, out, 1.0, new HashSet<>(), target) / all;
            List<ConnectionEdge> wires = outs(id + ":" + out).stream().filter(w -> !node(w.toNodeId()).isVoidSink()).toList();
            return wires.stream().anyMatch(w -> target.equals(w.toNodeId() + ":" + w.inputIndex())) ? 1.0 / wires.size() : 0.0;
        }
        /**
         * What consumers ask of a producer slot; through a junction its drain and export, less its own supply. A slot fed by several wires asks
         * each for an even part. With a target ("node:slot"), only that slot's part.
         */
        double demandOn(String id, int out, double weight, Set<String> seen, String target) {
            double total = 0;
            for (ConnectionEdge e : outs(id + ":" + out)) {
                CoreModelNode c = node(e.toNodeId());
                if (ignoreLoops && loop.containsKey(id) && loop.get(id).contains(c.id) && !anchors.contains(c.id)) continue;
                int feeds = Math.max(1, ins(c.id + ":" + e.inputIndex()).size());
                boolean hit = target == null || target.equals(c.id + ":" + e.inputIndex());
                if (!c.isJunction()) {
                    if (e.inputIndex() >= c.inputs.size() || !hit) continue;
                    double need = c.calculateSingleMachineInputRate(c.inputs.get(e.inputIndex())) * count(c.id);
                    total += (e.hasFixedLimit() ? Math.min(need, e.fixedFlowLimit()) : need) * weight / feeds;
                    continue;
                }
                double own = (c.isFixedDrain() ? c.getExternalDrainRate() : 0.0) + c.getAllocatedExportRate();
                if (target != null && hit) {
                    total += (demandOn(c.id, 0, 1.0, new HashSet<>(seen), null) + own) * weight / feeds;
                    continue;
                }
                if (target == null) total += own * weight;
                if (c.isInfiniteSupply() || c.isVoidSink() || !seen.add(c.id)) continue;
                double next = weight / Math.max(1, ins(c.id + ":0").size());
                if (c.isExternalSupply() && c.getExternalSupplyRate() > 0.0) {
                    double after = demandOn(c.id, 0, 1.0, new HashSet<>(seen), null);
                    next *= after > 1e-4 ? Math.min(1.0, Math.max(0.0, after - c.getExternalSupplyRate()) / after) : 0.0;
                }
                if (next > 1e-5) total += demandOn(c.id, 0, next, seen, target);
            }
            return total;
        }
        /** Machines feeding a slot (any slot when in is null), looking through junctions; supply junctions count too when asked. */
        void feeders(String id, Integer in, Set<String> out, boolean junctionSources) {
            Deque<String> todo = new ArrayDeque<>(List.of(in == null ? id : id + ":" + in));
            Set<String> seen = new HashSet<>();
            while (!todo.isEmpty()) {
                for (ConnectionEdge e : ins(todo.poll())) {
                    CoreModelNode p = node(e.fromNodeId());
                    if (!p.isJunction()) {
                        out.addAll(groupOf(g, p));
                        continue;
                    }
                    if (junctionSources && (p.isExternalSupply() || p.isInfiniteSupply() || p.isBaseNode)) out.add(p.id);
                    if (seen.add(p.id)) todo.add(p.id + ":0");
                }
            }
        }
        /** Everything reachable from these nodes along the wires (or against them), with compound layers, that passes the filter. */
        Set<String> reach(Set<String> start, boolean forward, java.util.function.Predicate<String> keep) {
            Set<String> found = new LinkedHashSet<>();
            Deque<String> todo = new ArrayDeque<>(start);
            while (!todo.isEmpty()) {
                String id = todo.poll();
                for (ConnectionEdge e : forward ? outs(id) : ins(id)) {
                    for (String next : groupOf(g, node(forward ? e.toNodeId() : e.fromNodeId()))) if (keep.test(next) && found.add(next)) todo.add(next);
                }
            }
            return found;
        }
    }
    /** Whether a machine (or a draining junction) gets less than it needs at the current counts. */
    private static boolean hasUnmetDemand(CoreModelGraph graph, CoreModelNode n) {
        Spread s = new Spread(graph, n, false, new HashMap<>(), new boolean[1]);
        if (n.isJunction()) return n.isFixedDrain() && n.getExternalDrainRate() > 0.0 && s.supplyTo(n.id, 0) < n.getExternalDrainRate() - 2e-4;
        for (int in = 0; in < n.inputs.size(); in++) {
            double need = n.calculateSingleMachineInputRate(n.inputs.get(in)) * n.getMachineCount();
            if (!s.ins(n.id + ":" + in).isEmpty() && need > 1e-5 && s.supplyTo(n.id, in) < need * (1.0 - 1e-4) - 1e-4) return true;
        }
        return false;
    }
    /** No waste: the smallest anchor count (up to the setting's limit) at which every machine comes out whole, within the tolerance. */
    public static Result autoRatioHarmonized(CoreModelGraph graph, CoreModelNode anchor) {
        if (graph == null || anchor == null) return Result.EMPTY;
        Map<String, Double> before = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) before.put(n.id, n.getMachineCount());
        anchor.setMachineCount(1.0);
        autoRatioFromAnchor(graph, anchor, false);
        List<Double> ratios = new ArrayList<>();
        for (CoreModelNode n : graph.getNodes()) if (!n.isJunction() && n.getMachineCount() > 1e-4) ratios.add(n.getMachineCount());
        before.forEach((id, c) -> graph.findNodeById(id).setMachineCount(c));
        int maxScale = Math.max(1, CoreStorage.getInstance().getMaxHarmonizeScale());
        double tolerance = Math.max(0.0, CoreStorage.getInstance().getHarmonizeSurplusTolerance());
        int best = 1;
        double bestScore = Double.MAX_VALUE;
        for (int scale = 1; scale <= maxScale; scale++) {
            double score = 0, worst = 0, machines = 0;
            boolean fits = true;
            for (double r : ratios) {
                double scaled = r * scale, whole = Math.max(1.0, Math.round(scaled)), err = Math.abs(scaled - whole) / Math.max(1.0, scaled);
                fits &= tolerance <= 1e-5 ? Math.abs(scaled - Math.round(scaled)) <= 0.005 : scaled < 0.8 || Math.abs(scaled - whole) / scaled <= tolerance;
                if (scaled >= 0.8) worst = Math.max(worst, err);
                score += err * 10.0;
                machines += whole;
            }
            if (fits) { best = scale; break; }
            score += (worst <= tolerance ? 0.0 : (worst - tolerance) * 100.0) + machines * 0.1;
            if (score < bestScore) {
                bestScore = score;
                best = scale;
            }
        }
        anchor.setMachineCount(best);
        return autoRatioFromAnchor(graph, anchor, true);
    }
    /** How many consumers a new wire from this producer slot can keep busy, counting what already feeds that consumer slot. Rounded down. */
    public static double calculateConsumerMatchCount(CoreModelGraph graph, CoreModelNode producer, int out, CoreModelNode consumer, int in) {
        if (graph == null || producer == null || consumer == null || consumer.isJunction() || out < 0 || out >= producer.outputs.size() || in < 0 || in >= consumer.inputs.size()) return 1.0;
        double speed = producer.getEfficiency() > 0.00001 ? producer.getEfficiency() : 1.0;
        double made = producer.isJunction() ? CoreSolver.output(graph, producer, out) : producer.calculateSingleMachineOutputRate(producer.outputs.get(out)) * producer.getMachineCount() * speed;
        double single = consumer.calculateSingleMachineInputRate(consumer.inputs.get(in));
        if (single <= 1e-4) return 1.0;
        return quantize(graph, consumer, (made + otherSupply(graph, consumer, in, producer.id)) / single, !graph.isShared(consumer), true);
    }
    /** How many producers a new wire into this consumer slot needs, after what already feeds it. Rounded up. */
    public static double calculateProducerMatchCount(CoreModelGraph graph, CoreModelNode producer, int out, CoreModelNode consumer, int in) {
        if (graph == null || producer == null || consumer == null || producer.isJunction() || out < 0 || out >= producer.outputs.size() || in < 0 || in >= consumer.inputs.size()) return 1.0;
        double need = consumer.isJunction() ? CoreSolver.demand(graph, consumer, in) : consumer.calculateSingleMachineInputRate(consumer.inputs.get(in)) * consumer.getMachineCount();
        double speed = producer.getEfficiency() > 0.00001 ? producer.getEfficiency() : 1.0;
        double single = producer.calculateSingleMachineOutputRate(producer.outputs.get(out)) * speed;
        if (single <= 1e-4) return 1.0;
        return quantize(graph, producer, Math.max(0.0, need - otherSupply(graph, consumer, in, producer.id)) / single, !graph.isShared(producer), false);
    }
    private static double otherSupply(CoreModelGraph graph, CoreModelNode consumer, int in, String except) {
        double total = 0;
        for (ConnectionEdge e : graph.getConnections()) {
            if (!e.toNodeId().equals(consumer.id) || e.inputIndex() != in || e.fromNodeId().equals(except)) continue;
            CoreModelNode p = graph.findNodeById(e.fromNodeId());
            long wires = graph.getConnections().stream().filter(w -> w.fromNodeId().equals(p.id) && w.outputIndex() == e.outputIndex() && !graph.findNodeById(w.toNodeId()).isVoidSink()).count();
            if (e.outputIndex() < p.outputs.size()) total += CoreSolver.output(graph, p, e.outputIndex()) / Math.max(1, wires);
        }
        return total;
    }
    /** Balances a Box as one piece against what is wired to it from outside: only the machines outside it change. */
    public static final class Group {
        private Group() {}
        public static int executeGroupAutoRatio(CoreModelGraph graph, CoreModelBox frame, Mode mode) {
            if (graph == null || frame == null || graph.getNodes().isEmpty()) return 0;
            Set<String> inside = new LinkedHashSet<>();
            for (CoreModelNode n : frame.getEnclosedNodes(graph)) if (!n.isJunction() && n.role.isOperational(graph)) inside.add(n.id);
            if (inside.isEmpty() || graph.getConnections().stream().noneMatch(e -> inside.contains(e.fromNodeId()) != inside.contains(e.toNodeId()))) return 0;
            CoreModelGraph copy = graph.copy();
            CoreModelNode module = copy == null ? null : CoreSolverModules.compressToVirtualModule(copy, inside, frame.title);
            if (module == null) return 0;
            module.setMachineCount(1.0);
            switch (mode == null ? Mode.INTEGER_CEIL : mode) {
                case FRACTIONAL -> autoRatioFromAnchor(copy, module, false);
                case HARMONIZED -> autoRatioHarmonized(copy, module);
                case INTEGER_CEIL -> autoRatioFromAnchor(copy, module, true);
            }
            int changed = 0;
            for (CoreModelNode n : graph.getNodes()) {
                CoreModelNode c = copy.findNodeById(n.id);
                if (inside.contains(n.id) || n.isJunction() || c == null || Math.abs(n.getMachineCount() - c.getMachineCount()) <= 1e-4) continue;
                n.setMachineCount(c.getMachineCount());
                changed++;
            }
            if (changed > 0) CoreSolverSummary.computeSummary(graph);
            return changed;
        }
    }
}
