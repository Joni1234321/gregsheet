package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/** Undo puts a node's saved data back in place: machine settings, picked alternatives, recipe slots and their wires. */
@ExtendWith(TestMinecraftBootstrap::class)
class UndoRestoreTest {
    val IRON = ResourceLocation.tryParse("minecraft:iron_ingot")
    val WROUGHT = ResourceLocation.tryParse("gtceu:wrought_iron_ingot")
    val COAL = ResourceLocation.tryParse("minecraft:coal")

    @Test
    fun machineSwitchUndoKeepsCustomParallelAndAlternative() {
        val graph = CoreModelGraph()
        val node = CoreModelNode.create(ResourceLocation.tryParse("gtceu:electric_blast_furnace"), "EBF", 400.0, 120.0, CoreModelTypes.Voltage.MV)
        val input = CoreModelRecipe.Stack.item(IRON, "Iron", 1.0)
        input.setAlternatives(listOf(IRON, WROUGHT))
        node.addInput(input)
        graph.addNode(node)
        node.setMultiblock(Build.MULTIBLOCK)
        node.targetTier = CoreModelTypes.Voltage.HV
        node.customParallel = 16
        node.syncProjectedPorts()
        node.inputs[0].selectAlternative(WROUGHT)
        val before = CoreHistory.SetNodes.save(listOf(node))
        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, ResourceLocation.tryParse("gtceu:lv_cutter"))
        node.customParallel = 0
        node.targetTier = CoreModelTypes.Voltage.LV
        val step = CoreHistory.SetNodes.since(graph, before, null, "Switch")
        node.setPos(50.0, 70.0)
        step.undo(graph)
        assertEquals("gtceu:electric_blast_furnace", node.machineIcon.toString())
        assertTrue(node.isMultiblock)
        assertEquals(16, node.customParallel)
        assertEquals(CoreModelTypes.Voltage.HV, node.targetTier)
        assertEquals(WROUGHT, node.inputs[0].id)
        assertEquals(50.0, node.posX)
        assertSame(node, graph.findNodeById(node.id))
        step.redo(graph)
        assertEquals("gtceu:lv_cutter", node.machineIcon.toString())
        assertEquals(0, node.customParallel)
    }

    @Test
    fun recipeSwitchUndoPutsSlotsAndWiresBack() {
        val graph = CoreModelGraph()
        val source = CoreModelNode.create("Source", 20.0, 0.0, CoreModelTypes.Voltage.LV)
        source.addOutput(CoreModelRecipe.Stack.item(IRON, "Iron", 1.0))
        val user = CoreModelNode.create("User", 20.0, 30.0, CoreModelTypes.Voltage.LV)
        user.addInput(CoreModelRecipe.Stack.item(COAL, "Coal", 1.0))
        user.addInput(CoreModelRecipe.Stack.item(IRON, "Iron", 1.0))
        graph.addNode(source)
        graph.addNode(user)
        graph.addConnection(source.id, 0, user.id, 1)
        val wiresBefore = graph.connections.toList()
        val other = CoreModelNode.create("Other", 40.0, 30.0, CoreModelTypes.Voltage.LV)
        other.addInput(CoreModelRecipe.Stack.item(IRON, "Iron", 2.0))
        val step = graph.switchNodeRecipe(user, other)
        assertEquals(1, user.inputs.size)
        assertEquals(0, graph.connections[0].inputIndex)
        step.undo(graph)
        assertEquals(listOf(COAL, IRON), user.inputs.map { it.id })
        assertEquals(20.0, user.baseDurationTicks)
        assertEquals(wiresBefore, graph.connections)
        step.redo(graph)
        assertEquals(1, user.inputs.size)
        assertEquals(0, graph.connections[0].inputIndex)
    }
}
