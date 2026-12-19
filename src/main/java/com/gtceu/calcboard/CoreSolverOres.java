package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreHistoryCommands.SwapOre.NodeState;
import com.gtceu.calcboard.CoreModelGraph.ConnectionEdge;
import com.gtceu.calcboard.CoreSolverOres.Items.MaterialChange;
import com.gtceu.calcboard.CoreSolverOres.Items.OreItem;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;

/**
 * Changes a whole ore processing line from one ore to another.
 * <p>
 * The line is everything joined by wires that carry the old ore in some stage (ore, crushed, purified, ...),
 * so several first machines feeding one washer are swapped together. From the first machines the change is
 * carried downstream: each machine moves to the recipe of its own category that takes the new item.
 */
public final class CoreSolverOres {

    /** Building a machine from a recipe is slow, so only the closest recipes are built and compared. */
    private static final int MAX_BUILT_CANDIDATES = 16;

    public interface RecipeSource {
        List<CoreModelRecipe.Searchable> inCategory(ResourceLocation categoryId);

        CoreModelNode build(CoreModelRecipe.Searchable recipe);
    }

    /** A slot that takes an ore. */
    public record OreSlot(CoreModelNode machine, int inputIndex) {
        private OreItem ore() {
            return Items.parse(machine.getInputs().get(inputIndex).getId());
        }
    }

    public record OreChoice(String material, ResourceLocation itemId) {}

    /**
     * @param leftBehind nodes that lost a wire because they could not follow the new ore
     */
    public record Result(CoreHistoryCommands.SwapOre command, int changedMachines, Set<String> leftBehind) {}

    private record Change(CoreModelNode node, int inputIndex, CoreModelRecipe.Stack from, CoreModelRecipe.Stack to) {}

    private record Candidate(CoreModelNode recipe, int inputMismatch, boolean sameCircuit, int keptOutputs, double distance) {}

    /** Where each old slot went; -1 when it is gone. */
    private record SlotMoves(int[] inputs, int[] outputs) {}

    private final CoreModelGraph graph;
    private final RecipeSource recipes;

    private final Map<String, NodeState> before = new LinkedHashMap<>();
    private final Map<String, SlotMoves> changed = new LinkedHashMap<>();
    private final Deque<Change> pending = new ArrayDeque<>();
    private List<ConnectionEdge> oldEdges = List.of();
    private Set<String> line = Set.of();

    public CoreSolverOres(CoreModelGraph graph, RecipeSource recipes) {
        this.graph = graph;
        this.recipes = recipes;
    }

    /**
     * The ore slot behind a clicked slot, or null when it has nothing to do with ore.
     * An output leads to the ore input of its own machine, or else to the machine it is wired to.
     */
    public static OreSlot findOreSlot(CoreModelGraph graph, CoreModelNode node, boolean isInput, int portIndex) {
        if (!isPlainMachine(node)) return null;
        List<CoreModelRecipe.Stack> ports = isInput ? node.getInputs() : node.getOutputs();
        if (portIndex < 0 || portIndex >= ports.size()) return null;
        OreItem ore = oreOf(ports.get(portIndex));
        if (ore == null) return null;
        if (isInput) return new OreSlot(node, portIndex);

        int ownInput = findOreInput(node, ore.material());
        if (ownInput >= 0) return new OreSlot(node, ownInput);
        return graph != null ? findConsumer(graph, node, portIndex, ore.material()) : null;
    }

    /**
     * Every other ore the first machine of the line can take.
     */
    public List<OreChoice> listOres(OreSlot clicked) {
        OreSlot first = firstMachineSlot(clicked);
        OreItem current = first.ore();
        Map<String, ResourceLocation> byMaterial = new TreeMap<>();
        for (CoreModelRecipe.Searchable recipe : recipes.inCategory(first.machine().getRecipeCategoryId())) {
            if (!recipe.isSupported() || recipe.inputIds() == null) continue;
            for (ResourceLocation id : recipe.inputIds()) {
                OreItem ore = Items.parse(id);
                if (ore == null || ore.form() != current.form() || ore.material().equals(current.material())) continue;
                if (!keepsAnOutput(first.machine(), recipe, new MaterialChange(current.material(), ore.material()))) continue;
                byMaterial.merge(ore.material(), id, (a, b) -> closerRock(a, b, current.stone()));
            }
        }
        List<OreChoice> choices = new ArrayList<>();
        byMaterial.forEach((material, id) -> choices.add(new OreChoice(material, id)));
        return choices;
    }

