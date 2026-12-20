package com.gtceu.calcboard
import com.gtceu.calcboard.compat.CompatGregtech
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
/** Steam multiblocks run 8 recipes at once and burn a flat amount of steam, whatever the recipe. */
class SteamParallelTest {
    @BeforeEach
    fun setUp() {
        CoreCatalogMultiblocks.reinitialize()
        TestMultiblockFixtures.initTestEnvironmentDefaults()
    }

    @Test
    fun steamParallelsCalculationExactRate() {
        val node = CoreModelNode.create("Crushed Ore Processing", 100.0, 30.0, CoreModelTypes.Voltage.LV)
        node.recipeCategoryId = ResourceLocation.tryParse("gtceu:macerator")
        node.machineIcon = ResourceLocation.tryParse("gtceu:steam_grinder")
        node.steamMode = CoreModelTypes.SteamMode.HIGH_PRESSURE // 1.0x duration
        node.inputs.add(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_ore"), "Iron Ore", 1.0))
        node.outputs.add(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 2.0))
        assertEquals(8, (CoreMods.getAdapterForNode(node) as CompatGregtech).computeEffectiveParallel(node))
        // 5 s a cycle with 8 parallels: 1.6 ore/s in, 3.2 crushed/s out, and a flat 64 mB/t (1280 mB/s) of HP steam.
        for ((stack, rate) in node.calculateEffectiveInputRates()) {
            if (stack.isFluid) assertEquals(1280.0, rate, 0.01, "Steam multiblock must consume flat 64 mB/t (1280 mB/s) in HP mode")
            else assertEquals(1.6, rate, 0.01, "Iron Ore input rate must scale by 8x")
        }
        for (rate in node.calculateEffectiveOutputRates().values) assertEquals(3.2, rate, 0.01, "Crushed Iron Ore output rate must scale by 8x")
        node.steamMode = CoreModelTypes.SteamMode.LOW_PRESSURE
        for ((stack, rate) in node.calculateEffectiveInputRates()) { if (stack.isFluid) assertEquals(640.0, rate, 0.01, "Steam multiblock must consume flat 32 mB/t (640 mB/s) in LP mode") }
    }

    @Test
    fun steamKilnFixedDemandCalculation() {
        val kiln = CoreModelNode.create("Bake Bricks", 200.0, 30.0, CoreModelTypes.Voltage.LV)
        kiln.recipeCategoryId = ResourceLocation.tryParse("gtceu:kiln")
        kiln.machineIcon = ResourceLocation.tryParse("gtceu:steam_kiln")
        assertTrue(kiln.isMultiblock, "Steam Kiln must be recognized as multiblock")
        assertEquals(8, kiln.parallel, "Steam Kiln must have 8x default parallel")
        assertEquals(CoreModelTypes.SteamMode.HIGH_PRESSURE, kiln.steamMode, "Steam Kiln must default to HP steam mode")
        assertEquals(1280.0, kiln.getInputSlotRate(0, RateBasis.EFFECTIVE), 0.01, "Steam demand must be exactly 64 mB/t (1280 mB/s)")
        kiln.machineCount = 2.0
        assertEquals(2560.0, kiln.getInputSlotRate(0, RateBasis.EFFECTIVE), 0.01, "2 Steam Kilns must demand 128 mB/t (2560 mB/s)")
        assertEquals(1280.0, kiln.calculateSingleMachineInputRate(kiln.inputs[0]), 0.01)
    }
}
