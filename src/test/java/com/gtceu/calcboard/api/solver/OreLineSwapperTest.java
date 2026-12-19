package com.gtceu.calcboard.api.solver;

import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.FlowGraph.ConnectionEdge;
import com.gtceu.calcboard.api.model.IngredientStack;
import com.gtceu.calcboard.api.model.ModuleInputPin;
import com.gtceu.calcboard.api.model.ModuleOutputPin;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.model.SearchableRecipe;
import com.gtceu.calcboard.api.solver.OreLineSwapper.OreChoice;
import com.gtceu.calcboard.api.solver.OreLineSwapper.OreSlot;
import com.gtceu.calcboard.api.solver.OreLineSwapper.Result;
import com.gtceu.calcboard.api.type.GTVoltageTier;
import com.gtceu.calcboard.testutil.MinecraftBootstrapExtension;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(MinecraftBootstrapExtension.class)
public class OreLineSwapperTest {

    private final List<SearchableRecipe> recipes = new ArrayList<>();
    private final FlowGraph graph = new FlowGraph();
    private final OreLineSwapper swapper = new OreLineSwapper(graph, new OreLineSwapper.RecipeSource() {
        @Override
        public List<SearchableRecipe> inCategory(ResourceLocation categoryId) {
            return recipes.stream().filter(recipe -> recipe.categoryId().equals(categoryId.getPath())).toList();
        }

        @Override
        public RecipeNode build(SearchableRecipe recipe) {
            return ((RecipeNode) recipe.recipe()).copy();
        }
    });

    private static ResourceLocation id(String path) {
        return ResourceLocation.tryParse("gtceu:" + path);
    }

    /** "water~1000" is a fluid, "a|b" is a slot that takes either item. */
    private static IngredientStack stack(String text) {
        if (text.contains("~")) {
            String[] parts = text.split("~");
            return IngredientStack.fluid(id(parts[0]), parts[0], Double.parseDouble(parts[1]));
        }
        String[] options = text.split("\\|");
        IngredientStack stack = IngredientStack.item(id(options[0]), options[0], 1.0);
        for (String option : options) stack.addAlternative(id(option));
        return stack;
    }

    private static RecipeNode machine(String category, int circuit, List<String> inputs, List<String> outputs) {
        RecipeNode node = RecipeNode.create(category + " (" + inputs.get(0) + ")", 100, 16, GTVoltageTier.LV);
        node.setRecipeCategoryId(id(category));
        node.setMachineIcon(id("lv_" + category));
        node.setCircuitNumber(circuit);
        inputs.forEach(input -> node.addInput(stack(input)));
        outputs.forEach(output -> node.addOutput(stack(output)));
        return node;
    }

    private void recipe(String category, int circuit, List<String> inputs, List<String> outputs) {
        RecipeNode node = machine(category, circuit, inputs, outputs);
        ResourceLocation[] inputIds = node.getInputs().stream().flatMap(in -> in.getAlternatives().stream()).toArray(ResourceLocation[]::new);
        ResourceLocation[] outputIds = node.getOutputs().stream().map(IngredientStack::getId).toArray(ResourceLocation[]::new);
        recipes.add(new SearchableRecipe(node, category, "gtceu", category, category, "", "", inputIds, outputIds, null, null));
    }

    private RecipeNode add(String category, int circuit, List<String> inputs, List<String> outputs) {
        RecipeNode node = machine(category, circuit, inputs, outputs);
        graph.addNode(node);
        return node;
    }

    private RecipeNode addJunction(String item) {
        RecipeNode junction = RecipeNode.createReroute(0, 0);
        junction.bindRerouteIngredient(stack(item));
        graph.addNode(junction);
        return junction;
    }

    private void wire(RecipeNode from, int output, RecipeNode to, int input) {
        graph.addConnection(from.getId(), output, to.getId(), input);
    }

    private static String in(RecipeNode node, int index) {
        return node.getInputs().get(index).getId().getPath();
    }

    private static String out(RecipeNode node, int index) {
        return node.getOutputs().get(index).getId().getPath();
    }

    private Result swap(RecipeNode node, String material) {
        Result result = swapper.swap(OreLineSwapper.findOreSlot(graph, node, true, 0), material);
        assertNotNull(result);
        return result;
    }

