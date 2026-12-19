package com.gtceu.calcboard;

import java.util.*;

/**
 * Handles Compound Module packing, external wire rewiring, and sub-graph expansion for CoreModelGraph.
 */
public final class CoreSolverModules {

    private CoreSolverModules() {}

    public static int calculateNestingDepth(CoreStoragePages.Page page) {
        if (page == null) return 0;
        int depth = 0;
        Set<String> visited = new HashSet<>();
        visited.add(page.getId());
        String curParentId = page.getParentPageId();
        while (curParentId != null && !curParentId.isEmpty() && !visited.contains(curParentId)) {
            visited.add(curParentId);
            depth++;
            CoreStoragePages.Page parent = com.gtceu.calcboard.CoreStorage.PageRegistry.resolvePage(curParentId);
            if (parent != null) {
                curParentId = parent.getParentPageId();
            } else {
                break;
            }
        }
        return depth;
    }

    public static CoreStoragePages.Page findPageForGraph(CoreModelGraph graph) {
        if (graph == null) return null;
        return com.gtceu.calcboard.CoreStorage.PageRegistry.findPageForGraph(graph);
    }

    public static void removeModuleSubPageSafely(String subPageId) {
        if (subPageId == null || subPageId.isEmpty()) return;
        com.gtceu.calcboard.CoreStorage.PageRegistry.removeModuleSubPage(subPageId);
    }

    /**
     * Groups selected nodes (or all nodes if targetNodeIds is null/empty) into a single Compound Module node.
     */
    public static CoreModelNode groupIntoModule(CoreModelGraph graph, Set<String> targetNodeIds, String moduleName) {
        return groupIntoModule(graph, targetNodeIds, moduleName, null);
    }

    public static CoreModelNode groupIntoModule(CoreModelGraph graph, Set<String> targetNodeIds, String moduleName, CoreModelBox primaryFrame) {
        if (graph == null) return null;

        CoreStoragePages.Page parentPage = findPageForGraph(graph);
        if (parentPage != null && calculateNestingDepth(parentPage) >= 3) {
            return null;
        }

        List<CoreModelNode> selectedNodes = new ArrayList<>();
        if (targetNodeIds != null && !targetNodeIds.isEmpty()) {
            for (CoreModelNode n : graph.getNodes()) {
                if (targetNodeIds.contains(n.getId())) {
                    selectedNodes.add(n);
                }
            }
        } else {
            selectedNodes.addAll(graph.getNodes());
        }

        if (selectedNodes.isEmpty()) return null;

        CoreSolver.computeSummary(graph);

        Set<String> selectedIdSet = new HashSet<>();
        for (CoreModelNode n : selectedNodes) selectedIdSet.add(n.getId());

        CoreModelGraph subGraph = buildSubGraph(selectedNodes, graph.getConnections(), selectedIdSet);
        CoreSolverSummary.Balance summary = CoreSolver.computeSummaryPreservingEfficiencies(subGraph);

        CoreModelNode moduleNode = createModuleNode(selectedNodes, summary, moduleName, subGraph);
        transferFramesAndNotes(graph, subGraph, primaryFrame, selectedNodes, selectedIdSet);

        List<CoreModelGraph.ConnectionEdge> externalEdges = new ArrayList<>();
        allocateModulePortsAndRewireEdges(graph, subGraph, selectedNodes, selectedIdSet, summary, moduleNode, externalEdges);

        String subPageId = UUID.randomUUID().toString();
        String subPageTitle = moduleName != null && !moduleName.trim().isEmpty() ? moduleName.trim() : "Compound Module";
        String parentId = parentPage != null ? parentPage.getId() : "";

        moduleNode.setSubPageId(subPageId);
        com.gtceu.calcboard.CoreStorage.PageRegistry.addModuleSubPage(subPageId, subPageTitle, subGraph, parentId, moduleNode.getId());

        updateGraphWithModule(graph, selectedNodes, moduleNode, externalEdges);
        return moduleNode;
    }


    public static CoreModelNode compressToVirtualModule(CoreModelGraph graph, Set<String> targetNodeIds, String moduleName) {
        if (graph == null || targetNodeIds == null || targetNodeIds.isEmpty()) {
            return null;
        }

        List<CoreModelNode> selectedNodes = new ArrayList<>();
        for (CoreModelNode n : graph.getNodes()) {
            if (targetNodeIds.contains(n.getId())) {
                selectedNodes.add(n);
            }
        }
        if (selectedNodes.isEmpty()) {
            return null;
        }

        CoreSolver.computeSummary(graph);

        Set<String> selectedIdSet = new HashSet<>(targetNodeIds);
        CoreModelGraph subGraph = buildSubGraph(selectedNodes, graph.getConnections(), selectedIdSet);
        CoreSolverSummary.Balance summary = CoreSolver.computeSummaryPreservingEfficiencies(subGraph);

        CoreModelNode moduleNode = createModuleNode(selectedNodes, summary, moduleName, subGraph);

        List<CoreModelGraph.ConnectionEdge> externalEdges = new ArrayList<>();
        allocateModulePortsAndRewireEdges(graph, subGraph, selectedNodes, selectedIdSet, summary, moduleNode, externalEdges);

        updateGraphWithModule(graph, selectedNodes, moduleNode, externalEdges);
        return moduleNode;
    }

    private record PortKey(String nodeId, int portIndex) {}

    private static CoreModelGraph buildSubGraph(List<CoreModelNode> selectedNodes, List<CoreModelGraph.ConnectionEdge> edges, Set<String> selectedIdSet) {
        CoreModelGraph subGraph = new CoreModelGraph();
        for (CoreModelNode n : selectedNodes) {
            subGraph.addNode(n);
        }
        for (CoreModelGraph.ConnectionEdge edge : edges) {
            if (selectedIdSet.contains(edge.fromNodeId()) && selectedIdSet.contains(edge.toNodeId())) {
                subGraph.addConnection(edge);
            }
        }
        return subGraph;
    }

