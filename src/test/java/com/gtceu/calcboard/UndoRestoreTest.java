package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Build;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Undo puts a node's saved data back in place: machine settings, picked alternatives, recipe slots and their wires. */
@ExtendWith(TestMinecraftBootstrap.class)
public class UndoRestoreTest {
    private static final ResourceLocation IRON = ResourceLocation.tryParse("minecraft:iron_ingot"), WROUGHT = ResourceLocation.tryParse("gtceu:wrought_iron_ingot"), COAL = ResourceLocation.tryParse("minecraft:coal");

    @Test
    public void machineSwitchUndoKeepsCustomParallelAndAlternative() {
        CoreModelGraph graph = new CoreModelGraph();
        CoreModelNode node = CoreModelNode.create(ResourceLocation.tryParse("gtceu:electric_blast_furnace"), "EBF", 400, 120, CoreModelTypes.Voltage.MV);
        CoreModelRecipe.Stack in = CoreModelRecipe.Stack.item(IRON, "Iron", 1);
        in.setAlternatives(List.of(IRON, WROUGHT));
        node.addInput(in);
        graph.addNode(node);
        node.setMultiblock(Build.MULTIBLOCK);
        node.setTargetTier(CoreModelTypes.Voltage.HV);
        node.setCustomParallel(16);
        node.syncProjectedPorts();
        node.inputs.get(0).selectAlternative(WROUGHT);
        var before = CoreHistory.SetNodes.save(List.of(node));
        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, ResourceLocation.tryParse("gtceu:lv_cutter"));
        node.setCustomParallel(0);
        node.setTargetTier(CoreModelTypes.Voltage.LV);
        CoreHistory.SetNodes step = CoreHistory.SetNodes.since(graph, before, null, "Switch");
        node.setPos(50, 70);
        step.undo(graph);
        Assertions.assertEquals("gtceu:electric_blast_furnace", String.valueOf(node.getMachineIcon()));
        Assertions.assertTrue(node.isMultiblock());
        Assertions.assertEquals(16, node.getCustomParallel());
        Assertions.assertEquals(CoreModelTypes.Voltage.HV, node.getTargetTier());
        Assertions.assertEquals(WROUGHT, node.inputs.get(0).id);
        Assertions.assertEquals(50, node.posX);
        Assertions.assertSame(node, graph.findNodeById(node.id));
        step.redo(graph);
        Assertions.assertEquals("gtceu:lv_cutter", String.valueOf(node.getMachineIcon()));
        Assertions.assertEquals(0, node.getCustomParallel());
    }

    @Test
    public void recipeSwitchUndoPutsSlotsAndWiresBack() {
        CoreModelGraph graph = new CoreModelGraph();
        CoreModelNode source = CoreModelNode.create("Source", 20, 0, CoreModelTypes.Voltage.LV);
        source.addOutput(CoreModelRecipe.Stack.item(IRON, "Iron", 1));
        CoreModelNode user = CoreModelNode.create("User", 20, 30, CoreModelTypes.Voltage.LV);
        user.addInput(CoreModelRecipe.Stack.item(COAL, "Coal", 1));
        user.addInput(CoreModelRecipe.Stack.item(IRON, "Iron", 1));
        graph.addNode(source);
        graph.addNode(user);
        graph.addConnection(source.id, 0, user.id, 1);
        List<CoreModelGraph.ConnectionEdge> wiresBefore = List.copyOf(graph.getConnections());
        CoreModelNode other = CoreModelNode.create("Other", 40, 30, CoreModelTypes.Voltage.LV);
        other.addInput(CoreModelRecipe.Stack.item(IRON, "Iron", 2));
        CoreHistory.SetNodes step = graph.switchNodeRecipe(user, other);
        Assertions.assertEquals(1, user.inputs.size());
        Assertions.assertEquals(0, graph.getConnections().get(0).inputIndex());
        step.undo(graph);
        Assertions.assertEquals(List.of(COAL, IRON), user.inputs.stream().map(s -> s.id).toList());
        Assertions.assertEquals(20, user.getBaseDurationTicks());
        Assertions.assertEquals(wiresBefore, graph.getConnections());
        step.redo(graph);
        Assertions.assertEquals(1, user.inputs.size());
        Assertions.assertEquals(0, graph.getConnections().get(0).inputIndex());
    }
}
