package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@ExtendWith(TestMinecraftBootstrap.class)
public class SharedPoolRatioTest {

    @Test
    public void testSharedPoolAutoRatioFractional() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation cutterIcon = ResourceLocation.tryParse("gtceu:lv_cutter");
        ResourceLocation itemId = ResourceLocation.tryParse("gtceu:quartz_geode");

        ApiModelNode supplier = ApiModelNode.create(ResourceLocation.tryParse("gtceu:miner"), "Miner", 20, 30, ApiModelTypes.Voltage.LV);
        supplier.setPosX(0);
        supplier.setPosY(0);
        supplier.getOutputs().add(ApiModelRecipe.Stack.item(itemId, "Quartz Geode", 1.0));
        supplier.setMachineCount(1.0);
        graph.addNode(supplier);

        ApiModelNode node1 = ApiModelNode.create(cutterIcon, "Geode A", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.setPosX(300);
        node1.setPosY(0);
        node1.setMachineCount(0.15);
        node1.getInputs().add(ApiModelRecipe.Stack.item(itemId, "Quartz Geode", 1.0));
        graph.addNode(node1);

        ApiModelNode node2 = ApiModelNode.create(cutterIcon, "Geode B", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node2.setPosX(500);
        node2.setPosY(0);
        node2.setMachineCount(0.20);
        graph.addNode(node2);

        ApiModelNode node3 = ApiModelNode.create(cutterIcon, "Geode C", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node3.setPosX(700);
        node3.setPosY(0);
        node3.setMachineCount(0.10);
        graph.addNode(node3);

        graph.addConnection(supplier.getId(), 0, node1.getId(), 0);

        ApiModelBox frame = ApiModelBox.createFromNodes("Cutter Pool", List.of(node1, node2, node3), ApiModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(1.0);
        graph.addFrame(frame);

        double origDuty = frame.computeTotalMachineDuty(graph);
        Assertions.assertEquals(0.45, origDuty, 0.0001);

        int changed = ApiSolver.autoRatioFromSharedPool(graph, frame, 1.0, ApiSolverBalance.Mode.FRACTIONAL);
        Assertions.assertTrue(changed >= 3);

        double newDuty = frame.computeTotalMachineDuty(graph);
        Assertions.assertEquals(1.0, newDuty, 0.001);

        double expectedScale = 1.0 / 0.45;
        Assertions.assertEquals(0.15 * expectedScale, node1.getMachineCount(), 0.001);
        Assertions.assertEquals(0.20 * expectedScale, node2.getMachineCount(), 0.001);
        Assertions.assertEquals(0.10 * expectedScale, node3.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0 * expectedScale, supplier.getMachineCount(), 0.001);
    }

    @Test
    public void testSharedPoolAutoRatioIntegerCeil() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation cutterIcon = ResourceLocation.tryParse("gtceu:lv_cutter");
        ResourceLocation itemId = ResourceLocation.tryParse("gtceu:quartz_geode");

        ApiModelNode supplier = ApiModelNode.create(ResourceLocation.tryParse("gtceu:miner"), "Miner", 20, 30, ApiModelTypes.Voltage.LV);
        supplier.setPosX(0);
        supplier.setPosY(0);
        supplier.getOutputs().add(ApiModelRecipe.Stack.item(itemId, "Quartz Geode", 1.0));
        supplier.setMachineCount(1.0);
        graph.addNode(supplier);

        ApiModelNode node1 = ApiModelNode.create(cutterIcon, "Geode A", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.setPosX(300);
        node1.setPosY(0);
        node1.setMachineCount(0.30);
        node1.getInputs().add(ApiModelRecipe.Stack.item(itemId, "Quartz Geode", 1.0));
        graph.addNode(node1);

        ApiModelNode node2 = ApiModelNode.create(cutterIcon, "Geode B", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node2.setPosX(500);
        node2.setPosY(0);
        node2.setMachineCount(0.20);
        graph.addNode(node2);

        graph.addConnection(supplier.getId(), 0, node1.getId(), 0);

        ApiModelBox frame = ApiModelBox.createFromNodes("Cutter Pool", List.of(node1, node2), ApiModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(1.0);
        graph.addFrame(frame);

        int changed = ApiSolver.autoRatioFromSharedPool(graph, frame, 1.0, ApiSolverBalance.Mode.INTEGER_CEIL);
        Assertions.assertEquals(3, changed);

        Assertions.assertEquals(0.60, node1.getMachineCount(), 0.001);
        Assertions.assertEquals(0.40, node2.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, frame.computeTotalMachineDuty(graph), 0.001);

        Assertions.assertEquals(2.0, supplier.getMachineCount(), 0.001);
    }

    @Test
    public void testSharedPoolAutoRatioTargetCapacityTwoMachines() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation cutterIcon = ResourceLocation.tryParse("gtceu:lv_cutter");

        ApiModelNode node1 = ApiModelNode.create(cutterIcon, "Geode A", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.setPosX(300);
        node1.setPosY(0);
        node1.setMachineCount(0.30);
        graph.addNode(node1);

        ApiModelNode node2 = ApiModelNode.create(cutterIcon, "Geode B", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node2.setPosX(500);
        node2.setPosY(0);
        node2.setMachineCount(0.20);
        graph.addNode(node2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Cutter Pool", List.of(node1, node2), ApiModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(2.0);
        graph.addFrame(frame);

        int changed = ApiSolver.autoRatioFromSharedPool(graph, frame, 2.0, ApiSolverBalance.Mode.FRACTIONAL);
        Assertions.assertEquals(2, changed);

        Assertions.assertEquals(1.20, node1.getMachineCount(), 0.001);
        Assertions.assertEquals(0.80, node2.getMachineCount(), 0.001);
        Assertions.assertEquals(2.0, frame.computeTotalMachineDuty(graph), 0.001);
        Assertions.assertEquals(2, frame.computeRequiredMachines(graph));
    }

    @Test
    public void testSharedPoolEmptyOrZeroDutyDefense() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelBox emptyFrame = new ApiModelBox("empty", "Empty Pool", ApiModelBox.COLOR_BLUE, 0, 0, 200, 200);
        emptyFrame.setSharedMachineFrame(true);
        graph.addFrame(emptyFrame);

        int resultEmpty = ApiSolver.autoRatioFromSharedPool(graph, emptyFrame, 1.0, ApiSolverBalance.Mode.FRACTIONAL);
        Assertions.assertEquals(0, resultEmpty);

        ApiModelNode rerouteNode = ApiModelNode.createReroute(50.0, 50.0);
        graph.addNode(rerouteNode);
        emptyFrame.addNode(rerouteNode.getId());

        int resultRerouteOnly = ApiSolver.autoRatioFromSharedPool(graph, emptyFrame, 1.0, ApiSolverBalance.Mode.FRACTIONAL);
        Assertions.assertEquals(0, resultRerouteOnly);
    }

    @Test
    public void testSharedPoolUndoRedoIntegrity() {
        ApiModelGraph graph = new ApiModelGraph();
        ResourceLocation icon = ResourceLocation.tryParse("gtceu:lv_cutter");

        ApiModelNode node1 = ApiModelNode.create(icon, "Recipe A", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node1.setPosX(300);
        node1.setPosY(0);
        node1.setMachineCount(0.25);
        graph.addNode(node1);

        ApiModelNode node2 = ApiModelNode.create(icon, "Recipe B", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        node2.setPosX(500);
        node2.setPosY(0);
        node2.setMachineCount(0.25);
        graph.addNode(node2);

        ApiModelBox frame = ApiModelBox.createFromNodes("Pool", List.of(node1, node2), ApiModelBox.COLOR_BLUE);
        frame.setSharedMachineFrame(true);
        graph.addFrame(frame);

        Map<String, Double> oldCounts = new HashMap<>();
        for (ApiModelNode n : graph.getNodes()) {
            oldCounts.put(n.getId(), n.getMachineCount());
        }

        ApiSolver.autoRatioFromSharedPool(graph, frame, 1.0, ApiSolverBalance.Mode.FRACTIONAL);
        Assertions.assertEquals(0.50, node1.getMachineCount(), 0.001);
        Assertions.assertEquals(0.50, node2.getMachineCount(), 0.001);

        List<ApiHistory.Command> subCmds = new ArrayList<>();
        for (ApiModelNode n : graph.getNodes()) {
            subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), oldCounts.get(n.getId()), n.getMachineCount()));
        }
        ApiHistoryCommands.Compound compound = new ApiHistoryCommands.Compound(subCmds, "Pool Ratio");

        compound.undo(graph);
        Assertions.assertEquals(0.25, node1.getMachineCount(), 0.001);
        Assertions.assertEquals(0.25, node2.getMachineCount(), 0.001);

        compound.redo(graph);
        Assertions.assertEquals(0.50, node1.getMachineCount(), 0.001);
        Assertions.assertEquals(0.50, node2.getMachineCount(), 0.001);
    }

    @Test
    public void testCanvasGroupFrameTargetCapacitySerialization() {
        ApiModelBox frame = new ApiModelBox("test-id", "Custom Pool", ApiModelBox.COLOR_PURPLE, 10, 20, 300, 200);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(3.5);

        CompoundTag tag = frame.serializeNBT();
        ApiModelBox deserialized = ApiModelBox.deserializeNBT(tag);

        Assertions.assertTrue(deserialized.isSharedMachineFrame());
        Assertions.assertEquals(3.5, deserialized.getTargetPoolCapacity(), 0.0001);

        ApiModelBox copied = frame.copy();
        Assertions.assertTrue(copied.isSharedMachineFrame());
        Assertions.assertEquals(3.5, copied.getTargetPoolCapacity(), 0.0001);
    }
}