    private static CoreModelNode createModuleNode(List<CoreModelNode> selectedNodes, CoreSolverSummary.Balance summary, String moduleName, CoreModelGraph subGraph) {
        double sumX = 0, sumY = 0;
        for (CoreModelNode n : selectedNodes) {
            sumX += n.getPosX();
            sumY += n.getPosY();
        }
        double centerX = sumX / selectedNodes.size();
        double centerY = sumY / selectedNodes.size();

        String name = (moduleName != null && !moduleName.trim().isEmpty()) ? moduleName.trim() : "Compound Module";
        double baseEUt = Math.max(1.0, Math.abs(summary.totalEUt()));
        boolean isGen = summary.totalEUt() < -0.001;
        CoreModelTypes.Voltage tier = summary.highestVoltageTier();

        CoreModelNode moduleNode = CoreModelNode.create(name, 20.0, baseEUt, tier);
        moduleNode.setModule(true);
        moduleNode.setSubGraph(subGraph);
        moduleNode.setContainedMachineCount(summary.totalMachineCount());
        moduleNode.setGenerator(isGen);
        moduleNode.setPos(centerX, centerY);
        return moduleNode;
    }

    private static void transferFramesAndNotes(
            CoreModelGraph graph,
            CoreModelGraph subGraph,
            CoreModelBox primaryFrame,
            List<CoreModelNode> selectedNodes,
            Set<String> selectedIdSet
    ) {
        List<CoreModelBox> capturedFrames = new ArrayList<>();
        if (primaryFrame != null) {
            capturedFrames.add(primaryFrame);
            for (CoreModelBox f : graph.getFrames()) {
                if (!f.equals(primaryFrame) && isFrameStrictlyInside(f, primaryFrame)) {
                    capturedFrames.add(f);
                }
            }
        } else {
            List<CoreModelBox> candidateFrames = findCandidateFrames(graph, selectedIdSet);
            collectCapturedFramesFromCandidates(candidateFrames, capturedFrames);
        }

        Set<CoreModelBox.Note> capturedNotes = new HashSet<>();
        for (CoreModelBox f : capturedFrames) {
            capturedNotes.addAll(f.getEnclosedNotes(graph));
        }

        if (!selectedNodes.isEmpty()) {
            capturedNotes.addAll(findSpatiallyEnclosedNotes(graph, selectedNodes));
        }

        for (CoreModelBox f : capturedFrames) {
            graph.removeFrame(f);
            subGraph.addFrame(f);
        }
        for (CoreModelBox.Note note : capturedNotes) {
            graph.removeStickyNote(note);
            subGraph.addStickyNote(note);
        }
    }

    private static void collectCapturedFramesFromCandidates(List<CoreModelBox> candidateFrames, List<CoreModelBox> capturedFrames) {
        if (candidateFrames.isEmpty()) return;
        CoreModelBox tightestFrame = findTightestFrame(candidateFrames);
        if (tightestFrame == null) return;

        capturedFrames.add(tightestFrame);
        for (CoreModelBox cf : candidateFrames) {
            if (!cf.equals(tightestFrame) && isFrameStrictlyInside(cf, tightestFrame)) {
                capturedFrames.add(cf);
            }
        }
    }

    private static boolean isFrameStrictlyInside(CoreModelBox inner, CoreModelBox outer) {
        return inner.getPosX() >= outer.getPosX() - 5
                && inner.getPosY() >= outer.getPosY() - 5
                && inner.getPosX() + inner.getWidth() <= outer.getPosX() + outer.getWidth() + 5
                && inner.getPosY() + inner.getHeight() <= outer.getPosY() + outer.getHeight() + 5;
    }

    private static List<CoreModelBox> findCandidateFrames(CoreModelGraph graph, Set<String> selectedIdSet) {
        List<CoreModelBox> candidateFrames = new ArrayList<>();
        for (CoreModelBox f : graph.getFrames()) {
            List<CoreModelNode> enclosed = f.getEnclosedNodes(graph);
            if (!enclosed.isEmpty() && isAllEnclosedNodesSelected(enclosed, selectedIdSet)) {
                candidateFrames.add(f);
            }
        }
        return candidateFrames;
    }

    private static boolean isAllEnclosedNodesSelected(List<CoreModelNode> enclosed, Set<String> selectedIdSet) {
        for (CoreModelNode n : enclosed) {
            if (!selectedIdSet.contains(n.getId())) {
                return false;
            }
        }
        return true;
    }

    private static CoreModelBox findTightestFrame(List<CoreModelBox> frames) {
        CoreModelBox tightest = null;
        double minArea = Double.MAX_VALUE;
        for (CoreModelBox f : frames) {
            double area = f.getWidth() * f.getHeight();
            if (area < minArea) {
                minArea = area;
                tightest = f;
            }
        }
        return tightest;
    }

    private static Set<CoreModelBox.Note> findSpatiallyEnclosedNotes(CoreModelGraph graph, List<CoreModelNode> selectedNodes) {
        Set<CoreModelBox.Note> notes = new HashSet<>();
        double selMinX = Double.MAX_VALUE, selMinY = Double.MAX_VALUE;
        double selMaxX = -Double.MAX_VALUE, selMaxY = -Double.MAX_VALUE;
        for (CoreModelNode n : selectedNodes) {
            selMinX = Math.min(selMinX, n.getPosX());
            selMinY = Math.min(selMinY, n.getPosY());
            selMaxX = Math.max(selMaxX, n.getPosX() + n.getCardWidth());
            selMaxY = Math.max(selMaxY, n.getPosY() + n.getDisplayHeight());
        }
        for (CoreModelBox.Note note : graph.getStickyNotes()) {
            if (note.getPosX() >= selMinX - 10 && note.getPosY() >= selMinY - 10
                    && note.getPosX() + note.getWidth() <= selMaxX + 10
                    && note.getPosY() + note.getHeight() <= selMaxY + 10) {
                notes.add(note);
            }
        }
        return notes;
    }

    private static void allocateModulePortsAndRewireEdges(
            CoreModelGraph graph,
            CoreModelGraph subGraph,
            List<CoreModelNode> selectedNodes,
            Set<String> selectedIdSet,
            CoreSolverSummary.Balance summary,
            CoreModelNode moduleNode,
            List<CoreModelGraph.ConnectionEdge> externalEdges
    ) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (CoreModelNode n : selectedNodes) {
            minX = Math.min(minX, n.getPosX());
            minY = Math.min(minY, n.getPosY());
            maxX = Math.max(maxX, n.getPosX() + n.getCardWidth());
            maxY = Math.max(maxY, n.getPosY() + n.getDisplayHeight());
        }
        if (minX == Double.MAX_VALUE) {
            minX = 0; minY = 0; maxX = 200; maxY = 200;
        }

        Map<PortKey, Integer> inPortMap = new LinkedHashMap<>();
        Map<PortKey, Integer> outPortMap = new LinkedHashMap<>();

