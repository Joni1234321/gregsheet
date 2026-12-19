package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for ApiStorageBlueprints.Metadata packaging, ApiStorageBlueprints.Bundle serialization, and legacy V1 compatibility.
 */
public class BlueprintMetadataTest {

    @Test
    public void testBlueprintMetadataGenerationAndSerialization() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode cracker = ApiModelNode.create("Steam Cracker", 20.0, 2000.0, ApiModelTypes.Voltage.HV);
        cracker.setMachineCount(2.0);
        cracker.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:naphtha"), "Naphtha", 1000.0, 1.0));
        cracker.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:ethylene"), "Ethylene", 600.0, 1.0));
        graph.addNode(cracker);

        ApiModelNode poly = ApiModelNode.create("Polymerizer", 20.0, 4000.0, ApiModelTypes.Voltage.EV);
        poly.setMachineCount(1.0);
        poly.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:ethylene"), "Ethylene", 300.0, 1.0));
        poly.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:polyethylene_plate"), "Polyethylene Plate", 100.0, 1.0));
        graph.addNode(poly);

        graph.addConnection(cracker.getId(), 0, poly.getId(), 0);

        // Export to string with metadata
        String code = ApiStorageBlueprints.Codec.exportToString(
                graph,
                "512A EV Polyethylene Factory",
                "Requires Steam Cracker and Polymerizer",
                "EngineerSkkub",
                150.0,
                250.0,
                1.5
        );

        Assertions.assertNotNull(code);
        Assertions.assertTrue(code.startsWith("GTBOARD:512A EV Polyethylene Factory:"));

        // Import package
        ApiStorageBlueprints.Bundle pkg = ApiStorageBlueprints.Codec.importPackageFromString(code);
        Assertions.assertNotNull(pkg);
        Assertions.assertEquals(150.0, pkg.getPanX(), 0.001);
        Assertions.assertEquals(250.0, pkg.getPanY(), 0.001);
        Assertions.assertEquals(1.5, pkg.getZoom(), 0.001);

        ApiStorageBlueprints.Metadata meta = pkg.getMetadata();
        Assertions.assertNotNull(meta);
        Assertions.assertEquals("512A EV Polyethylene Factory", meta.getTitle());
        Assertions.assertEquals("Requires Steam Cracker and Polymerizer", meta.getDescription());
        Assertions.assertEquals("EngineerSkkub", meta.getAuthor());
        Assertions.assertEquals(2, meta.getNodeCount());
        Assertions.assertEquals(3, meta.getMachineCount());
        Assertions.assertEquals(1, meta.getConnectionCount());
        Assertions.assertEquals(8000.0, meta.getNetEuPerTick(), 0.001);

        // Check primary outputs and inputs
        Assertions.assertFalse(meta.getPrimaryOutputs().isEmpty());
        Assertions.assertFalse(meta.getPrimaryInputs().isEmpty());

        // Check graph topology roundtrip
        Assertions.assertEquals(2, pkg.getGraph().getNodes().size());
        Assertions.assertEquals(1, pkg.getGraph().getConnections().size());
    }

    @Test
    public void testBlueprintPrefixWithColonsAndFallbacks() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode node = ApiModelNode.create("Pyrolyse Oven", 100.0, 60.0, ApiModelTypes.Voltage.MV);
        graph.addNode(node);

        String code = ApiStorageBlueprints.Codec.exportToString(graph, "Pyrolyse: Stage 1", "Charcoal & Wood Gas", "KrakelLP", 10.0, 20.0, 1.0);
        Assertions.assertTrue(code.startsWith("GTBOARD:Pyrolyse- Stage 1:"));

        ApiStorageBlueprints.Bundle pkg = ApiStorageBlueprints.Codec.importPackageFromString(code);
        Assertions.assertNotNull(pkg);
        Assertions.assertEquals("Pyrolyse: Stage 1", pkg.getMetadata().getTitle());
        Assertions.assertEquals("KrakelLP", pkg.getMetadata().getAuthor());
        Assertions.assertEquals(1, pkg.getGraph().getNodes().size());
    }

    @Test
    public void testLegacyV1BlueprintCompatibility() {
        // Build a raw ApiModelGraph NBT tag as in V1 format (without version or meta wrapper)
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode node = ApiModelNode.create("Macerator", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:raw_iron"), "Raw Iron", 1.0));
        node.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 2.0));
        graph.addNode(node);

        CompoundTag legacyTag = graph.serializeNBT(80.0, 60.0, 1.2);
        byte[] compressed = ApiStorageBlueprints.Codec.compressTag(legacyTag);
        String legacyCode = "GTBOARD:" + java.util.Base64.getEncoder().encodeToString(compressed);

        // Import as package
        ApiStorageBlueprints.Bundle pkg = ApiStorageBlueprints.Codec.importPackageFromString(legacyCode);
        Assertions.assertNotNull(pkg);
        Assertions.assertEquals(80.0, pkg.getPanX(), 0.001);
        Assertions.assertEquals(60.0, pkg.getPanY(), 0.001);
        Assertions.assertEquals(1.2, pkg.getZoom(), 0.001);
        Assertions.assertEquals(1, pkg.getGraph().getNodes().size());

        // Default metadata fallback
        Assertions.assertNotNull(pkg.getMetadata());
        Assertions.assertEquals("Imported Factory", pkg.getMetadata().getTitle());
        Assertions.assertEquals(1, pkg.getMetadata().getNodeCount());
        Assertions.assertEquals(1, pkg.getMetadata().getMachineCount());
    }
}
