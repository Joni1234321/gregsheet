package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Companion.tr
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreTasks.Priority
import com.gtceu.calcboard.core.CoreTasks.Status
import com.gtceu.calcboard.core.CoreTasks.Task
import com.gtceu.calcboard.core.CoreTasks.Thing
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.stackOf
import java.util.EnumMap
import java.util.function.Consumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
/** The Task board like GTNH Planner's: Blocked, To do, Doing and Done columns of build jobs, made with Add to Tasks on a card or an Overview Machines row. A click on a card opens its task page: title, notes and the machines to tick off, and on the right its status, priority and what it waits on. */
class ClientDialogTasks(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 600, 320) {
    companion object {
        const val HEAD_H = 20
        const val CARD_H = 36
        const val GAP = 6
        const val SIDE_W = 160
        const val NOTES_H = 56
        const val THING_H = 26

        /** Adds machines of one kind on the open page to that task, or to a new one when it is null, and says so. */
        fun addToTasks(task: Task?, machine: String, nodeIds: Collection<String>) {
            val to = task ?: CoreTasks.newTask(Status.TODO, tr("tasks.build", machine))
            CoreTasks.addMachines(to, CoreStorage.getInstance().pageManager.activePage.id, machine, nodeIds)
            save()
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.task_added", machine, to.title))
        }

        /** Saves the board and tells open web pages, whose Task board then reads it again. */
        fun save() {
            CoreStorage.getInstance().saveForCurrentContext()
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
            return if (min < 1) tr("tasks.just_now") else if (min < 60) tr("tasks.minutes_ago", min) else if (min < 1440) tr("tasks.hours_ago", min / 60) else tr("tasks.days_ago", min / 1440)
        }
    }

    val scrolls = EnumMap<Status, ClientDialog.Scroll>(Status::class.java).apply { for (s in Status.entries) put(s, ClientDialog.Scroll()) }
    val thingScroll = ClientDialog.Scroll()
    val sideScroll = ClientDialog.Scroll()
    val titleBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.tasks.title_hint"), 80)
    /** The task whose page is open, or null for the board. */
    var shown: Task? = null
    /** Its notes, made when its page is first drawn. */
    var notes: ClientGuiWidgets.BoardEditBox? = null
    var renaming = Toggle.OFF
    /** The card under a held mouse button, or null; it is dragged once the mouse goes past DRAG_SLOP. */
    var pressed: Task? = null
    var dragging = Toggle.OFF
    var pressX = 0.0
    var pressY = 0.0
    var dragX = 0.0
    var dragY = 0.0
    /** Each column's left edge and the width they share, as drawn last. */
    val colX = IntArray(Status.entries.size)
    var colW = 0

