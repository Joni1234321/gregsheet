package com.gtceu.calcboard;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BoardEditsTest {

    private ApiStoragePages.Page page;
    private ApiModelGraph graph;
    private ApiModelNode oven;
    private ApiModelNode tower;

    @BeforeEach
    void setUp() {
        graph = new ApiModelGraph();
        page = new ApiStoragePages.Page("page_web", "Web Test", graph);

        oven = ApiModelNode.create("Pyrolyse Oven", 320.0, 64.0, ApiModelTypes.Voltage.MV);
        oven.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:oak_log"), "Oak Log", 16, 1.0));
        oven.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        oven.setPosX(10);
        oven.setPosY(20);
        graph.addNode(oven);

        tower = ApiModelNode.create("Distillation Tower", 200.0, 120.0, ApiModelTypes.Voltage.MV);
        tower.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:wood_tar"), "Wood Tar", 1000, 1.0));
        tower.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:creosote"), "Creosote", 500, 1.0));
        graph.addNode(tower);
    }

    private String apply(String json) throws ClientWeb.Edits.EditException {
        return ClientWeb.Edits.apply(page, JsonParser.parseString(json).getAsJsonObject());
    }

    private String wireJson(String action) {
        return "{\"action\":\"" + action + "\",\"from\":\"" + oven.getId() + "\",\"out\":0,\"to\":\"" + tower.getId() + "\",\"in\":0}";
    }

    private void undo() throws ClientWeb.Edits.EditException {
        apply("{\"action\":\"undo\"}");
    }

    private void redo() throws ClientWeb.Edits.EditException {
        apply("{\"action\":\"redo\"}");
    }

    @Test
    void moveShiftsMachinesAndUndoPutsThemBack() throws Exception {
        apply("{\"action\":\"move\",\"nodes\":{\"" + oven.getId() + "\":[5,-7.5]}}");
        assertEquals(15, oven.getPosX(), 1e-9);
        assertEquals(12.5, oven.getPosY(), 1e-9);

        undo();
        assertEquals(10, oven.getPosX(), 1e-9);
        assertEquals(20, oven.getPosY(), 1e-9);

        redo();
        assertEquals(15, oven.getPosX(), 1e-9);
    }

    @Test
    void connectAddsWireAndUndoRemovesIt() throws Exception {
        apply(wireJson("connect"));
        assertEquals(1, graph.getConnections().size());

        undo();
        assertTrue(graph.getConnections().isEmpty());
        redo();
        assertEquals(1, graph.getConnections().size());
    }

    @Test
    void connectRefusesSecondIdenticalWire() throws Exception {
        apply(wireJson("connect"));
        assertThrows(ClientWeb.Edits.EditException.class, () -> apply(wireJson("connect")));
        assertEquals(1, graph.getConnections().size());
    }

    @Test
    void connectRefusesMissingSlot() {
        String json = "{\"action\":\"connect\",\"from\":\"" + oven.getId() + "\",\"out\":3,\"to\":\"" + tower.getId() + "\",\"in\":0}";
        assertThrows(ClientWeb.Edits.EditException.class, () -> apply(json));
        assertTrue(graph.getConnections().isEmpty());
    }

    @Test
    void disconnectRemovesWireAndUndoRestoresIt() throws Exception {
        graph.addConnection(oven.getId(), 0, tower.getId(), 0, 0.0, 3, 1.0);
        apply(wireJson("disconnect"));
        assertTrue(graph.getConnections().isEmpty());

        undo();
        assertEquals(1, graph.getConnections().size());
        assertEquals(3, graph.getConnections().get(0).priority(), "undo keeps the wire's priority");
    }

    @Test
    void deleteRemovesMachineWithItsWiresAndUndoRestoresBoth() throws Exception {
        graph.addConnection(oven.getId(), 0, tower.getId(), 0);
        apply("{\"action\":\"delete\",\"nodes\":[\"" + tower.getId() + "\"]}");
        assertNull(graph.findNodeById(tower.getId()));
        assertTrue(graph.getConnections().isEmpty());

        undo();
        assertNotNull(graph.findNodeById(tower.getId()));
        assertEquals(1, graph.getConnections().size());
    }

    @Test
    void countChangesMachineCountAndUndoRestoresIt() throws Exception {
        apply("{\"action\":\"count\",\"node\":\"" + oven.getId() + "\",\"count\":4}");
        assertEquals(4, oven.getMachineCount(), 1e-9);

        undo();
        assertEquals(1, oven.getMachineCount(), 1e-9);
    }

    @Test
    void countRefusesZeroAndNonsense() {
        assertThrows(ClientWeb.Edits.EditException.class, () -> apply("{\"action\":\"count\",\"node\":\"" + oven.getId() + "\",\"count\":0}"));
        assertThrows(ClientWeb.Edits.EditException.class, () -> apply("{\"action\":\"count\",\"node\":\"" + oven.getId() + "\",\"count\":\"lots\"}"));
        assertEquals(1, oven.getMachineCount(), 1e-9);
    }

    @Test
    void unknownMachineOrActionIsRefused() {
        assertThrows(ClientWeb.Edits.EditException.class, () -> apply("{\"action\":\"delete\",\"nodes\":[\"nope\"]}"));
        assertThrows(ClientWeb.Edits.EditException.class, () -> apply("{\"action\":\"explode\"}"));
        assertEquals(2, graph.getNodes().size());
    }

    @Test
    void undoWithNothingToUndoIsRefused() {
        assertThrows(ClientWeb.Edits.EditException.class, this::undo);
    }

    @Test
    void editsShareTheHistoryOfThePage() throws Exception {
        apply("{\"action\":\"count\",\"node\":\"" + oven.getId() + "\",\"count\":2}");
        // The in-game board undoes through the same history.
        assertNotNull(page.getHistoryManager().undo(graph));
        assertEquals(1, oven.getMachineCount(), 1e-9);
        JsonObject redo = new JsonObject();
        redo.addProperty("action", "redo");
        ClientWeb.Edits.apply(page, redo);
        assertEquals(2, oven.getMachineCount(), 1e-9);
    }
}
