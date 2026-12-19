package com.gtceu.calcboard;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class Ae2PatternPageGeneratorTest {

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().resetToDefault();
        IntegrationAe2.Patterns.getInstance().clear();
    }

    @Test
    public void testPureJunctionNodeGeneration() {
        ItemStack patternStack = new ItemStack(Items.IRON_INGOT);

        ApiStoragePages.Page page = IntegrationAe2.PageGenerator.createPageFromPatternStack(patternStack, null);

        Assertions.assertNotNull(page);
        Assertions.assertEquals("ae2", page.getFolderPath());

        ApiModelGraph graph = page.getGraph();
        Assertions.assertFalse(graph.getNodes().isEmpty());

        // Verify all generated nodes are pure Junction (reroute) nodes with target batch amount set
        for (ApiModelNode node : graph.getNodes()) {
            Assertions.assertTrue(node.isReroute(), "All auto-generated nodes should be Junction (Reroute) nodes");
            Assertions.assertTrue(node.hasTargetBatch(), "Junction node must have target batch amount configured for Estimate Time");
            Assertions.assertTrue(node.getTargetBatchAmount() >= 1.0);
        }

        Assertions.assertTrue(IntegrationAe2.Patterns.getInstance().isPageBound(page.getId()));
    }
}
