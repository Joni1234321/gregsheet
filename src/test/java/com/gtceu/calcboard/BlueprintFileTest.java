package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;

/**
 * Unit tests for ApiStorageBlueprints.Disk saving, loading, listing, and filename sanitization.
 */
public class BlueprintFileTest {

    @Test
    public void testSanitizeFilename() {
        Assertions.assertEquals("blueprint", ApiStorageBlueprints.Disk.sanitizeFilename(null));
        Assertions.assertEquals("blueprint", ApiStorageBlueprints.Disk.sanitizeFilename("   "));
        Assertions.assertEquals("Pyrolyse_ Stage_1", ApiStorageBlueprints.Disk.sanitizeFilename("Pyrolyse: Stage/1"));
        Assertions.assertEquals("Ethylene Plant", ApiStorageBlueprints.Disk.sanitizeFilename("Ethylene Plant *?<>|"));
        Assertions.assertEquals("blueprint", ApiStorageBlueprints.Disk.sanitizeFilename(":::///???"));
    }

    @Test
    public void testBlueprintFileSaveAndLoadRoundtrip(@TempDir Path tempDir) {
        File file = tempDir.resolve("test_plant.gtcb").toFile();

        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode node = ApiModelNode.create("Pyrolyse Oven", 100.0, 60.0, ApiModelTypes.Voltage.MV);
        node.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:oak_log"), "Oak Log", 16.0));
        node.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:charcoal"), "Charcoal", 20.0));
        node.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_gas"), "Wood Gas", 4000.0, 1.0));
        graph.addNode(node);

        ApiStorageBlueprints.Metadata meta = ApiStorageBlueprints.Metadata.fromGraph(graph, "Pyrolyse Plant", "High efficiency charcoal production", "KrakelLP");
        ApiStorageBlueprints.Bundle pkg = new ApiStorageBlueprints.Bundle(meta, graph, 120.0, 180.0, 1.25);

        boolean saved = ApiStorageBlueprints.Disk.saveBlueprint(file, pkg);
        Assertions.assertTrue(saved);
        Assertions.assertTrue(file.exists());
        Assertions.assertTrue(file.length() > 0);

        ApiStorageBlueprints.Bundle loaded = ApiStorageBlueprints.Disk.loadBlueprint(file);
        Assertions.assertNotNull(loaded);
        Assertions.assertEquals("Pyrolyse Plant", loaded.getMetadata().getTitle());
        Assertions.assertEquals("High efficiency charcoal production", loaded.getMetadata().getDescription());
        Assertions.assertEquals("KrakelLP", loaded.getMetadata().getAuthor());
        Assertions.assertEquals(120.0, loaded.getPanX(), 0.001);
        Assertions.assertEquals(180.0, loaded.getPanY(), 0.001);
        Assertions.assertEquals(1.25, loaded.getZoom(), 0.001);
        Assertions.assertEquals(1, loaded.getGraph().getNodes().size());

        boolean deleted = ApiStorageBlueprints.Disk.deleteBlueprint(file);
        Assertions.assertTrue(deleted);
        Assertions.assertFalse(file.exists());
    }
}
