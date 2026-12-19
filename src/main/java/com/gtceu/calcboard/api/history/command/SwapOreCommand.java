package com.gtceu.calcboard.api.history.command;

import com.gtceu.calcboard.api.history.BoardCommand;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.IngredientStack;
import com.gtceu.calcboard.api.model.NodePortVisibility;
import com.gtceu.calcboard.api.model.RecipeNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Changes every machine, junction and module pin of an ore line at once, as a single undo step.
 */
public class SwapOreCommand implements BoardCommand {

    /**
     * Everything a swap can change on one node.
     */
    public interface NodeState {
        void restore(RecipeNode node);

        static NodeState of(RecipeNode node) {
            if (node.isBoundaryPin()) {
                return new PinState(node.getRawName(), copyOf(node.asBoundaryPin().getBoundIngredient()), copyOf(node.getInputs()), copyOf(node.getOutputs()));
            }
            if (node.isJunction()) {
                return new JunctionState(node.getRawName(), copyOf(node.getRerouteIngredient()), node.getTargetBatchAmount());
            }
            NodePortVisibility visibility = new NodePortVisibility();
            visibility.copyFrom(node.getPortVisibility());
            return new MachineState(SwitchRecipeCommand.RecipeSnapshot.of(node), visibility);
        }
    }

    private record MachineState(SwitchRecipeCommand.RecipeSnapshot recipe, NodePortVisibility visibility) implements NodeState {
        @Override
        public void restore(RecipeNode node) {
            recipe.applyTo(node);
            // Ports are rebuilt from the recipe, which forgets which alternative was picked.
            int count = Math.min(node.getInputs().size(), recipe.inputs().size());
            for (int i = 0; i < count; i++) {
                node.getInputs().get(i).selectAlternative(recipe.inputs().get(i).getId());
            }
            node.getPortVisibility().copyFrom(visibility);
        }
    }

    private record JunctionState(String name, IngredientStack ingredient, double targetBatch) implements NodeState {
        @Override
        public void restore(RecipeNode node) {
            if (ingredient == null) {
                node.unbindRerouteIngredient();
            } else {
                node.bindRerouteIngredient(ingredient.copy());
            }
            node.setName(name);
            node.setTargetBatchAmount(targetBatch);
        }
    }

    private record PinState(String name, IngredientStack ingredient, List<IngredientStack> inputs, List<IngredientStack> outputs) implements NodeState {
        @Override
        public void restore(RecipeNode node) {
            node.asBoundaryPin().setBoundIngredient(ingredient);
            node.getInputs().clear();
            node.getInputs().addAll(copyOf(inputs));
            node.getOutputs().clear();
            node.getOutputs().addAll(copyOf(outputs));
            node.setBaseSpecOnly(null);
            node.setName(name);
        }
    }

    private final Map<String, NodeState> before;
    private final Map<String, NodeState> after;
    private final List<FlowGraph.ConnectionEdge> edgesBefore;
    private final List<FlowGraph.ConnectionEdge> edgesAfter;

    public SwapOreCommand(
            Map<String, NodeState> before,
            Map<String, NodeState> after,
            List<FlowGraph.ConnectionEdge> edgesBefore,
            List<FlowGraph.ConnectionEdge> edgesAfter
    ) {
        this.before = new LinkedHashMap<>(before);
        this.after = new LinkedHashMap<>(after);
        this.edgesBefore = new ArrayList<>(edgesBefore);
        this.edgesAfter = new ArrayList<>(edgesAfter);
    }

    @Override
    public void undo(FlowGraph graph) {
        apply(graph, before, edgesBefore);
    }

    @Override
    public void redo(FlowGraph graph) {
        apply(graph, after, edgesAfter);
    }

    private static void apply(FlowGraph graph, Map<String, NodeState> states, List<FlowGraph.ConnectionEdge> edges) {
        states.forEach((id, state) -> {
            RecipeNode node = graph.findNodeById(id);
            if (node != null) state.restore(node);
        });
        graph.clearConnections();
        graph.addConnections(edges);
        graph.invalidatePortStatsCache();
    }

    @Override
    public String getDescription() {
        return "Swap ore";
    }

    private static IngredientStack copyOf(IngredientStack stack) {
        return stack != null ? stack.copy() : null;
    }

    private static List<IngredientStack> copyOf(List<IngredientStack> stacks) {
        List<IngredientStack> copy = new ArrayList<>();
        for (IngredientStack stack : stacks) copy.add(stack.copy());
        return copy;
    }
}
