package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreTasks.*;
import com.gtceu.calcboard.client.ClientDialog.Kit;
import com.gtceu.calcboard.client.ClientGui.Theme;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientDialog.tr;
/** The Task board like GTNH Planner's: Blocked, To do, Doing and Done columns of build jobs, made with Add to Tasks on a card or an Overview Machines row. A click on a card opens its task page: title, notes and the machines to tick off, and on the right its status, priority and what it waits on. */
public class ClientDialogTasks extends ClientDialog.Popup {
    private static final int HEAD_H = 20, CARD_H = 36, GAP = 6, SIDE_W = 160, NOTES_H = 56, THING_H = 26;
    private final Map<Status, ClientDialog.Scroll> scrolls = new EnumMap<>(Status.class);
    private final ClientDialog.Scroll thingScroll = new ClientDialog.Scroll();
    private final EditBox titleBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.tasks.title_hint"), 80);
    /** The task whose page is open, or null for the board. */
    private Task shown;
    /** Its notes, made when its page is first drawn. */
    private ClientGuiWidgets.BoardEditBox notes;
    private Toggle renaming = Toggle.OFF;
    /** The card under a held mouse button, or null; it is dragged once the mouse goes past DRAG_SLOP. */
    private Task pressed;
    private Toggle dragging = Toggle.OFF;
    private double pressX, pressY, dragX, dragY;
    /** Each column's left edge and the width they share, as drawn last. */
    private final int[] colX = new int[Status.values().length];
    private int colW;

    public ClientDialogTasks(ClientGuiScreen parent) {
        super(parent, 600, 320);
        for (Status s : Status.values()) scrolls.put(s, new ClientDialog.Scroll());
    }

    public void open() {
        CoreTasks.reloadIfOld();
        visible = Toggle.ON;
        shown = null;
        notes = null;
        renaming = Toggle.OFF;
        pressed = null;
        dragging = Toggle.OFF;
    }

    @Override public void close() {
        leaveTask();
        super.close();
    }

    /** Adds machines of one kind on the open page to that task, or to a new one when it is null, and says so. */
    static void addToTasks(Task task, String machine, Collection<String> nodeIds) {
        Task to = task != null ? task : CoreTasks.newTask(Status.TODO, tr("tasks.build", machine));
        CoreTasks.addMachines(to, CoreStorage.getInstance().pageManager.getActivePage().id, machine, nodeIds);
        save();
        ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.task_added", machine, to.title));
    }

    private static void save() { CoreStorage.getInstance().saveForCurrentContext(); }
    private static String columnName(Status s) { return tr("tasks.column_" + lower(s.name())); }
    private static String priorityName(Priority p) { return tr("tasks.priority_" + lower(p.name())); }

    private static int color(Status s) {
        return switch (s) {
            case BLOCKED -> Theme.PROBLEM;
            case TODO -> Theme.MUTED;
            case DOING -> Theme.INPUT;
            case DONE -> Theme.POWER;
        };
    }

    /** More bars, more urgent. */
    private static String mark(Priority p) {
        return switch (p) {
            case LOW -> "—";
            case MEDIUM -> "=";
            case HIGH -> "≡";
        };
    }

    private static int color(Priority p) {
        return switch (p) {
            case LOW -> Theme.MUTED;
            case MEDIUM -> Theme.CAUTION;
            case HIGH -> Theme.PROBLEM;
        };
    }

    /** "52m ago". */
    private static String ago(long since) {
        long min = (System.currentTimeMillis() - since) / 60_000;
        return min < 1 ? tr("tasks.just_now") : min < 60 ? tr("tasks.minutes_ago", min) : min < 1440 ? tr("tasks.hours_ago", min / 60) : tr("tasks.days_ago", min / 1440);
    }

    // ---------------------------------------------------------------- drawing
    @Override public void renderModal(ClientDialog.ModalContext context) {
        fitSize(parent.width - 40, parent.height - 40);
        super.renderModal(context);
    }