    private static final List<String> WASHED_IRON = List.of("purified_iron_ore", "nickel_dust", "stone_dust");

    private RecipeNode macerator;
    private RecipeNode washer;
    private RecipeNode centrifuge;

    @BeforeEach
    public void buildIronLine() {
        for (String[] ore : new String[][]{{"iron", "nickel"}, {"copper", "cobalt"}, {"tin", "bismuth"}}) {
            String m = ore[0];
            recipe("macerator", -1, List.of(m + "_ore|deepslate_" + m + "_ore"), List.of("crushed_" + m + "_ore", ore[1] + "_dust"));
            // Distilled water comes first, to prove the choice is made on inputs and not on order.
            recipe("ore_washer", -1, List.of("crushed_" + m + "_ore", "distilled_water~100"), List.of("purified_" + m + "_ore", ore[1] + "_dust", "stone_dust"));
            recipe("ore_washer", 2, List.of("crushed_" + m + "_ore", "water~100"), List.of("purified_" + m + "_ore"));
            recipe("ore_washer", 1, List.of("crushed_" + m + "_ore", "water~1000"), List.of("purified_" + m + "_ore", ore[1] + "_dust", "stone_dust"));
            recipe("centrifuge", -1, List.of("purified_" + m + "_ore"), List.of(m + "_dust", ore[1] + "_dust"));
        }
        macerator = add("macerator", -1, List.of("iron_ore|deepslate_iron_ore"), List.of("crushed_iron_ore", "nickel_dust"));
        washer = add("ore_washer", 1, List.of("crushed_iron_ore", "water~1000"), WASHED_IRON);
        centrifuge = add("centrifuge", -1, List.of("purified_iron_ore"), List.of("iron_dust", "nickel_dust"));
        wire(macerator, 0, washer, 0);
        wire(washer, 0, centrifuge, 0);
    }

    @Test
    public void everyMachineFollowsAndWiresStay() {
        RecipeNode pump = add("pump", -1, List.of("nothing"), List.of("water~1000"));
        wire(pump, 0, washer, 1);
        macerator.setMachineCount(3);
        List<ConnectionEdge> wires = List.copyOf(graph.getConnections());

        Result result = swap(macerator, "copper");

        assertEquals("copper_ore", in(macerator, 0));
        assertEquals("crushed_copper_ore", in(washer, 0));
        assertEquals("purified_copper_ore", in(centrifuge, 0));
        assertEquals("copper_dust", out(centrifuge, 0));
        assertEquals(3, macerator.getMachineCount());
        assertEquals(wires, graph.getConnections());
        assertEquals(3, result.changedMachines());
        assertTrue(result.leftBehind().isEmpty());
    }

    @Test
    public void swapStartsAtTheFirstMachineWhereverYouClick() {
        for (OreSlot slot : List.of(
                OreLineSwapper.findOreSlot(graph, centrifuge, true, 0),
                OreLineSwapper.findOreSlot(graph, washer, false, 0))) {
            assertEquals(List.of(new OreChoice("copper", id("copper_ore")), new OreChoice("tin", id("tin_ore"))), swapper.listOres(slot));
        }
        swap(centrifuge, "copper");
        assertEquals("copper_ore", in(macerator, 0));
    }

    @Test
    public void washerKeepsItsWaterAndCircuit() {
        swap(macerator, "copper");
        assertEquals("water", in(washer, 1));
        assertEquals(1, washer.getCircuitNumber());
        assertEquals(3, washer.getOutputs().size());
    }

    @Test
    public void keepsTheRockOfTheOldOre() {
        macerator.getInputs().get(0).selectAlternative(id("deepslate_iron_ore"));
        assertEquals(id("deepslate_copper_ore"), swapper.listOres(new OreSlot(macerator, 0)).get(0).itemId());
        swap(macerator, "copper");
        assertEquals("deepslate_copper_ore", in(macerator, 0));
        macerator.syncProjectedPorts();
        assertEquals("deepslate_copper_ore", in(macerator, 0), "The choice has to survive a rebuild of the slots");
    }

