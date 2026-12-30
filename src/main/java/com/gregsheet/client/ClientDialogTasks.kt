package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogParts.Summary.BOMItemEntry
import com.gregsheet.core.CoreTasks.Priority
import com.gregsheet.core.CoreTasks.Status
import com.gregsheet.core.CoreTasks.Task
import com.gregsheet.core.CoreTasks.Thing
import java.util.EnumMap
import java.util.function.Consumer
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
/**
 * The Task board like GTNH Planner's: Blocked, To do, Doing and Done columns of build jobs, made with Make Task on a page, a selection, a
 * card or an Overview Machines row. A click on a card opens its task page: title, notes and the machines to tick off, and on the right its status, priority
 * and what it waits on.
 */
class ClientDialogTasks(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 600, 320) {
    companion object {
        const val HEAD_H = 20
        const val CARD_H = 36
        const val GAP = 6
        const val SIDE_W = 160
        const val NOTES_H = 56
        const val THING_H = 26
        /** What the list on a task page shows. */
        enum class Tab { MACHINES, BLOCKS }

        /** Makes a task for machines on the open page ([CoreTasks.cards]) and opens its page, with the name ready to type when there are several kinds. */
        fun make(screen: ClientGuiScreen, name: String, cards: Map<String, List<String>>) {
            val task = CoreTasks.make(name)
            for ((machine, ids) in cards) CoreTasks.addMachines(task, CoreStorage.pageManager.activePage.id, machine, ids)
            ClientPinned.changed()
            screen.dialogManager.openTask(task)
            if (cards.size > 1) screen.dialogManager.tasksDialog!!.startRename()
        }

        /** Adds machines on the open page to that task and says so. */
        fun addToTask(task: Task, cards: Map<String, List<String>>) {
            for ((machine, ids) in cards) CoreTasks.addMachines(task, CoreStorage.pageManager.activePage.id, machine, ids)
            ClientPinned.changed()
            notice("message.gregsheet.task_added", cards.keys.joinToString(", "), task.title)
        }

        /** Opens the page's own task; the first time, that makes it. */
        fun openForPage(screen: ClientGuiScreen, page: Page) {
            val task = CoreTasks.forPage(page)
            ClientPinned.changed()
            screen.dialogManager.openTask(task)
        }

        /** "Make Task", or "Open Task" for a page that has one. */
        fun buttonName(page: Page) = tr(if (CoreTasks.ofPage(page.id) == null) "tasks.make" else "tasks.open")

        /** Saves the board and tells open web pages, whose Task board then reads it again. */
        fun save() {
            CoreStorage.saveForCurrentContext()
            ClientWeb.SyncBus.publishTasksChanged()
        }

        fun columnName(s: Status) = tr("tasks.column_" + lower(s.name))
        fun priorityName(p: Priority) = tr("tasks.priority_" + lower(p.name))
        fun color(s: Status) = when (s) { Status.BLOCKED -> Theme.PROBLEM; Status.TODO -> Theme.MUTED; Status.DOING -> Theme.INPUT; Status.DONE -> Theme.POWER }
        /** More bars, more urgent. */
        fun mark(p: Priority) = when (p) { Priority.LOW -> "—"; Priority.MEDIUM -> "="; Priority.HIGH -> "≡" }
        fun color(p: Priority) = when (p) { Priority.LOW -> Theme.MUTED; Priority.MEDIUM -> Theme.CAUTION; Priority.HIGH -> Theme.PROBLEM }

        /** "52m ago". */
        fun ago(since: Long): String {
            val min = (System.currentTimeMillis() - since) / 60_000
            return when {
                min < 1 -> tr("tasks.just_now")
                min < 60 -> tr("tasks.minutes_ago", min)
                min < 1440 -> tr("tasks.hours_ago", min / 60)
                else -> tr("tasks.days_ago", min / 1440)
            }
        }
    }