    @Override protected void draw(Kit k, int x, int y) {
        if (renaming == Toggle.ON && !titleBox.isFocused()) finishRename();
        if (shown != null) {
            drawTask(k, shown, x, y);
            return;
        }
        frame(k, x, y, tr("tasks.title"));
        colW = (w - 20 - GAP * (colX.length - 1)) / colX.length;
        for (Status s : Status.values()) {
            colX[s.ordinal()] = x + 10 + s.ordinal() * (colW + GAP);
            drawColumn(k, s, colX[s.ordinal()], y + 26, colW, h - 26 - 18);
        }
        if (dragging == Toggle.ON) {
            int gx = (int) dragX - colW / 2, gy = (int) dragY - 8;
            k.box(gx, gy, colW - 6, CARD_H - 6, Theme.CARD, Theme.SELECTED);
            k.text(k.fit(pressed.title, colW - 16), gx + 5, gy + 5, Theme.TEXT);
        }
        hint(k, tr("tasks.hint"));
    }

    private void drawColumn(Kit k, Status s, int x, int y, int w, int h) {
        var tasks = CoreTasks.tasks.stream().filter(t -> t.status == s).toList();
        k.box(x, y, w, HEAD_H, Theme.BAR, Theme.LINE);
        int end = k.text("●", x + 6, y + 6, color(s));
        end = k.text(columnName(s), end + 4, y + 6, Theme.TEXT);
        k.text(String.valueOf(tasks.size()), end + 6, y + 6, Theme.FAINT);
        k.button("+", x + w - 17, y + 3, 14, 14, () -> {
            openTask(CoreTasks.newTask(s, tr("tasks.new")));
            startRename();
            save();
        });
        k.list(scrolls.get(s), tasks, x, y + HEAD_H + 2, w, h - HEAD_H - 2, CARD_H, (t, i, rx, ry, rw) -> drawCard(k, t, rx + 3, ry + 3, rw - 6, CARD_H - 6));
        if (dragging == Toggle.ON && column(dragX) == s && s != pressed.status) k.g.renderOutline(x, y, w, h, Theme.SELECTED);
    }

    /** Title and priority on top; below, a waiting mark while it waits on an unfinished task, and the ticked things. */
    private void drawCard(Kit k, Task t, int x, int y, int w, int h) {
        if (dragging == Toggle.ON && t == pressed) {
            k.g.renderOutline(x, y, w, h, Theme.CARD_LINE);
            return;
        }
        k.rightHit(x, y, w, h, () -> openTaskMenu(t));
        boolean hov = k.hit(x, y, w, h, () -> pressed = t);
        k.box(x, y, w, h, Theme.CARD, Theme.CARD_LINE);
        if (hov) Theme.hoverBox(k.g, x, y, w, h);
        int markX = k.textRight(mark(t.priority), x + w - 5, y + 5, color(t.priority));
        k.text(k.fit(t.title, markX - x - 10), x + 5, y + 5, Theme.TEXT);
        if (CoreTasks.waiting(t)) k.text(tr("tasks.waiting"), x + 5, y + h - 11, Theme.CAUTION);
        int ticked = CoreTasks.ticked(t);
        if (!t.things.isEmpty()) k.textRight("✓ " + ticked + "/" + t.things.size(), x + w - 5, y + h - 11, ticked == t.things.size() ? Theme.POWER : Theme.MUTED);
    }

