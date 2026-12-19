package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;

public class BoardSettingsTest {

    private ApiStorage manager;

    @BeforeEach
    public void setUp() {
        manager = ApiStorage.getInstance();
        manager.resetToDefault();
    }

    @Test
    public void testDefaultSettings() {
        Assertions.assertTrue(manager.isShowGuideButton());
        Assertions.assertTrue(manager.isShowTutorialButton());
        Assertions.assertTrue(manager.isShowTimeUnitButton());
        Assertions.assertTrue(manager.isShowFluidUnitButton());
        Assertions.assertTrue(manager.isShowMultiblockBomButton());
        Assertions.assertTrue(manager.isShowHotkeyHud());
        Assertions.assertTrue(manager.isShowWirePulseAnimation());
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.WireAnimation.RATE_MODULATED, manager.getWireAnimationMode());
        Assertions.assertEquals(ApiModelTypes.WireColors.CYAN, manager.getWireColorPreset());
        Assertions.assertEquals(ApiModelTypes.WireColors.GREEN, manager.getMatchedWireColorPreset());
        Assertions.assertEquals(0xFF00E5FF, manager.getWireColor());
        Assertions.assertEquals(0xFF00E676, manager.getMatchedWireColor());
        Assertions.assertFalse(manager.isSlimCardMode());
    }

    @Test
    public void testSettingsMutationAndSerialization() throws IOException {
        File tempFile = File.createTempFile("calcboard_settings_test", ".nbt");
        tempFile.deleteOnExit();

        manager.setShowGuideButton(false);
        manager.setShowTutorialButton(false);
        manager.setShowTimeUnitButton(false);
        manager.setShowFluidUnitButton(false);
        manager.setShowMultiblockBomButton(false);
        manager.setShowHotkeyHud(false);
        manager.setShowWirePulseAnimation(false);
        manager.setWireColorPreset(ApiModelTypes.WireColors.GOLD);
        manager.setMatchedWireColorPreset(ApiModelTypes.WireColors.VIOLET);
        manager.setTimeUnit(ApiModelTypes.RateUnit.PER_HOUR);
        manager.setFluidUnitMode(ApiModelTypes.FluidUnit.ALWAYS_B);
        manager.setPowerDisplayMode(ApiModelTypes.PowerDisplay.AMPS);
        manager.setPauseGameInSingleplayer(true);
        manager.setMaxHarmonizeScale(32);
        manager.setHarmonizeSurplusTolerance(0.05);
        manager.setSlimCardMode(true);

        boolean saved = manager.saveToFile(tempFile);
        Assertions.assertTrue(saved);

        // Reset to default then load
        manager.resetToDefault();
        Assertions.assertTrue(manager.isShowGuideButton());
        Assertions.assertEquals(ApiModelTypes.WireColors.CYAN, manager.getWireColorPreset());
        Assertions.assertEquals(16, manager.getMaxHarmonizeScale());
        Assertions.assertEquals(0.02, manager.getHarmonizeSurplusTolerance(), 1e-4);
        Assertions.assertFalse(manager.isSlimCardMode());

        boolean loaded = manager.loadFromFile(tempFile);
        Assertions.assertTrue(loaded);

        Assertions.assertFalse(manager.isShowGuideButton());
        Assertions.assertFalse(manager.isShowTutorialButton());
        Assertions.assertFalse(manager.isShowTimeUnitButton());
        Assertions.assertFalse(manager.isShowFluidUnitButton());
        Assertions.assertFalse(manager.isShowMultiblockBomButton());
        Assertions.assertFalse(manager.isShowHotkeyHud());
        Assertions.assertFalse(manager.isShowWirePulseAnimation());
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.WireAnimation.DISABLED, manager.getWireAnimationMode());
        Assertions.assertEquals(ApiModelTypes.WireColors.GOLD, manager.getWireColorPreset());
        Assertions.assertEquals(ApiModelTypes.WireColors.VIOLET, manager.getMatchedWireColorPreset());
        Assertions.assertEquals(0xFFFFD700, manager.getWireColor());
        Assertions.assertEquals(0xFFB388FF, manager.getMatchedWireColor());
        Assertions.assertEquals(ApiModelTypes.RateUnit.PER_HOUR, manager.getTimeUnit());
        Assertions.assertEquals(ApiModelTypes.FluidUnit.ALWAYS_B, manager.getFluidUnitMode());
        Assertions.assertEquals(ApiModelTypes.PowerDisplay.AMPS, manager.getPowerDisplayMode());
        Assertions.assertTrue(manager.isPauseGameInSingleplayer());
        Assertions.assertEquals(32, manager.getMaxHarmonizeScale());
        Assertions.assertEquals(0.05, manager.getHarmonizeSurplusTolerance(), 1e-4);
        Assertions.assertTrue(manager.isSlimCardMode());
    }
}
