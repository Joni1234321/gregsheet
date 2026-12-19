package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Pseudo-random hardware transition fuzzer verifying recipe spec immutability and round-trip reversibility.
 */
public class TestHardwareFuzzer {

    private static final int DEFAULT_MUTATION_STEPS = 500;
    private static final long DEFAULT_SEED = 0xDEAD_BEEF_0042L;

    public enum MutationAction {
        CHANGE_MACHINE,
        SET_TIER,
        ATTACH_ADDON,
        DETACH_ADDON,
        SET_PARALLEL,
        TOGGLE_OVERCLOCK
    }

    private static final List<ResourceLocation> SAMPLE_WORKSTATIONS = List.of(
            ResourceLocation.tryParse("gtceu:electric_blast_furnace"),
            ResourceLocation.tryParse("gtceu:mega_electric_blast_furnace"),
            ResourceLocation.tryParse("gtceu:chemical_reactor"),
            ResourceLocation.tryParse("gtceu:large_chemical_reactor"),
            ResourceLocation.tryParse("gtceu:assembler"),
            ResourceLocation.tryParse("gtceu:centrifuge")
    );

    private static final List<ApiModelTypes.Voltage> SAMPLE_TIERS = List.of(
            ApiModelTypes.Voltage.LV,
            ApiModelTypes.Voltage.MV,
            ApiModelTypes.Voltage.HV,
            ApiModelTypes.Voltage.EV,
            ApiModelTypes.Voltage.IV,
            ApiModelTypes.Voltage.LuV,
            ApiModelTypes.Voltage.ZPM,
            ApiModelTypes.Voltage.UV
    );

    private ApiStoragePages.Page page;
    private TestCanvasHarness harness;

    @BeforeEach
    void setUp() {
        ApiStorage.getInstance().resetToDefault();
        page = ApiStoragePages.Page.createDefault("HW Fuzzing Page");
        harness = new TestCanvasHarness(page);
    }

    @AfterEach
    void tearDown() {
        ApiStorage.getInstance().resetToDefault();
    }

    @Test
    void testNodeHardwareTransitionFuzzing() {
        ApiModelNode node = createBaselineNode("target-node");
        page.getGraph().addNode(node);
        harness.getContext().rebuildWidgets();

        runHardwareFuzzingSession("target-node", DEFAULT_SEED, DEFAULT_MUTATION_STEPS);
    }

    public void runHardwareFuzzingSession(String nodeId, long seed, int steps) {
        Random random = new Random(seed);
        List<String> mutationHistory = new ArrayList<>(steps);
        TestHardwareSnapshot baseline = harness.captureHardwareSnapshot(nodeId);
        ApiModelRecipe.Spec originalSpec = baseline.recipeSpec();

        try {
            for (int i = 0; i < steps; i++) {
                MutationAction action = MutationAction.values()[random.nextInt(MutationAction.values().length)];
                executeMutationAction(nodeId, action, random, mutationHistory);
                verifySixInvariants(nodeId, originalSpec);
            }

            revertToBaseline(nodeId, baseline);
            harness.assertReversible(nodeId, baseline);
            verifySixInvariants(nodeId, originalSpec);
        } catch (Throwable t) {
            String historyDump = String.join("\n", mutationHistory.subList(Math.max(0, mutationHistory.size() - 20), mutationHistory.size()));
            throw new AssertionError("TestHardwareFuzzer failed with seed " + seed + " at step " + mutationHistory.size() + "\nRecent Mutations:\n" + historyDump, t);
        }
    }

    private void verifySixInvariants(String nodeId, ApiModelRecipe.Spec originalSpec) {
        ApiModelNode node = harness.getNode(nodeId);
        Assertions.assertNotNull(node, "Node must exist");

        Assertions.assertTrue(node.getBaseEUt() > 0, "Base EU/t must be positive");
        Assertions.assertTrue(node.getOverclockResult().eut() > 0, "Overclock EU/t must be positive");
        if (node.isOperational()) {
            Assertions.assertTrue(node.getSingleMachineEUt() > 0, "Operational single machine EU/t must be positive");
            Assertions.assertTrue(node.getTotalEUt() > 0, "Operational total EU/t must be positive");
        } else {
            Assertions.assertEquals(0.0, node.getSingleMachineEUt(), 0.0001, "Non-operational single machine EU/t must be 0");
            Assertions.assertEquals(0.0, node.getTotalEUt(), 0.0001, "Non-operational total EU/t must be 0");
        }

        Assertions.assertTrue(node.getBaseDurationTicks() > 0, "Base duration ticks must be positive");
        Assertions.assertTrue(node.getEffectiveDurationSeconds() > 0, "Effective duration must be positive");

        Assertions.assertTrue(node.getParallel() >= 1, "Parallel must be at least 1");
        if (!node.isMultiblock()) {
            Assertions.assertEquals(1, node.getParallel(), "Singleblock parallel must be clamped to 1");
            Assertions.assertEquals(0, node.getCustomParallel(), "Singleblock custom parallel must be 0");
        }

        harness.assertSpecUnpolluted(nodeId, originalSpec);

        if (!node.isMultiblock()) {
            for (ApiCatalogAddon addon : node.getAddons()) {
                Assertions.assertNotEquals(ApiCatalogAddon.Category.COIL, addon.getCategory(), "Singleblock cannot have coil addon");
                Assertions.assertNotEquals(ApiCatalogAddon.Category.PARALLEL, addon.getCategory(), "Singleblock cannot have parallel addon");
            }
        }

        Assertions.assertEquals(originalSpec.baseInputs().size(), node.getInputs().size(), "Input port count mismatch");
        Assertions.assertEquals(originalSpec.baseOutputs().size(), node.getOutputs().size(), "Output port count mismatch");
    }

