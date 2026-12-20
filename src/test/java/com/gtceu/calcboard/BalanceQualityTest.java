package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreSolverBalance.Counts;
import com.gtceu.calcboard.core.CoreSolver.Wiring;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * After an exact Balance on every recorded and generated board: how many machines still get less than they need, and how many outputs make more
 * than is taken (details in build/balance-quality.txt). The old solver left 172 machines short and 83 boards over-making, the first rewrite 144 and 70;
 * since Balance runs on the board's own flow rules it is 103 and 71 (one board voids more because a wire's priority is now honoured). This must not get worse.
 */
@ExtendWith(TestMinecraftBootstrap.class)
public class BalanceQualityTest {
    @Test
    void balanceLeavesNoMoreMachinesShort() throws Exception {
        Map<String, Supplier<CoreModelGraph>> boards = new LinkedHashMap<>();
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> dir = Files.newDirectoryStream(Paths.get("src/test/resources/boards"))) { dir.forEach(files::add); }
        Collections.sort(files);
        for (Path file : files) {
            CompoundTag root;
            try (InputStream in = Files.newInputStream(file)) { root = NbtIo.readCompressed(in); } catch (IOException e) { continue; }
            List<CompoundTag> graphs = new ArrayList<>();
            find(root, graphs);
            for (int i = 0; i < graphs.size(); i++) {
                CompoundTag t = graphs.get(i);
                boards.put(file.getFileName() + "#" + i, () -> CoreModelGraph.deserializeNBT(t.copy()));
            }
        }
        java.lang.reflect.Method random = SolverSnapshotTest.class.getDeclaredMethod("randomBoard", int.class, boolean.class);
        random.setAccessible(true);
        for (int seed = 0; seed < 120; seed++) {
            int s = seed;
            boards.put("random" + seed, () -> {
                try { return (CoreModelGraph) random.invoke(null, s, s % 3 == 0); } catch (Exception e) { throw new RuntimeException(e); }
            });
        }
        int starvedBoards = 0, starvedMachines = 0, wastefulBoards = 0;
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Supplier<CoreModelGraph>> b : boards.entrySet()) {
            CoreModelGraph g = b.getValue().get();
            if (g.getNodes().isEmpty()) continue;
            CoreModelNode anchor = g.findBaseNode() != null ? g.findBaseNode() : g.getNodes().get(0);
            g.balanceFromAnchor(anchor, Counts.FRACTIONAL);
            g.computeSummary();
            int starved = 0, wasteful = 0;
            StringBuilder which = new StringBuilder();
            for (CoreModelNode n : g.getNodes()) {
                if (n.isJunction()) continue;
                int i = g.getNodes().indexOf(n);
                if (n.getEfficiency() < 0.999) { starved++; which.append(" short:n").append(i).append('@').append(String.format(java.util.Locale.ROOT, "%.3f", n.getEfficiency())); }
                for (int o = 0; o < n.outputs.size(); o++) {
                    CoreSolver.PortFlowStats st = g.getOutputPortStats(n, o);
                    if (st.wiring() == Wiring.WIRED && st.connectedRate() < st.requiredOrProducedRate() * 0.99 - 1e-4) { wasteful++; which.append(" over:n").append(i).append('.').append(o); }
                }
            }
            if (starved > 0) starvedBoards++;
            if (wasteful > 0) wastefulBoards++;
            starvedMachines += starved;
            out.append(b.getKey()).append(" starved ").append(starved).append(" overmaking ").append(wasteful).append(which).append('\n');
        }
        out.insert(0, "boards with a starved machine " + starvedBoards + ", starved machines " + starvedMachines + ", boards with an output made but not taken " + wastefulBoards + "\n");
        Files.createDirectories(Paths.get("build"));
        Files.writeString(Paths.get("build/balance-quality.txt"), out.toString(), StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(starvedMachines <= 103 && wastefulBoards <= 71, "Balance got worse: " + out.substring(0, out.indexOf("\n")));
    }
    private static void find(Tag tag, List<CompoundTag> out) {
        if (tag instanceof CompoundTag c) {
            if (c.contains("nodes", Tag.TAG_LIST) && c.contains("connections", Tag.TAG_LIST)) out.add(c);
            for (String k : new TreeSet<>(c.getAllKeys())) find(c.get(k), out);
        }
        else if (tag instanceof ListTag l) { for (Tag t : l) find(t, out); }
    }
}
