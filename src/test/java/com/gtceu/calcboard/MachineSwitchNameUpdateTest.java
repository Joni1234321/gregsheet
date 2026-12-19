package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class MachineSwitchNameUpdateTest {

    private ApiModelGraph graph;
    private ApiHistory historyManager;

    @BeforeEach
    public void setUp() {
        graph = new ApiModelGraph();
        historyManager = new ApiHistory();
    }

    @Test
    public void testComputeSwitchedNodeNameSimple() {
        String result = ClientGuiActions.computeSwitchedNodeName("Generator Coil", "Stirling Engine");
        Assertions.assertEquals("Stirling Engine", result);
    }

    @Test
    public void testComputeSwitchedNodeNameWithSuffix() {
        String result = ClientGuiActions.computeSwitchedNodeName("Electric Blast Furnace (Steel Ingot)", "Mega Blast Furnace");
        Assertions.assertEquals("Mega Blast Furnace (Steel Ingot)", result);
    }

    @Test
    public void testComputeSwitchedNodeNameEmptyOldName() {
        String result = ClientGuiActions.computeSwitchedNodeName("", "Creative Motor");
        Assertions.assertEquals("Creative Motor", result);
    }

    @Test
    public void testSwitchMachineUpdatesNodeNameWithoutCustomName() {
        ResourceLocation coilId = ResourceLocation.tryParse("createaddition:generator_coil");
        ResourceLocation stirlingId = ResourceLocation.tryParse("create:stirling_engine");

        ApiModelNode node = ApiModelNode.create(coilId, "Generator Coil", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        graph.addNode(node);

        Assertions.assertFalse(node.hasCustomName());
        Assertions.assertEquals("Generator Coil", node.getName());

        String newMachineName = "Stirling Engine";
        String oldName = node.getName();
        String newName = ClientGuiActions.computeSwitchedNodeName(oldName, newMachineName);
        node.setName(newName);
        node.setMachineIcon(stirlingId);

        Assertions.assertEquals("Stirling Engine", node.getName());
        Assertions.assertEquals(stirlingId, node.getMachineIcon());
    }

    @Test
    public void testSwitchMachinePreservesCustomName() {
        ResourceLocation coilId = ResourceLocation.tryParse("createaddition:generator_coil");
        ResourceLocation stirlingId = ResourceLocation.tryParse("create:stirling_engine");

        ApiModelNode node = ApiModelNode.create(coilId, "Generator Coil", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setName("My Custom Power Station");
        node.setHasCustomName(true);
        graph.addNode(node);

        String newMachineName = "Stirling Engine";
        String oldName = node.getName();
        String newName = oldName;
        if (!node.hasCustomName()) {
            newName = ClientGuiActions.computeSwitchedNodeName(oldName, newMachineName);
            node.setName(newName);
        }
        node.setMachineIcon(stirlingId);

        Assertions.assertEquals("My Custom Power Station", node.getName());
        Assertions.assertEquals("My Custom Power Station", newName);
    }

    @Test
    public void testSetMachineIconCommandUndoRedoRestoresNodeName() {
        ResourceLocation coilId = ResourceLocation.tryParse("createaddition:generator_coil");
        ResourceLocation stirlingId = ResourceLocation.tryParse("create:stirling_engine");

        ApiModelNode node = ApiModelNode.create(coilId, "Generator Coil", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        graph.addNode(node);

        String oldName = node.getName();
        String newName = "Stirling Engine";

        node.setMachineIcon(stirlingId);
        node.setName(newName);

        ApiHistoryCommands.SetMachineIcon cmd = new ApiHistoryCommands.SetMachineIcon(
                node, coilId, stirlingId, false, 1, node.getSteamMode(), node.getTargetTier(), oldName, newName
        );
        historyManager.record(cmd);

        Assertions.assertEquals("Stirling Engine", node.getName());
        Assertions.assertEquals(stirlingId, node.getMachineIcon());

        historyManager.undo(graph);
        Assertions.assertEquals("Generator Coil", node.getName());
        Assertions.assertEquals(coilId, node.getMachineIcon());

        historyManager.redo(graph);
        Assertions.assertEquals("Stirling Engine", node.getName());
        Assertions.assertEquals(stirlingId, node.getMachineIcon());
    }

    @Test
    public void testRecipeNodeSerializerPreservesHasCustomName() {
        ApiModelNode node = ApiModelNode.create("Test Node", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setHasCustomName(true);

        CompoundTag tag = ApiStorageNodes.serialize(node);
        ApiModelNode deserialized = ApiStorageNodes.deserialize(tag);

        Assertions.assertNotNull(deserialized);
        Assertions.assertTrue(deserialized.hasCustomName());
    }
}