    fun open() {
        CoreTasks.reloadIfOld()
        visible = Toggle.ON
        shown = null
        notes = null
        renaming = Toggle.OFF
        pressed = null
        dragging = Toggle.OFF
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
        if (renaming == Toggle.ON && !titleBox.isFocused) finishRename()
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
        if (dragging == Toggle.ON) {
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
        if (dragging == Toggle.ON && column(dragX) == s && s != pressed!!.status) k.g.renderOutline(x, y, w, h, Theme.SELECTED)
    }

    /** Title and priority on top; below, a waiting mark while it waits on an unfinished task, and the ticked things. */
    fun drawCard(k: Kit, t: Task, x: Int, y: Int, w: Int, h: Int) {
        if (dragging == Toggle.ON && t === pressed) {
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
        val backHov = k.hit(x + 4, y + 2, k.font.width(board) + 8, 16, ::back)
        val end = k.text(" / ", k.text(board, x + 8, y + 6, if (backHov) Theme.TEXT else Theme.MUTED), y + 6, Theme.FAINT)
        k.text(columnName(t.status), end, y + 6, Theme.TEXT)
        k.closeBox(x + w - 18, y + 3, ::back)
        val sx = x + w - SIDE_W - 10
        val lx = x + 14
        val lw = sx - 14 - lx
        val top = y + 30
        if (renaming == Toggle.ON) { k.input(titleBox, lx, top, lw, 18) }
        else {
            val hov = k.hit(lx, top, lw, 18, ::startRename)
            k.g.pose().pushPose()
            k.g.pose().translate(lx.toFloat(), (top + 3).toFloat(), 0f)
            k.g.pose().scale(1.5f, 1.5f, 1f)
            k.text(k.fit(t.title, lw * 2 / 3), 0, 0, if (hov) Theme.SELECTED else Theme.TEXT)
            k.g.pose().popPose()
        }
        k.text(tr("tasks.notes"), lx, top + 26, Theme.MUTED)
        val box = notes?.takeIf { it.width == lw } ?: ClientGuiWidgets.BoardEditBox(Minecraft.getInstance().font, lx, top + 38, lw, NOTES_H, Component.translatable("gui.gtcalcboard.tasks.notes_hint"), Component.empty()).also {
            it.setCharacterLimit(2000)
            it.value = notes?.value ?: t.notes
            notes = it
        }
        if (!box.isFocused && box.value != t.notes) box.value = t.notes
        box.x = lx
        box.y = top + 38
        box.render(k.g, k.mouseX, k.mouseY, 0f)
        val ticked = CoreTasks.ticked(t)
        val ty = top + 38 + NOTES_H + 10
        k.text(tr("tasks.things", ticked, t.things.size), lx, ty, Theme.MUTED)
        k.g.fill(lx, ty + 11, lx + lw, ty + 13, Theme.SLOT)
        if (t.things.isNotEmpty()) k.g.fill(lx, ty + 11, lx + lw * ticked / t.things.size, ty + 13, Theme.POWER)
        val listY = ty + 18
        val listH = Math.max(THING_H, y + h - 26 - listY)
        k.list(thingScroll, t.things, lx, listY, lw, listH, THING_H) { th, _, rx, ry, rw -> drawThing(k, t, th, rx, ry, rw) }
        k.hint(tr("tasks.add_hint"), lx, listY + listH + 6, lw)
        drawSide(k, t, sx, top - 2, SIDE_W, y + h - 8 - top)
    }

    /** A tick box, the machine with its count from its page's Overview, the page (or why it is gone), and Show. */
    fun drawThing(k: Kit, t: Task, th: Thing, x: Int, y: Int, w: Int) {
        val gone = CoreTasks.gone(th)
        val count = CoreTasks.count(th)
        k.checkbox("", x + 2, y, 20, THING_H, th.ticked) { tick(t, th) }
        CoreTasks.firstNode(th)?.machineIcon?.let { k.g.renderItem(stackOf(it), x + 24, y + (THING_H - 16) / 2) }
        val textX = x + 44
        val showX = x + w - 44
        k.text(k.fit(if (count == null) th.machine else "$count× ${th.machine}", showX - textX - 4), textX, y + 3, if (gone != null) Theme.FAINT else if (th.ticked == Toggle.ON) Theme.MUTED else Theme.TEXT)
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
            val addHov = k.hit(ix, cy, k.font.width(tr("tasks.add_waiting")) + 4, 12, if (candidates.isEmpty()) null else Runnable {
                openMenu(ix, addY + 12) { m ->
                    for (o in candidates) {
                        m.add(o.title) {
                            CoreTasks.waitOn(t, o)
                            save()
                        }
                    }
                }
            })
            k.text(tr("tasks.add_waiting"), ix, cy + 2, if (candidates.isEmpty()) Theme.FAINT else if (addHov) Theme.TEXT else Theme.INPUT)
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
            k.textRight(k.fit(if (days < 1) tr("tasks.in_column_today", columnName(t.status)) else tr("tasks.in_column_days", columnName(t.status), days), iw - 30), ix + iw, cy + 12, Theme.MUTED)
            k.button(tr("tasks.delete_task"), ix, cy + 30, iw, 16, Kit.Style.DANGER) { confirmDelete(t) }
            cy + 30 + 16 + 8
        }
    }

    /** A field that opens a menu of choices under itself. */
    fun dropdown(k: Kit, x: Int, y: Int, w: Int, mark: String, markColor: Int, label: String, choices: Consumer<ClientDialog.Menu>) {
        val hov = k.hit(x, y, w, 16) { openMenu(x, y + 16, choices) }
        k.box(x, y, w, 16, if (hov) Theme.CARD_LINE else Theme.SLOT, if (hov) Theme.HOVER_LINE else Theme.SLOT_LINE)
        k.text(label, k.text(mark, x + 5, y + 4, markColor) + 4, y + 4, Theme.TEXT)
        k.textRight("▾", x + w - 5, y + 4, Theme.MUTED)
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
        thingScroll.toTop()
        sideScroll.toTop()
    }

    fun back() {
        leaveTask()
        shown = null
    }

    /** Keeps the typed title and notes of the open task page. */
    fun leaveTask() {
        if (renaming == Toggle.ON) finishRename()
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
        renaming = Toggle.ON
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
        renaming = Toggle.OFF
        titleBox.isFocused = false
    }

    /** Opens the thing's page with its machines in view and selected. */
    fun show(th: Thing) {
        close()
        parent.openPage(th.pageId)
        val ids = th.nodeIds.filter { parent.graph.findNodeById(it) != null }
        parent.selectionModel.clear()
        parent.selectionModel.selectedNodeIds.addAll(ids)
        parent.actionHandler.showNodes(ids)
    }

    /** The column under that x, or null. */
    fun column(mx: Double) = Status.entries.firstOrNull { mx >= colX[it.ordinal] && mx < colX[it.ordinal] + colW + GAP }

    // ---------------------------------------------------------------- mouse and keys
    override fun enter() { if (renaming == Toggle.ON) finishRename() }
    override val focusedWidget: GuiEventListener? get() = notes?.takeIf { it.isFocused } ?: super.focusedWidget

    override fun tick() {
        titleBox.tick()
        notes?.tick()
    }

    /** The notes take clicks inside them; a click anywhere else leaves them and keeps what was typed. */
    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        pressX = mouseX
        dragX = mouseX
        pressY = mouseY
        dragY = mouseY
        val box = notes
        if (box != null && menu.open == Toggle.OFF) {
            box.isFocused = box.mouseClicked(mouseX, mouseY, button)
            if (box.isFocused) {
                titleBox.isFocused = false
                return true
            }
            keepNotes()
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double, screenWidth: Int, screenHeight: Int): Boolean {
        notes?.takeIf { it.isFocused }?.let { return it.mouseDragged(mouseX, mouseY, button, dragX, dragY) }
        if (pressed == null) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY, screenWidth, screenHeight)
        this.dragX = mouseX
        this.dragY = mouseY
        if (ClientGui.pastSlop(pressX, pressY, mouseX, mouseY)) dragging = Toggle.ON
        return true
    }