    private ApiModelNode createBaselineNode(String id) {
        ResourceLocation icon = SAMPLE_WORKSTATIONS.get(0);
        ApiModelNode node = ApiModelNode.create(icon, "Blast Furnace", 240.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setId(id);
        ApiModelNodeLogic.HardwareSync.reconcileForMachine(node, icon);
        node.setTargetTier(ApiModelTypes.Voltage.MV);
        node.getInputs().add(TestFixtures.item("minecraft:iron_ingot", "Iron Ingot", 2.0));
        node.getInputs().add(TestFixtures.item("minecraft:coal", "Coal", 1.0));
        node.getOutputs().add(TestFixtures.item("gtceu:steel_ingot", "Steel Ingot", 2.0));
        node.getOutputs().add(TestFixtures.item("gtceu:dark_ash_dust", "Dark Ash Dust", 1.0));
        return node;
    }

    private void executeMutationAction(String nodeId, MutationAction action, Random random, List<String> history) {
        ApiModelNode node = harness.getNode(nodeId);

        switch (action) {
            case CHANGE_MACHINE -> {
                ResourceLocation ws = SAMPLE_WORKSTATIONS.get(random.nextInt(SAMPLE_WORKSTATIONS.size()));
                harness.changeMachine(nodeId, ws);
                history.add("CHANGE_MACHINE(" + ws + ")");
            }
            case SET_TIER -> {
                ApiModelTypes.Voltage tier = SAMPLE_TIERS.get(random.nextInt(SAMPLE_TIERS.size()));
                harness.setVoltageTier(nodeId, tier);
                history.add("SET_TIER(" + tier + ")");
            }
            case ATTACH_ADDON -> {
                ApiCatalogAddon addon = createRandomAddon(random);
                harness.attachAddon(nodeId, addon);
                history.add("ATTACH_ADDON(" + addon.getId() + ")");
            }
            case DETACH_ADDON -> {
                if (!node.getAddons().isEmpty()) {
                    ApiCatalogAddon.Category cat = node.getAddons().get(random.nextInt(node.getAddons().size())).getCategory();
                    harness.detachAddon(nodeId, cat);
                    history.add("DETACH_ADDON(" + cat + ")");
                } else {
                    history.add("DETACH_ADDON_SKIPPED");
                }
            }
            case SET_PARALLEL -> {
                int par = 1 + random.nextInt(32);
                harness.setParallel(nodeId, par);
                history.add("SET_PARALLEL(" + par + ")");
            }
            case TOGGLE_OVERCLOCK -> {
                com.gtceu.calcboard.ApiModelTypes.Overclock mode = com.gtceu.calcboard.ApiModelTypes.Overclock.values()[random.nextInt(com.gtceu.calcboard.ApiModelTypes.Overclock.values().length)];
                node.setOverclockMode(mode);
                node.markOverclockDirty();
                history.add("SET_OVERCLOCK_MODE(" + mode + ")");
            }
        }
    }

    private ApiCatalogAddon createRandomAddon(Random random) {
        int type = random.nextInt(5);
        return switch (type) {
            case 0 -> TestFixtures.createParallelHatch("gtceu:par_" + random.nextInt(64), "Parallel Hatch", 2 + random.nextInt(8), random.nextBoolean());
            case 1 -> new ApiCatalogAddon("gtceu:booster_" + random.nextInt(10), "Throughput Booster", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "2x", null);
            case 2 -> new ApiCatalogAddon("gtceu:coil_" + random.nextInt(5), "Heating Coil", ApiCatalogAddon.Category.COIL, "1800K", null);
            case 3 -> new ApiCatalogAddon("gtceu:maint_" + random.nextInt(5), "Auto Maintenance", ApiCatalogAddon.Category.MAINTENANCE, "", null);
            default -> new ApiCatalogAddon("gtceu:custom_" + random.nextInt(5), "Custom Module", ApiCatalogAddon.Category.CUSTOM, "", null);
        };
    }

    private void revertToBaseline(String nodeId, TestHardwareSnapshot baseline) {
        ApiModelNode node = harness.getNode(nodeId);
        baseline.restoreTo(node);
        ApiModelNodeLogic.HardwareSync.clampParallel(node);
        harness.getContext().rebuildWidgets();
    }
}