    val scrolls = EnumMap<Status, ClientDialog.Scroll>(Status::class.java).apply { for (s in Status.entries) put(s, ClientDialog.Scroll()) }
    val thingScroll = ClientDialog.Scroll()
    var tab = Tab.MACHINES
    /** The blocks for the open task's multiblocks, worked out when its page opens and again while more structures get known: those load in the background. */
    var blocks = listOf<BOMItemEntry>()
    var structures = -1
    val sideScroll = ClientDialog.Scroll()
    val titleBox = ClientGuiDock.newField(label("tasks.title_hint"), 80)
    /** The task whose page is open, or null for the board. */
    var shown: Task? = null
    /** Its notes, made when its page is first drawn. */
    var notes: ClientGuiWidgets.BoardEditBox? = null
    override val textArea get() = notes
    var renaming = OFF
    /** The card under a held mouse button, or null; it is dragged once the mouse goes past DRAG_SLOP. */
    var pressed: Task? = null
    var dragging = OFF
    var pressX = 0.0
    var pressY = 0.0
    var dragX = 0.0
    var dragY = 0.0
    /** Each column's left edge and the width they share, as drawn last. */
    val colX = IntArray(Status.entries.size)
    var colW = 0

    fun open() {
        CoreTasks.reloadIfOld()
        visible = ON
        shown = null
        notes = null
        renaming = OFF
        pressed = null
        dragging = OFF
    }

    override fun close() {
        leaveTask()
        super.close()
    }

    // ---------------------------------------------------------------- drawing
    override fun renderModal(context: ClientDialog.ModalContext) {
        fitSize(parent.width - 40, parent.height - 40)
        super.renderModal(context)
    }

    override fun draw(k: Kit, x: Int, y: Int) {
        if (renaming == ON && !titleBox.isFocused) finishRename()
        shown?.let { if (it !in CoreTasks.tasks) back() }
        shown?.let {
            drawTask(k, it, x, y)
            return
        }
        frame(k, x, y, tr("tasks.title"))
        colW = (w - 20 - GAP * (colX.size - 1)) / colX.size
        for (s in Status.entries) {
            colX[s.ordinal] = x + 10 + s.ordinal * (colW + GAP)
            drawColumn(k, s, colX[s.ordinal], y + 26, colW, h - 26 - 18)
        }
        if (dragging == ON) {
            val gx = dragX.toInt() - colW / 2
            val gy = dragY.toInt() - 8
            k.box(gx, gy, colW - 6, CARD_H - 6, Theme.CARD, Theme.SELECTED)
            k.text(k.fit(pressed!!.title, colW - 16), gx + 5, gy + 5, Theme.TEXT)
        }
        hint(k, tr("tasks.hint"))
    }

    fun drawColumn(k: Kit, s: Status, x: Int, y: Int, w: Int, h: Int) {
        val tasks = CoreTasks.tasks.filter { it.status == s }
        k.box(x, y, w, HEAD_H, Theme.BAR, Theme.LINE)
        val end = k.text(columnName(s), k.text("●", x + 6, y + 6, color(s)) + 4, y + 6, Theme.TEXT)
        k.text(tasks.size.toString(), end + 6, y + 6, Theme.FAINT)
        k.button("+", x + w - 17, y + 3, 14, 14) {
            openTask(CoreTasks.newTask(s, tr("tasks.new")))
            startRename()
            save()
        }
        k.list(scrolls[s]!!, tasks, x, y + HEAD_H + 2, w, h - HEAD_H - 2, CARD_H) { t, _, rx, ry, rw -> drawCard(k, t, rx + 3, ry + 3, rw - 6, CARD_H - 6) }
        if (dragging == ON && column(dragX) == s && s != pressed!!.status) k.g.renderOutline(x, y, w, h, Theme.SELECTED)
    }

