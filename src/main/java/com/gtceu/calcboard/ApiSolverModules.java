package com.gtceu.calcboard;

import java.util.*;

/**
 * Handles Compound Module packing, external wire rewiring, and sub-graph expansion for ApiModelGraph.
 */
public final class ApiSolverModules {

    private ApiSolverModules() {}

    public static int calculateNestingDepth(ApiStoragePages.Page page) {
        if (page == null) return 0;
        int depth = 0;
        Set<String> visited = new HashSet<>();
        visited.add(page.getId());
        String curParentId = page.getParentPageId();
        while (curParentId != null && !curParentId.isEmpty() && !visited.contains(curParentId)) {
            visited.add(curParentId);
            depth++;
            ApiStoragePages.Page parent = com.gtceu.calcboard.ApiStorage.PageRegistry.resolvePage(curParentId);
            if (parent != null) {
                curParentId = parent.getParentPageId();
            } else {
                break;
            }
        }
        return depth;
    }

    public static ApiStoragePages.Page findPageForGraph(ApiModelGraph graph) {
        if (graph == null) return null;
        return com.gtceu.calcboard.ApiStorage.PageRegistry.findPageForGraph(graph);
    }

    public static void removeModuleSubPageSafely(String subPageId) {
        if (subPageId == null || subPageId.isEmpty()) return;
        com.gtceu.calcboard.ApiStorage.PageRegistry.removeModuleSubPage(subPageId);
    }

    /**
     * Groups selected nodes (or all nodes if targetNodeIds is null/empty) into a single Compound Module node.
     */
    public static ApiModelNode groupIntoModule(ApiModelGraph graph, Set<String> targetNodeIds, String moduleName) {
        return groupIntoModule(graph, targetNodeIds, moduleName, null);
    }

    public static ApiModelNode groupIntoModule(ApiModelGraph graph, Set<String> targetNodeIds, String moduleName, ApiModelBox primaryFrame) {
        if (graph == null) return null;

        ApiStoragePages.Page parentPage = findPageForGraph(graph);
        if (parentPage != null && calculateNestingDepth(parentPage) >= 3) {
            return null;
        }

        List<ApiModelNode> selectedNodes = new ArrayList<>();
        if (targetNodeIds != null && !targetNodeIds.isEmpty()) {
            for (ApiModelNode n : graph.getNodes()) {
                if (targetNodeIds.contains(n.getId())) {
                    selectedNodes.add(n);
                }
            }
        } else {
            selectedNodes.addAll(graph.getNodes());
        }

        if (selectedNodes.isEmpty()) return null;

        ApiSolver.computeSummary(graph);

        Set<String> selectedIdSet = new HashSet<>();
        for (ApiModelNode n : selectedNodes) selectedIdSet.add(n.getId());

        ApiModelGraph subGraph = buildSubGraph(selectedNodes, graph.getConnections(), selectedIdSet);
        ApiSolverSummary.Balance summary = ApiSolver.computeSummaryPreservingEfficiencies(subGraph);

        ApiModelNode moduleNode = createModuleNode(selectedNodes, summary, moduleName, subGraph);
        transferFramesAndNotes(graph, subGraph, primaryFrame, selectedNodes, selectedIdSet);

        List<ApiModelGraph.ConnectionEdge> externalEdges = new ArrayList<>();
        allocateModulePortsAndRewireEdges(graph, subGraph, selectedNodes, selectedIdSet, summary, moduleNode, externalEdges);

        String subPageId = UUID.randomUUID().toString();
        String subPageTitle = moduleName != null && !moduleName.trim().isEmpty() ? moduleName.trim() : "Compound Module";
        String parentId = parentPage != null ? parentPage.getId() : "";

        moduleNode.setSubPageId(subPageId);
        com.gtceu.calcboard.ApiStorage.PageRegistry.addModuleSubPage(subPageId, subPageTitle, subGraph, parentId, moduleNode.getId());

        updateGraphWithModule(graph, selectedNodes, moduleNode, externalEdges);
        return moduleNode;
    }


    public static ApiModelNode compressToVirtualModule(ApiModelGraph graph, Set<String> targetNodeIds, String moduleName) {
        if (graph == null || targetNodeIds == null || targetNodeIds.isEmpty()) {
            return null;
        }

        List<ApiModelNode> selectedNodes = new ArrayList<>();
        for (ApiModelNode n : graph.getNodes()) {
            if (targetNodeIds.contains(n.getId())) {
                selectedNodes.add(n);
            }
        }
        if (selectedNodes.isEmpty()) {
            return null;
        }

        ApiSolver.computeSummary(graph);

        Set<String> selectedIdSet = new HashSet<>(targetNodeIds);
        ApiModelGraph subGraph = buildSubGraph(selectedNodes, graph.getConnections(), selectedIdSet);
        ApiSolverSummary.Balance summary = ApiSolver.computeSummaryPreservingEfficiencies(subGraph);

        ApiModelNode moduleNode = createModuleNode(selectedNodes, summary, moduleName, subGraph);

        List<ApiModelGraph.ConnectionEdge> externalEdges = new ArrayList<>();
        allocateModulePortsAndRewireEdges(graph, subGraph, selectedNodes, selectedIdSet, summary, moduleNode, externalEdges);

        updateGraphWithModule(graph, selectedNodes, moduleNode, externalEdges);
        return moduleNode;
    }

    private record PortKey(String nodeId, int portIndex) {}

    private static ApiModelGraph buildSubGraph(List<ApiModelNode> selectedNodes, List<ApiModelGraph.ConnectionEdge> edges, Set<String> selectedIdSet) {
        ApiModelGraph subGraph = new ApiModelGraph();
        for (ApiModelNode n : selectedNodes) {
            subGraph.addNode(n);
        }
        for (ApiModelGraph.ConnectionEdge edge : edges) {
            if (selectedIdSet.contains(edge.fromNodeId()) && selectedIdSet.contains(edge.toNodeId())) {
                subGraph.addConnection(edge);
            }
        }
        return subGraph;
    }

