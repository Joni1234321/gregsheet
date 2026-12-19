package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class WireAnimationModeTest {

    @Test
    public void testWireAnimationModeEnumCycle() {
        ApiModelTypes.WireAnimation mode = ApiModelTypes.WireAnimation.RATE_MODULATED;
        mode = mode.next();
        Assertions.assertEquals(ApiModelTypes.WireAnimation.UNIFORM_LEGACY, mode);
        mode = mode.next();
        Assertions.assertEquals(ApiModelTypes.WireAnimation.DISABLED, mode);
        mode = mode.next();
        Assertions.assertEquals(ApiModelTypes.WireAnimation.RATE_MODULATED, mode);
    }

    @Test
    public void testComputeEffectivePulseTimeInUniformMode() {
        float baseTime = 0.45f;
        float result = ClientRender.Connections.computeEffectivePulseTime(baseTime, 0.5f, ApiModelTypes.WireAnimation.UNIFORM_LEGACY);
        Assertions.assertEquals(baseTime, result, 1e-4f);
    }

    @Test
    public void testComputeEffectivePulseTimeInRateModulatedMode() {
        float ratioZero = 0.0f;
        float skipResult = ClientRender.Connections.computeEffectivePulseTime(0.5f, ratioZero, ApiModelTypes.WireAnimation.RATE_MODULATED);
        Assertions.assertTrue(skipResult < 0.0f);

        float halfRatio = 0.5f;
        float movingTime = ClientRender.Connections.computeEffectivePulseTime(0.25f, halfRatio, ApiModelTypes.WireAnimation.RATE_MODULATED);
        Assertions.assertEquals(0.5f, movingTime, 1e-4f);

        float stalledTime = ClientRender.Connections.computeEffectivePulseTime(0.75f, halfRatio, ApiModelTypes.WireAnimation.RATE_MODULATED);
        Assertions.assertEquals(1.0f, stalledTime, 1e-4f);

        float fullRatio = 1.0f;
        float fullTime = ClientRender.Connections.computeEffectivePulseTime(0.8f, fullRatio, ApiModelTypes.WireAnimation.RATE_MODULATED);
        Assertions.assertEquals(0.8f, fullTime, 1e-4f);
    }

    @Test
    public void testComputePulseRgb() {
        float[] rgb = new float[3];

        ClientRender.Connections.computePulseRgb(0.5f, ApiModelTypes.WireAnimation.UNIFORM_LEGACY, rgb);
        Assertions.assertEquals(1.0f, rgb[0], 1e-4f);
        Assertions.assertEquals(1.0f, rgb[1], 1e-4f);
        Assertions.assertEquals(1.0f, rgb[2], 1e-4f);

        ClientRender.Connections.computePulseRgb(1.0f, ApiModelTypes.WireAnimation.RATE_MODULATED, rgb);
        Assertions.assertEquals(0.22f, rgb[0], 1e-2f);
        Assertions.assertEquals(0.74f, rgb[1], 1e-2f);
        Assertions.assertEquals(0.97f, rgb[2], 1e-2f);

        ClientRender.Connections.computePulseRgb(0.5f, ApiModelTypes.WireAnimation.RATE_MODULATED, rgb);
        Assertions.assertEquals(0.96f, rgb[0], 1e-2f);
        Assertions.assertEquals(0.62f, rgb[1], 1e-2f);
        Assertions.assertEquals(0.04f, rgb[2], 1e-2f);

        ClientRender.Connections.computePulseRgb(0.0f, ApiModelTypes.WireAnimation.RATE_MODULATED, rgb);
        Assertions.assertEquals(0.94f, rgb[0], 1e-2f);
        Assertions.assertEquals(0.27f, rgb[1], 1e-2f);
        Assertions.assertEquals(0.27f, rgb[2], 1e-2f);
    }

    @Test
    public void testBoardManagerCycleIntegration() {
        ApiStorage bm = ApiStorage.getInstance();
        bm.resetToDefault();
        Assertions.assertEquals(ApiModelTypes.WireAnimation.RATE_MODULATED, bm.getWireAnimationMode());
        Assertions.assertTrue(bm.isShowWirePulseAnimation());

        bm.cycleWireAnimationMode();
        Assertions.assertEquals(ApiModelTypes.WireAnimation.UNIFORM_LEGACY, bm.getWireAnimationMode());
        Assertions.assertTrue(bm.isShowWirePulseAnimation());

        bm.cycleWireAnimationMode();
        Assertions.assertEquals(ApiModelTypes.WireAnimation.DISABLED, bm.getWireAnimationMode());
        Assertions.assertFalse(bm.isShowWirePulseAnimation());

        bm.cycleWireAnimationMode();
        Assertions.assertEquals(ApiModelTypes.WireAnimation.RATE_MODULATED, bm.getWireAnimationMode());
        Assertions.assertTrue(bm.isShowWirePulseAnimation());
    }
}
