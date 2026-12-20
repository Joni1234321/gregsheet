package com.gtceu.calcboard.core;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.gtceu.calcboard.core.CoreModelGraph.ConnectionEdge;
import com.gtceu.calcboard.core.CoreModelGraph.PortKey;
import java.util.*;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND;
/**
 * The steady state of one board: how fast each machine runs and how much each wire carries.
 * Every machine starts at full speed; then, until nothing changes, each wire gets its share of what its producer makes and
 * each machine slows to what its inputs can feed. Loops settle by themselves this way. {@link #flow} keeps the result on
 * the graph until the board changes.
 */
public final class CoreSolver {
    private CoreSolver() {}

    /** What one slot needs or makes, and what its wires bring or take. */
    /** Whether a slot has a wire. */
    public enum Wiring { UNWIRED, WIRED }

    public record PortFlowStats(double requiredOrProducedRate, double connectedRate, int connectionCount, Wiring wiring, double effectiveRate, Toggle upstreamThrottled, Toggle recirculating, double externalSupplyRate, double loopSupplyRate, double recirculationRatio, Toggle unfedDampedLoop) {
        public static final PortFlowStats NONE = new PortFlowStats(0, 0, 0, Wiring.UNWIRED);
        public PortFlowStats(double requiredOrProducedRate, double connectedRate, int connectionCount, Wiring wiring) { this(requiredOrProducedRate, connectedRate, connectionCount, wiring, requiredOrProducedRate, Toggle.OFF, Toggle.OFF, 0.0, 0.0, 0.0, Toggle.OFF); }
        public double getRatio() { return requiredOrProducedRate <= EPS ? 1.0 : connectedRate / requiredOrProducedRate; }
        public double getPercent() { return getRatio() * 100.0; }
        public double surplusRate() { return Math.max(0.0, requiredOrProducedRate - connectedRate); }
        public boolean isBalanced() { return wiring == Wiring.WIRED && Math.abs(connectedRate - requiredOrProducedRate) <= 0.001; }

        public boolean isInputDeficit() {
            if (wiring == Wiring.UNWIRED || recirculating == Toggle.ON) return false;
            double req = effectiveRate > EPS ? effectiveRate : requiredOrProducedRate;
            return connectedRate < requiredOrProducedRate - 0.001 && connectedRate <= req + 0.001;
        }

        public boolean isNominalDeficit() { return wiring == Wiring.WIRED && recirculating == Toggle.OFF && connectedRate < requiredOrProducedRate - 0.001; }
        public boolean isInputSurplus() { return wiring == Wiring.WIRED && connectedRate > (effectiveRate > EPS ? effectiveRate : requiredOrProducedRate) + 0.001; }
        public boolean isOutputSurplus() { return wiring == Wiring.WIRED && connectedRate < requiredOrProducedRate - 0.001; }
        public boolean isOutputDeficit() { return wiring == Wiring.WIRED && connectedRate > requiredOrProducedRate + 0.001; }
        public boolean isDeficit() { return isInputDeficit(); }
        public boolean isSurplus() { return isInputSurplus(); }
    }

    /** A loop on the board: its members, how much comes back round, and its slowest machine's speed. */
    public record Loop(Set<String> nodeIds, double gain, double speed) {
        public boolean contains(CoreModelNode n) { return n != null && nodeIds.contains(n.id); }
        /** Runs below full speed: Fit Loop scales its machines down to that speed. */
        public boolean isDamped() { return speed > EPS && speed < 1.0 - EPS; }
    }

    /** A machine below this speed says why on its card. */
    public static final double FULL_SPEED = 0.995;

    /** Why a machine runs below full speed: its speed, the input that holds it back most (-1 when none does), and the kind. */
    public record Reason(Kind kind, double speed, int port) {
        /** Short of an input; stopped because an input gets nothing; stopped in a loop whose machines all wait on each other. */
        public enum Kind { SHORT, STARVED, DEAD_LOOP }
        public int percent() { return kind == Kind.SHORT ? Math.max(1, (int) Math.round(speed * 100)) : 0; }

        /** "62% · short Iron Dust", "Not running · no Iron Dust" or "Dead loop". */
        public String text(CoreModelNode n) {
            String item = port >= 0 ? n.inputs.get(port).getDisplayName() : null;
            return switch (kind) {
                case SHORT -> item == null ? CoreUtil.text("gui.gtcalcboard.reason.slow", percent()) : CoreUtil.text("gui.gtcalcboard.reason.short", percent(), item);
                case STARVED -> item == null ? CoreUtil.text("gui.gtcalcboard.reason.stopped") : CoreUtil.text("gui.gtcalcboard.reason.starved", item);
                case DEAD_LOOP -> CoreUtil.text("gui.gtcalcboard.reason.dead_loop");
            };
        }
    }

    /** Why a machine runs below full speed, or null when it runs at full speed. */
    public static Reason reason(CoreModelGraph g, CoreModelNode n) { return n == null ? null : flow(g).reasons().get(n.id); }

    public static Flow flow(CoreModelGraph g) {
        if (g.flow == null) g.flow = new Flow(g, Toggle.OFF).settle();
        return g.flow;
    }

    /** Works out every machine's speed from scratch and stores it on the machines. */
    public static Map<String, Double> solve(CoreModelGraph g) {
        g.cleanupInvalidConnections();
        Flow f = new Flow(g, Toggle.ON).settle();
        g.invalidatePortStatsCache();
        g.flow = f;
        return f.eff;
    }