    /** The task page: breadcrumb, title, notes and things on the left; status, priority, links, facts and Delete on the right. */
    private void drawTask(Kit k, Task t, int x, int y) {
        k.frame(x, y, w, h, "");
        String board = tr("tasks.board");
        boolean backHov = k.hit(x + 4, y + 2, k.font.width(board) + 8, 16, this::back);
        int end = k.text(board, x + 8, y + 6, backHov ? Theme.TEXT : Theme.MUTED);
        end = k.text(" / ", end, y + 6, Theme.FAINT);
        k.text(columnName(t.status), end, y + 6, Theme.TEXT);
        k.closeBox(x + w - 18, y + 3, this::back);
        int sx = x + w - SIDE_W - 10, lx = x + 14, lw = sx - 14 - lx, top = y + 30;
        if (renaming == Toggle.ON) { k.input(titleBox, lx, top, lw, 18); }
        else {
            boolean hov = k.hit(lx, top, lw, 18, this::startRename);
            k.g.pose().pushPose();
            k.g.pose().translate(lx, top + 3, 0);
            k.g.pose().scale(1.5f, 1.5f, 1);
            k.text(k.fit(t.title, lw * 2 / 3), 0, 0, hov ? Theme.SELECTED : Theme.TEXT);
            k.g.pose().popPose();
        }
        k.text(tr("tasks.notes"), lx, top + 26, Theme.MUTED);
        if (notes == null || notes.getWidth() != lw) {
            String value = notes == null ? t.notes : notes.getValue();
            notes = new ClientGuiWidgets.BoardEditBox(Minecraft.getInstance().font, lx, top + 38, lw, NOTES_H, Component.translatable("gui.gtcalcboard.tasks.notes_hint"), Component.empty());
            notes.setCharacterLimit(2000);
            notes.setValue(value);
        }
        notes.setX(lx);
        notes.setY(top + 38);
        notes.render(k.g, k.mouseX, k.mouseY, 0);
        int ticked = CoreTasks.ticked(t), ty = top + 38 + NOTES_H + 10;
        k.text(tr("tasks.things", ticked, t.things.size()), lx, ty, Theme.MUTED);
        k.g.fill(lx, ty + 11, lx + lw, ty + 13, Theme.SLOT);
        if (!t.things.isEmpty()) k.g.fill(lx, ty + 11, lx + lw * ticked / t.things.size(), ty + 13, Theme.POWER);
        int listY = ty + 18, listH = Math.max(THING_H, y + h - 26 - listY);
        k.list(thingScroll, t.things, lx, listY, lw, listH, THING_H, (th, i, rx, ry, rw) -> drawThing(k, t, th, rx, ry, rw));
        k.hint(tr("tasks.add_hint"), lx, listY + listH + 6, lw);
        drawSide(k, t, sx, top - 2, SIDE_W, y + h - 8 - top);
    }

    /** A tick box, the machine with its count from its page's Overview, the page (or why it is gone), and Show. */
    private void drawThing(Kit k, Task t, Thing th, int x, int y, int w) {
        Gone gone = CoreTasks.gone(th);
        Integer count = CoreTasks.count(th);
        k.checkbox("", x + 2, y, 20, THING_H, th.ticked, () -> tick(t, th));
        CoreModelNode node = CoreTasks.firstNode(th);
        if (node != null && node.getMachineIcon() != null) k.g.renderItem(stackOf(node.getMachineIcon()), x + 24, y + (THING_H - 16) / 2);
        int textX = x + 44, showX = x + w - 44;
        k.text(k.fit(count == null ? th.machine : count + "× " + th.machine, showX - textX - 4), textX, y + 3, gone != null ? Theme.FAINT : th.ticked == Toggle.ON ? Theme.MUTED : Theme.TEXT);
        String where = gone != null ? tr("tasks.gone_" + lower(gone.name())) : tr("tasks.on_page", CoreStorage.PageRegistry.resolvePage(th.pageId).name);
        k.text(k.fit(where, showX - textX - 4), textX, y + 14, gone != null ? Theme.CAUTION : Theme.FAINT);
        k.button(tr("tasks.show"), showX, y + 6, 40, 14, gone == null ? () -> show(th) : null);
    }