    /**
     * Swaps the line. Returns null, with the board untouched, when no machine could take the new ore.
     */
    public Result swap(OreSlot clicked, String material) {
        before.clear();
        changed.clear();
        pending.clear();
        oldEdges = List.copyOf(graph.getConnections());
        List<Change> roots = new ArrayList<>();
        for (OreSlot root : findRoots(clicked)) {
            Change change = createRootChange(root, material);
            if (change != null) roots.add(change);
        }
        line = findDownstream(roots);
        for (Change root : roots) apply(root);
        while (!pending.isEmpty()) {
            Change change = pending.poll();
            if (!isFedFromOutside(change)) apply(change);
        }

        int machines = (int) changed.keySet().stream().filter(id -> isPlainMachine(graph.findNodeById(id))).count();
        if (machines == 0) {
            new CoreHistoryCommands.SwapOre(before, Map.of(), oldEdges, oldEdges).undo(graph);
            return null;
        }

        Set<String> leftBehind = new LinkedHashSet<>();
        List<ConnectionEdge> newEdges = rewire(leftBehind);
        graph.clearConnections();
        graph.addConnections(newEdges);
        graph.invalidatePortStatsCache();

        Map<String, NodeState> after = new LinkedHashMap<>();
        for (String id : before.keySet()) after.put(id, NodeState.of(graph.findNodeById(id)));
        return new Result(new CoreHistoryCommands.SwapOre(before, after, oldEdges, newEdges), machines, leftBehind);
    }

    // ---------------------------------------------------------------- finding the line

    /**
     * Slots where the ore enters the line. A junction or module pin is returned with input index 0.
     */
    private List<OreSlot> findRoots(OreSlot clicked) {
        String material = clicked.ore().material();
        Set<String> members = findMembers(clicked, material);
        List<OreSlot> roots = new ArrayList<>();
        for (String id : members) {
            CoreModelNode node = graph.findNodeById(id);
            if (node == null || !canFollow(node, material)) continue;
            int slots = isRelay(node) ? 1 : node.getInputs().size();
            for (int i = 0; i < slots; i++) {
                boolean takesOre = isRelay(node) || isOre(node.getInputs().get(i), material);
                if (takesOre && !isFedByMember(node, i, members, material)) roots.add(new OreSlot(node, i));
            }
        }
        return roots.isEmpty() ? List.of(clicked) : roots;
    }

    private Set<String> findMembers(OreSlot clicked, String material) {
        Set<String> members = new LinkedHashSet<>();
        Deque<CoreModelNode> queue = new ArrayDeque<>();
        members.add(clicked.machine().getId());
        queue.add(clicked.machine());
        while (!queue.isEmpty()) {
            CoreModelNode node = queue.poll();
            for (ConnectionEdge edge : graph.getConnections()) {
                boolean leaves = edge.fromNodeId().equals(node.getId());
                if (!leaves && !edge.toNodeId().equals(node.getId())) continue;
                if (!carriesOre(edge, material)) continue;
                CoreModelNode other = graph.findNodeById(leaves ? edge.toNodeId() : edge.fromNodeId());
                if (other != null && members.add(other.getId()) && canFollow(other, material)) queue.add(other);
            }
        }
        return members;
    }

    private boolean isFedByMember(CoreModelNode node, int inputIndex, Set<String> members, String material) {
        for (ConnectionEdge edge : graph.getConnections()) {
            if (!entersSlot(edge, node, inputIndex) || edge.fromNodeId().equals(node.getId())) continue;
            CoreModelNode feeder = graph.findNodeById(edge.fromNodeId());
            if (feeder != null && members.contains(feeder.getId()) && carriesOre(edge, material) && canFollow(feeder, material)) return true;
        }
        return false;
    }

    /** A machine that makes ore from something else (a miner) is stuck on its ore. */
    private static boolean canFollow(CoreModelNode node, String material) {
        if (isRelay(node)) return !node.isLinkedJunction();
        return isPlainMachine(node) && findOreInput(node, material) >= 0;
    }