    public static double edgeFlow(CoreModelGraph g, ConnectionEdge e) { return flow(g).flow.getOrDefault(e, 0.0); }
    /** What a producer slot sends out (a junction: what passes through it). */
    public static double output(CoreModelGraph g, CoreModelNode n, int out) { return flow(g).output(n, out); }
    /** What one consumer slot takes at its current speed; through a junction, what the machines after it take. */
    public static double demand(CoreModelGraph g, CoreModelNode n, int in) { return flow(g).demand(n, in, RateBasis.EFFECTIVE); }
    /** What all consumers on an output slot take, at their current speed or at full speed. */
    public static double portDemand(CoreModelGraph g, CoreModelNode n, int out, RateBasis basis) { return flow(g).portDemand(n, out, basis); }

    public static Loop loopOf(CoreModelGraph g, CoreModelNode n) {
        for (Loop l : flow(g).loops) if (l.contains(n)) return l;
        return null;
    }

    public static List<Loop> loops(CoreModelGraph g) { return flow(g).loops; }
    /** How a producer slot's output would be shared over its wires, by the split rules. */
    public static Map<ConnectionEdge, Double> share(CoreModelGraph g, CoreModelNode p, int out, double total) { return flow(g).allocate(p, flow(g).outs(p.id, out), total, Map.of()); }

    /** Fit Loop: slows a loop's machines to the speed it can keep. Returns old and new counts. */
    public static Map<String, double[]> fitLoop(CoreModelGraph g, CoreModelNode n) {
        var changed = new LinkedHashMap<String, double[]>();
        Loop loop = loopOf(g, n);
        if (loop == null || !loop.isDamped()) return changed;
        for (String id : loop.nodeIds()) {
            CoreModelNode m = g.findNodeById(id);
            double before = m.getMachineCount(), after = Math.max(0.001, before * loop.speed());
            if (m.isJunction() || Math.abs(before - after) <= EPS) continue;
            m.setMachineCount(after);
            changed.put(id, new double[]{before, after});
        }
        g.markSummaryDirty();
        return changed;
    }

    /** What of an item goes round inside loops on a board, and the total flow into the loops' machines. */
    public static double[] circulation(CoreModelGraph g, CoreModelRecipe.Stack item) {
        double inside = 0, total = 0;
        for (Loop loop : loops(g)) {
            for (ConnectionEdge e : g.getConnections()) {
                CoreModelNode c = g.findNodeById(e.toNodeId());
                if (!loop.nodeIds().contains(e.toNodeId()) || c.isJunction() || e.inputIndex() >= c.inputs.size() || !c.inputs.get(e.inputIndex()).matchesOrAlternative(item)) continue;
                total += edgeFlow(g, e);
                if (loop.nodeIds().contains(e.fromNodeId())) inside += edgeFlow(g, e);
            }
        }
        return new double[]{inside, total};
    }

    /** Finds a buffer junction feeding a consumer slot. */
    public static CoreModelNode findConnectedBufferNode(CoreModelGraph graph, CoreModelNode consumer, int inputIndex) {
        if (graph == null || consumer == null) return null;
        for (ConnectionEdge e : flow(graph).ins(consumer.id, inputIndex)) {
            CoreModelNode p = graph.findNodeById(e.fromNodeId());
            if (p != null && p.isJunctionBuffer()) return p;
        }
        return null;
    }

    public static final class Flow {
        final CoreModelGraph g;
        final Map<PortKey, List<ConnectionEdge>> ins = new HashMap<>(), outs = new HashMap<>();
        final Map<String, Double> eff = new HashMap<>();
        final Map<ConnectionEdge, Double> flow = new HashMap<>();
        final Map<String, Double> through = new HashMap<>();
        /** While working out speeds: each machine input's supply as a fraction of its need, from the last round. */
        final Map<String, double[]> fed = new HashMap<>();
        final Toggle solving;
        final List<Loop> loops = new ArrayList<>();
        final Map<String, Loop> loopOf = new HashMap<>();
        /** Wires Balance leaves out when it sizes producers: demand from inside a loop that cannot feed itself. */
        final Set<ConnectionEdge> skip = new HashSet<>();
        /** Producers whose void sinks get nothing while Balance sizes the machines after them, so those grow to use all of it. */
        final Set<String> noVoid = new HashSet<>();
        /** Why each machine below full speed runs slow; worked out when first asked. */
        Map<String, Reason> reasons;

        /** Wires by slot; with solving, every machine at full speed until {@link #settle} or Balance moves them. */
        Flow(CoreModelGraph g, Toggle solving) {
            this.g = g;
            this.solving = solving;
            for (ConnectionEdge e : g.getConnections()) {
                ins.computeIfAbsent(new PortKey(e.toNodeId(), Side.INPUT, e.inputIndex()), k -> new ArrayList<>()).add(e);
                outs.computeIfAbsent(new PortKey(e.fromNodeId(), Side.OUTPUT, e.outputIndex()), k -> new ArrayList<>()).add(e);
            }
            for (CoreModelNode n : g.getNodes()) eff.put(n.id, solving == Toggle.ON || n.isJunction() ? 1.0 : n.getEfficiency());
        }

