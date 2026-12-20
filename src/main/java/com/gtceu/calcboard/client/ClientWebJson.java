package com.gtceu.calcboard.client;
import com.gtceu.calcboard.compat.CompatPipes;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreModelNode.Facing;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.google.gson.*;
import java.util.*;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
/** Turns a board page into the JSON the web dashboard reads. */
public final class ClientWebJson {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static String serialize(CoreStoragePages.Page page) {
        if (page == null) return "{}";
        return serialize(page.graph, page.id, page.name, page.panX, page.panY, page.zoom);
    }

    public static String serialize(CoreModelGraph graph, String pageId, String pageTitle, double panX, double panY, double zoom) { return GSON.toJson(serializeToJson(graph, pageId, pageTitle, panX, panY, zoom)); }

    public static JsonObject serializeToJson(CoreModelGraph graph, String pageId, String pageTitle, double panX, double panY, double zoom) {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.addProperty("pageId", or(pageId, "default"));
        root.addProperty("pageTitle", or(pageTitle, "Untitled Page"));
        root.addProperty("timestamp", System.currentTimeMillis());
        root.addProperty("wireStyle", CoreStorage.getInstance().getWireStyle().name());
        root.addProperty("cardWidth", CoreModelNode.DEFAULT_CARD_WIDTH);
        JsonObject viewport = new JsonObject();
        viewport.addProperty("panX", panX);
        viewport.addProperty("panY", panY);
        viewport.addProperty("zoom", zoom);
        root.add("viewport", viewport);
        JsonArray nodes = new JsonArray(), connections = new JsonArray(), boxes = new JsonArray(), notes = new JsonArray();
        if (graph != null) {
            Set<String> wired = new HashSet<>();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                wired.add(edge.fromNodeId() + "|out|" + edge.outputIndex());
                wired.add(edge.toNodeId() + "|in|" + edge.inputIndex());
            }
            for (CoreModelNode node : graph.getNodes()) nodes.add(node(node, graph, wired));
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) connections.add(connection(edge, graph));
            for (CoreModelBox box : graph.getBoxes()) boxes.add(box(box));
            for (CoreModelBox.Note note : graph.getStickyNotes()) {
                JsonObject o = new JsonObject();
                o.addProperty("id", note.id);
                o.addProperty("title", note.title);
                o.addProperty("content", note.content);
                o.addProperty("color", note.color);
                o.addProperty("posX", note.posX);
                o.addProperty("posY", note.posY);
                o.addProperty("width", note.width);
                o.addProperty("height", note.height);
                notes.add(o);
            }
        }
        root.add("nodes", nodes);
        root.add("connections", connections);
        root.add("frames", boxes);
        root.add("stickyNotes", notes);
        if (graph != null) {
            JsonObject overview = overview(CoreSolverSummary.computeSummaryPreservingEfficiencies(graph));
            JsonArray power = new JsonArray();
            for (var row : CoreSolverSummary.powerRows(graph)) {
                JsonObject p = new JsonObject();
                p.addProperty("node", row.node().id);
                p.addProperty("name", row.node().getMachineDisplayName());
                p.addProperty("maker", row.flow() == CoreModelTypes.PowerFlow.GENERATOR);
                p.addProperty("eut", round3(row.eut()));
                p.addProperty("amps", round3(row.eut() / or(row.node().getTargetTier(), CoreModelTypes.Voltage.LV).voltage));
                p.addProperty("tier", or(row.node().getTargetTier(), CoreModelTypes.Voltage.LV).name());
                if (row.steam() != null) p.addProperty("steamPerSec", round3(row.steamRate()));
                power.add(p);
            }
            overview.add("power", power);
            root.add("overview", overview);
        }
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
        rates.entrySet().stream().sorted((a, b) -> Double.compare(Math.abs(b.getValue()), Math.abs(a.getValue()))).forEach(e -> list.add(stack(e.getKey(), sign * Math.abs(e.getValue()))));
        return list;
    }

    private static JsonObject node(CoreModelNode node, CoreModelGraph graph, Set<String> wired) {
        JsonObject o = new JsonObject();
        o.addProperty("id", node.id);
        o.addProperty("type", node.isJunction() ? "JUNCTION" : node.isModule() ? "COMPOUND" : node.role != null ? node.role.getRoleType().name() : "MACHINE");
        o.addProperty("title", node.name);
        o.addProperty("machineId", machineId(node));
        o.addProperty("tier", node.getTargetTier() != null ? node.getTargetTier().name() : "LV");
        o.addProperty("posX", node.posX);
        o.addProperty("posY", node.posY);
        double[] size = CoreLayout.savedSize(node);
        o.addProperty("width", size[0]);
        o.addProperty("height", size[1]);
        o.addProperty("isFlipped", node.facing == Facing.FLIPPED);
        var group = graph.sharedGroup(node);
        if (group.size() > 1) {
            JsonObject shared = new JsonObject();
            shared.addProperty("index", group.indexOf(node) + 1);
            shared.addProperty("size", group.size());
            shared.addProperty("busy", round3(graph.sharedBusy(group)));
            shared.addProperty("group", node.properties.get(CoreModelProps.SHARED_GROUP));
            o.add("shared", shared);
        }
        JsonObject metrics = new JsonObject();
        metrics.addProperty("eut", round3(node.isGenerator() ? node.role.getTotalPower() : -node.role.getTotalPower()));
        metrics.addProperty("durationSec", round3(node.role.getEffectiveDurationSeconds()));
        metrics.addProperty("parallel", node.getTotalParallel());
        metrics.addProperty("efficiency", node.getEfficiency());
        metrics.addProperty("machineCount", node.getMachineCount());
        metrics.addProperty("overclockMode", node.getOverclockMode() != null ? node.getOverclockMode().name() : "STANDARD");
        metrics.addProperty("isGenerator", node.isGenerator());
        o.add("metrics", metrics);
        // The card's parts, from its top left, laid out as in the game. Hidden slots are left out.
        var layout = ClientGuiLayout.compute(node, 0, 0, Toggle.OFF);
        var card = layout.cardBounds;
        JsonArray inputs = new JsonArray(), outputs = new JsonArray();
        for (var port : layout.ports(Side.INPUT)) {
            int i = port.portIndex();
            if (i >= node.inputs.size()) continue;
            JsonObject p = stack(node.inputs.get(i), CoreModelNodeLogic.Rates.getInputSlotRate(node, i, RateBasis.EFFECTIVE));
            p.addProperty("portId", "in_" + i);
            p.addProperty("wired", wired.contains(node.id + "|in|" + i));
            place(p, port, card);
            inputs.add(p);
        }
        for (var port : layout.ports(Side.OUTPUT)) {
            int i = port.portIndex();
            if (i >= node.outputs.size()) continue;
            JsonObject p = stack(node.outputs.get(i), CoreModelNodeLogic.Rates.getOutputSlotRate(node, i, RateBasis.EFFECTIVE));
            p.addProperty("portId", "out_" + i);
            p.addProperty("wired", wired.contains(node.id + "|out|" + i));
            if (node.portVisibility.isOutputPortVoided(i)) p.addProperty("voided", true);
            place(p, port, card);
            outputs.add(p);
        }
        o.add("inputs", inputs);
        o.add("outputs", outputs);
        if (!node.isJunction()) o.addProperty("middleY", layout.countBoxBounds.y() - 34 - card.y());
        if (node.hasPowerTile()) {
            JsonObject power = new JsonObject();
            power.addProperty("port", node.powerSlot());
            power.add("tile", rect(layout.powerTileBounds, card));
            power.addProperty("eut", round3(Math.abs(node.getEffectiveTotalEUt())));
            power.addProperty("amps", round3(Math.abs(node.getEffectiveTotalEUt()) / or(node.getTargetTier(), CoreModelTypes.Voltage.LV).voltage));
            o.add("powerTile", power);
        }
        CoreSolver.Reason reason = CoreSolver.reason(graph, node);
        if (reason != null) {
            JsonObject r = new JsonObject();
            r.addProperty("kind", reason.kind().name());
            r.addProperty("port", reason.port());
            r.addProperty("text", reason.text(node));
            o.add("reason", r);
        }
        if (node.isJunction()) {
            o.addProperty("supplyMode", node.getSupplyMode().name());
            // A source or sink tile: the rate over its one slot, and the fixed supply or drain it is set to.
            if (node.isSupplyTile()) {
                o.addProperty("tileRate", round3(CoreSolver.tileFlow(graph, node)));
                o.addProperty("setRate", round3(node.isFixedDrain() ? node.getExternalDrainRate() : node.getExternalSupplyRate()));
            }
            o.addProperty("allocatedInputRate", round3(node.getAllocatedInputRate()));
            o.addProperty("allocatedExportRate", round3(node.getAllocatedExportRate()));
            if (node.isLinkedJunction()) o.add("linkedSource", linkedSource(node, graph));
            if (!node.getExportTargets().isEmpty()) {
                JsonArray targets = new JsonArray();
                for (CoreModelTypes.Ports.CrossPageTarget t : node.getExportTargets()) {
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

    /** A slot's tile {x, y, w, h} and the point its wires meet {x, y}, from the card's top left. */
    private static void place(JsonObject p, ClientGuiLayout.Bounds.PortBounds port, ClientGuiLayout.Bounds.RectBounds card) {
        p.add("tile", rect(port.slotBounds(), card));
        JsonArray anchor = new JsonArray();
        anchor.add(port.anchorX() - card.x());
        anchor.add(port.anchorY() - card.y());
        p.add("anchor", anchor);
    }

    private static JsonArray rect(ClientGuiLayout.Bounds.RectBounds r, ClientGuiLayout.Bounds.RectBounds card) {
        JsonArray a = new JsonArray();
        for (int v : new int[]{r.x() - card.x(), r.y() - card.y(), r.width(), r.height()}) a.add(v);
        return a;
    }

    private static JsonObject linkedSource(CoreModelNode node, CoreModelGraph graph) {
        JsonObject link = new JsonObject();
        String srcPageId = node.getLinkedSourcePageId();
        String srcNodeId = node.getLinkedSourceNodeId();
        link.addProperty("pageId", srcPageId);
        link.addProperty("nodeId", srcNodeId);
        CoreStoragePages.Page srcPage = !blank(srcPageId) ? CoreStorage.PageRegistry.resolvePage(srcPageId) : null;
        CoreModelNode srcNode = srcPage != null && srcNodeId != null ? srcPage.graph.findNodeById(srcNodeId) : null;
        link.addProperty("pageName", pageName(srcPage, srcPageId));
        link.addProperty("nodeName", srcNode != null && !blank(srcNode.name) ? srcNode.name : srcNodeId != null ? srcNodeId : "");
        link.addProperty("isBroken", srcPage == null || srcNode == null);
        CoreSolverWorkspace.WorkspaceFlowResult flowResult = CoreSolverWorkspace.lastResult;
        link.addProperty("isCircular", flowResult != null && flowResult.isCircular(node.id));
        double demand = CoreSolver.portDemand(graph, node, 0, RateBasis.NOMINAL);
        link.addProperty("demandRate", round3(demand));
        link.addProperty("isStarved", demand > EPS && node.getAllocatedInputRate() < demand - EPS);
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
        if (page != null && !blank(page.name)) return page.name;
        return or(fallbackId, "");
    }

    static String machineId(CoreModelNode node) {
        if (node.isModule()) return CoreSolverModules.main(node.outputs).filter(s -> !s.isFluid() && s.id != null).map(s -> s.id.toString()).orElse("");
        if (node.getMachineIcon() != null) return node.getMachineIcon().toString();
        if (!blank(node.getAvailableWorkstations())) { return node.getAvailableWorkstations().get(0).toString(); }
        return node.getRecipeCategoryId() != null ? node.getRecipeCategoryId().toString() : "";
    }

    private static JsonObject stack(CoreModelRecipe.Stack stack, double rate) {
        JsonObject p = new JsonObject();
        p.addProperty("type", stack.isFluid() ? "FLUID" : stack.isStressUnit() ? "STRESS" : "ITEM");
        p.addProperty("id", stack.id != null ? stack.id.toString() : "");
        p.addProperty("displayName", or(stack.getDisplayName(), ""));
        p.addProperty("amount", stack.amount);
        p.addProperty("ratePerSec", round3(rate));
        return p;
    }

    private static JsonObject connection(CoreModelGraph.ConnectionEdge edge, CoreModelGraph graph) {
        JsonObject o = new JsonObject();
        o.addProperty("fromNode", edge.fromNodeId());
        o.addProperty("fromPort", "out_" + edge.outputIndex());
        o.addProperty("toNode", edge.toNodeId());
        o.addProperty("toPort", "in_" + edge.inputIndex());
        CoreModelNode from = graph.findNodeById(edge.fromNodeId());
        boolean validOut = from != null && edge.outputIndex() >= 0 && edge.outputIndex() < from.outputs.size();
        String unit = "items/s";
        if (validOut) {
            CoreModelRecipe.Stack out = from.outputs.get(edge.outputIndex());
            if (out.isFluid()) unit = "L/s";
            else if (out.isStressUnit()) unit = "su";
        }
        double rate = validOut ? flowRate(graph, edge) : 0.0;
        o.addProperty("flowRate", round3(rate));
        if (graph.isPowerWire(edge)) o.addProperty("power", true);
        CompatPipes.Fit pipe = validOut ? CompatPipes.fit(from.outputs.get(edge.outputIndex()), rate) : null;
        if (pipe != null) {
            JsonObject p = new JsonObject();
            p.addProperty("step", pipe.step());
            p.addProperty("count", pipe.count());
            p.addProperty("text", pipe.text());
            if (pipe.tag() != null) p.addProperty("tag", pipe.tag());
            o.add("pipe", p);
        }
        o.addProperty("unit", unit);
        o.addProperty("priority", edge.priority());
        o.addProperty("weight", edge.weight());
        return o;
    }

    /** What a wire carries, as the rate math shares it out; into a machine, no more than the machine uses. */
    static double flowRate(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge) {
        double flow = CoreSolver.edgeFlow(graph, edge);
        CoreModelNode to = graph.findNodeById(edge.toNodeId());
        return to != null && !to.isJunction() ? Math.min(flow, CoreSolver.demand(graph, to, edge.inputIndex())) : flow;
    }

    private static JsonObject box(CoreModelBox box) {
        JsonObject o = new JsonObject();
        o.addProperty("id", box.id);
        o.addProperty("title", box.title);
        o.addProperty("color", box.color);
        o.addProperty("posX", box.posX);
        o.addProperty("posY", box.posY);
        o.addProperty("width", box.width);
        o.addProperty("height", box.height);
        return o;
    }

    private static double round3(double val) { return Math.round(val * 1000.0) / 1000.0; }
}