    @Test
    public void junctionsFollowAndKeepTheirSettings() {
        RecipeNode supply = addJunction("iron_ore");
        supply.setName("My ore chest");
        supply.setHasCustomName(true);
        supply.setTargetBatchAmount(640);
        wire(supply, 0, macerator, 0);
        RecipeNode second = add("macerator", -1, List.of("iron_ore"), List.of("crushed_iron_ore", "nickel_dust"));
        wire(supply, 0, second, 0);
        wire(second, 0, washer, 0);
        RecipeNode end = addJunction("iron_dust");
        wire(centrifuge, 0, end, 0);

        Result result = swap(washer, "copper");

        assertEquals("copper_ore", supply.getRerouteIngredient().getId().getPath());
        assertEquals("My ore chest", supply.getRawName());
        assertEquals(640, supply.getTargetBatchAmount());
        assertEquals("copper_dust", end.getRerouteIngredient().getId().getPath());
        assertEquals(4, result.changedMachines());
        assertEquals(6, graph.getConnections().size());
        assertTrue(result.leftBehind().isEmpty());
    }

    @Test
    public void separateFirstMachinesOfTheSameOreSwapTogether() {
        RecipeNode second = add("macerator", -1, List.of("iron_ore"), List.of("crushed_iron_ore", "nickel_dust"));
        wire(second, 0, washer, 0);
        Result result = swap(macerator, "copper");
        assertEquals("copper_ore", in(second, 0));
        assertEquals(3, graph.getConnections().size());
        assertTrue(result.leftBehind().isEmpty());
    }

    @Test
    public void loopsEnd() {
        recipe("sifter", -1, List.of("purified_iron_ore"), List.of("crushed_iron_ore"));
        recipe("sifter", -1, List.of("purified_copper_ore"), List.of("crushed_copper_ore"));
        RecipeNode sifter = add("sifter", -1, List.of("purified_iron_ore"), List.of("crushed_iron_ore"));
        wire(washer, 0, sifter, 0);
        wire(sifter, 0, washer, 0);
        Result result = swap(macerator, "copper");
        assertEquals("crushed_copper_ore", out(sifter, 0));
        assertEquals(4, graph.getConnections().size());
        assertTrue(result.leftBehind().isEmpty());
    }

    @Test
    public void byproductLineFollowsWhenItCan() {
        recipe("compressor", -1, List.of("nickel_dust"), List.of("nickel_plate"));
        recipe("compressor", -1, List.of("cobalt_dust"), List.of("cobalt_plate"));
        RecipeNode compressor = add("compressor", -1, List.of("nickel_dust"), List.of("nickel_plate"));
        wire(washer, 1, compressor, 0);

        Result copper = swap(macerator, "copper");
        assertEquals("cobalt_plate", out(compressor, 0));
        assertEquals(3, graph.getConnections().size());
        copper.command().undo(graph);

        Result tin = swap(macerator, "tin");
        assertEquals("nickel_plate", out(compressor, 0), "There is no bismuth recipe, so the machine stays as it was");
        assertEquals(2, graph.getConnections().size());
        assertEquals(Set.of(compressor.getId()), tin.leftBehind());
        assertEquals("purified_tin_ore", in(centrifuge, 0));
    }

    @Test
    public void unrelatedRecipesAreNotPickedUp() {
        recipe("assembler", -1, List.of("iron_dust", "chest"), List.of("hopper"));
        recipe("assembler", -1, List.of("copper_dust", "rubber"), List.of("cable"));
        RecipeNode assembler = add("assembler", -1, List.of("iron_dust", "chest"), List.of("hopper"));
        wire(centrifuge, 0, assembler, 0);
        Result result = swap(macerator, "copper");
        assertEquals("hopper", out(assembler, 0));
        assertEquals(Set.of(assembler.getId()), result.leftBehind());
    }

