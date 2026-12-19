package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

public class Ae2CraftingPlanEvaluatorTest {

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().resetToDefault();
        IntegrationAe2.Patterns.getInstance().clear();
    }

    @Test
    public void testEmptyPlanReturnsEmptyResult() {
        IntegrationAe2.PlanResult result = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(Map.of(), 4);
        Assertions.assertEquals(0L, result.totalDurationTicks());
        Assertions.assertEquals("0s", result.formattedEta());
    }

    @Test
    public void testSingleStepBatchAndDurationEvaluation() {
        ApiStoragePages.Page titaniumPage = ApiStorage.getInstance().addPage("Titanium Page", "ae2");
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 200.0, 120.0, ApiModelTypes.Voltage.HV);
        ebf.setParallel(4);
        ebf.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:titanium_ingot"), "Titanium Ingot", 1.0, 1.0));
        titaniumPage.getGraph().addNode(ebf);

        IntegrationAe2.PatternId patternId = IntegrationAe2.PatternId.ofKey("gtceu:titanium_ingot", "Titanium Ingot", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(patternId, titaniumPage);

        Map<IntegrationAe2.PatternId, Long> counts = Map.of(patternId, 100L);
        IntegrationAe2.PlanResult result = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(counts, 0);

        Assertions.assertEquals(5000L, result.totalDurationTicks());
        Assertions.assertEquals(250.0, result.totalDurationSeconds(), 0.01);
        Assertions.assertEquals("Titanium Ingot", result.bottleneckName());
        Assertions.assertEquals(titaniumPage.getId(), result.bottleneckPageId());
        Assertions.assertEquals("~4m 10s", result.formattedEta());
    }

    @Test
    public void testConcurrentParallelBranchesCalculation() {
        ApiStoragePages.Page wirePage = ApiStorage.getInstance().addPage("Wire Page", "ae2");
        ApiModelNode wireNode = ApiModelNode.create("Wiremill", 10.0, 32.0, ApiModelTypes.Voltage.LV);
        wireNode.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_wire"), "Copper Wire", 1.0, 1.0));
        wirePage.getGraph().addNode(wireNode);
        IntegrationAe2.PatternId wirePattern = IntegrationAe2.PatternId.ofKey("gtceu:copper_wire", "Copper Wire", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(wirePattern, wirePage);

        ApiStoragePages.Page ingotPage = ApiStorage.getInstance().addPage("Ingot Page", "ae2");
        ApiModelNode ingotNode = ApiModelNode.create("Blast Furnace", 200.0, 120.0, ApiModelTypes.Voltage.MV);
        ingotNode.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:aluminium_ingot"), "Aluminium Ingot", 1.0, 1.0));
        ingotPage.getGraph().addNode(ingotNode);
        IntegrationAe2.PatternId ingotPattern = IntegrationAe2.PatternId.ofKey("gtceu:aluminium_ingot", "Aluminium Ingot", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(ingotPattern, ingotPage);

        Map<IntegrationAe2.PatternId, Long> counts = new LinkedHashMap<>();
        counts.put(wirePattern, 100L);
        counts.put(ingotPattern, 20L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(counts, 0);
        Assertions.assertEquals(4000L, res.totalDurationTicks());
        Assertions.assertEquals("Aluminium Ingot", res.bottleneckName());
        Assertions.assertEquals("~3m 20s", res.formattedEta());
    }

    @Test
    public void testPipelinedSerialChainCalculation() {
        ApiStoragePages.Page ebfPage = ApiStorage.getInstance().addPage("EBF Hot Ingot Page", "ae2");
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 600.0, 120.0, ApiModelTypes.Voltage.UV);
        ebf.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hot_hyper_ingot"), "Hot Ingot", 1.0, 1.0));
        ebfPage.getGraph().addNode(ebf);
        IntegrationAe2.PatternId hotIngotPattern = IntegrationAe2.PatternId.ofKey("gtceu:hot_hyper_ingot", "Hot Ingot", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(hotIngotPattern, ebfPage);

        ApiStoragePages.Page freezerPage = ApiStorage.getInstance().addPage("Vacuum Freezer Page", "ae2");
        ApiModelNode freezer = ApiModelNode.create("Vacuum Freezer", 94.0, 491520.0, ApiModelTypes.Voltage.UV);
        ApiModelRecipe.Stack inHot = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hot_hyper_ingot"), "Hot Ingot", 1.0);
        freezer.getInputs().add(inHot);
        freezer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hyper_voidic_ingot"), "Hyper Voidic Ingot", 1.0, 1.0));
        freezerPage.getGraph().addNode(freezer);

        ApiModelNode inJunc = ApiModelNode.createReroute(60, 60);
        inJunc.bindRerouteIngredient(inHot);
        inJunc.setOutputPort(false);
        freezerPage.getGraph().addNode(inJunc);
        freezerPage.getGraph().addConnection(inJunc.getId(), 0, freezer.getId(), 0);

        ApiModelNode outJunc = ApiModelNode.createReroute(560, 60);
        outJunc.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hyper_voidic_ingot"), "Hyper Voidic Ingot", 1.0));
        outJunc.setOutputPort(true);
        outJunc.setTargetBatchAmount(1.0);
        freezerPage.getGraph().addNode(outJunc);
        freezerPage.getGraph().addConnection(freezer.getId(), 0, outJunc.getId(), 0);

        IntegrationAe2.PatternId primaryPattern = IntegrationAe2.PatternId.ofKey("gtceu:hyper_voidic_ingot", "Hyper Voidic Ingot", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(primaryPattern, freezerPage);

        Map<IntegrationAe2.PatternId, Long> planCounts = new LinkedHashMap<>();
        planCounts.put(hotIngotPattern, 30L);
        planCounts.put(primaryPattern, 30L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(planCounts, 0);

        Assertions.assertEquals(2, res.steps().size());
        Assertions.assertEquals(18094L, res.totalDurationTicks());
        Assertions.assertEquals(904.7, res.totalDurationSeconds(), 0.01);
        Assertions.assertEquals("~15m 5s", res.formattedEta());
        Assertions.assertEquals("Hot Ingot", res.bottleneckName());
    }

    @Test
    public void testMultiOutputByproductDeduplicationAndFluidScaling() {
        ApiStoragePages.Page freezerPage = ApiStorage.getInstance().addPage("Vacuum Freezer Page", "ae2");
        ApiModelNode freezer = ApiModelNode.create("Vacuum Freezer", 375.0, 491520.0, ApiModelTypes.Voltage.UV);
        freezer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hyper_voidic_ingot"), "Hyper Voidic Ingot", 1.0, 1.0));
        freezer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 250, 1.0));
        freezerPage.getGraph().addNode(freezer);

        ApiModelNode outJunction1 = ApiModelNode.createReroute(500, 100);
        outJunction1.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hyper_voidic_ingot"), "Hyper Voidic Ingot", 1.0, 1.0));
        outJunction1.setOutputPort(true);
        outJunction1.setTargetBatchAmount(1.0);
        freezerPage.getGraph().addNode(outJunction1);
        freezerPage.getGraph().addConnection(freezer.getId(), 0, outJunction1.getId(), 0);

        ApiModelNode outJunction2 = ApiModelNode.createReroute(500, 150);
        outJunction2.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 250, 1.0));
        outJunction2.setOutputPort(true);
        outJunction2.setTargetBatchAmount(250.0);
        freezerPage.getGraph().addNode(outJunction2);
        freezerPage.getGraph().addConnection(freezer.getId(), 1, outJunction2.getId(), 0);

        IntegrationAe2.PatternId primaryPattern = IntegrationAe2.PatternId.ofKey("gtceu:hyper_voidic_ingot", "Hyper Voidic Ingot", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(primaryPattern, freezerPage);

        IntegrationAe2.PatternId byproductPattern = IntegrationAe2.PatternId.ofKey("gtceu:helium_3", "Helium 3", ItemStack.EMPTY);

        Map<IntegrationAe2.PatternId, Long> planCounts = new LinkedHashMap<>();
        planCounts.put(primaryPattern, 1L);
        planCounts.put(byproductPattern, 250L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(planCounts, 0);

        Assertions.assertEquals(1, res.steps().size());
        Assertions.assertEquals(375L, res.totalDurationTicks());
        Assertions.assertEquals(18.75, res.totalDurationSeconds(), 0.01);
        Assertions.assertEquals("~18.8s", res.formattedEta());
    }

    @Test
    public void testMultipleDistinctProcessesEmittingSameByproduct() {
        ApiStoragePages.Page processAPage = ApiStorage.getInstance().addPage("Process A Page", "ae2");
        ApiModelNode nodeA = ApiModelNode.create("Freezer A", 375.0, 100.0, ApiModelTypes.Voltage.UV);
        nodeA.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:ingot_a"), "Ingot A", 1.0, 1.0));
        nodeA.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 250, 1.0));
        processAPage.getGraph().addNode(nodeA);

        ApiModelNode juncA1 = ApiModelNode.createReroute(500, 100);
        juncA1.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:ingot_a"), "Ingot A", 1.0, 1.0));
        juncA1.setOutputPort(true);
        juncA1.setTargetBatchAmount(1.0);
        processAPage.getGraph().addNode(juncA1);
        processAPage.getGraph().addConnection(nodeA.getId(), 0, juncA1.getId(), 0);

        ApiModelNode juncA2 = ApiModelNode.createReroute(500, 150);
        juncA2.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 250, 1.0));
        juncA2.setOutputPort(true);
        juncA2.setTargetBatchAmount(250.0);
        processAPage.getGraph().addNode(juncA2);
        processAPage.getGraph().addConnection(nodeA.getId(), 1, juncA2.getId(), 0);

        IntegrationAe2.PatternId patternA = IntegrationAe2.PatternId.ofKey("gtceu:ingot_a", "Ingot A", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(patternA, processAPage);

        ApiStoragePages.Page processBPage = ApiStorage.getInstance().addPage("Process B Page", "ae2");
        ApiModelNode nodeB = ApiModelNode.create("Centrifuge B", 200.0, 100.0, ApiModelTypes.Voltage.MV);
        nodeB.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:ingot_b"), "Ingot B", 1.0, 1.0));
        nodeB.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 500, 1.0));
        processBPage.getGraph().addNode(nodeB);

        ApiModelNode juncB1 = ApiModelNode.createReroute(500, 100);
        juncB1.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:ingot_b"), "Ingot B", 1.0, 1.0));
        juncB1.setOutputPort(true);
        juncB1.setTargetBatchAmount(1.0);
        processBPage.getGraph().addNode(juncB1);
        processBPage.getGraph().addConnection(nodeB.getId(), 0, juncB1.getId(), 0);

        ApiModelNode juncB2 = ApiModelNode.createReroute(500, 150);
        juncB2.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 500, 1.0));
        juncB2.setOutputPort(true);
        juncB2.setTargetBatchAmount(500.0);
        processBPage.getGraph().addNode(juncB2);
        processBPage.getGraph().addConnection(nodeB.getId(), 1, juncB2.getId(), 0);

        IntegrationAe2.PatternId patternB = IntegrationAe2.PatternId.ofKey("gtceu:ingot_b", "Ingot B", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(patternB, processBPage);

        IntegrationAe2.PatternId heliumPattern = IntegrationAe2.PatternId.ofKey("gtceu:helium_3", "Helium 3", ItemStack.EMPTY);

        Map<IntegrationAe2.PatternId, Long> planCounts = new LinkedHashMap<>();
        planCounts.put(patternA, 1L);
        planCounts.put(patternB, 1L);
        planCounts.put(heliumPattern, 750L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(planCounts, 0);

        Assertions.assertEquals(2, res.steps().size());
        Assertions.assertEquals(375L, res.totalDurationTicks());
        Assertions.assertEquals(18.75, res.totalDurationSeconds(), 0.01);
        Assertions.assertEquals("~18.8s", res.formattedEta());
    }

    @Test
    public void testExcessDemandPartiallyCoveredByByproduct() {
        ApiStoragePages.Page freezerPage = ApiStorage.getInstance().addPage("Vacuum Freezer Page", "ae2");
        ApiModelNode freezer = ApiModelNode.create("Vacuum Freezer", 375.0, 491520.0, ApiModelTypes.Voltage.UV);
        freezer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hyper_voidic_ingot"), "Hyper Voidic Ingot", 1.0, 1.0));
        freezer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 250, 1.0));
        freezerPage.getGraph().addNode(freezer);

        ApiModelNode juncF1 = ApiModelNode.createReroute(500, 100);
        juncF1.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hyper_voidic_ingot"), "Hyper Voidic Ingot", 1.0, 1.0));
        juncF1.setOutputPort(true);
        juncF1.setTargetBatchAmount(1.0);
        freezerPage.getGraph().addNode(juncF1);
        freezerPage.getGraph().addConnection(freezer.getId(), 0, juncF1.getId(), 0);

        ApiModelNode juncF2 = ApiModelNode.createReroute(500, 150);
        juncF2.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 250, 1.0));
        juncF2.setOutputPort(true);
        juncF2.setTargetBatchAmount(250.0);
        freezerPage.getGraph().addNode(juncF2);
        freezerPage.getGraph().addConnection(freezer.getId(), 1, juncF2.getId(), 0);

        IntegrationAe2.PatternId freezerPattern = IntegrationAe2.PatternId.ofKey("gtceu:hyper_voidic_ingot", "Hyper Voidic Ingot", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(freezerPattern, freezerPage);

        ApiStoragePages.Page heliumDedicatedPage = ApiStorage.getInstance().addPage("Helium Dedicated Page", "ae2");
        ApiModelNode distiller = ApiModelNode.create("Distillation Tower", 100.0, 100.0, ApiModelTypes.Voltage.HV);
        distiller.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 250, 1.0));
        heliumDedicatedPage.getGraph().addNode(distiller);

        ApiModelNode juncD = ApiModelNode.createReroute(500, 100);
        juncD.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:helium_3"), "Helium 3", 250, 1.0));
        juncD.setOutputPort(true);
        juncD.setTargetBatchAmount(250.0);
        heliumDedicatedPage.getGraph().addNode(juncD);
        heliumDedicatedPage.getGraph().addConnection(distiller.getId(), 0, juncD.getId(), 0);

        IntegrationAe2.PatternId heliumPattern = IntegrationAe2.PatternId.ofKey("gtceu:helium_3", "Helium 3", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(heliumPattern, heliumDedicatedPage);

        Map<IntegrationAe2.PatternId, Long> planCounts = new LinkedHashMap<>();
        planCounts.put(freezerPattern, 1L);
        planCounts.put(heliumPattern, 1000L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(planCounts, 0);

        Assertions.assertEquals(2, res.steps().size());
        Assertions.assertEquals(375L, res.totalDurationTicks());
        Assertions.assertEquals(18.75, res.totalDurationSeconds(), 0.01);
        Assertions.assertEquals("~18.8s", res.formattedEta());
    }

    @Test
    public void testMultiTierIntermediateIngredientCrafting() {
        ApiStoragePages.Page yellowPowderPage = ApiStorage.getInstance().addPage("Yellow Powder Page", "ae2");
        ApiModelNode mixer = ApiModelNode.create("Mixer", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        mixer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:yellow_powder"), "Yellow Powder", 1.0, 1.0));
        yellowPowderPage.getGraph().addNode(mixer);
        IntegrationAe2.PatternId yellowPattern = IntegrationAe2.PatternId.ofKey("gtceu:yellow_powder", "Yellow Powder", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(yellowPattern, yellowPowderPage);

        ApiStoragePages.Page hotIngotPage = ApiStorage.getInstance().addPage("Hot Ingot Page", "ae2");
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 40.0, 120.0, ApiModelTypes.Voltage.MV);
        ebf.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hot_ingot"), "Hot Ingot", 1.0, 1.0));
        hotIngotPage.getGraph().addNode(ebf);
        IntegrationAe2.PatternId hotIngotPattern = IntegrationAe2.PatternId.ofKey("gtceu:hot_ingot", "Hot Ingot", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(hotIngotPattern, hotIngotPage);

        ApiStoragePages.Page finalIngotPage = ApiStorage.getInstance().addPage("Final Ingot Page", "ae2");
        ApiModelNode assemblyNode = ApiModelNode.create("Precision Assembler", 94.0, 480.0, ApiModelTypes.Voltage.HV);
        ApiModelRecipe.Stack inYellow = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:yellow_powder"), "Yellow Powder", 25.0);
        ApiModelRecipe.Stack inHot = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hot_ingot"), "Hot Ingot", 1.0);
        assemblyNode.getInputs().add(inYellow);
        assemblyNode.getInputs().add(inHot);
        assemblyNode.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hyper_steel"), "Hyper Steel", 1.0, 1.0));
        finalIngotPage.getGraph().addNode(assemblyNode);

        ApiModelNode inJuncYellow = ApiModelNode.createReroute(60, 60);
        inJuncYellow.bindRerouteIngredient(inYellow);
        inJuncYellow.setOutputPort(false);
        finalIngotPage.getGraph().addNode(inJuncYellow);
        finalIngotPage.getGraph().addConnection(inJuncYellow.getId(), 0, assemblyNode.getId(), 0);

        ApiModelNode inJuncHot = ApiModelNode.createReroute(60, 120);
        inJuncHot.bindRerouteIngredient(inHot);
        inJuncHot.setOutputPort(false);
        finalIngotPage.getGraph().addNode(inJuncHot);
        finalIngotPage.getGraph().addConnection(inJuncHot.getId(), 0, assemblyNode.getId(), 1);

        ApiModelNode outJunc = ApiModelNode.createReroute(560, 60);
        outJunc.bindRerouteIngredient(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:hyper_steel"), "Hyper Steel", 1.0));
        outJunc.setOutputPort(true);
        outJunc.setTargetBatchAmount(1.0);
        finalIngotPage.getGraph().addNode(outJunc);
        finalIngotPage.getGraph().addConnection(assemblyNode.getId(), 0, outJunc.getId(), 0);

        IntegrationAe2.PatternId finalPattern = IntegrationAe2.PatternId.ofKey("gtceu:hyper_steel", "Hyper Steel", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(finalPattern, finalIngotPage);

        Map<IntegrationAe2.PatternId, Long> planCounts = new LinkedHashMap<>();
        planCounts.put(yellowPattern, 25L);
        planCounts.put(hotIngotPattern, 1L);
        planCounts.put(finalPattern, 1L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(planCounts, 0);

        Assertions.assertEquals(3, res.steps().size());
        Assertions.assertEquals(594L, res.totalDurationTicks());
        Assertions.assertEquals(29.7, res.totalDurationSeconds(), 0.01);
        Assertions.assertEquals("~29.7s", res.formattedEta());
    }

    @Test
    public void testMultipleDistinctRecipesOnSingleSharedMachinePage() {
        ApiStoragePages.Page maceratorPage = ApiStorage.getInstance().addPage("Macerator Page", "ae2");
        ApiModelNode macerator1 = ApiModelNode.create("Macerator", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        macerator1.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_dust"), "Iron Dust", 1.0, 1.0));
        maceratorPage.getGraph().addNode(macerator1);

        ApiModelNode macerator2 = ApiModelNode.create("Macerator", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        macerator2.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_dust"), "Copper Dust", 1.0, 1.0));
        maceratorPage.getGraph().addNode(macerator2);

        IntegrationAe2.PatternId patternIron = IntegrationAe2.PatternId.ofKey("gtceu:iron_dust", "Iron Dust", ItemStack.EMPTY);
        IntegrationAe2.PatternId patternCopper = IntegrationAe2.PatternId.ofKey("gtceu:copper_dust", "Copper Dust", ItemStack.EMPTY);
        IntegrationAe2.Patterns.getInstance().bind(patternIron, maceratorPage);

        Map<IntegrationAe2.PatternId, Long> planCounts = new LinkedHashMap<>();
        planCounts.put(patternIron, 10L);
        planCounts.put(patternCopper, 10L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(planCounts, 0);

        Assertions.assertEquals(1, res.steps().size());
        Assertions.assertEquals(400L, res.totalDurationTicks());
        Assertions.assertEquals(20.0, res.totalDurationSeconds(), 0.01);
        Assertions.assertEquals("~20.0s", res.formattedEta());
    }

    @Test
    public void testEtaDurationStringFormatting() {
        Assertions.assertEquals("< 1s", IntegrationAe2.PlanEvaluator.formatEtaDuration(0.04));
        Assertions.assertEquals("~12.5s", IntegrationAe2.PlanEvaluator.formatEtaDuration(12.5));
        Assertions.assertEquals("~2m 45s", IntegrationAe2.PlanEvaluator.formatEtaDuration(165.0));
        Assertions.assertEquals("~1h 15m 30s", IntegrationAe2.PlanEvaluator.formatEtaDuration(4530.0));
    }

    @Test
    public void testUnboundPatternPlanHasNoBottleneckPage() {
        IntegrationAe2.PatternId unboundPattern = IntegrationAe2.PatternId.ofKey("gtceu:fine_black_steel_wire", "Fine Black Steel Wire", ItemStack.EMPTY);
        Map<IntegrationAe2.PatternId, Long> planCounts = Map.of(unboundPattern, 104L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(planCounts, 0);

        Assertions.assertFalse(res.hasBottleneckPage());
        Assertions.assertEquals("", res.bottleneckPageId());
        Assertions.assertEquals("Fine Black Steel Wire", res.bottleneckName());
        Assertions.assertEquals(20L, res.totalDurationTicks());
        Assertions.assertEquals("~1.0s", res.formattedEta());
    }

    @Test
    public void testUnboundPageWithMatchingRecipeMustNotBeLinkedToPlan() {
        ApiStoragePages.Page page7 = ApiStorage.getInstance().addPage("Page 7");
        ApiModelNode macerator = ApiModelNode.create("Macerator", 200.0, 30.0, ApiModelTypes.Voltage.LV);
        macerator.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:crushed_copper_ore"), "Crushed Copper Ore", 1.0, 1.0));
        page7.getGraph().addNode(macerator);

        IntegrationAe2.PatternId pattern = IntegrationAe2.PatternId.ofKey("gtceu:crushed_copper_ore", "Crushed Copper Ore", ItemStack.EMPTY);
        Map<IntegrationAe2.PatternId, Long> planCounts = Map.of(pattern, 10L);

        IntegrationAe2.PlanResult res = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(planCounts, 0);

        Assertions.assertFalse(res.hasBottleneckPage());
        Assertions.assertEquals("", res.bottleneckPageId());
        Assertions.assertFalse(res.steps().isEmpty());
        Assertions.assertEquals("", res.steps().get(0).boundPageId());
        Assertions.assertEquals("Standard Crafting", res.steps().get(0).boundPageName());
    }
}
