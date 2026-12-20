package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreUtil.addUnique
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.listTag
import com.gtceu.calcboard.core.CoreUtil.readEnum
import java.util.UUID
import kotlin.math.max
import net.minecraft.nbt.*
/** The Task board: build jobs made from the board's machines, in four columns. Saved in the board file under "tasks". */
object CoreTasks {
    enum class Status { BLOCKED, TODO, DOING, DONE }
    /** Why a task's machines can no longer be shown. */
    enum class Gone { PAGE, MACHINES }

    /** One card. An empty title reads "Build N× machine". machine is the Overview's machine name (machineDisplayName) on that page; both are empty for a task made by hand. */
    class Task(@JvmField val id: String, @JvmField var title: String, @JvmField var status: Status, @JvmField val pageId: String, @JvmField val machine: String, @JvmField val nodeIds: MutableList<String>, @JvmField var done: Int, @JvmField var total: Int)

    /** In column order: a moved task goes to the end. */
    @JvmField val tasks = ArrayList<Task>()
    /** A task made by hand, in that column. */
    @JvmStatic fun newTask(status: Status, title: String) = Task(UUID.randomUUID().toString(), title, status, "", "", ArrayList(), 0, 1).also { tasks.add(it) }

    /** Adds machines of one kind on a page to that machine's task there, making it first if there is none. Total is the Overview's count of that machine, a shared group counted once. */
    @JvmStatic fun addMachines(page: CoreStoragePages.Page, machine: String, nodeIds: Collection<String>): Task {
        val task = tasks.firstOrNull { it.pageId == page.id && it.machine == machine } ?: Task(UUID.randomUUID().toString(), "", Status.TODO, page.id, machine, ArrayList(), 0, 1).also { tasks.add(it) }
        for (id in nodeIds) addUnique(task.nodeIds, id)
        task.total = max(1, CoreSolverSummary.computeSummaryPreservingEfficiencies(page.graph).machineBreakdown[machine] ?: 1)
        task.done = clamp(task.done, 0, task.total)
        return task
    }

    /** Done stays within 0..total; reaching total moves the task to Done. */
    @JvmStatic fun setDone(task: Task, done: Int) {
        task.done = clamp(done, 0, task.total)
        if (task.done == task.total) task.status = Status.DONE
    }

    @JvmStatic fun move(task: Task, status: Status) {
        task.status = status
        tasks.remove(task)
        tasks.add(task)
    }

    /** Null while the page and at least one of the task's machines are there. A task made by hand is never gone. */
    @JvmStatic fun gone(task: Task): Gone? {
        if (task.pageId.isEmpty()) return null
        val page = CoreStorage.PageRegistry.resolvePage(task.pageId) ?: return Gone.PAGE
        return if (task.nodeIds.isNotEmpty() && task.nodeIds.none { page.graph.findNodeById(it) != null }) Gone.MACHINES else null
    }

    @JvmStatic fun save() = listTag(tasks) { t ->
        CompoundTag().apply {
            putString("id", t.id)
            putString("title", t.title)
            putString("status", t.status.name)
            putString("pageId", t.pageId)
            putString("machine", t.machine)
            put("nodeIds", listTag(t.nodeIds) { StringTag.valueOf(it) })
            putInt("done", t.done)
            putInt("total", t.total)
        }
    }

    /** Boards saved before the Task board have no list, and load none. */
    @JvmStatic fun load(list: ListTag) {
        tasks.clear()
        for (i in list.indices) {
            val t = list.getCompound(i)
            val ids = t.getList("nodeIds", Tag.TAG_STRING.toInt())
            tasks.add(Task(t.getString("id"), t.getString("title"), readEnum(t, "status", Status::class.java, Status.TODO), t.getString("pageId"), t.getString("machine"), MutableList(ids.size) { ids.getString(it) }, t.getInt("done"), max(1, t.getInt("total"))))
        }
    }
}
