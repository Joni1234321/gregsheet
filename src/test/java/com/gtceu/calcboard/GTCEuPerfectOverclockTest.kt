package com.gtceu.calcboard
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.extension.ExtendWith
@ExtendWith(TestMinecraftBootstrap::class)
class GTCEuPerfectOverclockTest {
    @BeforeEach
    fun setup() {
        CoreUtil.ModCompat.setTestOverride("start_core", Toggle.OFF)
        CoreUtil.ModCompat.setTestOverride("start", Toggle.OFF)
        CompatGregtechHardware.CoilModifiers.clearCache()
        CoreCatalogMultiblocks.reinitialize()
        TestMultiblockFixtures.initTestEnvironmentDefaults()
    }

    @AfterEach
    fun tearDown() {
        CoreUtil.ModCompat.clearTestOverrides()
        CompatGregtechHardware.CoilModifiers.clearCache()
        CoreCatalogMultiblocks.reinitialize()
    }

    /** Switching a perfect-overclock machine back to Standard survives saving and loading. */
    @Test
    fun nbtRoundtripPreservesExplicitStandardOverride() {
        val node = CoreModelNode.create(ResourceLocation.tryParse("gtceu:large_chemical_reactor"), "LCR Node", 100.0, 30.0, CoreModelTypes.Voltage.LV)
        assertEquals(CoreModelTypes.Overclock.PERFECT, node.overclockMode)
        node.overclockMode = CoreModelTypes.Overclock.STANDARD
        assertEquals(CoreModelTypes.Overclock.STANDARD, node.overclockMode)
        val tag = CoreStorageNodes.serialize(node)
        assertTrue(tag.contains("overclockMode"))
        assertEquals("STANDARD", tag.getString("overclockMode"))
        assertEquals(CoreModelTypes.Overclock.STANDARD, CoreStorageNodes.deserialize(tag)!!.overclockMode)
    }
}
