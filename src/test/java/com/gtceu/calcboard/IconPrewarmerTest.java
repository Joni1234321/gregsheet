package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class IconPrewarmerTest {

    private ClientWebIcons.Prewarmer prewarmer;
    private ClientWebIcons.DiskCache cache;
    private Path tempDir;

    @BeforeEach
    void setUp() throws IOException {
        ClientWebIcons.Prewarmer.setForceEnabledForTesting(true);
        prewarmer = ClientWebIcons.Prewarmer.getInstance();
        prewarmer.clear();
        cache = ClientWebIcons.DiskCache.getInstance();
        tempDir = Files.createTempDirectory("calcboard_test_prewarmer");
        cache.setCustomCacheDir(tempDir);
        cache.clear();
    }

    @AfterEach
    void tearDown() throws IOException {
        ClientWebIcons.Prewarmer.setForceEnabledForTesting(false);
        prewarmer.clear();
        cache.clear();
        if (tempDir != null && Files.exists(tempDir)) {
            try (var stream = Files.list(tempDir)) {
                for (Path p : stream.toList()) {
                    Files.deleteIfExists(p);
                }
            }
            Files.deleteIfExists(tempDir);
        }
    }

    @Test
    void testEnqueueNodeAndDeduplication() {
        ApiModelNode node = new ApiModelNode("node_1", "Test Machine", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        node.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        node.getOutputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));

        prewarmer.enqueue(node);
        assertEquals(3, prewarmer.getQueueSize(), "Machine icon, item input, and fluid output should be enqueued");

        // Enqueue again -> duplicates should be ignored
        prewarmer.enqueue(node);
        assertEquals(3, prewarmer.getQueueSize(), "Duplicate enqueue should be ignored");
    }

    @Test
    void testEnqueueSkipsAlreadyCachedIcons() {
        byte[] fakeData = new byte[]{(byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G', 0, 0, 0, 0};
        cache.saveRenderedItemIcon("gtceu:electric_blast_furnace", null, fakeData);
        assertTrue(cache.isItemCached("gtceu:electric_blast_furnace", null));

        ApiModelNode node = new ApiModelNode("node_1", "Test Machine", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        node.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1.0));

        prewarmer.enqueue(node);
        assertEquals(1, prewarmer.getQueueSize(), "Cached machine icon should be skipped, only copper ingot queued");
    }

    @Test
    void testEnqueueGraph() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode node1 = new ApiModelNode("node_1", "Macerator", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.setMachineIcon(ResourceLocation.tryParse("gtceu:macerator"));
        ApiModelNode node2 = new ApiModelNode("node_2", "Wiremill", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node2.setMachineIcon(ResourceLocation.tryParse("gtceu:wiremill"));
        graph.addNode(node1);
        graph.addNode(node2);

        prewarmer.enqueue(graph);
        assertEquals(2, prewarmer.getQueueSize());
    }

    @Test
    void testNullAndEmptySafety() {
        assertDoesNotThrow(() -> prewarmer.enqueue((ApiModelGraph) null));
        assertDoesNotThrow(() -> prewarmer.enqueue((ApiModelNode) null));
        assertDoesNotThrow(() -> prewarmer.enqueueIngredient(null));
        assertDoesNotThrow(() -> prewarmer.enqueueItem(null, null));
        assertDoesNotThrow(() -> prewarmer.enqueueItem("", ""));
        assertDoesNotThrow(() -> prewarmer.enqueueFluid(null, null));
        assertDoesNotThrow(() -> prewarmer.enqueueFluid("  ", 0));
        assertEquals(0, prewarmer.getQueueSize());
    }

    @Test
    void testEnqueueWorkstationFallbackWhenMachineIconNull() {
        ApiModelNode node = new ApiModelNode("node_workstation", "Workstation Node", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(null);
        node.getAvailableWorkstations().add(ResourceLocation.tryParse("gtceu:chemical_bath"));

        prewarmer.enqueue(node);
        assertEquals(1, prewarmer.getQueueSize(), "Workstation should be enqueued when machineIcon is null");
    }
}
