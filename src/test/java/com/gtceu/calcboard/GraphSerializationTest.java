package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Unit tests for Graph NBT Serialization, Blueprints, Modules, Multi-Page Presets, and Global Balance Aggregation.
 */
public class GraphSerializationTest {

    @Test
    public void testSaveAndLoadGraphNBT() {
        CoreModelGraph graph = new CoreModelGraph();
        CoreModelNode node1 = CoreModelNode.create("Machine A", 100.0, 32.0, CoreModelTypes.Voltage.LV);
        node1.setMachineCount(2.5);
        node1.setTargetTier(CoreModelTypes.Voltage.HV);
        node1.setOverclockMode(CoreModelTypes.Overclock.PERFECT);
        node1.setParallel(4);
        node1.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 2, 1.0));
        node1.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:molten_iron"), "Molten Iron", 288, 1.0));
        graph.addNode(node1);

        CoreModelNode node2 = CoreModelNode.create("Machine B", 80.0, 128.0, CoreModelTypes.Voltage.MV);
        node2.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:molten_iron"), "Molten Iron", 144, 1.0));
        graph.addNode(node2);

        graph.addConnection(node1.getId(), 0, node2.getId(), 0);

        // Serialize
        CompoundTag tag = graph.serializeNBT(120.0, 80.0, 1.5);

        // Deserialize
        CoreModelGraph loaded = CoreModelGraph.deserializeNBT(tag);

        Assertions.assertEquals(2, loaded.getNodes().size());
        Assertions.assertEquals(1, loaded.getConnections().size());

        CoreModelNode loadedNode1 = loaded.findNodeById(node1.getId());
        Assertions.assertNotNull(loadedNode1);
        Assertions.assertEquals(2.5, loadedNode1.getMachineCount(), 0.001);
        Assertions.assertEquals(CoreModelTypes.Voltage.HV, loadedNode1.getTargetTier());
        Assertions.assertEquals(CoreModelTypes.Overclock.PERFECT, loadedNode1.getOverclockMode());
        Assertions.assertEquals(4, loadedNode1.getParallel());
        Assertions.assertEquals(1, loadedNode1.getInputs().size());
        Assertions.assertEquals(1, loadedNode1.getOutputs().size());

        Assertions.assertEquals(120.0, tag.getDouble("panX"), 0.001);
        Assertions.assertEquals(80.0, tag.getDouble("panY"), 0.001);
        Assertions.assertEquals(1.5, tag.getDouble("zoom"), 0.001);
    }

    @Test
    public void testBlueprintExportAndImportRoundTrip() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode macerator = CoreModelNode.create("Macerator", 100.0, 32.0, CoreModelTypes.Voltage.LV);
        macerator.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1, 1.0));
        macerator.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 2, 1.0));
        macerator.setMachineCount(3.5);
        macerator.setBaseNode(true);
        graph.addNode(macerator);

        CoreModelNode furnace = CoreModelNode.create("Electric Furnace", 60.0, 32.0, CoreModelTypes.Voltage.LV);
        furnace.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 1, 1.0));
        furnace.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1, 1.0));
        graph.addNode(furnace);

        graph.addConnection(macerator.getId(), 0, furnace.getId(), 0);

        String code = CoreStorageBlueprints.Codec.exportToString(graph, 120.0, 80.0, 1.25);
        Assertions.assertNotNull(code);
        Assertions.assertTrue(code.startsWith("GTBOARD:"));
        Assertions.assertTrue(code.length() > 20);

        double[] viewport = new double[3];
        CoreModelGraph imported = CoreStorageBlueprints.Codec.importFromString(code, viewport);

        Assertions.assertNotNull(imported);
        Assertions.assertEquals(2, imported.getNodes().size());
        Assertions.assertEquals(1, imported.getConnections().size());

        Assertions.assertEquals(120.0, viewport[0], 0.001);
        Assertions.assertEquals(80.0, viewport[1], 0.001);
        Assertions.assertEquals(1.25, viewport[2], 0.001);

        CoreModelNode loadedMacerator = imported.getNodes().get(0);
        Assertions.assertEquals("Macerator", loadedMacerator.getName());
        Assertions.assertEquals(3.5, loadedMacerator.getMachineCount(), 0.001);
        Assertions.assertTrue(loadedMacerator.isBaseNode());
    }

    @Test
    public void testGroupIntoModuleAndExpand() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode plantA = CoreModelNode.create("Plant A", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        plantA.setMachineCount(2.0);
        plantA.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfur_trioxide"), "Sulfur Trioxide", 1000, 1.0));
        plantA.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:diluted_sulfuric_acid"), "Diluted Sulfuric Acid", 1000, 1.0));
        plantA.setPos(100, 100);
        graph.addNode(plantA);

        CoreModelNode plantB = CoreModelNode.create("Plant B", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        plantB.setMachineCount(2.0);
        plantB.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:diluted_sulfuric_acid"), "Diluted Sulfuric Acid", 1000, 1.0));
        plantB.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 1000, 1.0));
        plantB.setPos(300, 100);
        graph.addNode(plantB);

        graph.addConnection(plantA.getId(), 0, plantB.getId(), 0);

        CoreModelNode moduleNode = graph.groupIntoModule("Sulfuric Acid Line");
        Assertions.assertNotNull(moduleNode);
        Assertions.assertTrue(moduleNode.isModule());
        Assertions.assertEquals(1, graph.getNodes().size());
        Assertions.assertEquals(4, moduleNode.getContainedMachineCount());

        Assertions.assertEquals(1, moduleNode.getInputs().size());
        Assertions.assertEquals("Sulfur Trioxide", moduleNode.getInputs().get(0).getDisplayName());

        Assertions.assertEquals(1, moduleNode.getOutputs().size());
        Assertions.assertEquals("Sulfuric Acid", moduleNode.getOutputs().get(0).getDisplayName());

        boolean expanded = graph.expandModule(moduleNode);
        Assertions.assertTrue(expanded);
        Assertions.assertEquals(2, graph.getNodes().size());
        Assertions.assertEquals(1, graph.getConnections().size());
    }

    @Test
    public void testMultiPagePresetSerialization() {
        CoreStoragePages.Page page1 = CoreStoragePages.Page.createDefault("Sulfuric Acid Line");
        CoreModelNode node1 = CoreModelNode.create("Distillation", 100.0, 120.0, CoreModelTypes.Voltage.MV);
        page1.getGraph().addNode(node1);

        CoreStoragePages.Page page2 = CoreStoragePages.Page.createDefault("Polyethylene Line");
        CoreModelNode node2 = CoreModelNode.create("Polymerization", 200.0, 480.0, CoreModelTypes.Voltage.HV);
        page2.getGraph().addNode(node2);

        CompoundTag tag1 = page1.serializeNBT();
        CoreStoragePages.Page loaded1 = CoreStoragePages.Page.deserializeNBT(tag1);
        Assertions.assertEquals("Sulfuric Acid Line", loaded1.getName());
        Assertions.assertEquals(1, loaded1.getGraph().getNodes().size());
        Assertions.assertEquals("Distillation", loaded1.getGraph().getNodes().get(0).getName());

        CompoundTag tag2 = page2.serializeNBT();
        CoreStoragePages.Page loaded2 = CoreStoragePages.Page.deserializeNBT(tag2);
        Assertions.assertEquals("Polyethylene Line", loaded2.getName());
        Assertions.assertEquals(1, loaded2.getGraph().getNodes().size());
        Assertions.assertEquals("Polymerization", loaded2.getGraph().getNodes().get(0).getName());
    }

    @Test
    public void testGlobalBalanceMultiPageMaterialAndPowerAggregation() {
        CoreStoragePages.Page page1 = CoreStoragePages.Page.createDefault("Oil Refinery");
        CoreModelNode cracker = CoreModelNode.create("Steam Cracker", 20.0, 2000.0, CoreModelTypes.Voltage.HV);
        cracker.setMachineCount(1.0);
        CoreModelRecipe.Stack ethylene = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:ethylene"), "Ethylene", 500.0, 1.0);
        cracker.addOutput(ethylene);
        page1.getGraph().addNode(cracker);

        CoreStoragePages.Page page2 = CoreStoragePages.Page.createDefault("Plastics Plant");
        CoreModelNode poly = CoreModelNode.create("Polymerizer", 20.0, 5000.0, CoreModelTypes.Voltage.EV);
        poly.setMachineCount(1.0);
        poly.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:ethylene"), "Ethylene", 300.0, 1.0));
        CoreModelRecipe.Stack polyethylene = CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:polyethylene_plate"), "Polyethylene Plate", 100.0, 1.0);
        poly.addOutput(polyethylene);
        page2.getGraph().addNode(poly);

        CoreStoragePages.Page page3 = CoreStoragePages.Page.createDefault("Turbine Power Station");
        CoreModelNode turbine = CoreModelNode.create("Large Gas Turbine", 20.0, 30000.0, CoreModelTypes.Voltage.EV);
        turbine.setMultiblock(true);
        turbine.setGenerator(true);
        turbine.setMachineCount(1.0);
        page3.getGraph().addNode(turbine);

        List<CoreStoragePages.Page> selectedPages = List.of(page1, page2, page3);
        CoreSolverSummary.GlobalSummary summary = CoreSolverSummary.Global.compute(selectedPages);

        Assertions.assertEquals(3, summary.totalMachineCount());
        Assertions.assertEquals(CoreModelTypes.Voltage.EV, summary.highestVoltageTier());

        Assertions.assertEquals(30000.0, summary.totalGeneratedEUt(), 0.001);
        Assertions.assertEquals(7000.0, summary.totalConsumedEUt(), 0.001);
        Assertions.assertEquals(-23000.0, summary.netEUt(), 0.001);
        Assertions.assertEquals(23000.0, summary.getNetPower(), 0.001);
        Assertions.assertTrue(summary.isPowerSurplus());
        Assertions.assertFalse(summary.isPowerDeficit());

        Double netEthylene = summary.netOutputs().get(ethylene);
        Assertions.assertNotNull(netEthylene);
        Assertions.assertEquals(200.0, netEthylene, 0.001);
        Assertions.assertFalse(summary.rawInputs().containsKey(ethylene));

        Double netPoly = summary.netOutputs().get(polyethylene);
        Assertions.assertNotNull(netPoly);
        Assertions.assertEquals(100.0, netPoly, 0.001);

        List<CoreSolverSummary.GlobalSummary.PageContribution> ethyleneContribs = summary.getContributionsFor(ethylene);
        Assertions.assertEquals(2, ethyleneContribs.size());
    }

    @Test
    public void testSerializationCompactPayloadAndFidelity() {
        CoreModelGraph graph = new CoreModelGraph();

        CoreModelNode macerator = CoreModelNode.create("Macerator", 100.0, 30.0, CoreModelTypes.Voltage.LV);
        macerator.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:macerator"));
        macerator.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1.0));
        macerator.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 2.0));
        graph.addNode(macerator);

        CoreModelNode furnace = CoreModelNode.create("Furnace", 200.0, 120.0, CoreModelTypes.Voltage.MV);
        furnace.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        furnace.setMultiblock(true);
        furnace.setParallel(8);
        furnace.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 2.0));
        furnace.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 2.0));
        graph.addNode(furnace);

        graph.addConnection(macerator.getId(), 0, furnace.getId(), 0);

        // Serialize to NBT and export to Blueprint string
        CompoundTag tag = graph.serializeNBT(100.0, 200.0, 1.25);
        String blueprint = CoreStorageBlueprints.Codec.exportToString(graph, 100.0, 200.0, 1.25);

        Assertions.assertNotNull(blueprint);
        Assertions.assertTrue(blueprint.startsWith("GTBOARD:"));

        // Deserialize and check 100% roundtrip fidelity
        double[] viewport = new double[3];
        CoreModelGraph imported = CoreStorageBlueprints.Codec.importFromString(blueprint, viewport);
        Assertions.assertNotNull(imported);
        Assertions.assertEquals(100.0, viewport[0], 0.001);
        Assertions.assertEquals(200.0, viewport[1], 0.001);
        Assertions.assertEquals(1.25, viewport[2], 0.001);

        Assertions.assertEquals(2, imported.getNodes().size());
        Assertions.assertEquals(1, imported.getConnections().size());

        CoreModelNode importedMacerator = imported.getNodes().get(0);
        Assertions.assertEquals("Macerator", importedMacerator.getName());
        Assertions.assertEquals(CoreModelTypes.Voltage.LV, importedMacerator.getRecipeTier());
        Assertions.assertEquals(CoreModelTypes.Voltage.LV, importedMacerator.getTargetTier());
        Assertions.assertEquals(1.0, importedMacerator.getMachineCount(), 0.001);
        Assertions.assertEquals(1, importedMacerator.getParallel());
        Assertions.assertFalse(importedMacerator.isMultiblock());

        CoreModelNode importedFurnace = imported.getNodes().get(1);
        Assertions.assertEquals("Furnace", importedFurnace.getName());
        Assertions.assertEquals(CoreModelTypes.Voltage.MV, importedFurnace.getRecipeTier());
        Assertions.assertEquals(8, importedFurnace.getParallel());
        Assertions.assertTrue(importedFurnace.isMultiblock());
    }
}