    private static ApiModelNode createModuleNode(List<ApiModelNode> selectedNodes, ApiSolverSummary.Balance summary, String moduleName, ApiModelGraph subGraph) {
        double sumX = 0, sumY = 0;
        for (ApiModelNode n : selectedNodes) {
            sumX += n.getPosX();
            sumY += n.getPosY();
        }
        double centerX = sumX / selectedNodes.size();
        double centerY = sumY / selectedNodes.size();

        String name = (moduleName != null && !moduleName.trim().isEmpty()) ? moduleName.trim() : "Compound Module";
        double baseEUt = Math.max(1.0, Math.abs(summary.totalEUt()));
        boolean isGen = summary.totalEUt() < -0.001;
        ApiModelTypes.Voltage tier = summary.highestVoltageTier();

        ApiModelNode moduleNode = ApiModelNode.create(name, 20.0, baseEUt, tier);
        moduleNode.setModule(true);
        moduleNode.setSubGraph(subGraph);
        moduleNode.setContainedMachineCount(summary.totalMachineCount());
        moduleNode.setGenerator(isGen);
        moduleNode.setPos(centerX, centerY);
        moduleNode.setCardWidth(230);
        return moduleNode;
    }

    private static void transferFramesAndNotes(
            ApiModelGraph graph,
            ApiModelGraph subGraph,
            ApiModelBox primaryFrame,
            List<ApiModelNode> selectedNodes,
            Set<String> selectedIdSet
    ) {
        List<ApiModelBox> capturedFrames = new ArrayList<>();
        if (primaryFrame != null) {
            capturedFrames.add(primaryFrame);
            for (ApiModelBox f : graph.getFrames()) {
                if (!f.equals(primaryFrame) && isFrameStrictlyInside(f, primaryFrame)) {
                    capturedFrames.add(f);
                }
            }
        } else {
            List<ApiModelBox> candidateFrames = findCandidateFrames(graph, selectedIdSet);
            collectCapturedFramesFromCandidates(candidateFrames, capturedFrames);
        }

        Set<ApiModelBox.Note> capturedNotes = new HashSet<>();
        for (ApiModelBox f : capturedFrames) {
            capturedNotes.addAll(f.getEnclosedNotes(graph));
        }

        if (!selectedNodes.isEmpty()) {
            capturedNotes.addAll(findSpatiallyEnclosedNotes(graph, selectedNodes));
        }

        for (ApiModelBox f : capturedFrames) {
            graph.removeFrame(f);
            subGraph.addFrame(f);
        }
        for (ApiModelBox.Note note : capturedNotes) {
            graph.removeStickyNote(note);
            subGraph.addStickyNote(note);
        }
    }

    private static void collectCapturedFramesFromCandidates(List<ApiModelBox> candidateFrames, List<ApiModelBox> capturedFrames) {
        if (candidateFrames.isEmpty()) return;
        ApiModelBox tightestFrame = findTightestFrame(candidateFrames);
        if (tightestFrame == null) return;

        capturedFrames.add(tightestFrame);
        for (ApiModelBox cf : candidateFrames) {
            if (!cf.equals(tightestFrame) && isFrameStrictlyInside(cf, tightestFrame)) {
                capturedFrames.add(cf);
            }
        }
    }

    private static boolean isFrameStrictlyInside(ApiModelBox inner, ApiModelBox outer) {
        return inner.getPosX() >= outer.getPosX() - 5
                && inner.getPosY() >= outer.getPosY() - 5
                && inner.getPosX() + inner.getWidth() <= outer.getPosX() + outer.getWidth() + 5
                && inner.getPosY() + inner.getHeight() <= outer.getPosY() + outer.getHeight() + 5;
    }

    private static List<ApiModelBox> findCandidateFrames(ApiModelGraph graph, Set<String> selectedIdSet) {
        List<ApiModelBox> candidateFrames = new ArrayList<>();
        for (ApiModelBox f : graph.getFrames()) {
            List<ApiModelNode> enclosed = f.getEnclosedNodes(graph);
            if (!enclosed.isEmpty() && isAllEnclosedNodesSelected(enclosed, selectedIdSet)) {
                candidateFrames.add(f);
            }
        }
        return candidateFrames;
    }

    private static boolean isAllEnclosedNodesSelected(List<ApiModelNode> enclosed, Set<String> selectedIdSet) {
        for (ApiModelNode n : enclosed) {
            if (!selectedIdSet.contains(n.getId())) {
                return false;
            }
        }
        return true;
    }

    private static ApiModelBox findTightestFrame(List<ApiModelBox> frames) {
        ApiModelBox tightest = null;
        double minArea = Double.MAX_VALUE;
        for (ApiModelBox f : frames) {
            double area = f.getWidth() * f.getHeight();
            if (area < minArea) {
                minArea = area;
                tightest = f;
            }
        }
        return tightest;
    }

    private static Set<ApiModelBox.Note> findSpatiallyEnclosedNotes(ApiModelGraph graph, List<ApiModelNode> selectedNodes) {
        Set<ApiModelBox.Note> notes = new HashSet<>();
        double selMinX = Double.MAX_VALUE, selMinY = Double.MAX_VALUE;
        double selMaxX = -Double.MAX_VALUE, selMaxY = -Double.MAX_VALUE;
        for (ApiModelNode n : selectedNodes) {
            selMinX = Math.min(selMinX, n.getPosX());
            selMinY = Math.min(selMinY, n.getPosY());
            selMaxX = Math.max(selMaxX, n.getPosX() + n.getCardWidth());
            selMaxY = Math.max(selMaxY, n.getPosY() + (n.getCardHeight() > 0 ? n.getCardHeight() : 160));
        }
        for (ApiModelBox.Note note : graph.getStickyNotes()) {
            if (note.getPosX() >= selMinX - 10 && note.getPosY() >= selMinY - 10
                    && note.getPosX() + note.getWidth() <= selMaxX + 10
                    && note.getPosY() + note.getHeight() <= selMaxY + 10) {
                notes.add(note);
            }
        }
        return notes;
    }

