package com.gtceu.calcboard;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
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

    private final ClientTutorialUi.Welcome welcomeDialog = new ClientTutorialUi.Welcome();
    private final ClientTutorialUi.Launcher tutorialLauncherDialog = new ClientTutorialUi.Launcher();
    private ClientDialogPages.QuickSwitcher quickPageSwitcherDialog;
    private ClientDialogBlueprints.TemplateClone templateCloneDialog;
    private ClientSearchDialog searchDialog;
    private ClientDialogMachine machineConfigDialog;
    private ClientDialogMachinePicker machineSelectorDialog;
    private ClientTutorialUi.Guide guideDialog;
    private ClientDialogPages.DeleteConfirm deletePageDialog;
    private ClientTutorialUi.ExitConfirm tutorialExitDialog;
    private ClientDialogTotals globalBalanceDialog;
    private ClientDialogParts multiblockBOMDialog;
    private ClientDialogBlueprints.Export exportBlueprintDialog;
    private ClientDialogBlueprints.Import importBlueprintDialog;
    private ClientDialogBlueprints.ExportFolder exportFolderDialog;
    private ClientDialogBlueprints.ImportFolder importFolderDialog;
    private ClientDialogBlueprints.Disk diskBlueprintsDialog;
    private ClientDialogEdit.Box frameEditDialog;
    private ClientDialogEdit.Note noteEditDialog;
    private ClientDialogSettings settingsDialog;
    private ClientDialogAutoConnectFilter autoConnectDialog;
    private ClientDialogPages.PatternBinding patternBindingDialog;
    private ClientDialogJunction junctionSupplyDialog;
    private ClientDialogPages.SourceSearch crossPageSourceSearchDialog;
    private ClientDialogEdit.TargetRate targetOutputRateDialog;
    private ClientDialogPages.Settings pageSettingsDialog;
    private ClientDialogBatchRun batchRunDialog;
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
        welcomeDialog.setScreen(screen);
        tutorialLauncherDialog.setScreen(screen);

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
        Iterator<Modal> it = active.descendingIterator();
        while (it.hasNext()) {
            Modal modal = it.next();
            if (modal.isVisible()) modal.renderModal(context);
        }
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
        ClientTutorial.getInstance().onMachineConfigOpened();
        CoreModelGraph graph = screen.getGraph();
        CoreModelBox frame = graph != null ? graph.findFrameEnclosingNode(node) : null;
        machineConfigDialog.open(node, initialCategory, () -> {
            if (frame != null && frame.isSharedMachineFrame()) frame.syncHardwareConfig(node, graph);
            screen.markSummaryDirty();
            screen.rebuildBoardWidgets();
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
                screen.rebuildBoardWidgets();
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

    public ClientTutorialUi.Welcome getWelcomeDialog() { return welcomeDialog; }
    public ClientDialogPages.QuickSwitcher getQuickPageSwitcherDialog() { return quickPageSwitcherDialog; }
    public ClientDialogBlueprints.TemplateClone getTemplateCloneDialog() { return templateCloneDialog; }
    public ClientSearchDialog getSearchDialog() { return searchDialog; }
    public ClientDialogMachine getMachineConfigDialog() { return machineConfigDialog; }
    public ClientDialogMachinePicker getMachineSelectorDialog() { return machineSelectorDialog; }
    public ClientTutorialUi.Guide getGuideDialog() { return guideDialog; }
    public ClientDialogPages.DeleteConfirm getDeletePageDialog() { return deletePageDialog; }
    public ClientTutorialUi.ExitConfirm getTutorialExitDialog() { return tutorialExitDialog; }
    public ClientDialogTotals getGlobalBalanceDialog() { return globalBalanceDialog; }
    public ClientDialogParts getMultiblockBOMDialog() { return multiblockBOMDialog; }
    public ClientDialogBlueprints.Export getExportBlueprintDialog() { return exportBlueprintDialog; }
    public ClientDialogBlueprints.Import getImportBlueprintDialog() { return importBlueprintDialog; }
    public ClientDialogBlueprints.ExportFolder getExportFolderDialog() { return exportFolderDialog; }
    public ClientDialogBlueprints.ImportFolder getImportFolderDialog() { return importFolderDialog; }
    public ClientDialogBlueprints.Disk getDiskBlueprintsDialog() { return diskBlueprintsDialog; }
    public ClientDialogEdit.Box getFrameEditDialog() { return frameEditDialog; }
    public ClientDialogEdit.Note getNoteEditDialog() { return noteEditDialog; }
    public ClientDialogSettings getSettingsDialog() { return settingsDialog; }
    public ClientDialogAutoConnectFilter getAutoConnectDialog() { return autoConnectDialog; }
    public ClientDialogPages.PatternBinding getPatternBindingDialog() { return patternBindingDialog; }
    public ClientDialogJunction getJunctionSupplyDialog() { return junctionSupplyDialog; }
    public ClientDialogPages.Settings getPageSettingsDialog() { return pageSettingsDialog; }
    public ClientDialogBatchRun getBatchRunDialog() { return batchRunDialog; }

    /** True if the point is inside the box, edges included. */
    static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    static void clickSound(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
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
