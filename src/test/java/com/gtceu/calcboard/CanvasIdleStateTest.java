package com.gtceu.calcboard;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CanvasIdleStateTest {

    private ClientGuiScreen screen;
    private ClientGuiInput.Context context;
    private ClientGuiInput.StateMachine stateMachine;
    private ClientGuiInput.Idle idleState;

    @BeforeEach
    @AfterEach
    void cleanup() {
        ApiStorage.getInstance().resetToDefault();
    }

    @BeforeEach
    void setUp() {
        screen = new ClientGuiScreen();
        ClientGuiCanvas.PanZoom panZoomHandler = new ClientGuiCanvas.PanZoom();
        ClientGuiCanvas.Selection selectionHandler = new ClientGuiCanvas.Selection();
        ClientGuiCanvas.QuickAdd quickAddMarkerHandler = new ClientGuiCanvas.QuickAdd();
        ClientGuiCanvas.Boxes frameHandler = new ClientGuiCanvas.Boxes();
        ClientGuiCanvas.Notes noteHandler = new ClientGuiCanvas.Notes();
        ClientGuiWires.Interaction wireHandler = new ClientGuiWires.Interaction();
        ClientGuiCanvas.ContextMenu contextMenuManager = new ClientGuiCanvas.ContextMenu(null);

        context = new ClientGuiInput.Context(
                screen,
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
        idleState = new ClientGuiInput.Idle();
    }

    @Test
    void testCommitCompoundNodeEditsWithoutConcurrentModificationException() {
        ApiModelGraph graph = screen.getGraph();
        ApiModelNode compoundNode = ApiModelNode.create("Compound Node", 100, 100, ApiModelTypes.Voltage.LV);
        compoundNode.setPosX(500);
        compoundNode.setPosY(500);
        compoundNode.setCompoundMetadata("group_1", 0, 2, compoundNode.getId());
        ApiModelNode siblingNode = ApiModelNode.create("Sibling Node", 300, 100, ApiModelTypes.Voltage.LV);
        siblingNode.setPosX(800);
        siblingNode.setPosY(500);
        siblingNode.setCompoundMetadata("group_1", 1, 2, compoundNode.getId());

        graph.addNode(compoundNode);
        graph.addNode(siblingNode);
        screen.rebuildWidgets();

        ClientGuiNode targetWidget = screen.getNodeWidgets().get(0);
        targetWidget.getCountEditor().startEditing();
        targetWidget.getCountEditor().getEditor().setText("3.5");
        Assertions.assertTrue(targetWidget.isAnyEditorActive());

        Assertions.assertDoesNotThrow(() -> {
            idleState.onMouseDown(context, 0, 0, 0);
        });

        Assertions.assertEquals(3.5, compoundNode.getMachineCount(), 0.0001);
    }

    @Test
    void testCommitModuleNodeEditsWithoutConcurrentModificationException() {
        ApiModelGraph graph = screen.getGraph();
        ApiModelNode moduleNode = ApiModelNode.create("Module Node", 100, 100, ApiModelTypes.Voltage.LV);
        moduleNode.setPosX(500);
        moduleNode.setPosY(500);
        moduleNode.setModule(true);
        moduleNode.setSubPageId("subpage_test");
        ApiModelNode secondNode = ApiModelNode.create("Second Node", 300, 100, ApiModelTypes.Voltage.LV);
        secondNode.setPosX(800);
        secondNode.setPosY(500);

        graph.addNode(moduleNode);
        graph.addNode(secondNode);
        screen.rebuildWidgets();

        ClientGuiNode targetWidget = screen.getNodeWidgets().get(0);
        targetWidget.getCountEditor().startEditing();
        targetWidget.getCountEditor().getEditor().setText("2.0");
        Assertions.assertTrue(targetWidget.isAnyEditorActive());

        Assertions.assertDoesNotThrow(() -> {
            idleState.onMouseDown(context, 0, 0, 0);
        });

        Assertions.assertEquals(2.0, moduleNode.getMachineCount(), 0.0001);
    }
}
