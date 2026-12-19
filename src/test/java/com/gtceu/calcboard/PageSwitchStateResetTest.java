package com.gtceu.calcboard;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

public class PageSwitchStateResetTest {

    @BeforeEach
    @AfterEach
    public void cleanup() {
        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    @DisplayName("RFC-058: openPage resets canvas interaction state machine to IDLE and cancels wire drag")
    public void testOpenPageResetsStateMachineAndWireDrag() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiStorage bm = ApiStorage.getInstance();
        ApiStoragePages.Page page2 = bm.addPage("Page 2");
        Assertions.assertNotNull(page2);

        screen.getCanvasHandler().getStateMachine().transitionTo(new ClientGuiInput.WireConnecting());
        Assertions.assertTrue(screen.getCanvasHandler().getStateMachine().isInState(ClientGuiInput.WireConnecting.class));

        screen.openPage(page2.getId());

        Assertions.assertTrue(screen.getCanvasHandler().getStateMachine().isInState(ClientGuiInput.Idle.class),
                "State machine must be reset to ClientGuiInput.Idle upon openPage");
        Assertions.assertFalse(screen.getCanvasHandler().getWireHandler().isDraggingWire(),
                "Wire drag must be cancelled upon openPage");
        Assertions.assertEquals(page2.getId(), bm.getActivePage().getId());
    }

    @Test
    @DisplayName("RFC-058: ClientGuiPages.Tabs tab switch properly triggers openPage and state reset")
    public void testPageTabBarWidgetTabSwitch() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiStorage bm = ApiStorage.getInstance();
        ApiStoragePages.Page page1 = bm.getActivePage();
        ApiStoragePages.Page page2 = bm.addPage("Page 2");
        bm.openPage(page1.getId());
        Assertions.assertEquals(page1.getId(), bm.getActivePage().getId());

        screen.getCanvasHandler().getStateMachine().transitionTo(new ClientGuiInput.WireConnecting());
        Assertions.assertTrue(screen.getCanvasHandler().getStateMachine().isInState(ClientGuiInput.WireConnecting.class));

        int tabY = screen.getPageTabY();
        boolean clicked = screen.getPageTabBar().mouseClicked(194, tabY + 5, 0);
        Assertions.assertTrue(clicked);
        Assertions.assertTrue(screen.getCanvasHandler().getStateMachine().isInState(ClientGuiInput.Idle.class),
                "State machine must be reset to ClientGuiInput.Idle upon tab switch via widget");
        Assertions.assertEquals(page2.getId(), bm.getActivePage().getId());
    }

    @Test
    @DisplayName("RFC-058: ClientGuiPages.Tabs middle-click tab close resets canvas state and cancels wire drag")
    public void testPageTabBarWidgetCloseTabResetsState() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiStorage bm = ApiStorage.getInstance();
        ApiStoragePages.Page page2 = bm.addPage("Page 2");

        screen.getCanvasHandler().getStateMachine().transitionTo(new ClientGuiInput.WireConnecting());
        Assertions.assertTrue(screen.getCanvasHandler().getStateMachine().isInState(ClientGuiInput.WireConnecting.class));

        int tabY = screen.getPageTabY();
        boolean closed = screen.getPageTabBar().mouseClicked(194, tabY + 5, 2);
        Assertions.assertTrue(closed);
        Assertions.assertTrue(screen.getCanvasHandler().getStateMachine().isInState(ClientGuiInput.Idle.class),
                "State machine must be reset to ClientGuiInput.Idle upon tab close via widget");
        Assertions.assertEquals(1, bm.getOpenPages().size());
    }

    @Test
    @DisplayName("RFC-058: ClientGuiPages.Tabs click on already active tab resets canvas interaction state machine")
    public void testPageTabBarWidgetClickActiveTabResetsState() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ApiStorage bm = ApiStorage.getInstance();

        screen.getCanvasHandler().getStateMachine().transitionTo(new ClientGuiInput.WireConnecting());
        Assertions.assertTrue(screen.getCanvasHandler().getStateMachine().isInState(ClientGuiInput.WireConnecting.class));

        int tabY = screen.getPageTabY();
        boolean clicked = screen.getPageTabBar().mouseClicked(54, tabY + 5, 0);
        Assertions.assertTrue(clicked);
        Assertions.assertTrue(screen.getCanvasHandler().getStateMachine().isInState(ClientGuiInput.Idle.class),
                "State machine must be reset to ClientGuiInput.Idle upon clicking active tab");
    }

    @Test
    @DisplayName("RFC-058: openPage with null or empty pageId safely no-ops")
    public void testOpenPageNullOrEmptySafe() {
        ClientGuiScreen screen = new ClientGuiScreen();
        Assertions.assertDoesNotThrow(() -> {
            screen.openPage((String) null);
            screen.openPage("");
            screen.openPage((java.util.UUID) null);
        });
    }
}
