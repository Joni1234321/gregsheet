package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.CoreModelNode;
import com.gtceu.calcboard.core.CoreModelTypes;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelNode.Facing;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.gtceu.calcboard.client.ClientGuiLayout.Bounds.*;
import java.util.*;
import static com.gtceu.calcboard.core.CoreModelNode.*;
public final class ClientGuiLayout {
    private static final int JUNCTION_SIZE = 32;
    private ClientGuiLayout() {}

    /** countTextW and titleW are the pixel widths of the count and the card's title; they only place the count box and the name button. */
    public static Bounds compute(CoreModelNode node, int countTextW, int titleW, Toggle targetBatchEditing) {
        if (node.isJunction()) { return computeJunctionLayout(node, targetBatchEditing); }
        return computeStandardLayout(node, countTextW, titleW);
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
        b.autoHeight = size;
        b.cardHeight = size;
        return b;
    }

    private static Bounds computeJunctionLayout(CoreModelNode node, Toggle targetBatchEditing) {
        int x = (int) node.posX;
        int y = (int) node.posY;
        Facing facing = node.facing;
        if (node.isSupplyTile()) { return supplyTile(node, x, y, targetBatchEditing); }
        Bounds b = smallSquare(x, y, JUNCTION_SIZE);
        if (node.hasTargetBatch() || targetBatchEditing == Toggle.ON) { b.targetBatchBadgeBounds = new RectBounds(x - 16, y + 18, 64, 28); }
        b.inputPorts = sidePort(Side.INPUT, x, y, facing == Facing.FLIPPED ? Toggle.ON : Toggle.OFF);
        b.outputPorts = sidePort(Side.OUTPUT, x, y, facing == Facing.NORMAL ? Toggle.ON : Toggle.OFF);
        if (node.isLinkedJunction()) { b.linkedBadgeBounds = new RectBounds(x - 12, y - 13, 56, 12); }
        return b;
    }

    /**
     * A source or sink junction as one slot tile: only its one slot, on the card's outer edge level with the middle. A source's wire leaves
     * on the right and a sink's comes in on the left (swapped when flipped); a wire on the other slot, from an old board, meets the edge there.
     */
    private static Bounds supplyTile(CoreModelNode node, int x, int y, Toggle targetBatchEditing) {
        int w = node.getCardWidth(), h = node.getDisplayHeight();
        Bounds b = new Bounds();
        b.cardBounds = new RectBounds(x, y, w, h);
        b.headerBounds = b.cardBounds;
        b.autoHeight = h;
        b.cardHeight = h;
        if (node.hasTargetBatch() || targetBatchEditing == Toggle.ON) { b.targetBatchBadgeBounds = new RectBounds(x + w / 2 - 32, y + h + 1, 64, 12); }
        Side side = node.getSupplyMode().getTile();
        int edge = (side == Side.OUTPUT) == (node.facing == Facing.NORMAL) ? x + w : x;
        RectBounds box = new RectBounds(edge - 7, y, 14, h);
        var port = List.of(new PortBounds(0, side, box, box, edge, y + h / 2f));
        if (side == Side.INPUT) { b.inputPorts = port; }
        else { b.outputPorts = port; }
        return b;
    }

    /** Tiles sit this far in from the card's edge. */
    static final int TILE_INSET = 4;
    /** The count is drawn this much larger than normal text, or COUNT_SCALE_NARROW when that does not fit between the tiles with its - and + buttons. */
    static final float COUNT_SCALE = 2.0f, COUNT_SCALE_NARROW = 1.5f;
    /** Whether the head row shows a tier label. */
    static boolean showsTier(CoreModelNode node) { return node.getTargetTier() != null && !node.isModule() && node.getEnergyType() != CoreModelTypes.Energy.NONE; }

