package com.gtceu.calcboard.client.web;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.gtceu.calcboard.api.history.BoardCommand;
import com.gtceu.calcboard.api.history.ComponentDeleter;
import com.gtceu.calcboard.api.history.HistoryManager;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.storage.BoardPage;
import com.gtceu.calcboard.client.gui.interaction.CanvasSingleWireHandler;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Applies one edit sent by the web board to a page, and records it in that page's undo history,
 * which the in-game board shares. Must run on the game's main thread.
 */
public final class BoardEdits {

    /** A request the board cannot carry out. The message is shown in the browser. */
    public static final class EditException extends Exception {
        public EditException(String message) {
            super(message);
        }
    }

    /** Machine counts above this are almost certainly typos. */
    static final double MAX_MACHINE_COUNT = 1_000_000;

    private BoardEdits() {}

    /** Returns what was done, for example "Move 2 components". */
    public static String apply(BoardPage page, JsonObject edit) throws EditException {
        FlowGraph graph = page.getGraph();
        HistoryManager history = page.getHistoryManager();
        String action = text(edit, "action");
        switch (action) {
            case "move" -> {
                return record(history, move(graph, edit));
            }
            case "connect" -> {
                return record(history, connect(graph, edit));
            }
            case "disconnect" -> {
                return record(history, disconnect(graph, edit));
            }
            case "delete" -> {
                return record(history, delete(graph, edit));
            }
            case "count" -> {
                return record(history, setCount(graph, edit));
            }
            case "undo" -> {
                BoardCommand done = history.undo(graph);
                if (done == null) throw new EditException("Nothing to undo.");
                return "Undo: " + done.getDescription();
            }
            case "redo" -> {
                BoardCommand done = history.redo(graph);
                if (done == null) throw new EditException("Nothing to redo.");
                return "Redo: " + done.getDescription();
            }
            default -> throw new EditException("Unknown action: " + action);
        }
    }

    private static String record(HistoryManager history, BoardCommand command) {
        history.record(command);
        return command.getDescription();
    }