        /** Wire flows, then (when solving) speeds again and again until they stop moving, then the loops. */
        Flow settle() {
            for (int pass = 0; pass < 5000; pass++) {
                computeWires();
                if (solving == Toggle.OFF || !updateSpeeds()) break;
            }
            if (solving == Toggle.ON) {
                for (CoreModelNode n : g.getNodes()) {
                    double e = eff.get(n.id);
                    n.setEfficiency(e < 1e-9 ? 0.0 : e);
                }
            }
            findLoops();
            return this;
        }

        List<ConnectionEdge> ins(String id, int port) { return ins.getOrDefault(new PortKey(id, Side.INPUT, port), List.of()); }
        List<ConnectionEdge> outs(String id, int port) { return outs.getOrDefault(new PortKey(id, Side.OUTPUT, port), List.of()); }
        CoreModelNode node(String id) { return g.findNodeById(id); }
        double speed(CoreModelNode n) { return eff.getOrDefault(n.id, 1.0); }

        /** Every wire's flow from the current speeds; junctions pass on what came in last round until that stops changing. */
        void computeWires() {
            through.clear();
            for (int round = 0; round < 200; round++) {
                var before = new HashMap<ConnectionEdge, Double>(flow);
                for (CoreModelNode p : g.getNodes()) {
                    int ports = p.isJunction() ? 1 : p.outputs.size();
                    for (int out = 0; out < ports; out++) split(p, out, output(p, out));
                }
                boolean settled = true;
                for (CoreModelNode n : g.getNodes()) {
                    if (!n.isJunction()) continue;
                    double in = supply(ins(n.id, 0));
                    Double old = through.put(n.id, in);
                    if (old == null || !close(old, in)) settled = false;
                }
                for (var e : flow.entrySet()) if (!close(before.getOrDefault(e.getKey(), Double.NaN), e.getValue())) settled = false;
                if (settled) return;
            }
        }

        static boolean close(double a, double b) { return Math.abs(a - b) <= 1e-9 * Math.max(1.0, Math.abs(b)); }

        /** A machine's new speed: its worst-fed input decides. Returns whether any speed moved. */
        private boolean updateSpeeds() {
            boolean changed = false;
            for (CoreModelNode n : g.getNodes()) {
                if (n.isJunction()) continue;
                double speed = 1.0;
                double[] ratios = new double[n.inputs.size()];
                for (int in = 0; in < n.inputs.size(); in++) {
                    ratios[in] = fedRatio(n, in);
                    speed = Math.min(speed, ratios[in]);
                }
                fed.put(n.id, ratios);
                speed = Math.max(0.0, speed);
                if (!close(eff.get(n.id), speed)) changed = true;
                eff.put(n.id, speed);
            }
            // A layer of a compound recipe runs no faster than the layer before it.
            for (CoreModelNode n : g.getNodes()) {
                if (!n.isCompoundNode() || n.getCompoundLayerIndex() <= 0) continue;
                for (CoreModelNode prev : g.getNodes()) {
                    if (!prev.isCompoundNode() || !prev.getCompoundGroupId().equals(n.getCompoundGroupId()) || prev.getCompoundLayerIndex() != n.getCompoundLayerIndex() - 1) continue;
                    if (eff.get(prev.id) < eff.get(n.id) - 1e-12) {
                        eff.put(n.id, eff.get(prev.id));
                        changed = true;
                    }
                    break;
                }
            }
            return changed;
        }

        /** What one machine input gets as a fraction of its need at full speed, at most 1; 1 when unwired. Stress counts only in full. */
        double fedRatio(CoreModelNode n, int in) {
            double nominal = n.getInputSlotRate(in, RateBasis.NOMINAL);
            if (ins(n.id, in).isEmpty() || nominal <= 1e-5) return 1.0;
            double ratio = supply(ins(n.id, in)) / nominal;
            return n.inputs.get(in).isStressUnit() && ratio < 0.9999 ? 0.0 : Math.min(1.0, ratio);
        }

        Map<String, Reason> reasons() {
            if (reasons == null) reasons = findReasons();
            return reasons;
        }

        /**
         * Every machine below full speed with its worst-fed input. A stopped machine blames the machines that should feed its empty inputs
         * (through junctions); stopped machines that blame each other round a ring are a dead loop: nothing from outside starts them.
         */
        private Map<String, Reason> findReasons() {
            var found = new HashMap<String, Reason>();
            var blame = new HashMap<String, Set<String>>();
            for (CoreModelNode n : g.getNodes()) {
                if (n.isJunction() || speed(n) >= FULL_SPEED) continue;
                int port = -1;
                double worst = 1.0 - 1e-6;
                var feeders = new HashSet<String>();
                for (int in = 0; in < n.inputs.size(); in++) {
                    double ratio = fedRatio(n, in);
                    if (ratio < worst) { worst = ratio; port = in; }
                    if (ratio <= EPS) feeders(ins(n.id, in), feeders, new HashSet<>());
                }
                found.put(n.id, new Reason(speed(n) <= EPS ? Reason.Kind.STARVED : Reason.Kind.SHORT, speed(n), port));
                if (speed(n) <= EPS) blame.put(n.id, feeders);
            }
            blame.values().forEach(s -> s.retainAll(blame.keySet()));
            for (var part : stronglyConnected(blame.keySet(), blame)) {
                String first = part.iterator().next();
                if (part.size() < 2 && !blame.get(first).contains(first)) continue;
                for (String id : part) found.put(id, new Reason(Reason.Kind.DEAD_LOOP, 0.0, found.get(id).port()));
            }
            return found;
        }

