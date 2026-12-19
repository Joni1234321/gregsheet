package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(TestMinecraftBootstrap.class)
public class SharedMachinePoolClickCoordinatesRegressionTest {

    @Test
    @DisplayName("Verify that clicking the bottom-right border of sub-card 1 does not mistakenly trigger Blue Topaz port")
    public void testSubCardBottomBorderDoesNotTriggerPortHit() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelBox frame = new ApiModelBox("sp_cutter_frame", "Large Cutter Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 260);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(1.0);
        graph.addFrame(frame);

        // Sub-card 1: Large Cutter with Water input and Blue Topaz + Black Dust outputs
        ApiModelNode sub1 = ApiModelNode.create("Large Cutter [LCt]", 100, 20, ApiModelTypes.Voltage.HV);
        sub1.getInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 100.0));
        sub1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:blue_topaz_ore"), "Blue Topaz Ore", 1.0));
        sub1.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:black_dust"), "Black Dust", 1.0));
        sub1.setMachineCount(0.07);
        graph.addNode(sub1);
        frame.addRecipeInline(sub1, graph);

        // Sub-card 2: Large Cutter second recipe
        ApiModelNode sub2 = ApiModelNode.create("Large Cutter [LCt]", 100, 20, ApiModelTypes.Voltage.HV);
        sub2.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:red_garnet_ore"), "Red Garnet Ore", 1.0));
        sub2.setMachineCount(0.09);
        graph.addNode(sub2);
        frame.addRecipeInline(sub2, graph);

        frame.relayoutEmbeddedCards(graph);

        ClientGuiLayout.SubCardBounds bounds1 = ClientGuiLayout.SubCard.compute(frame, sub1);
        Assertions.assertEquals(1, bounds1.inputPorts().size());
        Assertions.assertEquals(2, bounds1.outputPorts().size());

        // 1. Port 0 (Blue Topaz) detection at its exact hit box
        var blueTopazPort = bounds1.findPort(false, 0);
        Assertions.assertNotNull(blueTopazPort);
        var hitTopaz = ClientRenderPanel.findHoveredEmbeddedPort(graph, blueTopazPort.anchorX(), blueTopazPort.anchorY());
        Assertions.assertNotNull(hitTopaz);
        Assertions.assertFalse(hitTopaz.isInput());
        Assertions.assertEquals(0, hitTopaz.portIndex());
        Assertions.assertEquals("Blue Topaz Ore", hitTopaz.stack().getDisplayName());

        // 2. Port 1 (Black Dust) detection at its exact hit box
        var blackDustPort = bounds1.findPort(false, 1);
        Assertions.assertNotNull(blackDustPort);
        var hitDust = ClientRenderPanel.findHoveredEmbeddedPort(graph, blackDustPort.anchorX(), blackDustPort.anchorY());
        Assertions.assertNotNull(hitDust);
        Assertions.assertFalse(hitDust.isInput());
        Assertions.assertEquals(1, hitDust.portIndex());
        Assertions.assertEquals("Black Dust", hitDust.stack().getDisplayName());

        // 3. Regression verification: Click at bottom-right border of sub-card 1 (the red circle in user screenshot)
        double card1X = sub1.getPosX();
        double card1Y = sub1.getPosY();
        double card1W = sub1.getCardWidth();
        double card1H = sub1.getCardHeight();

        // The red circle is at X ~ (cardX + cardW - 15), Y ~ (cardY + cardH - 3)
        double redCircleX = card1X + card1W - 15.0;
        double redCircleY = card1Y + card1H - 3.0;

        var hitAtRedCircle = ClientRenderPanel.findHoveredEmbeddedPort(graph, redCircleX, redCircleY);
        Assertions.assertNull(hitAtRedCircle, "Clicking sub-card bottom-right border must NOT detect any port!");

        // 4. Also verify that standard ClientGuiNode bounds are completely suppressed
        ClientGuiNode widget1 = new ClientGuiNode(sub1, null);
        Assertions.assertFalse(widget1.isPointInside(redCircleX, redCircleY));
        Assertions.assertEquals(-1, widget1.getHoveredOutputPortIndex(redCircleX, redCircleY));
    }

    @Test
    @DisplayName("Verify that transitionToEmbeddedPanel synchronizes containedNodeIds properly")
    public void testTransitionToEmbeddedPanelSyncsContainedNodeIds() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode n1 = ApiModelNode.create("Cutter 1", 100, 20, ApiModelTypes.Voltage.HV);
        n1.setPos(120, 140);
        n1.setCardWidth(180);
        n1.setCardHeight(100);
        graph.addNode(n1);

        ApiModelBox frame = new ApiModelBox("test_frame", "Shared Pool", ApiModelBox.COLOR_CYAN, 100, 100, 360, 260);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        // Frame was in EXPANDED_FRAME mode, transition to EMBEDDED_PANEL
        frame.setViewMode(ApiModelTypes.PoolView.EMBEDDED_PANEL, graph);

        Assertions.assertTrue(frame.containsNode(n1.getId()));
        Assertions.assertTrue(graph.isNodeInEmbeddedPanel(n1.getId()));
        Assertions.assertTrue(graph.isNodeInFoldedOrEmbeddedFrame(n1.getId()));
    }
}
