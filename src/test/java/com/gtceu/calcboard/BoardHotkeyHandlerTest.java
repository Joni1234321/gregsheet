package com.gtceu.calcboard;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

public class BoardHotkeyHandlerTest {

    @BeforeEach
    @AfterEach
    public void cleanup() {
        ClientTutorial.getInstance().stopTutorial();
        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    public void testNullScreenHandling() {
        boolean handled = ClientGuiHotkeys.handleKeyPressed(null, GLFW.GLFW_KEY_R, 0, GLFW.GLFW_MOD_ALT, 0, 0);
        Assertions.assertFalse(handled);
    }

    @Test
    public void testAltRAutoRatio() {
        ClientGuiScreen screen = new ClientGuiScreen();
        boolean handled = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_R, 0, GLFW.GLFW_MOD_ALT, 0, 0);
        Assertions.assertTrue(handled);
    }

    @Test
    public void testShiftAltRFractionalAutoRatio() {
        ClientGuiScreen screen = new ClientGuiScreen();
        int mods = GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SHIFT;
        boolean handled = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_R, 0, mods, 0, 0);
        Assertions.assertTrue(handled);
    }

    @Test
    public void testShiftCAutoConnect() {
        ClientGuiScreen screen = new ClientGuiScreen();
        boolean handled = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_C, 0, GLFW.GLFW_MOD_SHIFT, 0, 0);
        Assertions.assertTrue(handled);
    }

    @Test
    public void testShiftCAutoConnectWithMultipleSelectedNodes() {
        ClientGuiScreen screen = new ClientGuiScreen();
        screen.getSelectedNodeIds().add("n1");
        screen.getSelectedNodeIds().add("n2");
        boolean handled = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_C, 0, GLFW.GLFW_MOD_SHIFT, 0, 0);
        Assertions.assertTrue(handled);
    }

    @Test
    public void testGridSnapHotkey() {
        ClientGuiScreen screen = new ClientGuiScreen();
        boolean initial = ApiStorage.getInstance().isGridSnapEnabled();
        boolean handled = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_G, 0, 0, 0, 0);
        Assertions.assertTrue(handled);
        Assertions.assertEquals(!initial, ApiStorage.getInstance().isGridSnapEnabled());

        ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_G, 0, 0, 0, 0);
        Assertions.assertEquals(initial, ApiStorage.getInstance().isGridSnapEnabled());
    }

    @Test
    public void testEscapeClosesToolbarDropdown() {
        ClientGuiScreen screen = new ClientGuiScreen();
        screen.getToolbarWidget().closeDropdown();
        Assertions.assertFalse(screen.getToolbarWidget().isOverflowMenuOpen());

        boolean initialEsc = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_ESCAPE, 0, 0, 0, 0);
        Assertions.assertFalse(initialEsc);
    }

    @Test
    public void testActiveEditorPrioritization() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiModelGraph graph = screen.getGraph();
        ApiModelNode node = ApiModelNode.create("Test Machine", 10.0, 20.0, ApiModelTypes.Voltage.LV);
        graph.addNode(node);
        ClientGuiNode widget = new ClientGuiNode(node);
        screen.getNodeWidgets().add(widget);

        widget.getNameEditor().startEditing();
        Assertions.assertTrue(widget.isAnyEditorActive());

        boolean handled = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_R, 0, GLFW.GLFW_MOD_ALT, 0, 0);
        Assertions.assertTrue(handled);
    }

    @Test
    public void testWasdPanBlockedWhenPageTabEditing() {
        ClientGuiScreen screen = new ClientGuiScreen();
        Assertions.assertFalse(screen.isSmoothPanBlocked());

        screen.getPageTabBar().setEditingForTest(true);
        Assertions.assertTrue(screen.isSmoothPanBlocked());

        boolean handledTab = screen.getPageTabBar().keyPressed(GLFW.GLFW_KEY_W, 0, 0);
        Assertions.assertTrue(handledTab);

        boolean dispatcherHandled = com.gtceu.calcboard.ClientGuiHotkeys.Keybinds.handleKeyPressed(screen, GLFW.GLFW_KEY_W, 0, 0, 0, 0);
        Assertions.assertTrue(dispatcherHandled);
    }

    @Test
    public void testWasdPanBlockedWhenRecipeViewerSearchFocused() {
        ClientGuiScreen screen = new ClientGuiScreen();
        com.gtceu.calcboard.Integration.init();

        com.gtceu.calcboard.Integration.Adapter mockAdapter = new com.gtceu.calcboard.Integration.Vanilla() {
            @Override
            public String getViewerId() {
                return "mock_focused_viewer";
            }

            @Override
            public int getPriority() {
                return 10000;
            }

            @Override
            public boolean isSearchFieldFocused() {
                return true;
            }
        };

        try {
            com.gtceu.calcboard.Integration.register(mockAdapter);
            Assertions.assertTrue(com.gtceu.calcboard.Integration.isAnySearchFocused());
            Assertions.assertTrue(screen.isSmoothPanBlocked());

            boolean handledWasd = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_W, 0, 0, 0, 0);
            Assertions.assertFalse(handledWasd);

            boolean handledDispatcher = com.gtceu.calcboard.ClientGuiHotkeys.Keybinds.handleKeyPressed(screen, GLFW.GLFW_KEY_W, 0, 0, 0, 0);
            Assertions.assertFalse(handledDispatcher);

            boolean handledChar = com.gtceu.calcboard.ClientGuiHotkeys.Keybinds.handleCharTyped(screen, 'w', 0);
            Assertions.assertFalse(handledChar);
        } finally {
            com.gtceu.calcboard.Integration.unregister("mock_focused_viewer");
            com.gtceu.calcboard.Integration.reset();
        }
    }

    @Test
    public void testEscapeInSubpageDuringTutorialReturnsToParentPage() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ClientTutorial.getInstance().startChapter(screen, "ch3_packaging");
        Assertions.assertTrue(ClientTutorial.getInstance().isActive());

        ApiStoragePages.Page chapterPage = ClientTutorial.getInstance().getTutorialPage();
        Assertions.assertNotNull(chapterPage);

        ApiStoragePages.Page subPage = ApiStorage.getInstance().addPage("Sub Module Page");
        subPage.setPageType(ApiStorage.PageType.MODULE);
        subPage.setParentPageId(chapterPage.getId());
        ApiStorage.getInstance().openPage(subPage.getId());
        Assertions.assertTrue(ApiStorage.getInstance().getActivePage().isModuleSubPage());

        boolean handled = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_ESCAPE, 0, 0, 0, 0);
        Assertions.assertTrue(handled);

        Assertions.assertFalse(ApiStorage.getInstance().getActivePage().isModuleSubPage());
        Assertions.assertEquals(chapterPage.getId(), ApiStorage.getInstance().getActivePage().getId());
        Assertions.assertTrue(ClientTutorial.getInstance().isActive());

        ClientTutorial.getInstance().stopTutorial();
    }

    @Test
    public void testEscapeOnRootPageStopsTutorial() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ClientTutorial.getInstance().startChapter(screen, "ch1_basics");
        Assertions.assertTrue(ClientTutorial.getInstance().isActive());
        Assertions.assertFalse(ApiStorage.getInstance().getActivePage().isModuleSubPage());

        boolean handled = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_ESCAPE, 0, 0, 0, 0);
        Assertions.assertTrue(handled);

        Assertions.assertFalse(ClientTutorial.getInstance().isActive());
    }

    @Test
    public void testSummaryOverlayRecipeAndUsesHotkeys() {
        ClientGuiScreen screen = new ClientGuiScreen();
        com.gtceu.calcboard.ClientGuiSummary overlay = screen.getSummaryOverlay();
        overlay.setCollapsed(false);

        ApiModelRecipe.Stack gravel = ApiModelRecipe.Stack.item(net.minecraft.resources.ResourceLocation.tryParse("minecraft:gravel"), "Gravel", 1.0);
        overlay.setHoveredStack(gravel);

        java.util.concurrent.atomic.AtomicReference<ApiModelRecipe.Stack> recipeRequested = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<ApiModelRecipe.Stack> usesRequested = new java.util.concurrent.atomic.AtomicReference<>();

        com.gtceu.calcboard.Integration.Adapter mockAdapter = new com.gtceu.calcboard.Integration.Vanilla() {
            @Override
            public String getViewerId() {
                return "mock_summary_viewer";
            }

            @Override
            public int getPriority() {
                return 10000;
            }

            @Override
            public boolean displayRecipes(ApiModelRecipe.Stack ingredient) {
                recipeRequested.set(ingredient);
                return true;
            }

            @Override
            public boolean displayUses(ApiModelRecipe.Stack ingredient) {
                usesRequested.set(ingredient);
                return true;
            }
        };

        try {
            com.gtceu.calcboard.Integration.register(mockAdapter);

            boolean handledR = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_R, 0, 0, 0, 0);
            Assertions.assertTrue(handledR);
            Assertions.assertEquals(gravel, recipeRequested.get());

            boolean handledU = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_U, 0, 0, 0, 0);
            Assertions.assertTrue(handledU);
            Assertions.assertEquals(gravel, usesRequested.get());

            overlay.setCollapsed(true);
            recipeRequested.set(null);
            boolean handledCollapsed = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_R, 0, 0, 0, 0);
            Assertions.assertFalse(handledCollapsed);
            Assertions.assertNull(recipeRequested.get());

            overlay.setCollapsed(false);
            overlay.setHoveredStack(null);
            boolean handledNullHover = ClientGuiHotkeys.handleKeyPressed(screen, GLFW.GLFW_KEY_R, 0, 0, 0, 0);
            Assertions.assertFalse(handledNullHover);
            Assertions.assertNull(recipeRequested.get());
        } finally {
            com.gtceu.calcboard.Integration.unregister("mock_summary_viewer");
            com.gtceu.calcboard.Integration.reset();
        }
    }
}
