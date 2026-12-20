package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import com.gtceu.calcboard.client.ClientGui.Theme;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.lwjgl.glfw.GLFW;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
/** Manages modal dialogs, their lifecycles, rendering order, and input event routing for ClientGuiScreen. */
public class ClientDialog {
    private final ClientGuiScreen screen;
    /** Open modals, top first. */
    private final Deque<Modal> active = new ArrayDeque<>();
    private final List<Modal> allModals = new ArrayList<>();
    public final ClientTutorialUi.Welcome welcomeDialog = new ClientTutorialUi.Welcome();
    private final ClientTutorialUi.Launcher tutorialLauncherDialog = new ClientTutorialUi.Launcher();
    public ClientDialogPages.QuickSwitcher quickPageSwitcherDialog;
    public ClientDialogBlueprints.TemplateClone templateCloneDialog;
    public ClientSearchDialog searchDialog;
    public ClientDialogMachine machineConfigDialog;
    public ClientDialogMachine.Picker machineSelectorDialog;
    public ClientTutorialUi.Guide guideDialog;
    private Confirm confirmDialog;
    public ClientTutorialUi.ExitConfirm tutorialExitDialog;
    public ClientDialogAllPages allPagesDialog;
    public ClientDialogBlueprints blueprintsDialog;
    public ClientDialogTasks tasksDialog;
    public ClientDialogEdit.Box boxEditDialog;
    public ClientDialogEdit.Note noteEditDialog;
    public ClientDialogTools.Settings settingsDialog;
    public ClientDialogTools.AutoConnect autoConnectDialog;
    public ClientDialogPages.PatternBinding patternBindingDialog;
    public ClientDialogJunction junctionSupplyDialog;
    private ClientDialogPages.SourceSearch crossPageSourceSearchDialog;
    private ClientDialogEdit.TargetRate targetOutputRateDialog;
    public ClientDialogPages.Settings pageSettingsDialog;
    public ClientDialogTools.BatchRun batchRunDialog;
    private ClientDialogEdit.SwapOre swapOreDialog;
    public ClientDialog(ClientGuiScreen screen) { this.screen = screen; }

    public void init() {
        if (quickPageSwitcherDialog == null) quickPageSwitcherDialog = new ClientDialogPages.QuickSwitcher(screen);
        if (templateCloneDialog == null) templateCloneDialog = new ClientDialogBlueprints.TemplateClone(screen);
        if (searchDialog == null) searchDialog = new ClientSearchDialog(screen);
        if (machineConfigDialog == null) machineConfigDialog = new ClientDialogMachine(screen);
        if (guideDialog == null) guideDialog = new ClientTutorialUi.Guide(screen);
        if (confirmDialog == null) confirmDialog = new Confirm(screen);
        if (tutorialExitDialog == null) tutorialExitDialog = new ClientTutorialUi.ExitConfirm(screen);
        if (allPagesDialog == null) allPagesDialog = new ClientDialogAllPages(screen);
        if (blueprintsDialog == null) blueprintsDialog = new ClientDialogBlueprints(screen);
        if (tasksDialog == null) tasksDialog = new ClientDialogTasks(screen);
        if (boxEditDialog == null) boxEditDialog = new ClientDialogEdit.Box(screen);
        if (noteEditDialog == null) noteEditDialog = new ClientDialogEdit.Note(screen);
        if (settingsDialog == null) settingsDialog = new ClientDialogTools.Settings(screen);
        if (autoConnectDialog == null) autoConnectDialog = new ClientDialogTools.AutoConnect(screen);
        if (patternBindingDialog == null) patternBindingDialog = new ClientDialogPages.PatternBinding(screen);
        if (junctionSupplyDialog == null) junctionSupplyDialog = new ClientDialogJunction(screen);
        if (crossPageSourceSearchDialog == null) crossPageSourceSearchDialog = new ClientDialogPages.SourceSearch(screen);
        if (targetOutputRateDialog == null) targetOutputRateDialog = new ClientDialogEdit.TargetRate(screen);
        if (pageSettingsDialog == null) pageSettingsDialog = new ClientDialogPages.Settings(screen);
        if (batchRunDialog == null) batchRunDialog = new ClientDialogTools.BatchRun(screen);
        if (swapOreDialog == null) swapOreDialog = new ClientDialogEdit.SwapOre(screen);
        welcomeDialog.screen = screen;
        tutorialLauncherDialog.screen = screen;
        allModals.clear();
        for (Modal modal : new Modal[] {quickPageSwitcherDialog, templateCloneDialog, welcomeDialog, tutorialLauncherDialog, settingsDialog, allPagesDialog, guideDialog, searchDialog, machineSelectorDialog, machineConfigDialog, tutorialExitDialog, blueprintsDialog, tasksDialog, boxEditDialog, noteEditDialog, autoConnectDialog, patternBindingDialog, junctionSupplyDialog, crossPageSourceSearchDialog, targetOutputRateDialog, pageSettingsDialog, batchRunDialog, swapOreDialog, confirmDialog}) { trackModal(modal); }
    }

