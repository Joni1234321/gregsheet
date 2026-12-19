package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.lwjgl.glfw.GLFW;

/**
 * Manages modal dialogs, their lifecycles, rendering order, and input event routing for ClientGuiScreen.
 */
public class ClientDialog {
    private final ClientGuiScreen screen;
    private final ModalStack modalStack = new ModalStack();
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
        if (this.quickPageSwitcherDialog == null) this.quickPageSwitcherDialog = new ClientDialogPages.QuickSwitcher(screen);
        if (this.templateCloneDialog == null) this.templateCloneDialog = new ClientDialogBlueprints.TemplateClone(screen);
        if (this.searchDialog == null) this.searchDialog = new ClientSearchDialog(screen);
        if (this.machineConfigDialog == null) this.machineConfigDialog = new ClientDialogMachine(screen);
        if (this.guideDialog == null) this.guideDialog = new ClientTutorialUi.Guide(screen);
        if (this.deletePageDialog == null) this.deletePageDialog = new ClientDialogPages.DeleteConfirm(screen);
        if (this.tutorialExitDialog == null) this.tutorialExitDialog = new ClientTutorialUi.ExitConfirm(screen);
        if (this.globalBalanceDialog == null) this.globalBalanceDialog = new ClientDialogTotals(screen);
        if (this.multiblockBOMDialog == null) this.multiblockBOMDialog = new ClientDialogParts(screen);
        if (this.exportBlueprintDialog == null) this.exportBlueprintDialog = new ClientDialogBlueprints.Export(screen);
        if (this.importBlueprintDialog == null) this.importBlueprintDialog = new ClientDialogBlueprints.Import(screen);
        if (this.exportFolderDialog == null) this.exportFolderDialog = new ClientDialogBlueprints.ExportFolder(screen);
        if (this.importFolderDialog == null) this.importFolderDialog = new ClientDialogBlueprints.ImportFolder(screen);
        if (this.diskBlueprintsDialog == null) this.diskBlueprintsDialog = new ClientDialogBlueprints.Disk(screen);
        if (this.frameEditDialog == null) this.frameEditDialog = new ClientDialogEdit.Box(screen);
        if (this.noteEditDialog == null) this.noteEditDialog = new ClientDialogEdit.Note(screen);
        if (this.settingsDialog == null) this.settingsDialog = new ClientDialogSettings(screen);
        if (this.autoConnectDialog == null) this.autoConnectDialog = new ClientDialogAutoConnectFilter(screen);
        if (this.patternBindingDialog == null) this.patternBindingDialog = new ClientDialogPages.PatternBinding(screen);
        if (this.junctionSupplyDialog == null) this.junctionSupplyDialog = new ClientDialogJunction(screen);
        if (this.crossPageSourceSearchDialog == null) this.crossPageSourceSearchDialog = new ClientDialogPages.SourceSearch(screen);
        if (this.targetOutputRateDialog == null) this.targetOutputRateDialog = new ClientDialogEdit.TargetRate(screen);
        if (this.pageSettingsDialog == null) this.pageSettingsDialog = new ClientDialogPages.Settings(screen);
        if (this.batchRunDialog == null) this.batchRunDialog = new ClientDialogBatchRun(screen);
        if (this.swapOreDialog == null) this.swapOreDialog = new ClientDialogEdit.SwapOre(screen);
        this.welcomeDialog.setScreen(screen);
        this.tutorialLauncherDialog.setScreen(screen);

