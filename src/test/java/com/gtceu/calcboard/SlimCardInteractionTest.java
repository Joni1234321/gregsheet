package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

public class SlimCardInteractionTest {

    @BeforeAll
    public static void init() {
        ApiMods.init();
    }

    @BeforeEach
    public void setUp() {
        ApiStorage.getInstance().setSlimCardMode(true);
    }

    @AfterEach
    public void tearDown() {
        ApiStorage.getInstance().setSlimCardMode(false);
    }

    @Test
    public void testSlimCardModeDisablesCardTierControls() {
        ApiModelNode node = ApiModelNode.create("Centrifuge", 20.0, 30.0, ApiModelTypes.Voltage.MV);
        node.setPos(100.0, 100.0);
        node.setCardWidth(200);

        ClientGuiNode widget = new ClientGuiNode(node);

        int row2Y = 100 + 20 + 6 + 18; // 144
        double tierBtnX = 100 + 10;
        double tierBtnY = row2Y + 5;

        ApiStorage.getInstance().setSlimCardMode(true);
        Assertions.assertFalse(widget.isTierButtonHovered(tierBtnX, tierBtnY),
                "Tier button should not be hovered when in slim card mode");
        Assertions.assertFalse(widget.isOcButtonHovered(tierBtnX + 50, tierBtnY),
                "OC button should not be hovered when in slim card mode");
        Assertions.assertFalse(widget.isMachineConfigButtonHovered(tierBtnX + 80, tierBtnY),
                "Machine config button should not be hovered when in slim card mode");

        ApiStorage.getInstance().setSlimCardMode(false);
        Assertions.assertTrue(widget.isTierButtonHovered(tierBtnX, tierBtnY),
                "Tier button should be hovered when not in slim card mode");
    }

    @Test
    public void testSlimCardModeAlternativeInputCyclingOnScroll() {
        ApiModelNode node = ApiModelNode.create("Centrifuge", 20.0, 30.0, ApiModelTypes.Voltage.MV);
        node.setPos(100.0, 100.0);
        node.setCardWidth(200);

        ApiModelRecipe.Stack in = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1.0);
        in.setAlternatives(List.of(
                ResourceLocation.tryParse("minecraft:copper_ingot"),
                ResourceLocation.tryParse("minecraft:tin_ingot")
        ));
        node.getInputs().add(in);

        ClientGuiNode widget = new ClientGuiNode(node);

        ApiStorage.getInstance().setSlimCardMode(true);

        float inX = widget.getInputPortX(0);
        float inY = widget.getInputPortY(0);

        Assertions.assertEquals(0, widget.getHoveredInputPortIndex(inX, inY));

        boolean scrolled = widget.mouseScrolled(inX, inY, 1.0);
        Assertions.assertTrue(scrolled, "Mouse scroll on input port with alternatives should be handled");

        Assertions.assertEquals(ApiModelTypes.Voltage.MV, node.getTargetTier(),
                "Voltage tier must not change when scrolling over alternative input port in slim mode");
        Assertions.assertEquals(ResourceLocation.tryParse("minecraft:tin_ingot"), in.getId(),
                "Alternative input should cycle to tin ingot");
    }
}
