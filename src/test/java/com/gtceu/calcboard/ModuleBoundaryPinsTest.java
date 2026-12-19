package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class ModuleBoundaryPinsTest {

    private static final ApiModelRecipe.Stack RAW_IRON = item("minecraft:raw_iron", "Raw Iron");
    private static final ApiModelRecipe.Stack CRUSHED = item("gtceu:crushed_iron_ore", "Crushed Iron Ore");
    private static final ApiModelRecipe.Stack DUST = item("gtceu:iron_dust", "Iron Dust");
    private static final ApiModelRecipe.Stack STONE = item("gtceu:stone_dust", "Stone Dust");
    private static final ApiModelRecipe.Stack STEAM = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 1600);

    private ApiModelGraph parentGraph;
    private ApiModelNode grinder;
    private ApiModelNode washer;

    private static ApiModelRecipe.Stack item(String id, String name) {
        return ApiModelRecipe.Stack.item(ResourceLocation.tryParse(id), name, 1.0);
    }

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().getPageManager().resetToDefault();
        parentGraph = ApiStorage.getInstance().getPageManager().getActivePage().getGraph();

        grinder = ApiModelNode.create("Steam Grinder", 100, 20, ApiModelTypes.Voltage.LV);
        grinder.setPos(200, 100);
        grinder.addInput(RAW_IRON.copy());
        grinder.addInput(STEAM.copy());
        grinder.addOutput(CRUSHED.copy());

        washer = ApiModelNode.create("Ore Washer", 100, 20, ApiModelTypes.Voltage.LV);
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

    private ApiModelNode groupAndDeletePins() {
        ApiModelNode module = parentGraph.groupIntoModule(Set.of(grinder.getId(), washer.getId()), "Ore Line");
        ApiModelGraph sub = subPageOf(module).getGraph();
        for (ApiModelNode node : List.copyOf(sub.getNodes())) {
            if (!node.isBoundaryPin()) continue;
            sub.removeConnectionIf(e -> e.fromNodeId().equals(node.getId()) || e.toNodeId().equals(node.getId()));
            sub.removeNode(node);
        }
        ApiSolverModules.syncParentModule(subPageOf(module));
        assertTrue(module.getInputs().isEmpty(), "A module without pins has no inputs");
        assertTrue(module.getOutputs().isEmpty(), "A module without pins has no outputs");
        return module;
    }

    private static ApiStoragePages.Page subPageOf(ApiModelNode module) {
        return ApiStorage.getInstance().getPageManager().getPage(module.getSubPageId()).orElseThrow();
    }

    private static List<String> names(List<ApiModelRecipe.Stack> stacks) {
        return stacks.stream().map(ApiModelRecipe.Stack::getDisplayName).toList();
    }

    @Test
    public void addsOnePinPerUnwiredIngredientAndRefreshesTheCard() {
        ApiModelNode module = groupAndDeletePins();
        ApiStoragePages.Page subPage = subPageOf(module);

        ApiSolverModules.BoundaryPins.Added added = ApiSolverModules.BoundaryPins.addMissing(subPage.getGraph());
        ApiSolverModules.syncParentModule(subPage);

        assertEquals(List.of("Raw Iron", "Steam"), names(module.getInputs()), "Steam for both machines shares one pin");
        assertEquals(List.of("Iron Dust"), names(module.getOutputs()), "Wired and voided outputs get no pin");
        assertEquals(3, added.pins().size());
        assertEquals(4, added.edges().size());
        assertTrue(ApiSolverModules.BoundaryPins.addMissing(subPage.getGraph()).isEmpty(), "Running it twice adds nothing");
    }

    @Test
    public void undoRemovesTheAddedPins() {
        ApiModelGraph sub = subPageOf(groupAndDeletePins()).getGraph();
        int nodes = sub.getNodes().size();
        int edges = sub.getConnections().size();

        ApiSolverModules.BoundaryPins.Added added = ApiSolverModules.BoundaryPins.addMissing(sub);
        ApiHistory.Command command = new ApiHistoryCommands.AddNodes(added.pins(), added.edges(), "Add pins");
        command.undo(sub);

        assertEquals(nodes, sub.getNodes().size());
        assertEquals(edges, sub.getConnections().size());
    }

    @Test
    public void aWiredOutputCanStillBeMadeAModuleOutput() {
        ApiModelGraph sub = subPageOf(groupAndDeletePins()).getGraph();

        assertFalse(ApiSolverModules.BoundaryPins.addForPort(sub, grinder, false, 0).isEmpty());
        assertTrue(ApiSolverModules.BoundaryPins.hasPin(sub, grinder, false, 0));
        assertTrue(ApiSolverModules.BoundaryPins.addForPort(sub, grinder, false, 0).isEmpty(), "A slot gets at most one pin");
        assertTrue(ApiSolverModules.BoundaryPins.addForPort(sub, grinder, false, 9).isEmpty(), "Unknown slots are ignored");
    }

    @Test
    public void parentWiresFollowTheirPinWhenPortsMove() {
        ApiModelNode module = groupAndDeletePins();
        ApiStoragePages.Page subPage = subPageOf(module);
        ApiModelGraph sub = subPage.getGraph();
        ApiSolverModules.BoundaryPins.addForPort(sub, grinder, true, 1);
        ApiSolverModules.syncParentModule(subPage);

        ApiModelNode boiler = ApiModelNode.create("Boiler", 100, 20, ApiModelTypes.Voltage.LV);
        boiler.addOutput(STEAM.copy());
        parentGraph.addNode(boiler);
        parentGraph.addConnection(boiler.getId(), 0, module.getId(), 0);

        ApiModelNode ironPin = ApiSolverModules.BoundaryPins.addForPort(sub, grinder, true, 0).pins().get(0);
        ironPin.setPos(ironPin.getPosX(), -500);
        ApiSolverModules.syncParentModule(subPage);

        assertEquals(List.of("Raw Iron", "Steam"), names(module.getInputs()));
        assertEquals(1, parentGraph.getConnections().size());
        assertEquals(1, parentGraph.getConnections().get(0).inputIndex(), "The steam wire must stay on steam");

        sub.removeNode(sub.findNodeById(module.getInputPinNodeIds().get(1)));
        ApiSolverModules.syncParentModule(subPage);
        assertTrue(parentGraph.getConnections().isEmpty(), "A wire to a deleted pin is dropped");
    }

    @Test
    public void pinsSurviveSavingAndLoading() {
        ApiModelGraph sub = subPageOf(groupAndDeletePins()).getGraph();
        ApiSolverModules.BoundaryPins.addMissing(sub);

        ApiModelGraph loaded = ApiModelGraph.deserializeNBT(sub.serializeNBT());
        assertEquals(3, loaded.getNodes().stream().filter(ApiModelNode::isBoundaryPin).count());
        assertEquals(sub.getConnections().size(), loaded.getConnections().size());
    }
}
