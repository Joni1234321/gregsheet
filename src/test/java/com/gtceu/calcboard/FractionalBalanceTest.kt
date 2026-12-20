package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreSolverBalance.Counts
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** Exact Balance keeps fractions; whole-number Balance rounds each count up. */
class FractionalBalanceTest {
    fun id(path: String) = ResourceLocation.tryParse("gtceu:$path")

    fun machine(graph: CoreModelGraph, id: String, name: String, ticks: Double, tier: Voltage, input: Pair<String, Double>?, output: Pair<String, Double>?): CoreModelNode {
        val n = CoreModelNode.create(id(id), name, ticks, 30.0, tier)
        input?.let { n.inputs.add(CoreModelRecipe.Stack.item(id(it.first), it.first, it.second)) }
        output?.let { n.outputs.add(CoreModelRecipe.Stack.item(id(it.first), it.first, it.second)) }
        graph.addNode(n)
        return n
    }

    @Test
    fun fractionalBalanceExactDecimals() {
        val graph = CoreModelGraph()
        // A fast supplier (1 sheet a second) and a slow user (1 sheet every 12 seconds).
        val extractor = machine(graph, "extractor", "Extractor", 20.0, Voltage.LV, null, "aerogel_sheet" to 1.0)
        val reactor = machine(graph, "chemical_reactor", "Reactor", 240.0, Voltage.LV, "aerogel_sheet" to 1.0, null)
        reactor.anchoring = Anchoring.ANCHOR
        reactor.machineCount = 1.0
        graph.addConnection(extractor.id, 0, reactor.id, 0)
        CoreSolverBalance.balanceFromAnchor(graph, reactor, Counts.FRACTIONAL)
        assertEquals(1.0 / 12.0, extractor.machineCount, 0.005, "Extractor machine count must be ~0.0833 without integer ceil! Actual: " + extractor.machineCount)
        graph.balanceFromAnchor(reactor)
        assertEquals(1.0, extractor.machineCount, 0.001, "Whole-number Balance must round up to 1.0! Actual: " + extractor.machineCount)
    }

    @Test
    fun downstreamMachineCountGreaterThanOneCeilsInIntegerBalance() {
        val graph = CoreModelGraph()
        val electromagnet = CoreModelNode.create(id("electromagnet"), "Large Electromagnet", 20.0, 30.0, Voltage.LuV)
        electromagnet.anchoring = Anchoring.ANCHOR
        electromagnet.machineCount = 1.0
        electromagnet.outputs.add(CoreModelRecipe.Stack.item(id("dust_a"), "Dust A", 2.4))
        electromagnet.outputs.add(CoreModelRecipe.Stack.item(id("dust_b"), "Dust B", 1.2))
        graph.addNode(electromagnet)
        val centrifugal = machine(graph, "centrifugal", "Large Centrifugal Unit", 20.0, Voltage.ZPM, "dust_a" to 9.6, "dust_c" to 4.2667)
        val electrolysis = machine(graph, "electrolysis", "Large Electrolysis Chamber", 20.0, Voltage.ZPM, "dust_c" to 4.2667, "dust_d" to 2.1333)
        val ecrBottom = machine(graph, "ecr_bottom", "Extreme Chemical Reactor 1", 20.0, Voltage.ZPM, "dust_b" to 5.0, "dust_d" to 2.0)
        val ecrMid = machine(graph, "ecr_mid", "Extreme Chemical Reactor 2", 20.0, Voltage.ZPM, "dust_d" to 2.9804, "dust_e" to 4.4706)
        val ecrRight = machine(graph, "ecr_right", "Extreme Chemical Reactor 3", 20.0, Voltage.ZPM, "dust_e" to 4.6061, "dust_f" to 7.6757)
        val rotaryHearth = machine(graph, "rotary_hearth", "Rotary Hearth Furnace", 20.0, Voltage.UV, "dust_f" to 1.5445, "ingot_final" to 0.3089)
        graph.addConnection(electromagnet.id, 0, centrifugal.id, 0)
        graph.addConnection(centrifugal.id, 0, electrolysis.id, 0)
        graph.addConnection(electromagnet.id, 1, ecrBottom.id, 0)
        graph.addConnection(electrolysis.id, 0, ecrMid.id, 0)
        graph.addConnection(ecrBottom.id, 0, ecrMid.id, 0)
        graph.addConnection(ecrMid.id, 0, ecrRight.id, 0)
        graph.addConnection(ecrRight.id, 0, rotaryHearth.id, 0)
        CoreSolverBalance.balanceFromAnchor(graph, electromagnet, Counts.FRACTIONAL)
        assertEquals(0.25, centrifugal.machineCount, 0.01)
        assertEquals(0.25, electrolysis.machineCount, 0.01)
        assertEquals(0.24, ecrBottom.machineCount, 0.01)
        assertEquals(0.34, ecrMid.machineCount, 0.01)
        assertEquals(0.33, ecrRight.machineCount, 0.01)
        assertEquals(1.64, rotaryHearth.machineCount, 0.02)
        graph.balanceFromAnchor(electromagnet)
        for (n in listOf(electromagnet, centrifugal, electrolysis, ecrBottom, ecrMid, ecrRight)) assertEquals(1.0, n.machineCount, 0.001, n.name)
        assertEquals(2.0, rotaryHearth.machineCount, 0.001, "Downstream machine requiring 1.64 machines must be rounded up (CEIL) to 2.0, not floored to 1.0!")
    }
}
