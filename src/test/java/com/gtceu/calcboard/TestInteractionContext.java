package com.gtceu.calcboard;

/**
 * Headless test interaction context decoupling canvas states and handlers from GLFW and OpenGL windows.
 */
public class TestInteractionContext extends ClientGuiInput.Context {

    public TestInteractionContext() {
        this(ApiStoragePages.Page.createDefault("Test Page"));
    }

    public TestInteractionContext(ApiStoragePages.Page page) {
        this(createHeadlessScreen(page));
    }

    public TestInteractionContext(ClientGuiScreen screen) {
        super(
                screen,
                null,
                new ClientGuiCanvas.PanZoom(),
                new ClientGuiCanvas.Selection(),
                new ClientGuiCanvas.QuickAdd(),
                new ClientGuiCanvas.Boxes(),
                new ClientGuiCanvas.Notes(),
                new ClientGuiWires.Interaction(),
                new ClientGuiCanvas.ContextMenu(screen)
        );
    }

    private static ClientGuiScreen createHeadlessScreen(ApiStoragePages.Page page) {
        if (page != null) {
            ApiStorage.getInstance().resetToDefault();
            var pm = ApiStorage.getInstance().getPageManager();
            pm.getPages().clear();
            pm.addPage(page);
            while (pm.getPages().size() > 1) {
                pm.removePage(0);
            }
            pm.switchPage(0);
        }
        ClientGuiScreen screen = new ClientGuiScreen();
        screen.width = 1920;
        screen.height = 1080;
        screen.rebuildWidgets();
        return screen;
    }

    public void rebuildWidgets() {
        if (getScreen() != null) {
            getScreen().rebuildWidgets();
        }
    }

    public void clearBuffers() {
        getDragStartPositions().clear();
        setDraggingNode(null);
        setResizingNode(null);
        setPotentialRightClick(false);
    }
}
