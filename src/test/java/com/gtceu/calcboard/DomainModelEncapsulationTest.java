package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifies RFC-006: Domain Model Purification, ApiModelGraph Encapsulation, and SPI Physics Submodules.
 */
public class DomainModelEncapsulationTest {

    @Test
    @DisplayName("RFC-006: ApiModelGraph collection getters return unmodifiable views")
    void testFlowGraphUnmodifiableCollections() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:macerator"), "Macerator", 100, 30, null);

        graph.addNode(node);

        // Attempting to modify getNodes() directly should throw UnsupportedOperationException
        Assertions.assertThrows(UnsupportedOperationException.class, () -> {
            graph.getNodes().add(ApiModelNode.create(ResourceLocation.tryParse("gtceu:furnace"), "Furnace", 100, 30, null));
        }, "graph.getNodes() must be unmodifiable to protect nodeMap index integrity");

        Assertions.assertThrows(UnsupportedOperationException.class, () -> {
            graph.getConnections().add(new ApiModelGraph.ConnectionEdge("a", 0, "b", 0));
        }, "graph.getConnections() must be unmodifiable to protect connection integrity");

        Assertions.assertThrows(UnsupportedOperationException.class, () -> {
            graph.getFrames().clear();
        }, "graph.getFrames() must be unmodifiable");

        Assertions.assertThrows(UnsupportedOperationException.class, () -> {
            graph.getStickyNotes().clear();
        }, "graph.getStickyNotes() must be unmodifiable");
    }

    @Test
    @DisplayName("RFC-006: ApiModelGraph addNode and removeNode keep O(1) nodeMap in sync")
    void testFlowGraphIndexSynchronization() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode nodeA = ApiModelNode.create(ResourceLocation.tryParse("gtceu:compressor"), "Compressor", 100, 30, null);
        ApiModelNode nodeB = ApiModelNode.create(ResourceLocation.tryParse("gtceu:centrifuge"), "Centrifuge", 100, 30, null);

        graph.addNode(nodeA);
        graph.addNode(nodeB);
        graph.addConnection(nodeA.getId(), 0, nodeB.getId(), 0);

        Assertions.assertEquals(nodeA, graph.findNodeById(nodeA.getId()));
        Assertions.assertEquals(nodeB, graph.findNodeById(nodeB.getId()));
        Assertions.assertEquals(1, graph.getConnections().size());

        // Remove nodeA
        graph.removeNode(nodeA.getId());

        Assertions.assertNull(graph.findNodeById(nodeA.getId()), "Removed node should not be in nodeMap");
        Assertions.assertEquals(1, graph.getNodes().size());
        Assertions.assertEquals(0, graph.getConnections().size(), "Connections tied to deleted node must be purged");
    }

    @Test
    @DisplayName("RFC-006: Legacy NBT properties migrate smoothly into ApiModelProps.Store")
    void testLegacyNBTMigration() {
        CompoundTag legacyTag = new CompoundTag();
        legacyTag.putString("id", "legacy_node_1");
        legacyTag.putString("name", "Legacy Turbine");
        legacyTag.putInt("rpm", 128);
        legacyTag.putInt("rotorEfficiency", 120);
        legacyTag.putInt("rotorPower", 150);

        ApiModelNode node = ApiModelNode.deserializeNBT(legacyTag);

        Assertions.assertEquals(128, node.getRpm());
        Assertions.assertEquals(128, node.getProperties().get(com.gtceu.calcboard.CompatCreate.Properties.KINETIC_RPM));
        Assertions.assertEquals(120, node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.TURBINE_ROTOR_EFFICIENCY));
        Assertions.assertEquals(150, node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.TURBINE_ROTOR_POWER));
    }

    @Test
    @DisplayName("RFC-006: GTPhysics submodules execute calculations accurately")
    void testPhysicsSubmodules() {
        // Boiler Physics
        ApiModelNode boiler = ApiModelNode.create(ResourceLocation.tryParse("gtceu:bronze_boiler"), "Bronze Boiler", 20, 30, null);
        boiler.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.BOILER_THROTTLE, 80);

        Assertions.assertTrue(CompatGregtechPower.Boilers.isBoilerRecipe(boiler));
        double speed = CompatGregtechPower.Boilers.getBoilerSpeedMultiplier(boiler);
        Assertions.assertTrue(speed > 0.0);

        // Multiblock BOM Classifier
        ApiCatalogParts.Category coilCategory = CompatGregtechMultiblocks.PartsResolver.classifyBOMPart(ResourceLocation.tryParse("gtceu:cupronickel_coil_block"));
        Assertions.assertEquals(ApiCatalogParts.Category.COIL, coilCategory);

        ApiCatalogParts.Category casingCategory = CompatGregtechMultiblocks.PartsResolver.classifyBOMPart(ResourceLocation.tryParse("gtceu:solid_machine_casing"));
        Assertions.assertEquals(ApiCatalogParts.Category.CASING, casingCategory);
    }

    @Test
    @DisplayName("RFC-006: ApiModelGraph bringNodeToFront reorders node to the end safely")
    void testFlowGraphBringNodeToFront() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode nodeA = ApiModelNode.create(ResourceLocation.tryParse("gtceu:compressor"), "Compressor", 100, 30, null);
        ApiModelNode nodeB = ApiModelNode.create(ResourceLocation.tryParse("gtceu:centrifuge"), "Centrifuge", 100, 30, null);

        graph.addNode(nodeA);
        graph.addNode(nodeB);

        Assertions.assertEquals(nodeA, graph.getNodes().get(0));
        Assertions.assertEquals(nodeB, graph.getNodes().get(1));

        // Bring nodeA to front
        graph.bringNodeToFront(nodeA);

        Assertions.assertEquals(nodeB, graph.getNodes().get(0));
        Assertions.assertEquals(nodeA, graph.getNodes().get(1));
    }
}
