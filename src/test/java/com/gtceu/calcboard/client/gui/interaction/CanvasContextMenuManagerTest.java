package com.gtceu.calcboard.client.gui.interaction;

import com.gtceu.calcboard.api.model.IngredientStack;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.type.GTVoltageTier;
import com.gtceu.calcboard.client.gui.BoardScreen;
import com.gtceu.calcboard.client.gui.widget.NodeWidget;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

public class CanvasContextMenuManagerTest {

    @Test
    public void testJunctionContextMenuContainsFlipAction() {
        CanvasContextMenuManager menuManager = new CanvasContextMenuManager(null);
        RecipeNode reroute = RecipeNode.createReroute(100.0, 100.0);
        NodeWidget widget = new NodeWidget(reroute);
        menuManager.openForJunctionNode(100, 100, widget);

        var flipItemOpt = menuManager.getItems().stream()
                .filter(item -> "gui.gtcalcboard.menu.flip_node".equals(item.labelKey()) && "F".equals(item.shortcut()))
                .findFirst();
        Assertions.assertTrue(flipItemOpt.isPresent());

        var flipItem = flipItemOpt.get();
        Assertions.assertFalse(reroute.isFlipped());
        flipItem.action().run();
        Assertions.assertTrue(reroute.isFlipped());
        flipItem.action().run();
        Assertions.assertFalse(reroute.isFlipped());
    }

    @Test
    public void testStandardNodeContextMenuContainsFlipAction() {
        CanvasContextMenuManager menuManager = new CanvasContextMenuManager(null);
        RecipeNode node = RecipeNode.create("Centrifuge", 20.0, 32.0, GTVoltageTier.LV);
        NodeWidget widget = new NodeWidget(node);
        menuManager.openForNode(100, 100, widget);

        var flipItemOpt = menuManager.getItems().stream()
                .filter(item -> "gui.gtcalcboard.menu.flip_node".equals(item.labelKey()) && "F".equals(item.shortcut()))
                .findFirst();
        Assertions.assertTrue(flipItemOpt.isPresent());

        var flipItem = flipItemOpt.get();
        Assertions.assertFalse(node.isFlipped());
        flipItem.action().run();
        Assertions.assertTrue(node.isFlipped());
        flipItem.action().run();
        Assertions.assertFalse(node.isFlipped());
    }

    @Test
    public void testFrameContextMenuContainsConfigureAndDeleteActions() {
        CanvasContextMenuManager menuManager = new CanvasContextMenuManager(null);
        com.gtceu.calcboard.api.model.CanvasGroupFrame frame = new com.gtceu.calcboard.api.model.CanvasGroupFrame(
                "f1", "Test Frame", com.gtceu.calcboard.api.model.CanvasGroupFrame.COLOR_CYAN, 0, 0, 200, 200
        );
        menuManager.openForFrame(100, 100, frame);

        var configOpt = menuManager.getItems().stream()
                .filter(item -> "gui.gtcalcboard.menu.configure_frame".equals(item.labelKey()))
                .findFirst();
        Assertions.assertTrue(configOpt.isPresent(), "Configure frame menu item should be present");

        var deleteOpt = menuManager.getItems().stream()
                .filter(item -> "gui.gtcalcboard.menu.delete_frame".equals(item.labelKey()) && item.isDanger())
                .findFirst();
        Assertions.assertTrue(deleteOpt.isPresent(), "Delete frame menu item should be present");
        Assertions.assertEquals("Del", deleteOpt.get().shortcut());
    }

    @Test
    public void testSelectionContextMenuContainsAutoConnectWhenAtLeastTwoNodesSelected() {
        BoardScreen screen = new BoardScreen();
        CanvasContextMenuManager menuManager = new CanvasContextMenuManager(screen);

        screen.getSelectedNodeIds().add("n1");
        menuManager.openForSelection(100, 100);
        Assertions.assertFalse(menuManager.getItems().stream()
                .anyMatch(item -> "gui.gtcalcboard.menu.auto_connect".equals(item.labelKey())));

        screen.getSelectedNodeIds().add("n2");
        menuManager.openForSelection(100, 100);
        Assertions.assertTrue(menuManager.getItems().stream()
                .anyMatch(item -> "gui.gtcalcboard.menu.auto_connect".equals(item.labelKey())));
    }

