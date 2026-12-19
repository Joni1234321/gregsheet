package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.*;

public class BoardScreenContextDecouplingTest {

    @Test
    public void testSelectionModelOperationsWithDecoupledContext() {
        StubBoardScreenContext context = new StubBoardScreenContext();
        ApiModelNode node1 = new ApiModelNode("node-1", "Chemical Reactor", 1.0, 30.0, ApiModelTypes.Voltage.LV);
        ApiModelNode node2 = new ApiModelNode("node-2", "Centrifuge", 1.0, 30.0, ApiModelTypes.Voltage.LV);
        context.getGraph().addNode(node1);
        context.getGraph().addNode(node2);

        ClientGuiSelection selectionModel = context.getSelectionModel();
        selectionModel.selectAll(context);
        Assertions.assertEquals(2, selectionModel.getSelectedNodeIds().size());

        selectionModel.copySelection(context);
        Assertions.assertFalse(context.dispatchedToasts.isEmpty());

        selectionModel.deleteSelection(context);
        Assertions.assertTrue(selectionModel.getSelectedNodeIds().isEmpty());
        Assertions.assertFalse(context.recordedCommands.isEmpty());
        Assertions.assertTrue(context.markSummaryDirtyCalled);
        Assertions.assertTrue(context.rebuildBoardWidgetsCalled);
    }

    @Test
    public void testFavoritesDockWidgetSafetyWithoutScreen() {
        ClientGuiWidgets.FavoritesDock nullWidget = new ClientGuiWidgets.FavoritesDock(null);
        Assertions.assertDoesNotThrow(() -> nullWidget.setExpanded(true));
        Assertions.assertTrue(nullWidget.isExpanded());

        StubBoardScreenContext context = new StubBoardScreenContext();
        ClientGuiWidgets.FavoritesDock stubWidget = new ClientGuiWidgets.FavoritesDock(context);
        Assertions.assertNotNull(stubWidget);
        stubWidget.setExpanded(false);
        Assertions.assertFalse(stubWidget.isExpanded());
    }

    @Test
    public void testHotkeyHudWidgetWithDecoupledContext() {
        StubBoardScreenContext context = new StubBoardScreenContext();
        ClientGuiWidgets.HotkeyHud hudWidget = new ClientGuiWidgets.HotkeyHud(context);
        Assertions.assertNotNull(hudWidget);

        hudWidget.setExpanded(true);
        Assertions.assertTrue(hudWidget.isExpanded());
        hudWidget.toggle();
        Assertions.assertFalse(hudWidget.isExpanded());
    }

    @Test
    public void testBoardScreenLayoutHelperWithDecoupledContext() {
        StubBoardScreenContext context = new StubBoardScreenContext();
        int offset = ClientGuiScreen.Layout.getSummaryRightOffset(context);
        Assertions.assertEquals(0, offset);
    }

    private static class StubBoardScreenContext implements ClientGui.ScreenContext {
        private final ApiModelGraph graph = new ApiModelGraph();
        private final ClientGuiSelection selectionModel = new ClientGuiSelection();
        final List<ApiHistory.Command> recordedCommands = new ArrayList<>();
        final List<Component> dispatchedToasts = new ArrayList<>();
        boolean markSummaryDirtyCalled = false;
        boolean rebuildBoardWidgetsCalled = false;
        private double panX = 0;
        private double panY = 0;
        private double zoom = 1.0;

        @Override public int getScreenWidth() { return 800; }
        @Override public int getScreenHeight() { return 600; }
        @Override public double getPanX() { return panX; }
        @Override public double getPanY() { return panY; }
        @Override public void setPanX(double panX) { this.panX = panX; }
        @Override public void setPanY(double panY) { this.panY = panY; }
        @Override public double getZoom() { return zoom; }
        @Override public void setZoom(double zoom) { this.zoom = zoom; }
        @Override public double toCanvasX(double screenX) { return screenX; }
        @Override public double toCanvasY(double screenY) { return screenY; }
        @Override public double toScreenX(double canvasX) { return canvasX; }
        @Override public double toScreenY(double canvasY) { return canvasY; }
        @Override public double getLastMouseX() { return 0; }
        @Override public double getLastMouseY() { return 0; }
        @Override public double[] getScreenCenterCanvasPosition() { return new double[]{400, 300}; }
        @Override public int getDynamicLeftMargin() { return 28; }
        @Override public int getPageTabY() { return 2; }
        @Override public int getToolbarY() { return 22; }
        @Override public int getHeaderBottomY() { return 44; }
        @Override public int getFavoritesDockY() { return 50; }
        @Override public int getSummaryRightOffset() { return 0; }
        @Override public ClientGui.ViewportTransform getViewportTransform() { return new ClientGui.ViewportTransform(); }

