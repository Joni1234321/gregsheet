package com.gregsheet
import com.gregsheet.core.*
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
        val node = CoreModelNode.create(ResourceLocation.tryParse("gtceu:electric_blast_furnace"), "EBF", 400.0, 120.0, Voltage.MV)
        val input = Stack.item(IRON, "Iron", 1.0)
        input.setAlternatives(listOf(IRON, WROUGHT))
        node.addInput(input)
        graph.addNode(node)
        node.setMultiblock(Build.MULTIBLOCK)
        node.targetTier = Voltage.HV
        node.customParallel = 16
        node.syncProjectedPorts()
        node.inputs[0].selectAlternative(WROUGHT)
        val before = CoreHistory.SetNodes.save(listOf(node))
        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, ResourceLocation.tryParse("gtceu:lv_cutter"))
        node.customParallel = 0
        node.targetTier = Voltage.LV
        val step = CoreHistory.SetNodes.since(graph, before, null, "Switch")
        node.setPos(50.0, 70.0)
        step.undo(graph)
        assertEquals("gtceu:electric_blast_furnace", node.machineIcon.toString())
        assertTrue(node.isMultiblock)
        assertEquals(16, node.customParallel)
        assertEquals(Voltage.HV, node.targetTier)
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
        val source = CoreModelNode.create("Source", 20.0, 0.0, Voltage.LV)
        source.addOutput(Stack.item(IRON, "Iron", 1.0))
        val user = CoreModelNode.create("User", 20.0, 30.0, Voltage.LV)
        user.addInput(Stack.item(COAL, "Coal", 1.0))
        user.addInput(Stack.item(IRON, "Iron", 1.0))
        graph.addNode(source)
        graph.addNode(user)
        graph.addConnection(source.id, 0, user.id, 1)
        val wiresBefore = graph.connections.toList()
        user.circuitNumber = 9
        val other = CoreModelNode.create("Other", 40.0, 30.0, Voltage.LV)
        other.circuitNumber = 10
        /** Takes Coal or Iron: the wire keeps bringing Iron. */
        other.addInput(Stack.item(COAL, "Coal", 2.0).also { it.addAlternative(IRON) })
        val step = graph.switchNodeRecipe(user, other)
        assertEquals(listOf(IRON), user.inputs.map { it.id })
        assertEquals(10, user.circuitNumber)
        assertEquals(0, graph.connections[0].inputIndex)
        step.undo(graph)
        assertEquals(listOf(COAL, IRON), user.inputs.map { it.id })
        assertEquals(9, user.circuitNumber)
        assertEquals(20.0, user.baseDurationTicks)
        assertEquals(wiresBefore, graph.connections)
        step.redo(graph)
        assertEquals(1, user.inputs.size)
        assertEquals(0, graph.connections[0].inputIndex)
    }
}
