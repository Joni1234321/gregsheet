package com.gtceu.calcboard.api.solver;

import com.gtceu.calcboard.api.history.BoardCommand;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.IngredientStack;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.storage.BoardManager;
import com.gtceu.calcboard.api.storage.BoardPage;
import com.gtceu.calcboard.api.type.GTVoltageTier;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class ModuleBoundaryPinsTest {

    private static final IngredientStack RAW_IRON = item("minecraft:raw_iron", "Raw Iron");
    private static final IngredientStack CRUSHED = item("gtceu:crushed_iron_ore", "Crushed Iron Ore");
    private static final IngredientStack DUST = item("gtceu:iron_dust", "Iron Dust");
    private static final IngredientStack STONE = item("gtceu:stone_dust", "Stone Dust");
    private static final IngredientStack STEAM = IngredientStack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 1600);

    private FlowGraph parentGraph;
    private RecipeNode grinder;
    private RecipeNode washer;

    private static IngredientStack item(String id, String name) {
        return IngredientStack.item(ResourceLocation.tryParse(id), name, 1.0);
    }

    @BeforeEach
    public void setup() {
        BoardManager.getInstance().getPageManager().resetToDefault();
        parentGraph = BoardManager.getInstance().getPageManager().getActivePage().getGraph();

        grinder = RecipeNode.create("Steam Grinder", 100, 20, GTVoltageTier.LV);
        grinder.setPos(200, 100);
        grinder.addInput(RAW_IRON.copy());
        grinder.addInput(STEAM.copy());
        grinder.addOutput(CRUSHED.copy());

        washer = RecipeNode.create("Ore Washer", 100, 20, GTVoltageTier.LV);
        washer.setPos(500, 100);
        washer.addInput(CRUSHED.copy());
        washer.addInput(STEAM.copy());
        washer.addOutput(DUST.copy());
        washer.addOutput(STONE.copy());
        washer.setOutputPortVoided(1, true);

        parentGraph.addNode(grinder);
        parentGraph.addNode(washer);
        parentGraph.addConnection(grinder.getId(), 0, washer.getId(), 0);
    }

    private RecipeNode groupAndDeletePins() {
        RecipeNode module = parentGraph.groupIntoModule(Set.of(grinder.getId(), washer.getId()), "Ore Line");
        FlowGraph sub = subPageOf(module).getGraph();
        for (RecipeNode node : List.copyOf(sub.getNodes())) {
            if (!node.isBoundaryPin()) continue;
            sub.removeConnectionIf(e -> e.fromNodeId().equals(node.getId()) || e.toNodeId().equals(node.getId()));
            sub.removeNode(node);
        }
        FlowGraphModuleHandler.syncParentModule(subPageOf(module));
        assertTrue(module.getInputs().isEmpty(), "A module without pins has no inputs");
        assertTrue(module.getOutputs().isEmpty(), "A module without pins has no outputs");
        return module;
    }

    private static BoardPage subPageOf(RecipeNode module) {
        return BoardManager.getInstance().getPageManager().getPage(module.getSubPageId()).orElseThrow();
    }

    private static List<String> names(List<IngredientStack> stacks) {
        return stacks.stream().map(IngredientStack::getDisplayName).toList();
    }

    @Test
    public void addsOnePinPerUnwiredIngredientAndRefreshesTheCard() {
        RecipeNode module = groupAndDeletePins();
        BoardPage subPage = subPageOf(module);

        ModuleBoundaryPins.Added added = ModuleBoundaryPins.addMissing(subPage.getGraph());
        FlowGraphModuleHandler.syncParentModule(subPage);

        assertEquals(List.of("Raw Iron", "Steam"), names(module.getInputs()), "Steam for both machines shares one pin");
        assertEquals(List.of("Iron Dust"), names(module.getOutputs()), "Wired and voided outputs get no pin");
        assertEquals(3, added.pins().size());
        assertEquals(4, added.edges().size());
        assertTrue(ModuleBoundaryPins.addMissing(subPage.getGraph()).isEmpty(), "Running it twice adds nothing");
    }

    @Test
    public void undoRemovesTheAddedPins() {
        FlowGraph sub = subPageOf(groupAndDeletePins()).getGraph();
        int nodes = sub.getNodes().size();
        int edges = sub.getConnections().size();

        ModuleBoundaryPins.Added added = ModuleBoundaryPins.addMissing(sub);
        BoardCommand command = new BoardCommand.AddNodesCommand(added.pins(), added.edges(), "Add pins");
        command.undo(sub);

        assertEquals(nodes, sub.getNodes().size());
        assertEquals(edges, sub.getConnections().size());
    }

    @Test
    public void aWiredOutputCanStillBeMadeAModuleOutput() {
        FlowGraph sub = subPageOf(groupAndDeletePins()).getGraph();

        assertFalse(ModuleBoundaryPins.addForPort(sub, grinder, false, 0).isEmpty());
        assertTrue(ModuleBoundaryPins.hasPin(sub, grinder, false, 0));
        assertTrue(ModuleBoundaryPins.addForPort(sub, grinder, false, 0).isEmpty(), "A slot gets at most one pin");
        assertTrue(ModuleBoundaryPins.addForPort(sub, grinder, false, 9).isEmpty(), "Unknown slots are ignored");
    }

    @Test
    public void parentWiresFollowTheirPinWhenPortsMove() {
        RecipeNode module = groupAndDeletePins();
        BoardPage subPage = subPageOf(module);
        FlowGraph sub = subPage.getGraph();
        ModuleBoundaryPins.addForPort(sub, grinder, true, 1);
        FlowGraphModuleHandler.syncParentModule(subPage);

        RecipeNode boiler = RecipeNode.create("Boiler", 100, 20, GTVoltageTier.LV);
        boiler.addOutput(STEAM.copy());
        parentGraph.addNode(boiler);
        parentGraph.addConnection(boiler.getId(), 0, module.getId(), 0);

        RecipeNode ironPin = ModuleBoundaryPins.addForPort(sub, grinder, true, 0).pins().get(0);
        ironPin.setPos(ironPin.getPosX(), -500);
        FlowGraphModuleHandler.syncParentModule(subPage);

        assertEquals(List.of("Raw Iron", "Steam"), names(module.getInputs()));
        assertEquals(1, parentGraph.getConnections().size());
        assertEquals(1, parentGraph.getConnections().get(0).inputIndex(), "The steam wire must stay on steam");

        sub.removeNode(sub.findNodeById(module.getInputPinNodeIds().get(1)));
        FlowGraphModuleHandler.syncParentModule(subPage);
        assertTrue(parentGraph.getConnections().isEmpty(), "A wire to a deleted pin is dropped");
    }

    @Test
    public void pinsSurviveSavingAndLoading() {
        FlowGraph sub = subPageOf(groupAndDeletePins()).getGraph();
        ModuleBoundaryPins.addMissing(sub);

        FlowGraph loaded = FlowGraph.deserializeNBT(sub.serializeNBT());
        assertEquals(3, loaded.getNodes().stream().filter(RecipeNode::isBoundaryPin).count());
        assertEquals(sub.getConnections().size(), loaded.getConnections().size());
    }
}