        @Override public ClientGuiSelection getSelectionModel() { return selectionModel; }
        @Override public Set<String> getSelectedNodeIds() { return selectionModel.getSelectedNodeIds(); }
        @Override public Set<String> getSelectedNoteIds() { return selectionModel.getSelectedNoteIds(); }
        @Override public Set<String> getSelectedFrameIds() { return selectionModel.getSelectedFrameIds(); }
        @Override public boolean isNodeSelected(String id) { return selectionModel.isSelected(id); }
        @Override public boolean isNoteSelected(String id) { return selectionModel.isNoteSelected(id); }
        @Override public boolean isFrameSelected(String id) { return selectionModel.isFrameSelected(id); }
        @Override public void selectNode(String id, boolean multi) { selectionModel.select(id, multi); }
        @Override public void deselectNode(String id) { selectionModel.deselectNode(id); }
        @Override public void selectNote(String id, boolean multi) { selectionModel.selectNote(id, multi); }
        @Override public void selectFrame(String id, boolean multi) { selectionModel.selectFrame(id, multi); }
        @Override public void toggleSelectNode(String id) { selectionModel.toggle(id); }
        @Override public void toggleSelectNote(String id) { selectionModel.toggleNote(id); }
        @Override public void toggleSelectFrame(String id) { selectionModel.toggleFrame(id); }
        @Override public Set<ClientGui.PortRef> getSelectedPorts() { return selectionModel.getSelectedPorts(); }
        @Override public boolean isPortSelected(String nodeId, boolean isInput, int portIndex) { return selectionModel.isPortSelected(nodeId, isInput, portIndex); }
        @Override public boolean isPortSelected(ClientGui.PortRef port) { return selectionModel.isPortSelected(port); }
        @Override public boolean hasSelectedPorts() { return selectionModel.hasSelectedPorts(); }
        @Override public void selectPort(String nodeId, boolean isInput, int portIndex, boolean multi) { selectionModel.selectPort(nodeId, isInput, portIndex, multi); }
        @Override public void toggleSelectPort(String nodeId, boolean isInput, int portIndex) { selectionModel.togglePort(nodeId, isInput, portIndex); }
        @Override public void selectPortRange(String nodeId, boolean isInput, int targetPortIndex) { selectionModel.selectPortRange(nodeId, isInput, targetPortIndex); }
        @Override public void clearPortSelection() { selectionModel.clearPorts(); }
        @Override public void clearSelection() { selectionModel.clear(); }
        @Override public void selectAll() { selectionModel.selectAll(this); }
        @Override public void deleteSelection() { selectionModel.deleteSelection(this); }
        @Override public void copySelection() { selectionModel.copySelection(this); }
        @Override public void pasteSelection(double canvasX, double canvasY) { selectionModel.pasteSelection(this, canvasX, canvasY); }
        @Override public void cutSelection() { selectionModel.cutSelection(this); }
        @Override public void duplicateSelection() { selectionModel.duplicateSelection(this, 0, 0); }
        @Override public boolean isBoxSelecting() { return false; }

