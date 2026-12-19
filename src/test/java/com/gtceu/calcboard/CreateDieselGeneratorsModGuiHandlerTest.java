package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

public class CreateDieselGeneratorsModGuiHandlerTest {

    private static CompatDieselGui handler;

    @BeforeAll
    public static void setUp() {
        ApiMods.init();
        handler = new CompatDieselGui();
    }

    @Test
    public void testRegistryResolutionForCDGNode() {
        ApiModelNode node = ApiModelNode.create("Diesel Engine", 20.0, 6144.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(CompatDiesel.Recipes.ITEM_DIESEL_ENGINE);
        node.setRecipeCategoryId(CompatDiesel.Recipes.CAT_DIESEL_COMBUSTION);
        node.setEnergyType(ApiModelTypes.Energy.KINETIC_SU);
        node.setGenerator(true);

        CompatGui.Handler resolved = CompatGui.getHandlerForNode(node);
        Assertions.assertNotNull(resolved);
        Assertions.assertInstanceOf(CompatDieselGui.class, resolved);
        Assertions.assertEquals("createdieselgenerators", resolved.getModId());
    }

    @Test
    public void testGeneratorControlsHoveringDisabled() {
        ApiModelNode engine = CompatDiesel.Recipes.createKineticGeneratorNode(CompatDiesel.Recipes.ITEM_DIESEL_ENGINE, "Diesel Engine");
        Assertions.assertNotNull(engine);
        Assertions.assertTrue(engine.isGenerator());

        Assertions.assertFalse(handler.isTierOrSpeedControlHovered(engine, 100, 100));
        Assertions.assertFalse(handler.isSecondaryControlHovered(engine, 100, 100));
    }

    @Test
    public void testPassiveNodeControlsHoveringDisabled() {
        ApiModelNode passive = ApiModelNode.create("Distillation", 100.0, 0.0, ApiModelTypes.Voltage.ULV);
        passive.setEnergyType(ApiModelTypes.Energy.NONE);
        Assertions.assertFalse(handler.isTierOrSpeedControlHovered(passive, 100, 100));
    }
}