        registerAllModals();
    }

    private void registerAllModals() {
        allModals.clear();
        trackModal(quickPageSwitcherDialog);
        trackModal(templateCloneDialog);
        trackModal(welcomeDialog);
        trackModal(tutorialLauncherDialog);
        trackModal(settingsDialog);
        trackModal(globalBalanceDialog);
        trackModal(multiblockBOMDialog);
        trackModal(guideDialog);
        trackModal(searchDialog);
        trackModal(machineSelectorDialog);
        trackModal(machineConfigDialog);
        trackModal(deletePageDialog);
        trackModal(tutorialExitDialog);
        trackModal(exportBlueprintDialog);
        trackModal(importBlueprintDialog);
        trackModal(exportFolderDialog);
        trackModal(importFolderDialog);
        trackModal(diskBlueprintsDialog);
        trackModal(frameEditDialog);
        trackModal(noteEditDialog);
        trackModal(autoConnectDialog);
        trackModal(patternBindingDialog);
        trackModal(junctionSupplyDialog);
        trackModal(crossPageSourceSearchDialog);
        trackModal(targetOutputRateDialog);
        trackModal(pageSettingsDialog);
        trackModal(batchRunDialog);
        trackModal(swapOreDialog);
    }

    private void trackModal(Modal modal) {
        if (modal != null && !allModals.contains(modal)) {
            allModals.add(modal);
        }
    }

    private void syncActiveModals() {
        modalStack.pruneInactiveModals();
        for (Modal modal : allModals) {
            if (modal != null && modal.isVisible() && !modalStack.contains(modal)) {
                modalStack.push(modal);
            }
        }
    }

    public void markDirty() {
        if (globalBalanceDialog != null) {
            globalBalanceDialog.markDirty();
        }
        if (multiblockBOMDialog != null) {
            multiblockBOMDialog.markDirty();
        }
    }

    public boolean isAnyModalOpen() {
        syncActiveModals();
        return modalStack.hasActiveModal();
    }

    public GuiEventListener getActiveFocusedWidget() {
        syncActiveModals();
        Modal top = modalStack.getTopModal();
        if (top != null) {
            return top.getFocusedWidget();
        }
        return null;
    }

    public void renderModals(GuiGraphics graphics, int width, int height, int mouseX, int mouseY, float partialTicks) {
        syncActiveModals();
        modalStack.render(graphics, width, height, mouseX, mouseY, partialTicks);
    }

    public boolean handleMouseClicked(double mouseX, double mouseY, int button, int width, int height) {
        syncActiveModals();
        return modalStack.dispatchMouseClicked(mouseX, mouseY, button, width, height);
    }

    public boolean handleMouseReleased(double mouseX, double mouseY, int button) {
        syncActiveModals();
        return modalStack.dispatchMouseReleased(mouseX, mouseY, button);
    }

    public boolean handleMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int width, int height) {
        syncActiveModals();
        return modalStack.dispatchMouseDragged(mouseX, mouseY, button, dragX, dragY, width, height);
    }

    public boolean handleMouseScrolled(double mouseX, double mouseY, double delta) {
        syncActiveModals();
        return modalStack.dispatchMouseScrolled(mouseX, mouseY, delta);
    }

    public boolean handleKeyPressed(int keyCode, int scanCode, int modifiers) {
        syncActiveModals();
        return modalStack.dispatchKeyPressed(keyCode, scanCode, modifiers);
    }

    public boolean handleCharTyped(char codePoint, int modifiers) {
        syncActiveModals();
        return modalStack.dispatchCharTyped(codePoint, modifiers);
    }

    public void tick() {
        syncActiveModals();
        modalStack.tick();
    }

    public void closeAllDialogs() {
        modalStack.closeAll();
        for (Modal modal : allModals) {
            if (modal != null && modal.isVisible()) {
                modal.close();
            }
        }
    }

    public void destroy() {
        closeAllDialogs();
        if (this.searchDialog != null) {
            this.searchDialog.destroy();
        }
    }

    public ModalStack getModalStack() {
        return modalStack;
    }

    public void openSettingsDialog() {
        openSettingsDialog(null);
    }

    public void openSettingsDialog(ClientDialogSettings.SettingsTab tab) {
        if (settingsDialog != null) {
            settingsDialog.openTab(tab);
            modalStack.push(settingsDialog);
        }
    }

    public void openExportFolderDialog(String folderPath) {
        if (exportFolderDialog != null) {
            exportFolderDialog.open(folderPath);
            modalStack.push(exportFolderDialog);
        }
    }

    public void openImportFolderDialog() {
        if (importFolderDialog != null) {
            importFolderDialog.open();
            modalStack.push(importFolderDialog);
        }
    }

    public void openImportFolderDialog(ApiStorageBlueprints.FolderBundle pkg) {
        if (importFolderDialog != null) {
            importFolderDialog.open(pkg);
            modalStack.push(importFolderDialog);
        }
    }

    public void openDeletePageDialog(int pageIndex, String pageName) {
        if (deletePageDialog != null) {
            deletePageDialog.open(pageIndex, pageName);
            modalStack.push(deletePageDialog);
        }
    }

    public void openDeleteMultiplePagesDialog(List<String> pageIds) {
        if (deletePageDialog != null) {
            deletePageDialog.openMultiple(pageIds);
            modalStack.push(deletePageDialog);
        }
    }

    public void openJunctionSupplyDialog(ApiModelNode node) {
        if (node == null) return;
        if (junctionSupplyDialog != null) {
            junctionSupplyDialog.open(node);
            modalStack.push(junctionSupplyDialog);
        }
    }

    public void openTutorialExitDialog(int targetPageIndex) {
        if (tutorialExitDialog != null) {
            tutorialExitDialog.openForSwitch(targetPageIndex);
            modalStack.push(tutorialExitDialog);
        }
    }

    public void openTutorialExitDialogForNewPage() {
        if (tutorialExitDialog != null) {
            tutorialExitDialog.openForCreateNewPage();
            modalStack.push(tutorialExitDialog);
        }
    }

    public void openQuickPageSwitcher() {
        if (quickPageSwitcherDialog == null) {
            quickPageSwitcherDialog = new ClientDialogPages.QuickSwitcher(screen);
            trackModal(quickPageSwitcherDialog);
        }
        quickPageSwitcherDialog.open();
        modalStack.push(quickPageSwitcherDialog);
    }

    public void openTemplateCloneDialog(ApiStoragePages.Page page) {
        if (templateCloneDialog == null) {
            templateCloneDialog = new ClientDialogBlueprints.TemplateClone(screen);
            trackModal(templateCloneDialog);
        }
        templateCloneDialog.open(page);
        modalStack.push(templateCloneDialog);
    }

    public void openMachineSelectorDialog(ApiModelNode node) {
        if (node == null) return;
        if (machineSelectorDialog == null) {
            machineSelectorDialog = new ClientDialogMachinePicker(screen);
            trackModal(machineSelectorDialog);
        }
        machineSelectorDialog.open(node);
        modalStack.push(machineSelectorDialog);
    }

    public void openAutoConnectDialog() {
        if (autoConnectDialog == null) {
            autoConnectDialog = new ClientDialogAutoConnectFilter(screen);
            trackModal(autoConnectDialog);
        }
        autoConnectDialog.open();
        modalStack.push(autoConnectDialog);
    }

    public void openRecipeSwitchDialog(ApiModelNode node) {
        if (searchDialog != null) {
            searchDialog.openForSwitch(node);
            modalStack.push(searchDialog);
        }
    }

    public void openSwapOreDialog(com.gtceu.calcboard.ApiSolverOres.OreSlot slot) {
        if (swapOreDialog == null) return;
        swapOreDialog.open(slot);
        modalStack.push(swapOreDialog);
    }

    public void openRecipeSearchForSharedFrame(ApiModelBox frame) {
        if (frame == null) return;
        if (searchDialog != null) {
            searchDialog.openForSharedFrame(frame);
            modalStack.push(searchDialog);
        }
    }

    public void openRecipeSearchForSharedFrameWithWireContext(ApiModelBox frame, ApiModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, com.gtceu.calcboard.ApiModelRecipe.Stack sourceStack, boolean shiftAutoRatio) {
        if (frame == null) return;
        if (searchDialog != null) {
            searchDialog.openForSharedFrame(frame, sourceNode, sourcePortIdx, sourceIsInput, sourceStack, shiftAutoRatio);
            modalStack.push(searchDialog);
        }
    }

    public void openMachineConfigDialog(ApiModelNode node) {
        openMachineConfigDialog(node, null, null);
    }

    public void openMachineConfigDialog(ApiModelNode node, ApiCatalogAddon.Category initialCategory) {
        openMachineConfigDialog(node, initialCategory, null);
    }

    public void openMachineConfigDialog(ApiModelNode node, ApiCatalogAddon.Category initialCategory, Runnable onCloseCallback) {
        if (node == null) return;
        if (machineConfigDialog == null) {
            machineConfigDialog = new ClientDialogMachine(screen);
            trackModal(machineConfigDialog);
        }
        ClientTutorial.getInstance().onMachineConfigOpened();
        ApiModelGraph graph = screen.getGraph();
        ApiModelBox frame = graph != null ? graph.findFrameEnclosingNode(node) : null;
        Runnable chainedCallback = () -> {
            if (frame != null && frame.isSharedMachineFrame()) {
                frame.syncHardwareConfig(node, graph);
            }
            screen.markSummaryDirty();
            screen.rebuildBoardWidgets();
            if (onCloseCallback != null) {
                onCloseCallback.run();
            }
        };
        machineConfigDialog.open(node, initialCategory, chainedCallback);
        modalStack.push(machineConfigDialog);
    }

    public void openSharedFrameConfigDialog(ApiModelBox frame) {
        if (frame == null) return;
        ApiModelGraph graph = screen.getGraph();
        ApiModelNode master = frame.getFirstOperationalNode(graph);
        if (master != null) {
            openMachineConfigDialog(master, null, () -> {
                frame.syncHardwareConfig(master, graph);
                screen.markSummaryDirty();
                screen.rebuildBoardWidgets();
            });
        }
    }

    public void openFrameEditDialog(ApiModelBox frame) {
        if (frame == null) return;
        if (frameEditDialog == null) {
            frameEditDialog = new ClientDialogEdit.Box(screen);
            trackModal(frameEditDialog);
        }
        frameEditDialog.open(frame);
        modalStack.push(frameEditDialog);
    }

    public void openNoteEditDialog(ApiModelBox.Note note) {
        if (note == null) return;
        if (noteEditDialog == null) {
            noteEditDialog = new ClientDialogEdit.Note(screen);
            trackModal(noteEditDialog);
        }
        noteEditDialog.open(note);
        modalStack.push(noteEditDialog);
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
    public void openTargetOutputRateDialog(ApiModelNode node, int outputIndex) {
        if (node == null) return;
        if (targetOutputRateDialog == null) {
            targetOutputRateDialog = new ClientDialogEdit.TargetRate(screen);
            trackModal(targetOutputRateDialog);
        }
        targetOutputRateDialog.open(node, outputIndex);
        modalStack.push(targetOutputRateDialog);
    }

    public ClientDialogAutoConnectFilter getAutoConnectDialog() { return autoConnectDialog; }
    public ClientDialogPages.PatternBinding getPatternBindingDialog() { return patternBindingDialog; }
    public ClientDialogJunction getJunctionSupplyDialog() { return junctionSupplyDialog; }
    public ClientDialogPages.Settings getPageSettingsDialog() { return pageSettingsDialog; }

    public void openTutorialLauncher() {
        tutorialLauncherDialog.open();
        modalStack.push(tutorialLauncherDialog);
    }

    public void openPageSettingsDialog(ApiStoragePages.Page page) {
        if (page == null) return;
        if (pageSettingsDialog == null) {
            pageSettingsDialog = new ClientDialogPages.Settings(screen);
            trackModal(pageSettingsDialog);
        }
        pageSettingsDialog.open(page);
        modalStack.push(pageSettingsDialog);
    }

    public ClientDialogBatchRun getBatchRunDialog() {
        return batchRunDialog;
    }

    public void openBatchRunCalculator(com.gtceu.calcboard.ApiModelRecipe.Stack preselected, boolean isInput) {
        if (batchRunDialog == null) {
            batchRunDialog = new ClientDialogBatchRun(screen);
            trackModal(batchRunDialog);
        }
        batchRunDialog.open(preselected, isInput);
        modalStack.push(batchRunDialog);
    }

    public void openCrossPageSourceSearchDialog(ApiModelNode consumerNode, String initialPageId, String initialNodeId, java.util.function.BiConsumer<String, String> onSelect) {
        if (crossPageSourceSearchDialog == null) {
            crossPageSourceSearchDialog = new ClientDialogPages.SourceSearch(screen);
            trackModal(crossPageSourceSearchDialog);
        }
        crossPageSourceSearchDialog.open(consumerNode, initialPageId, initialNodeId, onSelect);
        modalStack.push(crossPageSourceSearchDialog);
    }

    /**
     * Standard contract for all interactive modal dialogs on the board canvas.
     */
    public interface Modal {

        boolean isVisible();

        void close();

        default GuiEventListener getFocusedWidget() {
            return null;
        }

        default void onOpen() {}

        default void onClose() {}

        void renderModal(ModalContext context);

        default boolean mouseClicked(double mouseX, double mouseY, int button) {
            return false;
        }

        default boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            return mouseClicked(mouseX, mouseY, button);
        }

        default boolean mouseReleased(double mouseX, double mouseY, int button) {
            return false;
        }

        default boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
            return false;
        }

        default boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            return false;
        }

        default boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return false;
        }

        default boolean charTyped(char codePoint, int modifiers) {
            return false;
        }

        default void tick() {}

        default boolean requiresBackdropDim() {
            return false;
        }

        default boolean closesOnOutsideClick() {
            return false;
        }
    }

    /**
     * Type-safe identifier for modal dialogs.
     */
    public static final class ModalId<T extends Modal> {

        private final String id;
        private final Class<T> modalClass;

        private ModalId(String id, Class<T> modalClass) {
            this.id = Objects.requireNonNull(id);
            this.modalClass = Objects.requireNonNull(modalClass);
        }

        public static <T extends Modal> ModalId<T> of(String id, Class<T> modalClass) {
            return new ModalId<>(id, modalClass);
        }

        public String getId() {
            return id;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ModalId<?> other)) return false;
            return id.equals(other.id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }

        @Override
        public String toString() {
            return "ModalId[" + id + "]";
        }
    }

    /**
     * Immutable rendering context passed to modal dialogs.
     */
    public record ModalContext(
            GuiGraphics graphics,
            int screenWidth,
            int screenHeight,
            int mouseX,
            int mouseY,
            float partialTicks
    ) {}

    /**
     * LIFO modal dialog stack managing active dialogs, input event priority, and single-pass background dimming.
     */
    public static class ModalStack {

        private final Deque<Modal> activeModals = new ArrayDeque<>();

        public synchronized void push(Modal modal) {
            if (modal == null) return;
            activeModals.remove(modal);
            activeModals.push(modal);
            modal.onOpen();
        }

        public synchronized Modal pop() {
            if (activeModals.isEmpty()) return null;
            Modal top = activeModals.pop();
            top.close();
            top.onClose();
            return top;
        }

        public synchronized boolean remove(Modal modal) {
            if (modal == null) return false;
            boolean removed = activeModals.remove(modal);
            if (removed) {
                modal.close();
                modal.onClose();
            }
            return removed;
        }

        public synchronized Modal getTopModal() {
            return activeModals.peekFirst();
        }

        public synchronized boolean contains(Modal modal) {
            return modal != null && activeModals.contains(modal);
        }

        public synchronized boolean hasActiveModal() {
            pruneInactiveModals();
            return !activeModals.isEmpty();
        }

        public synchronized int size() {
            pruneInactiveModals();
            return activeModals.size();
        }

        public synchronized void closeAll() {
            while (!activeModals.isEmpty()) {
                pop();
            }
        }

        public synchronized void pruneInactiveModals() {
            activeModals.removeIf(modal -> modal == null || !modal.isVisible());
        }

        public synchronized void render(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY, float partialTicks) {
            pruneInactiveModals();
            if (activeModals.isEmpty()) return;

            boolean needsBackdrop = false;
            for (Modal modal : activeModals) {
                if (modal.requiresBackdropDim()) {
                    needsBackdrop = true;
                    break;
                }
            }

            if (needsBackdrop) {
                graphics.pose().pushPose();
                graphics.pose().translate(0, 0, 500.0f);
                graphics.fill(0, 0, screenWidth, screenHeight, 0x88000000);
                graphics.pose().popPose();
            }

            ModalContext context = new ModalContext(graphics, screenWidth, screenHeight, mouseX, mouseY, partialTicks);
            Iterator<Modal> it = activeModals.descendingIterator();
            while (it.hasNext()) {
                Modal modal = it.next();
                if (modal.isVisible()) {
                    modal.renderModal(context);
                }
            }
        }

        public synchronized boolean dispatchMouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            pruneInactiveModals();
            Modal top = getTopModal();
            if (top == null) return false;

            boolean consumed = top.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight);
            if (consumed) return true;

            if (top.closesOnOutsideClick()) {
                pop();
                return true;
            }

            return true;
        }

        public synchronized boolean dispatchMouseReleased(double mouseX, double mouseY, int button) {
            pruneInactiveModals();
            Modal top = getTopModal();
            if (top == null) return false;
            return top.mouseReleased(mouseX, mouseY, button);
        }

        public synchronized boolean dispatchMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
            pruneInactiveModals();
            Modal top = getTopModal();
            if (top == null) return false;
            return top.mouseDragged(mouseX, mouseY, button, dragX, dragY, screenWidth, screenHeight);
        }

        public synchronized boolean dispatchMouseScrolled(double mouseX, double mouseY, double delta) {
            pruneInactiveModals();
            Modal top = getTopModal();
            if (top == null) return false;
            return top.mouseScrolled(mouseX, mouseY, delta);
        }

        public synchronized boolean dispatchKeyPressed(int keyCode, int scanCode, int modifiers) {
            pruneInactiveModals();
            Modal top = getTopModal();
            if (top == null) return false;
            return top.keyPressed(keyCode, scanCode, modifiers);
        }

        public synchronized boolean dispatchCharTyped(char codePoint, int modifiers) {
            pruneInactiveModals();
            Modal top = getTopModal();
            if (top == null) return false;
            return top.charTyped(codePoint, modifiers);
        }

        public synchronized void tick() {
            pruneInactiveModals();
            for (Modal modal : activeModals) {
                modal.tick();
            }
        }
    }
}
