package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreSolverBalance.Counts;
import com.gtceu.calcboard.core.CoreModelNode.Anchoring;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class FractionalBalanceTest {

    @Test
    public void testFractionalBalanceExactDecimals() {
        CoreModelGraph graph = new CoreModelGraph();
        ResourceLocation plateId = ResourceLocation.tryParse("gtceu:aerogel_sheet");

        // Fast supplier (1 plate per second: 20 ticks duration, 1.0 amount)
        CoreModelNode extractor = CoreModelNode.create(ResourceLocation.tryParse("gtceu:extractor"), "Extractor", 20, 30, CoreModelTypes.Voltage.LV);
        extractor.outputs.add(CoreModelRecipe.Stack.item(plateId, "Aerogel Sheet", 1.0));
        graph.addNode(extractor);

        // Slow consumer (1 plate per 12 seconds: 240 ticks duration, 1.0 amount) -> ~0.0833 demand/s
        CoreModelNode reactor = CoreModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Reactor", 240, 30, CoreModelTypes.Voltage.LV);
        reactor.anchoring = Anchoring.ANCHOR;
        reactor.setMachineCount(1.0);
        reactor.inputs.add(CoreModelRecipe.Stack.item(plateId, "Aerogel Sheet", 1.0));
        graph.addNode(reactor);

        graph.addConnection(extractor.id, 0, reactor.id, 0);

        // 1. Fractional Balance
        CoreSolverBalance.balanceFromAnchor(graph, reactor, Counts.FRACTIONAL);

        // Extractor should be ~0.08333 machines, not rounded up to 1.0!
        double expectedCount = 1.0 / 12.0;
        Assertions.assertEquals(expectedCount, extractor.getMachineCount(), 0.005,
                "Extractor machine count must be ~0.0833 without integer ceil! Actual: " + extractor.getMachineCount());

        // 2. Compare with regular whole-number Balance
        graph.balanceFromAnchor(reactor);
        Assertions.assertEquals(1.0, extractor.getMachineCount(), 0.001,
                "Standard autoRatioFromAnchor must round up to integer 1.0! Actual: " + extractor.getMachineCount());
    }

    @Test
    public void testDownstreamMachineCountGreaterThanOneCeilsInIntegerBalance() {
        CoreModelGraph graph = new CoreModelGraph();
        ResourceLocation dustA = ResourceLocation.tryParse("gtceu:dust_a");
        ResourceLocation dustB = ResourceLocation.tryParse("gtceu:dust_b");
        ResourceLocation dustC = ResourceLocation.tryParse("gtceu:dust_c");
        ResourceLocation dustD = ResourceLocation.tryParse("gtceu:dust_d");
        ResourceLocation dustE = ResourceLocation.tryParse("gtceu:dust_e");
        ResourceLocation dustF = ResourceLocation.tryParse("gtceu:dust_f");
        ResourceLocation ingotFinal = ResourceLocation.tryParse("gtceu:ingot_final");

        CoreModelNode electromagnet = CoreModelNode.create(ResourceLocation.tryParse("gtceu:electromagnet"), "Large Electromagnet", 20, 30, CoreModelTypes.Voltage.LuV);
        electromagnet.anchoring = Anchoring.ANCHOR;
        electromagnet.setMachineCount(1.0);
        electromagnet.outputs.add(CoreModelRecipe.Stack.item(dustA, "Dust A", 2.4));
        electromagnet.outputs.add(CoreModelRecipe.Stack.item(dustB, "Dust B", 1.2));
        graph.addNode(electromagnet);

        CoreModelNode centrifugal = CoreModelNode.create(ResourceLocation.tryParse("gtceu:centrifugal"), "Large Centrifugal Unit", 20, 30, CoreModelTypes.Voltage.ZPM);
        centrifugal.inputs.add(CoreModelRecipe.Stack.item(dustA, "Dust A", 9.6));
        centrifugal.outputs.add(CoreModelRecipe.Stack.item(dustC, "Dust C", 4.2667));
        graph.addNode(centrifugal);

        CoreModelNode electrolysis = CoreModelNode.create(ResourceLocation.tryParse("gtceu:electrolysis"), "Large Electrolysis Chamber", 20, 30, CoreModelTypes.Voltage.ZPM);
        electrolysis.inputs.add(CoreModelRecipe.Stack.item(dustC, "Dust C", 4.2667));
        electrolysis.outputs.add(CoreModelRecipe.Stack.item(dustD, "Dust D", 2.1333));
        graph.addNode(electrolysis);

        CoreModelNode ecrBottom = CoreModelNode.create(ResourceLocation.tryParse("gtceu:ecr_bottom"), "Extreme Chemical Reactor 1", 20, 30, CoreModelTypes.Voltage.ZPM);
        ecrBottom.inputs.add(CoreModelRecipe.Stack.item(dustB, "Dust B", 5.0));
        ecrBottom.outputs.add(CoreModelRecipe.Stack.item(dustD, "Dust D", 2.0));
        graph.addNode(ecrBottom);

        CoreModelNode ecrMid = CoreModelNode.create(ResourceLocation.tryParse("gtceu:ecr_mid"), "Extreme Chemical Reactor 2", 20, 30, CoreModelTypes.Voltage.ZPM);
        ecrMid.inputs.add(CoreModelRecipe.Stack.item(dustD, "Dust D", 2.9804));
        ecrMid.outputs.add(CoreModelRecipe.Stack.item(dustE, "Dust E", 4.4706));
        graph.addNode(ecrMid);

        CoreModelNode ecrRight = CoreModelNode.create(ResourceLocation.tryParse("gtceu:ecr_right"), "Extreme Chemical Reactor 3", 20, 30, CoreModelTypes.Voltage.ZPM);
        ecrRight.inputs.add(CoreModelRecipe.Stack.item(dustE, "Dust E", 4.6061));
        ecrRight.outputs.add(CoreModelRecipe.Stack.item(dustF, "Dust F", 7.6757));
        graph.addNode(ecrRight);

        CoreModelNode rotaryHearth = CoreModelNode.create(ResourceLocation.tryParse("gtceu:rotary_hearth"), "Rotary Hearth Furnace", 20, 30, CoreModelTypes.Voltage.UV);
        rotaryHearth.inputs.add(CoreModelRecipe.Stack.item(dustF, "Dust F", 1.5445));
        rotaryHearth.outputs.add(CoreModelRecipe.Stack.item(ingotFinal, "Final Ingot", 0.3089));
        graph.addNode(rotaryHearth);

        graph.addConnection(electromagnet.id, 0, centrifugal.id, 0);
        graph.addConnection(centrifugal.id, 0, electrolysis.id, 0);
        graph.addConnection(electromagnet.id, 1, ecrBottom.id, 0);
        graph.addConnection(electrolysis.id, 0, ecrMid.id, 0);
        graph.addConnection(ecrBottom.id, 0, ecrMid.id, 0);
        graph.addConnection(ecrMid.id, 0, ecrRight.id, 0);
        graph.addConnection(ecrRight.id, 0, rotaryHearth.id, 0);

        CoreSolverBalance.balanceFromAnchor(graph, electromagnet, Counts.FRACTIONAL);
        Assertions.assertEquals(0.25, centrifugal.getMachineCount(), 0.01);
        Assertions.assertEquals(0.25, electrolysis.getMachineCount(), 0.01);
        Assertions.assertEquals(0.24, ecrBottom.getMachineCount(), 0.01);
        Assertions.assertEquals(0.34, ecrMid.getMachineCount(), 0.01);
        Assertions.assertEquals(0.33, ecrRight.getMachineCount(), 0.01);
        Assertions.assertEquals(1.64, rotaryHearth.getMachineCount(), 0.02);

        graph.balanceFromAnchor(electromagnet);
        Assertions.assertEquals(1.0, electromagnet.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, centrifugal.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, electrolysis.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, ecrBottom.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, ecrMid.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, ecrRight.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, rotaryHearth.getMachineCount(), 0.001,
                "Downstream machine requiring 1.64 machines must be rounded up (CEIL) to 2.0, not floored to 1.0!");
    }
}
