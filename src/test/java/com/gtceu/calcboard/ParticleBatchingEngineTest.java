package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

public class ParticleBatchingEngineTest {

    @BeforeEach
    void setUp() {
        ClientRender.Particles.clearCache();
    }

    @Test
    @DisplayName("RFC-020: Batch multiplier clamps cycle durations below 1.0s")
    void testComputeBatchMultiplier() {
        Assertions.assertEquals(20, ClientRender.Particles.computeBatchMultiplier(0.05));
        Assertions.assertEquals(10, ClientRender.Particles.computeBatchMultiplier(0.1));
        Assertions.assertEquals(3, ClientRender.Particles.computeBatchMultiplier(0.4));
        Assertions.assertEquals(2, ClientRender.Particles.computeBatchMultiplier(0.5));
        Assertions.assertEquals(1, ClientRender.Particles.computeBatchMultiplier(1.0));
        Assertions.assertEquals(1, ClientRender.Particles.computeBatchMultiplier(2.5));
        Assertions.assertEquals(1, ClientRender.Particles.computeBatchMultiplier(0.0));
        Assertions.assertEquals(1, ClientRender.Particles.computeBatchMultiplier(-0.5));
    }

    @Test
    @DisplayName("RFC-020: Batch animation duration scales cycle to at least 1.0s")
    void testComputeBatchAnimationDuration() {
        Assertions.assertEquals(1.0, ClientRender.Particles.computeBatchAnimationDuration(0.05), 1e-4);
        Assertions.assertEquals(1.2, ClientRender.Particles.computeBatchAnimationDuration(0.4), 1e-4);
        Assertions.assertEquals(1.0, ClientRender.Particles.computeBatchAnimationDuration(0.5), 1e-4);
        Assertions.assertEquals(1.0, ClientRender.Particles.computeBatchAnimationDuration(1.0), 1e-4);
        Assertions.assertEquals(2.5, ClientRender.Particles.computeBatchAnimationDuration(2.5), 1e-4);
    }

    @Test
    @DisplayName("RFC-020: Buffer charge duration accurately evaluates B / Q_in")
    void testComputeBufferChargeDuration() {
        Assertions.assertEquals(10.0, ClientRender.Particles.computeBufferChargeDuration(100.0, 10.0), 1e-4);
        Assertions.assertEquals(2.5, ClientRender.Particles.computeBufferChargeDuration(50.0, 20.0), 1e-4);
        Assertions.assertEquals(0.0, ClientRender.Particles.computeBufferChargeDuration(0.0, 10.0), 1e-4);
        Assertions.assertEquals(0.0, ClientRender.Particles.computeBufferChargeDuration(100.0, 0.0), 1e-4);
    }

    @Test
    @DisplayName("RFC-020: Buffer animation period matches charge duration in ms with minimum 1.0s clamp")
    void testComputeBufferAnimationPeriodMs() {
        Assertions.assertEquals(2500.0f, ClientRender.Particles.computeBufferAnimationPeriodMs(2.5), 1e-3f);
        Assertions.assertEquals(5000.0f, ClientRender.Particles.computeBufferAnimationPeriodMs(5.0), 1e-3f);
        Assertions.assertEquals(1000.0f, ClientRender.Particles.computeBufferAnimationPeriodMs(0.4), 1e-3f);
        Assertions.assertEquals(1600.0f, ClientRender.Particles.computeBufferAnimationPeriodMs(0.0), 1e-3f);
        Assertions.assertEquals(1600.0f, ClientRender.Particles.computeBufferAnimationPeriodMs(-1.0), 1e-3f);
    }

    @Test
    @DisplayName("RFC-020: Badge label correctly produces Mx or Bx annotations")
    void testGetBadgeLabel() {
        Assertions.assertEquals("20x", ClientRender.Particles.getBadgeLabel(20, false));
        Assertions.assertEquals("3x", ClientRender.Particles.getBadgeLabel(3, false));
        Assertions.assertNull(ClientRender.Particles.getBadgeLabel(1, false));
        Assertions.assertEquals("Bx", ClientRender.Particles.getBadgeLabel(1, true));
        Assertions.assertEquals("Bx", ClientRender.Particles.getBadgeLabel(5, true));
    }

    @Test
    @DisplayName("RFC-020: Node batch multiplier caching and invalidation work deterministically")
    void testNodeBatchMultiplierCaching() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Reactor", 2, 30, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(10, ClientRender.Particles.getBatchMultiplier(node));

        ClientRender.Particles.invalidateNode(node.getId());
        Assertions.assertEquals(10, ClientRender.Particles.getBatchMultiplier(node));

        node.setReroute(true);
        Assertions.assertEquals(1, ClientRender.Particles.getBatchMultiplier(node));
    }
}