    /** A click without a drag opens the task; a drag drops it in the column under the mouse. */
    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        notes?.mouseReleased(mouseX, mouseY, button)
        val t = pressed ?: return super.mouseReleased(mouseX, mouseY, button)
        pressed = null
        val target = column(mouseX)
        if (dragging == Toggle.OFF) { openTask(t) }
        else if (target != null && target != t.status) { moveTo(t, target) }
        dragging = Toggle.OFF
        return true
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) = notes?.takeIf { it.isMouseOver(mouseX, mouseY) }?.mouseScrolled(mouseX, mouseY, delta) ?: super.mouseScrolled(mouseX, mouseY, delta)

    /** Esc leaves the notes or the title first, then goes from a task page back to the board, then closes. K closes, as it opens. */
    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        val esc = keyCode == GLFW.GLFW_KEY_ESCAPE
        notes?.takeIf { it.isFocused }?.let {
            if (esc) {
                it.isFocused = false
                keepNotes()
            }
            else { it.keyPressed(keyCode, scanCode, modifiers) }
            return true
        }
        if (renaming == Toggle.ON && esc) {
            renaming = Toggle.OFF
            titleBox.isFocused = false
            return true
        }
        if (shown != null && esc && menu.open == Toggle.OFF) {
            back()
            return true
        }
        if (renaming == Toggle.OFF && keyCode == GLFW.GLFW_KEY_K) {
            close()
            return true
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun charTyped(codePoint: Char, modifiers: Int) = notes?.takeIf { it.isFocused }?.charTyped(codePoint, modifiers) ?: super.charTyped(codePoint, modifiers)
}
