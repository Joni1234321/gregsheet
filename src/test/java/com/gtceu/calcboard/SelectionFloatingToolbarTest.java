package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

public class SelectionFloatingToolbarTest {

    @Test
    public void testInitializationHeadlessSafety() {
        ClientGuiWidgets.SelectionBar widget = new ClientGuiWidgets.SelectionBar(null);
        Assertions.assertNotNull(widget);
        Assertions.assertFalse(widget.isVisible());
        Assertions.assertEquals(ClientGuiWidgets.SelectionBar.BAR_HEIGHT, widget.getBarHeight());
    }

    @Test
    public void testMouseClickedOutsideWhenNotVisible() {
        ClientGuiWidgets.SelectionBar widget = new ClientGuiWidgets.SelectionBar(null);
        boolean handled = widget.mouseClicked(100, 100, 0);
        Assertions.assertFalse(handled);
    }

    @Test
    public void testActionTriggerSafety() {
        AtomicBoolean ran = new AtomicBoolean(false);
        ClientGuiWidgets.SelectionBar.ToolbarAction action = new ClientGuiWidgets.SelectionBar.ToolbarAction(
                "▤",
                net.minecraft.network.chat.Component.literal("Frame"),
                net.minecraft.network.chat.Component.literal("Tooltip"),
                () -> ran.set(true),
                false
        );

        Assertions.assertEquals("▤", action.icon());
        Assertions.assertFalse(action.isDanger());
        action.action().run();
        Assertions.assertTrue(ran.get());
        Assertions.assertTrue(action.available().getAsBoolean());
    }

    @Test
    public void testConnectActionAvailableOnlyWhenAtLeastTwoNodesSelected() {
        com.gtceu.calcboard.ClientGuiScreen screen = new com.gtceu.calcboard.ClientGuiScreen();
        ClientGuiWidgets.SelectionBar widget = new ClientGuiWidgets.SelectionBar(screen);

        ClientGuiWidgets.SelectionBar.ToolbarAction connectAction = widget.getActions().stream()
                .filter(a -> "↔".equals(a.icon()))
                .findFirst()
                .orElseThrow();

        screen.getSelectedNodeIds().clear();
        screen.getSelectedFrameIds().clear();
        screen.getSelectedNodeIds().add("n1");
        Assertions.assertFalse(connectAction.available().getAsBoolean());

        screen.getSelectedNodeIds().add("n2");
        Assertions.assertTrue(connectAction.available().getAsBoolean());

        screen.getSelectedNodeIds().clear();
        screen.getSelectedNodeIds().add("n1");
        com.gtceu.calcboard.ApiModelBox frame = new com.gtceu.calcboard.ApiModelBox(
                "frame_1", "Shared Pool", 0, 0, 200, 200, 0xFF222222
        );
        com.gtceu.calcboard.ApiModelNode frameNode = new com.gtceu.calcboard.ApiModelNode(
                "fn1", "Frame Machine", 10, 10, com.gtceu.calcboard.ApiModelTypes.Voltage.LV
        );
        screen.getGraph().addNode(frameNode);
        frame.getContainedNodeIds().add("fn1");
        screen.getGraph().addFrame(frame);
        screen.getSelectedFrameIds().add("frame_1");

        Assertions.assertTrue(connectAction.available().getAsBoolean());
    }

    @Test
    public void testButtonClickedHeadlessSoundSafety() throws Exception {
        com.gtceu.calcboard.ClientGuiScreen screen = new com.gtceu.calcboard.ClientGuiScreen();
        ClientGuiWidgets.SelectionBar widget = new ClientGuiWidgets.SelectionBar(screen);

        java.lang.reflect.Method playClick = ClientGuiWidgets.SelectionBar.class.getDeclaredMethod("playClickSound");
        playClick.setAccessible(true);
        Assertions.assertDoesNotThrow(() -> playClick.invoke(widget));
    }
}