    /** Title and priority on top; below, a waiting mark while it waits on an unfinished task, and the ticked things. */
    fun drawCard(k: Kit, t: Task, x: Int, y: Int, w: Int, h: Int) {
        if (dragging == ON && t === pressed) {
            k.g.renderOutline(x, y, w, h, Theme.CARD_LINE)
            return
        }
        k.rightHit(x, y, w, h) { openTaskMenu(t) }
        val hov = k.hit(x, y, w, h) { pressed = t }
        k.box(x, y, w, h, Theme.CARD, Theme.CARD_LINE)
        if (hov) Theme.hoverBox(k.g, x, y, w, h)
        val markX = k.textRight(mark(t.priority), x + w - 5, y + 5, color(t.priority))
        k.text(k.fit(t.title, markX - x - 10), x + 5, y + 5, Theme.TEXT)
        if (CoreTasks.waiting(t)) k.text(tr("tasks.waiting"), x + 5, y + h - 11, Theme.CAUTION)
        val ticked = CoreTasks.ticked(t)
        if (t.things.isNotEmpty()) k.textRight("✓ $ticked/${t.things.size}", x + w - 5, y + h - 11, if (ticked == t.things.size) Theme.POWER else Theme.MUTED)
    }

    /** The task page: breadcrumb, title, notes and things on the left; status, priority, links, facts and Delete on the right. */
    fun drawTask(k: Kit, t: Task, x: Int, y: Int) {
        k.frame(x, y, w, h, "")
        val board = tr("tasks.board")
        val backHov = k.hit(x + 4, y + 2, font.width(board) + 8, 16, ::back)
        val end = k.text(" / ", k.text(board, x + 8, y + 6, if (backHov) Theme.TEXT else Theme.MUTED), y + 6, Theme.FAINT)
        k.text(columnName(t.status), end, y + 6, Theme.TEXT)
        k.closeBox(x + w - 18, y + 3, ::back)
        val sx = x + w - SIDE_W - 10
        val lx = x + 14
        val lw = sx - 14 - lx
        val top = y + 30
        if (renaming == ON) { k.input(titleBox, lx, top, lw, 18) }
        else {
            val hov = k.hit(lx, top, lw, 18, ::startRename)
            k.g.at(lx, top + 3, 1.5f) { k.text(k.fit(t.title, lw * 2 / 3), 0, 0, if (hov) Theme.SELECTED else Theme.TEXT) }
        }
        k.text(tr("tasks.notes"), lx, top + 26, Theme.MUTED)
        val box = notes
            ?.takeIf { it.width == lw } ?: ClientGuiWidgets.BoardEditBox(font, lx, top + 38, lw, NOTES_H, label("tasks.notes_hint"), Component.empty()).also {
            it.setCharacterLimit(2000)
            it.value = notes?.value ?: t.notes
            notes = it
        }
        if (!box.isFocused && box.value != t.notes) box.value = t.notes
        box.x = lx
        box.y = top + 38
        box.render(k.g, k.mouseX, k.mouseY, 0f)
        val known = CoreCatalogParts.Structures.STRUCTURES.size
        if (structures != known) {
            structures = known
            blocks = CoreTasks.blocks(t)
        }
        val ofBlocks = tab == Tab.BLOCKS && blocks.isNotEmpty()
        val ready = blocks.count { CoreTasks.isReady(t, it) }
        val (ticked, all) = if (ofBlocks) ready to blocks.size else CoreTasks.ticked(t) to t.things.size
        val ty = top + 38 + NOTES_H + 10
        if (blocks.isEmpty()) { k.text(tr("tasks.things", ticked, all), lx, ty, Theme.MUTED) }
        else {
            var cx = lx
            for (shows in Tab.entries) {
                val name = if (shows == Tab.BLOCKS) tr("tasks.blocks", ready, blocks.size) else tr("tasks.machines", CoreTasks.ticked(t), t.things.size)
                val cw = font.width(name) + 12
                k.choice(name, cx, ty - 6, cw, 15, toggle(ofBlocks == (shows == Tab.BLOCKS))) {
                    tab = shows
                    thingScroll.toTop()
                }
                cx += cw + 2
            }
        }
        k.g.fill(lx, ty + 11, lx + lw, ty + 13, Theme.SLOT)
        if (all > 0) k.g.fill(lx, ty + 11, lx + lw * ticked / all, ty + 13, Theme.POWER)
        val listY = ty + 18
        val listH = Math.max(THING_H, y + h - 26 - listY)
        if (ofBlocks) { k.list(thingScroll, blocks, lx, listY, lw, listH, THING_H) { b, _, rx, ry, rw -> drawBlock(k, t, b, rx, ry, rw) } }
        else { k.list(thingScroll, t.things, lx, listY, lw, listH, THING_H) { th, _, rx, ry, rw -> drawThing(k, t, th, rx, ry, rw) } }
        k.hint(tr(if (ofBlocks) "tasks.blocks_hint" else "tasks.add_hint"), lx, listY + listH + 6, lw)
        drawSide(k, t, sx, top - 2, SIDE_W, y + h - 8 - top)
    }

