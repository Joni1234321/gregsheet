package com.gtceu.calcboard;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * Manages modal dialogs, their lifecycles, rendering order, and input event routing for ClientGuiScreen.
 */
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
    public ClientDialogMachinePicker machineSelectorDialog;
    public ClientTutorialUi.Guide guideDialog;
    public ClientDialogPages.DeleteConfirm deletePageDialog;
    public ClientTutorialUi.ExitConfirm tutorialExitDialog;
    public ClientDialogTotals globalBalanceDialog;
    public ClientDialogParts multiblockBOMDialog;
    public ClientDialogBlueprints.Export exportBlueprintDialog;
    public ClientDialogBlueprints.Import importBlueprintDialog;
    public ClientDialogBlueprints.ExportFolder exportFolderDialog;
    public ClientDialogBlueprints.ImportFolder importFolderDialog;
    public ClientDialogBlueprints.Disk diskBlueprintsDialog;
    public ClientDialogEdit.Box frameEditDialog;
    public ClientDialogEdit.Note noteEditDialog;
    public ClientDialogSettings settingsDialog;
    public ClientDialogAutoConnectFilter autoConnectDialog;
    public ClientDialogPages.PatternBinding patternBindingDialog;
    public ClientDialogJunction junctionSupplyDialog;
    private ClientDialogPages.SourceSearch crossPageSourceSearchDialog;
    private ClientDialogEdit.TargetRate targetOutputRateDialog;
    public ClientDialogPages.Settings pageSettingsDialog;
    public ClientDialogBatchRun batchRunDialog;
    private ClientDialogEdit.SwapOre swapOreDialog;

    public ClientDialog(ClientGuiScreen screen) {
        this.screen = screen;
    }

    public void init() {
        if (quickPageSwitcherDialog == null) quickPageSwitcherDialog = new ClientDialogPages.QuickSwitcher(screen);
        if (templateCloneDialog == null) templateCloneDialog = new ClientDialogBlueprints.TemplateClone(screen);
        if (searchDialog == null) searchDialog = new ClientSearchDialog(screen);
        if (machineConfigDialog == null) machineConfigDialog = new ClientDialogMachine(screen);
        if (guideDialog == null) guideDialog = new ClientTutorialUi.Guide(screen);
        if (deletePageDialog == null) deletePageDialog = new ClientDialogPages.DeleteConfirm(screen);
        if (tutorialExitDialog == null) tutorialExitDialog = new ClientTutorialUi.ExitConfirm(screen);
        if (globalBalanceDialog == null) globalBalanceDialog = new ClientDialogTotals(screen);
        if (multiblockBOMDialog == null) multiblockBOMDialog = new ClientDialogParts(screen);
        if (exportBlueprintDialog == null) exportBlueprintDialog = new ClientDialogBlueprints.Export(screen);
        if (importBlueprintDialog == null) importBlueprintDialog = new ClientDialogBlueprints.Import(screen);
        if (exportFolderDialog == null) exportFolderDialog = new ClientDialogBlueprints.ExportFolder(screen);
        if (importFolderDialog == null) importFolderDialog = new ClientDialogBlueprints.ImportFolder(screen);
        if (diskBlueprintsDialog == null) diskBlueprintsDialog = new ClientDialogBlueprints.Disk(screen);
        if (frameEditDialog == null) frameEditDialog = new ClientDialogEdit.Box(screen);
        if (noteEditDialog == null) noteEditDialog = new ClientDialogEdit.Note(screen);
        if (settingsDialog == null) settingsDialog = new ClientDialogSettings(screen);
        if (autoConnectDialog == null) autoConnectDialog = new ClientDialogAutoConnectFilter(screen);
        if (patternBindingDialog == null) patternBindingDialog = new ClientDialogPages.PatternBinding(screen);
        if (junctionSupplyDialog == null) junctionSupplyDialog = new ClientDialogJunction(screen);
        if (crossPageSourceSearchDialog == null) crossPageSourceSearchDialog = new ClientDialogPages.SourceSearch(screen);
        if (targetOutputRateDialog == null) targetOutputRateDialog = new ClientDialogEdit.TargetRate(screen);
        if (pageSettingsDialog == null) pageSettingsDialog = new ClientDialogPages.Settings(screen);
        if (batchRunDialog == null) batchRunDialog = new ClientDialogBatchRun(screen);
        if (swapOreDialog == null) swapOreDialog = new ClientDialogEdit.SwapOre(screen);
        welcomeDialog.screen = screen;
        tutorialLauncherDialog.screen = screen;

        allModals.clear();
        for (Modal modal : new Modal[] {quickPageSwitcherDialog, templateCloneDialog, welcomeDialog, tutorialLauncherDialog,
                settingsDialog, globalBalanceDialog, multiblockBOMDialog, guideDialog, searchDialog, machineSelectorDialog,
                machineConfigDialog, deletePageDialog, tutorialExitDialog, exportBlueprintDialog, importBlueprintDialog,
                exportFolderDialog, importFolderDialog, diskBlueprintsDialog, frameEditDialog, noteEditDialog, autoConnectDialog,
                patternBindingDialog, junctionSupplyDialog, crossPageSourceSearchDialog, targetOutputRateDialog,
                pageSettingsDialog, batchRunDialog, swapOreDialog}) {
            trackModal(modal);
        }
    }

    private void trackModal(Modal modal) {
        if (modal != null && !allModals.contains(modal)) allModals.add(modal);
    }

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

    private void prune() {
        active.removeIf(modal -> !modal.isVisible());
    }

    /** Adds dialogs that opened themselves, and returns the top one. */
    private Modal syncActiveModals() {
        prune();
        for (Modal modal : allModals) {
            if (modal.isVisible() && !active.contains(modal)) push(modal);
        }
        return active.peekFirst();
    }

    public void markDirty() {
        if (globalBalanceDialog != null) globalBalanceDialog.markDirty();
        if (multiblockBOMDialog != null) multiblockBOMDialog.markDirty();
    }

    public boolean isAnyModalOpen() {
        return syncActiveModals() != null;
    }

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
            graphics.fill(0, 0, width, height, 0x88000000);
            graphics.pose().popPose();
        }
        ModalContext context = new ModalContext(graphics, width, height, mouseX, mouseY, partialTicks);
        // Each open pop-up sits a layer above the one under it, so items in a lower one never show through.
        graphics.pose().pushPose();
        Iterator<Modal> it = active.descendingIterator();
        while (it.hasNext()) {
            Modal modal = it.next();
            if (modal.isVisible()) modal.renderModal(context);
            graphics.pose().translate(0, 0, 400.0f);
        }
        graphics.pose().popPose();
    }

    public boolean handleMouseClicked(double mouseX, double mouseY, int button, int width, int height) {
        Modal top = syncActiveModals();
        if (top == null) return false;
        if (!top.mouseClicked(mouseX, mouseY, button, width, height) && top.closesOnOutsideClick()) {
            active.pop().close();
        }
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
        for (Modal modal : allModals) {
            if (modal.isVisible()) modal.close();
        }
    }

    public void destroy() {
        closeAllDialogs();
        if (searchDialog != null) searchDialog.destroy();
    }

    public void openSettingsDialog() {
        openSettingsDialog(null);
    }

    public void openSettingsDialog(ClientDialogSettings.SettingsTab tab) {
        show(settingsDialog, d -> d.openTab(tab));
    }

    public void openExportFolderDialog(String folderPath) {
        show(exportFolderDialog, d -> d.open(folderPath));
    }

    public void openImportFolderDialog() {
        show(importFolderDialog, d -> d.open());
    }

    public void openImportFolderDialog(CoreStorageBlueprints.FolderBundle pkg) {
        show(importFolderDialog, d -> d.open(pkg));
    }

    public void openDeletePageDialog(int pageIndex, String pageName) {
        show(deletePageDialog, d -> d.open(pageIndex, pageName));
    }

    public void openDeleteMultiplePagesDialog(List<String> pageIds) {
        show(deletePageDialog, d -> d.openMultiple(pageIds));
    }

    public void openJunctionSupplyDialog(CoreModelNode node) {
        if (node != null) show(junctionSupplyDialog, d -> d.open(node));
    }

    public void openTutorialExitDialog(int targetPageIndex) {
        show(tutorialExitDialog, d -> d.openForSwitch(targetPageIndex));
    }

    public void openTutorialExitDialogForNewPage() {
        show(tutorialExitDialog, ClientTutorialUi.ExitConfirm::openForCreateNewPage);
    }

    public void openQuickPageSwitcher() {
        quickPageSwitcherDialog = show(quickPageSwitcherDialog, () -> new ClientDialogPages.QuickSwitcher(screen), ClientDialogPages.QuickSwitcher::open);
    }

    public void openTemplateCloneDialog(CoreStoragePages.Page page) {
        templateCloneDialog = show(templateCloneDialog, () -> new ClientDialogBlueprints.TemplateClone(screen), d -> d.open(page));
    }

    public void openMachineSelectorDialog(CoreModelNode node) {
        if (node == null) return;
        machineSelectorDialog = show(machineSelectorDialog, () -> new ClientDialogMachinePicker(screen), d -> d.open(node));
    }

    public void openAutoConnectDialog() {
        autoConnectDialog = show(autoConnectDialog, () -> new ClientDialogAutoConnectFilter(screen), ClientDialogAutoConnectFilter::open);
    }

    public void openRecipeSwitchDialog(CoreModelNode node) {
        show(searchDialog, d -> d.openForSwitch(node));
    }

    public void openSwapOreDialog(CoreSolverOres.OreSlot slot) {
        show(swapOreDialog, d -> d.open(slot));
    }

    public void openRecipeSearchForSharedFrame(CoreModelBox frame) {
        if (frame != null) show(searchDialog, d -> d.openForSharedFrame(frame));
    }

    public void openRecipeSearchForSharedFrameWithWireContext(CoreModelBox frame, CoreModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, CoreModelRecipe.Stack sourceStack, boolean shiftAutoRatio) {
        if (frame != null) show(searchDialog, d -> d.openForSharedFrame(frame, sourceNode, sourcePortIdx, sourceIsInput, sourceStack, shiftAutoRatio));
    }

    public void openMachineConfigDialog(CoreModelNode node) {
        openMachineConfigDialog(node, null, null);
    }

    public void openMachineConfigDialog(CoreModelNode node, CoreCatalogAddon.Category initialCategory) {
        openMachineConfigDialog(node, initialCategory, null);
    }

    public void openMachineConfigDialog(CoreModelNode node, CoreCatalogAddon.Category initialCategory, Runnable onCloseCallback) {
        if (node == null) return;
        if (machineConfigDialog == null) {
            machineConfigDialog = new ClientDialogMachine(screen);
            trackModal(machineConfigDialog);
        }
        ClientTutorial.INSTANCE.onMachineConfigOpened();
        CoreModelGraph graph = screen.getGraph();
        CoreModelBox frame = graph != null ? graph.findFrameEnclosingNode(node) : null;
        machineConfigDialog.open(node, initialCategory, () -> {
            if (frame != null && frame.isSharedMachineFrame) frame.syncHardwareConfig(node, graph);
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            if (onCloseCallback != null) onCloseCallback.run();
        });
        push(machineConfigDialog);
    }

    public void openSharedFrameConfigDialog(CoreModelBox frame) {
        if (frame == null) return;
        CoreModelGraph graph = screen.getGraph();
        CoreModelNode master = frame.getFirstOperationalNode(graph);
        if (master != null) {
            openMachineConfigDialog(master, null, () -> {
                frame.syncHardwareConfig(master, graph);
                screen.markSummaryDirty();
                screen.rebuildWidgets();
            });
        }
    }

    public void openFrameEditDialog(CoreModelBox frame) {
        if (frame == null) return;
        frameEditDialog = show(frameEditDialog, () -> new ClientDialogEdit.Box(screen), d -> d.open(frame));
    }

    public void openNoteEditDialog(CoreModelBox.Note note) {
        if (note == null) return;
        noteEditDialog = show(noteEditDialog, () -> new ClientDialogEdit.Note(screen), d -> d.open(note));
    }

    public void openTargetOutputRateDialog(CoreModelNode node, int outputIndex) {
        if (node == null) return;
        targetOutputRateDialog = show(targetOutputRateDialog, () -> new ClientDialogEdit.TargetRate(screen), d -> d.open(node, outputIndex));
    }

    public void openTutorialLauncher() {
        show(tutorialLauncherDialog, ClientTutorialUi.Launcher::open);
    }

    public void openPageSettingsDialog(CoreStoragePages.Page page) {
        if (page == null) return;
        pageSettingsDialog = show(pageSettingsDialog, () -> new ClientDialogPages.Settings(screen), d -> d.open(page));
    }

    public void openBatchRunCalculator(CoreModelRecipe.Stack preselected, boolean isInput) {
        batchRunDialog = show(batchRunDialog, () -> new ClientDialogBatchRun(screen), d -> d.open(preselected, isInput));
    }

    public void openCrossPageSourceSearchDialog(CoreModelNode consumerNode, String initialPageId, String initialNodeId, java.util.function.BiConsumer<String, String> onSelect) {
        crossPageSourceSearchDialog = show(crossPageSourceSearchDialog, () -> new ClientDialogPages.SourceSearch(screen), d -> d.open(consumerNode, initialPageId, initialNodeId, onSelect));
    }

    /** True if the point is inside the box, edges included. */
    static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    static void clickSound(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }

    /** The translated text of a full lang key. */
    static String text(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    /**
     * Draws pop-up parts in the Theme colours and remembers what each one does when clicked.
     * Call begin() at the start of every draw, draw the parts with their actions, and let click() handle the mouse:
     * positions are worked out once, while drawing.
     */
    static final class Kit {
        enum Style { NORMAL, PRIMARY, DANGER }

        private record Hit(int x, int y, int w, int h, Runnable action) {}

        private final List<Hit> hits = new ArrayList<>();
        GuiGraphics g;
        Font font;
        int mouseX, mouseY;

        Kit begin(GuiGraphics graphics, int mouseX, int mouseY) {
            hits.clear();
            this.g = graphics;
            this.font = Minecraft.getInstance().font;
            this.mouseX = mouseX;
            this.mouseY = mouseY;
            return this;
        }

        boolean hover(int x, int y, int w, int h) {
            return inside(mouseX, mouseY, x, y, w, h);
        }

        /** Makes a box clickable without drawing it. A null action is ignored. Returns whether it is hovered. */
        boolean hit(int x, int y, int w, int h, Runnable action) {
            if (action != null) hits.add(new Hit(x, y, w, h, action));
            return hover(x, y, w, h);
        }

        /** Runs the topmost clickable under the mouse, as drawn last frame. */
        boolean click(double mx, double my) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (inside(mx, my, hit.x, hit.y, hit.w, hit.h)) {
                    clickSound(1.0F);
                    hit.action.run();
                    return true;
                }
            }
            return false;
        }

        void box(int x, int y, int w, int h, int fill, int border) {
            g.fill(x, y, x + w, y + h, fill);
            g.renderOutline(x, y, w, h, border);
        }

        /** The pop-up itself: dimmed board, panel and a title bar 20 high. */
        void frame(int x, int y, int w, int h, String title) {
            g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0x77000000);
            panel(x, y, w, h);
            box(x, y, w, 20, Theme.BAR, Theme.LINE);
            g.drawString(font, title, x + 8, y + 6, Theme.TEXT, false);
        }

        /** A plain panel, for the pop-up body or an inner section. */
        void panel(int x, int y, int w, int h) {
            box(x, y, w, h, Theme.PANEL, Theme.LINE);
        }

        boolean button(String label, int x, int y, int w, int h, Runnable action) {
            return button(label, x, y, w, h, Style.NORMAL, action);
        }

        /** A null action draws the button switched off: faint and without hover. */
        boolean button(String label, int x, int y, int w, int h, Style style, Runnable action) {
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
        boolean tab(String label, int x, int y, int w, int h, boolean selected, Runnable action) {
            boolean hov = hit(x, y, w, h, action);
            box(x, y, w, h, selected || hov ? Theme.CARD_LINE : Theme.CARD, selected ? Theme.SELECTED : hov ? Theme.HOVER_LINE : Theme.CARD_LINE);
            g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, selected ? Theme.SELECTED : hov ? Theme.TEXT : Theme.MUTED);
            return hov;
        }

        /** The 14x14 close box, usually at x + width - 18, y + 3. */
        boolean closeBox(int x, int y, Runnable action) {
            boolean hov = hit(x, y, 14, 14, action);
            g.drawCenteredString(font, "✕", x + 7, y + 3, hov ? Theme.PROBLEM : Theme.MUTED);
            return hov;
        }

        boolean checkbox(String label, int x, int y, int w, int h, boolean checked, Runnable action) {
            boolean hov = hit(x, y, w, h, action);
            int by = y + (h - 12) / 2;
            box(x + 4, by, 12, 12, Theme.SLOT, checked ? Theme.POWER : hov ? Theme.HOVER_LINE : Theme.SLOT_LINE);
            if (checked) g.drawCenteredString(font, "✔", x + 10, by + 2, Theme.POWER);
            g.drawString(font, label, x + 22, y + (h - 8) / 2, hov ? Theme.TEXT : Theme.MUTED, false);
            return hov;
        }

        /** A list row background: lit when selected, lighter when hovered. */
        boolean row(int x, int y, int w, int h, boolean selected, Runnable action) {
            boolean hov = hit(x, y, w, h, action);
            if (selected || hov) g.fill(x, y, x + w, y + h, selected ? Theme.CARD_LINE : Theme.ROW_HOVER);
            if (selected) g.fill(x, y, x + 2, y + h, Theme.SELECTED);
            return hov;
        }

        void text(String s, int x, int y, int color) {
            g.drawString(font, s, x, y, color, false);
        }

        void textCenter(String s, int centerX, int y, int color) {
            g.drawString(font, s, centerX - font.width(s) / 2, y, color, false);
        }

        void textRight(String s, int right, int y, int color) {
            g.drawString(font, s, right - font.width(s), y, color, false);
        }
    }

    /**
     * A centred pop-up: keeps the open flag, the Kit and the size, and sends clicks to the parts drawn.
     * Subclasses set w and h and draw themselves in draw().
     */
    abstract static class Popup implements Modal {
        protected final ClientGuiScreen parent;
        protected final Kit kit = new Kit();
        protected boolean visible;
        protected int w, h;

        protected Popup(ClientGuiScreen parent, int w, int h) {
            this.parent = parent;
            this.w = w;
            this.h = h;
        }

        protected int x() { return (parent.width - w) / 2; }
        protected int y() { return (parent.height - h) / 2; }

        @Override public boolean isVisible() { return visible; }
        @Override public void close() { visible = false; }

        @Override
        public void renderModal(ModalContext context) {
            if (visible) draw(kit.begin(context.graphics(), context.mouseX(), context.mouseY()), x(), y());
        }

        protected abstract void draw(Kit k, int x, int y);

        /** Left clicks go to the parts drawn; any click inside the pop-up is swallowed. */
        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return visible && ((button == 0 && kit.click(mouseX, mouseY)) || inside(mouseX, mouseY, x(), y(), w, h));
        }
    }

    /**
     * Standard contract for all interactive modal dialogs on the board canvas.
     */
    public interface Modal {
        boolean isVisible();

        void close();

        void renderModal(ModalContext context);

        default GuiEventListener getFocusedWidget() { return null; }

        default boolean mouseClicked(double mouseX, double mouseY, int button) { return false; }

        default boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            return mouseClicked(mouseX, mouseY, button);
        }

        default boolean mouseReleased(double mouseX, double mouseY, int button) { return false; }

        default boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
            return false;
        }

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

    /**
     * Immutable rendering context passed to modal dialogs.
     */
    public record ModalContext(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY, float partialTicks) {}
}
