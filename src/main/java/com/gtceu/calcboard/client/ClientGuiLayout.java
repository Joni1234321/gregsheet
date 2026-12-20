package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.CoreModelNode;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelNode.Facing;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.gtceu.calcboard.client.ClientGuiLayout.Bounds.*;
import java.util.*;
public final class ClientGuiLayout {
    private static final int JUNCTION_SIZE = 32;
    private ClientGuiLayout() {}

    public static Bounds compute(CoreModelNode node, int fontCountBoxW, Toggle targetBatchEditing) {
        if (node.isJunction()) { return computeJunctionLayout(node, targetBatchEditing); }
        return computeStandardLayout(node, fontCountBoxW);
    }

    /** The single slot on the left or right edge of a 32x32 junction. */
    private static List<PortBounds> sidePort(Side side, int x, int y, Toggle onRight) {
        RectBounds box = new RectBounds(onRight == Toggle.ON ? x + 22 : x - 4, y + 6, 14, 20);
        return List.of(new PortBounds(0, side, box, box, onRight == Toggle.ON ? x + 32 : x, y + 16));
    }

    private static Bounds smallSquare(int x, int y, int size) {
        Bounds b = new Bounds();
        b.cardBounds = new RectBounds(x, y, size, size);
        b.headerBounds = b.cardBounds;
        b.separatorY = y;
        b.contentStartY = y;
        b.autoHeight = size;
        b.cardHeight = size;
        return b;
    }

    private static Bounds computeJunctionLayout(CoreModelNode node, Toggle targetBatchEditing) {
        int x = (int) node.posX;
        int y = (int) node.posY;
        Facing facing = node.facing;
        Bounds b = smallSquare(x, y, JUNCTION_SIZE);
        if (node.hasTargetBatch() || targetBatchEditing == Toggle.ON) { b.targetBatchBadgeBounds = new RectBounds(x - 16, y + 18, 64, 28); }
        b.inputPorts = sidePort(Side.INPUT, x, y, facing == Facing.FLIPPED ? Toggle.ON : Toggle.OFF);
        b.outputPorts = sidePort(Side.OUTPUT, x, y, facing == Facing.NORMAL ? Toggle.ON : Toggle.OFF);
        if (node.isLinkedJunction()) { b.linkedBadgeBounds = new RectBounds(x - 12, y - 13, 56, 12); }
        return b;
    }

    /** Height of the name strip at the top of a machine card. Slot rows start right below it. */
    public static final int STRIP_HEIGHT = 18;
    public static final int ROW_HEIGHT = 18;
    public static final int BUTTON_TAB_W = 55, BUTTON_TAB_H = 16;
    /** The count is drawn this much larger than normal text. */
    public static final float COUNT_SCALE = 2.0f;

