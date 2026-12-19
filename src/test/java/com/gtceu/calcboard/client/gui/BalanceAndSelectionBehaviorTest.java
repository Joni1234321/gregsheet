package com.gtceu.calcboard.client.gui;

import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.IngredientStack;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.storage.BoardManager;
import com.gtceu.calcboard.api.type.GTVoltageTier;
import com.gtceu.calcboard.client.gui.interaction.CanvasContextMenuManager;
import com.gtceu.calcboard.client.gui.tutorial.TutorialManager;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

public class BalanceAndSelectionBehaviorTest {

    private static final ResourceLocation PLATE = ResourceLocation.tryParse("gtceu:aerogel_sheet");

    private BoardScreen screen;
    private FlowGraph graph;
    private RecipeNode producer;
    private RecipeNode consumer;

    @BeforeEach
    public void setUp() {
        TutorialManager.getInstance().stopTutorial();
        BoardManager.getInstance().resetToDefault();
        screen = new BoardScreen();
        graph = screen.getGraph();

        producer = RecipeNode.create(ResourceLocation.tryParse("gtceu:extractor"), "Extractor", 20, 30, GTVoltageTier.LV);
        producer.getOutputs().add(IngredientStack.item(PLATE, "Aerogel Sheet", 1.0));
        consumer = RecipeNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Reactor", 240, 30, GTVoltageTier.LV);
        consumer.getInputs().add(IngredientStack.item(PLATE, "Aerogel Sheet", 1.0));
        graph.addNode(producer);
        graph.addNode(consumer);
        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);
        screen.rebuildWidgets();
    }

    @AfterEach
    public void tearDown() {
        TutorialManager.getInstance().stopTutorial();
        BoardManager.getInstance().resetToDefault();
    }

    private void pressAltR() {
        Assertions.assertTrue(BoardHotkeyHandler.handleKeyPressed(screen, GLFW.GLFW_KEY_R, 0, GLFW.GLFW_MOD_ALT, 0, 0));
    }

    private void undo() {
        BoardManager.getInstance().getActivePage().getHistoryManager().undo(graph);
    }

    private void runMenuItem(CanvasContextMenuManager menu, String labelKey) {
        menu.getItems().stream().filter(i -> labelKey.equals(i.labelKey())).findFirst().orElseThrow().action().run();
    }

    private void toggleBalanceMarkerFromMenu(RecipeNode node) {
        CanvasContextMenuManager menu = new CanvasContextMenuManager(screen);
        menu.openForNode(0, 0, screen.findWidgetForNode(node));
        runMenuItem(menu, "gui.gtcalcboard.menu.toggle_base_anchor");
    }

    @Test
    public void testAltRFollowsTheDefaultRatioModeSetting() {
        graph.setBaseNode(consumer);

        BoardManager.getInstance().setAutoRatioFractionalDefault(true);
        pressAltR();
        Assertions.assertEquals(1.0 / 12.0, producer.getMachineCount(), 0.005);

        BoardManager.getInstance().setAutoRatioFractionalDefault(false);
        pressAltR();
        Assertions.assertEquals(1.0, producer.getMachineCount(), 0.001);
    }

    @Test
    public void testUndoGivesTheBalanceMarkerBack() {
        toggleBalanceMarkerFromMenu(producer);
        Assertions.assertSame(producer, graph.findBaseNode());

        toggleBalanceMarkerFromMenu(consumer);
        Assertions.assertSame(consumer, graph.findBaseNode());

        undo();
        Assertions.assertSame(producer, graph.findBaseNode());
        undo();
        Assertions.assertNull(graph.findBaseNode());

        BoardManager.getInstance().getActivePage().getHistoryManager().redo(graph);
        BoardManager.getInstance().getActivePage().getHistoryManager().redo(graph);
        Assertions.assertSame(consumer, graph.findBaseNode());
    }

    @Test
    public void testNextAlternativeFromTheMenuCanBeUndone() {
        ResourceLocation other = ResourceLocation.tryParse("gtceu:other_sheet");
        IngredientStack input = consumer.getInputs().get(0);
        input.setAlternatives(java.util.List.of(PLATE, other));
        CanvasContextMenuManager menu = new CanvasContextMenuManager(screen);
        menu.openForPort(0, 0, screen.findWidgetForNode(consumer), true, 0);

        runMenuItem(menu, "gui.gtcalcboard.menu.cycle_alternative");
        Assertions.assertEquals(other, input.getId());

        undo();
        Assertions.assertEquals(PLATE, input.getId());
    }

    @Test
    public void testClickingAMachineLeavesTheSidePanelClosed() {
        screen.selectNode(producer.getId(), false);
        Assertions.assertTrue(screen.isNodeSelected(producer.getId()));
        Assertions.assertFalse(screen.getNodeInspectorPanel().isVisible());
    }

    @Test
    public void testOpenSidePanelFollowsTheSelection() {
        screen.openNodeInspector(screen.findWidgetForNode(producer));
        screen.selectNode(consumer.getId(), false);
        Assertions.assertTrue(screen.getNodeInspectorPanel().isVisible());
        Assertions.assertSame(consumer, screen.getNodeInspectorPanel().getTargetWidget().getNode());
    }

    @Test
    public void testSlimCardsStillOpenTheSidePanelOnClick() {
        BoardManager.getInstance().setSlimCardMode(true);
        screen.selectNode(producer.getId(), false);
        Assertions.assertTrue(screen.getNodeInspectorPanel().isVisible());
    }
}
