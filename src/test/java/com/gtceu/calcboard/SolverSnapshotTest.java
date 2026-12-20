package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreSolverBalance.Counts;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelNode.Anchoring;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Records every number the rate math gives on the user's saved boards and on generated boards, and compares it with
 * src/test/resources/solver-golden. A missing golden file is written from the current code; delete the folder to re-record.
 * Differences are written to build/solver-diff.txt.
 */
@ExtendWith(TestMinecraftBootstrap.class)
public class SolverSnapshotTest {
    private static final Path GOLDEN = Paths.get("src/test/resources/solver-golden");
    private static final String[] ITEMS = {"test:a", "test:b", "test:c", "test:d", "test:e", "test:f"};

    @Test
    void numbersMatchTheRecording() throws IOException {
        Map<String, Supplier<CoreModelGraph>> boards = new LinkedHashMap<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(Paths.get("src/test/resources/boards"))) {
            List<Path> sorted = new ArrayList<>();
            files.forEach(sorted::add);
            Collections.sort(sorted);
            Set<String> seen = new HashSet<>();
            for (Path file : sorted) {
                CompoundTag root;
                try (InputStream in = Files.newInputStream(file)) { root = NbtIo.readCompressed(in); } catch (IOException notNbt) { continue; }
                List<CompoundTag> graphs = new ArrayList<>();
                findGraphs(root, graphs);
                for (int i = 0; i < graphs.size(); i++) {
                    CompoundTag tag = graphs.get(i);
                    if (!seen.add(tag.toString())) continue;
                    boards.put(file.getFileName() + "#" + i, () -> CoreModelGraph.deserializeNBT(tag.copy()));
                }
            }
        }
        for (int seed = 0; seed < 120; seed++) {
            int s = seed;
            boards.put("random" + seed, () -> randomBoard(s, s % 3 == 0));
        }
        Files.createDirectories(GOLDEN);
        StringBuilder diff = new StringBuilder();
        int changedBoards = 0;
        for (Map.Entry<String, Supplier<CoreModelGraph>> board : boards.entrySet()) {
            String actual = record(board.getValue());
            Path file = GOLDEN.resolve(board.getKey().replaceAll("[^A-Za-z0-9#._-]", "_") + ".txt");
            Files.createDirectories(Paths.get("build/solver-actual"));
            Files.writeString(Paths.get("build/solver-actual").resolve(file.getFileName()), actual, StandardCharsets.UTF_8);
            Files.writeString(Paths.get("build/solver-actual").resolve(file.getFileName() + ".board"), describe(board.getValue().get()), StandardCharsets.UTF_8);
            if (!Files.exists(file)) {
                Files.writeString(file, actual, StandardCharsets.UTF_8);
                continue;
            }
            List<String> want = Files.readAllLines(file, StandardCharsets.UTF_8);
            List<String> got = Arrays.asList(actual.split("\n"));
            if (want.equals(got)) continue;
            changedBoards++;
            diff.append("== ").append(board.getKey()).append('\n');
            int shown = 0;
            for (int i = 0; i < Math.max(want.size(), got.size()) && shown < 40; i++) {
                String w = i < want.size() ? want.get(i) : "<none>", g = i < got.size() ? got.get(i) : "<none>";
                if (w.equals(g)) continue;
                diff.append("  was ").append(w).append("\n  now ").append(g).append('\n');
                shown++;
            }
        }
        Files.createDirectories(Paths.get("build"));
        Files.writeString(Paths.get("build/solver-diff.txt"), diff.toString(), StandardCharsets.UTF_8);
        Assertions.assertEquals(0, changedBoards, changedBoards + " of " + boards.size() + " boards changed, see build/solver-diff.txt");
    }

    private static void findGraphs(Tag tag, List<CompoundTag> out) {
        if (tag instanceof CompoundTag c) {
            if (c.contains("nodes", Tag.TAG_LIST) && c.contains("connections", Tag.TAG_LIST)) out.add(c);
            for (String key : new TreeSet<>(c.getAllKeys())) findGraphs(c.get(key), out);
        }
        else if (tag instanceof ListTag list) { for (Tag t : list) findGraphs(t, out); }
    }

    /** Everything the math says about one board: flows as loaded, then after each kind of Balance. */
    private static String record(Supplier<CoreModelGraph> board) {
        StringBuilder out = new StringBuilder();
        CoreModelGraph g = board.get();
        writeFlows(g, out);
        for (String mode : new String[]{"whole", "exact", "noWaste"}) {
            CoreModelGraph b = board.get();
            List<CoreModelNode> nodes = b.getNodes();
            if (nodes.isEmpty()) continue;
            CoreModelNode anchor = b.findBaseNode() != null ? b.findBaseNode() : nodes.get(0);
            CoreSolverBalance.Result r = switch (mode) {
                case "whole" -> b.balanceFromAnchor(anchor, Counts.WHOLE);
                case "exact" -> b.balanceFromAnchor(anchor, Counts.FRACTIONAL);
                default -> b.balanceHarmonized(anchor);
            };
            out.append("balance ").append(mode).append(" anchor n").append(nodes.indexOf(anchor)).append(" divergent ").append(r.hasDivergence()).append('\n');
            for (int i = 0; i < nodes.size(); i++) out.append("  n").append(i).append(" count ").append(num(nodes.get(i).getMachineCount())).append('\n');
            CoreSolverSummary.Balance s = b.computeSummary();
            out.append("  in ").append(stacks(s.rawInputs())).append("\n  out ").append(stacks(s.netOutputs())).append('\n');
        }
        return out.toString();
    }

    private static void writeFlows(CoreModelGraph g, StringBuilder out) {
        List<CoreModelNode> nodes = g.getNodes();
        CoreSolverSummary.Balance s = g.computeSummary();
        out.append("power ").append(num(s.totalEUt())).append(' ').append(num(s.peakEUt())).append(' ').append(num(s.totalSU())).append(' ').append(num(s.totalFE()))
                .append(" tier ").append(s.highestVoltageTier()).append(" machines ").append(s.totalMachineCount()).append(' ').append(new TreeMap<>(s.machineBreakdown())).append('\n');
        out.append("rawInputs ").append(stacks(s.rawInputs())).append("\nnetOutputs ").append(stacks(s.netOutputs())).append("\nbalanced ").append(stacks(s.fullyBalanced()))
                .append("\nproduced ").append(stacks(s.totalProduction())).append("\nconsumed ").append(stacks(s.totalConsumption())).append("\nvoided ").append(stacks(s.voidedOutputs())).append('\n');
        for (int i = 0; i < nodes.size(); i++) {
            CoreModelNode n = nodes.get(i);
            out.append("n").append(i).append(n.isJunction() ? " junction" : " machine").append(" eff ").append(num(n.getEfficiency())).append(" count ").append(num(n.getMachineCount())).append('\n');
            int ins = n.isJunction() ? 1 : n.inputs.size(), outs = n.isJunction() ? 1 : n.outputs.size();
            for (int p = 0; p < ins; p++) out.append("  in").append(p).append(' ').append(stats(g.getInputPortStats(n, p))).append(" batch ").append(stats(g.getBatchInputPortStats(n, p))).append('\n');
            for (int p = 0; p < outs; p++) out.append("  out").append(p).append(' ').append(stats(g.getOutputPortStats(n, p))).append(" batch ").append(stats(g.getBatchOutputPortStats(n, p))).append('\n');
        }
        List<CoreModelGraph.ConnectionEdge> edges = g.getConnections();
        for (int i = 0; i < edges.size(); i++) {
            CoreModelGraph.ConnectionEdge e = edges.get(i);
            out.append("wire n").append(nodes.indexOf(g.findNodeById(e.fromNodeId()))).append('.').append(e.outputIndex()).append(" -> n").append(nodes.indexOf(g.findNodeById(e.toNodeId())))
                    .append('.').append(e.inputIndex()).append(" flow ").append(num(g.getEdgeFlow(e))).append('\n');
        }
    }

    /** The board itself, to read a difference against. */
    private static String describe(CoreModelGraph g) {
        StringBuilder out = new StringBuilder();
        List<CoreModelNode> nodes = g.getNodes();
        for (int i = 0; i < nodes.size(); i++) {
            CoreModelNode n = nodes.get(i);
            out.append("n").append(i).append(' ').append(n.name).append(n.anchoring == Anchoring.ANCHOR ? " ANCHOR" : "").append(" count ").append(num(n.getMachineCount()));
            if (n.isJunction()) out.append(" junction ").append(n.getSupplyMode()).append(' ').append(n.getJunctionSplitMode()).append(" supply ").append(num(n.getExternalSupplyRate())).append(" drain ").append(num(n.getExternalDrainRate()));
            out.append('\n');
            for (int p = 0; p < n.inputs.size(); p++) out.append("  in").append(p).append(' ').append(n.inputs.get(p).id).append(" x").append(num(n.inputs.get(p).amount)).append(" rate ").append(num(n.getInputSlotRate(p, RateBasis.NOMINAL))).append('\n');
            for (int p = 0; p < n.outputs.size(); p++) out.append("  out").append(p).append(' ').append(n.outputs.get(p).id).append(" x").append(num(n.outputs.get(p).amount)).append(" rate ").append(num(n.getOutputSlotRate(p, RateBasis.NOMINAL))).append(n.portVisibility.isOutputPortVoided(p) ? " VOIDED" : "").append('\n');
        }
        for (CoreModelGraph.ConnectionEdge e : g.getConnections()) {
            out.append("wire n").append(nodes.indexOf(g.findNodeById(e.fromNodeId()))).append('.').append(e.outputIndex()).append(" -> n").append(nodes.indexOf(g.findNodeById(e.toNodeId()))).append('.').append(e.inputIndex());
            if (e.priority() != 0) out.append(" priority ").append(e.priority());
            if (e.hasFixedLimit()) out.append(" limit ").append(num(e.fixedFlowLimit()));
            out.append('\n');
        }
        return out.toString();
    }
    private static String stats(CoreSolver.PortFlowStats st) {
        return num(st.requiredOrProducedRate()) + " " + num(st.connectedRate()) + " " + st.connectionCount() + " " + num(st.effectiveRate()) + (st.recirculating() == Toggle.ON ? " loop" : "")
                + (st.unfedDampedLoop() == Toggle.ON ? " unfed" : "");
    }

    private static String stacks(Map<CoreModelRecipe.Stack, Double> map) {
        TreeMap<String, String> sorted = new TreeMap<>();
        map.forEach((k, v) -> sorted.merge(k.type + ":" + k.id, num(v), (a, b) -> a + "+" + b));
        return sorted.toString();
    }

    private static String num(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return String.valueOf(v);
        if (Math.abs(v) < 1e-9) return "0";
        return String.format(Locale.ROOT, "%.6g", v);
    }

    /** A board of 3 to 9 machines and up to 2 junctions on 6 items; with loops allowed, wires may also go back to earlier machines. */
    private static CoreModelGraph randomBoard(int seed, boolean loops) {
        Random r = new Random(seed * 7919L + 13);
        CoreModelGraph g = new CoreModelGraph();
        List<CoreModelNode> machines = new ArrayList<>();
        int count = 3 + r.nextInt(7);
        for (int i = 0; i < count; i++) {
            CoreModelNode m = CoreModelNode.create(ResourceLocation.tryParse("test:m" + i), "M" + i, 20 + r.nextInt(380), 30, CoreModelTypes.Voltage.LV);
            int ins = i == 0 ? 0 : 1 + r.nextInt(2), outs = 1 + r.nextInt(2);
            for (int k = 0; k < ins; k++) m.addInput(stack(r));
            for (int k = 0; k < outs; k++) m.addOutput(stack(r));
            m.setMachineCount(new double[]{1, 2, 0.5, 3}[r.nextInt(4)]);
            g.addNode(m);
            machines.add(m);
        }
        for (int i = 0; i < count; i++) {
            CoreModelNode c = machines.get(i);
            for (int in = 0; in < c.inputs.size(); in++) {
                for (int j = 0; j < count; j++) {
                    if (j == i || (!loops && j > i) || r.nextInt(3) == 0) continue;
                    CoreModelNode p = machines.get(j);
                    for (int out = 0; out < p.outputs.size(); out++) {
                        if (!Objects.equals(p.outputs.get(out).id, c.inputs.get(in).id)) continue;
                        int priority = r.nextInt(5) == 0 ? 1 + r.nextInt(2) : 0;
                        double limit = r.nextInt(8) == 0 ? 1 + r.nextInt(10) : 0;
                        if (r.nextInt(4) == 0) {
                            CoreModelNode jn = junction(g, r, p.outputs.get(out));
                            g.addConnection(p.id, out, jn.id, 0, 0, 0);
                            g.addConnection(jn.id, 0, c.id, in, limit, priority);
                        }
                        else { g.addConnection(p.id, out, c.id, in, limit, priority); }
                    }
                }
            }
        }
        for (CoreModelNode m : machines) {
            for (int out = 0; out < m.outputs.size(); out++) {
                if (r.nextInt(6) == 0) m.setOutputPortVoided(out, Toggle.ON);
                if (r.nextInt(8) == 0) {
                    CoreModelNode sink = junction(g, r, m.outputs.get(out));
                    sink.setSupplyMode(CoreModelTypes.Supply.VOID_SINK);
                    g.addConnection(m.id, out, sink.id, 0, 0, 0);
                }
            }
            for (int in = 0; in < m.inputs.size(); in++) {
                if (r.nextInt(5) != 0) continue;
                CoreModelNode src = junction(g, r, m.inputs.get(in));
                g.addConnection(src.id, 0, m.id, in, 0, 0);
            }
        }
        if (r.nextBoolean()) machines.get(r.nextInt(count)).anchoring = Anchoring.ANCHOR;
        return g;
    }

    private static CoreModelNode junction(CoreModelGraph g, Random r, CoreModelRecipe.Stack stack) {
        CoreModelNode j = CoreModelNode.createJunction(0, 0);
        j.bindJunctionIngredient(stack.copy());
        CoreModelTypes.Supply[] modes = {CoreModelTypes.Supply.NONE, CoreModelTypes.Supply.NONE, CoreModelTypes.Supply.NONE, CoreModelTypes.Supply.FIXED_RATE,
                CoreModelTypes.Supply.INFINITE, CoreModelTypes.Supply.FIXED_DRAIN};
        j.setSupplyMode(modes[r.nextInt(modes.length)]);
        if (j.getSupplyMode() == CoreModelTypes.Supply.FIXED_RATE) j.setExternalSupplyRate(0.5 + r.nextInt(20));
        if (j.getSupplyMode() == CoreModelTypes.Supply.FIXED_DRAIN) j.setExternalDrainRate(0.5 + r.nextInt(5));
        j.setJunctionSplitMode(CoreModelTypes.SplitMode.values()[r.nextInt(3)]);
        g.addNode(j);
        return j;
    }

    private static CoreModelRecipe.Stack stack(Random r) {
        String id = ITEMS[r.nextInt(ITEMS.length)];
        double chance = r.nextInt(6) == 0 ? 0.5 : 1.0;
        return id.endsWith("e") || id.endsWith("f") ? CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse(id), id, 100 * (1 + r.nextInt(10)), chance)
                : CoreModelRecipe.Stack.item(ResourceLocation.tryParse(id), id, 1 + r.nextInt(8), chance);
    }
}
