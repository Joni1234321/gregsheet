package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreTasks.*;
import com.gtceu.calcboard.client.ClientDialog.Kit;
import com.gtceu.calcboard.client.ClientGui.Theme;
import java.util.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientDialog.tr;
/** The Task board: Blocked, To do, Doing and Done columns of build jobs, made with Add to Tasks on a card or an Overview Machines row. */
public class ClientDialogTasks extends ClientDialog.Popup {
    private static final int HEAD_H = 20, CARD_H = 36, GAP = 6;
    private final Map<Status, ClientDialog.Scroll> scrolls = new EnumMap<>(Status.class);
    private final EditBox renameBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.tasks.title_hint"), 80);
    /** The task whose title is being typed, or null. */
    private Task renaming;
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
        visible = Toggle.ON;
        renaming = null;
        pressed = null;
        dragging = Toggle.OFF;
    }

    @Override public void close() {
        if (renaming != null) finishRename();
        super.close();
    }

    /** Adds machines of one kind on the open page to their task, and says so. */
    static void addToTasks(String machine, Collection<String> nodeIds) {
        Task task = CoreTasks.addMachines(CoreStorage.getInstance().pageManager.getActivePage(), machine, nodeIds);
        save();
        ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.task_added", machine, title(task)));
    }

    /** A machine task without a title of its own reads "Build 3× Centrifuge", following the count. */
    static String title(Task t) { return t.title.isEmpty() ? tr("tasks.build", t.total, t.machine) : t.title; }
    private static void save() { CoreStorage.getInstance().saveForCurrentContext(); }
    private static String columnName(Status s) { return tr("tasks.column_" + lower(s.name())); }

    private static int color(Status s) {
        return switch (s) {
            case BLOCKED -> Theme.PROBLEM;
            case TODO -> Theme.MUTED;
            case DOING -> Theme.INPUT;
            case DONE -> Theme.POWER;
        };
    }

    // ---------------------------------------------------------------- drawing
    @Override public void renderModal(ClientDialog.ModalContext context) {
        fitSize(parent.width - 40, parent.height - 40);
        super.renderModal(context);
    }

    @Override protected void draw(Kit k, int x, int y) {
        if (renaming != null && !renameBox.isFocused()) finishRename();
        frame(k, x, y, tr("tasks.title"));
        colW = (w - 20 - GAP * (colX.length - 1)) / colX.length;
        for (Status s : Status.values()) {
            colX[s.ordinal()] = x + 10 + s.ordinal() * (colW + GAP);
            drawColumn(k, s, colX[s.ordinal()], y + 26, colW, h - 26 - 18);
        }
        if (dragging == Toggle.ON) {
            int gx = (int) dragX - colW / 2, gy = (int) dragY - 8;
            k.box(gx, gy, colW - 6, CARD_H - 6, Theme.CARD, Theme.SELECTED);
            k.text(k.fit(title(pressed), colW - 16), gx + 5, gy + 5, Theme.TEXT);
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
            startRename(CoreTasks.newTask(s, tr("tasks.new")));
            save();
        });
        k.list(scrolls.get(s), tasks, x, y + HEAD_H + 2, w, h - HEAD_H - 2, CARD_H, (t, i, rx, ry, rw) -> drawCard(k, t, rx + 3, ry + 3, rw - 6, CARD_H - 6));
        if (dragging == Toggle.ON && column(dragX) == s && s != pressed.status) k.g.renderOutline(x, y, w, h, Theme.SELECTED);
    }

    /** Title on top, then the tick count, its page (or why it is gone) and − / +. A task whose page or machines are gone is greyed. */
    private void drawCard(Kit k, Task t, int x, int y, int w, int h) {
        if (dragging == Toggle.ON && t == pressed) {
            k.g.renderOutline(x, y, w, h, Theme.CARD_LINE);
            return;
        }
        Gone gone = CoreTasks.gone(t);
        k.rightHit(x, y, w, h, () -> openTaskMenu(t));
        boolean hov = k.hit(x, y, w, h, () -> pressed = t);
        k.box(x, y, w, h, Theme.CARD, Theme.CARD_LINE);
        if (hov) Theme.hoverBox(k.g, x, y, w, h);
        if (t == renaming) { k.input(renameBox, x + 2, y + 2, w - 4, 13); }
        else { k.text(k.fit(title(t), w - 10), x + 5, y + 5, gone == null ? Theme.TEXT : Theme.FAINT); }
        int end = k.text("✓ " + t.done + "/" + t.total, x + 5, y + h - 11, gone != null ? Theme.FAINT : t.done == t.total ? Theme.POWER : Theme.MUTED);
        k.button("−", x + w - 29, y + h - 14, 12, 12, t.done > 0 ? () -> changeDone(t, -1) : null);
        k.button("+", x + w - 15, y + h - 14, 12, 12, t.done < t.total ? () -> changeDone(t, 1) : null);
        CoreStoragePages.Page page = CoreStorage.PageRegistry.resolvePage(t.pageId);
        String where = gone != null ? tr("tasks.gone_" + lower(gone.name())) : page != null ? page.name : "";
        k.text(k.fit(where, x + w - 33 - end - 6), end + 6, y + h - 11, gone != null ? Theme.CAUTION : Theme.FAINT);
    }

    // ---------------------------------------------------------------- changes
    private void changeDone(Task t, int step) {
        CoreTasks.setDone(t, t.done + step);
        save();
    }

    private void openTaskMenu(Task t) {
        openMenu(menu -> {
            for (Status s : Status.values()) { if (s != t.status) menu.add(tr("tasks.move_to", columnName(s)), () -> moveTo(t, s)); }
            menu.add(tr("tasks.rename"), () -> startRename(t));
            menu.addDanger(tr("tasks.delete"), () -> parent.dialogManager.openConfirm(tr("tasks.delete_title"), tr("tasks.delete_desc", title(t)), tr("tasks.delete"), () -> {
                CoreTasks.tasks.remove(t);
                save();
            }));
        });
    }

    private void moveTo(Task t, Status s) {
        CoreTasks.move(t, s);
        save();
    }

    private void startRename(Task t) {
        if (renaming != null) finishRename();
        renaming = t;
        renameBox.setValue(title(t));
        renameBox.setFocused(true);
        renameBox.moveCursorToEnd();
        renameBox.setHighlightPos(0);
    }

    /** An empty or unchanged title keeps the old one, so a machine task keeps following its count. */
    private void finishRename() {
        String typed = renameBox.getValue().trim();
        if (!typed.isEmpty() && !typed.equals(title(renaming))) renaming.title = typed;
        renaming = null;
        renameBox.setFocused(false);
        save();
    }

    /** Opens the task's page with its machines in view and selected. A task made by hand is renamed instead. */
    private void show(Task t) {
        if (t.pageId.isEmpty()) {
            startRename(t);
            return;
        }
        if (CoreTasks.gone(t) == Gone.PAGE) {
            ClientGuiWidgets.Notice.problem(Component.translatable("message.gtcalcboard.task_page_gone"));
            return;
        }
        close();
        parent.openPage(t.pageId);
        var ids = t.nodeIds.stream().filter(id -> parent.getGraph().findNodeById(id) != null).toList();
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
    @Override protected void enter() { if (renaming != null) finishRename(); }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        pressX = dragX = mouseX;
        pressY = dragY = mouseY;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
        if (pressed == null) return super.mouseDragged(mouseX, mouseY, button, dragX, dragY, screenWidth, screenHeight);
        this.dragX = mouseX;
        this.dragY = mouseY;
        if (ClientGui.pastSlop(pressX, pressY, mouseX, mouseY)) dragging = Toggle.ON;
        return true;
    }

    /** A click without a drag shows the task; a drag drops it in the column under the mouse. */
    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        Task t = pressed;
        pressed = null;
        if (t == null) return super.mouseReleased(mouseX, mouseY, button);
        Status target = column(mouseX);
        if (dragging == Toggle.OFF) { show(t); }
        else if (target != null && target != t.status) { moveTo(t, target); }
        dragging = Toggle.OFF;
        return true;
    }

    /** Esc stops renaming before it closes the board; K closes it, as it opens it. */
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (renaming != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            renaming = null;
            renameBox.setFocused(false);
            return true;
        }
        if (renaming == null && keyCode == GLFW.GLFW_KEY_K) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
