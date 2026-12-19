package com.gtceu.calcboard;

import java.util.*;

/**
 * Aggregates flow balance summaries, total energy/power deltas,
 * byproduct separations, and calculates individual port flow statistics.
 */
public final class CoreSolverSummary {

    private CoreSolverSummary() {}

    public static CoreSolver.PortFlowStats getInputPortStats(CoreModelGraph graph, CoreModelNode node, int inputIndex) {
        if (graph == null || node == null || inputIndex < 0) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        if (!node.isReroute() && inputIndex >= node.getInputs().size()) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        if (node.isReroute() && inputIndex != 0) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        double nominalReq = node.isReroute()
                ? (CoreSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, node, 0, null) + (node.isFixedDrain() ? node.getExternalDrainRate() : 0.0))
                : node.getInputSlotRate(inputIndex, false);
        double effectiveReq = node.isReroute()
                ? (CoreSolverLinear.Matrix.calculateTotalConnectedPortEffectiveDemand(graph, node, 0) + (node.isFixedDrain() ? node.getExternalDrainRate() : 0.0))
                : node.getInputSlotRate(inputIndex, true);

        double totalSupplied = 0.0;
        int count = 0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(node.getId()) && edge.inputIndex() == inputIndex) {
                CoreModelNode p = graph.findNodeById(edge.fromNodeId());
                if (p != null && (p.isReroute() || edge.outputIndex() < p.getOutputs().size())) {
                    totalSupplied += CoreSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, null);
                    count++;
                }
            }
        }

        if (node.isReroute() && inputIndex == 0) {
            if (node.isInfiniteSupply()) {
                totalSupplied = Double.POSITIVE_INFINITY;
                count = Math.max(1, count);
            } else if (node.isExternalSupply() && node.getExternalSupplyRate() > 0.0) {
                totalSupplied += node.getExternalSupplyRate();
                count = Math.max(1, count);
            } else if (node.isLinkedJunction() && node.getAllocatedInputRate() > 0.0) {
                totalSupplied += node.getAllocatedInputRate();
                count = Math.max(1, count);
            }
        }

        boolean isConnected = count > 0;
        double effectiveRate = Math.min(effectiveReq, totalSupplied);
        boolean isUpstreamThrottled = isConnected && (effectiveReq < nominalReq - 0.001) && (totalSupplied > effectiveReq + 0.001);

        CoreSolverEfficiency.PrecomputedDampedLoopMeta dampedMeta = (!node.isReroute())
                ? CoreSolverEfficiency.findDampedLoopMeta(graph, node, inputIndex)
                : null;
        boolean isSteadyStateRecirculating = false;
        boolean isUnfedDampedLoop = false;
        double externalSupplyRate = 0.0;
        double loopSupplyRate = 0.0;
        double recirculationRatio = 0.0;

        if (dampedMeta != null && isConnected) {
            double sExt = dampedMeta.computeExternalSupply(graph, null, null);
            if (sExt <= 0.0001) {
                isUnfedDampedLoop = true;
                recirculationRatio = dampedMeta.recirculationRatio();
            } else {
                double sSteady = dampedMeta.recirculationRatio() < 1.0 - 1e-4
                        ? sExt / (1.0 - dampedMeta.recirculationRatio())
                        : sExt;
                double steadyReq = dampedMeta.nominalDemand() > 0 ? sSteady * (nominalReq / dampedMeta.nominalDemand()) : sSteady;
                boolean fulfillsSteady = totalSupplied >= steadyReq * 0.999 - 1e-4;
                boolean belowNominal = totalSupplied < nominalReq - 0.001;

                double extSupply = calculateExternalSupplyToPort(graph, node.getId(), inputIndex, dampedMeta.scc());
                double loopSupply = Math.max(0.0, totalSupplied - extSupply);

                if (fulfillsSteady && belowNominal && loopSupply > 0.0001) {
                    isSteadyStateRecirculating = true;
                    recirculationRatio = dampedMeta.recirculationRatio();
                    externalSupplyRate = extSupply;
                    loopSupplyRate = loopSupply;
                }
            }
        }

        return new CoreSolver.PortFlowStats(
                nominalReq,
                totalSupplied,
                count,
                isConnected,
                effectiveRate,
                isUpstreamThrottled,
                isSteadyStateRecirculating,
                externalSupplyRate,
                loopSupplyRate,
                recirculationRatio,
                isUnfedDampedLoop
        );
    }

    private static double calculateExternalSupplyToPort(CoreModelGraph graph, String nodeId, int inputIndex, Set<String> scc) {
        double extSupply = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(nodeId) || edge.inputIndex() != inputIndex) continue;
            CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
            if (producer == null) continue;

            if (!scc.contains(producer.getId())) {
                extSupply += CoreSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, null);
            } else if (producer.isReroute()) {
                double edgeFlow = CoreSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, null);
                double extFraction = computeJunctionExternalFraction(graph, producer, scc);
                extSupply += edgeFlow * extFraction;
            }
        }
        return extSupply;
    }

    private static double computeJunctionExternalFraction(CoreModelGraph graph, CoreModelNode junction, Set<String> scc) {
        double totalIn = 0.0;
        double extIn = 0.0;
        for (CoreModelGraph.ConnectionEdge inEdge : graph.getConnections()) {
            if (!inEdge.toNodeId().equals(junction.getId()) || inEdge.inputIndex() != 0) continue;
            double flow = CoreSolverLinear.Matrix.getEdgeAllocatedFlow(graph, inEdge, null);
            totalIn += flow;
            if (!scc.contains(inEdge.fromNodeId())) {
                extIn += flow;
            }
        }
        return totalIn > 1e-5 ? Math.min(1.0, extIn / totalIn) : 0.0;
    }

    public static CoreSolver.PortFlowStats getOutputPortStats(CoreModelGraph graph, CoreModelNode node, int outputIndex) {
        if (graph == null || node == null || outputIndex < 0) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        if (!node.isReroute() && outputIndex >= node.getOutputs().size()) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        if (node.isReroute() && outputIndex != 0) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        double produced = CoreSolverLinear.Matrix.getEffectiveProducerOutputRate(graph, node, outputIndex, null);

        double totalDemanded = 0.0;
        int count = 0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.fromNodeId().equals(node.getId()) || edge.outputIndex() != outputIndex) {
                continue;
            }
            CoreModelNode c = graph.findNodeById(edge.toNodeId());
            if (c == null || c.isVoidSink()) {
                continue;
            }
            totalDemanded += resolveConnectedDemand(graph, edge, c, produced);
            count++;
        }
        return new CoreSolver.PortFlowStats(produced, totalDemanded, count, count > 0);
    }

    private static double resolveConnectedDemand(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, CoreModelNode consumer, double producedRate) {
        if (edge.hasFixedLimit()) {
            return edge.fixedFlowLimit();
        }
        if (consumer.isReroute()) {
            double drain = (consumer.isFixedDrain() ? consumer.getExternalDrainRate() : 0.0)
                    + (consumer.getAllocatedExportRate() > 0.0 ? consumer.getAllocatedExportRate() : 0.0);
            double totalDemand = drain + CoreSolverLinear.Matrix.calculateTotalConnectedPortEffectiveDemand(graph, consumer, 0);
            double totalProducerSupply = calculateTotalSupplyToInputSlot(graph, consumer.getId(), edge.inputIndex());
            if (totalProducerSupply > 0.0001) {
                return totalDemand * (producedRate / totalProducerSupply);
            }
            return totalDemand;
        }
        if (edge.inputIndex() >= consumer.getInputs().size()) {
            return 0.0;
        }
        double cReq = consumer.getInputSlotRate(edge.inputIndex(), true);
        double totalProducerSupply = calculateTotalSupplyToInputSlot(graph, consumer.getId(), edge.inputIndex());
        if (totalProducerSupply > 0.0001) {
            return cReq * (producedRate / totalProducerSupply);
        }
        return cReq;
    }

    private static double calculateTotalSupplyToInputSlot(CoreModelGraph graph, String consumerId, int inputIndex) {
        double supply = 0.0;
        for (CoreModelGraph.ConnectionEdge inEdge : graph.getConnections()) {
            if (inEdge.toNodeId().equals(consumerId) && inEdge.inputIndex() == inputIndex) {
                CoreModelNode p = graph.findNodeById(inEdge.fromNodeId());
                if (p != null && (p.isReroute() || inEdge.outputIndex() < p.getOutputs().size())) {
                    supply += CoreSolverLinear.Matrix.getEffectiveProducerOutputRate(graph, p, inEdge.outputIndex(), null);
                }
            }
        }
        return supply;
    }

    /**
     * Solves the overall graph and computes total EU/t, raw ingredients, net outputs, and byproducts.
     */
    public static Balance computeSummary(CoreModelGraph graph) {
        return computeSummary(graph, true);
    }

    /**
     * Computes the balance summary using existing node efficiencies and port states without re-evaluating efficiencies.
     * Prevents bottleneck collapse for isolated subgraphs.
     */
    private static final int MAX_MODULE_DEPTH = 16;

    public static Balance computeSummaryPreservingEfficiencies(CoreModelGraph graph) {
        return computeSummary(graph, false);
    }

    public static Balance computeSubsetSummary(CoreModelGraph graph, Set<String> nodeIds) {
        if (graph == null || nodeIds == null || nodeIds.isEmpty()) {
            return graph != null ? computeSummaryPreservingEfficiencies(graph) : emptySummary();
        }
        if (nodeIds.size() == graph.getNodes().size()) {
            return computeSummaryPreservingEfficiencies(graph);
        }

        List<CoreModelNode> selectedNodes = new ArrayList<>();
        for (CoreModelNode n : graph.getNodes()) {
            if (nodeIds.contains(n.getId())) {
                selectedNodes.add(n);
            }
        }
        if (selectedNodes.isEmpty()) {
            return computeSummaryPreservingEfficiencies(graph);
        }

        CoreModelGraph subGraph = new CoreModelGraph();
        for (CoreModelNode n : selectedNodes) {
            subGraph.addNode(n);
        }
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (nodeIds.contains(edge.fromNodeId()) && nodeIds.contains(edge.toNodeId())) {
                subGraph.addConnection(edge);
            }
        }
        for (CoreModelBox frame : graph.getFrames()) {
            if (frame != null && frame.isSharedMachineFrame()) {
                subGraph.addFrame(frame);
            }
        }

        return computeSummaryPreservingEfficiencies(subGraph);
    }

    private static Balance emptySummary() {
        return new Balance(0, CoreModelTypes.Voltage.ULV, 0, Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap());
    }

    public static Balance computeSummary(CoreModelGraph graph, boolean recomputeEfficiencies) {
        Balance summary = computeSummaryInternal(graph, recomputeEfficiencies, 0, Collections.newSetFromMap(new IdentityHashMap<>()));
        if (graph != null) {
            if (recomputeEfficiencies) {
                graph.setCachedSummary(summary);
            }
            graph.captureSnapshot();
        }
        return summary;
    }

    private static Balance computeSummaryInternal(
            CoreModelGraph graph,
            boolean recomputeEfficiencies,
            int depth,
            Set<CoreModelGraph> visitedGraphs
    ) {
        if (graph == null || depth > MAX_MODULE_DEPTH || !visitedGraphs.add(graph)) {
            return new Balance(0, CoreModelTypes.Voltage.ULV, 0, Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap());
        }

        if (recomputeEfficiencies) {
            CoreSolverLinear.Matrix.computeNodeEfficiencies(graph);
            graph.invalidatePortStatsCache();
        }

        PowerAccumulator power = new PowerAccumulator();
        FusionAccumulator fusion = new FusionAccumulator();
        int[] totalMachineCountHolder = new int[1];
        Map<String, Integer> machineBreakdown = new LinkedHashMap<>();

        Set<String> sharedMachineNodeIds = new HashSet<>();
        aggregateSharedMachineFrames(graph, sharedMachineNodeIds, machineBreakdown, totalMachineCountHolder);

        Map<CoreModelRecipe.Stack, Double> totalProduction = new HashMap<>();
        Map<CoreModelRecipe.Stack, Double> totalConsumption = new HashMap<>();
        Map<CoreModelRecipe.Stack, Double> totalVoided = new HashMap<>();

        for (CoreModelNode node : graph.getNodes()) {
            if (node.isReroute()) {
                aggregateRerouteNode(graph, node, totalProduction, totalConsumption, totalVoided);
                continue;
            }
            if (node.isBoundaryPin()) {
                continue;
            }
            boolean isCompoundSlave = node.isCompoundNode() && !node.isCompoundMaster();
            boolean isSharedMachine = sharedMachineNodeIds.contains(node.getId());

            if (!isCompoundSlave) {
                aggregateMachineBreakdown(node, isSharedMachine, depth, visitedGraphs, machineBreakdown, totalMachineCountHolder, power, fusion);
                fusion.addNodeFusion(node);
                power.addNodePower(node);
            }

            Map<CoreModelRecipe.Stack, Double> outRates = node.calculateEffectiveOutputRates(false);
            for (Map.Entry<CoreModelRecipe.Stack, Double> entry : outRates.entrySet()) {
                mergeRate(totalProduction, entry.getKey(), entry.getValue());
            }

            aggregateVoidOutputs(graph, node, totalVoided);

            Map<CoreModelRecipe.Stack, Double> inRates = node.calculateEffectiveInputRates(false);
            for (Map.Entry<CoreModelRecipe.Stack, Double> entry : inRates.entrySet()) {
                mergeRate(totalConsumption, entry.getKey(), entry.getValue());
            }
        }

        int totalMachineCount = totalMachineCountHolder[0];
        double totalConsumedEUt = power.consumedEUt;
        double totalGeneratedEUt = power.generatedEUt;
        double totalConsumedSU = power.consumedSU;
        double totalGeneratedSU = power.generatedSU;
        double totalConsumedFE = power.consumedFE;
        double totalGeneratedFE = power.generatedFE;
        CoreModelTypes.Voltage highestTier = power.highestTier;
        long totalFusionStartupEU = fusion.totalFusionStartupEU;
        Map<Integer, Integer> fusionTierCounts = fusion.fusionTierCounts;
        Map<Integer, Long> fusionTierStartupEU = fusion.fusionTierStartupEU;

        Map<CoreModelRecipe.Stack, Double> rawInputs = new LinkedHashMap<>();
        Map<CoreModelRecipe.Stack, Double> netOutputs = new LinkedHashMap<>();
        Map<CoreModelRecipe.Stack, Double> balanced = new LinkedHashMap<>();
        Map<CoreModelRecipe.Stack, Double> voidedOutputs = new LinkedHashMap<>();

        Set<CoreModelRecipe.Stack> uniqueStacks = new LinkedHashSet<>();
        uniqueStacks.addAll(totalProduction.keySet());
        uniqueStacks.addAll(totalConsumption.keySet());
        uniqueStacks.addAll(totalVoided.keySet());

        for (CoreModelRecipe.Stack stack : uniqueStacks) {
            double produced = findRate(totalProduction, stack);
            double consumed = findRate(totalConsumption, stack);
            double voided = findRate(totalVoided, stack);
            double netSurplus = produced - consumed;
            double effectiveVoided = Math.min(Math.max(0.0, netSurplus), voided);

            if (effectiveVoided > 0.0001) {
                voidedOutputs.put(stack, effectiveVoided);
            }

            double delta = netSurplus - effectiveVoided;

            if (Math.abs(delta) < 0.0001) {
                balanced.put(stack, produced);
            } else if (delta > 0) {
                netOutputs.put(stack, delta);
            } else {
                rawInputs.put(stack, -delta);
            }
        }

        double netEUt = totalConsumedEUt - totalGeneratedEUt;
        double netPeakEUt = power.peakConsumedEUt - power.peakGeneratedEUt;
        double netSU = totalGeneratedSU - totalConsumedSU;
        double netFE = totalGeneratedFE - totalConsumedFE;

        graph.captureSnapshot();
        return new Balance(netEUt, netSU, netFE, highestTier, totalMachineCount, machineBreakdown, rawInputs, netOutputs, balanced, totalProduction, totalConsumption, voidedOutputs, totalFusionStartupEU, fusionTierCounts, fusionTierStartupEU, netPeakEUt);
    }

    private static void mergeRate(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack stack, double rate) {
        if (stack == null) return;
        map.merge(stack, rate, Double::sum);
    }

    private static double findRate(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack stack) {
        return stack != null ? map.getOrDefault(stack, 0.0) : 0.0;
    }

    private static void aggregateSharedMachineFrames(CoreModelGraph graph, Set<String> sharedMachineNodeIds, Map<String, Integer> machineBreakdown, int[] totalMachineCountHolder) {
        for (CoreModelBox frame : graph.getFrames()) {
            aggregateSingleSharedMachineFrame(frame, graph, sharedMachineNodeIds, machineBreakdown, totalMachineCountHolder);
        }
    }

    private static void aggregateSingleSharedMachineFrame(CoreModelBox frame, CoreModelGraph graph, Set<String> sharedMachineNodeIds, Map<String, Integer> machineBreakdown, int[] totalMachineCountHolder) {
        if (frame == null || !frame.isSharedMachineFrame()) return;
        List<CoreModelNode> enclosed = frame.getEnclosedNodes(graph);
        if (enclosed.isEmpty()) return;

        for (CoreModelNode n : enclosed) {
            if (n != null && !n.isReroute()) {
                sharedMachineNodeIds.add(n.getId());
            }
        }
        int sharedCount = frame.computeRequiredMachines(graph);
        totalMachineCountHolder[0] += sharedCount;
        String machineKey = frame.getSharedMachineName(graph);
        if (machineKey == null || machineKey.isBlank()) {
            machineKey = frame.getTitle();
        }
        machineBreakdown.put(machineKey, machineBreakdown.getOrDefault(machineKey, 0) + sharedCount);
    }

    private static void aggregateMachineBreakdown(
            CoreModelNode node,
            boolean isSharedMachine,
            int depth,
            Set<CoreModelGraph> visitedGraphs,
            Map<String, Integer> machineBreakdown,
            int[] totalMachineCountHolder,
            PowerAccumulator power,
            FusionAccumulator fusion
    ) {
        if (isSharedMachine) return;
        if (node.isModule()) {
            aggregateModuleNode(node, depth, visitedGraphs, machineBreakdown, totalMachineCountHolder, power, fusion);
            return;
        }
        int nodeMachines = (int) Math.max(1, Math.ceil(node.getMachineCount() - 0.00001));
        totalMachineCountHolder[0] += nodeMachines;
        String machineKey = node.getMachineDisplayName();
        machineBreakdown.put(machineKey, machineBreakdown.getOrDefault(machineKey, 0) + nodeMachines);
    }

    private static void aggregateModuleNode(
            CoreModelNode node,
            int depth,
            Set<CoreModelGraph> visitedGraphs,
            Map<String, Integer> machineBreakdown,
            int[] totalMachineCountHolder,
            PowerAccumulator power,
            FusionAccumulator fusion
    ) {
        int moduleCount = (int) Math.max(1, Math.ceil(node.getMachineCount() - 0.00001));
        if (node.getSubGraph() != null) {
            aggregateSubGraphModule(node.getSubGraph(), moduleCount, depth, visitedGraphs, machineBreakdown, totalMachineCountHolder, power, fusion);
            return;
        }
        int subMachines = Math.max(1, node.getContainedMachineCount()) * moduleCount;
        totalMachineCountHolder[0] += subMachines;
        String machineKey = node.getMachineDisplayName();
        machineBreakdown.put(machineKey, machineBreakdown.getOrDefault(machineKey, 0) + subMachines);
    }

    private static void aggregateSubGraphModule(
            CoreModelGraph subGraph,
            int moduleCount,
            int depth,
            Set<CoreModelGraph> visitedGraphs,
            Map<String, Integer> machineBreakdown,
            int[] totalMachineCountHolder,
            PowerAccumulator power,
            FusionAccumulator fusion
    ) {
        Balance subSummary = computeSummaryInternal(subGraph, false, depth + 1, visitedGraphs);
        int subMachines = subSummary.totalMachineCount() * moduleCount;
        totalMachineCountHolder[0] += subMachines;
        for (Map.Entry<String, Integer> entry : subSummary.machineBreakdown().entrySet()) {
            machineBreakdown.put(entry.getKey(), machineBreakdown.getOrDefault(entry.getKey(), 0) + entry.getValue() * moduleCount);
        }
        power.addSubSummaryPower(subSummary, moduleCount);
        fusion.mergeSubSummaryFusion(subSummary, moduleCount);
    }

    private static void aggregateVoidOutputs(CoreModelGraph graph, CoreModelNode node, Map<CoreModelRecipe.Stack, Double> totalVoided) {
        for (int i = 0; i < node.getOutputs().size(); i++) {
            if (!node.isOutputPortVoided(i)) continue;
            double portVoidRate = calculatePortVoidRate(graph, node, i);
            if (portVoidRate > 0.0001) {
                mergeRate(totalVoided, node.getOutputs().get(i), portVoidRate);
            }
        }
    }

    private static double calculatePortVoidRate(CoreModelGraph graph, CoreModelNode node, int portIndex) {
        CoreModelRecipe.Stack out = node.getOutputs().get(portIndex);
        double singleRate = node.calculateSingleMachineOutputRate(out);
        double totalPortOut = singleRate * node.getMachineCount() * node.getEfficiency();
        double connectedDemand = 0.0;
        for (CoreModelGraph.ConnectionEdge outEdge : graph.getConnections()) {
            if (!outEdge.fromNodeId().equals(node.getId()) || outEdge.outputIndex() != portIndex) {
                continue;
            }
            CoreModelNode c = graph.findNodeById(outEdge.toNodeId());
            if (c != null && !c.isVoidSink()) {
                connectedDemand += CoreSolverLinear.Matrix.getConnectedConsumerDemand(graph, c, outEdge.inputIndex());
            }
        }
        return Math.max(0.0, totalPortOut - connectedDemand);
    }

    private static final class PowerAccumulator {
        double consumedEUt;
        double generatedEUt;
        double peakConsumedEUt;
        double peakGeneratedEUt;
        double consumedSU;
        double generatedSU;
        double consumedFE;
        double generatedFE;
        CoreModelTypes.Voltage highestTier = CoreModelTypes.Voltage.ULV;

        void addSubSummaryPower(Balance subSummary, int moduleCount) {
            consumedSU += subSummary.totalSU() < 0 ? -subSummary.totalSU() * moduleCount : 0;
            generatedSU += subSummary.totalSU() > 0 ? subSummary.totalSU() * moduleCount : 0;
            consumedFE += subSummary.totalFE() < 0 ? -subSummary.totalFE() * moduleCount : 0;
            generatedFE += subSummary.totalFE() > 0 ? subSummary.totalFE() * moduleCount : 0;
            if (subSummary.highestVoltageTier() != null && subSummary.highestVoltageTier().ordinal() > highestTier.ordinal()) {
                highestTier = subSummary.highestVoltageTier();
            }
        }

        void addNodePower(CoreModelNode node) {
            double effectivePower = node.getEffectiveTotalEUt();
            double nominalPower = node.getTotalEUt();
            CoreModelTypes.Energy eType = node.getEnergyType();
            if (eType == CoreModelTypes.Energy.KINETIC_SU) {
                accumulateKineticPower(node, effectivePower);
            } else if (eType == CoreModelTypes.Energy.ELECTRIC_FE) {
                accumulateFePower(node, effectivePower, nominalPower);
            } else if (eType == CoreModelTypes.Energy.ELECTRIC_EU) {
                accumulateEuPower(node, effectivePower, nominalPower);
            }
        }

        private void accumulateKineticPower(CoreModelNode node, double rawPower) {
            if (node.isGenerator()) {
                generatedSU += rawPower;
            } else {
                consumedSU += rawPower;
            }
        }

        private void accumulateFePower(CoreModelNode node, double effectivePower, double nominalPower) {
            if (node.isGenerator()) {
                generatedFE += effectivePower;
                generatedEUt += effectivePower / 4.0;
                peakGeneratedEUt += nominalPower / 4.0;
            } else {
                consumedFE += effectivePower;
                consumedEUt += effectivePower / 4.0;
                peakConsumedEUt += nominalPower / 4.0;
            }
        }

        private void accumulateEuPower(CoreModelNode node, double effectivePower, double nominalPower) {
            if (node.isGenerator()) {
                generatedEUt += effectivePower;
                peakGeneratedEUt += nominalPower;
            } else {
                consumedEUt += effectivePower;
                peakConsumedEUt += nominalPower;
            }
            if (node.getTargetTier().ordinal() > highestTier.ordinal()) {
                highestTier = node.getTargetTier();
            }
        }
    }

    private static final class FusionAccumulator {
        long totalFusionStartupEU = 0L;
        final Map<Integer, Integer> fusionTierCounts = new LinkedHashMap<>();
        final Map<Integer, Long> fusionTierStartupEU = new LinkedHashMap<>();

        void mergeSubSummaryFusion(Balance subSummary, int moduleCount) {
            if (subSummary.totalFusionStartupEU() <= 0) return;
            totalFusionStartupEU += subSummary.totalFusionStartupEU() * moduleCount;
            for (Map.Entry<Integer, Integer> entry : subSummary.fusionTierCounts().entrySet()) {
                fusionTierCounts.put(entry.getKey(), fusionTierCounts.getOrDefault(entry.getKey(), 0) + entry.getValue() * moduleCount);
            }
            for (Map.Entry<Integer, Long> entry : subSummary.fusionTierStartupEU().entrySet()) {
                fusionTierStartupEU.put(entry.getKey(), fusionTierStartupEU.getOrDefault(entry.getKey(), 0L) + entry.getValue() * moduleCount);
            }
        }

        void addNodeFusion(CoreModelNode node) {
            if (node.getEuToStart() <= 0 || !node.isFusion()) return;
            int fTier = node.getFusionTier();
            long startEU = node.getEuToStart();
            int nodeMachines = (int) Math.max(1, Math.ceil(node.getMachineCount() - 0.00001));
            long totalNodeStartEU = startEU * nodeMachines;
            totalFusionStartupEU += totalNodeStartEU;
            fusionTierCounts.put(fTier, fusionTierCounts.getOrDefault(fTier, 0) + nodeMachines);
            fusionTierStartupEU.put(fTier, fusionTierStartupEU.getOrDefault(fTier, 0L) + totalNodeStartEU);
        }
    }

    public static CoreSolver.PortFlowStats getBatchInputPortStats(CoreModelGraph graph, CoreModelNode node, int inputIndex) {
        if (graph == null || node == null || inputIndex < 0) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        if (!node.isReroute() && inputIndex >= node.getInputs().size()) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        if (node.isReroute() && inputIndex != 0) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        double reqBatch = node.isOperational() ? getEffectiveConsumerBatchAmount(graph, node, inputIndex, new HashSet<>()) : 0.0;
        double totalSupplied = 0.0;
        int count = 0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(node.getId()) && edge.inputIndex() == inputIndex) {
                CoreModelNode p = graph.findNodeById(edge.fromNodeId());
                if (p != null) {
                    totalSupplied += resolveAllocatedBatchSupply(graph, edge, p, reqBatch);
                    count++;
                }
            }
        }
        return new CoreSolver.PortFlowStats(reqBatch, totalSupplied, count, count > 0, reqBatch, false);
    }

    public static CoreSolver.PortFlowStats getBatchOutputPortStats(CoreModelGraph graph, CoreModelNode node, int outputIndex) {
        if (graph == null || node == null || outputIndex < 0) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        if (!node.isReroute() && outputIndex >= node.getOutputs().size()) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        if (node.isReroute() && outputIndex != 0) {
            return new CoreSolver.PortFlowStats(0, 0, 0, false);
        }
        double prodBatch = node.isOperational() ? getEffectiveProducerBatchAmount(graph, node, outputIndex, new HashSet<>()) : 0.0;
        double totalDemanded = 0.0;
        int count = 0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(node.getId()) && edge.outputIndex() == outputIndex) {
                CoreModelNode c = graph.findNodeById(edge.toNodeId());
                if (c != null && !c.isVoidSink()) {
                    totalDemanded += resolveAllocatedBatchDemand(graph, edge, c, prodBatch);
                    count++;
                }
            }
        }
        return new CoreSolver.PortFlowStats(prodBatch, totalDemanded, count, count > 0, prodBatch, false);
    }

    private static double resolveAllocatedBatchSupply(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, CoreModelNode producer, double consumerReqBatch) {
        if (producer == null || !producer.isOperational()) return 0.0;
        double prodBatch = getEffectiveProducerBatchAmount(graph, producer, edge.outputIndex(), new HashSet<>());
        if (prodBatch <= 0.00001) return 0.0;

        double totalPortDemanded = calculateTotalBatchPortDemand(graph, producer, edge.outputIndex());
        if (totalPortDemanded > 0.0001) {
            return prodBatch * (consumerReqBatch / totalPortDemanded);
        }
        int edgeCount = countOutgoingEdges(graph, producer.getId(), edge.outputIndex());
        return edgeCount > 0 ? prodBatch / edgeCount : prodBatch;
    }

    private static double resolveAllocatedBatchDemand(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, CoreModelNode consumer, double producerProdBatch) {
        if (consumer == null || !consumer.isOperational()) return 0.0;
        double reqBatch = getEffectiveConsumerBatchAmount(graph, consumer, edge.inputIndex(), new HashSet<>());
        if (reqBatch <= 0.00001) return 0.0;

        double totalPortSupplied = calculateTotalBatchPortSupply(graph, consumer, edge.inputIndex());
        if (totalPortSupplied > 0.0001) {
            return reqBatch * (producerProdBatch / totalPortSupplied);
        }
        int edgeCount = countIncomingEdges(graph, consumer.getId(), edge.inputIndex());
        return edgeCount > 0 ? reqBatch / edgeCount : reqBatch;
    }

    private static double getEffectiveProducerBatchAmount(CoreModelGraph graph, CoreModelNode producer, int outputIndex, Set<String> visited) {
        if (producer == null || outputIndex < 0 || !visited.add(producer.getId())) {
            return 0.0;
        }
        try {
            if (!producer.isReroute()) {
                if (outputIndex >= producer.getOutputs().size()) return 0.0;
                CoreModelRecipe.Stack s = producer.getOutputs().get(outputIndex);
                return s.getAmount() * s.getChance();
            }

            boolean hasIncoming = false;
            double totalIncoming = 0.0;
            for (CoreModelGraph.ConnectionEdge inEdge : graph.getConnections()) {
                if (inEdge.toNodeId().equals(producer.getId()) && inEdge.inputIndex() == 0) {
                    hasIncoming = true;
                    CoreModelNode p = graph.findNodeById(inEdge.fromNodeId());
                    totalIncoming += getEffectiveProducerBatchAmount(graph, p, inEdge.outputIndex(), visited);
                }
            }

            if (producer.isInfiniteSupply()) {
                return calculateTotalBatchPortDemand(graph, producer, outputIndex);
            }

            if (producer.isExternalSupply() && producer.getExternalSupplyRate() > 0.0) {
                return totalIncoming + producer.getExternalSupplyRate();
            }

            if (producer.isFixedDrain() && producer.getExternalDrainRate() > 0.0) {
                return Math.max(0.0, totalIncoming - producer.getExternalDrainRate());
            }

            if (!hasIncoming) {
                return calculateTotalBatchPortDemand(graph, producer, outputIndex);
            }

            return totalIncoming;
        } finally {
            visited.remove(producer.getId());
        }
    }

    private static double getEffectiveConsumerBatchAmount(CoreModelGraph graph, CoreModelNode consumer, int inputIndex, Set<String> visited) {
        if (consumer == null || inputIndex < 0 || !visited.add(consumer.getId())) {
            return 0.0;
        }
        try {
            if (!consumer.isReroute()) {
                if (inputIndex >= consumer.getInputs().size()) return 0.0;
                return consumer.getInputs().get(inputIndex).getAmount();
            }
            if (consumer.isVoidSink()) {
                return calculateTotalBatchPortSupply(graph, consumer, inputIndex);
            }
            double totalOutgoing = 0.0;
            for (CoreModelGraph.ConnectionEdge outEdge : graph.getConnections()) {
                if (outEdge.fromNodeId().equals(consumer.getId()) && outEdge.outputIndex() == 0) {
                    CoreModelNode c = graph.findNodeById(outEdge.toNodeId());
                    totalOutgoing += getEffectiveConsumerBatchAmount(graph, c, outEdge.inputIndex(), visited);
                }
            }
            return totalOutgoing;
        } finally {
            visited.remove(consumer.getId());
        }
    }

    private static double calculateTotalBatchPortDemand(CoreModelGraph graph, CoreModelNode producer, int outputIndex) {
        double demand = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(producer.getId()) && edge.outputIndex() == outputIndex) {
                CoreModelNode c = graph.findNodeById(edge.toNodeId());
                if (c != null && !c.isVoidSink()) {
                    demand += getEffectiveConsumerBatchAmount(graph, c, edge.inputIndex(), new HashSet<>());
                }
            }
        }
        return demand;
    }

    private static double calculateTotalBatchPortSupply(CoreModelGraph graph, CoreModelNode consumer, int inputIndex) {
        double supply = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(consumer.getId()) && edge.inputIndex() == inputIndex) {
                CoreModelNode p = graph.findNodeById(edge.fromNodeId());
                if (p != null) {
                    supply += getEffectiveProducerBatchAmount(graph, p, edge.outputIndex(), new HashSet<>());
                }
            }
        }
        return supply;
    }

    private static int countOutgoingEdges(CoreModelGraph graph, String producerId, int outputIndex) {
        int count = 0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(producerId) && edge.outputIndex() == outputIndex) {
                count++;
            }
        }
        return count;
    }

    private static int countIncomingEdges(CoreModelGraph graph, String consumerId, int inputIndex) {
        int count = 0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(consumerId) && edge.inputIndex() == inputIndex) {
                count++;
            }
        }
        return count;
    }

    private static void aggregateRerouteNode(
            CoreModelGraph graph,
            CoreModelNode node,
            Map<CoreModelRecipe.Stack, Double> totalProduction,
            Map<CoreModelRecipe.Stack, Double> totalConsumption,
            Map<CoreModelRecipe.Stack, Double> totalVoided
    ) {
        if (node.isVoidSink()) {
            aggregateVoidSinkReroute(graph, node, totalVoided);
            return;
        }
        if (node.isExternalSupply()) {
            aggregateExternalSupplyReroute(graph, node, totalProduction);
        }
        if (node.isFixedDrain()) {
            aggregateFixedDrainReroute(node, totalConsumption);
        }
        if (node.getAllocatedExportRate() > 0.0) {
            aggregateExportFlowReroute(node, totalConsumption);
        }
    }

    private static void aggregateExportFlowReroute(CoreModelNode node, Map<CoreModelRecipe.Stack, Double> totalConsumption) {
        CoreModelRecipe.Stack rStack = node.getRerouteIngredient();
        if (rStack == null || node.getAllocatedExportRate() <= 0.0) return;
        mergeRate(totalConsumption, rStack, node.getAllocatedExportRate());
    }

    private static void aggregateFixedDrainReroute(CoreModelNode node, Map<CoreModelRecipe.Stack, Double> totalConsumption) {
        CoreModelRecipe.Stack rStack = node.getRerouteIngredient();
        if (rStack == null || node.getExternalDrainRate() <= 0.0) return;
        mergeRate(totalConsumption, rStack, node.getExternalDrainRate());
    }

    private static void aggregateExternalSupplyReroute(CoreModelGraph graph, CoreModelNode node, Map<CoreModelRecipe.Stack, Double> totalProduction) {
        CoreModelRecipe.Stack rStack = node.getRerouteIngredient();
        if (rStack == null) return;
        if (node.isInfiniteSupply()) {
            double downstreamDemand = CoreSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, node, 0, null);
            if (downstreamDemand > 0.0) {
                mergeRate(totalProduction, rStack, downstreamDemand);
            }
        } else if (node.getExternalSupplyRate() > 0.0) {
            mergeRate(totalProduction, rStack, node.getExternalSupplyRate());
        }
    }

    private static void aggregateVoidSinkReroute(CoreModelGraph graph, CoreModelNode node, Map<CoreModelRecipe.Stack, Double> totalVoided) {
        for (CoreModelGraph.ConnectionEdge inEdge : graph.getConnections()) {
            if (!inEdge.toNodeId().equals(node.getId())) continue;
            CoreModelNode producer = graph.findNodeById(inEdge.fromNodeId());
            if (producer == null || inEdge.outputIndex() >= producer.getOutputs().size()) continue;

            CoreModelRecipe.Stack outStack = producer.getOutputs().get(inEdge.outputIndex());
            double pRate = CoreSolverLinear.Matrix.getEffectiveProducerOutputRate(graph, producer, inEdge.outputIndex(), null);
            double totalPortDemand = computeConnectedNonVoidPortDemand(graph, producer.getId(), inEdge.outputIndex());
            double voidRate = Math.max(0.0, pRate - totalPortDemand);
            if (voidRate > 0.0001) {
                mergeRate(totalVoided, outStack, voidRate);
            }
        }
    }

    private static double computeConnectedNonVoidPortDemand(CoreModelGraph graph, String producerId, int outputIndex) {
        double totalPortDemand = 0.0;
        for (CoreModelGraph.ConnectionEdge outEdge : graph.getConnections()) {
            if (!outEdge.fromNodeId().equals(producerId) || outEdge.outputIndex() != outputIndex) continue;
            CoreModelNode c = graph.findNodeById(outEdge.toNodeId());
            if (c == null || c.isVoidSink()) continue;
            totalPortDemand += CoreSolverLinear.Matrix.getConnectedConsumerDemand(graph, c, outEdge.inputIndex());
        }
        return totalPortDemand;
    }

    public record Balance(
        double totalEUt,
        double totalSU,
        double totalFE,
        CoreModelTypes.Voltage highestVoltageTier,
        int totalMachineCount,
        Map<String, Integer> machineBreakdown,
        Map<CoreModelRecipe.Stack, Double> rawInputs,
        Map<CoreModelRecipe.Stack, Double> netOutputs,
        Map<CoreModelRecipe.Stack, Double> fullyBalanced,
        Map<CoreModelRecipe.Stack, Double> totalProduction,
        Map<CoreModelRecipe.Stack, Double> totalConsumption,
        Map<CoreModelRecipe.Stack, Double> voidedOutputs,
        long totalFusionStartupEU,
        Map<Integer, Integer> fusionTierCounts,
        Map<Integer, Long> fusionTierStartupEU,
        double peakEUt
    ) {
        public Balance(
                double totalEUt,
                double totalSU,
                double totalFE,
                CoreModelTypes.Voltage highestVoltageTier,
                int totalMachineCount,
                Map<String, Integer> machineBreakdown,
                Map<CoreModelRecipe.Stack, Double> rawInputs,
                Map<CoreModelRecipe.Stack, Double> netOutputs,
                Map<CoreModelRecipe.Stack, Double> fullyBalanced,
                Map<CoreModelRecipe.Stack, Double> totalProduction,
                Map<CoreModelRecipe.Stack, Double> totalConsumption,
                Map<CoreModelRecipe.Stack, Double> voidedOutputs,
                long totalFusionStartupEU,
                Map<Integer, Integer> fusionTierCounts,
                Map<Integer, Long> fusionTierStartupEU
        ) {
            this(totalEUt, totalSU, totalFE, highestVoltageTier, totalMachineCount, machineBreakdown, rawInputs, netOutputs, fullyBalanced, totalProduction, totalConsumption, voidedOutputs, totalFusionStartupEU, fusionTierCounts, fusionTierStartupEU, totalEUt);
        }

        public Balance(
                double totalEUt,
                double totalSU,
                double totalFE,
                CoreModelTypes.Voltage highestVoltageTier,
                int totalMachineCount,
                Map<String, Integer> machineBreakdown,
                Map<CoreModelRecipe.Stack, Double> rawInputs,
                Map<CoreModelRecipe.Stack, Double> netOutputs,
                Map<CoreModelRecipe.Stack, Double> fullyBalanced,
                Map<CoreModelRecipe.Stack, Double> totalProduction,
                Map<CoreModelRecipe.Stack, Double> totalConsumption,
                long totalFusionStartupEU,
                Map<Integer, Integer> fusionTierCounts,
                Map<Integer, Long> fusionTierStartupEU
        ) {
            this(totalEUt, totalSU, totalFE, highestVoltageTier, totalMachineCount, machineBreakdown, rawInputs, netOutputs, fullyBalanced, totalProduction, totalConsumption, Map.of(), totalFusionStartupEU, fusionTierCounts, fusionTierStartupEU, totalEUt);
        }

        public Balance(
                double totalEUt,
                double totalSU,
                double totalFE,
                CoreModelTypes.Voltage highestVoltageTier,
                int totalMachineCount,
                Map<String, Integer> machineBreakdown,
                Map<CoreModelRecipe.Stack, Double> rawInputs,
                Map<CoreModelRecipe.Stack, Double> netOutputs,
                Map<CoreModelRecipe.Stack, Double> fullyBalanced,
                Map<CoreModelRecipe.Stack, Double> totalProduction,
                Map<CoreModelRecipe.Stack, Double> totalConsumption
        ) {
            this(totalEUt, totalSU, totalFE, highestVoltageTier, totalMachineCount, machineBreakdown, rawInputs, netOutputs, fullyBalanced, totalProduction, totalConsumption, Map.of(), 0L, Map.of(), Map.of());
        }

        public Balance(
                double totalEUt,
                CoreModelTypes.Voltage highestVoltageTier,
                int totalMachineCount,
                Map<String, Integer> machineBreakdown,
                Map<CoreModelRecipe.Stack, Double> rawInputs,
                Map<CoreModelRecipe.Stack, Double> netOutputs,
                Map<CoreModelRecipe.Stack, Double> fullyBalanced,
                Map<CoreModelRecipe.Stack, Double> totalProduction,
                Map<CoreModelRecipe.Stack, Double> totalConsumption
        ) {
            this(totalEUt, 0.0, 0.0, highestVoltageTier, totalMachineCount, machineBreakdown, rawInputs, netOutputs, fullyBalanced, totalProduction, totalConsumption, Map.of(), 0L, Map.of(), Map.of());
        }

        public boolean hasDeficits() {
            return !rawInputs.isEmpty();
        }

        public boolean hasOutputs() {
            return !netOutputs.isEmpty();
        }

        public boolean hasVoidedOutputs() {
            return voidedOutputs != null && !voidedOutputs.isEmpty();
        }

        /** Items both made and used here, at the rate that never leaves: the smaller of the two. */
        public Map<CoreModelRecipe.Stack, Double> usedInside() {
            Map<CoreModelRecipe.Stack, Double> result = new java.util.LinkedHashMap<>();
            if (totalProduction == null || totalConsumption == null) return result;
            for (Map.Entry<CoreModelRecipe.Stack, Double> made : totalProduction.entrySet()) {
                double inside = Math.min(made.getValue(), totalConsumption.getOrDefault(made.getKey(), 0.0));
                if (inside > 0.0001) result.put(made.getKey(), inside);
            }
            return result;
        }
    }

    /**
     * Pure calculation engine for aggregating multi-page process balances, cross-page flows,
     * total power production/consumption, and per-item source/sink contributions.
     */
    public static final class Global {

        private Global() {}

        /**
         * Aggregates process summaries across the specified collection of CoreStoragePages.Page instances.
         */
        public static GlobalSummary compute(Collection<CoreStoragePages.Page> pages) {
            if (pages == null || pages.isEmpty()) {
                return GlobalSummary.empty();
            }

            List<CoreStoragePages.Page> selectedPagesList = new ArrayList<>(pages);
            double totalGeneratedEUt = 0.0;
            double totalConsumedEUt = 0.0;
            CoreModelTypes.Voltage highestTier = CoreModelTypes.Voltage.ULV;
            int totalMachineCount = 0;
            Map<String, Integer> machineBreakdown = new LinkedHashMap<>();

            Map<CoreModelRecipe.Stack, Double> totalProduction = new LinkedHashMap<>();
            Map<CoreModelRecipe.Stack, Double> totalConsumption = new LinkedHashMap<>();

            // Tracks per-item page contribution records (normalized by matching CoreModelRecipe.Stack key)
            Map<CoreModelRecipe.Stack, List<GlobalSummary.PageContribution>> itemContributions = new LinkedHashMap<>();

            for (CoreStoragePages.Page page : selectedPagesList) {
                if (page == null || page.getGraph() == null || page.isModuleSubPage()) continue;

                CoreModelGraph graph = page.getGraph();
                Balance pageSummary = (!graph.isSummaryDirty() && graph.getCachedSummary() != null)
                    ? graph.getCachedSummary()
                    : CoreSolver.computeSummary(graph);

                totalMachineCount += pageSummary.totalMachineCount();
                for (Map.Entry<String, Integer> entry : pageSummary.machineBreakdown().entrySet()) {
                    machineBreakdown.put(entry.getKey(), machineBreakdown.getOrDefault(entry.getKey(), 0) + entry.getValue());
                }

                if (pageSummary.highestVoltageTier() != null && pageSummary.highestVoltageTier().ordinal() > highestTier.ordinal()) {
                    highestTier = pageSummary.highestVoltageTier();
                }

                for (CoreModelNode node : graph.getNodes()) {
                    double nodeEffectiveEUt = node.getEffectiveTotalEUt();
                    if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
                        nodeEffectiveEUt = nodeEffectiveEUt / 4.0;
                    } else if (node.getEnergyType() != CoreModelTypes.Energy.ELECTRIC_EU) {
                        nodeEffectiveEUt = 0.0;
                    }

                    if (node.isGenerator()) {
                        totalGeneratedEUt += nodeEffectiveEUt;
                    } else {
                        totalConsumedEUt += nodeEffectiveEUt;
                    }
                    if (node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU && node.getTargetTier() != null && node.getTargetTier().ordinal() > highestTier.ordinal()) {
                        highestTier = node.getTargetTier();
                    }
                }

                Map<CoreModelRecipe.Stack, Double> pageProd = pageSummary.totalProduction();
                Map<CoreModelRecipe.Stack, Double> pageCons = pageSummary.totalConsumption();

                List<CoreModelRecipe.Stack> pageStacks = new ArrayList<>();
                for (CoreModelRecipe.Stack s : pageProd.keySet()) {
                    if (!containsMatching(pageStacks, s)) pageStacks.add(s);
                }
                for (CoreModelRecipe.Stack s : pageCons.keySet()) {
                    if (!containsMatching(pageStacks, s)) pageStacks.add(s);
                }

                for (CoreModelRecipe.Stack stack : pageStacks) {
                    double prodRate = findRate(pageProd, stack);
                    double consRate = findRate(pageCons, stack);

                    if (prodRate > 0.0001) {
                        mergeRate(totalProduction, stack, prodRate);
                    }
                    if (consRate > 0.0001) {
                        mergeRate(totalConsumption, stack, consRate);
                    }

                    if (prodRate > 0.0001 || consRate > 0.0001) {
                        CoreModelRecipe.Stack canonicalKey = findOrCreateCanonicalKey(itemContributions.keySet(), stack);
                        List<GlobalSummary.PageContribution> contribList = itemContributions.computeIfAbsent(canonicalKey, k -> new ArrayList<>());
                        contribList.add(new GlobalSummary.PageContribution(page.getId(), page.getName(), prodRate, consRate));
                    }
                }
            }

            Map<CoreModelRecipe.Stack, Double> rawInputs = new LinkedHashMap<>();
            Map<CoreModelRecipe.Stack, Double> netOutputs = new LinkedHashMap<>();
            Map<CoreModelRecipe.Stack, Double> fullyBalanced = new LinkedHashMap<>();

            List<CoreModelRecipe.Stack> allUniqueStacks = new ArrayList<>();
            for (CoreModelRecipe.Stack s : totalProduction.keySet()) {
                if (!containsMatching(allUniqueStacks, s)) allUniqueStacks.add(s);
            }
            for (CoreModelRecipe.Stack s : totalConsumption.keySet()) {
                if (!containsMatching(allUniqueStacks, s)) allUniqueStacks.add(s);
            }

            for (CoreModelRecipe.Stack stack : allUniqueStacks) {
                double produced = findRate(totalProduction, stack);
                double consumed = findRate(totalConsumption, stack);
                double delta = produced - consumed;

                if (Math.abs(delta) < 0.0001) {
                    fullyBalanced.put(stack, produced);
                } else if (delta > 0) {
                    netOutputs.put(stack, delta);
                } else {
                    rawInputs.put(stack, -delta);
                }
            }

            double netEUt = totalConsumedEUt - totalGeneratedEUt;
            return new GlobalSummary(
                selectedPagesList,
                totalGeneratedEUt,
                totalConsumedEUt,
                netEUt,
                highestTier,
                totalMachineCount,
                machineBreakdown,
                totalProduction,
                totalConsumption,
                netOutputs,
                rawInputs,
                fullyBalanced,
                itemContributions
            );
        }

        private static boolean containsMatching(List<CoreModelRecipe.Stack> list, CoreModelRecipe.Stack target) {
            if (target == null) return false;
            for (CoreModelRecipe.Stack s : list) {
                if (s.equals(target) || s.matchesOrAlternative(target) || target.matchesOrAlternative(s)) {
                    return true;
                }
            }
            return false;
        }

        private static CoreModelRecipe.Stack findOrCreateCanonicalKey(Set<CoreModelRecipe.Stack> set, CoreModelRecipe.Stack target) {
            if (target == null) return null;
            for (CoreModelRecipe.Stack s : set) {
                if (s.equals(target) || s.matchesOrAlternative(target) || target.matchesOrAlternative(s)) {
                    return s;
                }
            }
            return target;
        }

        private static void mergeRate(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack stack, double rate) {
            if (stack == null) return;
            for (Map.Entry<CoreModelRecipe.Stack, Double> entry : map.entrySet()) {
                if (entry.getKey().equals(stack) || entry.getKey().matchesOrAlternative(stack) || stack.matchesOrAlternative(entry.getKey())) {
                    entry.setValue(entry.getValue() + rate);
                    return;
                }
            }
            map.put(stack, rate);
        }

        private static double findRate(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack stack) {
            if (stack == null) return 0.0;
            for (Map.Entry<CoreModelRecipe.Stack, Double> entry : map.entrySet()) {
                if (entry.getKey().equals(stack) || entry.getKey().matchesOrAlternative(stack) || stack.matchesOrAlternative(entry.getKey())) {
                    return entry.getValue();
                }
            }
            return 0.0;
        }
    }

    /**
     * Data transfer record representing the aggregated net balance and power statistics across multiple board pages.
     */
    public record GlobalSummary(
        List<CoreStoragePages.Page> selectedPages,
        double totalGeneratedEUt,
        double totalConsumedEUt,
        double netEUt,
        CoreModelTypes.Voltage highestVoltageTier,
        int totalMachineCount,
        Map<String, Integer> machineBreakdown,
        Map<CoreModelRecipe.Stack, Double> totalProduction,
        Map<CoreModelRecipe.Stack, Double> totalConsumption,
        Map<CoreModelRecipe.Stack, Double> netOutputs,
        Map<CoreModelRecipe.Stack, Double> rawInputs,
        Map<CoreModelRecipe.Stack, Double> fullyBalanced,
        Map<CoreModelRecipe.Stack, List<PageContribution>> itemContributions
    ) {
        /**
         * Individual page contribution breakdown for a specific ingredient.
         */
        public record PageContribution(
            String pageId,
            String pageName,
            double producedRate,
            double consumedRate
        ) {
            public double netRate() {
                return producedRate - consumedRate;
            }

            public boolean hasProduction() {
                return producedRate > 0.0001;
            }

            public boolean hasConsumption() {
                return consumedRate > 0.0001;
            }
        }

        public static GlobalSummary empty() {
            return new GlobalSummary(
                Collections.emptyList(),
                0.0,
                0.0,
                0.0,
                CoreModelTypes.Voltage.ULV,
                0,
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap()
            );
        }

        public boolean hasDeficits() {
            return !rawInputs.isEmpty();
        }

        public boolean hasOutputs() {
            return !netOutputs.isEmpty();
        }

        public boolean isPowerSurplus() {
            return totalGeneratedEUt >= totalConsumedEUt;
        }

        public boolean isPowerDeficit() {
            return totalConsumedEUt > totalGeneratedEUt;
        }

        public double getNetPower() {
            return totalGeneratedEUt - totalConsumedEUt;
        }

        public List<PageContribution> getContributionsFor(CoreModelRecipe.Stack stack) {
            if (stack == null) return Collections.emptyList();
            for (Map.Entry<CoreModelRecipe.Stack, List<PageContribution>> entry : itemContributions.entrySet()) {
                if (entry.getKey().equals(stack) || entry.getKey().matchesOrAlternative(stack) || stack.matchesOrAlternative(entry.getKey())) {
                    return entry.getValue();
                }
            }
            return Collections.emptyList();
        }
    }
}