    @Test
    public void machineSharedWithAnotherSourceIsLeftAlone() {
        recipe("furnace", -1, List.of("iron_dust"), List.of("iron_ingot"));
        recipe("furnace", -1, List.of("copper_dust"), List.of("copper_ingot"));
        RecipeNode furnace = add("furnace", -1, List.of("iron_dust"), List.of("iron_ingot"));
        RecipeNode recycler = add("recycler", -1, List.of("scrap"), List.of("iron_dust"));
        wire(centrifuge, 0, furnace, 0);
        wire(recycler, 0, furnace, 0);
        Result result = swap(macerator, "copper");
        assertEquals("iron_ingot", out(furnace, 0));
        assertEquals(Set.of(furnace.getId()), result.leftBehind());
        assertEquals(3, graph.getConnections().size());
        assertTrue(graph.getConnections().contains(new ConnectionEdge(recycler.getId(), 0, furnace.getId(), 0)));
    }

    @Test
    public void minerThatOnlyMakesTheOldOreIsReported() {
        RecipeNode miner = add("miner", -1, List.of("drilling_fluid~10"), List.of("iron_ore"));
        wire(miner, 0, macerator, 0);
        assertEquals(new OreSlot(macerator, 0), OreLineSwapper.findOreSlot(graph, miner, false, 0));
        Result result = swap(macerator, "copper");
        assertEquals("iron_ore", out(miner, 0));
        assertEquals(Set.of(miner.getId()), result.leftBehind());
    }

    @Test
    public void modulePinsFollow() {
        ModuleInputPin input = new ModuleInputPin("in", stack("iron_ore").getDisplayName(), stack("iron_ore"));
        ModuleOutputPin output = new ModuleOutputPin("out", "Keep this name", stack("iron_dust"));
        graph.addNode(input);
        graph.addNode(output);
        wire(input, 0, macerator, 0);
        wire(centrifuge, 0, output, 0);
        Result result = swap(macerator, "copper");
        assertEquals("copper_ore", input.getBoundIngredient().getId().getPath());
        assertEquals(input.getBoundIngredient().getDisplayName(), input.getRawName());
        assertEquals("copper_dust", output.getBoundIngredient().getId().getPath());
        assertEquals("Keep this name", output.getRawName());
        assertEquals(4, graph.getConnections().size());

        result.command().undo(graph);
        assertEquals("iron_ore", input.getBoundIngredient().getId().getPath());
        assertEquals("iron_ore", out(input, 0));
        assertEquals("iron_dust", output.getBoundIngredient().getId().getPath());
    }

    @Test
    public void undoAndRedoRestoreEverything() {
        macerator.getInputs().get(0).selectAlternative(id("deepslate_iron_ore"));
        washer.setOutputPortVoided(2, true);
        washer.hideOutputPort(1);
        RecipeNode supply = addJunction("iron_ore");
        wire(supply, 0, macerator, 0);
        graph.setConnectionPriority(supply.getId(), 0, macerator.getId(), 0, 7);
        List<String> before = describe();

        Result result = swap(macerator, "copper");
        List<String> after = describe();
        assertFalse(before.equals(after));
        assertTrue(washer.isOutputPortVoided(2));
        assertTrue(washer.isOutputPortHidden(1));

        result.command().undo(graph);
        assertEquals(before, describe());
        result.command().redo(graph);
        assertEquals(after, describe());
    }

    private List<String> describe() {
        List<String> lines = new ArrayList<>();
        for (RecipeNode node : graph.getNodes()) {
            lines.add(node.getRawName() + node.getInputs().stream().map(IngredientStack::getId).toList()
                    + node.getOutputs().stream().map(IngredientStack::getId).toList()
                    + node.getHiddenOutputIndices() + node.getVoidedOutputIndices()
                    + node.getCircuitNumber() + node.getMachineIcon() + node.getTargetBatchAmount());
        }
        graph.getConnections().forEach(edge -> lines.add(edge.toString()));
        return lines;
    }

    @Test
    public void nothingChangesWithoutAMatchingRecipe() {
        RecipeNode supply = addJunction("iron_ore");
        wire(supply, 0, macerator, 0);
        List<String> before = describe();
        assertNull(swapper.swap(new OreSlot(macerator, 0), "unobtainium"));
        assertEquals(before, describe());
    }

    @Test
    public void otherSlotsAreNotOres() {
        assertNull(OreLineSwapper.findOreSlot(graph, washer, true, 1));
        assertNull(OreLineSwapper.findOreSlot(graph, centrifuge, false, 0));
        assertNull(OreLineSwapper.findOreSlot(graph, washer, true, 9));
    }
}