    private static BoardCommand move(FlowGraph graph, JsonObject edit) throws EditException {
        Map<String, double[]> deltas = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : object(edit, "nodes").entrySet()) {
            RecipeNode node = node(graph, entry.getKey());
            JsonArray xy = entry.getValue().isJsonArray() ? entry.getValue().getAsJsonArray() : null;
            if (xy == null || xy.size() != 2) throw new EditException("A move needs [x, y] for each machine.");
            double dx = finite(xy.get(0));
            double dy = finite(xy.get(1));
            if (dx != 0 || dy != 0) deltas.put(node.getId(), new double[]{dx, dy});
        }
        if (deltas.isEmpty()) throw new EditException("Nothing moved.");
        for (Map.Entry<String, double[]> entry : deltas.entrySet()) {
            RecipeNode node = graph.findNodeById(entry.getKey());
            node.setPosX(node.getPosX() + entry.getValue()[0]);
            node.setPosY(node.getPosY() + entry.getValue()[1]);
        }
        return new BoardCommand.MoveComponentsCommand(deltas);
    }

    private static BoardCommand connect(FlowGraph graph, JsonObject edit) throws EditException {
        FlowGraph.ConnectionEdge wanted = wire(graph, edit);
        if (findWire(graph, wanted) != null) throw new EditException("These slots are already wired.");
        RecipeNode from = graph.findNodeById(wanted.fromNodeId());
        RecipeNode to = graph.findNodeById(wanted.toNodeId());
        CanvasSingleWireHandler.bindRerouteStacks(from, to, wanted.outputIndex(), wanted.inputIndex());
        CanvasSingleWireHandler.alignAlternativeFluids(from, to, wanted.outputIndex(), wanted.inputIndex(), null, null);
        graph.addConnection(wanted);
        return new BoardCommand.ConnectWireCommand(wanted);
    }

    private static BoardCommand disconnect(FlowGraph graph, JsonObject edit) throws EditException {
        FlowGraph.ConnectionEdge existing = findWire(graph, wire(graph, edit));
        if (existing == null) throw new EditException("There is no such wire.");
        graph.removeConnection(existing);
        return new BoardCommand.DisconnectWireCommand(existing);
    }

    private static BoardCommand delete(FlowGraph graph, JsonObject edit) throws EditException {
        Set<String> ids = new LinkedHashSet<>();
        for (JsonElement id : array(edit, "nodes")) {
            ids.add(node(graph, id.isJsonPrimitive() ? id.getAsString() : "").getId());
        }
        if (ids.isEmpty()) throw new EditException("Nothing to delete.");
        ComponentDeleter.Result result = ComponentDeleter.delete(graph, ids, Set.of(), Set.of());
        if (result.command() == null) throw new EditException("Nothing to delete.");
        return result.command();
    }

    private static BoardCommand setCount(FlowGraph graph, JsonObject edit) throws EditException {
        RecipeNode node = node(graph, text(edit, "node"));
        if (!node.isMachine() && !node.isModule()) throw new EditException("Only machines and modules have a count.");
        double count = finite(edit.get("count"));
        if (count <= 0 || count > MAX_MACHINE_COUNT) throw new EditException("The count must be above 0.");
        double old = node.getMachineCount();
        if (old == count) throw new EditException("The count is already " + count + ".");
        node.setMachineCount(count);
        return BoardCommand.ModifyPropertyCommand.machineCount(node.getId(), old, count);
    }

    private static FlowGraph.ConnectionEdge wire(FlowGraph graph, JsonObject edit) throws EditException {
        RecipeNode from = node(graph, text(edit, "from"));
        RecipeNode to = node(graph, text(edit, "to"));
        int out = index(edit, "out", from.getOutputs().size());
        int in = index(edit, "in", to.getInputs().size());
        if (from == to) throw new EditException("A machine cannot be wired to itself.");
        return new FlowGraph.ConnectionEdge(from.getId(), out, to.getId(), in);
    }

    private static FlowGraph.ConnectionEdge findWire(FlowGraph graph, FlowGraph.ConnectionEdge wanted) {
        for (FlowGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.fromNodeId().equals(wanted.fromNodeId()) && edge.outputIndex() == wanted.outputIndex()
                    && edge.toNodeId().equals(wanted.toNodeId()) && edge.inputIndex() == wanted.inputIndex()) {
                return edge;
            }
        }
        return null;
    }

    private static RecipeNode node(FlowGraph graph, String id) throws EditException {
        RecipeNode node = graph.findNodeById(id);
        if (node == null) throw new EditException("That machine is no longer on this page. Reload the page.");
        return node;
    }

    private static String text(JsonObject edit, String key) throws EditException {
        JsonElement value = edit.get(key);
        if (value == null || !value.isJsonPrimitive()) throw new EditException("Missing '" + key + "'.");
        return value.getAsString();
    }

    private static JsonObject object(JsonObject edit, String key) throws EditException {
        JsonElement value = edit.get(key);
        if (value == null || !value.isJsonObject()) throw new EditException("Missing '" + key + "'.");
        return value.getAsJsonObject();
    }

    private static JsonArray array(JsonObject edit, String key) throws EditException {
        JsonElement value = edit.get(key);
        if (value == null || !value.isJsonArray()) throw new EditException("Missing '" + key + "'.");
        return value.getAsJsonArray();
    }

    private static int index(JsonObject edit, String key, int size) throws EditException {
        double value = finite(edit.get(key));
        if (value != Math.rint(value) || value < 0 || value >= size) throw new EditException("That slot does not exist.");
        return (int) value;
    }

    private static double finite(JsonElement value) throws EditException {
        try {
            double number = value.getAsDouble();
            if (Double.isFinite(number)) return number;
        } catch (RuntimeException ignored) {
            // falls through to the error below
        }
        throw new EditException("Expected a number.");
    }
}