    /** A tick box, the block with how many it takes, and in how many stacks and for which multiblocks. */
    fun drawBlock(k: Kit, t: Task, b: BOMItemEntry, x: Int, y: Int, w: Int) {
        val done = CoreTasks.isReady(t, b)
        val some = CoreTasks.ready(t, b)
        k.row(x, y, w, THING_H, OFF) {
            CoreTasks.tickBlock(t, b)
            save()
        }
        k.checkbox("", x + 2, y, 20, THING_H, toggle(done), null)
        k.g.renderItem(b.resolveItemStack(), x + 24, y + (THING_H - 16) / 2)
        val amount = if (some in 1 until b.totalAmount) "$some/${b.totalAmount}" else "${b.totalAmount}×"
        k.text(k.fit("$amount ${b.displayName}", w - 50), x + 44, y + 3, if (done) Theme.MUTED else Theme.TEXT)
        val stacks = if (b.stackCount == 0) "" else "${b.stackCount}×64" + (if (b.remainder > 0) " + ${b.remainder}" else "") + " · "
        k.text(k.fit(stacks + b.usedByMachines.joinToString(", "), w - 50), x + 44, y + 14, Theme.FAINT)
    }

    /** A tick box, the machine with the count its cards need, the page (or why it is gone), and Show. */
    fun drawThing(k: Kit, t: Task, th: Thing, x: Int, y: Int, w: Int) {
        val gone = CoreTasks.gone(th)
        val count = CoreTasks.count(th)
        k.checkbox("", x + 2, y, 20, THING_H, th.ticked) { tick(t, th) }
        CoreTasks.firstNode(th)?.machineIcon?.let { k.g.renderItem(stackOf(it), x + 24, y + (THING_H - 16) / 2) }
        val textX = x + 44
        val showX = x + w - 44
        val name = when { count == null -> th.machine; th.built in 1 until count -> "${th.built}/$count ${th.machine}"; else -> "$count× ${th.machine}" }
        k.text(k.fit(name, showX - textX - 4), textX, y + 3, if (gone != null) Theme.FAINT else if (th.ticked == ON) Theme.MUTED else Theme.TEXT)
        val where = if (gone != null) tr("tasks.gone_" + lower(gone.name)) else tr("tasks.on_page", CoreStorage.PageRegistry.resolvePage(th.pageId)!!.name)
        k.text(k.fit(where, showX - textX - 4), textX, y + 14, if (gone != null) Theme.CAUTION else Theme.FAINT)
        k.button(tr("tasks.show"), showX, y + 6, 40, 14, if (gone == null) Runnable { show(th) } else null)
    }

