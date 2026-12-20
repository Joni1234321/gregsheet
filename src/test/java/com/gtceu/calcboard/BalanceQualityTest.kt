package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreSolverBalance.Counts
import com.gtceu.calcboard.core.CoreUtil.fmt
import java.nio.file.*
import net.minecraft.nbt.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/**
 * After an exact Balance on every recorded and generated board: how many machines still get less than they need, and how many outputs make more
 * than is taken (details in build/balance-quality.txt). The old solver left 172 machines short and 83 boards over-making, the first rewrite 144 and 70;
 * since Balance runs on the board's own flow rules it is 103 and 71 (one board voids more because a wire's priority is now honoured). This must not get worse.
 */
@ExtendWith(TestMinecraftBootstrap::class)
class BalanceQualityTest {
    @Test
    fun balanceLeavesNoMoreMachinesShort() {
        val boards = LinkedHashMap<String, () -> CoreModelGraph>()
        for (file in Files.list(Paths.get("src/test/resources/boards")).use { it.sorted().toList() }) {
            val root = try { Files.newInputStream(file).use { NbtIo.readCompressed(it) } } catch (e: Exception) { continue }
            val graphs = ArrayList<CompoundTag>()
            find(root, graphs)
            graphs.forEachIndexed { i, t -> boards["${file.fileName}#$i"] = { CoreModelGraph.deserializeNBT(t.copy()) } }
        }
        for (seed in 0 until 120) boards["random$seed"] = { SolverSnapshotTest.randomBoard(seed, if (seed % 3 == 0) Toggle.ON else Toggle.OFF) }
        var starvedBoards = 0
        var starvedMachines = 0
        var wastefulBoards = 0
        val out = StringBuilder()
        for ((name, make) in boards) {
            val g = make()
            if (g.nodes.isEmpty()) continue
            g.balanceFromAnchor(g.findBaseNode() ?: g.nodes[0], Counts.FRACTIONAL)
            g.computeSummary()
            var starved = 0
            var wasteful = 0
            val which = StringBuilder()
            for ((i, n) in g.nodes.withIndex()) {
                if (n.isJunction) continue
                if (n.efficiency < 0.999) {
                    starved++
                    which.append(" short:n").append(i).append('@').append(fmt("%.3f", n.efficiency))
                }
                for (o in n.outputs.indices) {
                    val st = g.getOutputPortStats(n, o)
                    if (st.wiring == Wiring.WIRED && st.connectedRate < st.requiredOrProducedRate * 0.99 - 1e-4) {
                        wasteful++
                        which.append(" over:n").append(i).append('.').append(o)
                    }
                }
            }
            if (starved > 0) starvedBoards++
            if (wasteful > 0) wastefulBoards++
            starvedMachines += starved
            out.append(name).append(" starved ").append(starved).append(" overmaking ").append(wasteful).append(which).append('\n')
        }
        out.insert(0, "boards with a starved machine $starvedBoards, starved machines $starvedMachines, boards with an output made but not taken $wastefulBoards\n")
        Files.createDirectories(Paths.get("build"))
        Files.writeString(Paths.get("build/balance-quality.txt"), out.toString())
        assertTrue(starvedMachines <= 103 && wastefulBoards <= 71, "Balance got worse: " + out.substring(0, out.indexOf("\n")))
    }

    fun find(tag: Tag?, out: MutableList<CompoundTag>) {
        if (tag is CompoundTag) {
            if (tag.contains("nodes", Tag.TAG_LIST.toInt()) && tag.contains("connections", Tag.TAG_LIST.toInt())) out.add(tag)
            for (k in tag.allKeys.sorted()) find(tag.get(k), out)
        }
        else if (tag is ListTag) { for (t in tag) find(t, out) }
    }
}