    /**
     * A machine card like GTNH Planner's: a head row (menu button, machine name, tier), input tiles down the left edge and outputs down the right
     * (swapped when flipped), the power tile last on the input side, and the machine with its count in the middle.
     */
    private static Bounds computeStandardLayout(CoreModelNode node, int countTextW, int titleW) {
        int x = (int) node.posX, y = (int) node.posY, cardW = node.getCardWidth();
        Bounds b = new Bounds();
        b.autoHeight = node.getAutoCardHeight();
        b.cardHeight = node.getDisplayHeight();
        int h = b.cardHeight, foot = node.hasReasonBar() ? 11 : 0, top = y + CARD_HEAD;
        b.cardBounds = new RectBounds(x, y, cardW, h);
        b.headerBounds = new RectBounds(x, y, cardW, CARD_HEAD - 2);
        b.menuBtnBounds = new RectBounds(x + 3, y + 3, 13, 12);
        if (!node.isModule()) { b.nameBtnBounds = new RectBounds(x + 18, y + 2, Math.min(titleW + 14, cardW - 22 - (showsTier(node) ? ClientGui.TierLabel.width(node.getTargetTier()) + 4 : 0)), 15); }
        b.reasonBarBounds = new RectBounds(x, y + h - foot, cardW, foot);
        Toggle inputsRight = node.facing == Facing.FLIPPED ? Toggle.ON : Toggle.OFF;
        int steam = node.powerSlot();
        var visInputs = node.getVisibleInputIndices().stream().filter(i -> i != steam).toList();
        var visOutputs = node.getVisibleOutputIndices();
        b.inputPorts = tiles(visInputs, Side.INPUT, inputsRight, x, cardW, top);
        if (node.hasPowerTile()) {
            b.powerTileBounds = tileAt(inputsRight, x, cardW, top + visInputs.size() * TILE_PITCH);
            // The steam a steam machine or a generator burns is its power tile.
            if (node.getVisibleInputIndices().contains(steam)) { b.inputPorts.add(port(steam, Side.INPUT, inputsRight, x, cardW, b.powerTileBounds)); }
        }
        b.outputPorts = tiles(visOutputs, Side.OUTPUT, inputsRight.other(), x, cardW, top);
        int mid = x + cardW / 2, iconY = top + Math.max(0, (h - CARD_HEAD - foot - 54) / 2);
        if (!node.isModule() && node.getMachineIcon() != null) { b.machineIconBounds = new RectBounds(mid - 16, iconY, 32, 32); }
        b.countScale = (countTextW + 6) * COUNT_SCALE + 32 <= cardW - 2 * (TILE_INSET + TILE_W) - 4 ? COUNT_SCALE : COUNT_SCALE_NARROW;
        int countBoxW = (int) ((countTextW + 6) * b.countScale) + 6, countBoxX = mid - countBoxW / 2, countY = iconY + 34;
        b.countBoxBounds = new RectBounds(countBoxX, countY, countBoxW, 18);
        b.countMinusBtnBounds = new RectBounds(countBoxX - 13, countY + 3, 12, 12);
        b.countPlusBtnBounds = new RectBounds(countBoxX + countBoxW + 1, countY + 3, 12, 12);
        if (node.getCircuitNumber() >= 0) { b.circuitIconBounds = new RectBounds(mid + 24, top + 1, 16, 16); }
        b.resizeHandleBounds = new RectBounds(x + cardW - 8, y + h - 8, 8, 8);
        if (node.portVisibility.getTotalHiddenCount() > 0) { b.hiddenPortsBadgeBounds = new RectBounds(x + TILE_INSET, top + Math.max(visInputs.size() + (node.hasPowerTile() ? 1 : 0), visOutputs.size()) * TILE_PITCH, 18, 10); }
        return b;
    }

    /** A tile on the card's left or right edge. */
    private static RectBounds tileAt(Toggle onRight, int x, int cardW, int tileY) { return new RectBounds(onRight == Toggle.ON ? x + cardW - TILE_INSET - TILE_W : x + TILE_INSET, tileY, TILE_W, TILE_H); }
    /** The slot on a tile. The wire meets the card edge level with the tile's middle, and the hit box reaches over the edge to the wire's dot. */
    private static PortBounds port(int index, Side side, Toggle onRight, int x, int cardW, RectBounds tile) { return new PortBounds(index, side, new RectBounds(onRight == Toggle.ON ? tile.x() : x - 6, tile.y(), TILE_W + TILE_INSET + 6, TILE_H), tile, onRight == Toggle.ON ? x + cardW : x, tile.y() + TILE_H / 2f); }

    private static List<PortBounds> tiles(List<Integer> visible, Side side, Toggle onRight, int x, int cardW, int top) {
        var ports = new ArrayList<PortBounds>(visible.size() + 1);
        for (int r = 0; r < visible.size(); r++) ports.add(port(visible.get(r), side, onRight, x, cardW, tileAt(onRight, x, cardW, top + r * TILE_PITCH)));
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
        public RectBounds cardBounds = RectBounds.EMPTY, headerBounds = RectBounds.EMPTY, menuBtnBounds = RectBounds.EMPTY, nameBtnBounds = RectBounds.EMPTY, machineIconBounds = RectBounds.EMPTY, countMinusBtnBounds = RectBounds.EMPTY, countBoxBounds = RectBounds.EMPTY, countPlusBtnBounds = RectBounds.EMPTY, resizeHandleBounds = RectBounds.EMPTY, circuitIconBounds = RectBounds.EMPTY, linkedBadgeBounds = RectBounds.EMPTY, hiddenPortsBadgeBounds = RectBounds.EMPTY, powerTileBounds = RectBounds.EMPTY, reasonBarBounds = RectBounds.EMPTY, targetBatchBadgeBounds = RectBounds.EMPTY;
        public int autoHeight, cardHeight;
        public float countScale = COUNT_SCALE;
        private List<PortBounds> inputPorts = List.of(), outputPorts = List.of();
        private Bounds() {}

        private static PortBounds hovered(List<PortBounds> ports, double mouseX, double mouseY) {
            for (PortBounds port : ports) { if (port.hitBox().contains(mouseX, mouseY)) return port; }
            return null;
        }

        public boolean isPointInside(double mouseX, double mouseY) { return cardBounds.contains(mouseX, mouseY) || hovered(inputPorts, mouseX, mouseY) != null || hovered(outputPorts, mouseX, mouseY) != null || linkedBadgeBounds.contains(mouseX, mouseY) || targetBatchBadgeBounds.contains(mouseX, mouseY); }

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

        /** A plain part of the card, where a press picks it up to drag: not a slot, button, count or badge. */
        public boolean isGrabArea(double mouseX, double mouseY) {
            for (RectBounds r : new RectBounds[]{menuBtnBounds, nameBtnBounds, machineIconBounds, countBoxBounds, countMinusBtnBounds, countPlusBtnBounds, circuitIconBounds, hiddenPortsBadgeBounds, targetBatchBadgeBounds}) { if (r.contains(mouseX, mouseY)) return false; }
            return cardBounds.contains(mouseX, mouseY) && hovered(inputPorts, mouseX, mouseY) == null && hovered(outputPorts, mouseX, mouseY) == null;
        }

        /** A plain part of the head row: double-click renames. */
        public boolean isHeaderHovered(double mouseX, double mouseY) { return headerBounds.contains(mouseX, mouseY) && isGrabArea(mouseX, mouseY); }
    }
}
