package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class LifecycleEventBusTest {

    @BeforeEach
    public void setUp() {
        MinecraftForge.EVENT_BUS.start();
        cleanupListeners();
    }

    @AfterEach
    public void tearDown() {
        cleanupListeners();
    }

    private void cleanupListeners() {
        ApiModelEvents.Node.clearListeners();
        ApiModelEvents.Graph.clearListeners();
        ApiModelEvents.AddonRegister.clearListeners();
    }

    @Test
    public void testRecipeNodeCreatedEvent() {
        AtomicInteger createdCount = new AtomicInteger(0);
        List<ApiModelNode> createdNodes = new ArrayList<>();

        MinecraftForge.EVENT_BUS.addListener((ApiModelEvents.Node.Created event) -> {
            createdCount.incrementAndGet();
            createdNodes.add(event.getNode());
        });

        ApiModelNode node = ApiModelNode.create("Electric Blast Furnace", 200.0, 128.0, ApiModelTypes.Voltage.MV);

        Assertions.assertEquals(1, createdCount.get());
        Assertions.assertFalse(createdNodes.isEmpty());
        Assertions.assertEquals(node, createdNodes.get(0));
    }

    @Test
    public void testRecipeNodePreAndPostCalculationEvents() {
        AtomicBoolean preFired = new AtomicBoolean(false);
        AtomicBoolean postFired = new AtomicBoolean(false);

        MinecraftForge.EVENT_BUS.addListener((ApiModelEvents.Node.PreCalculation event) -> {
            preFired.set(true);
        });

        MinecraftForge.EVENT_BUS.addListener((ApiModelEvents.Node.PostCalculation event) -> {
            postFired.set(true);
            for (Map.Entry<ApiModelRecipe.Stack, Double> entry : event.getOutputRates().entrySet()) {
                entry.setValue(entry.getValue() * 2.0);
            }
        });

        ApiModelNode node = ApiModelNode.create("Macerator", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        node.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));

        node.getOverclockResult();
        Assertions.assertTrue(preFired.get(), "PreCalculation event should fire on getOverclockResult");

        Map<ApiModelRecipe.Stack, Double> outputRates = node.calculateOutputRates();
        Assertions.assertTrue(postFired.get(), "PostCalculation event should fire on calculateOutputRates");

        ApiModelRecipe.Stack outStack = node.getOutputs().get(0);
        double standardNominalCps = node.getCyclesPerSecond();
        Assertions.assertEquals(standardNominalCps * 2.0, outputRates.get(outStack), 0.001);
    }

    @Test
    public void testFlowGraphSolverLifecycleEvents() {
        AtomicInteger preSolveCount = new AtomicInteger(0);
        AtomicInteger postSolveCount = new AtomicInteger(0);

        MinecraftForge.EVENT_BUS.addListener((ApiModelEvents.Graph.PreSolve event) -> {
            preSolveCount.incrementAndGet();
        });

        MinecraftForge.EVENT_BUS.addListener((ApiModelEvents.Graph.PostSolve event) -> {
            postSolveCount.incrementAndGet();
        });

        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode producer = ApiModelNode.create("Producer", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        producer.getOutputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        ApiModelNode consumer = ApiModelNode.create("Consumer", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        consumer.getInputs().add(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));

        graph.addNode(producer);
        graph.addNode(consumer);
        graph.addConnection(producer.getId(), 0, consumer.getId(), 0);

        ApiSolver.autoRatioFromAnchor(graph, consumer, false);

        Assertions.assertEquals(1, preSolveCount.get(), "PreSolve event must fire once");
        Assertions.assertEquals(1, postSolveCount.get(), "PostSolve event must fire once");
    }

    @Test
    public void testMachineAddonRegisterEventInjection() {
        ApiCatalogAddon customAugment = new ApiCatalogAddon(
            "custom:star_booster",
            "Star Booster [8x Par, 2x Speed]",
            ApiCatalogAddon.Category.CUSTOM,
            "Custom Star Technology Overclock Augment",
            ResourceLocation.tryParse("minecraft:nether_star")
        );
        customAugment.setParallelMultiplier(8);
        customAugment.setDurationMultiplier(0.5);

        MinecraftForge.EVENT_BUS.addListener((ApiModelEvents.AddonRegister event) -> {
            event.register(customAugment);
        });

        List<ApiCatalogAddon> allTraits = ApiCatalogCrawler.getBuiltinTraits();

        boolean containsCustom = allTraits.stream().anyMatch(a -> "custom:star_booster".equals(a.getId()));
        Assertions.assertTrue(containsCustom, "Custom addon injected via ApiModelEvents.AddonRegister must be in getBuiltinTraits()");
    }
}