        /** The machines behind these wires, looking through junctions. */
        private void feeders(List<ConnectionEdge> wires, Set<String> out, Set<String> seen) {
            for (ConnectionEdge e : wires) {
                CoreModelNode p = node(e.fromNodeId());
                if (p == null) continue;
                if (!p.isJunction()) { out.add(p.id); }
                else if (seen.add(p.id)) { feeders(ins(p.id, 0), out, seen); }
            }
        }

        /**
         * How fast a machine could use one input: limited by its other inputs only. Asking for less of an input because that same input
         * is short would make a starved machine ask for ever less, until it gets nothing.
         */
        double allowed(CoreModelNode c, int in) {
            if (solving == Toggle.OFF) return speed(c);
            double[] r = fed.get(c.id);
            double limit = 1.0;
            if (r != null) for (int j = 0; j < r.length; j++) if (j != in) limit = Math.min(limit, r[j]);
            return limit;
        }

        double supply(List<ConnectionEdge> wires) {
            double s = 0;
            for (ConnectionEdge e : wires) s += flow.getOrDefault(e, 0.0);
            return s;
        }

        /** What a producer slot sends. A junction: what comes in + supply - drain; alone, what is asked. */
        double output(CoreModelNode p, int out) {
            if (p == null || out < 0) return 0.0;
            if (!p.isJunction()) return out < p.outputs.size() ? p.getOutputSlotRate(out, RateBasis.NOMINAL) * speed(p) : 0.0;
            double in = through.getOrDefault(p.id, 0.0);
            if (p.isInfiniteSupply()) return portDemand(p, 0, RateBasis.EFFECTIVE);
            if (p.isExternalSupply() && p.getExternalSupplyRate() > 0.0) return in + p.getExternalSupplyRate();
            if (p.isFixedDrain() && p.getExternalDrainRate() > 0.0) return Math.max(0.0, in - p.getExternalDrainRate());
            return ins(p.id, 0).isEmpty() ? portDemand(p, 0, RateBasis.EFFECTIVE) : in;
        }

        /** What a consumer slot takes: a machine at its speed; a junction its drain and what follows, less supply. */
        double demand(CoreModelNode c, int in, RateBasis basis) { return demand(c, in, basis, new HashSet<>()); }

        private double demand(CoreModelNode c, int in, RateBasis basis, Set<String> visiting) {
            if (c == null || c.isVoidSink() || !visiting.add(c.id)) return 0.0;
            try {
                if (!c.isJunction()) return in < c.inputs.size() ? c.getInputSlotRate(in, RateBasis.NOMINAL) * (basis == RateBasis.EFFECTIVE ? allowed(c, in) : 1.0) : 0.0;
                if (c.isInfiniteSupply()) return 0.0;
                double d = (c.isFixedDrain() ? c.getExternalDrainRate() : 0.0) + c.getAllocatedExportRate() + portDemand(c, 0, basis, visiting);
                return c.isExternalSupply() && !c.isLinkedJunction() ? Math.max(0.0, d - c.getExternalSupplyRate()) : d;
            } finally { visiting.remove(c.id); }
        }

        double portDemand(CoreModelNode p, int out, RateBasis basis) { return portDemand(p, out, basis, new HashSet<>()); }

        /** What a producer slot must send so that, shared by its split rules, every wire gets what it asks. Wires in {@link #skip} ask nothing. */
        private double portDemand(CoreModelNode p, int out, RateBasis basis, Set<String> visiting) {
            var wires = outs(p.id, out);
            var asked = new HashMap<ConnectionEdge, Double>();
            for (ConnectionEdge e : wires) asked.put(e, skip.contains(e) ? 0.0 : asked(e, basis, visiting));
            double sum = 0;
            for (ConnectionEdge e : wires) sum += want(e, asked);
            if (wires.size() < 2 || gets(p, wires, asked, sum)) return sum;
            double lo = sum, hi = Math.max(2 * sum, EPS);
            for (int i = 0; i < 30 && !gets(p, wires, asked, hi); i++) { lo = hi; hi *= 2; }
            if (!gets(p, wires, asked, hi)) return sum;
            while (hi - lo > 1e-9 * hi) {
                double mid = (lo + hi) / 2;
                if (gets(p, wires, asked, mid)) hi = mid; else lo = mid;
            }
            return hi;
        }

        private static double want(ConnectionEdge e, Map<ConnectionEdge, Double> asked) { return e.hasFixedLimit() ? Math.min(asked.get(e), e.fixedFlowLimit()) : asked.get(e); }

        /** Whether sharing this total by the split rules gives every wire what it asks. */
        private boolean gets(CoreModelNode p, List<ConnectionEdge> wires, Map<ConnectionEdge, Double> asked, double total) {
            Splitter s = new Splitter(wires, asked, Set.of(), mode(p));
            s.run(total);
            for (ConnectionEdge e : wires) if (s.alloc.getOrDefault(e, 0.0) < want(e, asked) * (1 - 1e-9) - 1e-6) return false;
            return true;
        }

        /** What a slot fed by several wires asks of one: what the others do not bring (as of the last round), but at least an even part. */
        double asked(ConnectionEdge e, RateBasis basis, Set<String> visiting) {
            double need = demand(node(e.toNodeId()), e.inputIndex(), basis, visiting);
            var feeds = ins(e.toNodeId(), e.inputIndex());
            if (feeds.size() <= 1) return need;
            double others = 0;
            for (ConnectionEdge f : feeds) if (!f.equals(e)) others += flow.getOrDefault(f, 0.0);
            return Math.max(need / feeds.size(), need - others);
        }