        allocateIncomingBoundaryPorts(graph, subGraph, moduleNode, selectedIdSet, inPortMap, externalEdges, minX, minY);
        allocateOutgoingBoundaryPorts(graph, subGraph, moduleNode, selectedIdSet, outPortMap, externalEdges, maxX, minY);

        allocateUnconnectedNetInputs(subGraph, selectedNodes, moduleNode, inPortMap, minX, minY);
        allocateUnconnectedNetOutputs(subGraph, selectedNodes, moduleNode, outPortMap, maxX, minY);

        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromSelected = selectedIdSet.contains(edge.fromNodeId());
            boolean toSelected = selectedIdSet.contains(edge.toNodeId());
            if (!fromSelected && !toSelected) {
                externalEdges.add(edge);
            }
        }
    }

    private static void allocateIncomingBoundaryPorts(
            CoreModelGraph graph,
            CoreModelGraph subGraph,
            CoreModelNode moduleNode,
            Set<String> selectedIdSet,
            Map<PortKey, Integer> inPortMap,
            List<CoreModelGraph.ConnectionEdge> externalEdges,
            double minX, double minY
    ) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromSelected = selectedIdSet.contains(edge.fromNodeId());
            boolean toSelected = selectedIdSet.contains(edge.toNodeId());
            if (!fromSelected && toSelected) {
                processIncomingBoundaryEdge(graph, subGraph, moduleNode, edge, inPortMap, externalEdges, minX, minY);
            }
        }
    }

    private static void processIncomingBoundaryEdge(
            CoreModelGraph graph,
            CoreModelGraph subGraph,
            CoreModelNode moduleNode,
            CoreModelGraph.ConnectionEdge edge,
            Map<PortKey, Integer> inPortMap,
            List<CoreModelGraph.ConnectionEdge> externalEdges,
            double minX,
            double minY
    ) {
        PortKey key = new PortKey(edge.toNodeId(), edge.inputIndex());
        int modulePortIdx;
        if (!inPortMap.containsKey(key)) {
            CoreModelNode targetNode = graph.findNodeById(edge.toNodeId());
            if (targetNode == null || edge.inputIndex() >= targetNode.getInputs().size()) {
                return;
            }
            modulePortIdx = createModuleInputPortAndPin(graph, subGraph, moduleNode, targetNode, edge, inPortMap, key, minX, minY);
        } else {
            modulePortIdx = inPortMap.get(key);
        }
        externalEdges.add(new CoreModelGraph.ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), moduleNode.getId(), modulePortIdx, edge.fixedFlowLimit(), edge.priority()));
    }

    private static int createModuleInputPortAndPin(
            CoreModelGraph graph,
            CoreModelGraph subGraph,
            CoreModelNode moduleNode,
            CoreModelNode targetNode,
            CoreModelGraph.ConnectionEdge edge,
            Map<PortKey, Integer> inPortMap,
            PortKey key,
            double minX,
            double minY
    ) {
        CoreModelRecipe.Stack orig = targetNode.getInputs().get(edge.inputIndex());
        double reqRate = determineIncomingBoundaryRate(graph, subGraph, targetNode, edge);
        CoreModelRecipe.Stack portStack = orig.isFluid()
                ? CoreModelRecipe.Stack.fluid(orig.getId(), orig.getDisplayName(), reqRate, 1.0)
                : CoreModelRecipe.Stack.item(orig.getId(), orig.getDisplayName(), reqRate, 1.0);
        int modulePortIdx = moduleNode.getInputs().size();
        moduleNode.addInput(portStack);
        moduleNode.getModuleInputOrigins().add(new ArrayList<>(List.of(
                new CoreModelNode.PortOrigin(edge.toNodeId(), edge.inputIndex())
        )));
        inPortMap.put(key, modulePortIdx);

        CoreModelPorts.ModuleInput inPin = new CoreModelPorts.ModuleInput(UUID.randomUUID().toString(), orig.getDisplayName(), portStack.copy());
        inPin.setPos(minX - 80, minY + modulePortIdx * 48);
        subGraph.addNode(inPin);
        subGraph.addConnection(new CoreModelGraph.ConnectionEdge(inPin.getId(), 0, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority()));
        moduleNode.getInputPinNodeIds().add(inPin.getId());
        return modulePortIdx;
    }

    private static double determineIncomingBoundaryRate(CoreModelGraph graph, CoreModelGraph subGraph, CoreModelNode targetNode, CoreModelGraph.ConnectionEdge edge) {
        if (edge.fixedFlowLimit() > 0.0) {
            return edge.fixedFlowLimit();
        }
        if (targetNode.isReroute()) {
            return CoreSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, null);
        }
        var stats = CoreSolver.getInputPortStats(subGraph, targetNode, edge.inputIndex());
        double suppliedInternally = stats != null ? stats.connectedRate() : 0.0;
        double totalDemand = targetNode.getInputSlotRate(edge.inputIndex(), false);
        return Math.max(0.0, totalDemand - suppliedInternally);
    }

    private static void allocateOutgoingBoundaryPorts(
            CoreModelGraph graph,
            CoreModelGraph subGraph,
            CoreModelNode moduleNode,
            Set<String> selectedIdSet,
            Map<PortKey, Integer> outPortMap,
            List<CoreModelGraph.ConnectionEdge> externalEdges,
            double maxX, double minY
    ) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromSelected = selectedIdSet.contains(edge.fromNodeId());
            boolean toSelected = selectedIdSet.contains(edge.toNodeId());
            if (fromSelected && !toSelected) {
                processOutgoingBoundaryEdge(graph, subGraph, moduleNode, edge, outPortMap, externalEdges, maxX, minY);
            }
        }
    }

    private static void processOutgoingBoundaryEdge(
            CoreModelGraph graph,
            CoreModelGraph subGraph,
            CoreModelNode moduleNode,
            CoreModelGraph.ConnectionEdge edge,
            Map<PortKey, Integer> outPortMap,
            List<CoreModelGraph.ConnectionEdge> externalEdges,
            double maxX,
            double minY
    ) {
        PortKey key = new PortKey(edge.fromNodeId(), edge.outputIndex());
        int modulePortIdx;
        if (!outPortMap.containsKey(key)) {
            CoreModelNode sourceNode = graph.findNodeById(edge.fromNodeId());
            if (sourceNode == null || edge.outputIndex() >= sourceNode.getOutputs().size()) {
                return;
            }
            modulePortIdx = createModuleOutputPortAndPin(graph, subGraph, moduleNode, sourceNode, edge, outPortMap, key, maxX, minY);
        } else {
            modulePortIdx = outPortMap.get(key);
        }
        externalEdges.add(new CoreModelGraph.ConnectionEdge(moduleNode.getId(), modulePortIdx, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority()));
    }

    private static int createModuleOutputPortAndPin(
            CoreModelGraph graph,
            CoreModelGraph subGraph,
            CoreModelNode moduleNode,
            CoreModelNode sourceNode,
            CoreModelGraph.ConnectionEdge edge,
            Map<PortKey, Integer> outPortMap,
            PortKey key,
            double maxX,
            double minY
    ) {
        CoreModelRecipe.Stack orig = sourceNode.getOutputs().get(edge.outputIndex());
        double prodRate = determineOutgoingBoundaryRate(graph, subGraph, sourceNode, edge);
        CoreModelRecipe.Stack portStack = orig.isFluid()
                ? CoreModelRecipe.Stack.fluid(orig.getId(), orig.getDisplayName(), prodRate, 1.0)
                : CoreModelRecipe.Stack.item(orig.getId(), orig.getDisplayName(), prodRate, 1.0);
        int modulePortIdx = moduleNode.getOutputs().size();
        moduleNode.addOutput(portStack);
        moduleNode.getModuleOutputOrigins().add(new ArrayList<>(List.of(
                new CoreModelNode.PortOrigin(edge.fromNodeId(), edge.outputIndex())
        )));
        outPortMap.put(key, modulePortIdx);

        CoreModelPorts.ModuleOutput outPin = new CoreModelPorts.ModuleOutput(UUID.randomUUID().toString(), orig.getDisplayName(), portStack.copy());
        outPin.setPos(maxX + 48, minY + modulePortIdx * 48);
        subGraph.addNode(outPin);
        subGraph.addConnection(new CoreModelGraph.ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), outPin.getId(), 0, edge.fixedFlowLimit(), edge.priority()));
        moduleNode.getOutputPinNodeIds().add(outPin.getId());
        return modulePortIdx;
    }

    private static double determineOutgoingBoundaryRate(CoreModelGraph graph, CoreModelGraph subGraph, CoreModelNode sourceNode, CoreModelGraph.ConnectionEdge edge) {
        if (edge.fixedFlowLimit() > 0.0) {
            return edge.fixedFlowLimit();
        }
        if (sourceNode.isReroute()) {
            return CoreSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, null);
        }
        var stats = CoreSolver.getOutputPortStats(subGraph, sourceNode, edge.outputIndex());
        double demandedInternally = stats != null ? stats.connectedRate() : 0.0;
        double totalProduction = sourceNode.getOutputSlotRate(edge.outputIndex(), false);
        return Math.max(0.0, totalProduction - demandedInternally);
    }

    private static void allocateUnconnectedNetInputs(
            CoreModelGraph subGraph,
            List<CoreModelNode> selectedNodes,
            CoreModelNode moduleNode,
            Map<PortKey, Integer> inPortMap,
            double minX, double minY
    ) {
        Map<CoreModelRecipe.Stack, Double> unallocatedDemandMap = new LinkedHashMap<>();
        Map<CoreModelRecipe.Stack, List<CoreModelNode.PortOrigin>> originsMap = new LinkedHashMap<>();

        for (CoreModelNode sn : selectedNodes) {
            if (sn.isReroute()) continue;
            for (int pInIdx = 0; pInIdx < sn.getInputs().size(); pInIdx++) {
                PortKey key = new PortKey(sn.getId(), pInIdx);
                if (inPortMap.containsKey(key)) continue;

                CoreModelRecipe.Stack orig = sn.getInputs().get(pInIdx);
                double req = sn.getInputSlotRate(pInIdx, false);
                var stats = CoreSolver.getInputPortStats(subGraph, sn, pInIdx);
                double suppliedInternally = stats != null ? stats.connectedRate() : 0.0;
                double remainingDemand = Math.max(0.0, req - suppliedInternally);

                if (remainingDemand > 0.0001) {
                    unallocatedDemandMap.merge(orig, remainingDemand, Double::sum);
                    originsMap.computeIfAbsent(orig, k -> new ArrayList<>()).add(new CoreModelNode.PortOrigin(sn.getId(), pInIdx));
                }
            }
        }

        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : unallocatedDemandMap.entrySet()) {
            CoreModelRecipe.Stack original = entry.getKey();
            double ratePerSec = entry.getValue();
            List<CoreModelNode.PortOrigin> origins = originsMap.getOrDefault(original, Collections.emptyList());

            CoreModelRecipe.Stack netIn = original.isFluid()
                    ? CoreModelRecipe.Stack.fluid(original.getId(), original.getDisplayName(), ratePerSec, 1.0)
                    : CoreModelRecipe.Stack.item(original.getId(), original.getDisplayName(), ratePerSec, 1.0);
            int modulePortIdx = moduleNode.getInputs().size();
            moduleNode.addInput(netIn);
            moduleNode.getModuleInputOrigins().add(origins);

            CoreModelPorts.ModuleInput inPin = new CoreModelPorts.ModuleInput(UUID.randomUUID().toString(), original.getDisplayName(), netIn.copy());
            inPin.setPos(minX - 80, minY + modulePortIdx * 48);
            subGraph.addNode(inPin);
            for (CoreModelNode.PortOrigin orig : origins) {
                subGraph.addConnection(new CoreModelGraph.ConnectionEdge(inPin.getId(), 0, orig.internalNodeId(), orig.internalPortIndex(), 0.0, 0));
            }
            moduleNode.getInputPinNodeIds().add(inPin.getId());
        }
    }

    private static void allocateUnconnectedNetOutputs(
            CoreModelGraph subGraph,
            List<CoreModelNode> selectedNodes,
            CoreModelNode moduleNode,
            Map<PortKey, Integer> outPortMap,
            double maxX, double minY
    ) {
        Map<CoreModelRecipe.Stack, Double> unallocatedSurplusMap = new LinkedHashMap<>();
        Map<CoreModelRecipe.Stack, List<CoreModelNode.PortOrigin>> originsMap = new LinkedHashMap<>();

        for (CoreModelNode sn : selectedNodes) {
            if (sn.isReroute()) continue;
            for (int pOutIdx = 0; pOutIdx < sn.getOutputs().size(); pOutIdx++) {
                PortKey key = new PortKey(sn.getId(), pOutIdx);
                if (outPortMap.containsKey(key)) continue;
                if (sn.isOutputPortVoided(pOutIdx)) continue;

                CoreModelRecipe.Stack orig = sn.getOutputs().get(pOutIdx);
                double prod = sn.getOutputSlotRate(pOutIdx, false);
                var stats = CoreSolver.getOutputPortStats(subGraph, sn, pOutIdx);
                double demandedInternally = stats != null ? stats.connectedRate() : 0.0;
                double remainingSurplus = Math.max(0.0, prod - demandedInternally);

                if (remainingSurplus > 0.0001) {
                    unallocatedSurplusMap.merge(orig, remainingSurplus, Double::sum);
                    originsMap.computeIfAbsent(orig, k -> new ArrayList<>()).add(new CoreModelNode.PortOrigin(sn.getId(), pOutIdx));
                }
            }
        }

        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : unallocatedSurplusMap.entrySet()) {
            CoreModelRecipe.Stack original = entry.getKey();
            double ratePerSec = entry.getValue();
            List<CoreModelNode.PortOrigin> origins = originsMap.getOrDefault(original, Collections.emptyList());

            CoreModelRecipe.Stack netOut = original.isFluid()
                    ? CoreModelRecipe.Stack.fluid(original.getId(), original.getDisplayName(), ratePerSec, 1.0)
                    : CoreModelRecipe.Stack.item(original.getId(), original.getDisplayName(), ratePerSec, 1.0);
            int modulePortIdx = moduleNode.getOutputs().size();
            moduleNode.addOutput(netOut);
            moduleNode.getModuleOutputOrigins().add(origins);

            CoreModelPorts.ModuleOutput outPin = new CoreModelPorts.ModuleOutput(UUID.randomUUID().toString(), original.getDisplayName(), netOut.copy());
            outPin.setPos(maxX + 48, minY + modulePortIdx * 48);
            subGraph.addNode(outPin);
            for (CoreModelNode.PortOrigin orig : origins) {
                subGraph.addConnection(new CoreModelGraph.ConnectionEdge(orig.internalNodeId(), orig.internalPortIndex(), outPin.getId(), 0, 0.0, 0));
            }
            moduleNode.getOutputPinNodeIds().add(outPin.getId());
        }
    }

    private static void updateGraphWithModule(
            CoreModelGraph graph,
            List<CoreModelNode> selectedNodes,
            CoreModelNode moduleNode,
            List<CoreModelGraph.ConnectionEdge> externalEdges
    ) {
        for (CoreModelNode n : selectedNodes) {
            graph.removeNode(n);
        }
        graph.addNode(moduleNode);
        graph.clearConnections();
        graph.addConnections(externalEdges);
    }

    public static void syncModulePortsFromSubPage(CoreModelNode moduleNode, CoreStoragePages.Page subPage) {
        if (moduleNode == null || subPage == null) return;
        List<String> inputPinsBefore = List.copyOf(moduleNode.getInputPinNodeIds());
        List<String> outputPinsBefore = List.copyOf(moduleNode.getOutputPinNodeIds());
        syncModulePortsFromSubGraph(moduleNode, subPage.getGraph());

        CoreStoragePages.Page parentPage = com.gtceu.calcboard.CoreStorage.PageRegistry.resolvePage(subPage.getParentPageId());
        if (parentPage != null) {
            rewireMovedModulePorts(parentPage.getGraph(), moduleNode, inputPinsBefore, outputPinsBefore);
        }
    }

    /**
     * Refreshes the module card on the parent page after its sub-page gained or lost pins.
     */
    public static void syncParentModule(CoreStoragePages.Page subPage) {
        if (subPage == null || !subPage.isModuleSubPage()) return;
        CoreStoragePages.Page parentPage = com.gtceu.calcboard.CoreStorage.PageRegistry.resolvePage(subPage.getParentPageId());
        if (parentPage == null) return;
        syncModulePortsFromSubPage(parentPage.getGraph().findNodeById(subPage.getParentModuleNodeId()), subPage);
    }

    /**
     * Ports follow the height of their pins, so adding or removing a pin shifts the ports below it.
     * Wires on the parent page are moved along with their pin, and dropped when that pin is gone.
     */
    private static void rewireMovedModulePorts(CoreModelGraph parentGraph, CoreModelNode moduleNode, List<String> inputPinsBefore, List<String> outputPinsBefore) {
        List<CoreModelGraph.ConnectionEdge> edges = new ArrayList<>(parentGraph.getConnections());
        List<CoreModelGraph.ConnectionEdge> rewired = new ArrayList<>();
        for (CoreModelGraph.ConnectionEdge edge : edges) {
            boolean entersModule = edge.toNodeId().equals(moduleNode.getId());
            boolean leavesModule = edge.fromNodeId().equals(moduleNode.getId());
            int inputIndex = entersModule ? findMovedPort(edge.inputIndex(), inputPinsBefore, moduleNode.getInputPinNodeIds()) : edge.inputIndex();
            int outputIndex = leavesModule ? findMovedPort(edge.outputIndex(), outputPinsBefore, moduleNode.getOutputPinNodeIds()) : edge.outputIndex();
            if (inputIndex < 0 || outputIndex < 0) continue;
            rewired.add(new CoreModelGraph.ConnectionEdge(edge.fromNodeId(), outputIndex, edge.toNodeId(), inputIndex, edge.fixedFlowLimit(), edge.priority(), edge.weight()));
        }
        if (rewired.equals(edges)) return;
        parentGraph.clearConnections();
        parentGraph.addConnections(rewired);
    }

    private static int findMovedPort(int portIndex, List<String> pinsBefore, List<String> pinsAfter) {
        if (portIndex < 0 || portIndex >= pinsBefore.size()) return portIndex;
        return pinsAfter.indexOf(pinsBefore.get(portIndex));
    }

    public static void syncModulePortsFromSubGraph(CoreModelNode moduleNode, CoreModelGraph subGraph) {
        if (moduleNode == null || subGraph == null) return;

        List<CoreModelNode> inputPins = new ArrayList<>();
        List<CoreModelNode> outputPins = new ArrayList<>();
        for (CoreModelNode n : subGraph.getNodes()) {
            if (n != null && n.isBoundaryPin()) {
                if (n.asBoundaryPin().getDirection() == CoreModelPorts.BoundaryPin.PinDirection.INPUT) {
                    inputPins.add(n);
                } else {
                    outputPins.add(n);
                }
            }
        }

        Comparator<CoreModelNode> pinSorter = Comparator
                .comparingDouble(CoreModelNode::getPosY)
                .thenComparingDouble(CoreModelNode::getPosX);
        inputPins.sort(pinSorter);
        outputPins.sort(pinSorter);

        moduleNode.getInputPinNodeIds().clear();
        for (CoreModelNode pin : inputPins) {
            moduleNode.getInputPinNodeIds().add(pin.getId());
        }

        moduleNode.getOutputPinNodeIds().clear();
        for (CoreModelNode pin : outputPins) {
            moduleNode.getOutputPinNodeIds().add(pin.getId());
        }

        moduleNode.getInputs().clear();
        moduleNode.getModuleInputOrigins().clear();
        for (CoreModelNode pin : inputPins) {
            CoreModelRecipe.Stack bound = pin.asBoundaryPin().getBoundIngredient();
            double demand = calculatePinInternalFlow(subGraph, pin, true);
            if (demand <= 0.0001 && bound != null) {
                demand = bound.getAmount();
            }
            CoreModelRecipe.Stack portStack = bound != null ? bound.withAmount(demand) : CoreModelRecipe.Stack.item(null, pin.asBoundaryPin().getPinLabel(), demand, 1.0);
            moduleNode.addInput(portStack);
            moduleNode.getModuleInputOrigins().add(new ArrayList<>(List.of(new CoreModelNode.PortOrigin(pin.getId(), 0))));
        }

        moduleNode.getOutputs().clear();
        moduleNode.getModuleOutputOrigins().clear();
        for (CoreModelNode pin : outputPins) {
            CoreModelRecipe.Stack bound = pin.asBoundaryPin().getBoundIngredient();
            double supply = calculatePinInternalFlow(subGraph, pin, false);
            if (supply <= 0.0001 && bound != null) {
                supply = bound.getAmount();
            }
            CoreModelRecipe.Stack portStack = bound != null ? bound.withAmount(supply) : CoreModelRecipe.Stack.item(null, pin.asBoundaryPin().getPinLabel(), supply, 1.0);
            moduleNode.addOutput(portStack);
            moduleNode.getModuleOutputOrigins().add(new ArrayList<>(List.of(new CoreModelNode.PortOrigin(pin.getId(), 0))));
        }

        CoreSolverSummary.Balance summary = CoreSolver.computeSummaryPreservingEfficiencies(subGraph);
        moduleNode.setContainedMachineCount(summary.totalMachineCount());
        double baseEUt = Math.max(1.0, Math.abs(summary.totalEUt()));
        moduleNode.setBaseEUt(baseEUt);
        moduleNode.setGenerator(summary.totalEUt() < -0.001);
        moduleNode.setTargetTier(summary.highestVoltageTier());
    }

    private static double calculatePinInternalFlow(CoreModelGraph subGraph, CoreModelNode pin, boolean isInput) {
        if (subGraph == null || pin == null) return 0.0;
        double total = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : subGraph.getConnections()) {
            if (isInput) {
                total += calculateInputPinEdgeFlow(subGraph, pin, edge);
            } else {
                total += calculateOutputPinEdgeFlow(subGraph, pin, edge);
            }
        }
        return total;
    }

    private static double calculateInputPinEdgeFlow(CoreModelGraph subGraph, CoreModelNode pin, CoreModelGraph.ConnectionEdge edge) {
        if (!edge.fromNodeId().equals(pin.getId())) return 0.0;
        CoreModelNode target = subGraph.findNodeById(edge.toNodeId());
        if (target == null || edge.inputIndex() >= target.getInputs().size()) return 0.0;
        if (edge.fixedFlowLimit() > 0.0) return edge.fixedFlowLimit();
        if (target.isReroute()) return CoreSolverLinear.Matrix.getEdgeAllocatedFlow(subGraph, edge, null);

        double otherSupplied = calculateOtherSuppliedToInput(subGraph, pin.getId(), target.getId(), edge.inputIndex());
        return Math.max(0.0, target.getInputSlotRate(edge.inputIndex(), true) - otherSupplied);
    }

    private static double calculateOtherSuppliedToInput(CoreModelGraph subGraph, String pinId, String targetId, int inputIndex) {
        double otherSupplied = 0.0;
        for (CoreModelGraph.ConnectionEdge otherEdge : subGraph.getConnections()) {
            if (otherEdge.toNodeId().equals(targetId) && otherEdge.inputIndex() == inputIndex && !otherEdge.fromNodeId().equals(pinId)) {
                otherSupplied += CoreSolverLinear.Matrix.getEdgeAllocatedFlow(subGraph, otherEdge, null);
            }
        }
        return otherSupplied;
    }

    private static double calculateOutputPinEdgeFlow(CoreModelGraph subGraph, CoreModelNode pin, CoreModelGraph.ConnectionEdge edge) {
        if (!edge.toNodeId().equals(pin.getId())) return 0.0;
        CoreModelNode source = subGraph.findNodeById(edge.fromNodeId());
        if (source == null || edge.outputIndex() >= source.getOutputs().size()) return 0.0;
        if (edge.fixedFlowLimit() > 0.0) return edge.fixedFlowLimit();
        if (source.isReroute()) return CoreSolverLinear.Matrix.getEdgeAllocatedFlow(subGraph, edge, null);

        double otherDemanded = calculateOtherDemandedFromOutput(subGraph, pin.getId(), source.getId(), edge.outputIndex());
        return Math.max(0.0, source.getOutputSlotRate(edge.outputIndex(), true) - otherDemanded);
    }

    private static double calculateOtherDemandedFromOutput(CoreModelGraph subGraph, String pinId, String sourceId, int outputIndex) {
        double otherDemanded = 0.0;
        for (CoreModelGraph.ConnectionEdge otherEdge : subGraph.getConnections()) {
            if (otherEdge.fromNodeId().equals(sourceId) && otherEdge.outputIndex() == outputIndex && !otherEdge.toNodeId().equals(pinId)) {
                otherDemanded += CoreSolverLinear.Matrix.getEdgeAllocatedFlow(subGraph, otherEdge, null);
            }
        }
        return otherDemanded;
    }

    public static void scaleModuleSubPage(CoreModelNode moduleNode, double newCount) {
        if (moduleNode == null || !moduleNode.isModule() || newCount <= 0.0) return;
        double oldCount = moduleNode.getMachineCount();
        if (Math.abs(oldCount - newCount) < 1e-6) return;
        double factor = newCount / Math.max(0.01, oldCount);
        moduleNode.setMachineCount(newCount);

        CoreModelGraph subGraph = moduleNode.getSubGraph();
        if (subGraph == null && !moduleNode.getSubPageId().isEmpty()) {
            CoreStoragePages.Page p = com.gtceu.calcboard.CoreStorage.PageRegistry.resolvePage(moduleNode.getSubPageId());
            if (p != null) {
                scaleGraphInternalNodes(p.getGraph(), factor);
                CoreSolver.computeSummary(p.getGraph());
                syncModulePortsFromSubPage(moduleNode, p);
            }
            return;
        }
        if (subGraph != null) {
            scaleGraphInternalNodes(subGraph, factor);
            CoreSolver.computeSummary(subGraph);
            syncModulePortsFromSubGraph(moduleNode, subGraph);
        }
    }

    private static void scaleGraphInternalNodes(CoreModelGraph graph, double factor) {
        if (graph == null || factor <= 0.0) return;
        for (CoreModelNode node : graph.getNodes()) {
            if (node == null || node instanceof CoreModelPorts.BoundaryPin || node.isReroute()) continue;
            double updated = Math.round(node.getMachineCount() * factor * 10000.0) / 10000.0;
            node.setMachineCount(Math.max(0.0001, updated));
        }
    }

    /**
     * Expands a Compound Module back into its constituent sub-graph nodes, frames, and N:N connections.
     */
    public static boolean expandModule(CoreModelGraph graph, CoreModelNode moduleNode) {
        if (graph == null || moduleNode == null || !moduleNode.isModule() || moduleNode.getSubGraph() == null) {
            return false;
        }

        CoreModelGraph subGraph = moduleNode.getSubGraph();
        if (subGraph.getNodes().isEmpty()) return false;

        String subPageId = moduleNode.getSubPageId();
        if (subPageId != null && !subPageId.isEmpty()) {
            removeModuleSubPageSafely(subPageId);
        }

        double sumX = 0, sumY = 0;
        int nonPinCount = 0;
        for (CoreModelNode n : subGraph.getNodes()) {
            if (n instanceof CoreModelPorts.BoundaryPin) continue;
            sumX += n.getPosX();
            sumY += n.getPosY();
            nonPinCount++;
        }
        double origCenterX = nonPinCount > 0 ? sumX / nonPinCount : 0;
        double origCenterY = nonPinCount > 0 ? sumY / nonPinCount : 0;

        double offsetX = moduleNode.getPosX() - origCenterX;
        double offsetY = moduleNode.getPosY() - origCenterY;
        double moduleScale = moduleNode.getMachineCount();

        List<CoreModelGraph.ConnectionEdge> currentEdges = new ArrayList<>(graph.getConnections());
        List<CoreModelGraph.ConnectionEdge> rewiredEdges = new ArrayList<>();

        for (CoreModelGraph.ConnectionEdge edge : currentEdges) {
            if (edge.toNodeId().equals(moduleNode.getId())) {
                rewireModuleIncomingEdge(edge, moduleNode, rewiredEdges);
            } else if (edge.fromNodeId().equals(moduleNode.getId())) {
                rewireModuleOutgoingEdge(edge, moduleNode, rewiredEdges);
            } else {
                rewiredEdges.add(edge);
            }
        }

        graph.removeNode(moduleNode);

        for (CoreModelNode n : subGraph.getNodes()) {
            if (n instanceof CoreModelPorts.BoundaryPin) continue;
            n.setPos(n.getPosX() + offsetX, n.getPosY() + offsetY);
            if (moduleScale > 0.0 && Math.abs(moduleScale - 1.0) > 1e-6) {
                n.setMachineCount(n.getMachineCount() * moduleScale);
            }
            graph.addNode(n);
        }

        for (CoreModelGraph.ConnectionEdge edge : subGraph.getConnections()) {
            CoreModelNode from = subGraph.findNodeById(edge.fromNodeId());
            CoreModelNode to = subGraph.findNodeById(edge.toNodeId());
            if (from instanceof CoreModelPorts.BoundaryPin || to instanceof CoreModelPorts.BoundaryPin) continue;
            rewiredEdges.add(edge);
        }

        graph.clearConnections();
        graph.addConnections(rewiredEdges);

        for (CoreModelBox f : subGraph.getFrames()) {
            f.moveBy(offsetX, offsetY);
            graph.addFrame(f);
        }

        for (CoreModelBox.Note note : subGraph.getStickyNotes()) {
            note.moveBy(offsetX, offsetY);
            graph.addStickyNote(note);
        }

        return true;
    }

    private static void rewireModuleIncomingEdge(CoreModelGraph.ConnectionEdge edge, CoreModelNode moduleNode, List<CoreModelGraph.ConnectionEdge> rewiredEdges) {
        int mInIdx = edge.inputIndex();
        if (mInIdx >= moduleNode.getModuleInputOrigins().size()) return;
        List<CoreModelNode.PortOrigin> origins = moduleNode.getModuleInputOrigins().get(mInIdx);
        for (CoreModelNode.PortOrigin orig : origins) {
            rewiredEdges.add(new CoreModelGraph.ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), orig.internalNodeId(), orig.internalPortIndex(), edge.fixedFlowLimit(), edge.priority()));
        }
    }

    private static void rewireModuleOutgoingEdge(CoreModelGraph.ConnectionEdge edge, CoreModelNode moduleNode, List<CoreModelGraph.ConnectionEdge> rewiredEdges) {
        int mOutIdx = edge.outputIndex();
        if (mOutIdx >= moduleNode.getModuleOutputOrigins().size()) return;
        List<CoreModelNode.PortOrigin> origins = moduleNode.getModuleOutputOrigins().get(mOutIdx);
        for (CoreModelNode.PortOrigin orig : origins) {
            rewiredEdges.add(new CoreModelGraph.ConnectionEdge(orig.internalNodeId(), orig.internalPortIndex(), edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority()));
        }
    }

    /**
     * Adds module input and output pins to a sub-page after the module was created.
     * Grouping only creates pins once, so machines added later (or deleted pins) would otherwise need a full regroup.
     */
    public static final class BoundaryPins {

        private static final double INPUT_PIN_OFFSET = 80.0;
        private static final double OUTPUT_PIN_OFFSET = 48.0;
        private static final double PIN_SPACING = 48.0;

        private BoundaryPins() {}

        /**
         * What was added, so the caller can record it as one undo step.
         */
        public record Added(List<CoreModelNode> pins, List<CoreModelGraph.ConnectionEdge> edges) {
            public boolean isEmpty() {
                return edges.isEmpty();
            }
        }

        /**
         * Gives every unwired slot a pin. Slots that already have a wire, are hidden or are voided are left alone.
         */
        public static Added addMissing(CoreModelGraph subGraph) {
            Added added = new Added(new ArrayList<>(), new ArrayList<>());
            if (subGraph == null) return added;
            for (CoreModelNode node : List.copyOf(subGraph.getNodes())) {
                if (!isMachine(node)) continue;
                for (int i = 0; i < node.getInputs().size(); i++) {
                    if (!node.isInputPortHidden(i) && !isWired(subGraph, node, true, i)) {
                        connectPin(subGraph, node, true, i, added);
                    }
                }
                for (int i = 0; i < node.getOutputs().size(); i++) {
                    if (!node.isOutputPortHidden(i) && !node.isOutputPortVoided(i) && !isWired(subGraph, node, false, i)) {
                        connectPin(subGraph, node, false, i, added);
                    }
                }
            }
            return added;
        }

        /**
         * Gives one slot a pin, even when it is already wired to another machine.
         */
        public static Added addForPort(CoreModelGraph subGraph, CoreModelNode node, boolean isInput, int portIndex) {
            Added added = new Added(new ArrayList<>(), new ArrayList<>());
            if (subGraph == null || !isMachine(node) || portIndex < 0) return added;
            int portCount = isInput ? node.getInputs().size() : node.getOutputs().size();
            if (portIndex >= portCount || hasPin(subGraph, node, isInput, portIndex)) return added;
            connectPin(subGraph, node, isInput, portIndex, added);
            return added;
        }

        public static boolean hasPin(CoreModelGraph subGraph, CoreModelNode node, boolean isInput, int portIndex) {
            for (CoreModelGraph.ConnectionEdge edge : subGraph.getConnections()) {
                if (!touchesPort(edge, node, isInput, portIndex)) continue;
                CoreModelNode other = subGraph.findNodeById(isInput ? edge.fromNodeId() : edge.toNodeId());
                if (other != null && other.isBoundaryPin()) return true;
            }
            return false;
        }

        private static boolean isMachine(CoreModelNode node) {
            return node != null && !node.isReroute() && !node.isBoundaryPin();
        }

        private static boolean isWired(CoreModelGraph subGraph, CoreModelNode node, boolean isInput, int portIndex) {
            for (CoreModelGraph.ConnectionEdge edge : subGraph.getConnections()) {
                if (touchesPort(edge, node, isInput, portIndex)) return true;
            }
            return false;
        }

        private static boolean touchesPort(CoreModelGraph.ConnectionEdge edge, CoreModelNode node, boolean isInput, int portIndex) {
            return isInput
                    ? edge.toNodeId().equals(node.getId()) && edge.inputIndex() == portIndex
                    : edge.fromNodeId().equals(node.getId()) && edge.outputIndex() == portIndex;
        }

        private static void connectPin(CoreModelGraph subGraph, CoreModelNode node, boolean isInput, int portIndex, Added added) {
            CoreModelRecipe.Stack stack = isInput ? node.getInputs().get(portIndex) : node.getOutputs().get(portIndex);
            if (stack == null || stack.getId() == null) return;

            CoreModelNode pin = findPin(subGraph, stack, isInput);
            if (pin == null) {
                double rate = isInput ? node.getInputSlotRate(portIndex, false) : node.getOutputSlotRate(portIndex, false);
                pin = createPin(subGraph, stack.withAmount(rate), isInput);
                added.pins().add(pin);
            }
            CoreModelGraph.ConnectionEdge edge = isInput
                    ? new CoreModelGraph.ConnectionEdge(pin.getId(), 0, node.getId(), portIndex)
                    : new CoreModelGraph.ConnectionEdge(node.getId(), portIndex, pin.getId(), 0);
            subGraph.addConnection(edge);
            added.edges().add(edge);
        }

        private static CoreModelNode findPin(CoreModelGraph subGraph, CoreModelRecipe.Stack stack, boolean isInput) {
            for (CoreModelNode node : subGraph.getNodes()) {
                if (isPinOnSide(node, isInput) && stack.equals(node.asBoundaryPin().getBoundIngredient())) return node;
            }
            return null;
        }

        private static boolean isPinOnSide(CoreModelNode node, boolean isInput) {
            return node != null && node.isBoundaryPin()
                    && (node.asBoundaryPin().getDirection() == CoreModelPorts.BoundaryPin.PinDirection.INPUT) == isInput;
        }

        private static CoreModelNode createPin(CoreModelGraph subGraph, CoreModelRecipe.Stack stack, boolean isInput) {
            String id = UUID.randomUUID().toString();
            CoreModelNode pin = isInput
                    ? new CoreModelPorts.ModuleInput(id, stack.getDisplayName(), stack)
                    : new CoreModelPorts.ModuleOutput(id, stack.getDisplayName(), stack);
            placePin(subGraph, pin, isInput);
            subGraph.addNode(pin);
            return pin;
        }

        /**
         * Inputs line up left of the machines and outputs right of them, below any pin already on that side.
         */
        private static void placePin(CoreModelGraph subGraph, CoreModelNode pin, boolean isInput) {
            double minX = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double nextY = Double.MAX_VALUE;
            double lowestPinY = -Double.MAX_VALUE;
            for (CoreModelNode node : subGraph.getNodes()) {
                if (isPinOnSide(node, isInput)) lowestPinY = Math.max(lowestPinY, node.getPosY());
                if (node.isBoundaryPin()) continue;
                minX = Math.min(minX, node.getPosX());
                maxX = Math.max(maxX, node.getPosX() + node.getCardWidth());
                nextY = Math.min(nextY, node.getPosY());
            }
            if (lowestPinY > -Double.MAX_VALUE) nextY = lowestPinY + PIN_SPACING;
            pin.setPos(isInput ? minX - INPUT_PIN_OFFSET : maxX + OUTPUT_PIN_OFFSET, nextY);
        }
    }
}