    /** Status, priority, what it waits on and unblocks, Made and Time, then Delete task right under them; it scrolls when the window is short. */
    fun drawSide(k: Kit, t: Task, x: Int, y: Int, w: Int, h: Int) {
        k.box(x, y, w, h, Theme.CARD, Theme.LINE)
        val ix = x + 8
        val iw = w - 16
        k.area(sideScroll, x + 1, y + 1, w - 2, h - 2, 13) { top ->
            var cy = top + 7
            k.text(tr("tasks.status"), ix, cy, Theme.FAINT)
            dropdown(k, ix, cy + 11, iw, "●", color(t.status), columnName(t.status)) { m -> for (s in Status.entries) m.add(columnName(s)) { moveTo(t, s) } }
            cy += 38
            k.text(tr("tasks.priority"), ix, cy, Theme.FAINT)
            dropdown(k, ix, cy + 11, iw, mark(t.priority), color(t.priority), priorityName(t.priority)) { m ->
                for (p in Priority.entries) {
                    m.add(mark(p) + " " + priorityName(p)) {
                        t.priority = p
                        save()
                    }
                }
            }
            cy += 38
            k.text(tr("tasks.waiting_on"), ix, cy, Theme.FAINT)
            cy += 12
            for (id in t.waitingOn.toList()) {
                val other = CoreTasks.find(id) ?: continue
                taskRow(k, other, ix, cy, iw) {
                    t.waitingOn.remove(id)
                    save()
                }
                cy += 13
            }
            val candidates = CoreTasks.candidates(t)
            val addY = cy
            val addHov = k.hit(ix, cy, font.width(tr("tasks.add_waiting")) + 4, 12, if (candidates.isEmpty()) null else Runnable {
                openMenu(ix, addY + 12) { m ->
                    for (o in candidates) {
                        m.add(o.title) {
                            CoreTasks.waitOn(t, o)
                            save()
                        }
                    }
                }
            })
            k.text(tr("tasks.add_waiting"), ix, cy + 2, when { candidates.isEmpty() -> Theme.FAINT; addHov -> Theme.TEXT; else -> Theme.INPUT })
            cy += 20
            k.text(tr("tasks.unblocks"), ix, cy, Theme.FAINT)
            cy += 12
            val unblocks = CoreTasks.unblocks(t)
            if (unblocks.isEmpty()) {
                k.text(tr("tasks.nothing_waits"), ix, cy + 2, Theme.FAINT)
                cy += 13
            }
            for (o in unblocks) {
                taskRow(k, o, ix, cy, iw, null)
                cy += 13
            }
            cy += 10
            k.g.fill(ix, cy, ix + iw, cy + 1, Theme.LINE)
            cy += 8
            k.text(tr("tasks.made"), ix, cy, Theme.FAINT)
            k.textRight(ago(t.made), ix + iw, cy, Theme.MUTED)
            val days = (System.currentTimeMillis() - t.statusSince) / 86_400_000L
            k.text(tr("tasks.time"), ix, cy + 12, Theme.FAINT)
            k.textRight(k.fit(if (days < 1) tr("tasks.in_column_today", columnName(t.status))
                else tr("tasks.in_column_days", columnName(t.status), days), iw - 30), ix + iw, cy + 12, Theme.MUTED)
            pinButton(k, t, ix, cy + 30, iw)
            k.button(tr("tasks.delete_task"), ix, cy + 50, iw, 16, Kit.Style.DANGER) { confirmDelete(t) }
            cy + 50 + 16 + 8
        }
    }

    /** Puts the task on the game screen while you play, or takes it off. */
    fun pinButton(k: Kit, t: Task, x: Int, y: Int, w: Int) { k.button(pinName(t), x, y, w, 16) { ClientPinned.flip(t) } }
    fun addPin(menu: ClientDialog.Menu, t: Task) { menu.add(pinName(t)) { ClientPinned.flip(t) } }
    fun pinName(t: Task) = tr(if (CoreTasks.shown(t)) "tasks.unpin" else "tasks.pin")

    /** A field that opens a menu of choices under itself. */
    fun dropdown(k: Kit, x: Int, y: Int, w: Int, mark: String, markColor: Int, label: String, choices: Consumer<ClientDialog.Menu>) {
        k.dropdown(x, y, w, 16, { openMenu(x, y + 16, choices) }) { px, py -> k.text(label, k.text(mark, px, py, markColor) + 4, py, Theme.TEXT) }
    }

    /** Another task: its column's dot and title, a click opens it, and ✕ runs remove when there is one. */
    fun taskRow(k: Kit, o: Task, x: Int, y: Int, w: Int, remove: Runnable?) {
        val nameW = if (remove == null) w else w - 12
        val hov = k.hit(x, y, nameW, 12) { openTask(o) }
        val end = k.text("●", x, y + 2, color(o.status))
        k.text(k.fit(o.title, nameW - (end - x) - 4), end + 4, y + 2, if (hov) Theme.TEXT else Theme.MUTED)
        if (remove != null) k.text("✕", x + w - 8, y + 2, if (k.hit(x + w - 10, y, 10, 12, remove)) Theme.PROBLEM else Theme.FAINT)
    }