    private static void allocateModulePortsAndRewireEdges(
            ApiModelGraph graph,
            ApiModelGraph subGraph,
            List<ApiModelNode> selectedNodes,
            Set<String> selectedIdSet,
            ApiSolverSummary.Balance summary,
            ApiModelNode moduleNode,
            List<ApiModelGraph.ConnectionEdge> externalEdges
    ) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (ApiModelNode n : selectedNodes) {
            minX = Math.min(minX, n.getPosX());
            minY = Math.min(minY, n.getPosY());
            maxX = Math.max(maxX, n.getPosX() + (n.getCardWidth() > 0 ? n.getCardWidth() : 180));
            maxY = Math.max(maxY, n.getPosY() + (n.getCardHeight() > 0 ? n.getCardHeight() : 160));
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

        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromSelected = selectedIdSet.contains(edge.fromNodeId());
            boolean toSelected = selectedIdSet.contains(edge.toNodeId());
            if (!fromSelected && !toSelected) {
                externalEdges.add(edge);
            }
        }
    }

    private static void allocateIncomingBoundaryPorts(
            ApiModelGraph graph,
            ApiModelGraph subGraph,
            ApiModelNode moduleNode,
            Set<String> selectedIdSet,
            Map<PortKey, Integer> inPortMap,
            List<ApiModelGraph.ConnectionEdge> externalEdges,
            double minX, double minY
    ) {
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromSelected = selectedIdSet.contains(edge.fromNodeId());
            boolean toSelected = selectedIdSet.contains(edge.toNodeId());
            if (!fromSelected && toSelected) {
                processIncomingBoundaryEdge(graph, subGraph, moduleNode, edge, inPortMap, externalEdges, minX, minY);
            }
        }
    }

    private static void processIncomingBoundaryEdge(
            ApiModelGraph graph,
            ApiModelGraph subGraph,
            ApiModelNode moduleNode,
            ApiModelGraph.ConnectionEdge edge,
            Map<PortKey, Integer> inPortMap,
            List<ApiModelGraph.ConnectionEdge> externalEdges,
            double minX,
            double minY
    ) {
        PortKey key = new PortKey(edge.toNodeId(), edge.inputIndex());
        int modulePortIdx;
        if (!inPortMap.containsKey(key)) {
            ApiModelNode targetNode = graph.findNodeById(edge.toNodeId());
            if (targetNode == null || edge.inputIndex() >= targetNode.getInputs().size()) {
                return;
            }
            modulePortIdx = createModuleInputPortAndPin(graph, subGraph, moduleNode, targetNode, edge, inPortMap, key, minX, minY);
        } else {
            modulePortIdx = inPortMap.get(key);
        }
        externalEdges.add(new ApiModelGraph.ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), moduleNode.getId(), modulePortIdx, edge.fixedFlowLimit(), edge.priority()));
    }

    private static int createModuleInputPortAndPin(
            ApiModelGraph graph,
            ApiModelGraph subGraph,
            ApiModelNode moduleNode,
            ApiModelNode targetNode,
            ApiModelGraph.ConnectionEdge edge,
            Map<PortKey, Integer> inPortMap,
            PortKey key,
            double minX,
            double minY
    ) {
        ApiModelRecipe.Stack orig = targetNode.getInputs().get(edge.inputIndex());
        double reqRate = determineIncomingBoundaryRate(graph, subGraph, targetNode, edge);
        ApiModelRecipe.Stack portStack = orig.isFluid()
                ? ApiModelRecipe.Stack.fluid(orig.getId(), orig.getDisplayName(), reqRate, 1.0)
                : ApiModelRecipe.Stack.item(orig.getId(), orig.getDisplayName(), reqRate, 1.0);
        int modulePortIdx = moduleNode.getInputs().size();
        moduleNode.addInput(portStack);
        moduleNode.getModuleInputOrigins().add(new ArrayList<>(List.of(
                new ApiModelNode.PortOrigin(edge.toNodeId(), edge.inputIndex())
        )));
        inPortMap.put(key, modulePortIdx);

        ApiModelPorts.ModuleInput inPin = new ApiModelPorts.ModuleInput(UUID.randomUUID().toString(), orig.getDisplayName(), portStack.copy());
        inPin.setPos(minX - 80, minY + modulePortIdx * 48);
        subGraph.addNode(inPin);
        subGraph.addConnection(new ApiModelGraph.ConnectionEdge(inPin.getId(), 0, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority()));
        moduleNode.getInputPinNodeIds().add(inPin.getId());
        return modulePortIdx;
    }

    private static double determineIncomingBoundaryRate(ApiModelGraph graph, ApiModelGraph subGraph, ApiModelNode targetNode, ApiModelGraph.ConnectionEdge edge) {
        if (edge.fixedFlowLimit() > 0.0) {
            return edge.fixedFlowLimit();
        }
        if (targetNode.isReroute()) {
            return ApiSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, null);
        }
        var stats = ApiSolver.getInputPortStats(subGraph, targetNode, edge.inputIndex());
        double suppliedInternally = stats != null ? stats.connectedRate() : 0.0;
        double totalDemand = targetNode.getInputSlotRate(edge.inputIndex(), false);
        return Math.max(0.0, totalDemand - suppliedInternally);
    }

    private static void allocateOutgoingBoundaryPorts(
            ApiModelGraph graph,
            ApiModelGraph subGraph,
            ApiModelNode moduleNode,
            Set<String> selectedIdSet,
            Map<PortKey, Integer> outPortMap,
            List<ApiModelGraph.ConnectionEdge> externalEdges,
            double maxX, double minY
    ) {
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromSelected = selectedIdSet.contains(edge.fromNodeId());
            boolean toSelected = selectedIdSet.contains(edge.toNodeId());
            if (fromSelected && !toSelected) {
                processOutgoingBoundaryEdge(graph, subGraph, moduleNode, edge, outPortMap, externalEdges, maxX, minY);
            }
        }
    }

    private static void processOutgoingBoundaryEdge(
            ApiModelGraph graph,
            ApiModelGraph subGraph,
            ApiModelNode moduleNode,
            ApiModelGraph.ConnectionEdge edge,
            Map<PortKey, Integer> outPortMap,
            List<ApiModelGraph.ConnectionEdge> externalEdges,
            double maxX,
            double minY
    ) {
        PortKey key = new PortKey(edge.fromNodeId(), edge.outputIndex());
        int modulePortIdx;
        if (!outPortMap.containsKey(key)) {
            ApiModelNode sourceNode = graph.findNodeById(edge.fromNodeId());
            if (sourceNode == null || edge.outputIndex() >= sourceNode.getOutputs().size()) {
                return;
            }
            modulePortIdx = createModuleOutputPortAndPin(graph, subGraph, moduleNode, sourceNode, edge, outPortMap, key, maxX, minY);
        } else {
            modulePortIdx = outPortMap.get(key);
        }
        externalEdges.add(new ApiModelGraph.ConnectionEdge(moduleNode.getId(), modulePortIdx, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority()));
    }

    private static int createModuleOutputPortAndPin(
            ApiModelGraph graph,
            ApiModelGraph subGraph,
            ApiModelNode moduleNode,
            ApiModelNode sourceNode,
            ApiModelGraph.ConnectionEdge edge,
            Map<PortKey, Integer> outPortMap,
            PortKey key,
            double maxX,
            double minY
    ) {
        ApiModelRecipe.Stack orig = sourceNode.getOutputs().get(edge.outputIndex());
        double prodRate = determineOutgoingBoundaryRate(graph, subGraph, sourceNode, edge);
        ApiModelRecipe.Stack portStack = orig.isFluid()
                ? ApiModelRecipe.Stack.fluid(orig.getId(), orig.getDisplayName(), prodRate, 1.0)
                : ApiModelRecipe.Stack.item(orig.getId(), orig.getDisplayName(), prodRate, 1.0);
        int modulePortIdx = moduleNode.getOutputs().size();
        moduleNode.addOutput(portStack);
        moduleNode.getModuleOutputOrigins().add(new ArrayList<>(List.of(
                new ApiModelNode.PortOrigin(edge.fromNodeId(), edge.outputIndex())
        )));
        outPortMap.put(key, modulePortIdx);

        ApiModelPorts.ModuleOutput outPin = new ApiModelPorts.ModuleOutput(UUID.randomUUID().toString(), orig.getDisplayName(), portStack.copy());
        outPin.setPos(maxX + 48, minY + modulePortIdx * 48);
        subGraph.addNode(outPin);
        subGraph.addConnection(new ApiModelGraph.ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), outPin.getId(), 0, edge.fixedFlowLimit(), edge.priority()));
        moduleNode.getOutputPinNodeIds().add(outPin.getId());
        return modulePortIdx;
    }

    private static double determineOutgoingBoundaryRate(ApiModelGraph graph, ApiModelGraph subGraph, ApiModelNode sourceNode, ApiModelGraph.ConnectionEdge edge) {
        if (edge.fixedFlowLimit() > 0.0) {
            return edge.fixedFlowLimit();
        }
        if (sourceNode.isReroute()) {
            return ApiSolverLinear.Matrix.getEdgeAllocatedFlow(graph, edge, null);
        }
        var stats = ApiSolver.getOutputPortStats(subGraph, sourceNode, edge.outputIndex());
        double demandedInternally = stats != null ? stats.connectedRate() : 0.0;
        double totalProduction = sourceNode.getOutputSlotRate(edge.outputIndex(), false);
        return Math.max(0.0, totalProduction - demandedInternally);
    }

    private static void allocateUnconnectedNetInputs(
            ApiModelGraph subGraph,
            List<ApiModelNode> selectedNodes,
            ApiModelNode moduleNode,
            Map<PortKey, Integer> inPortMap,
            double minX, double minY
    ) {
        Map<ApiModelRecipe.Stack, Double> unallocatedDemandMap = new LinkedHashMap<>();
        Map<ApiModelRecipe.Stack, List<ApiModelNode.PortOrigin>> originsMap = new LinkedHashMap<>();

        for (ApiModelNode sn : selectedNodes) {
            if (sn.isReroute()) continue;
            for (int pInIdx = 0; pInIdx < sn.getInputs().size(); pInIdx++) {
                PortKey key = new PortKey(sn.getId(), pInIdx);
                if (inPortMap.containsKey(key)) continue;

                ApiModelRecipe.Stack orig = sn.getInputs().get(pInIdx);
                double req = sn.getInputSlotRate(pInIdx, false);
                var stats = ApiSolver.getInputPortStats(subGraph, sn, pInIdx);
                double suppliedInternally = stats != null ? stats.connectedRate() : 0.0;
                double remainingDemand = Math.max(0.0, req - suppliedInternally);

                if (remainingDemand > 0.0001) {
                    unallocatedDemandMap.merge(orig, remainingDemand, Double::sum);
                    originsMap.computeIfAbsent(orig, k -> new ArrayList<>()).add(new ApiModelNode.PortOrigin(sn.getId(), pInIdx));
                }
            }
        }

        for (Map.Entry<ApiModelRecipe.Stack, Double> entry : unallocatedDemandMap.entrySet()) {
            ApiModelRecipe.Stack original = entry.getKey();
            double ratePerSec = entry.getValue();
            List<ApiModelNode.PortOrigin> origins = originsMap.getOrDefault(original, Collections.emptyList());

            ApiModelRecipe.Stack netIn = original.isFluid()
                    ? ApiModelRecipe.Stack.fluid(original.getId(), original.getDisplayName(), ratePerSec, 1.0)
                    : ApiModelRecipe.Stack.item(original.getId(), original.getDisplayName(), ratePerSec, 1.0);
            int modulePortIdx = moduleNode.getInputs().size();
            moduleNode.addInput(netIn);
            moduleNode.getModuleInputOrigins().add(origins);

            ApiModelPorts.ModuleInput inPin = new ApiModelPorts.ModuleInput(UUID.randomUUID().toString(), original.getDisplayName(), netIn.copy());
            inPin.setPos(minX - 80, minY + modulePortIdx * 48);
            subGraph.addNode(inPin);
            for (ApiModelNode.PortOrigin orig : origins) {
                subGraph.addConnection(new ApiModelGraph.ConnectionEdge(inPin.getId(), 0, orig.internalNodeId(), orig.internalPortIndex(), 0.0, 0));
            }
            moduleNode.getInputPinNodeIds().add(inPin.getId());
        }
    }

    private static void allocateUnconnectedNetOutputs(
            ApiModelGraph subGraph,
            List<ApiModelNode> selectedNodes,
            ApiModelNode moduleNode,
            Map<PortKey, Integer> outPortMap,
            double maxX, double minY
    ) {
        Map<ApiModelRecipe.Stack, Double> unallocatedSurplusMap = new LinkedHashMap<>();
        Map<ApiModelRecipe.Stack, List<ApiModelNode.PortOrigin>> originsMap = new LinkedHashMap<>();

        for (ApiModelNode sn : selectedNodes) {
            if (sn.isReroute()) continue;
            for (int pOutIdx = 0; pOutIdx < sn.getOutputs().size(); pOutIdx++) {
                PortKey key = new PortKey(sn.getId(), pOutIdx);
                if (outPortMap.containsKey(key)) continue;
                if (sn.isOutputPortVoided(pOutIdx)) continue;

                ApiModelRecipe.Stack orig = sn.getOutputs().get(pOutIdx);
                double prod = sn.getOutputSlotRate(pOutIdx, false);
                var stats = ApiSolver.getOutputPortStats(subGraph, sn, pOutIdx);
                double demandedInternally = stats != null ? stats.connectedRate() : 0.0;
                double remainingSurplus = Math.max(0.0, prod - demandedInternally);

                if (remainingSurplus > 0.0001) {
                    unallocatedSurplusMap.merge(orig, remainingSurplus, Double::sum);
                    originsMap.computeIfAbsent(orig, k -> new ArrayList<>()).add(new ApiModelNode.PortOrigin(sn.getId(), pOutIdx));
                }
            }
        }

        for (Map.Entry<ApiModelRecipe.Stack, Double> entry : unallocatedSurplusMap.entrySet()) {
            ApiModelRecipe.Stack original = entry.getKey();
            double ratePerSec = entry.getValue();
            List<ApiModelNode.PortOrigin> origins = originsMap.getOrDefault(original, Collections.emptyList());

            ApiModelRecipe.Stack netOut = original.isFluid()
                    ? ApiModelRecipe.Stack.fluid(original.getId(), original.getDisplayName(), ratePerSec, 1.0)
                    : ApiModelRecipe.Stack.item(original.getId(), original.getDisplayName(), ratePerSec, 1.0);
            int modulePortIdx = moduleNode.getOutputs().size();
            moduleNode.addOutput(netOut);
            moduleNode.getModuleOutputOrigins().add(origins);

            ApiModelPorts.ModuleOutput outPin = new ApiModelPorts.ModuleOutput(UUID.randomUUID().toString(), original.getDisplayName(), netOut.copy());
            outPin.setPos(maxX + 48, minY + modulePortIdx * 48);
            subGraph.addNode(outPin);
            for (ApiModelNode.PortOrigin orig : origins) {
                subGraph.addConnection(new ApiModelGraph.ConnectionEdge(orig.internalNodeId(), orig.internalPortIndex(), outPin.getId(), 0, 0.0, 0));
            }
            moduleNode.getOutputPinNodeIds().add(outPin.getId());
        }
    }

    private static void updateGraphWithModule(
            ApiModelGraph graph,
            List<ApiModelNode> selectedNodes,
            ApiModelNode moduleNode,
            List<ApiModelGraph.ConnectionEdge> externalEdges
    ) {
        for (ApiModelNode n : selectedNodes) {
            graph.removeNode(n);
        }
        graph.addNode(moduleNode);
        graph.clearConnections();
        graph.addConnections(externalEdges);
    }

    public static void syncModulePortsFromSubPage(ApiModelNode moduleNode, ApiStoragePages.Page subPage) {
        if (moduleNode == null || subPage == null) return;
        List<String> inputPinsBefore = List.copyOf(moduleNode.getInputPinNodeIds());
        List<String> outputPinsBefore = List.copyOf(moduleNode.getOutputPinNodeIds());
        syncModulePortsFromSubGraph(moduleNode, subPage.getGraph());

        ApiStoragePages.Page parentPage = com.gtceu.calcboard.ApiStorage.PageRegistry.resolvePage(subPage.getParentPageId());
        if (parentPage != null) {
            rewireMovedModulePorts(parentPage.getGraph(), moduleNode, inputPinsBefore, outputPinsBefore);
        }
    }

    /**
     * Refreshes the module card on the parent page after its sub-page gained or lost pins.
     */
    public static void syncParentModule(ApiStoragePages.Page subPage) {
        if (subPage == null || !subPage.isModuleSubPage()) return;
        ApiStoragePages.Page parentPage = com.gtceu.calcboard.ApiStorage.PageRegistry.resolvePage(subPage.getParentPageId());
        if (parentPage == null) return;
        syncModulePortsFromSubPage(parentPage.getGraph().findNodeById(subPage.getParentModuleNodeId()), subPage);
    }

    /**
     * Ports follow the height of their pins, so adding or removing a pin shifts the ports below it.
     * Wires on the parent page are moved along with their pin, and dropped when that pin is gone.
     */
    private static void rewireMovedModulePorts(ApiModelGraph parentGraph, ApiModelNode moduleNode, List<String> inputPinsBefore, List<String> outputPinsBefore) {
        List<ApiModelGraph.ConnectionEdge> edges = new ArrayList<>(parentGraph.getConnections());
        List<ApiModelGraph.ConnectionEdge> rewired = new ArrayList<>();
        for (ApiModelGraph.ConnectionEdge edge : edges) {
            boolean entersModule = edge.toNodeId().equals(moduleNode.getId());
            boolean leavesModule = edge.fromNodeId().equals(moduleNode.getId());
            int inputIndex = entersModule ? findMovedPort(edge.inputIndex(), inputPinsBefore, moduleNode.getInputPinNodeIds()) : edge.inputIndex();
            int outputIndex = leavesModule ? findMovedPort(edge.outputIndex(), outputPinsBefore, moduleNode.getOutputPinNodeIds()) : edge.outputIndex();
            if (inputIndex < 0 || outputIndex < 0) continue;
            rewired.add(new ApiModelGraph.ConnectionEdge(edge.fromNodeId(), outputIndex, edge.toNodeId(), inputIndex, edge.fixedFlowLimit(), edge.priority(), edge.weight()));
        }
        if (rewired.equals(edges)) return;
        parentGraph.clearConnections();
        parentGraph.addConnections(rewired);
    }

    private static int findMovedPort(int portIndex, List<String> pinsBefore, List<String> pinsAfter) {
        if (portIndex < 0 || portIndex >= pinsBefore.size()) return portIndex;
        return pinsAfter.indexOf(pinsBefore.get(portIndex));
    }

    public static void syncModulePortsFromSubGraph(ApiModelNode moduleNode, ApiModelGraph subGraph) {
        if (moduleNode == null || subGraph == null) return;

        List<ApiModelNode> inputPins = new ArrayList<>();
        List<ApiModelNode> outputPins = new ArrayList<>();
        for (ApiModelNode n : subGraph.getNodes()) {
            if (n != null && n.isBoundaryPin()) {
                if (n.asBoundaryPin().getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT) {
                    inputPins.add(n);
                } else {
                    outputPins.add(n);
                }
            }
        }

        Comparator<ApiModelNode> pinSorter = Comparator
                .comparingDouble(ApiModelNode::getPosY)
                .thenComparingDouble(ApiModelNode::getPosX);
        inputPins.sort(pinSorter);
        outputPins.sort(pinSorter);

        moduleNode.getInputPinNodeIds().clear();
        for (ApiModelNode pin : inputPins) {
            moduleNode.getInputPinNodeIds().add(pin.getId());
        }

        moduleNode.getOutputPinNodeIds().clear();
        for (ApiModelNode pin : outputPins) {
            moduleNode.getOutputPinNodeIds().add(pin.getId());
        }

        moduleNode.getInputs().clear();
        moduleNode.getModuleInputOrigins().clear();
        for (ApiModelNode pin : inputPins) {
            ApiModelRecipe.Stack bound = pin.asBoundaryPin().getBoundIngredient();
            double demand = calculatePinInternalFlow(subGraph, pin, true);
            if (demand <= 0.0001 && bound != null) {
                demand = bound.getAmount();
            }
            ApiModelRecipe.Stack portStack = bound != null ? bound.withAmount(demand) : ApiModelRecipe.Stack.item(null, pin.asBoundaryPin().getPinLabel(), demand, 1.0);
            moduleNode.addInput(portStack);
            moduleNode.getModuleInputOrigins().add(new ArrayList<>(List.of(new ApiModelNode.PortOrigin(pin.getId(), 0))));
        }

        moduleNode.getOutputs().clear();
        moduleNode.getModuleOutputOrigins().clear();
        for (ApiModelNode pin : outputPins) {
            ApiModelRecipe.Stack bound = pin.asBoundaryPin().getBoundIngredient();
            double supply = calculatePinInternalFlow(subGraph, pin, false);
            if (supply <= 0.0001 && bound != null) {
                supply = bound.getAmount();
            }
            ApiModelRecipe.Stack portStack = bound != null ? bound.withAmount(supply) : ApiModelRecipe.Stack.item(null, pin.asBoundaryPin().getPinLabel(), supply, 1.0);
            moduleNode.addOutput(portStack);
            moduleNode.getModuleOutputOrigins().add(new ArrayList<>(List.of(new ApiModelNode.PortOrigin(pin.getId(), 0))));
        }

        ApiSolverSummary.Balance summary = ApiSolver.computeSummaryPreservingEfficiencies(subGraph);
        moduleNode.setContainedMachineCount(summary.totalMachineCount());
        double baseEUt = Math.max(1.0, Math.abs(summary.totalEUt()));
        moduleNode.setBaseEUt(baseEUt);
        moduleNode.setGenerator(summary.totalEUt() < -0.001);
        moduleNode.setTargetTier(summary.highestVoltageTier());
    }

    private static double calculatePinInternalFlow(ApiModelGraph subGraph, ApiModelNode pin, boolean isInput) {
        if (subGraph == null || pin == null) return 0.0;
        double total = 0.0;
        for (ApiModelGraph.ConnectionEdge edge : subGraph.getConnections()) {
            if (isInput) {
                total += calculateInputPinEdgeFlow(subGraph, pin, edge);
            } else {
                total += calculateOutputPinEdgeFlow(subGraph, pin, edge);
            }
        }
        return total;
    }

    private static double calculateInputPinEdgeFlow(ApiModelGraph subGraph, ApiModelNode pin, ApiModelGraph.ConnectionEdge edge) {
        if (!edge.fromNodeId().equals(pin.getId())) return 0.0;
        ApiModelNode target = subGraph.findNodeById(edge.toNodeId());
        if (target == null || edge.inputIndex() >= target.getInputs().size()) return 0.0;
        if (edge.fixedFlowLimit() > 0.0) return edge.fixedFlowLimit();
        if (target.isReroute()) return ApiSolverLinear.Matrix.getEdgeAllocatedFlow(subGraph, edge, null);

        double otherSupplied = calculateOtherSuppliedToInput(subGraph, pin.getId(), target.getId(), edge.inputIndex());
        return Math.max(0.0, target.getInputSlotRate(edge.inputIndex(), true) - otherSupplied);
    }

    private static double calculateOtherSuppliedToInput(ApiModelGraph subGraph, String pinId, String targetId, int inputIndex) {
        double otherSupplied = 0.0;
        for (ApiModelGraph.ConnectionEdge otherEdge : subGraph.getConnections()) {
            if (otherEdge.toNodeId().equals(targetId) && otherEdge.inputIndex() == inputIndex && !otherEdge.fromNodeId().equals(pinId)) {
                otherSupplied += ApiSolverLinear.Matrix.getEdgeAllocatedFlow(subGraph, otherEdge, null);
            }
        }
        return otherSupplied;
    }

    private static double calculateOutputPinEdgeFlow(ApiModelGraph subGraph, ApiModelNode pin, ApiModelGraph.ConnectionEdge edge) {
        if (!edge.toNodeId().equals(pin.getId())) return 0.0;
        ApiModelNode source = subGraph.findNodeById(edge.fromNodeId());
        if (source == null || edge.outputIndex() >= source.getOutputs().size()) return 0.0;
        if (edge.fixedFlowLimit() > 0.0) return edge.fixedFlowLimit();
        if (source.isReroute()) return ApiSolverLinear.Matrix.getEdgeAllocatedFlow(subGraph, edge, null);

        double otherDemanded = calculateOtherDemandedFromOutput(subGraph, pin.getId(), source.getId(), edge.outputIndex());
        return Math.max(0.0, source.getOutputSlotRate(edge.outputIndex(), true) - otherDemanded);
    }

    private static double calculateOtherDemandedFromOutput(ApiModelGraph subGraph, String pinId, String sourceId, int outputIndex) {
        double otherDemanded = 0.0;
        for (ApiModelGraph.ConnectionEdge otherEdge : subGraph.getConnections()) {
            if (otherEdge.fromNodeId().equals(sourceId) && otherEdge.outputIndex() == outputIndex && !otherEdge.toNodeId().equals(pinId)) {
                otherDemanded += ApiSolverLinear.Matrix.getEdgeAllocatedFlow(subGraph, otherEdge, null);
            }
        }
        return otherDemanded;
    }

    public static void scaleModuleSubPage(ApiModelNode moduleNode, double newCount) {
        if (moduleNode == null || !moduleNode.isModule() || newCount <= 0.0) return;
        double oldCount = moduleNode.getMachineCount();
        if (Math.abs(oldCount - newCount) < 1e-6) return;
        double factor = newCount / Math.max(0.01, oldCount);
        moduleNode.setMachineCount(newCount);

        ApiModelGraph subGraph = moduleNode.getSubGraph();
        if (subGraph == null && !moduleNode.getSubPageId().isEmpty()) {
            ApiStoragePages.Page p = com.gtceu.calcboard.ApiStorage.PageRegistry.resolvePage(moduleNode.getSubPageId());
            if (p != null) {
                scaleGraphInternalNodes(p.getGraph(), factor);
                ApiSolver.computeSummary(p.getGraph());
                syncModulePortsFromSubPage(moduleNode, p);
            }
            return;
        }
        if (subGraph != null) {
            scaleGraphInternalNodes(subGraph, factor);
            ApiSolver.computeSummary(subGraph);
            syncModulePortsFromSubGraph(moduleNode, subGraph);
        }
    }

    private static void scaleGraphInternalNodes(ApiModelGraph graph, double factor) {
        if (graph == null || factor <= 0.0) return;
        for (ApiModelNode node : graph.getNodes()) {
            if (node == null || node instanceof ApiModelPorts.BoundaryPin || node.isReroute()) continue;
            double updated = Math.round(node.getMachineCount() * factor * 10000.0) / 10000.0;
            node.setMachineCount(Math.max(0.0001, updated));
        }
    }

    /**
     * Expands a Compound Module back into its constituent sub-graph nodes, frames, and N:N connections.
     */
    public static boolean expandModule(ApiModelGraph graph, ApiModelNode moduleNode) {
        if (graph == null || moduleNode == null || !moduleNode.isModule() || moduleNode.getSubGraph() == null) {
            return false;
        }

        ApiModelGraph subGraph = moduleNode.getSubGraph();
        if (subGraph.getNodes().isEmpty()) return false;

        String subPageId = moduleNode.getSubPageId();
        if (subPageId != null && !subPageId.isEmpty()) {
            removeModuleSubPageSafely(subPageId);
        }

        double sumX = 0, sumY = 0;
        int nonPinCount = 0;
        for (ApiModelNode n : subGraph.getNodes()) {
            if (n instanceof ApiModelPorts.BoundaryPin) continue;
            sumX += n.getPosX();
            sumY += n.getPosY();
            nonPinCount++;
        }
        double origCenterX = nonPinCount > 0 ? sumX / nonPinCount : 0;
        double origCenterY = nonPinCount > 0 ? sumY / nonPinCount : 0;

        double offsetX = moduleNode.getPosX() - origCenterX;
        double offsetY = moduleNode.getPosY() - origCenterY;
        double moduleScale = moduleNode.getMachineCount();

        List<ApiModelGraph.ConnectionEdge> currentEdges = new ArrayList<>(graph.getConnections());
        List<ApiModelGraph.ConnectionEdge> rewiredEdges = new ArrayList<>();

        for (ApiModelGraph.ConnectionEdge edge : currentEdges) {
            if (edge.toNodeId().equals(moduleNode.getId())) {
                rewireModuleIncomingEdge(edge, moduleNode, rewiredEdges);
            } else if (edge.fromNodeId().equals(moduleNode.getId())) {
                rewireModuleOutgoingEdge(edge, moduleNode, rewiredEdges);
            } else {
                rewiredEdges.add(edge);
            }
        }

        graph.removeNode(moduleNode);

        for (ApiModelNode n : subGraph.getNodes()) {
            if (n instanceof ApiModelPorts.BoundaryPin) continue;
            n.setPos(n.getPosX() + offsetX, n.getPosY() + offsetY);
            if (moduleScale > 0.0 && Math.abs(moduleScale - 1.0) > 1e-6) {
                n.setMachineCount(n.getMachineCount() * moduleScale);
            }
            graph.addNode(n);
        }

        for (ApiModelGraph.ConnectionEdge edge : subGraph.getConnections()) {
            ApiModelNode from = subGraph.findNodeById(edge.fromNodeId());
            ApiModelNode to = subGraph.findNodeById(edge.toNodeId());
            if (from instanceof ApiModelPorts.BoundaryPin || to instanceof ApiModelPorts.BoundaryPin) continue;
            rewiredEdges.add(edge);
        }

        graph.clearConnections();
        graph.addConnections(rewiredEdges);

        for (ApiModelBox f : subGraph.getFrames()) {
            f.moveBy(offsetX, offsetY);
            graph.addFrame(f);
        }

        for (ApiModelBox.Note note : subGraph.getStickyNotes()) {
            note.moveBy(offsetX, offsetY);
            graph.addStickyNote(note);
        }

        return true;
    }

    private static void rewireModuleIncomingEdge(ApiModelGraph.ConnectionEdge edge, ApiModelNode moduleNode, List<ApiModelGraph.ConnectionEdge> rewiredEdges) {
        int mInIdx = edge.inputIndex();
        if (mInIdx >= moduleNode.getModuleInputOrigins().size()) return;
        List<ApiModelNode.PortOrigin> origins = moduleNode.getModuleInputOrigins().get(mInIdx);
        for (ApiModelNode.PortOrigin orig : origins) {
            rewiredEdges.add(new ApiModelGraph.ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), orig.internalNodeId(), orig.internalPortIndex(), edge.fixedFlowLimit(), edge.priority()));
        }
    }

    private static void rewireModuleOutgoingEdge(ApiModelGraph.ConnectionEdge edge, ApiModelNode moduleNode, List<ApiModelGraph.ConnectionEdge> rewiredEdges) {
        int mOutIdx = edge.outputIndex();
        if (mOutIdx >= moduleNode.getModuleOutputOrigins().size()) return;
        List<ApiModelNode.PortOrigin> origins = moduleNode.getModuleOutputOrigins().get(mOutIdx);
        for (ApiModelNode.PortOrigin orig : origins) {
            rewiredEdges.add(new ApiModelGraph.ConnectionEdge(orig.internalNodeId(), orig.internalPortIndex(), edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority()));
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
        private static final double DEFAULT_CARD_WIDTH = 180.0;

        private BoundaryPins() {}

        /**
         * What was added, so the caller can record it as one undo step.
         */
        public record Added(List<ApiModelNode> pins, List<ApiModelGraph.ConnectionEdge> edges) {
            public boolean isEmpty() {
                return edges.isEmpty();
            }
        }

        /**
         * Gives every unwired slot a pin. Slots that already have a wire, are hidden or are voided are left alone.
         */
        public static Added addMissing(ApiModelGraph subGraph) {
            Added added = new Added(new ArrayList<>(), new ArrayList<>());
            if (subGraph == null) return added;
            for (ApiModelNode node : List.copyOf(subGraph.getNodes())) {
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
        public static Added addForPort(ApiModelGraph subGraph, ApiModelNode node, boolean isInput, int portIndex) {
            Added added = new Added(new ArrayList<>(), new ArrayList<>());
            if (subGraph == null || !isMachine(node) || portIndex < 0) return added;
            int portCount = isInput ? node.getInputs().size() : node.getOutputs().size();
            if (portIndex >= portCount || hasPin(subGraph, node, isInput, portIndex)) return added;
            connectPin(subGraph, node, isInput, portIndex, added);
            return added;
        }

        public static boolean hasPin(ApiModelGraph subGraph, ApiModelNode node, boolean isInput, int portIndex) {
            for (ApiModelGraph.ConnectionEdge edge : subGraph.getConnections()) {
                if (!touchesPort(edge, node, isInput, portIndex)) continue;
                ApiModelNode other = subGraph.findNodeById(isInput ? edge.fromNodeId() : edge.toNodeId());
                if (other != null && other.isBoundaryPin()) return true;
            }
            return false;
        }

        private static boolean isMachine(ApiModelNode node) {
            return node != null && !node.isReroute() && !node.isBoundaryPin();
        }

        private static boolean isWired(ApiModelGraph subGraph, ApiModelNode node, boolean isInput, int portIndex) {
            for (ApiModelGraph.ConnectionEdge edge : subGraph.getConnections()) {
                if (touchesPort(edge, node, isInput, portIndex)) return true;
            }
            return false;
        }

        private static boolean touchesPort(ApiModelGraph.ConnectionEdge edge, ApiModelNode node, boolean isInput, int portIndex) {
            return isInput
                    ? edge.toNodeId().equals(node.getId()) && edge.inputIndex() == portIndex
                    : edge.fromNodeId().equals(node.getId()) && edge.outputIndex() == portIndex;
        }

        private static void connectPin(ApiModelGraph subGraph, ApiModelNode node, boolean isInput, int portIndex, Added added) {
            ApiModelRecipe.Stack stack = isInput ? node.getInputs().get(portIndex) : node.getOutputs().get(portIndex);
            if (stack == null || stack.getId() == null) return;

            ApiModelNode pin = findPin(subGraph, stack, isInput);
            if (pin == null) {
                double rate = isInput ? node.getInputSlotRate(portIndex, false) : node.getOutputSlotRate(portIndex, false);
                pin = createPin(subGraph, stack.withAmount(rate), isInput);
                added.pins().add(pin);
            }
            ApiModelGraph.ConnectionEdge edge = isInput
                    ? new ApiModelGraph.ConnectionEdge(pin.getId(), 0, node.getId(), portIndex)
                    : new ApiModelGraph.ConnectionEdge(node.getId(), portIndex, pin.getId(), 0);
            subGraph.addConnection(edge);
            added.edges().add(edge);
        }

        private static ApiModelNode findPin(ApiModelGraph subGraph, ApiModelRecipe.Stack stack, boolean isInput) {
            for (ApiModelNode node : subGraph.getNodes()) {
                if (isPinOnSide(node, isInput) && stack.equals(node.asBoundaryPin().getBoundIngredient())) return node;
            }
            return null;
        }

        private static boolean isPinOnSide(ApiModelNode node, boolean isInput) {
            return node != null && node.isBoundaryPin()
                    && (node.asBoundaryPin().getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT) == isInput;
        }

        private static ApiModelNode createPin(ApiModelGraph subGraph, ApiModelRecipe.Stack stack, boolean isInput) {
            String id = UUID.randomUUID().toString();
            ApiModelNode pin = isInput
                    ? new ApiModelPorts.ModuleInput(id, stack.getDisplayName(), stack)
                    : new ApiModelPorts.ModuleOutput(id, stack.getDisplayName(), stack);
            placePin(subGraph, pin, isInput);
            subGraph.addNode(pin);
            return pin;
        }

        /**
         * Inputs line up left of the machines and outputs right of them, below any pin already on that side.
         */
        private static void placePin(ApiModelGraph subGraph, ApiModelNode pin, boolean isInput) {
            double minX = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double nextY = Double.MAX_VALUE;
            double lowestPinY = -Double.MAX_VALUE;
            for (ApiModelNode node : subGraph.getNodes()) {
                if (isPinOnSide(node, isInput)) lowestPinY = Math.max(lowestPinY, node.getPosY());
                if (node.isBoundaryPin()) continue;
                double width = node.getCardWidth() > 0 ? node.getCardWidth() : DEFAULT_CARD_WIDTH;
                minX = Math.min(minX, node.getPosX());
                maxX = Math.max(maxX, node.getPosX() + width);
                nextY = Math.min(nextY, node.getPosY());
            }
            if (lowestPinY > -Double.MAX_VALUE) nextY = lowestPinY + PIN_SPACING;
            pin.setPos(isInput ? minX - INPUT_PIN_OFFSET : maxX + OUTPUT_PIN_OFFSET, nextY);
        }
    }
}
