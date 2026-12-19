package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class CompoundNodeTest {

    @Test
    public void testCompoundNodeBuilderAndMetadata() {
        ApiModelRecipe.CompoundBuilder.LayerSpec layer1 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer I",
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:long_rod"), "Long Rod", 1.0),
                        ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:ring"), "Ring", 2.0)),
                List.of()
        );
        ApiModelRecipe.CompoundBuilder.LayerSpec layer2 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer II",
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:long_rod"), "Long Rod", 1.0),
                        ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:spool"), "Spool", 1.0),
                        ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:soldering_alloy"), "Soldering Alloy", 1300.0)),
                List.of()
        );
        ApiModelRecipe.CompoundBuilder.LayerSpec layer3 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer III",
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:long_rod"), "Long Rod", 1.0),
                        ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:dark_spool"), "Dark Spool", 1.0),
                        ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:soldering_alloy"), "Soldering Alloy", 1300.0)),
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:large_rotor"), "Large Rotor", 1.0))
        );

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Large Rotor Machine",
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                2400.0, // 120s = 2400 ticks
                245760.0,
                ApiModelTypes.Voltage.UV,
                List.of(layer1, layer2, layer3),
                100,
                100
        );

        Assertions.assertEquals(3, cluster.nodes().size());
        Assertions.assertNotNull(cluster.frame());
        Assertions.assertTrue(cluster.frame().isCompoundFrame());

        ApiModelNode n1 = cluster.nodes().get(0);
        ApiModelNode n2 = cluster.nodes().get(1);
        ApiModelNode n3 = cluster.nodes().get(2);

        Assertions.assertTrue(n1.isCompoundNode());
        Assertions.assertTrue(n1.isCompoundMaster());
        Assertions.assertEquals(0, n1.getCompoundLayerIndex());
        Assertions.assertEquals(3, n1.getCompoundTotalLayers());

        Assertions.assertTrue(n2.isCompoundNode());
        Assertions.assertFalse(n2.isCompoundMaster());
        Assertions.assertEquals(1, n2.getCompoundLayerIndex());

        Assertions.assertTrue(n3.isCompoundNode());
        Assertions.assertFalse(n3.isCompoundMaster());
        Assertions.assertEquals(2, n3.getCompoundLayerIndex());

        Assertions.assertEquals(n1.getCompoundGroupId(), n2.getCompoundGroupId());
        Assertions.assertEquals(n1.getCompoundGroupId(), n3.getCompoundGroupId());
        Assertions.assertEquals(n1.getCompoundGroupId(), cluster.frame().getCompoundGroupId());

        // Check badge generation
        List<ApiModelProps.Badge> badges = ApiModelProps.Badges.getBadgesForNode(n1);
        Assertions.assertFalse(badges.isEmpty());
        Assertions.assertTrue(badges.stream().anyMatch(b -> b.text().contains("I/III")));
    }

    @Test
    public void testCascadeDeletion() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.CompoundBuilder.LayerSpec layer1 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer I", List.of(), List.of());
        ApiModelRecipe.CompoundBuilder.LayerSpec layer2 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer II", List.of(), List.of());
        ApiModelRecipe.CompoundBuilder.LayerSpec layer3 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer III", List.of(), List.of());

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Large Rotor Machine",
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                2400.0,
                245760.0,
                ApiModelTypes.Voltage.UV,
                List.of(layer1, layer2, layer3),
                100,
                100
        );

        for (ApiModelNode n : cluster.nodes()) {
            graph.addNode(n);
        }
        graph.addFrame(cluster.frame());

        // External independent node
        ApiModelNode external = ApiModelNode.create("Macerator", 100, 30, ApiModelTypes.Voltage.LV);
        graph.addNode(external);

        Assertions.assertEquals(4, graph.getNodes().size());
        Assertions.assertEquals(1, graph.getFrames().size());

        // Delete Layer II node -> Should cascade delete Layer I, Layer II, Layer III and the CompoundFrame!
        ApiModelNode layer2Node = cluster.nodes().get(1);
        graph.removeNode(layer2Node);

        Assertions.assertEquals(1, graph.getNodes().size());
        Assertions.assertEquals(external.getId(), graph.getNodes().get(0).getId());
        Assertions.assertEquals(0, graph.getFrames().size());
    }

    @Test
    public void testParameterSynchronization() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.CompoundBuilder.LayerSpec layer1 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer I", List.of(), List.of());
        ApiModelRecipe.CompoundBuilder.LayerSpec layer2 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer II", List.of(), List.of());

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Large Rotor Machine",
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                2400.0,
                245760.0,
                ApiModelTypes.Voltage.UV,
                List.of(layer1, layer2),
                100,
                100
        );

        for (ApiModelNode n : cluster.nodes()) {
            graph.addNode(n);
        }

        ApiModelNode n1 = cluster.nodes().get(0);
        ApiModelNode n2 = cluster.nodes().get(1);

        // Change Count on n1
        n1.setMachineCount(4.0);
        n1.setTargetTier(ApiModelTypes.Voltage.UHV);
        n1.setOverclockMode(ApiModelTypes.Overclock.PERFECT);
        graph.syncCompoundParameters(n1);

        Assertions.assertEquals(4.0, n2.getMachineCount(), 0.001);
        Assertions.assertEquals(ApiModelTypes.Voltage.UHV, n2.getTargetTier());
        Assertions.assertEquals(ApiModelTypes.Overclock.PERFECT, n2.getOverclockMode());

        // Change Count on n2 -> should sync back to n1
        n2.setMachineCount(1.5);
        graph.syncCompoundParameters(n2);

        Assertions.assertEquals(1.5, n1.getMachineCount(), 0.001);
    }

    @Test
    public void testSolverAndBOMDeduplication() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.CompoundBuilder.LayerSpec layer1 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer I",
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:long_rod"), "Long Rod", 1.0)),
                List.of()
        );
        ApiModelRecipe.CompoundBuilder.LayerSpec layer2 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer II",
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:long_rod"), "Long Rod", 1.0)),
                List.of()
        );
        ApiModelRecipe.CompoundBuilder.LayerSpec layer3 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer III",
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:long_rod"), "Long Rod", 1.0)),
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:large_rotor"), "Large Rotor", 1.0))
        );

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Large Rotor Machine",
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                2400.0, // 120s
                245760.0,
                ApiModelTypes.Voltage.UV,
                List.of(layer1, layer2, layer3),
                100,
                100
        );

        for (ApiModelNode n : cluster.nodes()) {
            graph.addNode(n);
        }

        ApiSolverSummary.Balance summary = ApiSolver.computeSummary(graph);

        // Machine count should be exactly 1, not 3!
        Assertions.assertEquals(1, summary.totalMachineCount());

        // Consumed EU/t should be exactly 245,760, not 3x!
        Assertions.assertEquals(245760.0, summary.totalEUt(), 1.0);

        // Multiblock BOM Calculator should only count 1 machine
        ApiCatalogParts.Summary bomSummary = ApiCatalogParts.calculateBOM(graph.getNodes(), false);
        Assertions.assertEquals(1, bomSummary.machineContributions().size());
        Assertions.assertEquals(1, bomSummary.totalMultiblockCount());
    }

    @Test
    public void testClipboardCopyAndPaste() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.CompoundBuilder.LayerSpec layer1 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer I", List.of(), List.of());
        ApiModelRecipe.CompoundBuilder.LayerSpec layer2 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer II", List.of(), List.of());

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Large Rotor Machine",
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                2400.0,
                245760.0,
                ApiModelTypes.Voltage.UV,
                List.of(layer1, layer2),
                100,
                100
        );

        for (ApiModelNode n : cluster.nodes()) {
            graph.addNode(n);
        }
        graph.addFrame(cluster.frame());

        // Copy selection consisting of ONLY Layer I
        ApiModelNode n1 = cluster.nodes().get(0);
        ApiStorageNodes.Clipboard.getInstance().copy(graph, Set.of(n1.getId()));

        Assertions.assertTrue(ApiStorageNodes.Clipboard.getInstance().hasContent());

        // Paste at new location
        ApiStorageNodes.Clipboard.PasteResult result = ApiStorageNodes.Clipboard.getInstance().paste(graph, 500, 500);

        Assertions.assertEquals(2, result.nodes().size());
        Assertions.assertEquals(1, result.frames().size());

        ApiModelNode pasted1 = result.nodes().get(0);
        ApiModelNode pasted2 = result.nodes().get(1);
        ApiModelBox pastedFrame = result.frames().get(0);

        // Pasted compound group ID should be a fresh new ID, distinct from the original
        Assertions.assertNotEquals(n1.getCompoundGroupId(), pasted1.getCompoundGroupId());
        Assertions.assertEquals(pasted1.getCompoundGroupId(), pasted2.getCompoundGroupId());
        Assertions.assertEquals(pasted1.getCompoundGroupId(), pastedFrame.getCompoundGroupId());
    }

    @Test
    public void testLayerSpecCustomDurationAndEUt() {
        ApiModelRecipe.CompoundBuilder.LayerSpec layer1 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer I", 800.0, 245760.0, List.of(), List.of()
        );
        ApiModelRecipe.CompoundBuilder.LayerSpec layer2 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer II", 800.0, 245760.0, List.of(), List.of()
        );
        ApiModelRecipe.CompoundBuilder.LayerSpec layer3 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer III", 800.0, 245760.0, List.of(), List.of()
        );

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Large Rotor Machine",
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                2400.0,
                245760.0,
                ApiModelTypes.Voltage.UV,
                List.of(layer1, layer2, layer3),
                100,
                100
        );

        Assertions.assertEquals(3, cluster.nodes().size());
        for (ApiModelNode n : cluster.nodes()) {
            Assertions.assertEquals(800.0, n.getBaseDurationTicks(), 0.001);
            Assertions.assertEquals(245760.0, n.getBaseEUt(), 0.001);
        }
    }

    @Test
    public void testCompoundNodeBottleneckPropagation() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.CompoundBuilder.LayerSpec layer1 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer I", 800.0, 245760.0,
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:long_rod"), "Long Rod", 1.0)),
                List.of()
        );
        ApiModelRecipe.CompoundBuilder.LayerSpec layer2 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer II", 800.0, 245760.0,
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:spool"), "Spool", 1.0)),
                List.of()
        );
        ApiModelRecipe.CompoundBuilder.LayerSpec layer3 = new ApiModelRecipe.CompoundBuilder.LayerSpec(
                "Layer III", 800.0, 245760.0,
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:dark_spool"), "Dark Spool", 1.0)),
                List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:large_rotor"), "Large Rotor", 1.0))
        );

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Large Rotor Machine",
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                2400.0,
                245760.0,
                ApiModelTypes.Voltage.UV,
                List.of(layer1, layer2, layer3),
                100,
                100
        );

        for (ApiModelNode n : cluster.nodes()) {
            graph.addNode(n);
        }

        ApiModelNode layer1Node = cluster.nodes().get(0);
        ApiModelNode layer2Node = cluster.nodes().get(1);
        ApiModelNode layer3Node = cluster.nodes().get(2);

        ApiModelNode spoolProducer = ApiModelNode.create("Spool Maker", 4800.0, 30.0, ApiModelTypes.Voltage.LV);
        spoolProducer.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:spool"), "Spool", 1.0));
        graph.addNode(spoolProducer);

        graph.addConnection(spoolProducer.getId(), 0, layer2Node.getId(), 0);

        Map<String, Double> effMap = ApiSolver.computeNodeEfficiencies(graph);

        Assertions.assertEquals(1.0, effMap.get(layer1Node.getId()), 0.001);

        Assertions.assertEquals(0.5, effMap.get(layer2Node.getId()), 0.001);

        Assertions.assertEquals(0.5, effMap.get(layer3Node.getId()), 0.001);
        Assertions.assertEquals(0.5, layer3Node.getEfficiency(), 0.001);

        Assertions.assertEquals(1.0 / 240.0, layer3Node.getOutputSlotRate(0, true), 0.0001);
    }

    @Test
    public void testCompoundGroupMoveAndCommandUndoRedo() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelRecipe.CompoundBuilder.LayerSpec layer1 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer I", List.of(), List.of());
        ApiModelRecipe.CompoundBuilder.LayerSpec layer2 = new ApiModelRecipe.CompoundBuilder.LayerSpec("Layer II", List.of(), List.of());

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Large Rotor Machine",
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                2400.0,
                245760.0,
                ApiModelTypes.Voltage.UV,
                List.of(layer1, layer2),
                100,
                100
        );

        for (ApiModelNode n : cluster.nodes()) {
            graph.addNode(n);
        }
        graph.addFrame(cluster.frame());

        ApiModelNode n1 = cluster.nodes().get(0);
        ApiModelNode n2 = cluster.nodes().get(1);
        ApiModelBox frame = cluster.frame();

        double origN1X = n1.getPosX();
        double origN1Y = n1.getPosY();
        double origN2X = n2.getPosX();
        double origN2Y = n2.getPosY();
        double origFrameX = frame.getPosX();
        double origFrameY = frame.getPosY();

        // Simulate bonded move of compound group
        double dx = 150.0;
        double dy = 75.0;

        com.gtceu.calcboard.ApiHistoryCommands.MoveComponents moveCmd =
                new com.gtceu.calcboard.ApiHistoryCommands.MoveComponents(
                        java.util.Map.of(n1.getId(), new double[]{dx, dy}, n2.getId(), new double[]{dx, dy}),
                        java.util.Map.of(),
                        java.util.Map.of(frame.getId(), new double[]{dx, dy})
                );

        n1.setPos(n1.getPosX() + dx, n1.getPosY() + dy);
        n2.setPos(n2.getPosX() + dx, n2.getPosY() + dy);
        frame.moveBy(dx, dy);

        Assertions.assertEquals(origN1X + dx, n1.getPosX(), 0.001);
        Assertions.assertEquals(origN1Y + dy, n1.getPosY(), 0.001);
        Assertions.assertEquals(origN2X + dx, n2.getPosX(), 0.001);
        Assertions.assertEquals(origN2Y + dy, n2.getPosY(), 0.001);
        Assertions.assertEquals(origFrameX + dx, frame.getPosX(), 0.001);
        Assertions.assertEquals(origFrameY + dy, frame.getPosY(), 0.001);

        // Undo move -> All nodes and frame must return in perfect sync
        moveCmd.undo(graph);
        Assertions.assertEquals(origN1X, n1.getPosX(), 0.001);
        Assertions.assertEquals(origN1Y, n1.getPosY(), 0.001);
        Assertions.assertEquals(origN2X, n2.getPosX(), 0.001);
        Assertions.assertEquals(origN2Y, n2.getPosY(), 0.001);
        Assertions.assertEquals(origFrameX, frame.getPosX(), 0.001);
        Assertions.assertEquals(origFrameY, frame.getPosY(), 0.001);

        // Redo move
        moveCmd.redo(graph);
        Assertions.assertEquals(origN1X + dx, n1.getPosX(), 0.001);
        Assertions.assertEquals(origN1Y + dy, n1.getPosY(), 0.001);
        Assertions.assertEquals(origN2X + dx, n2.getPosX(), 0.001);
        Assertions.assertEquals(origN2Y + dy, n2.getPosY(), 0.001);
        Assertions.assertEquals(origFrameX + dx, frame.getPosX(), 0.001);
        Assertions.assertEquals(origFrameY + dy, frame.getPosY(), 0.001);
    }

    @Test
    public void testStargateComponentAssemblyCluster() {
        // 7 slices corresponding to Columns I to VII from Star Technology
        List<ApiModelRecipe.CompoundBuilder.LayerSpec> layers = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            String roman = ApiModelRecipe.CompoundBuilder.formatRoman(i);
            List<ApiModelRecipe.Stack> layerInputs = List.of(
                    ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:rune_" + i), "Rune " + i, 6.0),
                    ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:sub_rune_" + i), "Sub Rune " + i, 4.0),
                    ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:ingot_" + i), "Ingot " + i, 4.0),
                    ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:plate_" + i), "Plate " + i, 2.0),
                    ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse(i % 2 == 1 ? "gtceu:dark_fluid" : "gtceu:pink_fluid"), "Fluid " + i, 100000.0)
            );
            List<ApiModelRecipe.Stack> layerOutputs = (i == 7)
                    ? List.of(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("sgjourney:stargate_ring_block"), "Stargate Ring Block", 1.0))
                    : List.of();

            layers.add(new ApiModelRecipe.CompoundBuilder.LayerSpec(
                    "Layer " + roman,
                    8400.0, // 420s
                    62914560.0, // 62.91M EU/t
                    layerInputs,
                    layerOutputs
            ));
        }

        ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = ApiModelRecipe.CompoundBuilder.build(
                "Stargate Component Assembly",
                ResourceLocation.tryParse("sgjourney:stargate_ring_block"),
                8400.0,
                62914560.0,
                ApiModelTypes.Voltage.UXV,
                layers,
                100,
                100
        );

        Assertions.assertEquals(7, cluster.nodes().size(), "Must generate exactly 7 Layer nodes");
        Assertions.assertNotNull(cluster.frame(), "Must generate a compound frame");
        Assertions.assertTrue(cluster.frame().isCompoundFrame());
        Assertions.assertEquals("▦ Stargate Component Assembly (7-Layer)", cluster.frame().getTitle());

        for (int i = 0; i < 7; i++) {
            ApiModelNode node = cluster.nodes().get(i);
            String roman = ApiModelRecipe.CompoundBuilder.formatRoman(i + 1);
            Assertions.assertEquals("Stargate Component Assembly (Layer " + roman + ")", node.getName());
            Assertions.assertEquals(i, node.getCompoundLayerIndex());
            Assertions.assertEquals(7, node.getCompoundTotalLayers());
            Assertions.assertEquals(ApiModelTypes.Voltage.UXV, node.getRecipeTier());
            Assertions.assertEquals(8400.0, node.getBaseDurationTicks());
            Assertions.assertEquals(62914560.0, node.getBaseEUt());
            Assertions.assertEquals(5, node.getInputs().size());
            if (i < 6) {
                Assertions.assertTrue(node.getOutputs().isEmpty());
            } else {
                Assertions.assertEquals(1, node.getOutputs().size());
            }
        }
    }
}