    // ---------------------------------------------------------------- changes
    fun openTaskMenu(t: Task) {
        openMenu { menu ->
            for (s in Status.entries) { if (s != t.status) menu.add(tr("tasks.move_to", columnName(s))) { moveTo(t, s) } }
            addPin(menu, t)
            menu.addDanger(tr("tasks.delete")) { confirmDelete(t) }
        }
    }

    fun confirmDelete(t: Task) {
        parent.dialogManager.openConfirm(tr("tasks.delete_title"), tr("tasks.delete_desc", t.title), tr("tasks.delete")) {
            if (shown === t) back()
            CoreTasks.delete(t)
            save()
        }
    }

    fun moveTo(t: Task, s: Status) {
        CoreTasks.move(t, s)
        save()
    }

    fun tick(t: Task, th: Thing) {
        CoreTasks.tick(t, th)
        save()
    }

    /** Opens a task's page in place of the board. */
    fun openTask(t: Task) {
        leaveTask()
        shown = t
        tab = Tab.MACHINES
        structures = -1
        thingScroll.toTop()
        sideScroll.toTop()
    }

    fun back() {
        leaveTask()
        shown = null
    }

    /** Keeps the typed title and notes of the open task page. */
    fun leaveTask() {
        if (renaming == ON) finishRename()
        keepNotes()
        notes = null
    }

    fun keepNotes() {
        val t = shown ?: return
        val box = notes ?: return
        if (box.value == t.notes) return
        t.notes = box.value
        save()
    }

    fun startRename() {
        renaming = ON
        titleBox.value = shown!!.title
        titleBox.isFocused = true
        titleBox.moveCursorToEnd()
        titleBox.setHighlightPos(0)
    }

    fun finishRename() {
        if (titleBox.value.trim() != shown!!.title) {
            CoreTasks.rename(shown!!, titleBox.value)
            save()
        }
        renaming = OFF
        titleBox.isFocused = false
    }

    /** Opens the thing's page with its machines in view and selected. */
    fun show(th: Thing) {
        close()
        parent.openPage(th.pageId)
        parent.actionHandler.selectAndShow(th.nodeIds)
    }

    /** The column under that x, or null. */
    fun column(mx: Double) = Status.entries.firstOrNull { mx >= colX[it.ordinal] && mx < colX[it.ordinal] + colW + GAP }

    // ---------------------------------------------------------------- mouse and keys
    override fun enter() { if (renaming == ON) finishRename() }

    override fun tick() {
        titleBox.tick()
        notes?.tick()
    }

    /** A click beside the notes keeps what was typed in them. */
    override fun mouseClicked(mouse: Mouse): Boolean {
        pressX = mouse.x
        dragX = mouse.x
        pressY = mouse.y
        dragY = mouse.y
        if (menu.open == OFF && notes?.isMouseOver(mouse) == false) keepNotes()
        return super.mouseClicked(mouse)
    }

    override fun mouseDragged(mouse: Mouse): Boolean {
        if (pressed == null) return super.mouseDragged(mouse)
        dragX = mouse.x
        dragY = mouse.y
        if (ClientGui.pastSlop(pressX, pressY, mouse.x, mouse.y)) dragging = ON
        return true
    }

    /** A click without a drag opens the task; a drag drops it in the column under the mouse. */
    override fun mouseReleased(mouse: Mouse): Boolean {
        val t = pressed ?: return super.mouseReleased(mouse)
        pressed = null
        val target = column(mouse.x)
        if (dragging == OFF) { openTask(t) }
        else if (target != null && target != t.status) { moveTo(t, target) }
        dragging = OFF
        return true
    }

    /** Esc leaves the notes or the title first, then goes from a task page back to the board, then closes. K closes, as it opens. */
    override fun keyPressed(key: Key): Boolean {
        when {
            key.isEscape && writing != null -> {
                keepNotes()
                writing?.isFocused = false
            }
            key.isEscape && renaming == ON -> {
                renaming = OFF
                titleBox.isFocused = false
            }
            key.isEscape && shown != null && menu.open == OFF -> back()
            key.code == GLFW.GLFW_KEY_K && writing == null && renaming == OFF -> close()
            else -> return super.keyPressed(key)
        }
        return true
    }
}
