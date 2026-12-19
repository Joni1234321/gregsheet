package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class NodeInspectorPanelSubComponentTest {

    @BeforeAll
    public static void init() {
        ApiMods.init();
    }

    @Test
    public void testSubInspectorsInstantiationAndNullSafety() {
        ClientGuiWidgets.DetailsPanel panel = new ClientGuiWidgets.DetailsPanel(null);

        Assertions.assertNotNull(panel.getMachineInspector());
        Assertions.assertNotNull(panel.getJunctionInspector());
        Assertions.assertNotNull(panel.getBoundaryPinInspector());
        Assertions.assertNotNull(panel.getPageSettingsInspector());

        Assertions.assertNull(panel.getActiveInspector());
        Assertions.assertEquals(0, panel.getPanelWidth());
        Assertions.assertEquals(160, panel.getPanelHeight());
        Assertions.assertFalse(panel.isVisible());
        Assertions.assertFalse(panel.isPageSettingsMode());
    }

    @Test
    public void testSubInspectorContentHeights() {
        ClientGuiWidgets.DetailsPanel panel = new ClientGuiWidgets.DetailsPanel(null);

        Assertions.assertEquals(240, panel.getJunctionInspector().getContentHeight());
        Assertions.assertEquals(240, panel.getBoundaryPinInspector().getContentHeight());
        Assertions.assertEquals(210, panel.getPageSettingsInspector().getContentHeight());
        Assertions.assertEquals(0, panel.getMachineInspector().getContentHeight());

        ApiModelNode node = ApiModelNode.create("Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        int machineContentH = panel.getMachineInspector().calculateContentHeight(node);
        Assertions.assertTrue(machineContentH > 100);
    }

    @Test
    public void testTierDelegationsToMachineInspector() {
        ClientGuiWidgets.DetailsPanel panel = new ClientGuiWidgets.DetailsPanel(null);
        ApiModelNode node = ApiModelNode.create("Combustion Generator", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_combustion_generator"));

        Assertions.assertEquals(
                panel.getMachineInspector().getInspectorTiers(node),
                panel.getInspectorTiers(node)
        );
        Assertions.assertEquals(
                panel.getMachineInspector().getTierControlsHeight(node),
                panel.getTierControlsHeight(node)
        );
    }

    @Test
    public void testPageSettingsModeLifecycle() {
        ClientGuiWidgets.DetailsPanel panel = new ClientGuiWidgets.DetailsPanel(null);
        panel.openPageSettings();

        Assertions.assertTrue(panel.isPageSettingsMode());
        Assertions.assertTrue(panel.isVisible());
        Assertions.assertEquals(ClientGuiWidgets.DetailsPanel.PANEL_WIDTH, panel.getPanelWidth());
        Assertions.assertTrue(panel.getActiveInspector() instanceof ClientDialogDetails.PageSettings);

        panel.close();
        Assertions.assertFalse(panel.isPageSettingsMode());
        Assertions.assertFalse(panel.isVisible());
        Assertions.assertEquals(0, panel.getPanelWidth());
    }

    @Test
    public void testActiveInspectorResolutionWithMockNodes() {
        ClientGuiWidgets.DetailsPanel panel = new ClientGuiWidgets.DetailsPanel(null);

        ApiModelNode machineNode = ApiModelNode.create("Wiremill", 50.0, 16.0, ApiModelTypes.Voltage.LV);
        ClientGuiNode machineWidget = new ClientGuiNode(machineNode, null);
        panel.setTargetWidget(machineWidget);
        Assertions.assertTrue(panel.getActiveInspector() instanceof ClientDialogDetails.Machine);

        ApiModelNode junctionNode = ApiModelNode.createReroute(10.0, 20.0);
        ClientGuiNode junctionWidget = new ClientGuiNode(junctionNode, null);
        panel.setTargetWidget(junctionWidget);
        Assertions.assertTrue(panel.getActiveInspector() instanceof ClientDialogDetails.Junction);

        ApiModelPorts.ModuleInput pinNode = new ApiModelPorts.ModuleInput("pin_1", "Input Pin", null);
        ClientGuiNode pinWidget = new ClientGuiNode(pinNode, null);
        panel.setTargetWidget(pinWidget);
        Assertions.assertTrue(panel.getActiveInspector() instanceof ClientDialogDetails.BoundaryPin);

        panel.openPageSettings();
        Assertions.assertTrue(panel.getActiveInspector() instanceof ClientDialogDetails.PageSettings);
    }

    @Test
    public void testSubInspectorsBindingAndUnbindingLifecycle() {
        ClientGuiWidgets.DetailsPanel panel = new ClientGuiWidgets.DetailsPanel(null);

        ApiModelNode machineNode = ApiModelNode.create("Wiremill", 50.0, 16.0, ApiModelTypes.Voltage.LV);
        ClientGuiNode machineWidget = new ClientGuiNode(machineNode, null);
        panel.setTargetWidget(machineWidget);
        Assertions.assertSame(machineWidget, panel.getMachineInspector().getTargetWidget());
        Assertions.assertTrue(panel.isVisible());
        Assertions.assertEquals(ClientGuiWidgets.DetailsPanel.PANEL_WIDTH, panel.getPanelWidth());

        ApiModelNode junctionNode = ApiModelNode.createReroute(10.0, 20.0);
        ClientGuiNode junctionWidget = new ClientGuiNode(junctionNode, null);
        panel.setTargetWidget(junctionWidget);
        Assertions.assertSame(junctionWidget, panel.getJunctionInspector().getTargetWidget());

        panel.close();
        Assertions.assertNull(panel.getMachineInspector().getTargetWidget());
        Assertions.assertNull(panel.getJunctionInspector().getTargetWidget());
        Assertions.assertNull(panel.getBoundaryPinInspector().getTargetWidget());
        Assertions.assertFalse(panel.isVisible());
        Assertions.assertEquals(0, panel.getPanelWidth());

        panel.setTargetWidget(machineWidget);
        Assertions.assertSame(machineWidget, panel.getMachineInspector().getTargetWidget());
        panel.setTargetWidget(null);
        Assertions.assertNull(panel.getMachineInspector().getTargetWidget());
    }

    @Test
    public void testSubInspectorClickConsumptionPreventsBleedThrough() {
        ClientGuiWidgets.DetailsPanel panel = new ClientGuiWidgets.DetailsPanel(null);

        ApiModelNode machineNode = ApiModelNode.create("Wiremill", 50.0, 16.0, ApiModelTypes.Voltage.LV);
        ClientGuiNode machineWidget = new ClientGuiNode(machineNode, null);
        panel.getMachineInspector().bind(machineWidget);

        boolean machineConsumed = panel.getMachineInspector().mouseClicked(100, 50, 110, 60, 0);
        Assertions.assertTrue(machineConsumed);

        ApiModelNode junctionNode = ApiModelNode.createReroute(10.0, 20.0);
        ClientGuiNode junctionWidget = new ClientGuiNode(junctionNode, null);
        panel.getJunctionInspector().bind(junctionWidget);
        boolean junctionConsumed = panel.getJunctionInspector().mouseClicked(100, 50, 110, 60, 0);
        Assertions.assertTrue(junctionConsumed);

        ApiModelPorts.ModuleInput pinNode = new ApiModelPorts.ModuleInput("pin_1", "Input Pin", null);
        ClientGuiNode pinWidget = new ClientGuiNode(pinNode, null);
        panel.getBoundaryPinInspector().bind(pinWidget);
        boolean pinConsumed = panel.getBoundaryPinInspector().mouseClicked(100, 50, 110, 60, 0);
        Assertions.assertTrue(pinConsumed);

        panel.getPageSettingsInspector().bind(null);
        boolean pageConsumed = panel.getPageSettingsInspector().mouseClicked(100, 50, 110, 60, 0);
        Assertions.assertTrue(pageConsumed);
    }

    @Test
    public void testJunctionAndBoundaryPinHeightSafety() {
        ClientGuiWidgets.DetailsPanel panel = new ClientGuiWidgets.DetailsPanel(null);

        ApiModelNode junctionNode = ApiModelNode.createReroute(10.0, 20.0);
        ClientGuiNode junctionWidget = new ClientGuiNode(junctionNode, null);
        panel.setTargetWidget(junctionWidget);
        Assertions.assertEquals(240, panel.getPanelHeight());

        ApiModelPorts.ModuleInput pinNode = new ApiModelPorts.ModuleInput("pin_1", "Input Pin", null);
        ClientGuiNode pinWidget = new ClientGuiNode(pinNode, null);
        panel.setTargetWidget(pinWidget);
        Assertions.assertEquals(240, panel.getPanelHeight());
    }
}
