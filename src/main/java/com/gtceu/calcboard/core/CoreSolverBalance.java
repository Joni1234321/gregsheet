package com.gtceu.calcboard.core;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelNode.Anchoring;
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge;
import java.util.*;
import net.minecraftforge.common.MinecraftForge;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.round4;
/**
 * Balance: machine counts that make every wire carry what its consumer needs, starting from one anchor machine.
 * Machines that feed the anchor (upstream) grow to what is asked of them; machines it feeds (downstream) grow to use what
 * reaches them. The counts are spread without rounding until they stop changing, then rounded up once.
 */
public final class CoreSolverBalance {
    public static final double MAX_BALANCE_COUNT = 100_000.0;
    private CoreSolverBalance() {}
    public enum Mode { FRACTIONAL, INTEGER_CEIL, HARMONIZED }
    /** Machine counts as whole machines, or with four decimals. */
    public enum Counts { WHOLE, FRACTIONAL }
    public enum Rounding { UP, DOWN }

    /** divergentNodeIds get a warning badge; clampedBySafetyLimit means a count hit MAX_BALANCE_COUNT. */
    public record Result(int totalNodesUpdated, Set<String> divergentNodeIds, Toggle clampedBySafetyLimit) {
        public static final Result EMPTY = new Result(0, Set.of(), Toggle.OFF);
        public boolean hasDivergence() { return !divergentNodeIds.isEmpty() || clampedBySafetyLimit == Toggle.ON; }
    }

    /** Whole machines are rounded up (or down), shared machines and the exact mode keep four decimals. */
    public static double quantize(CoreModelGraph graph, CoreModelNode node, double raw, Counts countMode, Rounding rounding) {
        if (countMode == Counts.FRACTIONAL || graph != null && graph.isShared(node)) return round4(raw);
        return Math.max(1.0, rounding == Rounding.DOWN ? Math.floor(raw + 1e-6) : Math.ceil(raw - 1e-6));
    }

