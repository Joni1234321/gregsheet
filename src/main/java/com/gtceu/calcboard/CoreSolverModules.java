package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
import com.gtceu.calcboard.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.CoreModelTypes.PowerFlow;
import com.gtceu.calcboard.CoreModelNode.Naming;
import com.gtceu.calcboard.CoreModelTypes.Side;
import java.util.*;
import static com.gtceu.calcboard.CoreUtil.Numbers.EPS;
/**
 * Compound modules: packing machines into one card, keeping its slots in step with its page, and unpacking it.
 * A module's slots are its page's Overview: what the page needs from outside comes in, what is left over goes out.
 */
public final class CoreSolverModules {
    private CoreSolverModules() {}

    public static int calculateNestingDepth(CoreStoragePages.Page page) {
        if (page == null) return 0;
        int depth = 0;
        Set<String> visited = new HashSet<>();
        visited.add(page.id);
        String curParentId = page.parentPageId;
        while (curParentId != null && !curParentId.isEmpty() && !visited.contains(curParentId)) {
            visited.add(curParentId);
            depth++;
            CoreStoragePages.Page parent = CoreStorage.PageRegistry.resolvePage(curParentId);
            if (parent == null) break;
            curParentId = parent.parentPageId;
        }
        return depth;
    }

    public static CoreStoragePages.Page findPageForGraph(CoreModelGraph graph) { return graph == null ? null : CoreStorage.PageRegistry.findPageForGraph(graph); }

    public static void removeModuleSubPageSafely(String subPageId) {
        if (subPageId == null || subPageId.isEmpty()) return;
        CoreStorage.PageRegistry.removeModuleSubPage(subPageId);
    }

    /** Groups selected nodes (or all nodes if targetNodeIds is null/empty) into a single Compound Module node. */
    public static CoreModelNode groupIntoModule(CoreModelGraph graph, Set<String> targetNodeIds, String moduleName) { return groupIntoModule(graph, targetNodeIds, moduleName, null); }

    public static CoreModelNode groupIntoModule(CoreModelGraph graph, Set<String> targetNodeIds, String moduleName, CoreModelBox primaryBox) {
        if (graph == null) return null;
        CoreStoragePages.Page parentPage = findPageForGraph(graph);
        if (parentPage != null && calculateNestingDepth(parentPage) >= 3) return null;
        Set<String> ids = targetNodeIds != null && !targetNodeIds.isEmpty() ? targetNodeIds : null;
        var selectedNodes = new ArrayList<CoreModelNode>();
        for (CoreModelNode n : graph.getNodes()) { if (ids == null || ids.contains(n.id)) selectedNodes.add(n); }
        CoreModelNode moduleNode = pack(graph, selectedNodes, moduleName, primaryBox, Toggle.ON);
        if (moduleNode == null) return null;
        String subPageId = UUID.randomUUID().toString();
        moduleNode.setSubPageId(subPageId);
        CoreStorage.PageRegistry.addModuleSubPage(subPageId, moduleNode.name, moduleNode.getSubGraph(), parentPage != null ? parentPage.id : "", moduleNode.id);
        return moduleNode;
    }

    /** A module that only lives for one calculation, used by Balance on a Box. It gets no page of its own. */
    public static CoreModelNode compressToVirtualModule(CoreModelGraph graph, Set<String> targetNodeIds, String moduleName) {
        if (graph == null || targetNodeIds == null || targetNodeIds.isEmpty()) return null;
        var selectedNodes = new ArrayList<CoreModelNode>();
        for (CoreModelNode n : graph.getNodes()) { if (targetNodeIds.contains(n.id)) selectedNodes.add(n); }
        return pack(graph, selectedNodes, moduleName, null, Toggle.OFF);
    }