        private static CoreModelTypes.SplitMode mode(CoreModelNode p) { return p.isJunction() ? p.getJunctionSplitMode() : CoreModelTypes.SplitMode.PROPORTIONAL; }

        /** Shares a producer slot's output over its wires, and over links to other pages for a junction. */
        void split(CoreModelNode p, int out, double total) {
            var wires = new ArrayList<ConnectionEdge>(outs(p.id, out));
            if (noVoid.contains(p.id)) wires.removeIf(e -> node(e.toNodeId()).isVoidSink());
            Map<ConnectionEdge, Double> virtual = p.isJunction() ? CoreSolverWorkspace.virtualDemands(g, p) : Map.of();
            wires.addAll(virtual.keySet());
            for (ConnectionEdge e : wires) flow.put(e, 0.0);
            if (wires.isEmpty() || total <= 1e-5) return;
            allocate(p, wires, total, virtual).forEach(flow::put);
        }

        /** How a producer's output is shared over these wires; links to other pages ask their given demand. */
        Map<ConnectionEdge, Double> allocate(CoreModelNode p, List<ConnectionEdge> wires, double total, Map<ConnectionEdge, Double> virtual) {
            if (wires.size() == 1 && !wires.get(0).hasFixedLimit()) {
                ConnectionEdge e = wires.get(0);
                return Map.of(e, virtual.containsKey(e) ? Math.min(total, virtual.get(e)) : total);
            }
            var d = new HashMap<ConnectionEdge, Double>();
            for (ConnectionEdge e : wires) d.put(e, virtual.containsKey(e) ? virtual.get(e) : asked(e, RateBasis.EFFECTIVE, new HashSet<>()));
            Splitter s = new Splitter(wires, d, virtual.keySet(), mode(p));
            s.run(total);
            return s.alloc;
        }

        /** Sharing: fixed limits, then priority, then Proportional / Equal / Weighted; voids take the rest. */
        final class Splitter {
            final List<ConnectionEdge> wires;
            final Map<ConnectionEdge, Double> demand;
            final Set<ConnectionEdge> virtual;
            final CoreModelTypes.SplitMode mode;
            final Map<ConnectionEdge, Double> alloc = new LinkedHashMap<>();

            Splitter(List<ConnectionEdge> wires, Map<ConnectionEdge, Double> demand, Set<ConnectionEdge> virtual, CoreModelTypes.SplitMode mode) {
                this.wires = wires;
                this.demand = demand;
                this.virtual = virtual;
                this.mode = mode == null ? CoreModelTypes.SplitMode.PROPORTIONAL : mode;
            }

            boolean isVoid(ConnectionEdge e) { return !virtual.contains(e) && node(e.toNodeId()) != null && node(e.toNodeId()).isVoidSink(); }

            /** A fixed-drain junction at the end of the line takes no more than its drain. */
            boolean capped(ConnectionEdge e) {
                if (virtual.contains(e)) return true;
                CoreModelNode c = node(e.toNodeId());
                return c != null && c.isFixedDrain() && outs(c.id, 0).isEmpty();
            }

            double weight(ConnectionEdge e) { return mode == CoreModelTypes.SplitMode.WEIGHTED ? CoreModelGraph.ConnectionEdge.sanitizeWeight(e.weight()) : 1.0; }

            double cap(ConnectionEdge e, double whenNoDemand) {
                double dm = demand.get(e);
                if (e.hasFixedLimit()) return dm > EPS ? Math.min(dm, e.fixedFlowLimit()) : e.fixedFlowLimit();
                return dm > EPS ? dm : whenNoDemand;
            }

            void run(double total) {
                List<ConnectionEdge> normal = new ArrayList<>(), voids = new ArrayList<>();
                for (ConnectionEdge e : wires) (isVoid(e) ? voids : normal).add(e);
                for (ConnectionEdge e : voids) alloc.put(e, 0.0);
                if (wires.stream().anyMatch(e -> e.priority() != 0)) byPriority(normal, voids, total);
                else if (mode != CoreModelTypes.SplitMode.PROPORTIONAL) byWeight(normal, voids, total);
                else proportional(total);
            }

            private void proportional(double total) {
                double rest = total;
                var free = new ArrayList<ConnectionEdge>();
                for (ConnectionEdge e : wires) {
                    if (!e.hasFixedLimit()) { free.add(e); continue; }
                    double a = Math.min(e.fixedFlowLimit(), rest);
                    alloc.put(e, a);
                    rest = Math.max(0.0, rest - a);
                }
                if (free.size() == 1) alloc.put(free.get(0), rest);
                if (free.size() <= 1) return;
                List<ConnectionEdge> normal = free.stream().filter(e -> !isVoid(e)).toList(), voids = free.stream().filter(this::isVoid).toList();
                double need = normal.stream().mapToDouble(demand::get).sum();
                if (need <= EPS) {
                    share(voids.isEmpty() ? free : voids, rest);
                    if (!voids.isEmpty()) share(normal, 0.0);
                } else if (rest >= need - EPS) {
                    double surplus = rest - need, shareable = normal.stream().filter(e -> !capped(e)).mapToDouble(demand::get).sum();
                    for (ConnectionEdge e : normal) {
                        boolean extra = !capped(e) && voids.isEmpty() && shareable > EPS;
                        alloc.put(e, demand.get(e) + (extra ? surplus * demand.get(e) / shareable : 0.0));
                    }
                    share(voids, voids.isEmpty() ? 0.0 : surplus);
                } else {
                    for (ConnectionEdge e : normal) alloc.put(e, rest * demand.get(e) / need);
                    share(voids, 0.0);
                }
            }