    public static Result balanceFromAnchor(CoreModelGraph graph, CoreModelNode anchor, Counts countMode) {
        if (graph == null || anchor == null || graph.getNodes().isEmpty()) return Result.EMPTY;
        post(new CoreModelTypes.Events.Graph.PreSolve(graph));
        graph.cleanupInvalidConnections();
        for (CoreModelNode n : graph.getNodes()) {
            n.properties.remove(CoreModelProps.DIVERGENCE_WARNING);
            n.properties.remove(CoreModelProps.DIVERGENCE_REASON);
            n.properties.remove(CoreModelProps.DIVERGENCE_DETAIL);
        }
        var warnings = new LinkedHashMap<String, CoreModelProps.Divergence>();
        boolean[] clamped = {false};
        var otherAnchors = new HashMap<String, Double>();
        for (CoreModelNode n : graph.getNodes()) if (n.anchoring == Anchoring.ANCHOR && n != anchor) otherAnchors.put(n.id, n.getMachineCount());
        double count = anchor.getMachineCount();
        boolean keepFraction = countMode == Counts.FRACTIONAL || Math.abs(count - Math.round(count)) > EPS && CoreStorage.getInstance().isPreserveFractionalAnchor();
        double target = anchor.isJunction() ? 1.0 : keepFraction ? round4(count) : quantize(graph, anchor, count, Counts.WHOLE, Rounding.UP);
        setCount(graph, anchor, target);
        for (String id : otherAnchors.keySet()) if (hasUnmetDemand(graph, graph.findNodeById(id))) warnings.put(id, CoreModelProps.Divergence.ANCHOR_CONFLICT);
        if (warnings.isEmpty()) {
            var counts = spread(graph, anchor, warnings, clamped);
            for (var e : counts.entrySet()) {
                CoreModelNode n = graph.findNodeById(e.getKey());
                if (!n.isJunction() && !groupOf(graph, anchor).contains(n.id)) setCount(graph, n, quantize(graph, n, e.getValue(), countMode, Rounding.UP));
            }
            setCount(graph, anchor, target);
            otherAnchors.forEach((id, before) -> {
                CoreModelNode n = graph.findNodeById(id);
                if (Math.abs(n.getMachineCount() - before) > 1e-3 || hasUnmetDemand(graph, n)) warnings.put(id, CoreModelProps.Divergence.ANCHOR_CONFLICT);
            });
            // A loop that still cannot run at full speed after balancing gets a warning on its machines.
            CoreSolver.solve(graph);
            for (CoreSolver.Loop loop : CoreSolver.loops(graph)) {
                if (loop.speed() >= 0.95) continue;
                for (String id : loop.nodeIds()) if (!graph.findNodeById(id).isJunction()) warnings.putIfAbsent(id, loop.gain() > 1.0 + EPS ? CoreModelProps.Divergence.POSITIVE_FEEDBACK : CoreModelProps.Divergence.RECIRCULATION_LOOP);
            }
        }
        warnings.forEach((id, reason) -> {
            CoreModelNode n = graph.findNodeById(id);
            n.properties.set(CoreModelProps.DIVERGENCE_WARNING, true);
            n.properties.set(CoreModelProps.DIVERGENCE_REASON, reason);
        });
        post(new CoreModelTypes.Events.Graph.PostSolve(graph));
        return new Result(graph.getNodes().size(), Collections.unmodifiableSet(warnings.keySet()), clamped[0] ? Toggle.ON : Toggle.OFF);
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
     * Unrounded counts for everything linked to the anchor. If they keep growing (a loop that cannot feed itself), it runs again from the
     * counts it started with, with demand from inside a loop no longer sizing that loop's own producers, and the loop's machines get a warning.
     */
    static Map<String, Double> spread(CoreModelGraph graph, CoreModelNode anchor, Map<String, CoreModelProps.Divergence> warnings, boolean[] clamped) {
        var start = new HashMap<String, Double>();
        for (CoreModelNode n : graph.getNodes()) start.put(n.id, n.getMachineCount());
        Spread s = new Spread(graph, anchor, Toggle.OFF, warnings, clamped);
        if (s.run()) return s.counts;
        start.forEach((id, c) -> graph.findNodeById(id).setMachineCount(c));
        Spread again = new Spread(graph, anchor, Toggle.ON, warnings, clamped);
        again.run();
        for (String id : again.counts.keySet()) if (again.loop.containsKey(id) && !again.anchors.contains(id)) warnings.putIfAbsent(id, CoreModelProps.Divergence.RECIRCULATION_LOOP);
        return again.counts;
    }

    /** One Balance run: the board's own flow rules ({@link CoreSolver.Flow}) at full speed, with the counts moved on the board until they settle. */
    private static final class Spread {
        final CoreModelGraph g;
        final CoreSolver.Flow f;
        final Map<String, List<ConnectionEdge>> ins = new HashMap<>(), outs = new HashMap<>();
        final Map<String, Double> counts = new LinkedHashMap<>();
        final Map<String, Set<String>> loop = new HashMap<>();
        final Set<String> anchors, down, up = new LinkedHashSet<>();
        final Map<String, CoreModelProps.Divergence> warnings;
        final boolean[] clamped;

        Spread(CoreModelGraph g, CoreModelNode anchor, Toggle ignoreLoops, Map<String, CoreModelProps.Divergence> warnings, boolean[] clamped) {
            this.g = g;
            this.warnings = warnings;
            this.clamped = clamped;
            f = new CoreSolver.Flow(g, Toggle.ON);
            for (ConnectionEdge e : g.getConnections()) {
                ins.computeIfAbsent(e.toNodeId() + ":" + e.inputIndex(), k -> new ArrayList<>()).add(e);
                ins.computeIfAbsent(e.toNodeId(), k -> new ArrayList<>()).add(e);
                outs.computeIfAbsent(e.fromNodeId(), k -> new ArrayList<>()).add(e);
            }
            for (var part : CoreSolver.stronglyConnected(g)) { if (part.size() > 1 || outs(part.iterator().next()).stream().anyMatch(e -> part.contains(e.toNodeId()))) for (String id : part) loop.put(id, part); }
            anchors = groupOf(g, anchor);
            if (ignoreLoops == Toggle.ON) for (ConnectionEdge e : g.getConnections()) if (loop.containsKey(e.fromNodeId()) && loop.get(e.fromNodeId()).contains(e.toNodeId()) && !anchors.contains(e.toNodeId())) f.skip.add(e);
            Set<String> suppliers = new HashSet<>();
            for (String id : anchors) feeders(id, null, suppliers, Toggle.OFF);
            down = reach(anchors, Toggle.ON, id -> !anchors.contains(id) && !suppliers.contains(id));
            Set<String> from = new LinkedHashSet<>(anchors);
            from.addAll(down);
            up.addAll(reach(from, Toggle.OFF, id -> !anchors.contains(id) && !down.contains(id)));
            f.noVoid.addAll(from);
            for (String id : anchors) counts.put(id, g.findNodeById(id).getMachineCount());
        }

        List<ConnectionEdge> ins(String key) { return ins.getOrDefault(key, List.of()); }
        List<ConnectionEdge> outs(String key) { return outs.getOrDefault(key, List.of()); }
        CoreModelNode node(String id) { return g.findNodeById(id); }

        /**
         * Sizes every machine after the anchor to what reaches it and every machine before it to what is asked of it, until nothing moves. A loop
         * that feeds back slowly settles geometrically, so once the steps shrink by a steady ratio the counts jump to where that ends.
         * False if the counts were still moving at the end.
         */
        boolean run() {
            var ids = new ArrayList<String>();
            for (String id : down) if (!node(id).isJunction()) ids.add(id);
            for (String id : up) if (!node(id).isJunction()) ids.add(id);
            double[] step = null;
            double ratio = 0;
            for (int pass = 0; pass < 500; pass++) {
                double[] before = new double[ids.size()], now = new double[ids.size()];
                for (int i = 0; i < ids.size(); i++) before[i] = node(ids.get(i)).getMachineCount();
                f.computeWires();
                double moved = 0;
                for (String id : ids) {
                    double need = down.contains(id) ? reached(node(id)) : asked(node(id));
                    if (need > EPS) moved = Math.max(moved, put(node(id), need));
                }
                if (moved < 1e-9) return true;
                double size = 0, last = 0;
                for (int i = 0; i < ids.size(); i++) {
                    now[i] = node(ids.get(i)).getMachineCount() - before[i];
                    size += Math.abs(now[i]);
                    if (step != null) last += Math.abs(step[i]);
                }
                double r = last > 0 ? size / last : 0;
                if (r > 0 && r < 0.999 && Math.abs(r - ratio) < 1e-3 * r) {
                    for (int i = 0; i < ids.size(); i++) put(node(ids.get(i)), Math.max(1e-4, node(ids.get(i)).getMachineCount() + now[i] * r / (1 - r)));
                    step = null;
                    ratio = 0;
                    continue;
                }
                step = now;
                ratio = r;
            }
            return false;
        }

        /**
         * A machine after the anchor: as many as its worst-fed slot can keep busy. Each wire into a slot covers an even part; only the wires from the
         * anchor's side size it (an infinite source gives what is asked, so it sizes nothing). The producers before it are split again first, so a chain
         * settles in one pass.
         */
        double reached(CoreModelNode n) {
            double need = Double.MAX_VALUE;
            for (int in = 0; in < n.inputs.size(); in++) {
                double supply = 0;
                int driven = 0;
                var wires = ins(n.id + ":" + in);
                for (ConnectionEdge e : wires) {
                    Set<String> from = new HashSet<>();
                    CoreModelNode p = node(e.fromNodeId());
                    if (p.isJunction()) {
                        feeders(p.id, 0, from, Toggle.ON);
                        from.add(p.id);
                    }
                    else { from.addAll(groupOf(g, p)); }
                    if (p.isInfiniteSupply() || from.stream().noneMatch(id -> anchors.contains(id) || down.contains(id))) continue;
                    driven++;
                    int out = p.isJunction() ? 0 : e.outputIndex();
                    f.split(p, out, f.output(p, out));
                    supply += f.flow.getOrDefault(e, 0.0);
                }
                double single = n.calculateSingleMachineInputRate(n.inputs.get(in));
                if (driven > 0 && single > 1e-4) need = Math.min(need, supply * wires.size() / driven / single);
            }
            return need == Double.MAX_VALUE ? 0.0 : need;
        }

        /** A machine before the anchor: enough for its most asked-for output, shared by the split rules. */
        double asked(CoreModelNode n) {
            double need = 0;
            for (int out = 0; out < n.outputs.size(); out++) {
                double single = n.calculateSingleMachineOutputRate(n.outputs.get(out));
                if (single > 1e-4) need = Math.max(need, f.portDemand(n, out, RateBasis.NOMINAL) / single);
            }
            return need;
        }

        /** Sets a count on the board (and its compound layers), at most the safety ceiling; returns how far it moved, relative to its size. */
        double put(CoreModelNode n, double count) {
            if (count >= MAX_BALANCE_COUNT - EPS) {
                warnings.put(n.id, n.outputs.stream().anyMatch(o -> n.calculateSingleMachineOutputRate(o) < EPS) ? CoreModelProps.Divergence.MICRO_YIELD_CLAMP : CoreModelProps.Divergence.SAFETY_CLAMP);
                clamped[0] = true;
                count = MAX_BALANCE_COUNT;
            }
            double moved = 0;
            for (String id : groupOf(g, n)) {
                Double old = counts.put(id, count);
                node(id).setMachineCount(count);
                moved = Math.max(moved, old == null ? 1.0 : Math.abs(old - count) / Math.max(1.0, count));
            }
            return moved;
        }

        /** Machines feeding a slot (any slot when in is null), looking through junctions; supply junctions count too when asked. */
        void feeders(String id, Integer in, Set<String> out, Toggle junctionSources) {
            var todo = new ArrayDeque<String>(List.of(in == null ? id : id + ":" + in));
            Set<String> seen = new HashSet<>();
            while (!todo.isEmpty()) {
                for (ConnectionEdge e : ins(todo.poll())) {
                    CoreModelNode p = node(e.fromNodeId());
                    if (!p.isJunction()) {
                        out.addAll(groupOf(g, p));
                        continue;
                    }
                    if (junctionSources == Toggle.ON && (p.isExternalSupply() || p.isInfiniteSupply() || p.anchoring == Anchoring.ANCHOR)) out.add(p.id);
                    if (seen.add(p.id)) todo.add(p.id + ":0");
                }
            }
        }

        /** Everything reachable along (or against) the wires, with compound layers, passing the filter. */
        Set<String> reach(Set<String> start, Toggle forward, java.util.function.Predicate<String> keep) {
            Set<String> found = new LinkedHashSet<>();
            var todo = new ArrayDeque<String>(start);
            while (!todo.isEmpty()) {
                String id = todo.poll();
                for (ConnectionEdge e : forward == Toggle.ON ? outs(id) : ins(id)) { for (String next : groupOf(g, node(forward == Toggle.ON ? e.toNodeId() : e.fromNodeId()))) if (keep.test(next) && found.add(next)) todo.add(next); }
            }
            return found;
        }
    }

    /** Whether a machine (or a draining junction) gets less than it needs at the current counts, with every machine at full speed. */
    private static boolean hasUnmetDemand(CoreModelGraph graph, CoreModelNode n) {
        CoreSolver.Flow f = new CoreSolver.Flow(graph, Toggle.ON);
        f.computeWires();
        if (n.isJunction()) return n.isFixedDrain() && n.getExternalDrainRate() > 0.0 && f.supply(f.ins(n.id, 0)) < n.getExternalDrainRate() - 2e-4;
        for (int in = 0; in < n.inputs.size(); in++) {
            double need = n.getInputSlotRate(in, RateBasis.NOMINAL);
            if (!f.ins(n.id, in).isEmpty() && need > 1e-5 && f.supply(f.ins(n.id, in)) < need * (1.0 - EPS) - EPS) return true;
        }
        return false;
    }

    /** No waste: the smallest anchor count (up to the limit) where every machine is whole, within tolerance. */
    public static Result balanceHarmonized(CoreModelGraph graph, CoreModelNode anchor) {
        if (graph == null || anchor == null) return Result.EMPTY;
        var before = new HashMap<String, Double>();
        for (CoreModelNode n : graph.getNodes()) before.put(n.id, n.getMachineCount());
        anchor.setMachineCount(1.0);
        balanceFromAnchor(graph, anchor, Counts.FRACTIONAL);
        var ratios = new ArrayList<Double>();
        for (CoreModelNode n : graph.getNodes()) if (!n.isJunction() && n.getMachineCount() > EPS) ratios.add(n.getMachineCount());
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
        return balanceFromAnchor(graph, anchor, Counts.WHOLE);
    }

    /** How many consumers a new wire from this slot keeps busy, counting existing feeds. Rounded down. */
    public static double calculateConsumerMatchCount(CoreModelGraph graph, CoreModelNode producer, int out, CoreModelNode consumer, int in) {
        if (graph == null || producer == null || consumer == null || consumer.isJunction() || out < 0 || out >= producer.outputs.size() || in < 0 || in >= consumer.inputs.size()) return 1.0;
        double speed = producer.getEfficiency() > 0.00001 ? producer.getEfficiency() : 1.0;
        double made = producer.isJunction() ? CoreSolver.output(graph, producer, out) : producer.calculateSingleMachineOutputRate(producer.outputs.get(out)) * producer.getMachineCount() * speed;
        double single = consumer.calculateSingleMachineInputRate(consumer.inputs.get(in));
        if (single <= EPS) return 1.0;
        return quantize(graph, consumer, (made + otherSupply(graph, consumer, in, producer.id)) / single, graph.isShared(consumer) ? Counts.FRACTIONAL : Counts.WHOLE, Rounding.DOWN);
    }

    /** How many producers a new wire into this consumer slot needs, after what already feeds it. Rounded up. */
    public static double calculateProducerMatchCount(CoreModelGraph graph, CoreModelNode producer, int out, CoreModelNode consumer, int in) {
        if (graph == null || producer == null || consumer == null || producer.isJunction() || out < 0 || out >= producer.outputs.size() || in < 0 || in >= consumer.inputs.size()) return 1.0;
        double need = consumer.isJunction() ? CoreSolver.demand(graph, consumer, in) : consumer.calculateSingleMachineInputRate(consumer.inputs.get(in)) * consumer.getMachineCount();
        double speed = producer.getEfficiency() > 0.00001 ? producer.getEfficiency() : 1.0;
        double single = producer.calculateSingleMachineOutputRate(producer.outputs.get(out)) * speed;
        if (single <= EPS) return 1.0;
        return quantize(graph, producer, Math.max(0.0, need - otherSupply(graph, consumer, in, producer.id)) / single, graph.isShared(producer) ? Counts.FRACTIONAL : Counts.WHOLE, Rounding.UP);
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

        public static int balanceGroup(CoreModelGraph graph, CoreModelBox box, Mode mode) {
            if (graph == null || box == null || graph.getNodes().isEmpty()) return 0;
            Set<String> inside = new LinkedHashSet<>();
            for (CoreModelNode n : box.getEnclosedNodes(graph)) if (!n.isJunction() && n.role.isOperational(graph)) inside.add(n.id);
            if (inside.isEmpty() || graph.getConnections().stream().noneMatch(e -> inside.contains(e.fromNodeId()) != inside.contains(e.toNodeId()))) return 0;
            CoreModelGraph copy = graph.copy();
            CoreModelNode module = copy == null ? null : CoreSolverModules.compressToVirtualModule(copy, inside, box.title);
            if (module == null) return 0;
            module.setMachineCount(1.0);
            switch (mode == null ? Mode.INTEGER_CEIL : mode) {
                case FRACTIONAL -> balanceFromAnchor(copy, module, Counts.FRACTIONAL);
                case HARMONIZED -> balanceHarmonized(copy, module);
                case INTEGER_CEIL -> balanceFromAnchor(copy, module, Counts.WHOLE);
            }
            int changed = 0;
            for (CoreModelNode n : graph.getNodes()) {
                CoreModelNode c = copy.findNodeById(n.id);
                if (inside.contains(n.id) || n.isJunction() || c == null || Math.abs(n.getMachineCount() - c.getMachineCount()) <= EPS) continue;
                n.setMachineCount(c.getMachineCount());
                changed++;
            }
            if (changed > 0) CoreSolverSummary.computeSummary(graph);
            return changed;
        }
    }
}