    private void trackModal(Modal modal) { if (modal != null && !allModals.contains(modal)) allModals.add(modal); }

    /** Opens a dialog created in init(); does nothing if init() has not run yet. */
    private <T extends Modal> void show(T modal, Consumer<T> opener) {
        if (modal == null) return;
        opener.accept(modal);
        push(modal);
    }

    /** Opens a dialog, creating it first if needed, and returns it so the caller can keep it. */
    private <T extends Modal> T show(T modal, Supplier<T> factory, Consumer<T> opener) {
        if (modal == null) {
            modal = factory.get();
            trackModal(modal);
        }
        opener.accept(modal);
        push(modal);
        return modal;
    }

    private void push(Modal modal) {
        active.remove(modal);
        active.push(modal);
    }

    private void prune() { active.removeIf(modal -> !modal.isVisible()); }

    /** Adds dialogs that opened themselves, and returns the top one. */
    private Modal syncActiveModals() {
        prune();
        for (Modal modal : allModals) { if (modal.isVisible() && !active.contains(modal)) push(modal); }
        return active.peekFirst();
    }

    public void markDirty() { if (allPagesDialog != null) allPagesDialog.markDirty(); }
    public boolean isAnyModalOpen() { return syncActiveModals() != null; }

    public GuiEventListener getActiveFocusedWidget() {
        Modal top = syncActiveModals();
        return top != null ? top.getFocusedWidget() : null;
    }

