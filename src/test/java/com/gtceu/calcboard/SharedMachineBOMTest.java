package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

@ExtendWith(TestMinecraftBootstrap.class)
public class SharedMachineBOMTest {

    @BeforeEach
    public void setupStructures() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ApiCatalogParts.Structures.clearStructure(ebfId);
        List<ApiCatalogParts.StructurePart> parts = List.of(
            new ApiCatalogParts.StructurePart(ebfId, "Electric Blast Furnace", 1, ApiCatalogParts.Category.CONTROLLER),
            new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:heatproof_machine_casing"), "Heat Proof Casing", 10, ApiCatalogParts.Category.CASING),
            new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:cupronickel_coil_block"), "Cupronickel Coil", 16, ApiCatalogParts.Category.COIL)
        );
        ApiCatalogParts.StructureDef def = new ApiCatalogParts.StructureDef(ebfId, "Electric Blast Furnace", parts, 16, 1, 1, 1, 1, 1, 1);
        ApiCatalogParts.Structures.registerManualStructure(def);
        ResourceLocation lcrId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ApiCatalogParts.Structures.clearStructure(lcrId);
        List<ApiCatalogParts.StructurePart> lcrParts = List.of(
            new ApiCatalogParts.StructurePart(lcrId, "Large Chemical Reactor", 1, ApiCatalogParts.Category.CONTROLLER),
            new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:ptfe_pipe_casing"), "block.gtceu.ptfe_pipe_casing", 20, ApiCatalogParts.Category.CASING)
        );
        ApiCatalogParts.StructureDef lcrDef = new ApiCatalogParts.StructureDef(lcrId, "Large Chemical Reactor", lcrParts, 16, 1, 1, 1, 1, 1, 1);
        ApiCatalogParts.Structures.registerManualStructure(lcrDef);
    }

    @Test
    public void testSharedMachineBOMDeduplication() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");

        ApiModelNode node1 = ApiModelNode.create(ebfId, "EBF Steel Recipe", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node1.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        node1.setMachineCount(0.15);
        node1.setMultiblock(true);

        ApiModelNode node2 = ApiModelNode.create(ebfId, "EBF Aluminium Recipe", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node2.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        node2.setMachineCount(0.20);
        node2.setMultiblock(true);

        ApiModelNode node3 = ApiModelNode.create(ebfId, "EBF Titanium Recipe", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node3.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        node3.setMachineCount(0.10);
        node3.setMultiblock(true);

        ApiModelGraph graph = new ApiModelGraph();
        graph.addNode(node1);
        graph.addNode(node2);
        graph.addNode(node3);

        ApiCatalogParts.Summary separateSummary = ApiCatalogParts.calculateBOM(graph.getNodes(), false);
        Assertions.assertEquals(3, separateSummary.totalMultiblockCount());

        ApiModelBox frame = ApiModelBox.createFromNodes("Shared EBF Pool", List.of(node1, node2, node3), ApiModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiCatalogParts.Summary sharedSummary = ApiCatalogParts.calculateBOM(graph, false);
        Assertions.assertEquals(1, sharedSummary.totalMultiblockCount());
        Assertions.assertEquals(1, sharedSummary.machineContributions().size());

        for (ApiCatalogParts.Summary.BOMItemEntry item : sharedSummary.aggregatedItems()) {
            if (item.itemId().equals(ebfId)) {
                Assertions.assertEquals(1, item.totalAmount());
            } else if (item.itemId().getPath().contains("coil")) {
                Assertions.assertEquals(16, item.totalAmount());
            } else if (item.itemId().getPath().contains("casing")) {
                Assertions.assertEquals(8, item.totalAmount());
            }
        }

        node1.setMachineCount(0.60);
        node2.setMachineCount(0.50);
        node3.setMachineCount(0.35);

        ApiCatalogParts.Summary overloadedSummary = ApiCatalogParts.calculateBOM(graph, false);
        Assertions.assertEquals(2, overloadedSummary.totalMultiblockCount());

        for (ApiCatalogParts.Summary.BOMItemEntry item : overloadedSummary.aggregatedItems()) {
            if (item.itemId().equals(ebfId)) {
                Assertions.assertEquals(2, item.totalAmount());
            } else if (item.itemId().getPath().contains("coil")) {
                Assertions.assertEquals(32, item.totalAmount());
            } else if (item.itemId().getPath().contains("casing")) {
                Assertions.assertEquals(16, item.totalAmount());
            }
        }
    }

    @Test
    public void testSharedMachineSpatialContainment() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ApiModelNode node1 = ApiModelNode.create(ebfId, "EBF Spatial 1", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node1.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        node1.setPosX(100);
        node1.setPosY(100);
        node1.setMachineCount(0.3);
        node1.setMultiblock(true);

        ApiModelNode node2 = ApiModelNode.create(ebfId, "EBF Spatial 2", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node2.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        node2.setPosX(200);
        node2.setPosY(150);
        node2.setMachineCount(0.4);
        node2.setMultiblock(true);

        ApiModelGraph graph = new ApiModelGraph();
        graph.addNode(node1);
        graph.addNode(node2);

        ApiModelBox frame = new ApiModelBox(java.util.UUID.randomUUID().toString(), "Spatial Frame", ApiModelBox.COLOR_EMERALD, 50, 50, 300, 200);
        frame.setSharedMachineFrame(true);
        Assertions.assertTrue(frame.getContainedNodeIds().isEmpty());
        graph.addFrame(frame);

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(graph, false);
        Assertions.assertEquals(1, summary.totalMultiblockCount());
    }

    @Test
    public void testHeterogeneousMachinesInSharedFrame() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ResourceLocation lcrId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");

        ApiModelNode ebf1 = ApiModelNode.create(ebfId, "EBF 1", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        ebf1.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        ebf1.setMachineCount(0.3);
        ebf1.setMultiblock(true);
        ApiModelNode ebf2 = ApiModelNode.create(ebfId, "EBF 2", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        ebf2.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        ebf2.setMachineCount(0.3);
        ebf2.setMultiblock(true);

        ApiModelNode lcr1 = ApiModelNode.create(lcrId, "LCR 1", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        lcr1.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        lcr1.setMachineCount(0.4);
        lcr1.setMultiblock(true);
        ApiModelNode lcr2 = ApiModelNode.create(lcrId, "LCR 2", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        lcr2.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        lcr2.setMachineCount(0.4);
        lcr2.setMultiblock(true);

        ApiModelGraph graph = new ApiModelGraph();
        graph.addNode(ebf1);
        graph.addNode(ebf2);
        graph.addNode(lcr1);
        graph.addNode(lcr2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Mixed Shared Pool", List.of(ebf1, ebf2, lcr1, lcr2), ApiModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(graph, false);
        Assertions.assertEquals(2, summary.totalMultiblockCount());
        Assertions.assertEquals(2, summary.machineContributions().size());
    }

    @Test
    public void testBOMItemDisplayNameResolution() {
        ApiCatalogParts.Summary.BOMItemEntry rawEntry = new ApiCatalogParts.Summary.BOMItemEntry(
            ResourceLocation.tryParse("gtceu:ptfe_pipe_casing"),
            "block.gtceu.ptfe_pipe_casing",
            10,
            0,
            10,
            ApiCatalogParts.Category.CASING,
            List.of()
        );
        String resolvedName = rawEntry.displayName();
        Assertions.assertFalse(resolvedName.startsWith("block."));
        Assertions.assertFalse(resolvedName.startsWith("item."));
        Assertions.assertEquals("Ptfe Pipe Casing", resolvedName);
    }

    @Test
    public void testMultiblockBOMSummaryMerge() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ApiModelNode node1 = ApiModelNode.create(ebfId, "EBF 1", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node1.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        node1.setMachineCount(1.0);
        node1.setMultiblock(true);

        ApiModelNode node2 = ApiModelNode.create(ebfId, "EBF 2", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node2.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch("gtceu:mv_energy_hatch", "MV Energy Hatch", "", ResourceLocation.tryParse("gtceu:mv_energy_hatch"), ApiModelTypes.Voltage.MV, 1, false, false, false));
        node2.setMachineCount(1.0);
        node2.setMultiblock(true);

        ApiCatalogParts.Summary page1Summary = ApiCatalogParts.calculateBOM(List.of(node1), false);
        ApiCatalogParts.Summary page2Summary = ApiCatalogParts.calculateBOM(List.of(node2), false);

        ApiCatalogParts.Summary merged = ApiCatalogParts.Summary.merge(List.of(page1Summary, page2Summary));
        Assertions.assertEquals(2, merged.totalMultiblockCount());
        Assertions.assertEquals(2, merged.machineContributions().size());
    }

    @AfterAll
    public static void cleanupStructures() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ResourceLocation lcrId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ApiCatalogParts.Structures.clearStructure(ebfId);
        ApiCatalogParts.Structures.clearStructure(lcrId);
    }
}
