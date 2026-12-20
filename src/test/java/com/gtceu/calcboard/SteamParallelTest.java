package com.gtceu.calcboard;
import com.gtceu.calcboard.compat.CompatGregtech;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

public class SteamParallelTest {

    @BeforeEach
    public void setUp() {
        CoreCatalogMultiblocks.reinitialize();
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
    }

    @Test
    public void testSteamParallelsCalculationExactRate() {
        CoreModelNode node = CoreModelNode.create("Crushed Ore Processing", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:macerator"));
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:steam_grinder"));
        node.setSteamMode(CoreModelTypes.SteamMode.HIGH_PRESSURE); // HP Steam: 1.0x duration, consumes 2 mB Steam/EU

        node.inputs.add(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_ore"), "Iron Ore", 1.0));
        node.outputs.add(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 2.0));

        // Effective parallel = 8
        CompatGregtech adapter = (CompatGregtech) CoreMods.getAdapterForNode(node);
        Assertions.assertEquals(8, adapter.computeEffectiveParallel(node));

        // Duration: 100 ticks = 5.0 seconds
        // Steam Multiblocks consume a flat 64 mB/t for HP (1280 mB/sec) across all 8 parallels
        // With parallel = 8, 8 recipes run per cycle:
        // Iron Ore rate: 1.0 * 8 / 5.0 = 1.6 items/sec
        // Crushed Iron Ore rate: 2.0 * 8 / 5.0 = 3.2 items/sec
        // Steam rate: 64 mB/t * 20 ticks/sec = 1280.0 mB Steam/sec (64 mB/t)
        Map<CoreModelRecipe.Stack, Double> inputRates = node.calculateEffectiveInputRates();
        Map<CoreModelRecipe.Stack, Double> outputRates = node.calculateEffectiveOutputRates();

        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : inputRates.entrySet()) {
            if (entry.getKey().isFluid()) {
                Assertions.assertEquals(1280.0, entry.getValue(), 0.01, "Steam multiblock must consume flat 64 mB/t (1280 mB/s) in HP mode");
            } else {
                Assertions.assertEquals(1.6, entry.getValue(), 0.01, "Iron Ore input rate must scale by 8x");
            }
        }

        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : outputRates.entrySet()) {
            Assertions.assertEquals(3.2, entry.getValue(), 0.01, "Crushed Iron Ore output rate must scale by 8x");
        }

        // Test LP Steam multiblock
        node.setSteamMode(CoreModelTypes.SteamMode.LOW_PRESSURE);
        Map<CoreModelRecipe.Stack, Double> lpInputRates = node.calculateEffectiveInputRates();
        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : lpInputRates.entrySet()) {
            if (entry.getKey().isFluid()) {
                Assertions.assertEquals(640.0, entry.getValue(), 0.01, "Steam multiblock must consume flat 32 mB/t (640 mB/s) in LP mode");
            }
        }
    }

    @Test
    public void testSteamKilnFixedDemandCalculation() {
        CoreModelNode kiln = CoreModelNode.create("Bake Bricks", 200.0, 30.0, CoreModelTypes.Voltage.LV);
        kiln.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:kiln"));
        kiln.setMachineIcon(ResourceLocation.tryParse("gtceu:steam_kiln"));

        Assertions.assertTrue(kiln.isMultiblock(), "Steam Kiln must be recognized as multiblock");
        Assertions.assertEquals(8, kiln.getParallel(), "Steam Kiln must have 8x default parallel");
        Assertions.assertEquals(CoreModelTypes.SteamMode.HIGH_PRESSURE, kiln.getSteamMode(), "Steam Kiln must default to HP steam mode");

        // 1. Single machine steam demand must be exactly 64 mB/t (1280 mB/s)
        Assertions.assertEquals(1280.0, kiln.getInputSlotRate(0, RateBasis.EFFECTIVE), 0.01, "Steam demand must be exactly 64 mB/t (1280 mB/s)");

        // 2. Double machine count -> 128 mB/t (2560 mB/s)
        kiln.setMachineCount(2.0);
        Assertions.assertEquals(2560.0, kiln.getInputSlotRate(0, RateBasis.EFFECTIVE), 0.01, "2 Steam Kilns must demand 128 mB/t (2560 mB/s)");

        // 3. Single machine input rate query for solver must be 1280 mB/s
        CoreModelRecipe.Stack steamStack = kiln.inputs.get(0);
        Assertions.assertEquals(1280.0, kiln.calculateSingleMachineInputRate(steamStack), 0.01);
    }
}


