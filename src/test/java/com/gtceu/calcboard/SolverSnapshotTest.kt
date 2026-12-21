package com.gtceu.calcboard
import com.gtceu.calcboard.core.CoreUtil.toggle
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreSolverBalance.Counts
import java.nio.file.*
import java.util.Locale
import java.util.Random
import java.util.TreeMap
import net.minecraft.nbt.*
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/**
 * Records every number the rate math gives on the user's saved boards and on generated boards, and compares it with
 * src/test/resources/solver-golden. A missing golden file is written from the current code; delete the folder to re-record.
 * Differences are written to build/solver-diff.txt.
 */
@ExtendWith(TestMinecraftBootstrap::class)
class SolverSnapshotTest {
    @Test
    fun numbersMatchTheRecording() {
        val boards = LinkedHashMap<String, () -> CoreModelGraph>()
        val seen = HashSet<String>()
        for (file in Files.list(Paths.get("src/test/resources/boards")).use { it.sorted().toList() }) {
            val root = try { Files.newInputStream(file).use { NbtIo.readCompressed(it) } } catch (notNbt: Exception) { continue }
            val graphs = ArrayList<CompoundTag>()
            findGraphs(root, graphs)
            graphs.forEachIndexed { i, tag -> if (seen.add(tag.toString())) boards["${file.fileName}#$i"] = { CoreModelGraph.deserializeNBT(tag.copy()) } }
        }
        for (seed in 0 until 120) boards["random$seed"] = { randomBoard(seed, toggle(seed % 3 == 0)) }
        val golden = Paths.get("src/test/resources/solver-golden")
        val actualDir = Files.createDirectories(Paths.get("build/solver-actual"))
        Files.createDirectories(golden)
        val diff = StringBuilder()
        var changedBoards = 0
        for ((name, make) in boards) {
            val actual = record(make)
            val file = golden.resolve(name.replace(Regex("[^A-Za-z0-9#._-]"), "_") + ".txt")
            Files.writeString(actualDir.resolve(file.fileName), actual)
            Files.writeString(actualDir.resolve("${file.fileName}.board"), describe(make()))
            if (!Files.exists(file)) {
                Files.writeString(file, actual)
                continue
            }
            val want = Files.readAllLines(file)
            val got = actual.split("\n").dropLastWhile { it.isEmpty() }
            if (want == got) continue
            changedBoards++
            diff.append("== ").append(name).append('\n')
            var shown = 0
            var i = 0
            while (i < maxOf(want.size, got.size) && shown < 40) {
                val w = want.getOrElse(i) { "<none>" }
                val g = got.getOrElse(i) { "<none>" }
                i++
                if (w == g) continue
                diff.append("  was ").append(w).append("\n  now ").append(g).append('\n')
                shown++
            }
        }
        Files.createDirectories(Paths.get("build"))
        Files.writeString(Paths.get("build/solver-diff.txt"), diff.toString())
        assertEquals(0, changedBoards, "$changedBoards of ${boards.size} boards changed, see build/solver-diff.txt")
    }