            private void byWeight(List<ConnectionEdge> normal, List<ConnectionEdge> voids, double total) {
                if (normal.isEmpty()) { share(voids, total); return; }
                var caps = new HashMap<ConnectionEdge, Double>();
                boolean uncapped = false;
                double sum = 0;
                for (ConnectionEdge e : normal) {
                    double c = voids.isEmpty() ? (e.hasFixedLimit() ? e.fixedFlowLimit() : Double.MAX_VALUE) : cap(e, Double.MAX_VALUE);
                    caps.put(e, c);
                    if (c == Double.MAX_VALUE) uncapped = true; else sum += c;
                }
                if (voids.isEmpty() || uncapped) { fill(normal, caps, total); return; }
                if (sum <= EPS) {
                    share(voids, total);
                    for (ConnectionEdge e : normal) alloc.put(e, 0.0);
                } else if (total >= sum - EPS) {
                    for (ConnectionEdge e : normal) alloc.put(e, caps.get(e));
                    share(voids, Math.max(0.0, total - sum));
                }
                else { fill(normal, caps, total); }
            }

            private void byPriority(List<ConnectionEdge> normal, List<ConnectionEdge> voids, double total) {
                if (normal.isEmpty()) { share(voids, total); return; }
                var caps = new HashMap<ConnectionEdge, Double>();
                for (ConnectionEdge e : normal) caps.put(e, cap(e, 0.0));
                var tiers = new TreeMap<Integer, List<ConnectionEdge>>(Comparator.reverseOrder());
                for (ConnectionEdge e : normal) tiers.computeIfAbsent(e.priority(), k -> new ArrayList<>()).add(e);
                if (caps.values().stream().mapToDouble(Double::doubleValue).sum() <= EPS) {
                    if (!voids.isEmpty()) {
                        share(voids, total);
                        for (ConnectionEdge e : normal) alloc.put(e, 0.0);
                    } else {
                        boolean first = true;
                        for (var tier : tiers.values()) {
                            share(tier, first ? total : 0.0);
                            first = false;
                        }
                    }
                    return;
                }
                double rest = total;
                for (var tier : tiers.values()) {
                    double need = tier.stream().mapToDouble(caps::get).sum();
                    if (rest <= 1e-6 || need <= EPS) {
                        share(tier, 0.0);
                        if (rest <= 1e-6) rest = 0.0;
                    } else if (rest >= need - EPS) {
                        for (ConnectionEdge e : tier) alloc.put(e, caps.get(e));
                        rest = Math.max(0.0, rest - need);
                    } else {
                        if (mode == CoreModelTypes.SplitMode.PROPORTIONAL) { for (ConnectionEdge e : tier) alloc.put(e, rest * caps.get(e) / need); }
                        else { fill(tier, caps, rest); }
                        rest = 0.0;
                    }
                }
                if (rest <= EPS) return;
                if (!voids.isEmpty()) { share(voids, rest); return; }
                var open = normal.stream().filter(e -> !e.hasFixedLimit() && !capped(e)).toList();
                double need = open.stream().mapToDouble(demand::get).sum(), weights = open.stream().mapToDouble(this::weight).sum();
                for (ConnectionEdge e : open) {
                    double part = mode == CoreModelTypes.SplitMode.WEIGHTED ? (weights <= EPS ? 1.0 / open.size() : weight(e) / weights) : mode == CoreModelTypes.SplitMode.EQUAL || need <= EPS ? 1.0 / open.size() : demand.get(e) / need;
                    alloc.merge(e, rest * part, Double::sum);
                }
            }

            /** Shares out by weight, giving any wire whose cap is below its share just its cap, and sharing the rest again. */
            private void fill(List<ConnectionEdge> list, Map<ConnectionEdge, Double> caps, double total) {
                var active = new ArrayList<ConnectionEdge>(list);
                double rest = total;
                while (!active.isEmpty() && rest > EPS) {
                    double weights = active.stream().mapToDouble(this::weight).sum(), left = rest;
                    int n = active.size();
                    List<ConnectionEdge> full = active.stream().filter(e -> caps.get(e) <= (weights <= 1e-6 ? left / n : left * weight(e) / weights) + 1e-6).toList();
                    if (full.isEmpty()) {
                        for (ConnectionEdge e : active) alloc.put(e, weights <= 1e-6 ? left / n : left * weight(e) / weights);
                        return;
                    }
                    for (ConnectionEdge e : full) {
                        alloc.put(e, caps.get(e));
                        rest = Math.max(0.0, rest - caps.get(e));
                        active.remove(e);
                    }
                }
                for (ConnectionEdge e : active) alloc.put(e, 0.0);
            }

            private void share(List<ConnectionEdge> list, double total) {
                double weights = list.stream().mapToDouble(this::weight).sum();
                for (ConnectionEdge e : list) alloc.put(e, total <= 1e-6 ? 0.0 : weights <= 1e-6 ? total / list.size() : total * weight(e) / weights);
            }
        }

