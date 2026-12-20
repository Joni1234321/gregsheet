package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.addUnique
import com.gtceu.calcboard.core.CoreUtil.listTag
import com.gtceu.calcboard.core.CoreUtil.readEnum
import java.util.Objects
import java.util.UUID
import net.minecraft.nbt.*
/** The Task board: build jobs made from the board's machines, in four columns. Saved in the board file under "tasks". */
object CoreTasks {
    enum class Status { BLOCKED, TODO, DOING, DONE }
    enum class Priority { LOW, MEDIUM, HIGH }
    /** Why a thing's machines can no longer be shown. */
    enum class Gone { PAGE, MACHINES }

    /** Machines of one kind on one page, ticked once built. machine is the Overview's machine name (machineDisplayName); the count is not kept but read from that page's Overview. */
    class Thing(@JvmField val pageId: String, @JvmField val machine: String, @JvmField val nodeIds: MutableList<String>, @JvmField var ticked: Toggle)

    /** One card. waitingOn holds the ids of tasks to finish first; made and statusSince are epoch millis. */
    class Task(@JvmField val id: String, @JvmField var title: String, @JvmField var status: Status, @JvmField var priority: Priority, @JvmField var notes: String, @JvmField val things: MutableList<Thing>, @JvmField val waitingOn: MutableList<String>, @JvmField val made: Long, @JvmField var statusSince: Long)

    /** In column order: a moved task goes to the end. */
    @JvmField val tasks = ArrayList<Task>()
    @JvmStatic fun newTask(status: Status, title: String) = System.currentTimeMillis().let { Task(UUID.randomUUID().toString(), title, status, Priority.MEDIUM, "", ArrayList(), ArrayList(), it, it) }.also { tasks.add(it) }
    fun find(id: String) = tasks.firstOrNull { it.id == id }
    /** Up to n unfinished tasks, last moved or made first. */
    fun recent(n: Int) = tasks.filter { it.status != Status.DONE }.sortedByDescending { it.statusSince }.take(n)

    /** Adds machines of one kind on a page to the task: to its thing for that page and machine, or as a new thing. */
    @JvmStatic fun addMachines(task: Task, pageId: String, machine: String, nodeIds: Collection<String>) {
        val thing = task.things.firstOrNull { it.pageId == pageId && it.machine == machine } ?: Thing(pageId, machine, ArrayList(), Toggle.OFF).also { task.things.add(it) }
        for (id in nodeIds) addUnique(thing.nodeIds, id)
    }

    @JvmStatic fun ticked(task: Task) = task.things.count { it.ticked == Toggle.ON }

    /** Ticking the last thing moves the task to Done. */
    @JvmStatic fun tick(task: Task, thing: Thing) {
        thing.ticked = thing.ticked.other()
        if (thing.ticked == Toggle.ON && ticked(task) == task.things.size) move(task, Status.DONE)
    }

    /** Into that column, at its end. */
    fun move(task: Task, status: Status) {
        if (task.status != status) task.statusSince = System.currentTimeMillis()
        task.status = status
        tasks.remove(task)
        tasks.add(task)
    }

    fun delete(task: Task) {
        tasks.remove(task)
        for (t in tasks) t.waitingOn.remove(task.id)
    }

    /** A blank title keeps the old one. */
    fun rename(task: Task, title: String) { title.trim().takeIf { it.isNotEmpty() }?.let { task.title = it } }
    /** Tasks it may wait on: not itself, not one it already waits on, and none that waits on it, so there are no loops. */
    fun candidates(task: Task) = tasks.filter { o -> o !== task && o.id !in task.waitingOn && !waitsOn(o, task, HashSet()) }
    /** Returns false when other may not be waited on (see candidates). */
    @JvmStatic fun waitOn(task: Task, other: Task) = (other in candidates(task)).also { if (it) task.waitingOn.add(other.id) }
    /** True when the task waits on a task that is not done yet. */
    @JvmStatic fun waiting(task: Task) = task.waitingOn.any { find(it)?.let { o -> o.status != Status.DONE } ?: false }
    /** True when task waits on other, directly or through other tasks; other may then not wait on task. */
    fun waitsOn(task: Task, other: Task, seen: MutableSet<String>): Boolean = task.waitingOn.any { it == other.id || (seen.add(it) && find(it)?.let { o -> waitsOn(o, other, seen) } == true) }
    /** Tasks that wait on this one. */
    fun unblocks(task: Task) = tasks.filter { task.id in it.waitingOn }

