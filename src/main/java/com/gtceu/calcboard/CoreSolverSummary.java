package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelGraph.ConnectionEdge;
import java.util.*;
/** The Overview: what a board takes in and puts out, its power and machines; per-cycle slot amounts; time estimates; and the totals over many pages. */
public final class CoreSolverSummary {
    private CoreSolverSummary() {}
    private static final int MAX_MODULE_DEPTH = 16;
    public static CoreSolver.PortFlowStats getInputPortStats(CoreModelGraph graph, CoreModelNode node, int in) { return CoreSolver.flow(graph).inputStats(node, in); }
    public static CoreSolver.PortFlowStats getOutputPortStats(CoreModelGraph graph, CoreModelNode node, int out) { return CoreSolver.flow(graph).outputStats(node, out); }
    /** Works out every machine's speed again, then sums up the board. */
    public static Balance computeSummary(CoreModelGraph graph) { return computeSummary(graph, true); }
    /** Sums up with the speeds the machines already have, for a selection or a module page that must not slow its machines on its own. */
    public static Balance computeSummaryPreservingEfficiencies(CoreModelGraph graph) { return computeSummary(graph, false); }
    public static Balance computeSubsetSummary(CoreModelGraph graph, Set<String> ids) {
        if (ids == null || ids.isEmpty() || ids.size() == graph.getNodes().size()) return computeSummaryPreservingEfficiencies(graph);
        CoreModelGraph sub = new CoreModelGraph();
        for (CoreModelNode n : graph.getNodes()) if (ids.contains(n.id)) sub.addNode(n);
        if (sub.getNodes().isEmpty()) return computeSummaryPreservingEfficiencies(graph);
        for (ConnectionEdge e : graph.getConnections()) if (ids.contains(e.fromNodeId()) && ids.contains(e.toNodeId())) sub.addConnection(e);
        return computeSummaryPreservingEfficiencies(sub);
    }
    public static Balance computeSummary(CoreModelGraph graph, boolean recomputeEfficiencies) {
        Balance summary = sum(graph, recomputeEfficiencies, 0, Collections.newSetFromMap(new IdentityHashMap<>()));
        if (graph != null) {
            if (recomputeEfficiencies) graph.setCachedSummary(summary);
            graph.captureSnapshot();
        }
        return summary;
    }
    private static Balance sum(CoreModelGraph graph, boolean solve, int depth, Set<CoreModelGraph> visited) {
        if (graph == null || depth > MAX_MODULE_DEPTH || !visited.add(graph)) return Balance.EMPTY;
        if (solve) CoreSolver.solve(graph);
        Totals t = new Totals();
        Set<String> shared = new HashSet<>();
        for (List<CoreModelNode> group : graph.sharedGroups().values()) {
            for (CoreModelNode n : group) shared.add(n.id);
            t.machines(group.get(0).getMachineDisplayName(), CoreModelGraph.machinesToBuild(graph.sharedBusy(group)));
        }
        Map<CoreModelRecipe.Stack, Double> made = new HashMap<>(), used = new HashMap<>(), voided = new HashMap<>();
        for (CoreModelNode n : graph.getNodes()) {
            if (n.isJunction()) {
                addJunction(graph, n, made, used, voided);
                continue;
            }
            if (!n.isCompoundNode() || n.isCompoundMaster()) {
                int count = (int) Math.max(1, Math.ceil(n.getMachineCount() - 0.00001));
                if (!shared.contains(n.id)) {
                    if (!n.isModule()) t.machines(n.getMachineDisplayName(), count);
                    else if (n.getSubGraph() == null) t.machines(n.getMachineDisplayName(), Math.max(1, n.getContainedMachineCount()) * count);
                    else t.add(sum(n.getSubGraph(), false, depth + 1, visited), count);
                }
                t.fusion(n, count);
                t.power(n);
            }
            n.calculateEffectiveOutputRates(false).forEach((s, r) -> merge(made, s, r));
            n.calculateEffectiveInputRates(false).forEach((s, r) -> merge(used, s, r));
            for (int out = 0; out < n.outputs.size(); out++) {
                if (!n.portVisibility.isOutputPortVoided(out)) continue;
                double rest = n.calculateSingleMachineOutputRate(n.outputs.get(out)) * n.getMachineCount() * n.getEfficiency() - takenFrom(graph, n.id, out);
                if (rest > 0.0001) merge(voided, n.outputs.get(out), rest);
            }
        }
        Map<CoreModelRecipe.Stack, Double> raw = new LinkedHashMap<>(), net = new LinkedHashMap<>(), balanced = new LinkedHashMap<>(), voidedOut = new LinkedHashMap<>();
        Set<CoreModelRecipe.Stack> stacks = new LinkedHashSet<>(made.keySet());
        stacks.addAll(used.keySet());
        stacks.addAll(voided.keySet());
        for (CoreModelRecipe.Stack s : stacks) {
            double p = made.getOrDefault(s, 0.0), surplus = p - used.getOrDefault(s, 0.0), v = Math.min(Math.max(0.0, surplus), voided.getOrDefault(s, 0.0));
            if (v > 0.0001) voidedOut.put(s, v);
            double delta = surplus - v;
            if (Math.abs(delta) < 0.0001) balanced.put(s, p); else if (delta > 0) net.put(s, delta); else raw.put(s, -delta);
        }
        graph.captureSnapshot();
        return new Balance(t.usedEUt - t.madeEUt, t.madeSU - t.usedSU, t.madeFE - t.usedFE, t.tier, t.machineCount, t.breakdown, raw, net, balanced, made, used, voidedOut,
                t.fusionEU, t.fusionCounts, t.fusionStartEU, t.peakUsedEUt - t.peakMadeEUt);
    }
    /** What a producer slot's wires take, leaving out void sinks. */
    private static double takenFrom(CoreModelGraph graph, String id, int out) {
        double taken = 0;
        for (ConnectionEdge e : graph.getConnections()) {
            if (!e.fromNodeId().equals(id) || e.outputIndex() != out) continue;
            CoreModelNode c = graph.findNodeById(e.toNodeId());
            if (c != null && !c.isVoidSink()) taken += CoreSolver.demand(graph, c, e.inputIndex());
        }
        return taken;
    }
    private static void addJunction(CoreModelGraph graph, CoreModelNode n, Map<CoreModelRecipe.Stack, Double> made, Map<CoreModelRecipe.Stack, Double> used, Map<CoreModelRecipe.Stack, Double> voided) {
        CoreModelRecipe.Stack item = n.getRerouteIngredient();
        if (n.isVoidSink()) {
            for (ConnectionEdge e : graph.getConnections()) {
                if (!e.toNodeId().equals(n.id)) continue;
                CoreModelNode p = graph.findNodeById(e.fromNodeId());
                if (p == null || e.outputIndex() >= p.outputs.size()) continue;
                double rest = CoreSolver.output(graph, p, e.outputIndex()) - takenFrom(graph, p.id, e.outputIndex());
                if (rest > 0.0001) merge(voided, p.outputs.get(e.outputIndex()), rest);
            }
            return;
        }
        if (item == null) return;
        if (n.isInfiniteSupply()) {
            double asked = CoreSolver.portDemand(graph, n, 0, false);
            if (asked > 0.0) merge(made, item, asked);
        } else if (n.isExternalSupply() && n.getExternalSupplyRate() > 0.0) { merge(made, item, n.getExternalSupplyRate()); }
        if (n.isFixedDrain() && n.getExternalDrainRate() > 0.0) merge(used, item, n.getExternalDrainRate());
        if (n.getAllocatedExportRate() > 0.0) merge(used, item, n.getAllocatedExportRate());
    }
    private static void merge(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack stack, double rate) { if (stack != null) map.merge(stack, rate, Double::sum); }
    /** Running totals for one board: power by kind, machines by name, and fusion start-up energy. */
    private static final class Totals {
        double usedEUt, madeEUt, peakUsedEUt, peakMadeEUt, usedSU, madeSU, usedFE, madeFE;
        CoreModelTypes.Voltage tier = CoreModelTypes.Voltage.ULV;
        int machineCount;
        final Map<String, Integer> breakdown = new LinkedHashMap<>();
        long fusionEU;
        final Map<Integer, Integer> fusionCounts = new LinkedHashMap<>();
        final Map<Integer, Long> fusionStartEU = new LinkedHashMap<>();
        void machines(String name, int count) {
            machineCount += count;
            breakdown.merge(name, count, Integer::sum);
        }
        void power(CoreModelNode n) {
            double now = n.getEffectiveTotalEUt(), full = n.role.getTotalPower();
            boolean gen = n.isGenerator();
            if (n.getEnergyType() == null) return;
            switch (n.getEnergyType()) {
                case KINETIC_SU -> { if (gen) madeSU += now; else usedSU += now; }
                case ELECTRIC_FE -> {
                    if (gen) { madeFE += now; madeEUt += now / 4.0; peakMadeEUt += full / 4.0; } else { usedFE += now; usedEUt += now / 4.0; peakUsedEUt += full / 4.0; }
                }
                case ELECTRIC_EU -> {
                    if (gen) { madeEUt += now; peakMadeEUt += full; } else { usedEUt += now; peakUsedEUt += full; }
                    if (n.getTargetTier().ordinal() > tier.ordinal()) tier = n.getTargetTier();
                }
                default -> {}
            }
        }
        void fusion(CoreModelNode n, int count) {
            if (n.getEuToStart() <= 0 || !n.isFusion()) return;
            long eu = n.getEuToStart() * count;
            fusionEU += eu;
            fusionCounts.merge(n.getFusionTier(), count, Integer::sum);
            fusionStartEU.merge(n.getFusionTier(), eu, Long::sum);
        }
        /** A module page counts its machines, power and fusion once per module. */
        void add(Balance sub, int times) {
            machineCount += sub.totalMachineCount() * times;
            sub.machineBreakdown().forEach((k, v) -> breakdown.merge(k, v * times, Integer::sum));
            if (sub.totalSU() < 0) usedSU -= sub.totalSU() * times; else madeSU += sub.totalSU() * times;
            if (sub.totalFE() < 0) usedFE -= sub.totalFE() * times; else madeFE += sub.totalFE() * times;
            if (sub.highestVoltageTier().ordinal() > tier.ordinal()) tier = sub.highestVoltageTier();
            fusionEU += sub.totalFusionStartupEU() * times;
            sub.fusionTierCounts().forEach((k, v) -> fusionCounts.merge(k, v * times, Integer::sum));
            sub.fusionTierStartupEU().forEach((k, v) -> fusionStartEU.merge(k, v * times, Long::sum));
        }
    }
    /** Per-cycle slot amounts: what one run of the recipe needs or makes, and what its wires bring or take per run. */
    public static CoreSolver.PortFlowStats getBatchInputPortStats(CoreModelGraph graph, CoreModelNode node, int in) {
        if (node == null || in < 0 || (node.isJunction() ? in != 0 : in >= node.inputs.size())) return CoreSolver.PortFlowStats.NONE;
        double need = node.role.isOperational(null) ? batchNeed(graph, node, in, new HashSet<>()) : 0.0, got = 0;
        int count = 0;
        for (ConnectionEdge e : graph.getConnections()) {
            if (!e.toNodeId().equals(node.id) || e.inputIndex() != in) continue;
            CoreModelNode p = graph.findNodeById(e.fromNodeId());
            count++;
            double made = p.role.isOperational(null) ? batchMade(graph, p, e.outputIndex(), new HashSet<>()) : 0.0;
            if (made <= 0.00001) continue;
            double asked = batchAsked(graph, p, e.outputIndex());
            got += asked > 0.0001 ? made * need / asked : made / outs(graph, p.id, e.outputIndex());
        }
        return new CoreSolver.PortFlowStats(need, got, count, count > 0);
    }
    public static CoreSolver.PortFlowStats getBatchOutputPortStats(CoreModelGraph graph, CoreModelNode node, int out) {
        if (node == null || out < 0 || (node.isJunction() ? out != 0 : out >= node.outputs.size())) return CoreSolver.PortFlowStats.NONE;
        double made = node.role.isOperational(null) ? batchMade(graph, node, out, new HashSet<>()) : 0.0, taken = 0;
        int count = 0;
        for (ConnectionEdge e : graph.getConnections()) {
            if (!e.fromNodeId().equals(node.id) || e.outputIndex() != out) continue;
            CoreModelNode c = graph.findNodeById(e.toNodeId());
            if (c.isVoidSink()) continue;
            count++;
            double need = c.role.isOperational(null) ? batchNeed(graph, c, e.inputIndex(), new HashSet<>()) : 0.0;
            if (need <= 0.00001) continue;
            double into = batchInto(graph, c, e.inputIndex());
            taken += into > 0.0001 ? need * made / into : need / ins(graph, c.id, e.inputIndex());
        }
        return new CoreSolver.PortFlowStats(made, taken, count, count > 0);
    }
    private static double batchMade(CoreModelGraph graph, CoreModelNode p, int out, Set<String> visiting) {
        if (p == null || out < 0 || !visiting.add(p.id)) return 0.0;
        try {
            if (!p.isJunction()) return out < p.outputs.size() ? p.outputs.get(out).amount * p.outputs.get(out).chance : 0.0;
            boolean fed = false;
            double in = 0;
            for (ConnectionEdge e : graph.getConnections()) {
                if (!e.toNodeId().equals(p.id) || e.inputIndex() != 0) continue;
                fed = true;
                in += batchMade(graph, graph.findNodeById(e.fromNodeId()), e.outputIndex(), visiting);
            }
            if (p.isInfiniteSupply()) return batchAsked(graph, p, out);
            if (p.isExternalSupply() && p.getExternalSupplyRate() > 0.0) return in + p.getExternalSupplyRate();
            if (p.isFixedDrain() && p.getExternalDrainRate() > 0.0) return Math.max(0.0, in - p.getExternalDrainRate());
            return fed ? in : batchAsked(graph, p, out);
        } finally { visiting.remove(p.id); }
    }
    private static double batchNeed(CoreModelGraph graph, CoreModelNode c, int in, Set<String> visiting) {
        if (c == null || in < 0 || !visiting.add(c.id)) return 0.0;
        try {
            if (!c.isJunction()) return in < c.inputs.size() ? c.inputs.get(in).amount : 0.0;
            if (c.isVoidSink()) return batchInto(graph, c, in);
            double total = 0;
            for (ConnectionEdge e : graph.getConnections()) if (e.fromNodeId().equals(c.id) && e.outputIndex() == 0) total += batchNeed(graph, graph.findNodeById(e.toNodeId()), e.inputIndex(), visiting);
            return total;
        } finally { visiting.remove(c.id); }
    }
    private static double batchAsked(CoreModelGraph graph, CoreModelNode p, int out) {
        double total = 0;
        for (ConnectionEdge e : graph.getConnections()) {
            CoreModelNode c = graph.findNodeById(e.toNodeId());
            if (e.fromNodeId().equals(p.id) && e.outputIndex() == out && !c.isVoidSink()) total += batchNeed(graph, c, e.inputIndex(), new HashSet<>());
        }
        return total;
    }
    private static double batchInto(CoreModelGraph graph, CoreModelNode c, int in) {
        double total = 0;
        for (ConnectionEdge e : graph.getConnections()) if (e.toNodeId().equals(c.id) && e.inputIndex() == in) total += batchMade(graph, graph.findNodeById(e.fromNodeId()), e.outputIndex(), new HashSet<>());
        return total;
    }
    private static int outs(CoreModelGraph g, String id, int out) { return Math.max(1, (int) g.getConnections().stream().filter(e -> e.fromNodeId().equals(id) && e.outputIndex() == out).count()); }
    private static int ins(CoreModelGraph g, String id, int in) { return Math.max(1, (int) g.getConnections().stream().filter(e -> e.toNodeId().equals(id) && e.inputIndex() == in).count()); }
    public record Balance(double totalEUt, double totalSU, double totalFE, CoreModelTypes.Voltage highestVoltageTier, int totalMachineCount, Map<String, Integer> machineBreakdown,
                          Map<CoreModelRecipe.Stack, Double> rawInputs, Map<CoreModelRecipe.Stack, Double> netOutputs, Map<CoreModelRecipe.Stack, Double> fullyBalanced,
                          Map<CoreModelRecipe.Stack, Double> totalProduction, Map<CoreModelRecipe.Stack, Double> totalConsumption, Map<CoreModelRecipe.Stack, Double> voidedOutputs,
                          long totalFusionStartupEU, Map<Integer, Integer> fusionTierCounts, Map<Integer, Long> fusionTierStartupEU, double peakEUt) {
        public static final Balance EMPTY = new Balance(0, 0, 0, CoreModelTypes.Voltage.ULV, 0, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), 0L, Map.of(), Map.of(), 0);
        public boolean hasDeficits() { return !rawInputs.isEmpty(); }
        public boolean hasOutputs() { return !netOutputs.isEmpty(); }
        public boolean hasVoidedOutputs() { return !voidedOutputs.isEmpty(); }
        /** Items both made and used here, at the rate that never leaves: the smaller of the two. */
        public Map<CoreModelRecipe.Stack, Double> usedInside() {
            Map<CoreModelRecipe.Stack, Double> result = new LinkedHashMap<>();
            totalProduction.forEach((s, made) -> {
                double inside = Math.min(made, totalConsumption.getOrDefault(s, 0.0));
                if (inside > 0.0001) result.put(s, inside);
            });
            return result;
        }
    }
    /** Time estimates for a junction or slot: how long until a target amount has come in, or a stock has run out. */
    public static final class Eta {
        private Eta() {}
        /** What comes into a slot per second; infinite if a source behind it is infinite. */
        public static double calculateNetInflowRate(CoreModelGraph graph, CoreModelNode node, int in) {
            if (graph == null || node == null) return 0.0;
            if (node.isInfiniteSupply()) return Double.POSITIVE_INFINITY;
            double total = node.isJunction() && node.isExternalSupply() ? node.getExternalSupplyRate() : 0.0;
            for (ConnectionEdge e : graph.getConnections()) {
                if (!e.toNodeId().equals(node.id) || e.inputIndex() != in) continue;
                if (infiniteBehind(graph, graph.findNodeById(e.fromNodeId()), new HashSet<>())) return Double.POSITIVE_INFINITY;
                total += CoreSolver.edgeFlow(graph, e);
            }
            return total;
        }
        private static boolean infiniteBehind(CoreModelGraph graph, CoreModelNode p, Set<String> seen) {
            if (p == null || !seen.add(p.id) || !p.isJunction()) return false;
            if (p.isInfiniteSupply()) return true;
            for (ConnectionEdge e : graph.getConnections()) if (e.toNodeId().equals(p.id) && e.inputIndex() == 0 && infiniteBehind(graph, graph.findNodeById(e.fromNodeId()), seen)) return true;
            return false;
        }
        /** What leaves a node per second: its drain plus its wires. */
        public static double calculateNetOutflowRate(CoreModelGraph graph, CoreModelNode node) {
            if (graph == null || node == null) return 0.0;
            double total = node.isFixedDrain() ? node.getExternalDrainRate() : 0.0;
            for (ConnectionEdge e : graph.getConnections()) if (e.fromNodeId().equals(node.id)) total += CoreSolver.edgeFlow(graph, e);
            return total;
        }
        /** Seconds until the target amount has come in, in whole cycles of the slowest machine feeding it. */
        public static double calculateETA(CoreModelGraph graph, CoreModelNode node, double amount, double rate) { return wholeCycles(amount, rate, slowestCycle(graph, node, false)); }
        /** Seconds until a stock runs out, in whole cycles of the slowest machine using it. */
        public static double calculateDepletionTime(CoreModelGraph graph, CoreModelNode node, double amount, double rate) { return wholeCycles(amount, rate, slowestCycle(graph, node, true)); }
        private static double wholeCycles(double amount, double rate, double cycle) {
            if (amount <= 0.0) return 0.0;
            if (rate <= 1e-9) return Double.POSITIVE_INFINITY;
            if (cycle > 0.0001 && rate * cycle > 1e-9) return Math.ceil(amount / (rate * cycle) - 1e-7) * cycle;
            return amount / rate;
        }
        /** The longest recipe time among the nearest machines before (or after) a node, looking through junctions. */
        private static double slowestCycle(CoreModelGraph graph, CoreModelNode start, boolean after) {
            if (graph == null || start == null) return 0.0;
            double longest = 0;
            Set<String> seen = new HashSet<>(Set.of(start.id));
            Deque<String> todo = new ArrayDeque<>(List.of(start.id));
            while (!todo.isEmpty()) {
                String id = todo.poll();
                for (ConnectionEdge e : graph.getConnections()) {
                    if (!(after ? e.fromNodeId() : e.toNodeId()).equals(id)) continue;
                    CoreModelNode n = graph.findNodeById(after ? e.toNodeId() : e.fromNodeId());
                    if (n == null || !seen.add(n.id)) continue;
                    if (n.isJunction()) todo.add(n.id); else longest = Math.max(longest, n.role.getEffectiveDurationSeconds());
                }
            }
            return longest;
        }
        /** EU the machines before a node use while the target amount comes in. */
        public static double calculateTotalEnergyForBatch(CoreModelGraph graph, CoreModelNode node, double amount) {
            if (graph == null || node == null || amount <= 0.0) return 0.0;
            double seconds = calculateETA(graph, node, amount, calculateNetInflowRate(graph, node, 0));
            if (Double.isInfinite(seconds) || seconds <= 0.0) return 0.0;
            double eut = 0;
            Set<String> seen = new HashSet<>(Set.of(node.id));
            Deque<String> todo = new ArrayDeque<>(List.of(node.id));
            while (!todo.isEmpty()) {
                String id = todo.poll();
                for (ConnectionEdge e : graph.getConnections()) {
                    if (!e.toNodeId().equals(id) || !seen.add(e.fromNodeId())) continue;
                    CoreModelNode n = graph.findNodeById(e.fromNodeId());
                    todo.add(n.id);
                    if (!n.isJunction() && !n.isGenerator() && n.role.isOperational(graph)) eut += n.role.getTotalPower() * n.getEfficiency();
                }
            }
            return eut * 20.0 * seconds;
        }
    }
    /** Totals over many pages, and which page makes or uses each item. */
    public static final class Global {
        private Global() {}
        public static GlobalSummary compute(Collection<CoreStoragePages.Page> pages) {
            if (pages == null || pages.isEmpty()) return GlobalSummary.empty();
            double madeEUt = 0, usedEUt = 0;
            CoreModelTypes.Voltage tier = CoreModelTypes.Voltage.ULV;
            int machines = 0;
            Map<String, Integer> breakdown = new LinkedHashMap<>();
            Map<CoreModelRecipe.Stack, Double> made = new LinkedHashMap<>(), used = new LinkedHashMap<>();
            Map<CoreModelRecipe.Stack, List<GlobalSummary.PageContribution>> byItem = new LinkedHashMap<>();
            for (CoreStoragePages.Page page : pages) {
                if (page == null || page.graph == null || page.isModuleSubPage()) continue;
                CoreModelGraph graph = page.graph;
                Balance s = !graph.isSummaryDirty() ? graph.cachedSummary : computeSummary(graph);
                machines += s.totalMachineCount();
                s.machineBreakdown().forEach((k, v) -> breakdown.merge(k, v, Integer::sum));
                if (s.highestVoltageTier().ordinal() > tier.ordinal()) tier = s.highestVoltageTier();
                for (CoreModelNode n : graph.getNodes()) {
                    double eut = n.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE ? n.getEffectiveTotalEUt() / 4.0 : n.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU ? n.getEffectiveTotalEUt() : 0.0;
                    if (n.isGenerator()) madeEUt += eut; else usedEUt += eut;
                    if (n.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU && n.getTargetTier() != null && n.getTargetTier().ordinal() > tier.ordinal()) tier = n.getTargetTier();
                }
                List<CoreModelRecipe.Stack> stacks = new ArrayList<>();
                for (CoreModelRecipe.Stack st : s.totalProduction().keySet()) if (find(stacks, st) == null) stacks.add(st);
                for (CoreModelRecipe.Stack st : s.totalConsumption().keySet()) if (find(stacks, st) == null) stacks.add(st);
                for (CoreModelRecipe.Stack st : stacks) {
                    double p = rate(s.totalProduction(), st), c = rate(s.totalConsumption(), st);
                    if (p > 0.0001) add(made, st, p);
                    if (c > 0.0001) add(used, st, c);
                    if (p <= 0.0001 && c <= 0.0001) continue;
                    CoreModelRecipe.Stack key = find(byItem.keySet(), st);
                    byItem.computeIfAbsent(key != null ? key : st, k -> new ArrayList<>()).add(new GlobalSummary.PageContribution(page.id, page.name, p, c));
                }
            }
            Map<CoreModelRecipe.Stack, Double> raw = new LinkedHashMap<>(), net = new LinkedHashMap<>(), balanced = new LinkedHashMap<>();
            List<CoreModelRecipe.Stack> all = new ArrayList<>();
            for (CoreModelRecipe.Stack st : made.keySet()) if (find(all, st) == null) all.add(st);
            for (CoreModelRecipe.Stack st : used.keySet()) if (find(all, st) == null) all.add(st);
            for (CoreModelRecipe.Stack st : all) {
                double delta = rate(made, st) - rate(used, st);
                if (Math.abs(delta) < 0.0001) balanced.put(st, rate(made, st)); else if (delta > 0) net.put(st, delta); else raw.put(st, -delta);
            }
            return new GlobalSummary(new ArrayList<>(pages), madeEUt, usedEUt, usedEUt - madeEUt, tier, machines, breakdown, made, used, net, raw, balanced, byItem);
        }
        /** Items count as the same when either accepts the other (tags and alternatives). */
        static boolean same(CoreModelRecipe.Stack a, CoreModelRecipe.Stack b) { return a.equals(b) || a.matchesOrAlternative(b) || b.matchesOrAlternative(a); }
        private static CoreModelRecipe.Stack find(Collection<CoreModelRecipe.Stack> keys, CoreModelRecipe.Stack st) {
            for (CoreModelRecipe.Stack k : keys) if (same(k, st)) return k;
            return null;
        }
        private static void add(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack st, double r) {
            CoreModelRecipe.Stack key = find(map.keySet(), st);
            map.merge(key != null ? key : st, r, Double::sum);
        }
        private static double rate(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack st) {
            CoreModelRecipe.Stack key = find(map.keySet(), st);
            return key != null ? map.get(key) : 0.0;
        }
    }
    public record GlobalSummary(List<CoreStoragePages.Page> selectedPages, double totalGeneratedEUt, double totalConsumedEUt, double netEUt, CoreModelTypes.Voltage highestVoltageTier,
                                int totalMachineCount, Map<String, Integer> machineBreakdown, Map<CoreModelRecipe.Stack, Double> totalProduction, Map<CoreModelRecipe.Stack, Double> totalConsumption,
                                Map<CoreModelRecipe.Stack, Double> netOutputs, Map<CoreModelRecipe.Stack, Double> rawInputs, Map<CoreModelRecipe.Stack, Double> fullyBalanced,
                                Map<CoreModelRecipe.Stack, List<PageContribution>> itemContributions) {
        public record PageContribution(String pageId, String pageName, double producedRate, double consumedRate) {
            public double netRate() { return producedRate - consumedRate; }
            public boolean hasProduction() { return producedRate > 0.0001; }
            public boolean hasConsumption() { return consumedRate > 0.0001; }
        }
        public static GlobalSummary empty() { return new GlobalSummary(List.of(), 0.0, 0.0, 0.0, CoreModelTypes.Voltage.ULV, 0, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of()); }
        public boolean hasDeficits() { return !rawInputs.isEmpty(); }
        public boolean hasOutputs() { return !netOutputs.isEmpty(); }
        public boolean isPowerSurplus() { return totalGeneratedEUt >= totalConsumedEUt; }
        public boolean isPowerDeficit() { return totalConsumedEUt > totalGeneratedEUt; }
        public double getNetPower() { return totalGeneratedEUt - totalConsumedEUt; }
        public List<PageContribution> getContributionsFor(CoreModelRecipe.Stack stack) {
            if (stack == null) return List.of();
            for (Map.Entry<CoreModelRecipe.Stack, List<PageContribution>> e : itemContributions.entrySet()) if (Global.same(e.getKey(), stack)) return e.getValue();
            return List.of();
        }
    }
}