    private void drawSide(Kit k, Task t, int x, int y, int w, int h) {
        k.box(x, y, w, h, Theme.CARD, Theme.LINE);
        int ix = x + 8, iw = w - 16, cy = y + 8;
        k.text(tr("tasks.status"), ix, cy, Theme.FAINT);
        dropdown(k, ix, cy + 11, iw, "●", color(t.status), columnName(t.status), m -> { for (Status s : Status.values()) m.add(columnName(s), () -> moveTo(t, s)); });
        cy += 38;
        k.text(tr("tasks.priority"), ix, cy, Theme.FAINT);
        dropdown(k, ix, cy + 11, iw, mark(t.priority), color(t.priority), priorityName(t.priority), m -> {
            for (Priority p : Priority.values()) {
                m.add(mark(p) + " " + priorityName(p), () -> {
                    t.priority = p;
                    save();
                });
            }
        });
        cy += 38;
        k.text(tr("tasks.waiting_on"), ix, cy, Theme.FAINT);
        cy += 12;
        for (String id : List.copyOf(t.waitingOn)) {
            Task other = CoreTasks.find(id);
            if (other == null) continue;
            taskRow(k, other, ix, cy, iw, () -> {
                t.waitingOn.remove(id);
                save();
            });
            cy += 13;
        }
        var candidates = CoreTasks.tasks.stream().filter(o -> o != t && !t.waitingOn.contains(o.id) && !CoreTasks.waitsOn(o, t, new HashSet<>())).toList();
        int addY = cy;
        boolean addHov = k.hit(ix, cy, k.font.width(tr("tasks.add_waiting")) + 4, 12, candidates.isEmpty() ? null : () -> openMenu(ix, addY + 12, m -> {
            for (Task o : candidates) {
                m.add(o.title, () -> {
                    t.waitingOn.add(o.id);
                    save();
                });
            }
        }));
        k.text(tr("tasks.add_waiting"), ix, cy + 2, candidates.isEmpty() ? Theme.FAINT : addHov ? Theme.TEXT : Theme.INPUT);
        cy += 20;
        k.text(tr("tasks.unblocks"), ix, cy, Theme.FAINT);
        cy += 12;
        var unblocks = CoreTasks.unblocks(t);
        if (unblocks.isEmpty()) k.text(tr("tasks.nothing_waits"), ix, cy + 2, Theme.FAINT);
        for (Task o : unblocks) {
            taskRow(k, o, ix, cy, iw, null);
            cy += 13;
        }
        cy = Math.max(cy + 20, y + h - 56);
        k.text(tr("tasks.made"), ix, cy, Theme.FAINT);
        k.textRight(ago(t.made), ix + iw, cy, Theme.MUTED);
        long days = (System.currentTimeMillis() - t.statusSince) / 86_400_000L;
        k.text(tr("tasks.time"), ix, cy + 12, Theme.FAINT);
        k.textRight(k.fit(days < 1 ? tr("tasks.in_column_today", columnName(t.status)) : tr("tasks.in_column_days", columnName(t.status), days), iw - 30), ix + iw, cy + 12, Theme.MUTED);
        k.button(tr("tasks.delete_task"), ix, y + h - 22, iw, 16, Kit.Style.DANGER, () -> confirmDelete(t));
    }

    /** A field that opens a menu of choices under itself. */
    private void dropdown(Kit k, int x, int y, int w, String mark, int markColor, String label, Consumer<ClientDialog.Menu> choices) {
        boolean hov = k.hit(x, y, w, 16, () -> openMenu(x, y + 16, choices));
        k.box(x, y, w, 16, hov ? Theme.CARD_LINE : Theme.SLOT, hov ? Theme.HOVER_LINE : Theme.SLOT_LINE);
        int end = k.text(mark, x + 5, y + 4, markColor);
        k.text(label, end + 4, y + 4, Theme.TEXT);
        k.textRight("▾", x + w - 5, y + 4, Theme.MUTED);
    }

    /** Another task: its column's dot and title, a click opens it, and ✕ runs remove when there is one. */
    private void taskRow(Kit k, Task o, int x, int y, int w, Runnable remove) {
        int nameW = remove == null ? w : w - 12;
        boolean hov = k.hit(x, y, nameW, 12, () -> openTask(o));
        int end = k.text("●", x, y + 2, color(o.status));
        k.text(k.fit(o.title, nameW - (end - x) - 4), end + 4, y + 2, hov ? Theme.TEXT : Theme.MUTED);
        if (remove != null) k.text("✕", x + w - 8, y + 2, k.hit(x + w - 10, y, 10, 12, remove) ? Theme.PROBLEM : Theme.FAINT);
    }

    // ---------------------------------------------------------------- changes
    private void openTaskMenu(Task t) {
        openMenu(menu -> {
            for (Status s : Status.values()) { if (s != t.status) menu.add(tr("tasks.move_to", columnName(s)), () -> moveTo(t, s)); }
            menu.addDanger(tr("tasks.delete"), () -> confirmDelete(t));
        });
    }

    private void confirmDelete(Task t) {
        parent.dialogManager.openConfirm(tr("tasks.delete_title"), tr("tasks.delete_desc", t.title), tr("tasks.delete"), () -> {
            if (shown == t) back();
            CoreTasks.delete(t);
            save();
        });
    }

    private void moveTo(Task t, Status s) {
        CoreTasks.move(t, s);
        save();
    }

    private void tick(Task t, Thing th) {
        CoreTasks.tick(t, th);
        save();
    }

    /** Opens a task's page in place of the board. */
    void openTask(Task t) {
        leaveTask();
        shown = t;
        thingScroll.toTop();
    }

    private void back() {
        leaveTask();
        shown = null;
    }