    /** Null while the page and at least one of the thing's machines are there. */
    fun gone(thing: Thing): Gone? {
        val page = CoreStorage.PageRegistry.resolvePage(thing.pageId) ?: return Gone.PAGE
        return if (thing.nodeIds.none { page.graph.findNodeById(it) != null }) Gone.MACHINES else null
    }

    /** The Overview's count of the thing's machine on its page (a shared group once), or null when it is gone. */
    @JvmStatic fun count(thing: Thing): Int? {
        if (gone(thing) != null) return null
        val graph = CoreStorage.PageRegistry.resolvePage(thing.pageId)!!.graph
        return (graph.cachedSummary ?: graph.computeSummary()).machineBreakdown[thing.machine]
    }

    /** One of the thing's machines still on its page, for its icon. */
    fun firstNode(thing: Thing) = CoreStorage.PageRegistry.resolvePage(thing.pageId)?.graph?.let { g -> thing.nodeIds.firstNotNullOfOrNull { g.findNodeById(it) } }

    /** Tasks that live-pushed code finds in the old shape (no things) are read again from the board file, whose load gives them the new one. */
    fun reloadIfOld() {
        if (tasks.none { Objects.isNull(it.things) }) return
        val file = CoreStorage.getInstance().defaultSaveFile
        load(if (file.exists()) NbtIo.readCompressed(file).getList("tasks", Tag.TAG_COMPOUND.toInt()) else ListTag())
    }

    @JvmStatic fun save(): ListTag {
        reloadIfOld()
        return listTag(tasks) { t ->
            CompoundTag().apply {
                putString("id", t.id)
                putString("title", t.title)
                putString("status", t.status.name)
                putString("priority", t.priority.name)
                putString("notes", t.notes)
                put("things", listTag(t.things) { th ->
                    CompoundTag().apply {
                        putString("pageId", th.pageId)
                        putString("machine", th.machine)
                        put("nodeIds", strings(th.nodeIds))
                        putBoolean("ticked", th.ticked == Toggle.ON)
                    }
                })
                put("waitingOn", strings(t.waitingOn))
                putLong("made", t.made)
                putLong("statusSince", t.statusSince)
            }
        }
    }

    fun strings(list: List<String>) = listTag(list) { StringTag.valueOf(it) }
    fun strings(tag: CompoundTag, key: String) = tag.getList(key, Tag.TAG_STRING.toInt()).let { l -> MutableList(l.size) { l.getString(it) } }
    fun toggle(tag: CompoundTag, key: String) = if (tag.getBoolean(key)) Toggle.ON else Toggle.OFF

    /** Boards saved before the Task board have no list, and load none. A task saved before things (pageId, machine, done, total) gets one thing, ticked if it was all done, and is titled "Build machine" if it had no title. */
    fun load(list: ListTag) {
        tasks.clear()
        val now = System.currentTimeMillis()
        for (i in list.indices) {
            val t = list.getCompound(i)
            val things = t.getList("things", Tag.TAG_COMPOUND.toInt()).mapTo(ArrayList()) { (it as CompoundTag).let { th -> Thing(th.getString("pageId"), th.getString("machine"), strings(th, "nodeIds"), toggle(th, "ticked")) } }
            val machine = t.getString("machine")
            if (machine.isNotEmpty()) things.add(Thing(t.getString("pageId"), machine, strings(t, "nodeIds"), if (t.getInt("done") >= t.getInt("total")) Toggle.ON else Toggle.OFF))
            val made = t.getLong("made").takeIf { it > 0 } ?: now
            tasks.add(Task(t.getString("id"), t.getString("title").ifEmpty { CoreUtil.text("gui.gtcalcboard.tasks.build", machine) }, readEnum(t, "status", Status::class.java, Status.TODO), readEnum(t, "priority", Priority::class.java, Priority.MEDIUM), t.getString("notes"), things, strings(t, "waitingOn"), made, t.getLong("statusSince").takeIf { it > 0 } ?: made))
        }
    }
}