        @Override public void undo() {}
        @Override public void redo() {}
        @Override public void recordCommand(ApiHistory.Command cmd) { recordedCommands.add(cmd); }
        @Override public void rebuildBoardWidgets() { rebuildBoardWidgetsCalled = true; }
        @Override public void markSummaryDirty() { markSummaryDirtyCalled = true; }
        @Override public void showToast(Component message) { dispatchedToasts.add(message); }
        @Override public boolean isAnyModalOpen() { return false; }
        @Override public void closeScreen() {}
        @Override public void addNode(ApiModelNode node) {}
        @Override public void removeNode(ClientGuiNode widget) {}
        @Override public void flipSelectedNodes() {}
        @Override public void switchMachineWorkstation(ApiModelNode node, ResourceLocation newWs) {}
        @Override public void switchMachineWorkstation(ApiModelNode node, ResourceLocation newWs, String newMachineDisplayName) {}
        @Override public void switchNodeRecipe(ApiModelNode targetNode, ApiModelNode newRecipeTemplate) {}
        @Override public void createFrameFromSelection() {}
        @Override public void createSharedMachineFrameFromSelection() {}
        @Override public void createFrameAt(double canvasX, double canvasY) {}
        @Override public void createNoteAt(double canvasX, double canvasY) {}
        @Override public void addRerouteNodeAt(double canvasX, double canvasY) {}
        @Override public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName) {}
        @Override public void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName, ApiModelBox primaryFrame) {}
        @Override public void collapseFrameIntoModule(ApiModelBox frame) {}
        @Override public void bringNodeToFront(ApiModelNode node) {}
        @Override public void copyFlowAsPng() {}

        @Override public void fitToView() {}
        @Override public boolean scaleLoopToSteadyState(String targetNodeId) { return false; }
        @Override public void openModuleSubPage(ApiModelNode moduleNode) {}
        @Override public void returnToParentPage() {}
        @Override public void performAutoRatio() {}
        @Override public void performGroupIntoModule() {}
        @Override public void openSettingsDialog() {}
        @Override public void openQuickPageSwitcher() {}
        @Override public void openTemplateCloneDialog(ApiStoragePages.Page page) {}
        @Override public void openDeletePageDialog(int pageIndex, String pageName) {}
        @Override public void openDeleteMultiplePagesDialog(List<String> pageIds) {}
        @Override public void openTutorialExitDialog(int targetPageIndex) {}
        @Override public void openTutorialExitDialogForNewPage() {}
        @Override public void openTutorialLauncher() {}
        @Override public void openExportFolderDialog(String folderPath) {}
        @Override public void openImportFolderDialog() {}
        @Override public void openImportFolderDialog(ApiStorageBlueprints.FolderBundle pkg) {}
        @Override public void openJunctionSupplyDialog(ApiModelNode node) {}
        @Override public void openMachineSelectorDialog(ApiModelNode node) {}
        @Override public void openMachineConfigDialog(ApiModelNode node) {}
        @Override public void openMachineConfigDialog(ApiModelNode node, ApiCatalogAddon.Category initialCategory) {}
        @Override public void openMachineConfigDialog(ApiModelNode node, ApiCatalogAddon.Category initialCategory, Runnable onCloseCallback) {}
        @Override public void openAutoConnectDialog() {}
        @Override public void openRecipeSwitchDialog(ApiModelNode node) {}
        @Override public void openSharedFrameConfigDialog(ApiModelBox frame) {}
        @Override public void openFrameEditDialog(ApiModelBox frame) {}
        @Override public void openNoteEditDialog(ApiModelBox.Note note) {}
        @Override public void openTargetOutputRateDialog(ApiModelNode node, int outputIndex) {}
        @Override public void openPageSettingsDialog(com.gtceu.calcboard.ApiStoragePages.Page page) {}
        @Override public void openPageSettingsDialog() {}
        @Override public ClientDialogPages.Settings getPageSettingsDialog() { return null; }
        @Override public void batchApplyPageTargetVoltage() {}
        @Override public void openBatchRunCalculator(com.gtceu.calcboard.ApiModelRecipe.Stack preselected, boolean isInput) {}
        @Override public ClientDialogBatchRun getBatchRunDialog() { return null; }

        @Override public ApiModelGraph getGraph() { return graph; }
        @Override public ApiSolverSummary.Balance getCachedSummary() { return null; }
        @Override public List<ClientGuiNode> getNodeWidgets() { return Collections.emptyList(); }
        @Override public ClientGuiNode findWidgetForNode(ApiModelNode node) { return null; }
        @Override public ClientGuiNode findWidgetByNodeId(String nodeId) { return null; }
        @Override public void openNodeInspector(ClientGuiNode widget) {}
        @Override public ClientGuiWidgets.FavoritesDock getFavoritesDockWidget() { return null; }
        @Override public ClientGuiPages.Browser getPageBrowserDrawer() { return null; }
        @Override public ClientGuiWidgets.HotkeyHud getHotkeyHudWidget() { return null; }
        @Override public ClientGuiSummary getSummaryOverlay() { return null; }
        @Override public ClientGuiToolbar getToolbarWidget() { return null; }
        @Override public ClientGuiPages.Tabs getPageTabBar() { return null; }
        @Override public ClientGuiWidgets.ActivityBar getLeftActivityBar() { return null; }
        @Override public ClientGuiWidgets.StatusBar getStatusBar() { return null; }
        @Override public ClientGuiWidgets.SelectionBar getSelectionToolbarWidget() { return null; }
        @Override public ClientGuiWidgets.DetailsPanel getNodeInspectorPanel() { return null; }
        @Override public ClientDialog getDialogManager() { return null; }
        @Override public ClientGuiInput getCanvasHandler() { return null; }
        @Override public ClientRender.Wires getWireRenderer() { return null; }
        @Override public ClientSearchDialog getSearchDialog() { return null; }
        @Override public ClientDialogBlueprints.Disk getDiskBlueprintsDialog() { return null; }
        @Override public ClientDialogTotals getGlobalBalanceDialog() { return null; }
        @Override public ClientDialogParts getMultiblockBOMDialog() { return null; }
        @Override public ClientDialogBlueprints.Export getExportBlueprintDialog() { return null; }
        @Override public ClientDialogBlueprints.Import getImportBlueprintDialog() { return null; }
        @Override public ClientDialogPages.PatternBinding getPatternBindingDialog() { return null; }
        @Override public ClientTutorialUi.Guide getGuideDialog() { return null; }
        @Override public ClientDialogMachine getMachineConfigDialog() { return null; }
        @Override public void onNodeInspectorOpened() {}
        @Override public void onNodeInspectorClosed() {}
        @Override public void onSummaryOverlayToggled() {}
    }
}