    public void renderModals(GuiGraphics graphics, int width, int height, int mouseX, int mouseY, float partialTicks) {
        syncActiveModals();
        if (active.isEmpty()) return;
        if (active.stream().anyMatch(Modal::requiresBackdropDim)) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 500.0f);
            graphics.fill(0, 0, width, height, Theme.SHADE);
            graphics.pose().popPose();
        }
        ModalContext context = new ModalContext(graphics, width, height, mouseX, mouseY, partialTicks);
        // Only the top one sees the mouse, so nothing under it lights up or shows a tooltip.
        ModalContext covered = new ModalContext(graphics, width, height, OFF_SCREEN, OFF_SCREEN, partialTicks);
        // Each open pop-up sits a layer above the one under it, so items in a lower one never show through.
        graphics.pose().pushPose();
        var it = active.descendingIterator();
        while (it.hasNext()) {
            Modal modal = it.next();
            if (modal.isVisible()) modal.renderModal(modal == active.peekFirst() ? context : covered);
            graphics.pose().translate(0, 0, 400.0f);
        }
        graphics.pose().popPose();
    }

    public boolean handleMouseClicked(double mouseX, double mouseY, int button, int width, int height) {
        Modal top = syncActiveModals();
        if (top == null) return false;
        if (!top.mouseClicked(mouseX, mouseY, button, width, height) && top.closesOnOutsideClick()) { active.pop().close(); }
        return true;
    }

    public boolean handleMouseReleased(double mouseX, double mouseY, int button) {
        Modal top = syncActiveModals();
        return top != null && top.mouseReleased(mouseX, mouseY, button);
    }

    public boolean handleMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int width, int height) {
        Modal top = syncActiveModals();
        return top != null && top.mouseDragged(mouseX, mouseY, button, dragX, dragY, width, height);
    }

    public boolean handleMouseScrolled(double mouseX, double mouseY, double delta) {
        Modal top = syncActiveModals();
        return top != null && top.mouseScrolled(mouseX, mouseY, delta);
    }

    public boolean handleKeyPressed(int keyCode, int scanCode, int modifiers) {
        Modal top = syncActiveModals();
        return top != null && top.keyPressed(keyCode, scanCode, modifiers);
    }

    public boolean handleCharTyped(char codePoint, int modifiers) {
        Modal top = syncActiveModals();
        return top != null && top.charTyped(codePoint, modifiers);
    }

    public void tick() {
        syncActiveModals();
        for (Modal modal : active) modal.tick();
    }

    public void closeAllDialogs() {
        while (!active.isEmpty()) active.pop().close();
        for (Modal modal : allModals) { if (modal.isVisible()) modal.close(); }
    }

    public void destroy() {
        closeAllDialogs();
        if (searchDialog != null) searchDialog.destroy();
    }

    public void openSettingsDialog() { openSettingsDialog(null); }
    public void openSettingsDialog(ClientDialogTools.Settings.SettingsTab tab) { show(settingsDialog, d -> d.openTab(tab)); }
    public void openAllPages(ClientDialogAllPages.Tab tab) { show(allPagesDialog, d -> d.open(tab)); }
    public void openBlueprints(ClientDialogBlueprints.Tab tab) { show(blueprintsDialog, d -> d.open(tab)); }
    public void openTasks() { show(tasksDialog, ClientDialogTasks::open); }
    public void openExportFolder(String folderPath) { show(blueprintsDialog, d -> d.openExportFolder(folderPath)); }
    /** Asks before doing something that can't be undone. */
    public void openConfirm(String title, String message, String button, Runnable action) { show(confirmDialog, d -> d.open(title, message, button, action)); }

    /** Moves pages to the Archive. Pages already in it are deleted for good, after asking. */
    public void openDeletePagesDialog(List<String> pageIds) {
        var archived = new ArrayList<String>();
        var rest = new ArrayList<String>();
        for (String id : pageIds) (CoreStoragePages.isArchived(CoreStorage.PageRegistry.resolvePage(id)) ? archived : rest).add(id);
        if (!rest.isEmpty()) {
            ClientDialogPages.delete(screen, rest, Toggle.OFF);
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.archived", rest.size()));
        }
        if (archived.isEmpty()) return;
        String message = archived.size() == 1 ? text("gui.gtcalcboard.page_delete.desc", CoreStorage.PageRegistry.resolvePage(archived.get(0)).name) : text("gui.gtcalcboard.dialog.delete_multiple_pages_desc", archived.size());
        openConfirm(text("gui.gtcalcboard.page_delete.title"), message, text("gui.gtcalcboard.page_delete.confirm"), () -> ClientDialogPages.delete(screen, archived, Toggle.ON));
    }

    public void openJunctionSupplyDialog(CoreModelNode node) { if (node != null) show(junctionSupplyDialog, d -> d.open(node)); }
    public void openTutorialExitDialog(int targetPageIndex) { show(tutorialExitDialog, d -> d.openForSwitch(targetPageIndex)); }
    public void openTutorialExitDialogForNewPage() { show(tutorialExitDialog, ClientTutorialUi.ExitConfirm::openForCreateNewPage); }
    public void openQuickPageSwitcher() { quickPageSwitcherDialog = show(quickPageSwitcherDialog, () -> new ClientDialogPages.QuickSwitcher(screen), ClientDialogPages.QuickSwitcher::open); }
    public void openTemplateCloneDialog(CoreStoragePages.Page page) { templateCloneDialog = show(templateCloneDialog, () -> new ClientDialogBlueprints.TemplateClone(screen), d -> d.open(page)); }

    public void openMachineSelectorDialog(CoreModelNode node) {
        if (node == null) return;
        machineSelectorDialog = show(machineSelectorDialog, () -> new ClientDialogMachine.Picker(screen), d -> d.open(node));
    }

    public void openAutoConnectDialog() { autoConnectDialog = show(autoConnectDialog, () -> new ClientDialogTools.AutoConnect(screen), ClientDialogTools.AutoConnect::open); }
    public void openRecipeSwitchDialog(CoreModelNode node) { show(searchDialog, d -> d.openForSwitch(node)); }
    /** {@code module} is the module card whose page holds the slot, or null for a slot on this page. */
    public void openSwapOreDialog(CoreSolverOres.OreSlot slot, CoreModelNode module) { show(swapOreDialog, d -> d.open(slot, module)); }
    public void openMachineConfigDialog(CoreModelNode node) { openMachineConfigDialog(node, null, null); }
    public void openMachineConfigDialog(CoreModelNode node, CoreCatalogAddon.Category initialCategory) { openMachineConfigDialog(node, initialCategory, null); }

    public void openMachineConfigDialog(CoreModelNode node, CoreCatalogAddon.Category initialCategory, Runnable onCloseCallback) {
        if (node == null) return;
        if (machineConfigDialog == null) {
            machineConfigDialog = new ClientDialogMachine(screen);
            trackModal(machineConfigDialog);
        }
        ClientTutorial.INSTANCE.onMachineConfigOpened();
        CoreModelGraph graph = screen.getGraph();
        machineConfigDialog.open(node, initialCategory, () -> {
            if (graph != null && graph.isShared(node)) graph.syncSharedHardware(node);
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            if (onCloseCallback != null) onCloseCallback.run();
        });
        push(machineConfigDialog);
    }

    public void openBoxEditDialog(CoreModelBox box) {
        if (box == null) return;
        boxEditDialog = show(boxEditDialog, () -> new ClientDialogEdit.Box(screen), d -> d.open(box));
    }

    public void openNoteEditDialog(CoreModelBox.Note note) {
        if (note == null) return;
        noteEditDialog = show(noteEditDialog, () -> new ClientDialogEdit.Note(screen), d -> d.open(note));
    }

    public void openTargetOutputRateDialog(CoreModelNode node, int outputIndex) {
        if (node == null) return;
        targetOutputRateDialog = show(targetOutputRateDialog, () -> new ClientDialogEdit.TargetRate(screen), d -> d.open(node, outputIndex));
    }

    public void openTutorialLauncher() { show(tutorialLauncherDialog, ClientTutorialUi.Launcher::open); }

    public void openPageSettingsDialog(CoreStoragePages.Page page) {
        if (page == null) return;
        pageSettingsDialog = show(pageSettingsDialog, () -> new ClientDialogPages.Settings(screen), d -> d.open(page));
    }

    public void openBatchRunCalculator(CoreModelRecipe.Stack preselected, Side side) { batchRunDialog = show(batchRunDialog, () -> new ClientDialogTools.BatchRun(screen), d -> d.open(preselected, side)); }
    public void openCrossPageSourceSearchDialog(CoreModelNode consumerNode, String initialPageId, String initialNodeId, java.util.function.BiConsumer<String, String> onSelect) { crossPageSourceSearchDialog = show(crossPageSourceSearchDialog, () -> new ClientDialogPages.SourceSearch(screen), d -> d.open(consumerNode, initialPageId, initialNodeId, onSelect)); }
    /** A mouse position that is over nothing. */
    private static final int OFF_SCREEN = -10_000;
    /** True if the point is inside the box, edges included. */
    static boolean inside(double mx, double my, int x, int y, int w, int h) { return mx >= x && mx <= x + w && my >= y && my <= y + h; }
    static String tr(String key, Object... args) { return text("gui.gtcalcboard." + key, args); }
    /** A tooltip line in a Theme colour. */
    static Component line(String s, int color) { return Component.literal(s).withStyle(style -> style.withColor(color & 0xFFFFFF)); }
    /** A tooltip line like "Amount: 12": a grey label and a coloured value. */
    static Component line(String label, String value, int color) { return line(label + ": ", Theme.MUTED).copy().append(line(value, color)); }

    /**
     * Draws pop-up parts in the Theme colours and remembers what each one does when clicked.
     * Call begin() at the start of every draw, draw the parts with their actions, and let click() handle the mouse:
     * positions are worked out once, while drawing.
     */
    public static final class Kit {
        public enum Style { NORMAL, PRIMARY, DANGER }
        private record Hit(int x, int y, int w, int h, int button, Runnable action) {}
        private record Field(EditBox box, int x, int y, int w, int h) {}
        private final List<Hit> hits = new ArrayList<>();
        private final List<Field> fields = new ArrayList<>();
        private final List<Scroll> scrolls = new ArrayList<>();
        /** The list whose rows are being drawn: nothing outside it can be hovered or clicked. */
        private Scroll clip;
        /** The list whose scroll bar is being dragged, and how far down its bar the mouse holds it. */
        private Scroll dragged;
        private double grab;
        /** Tooltip for what is under the mouse; a Popup draws it last. */
        List<Component> tooltip;
        /** How lists clip their rows; the machine settings, drawn scaled, set their own. */
        public Clipper scissor = ClientGui.Scissor::enableScissor;
        public GuiGraphics g;
        public Font font;
        public int mouseX, mouseY;

        public Kit begin(GuiGraphics graphics, int mouseX, int mouseY) {
            hits.clear();
            fields.clear();
            scrolls.clear();
            tooltip = null;
            this.g = graphics;
            this.font = Minecraft.getInstance().font;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
            return this;
        }

        public boolean hover(int x, int y, int w, int h) { return inside(mouseX, mouseY, x, y, w, h) && (clip == null || inside(mouseX, mouseY, clip.x, clip.y, clip.w, clip.h)); }
        /** Makes a box clickable without drawing it. A null action is ignored. Returns whether it is hovered. */
        public boolean hit(int x, int y, int w, int h, Runnable action) { return hit(x, y, w, h, GLFW.GLFW_MOUSE_BUTTON_LEFT, action); }
        /** The same for the right mouse button. */
        boolean rightHit(int x, int y, int w, int h, Runnable action) { return hit(x, y, w, h, GLFW.GLFW_MOUSE_BUTTON_RIGHT, action); }

        private boolean hit(int x, int y, int w, int h, int button, Runnable action) {
            if (action != null) {
                int top = clip == null ? y : Math.max(y, clip.y), bottom = clip == null ? y + h : Math.min(y + h, clip.y + clip.h);
                hits.add(new Hit(x, top, w, bottom - top, button, action));
            }
            return hover(x, y, w, h);
        }

        /** Runs the topmost clickable under the mouse, as drawn last frame. */
        public boolean click(double mx, double my) { return click(mx, my, GLFW.GLFW_MOUSE_BUTTON_LEFT); }

        public boolean click(double mx, double my, int button) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                for (Field f : fields) f.box.setFocused(inside(mx, my, f.x, f.y, f.w, f.h));
                if (focused() != null) {
                    focused().onClick(mx, my);
                    return true;
                }
                for (Scroll s : scrolls) {
                    if (!s.overBar(mx, my)) continue;
                    dragged = s;
                    int thumb = s.thumbY();
                    grab = my >= thumb && my <= thumb + s.thumbH() ? my - thumb : s.thumbH() / 2.0;
                    return drag(my);
                }
            }
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (hit.button == button && inside(mx, my, hit.x, hit.y, hit.w, hit.h)) {
                    clickSound(1.0F);
                    hit.action.run();
                    return true;
                }
            }
            return false;
        }

        /** Turns the wheel over a list. */
        boolean scroll(double mx, double my, double delta) {
            for (Scroll s : scrolls) {
                if (!inside(mx, my, s.x, s.y, s.w, s.h)) continue;
                s.moveTo(s.offset - (int) Math.round(delta * s.step));
                return true;
            }
            return false;
        }

        /** Moves the scroll bar that was pressed. */
        boolean drag(double my) {
            if (dragged == null) return false;
            dragged.moveTo((int) Math.round((my - grab - dragged.y) * dragged.max() / (dragged.h - dragged.thumbH())));
            return true;
        }

        boolean release() {
            boolean was = dragged != null;
            dragged = null;
            return was;
        }

        /** A scrolling list with striped rows, wheel and draggable bar. Keep one Scroll per list. */
        <T> void list(Scroll s, List<T> items, int x, int y, int w, int h, int rowH, RowDrawer<T> rows) {
            box(x, y, w, h, Theme.SLOT, Theme.SLOT_LINE);
            s.place(x + 1, y + 1, w - 2, h - 2, rowH, items.size() * rowH);
            int rowW = s.max() > 0 ? s.w - Scroll.BAR_W : s.w;
            scissor.enable(g, s.x, s.y, s.x + s.w, s.y + s.h);
            clip = s;
            for (int i = s.offset / rowH; i < items.size() && i * rowH < s.offset + s.h; i++) {
                int rowY = s.y + i * rowH - s.offset;
                if (i % 2 == 1) g.fill(s.x, rowY, s.x + rowW, rowY + rowH, Theme.alpha(Theme.CARD, 0xA0));
                rows.draw(items.get(i), i, s.x, rowY, rowW);
            }
            clip = null;
            g.disableScissor();
            bar(s);
        }

        /** Content of any height that scrolls, with no frame or stripes: draw gets the y to start at and returns where it ended. That height counts from the next frame on. */
        void area(Scroll s, int x, int y, int w, int h, int step, IntUnaryOperator draw) {
            s.place(x, y, w, h, step, s.total);
            scissor.enable(g, x, y, x + w, y + h);
            clip = s;
            s.total = draw.applyAsInt(y - s.offset) - y + s.offset;
            clip = null;
            g.disableScissor();
            s.moveTo(s.offset);
            bar(s);
        }

        /** The scroll bar along the right edge, when there is more than fits. */
        private void bar(Scroll s) {
            if (s.max() > 0) {
                int barX = s.x + s.w - Scroll.BAR_W;
                boolean hov = dragged == s || s.overBar(mouseX, mouseY);
                g.fill(barX + 1, s.y, s.x + s.w, s.y + s.h, Theme.BAR);
                g.fill(barX + 2, s.thumbY(), s.x + s.w - 1, s.thumbY() + s.thumbH(), hov ? Theme.MUTED : Theme.HOVER_LINE);
            }
            scrolls.add(s);
        }

        /** Draws a text box made by {@link ClientGuiDock#newField}. In a Popup, clicks and keys then reach it by themselves. */
        void input(EditBox box, int x, int y, int w, int h) {
            ClientGuiDock.field(g, box, x, y, w, h, mouseX, mouseY, 0);
            fields.add(new Field(box, x, y, w, h));
        }

        /** The text box that has the keyboard, or null. */
        EditBox focused() {
            for (Field f : fields) if (f.box.isFocused()) return f.box;
            return null;
        }

        /** The text, cut off with ".." when it is wider than that. */
        String fit(String s, int w) { return font.width(s) <= w ? s : font.plainSubstrByWidth(s, Math.max(0, w - font.width(".."))) + ".."; }
        /** The faint line at the bottom of a pop-up that says what a click and the keys do. */
        void hint(String s, int x, int y, int w) { text(fit(s, w), x, y, Theme.FAINT); }

        public void box(int x, int y, int w, int h, int fill, int border) {
            g.fill(x, y, x + w, y + h, fill);
            g.renderOutline(x, y, w, h, border);
        }

        /** The pop-up itself: dimmed board, panel and a title bar 20 high. */
        void frame(int x, int y, int w, int h, String title) {
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), Theme.SHADE);
            panel(x, y, w, h);
            box(x, y, w, 20, Theme.BAR, Theme.LINE);
            g.drawString(font, title, x + 8, y + 6, Theme.TEXT, false);
        }

        /** A plain panel, for the pop-up body or an inner section. */
        public void panel(int x, int y, int w, int h) { box(x, y, w, h, Theme.PANEL, Theme.LINE); }
        public boolean button(String label, int x, int y, int w, int h, Runnable action) { return button(label, x, y, w, h, Style.NORMAL, action); }

        /** A null action draws the button switched off: faint and without hover. */
        public boolean button(String label, int x, int y, int w, int h, Style style, Runnable action) {
            if (action == null) {
                box(x, y, w, h, Theme.PANEL, Theme.LINE);
                textCenter(label, x + w / 2, y + (h - 8) / 2, Theme.FAINT);
                return false;
            }
            boolean hov = hit(x, y, w, h, action);
            int accent = switch (style) {
                case PRIMARY -> Theme.POWER;
                case DANGER -> Theme.PROBLEM;
                case NORMAL -> hov ? Theme.HOVER_LINE : Theme.CARD_LINE;
            };
            box(x, y, w, h, hov ? Theme.CARD_LINE : Theme.CARD, accent);
            g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, style == Style.NORMAL || hov ? Theme.TEXT : accent);
            return hov;
        }

        /** A button that is lit while it is the current choice: tabs, chips and toggles. */
        public boolean tab(String label, int x, int y, int w, int h, Toggle selected, Runnable action) {
            boolean hov = hit(x, y, w, h, action);
            box(x, y, w, h, selected == Toggle.ON || hov ? Theme.CARD_LINE : Theme.CARD, selected == Toggle.ON ? Theme.SELECTED : hov ? Theme.HOVER_LINE : Theme.CARD_LINE);
            g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, selected == Toggle.ON ? Theme.SELECTED : hov ? Theme.TEXT : Theme.MUTED);
            return hov;
        }

        /** The 14x14 close box, usually at x + width - 18, y + 3. */
        boolean closeBox(int x, int y, Runnable action) {
            boolean hov = hit(x, y, 14, 14, action);
            g.drawCenteredString(font, "✕", x + 7, y + 3, hov ? Theme.PROBLEM : Theme.MUTED);
            return hov;
        }

        public boolean checkbox(String label, int x, int y, int w, int h, Toggle checked, Runnable action) {
            boolean hov = hit(x, y, w, h, action);
            int by = y + (h - 12) / 2;
            box(x + 4, by, 12, 12, Theme.SLOT, checked == Toggle.ON ? Theme.POWER : hov ? Theme.HOVER_LINE : Theme.SLOT_LINE);
            if (checked == Toggle.ON) g.drawCenteredString(font, "✔", x + 10, by + 2, Theme.POWER);
            g.drawString(font, label, x + 22, y + (h - 8) / 2, hov ? Theme.TEXT : Theme.MUTED, false);
            return hov;
        }

        /** A list row background: lit when selected, lighter when hovered. */
        boolean row(int x, int y, int w, int h, Toggle selected, Runnable action) {
            boolean hov = hit(x, y, w, h, action);
            if (selected == Toggle.ON || hov) g.fill(x, y, x + w, y + h, selected == Toggle.ON ? Theme.CARD_LINE : Theme.ROW_HOVER);
            if (selected == Toggle.ON) g.fill(x, y, x + 2, y + h, Theme.SELECTED);
            return hov;
        }

        /** Returns where the text ends, to write on from there. */
        public int text(String s, int x, int y, int color) { return g.drawString(font, s, x, y, color, false); }
        public void textCenter(String s, int centerX, int y, int color) { g.drawString(font, s, centerX - font.width(s) / 2, y, color, false); }

        /** Returns where the text starts. */
        public int textRight(String s, int right, int y, int color) {
            int x = right - font.width(s);
            g.drawString(font, s, x, y, color, false);
            return x;
        }
    }

    @FunctionalInterface
    interface RowDrawer<T> { void draw(T item, int index, int x, int y, int w); }

    /** How a Kit clips a list to its box. */
    @FunctionalInterface
    interface Clipper { void enable(GuiGraphics g, int x1, int y1, int x2, int y2); }

    /** Where a {@link Kit#list} or {@link Kit#area} is, how high its content is and how far it is scrolled, in pixels. A wheel notch moves it one step. */
    static final class Scroll {
        private static final int BAR_W = 6;
        private int x, y, w, h, step, total, offset;

        private void place(int x, int y, int w, int h, int step, int total) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.step = step;
            this.total = total;
            moveTo(offset);
        }

        private int max() { return Math.max(0, total - h); }
        private int thumbH() { return Math.max(14, h * h / total); }
        private int thumbY() { return y + (h - thumbH()) * offset / max(); }
        private void moveTo(int offset) { this.offset = clamp(offset, 0, max()); }
        private boolean overBar(double mx, double my) { return max() > 0 && inside(mx, my, x + w - BAR_W, y, BAR_W, h); }
        void toTop() { offset = 0; }
        int offset() { return offset; }
        void by(int pixels) { moveTo(offset + pixels); }
        /** Scrolls just far enough to show that row of a list. */
        void show(int row) { show(row * step, step); }
        /** Scrolls just far enough to show the part from top down, that high. */
        void show(int top, int height) { moveTo(clamp(top, top + height - h, offset)); }
    }

    /**
     * A centred pop-up: keeps the open flag, the Kit and the size, and sends the mouse and the keys to the parts drawn:
     * buttons, lists, text boxes and the right-click menu. Esc closes it and Enter runs {@link #enter}.
     * Subclasses set w and h and draw themselves in draw().
     */
    abstract static class Popup implements Modal {
        protected final ClientGuiScreen parent;
        protected final Kit kit = new Kit();
        final Menu menu = new Menu();
        protected Toggle visible = Toggle.OFF;
        protected int w, h;

        protected Popup(ClientGuiScreen parent, int w, int h) {
            this.parent = parent;
            this.w = w;
            this.h = h;
        }

        protected int x() { return (parent.width - w) / 2; }
        protected int y() { return (parent.height - h) / 2; }

        /** Call before drawing: this size, or less on a small window. */
        protected void fitSize(int maxW, int maxH) {
            w = Math.min(maxW, parent.width - 16);
            h = Math.min(maxH, parent.height - 16);
        }

        @Override public boolean isVisible() { return visible == Toggle.ON; }

        @Override public void close() {
            visible = Toggle.OFF;
            menu.open = Toggle.OFF;
        }

        @Override public void renderModal(ModalContext context) {
            if (visible == Toggle.OFF) return;
            boolean busy = menu.open == Toggle.ON;
            draw(kit.begin(context.graphics(), busy ? OFF_SCREEN : context.mouseX(), busy ? OFF_SCREEN : context.mouseY()), x(), y());
            if (kit.tooltip != null) ClientRenderTooltips.Board.renderComponentTooltip(kit.g, kit.font, kit.tooltip, kit.mouseX, kit.mouseY);
            menu.render(kit.g, kit.font, context.mouseX(), context.mouseY());
        }

        protected abstract void draw(Kit k, int x, int y);

        /** The frame with its title and close button. */
        protected void frame(Kit k, int x, int y, String title) {
            k.frame(x, y, w, h, title);
            k.closeBox(x + w - 18, y + 3, this::close);
        }

        /** The hint line along the bottom of the frame. Leave 16 free for it. */
        protected void hint(Kit k, String s) { k.hint(s, x() + 10, y() + h - 12, w - 20); }

        /** Opens a right-click menu at the mouse; the filler adds its rows. */
        protected void openMenu(Consumer<Menu> filler) { openMenu(kit.mouseX, kit.mouseY, filler); }

        /** The same with its top left corner there, as under a dropdown field. */
        protected void openMenu(int x, int y, Consumer<Menu> filler) {
            filler.accept(menu.clear());
            menu.openAt(x, y, 4, parent.width - 4, parent.height - 4);
        }

        /** What the Enter key does: the main button. */
        protected void enter() {}
        @Override public GuiEventListener getFocusedWidget() { return kit.focused(); }
        /** Clicks go to the menu or the parts drawn; any click inside the pop-up is swallowed. */
        @Override public boolean mouseClicked(double mouseX, double mouseY, int button) { return visible == Toggle.ON && (menu.mouseClicked(mouseX, mouseY) || kit.click(mouseX, mouseY, button) || inside(mouseX, mouseY, x(), y(), w, h)); }

        @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (menu.open == Toggle.OFF) kit.scroll(mouseX, mouseY, delta);
            return true;
        }

        @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) { return kit.drag(mouseY); }
        @Override public boolean mouseReleased(double mouseX, double mouseY, int button) { return kit.release(); }

        @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                if (menu.open == Toggle.ON) menu.open = Toggle.OFF;
                else close();
            }
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { enter(); }
            else if (kit.focused() != null) { kit.focused().keyPressed(keyCode, scanCode, modifiers); }
            return true;
        }

        @Override public boolean charTyped(char codePoint, int modifiers) { return kit.focused() != null && kit.focused().charTyped(codePoint, modifiers); }
    }

    /** Asks before something that can't be undone. Enter does it; Esc or a click outside cancels. */
    private static final class Confirm extends Popup {
        private String title, message, button;
        private Runnable action;
        Confirm(ClientGuiScreen parent) { super(parent, 320, 115); }

        void open(String title, String message, String button, Runnable action) {
            this.title = title;
            this.message = message;
            this.button = button;
            this.action = action;
            fitSize(320, 115);
            visible = Toggle.ON;
        }

        @Override protected void enter() {
            close();
            action.run();
        }

        @Override public boolean closesOnOutsideClick() { return true; }

        @Override protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, title);
            k.g.renderOutline(x, y, w, h, Theme.PROBLEM);
            int lineY = y + 28;
            for (var part : k.font.split(Component.literal(message), w - 24)) {
                k.g.drawString(k.font, part, x + 12, lineY, Theme.MUTED, false);
                lineY += 11;
            }
            int btnW = (w - 32) / 2, btnY = y + h - 30;
            k.button(text("gui.gtcalcboard.cancel"), x + 12, btnY, btnW, 20, this::close);
            k.button(button, x + w - btnW - 12, btnY, btnW, 20, Kit.Style.DANGER, this::enter);
        }
    }

    /** A small right-click menu at the mouse, kept inside the given edges. Red rows delete. */
    static final class Menu {
        private static final int ROW_H = 14;
        private record Item(String label, Toggle danger, Runnable action) {}
        private final List<Item> items = new ArrayList<>();
        private int x, y, w;
        Toggle open = Toggle.OFF;

        Menu clear() {
            items.clear();
            open = Toggle.OFF;
            return this;
        }

        Menu add(String label, Runnable action) {
            items.add(new Item(label, Toggle.OFF, action));
            return this;
        }

        Menu addDanger(String label, Runnable action) {
            items.add(new Item(label, Toggle.ON, action));
            return this;
        }

        void openAt(double mouseX, double mouseY, int left, int right, int bottom) {
            Font font = Minecraft.getInstance().font;
            w = 100;
            for (Item it : items) w = Math.max(w, font.width(it.label()) + 16);
            x = clamp(right - w, left, (int) mouseX);
            y = Math.min((int) mouseY, bottom - height());
            open = items.isEmpty() ? Toggle.OFF : Toggle.ON;
        }

        private int height() { return items.size() * ROW_H + 4; }

        private int rowAt(double mouseX, double mouseY) {
            if (mouseX < x || mouseX > x + w || mouseY < y + 2) return -1;
            int row = (int) (mouseY - y - 2) / ROW_H;
            return row < items.size() ? row : -1;
        }

        void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (open == Toggle.OFF) return;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 420.0f);
            graphics.fill(x, y, x + w, y + height(), Theme.PANEL);
            graphics.renderOutline(x, y, w, height(), Theme.CARD_LINE);
            int hovered = rowAt(mouseX, mouseY);
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                int ry = y + 2 + i * ROW_H;
                if (i == hovered) Theme.hoverBox(graphics, x + 2, ry, w - 4, ROW_H);
                int color = it.danger() == Toggle.ON ? Theme.PROBLEM : i == hovered ? Theme.TEXT : Theme.MUTED;
                graphics.drawString(font, it.label(), x + 6, ry + 3, color, false);
            }
            graphics.pose().popPose();
        }

        /** While open it takes every click: a row runs, anything else just closes the menu. */
        boolean mouseClicked(double mouseX, double mouseY) {
            if (open == Toggle.OFF) return false;
            int row = rowAt(mouseX, mouseY);
            open = Toggle.OFF;
            if (row >= 0) {
                clickSound(1.0F);
                items.get(row).action().run();
            }
            return true;
        }
    }

    /** Standard contract for all interactive modal dialogs on the board canvas. */
    public interface Modal {
        boolean isVisible();
        void close();
        void renderModal(ModalContext context);
        default GuiEventListener getFocusedWidget() { return null; }
        default boolean mouseClicked(double mouseX, double mouseY, int button) { return false; }
        default boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) { return mouseClicked(mouseX, mouseY, button); }
        default boolean mouseReleased(double mouseX, double mouseY, int button) { return false; }
        default boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) { return false; }
        default boolean mouseScrolled(double mouseX, double mouseY, double delta) { return false; }

        default boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode != GLFW.GLFW_KEY_ESCAPE) return false;
            close();
            return true;
        }

        default boolean charTyped(char codePoint, int modifiers) { return false; }
        default void tick() {}
        default boolean requiresBackdropDim() { return false; }
        default boolean closesOnOutsideClick() { return false; }
    }

    /** Immutable rendering context passed to modal dialogs. */
    public record ModalContext(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY, float partialTicks) {}
}
