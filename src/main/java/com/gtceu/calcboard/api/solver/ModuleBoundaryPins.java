package com.gtceu.calcboard.api.solver;

import com.gtceu.calcboard.api.model.BoundaryPinNode;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.IngredientStack;
import com.gtceu.calcboard.api.model.ModuleInputPin;
import com.gtceu.calcboard.api.model.ModuleOutputPin;
import com.gtceu.calcboard.api.model.RecipeNode;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Adds module input and output pins to a sub-page after the module was created.
 * Grouping only creates pins once, so machines added later (or deleted pins) would otherwise need a full regroup.
 */
public final class ModuleBoundaryPins {

    private static final double INPUT_PIN_OFFSET = 80.0;
    private static final double OUTPUT_PIN_OFFSET = 48.0;
    private static final double PIN_SPACING = 48.0;
    private static final double DEFAULT_CARD_WIDTH = 180.0;

    private ModuleBoundaryPins() {}

    /**
     * What was added, so the caller can record it as one undo step.
     */
    public record Added(List<RecipeNode> pins, List<FlowGraph.ConnectionEdge> edges) {
        public boolean isEmpty() {
            return edges.isEmpty();
        }
    }

    /**
     * Gives every unwired slot a pin. Slots that already have a wire, are hidden or are voided are left alone.
     */
    public static Added addMissing(FlowGraph subGraph) {
        Added added = new Added(new ArrayList<>(), new ArrayList<>());
        if (subGraph == null) return added;
        for (RecipeNode node : List.copyOf(subGraph.getNodes())) {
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
    public static Added addForPort(FlowGraph subGraph, RecipeNode node, boolean isInput, int portIndex) {
        Added added = new Added(new ArrayList<>(), new ArrayList<>());
        if (subGraph == null || !isMachine(node) || portIndex < 0) return added;
        int portCount = isInput ? node.getInputs().size() : node.getOutputs().size();
        if (portIndex >= portCount || hasPin(subGraph, node, isInput, portIndex)) return added;
        connectPin(subGraph, node, isInput, portIndex, added);
        return added;
    }

    public static boolean hasPin(FlowGraph subGraph, RecipeNode node, boolean isInput, int portIndex) {
        for (FlowGraph.ConnectionEdge edge : subGraph.getConnections()) {
            if (!touchesPort(edge, node, isInput, portIndex)) continue;
            RecipeNode other = subGraph.findNodeById(isInput ? edge.fromNodeId() : edge.toNodeId());
            if (other != null && other.isBoundaryPin()) return true;
        }
        return false;
    }

    private static boolean isMachine(RecipeNode node) {
        return node != null && !node.isReroute() && !node.isBoundaryPin();
    }

    private static boolean isWired(FlowGraph subGraph, RecipeNode node, boolean isInput, int portIndex) {
        for (FlowGraph.ConnectionEdge edge : subGraph.getConnections()) {
            if (touchesPort(edge, node, isInput, portIndex)) return true;
        }
        return false;
    }

    private static boolean touchesPort(FlowGraph.ConnectionEdge edge, RecipeNode node, boolean isInput, int portIndex) {
        return isInput
                ? edge.toNodeId().equals(node.getId()) && edge.inputIndex() == portIndex
                : edge.fromNodeId().equals(node.getId()) && edge.outputIndex() == portIndex;
    }

    private static void connectPin(FlowGraph subGraph, RecipeNode node, boolean isInput, int portIndex, Added added) {
        IngredientStack stack = isInput ? node.getInputs().get(portIndex) : node.getOutputs().get(portIndex);
        if (stack == null || stack.getId() == null) return;

        RecipeNode pin = findPin(subGraph, stack, isInput);
        if (pin == null) {
            double rate = isInput ? node.getInputSlotRate(portIndex, false) : node.getOutputSlotRate(portIndex, false);
            pin = createPin(subGraph, stack.withAmount(rate), isInput);
            added.pins().add(pin);
        }
        FlowGraph.ConnectionEdge edge = isInput
                ? new FlowGraph.ConnectionEdge(pin.getId(), 0, node.getId(), portIndex)
                : new FlowGraph.ConnectionEdge(node.getId(), portIndex, pin.getId(), 0);
        subGraph.addConnection(edge);
        added.edges().add(edge);
    }

    private static RecipeNode findPin(FlowGraph subGraph, IngredientStack stack, boolean isInput) {
        for (RecipeNode node : subGraph.getNodes()) {
            if (isPinOnSide(node, isInput) && stack.equals(node.asBoundaryPin().getBoundIngredient())) return node;
        }
        return null;
    }

    private static boolean isPinOnSide(RecipeNode node, boolean isInput) {
        return node != null && node.isBoundaryPin()
                && (node.asBoundaryPin().getDirection() == BoundaryPinNode.PinDirection.INPUT) == isInput;
    }

    private static RecipeNode createPin(FlowGraph subGraph, IngredientStack stack, boolean isInput) {
        String id = UUID.randomUUID().toString();
        RecipeNode pin = isInput
                ? new ModuleInputPin(id, stack.getDisplayName(), stack)
                : new ModuleOutputPin(id, stack.getDisplayName(), stack);
        placePin(subGraph, pin, isInput);
        subGraph.addNode(pin);
        return pin;
    }

    /**
     * Inputs line up left of the machines and outputs right of them, below any pin already on that side.
     */
    private static void placePin(FlowGraph subGraph, RecipeNode pin, boolean isInput) {
        double minX = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double nextY = Double.MAX_VALUE;
        double lowestPinY = -Double.MAX_VALUE;
        for (RecipeNode node : subGraph.getNodes()) {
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
