package com.gtceu.calcboard;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

public class BoardScreenPreviousScreenTest {

    private static class DummyScreen extends Screen {
        protected DummyScreen() {
            super(Component.literal("Dummy"));
        }
    }

    @BeforeEach
    @AfterEach
    public void cleanup() {
        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    @DisplayName("ClientGuiScreen retains previousScreen when opened with another screen")
    public void testOpenBoardWithPreviousScreen() {
        DummyScreen previous = new DummyScreen();
        ClientGuiScreen boardScreen = new ClientGuiScreen(previous);

        Assertions.assertSame(previous, boardScreen.getPreviousScreen());
    }

    @Test
    @DisplayName("Default ClientGuiScreen constructor sets previousScreen to null")
    public void testDefaultConstructorPreviousScreenIsNull() {
        ClientGuiScreen boardScreen = new ClientGuiScreen();
        Assertions.assertNull(boardScreen.getPreviousScreen());
    }

    @Test
    @DisplayName("ClientGuiScreen onClose preserves state and safely handles previous screen in headless environment")
    public void testOnCloseSafeInHeadless() {
        DummyScreen previous = new DummyScreen();
        ClientGuiScreen boardScreen = new ClientGuiScreen(previous);

        Assertions.assertDoesNotThrow(boardScreen::onClose);
    }

    @Test
    @DisplayName("Pressing OPEN_BOARD hotkey closes ClientGuiScreen when not typing")
    public void testOpenBoardHotkeyClosesScreenWhenNotTyping() {
        DummyScreen previous = new DummyScreen();
        boolean[] closed = {false};
        ClientGuiScreen boardScreen = new ClientGuiScreen(previous) {
            @Override
            public void onClose() {
                closed[0] = true;
                super.onClose();
            }
        };

        int openBoardKeyCode = CalcBoard.Keys.OPEN_BOARD.getKey().getValue();
        boolean handled = ClientGuiHotkeys.handleKeyPressed(boardScreen, openBoardKeyCode, 0, 0, 0, 0);

        Assertions.assertTrue(handled);
        Assertions.assertTrue(closed[0]);
    }

    @Test
    @DisplayName("Pressing OPEN_BOARD hotkey does not close ClientGuiScreen when node editor is actively typing")
    public void testOpenBoardHotkeyBlockedWhenEditorActive() {
        boolean[] closed = {false};
        ClientGuiScreen boardScreen = new ClientGuiScreen() {
            @Override
            public void onClose() {
                closed[0] = true;
                super.onClose();
            }
        };

        ApiModelNode node = ApiModelNode.create("Test Node", 10.0, 20.0, ApiModelTypes.Voltage.LV);
        boardScreen.getGraph().addNode(node);
        ClientGuiNode widget = new ClientGuiNode(node);
        boardScreen.getNodeWidgets().add(widget);

        widget.getNameEditor().startEditing();
        Assertions.assertTrue(widget.isAnyEditorActive());

        int openBoardKeyCode = CalcBoard.Keys.OPEN_BOARD.getKey().getValue();
        boolean handled = ClientGuiHotkeys.handleKeyPressed(boardScreen, openBoardKeyCode, 0, 0, 0, 0);

        Assertions.assertTrue(handled);
        Assertions.assertFalse(closed[0]);
    }
}
