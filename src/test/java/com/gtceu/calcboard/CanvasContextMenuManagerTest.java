package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

public class CanvasContextMenuManagerTest {

    @Test
    public void testJunctionContextMenuContainsFlipAction() {
        ClientGuiCanvas.ContextMenu menuManager = new ClientGuiCanvas.ContextMenu(null);
        ApiModelNode reroute = ApiModelNode.createReroute(100.0, 100.0);
        ClientGuiNode widget = new ClientGuiNode(reroute);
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
        ClientGuiCanvas.ContextMenu menuManager = new ClientGuiCanvas.ContextMenu(null);
        ApiModelNode node = ApiModelNode.create("Centrifuge", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        ClientGuiNode widget = new ClientGuiNode(node);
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
        ClientGuiCanvas.ContextMenu menuManager = new ClientGuiCanvas.ContextMenu(null);
        com.gtceu.calcboard.ApiModelBox frame = new com.gtceu.calcboard.ApiModelBox(
                "f1", "Test Frame", com.gtceu.calcboard.ApiModelBox.COLOR_CYAN, 0, 0, 200, 200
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
        ClientGuiScreen screen = new ClientGuiScreen();
        ClientGuiCanvas.ContextMenu menuManager = new ClientGuiCanvas.ContextMenu(screen);

        screen.getSelectedNodeIds().add("n1");
        menuManager.openForSelection(100, 100);
        Assertions.assertFalse(menuManager.getItems().stream()
                .anyMatch(item -> "gui.gtcalcboard.menu.auto_connect".equals(item.labelKey())));

        screen.getSelectedNodeIds().add("n2");
        menuManager.openForSelection(100, 100);
        Assertions.assertTrue(menuManager.getItems().stream()
                .anyMatch(item -> "gui.gtcalcboard.menu.auto_connect".equals(item.labelKey())));
    }

    private static ApiModelNode createMachineWithPorts() {
        ApiModelNode node = ApiModelNode.create("Ore Washer", 100, 20, ApiModelTypes.Voltage.LV);
        node.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 1.0));
        node.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:stone_dust"), "Stone Dust", 1.0));
        return node;
    }

    private static List<String> labelKeys(ClientGuiCanvas.ContextMenu menuManager) {
        return menuManager.getItems().stream().map(ClientGuiCanvas.ContextMenu.ContextMenuItem::labelKey).toList();
    }

    @Test
    public void testPortMenuOnlyOffersActionsThatApply() {
        ClientGuiCanvas.ContextMenu menuManager = new ClientGuiCanvas.ContextMenu(null);
        ClientGuiNode widget = new ClientGuiNode(createMachineWithPorts());

        menuManager.openForPort(100, 100, widget, true, 0);
        Assertions.assertEquals(Arrays.asList("gui.gtcalcboard.menu.find_maker", null, "gui.gtcalcboard.menu.swap_ore", "gui.gtcalcboard.menu.hide_port"), labelKeys(menuManager),
                "An ore input can be swapped, but has no alternatives to cycle and is not on a module page");

        menuManager.openForPort(100, 100, widget, false, 0);
        Assertions.assertEquals(Arrays.asList(
                "gui.gtcalcboard.menu.find_user",
                null,
                "gui.gtcalcboard.menu.void_port",
                "gui.gtcalcboard.menu.target_rate",
                "gui.gtcalcboard.menu.hide_port"), labelKeys(menuManager));
    }

    @Test
    public void testMenusPutCommonActionsFirst() {
        ClientGuiCanvas.ContextMenu menuManager = new ClientGuiCanvas.ContextMenu(null);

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
                "gui.gtcalcboard.arrange",
                "gui.gtcalcboard.menu.fit_view",
                "gui.gtcalcboard.menu.page_settings"), labelKeys(menuManager));

        menuManager.openForNode(100, 100, new ClientGuiNode(createMachineWithPorts()));
        Assertions.assertEquals(java.util.Arrays.asList(
                "gui.gtcalcboard.menu.switch_recipe",
                "gui.gtcalcboard.menu.toggle_base_anchor",
                "gui.gtcalcboard.menu.inspect_node",
                null,
                "gui.gtcalcboard.menu.duplicate_node",
                "gui.gtcalcboard.menu.flip_node",
                "gui.gtcalcboard.menu.delete_node"), labelKeys(menuManager));

        menuManager.openForNode(100, 100, new ClientGuiNode(ApiModelNode.createReroute(0, 0)));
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
        ClientGuiCanvas.ContextMenu menuManager = new ClientGuiCanvas.ContextMenu(null);
        ApiModelNode node = createMachineWithPorts();
        menuManager.openForPort(100, 100, new ClientGuiNode(node), false, 0);
        Assertions.assertFalse(node.isOutputPortHidden(0));
        Assertions.assertFalse(node.isOutputPortVoided(0));
    }
}
