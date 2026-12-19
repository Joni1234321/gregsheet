package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

@ExtendWith(TestMinecraftBootstrap.class)
public class SharedPoolRatioTest {

    @Test
    public void testSharedPoolAutoRatioFractional() {
        CoreModelGraph graph = new CoreModelGraph();
        ResourceLocation cutterIcon = ResourceLocation.tryParse("gtceu:lv_cutter");
        ResourceLocation itemId = ResourceLocation.tryParse("gtceu:quartz_geode");

        CoreModelNode supplier = CoreModelNode.create(ResourceLocation.tryParse("gtceu:miner"), "Miner", 20, 30, CoreModelTypes.Voltage.LV);
        supplier.setPosX(0);
        supplier.setPosY(0);
        supplier.getOutputs().add(CoreModelRecipe.Stack.item(itemId, "Quartz Geode", 1.0));
        supplier.setMachineCount(1.0);
        graph.addNode(supplier);

        CoreModelNode node1 = CoreModelNode.create(cutterIcon, "Geode A", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        node1.setPosX(300);
        node1.setPosY(0);
        node1.setMachineCount(0.15);
        node1.getInputs().add(CoreModelRecipe.Stack.item(itemId, "Quartz Geode", 1.0));
        graph.addNode(node1);

        CoreModelNode node2 = CoreModelNode.create(cutterIcon, "Geode B", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        node2.setPosX(500);
        node2.setPosY(0);
        node2.setMachineCount(0.20);
        graph.addNode(node2);

        CoreModelNode node3 = CoreModelNode.create(cutterIcon, "Geode C", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        node3.setPosX(700);
        node3.setPosY(0);
        node3.setMachineCount(0.10);
        graph.addNode(node3);

        graph.addConnection(supplier.getId(), 0, node1.getId(), 0);

        CoreModelBox frame = CoreModelBox.createFromNodes("Cutter Pool", List.of(node1, node2, node3), CoreModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(1.0);
        graph.addFrame(frame);

        double origDuty = frame.computeTotalMachineDuty(graph);
        Assertions.assertEquals(0.45, origDuty, 0.0001);

        int changed = CoreSolver.autoRatioFromSharedPool(graph, frame, 1.0, CoreSolverBalance.Mode.FRACTIONAL);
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
        CoreModelGraph graph = new CoreModelGraph();
        ResourceLocation cutterIcon = ResourceLocation.tryParse("gtceu:lv_cutter");
        ResourceLocation itemId = ResourceLocation.tryParse("gtceu:quartz_geode");

        CoreModelNode supplier = CoreModelNode.create(ResourceLocation.tryParse("gtceu:miner"), "Miner", 20, 30, CoreModelTypes.Voltage.LV);
        supplier.setPosX(0);
        supplier.setPosY(0);
        supplier.getOutputs().add(CoreModelRecipe.Stack.item(itemId, "Quartz Geode", 1.0));
        supplier.setMachineCount(1.0);
        graph.addNode(supplier);

        CoreModelNode node1 = CoreModelNode.create(cutterIcon, "Geode A", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        node1.setPosX(300);
        node1.setPosY(0);
        node1.setMachineCount(0.30);
        node1.getInputs().add(CoreModelRecipe.Stack.item(itemId, "Quartz Geode", 1.0));
        graph.addNode(node1);

        CoreModelNode node2 = CoreModelNode.create(cutterIcon, "Geode B", 20.0, 30.0, CoreModelTypes.Voltage.LV);
        node2.setPosX(500);
        node2.setPosY(0);
        node2.setMachineCount(0.20);
        graph.addNode(node2);

        graph.addConnection(supplier.getId(), 0, node1.getId(), 0);

        CoreModelBox frame = CoreModelBox.createFromNodes("Cutter Pool", List.of(node1, node2), CoreModelBox.COLOR_EMERALD);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(1.0);
        graph.addFrame(frame);

        int changed = CoreSolver.autoRatioFromSharedPool(graph, frame, 1.0, CoreSolverBalance.Mode.INTEGER_CEIL);
        Assertions.assertEquals(3, changed);

        Assertions.assertEquals(0.60, node1.getMachineCount(), 0.001);
        Assertions.assertEquals(0.40, node2.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, frame.computeTotalMachineDuty(graph), 0.001);

        Assertions.assertEquals(2.0, supplier.getMachineCount(), 0.001);
    }

    @Test
    public void testCanvasGroupFrameTargetCapacitySerialization() {
        CoreModelBox frame = new CoreModelBox("test-id", "Custom Pool", CoreModelBox.COLOR_PURPLE, 10, 20, 300, 200);
        frame.setSharedMachineFrame(true);
        frame.setTargetPoolCapacity(3.5);

        CompoundTag tag = frame.serializeNBT();
        CoreModelBox deserialized = CoreModelBox.deserializeNBT(tag);

        Assertions.assertTrue(deserialized.isSharedMachineFrame());
        Assertions.assertEquals(3.5, deserialized.getTargetPoolCapacity(), 0.0001);

        CoreModelBox copied = frame.copy();
        Assertions.assertTrue(copied.isSharedMachineFrame());
        Assertions.assertEquals(3.5, copied.getTargetPoolCapacity(), 0.0001);
    }
}
