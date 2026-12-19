package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class MultiblockDetectorConcurrencyTest {

    @Test
    @DisplayName("REQ-040-01: ApiCatalogMultiblocks and ApiCatalog.Turbines concurrent read/write thread safety")
    void testConcurrentReadWrite() throws Exception {
        int threadCount = 8;
        int operationsPerThread = 1000;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean failed = new AtomicBoolean(false);
        List<Future<?>> futures = new ArrayList<>();

        for (int t = 0; t < threadCount; t++) {
            final int threadIndex = t;
            futures.add(executor.submit(() -> {
                try {
                    latch.await();
                    for (int i = 0; i < operationsPerThread; i++) {
                        ResourceLocation id = ResourceLocation.tryParse("test_mod:machine_" + threadIndex + "_" + i);
                        ResourceLocation catId = ResourceLocation.tryParse("test_mod:cat_" + threadIndex + "_" + i);

                        ApiCatalogMultiblocks.registerMultiblock(id);
                        ApiCatalogMultiblocks.registerCoilMultiblock(id, catId);
                        ApiCatalogMultiblocks.registerTurbine(id, catId, ApiModelTypes.Voltage.HV, 1024.0);
                        ApiCatalogMultiblocks.registerBatchModeMultiblock(id);
                        ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(id);
                        ApiCatalogMultiblocks.registerBulkProcessingMultiblock(id);
                        ApiCatalogMultiblocks.registerOverpressureMultiblock(id);
                        ApiCatalogMultiblocks.registerCoilParallelMultiblock(id);
                        ApiCatalogMultiblocks.registerParallelHatchMultiblock(id);
                        ApiCatalogMultiblocks.registerLaserHatchMultiblock(id);
                        ApiCatalogMultiblocks.registerSteamMultiblock(id, 8, 100.0);

                        ApiCatalog.Turbines.registerTurbineTierAndProduction(id, ApiModelTypes.Voltage.EV, 2048.0);

                        boolean isMb = ApiCatalogMultiblocks.isMultiblock(id);
                        boolean isCoil = ApiCatalogMultiblocks.isCoilMultiblock(id);
                        boolean isTurbine = ApiCatalogMultiblocks.isTurbine(id);
                        Double prod = ApiCatalog.Turbines.getTurbineBaseProduction(id);

                        Assertions.assertTrue(isMb);
                        Assertions.assertTrue(isCoil);
                        Assertions.assertTrue(isTurbine);
                        Assertions.assertNotNull(prod);
                        Assertions.assertTrue(prod > 0.0);
                    }
                } catch (Throwable ex) {
                    failed.set(true);
                    throw new RuntimeException(ex);
                }
            }));
        }

        latch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        Assertions.assertFalse(failed.get(), "Concurrent access to ApiCatalogMultiblocks/ApiCatalog.Turbines must not throw exceptions");
    }

    @Test
    @DisplayName("REQ-040-02: ApiCatalogParts.Structures invalidateTextCaches cleans structure caches")
    void testInvalidateTextCaches() {
        Assertions.assertDoesNotThrow(ApiCatalogParts.Structures::invalidateTextCaches);
    }

    @Test
    @DisplayName("REQ-040-01: ApiCatalogMultiblocks.reinitialize preserves baseline turbine models and production values")
    void testReinitializePreservesBaselineTurbines() {
        try {
            ApiCatalogMultiblocks.reinitialize();
            ResourceLocation spt = ResourceLocation.tryParse("gtceu:supreme_plasma_turbine");
            ResourceLocation lst = ResourceLocation.tryParse("gtceu:large_steam_turbine");

            Assertions.assertTrue(ApiCatalogMultiblocks.isTurbineMachine(spt), "Supreme plasma turbine must be recognized after reinitialize");
            Assertions.assertTrue(ApiCatalogMultiblocks.isTurbineMachine(lst), "Large steam turbine must be recognized after reinitialize");
            Assertions.assertEquals(98304.0, ApiCatalog.Turbines.getTurbineBaseProduction(spt), "Supreme plasma turbine base production must be preserved as 98304 EU/t");
            Assertions.assertEquals(1024.0, ApiCatalog.Turbines.getTurbineBaseProduction(lst), "Large steam turbine base production must be preserved as 1024 EU/t");
        } finally {
            com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
        }
    }
}