        /** The loops on the board, from its strongly connected parts, with the gain of what circulates inside each. */
        private void findLoops() {
            for (var part : stronglyConnected(g)) {
                boolean selfWire = part.size() == 1 && g.getConnections().stream().anyMatch(e -> part.contains(e.fromNodeId()) && part.contains(e.toNodeId()));
                if (part.size() < 2 && !selfWire) continue;
                var circulating = new HashMap<String, double[]>();
                double speed = 1.0;
                for (String id : part) {
                    CoreModelNode n = node(id);
                    if (n == null || n.isJunction()) continue;
                    speed = Math.min(speed, speed(n));
                    for (int out = 0; out < n.outputs.size(); out++) {
                        var wires = outs(id, out);
                        long inside = wires.stream().filter(e -> part.contains(e.toNodeId())).count();
                        if (inside > 0) circulating.computeIfAbsent(key(n.outputs.get(out)), k -> new double[2])[0] += n.getOutputSlotRate(out, RateBasis.NOMINAL) * inside / wires.size();
                    }
                    for (int in = 0; in < n.inputs.size(); in++) { if (ins(id, in).stream().anyMatch(e -> part.contains(e.fromNodeId()))) circulating.computeIfAbsent(key(n.inputs.get(in)), k -> new double[2])[1] += n.getInputSlotRate(in, RateBasis.NOMINAL); }
                }
                double gain = 1.0;
                for (double[] md : circulating.values()) if (md[0] > 0 && md[1] > EPS) gain *= md[0] / md[1];
                Loop loop = new Loop(Collections.unmodifiableSet(part), gain, speed);
                loops.add(loop);
                for (String id : part) loopOf.put(id, loop);
            }
        }

        private static String key(CoreModelRecipe.Stack s) { return s.type + ":" + s.id; }

        /** Input slot numbers: need at full and current speed, what wires bring, and what comes round a loop. */
        PortFlowStats inputStats(CoreModelNode n, int in) {
            if (n == null || in < 0 || (n.isJunction() ? in != 0 : in >= n.inputs.size())) return PortFlowStats.NONE;
            double drain = n.isFixedDrain() ? n.getExternalDrainRate() : 0.0;
            double nominal = n.isJunction() ? portDemand(n, 0, RateBasis.NOMINAL) + drain : n.getInputSlotRate(in, RateBasis.NOMINAL);
            double wanted = n.isJunction() ? portDemand(n, 0, RateBasis.EFFECTIVE) + drain : n.getInputSlotRate(in, RateBasis.EFFECTIVE);
            var wires = ins(n.id, in);
            double got = supply(wires);
            int count = wires.size();
            if (n.isJunction() && (n.isInfiniteSupply() || n.isExternalSupply() && n.getExternalSupplyRate() > 0.0)) {
                got = n.isInfiniteSupply() ? Double.POSITIVE_INFINITY : got + n.getExternalSupplyRate();
                count = Math.max(1, count);
            }
            boolean connected = count > 0, throttled = connected && wanted < nominal - 0.001 && got > wanted + 0.001;
            Loop loop = n.isJunction() ? null : loopOf.get(n.id);
            double fromLoop = 0;
            if (loop != null) for (ConnectionEdge e : wires) if (loop.nodeIds().contains(e.fromNodeId())) fromLoop += flow.getOrDefault(e, 0.0);
            boolean short_ = connected && got < nominal - 0.001;
            boolean unfed = loop != null && short_ && got - fromLoop <= EPS && wires.stream().anyMatch(e -> loop.nodeIds().contains(e.fromNodeId()));
            boolean recirculating = loop != null && short_ && fromLoop > EPS && !unfed;
            return new PortFlowStats(nominal, got, count, connected ? Wiring.WIRED : Wiring.UNWIRED, Math.min(wanted, got), throttled ? Toggle.ON : Toggle.OFF, recirculating ? Toggle.ON : Toggle.OFF, recirculating ? got - fromLoop : 0.0, recirculating ? fromLoop : 0.0, recirculating || unfed ? loop.gain() : 0.0, unfed ? Toggle.ON : Toggle.OFF);
        }

        PortFlowStats outputStats(CoreModelNode n, int out) {
            if (n == null || out < 0 || (n.isJunction() ? out != 0 : out >= n.outputs.size())) return PortFlowStats.NONE;
            double made = output(n, out), taken = 0;
            int count = 0;
            for (ConnectionEdge e : outs(n.id, out)) {
                CoreModelNode c = node(e.toNodeId());
                if (c == null || c.isVoidSink()) continue;
                count++;
                if (e.hasFixedLimit()) { taken += e.fixedFlowLimit(); continue; }
                double want = demand(c, e.inputIndex(), RateBasis.EFFECTIVE), into = 0;
                for (ConnectionEdge w : ins(c.id, e.inputIndex())) into += output(node(w.fromNodeId()), w.outputIndex());
                taken += into > EPS ? want * made / into : want;
            }
            return new PortFlowStats(made, taken, count, count > 0 ? Wiring.WIRED : Wiring.UNWIRED);
        }
    }

    /** Strongly connected parts of the board (Tarjan's method). */
    static List<Set<String>> stronglyConnected(CoreModelGraph g) {
        var next = new HashMap<String, Collection<String>>();
        for (ConnectionEdge e : g.getConnections()) next.computeIfAbsent(e.fromNodeId(), k -> new ArrayList<>()).add(e.toNodeId());
        return stronglyConnected(g.getNodes().stream().map(n -> n.id).toList(), next);
    }