    companion object {
        val ITEMS = listOf("test:a", "test:b", "test:c", "test:d", "test:e", "test:f")

        fun findGraphs(tag: Tag?, out: MutableList<CompoundTag>) {
            if (tag is CompoundTag) {
                if (tag.contains("nodes", Tag.TAG_LIST.toInt()) && tag.contains("connections", Tag.TAG_LIST.toInt())) out.add(tag)
                for (key in tag.allKeys.sorted()) findGraphs(tag.get(key), out)
            }
            else if (tag is ListTag) { for (t in tag) findGraphs(t, out) }
        }

        /** Everything the math says about one board: flows as loaded, then after each kind of Balance. */
        fun record(board: () -> CoreModelGraph): String {
            val out = StringBuilder()
            writeFlows(board(), out)
            for (mode in listOf("whole", "exact", "noWaste")) {
                val b = board()
                val nodes = b.nodes
                if (nodes.isEmpty()) continue
                val anchor = b.findBaseNode() ?: nodes[0]
                val r = when (mode) {
                    "whole" -> b.balanceFromAnchor(anchor, Counts.WHOLE)
                    "exact" -> b.balanceFromAnchor(anchor, Counts.FRACTIONAL)
                    else -> b.balanceHarmonized(anchor)
                }
                out.append("balance ").append(mode).append(" anchor n").append(nodes.indexOf(anchor)).append(" divergent ").append(r.hasDivergence()).append('\n')
                for (i in nodes.indices) out.append("  n").append(i).append(" count ").append(num(nodes[i].machineCount)).append('\n')
                val s = b.computeSummary()
                out.append("  in ").append(stacks(s.rawInputs)).append("\n  out ").append(stacks(s.netOutputs)).append('\n')
            }
            return out.toString()
        }

        fun writeFlows(g: CoreModelGraph, out: StringBuilder) {
            val nodes = g.nodes
            val s = g.computeSummary()
            out.append("power ").append(num(s.totalEUt)).append(' ').append(num(s.peakEUt)).append(' ').append(num(s.totalSU)).append(' ').append(num(s.totalFE)).append(" tier ").append(s.highestVoltageTier).append(" machines ").append(s.totalMachineCount).append(' ').append(TreeMap(s.machineBreakdown)).append('\n')
            out.append("rawInputs ").append(stacks(s.rawInputs)).append("\nnetOutputs ").append(stacks(s.netOutputs)).append("\nbalanced ").append(stacks(s.fullyBalanced)).append("\nproduced ").append(stacks(s.totalProduction)).append("\nconsumed ").append(stacks(s.totalConsumption)).append("\nvoided ").append(stacks(s.voidedOutputs)).append('\n')
            for ((i, n) in nodes.withIndex()) {
                out.append("n").append(i).append(if (n.isJunction) " junction" else " machine").append(" eff ").append(num(n.efficiency)).append(" count ").append(num(n.machineCount)).append('\n')
                for (p in 0 until if (n.isJunction) 1 else n.inputs.size) out.append("  in").append(p).append(' ').append(stats(g.getInputPortStats(n, p))).append(" batch ").append(stats(g.getBatchInputPortStats(n, p))).append('\n')
                for (p in 0 until if (n.isJunction) 1 else n.outputs.size) out.append("  out").append(p).append(' ').append(stats(g.getOutputPortStats(n, p))).append(" batch ").append(stats(g.getBatchOutputPortStats(n, p))).append('\n')
            }
            for (e in g.connections) out.append("wire n").append(nodes.indexOf(g.findNodeById(e.fromNodeId))).append('.').append(e.outputIndex).append(" -> n").append(nodes.indexOf(g.findNodeById(e.toNodeId))).append('.').append(e.inputIndex).append(" flow ").append(num(CoreSolver.edgeFlow(g, e))).append('\n')
        }

        /** The board itself, to read a difference against. */
        fun describe(g: CoreModelGraph): String {
            val out = StringBuilder()
            val nodes = g.nodes
            for ((i, n) in nodes.withIndex()) {
                out.append("n").append(i).append(' ').append(n.name).append(if (n.anchoring == Anchoring.ANCHOR) " ANCHOR" else "").append(" count ").append(num(n.machineCount))
                if (n.isJunction) out.append(" junction ").append(n.supplyMode).append(' ').append(n.junctionSplitMode).append(" supply ").append(num(n.externalSupplyRate)).append(" drain ").append(num(n.externalDrainRate))
                out.append('\n')
                for (p in n.inputs.indices) out.append("  in").append(p).append(' ').append(n.inputs[p].id).append(" x").append(num(n.inputs[p].amount)).append(" rate ").append(num(n.getInputSlotRate(p, RateBasis.NOMINAL))).append('\n')
                for (p in n.outputs.indices) out.append("  out").append(p).append(' ').append(n.outputs[p].id).append(" x").append(num(n.outputs[p].amount)).append(" rate ").append(num(n.getOutputSlotRate(p, RateBasis.NOMINAL))).append(if (n.portVisibility.isOutputPortVoided(p)) " VOIDED" else "").append('\n')
            }
            for (e in g.connections) {
                out.append("wire n").append(nodes.indexOf(g.findNodeById(e.fromNodeId))).append('.').append(e.outputIndex).append(" -> n").append(nodes.indexOf(g.findNodeById(e.toNodeId))).append('.').append(e.inputIndex)
                if (e.priority != 0) out.append(" priority ").append(e.priority)
                if (e.hasFixedLimit()) out.append(" limit ").append(num(e.fixedFlowLimit))
                out.append('\n')
            }
            return out.toString()
        }

        fun stats(st: CoreSolver.PortFlowStats) = num(st.requiredOrProducedRate) + " " + num(st.connectedRate) + " " + st.connectionCount + " " + num(st.effectiveRate) + (if (st.recirculating == Toggle.ON) " loop" else "") + (if (st.unfedDampedLoop == Toggle.ON) " unfed" else "")

        fun stacks(map: Map<CoreModelRecipe.Stack, Double>): String {
            val sorted = TreeMap<String, String>()
            map.forEach { (k, v) -> sorted.merge("${k.type}:${k.id}", num(v)) { a, b -> "$a+$b" } }
            return sorted.toString()
        }

        fun num(v: Double) = if (v.isNaN() || v.isInfinite()) v.toString() else if (Math.abs(v) < 1e-9) "0" else String.format(Locale.ROOT, "%.6g", v)

        /** A board of 3 to 9 machines and up to 2 junctions on 6 items; with loops allowed, wires may also go back to earlier machines. */
        fun randomBoard(seed: Int, loops: Toggle): CoreModelGraph {
            val r = Random(seed * 7919L + 13)
            val g = CoreModelGraph()
            val machines = ArrayList<CoreModelNode>()
            val count = 3 + r.nextInt(7)
            for (i in 0 until count) {
                val m = CoreModelNode.create(ResourceLocation.tryParse("test:m$i"), "M$i", (20 + r.nextInt(380)).toDouble(), 30.0, CoreModelTypes.Voltage.LV)
                val ins = if (i == 0) 0 else 1 + r.nextInt(2)
                val outs = 1 + r.nextInt(2)
                repeat(ins) { m.addInput(stack(r)) }
                repeat(outs) { m.addOutput(stack(r)) }
                m.machineCount = doubleArrayOf(1.0, 2.0, 0.5, 3.0)[r.nextInt(4)]
                g.addNode(m)
                machines.add(m)
            }
            for (i in 0 until count) {
                val c = machines[i]
                for (input in c.inputs.indices) {
                    for (j in 0 until count) {
                        if (j == i || (loops == Toggle.OFF && j > i) || r.nextInt(3) == 0) continue
                        val p = machines[j]
                        for (out in p.outputs.indices) {
                            if (p.outputs[out].id != c.inputs[input].id) continue
                            val priority = if (r.nextInt(5) == 0) 1 + r.nextInt(2) else 0
                            val limit = if (r.nextInt(8) == 0) (1 + r.nextInt(10)).toDouble() else 0.0
                            if (r.nextInt(4) == 0) {
                                val jn = junction(g, r, p.outputs[out])
                                g.addConnection(p.id, out, jn.id, 0, 0.0, 0)
                                g.addConnection(jn.id, 0, c.id, input, limit, priority)
                            }
                            else { g.addConnection(p.id, out, c.id, input, limit, priority) }
                        }
                    }
                }
            }
            for (m in machines) {
                for (out in m.outputs.indices) {
                    if (r.nextInt(6) == 0) m.setOutputPortVoided(out, Toggle.ON)
                    if (r.nextInt(8) == 0) {
                        val sink = junction(g, r, m.outputs[out])
                        sink.supplyMode = Supply.VOID_SINK
                        g.addConnection(m.id, out, sink.id, 0, 0.0, 0)
                    }
                }
                for (input in m.inputs.indices) {
                    if (r.nextInt(5) != 0) continue
                    val src = junction(g, r, m.inputs[input])
                    g.addConnection(src.id, 0, m.id, input, 0.0, 0)
                }
            }
            if (r.nextBoolean()) machines[r.nextInt(count)].anchoring = Anchoring.ANCHOR
            return g
        }

        fun junction(g: CoreModelGraph, r: Random, stack: CoreModelRecipe.Stack): CoreModelNode {
            val j = CoreModelNode.createJunction(0.0, 0.0)
            j.bindJunctionIngredient(stack.copy())
            val modes = listOf(Supply.NONE, Supply.NONE, Supply.NONE, Supply.FIXED_RATE, Supply.INFINITE, Supply.FIXED_DRAIN)
            j.supplyMode = modes[r.nextInt(modes.size)]
            if (j.supplyMode == Supply.FIXED_RATE) j.externalSupplyRate = 0.5 + r.nextInt(20)
            if (j.supplyMode == Supply.FIXED_DRAIN) j.externalDrainRate = 0.5 + r.nextInt(5)
            j.junctionSplitMode = CoreModelTypes.SplitMode.entries[r.nextInt(3)]
            g.addNode(j)
            return j
        }

        fun stack(r: Random): CoreModelRecipe.Stack {
            val id = ITEMS[r.nextInt(ITEMS.size)]
            val chance = if (r.nextInt(6) == 0) 0.5 else 1.0
            return if (id.endsWith("e") || id.endsWith("f")) CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse(id), id, (100 * (1 + r.nextInt(10))).toDouble(), chance)
            else CoreModelRecipe.Stack.item(ResourceLocation.tryParse(id), id, (1 + r.nextInt(8)).toDouble(), chance)
        }
    }
}