    private static RecipeNode createMachineWithPorts() {
        RecipeNode node = RecipeNode.create("Ore Washer", 100, 20, GTVoltageTier.LV);
        node.addInput(IngredientStack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 1.0));
        node.addOutput(IngredientStack.item(ResourceLocation.tryParse("gtceu:stone_dust"), "Stone Dust", 1.0));
        return node;
    }

    private static List<String> labelKeys(CanvasContextMenuManager menuManager) {
        return menuManager.getItems().stream().map(CanvasContextMenuManager.ContextMenuItem::labelKey).toList();
    }

    @Test
    public void testPortMenuOnlyOffersActionsThatApply() {
        CanvasContextMenuManager menuManager = new CanvasContextMenuManager(null);
        NodeWidget widget = new NodeWidget(createMachineWithPorts());

        menuManager.openForPort(100, 100, widget, true, 0);
        Assertions.assertEquals(List.of("gui.gtcalcboard.menu.swap_ore", "gui.gtcalcboard.menu.hide_port"), labelKeys(menuManager),
                "An ore input can be swapped, but has no alternatives to cycle and is not on a module page");

        menuManager.openForPort(100, 100, widget, false, 0);
        Assertions.assertEquals(List.of(
                "gui.gtcalcboard.menu.void_port",
                "gui.gtcalcboard.menu.target_rate",
                "gui.gtcalcboard.menu.hide_port"), labelKeys(menuManager));
    }

    @Test
    public void testMenusPutCommonActionsFirst() {
        CanvasContextMenuManager menuManager = new CanvasContextMenuManager(null);

        menuManager.openForCanvas(100, 100, 0, 0);
        Assertions.assertEquals(java.util.Arrays.asList(
                "gui.gtcalcboard.menu.add_recipe",
                "gui.gtcalcboard.menu.paste",
                "gui.gtcalcboard.menu.add_sticky_note",
                "gui.gtcalcboard.menu.add_junction",
                null,
                "gui.gtcalcboard.menu.auto_connect",
                "gui.gtcalcboard.menu.auto_ratio",
                null,
                "gui.gtcalcboard.menu.fit_view",
                "gui.gtcalcboard.menu.page_settings"), labelKeys(menuManager));

        menuManager.openForNode(100, 100, new NodeWidget(createMachineWithPorts()));
        Assertions.assertEquals(java.util.Arrays.asList(
                "gui.gtcalcboard.menu.switch_recipe",
                "gui.gtcalcboard.menu.toggle_base_anchor",
                "gui.gtcalcboard.menu.inspect_node",
                null,
                "gui.gtcalcboard.menu.duplicate_node",
                "gui.gtcalcboard.menu.flip_node",
                "gui.gtcalcboard.menu.delete_node"), labelKeys(menuManager));

        menuManager.openForNode(100, 100, new NodeWidget(RecipeNode.createReroute(0, 0)));
        Assertions.assertEquals(java.util.Arrays.asList(
                "gui.gtcalcboard.menu.configure_junction",
                "gui.gtcalcboard.menu.inspect_node",
                null,
                "gui.gtcalcboard.menu.duplicate_node",
                "gui.gtcalcboard.menu.flip_node",
                "gui.gtcalcboard.menu.delete_node"), labelKeys(menuManager));
    }

    @Test
    public void testOpeningThePortMenuDoesNotHideThePort() {
        CanvasContextMenuManager menuManager = new CanvasContextMenuManager(null);
        RecipeNode node = createMachineWithPorts();
        menuManager.openForPort(100, 100, new NodeWidget(node), false, 0);
        Assertions.assertFalse(node.isOutputPortHidden(0));
        Assertions.assertFalse(node.isOutputPortVoided(0));
    }
}
