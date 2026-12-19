package com.gtceu.calcboard;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CanvasStateMachineTest {

    private ClientGuiInput.Context context;
    private ClientGuiInput.StateMachine stateMachine;

    @BeforeEach
    void setUp() {
        ClientGuiCanvas.PanZoom panZoomHandler = new ClientGuiCanvas.PanZoom();
        ClientGuiCanvas.Selection selectionHandler = new ClientGuiCanvas.Selection();
        ClientGuiCanvas.QuickAdd quickAddMarkerHandler = new ClientGuiCanvas.QuickAdd();
        ClientGuiCanvas.Boxes frameHandler = new ClientGuiCanvas.Boxes();
        ClientGuiCanvas.Notes noteHandler = new ClientGuiCanvas.Notes();
        ClientGuiWires.Interaction wireHandler = new ClientGuiWires.Interaction();
        ClientGuiCanvas.ContextMenu contextMenuManager = new ClientGuiCanvas.ContextMenu(null);

        context = new ClientGuiInput.Context(
                null,
                null,
                panZoomHandler,
                selectionHandler,
                quickAddMarkerHandler,
                frameHandler,
                noteHandler,
                wireHandler,
                contextMenuManager
        );
        stateMachine = new ClientGuiInput.StateMachine(context);
    }

    @Test
    void testInitialStateIsIdle() {
        assertNotNull(stateMachine.getCurrentState());
        assertEquals(ClientGuiInput.Idle.STATE_NAME, stateMachine.getCurrentState().getStateName());
        assertTrue(stateMachine.isInState(ClientGuiInput.Idle.class));
        assertFalse(stateMachine.isInState(ClientGuiInput.WireConnecting.class));
    }

    @Test
    void testTransitionToWireConnectingState() {
        ClientGuiInput.WireConnecting wireState = new ClientGuiInput.WireConnecting();
        stateMachine.transitionTo(wireState);

        assertEquals(ClientGuiInput.WireConnecting.STATE_NAME, stateMachine.getCurrentState().getStateName());
        assertTrue(stateMachine.isInState(ClientGuiInput.WireConnecting.class));
        assertFalse(stateMachine.isInState(ClientGuiInput.Idle.class));
    }

    @Test
    void testReturnToIdle() {
        stateMachine.transitionTo(new ClientGuiInput.BoxSelecting());
        assertTrue(stateMachine.isInState(ClientGuiInput.BoxSelecting.class));

        stateMachine.returnToIdle();
        assertTrue(stateMachine.isInState(ClientGuiInput.Idle.class));
    }

    @Test
    void testCancelCurrentInteractionCleansUpAndReturnsToIdle() {
        context.getDragStartPositions().put("test_node", new double[]{10.0, 20.0});
        stateMachine.transitionTo(new ClientGuiInput.NodeDragging());
        assertTrue(stateMachine.isInState(ClientGuiInput.NodeDragging.class));

        stateMachine.cancelCurrentInteraction();
        assertTrue(stateMachine.isInState(ClientGuiInput.Idle.class));
        assertTrue(context.getDragStartPositions().isEmpty());
    }

    @Test
    void testSameStateTransitionIsNoOp() {
        ClientGuiInput.State current = stateMachine.getCurrentState();
        stateMachine.transitionTo(current);
        assertEquals(current, stateMachine.getCurrentState());
    }

    @Test
    void testBoxSelectingStateLifecycle() {
        ClientGuiInput.BoxSelecting boxState = new ClientGuiInput.BoxSelecting();
        stateMachine.transitionTo(boxState);
        assertTrue(stateMachine.isInState(ClientGuiInput.BoxSelecting.class));

        stateMachine.dispatchMouseDown(100, 100, 0);
        stateMachine.dispatchMouseDrag(150, 150, 0, 50, 50);
        stateMachine.dispatchMouseUp(150, 150, 0);

        assertTrue(stateMachine.isInState(ClientGuiInput.Idle.class));
    }

    @Test
    void testPanningStateLifecycle() {
        ClientGuiInput.Panning panState = new ClientGuiInput.Panning();
        stateMachine.transitionTo(panState);
        assertTrue(stateMachine.isInState(ClientGuiInput.Panning.class));

        stateMachine.dispatchMouseUp(100, 100, 1);
        assertTrue(stateMachine.isInState(ClientGuiInput.Idle.class));
    }
}
