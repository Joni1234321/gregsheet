package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;

import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Recipes sharing a machine count it once, rounded up from how busy it is; old shared machine boxes load as groups. */
@ExtendWith(TestMinecraftBootstrap.class)
public class SharedMachineTest {

    private static CoreModelNode cutter(CoreModelGraph graph, String name, double count, String group) {
        CoreModelNode n = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lv_cutter"), name, 20.0, 30.0, CoreModelTypes.Voltage.LV);
        n.setMachineCount(count);
        n.properties.set(CoreModelProps.SHARED_GROUP, group);
        graph.addNode(n);
        return n;
    }

    @Test
    public void sharedGroupsCountTheirMachineOnce() {
        CoreModelGraph graph = new CoreModelGraph();
        cutter(graph, "A", 0.2, "g1");
        cutter(graph, "B", 0.3, "g1");
        cutter(graph, "C", 1.2, "g2");
        cutter(graph, "D", 0.5, "g2");
        cutter(graph, "E", 0.4, "");
        cutter(graph, "Alone", 0.4, "g3");

        // 0.5 -> 1, 1.7 -> 2, and two machines of their own (E, and the only member of g3).
        Assertions.assertEquals(1 + 2 + 1 + 1, graph.computeSummary().totalMachineCount());
    }

    @Test
    public void oldSharedBoxLoadsAsAGroup() {
        CoreModelGraph graph = new CoreModelGraph();
        CoreModelNode a = cutter(graph, "A", 0.3, "");
        CoreModelNode b = cutter(graph, "B", 0.3, "");
        CompoundTag tag = graph.serializeNBT(0, 0, 1);

        CompoundTag box = new CoreModelBox("box", "Cutter Pool", CoreModelBox.COLOR_EMERALD, 0, 0, 300, 200).serializeNBT();
        box.putBoolean("isSharedMachineFrame", true);
        ListTag members = new ListTag();
        members.add(StringTag.valueOf(a.id));
        members.add(StringTag.valueOf(b.id));
        box.put("nodes", members);
        ListTag boxes = new ListTag();
        boxes.add(box);
        tag.put("frames", boxes);

        CoreModelGraph loaded = CoreModelGraph.deserializeNBT(tag);
        Assertions.assertTrue(loaded.getBoxes().isEmpty());
        Assertions.assertTrue(loaded.isShared(loaded.findNodeById(a.id)));
        Assertions.assertEquals(2, loaded.sharedGroup(loaded.findNodeById(b.id)).size());
        Assertions.assertEquals(1, loaded.computeSummary().totalMachineCount());
    }
}
