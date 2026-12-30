package com.gregsheet
import com.gregsheet.core.*
import com.gregsheet.core.CoreTasks.Priority
import com.gregsheet.core.CoreTasks.Status
import java.nio.file.Path
import net.minecraft.nbt.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.io.TempDir
/** Tasks come back from the board file as saved, a task saved before things gets one, and a board saved before tasks loads none. */
@ExtendWith(TestMinecraftBootstrap::class)
class TasksTest {
    @Test
    fun roundTrip(@TempDir dir: Path) {
        val board = dir.resolve("board.nbt").toFile()
        val graph = CoreModelGraph()
        val a = CoreModelNode.create("Centrifuge", 10.0, 30.0, Voltage.LV)
        a.machineCount = 2.4
        graph.addNode(a)
        CoreStorage.pageManager.pageList.clear()
        CoreStorage.pageManager.pageList.add(Page("p1", "Page 1", graph))
        CoreTasks.tasks.clear()
        val ore = CoreTasks.newTask(Status.BLOCKED, "Find ore")
        val built = CoreTasks.newTask(Status.TODO, "Build Centrifuge")
        CoreTasks.addMachines(built, "p1", a.machineDisplayName, listOf(a.id))
        CoreTasks.addMachines(built, "p1", a.machineDisplayName, listOf(a.id))
        assertEquals(3, CoreTasks.count(built.things[0]), "2.4 Centrifuges round up to 3 to build")
        graph.addNode(CoreModelNode.create("Centrifuge", 10.0, 30.0, Voltage.LV))
        graph.computeSummary()
        assertEquals(3, CoreTasks.count(built.things[0]), "a Centrifuge that is not in the task is not counted")
        built.notes = "two lines\nof notes"
        built.priority = Priority.HIGH
        built.ready = mapOf("gtceu:cupronickel_coil_block" to 42)
        assertTrue(CoreTasks.waitOn(built, ore))
        assertFalse(CoreTasks.waitOn(ore, built), "no loops: ore may not wait on what waits on it")
        assertTrue(CoreTasks.waiting(built))
        CoreTasks.tick(built, built.things[0])
        assertEquals(Status.DONE, built.status, "the last tick moves it to Done")
        CoreStorage.saveToFile(board)
        CoreTasks.tasks.clear()
        CoreStorage.loadFromFile(board)
        val t = CoreTasks.tasks[1]
        val th = t.things[0]
        assertEquals(listOf(built.id, "Build Centrifuge", Status.DONE, Priority.HIGH, "two lines\nof notes", listOf(ore.id), built.made, built.statusSince), listOf(t.id, t.title, t.status, t.priority, t.notes, t.waitingOn, t.made, t.statusSince))
        assertEquals(listOf(1, "p1", a.machineDisplayName, listOf(a.id), ON), listOf(t.things.size, th.pageId, th.machine, th.nodeIds, th.ticked))
        assertEquals(built.ready, t.ready)
        val first = CoreTasks.tasks[0]
        assertEquals(listOf("Find ore", Status.BLOCKED, Priority.MEDIUM, 0), listOf(first.title, first.status, first.priority, first.things.size))
        val old = CompoundTag()
        old.putString("id", "old")
        old.putString("title", "")
        old.putString("status", "DOING")
        old.putString("pageId", "p1")
        old.putString("machine", "Centrifuge")
        old.put("nodeIds", ListTag().apply { add(StringTag.valueOf(a.id)) })
        old.putInt("done", 3)
        old.putInt("total", 3)
        val root = NbtIo.readCompressed(board)
        root.put("tasks", ListTag().apply { add(old) })
        NbtIo.writeCompressed(root, board)
        CoreStorage.loadFromFile(board)
        val up = CoreTasks.tasks[0]
        assertEquals(listOf(Status.DOING, Priority.MEDIUM, 1, "p1", "Centrifuge", listOf(a.id), ON), listOf(up.status, up.priority, up.things.size, up.things[0].pageId, up.things[0].machine, up.things[0].nodeIds, up.things[0].ticked))
        assertFalse(up.title.isEmpty(), "an old task without a title is named after its machine")
        root.remove("tasks")
        NbtIo.writeCompressed(root, board)
        CoreStorage.loadFromFile(board)
        assertTrue(CoreTasks.tasks.isEmpty())
    }

    /** A page's task counts placed machines, comes back from the board file, and asks only for the extra machines when the page grows. */
    @Test
    fun pins(@TempDir dir: Path) {
        val board = dir.resolve("board.nbt").toFile()
        val graph = CoreModelGraph()
        val a = CoreModelNode.create(id("minecraft:furnace"), "Iron Ingot", 10.0, 0.0, Voltage.LV)
        a.machineCount = 2.0
        graph.addNode(a)
        CoreStorage.pageManager.pageList.clear()
        CoreStorage.pageManager.pageList.add(Page("p1", "Page 1", graph))
        CoreTasks.tasks.clear()
        CoreTasks.forPage(CoreStorage.pageManager.pageList[0])
        val furnace = net.minecraft.world.item.Items.FURNACE
        assertNull(CoreTasks.place(net.minecraft.world.item.Items.STONE, "w 1"))
        CoreTasks.place(furnace, "w 1")
        CoreTasks.place(furnace, "w 1")
        assertEquals(1, CoreTasks.ofPage("p1")!!.things[0].built, "the same place counts once")
        assertEquals(Status.DONE, CoreTasks.place(furnace, "w 2")!!.status, "the last one finishes the task")
        CoreStorage.saveToFile(board)
        CoreTasks.tasks.clear()
        CoreStorage.loadFromFile(board)
        val task = CoreTasks.ofPage("p1")!!
        assertEquals(listOf(ON, 2, listOf("w 1", "w 2")), listOf(task.pinned, task.things[0].built, task.things[0].placed))
        val page = CoreStorage.pageManager.pageList[0]
        page.graph.nodes[0].machineCount = 5.0
        page.graph.computeSummary()
        assertEquals(listOf(OFF, 5), listOf(task.things[0].ticked, CoreTasks.count(task.things[0])))
        val root = NbtIo.readCompressed(board)
        root.put("tasks", ListTag())
        root.put("pins", ListTag().apply {
            add(CompoundTag().apply {
                putString("pageId", "p1")
                putBoolean("shown", true)
                put("built", CompoundTag().apply { putInt(a.machineDisplayName, 1) })
            })
        })
        NbtIo.writeCompressed(root, board)
        CoreStorage.loadFromFile(board)
        val old = CoreTasks.ofPage("p1")!!
        assertEquals(listOf(ON, 1), listOf(old.pinned, old.things[0].built), "a page pinned before pins were tasks gets its task")
    }
}