    /** Keeps the typed title and notes of the open task page. */
    private void leaveTask() {
        if (renaming == Toggle.ON) finishRename();
        keepNotes();
        notes = null;
    }

    private void keepNotes() {
        if (shown == null || notes == null || notes.getValue().equals(shown.notes)) return;
        shown.notes = notes.getValue();
        save();
    }

    private void startRename() {
        renaming = Toggle.ON;
        titleBox.setValue(shown.title);
        titleBox.setFocused(true);
        titleBox.moveCursorToEnd();
        titleBox.setHighlightPos(0);
    }

    /** An empty title keeps the old one. */
    private void finishRename() {
        String typed = titleBox.getValue().trim();
        if (!typed.isEmpty() && !typed.equals(shown.title)) {
            shown.title = typed;
            save();
        }
        renaming = Toggle.OFF;
        titleBox.setFocused(false);
    }

    /** Opens the thing's page with its machines in view and selected. */
    private void show(Thing th) {
        close();
        parent.openPage(th.pageId);
        var ids = th.nodeIds.stream().filter(id -> parent.getGraph().findNodeById(id) != null).toList();
        parent.selectionModel.clear();
        parent.selectionModel.selectedNodeIds.addAll(ids);
        parent.actionHandler.showNodes(ids);
    }

    /** The column under that x, or null. */
    private Status column(double mx) {
        for (Status s : Status.values()) { if (mx >= colX[s.ordinal()] && mx < colX[s.ordinal()] + colW + GAP) return s; }
        return null;
    }

    // ---------------------------------------------------------------- mouse and keys
    @Override protected void enter() { if (renaming == Toggle.ON) finishRename(); }
    @Override public GuiEventListener getFocusedWidget() { return notes != null && notes.isFocused() ? notes : super.getFocusedWidget(); }

    @Override public void tick() {
        titleBox.tick();
        if (notes != null) notes.tick();
    }

    /** The notes take clicks inside them; a click anywhere else leaves them and keeps what was typed. */
    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        pressX = dragX = mouseX;
        pressY = dragY = mouseY;
        if (notes != null && menu.open == Toggle.OFF) {
            notes.setFocused(notes.mouseClicked(mouseX, mouseY, button));
            if (notes.isFocused()) {
                titleBox.setFocused(false);
                return true;
            }
            keepNotes();
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
        if (notes != null && notes.isFocused()) return notes.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        if (pressed == null) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY, screenWidth, screenHeight);
        this.dragX = mouseX;
        this.dragY = mouseY;
        if (ClientGui.pastSlop(pressX, pressY, mouseX, mouseY)) dragging = Toggle.ON;
        return true;
    }

    /** A click without a drag opens the task; a drag drops it in the column under the mouse. */
    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (notes != null) notes.mouseReleased(mouseX, mouseY, button);
        Task t = pressed;
        pressed = null;
        if (t == null) return super.mouseReleased(mouseX, mouseY, button);
        Status target = column(mouseX);
        if (dragging == Toggle.OFF) { openTask(t); }
        else if (target != null && target != t.status) { moveTo(t, target); }
        dragging = Toggle.OFF;
        return true;
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) { return notes != null && notes.isMouseOver(mouseX, mouseY) ? notes.mouseScrolled(mouseX, mouseY, delta) : super.mouseScrolled(mouseX, mouseY, delta); }

    /** Esc leaves the notes or the title first, then goes from a task page back to the board, then closes. K closes, as it opens. */
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean esc = keyCode == GLFW.GLFW_KEY_ESCAPE;
        if (notes != null && notes.isFocused()) {
            if (esc) {
                notes.setFocused(false);
                keepNotes();
            }
            else { notes.keyPressed(keyCode, scanCode, modifiers); }
            return true;
        }
        if (renaming == Toggle.ON && esc) {
            renaming = Toggle.OFF;
            titleBox.setFocused(false);
            return true;
        }
        if (shown != null && esc && menu.open == Toggle.OFF) {
            back();
            return true;
        }
        if (renaming == Toggle.OFF && keyCode == GLFW.GLFW_KEY_K) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public boolean charTyped(char codePoint, int modifiers) { return notes != null && notes.isFocused() ? notes.charTyped(codePoint, modifiers) : super.charTyped(codePoint, modifiers); }
}
