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
        CoreStorage.pageManager.pageList.add(CoreStoragePages.Page("p1", "Page 1", graph))
        CoreTasks.tasks.clear()
        val ore = CoreTasks.newTask(Status.BLOCKED, "Find ore")
        val built = CoreTasks.newTask(Status.TODO, "Build Centrifuge")
        CoreTasks.addMachines(built, "p1", a.machineDisplayName, listOf(a.id))
        CoreTasks.addMachines(built, "p1", a.machineDisplayName, listOf(a.id))
        assertEquals(3, CoreTasks.count(built.things[0]), "2.4 Centrifuges round up to 3 to build")
        built.notes = "two lines\nof notes"
        built.priority = Priority.HIGH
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
        assertEquals(listOf(1, "p1", a.machineDisplayName, listOf(a.id), Toggle.ON), listOf(t.things.size, th.pageId, th.machine, th.nodeIds, th.ticked))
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
        assertEquals(listOf(Status.DOING, Priority.MEDIUM, 1, "p1", "Centrifuge", listOf(a.id), Toggle.ON), listOf(up.status, up.priority, up.things.size, up.things[0].pageId, up.things[0].machine, up.things[0].nodeIds, up.things[0].ticked))
        assertFalse(up.title.isEmpty(), "an old task without a title is named after its machine")
        root.remove("tasks")
        NbtIo.writeCompressed(root, board)
        CoreStorage.loadFromFile(board)
        assertTrue(CoreTasks.tasks.isEmpty())
    }

    /** A pinned page and what is built come back from the board file, and a page that grows asks only for the extra machines. */
    @Test
    fun pins(@TempDir dir: Path) {
        val board = dir.resolve("board.nbt").toFile()
        val graph = CoreModelGraph()
        val a = CoreModelNode.create("Centrifuge", 10.0, 30.0, Voltage.LV)
        a.machineCount = 3.0
        graph.addNode(a)
        CoreStorage.pageManager.pageList.clear()
        CoreStorage.pageManager.pageList.add(CoreStoragePages.Page("p1", "Page 1", graph))
        CorePins.pins.clear()
        CorePins.flip("p1")
        CorePins.tick(CorePins.pinned("p1")!!, a.machineDisplayName)
        assertTrue(CorePins.pinned("p1")!!.left.isEmpty())
        CoreStorage.saveToFile(board)
        CorePins.pins.clear()
        CoreStorage.loadFromFile(board)
        val pin = CorePins.pinned("p1")!!
        assertEquals(mapOf(a.machineDisplayName to 3), pin.built)
        pin.page!!.graph.nodes[0].machineCount = 5.0
        pin.page!!.graph.computeSummary()
        assertEquals(mapOf(a.machineDisplayName to 2), pin.left)
    }
}