    /**
     * The compact machine card: a name strip, input slots down the left edge and outputs down the right
     * (swapped when flipped), and the machine with its count in the middle. Small buttons show on hover.
     */
    private static Bounds computeStandardLayout(CoreModelNode node, int fontCountBoxW) {
        int x = (int) node.posX;
        int y = (int) node.posY;
        int cardW = node.getCardWidth();
        Bounds b = new Bounds();
        b.autoHeight = node.getAutoCardHeight();
        b.cardHeight = node.getDisplayHeight();
        int h = b.cardHeight;
        b.headerBounds = new RectBounds(x, y, cardW, STRIP_HEIGHT - 2);
        // The hover buttons sit in a tab on top of the card's right corner, so the name keeps the whole strip.
        b.buttonTabBounds = new RectBounds(x + cardW - BUTTON_TAB_W, y - BUTTON_TAB_H, BUTTON_TAB_W, BUTTON_TAB_H);
        RectBounds switchOrExpand = new RectBounds(x + cardW - 53, y - 14, 12, 12);
        if (node.isModule()) { b.expandBtnBounds = switchOrExpand; }
        else { b.switchBtnBounds = switchOrExpand; }
        b.flipBtnBounds = new RectBounds(x + cardW - 40, y - 14, 12, 12);
        b.targetBtnBounds = new RectBounds(x + cardW - 27, y - 14, 12, 12);
        b.closeBtnBounds = new RectBounds(x + cardW - 14, y - 14, 12, 12);
        // The reason bar takes the bottom 11px when the machine runs slow; the power row the 20px above it: a line, then one slot row.
        int foot = node.hasReasonBar() ? 11 : 0;
        int bodyH = h - foot - (node.hasPowerRow() ? 20 : 0);
        if (node.hasPowerRow()) b.powerRowBounds = new RectBounds(x, y + bodyH, cardW, 20);
        b.reasonBarBounds = new RectBounds(x, y + h - foot, cardW, foot);
        int iconY = y + STRIP_HEIGHT + Math.max(1, (bodyH - STRIP_HEIGHT - 4 - 52) / 2);
        if (!node.isModule() && node.getMachineIcon() != null) { b.machineIconBounds = new RectBounds(x + (cardW - 32) / 2, iconY, 32, 32); }
        int countBoxW = (int) ((fontCountBoxW + 6) * COUNT_SCALE) + 6;
        int countBoxX = x + (cardW - countBoxW) / 2;
        int countY = iconY + 33;
        b.countBoxBounds = new RectBounds(countBoxX, countY, countBoxW, 18);
        b.countMinusBtnBounds = new RectBounds(countBoxX - 13, countY + 3, 12, 12);
        b.countPlusBtnBounds = new RectBounds(countBoxX + countBoxW + 1, countY + 3, 12, 12);
        if (node.getCircuitNumber() >= 0) { b.circuitIconBounds = new RectBounds(x + cardW - 38, y + STRIP_HEIGHT + 1, 16, 16); }
        b.separatorY = y + STRIP_HEIGHT - 2;
        b.contentStartY = y + STRIP_HEIGHT;
        int steam = node.steamSlot();
        var visInputs = node.getVisibleInputIndices().stream().filter(i -> i != steam).toList();
        var visOutputs = node.getVisibleOutputIndices();
        b.inputPorts = cardPorts(visInputs, Side.INPUT, node.facing == Facing.FLIPPED ? Toggle.ON : Toggle.OFF, x, cardW, b.contentStartY);
        // The steam slot of a steam machine sits in the power row.
        if (node.getVisibleInputIndices().contains(steam)) { b.inputPorts.addAll(cardPorts(List.of(steam), Side.INPUT, node.facing == Facing.FLIPPED ? Toggle.ON : Toggle.OFF, x, cardW, y + bodyH + 2)); }
        b.outputPorts = cardPorts(visOutputs, Side.OUTPUT, node.facing == Facing.NORMAL ? Toggle.ON : Toggle.OFF, x, cardW, b.contentStartY);
        b.cardBounds = new RectBounds(x, y, cardW, h);
        b.resizeHandleBounds = new RectBounds(x + cardW - 8, y + h - 8, 8, 8);
        if (node.portVisibility.getTotalHiddenCount() > 0) {
            int rows = Math.max(visInputs.size(), visOutputs.size());
            b.hiddenPortsBadgeBounds = new RectBounds(x + 3, b.contentStartY + rows * ROW_HEIGHT + 1, 18, 10);
        }
        return b;
    }

    /** One 16px slot per row on one edge. The wire meets the card edge, level with the slot. */
    private static List<PortBounds> cardPorts(List<Integer> visible, Side side, Toggle onRight, int x, int cardW, int startY) {
        int slotX = onRight == Toggle.ON ? x + cardW - 19 : x + 3;
        int hitX = onRight == Toggle.ON ? x + cardW - 20 : x - 6;
        float anchorX = onRight == Toggle.ON ? x + cardW : x;
        var ports = new ArrayList<PortBounds>(visible.size());
        for (int r = 0; r < visible.size(); r++) {
            int rowY = startY + r * ROW_HEIGHT;
            ports.add(new PortBounds(visible.get(r), side, new RectBounds(hitX, rowY - 1, 26, 18), new RectBounds(slotX - 1, rowY - 1, 18, 18), anchorX, rowY + 8));
        }
        return ports;
    }

