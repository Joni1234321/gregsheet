package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class PageDurationEvaluatorTest {

    @Test
    public void testEmptyPageFallback() {
        ApiStoragePages.Page emptyPage = ApiStoragePages.Page.createDefault("Empty Page");
        IntegrationAe2.ProcessingSpec spec = IntegrationAe2.PageDuration.evaluate(emptyPage);

        Assertions.assertNotNull(spec);
        Assertions.assertEquals(20.0, spec.unitDurationTicks());
        Assertions.assertEquals(1, spec.effectiveParallel());
    }

    @Test
    public void testSingleMachineEvaluation() {
        ApiStoragePages.Page page = ApiStoragePages.Page.createDefault("Assembler Page");
        ApiModelNode node = ApiModelNode.create("Assembler", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        node.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:motor"), "Electric Motor", 1.0, 1.0));
        page.getGraph().addNode(node);

        IntegrationAe2.ProcessingSpec spec = IntegrationAe2.PageDuration.evaluate(page);
        Assertions.assertEquals(100.0, spec.unitDurationTicks(), 0.01);
        Assertions.assertEquals(1, spec.effectiveParallel());
        Assertions.assertEquals("Electric Motor", spec.primaryOutputName());
    }

    @Test
    public void testOverclockedAndParallelMachineEvaluation() {
        ApiStoragePages.Page page = ApiStoragePages.Page.createDefault("EBF Titanium");
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 800.0, 120.0, ApiModelTypes.Voltage.MV);
        ebf.setTargetTier(ApiModelTypes.Voltage.HV);
        ebf.setParallel(4);
        ebf.setMachineCount(2.0);
        ebf.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:titanium_ingot"), "Titanium Ingot", 1.0, 1.0));
        page.getGraph().addNode(ebf);

        IntegrationAe2.ProcessingSpec spec = IntegrationAe2.PageDuration.evaluate(page);

        // Target Tier HV is 1 tier above MV, standard OC cuts duration in half: 800 / 2 = 400 ticks (20s)
        Assertions.assertEquals(400.0, spec.unitDurationTicks(), 0.01);
        // Effective parallel = 4 * 2 = 8
        Assertions.assertEquals(8, spec.effectiveParallel());
        Assertions.assertEquals("Titanium Ingot", spec.primaryOutputName());
    }
}
