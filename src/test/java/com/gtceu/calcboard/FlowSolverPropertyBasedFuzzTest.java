package com.gtceu.calcboard;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Property-Based Testing (Fuzzing) test suite for flow balance solvers.
 * Verifies arithmetic safety, mass conservation, finite termination, scalability, and deterministic reproducibility.
 */
class FlowSolverPropertyBasedFuzzTest {

    private static final double TOLERANCE = 1e-3;

    @Test
    @DisplayName("Invariant 1 & 3: ApiSolverLinear.MassBalance guarantees arithmetic safety and finite termination")
    void testMassBalanceSolverArithmeticSafetyAndFiniteTermination() {
        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> {
            for (long seed = 1000L; seed < 1400L; seed++) {
                ApiModelGraph graph = TestRandomGraphs.generateRandom(seed);
                ApiModelNode anchor = TestRandomGraphs.findFirstMachine(graph);
                if (anchor == null) continue;

                Map<String, Double> counts = ApiSolverLinear.MassBalance.solve(graph, anchor, 2.0);
                if (counts == null) continue;

                applyCountsToGraph(graph, counts);
                verifyAllArithmeticInvariants(graph, seed);
            }
        });
    }

    @Test
    @DisplayName("Invariant 1 & 3: ApiSolverLinear.TwoStage guarantees arithmetic safety in continuous & integer modes")
    void testTwoStageLinearFlowSolverArithmeticSafetyAndFiniteTermination() {
        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> {
            for (long seed = 2000L; seed < 2400L; seed++) {
                ApiModelGraph graph = TestRandomGraphs.generateRandom(seed);
                ApiModelNode anchor = TestRandomGraphs.findFirstMachine(graph);
                if (anchor == null) continue;

                verifyTwoStageSolverPass(graph, anchor, false, seed);
                verifyTwoStageSolverPass(graph, anchor, true, seed);
            }
        });
    }

    @Test
    @DisplayName("Invariant 1: End-to-end AutoRatio propagation and edge flow allocations maintain non-negative finite bounds")
    void testEndToEndAutoRatioAndFlowAllocationInvariants() {
        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> {
            for (long seed = 3000L; seed < 3150L; seed++) {
                ApiModelGraph graphContinuous = TestRandomGraphs.generateMixed(seed, 4 + (int) (seed % 15));
                ApiModelNode anchorContinuous = TestRandomGraphs.findFirstMachine(graphContinuous);
                if (anchorContinuous != null) {
                    ApiSolverBalance.Result arResult = ApiSolver.autoRatioFromAnchor(graphContinuous, anchorContinuous, false);
                    assertNotNull(arResult);
                    verifyAllArithmeticInvariants(graphContinuous, seed);
                }

                ApiModelGraph graphInteger = TestRandomGraphs.generateMixed(seed + 50000L, 4 + (int) (seed % 15));
                ApiModelNode anchorInteger = TestRandomGraphs.findFirstMachine(graphInteger);
                if (anchorInteger != null) {
                    ApiSolverBalance.Result arResultInt = ApiSolver.autoRatioFromAnchor(graphInteger, anchorInteger, true);
                    assertNotNull(arResultInt);
                    verifyAllArithmeticInvariants(graphInteger, seed + 50000L);
                    for (ApiModelNode n : graphInteger.getNodes()) {
                        if (!n.isReroute()) {
                            double c = n.getMachineCount();
                            assertEquals(Math.round(c), c, 1e-4, "Integer auto-ratio machine count must be integer. Seed: " + seed);
                        }
                    }
                }
            }
        });
    }

    @Test
    @DisplayName("Invariant 2: Mass conservation holds across internal connected materials in stoichiometric closed loops")
    void testMassConservationInClosedStoichiometricNetworks() {
        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> {
            for (long seed = 4000L; seed < 4200L; seed++) {
                int cycleLength = 2 + (int) (seed % 6);
                ApiModelGraph graph = TestRandomGraphs.generateStoichiometricCycle(seed, cycleLength);
                ApiModelNode anchor = TestRandomGraphs.findFirstMachine(graph);
                if (anchor == null) continue;

                Map<String, Double> mbCounts = ApiSolverLinear.MassBalance.solve(graph, anchor, 2.0);
                if (mbCounts != null) {
                    verifyMaterialConservation(graph, mbCounts, TOLERANCE, seed);
                }

                ApiSolverLinear.TwoStage.SolveResult linearResult = ApiSolverLinear.TwoStage.solve(graph, anchor, false);
                if (linearResult.successful() && !linearResult.underDetermined()) {
                    verifyMaterialConservation(graph, linearResult.machineCounts(), TOLERANCE, seed);
                }
            }
        });
    }

    @Test
    @DisplayName("Invariant 2: Junction nodes strictly conserve mass balance between inflow and outflow")
    void testJunctionMassConservation() {
        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> {
            for (long seed = 5000L; seed < 5200L; seed++) {
                ApiModelGraph graph = TestRandomGraphs.generateJunctionNetwork(seed, 6 + (int) (seed % 15));
                ApiModelNode anchor = TestRandomGraphs.findFirstMachine(graph);
                if (anchor == null) continue;

                ApiSolver.autoRatioFromAnchor(graph, anchor, false);
                Map<String, Double> effMap = ApiSolverLinear.Matrix.computeNodeEfficiencies(graph);

                verifyJunctionBalance(graph, effMap, TOLERANCE, seed);
            }
        });
    }

    @Test
    @DisplayName("Invariant 3: Pathological stress topologies terminate promptly without deadlocks or crashes")
    void testPathologicalLoopTopologiesSafetyAndConvergence() {
        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> {
            for (long seed = 6000L; seed < 6100L; seed++) {
                ApiModelGraph graph = TestRandomGraphs.generatePathological(seed, 4 + (int) (seed % 10));
                ApiModelNode anchor = TestRandomGraphs.findFirstMachine(graph);
                if (anchor == null) continue;

                assertDoesNotThrow(() -> {
                    ApiSolverLinear.MassBalance.solve(graph, anchor, 1.0);
                    ApiSolverLinear.TwoStage.solve(graph, anchor, false);
                    ApiSolver.autoRatioFromAnchor(graph, anchor, false);
                }, "Pathological topology must not crash. Seed: " + seed);
            }
        });
    }

    @Test
    @DisplayName("Reproducibility: Random graph generator and solvers produce identical deterministic outcomes")
    void testDeterministicSeedReproduction() {
        for (long seed = 7000L; seed < 7025L; seed++) {
            ApiModelGraph g1 = TestRandomGraphs.generateRandom(seed);
            ApiModelGraph g2 = TestRandomGraphs.generateRandom(seed);

            assertEquals(g1.getNodes().size(), g2.getNodes().size(), "Node counts must match for seed " + seed);
            assertEquals(g1.getConnections().size(), g2.getConnections().size(), "Edge counts must match for seed " + seed);

            ApiModelNode a1 = TestRandomGraphs.findFirstMachine(g1);
            ApiModelNode a2 = TestRandomGraphs.findFirstMachine(g2);

            if (a1 != null && a2 != null) {
                ApiSolverLinear.TwoStage.SolveResult r1 = ApiSolverLinear.TwoStage.solve(g1, a1, false);
                ApiSolverLinear.TwoStage.SolveResult r2 = ApiSolverLinear.TwoStage.solve(g2, a2, false);

                assertEquals(r1.successful(), r2.successful(), "Success flag must match for seed " + seed);
                assertEquals(r1.underDetermined(), r2.underDetermined(), "UnderDetermined flag must match for seed " + seed);
                assertEquals(r1.machineCounts().size(), r2.machineCounts().size(), "Solved count size must match for seed " + seed);

                for (Map.Entry<String, Double> entry : r1.machineCounts().entrySet()) {
                    Double v2 = r2.machineCounts().get(entry.getKey());
                    assertNotNull(v2, "Matching node must exist in run 2 for seed " + seed);
                    assertEquals(entry.getValue(), v2, 1e-9, "Machine count must be bit-exact for seed " + seed);
                }
            }
        }
    }

    @Test
    @DisplayName("Stress: 10+ interconnected junctions with simultaneous Fixed Drain and Fixed Rate satisfy invariants")
    void testComplexJunctionMeshWithMixedDrainAndSupplyInvariants() {
        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> {
            for (long seed = 8000L; seed < 8050L; seed++) {
                ApiModelGraph graph = TestRandomGraphs.generateJunctionMeshWithMixedDrainAndSupply(seed, 10 + (int) (seed % 8));
                ApiModelNode anchor = TestRandomGraphs.findFirstMachine(graph);
                if (anchor == null) continue;

                ApiSolverLinear.TwoStage.SolveResult linearResult = ApiSolverLinear.TwoStage.solve(graph, anchor, false);
                if (linearResult.successful() && !linearResult.underDetermined()) {
                    applyCountsToGraph(graph, linearResult.machineCounts());
                    verifyAllArithmeticInvariants(graph, seed);
                }

                ApiSolverBalance.Result arResult = ApiSolver.autoRatioFromAnchor(graph, anchor, false);
                assertNotNull(arResult);
                verifyAllArithmeticInvariants(graph, seed);
            }
        });
    }

    @Test
    @DisplayName("Performance & Scalability: Large-scale flow graphs (50 to 100 nodes) terminate rapidly without memory or iteration explosion")
    void testLargeScaleFlowGraphFuzzingPerformanceAndFiniteTermination() {
        assertTimeoutPreemptively(Duration.ofSeconds(15), () -> {
            for (long seed = 9000L; seed < 9015L; seed++) {
                int nodeCount = (seed % 2 == 0) ? 50 : 100;
                ApiModelGraph graph = TestRandomGraphs.generateLargeScale(seed, nodeCount);
                ApiModelNode anchor = graph.getNodes().get(0);

                ApiSolverBalance.Result result = ApiSolver.autoRatioFromAnchor(graph, anchor, false);
                assertNotNull(result);
                verifyAllArithmeticInvariants(graph, seed);
            }
        });
    }

    @Test
    @DisplayName("Robustness: Degenerate and boundary topologies terminate safely without uncaught exceptions")
    void testDegenerateAndBoundaryTopologies() {
        for (int type = 0; type < 5; type++) {
            ApiModelGraph graph = TestRandomGraphs.generateDegenerate(type, 9999L);
            ApiModelNode anchor = graph.getNodes().isEmpty() ? null : graph.getNodes().get(0);

            assertDoesNotThrow(() -> {
                ApiSolverLinear.MassBalance.solve(graph, anchor, 1.0);
                ApiSolverLinear.TwoStage.solve(graph, anchor, false);
                ApiSolver.autoRatioFromAnchor(graph, anchor, false);
            });
        }
    }

    private static void verifyTwoStageSolverPass(ApiModelGraph graph, ApiModelNode anchor, boolean integerCounts, long seed) {
        ApiSolverLinear.TwoStage.SolveResult result = ApiSolverLinear.TwoStage.solve(graph, anchor, integerCounts);
        if (!result.successful()) return;

        applyCountsToGraph(graph, result.machineCounts());
        verifyAllArithmeticInvariants(graph, seed);

        if (integerCounts) {
            for (Map.Entry<String, Double> entry : result.machineCounts().entrySet()) {
                double val = entry.getValue();
                assertEquals(Math.floor(val), val, 1e-6, "Machine count must be integer when requested. Seed: " + seed);
            }
        }
    }

    private static void applyCountsToGraph(ApiModelGraph graph, Map<String, Double> counts) {
        if (graph == null || counts == null) return;
        for (Map.Entry<String, Double> entry : counts.entrySet()) {
            ApiModelNode node = graph.findNodeById(entry.getKey());
            if (node != null) {
                node.setMachineCount(entry.getValue());
            }
        }
    }

    private static void verifyAllArithmeticInvariants(ApiModelGraph graph, long seed) {
        verifyGraphNodeCounts(graph, seed);
        Map<String, Double> effMap = verifyNodeEfficiencies(graph, seed);
        verifyEdgeAllocatedFlows(graph, effMap, seed);
        verifyPortFlowStatistics(graph, seed);
    }

    private static void verifyGraphNodeCounts(ApiModelGraph graph, long seed) {
        for (ApiModelNode node : graph.getNodes()) {
            double count = node.getMachineCount();
            assertFalse(Double.isNaN(count), "Node count must not be NaN. Seed: " + seed);
            assertFalse(Double.isInfinite(count), "Node count must not be Infinite. Seed: " + seed);
            assertTrue(count >= 0.0, "Node count must not be negative. Seed: " + seed);
        }
    }

    private static Map<String, Double> verifyNodeEfficiencies(ApiModelGraph graph, long seed) {
        Map<String, Double> effMap = ApiSolverLinear.Matrix.computeNodeEfficiencies(graph);
        for (Map.Entry<String, Double> entry : effMap.entrySet()) {
            double eff = entry.getValue();
            assertFalse(Double.isNaN(eff), "Efficiency must not be NaN. Seed: " + seed);
            assertFalse(Double.isInfinite(eff), "Efficiency must not be Infinite. Seed: " + seed);
            assertTrue(eff >= 0.0, "Efficiency must not be negative. Seed: " + seed);
        }
        return effMap;
    }

    private static void verifyEdgeAllocatedFlows(ApiModelGraph graph, Map<String, Double> effMap, long seed) {
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            double flow = ApiSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, effMap);
            assertFalse(Double.isNaN(flow), "Edge flow must not be NaN. Seed: " + seed);
            assertFalse(Double.isInfinite(flow), "Edge flow must not be Infinite. Seed: " + seed);
            assertTrue(flow >= -1e-9, "Edge flow must not be negative: " + flow + ". Seed: " + seed);
        }
    }

    private static void verifyPortFlowStatistics(ApiModelGraph graph, long seed) {
        for (ApiModelNode node : graph.getNodes()) {
            int inCount = node.isReroute() ? 1 : node.getInputs().size();
            for (int i = 0; i < inCount; i++) {
                ApiSolver.PortFlowStats stats = ApiSolver.getInputPortStats(graph, node, i);
                verifySinglePortStats(stats, "Input port " + i + " of node " + node.getId(), seed);
            }

            int outCount = node.isReroute() ? 1 : node.getOutputs().size();
            for (int o = 0; o < outCount; o++) {
                ApiSolver.PortFlowStats stats = ApiSolver.getOutputPortStats(graph, node, o);
                verifySinglePortStats(stats, "Output port " + o + " of node " + node.getId(), seed);
            }
        }
    }

    private static void verifySinglePortStats(ApiSolver.PortFlowStats stats, String label, long seed) {
        assertNotNull(stats, label + " stats must not be null. Seed: " + seed);
        assertFalse(Double.isNaN(stats.requiredOrProducedRate()), label + " required rate is NaN. Seed: " + seed);
        assertFalse(Double.isNaN(stats.connectedRate()), label + " connected rate is NaN. Seed: " + seed);
        assertFalse(Double.isNaN(stats.effectiveRate()), label + " effective rate is NaN. Seed: " + seed);
        assertTrue(stats.connectedRate() >= -1e-9, label + " connected rate is negative. Seed: " + seed);
        assertTrue(stats.effectiveRate() >= -1e-9, label + " effective rate is negative. Seed: " + seed);
    }

    private static void verifyMaterialConservation(ApiModelGraph graph, Map<String, Double> counts, double tolerance, long seed) {
        Map<String, Double> totalProd = new HashMap<>();
        Map<String, Double> totalCons = new HashMap<>();

        for (ApiModelNode node : graph.getNodes()) {
            if (node.isReroute()) continue;
            double count = counts.getOrDefault(node.getId(), node.getMachineCount());

            for (int o = 0; o < node.getOutputs().size(); o++) {
                ApiModelRecipe.Stack out = node.getOutputs().get(o);
                String key = out.getType() + ":" + out.getId();
                double rate = node.calculateSingleMachineOutputRate(out) * count;
                totalProd.merge(key, rate, Double::sum);
            }

            for (int i = 0; i < node.getInputs().size(); i++) {
                ApiModelRecipe.Stack in = node.getInputs().get(i);
                String key = in.getType() + ":" + in.getId();
                double rate = node.calculateSingleMachineInputRate(in) * count;
                totalCons.merge(key, rate, Double::sum);
            }
        }

        for (String key : totalProd.keySet()) {
            if (totalCons.containsKey(key)) {
                double p = totalProd.get(key);
                double c = totalCons.get(key);
                assertEquals(p, c, tolerance, "Mass conservation violated for " + key + " (prod=" + p + ", cons=" + c + "). Seed: " + seed);
            }
        }
    }

    private static void verifyJunctionBalance(ApiModelGraph graph, Map<String, Double> effMap, double tolerance, long seed) {
        for (ApiModelNode node : graph.getNodes()) {
            if (!node.isReroute()) continue;
            if (node.getSupplyMode() == ApiModelTypes.Supply.VOID_SINK || node.getSupplyMode() == ApiModelTypes.Supply.INFINITE) continue;

            double inflow = computeJunctionInflow(graph, node, effMap);
            double outflow = computeJunctionOutflow(graph, node, effMap);

            if (node.getSupplyMode() == ApiModelTypes.Supply.NONE) {
                assertTrue(outflow <= inflow + tolerance, "Pass-through outflow exceeds inflow on " + node.getId() + ". Seed: " + seed);
                if (inflow > 0.001 && outflow > 0.001) {
                    assertEquals(inflow, outflow, tolerance, "Pass-through junction balance violated on " + node.getId() + ". Seed: " + seed);
                }
            } else if (node.getSupplyMode() == ApiModelTypes.Supply.FIXED_RATE) {
                double supply = node.getExternalSupplyRate();
                assertTrue(outflow <= inflow + supply + tolerance, "External supply outflow exceeds inflow+supply on " + node.getId() + ". Seed: " + seed);
            } else if (node.getSupplyMode() == ApiModelTypes.Supply.FIXED_DRAIN) {
                double drain = node.getExternalDrainRate();
                assertTrue(outflow <= Math.max(0.0, inflow - drain) + tolerance,
                        "Fixed drain outflow exceeds available inflow minus drain on " + node.getId() + ". Seed: " + seed);
            }
        }
    }

    private static double computeJunctionInflow(ApiModelGraph graph, ApiModelNode junction, Map<String, Double> effMap) {
        double in = 0.0;
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(junction.getId())) {
                in += ApiSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, effMap);
            }
        }
        return in;
    }

    private static double computeJunctionOutflow(ApiModelGraph graph, ApiModelNode junction, Map<String, Double> effMap) {
        double out = 0.0;
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(junction.getId())) {
                out += ApiSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, effMap);
            }
        }
        return out;
    }
}