    /** Replaces the nodes with one module card; crossing wires move to the slot with their item. */
    private static CoreModelNode pack(CoreModelGraph graph, List<CoreModelNode> selectedNodes, String moduleName, CoreModelBox primaryBox, Toggle takeBoxes) {
        if (selectedNodes.isEmpty()) return null;
        CoreSolverSummary.computeSummary(graph);
        Set<String> selected = new HashSet<>();
        for (CoreModelNode n : selectedNodes) selected.add(n.id);
        CoreModelGraph subGraph = new CoreModelGraph();
        selectedNodes.forEach(subGraph::addNode);
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) { if (selected.contains(edge.fromNodeId()) && selected.contains(edge.toNodeId())) subGraph.addConnection(edge); }
        double sumX = 0, sumY = 0;
        for (CoreModelNode n : selectedNodes) {
            sumX += n.posX;
            sumY += n.posY;
        }
        String name = moduleName != null && !moduleName.trim().isEmpty() ? moduleName.trim() : "Compound Module";
        CoreModelNode moduleNode = CoreModelNode.create(name, 20.0, 1.0, CoreModelTypes.Voltage.LV);
        moduleNode.setModule(Toggle.ON);
        moduleNode.setSubGraph(subGraph);
        moduleNode.setPos(sumX / selectedNodes.size(), sumY / selectedNodes.size());
        syncModulePortsFromSubGraph(moduleNode, subGraph);
        if (takeBoxes == Toggle.ON) transferBoxesAndNotes(graph, subGraph, primaryBox, selectedNodes, selected);
        var outside = new ArrayList<CoreModelGraph.ConnectionEdge>();
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            boolean fromInside = selected.contains(edge.fromNodeId());
            boolean toInside = selected.contains(edge.toNodeId());
            if (fromInside && toInside) continue;
            if (!fromInside && !toInside) {
                outside.add(edge);
                continue;
            }
            int port = (toInside ? moduleNode.inputs : moduleNode.outputs).indexOf(edgeStack(graph, edge));
            if (port < 0) continue;
            outside.add(toInside ? new CoreModelGraph.ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), moduleNode.id, port, edge.fixedFlowLimit(), edge.priority(), edge.weight()) : new CoreModelGraph.ConnectionEdge(moduleNode.id, port, edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight()));
        }
        selectedNodes.forEach(graph::removeNode);
        graph.addNode(moduleNode);
        graph.clearConnections();
        graph.addConnections(outside);
        return moduleNode;
    }

    /** The item a wire carries: the source's slot, or the target's when the source is a junction. */
    private static CoreModelRecipe.Stack edgeStack(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge) {
        CoreModelNode from = graph.findNodeById(edge.fromNodeId());
        if (from != null && !from.isJunction() && edge.outputIndex() < from.outputs.size()) return from.outputs.get(edge.outputIndex());
        CoreModelNode to = graph.findNodeById(edge.toNodeId());
        if (to != null && !to.isJunction() && edge.inputIndex() < to.inputs.size()) return to.inputs.get(edge.inputIndex());
        return null;
    }

    private static void transferBoxesAndNotes(CoreModelGraph graph, CoreModelGraph subGraph, CoreModelBox primaryBox, List<CoreModelNode> selectedNodes, Set<String> selectedIdSet) {
        var capturedBoxes = new ArrayList<CoreModelBox>();
        if (primaryBox != null) {
            capturedBoxes.add(primaryBox);
            for (CoreModelBox f : graph.getBoxes()) {
                if (!f.equals(primaryBox) && isBoxStrictlyInside(f, primaryBox)) { capturedBoxes.add(f); }
            }
        } else {
            var candidateBoxes = findCandidateBoxes(graph, selectedIdSet);
            collectCapturedBoxesFromCandidates(candidateBoxes, capturedBoxes);
        }
        var capturedNotes = new HashSet<CoreModelBox.Note>();
        for (CoreModelBox f : capturedBoxes) { capturedNotes.addAll(f.getEnclosedNotes(graph)); }
        if (!selectedNodes.isEmpty()) { capturedNotes.addAll(findSpatiallyEnclosedNotes(graph, selectedNodes)); }
        for (CoreModelBox f : capturedBoxes) {
            graph.removeBox(f);
            subGraph.addBox(f);
        }
        for (CoreModelBox.Note note : capturedNotes) {
            graph.removeStickyNote(note);
            subGraph.addStickyNote(note);
        }
    }

    private static void collectCapturedBoxesFromCandidates(List<CoreModelBox> candidateBoxes, List<CoreModelBox> capturedBoxes) {
        if (candidateBoxes.isEmpty()) return;
        CoreModelBox tightestBox = findTightestBox(candidateBoxes);
        if (tightestBox == null) return;
        capturedBoxes.add(tightestBox);
        for (CoreModelBox cf : candidateBoxes) {
            if (!cf.equals(tightestBox) && isBoxStrictlyInside(cf, tightestBox)) { capturedBoxes.add(cf); }
        }
    }

    private static boolean isBoxStrictlyInside(CoreModelBox inner, CoreModelBox outer) { return inner.posX >= outer.posX - 5 && inner.posY >= outer.posY - 5 && inner.posX + inner.width <= outer.posX + outer.width + 5 && inner.posY + inner.height <= outer.posY + outer.height + 5; }

    private static List<CoreModelBox> findCandidateBoxes(CoreModelGraph graph, Set<String> selectedIdSet) {
        var candidateBoxes = new ArrayList<CoreModelBox>();
        for (CoreModelBox f : graph.getBoxes()) {
            var enclosed = f.getEnclosedNodes(graph);
            if (!enclosed.isEmpty() && isAllEnclosedNodesSelected(enclosed, selectedIdSet)) { candidateBoxes.add(f); }
        }
        return candidateBoxes;
    }

    private static boolean isAllEnclosedNodesSelected(List<CoreModelNode> enclosed, Set<String> selectedIdSet) {
        for (CoreModelNode n : enclosed) {
            if (!selectedIdSet.contains(n.id)) { return false; }
        }
        return true;
    }

    private static CoreModelBox findTightestBox(List<CoreModelBox> boxes) {
        CoreModelBox tightest = null;
        double minArea = Double.MAX_VALUE;
        for (CoreModelBox f : boxes) {
            double area = f.width * f.height;
            if (area < minArea) {
                minArea = area;
                tightest = f;
            }
        }
        return tightest;
    }

    private static Set<CoreModelBox.Note> findSpatiallyEnclosedNotes(CoreModelGraph graph, List<CoreModelNode> selectedNodes) {
        var notes = new HashSet<CoreModelBox.Note>();
        double selMinX = Double.MAX_VALUE, selMinY = Double.MAX_VALUE;
        double selMaxX = -Double.MAX_VALUE, selMaxY = -Double.MAX_VALUE;
        for (CoreModelNode n : selectedNodes) {
            selMinX = Math.min(selMinX, n.posX);
            selMinY = Math.min(selMinY, n.posY);
            selMaxX = Math.max(selMaxX, n.posX + n.getCardWidth());
            selMaxY = Math.max(selMaxY, n.posY + n.getDisplayHeight());
        }
        for (CoreModelBox.Note note : graph.getStickyNotes()) {
            if (note.posX >= selMinX - 10 && note.posY >= selMinY - 10 && note.posX + note.width <= selMaxX + 10 && note.posY + note.height <= selMaxY + 10) { notes.add(note); }
        }
        return notes;
    }

    public static void syncModulePortsFromSubPage(CoreModelNode moduleNode, CoreStoragePages.Page subPage) {
        if (moduleNode == null || subPage == null) return;
        CoreStoragePages.Page parentPage = CoreStorage.PageRegistry.resolvePage(subPage.parentPageId);
        syncModule(parentPage != null ? parentPage.graph : null, moduleNode, subPage.graph);
    }

    /** Refreshes the module's slots from its page and keeps the parent page's wires on their items. */
    public static void syncModule(CoreModelGraph parentGraph, CoreModelNode moduleNode, CoreModelGraph subGraph) {
        var inputsBefore = List.copyOf(moduleNode.inputs);
        var outputsBefore = List.copyOf(moduleNode.outputs);
        syncModulePortsFromSubGraph(moduleNode, subGraph);
        if (parentGraph != null) rewireMovedModulePorts(parentGraph, moduleNode, inputsBefore, outputsBefore);
    }

    /** Saves from when modules had pin cards: the pins are dropped on load, so the module's slots point at missing nodes. */
    static boolean pointsAtMissingNodes(CoreModelNode moduleNode, CoreModelGraph subGraph) {
        for (var side : List.of(moduleNode.getModuleInputOrigins(), moduleNode.getModuleOutputOrigins())) {
            for (var origins : side) {
                for (CoreModelNode.PortOrigin o : origins) { if (subGraph.findNodeById(o.internalNodeId()) == null) return true; }
            }
        }
        return false;
    }

    /** Refreshes the module card on the parent page after its page changed. */
    public static void syncParentModule(CoreStoragePages.Page subPage) {
        if (subPage == null || !subPage.isModuleSubPage()) return;
        CoreStoragePages.Page parentPage = CoreStorage.PageRegistry.resolvePage(subPage.parentPageId);
        if (parentPage == null) return;
        syncModulePortsFromSubPage(parentPage.graph.findNodeById(subPage.parentModuleNodeId), subPage);
    }

    /** Slots follow the page. Parent wires stay on the slot with their item, or go when it is gone. */
    private static void rewireMovedModulePorts(CoreModelGraph parentGraph, CoreModelNode moduleNode, List<CoreModelRecipe.Stack> inputsBefore, List<CoreModelRecipe.Stack> outputsBefore) {
        var edges = new ArrayList<CoreModelGraph.ConnectionEdge>(parentGraph.getConnections());
        var rewired = new ArrayList<CoreModelGraph.ConnectionEdge>();
        for (CoreModelGraph.ConnectionEdge edge : edges) {
            int inputIndex = edge.toNodeId().equals(moduleNode.id) ? movedPort(edge.inputIndex(), inputsBefore, moduleNode.inputs) : edge.inputIndex();
            int outputIndex = edge.fromNodeId().equals(moduleNode.id) ? movedPort(edge.outputIndex(), outputsBefore, moduleNode.outputs) : edge.outputIndex();
            if (inputIndex < 0 || outputIndex < 0) continue;
            rewired.add(new CoreModelGraph.ConnectionEdge(edge.fromNodeId(), outputIndex, edge.toNodeId(), inputIndex, edge.fixedFlowLimit(), edge.priority(), edge.weight()));
        }
        if (rewired.equals(edges)) return;
        parentGraph.clearConnections();
        parentGraph.addConnections(rewired);
    }

    private static int movedPort(int portIndex, List<CoreModelRecipe.Stack> before, List<CoreModelRecipe.Stack> after) {
        if (portIndex < 0 || portIndex >= before.size()) return -1;
        return after.indexOf(before.get(portIndex));
    }

    /**
     * Sets the module's slots from its page: inputs are what the page needs from outside, outputs what is left over
     * (voided slots excluded), as the Overview shows them. Slots already on the card keep their place.
     */
    public static void syncModulePortsFromSubGraph(CoreModelNode moduleNode, CoreModelGraph subGraph) {
        if (moduleNode == null || subGraph == null) return;
        CoreSolverSummary.Balance summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(subGraph);
        var inputs = slotOrder(moduleNode.inputs, summary.rawInputs(), subGraph, Side.INPUT);
        var outputs = slotOrder(moduleNode.outputs, summary.netOutputs(), subGraph, Side.OUTPUT);
        moduleNode.inputs.clear();
        moduleNode.getModuleInputOrigins().clear();
        for (CoreModelRecipe.Stack s : inputs) {
            moduleNode.addInput(port(s, summary.rawInputs().get(s)));
            moduleNode.getModuleInputOrigins().add(origins(subGraph, s, Side.INPUT));
        }
        moduleNode.outputs.clear();
        moduleNode.getModuleOutputOrigins().clear();
        for (CoreModelRecipe.Stack s : outputs) {
            moduleNode.addOutput(port(s, summary.netOutputs().get(s)));
            moduleNode.getModuleOutputOrigins().add(origins(subGraph, s, Side.OUTPUT));
        }
        moduleNode.setContainedMachineCount(summary.totalMachineCount());
        moduleNode.setBaseEUt(Math.max(1.0, Math.abs(summary.totalEUt())));
        moduleNode.setGenerator(summary.totalEUt() < -0.001 ? PowerFlow.GENERATOR : PowerFlow.CONSUMER);
        moduleNode.setTargetTier(summary.highestVoltageTier());
        applyAutoName(moduleNode, moduleNode.getDedicatedSubPage());
    }

    /** A module nobody renamed is called after what it takes in and makes, and so is its page (null while it has none). */
    public static void applyAutoName(CoreModelNode module, CoreStoragePages.Page page) {
        String name = autoName(module);
        if (module.naming == Naming.CUSTOM || name.isEmpty()) return;
        module.setName(name);
        if (page != null) page.setName(name);
    }

    /** "Raw Iron → Iron Dust": main input and output, items first, then biggest rate. */
    public static String autoName(CoreModelNode module) {
        String in = main(module.inputs).map(CoreModelRecipe.Stack::getDisplayName).orElse("");
        String out = main(module.outputs).map(CoreModelRecipe.Stack::getDisplayName).orElse("");
        return in.isEmpty() || out.isEmpty() ? in + out : in + " → " + out;
    }

    /** The slot a module is mostly about: items before fluids, then the biggest rate. */
    public static Optional<CoreModelRecipe.Stack> main(List<CoreModelRecipe.Stack> slots) { return slots.stream().max(Comparator.comparing((CoreModelRecipe.Stack s) -> !s.isFluid()).thenComparingDouble(s -> s.amount)); }

    /** A name typed for a module or for its page goes to both, and stays when the module changes. */
    public static void rename(CoreModelNode module, String name) {
        module.setName(name);
        module.naming = Naming.CUSTOM;
        CoreStoragePages.Page page = module.getDedicatedSubPage();
        if (page != null) page.setName(name);
    }

    /** Items already on the card first, then new ones in the order the page's machines list them. */
    private static List<CoreModelRecipe.Stack> slotOrder(List<CoreModelRecipe.Stack> current, Map<CoreModelRecipe.Stack, Double> rates, CoreModelGraph subGraph, Side side) {
        var order = new LinkedHashSet<CoreModelRecipe.Stack>();
        for (CoreModelRecipe.Stack s : current) { if (rates.containsKey(s)) order.add(s); }
        for (CoreModelNode n : subGraph.getNodes()) {
            for (CoreModelRecipe.Stack s : side == Side.INPUT ? n.inputs : n.outputs) { if (rates.containsKey(s)) order.add(s); }
        }
        order.addAll(rates.keySet());
        return new ArrayList<>(order);
    }

    private static CoreModelRecipe.Stack port(CoreModelRecipe.Stack stack, double ratePerSecond) {
        CoreModelRecipe.Stack port = stack.withAmount(ratePerSecond);
        port.setChance(1.0);
        port.tierChanceBoost = 0.0;
        return port;
    }

    /** The machine slots behind a module slot, so Unpack can rewire them. */
    private static List<CoreModelNode.PortOrigin> origins(CoreModelGraph subGraph, CoreModelRecipe.Stack stack, Side side) {
        var origins = new ArrayList<CoreModelNode.PortOrigin>();
        for (CoreModelNode n : subGraph.getNodes()) {
            if (n.isJunction()) continue;
            List<CoreModelRecipe.Stack> slots = side == Side.INPUT ? n.inputs : n.outputs;
            for (int i = 0; i < slots.size(); i++) {
                if (!stack.equals(slots.get(i))) continue;
                if (side == Side.OUTPUT && n.portVisibility.isOutputPortVoided(i)) continue;
                double rate = side == Side.INPUT ? n.getInputSlotRate(i, RateBasis.NOMINAL) : n.getOutputSlotRate(i, RateBasis.NOMINAL);
                var stats = side == Side.INPUT ? CoreSolverSummary.getInputPortStats(subGraph, n, i) : CoreSolverSummary.getOutputPortStats(subGraph, n, i);
                double wired = stats != null ? stats.connectedRate() : 0.0;
                if (rate - wired > EPS) origins.add(new CoreModelNode.PortOrigin(n.id, i));
            }
        }
        return origins;
    }

    /** The module's own page graph, from the card or else from the page list. */
    public static CoreModelGraph pageGraph(CoreModelNode moduleNode) {
        if (moduleNode.getSubGraph() != null || moduleNode.getSubPageId().isEmpty()) return moduleNode.getSubGraph();
        CoreStoragePages.Page page = CoreStorage.PageRegistry.resolvePage(moduleNode.getSubPageId());
        return page != null ? page.graph : null;
    }

    /** Expands a Compound Module back into its constituent sub-graph nodes, Boxes, and N:N connections. */
    public static boolean expandModule(CoreModelGraph graph, CoreModelNode moduleNode) {
        if (graph == null || moduleNode == null || !moduleNode.isModule() || moduleNode.getSubGraph() == null) { return false; }
        CoreModelGraph subGraph = moduleNode.getSubGraph();
        if (subGraph.getNodes().isEmpty()) return false;
        String subPageId = moduleNode.getSubPageId();
        if (subPageId != null && !subPageId.isEmpty()) { removeModuleSubPageSafely(subPageId); }
        double sumX = 0, sumY = 0;
        for (CoreModelNode n : subGraph.getNodes()) {
            sumX += n.posX;
            sumY += n.posY;
        }
        double origCenterX = sumX / subGraph.getNodes().size();
        double origCenterY = sumY / subGraph.getNodes().size();
        double offsetX = moduleNode.posX - origCenterX;
        double offsetY = moduleNode.posY - origCenterY;
        double moduleScale = moduleNode.getMachineCount();
        var currentEdges = new ArrayList<CoreModelGraph.ConnectionEdge>(graph.getConnections());
        var rewiredEdges = new ArrayList<CoreModelGraph.ConnectionEdge>();
        for (CoreModelGraph.ConnectionEdge edge : currentEdges) {
            if (edge.toNodeId().equals(moduleNode.id)) { rewireModuleIncomingEdge(edge, moduleNode, rewiredEdges); }
            else if (edge.fromNodeId().equals(moduleNode.id)) { rewireModuleOutgoingEdge(edge, moduleNode, rewiredEdges); }
            else { rewiredEdges.add(edge); }
        }
        graph.removeNode(moduleNode);
        for (CoreModelNode n : subGraph.getNodes()) {
            n.setPos(n.posX + offsetX, n.posY + offsetY);
            if (moduleScale > 0.0 && Math.abs(moduleScale - 1.0) > 1e-6) { n.setMachineCount(n.getMachineCount() * moduleScale); }
            graph.addNode(n);
        }
        rewiredEdges.addAll(subGraph.getConnections());
        graph.clearConnections();
        graph.addConnections(rewiredEdges);
        for (CoreModelBox f : subGraph.getBoxes()) {
            f.moveBy(offsetX, offsetY);
            graph.addBox(f);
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
        var origins = moduleNode.getModuleInputOrigins().get(mInIdx);
        for (CoreModelNode.PortOrigin orig : origins) { rewiredEdges.add(new CoreModelGraph.ConnectionEdge(edge.fromNodeId(), edge.outputIndex(), orig.internalNodeId(), orig.internalPortIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight())); }
    }

    private static void rewireModuleOutgoingEdge(CoreModelGraph.ConnectionEdge edge, CoreModelNode moduleNode, List<CoreModelGraph.ConnectionEdge> rewiredEdges) {
        int mOutIdx = edge.outputIndex();
        if (mOutIdx >= moduleNode.getModuleOutputOrigins().size()) return;
        var origins = moduleNode.getModuleOutputOrigins().get(mOutIdx);
        for (CoreModelNode.PortOrigin orig : origins) { rewiredEdges.add(new CoreModelGraph.ConnectionEdge(orig.internalNodeId(), orig.internalPortIndex(), edge.toNodeId(), edge.inputIndex(), edge.fixedFlowLimit(), edge.priority(), edge.weight())); }
    }
}
