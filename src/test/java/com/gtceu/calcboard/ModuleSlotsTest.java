package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;

import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

/** A module's slots are its page's Overview: what it needs from outside comes in, what is left over goes out. */
public class ModuleSlotsTest {

    private static CoreModelRecipe.Stack item(String id, String name) {
        return CoreModelRecipe.Stack.item(ResourceLocation.tryParse(id), name, 1);
    }

    private static CoreModelNode machine(CoreModelGraph graph, String name, List<CoreModelRecipe.Stack> in, List<CoreModelRecipe.Stack> out) {
        CoreModelNode node = CoreModelNode.create(name, 20.0, 30.0, CoreModelTypes.Voltage.LV);
        in.forEach(node::addInput);
        out.forEach(node::addOutput);
        graph.addNode(node);
        return node;
    }

    private static List<String> names(List<CoreModelRecipe.Stack> stacks) {
        return stacks.stream().map(s -> s.id.getPath()).toList();
    }

    /** Crusher makes dust and slag from ore; the press turns the dust into plates. */
    private record Line(CoreModelGraph graph, CoreModelNode crusher, CoreModelNode press) {
        static Line build() { return build(new CoreModelGraph()); }

        static Line build(CoreModelGraph graph) {
            CoreModelNode crusher = machine(graph, "Crusher", List.of(item("minecraft:iron_ore", "Ore")), List.of(item("gtceu:iron_dust", "Dust"), item("gtceu:slag", "Slag")));
            CoreModelNode press = machine(graph, "Press", List.of(item("gtceu:iron_dust", "Dust")), List.of(item("gtceu:iron_plate", "Plate")));
            graph.addConnection(crusher.id, 0, press.id, 0);
            return new Line(graph, crusher, press);
        }

        CoreModelNode group() {
            return CoreSolverModules.groupIntoModule(graph, Set.of(crusher.id, press.id), "Plates");
        }
    }

    @Test
    public void slotsAreWhatThePageNeedsAndHasLeftOver() {
        Line line = Line.build();
        double slagRate = line.crusher.getOutputSlotRate(1, RateBasis.NOMINAL);
        double oreRate = line.crusher.getInputSlotRate(0, RateBasis.NOMINAL);
        CoreModelNode module = line.group();

        Assertions.assertEquals(List.of("iron_ore"), names(module.inputs));
        Assertions.assertEquals(List.of("slag", "iron_plate"), names(module.outputs));
        Assertions.assertEquals(oreRate, module.inputs.get(0).amount, 1e-6);
        Assertions.assertEquals(slagRate, module.outputs.get(0).amount, 1e-6);
    }

    @Test
    public void voidedLeftoverIsNotASlot() {
        Line line = Line.build();
        line.crusher.setOutputPortVoided(1, Toggle.ON);
        Assertions.assertEquals(List.of("iron_plate"), names(line.group().outputs));
    }

    @Test
    public void wiresStayOnTheirItemWhenThePageChanges() {
        Line line = Line.build();
        CoreModelNode module = line.group();
        CoreModelNode buyer = machine(line.graph, "Buyer", List.of(item("gtceu:iron_plate", "Plate")), List.of());
        line.graph.addConnection(module.id, 1, buyer.id, 0);

        // A new machine inside uses up the slag and makes bricks.
        CoreModelGraph inside = module.getSubGraph();
        CoreModelNode kiln = machine(inside, "Kiln", List.of(item("gtceu:slag", "Slag")), List.of(item("minecraft:brick", "Brick")));
        inside.addConnection(line.crusher.id, 1, kiln.id, 0);
        CoreSolverModules.syncModule(line.graph, module, inside);

        Assertions.assertEquals(List.of("iron_plate", "brick"), names(module.outputs));
        CoreModelGraph.ConnectionEdge wire = line.graph.getConnections().get(0);
        Assertions.assertEquals(1, line.graph.getConnections().size());
        Assertions.assertEquals(0, wire.outputIndex());
        Assertions.assertEquals(buyer.id, wire.toNodeId());
    }

    /** After a reload the card and its page are one graph again, so a machine added on the page counts in the parent's Overview. */
    @Test
    public void moduleCardSeesItsPageAfterReload() {
        CoreStoragePages pages = CoreStorage.getInstance().pageManager;
        pages.resetToDefault();
        CoreStoragePages.Page parent = pages.getActivePage();
        CoreModelNode module = Line.build(parent.graph).group();
        CompoundTag saved = new CompoundTag();
        pages.serializeNBT(saved);
        pages.deserializeNBT(saved);
        CoreModelGraph board = pages.getPage(parent.id).orElseThrow().graph;
        CoreModelGraph page = pages.getPage(board.findNodeById(module.id).getSubPageId()).orElseThrow().graph;
        machine(page, "Kiln", List.of(item("gtceu:slag", "Slag")), List.of(item("minecraft:brick", "Brick")));
        Assertions.assertEquals(3, CoreSolverSummary.computeSummary(board).totalMachineCount());
    }

    @Test
    public void oldPinCardsAreDroppedOnLoad() {
        CoreModelGraph graph = new CoreModelGraph();
        CoreModelNode press = machine(graph, "Press", List.of(item("gtceu:iron_dust", "Dust")), List.of(item("gtceu:iron_plate", "Plate")));
        CompoundTag tag = graph.serializeNBT(0, 0, 1);

        CompoundTag pin = new CompoundTag();
        pin.putString("id", "old-pin");
        pin.putString("name", "Dust");
        pin.putString("roleType", "BOUNDARY_PIN");
        tag.getList("nodes", Tag.TAG_COMPOUND).add(pin);
        ListTag wires = new ListTag();
        wires.add(new CoreModelGraph.ConnectionEdge("old-pin", 0, press.id, 0).serializeNBT());
        tag.put("connections", wires);

        CoreModelGraph loaded = CoreModelGraph.deserializeNBT(tag);
        Assertions.assertEquals(1, loaded.getNodes().size());
        Assertions.assertTrue(loaded.getConnections().isEmpty());
    }
}