    public static class Bounds {
        public record RectBounds(int x, int y, int width, int height) {
            public static final RectBounds EMPTY = new RectBounds(0, 0, 0, 0);
            public boolean contains(double px, double py) { return !isEmpty() && px >= x && px <= x + width && py >= y && py <= y + height; }
            public boolean isEmpty() { return width <= 0 || height <= 0; }
        }

        public record PortBounds(
                int portIndex,
                Side side,
                RectBounds hitBox,
                RectBounds slotBounds,
                float anchorX,
                float anchorY
        ) {}
        public RectBounds cardBounds = RectBounds.EMPTY, headerBounds = RectBounds.EMPTY, machineIconBounds = RectBounds.EMPTY, countMinusBtnBounds = RectBounds.EMPTY, countBoxBounds = RectBounds.EMPTY, countPlusBtnBounds = RectBounds.EMPTY, switchBtnBounds = RectBounds.EMPTY, expandBtnBounds = RectBounds.EMPTY, flipBtnBounds = RectBounds.EMPTY, targetBtnBounds = RectBounds.EMPTY, closeBtnBounds = RectBounds.EMPTY, resizeHandleBounds = RectBounds.EMPTY, circuitIconBounds = RectBounds.EMPTY, linkedBadgeBounds = RectBounds.EMPTY, hiddenPortsBadgeBounds = RectBounds.EMPTY, powerRowBounds = RectBounds.EMPTY, reasonBarBounds = RectBounds.EMPTY, targetBatchBadgeBounds = RectBounds.EMPTY, buttonTabBounds = RectBounds.EMPTY;
        public int separatorY, contentStartY, autoHeight, cardHeight;
        private List<PortBounds> inputPorts = List.of(), outputPorts = List.of();
        private Bounds() {}

        private static PortBounds hovered(List<PortBounds> ports, double mouseX, double mouseY) {
            for (PortBounds port : ports) { if (port.hitBox().contains(mouseX, mouseY)) return port; }
            return null;
        }

        public boolean isPointInside(double mouseX, double mouseY) { return cardBounds.contains(mouseX, mouseY) || buttonTabBounds.contains(mouseX, mouseY) || hovered(inputPorts, mouseX, mouseY) != null || hovered(outputPorts, mouseX, mouseY) != null || linkedBadgeBounds.contains(mouseX, mouseY) || targetBatchBadgeBounds.contains(mouseX, mouseY); }

        public int getHoveredInputPortIndex(double mouseX, double mouseY) {
            PortBounds port = hovered(inputPorts, mouseX, mouseY);
            return port != null ? port.portIndex() : -1;
        }

        public int getHoveredOutputPortIndex(double mouseX, double mouseY) {
            PortBounds port = hovered(outputPorts, mouseX, mouseY);
            return port != null ? port.portIndex() : -1;
        }

        public List<PortBounds> ports(Side side) { return side == Side.INPUT ? inputPorts : outputPorts; }

        public PortBounds findPort(Side side, int index) {
            for (PortBounds port : side == Side.INPUT ? inputPorts : outputPorts) { if (port.portIndex() == index) return port; }
            return null;
        }

        public double[] getPortBounds(Side side, int index) {
            PortBounds port = findPort(side, index);
            if (port == null) return null;
            RectBounds sb = port.slotBounds();
            return new double[]{sb.x(), sb.y(), sb.x() + sb.width(), sb.y() + sb.height()};
        }

        public boolean isHeaderHovered(double mouseX, double mouseY) { return !machineIconBounds.contains(mouseX, mouseY) && !targetBatchBadgeBounds.contains(mouseX, mouseY) && hovered(inputPorts, mouseX, mouseY) == null && hovered(outputPorts, mouseX, mouseY) == null && headerBounds.contains(mouseX, mouseY); }
    }
}
