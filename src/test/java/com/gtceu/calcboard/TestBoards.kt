package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import net.minecraft.resources.ResourceLocation
/** Short ways to build test boards: stacks named after their id, and machines wired with addInput / addOutput. */
fun rl(id: String) = ResourceLocation.tryParse(id)!!
fun item(id: String, amount: Double, chance: Double = 1.0) = Stack.item(rl(id), id.substringAfter(':'), amount, chance)
fun fluid(id: String, amount: Double, chance: Double = 1.0) = Stack.fluid(rl(id), id.substringAfter(':'), amount, chance)

fun CoreModelGraph.machine(name: String, ticks: Double, ins: List<Stack> = listOf(), outs: List<Stack> = listOf(), count: Double = 1.0, tier: Voltage = Voltage.LV): CoreModelNode {
    val n = CoreModelNode.create(name, ticks, 30.0, tier)
    ins.forEach { n.addInput(it) }
    outs.forEach { n.addOutput(it) }
    n.machineCount = count
    addNode(n)
    return n
}

fun CoreModelGraph.named(part: String) = nodes.first { it.name!!.contains(part) }