    private boolean carriesOre(ConnectionEdge edge, String material) {
        CoreModelRecipe.Stack stack = stackAt(graph.findNodeById(edge.fromNodeId()), false, edge.outputIndex());
        if (stack == null) stack = stackAt(graph.findNodeById(edge.toNodeId()), true, edge.inputIndex());
        return isOre(stack, material);
    }

    private OreSlot firstMachineSlot(OreSlot clicked) {
        for (OreSlot root : findRoots(clicked)) {
            OreSlot slot = toMachineSlot(root, clicked.ore().material());
            if (slot != null) return slot;
        }
        return clicked;
    }

    private OreSlot toMachineSlot(OreSlot root, String material) {
        return isRelay(root.machine()) ? findConsumer(graph, root.machine(), 0, material) : root;
    }

    /** Follows a wire through junctions to the first machine that takes the ore. */
    private static OreSlot findConsumer(CoreModelGraph graph, CoreModelNode source, int outputIndex, String material) {
        Set<String> seen = new HashSet<>();
        Deque<CoreModelNode> queue = new ArrayDeque<>();
        queue.add(source);
        seen.add(source.getId());
        while (!queue.isEmpty()) {
            CoreModelNode node = queue.poll();
            for (ConnectionEdge edge : graph.getConnections()) {
                if (!edge.fromNodeId().equals(node.getId())) continue;
                if (node == source && !isRelay(node) && edge.outputIndex() != outputIndex) continue;
                CoreModelNode target = graph.findNodeById(edge.toNodeId());
                if (target == null) continue;
                if (isRelay(target)) {
                    if (seen.add(target.getId())) queue.add(target);
                } else if (isPlainMachine(target) && isOre(stackAt(target, true, edge.inputIndex()), material)) {
                    return new OreSlot(target, edge.inputIndex());
                }
            }
        }
        return null;
    }

    private Set<String> findDownstream(List<Change> roots) {
        Set<String> found = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        for (Change root : roots) {
            if (found.add(root.node().getId())) queue.add(root.node().getId());
        }
        while (!queue.isEmpty()) {
            String id = queue.poll();
            for (ConnectionEdge edge : oldEdges) {
                if (edge.fromNodeId().equals(id) && found.add(edge.toNodeId())) queue.add(edge.toNodeId());
            }
        }
        return found;
    }

