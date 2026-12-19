package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

public class NodeInspectorPanelTierTest {

    private ClientGuiWidgets.DetailsPanel inspector;

    @BeforeAll
    public static void init() {
        com.gtceu.calcboard.ApiMods.init();
    }

    @BeforeEach
    public void setUp() {
        inspector = new ClientGuiWidgets.DetailsPanel(null);
    }

    @Test
    public void testCombustionGeneratorInspectorTiers() {
        ApiModelNode node = ApiModelNode.create("Combustion Generator", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_combustion_generator"));

        Assertions.assertTrue(CompatGregtechCombustion.isCombustionFamily(node));

        List<ApiModelTypes.Voltage> tiers = inspector.getInspectorTiers(node);
        int expectedSize = CompatGregtechCombustion.hasStarTCombustionModules() ? 7 : 5;
        Assertions.assertEquals(expectedSize, tiers.size());
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, tiers.get(0));
        Assertions.assertEquals(CompatGregtechCombustion.getMaxCombustionTier(), tiers.get(tiers.size() - 1));

        int height = inspector.getTierControlsHeight(node);
        Assertions.assertEquals(36, height);
    }

    @Test
    public void testMultiblockStandardMachineTiersReachMax() {
        ApiModelNode node = ApiModelNode.create("Large Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_chemical_reactor"));
        node.setTargetTier(ApiModelTypes.Voltage.EV);

        List<ApiModelTypes.Voltage> tiers = inspector.getInspectorTiers(node);
        Assertions.assertEquals(14, tiers.size());
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, tiers.get(0));
        Assertions.assertEquals(ApiModelTypes.Voltage.MAX, tiers.get(13));
        Assertions.assertTrue(tiers.contains(ApiModelTypes.Voltage.IV));
        Assertions.assertTrue(tiers.contains(ApiModelTypes.Voltage.LuV));
        Assertions.assertTrue(tiers.contains(ApiModelTypes.Voltage.ZPM));
        Assertions.assertTrue(tiers.contains(ApiModelTypes.Voltage.UV));
        Assertions.assertTrue(tiers.contains(ApiModelTypes.Voltage.UHV));
        Assertions.assertTrue(tiers.contains(ApiModelTypes.Voltage.UEV));

        int height = inspector.getTierControlsHeight(node);
        Assertions.assertEquals(76, height);
    }

    @Test
    public void testSingleblockTurbineTiersCappedAtHV() {
        ApiModelNode node = new ApiModelNode("sb_turbine", "Basic Steam Turbine", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        node.setGenerator(true);
        node.setMultiblock(false);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:basic_steam_turbine"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:steam_turbine"));
        node.setTargetTier(ApiModelTypes.Voltage.LV);

        List<ApiModelTypes.Voltage> tiers = inspector.getInspectorTiers(node);
        Assertions.assertEquals(List.of(ApiModelTypes.Voltage.LV, ApiModelTypes.Voltage.MV, ApiModelTypes.Voltage.HV), tiers);

        int height = inspector.getTierControlsHeight(node);
        Assertions.assertEquals(16, height);
    }

    @Test
    public void testMultiblockTurbineTiersStartAtBaseTier() {
        ApiModelNode node = new ApiModelNode("mb_turbine", "Large Gas Turbine", 20.0, 2048.0, ApiModelTypes.Voltage.EV);
        node.setGenerator(true);
        node.setMultiblock(true);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_gas_turbine"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:gas_turbine"));
        node.setTargetTier(ApiModelTypes.Voltage.EV);

        List<ApiModelTypes.Voltage> tiers = inspector.getInspectorTiers(node);
        Assertions.assertFalse(tiers.isEmpty());
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, tiers.get(0));
        Assertions.assertEquals(ApiModelTypes.Voltage.MAX, tiers.get(tiers.size() - 1));
    }

    @Test
    public void testMultiRowGridChipLayoutNoOverflow() {
        int totalW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
        int cols = 4;
        int gap = 4;
        int chipW = (totalW - gap * (cols - 1)) / cols;

        Assertions.assertEquals(179, totalW);
        Assertions.assertEquals(41, chipW);

        int maxRightEdge = 3 * (chipW + gap) + chipW;
        Assertions.assertEquals(176, maxRightEdge);
        Assertions.assertTrue(maxRightEdge <= totalW);
    }
}