    static List<Set<String>> stronglyConnected(Collection<String> ids, Map<String, ? extends Collection<String>> next) {
        Map<String, Integer> index = new HashMap<>(), low = new HashMap<>();
        var stack = new ArrayDeque<String>();
        Set<String> onStack = new HashSet<>();
        var parts = new ArrayList<Set<String>>();
        for (String id : ids) if (!index.containsKey(id)) connect(id, next, index, low, stack, onStack, parts);
        return parts;
    }

    private static void connect(String u, Map<String, ? extends Collection<String>> next, Map<String, Integer> index, Map<String, Integer> low, Deque<String> stack, Set<String> onStack, List<Set<String>> parts) {
        index.put(u, index.size());
        low.put(u, index.get(u));
        stack.push(u);
        onStack.add(u);
        var after = next.get(u);
        for (String v : after == null ? List.<String>of() : after) {
            if (!index.containsKey(v)) {
                connect(v, next, index, low, stack, onStack, parts);
                low.put(u, Math.min(low.get(u), low.get(v)));
            }
            else if (onStack.contains(v)) { low.put(u, Math.min(low.get(u), index.get(v))); }
        }
        if (!low.get(u).equals(index.get(u))) return;
        Set<String> part = new HashSet<>();
        String w;
        do {
            w = stack.pop();
            onStack.remove(w);
            part.add(w);
        } while (!u.equals(w));
        parts.add(part);
    }

    /** A finite batch run from the board's steady state: time, ins and outs, and energy. */
    public static final class Batch {
        private Batch() {}

        public static Result calculate(CoreSolverSummary.Balance summary, CoreModelRecipe.Stack ref, double amount, Side refSide) {
            if (summary == null || ref == null || !(amount > 0) || Double.isInfinite(amount)) return Result.empty(summary, ref, amount, refSide, 0.0);
            double rate = findReferenceRate(summary, ref, refSide);
            if (!(rate > 1e-9) || Double.isInfinite(rate)) return Result.empty(summary, ref, amount, refSide, Double.POSITIVE_INFINITY);
            double seconds = amount / rate;
            return new Result(ref, amount, refSide, seconds, Math.round(seconds * TICKS_PER_SECOND), scale(summary.rawInputs(), seconds, refSide == Side.INPUT ? ref : null, amount), scale(summary.netOutputs(), seconds, refSide == Side.INPUT ? null : ref, amount), scale(summary.voidedOutputs(), seconds, null, 0.0), seconds * 20.0 * summary.totalEUt(), seconds * 20.0 * summary.totalFE(), seconds * summary.totalSU(), tier(summary), summary.totalMachineCount());
        }

        public static double findReferenceRate(CoreSolverSummary.Balance summary, CoreModelRecipe.Stack ref, Side refSide) {
            if (summary == null || ref == null) return 0.0;
            Map<CoreModelRecipe.Stack, Double> pool = refSide == Side.INPUT ? summary.rawInputs() : summary.netOutputs();
            if (pool.containsKey(ref)) return pool.get(ref);
            for (var e : pool.entrySet()) if (CoreSolverSummary.Global.same(e.getKey(), ref)) return e.getValue();
            return 0.0;
        }

        private static CoreModelTypes.Voltage tier(CoreSolverSummary.Balance s) { return s != null && s.highestVoltageTier() != null ? s.highestVoltageTier() : CoreModelTypes.Voltage.ULV; }

        private static Map<CoreModelRecipe.Stack, Double> scale(Map<CoreModelRecipe.Stack, Double> rates, double seconds, CoreModelRecipe.Stack exact, double exactAmount) {
            var out = new LinkedHashMap<CoreModelRecipe.Stack, Double>();
            boolean replaced = false;
            for (var e : rates.entrySet()) {
                boolean isRef = !replaced && exact != null && CoreSolverSummary.Global.same(e.getKey(), exact);
                replaced |= isRef;
                out.put(e.getKey(), isRef ? exactAmount : e.getValue() * seconds);
            }
            return Collections.unmodifiableMap(out);
        }

        public record Result(CoreModelRecipe.Stack referenceIngredient, double referenceAmount, Side referenceSide, double durationSeconds, long durationTicks, Map<CoreModelRecipe.Stack, Double> requiredInputs, Map<CoreModelRecipe.Stack, Double> producedOutputs, Map<CoreModelRecipe.Stack, Double> voidedOutputs, double totalEnergyEU, double totalEnergyFE, double totalEnergySU, CoreModelTypes.Voltage highestVoltageTier, int totalMachineCount) {
            public static Result empty() { return empty(null, null, 0.0, Side.INPUT, 0.0); }
            static Result empty(CoreSolverSummary.Balance s, CoreModelRecipe.Stack ref, double amount, Side refSide, double seconds) { return new Result(ref, amount, refSide, seconds, Double.isInfinite(seconds) ? Long.MAX_VALUE : 0L, Map.of(), Map.of(), Map.of(), 0.0, 0.0, 0.0, tier(s), s != null ? s.totalMachineCount() : 0); }
            public boolean isInfinite() { return Double.isInfinite(durationSeconds) || Double.isNaN(durationSeconds); }
            public boolean hasVoidedOutputs() { return !voidedOutputs.isEmpty(); }
        }
    }
}