    private boolean isFedFromOutside(Change change) {
        for (ConnectionEdge edge : oldEdges) {
            if (entersSlot(edge, change.node(), change.inputIndex()) && !line.contains(edge.fromNodeId())) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- changing nodes

    private Change createRootChange(OreSlot root, String material) {
        OreSlot slot = root;
        CoreModelRecipe.Stack from = stackAt(root.machine(), true, root.inputIndex());
        if (isRelay(root.machine())) {
            slot = from != null && oreOf(from) != null ? toMachineSlot(root, oreOf(from).material()) : null;
        }
        ResourceLocation newId = slot != null ? findOreItem(slot, material) : null;
        return newId != null ? new Change(root.machine(), root.inputIndex(), from.copy(), createStack(newId, from)) : null;
    }

    private ResourceLocation findOreItem(OreSlot slot, String material) {
        OreItem current = slot.ore();
        ResourceLocation best = null;
        for (CoreModelRecipe.Searchable recipe : recipes.inCategory(slot.machine().getRecipeCategoryId())) {
            if (recipe.inputIds() == null) continue;
            for (ResourceLocation id : recipe.inputIds()) {
                OreItem ore = Items.parse(id);
                if (ore == null || ore.form() != current.form() || !ore.material().equals(material)) continue;
                best = best == null ? id : closerRock(best, id, current.stone());
            }
        }
        return best;
    }

    private void apply(Change change) {
        CoreModelNode node = change.node();
        if (changed.containsKey(node.getId())) return;
        if (isRelay(node)) {
            if (!node.isLinkedJunction()) relabel(change);
        } else if (isPlainMachine(node)) {
            switchMachine(change);
        }
    }

    private void relabel(Change change) {
        CoreModelNode node = change.node();
        remember(node);
        CoreModelRecipe.Stack own = stackAt(node, true, 0);
        CoreModelRecipe.Stack from = own != null ? own.copy() : change.from();
        CoreModelRecipe.Stack bound = createStack(change.to().getId(), from);
        if (node.isBoundaryPin()) {
            boolean autoNamed = from.getDisplayName().equals(node.getRawName());
            node.asBoundaryPin().setBoundIngredient(bound);
            node.getInputs().replaceAll(ignored -> bound.copy());
            node.getOutputs().replaceAll(ignored -> bound.copy());
            node.setBaseSpecOnly(null);
            if (autoNamed) node.setName(bound.getDisplayName());
        } else {
            double targetBatch = node.getTargetBatchAmount();
            node.bindRerouteIngredient(bound);
            node.setTargetBatchAmount(targetBatch);
        }
        changed.put(node.getId(), new SlotMoves(sameSlots(1), sameSlots(1)));
        for (ConnectionEdge edge : oldEdges) {
            if (edge.fromNodeId().equals(node.getId())) enqueue(edge, from, bound);
        }
    }

    private void switchMachine(Change change) {
        CoreModelNode node = change.node();
        if (node.isCompoundNode() || change.inputIndex() >= node.getInputs().size()) return;
        ResourceLocation newId = change.to().getId();
        List<CoreModelRecipe.Stack> oldInputs = copyOf(node.getInputs());
        List<CoreModelRecipe.Stack> oldOutputs = copyOf(node.getOutputs());

        if (oldInputs.get(change.inputIndex()).getAlternatives().contains(newId)) {
            remember(node);
            node.getInputs().get(change.inputIndex()).selectAlternative(newId);
            changed.put(node.getId(), new SlotMoves(sameSlots(oldInputs.size()), sameSlots(oldOutputs.size())));
            return;
        }

        MaterialChange material = Items.changeBetween(change.from().getId(), newId);
        CoreModelNode recipe = chooseRecipe(node, change.inputIndex(), newId, material);
        if (recipe == null) return;

        remember(node);
        String name = node.getRawName();
        node.setCircuitNumber(recipe.getCircuitNumber());
        node.setRecipeTemperature(recipe.getRecipeTemperature());
        graph.switchNodeRecipe(node, withSelected(recipe, newId));
        if (node.hasCustomName()) node.setName(name);

        int[] inputs = matchSlots(oldInputs, node.getInputs(), material);
        inputs[change.inputIndex()] = indexOf(node.getInputs(), newId);
        int[] outputs = matchSlots(oldOutputs, node.getOutputs(), material);
        changed.put(node.getId(), new SlotMoves(inputs, outputs));
        moveVisibility(node, inputs, outputs);

        for (ConnectionEdge edge : oldEdges) {
            if (!edge.fromNodeId().equals(node.getId())) continue;
            int output = slotAfter(outputs, edge.outputIndex());
            if (output >= 0) enqueue(edge, oldOutputs.get(edge.outputIndex()), node.getOutputs().get(output));
        }
    }

    private void enqueue(ConnectionEdge edge, CoreModelRecipe.Stack from, CoreModelRecipe.Stack to) {
        CoreModelNode target = graph.findNodeById(edge.toNodeId());
        if (target != null && !Objects.equals(from.getId(), to.getId())) {
            pending.add(new Change(target, edge.inputIndex(), from.copy(), to.copy()));
        }
    }

    private void remember(CoreModelNode node) {
        before.computeIfAbsent(node.getId(), id -> NodeState.of(node));
    }

    private static void moveVisibility(CoreModelNode node, int[] inputs, int[] outputs) {
        CoreModelNodeLogic.PortVisibility old = new CoreModelNodeLogic.PortVisibility();
        old.copyFrom(node.getPortVisibility());
        node.unhideAllPorts();
        node.clearVoidedOutputPorts();
        for (int i = 0; i < inputs.length; i++) {
            if (inputs[i] >= 0 && old.isInputPortHidden(i)) node.hideInputPort(inputs[i]);
        }
        for (int i = 0; i < outputs.length; i++) {
            if (outputs[i] < 0) continue;
            if (old.isOutputPortHidden(i)) node.hideOutputPort(outputs[i]);
            if (old.isOutputPortVoided(i)) node.setOutputPortVoided(outputs[i], true);
        }
    }

    // ---------------------------------------------------------------- choosing a recipe

    private CoreModelNode chooseRecipe(CoreModelNode node, int inputIndex, ResourceLocation newId, MaterialChange material) {
        List<CoreModelRecipe.Stack> otherInputs = new ArrayList<>(node.getInputs());
        otherInputs.remove(inputIndex);

        List<CoreModelRecipe.Searchable> matches = new ArrayList<>();
        for (CoreModelRecipe.Searchable recipe : recipes.inCategory(node.getRecipeCategoryId())) {
            if (recipe.isSupported() && recipe.hasExactInput(newId) && keepsAnOutput(node, recipe, material)) matches.add(recipe);
        }
        matches.sort(Comparator.comparingLong(recipe -> -otherInputs.stream().filter(in -> recipe.hasExactInput(in.getId())).count()));

        List<Candidate> candidates = new ArrayList<>();
        for (CoreModelRecipe.Searchable match : matches.subList(0, Math.min(matches.size(), MAX_BUILT_CANDIDATES))) {
            CoreModelNode recipe = recipes.build(match);
            boolean sameMachine = recipe != null && node.getRecipeCategoryId().equals(recipe.getRecipeCategoryId());
            if (sameMachine && indexOf(recipe.getInputs(), newId) >= 0) {
                candidates.add(rate(node, inputIndex, otherInputs, recipe, newId, material));
            }
        }
        if (!namesItsOutputs(node, material)) {
            // The outputs give no hint (smelting magnetite makes iron), so only an unmistakable recipe will do.
            candidates.removeIf(candidate -> candidate.inputMismatch() > 0);
            boolean ambiguous = candidates.stream().map(candidate -> outputIds(candidate.recipe())).distinct().count() > 1;
            if (ambiguous) candidates.removeIf(candidate -> candidate.keptOutputs() == 0);
        }
        return candidates.stream()
                .min(Comparator.comparingInt(Candidate::inputMismatch)
                        .thenComparing(candidate -> !candidate.sameCircuit())
                        .thenComparing(candidate -> -candidate.keptOutputs())
                        .thenComparingDouble(Candidate::distance))
                .map(Candidate::recipe)
                .orElse(null);
    }

    private static Candidate rate(CoreModelNode node, int inputIndex, List<CoreModelRecipe.Stack> otherInputs, CoreModelNode recipe, ResourceLocation newId, MaterialChange material) {
        List<CoreModelRecipe.Stack> unmatched = new ArrayList<>(recipe.getInputs());
        CoreModelRecipe.Stack newInput = unmatched.remove(indexOf(unmatched, newId));
        int missing = 0;
        for (CoreModelRecipe.Stack old : otherInputs) {
            int match = -1;
            for (int i = 0; i < unmatched.size() && match < 0; i++) {
                if (isSameIngredient(old, unmatched.get(i)) || isRenamed(old, unmatched.get(i), material)) match = i;
            }
            if (match >= 0) unmatched.remove(match);
            else missing++;
        }
        int[] outputs = matchNamedSlots(node.getOutputs(), recipe.getOutputs(), material);
        int kept = (int) Arrays.stream(outputs).filter(index -> index >= 0).count();
        double distance = ratio(node.getBaseDurationTicks(), recipe.getBaseDurationTicks())
                + ratio(node.getBaseEUt(), recipe.getBaseEUt())
                + ratio(node.getInputs().get(inputIndex).getAmount(), newInput.getAmount());
        return new Candidate(recipe, missing + unmatched.size(), node.getCircuitNumber() == recipe.getCircuitNumber(), kept, distance);
    }

    private static double ratio(double a, double b) {
        return Math.abs(Math.log((Math.abs(a) + 1.0) / (Math.abs(b) + 1.0)));
    }

    /**
     * A recipe continues the line when it makes the counterpart of something the machine made before.
     * Without this, copper ingots could turn a hopper assembler into any copper recipe.
     */
    private static boolean keepsAnOutput(CoreModelNode node, CoreModelRecipe.Searchable recipe, MaterialChange material) {
        if (!namesItsOutputs(node, material)) return true;
        for (CoreModelRecipe.Stack output : node.getOutputs()) {
            if (!Items.mentions(output.getId(), material.from())) continue;
            if (recipe.hasExactOutput(output.getId()) || recipe.hasOutputPath(Items.rename(output.getId().getPath(), material))) return true;
        }
        return false;
    }

    private static boolean namesItsOutputs(CoreModelNode node, MaterialChange material) {
        return node.getOutputs().stream().anyMatch(output -> Items.mentions(output.getId(), material.from()));
    }

    private static Set<ResourceLocation> outputIds(CoreModelNode node) {
        Set<ResourceLocation> ids = new HashSet<>();
        for (CoreModelRecipe.Stack output : node.getOutputs()) ids.add(output.getId());
        return ids;
    }

    /** The picked item has to be part of the recipe itself, because ports are rebuilt from it. */
    private static CoreModelNode withSelected(CoreModelNode recipe, ResourceLocation inputId) {
        CoreModelRecipe.Spec spec = recipe.getBaseSpec();
        List<CoreModelRecipe.Stack> inputs = copyOf(spec.baseInputs());
        int index = indexOf(inputs, inputId);
        if (index >= 0) inputs.get(index).selectAlternative(inputId);
        recipe.setBaseSpec(new CoreModelRecipe.Spec(spec.recipeId(), spec.categoryId(), spec.baseDurationTicks(), spec.baseEUt(), inputs, spec.baseOutputs()));
        return recipe;
    }

    // ---------------------------------------------------------------- slots and wires

    private List<ConnectionEdge> rewire(Set<String> leftBehind) {
        List<ConnectionEdge> edges = new ArrayList<>();
        for (ConnectionEdge edge : oldEdges) {
            SlotMoves from = changed.get(edge.fromNodeId());
            SlotMoves to = changed.get(edge.toNodeId());
            ConnectionEdge moved = from == null && to == null ? edge : move(edge, from, to);
            if (moved != null) edges.add(moved);
            else leftBehind.add(to != null && from == null ? edge.fromNodeId() : edge.toNodeId());
        }
        return edges;
    }

    private ConnectionEdge move(ConnectionEdge edge, SlotMoves from, SlotMoves to) {
        CoreModelNode source = graph.findNodeById(edge.fromNodeId());
        CoreModelNode target = graph.findNodeById(edge.toNodeId());
        int output = from != null ? slotAfter(from.outputs(), edge.outputIndex()) : edge.outputIndex();
        if (source == null || target == null || output < 0) return null;
        int input = to != null ? slotAfter(to.inputs(), edge.inputIndex()) : edge.inputIndex();
        CoreModelRecipe.Stack item = stackAt(source, false, output);
        if (!accepts(target, input, item)) {
            input = -1;
            for (int i = 0; to != null && i < target.getInputs().size() && input < 0; i++) {
                if (accepts(target, i, item)) input = i;
            }
        }
        if (input < 0) return null;
        CoreModelRecipe.Stack slot = stackAt(target, true, input);
        if (item != null && slot != null && !Objects.equals(slot.getId(), item.getId()) && slot.getAlternatives().contains(item.getId())) {
            remember(target);
            slot.selectAlternative(item.getId());
        }
        return new ConnectionEdge(edge.fromNodeId(), output, edge.toNodeId(), input, edge.fixedFlowLimit(), edge.priority(), edge.weight());
    }

    private static boolean accepts(CoreModelNode target, int input, CoreModelRecipe.Stack item) {
        if (input < 0) return false;
        if (target.isJunction() && target.getRerouteIngredient() == null) return true;
        CoreModelRecipe.Stack slot = stackAt(target, true, input);
        return item != null && slot != null && isSameIngredient(slot, item);
    }

    private static int slotAfter(int[] moves, int index) {
        return index >= 0 && index < moves.length ? moves[index] : -1;
    }

    /**
     * Pairs slots by item first. By-products differ between ores, so what is left is paired in order.
     */
    private static int[] matchSlots(List<CoreModelRecipe.Stack> before, List<CoreModelRecipe.Stack> after, MaterialChange material) {
        int[] moves = matchNamedSlots(before, after, material);
        Set<Integer> used = new HashSet<>();
        for (int index : moves) used.add(index);
        for (int i = 0; i < moves.length; i++) {
            for (int j = 0; j < after.size() && moves[i] < 0; j++) {
                if (after.get(j).getType() == before.get(i).getType() && used.add(j)) moves[i] = j;
            }
        }
        return moves;
    }

    private static int[] matchNamedSlots(List<CoreModelRecipe.Stack> before, List<CoreModelRecipe.Stack> after, MaterialChange material) {
        int[] moves = new int[before.size()];
        Arrays.fill(moves, -1);
        Set<Integer> used = new HashSet<>();
        for (boolean renamed : new boolean[]{false, true}) {
            for (int i = 0; i < moves.length; i++) {
                for (int j = 0; j < after.size() && moves[i] < 0; j++) {
                    boolean same = renamed ? isRenamed(before.get(i), after.get(j), material) : before.get(i).matches(after.get(j));
                    if (same && used.add(j)) moves[i] = j;
                }
            }
        }
        return moves;
    }

    private static boolean isSameIngredient(CoreModelRecipe.Stack a, CoreModelRecipe.Stack b) {
        return a.matchesOrAlternative(b) || b.matchesOrAlternative(a);
    }

    private static boolean isRenamed(CoreModelRecipe.Stack before, CoreModelRecipe.Stack after, MaterialChange material) {
        return before.getType() == after.getType() && after.getId() != null
                && Items.mentions(before.getId(), material.from())
                && Items.rename(before.getId().getPath(), material).equals(after.getId().getPath());
    }

    private static int[] sameSlots(int count) {
        int[] moves = new int[count];
        for (int i = 0; i < count; i++) moves[i] = i;
        return moves;
    }

    private static int indexOf(List<CoreModelRecipe.Stack> stacks, ResourceLocation id) {
        for (int i = 0; i < stacks.size(); i++) {
            if (id.equals(stacks.get(i).getId()) || stacks.get(i).getAlternatives().contains(id)) return i;
        }
        return -1;
    }

    private static CoreModelRecipe.Stack stackAt(CoreModelNode node, boolean isInput, int index) {
        if (node == null) return null;
        if (node.isJunction()) return node.getRerouteIngredient();
        if (node.isBoundaryPin()) return node.asBoundaryPin().getBoundIngredient();
        List<CoreModelRecipe.Stack> ports = isInput ? node.getInputs() : node.getOutputs();
        return index >= 0 && index < ports.size() ? ports.get(index) : null;
    }

    private static boolean entersSlot(ConnectionEdge edge, CoreModelNode node, int inputIndex) {
        return edge.toNodeId().equals(node.getId()) && (isRelay(node) || edge.inputIndex() == inputIndex);
    }

    private static CoreModelRecipe.Stack createStack(ResourceLocation id, CoreModelRecipe.Stack like) {
        String name = id.getPath().replace('_', ' ');
        return like.isFluid()
                ? CoreModelRecipe.Stack.fluid(id, name, like.getAmount(), like.getChance())
                : CoreModelRecipe.Stack.item(id, name, like.getAmount(), like.getChance());
    }

    private static List<CoreModelRecipe.Stack> copyOf(List<CoreModelRecipe.Stack> stacks) {
        List<CoreModelRecipe.Stack> copy = new ArrayList<>();
        for (CoreModelRecipe.Stack stack : stacks) copy.add(stack.copy());
        return copy;
    }

    /** Prefers the rock the old ore was in, then plain stone. */
    private static ResourceLocation closerRock(ResourceLocation a, ResourceLocation b, String stone) {
        return rockDistance(b, stone) < rockDistance(a, stone) ? b : a;
    }

    private static int rockDistance(ResourceLocation id, String stone) {
        String rock = Items.parse(id).stone();
        if (rock.equals(stone)) return 0;
        return rock.isEmpty() ? 1 : 2;
    }

    private static int findOreInput(CoreModelNode node, String material) {
        for (int i = 0; i < node.getInputs().size(); i++) {
            if (isOre(node.getInputs().get(i), material)) return i;
        }
        return -1;
    }

    private static boolean isOre(CoreModelRecipe.Stack stack, String material) {
        OreItem ore = oreOf(stack);
        return ore != null && ore.material().equals(material);
    }

    private static OreItem oreOf(CoreModelRecipe.Stack stack) {
        return stack != null && stack.isItem() ? Items.parse(stack.getId()) : null;
    }

    /** Junctions and module pins pass an item on without changing it. */
    private static boolean isRelay(CoreModelNode node) {
        return node.isJunction() || node.isBoundaryPin();
    }

    private static boolean isPlainMachine(CoreModelNode node) {
        return node != null && !isRelay(node) && !node.isModule();
    }

    /**
     * Reads the material out of ore item names, so a line for one ore can be translated to another.
     * Only paths are compared: vanilla and GregTech items of the same material live in different namespaces.
     */
    public static final class Items {

        private static final String ORE_SUFFIX = "_ore";

        /** Rocks an ore can sit in. Longest first, so "red_granite_" wins over "granite_". */
        private static final List<String> STONES = List.of(
                "deepslate", "netherrack", "nether", "endstone", "end", "stone", "granite", "red_granite", "diorite",
                "andesite", "marble", "basalt", "blackstone", "tuff", "sand", "red_sand", "gravel",
                "moon", "mars", "mercury", "venus", "glacio"
        ).stream().sorted(Comparator.comparingInt(String::length).reversed()).toList();

        private Items() {}

        public enum Form { ORE, RAW, RAW_BLOCK, CRUSHED, PURIFIED, REFINED }

        /**
         * @param stone the rock around the ore, or empty
         */
        public record OreItem(Form form, String material, String stone) {}

        /**
         * The words that differ between an item and its counterpart of another material.
         */
        public record MaterialChange(String from, String to) {}

        /**
         * Returns null when the item is not a stage of ore processing.
         */
        public static OreItem parse(ResourceLocation id) {
            if (id == null) return null;
            String path = id.getPath();
            if (path.startsWith("raw_")) return parseRaw(path.substring("raw_".length()));
            if (!path.endsWith(ORE_SUFFIX)) return null;

            String name = path.substring(0, path.length() - ORE_SUFFIX.length());
            if (name.startsWith("crushed_")) return of(Form.CRUSHED, name.substring("crushed_".length()), "");
            if (name.startsWith("purified_")) return of(Form.PURIFIED, name.substring("purified_".length()), "");
            if (name.startsWith("refined_")) return of(Form.REFINED, name.substring("refined_".length()), "");
            // "nether" belongs to the material here, not to the rock.
            if (name.equals("nether_quartz")) return of(Form.ORE, name, "");
            for (String stone : STONES) {
                if (name.startsWith(stone + "_")) return of(Form.ORE, name.substring(stone.length() + 1), stone);
            }
            return of(Form.ORE, name, "");
        }

        private static OreItem parseRaw(String name) {
            if (name.endsWith("_block")) return of(Form.RAW_BLOCK, name.substring(0, name.length() - "_block".length()), "");
            if (name.endsWith("_dust") || name.endsWith("_ingot")) return null;
            return of(Form.RAW, name, "");
        }

        private static OreItem of(Form form, String material, String stone) {
            return material.isEmpty() ? null : new OreItem(form, material, stone);
        }

        /**
         * Finds what was replaced between two names, e.g. "nickel" and "gold" for nickel_dust and gold_dust.
         */
        public static MaterialChange changeBetween(ResourceLocation from, ResourceLocation to) {
            OreItem fromOre = parse(from);
            OreItem toOre = parse(to);
            if (fromOre != null && toOre != null) return new MaterialChange(fromOre.material(), toOre.material());

            String[] a = from.getPath().split("_");
            String[] b = to.getPath().split("_");
            int shortest = Math.min(a.length, b.length);
            int end = 0;
            while (end < shortest - 1 && a[a.length - 1 - end].equals(b[b.length - 1 - end])) end++;
            int start = 0;
            while (start < shortest - 1 - end && a[start].equals(b[start])) start++;
            return new MaterialChange(join(a, start, a.length - end), join(b, start, b.length - end));
        }

        private static String join(String[] words, int from, int to) {
            return String.join("_", Arrays.copyOfRange(words, from, to));
        }

        public static boolean mentions(ResourceLocation id, String material) {
            return id != null && !material.isEmpty() && ("_" + id.getPath() + "_").contains("_" + material + "_");
        }

        /**
         * Swaps the material inside an item name. Only whole words count, so "tin" leaves "platinum" alone.
         */
        public static String rename(String path, MaterialChange change) {
            if (change.from().isEmpty()) return path;
            String renamed = ("_" + path + "_").replace("_" + change.from() + "_", "_" + change.to() + "_");
            return renamed.substring(1, renamed.length() - 1);
        }
    }
}
