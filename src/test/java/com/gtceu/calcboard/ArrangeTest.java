package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** Arrange must never stack cards on each other, move machines between boxes, or lose anything on undo. */
public class ArrangeTest {

    private final ApiModelGraph graph = new ApiModelGraph();

    private ApiModelNode machine(String name, double x, double y, int height) {
        ApiModelNode node = ApiModelNode.create(name, 100, 30, ApiModelTypes.Voltage.LV);
        node.setPos(x, y);
        node.setCardWidth(260);
        node.setCardHeight(height);
        node.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1.0));
        node.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1.0));
        graph.addNode(node);
        return node;
    }

    private ApiHistory.Command arrange() {
        return ApiLayout.arrange(graph, ApiLayout::savedSize, 0);
    }

    private static Set<String> members(ApiModelBox box, ApiModelGraph graph) {
        Set<String> ids = new TreeSet<>();
        for (ApiModelNode n : box.getEnclosedNodes(graph)) ids.add(n.getId());
        return ids;
    }

    private void assertNoOverlaps() {
        List<double[]> rects = new ArrayList<>();
        for (ApiModelNode n : graph.getNodes()) {
            double[] s = ApiLayout.savedSize(n);
            rects.add(new double[]{n.getPosX(), n.getPosY(), s[0], s[1]});
        }
        for (int i = 0; i < rects.size(); i++) {
            for (int j = i + 1; j < rects.size(); j++) {
                double[] a = rects.get(i), b = rects.get(j);
                boolean apart = a[0] + a[2] <= b[0] || b[0] + b[2] <= a[0] || a[1] + a[3] <= b[1] || b[1] + b[3] <= a[1];
                assertTrue(apart, "Cards " + i + " and " + j + " overlap");
            }
        }
    }

    @Test
    public void wiresRunLeftToRightWithNoOverlaps() {
        ApiModelNode c = machine("C", 0, 0, 120);
        ApiModelNode b = machine("B", 10, 10, 300);
        ApiModelNode a = machine("A", 20, 20, 90);
        ApiModelNode loop = machine("Loop", 30, 30, 140);
        machine("Loose", 40, 40, 100);
        graph.addConnection(a.getId(), 0, b.getId(), 0);
        graph.addConnection(b.getId(), 0, c.getId(), 0);
        graph.addConnection(c.getId(), 0, loop.getId(), 0);
        graph.addConnection(loop.getId(), 0, b.getId(), 0);

        arrange();

        assertTrue(a.getPosX() < b.getPosX() && b.getPosX() < c.getPosX(), "A feeds B feeds C");
        assertNoOverlaps();
        assertEquals(0, Math.min(a.getPosX(), b.getPosX()), 0.001, "The page keeps its top-left corner");
    }

    @Test
    public void boxesKeepTheirMachinesAndSharedBoxesMoveAsOnePiece() {
        ApiModelNode in1 = machine("In 1", 0, 0, 120);
        ApiModelNode in2 = machine("In 2", 900, 400, 120);
        ApiModelNode outside = machine("Outside", 300, 900, 120);
        ApiModelBox box = ApiModelBox.createFromNodes("Line", List.of(in1, in2), ApiModelBox.COLOR_BLUE);
        graph.addFrame(box);
        ApiModelNode p1 = machine("Pool 1", 2000, 0, 120);
        ApiModelNode p2 = machine("Pool 2", 2000, 200, 120);
        ApiModelBox pool = ApiModelBox.createFromNodes("Pool", List.of(p1, p2), ApiModelBox.COLOR_EMERALD);
        pool.setSharedMachineFrame(true);
        graph.addFrame(pool);
        graph.addConnection(in2.getId(), 0, outside.getId(), 0);
        graph.addConnection(outside.getId(), 0, p1.getId(), 0);

        Set<String> boxBefore = members(box, graph);
        Set<String> poolBefore = members(pool, graph);
        double poolDx = p2.getPosX() - p1.getPosX(), poolDy = p2.getPosY() - p1.getPosY();
        double boxW = box.getWidth();

        ApiHistory.Command undo = arrange();

        assertEquals(boxBefore, members(box, graph));
        assertEquals(poolBefore, members(pool, graph));
        assertFalse(box.getEnclosedNodes(graph).contains(outside));
        assertEquals(poolDx, p2.getPosX() - p1.getPosX(), 0.001);
        assertEquals(poolDy, p2.getPosY() - p1.getPosY(), 0.001);
        assertNoOverlaps();

        undo.undo(graph);
        assertEquals(0, in1.getPosX(), 0.001);
        assertEquals(900, in2.getPosX(), 0.001);
        assertEquals(boxW, box.getWidth(), 0.001);
    }

    @Test
    public void anEmptyPageIsFine() {
        assertDoesNotThrow(this::arrange);
    }
}
