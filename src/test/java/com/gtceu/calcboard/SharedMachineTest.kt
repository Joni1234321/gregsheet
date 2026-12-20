package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
import net.minecraft.nbt.*
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/** Recipes sharing a machine count it once, rounded up from how busy it is; old shared machine boxes load as groups. */
@ExtendWith(TestMinecraftBootstrap::class)
class SharedMachineTest {
    fun cutter(graph: CoreModelGraph, name: String, count: Double, group: String): CoreModelNode {
        val n = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lv_cutter"), name, 20.0, 30.0, CoreModelTypes.Voltage.LV)
        n.machineCount = count
        n.properties.set(CoreModelProps.SHARED_GROUP, group)
        graph.addNode(n)
        return n
    }

    @Test
    fun sharedGroupsCountTheirMachineOnce() {
        val graph = CoreModelGraph()
        cutter(graph, "A", 0.2, "g1")
        cutter(graph, "B", 0.3, "g1")
        cutter(graph, "C", 1.2, "g2")
        cutter(graph, "D", 0.5, "g2")
        cutter(graph, "E", 0.4, "")
        cutter(graph, "Alone", 0.4, "g3")
        // 0.5 -> 1, 1.7 -> 2, and two machines of their own (E, and the only member of g3).
        assertEquals(1 + 2 + 1 + 1, graph.computeSummary().totalMachineCount)
    }

    @Test
    fun oldSharedBoxLoadsAsAGroup() {
        val graph = CoreModelGraph()
        val a = cutter(graph, "A", 0.3, "")
        val b = cutter(graph, "B", 0.3, "")
        val tag = graph.serializeNBT(0.0, 0.0, 1.0)
        val box = CoreModelBox("box", "Cutter Pool", CoreModelBox.COLOR_EMERALD, 0.0, 0.0, 300.0, 200.0).serializeNBT()
        box.putBoolean("isSharedMachineFrame", true)
        box.put("nodes", ListTag().apply { add(StringTag.valueOf(a.id)); add(StringTag.valueOf(b.id)) })
        tag.put("frames", ListTag().apply { add(box) })
        val loaded = CoreModelGraph.deserializeNBT(tag)
        assertTrue(loaded.boxes.isEmpty())
        assertTrue(loaded.isShared(loaded.findNodeById(a.id)!!))
        assertEquals(2, loaded.sharedGroup(loaded.findNodeById(b.id)!!).size)
        assertEquals(1, loaded.computeSummary().totalMachineCount)
    }
}
