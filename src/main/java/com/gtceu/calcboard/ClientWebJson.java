package com.gtceu.calcboard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Turns a board page into the JSON the web dashboard reads. */
public final class ClientWebJson {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static String serialize(CoreStoragePages.Page page) {
        if (page == null) return "{}";
        return serialize(page.getGraph(), page.getId(), page.getName(), page.getPanX(), page.getPanY(), page.getZoom());
    }

    public static String serialize(CoreModelGraph graph, String pageId, String pageTitle, double panX, double panY, double zoom) {
        return GSON.toJson(serializeToJson(graph, pageId, pageTitle, panX, panY, zoom));
    }

    public static JsonObject serializeToJson(CoreModelGraph graph, String pageId, String pageTitle, double panX, double panY, double zoom) {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.addProperty("pageId", pageId != null ? pageId : "default");
        root.addProperty("pageTitle", pageTitle != null ? pageTitle : "Untitled Page");
        root.addProperty("timestamp", System.currentTimeMillis());

        JsonObject viewport = new JsonObject();
        viewport.addProperty("panX", panX);
        viewport.addProperty("panY", panY);
        viewport.addProperty("zoom", zoom);
        root.add("viewport", viewport);

        JsonArray nodes = new JsonArray(), connections = new JsonArray(), frames = new JsonArray(), notes = new JsonArray();
        if (graph != null) {
            for (CoreModelBox frame : graph.getFrames()) {
                if (frame != null && frame.isSharedMachineFrame() && frame.getViewMode() == CoreModelTypes.PoolView.EMBEDDED_PANEL) {
                    frame.relayoutEmbeddedCards(graph);
                }
            }
            Set<String> wired = new HashSet<>();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                wired.add(edge.fromNodeId() + "|out|" + edge.outputIndex());
                wired.add(edge.toNodeId() + "|in|" + edge.inputIndex());
            }
            for (CoreModelNode node : graph.getNodes()) nodes.add(node(node, graph, wired));
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) connections.add(connection(edge, graph));
            for (CoreModelBox frame : graph.getFrames()) frames.add(frame(frame, graph));
            for (CoreModelBox.Note note : graph.getStickyNotes()) {
                JsonObject o = new JsonObject();
                o.addProperty("id", note.getId());
                o.addProperty("title", note.getTitle());
                o.addProperty("content", note.getContent());
                o.addProperty("color", note.getColor());
                o.addProperty("posX", note.getPosX());
                o.addProperty("posY", note.getPosY());
                o.addProperty("width", note.getWidth());
                o.addProperty("height", note.getHeight());
                notes.add(o);
            }
        }
        root.add("nodes", nodes);
        root.add("connections", connections);
        root.add("frames", frames);
        root.add("stickyNotes", notes);
        if (graph != null) root.add("overview", overview(CoreSolver.computeSummaryPreservingEfficiencies(graph)));
        return root;
    }

    /** The page totals shown in the web Overview panel. Rates are per second. */
    private static JsonObject overview(CoreSolverSummary.Balance balance) {
        JsonObject o = new JsonObject();
        o.add("inputs", totals(balance.rawInputs(), -1));
        o.add("outputs", totals(balance.netOutputs(), 1));
        o.add("inside", totals(balance.usedInside(), 1));
        o.add("voided", totals(balance.voidedOutputs(), 1));
        o.addProperty("totalEUt", round3(balance.totalEUt()));
        return o;
    }

    private static JsonArray totals(Map<CoreModelRecipe.Stack, Double> rates, int sign) {
        JsonArray list = new JsonArray();
        if (rates == null) return list;
        rates.entrySet().stream()
                .sorted((a, b) -> Double.compare(Math.abs(b.getValue()), Math.abs(a.getValue())))
                .forEach(e -> list.add(stack(e.getKey(), sign * Math.abs(e.getValue()))));
        return list;
    }

    /** A card's {width, height} on the board. */
    public static double[] cardSize(CoreModelNode node, CoreModelGraph graph) {
        if (node.isReroute() || node.isBoundaryPin()) return new double[]{32, 32};
        int rows = Math.max(node.getInputs().size(), node.getOutputs().size());
        if (graph.isNodeInEmbeddedPanel(node.getId())) {
            double width = node.getCardWidth() > 0 ? node.getCardWidth() : 245.0;
            return new double[]{width, Math.max(40.0, 16.0 + (rows > 0 ? rows * 16.0 + 4.0 : 16.0) + 4.0)};
        }
        return new double[]{node.getCardWidth(), node.getDisplayHeight()};
    }

    private static JsonObject node(CoreModelNode node, CoreModelGraph graph, Set<String> wired) {
        JsonObject o = new JsonObject();
        o.addProperty("id", node.getId());
        o.addProperty("type", node.isReroute() ? "JUNCTION" : node.isBoundaryPin() ? "PIN" : node.isModule() ? "COMPOUND"
                : node.getRole() != null ? node.getRole().getRoleType().name() : "MACHINE");
        o.addProperty("title", node.getName());
        o.addProperty("machineId", machineId(node));
        o.addProperty("tier", node.getTargetTier() != null ? node.getTargetTier().name() : "LV");
        o.addProperty("posX", node.getPosX());
        o.addProperty("posY", node.getPosY());

        double[] size = cardSize(node, graph);
        o.addProperty("width", size[0]);
        o.addProperty("height", size[1]);
        o.addProperty("isFlipped", node.isFlipped());

        CoreModelBox emb = graph.getEmbeddedFrameForNode(node.getId());
        o.addProperty("isEmbedded", emb != null);
        if (emb != null) o.addProperty("embeddedFrameId", emb.getId());
        CoreModelBox folded = graph.getFoldedFrameForNode(node.getId());
        o.addProperty("isFoldedInFrame", folded != null);
        if (folded != null) o.addProperty("foldedFrameId", folded.getId());

        JsonObject metrics = new JsonObject();
        metrics.addProperty("eut", round3(node.isGenerator() ? node.getTotalEUt() : -node.getTotalEUt()));
        metrics.addProperty("durationSec", round3(node.getEffectiveDurationSeconds()));
        metrics.addProperty("parallel", node.getTotalParallel());
        metrics.addProperty("efficiency", node.getEfficiency());
        metrics.addProperty("machineCount", node.getMachineCount());
        metrics.addProperty("overclockMode", node.getOverclockMode() != null ? node.getOverclockMode().name() : "STANDARD");
        metrics.addProperty("isGenerator", node.isGenerator());
        o.add("metrics", metrics);

        JsonArray inputs = new JsonArray(), outputs = new JsonArray();
        for (int i = 0; i < node.getInputs().size(); i++) {
            JsonObject p = stack(node.getInputs().get(i), CoreModelNodeLogic.Rates.getInputSlotRate(node, i, true));
            p.addProperty("portId", "in_" + i);
            p.addProperty("wired", wired.contains(node.getId() + "|in|" + i));
            inputs.add(p);
        }
        for (int i = 0; i < node.getOutputs().size(); i++) {
            JsonObject p = stack(node.getOutputs().get(i), CoreModelNodeLogic.Rates.getOutputSlotRate(node, i, true));
            p.addProperty("portId", "out_" + i);
            p.addProperty("wired", wired.contains(node.getId() + "|out|" + i));
            outputs.add(p);
        }
        o.add("inputs", inputs);
        o.add("outputs", outputs);

        if (node.isReroute()) {
            o.addProperty("supplyMode", node.getSupplyMode() != null ? node.getSupplyMode().name() : "NONE");
            o.addProperty("allocatedInputRate", round3(node.getAllocatedInputRate()));
            o.addProperty("allocatedExportRate", round3(node.getAllocatedExportRate()));
            if (node.isLinkedJunction()) o.add("linkedSource", linkedSource(node, graph));
            if (!node.getExportTargets().isEmpty()) {
                JsonArray targets = new JsonArray();
                for (CoreModelPorts.CrossPageTarget t : node.getExportTargets()) {
                    JsonObject to = new JsonObject();
                    to.addProperty("targetPageId", t.targetPageId());
                    CoreStoragePages.Page targetPage = CoreStorage.PageRegistry.resolvePage(t.targetPageId());
                    to.addProperty("targetPageName", pageName(targetPage, t.targetPageId()));
                    to.addProperty("priority", t.priority());
                    to.addProperty("fixedLimit", round3(t.fixedLimit()));
                    targets.add(to);
                }
                o.add("exportTargets", targets);
            }
        }
        return o;
    }

    private static JsonObject linkedSource(CoreModelNode node, CoreModelGraph graph) {
        JsonObject link = new JsonObject();
        String srcPageId = node.getLinkedSourcePageId();
        String srcNodeId = node.getLinkedSourceNodeId();
        link.addProperty("pageId", srcPageId);
        link.addProperty("nodeId", srcNodeId);

        CoreStoragePages.Page srcPage = srcPageId != null && !srcPageId.isEmpty() ? CoreStorage.PageRegistry.resolvePage(srcPageId) : null;
        CoreModelNode srcNode = srcPage != null && srcNodeId != null ? srcPage.getGraph().findNodeById(srcNodeId) : null;

        link.addProperty("pageName", pageName(srcPage, srcPageId));
        link.addProperty("nodeName", srcNode != null && srcNode.getName() != null && !srcNode.getName().isEmpty()
                ? srcNode.getName() : srcNodeId != null ? srcNodeId : "");
        link.addProperty("isBroken", srcPage == null || srcNode == null);

        CoreSolverWorkspace.WorkspaceFlowResult flowResult = CoreSolverWorkspace.getLastResult();
        link.addProperty("isCircular", flowResult != null && flowResult.isCircular(node.getId()));

        double demand = CoreSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, node, 0, null);
        link.addProperty("demandRate", round3(demand));
        link.addProperty("isStarved", demand > 0.0001 && node.getAllocatedInputRate() < demand - 0.0001);
        link.addProperty("priority", CoreSolverWorkspace.getOutgoingMaxPriority(graph, node));

        if (srcPage != null && srcNode != null) {
            CoreSolverWorkspace.SourceJunctionMetrics m = CoreSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode);
            JsonObject mo = new JsonObject();
            mo.addProperty("totalProduction", round3(m.totalProduction()));
            mo.addProperty("totalUsage", round3(m.totalUsage()));
            mo.addProperty("availableSurplus", round3(m.availableSurplus()));
            link.add("metrics", mo);
        }
        return link;
    }

    private static String pageName(CoreStoragePages.Page page, String fallbackId) {
        if (page != null && page.getName() != null && !page.getName().isEmpty()) return page.getName();
        return fallbackId != null ? fallbackId : "";
    }

    static String machineId(CoreModelNode node) {
        if (node.getMachineIcon() != null) return node.getMachineIcon().toString();
        if (node.getAvailableWorkstations() != null && !node.getAvailableWorkstations().isEmpty()) {
            return node.getAvailableWorkstations().get(0).toString();
        }
        return node.getRecipeCategoryId() != null ? node.getRecipeCategoryId().toString() : "";
    }

    private static JsonObject stack(CoreModelRecipe.Stack stack, double rate) {
        JsonObject p = new JsonObject();
        p.addProperty("type", stack.isFluid() ? "FLUID" : stack.isStressUnit() ? "STRESS" : "ITEM");
        p.addProperty("id", stack.getId() != null ? stack.getId().toString() : "");
        p.addProperty("displayName", stack.getDisplayName() != null ? stack.getDisplayName() : "");
        p.addProperty("amount", stack.getAmount());
        p.addProperty("ratePerSec", round3(rate));
        return p;
    }

    private static JsonObject connection(CoreModelGraph.ConnectionEdge edge, CoreModelGraph graph) {
        JsonObject o = new JsonObject();
        o.addProperty("fromNode", edge.fromNodeId());
        o.addProperty("fromPort", "out_" + edge.outputIndex());
        o.addProperty("toNode", edge.toNodeId());
        o.addProperty("toPort", "in_" + edge.inputIndex());

        CoreModelBox fromFolded = graph.getFoldedFrameForNode(edge.fromNodeId());
        CoreModelBox toFolded = graph.getFoldedFrameForNode(edge.toNodeId());
        if (fromFolded != null && toFolded != null && fromFolded.getId().equals(toFolded.getId())) {
            o.addProperty("isInternalFolded", true);
        }
        if (fromFolded != null) {
            int idx = CoreSolverTopology.aggregateFoldedPorts(graph, fromFolded).findOutputIndexForOrigin(edge.fromNodeId(), edge.outputIndex());
            o.addProperty("fromFoldedFrame", fromFolded.getId());
            o.addProperty("fromFoldedPortIndex", Math.max(idx, 0));
        }
        if (toFolded != null) {
            int idx = CoreSolverTopology.aggregateFoldedPorts(graph, toFolded).findInputIndexForOrigin(edge.toNodeId(), edge.inputIndex());
            o.addProperty("toFoldedFrame", toFolded.getId());
            o.addProperty("toFoldedPortIndex", Math.max(idx, 0));
        }

        CoreModelNode from = graph.findNodeById(edge.fromNodeId());
        boolean validOut = from != null && edge.outputIndex() >= 0 && edge.outputIndex() < from.getOutputs().size();
        String unit = "items/s";
        if (validOut) {
            CoreModelRecipe.Stack out = from.getOutputs().get(edge.outputIndex());
            if (out.isFluid()) unit = "L/s";
            else if (out.isStressUnit()) unit = "su";
        }
        o.addProperty("flowRate", round3(validOut ? flowRate(graph, edge, from) : 0.0));
        o.addProperty("unit", unit);
        o.addProperty("priority", edge.priority());
        o.addProperty("weight", edge.weight());
        return o;
    }

    /** How much goes along one wire, per second: the output's rate, split between its wires by weight, and capped by the wire's limit. */
    static double flowRate(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, CoreModelNode from) {
        double rate;
        if (!from.isReroute()) {
            rate = CoreModelNodeLogic.Rates.getOutputSlotRate(from, edge.outputIndex(), true);
        } else if (from.isInfiniteSupply()) {
            rate = 999999.0;
        } else if (from.isExternalSupply()) {
            rate = from.getExternalSupplyRate();
        } else if (graph.getConnections().stream().anyMatch(e -> e.toNodeId().equals(from.getId()))) {
            rate = CoreSolverEta.calculateNetInflowRate(graph, from, 0);
        } else {
            rate = 0.0;
        }

        List<CoreModelGraph.ConnectionEdge> siblings = graph.getConnections().stream()
                .filter(e -> e.fromNodeId().equals(edge.fromNodeId()) && e.outputIndex() == edge.outputIndex())
                .toList();
        if (siblings.size() > 1) {
            double totalWeight = siblings.stream().mapToDouble(CoreModelGraph.ConnectionEdge::weight).sum();
            rate *= totalWeight > 0.0001 ? edge.weight() / totalWeight : 1.0 / siblings.size();
        }
        return edge.fixedFlowLimit() > 0 ? Math.min(rate, edge.fixedFlowLimit()) : rate;
    }

    private static JsonObject frame(CoreModelBox frame, CoreModelGraph graph) {
        JsonObject o = new JsonObject();
        o.addProperty("id", frame.getId());
        o.addProperty("title", frame.getTitle());
        o.addProperty("color", frame.getColor());
        o.addProperty("posX", frame.getPosX());
        o.addProperty("posY", frame.getPosY());
        o.addProperty("width", frame.getWidth());
        o.addProperty("height", frame.getHeight());
        o.addProperty("isFolded", frame.isFolded());
        o.addProperty("isSharedMachine", frame.isSharedMachineFrame());
        o.addProperty("viewMode", frame.getViewMode().name());

        if (frame.isSharedMachineFrame()) {
            net.minecraft.resources.ResourceLocation icon = frame.getSharedMachineIcon(graph);
            o.addProperty("sharedMachineId", icon != null ? icon.toString() : "");
            o.addProperty("sharedMachineName", frame.getSharedMachineName(graph));
            var tier = frame.getSharedVoltageTier(graph);
            o.addProperty("sharedTier", tier != null ? tier.name() : "");
            o.addProperty("targetCapacity", frame.getTargetPoolCapacity());
            o.addProperty("totalDuty", round3(frame.computeTotalMachineDuty(graph)));
            o.addProperty("requiredMachines", frame.computeRequiredMachines(graph));
            o.addProperty("totalEUt", round3(frame.computeSharedTotalEUt(graph)));
            o.addProperty("isCompatible", frame.isMachineCompatible(graph));

            JsonArray nodeIds = new JsonArray();
            frame.getContainedNodeIds().forEach(nodeIds::add);
            o.add("containedNodeIds", nodeIds);

            if (frame.getViewMode() == CoreModelTypes.PoolView.FOLDED_CARD) {
                var summary = CoreSolverTopology.aggregateFoldedPorts(graph, frame);
                JsonObject ports = new JsonObject();
                ports.add("inputs", foldedPorts(summary.inputs()));
                ports.add("outputs", foldedPorts(summary.outputs()));
                o.add("foldedPorts", ports);
            }
        }
        return o;
    }

    private static JsonArray foldedPorts(List<CoreSolverTopology.AggregatedFoldedPort> ports) {
        JsonArray a = new JsonArray();
        for (var port : ports) a.add(stack(port.ingredient(), port.actualRate()));
        return a;
    }

    private static double round3(double val) {
        return Math.round(val * 1000.0) / 1000.0;
    }
}
