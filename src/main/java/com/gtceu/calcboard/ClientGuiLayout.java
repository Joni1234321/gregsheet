package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientGuiLayout.Bounds.PortBounds;
import com.gtceu.calcboard.ClientGuiLayout.Bounds.RectBounds;
import com.gtceu.calcboard.ClientGuiLayout.SubCardBounds.SubCardPortBounds;
import java.util.ArrayList;
import java.util.List;

public final class ClientGuiLayout {

    private static final int REROUTE_SIZE = 32;

    private ClientGuiLayout() {}

    public static Bounds compute(CoreModelNode node, int fontCountBoxW, boolean targetBatchEditing) {
        if (node.isReroute()) {
            return computeRerouteLayout(node, targetBatchEditing);
        }
        if (node.isBoundaryPin()) {
            return computeBoundaryPinLayout((CoreModelPorts.BoundaryPin) node);
        }
        return computeStandardLayout(node, fontCountBoxW);
    }

    /** The single pin on the left or right edge of a 32x32 reroute or boundary pin. */
    private static List<PortBounds> sidePort(boolean input, int x, int y, boolean onRight) {
        RectBounds box = new RectBounds(onRight ? x + 22 : x - 4, y + 6, 14, 20);
        return List.of(new PortBounds(0, input, box, box, onRight ? x + 32 : x, y + 16));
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

    private static Bounds computeBoundaryPinLayout(CoreModelPorts.BoundaryPin pin) {
        int x = (int) pin.getPosX();
        int y = (int) pin.getPosY();
        Bounds b = smallSquare(x, y, 32);
        boolean portOnRight;
        if (pin.getDirection() == CoreModelPorts.BoundaryPin.PinDirection.INPUT) {
            portOnRight = !pin.isFlipped();
            b.outputPorts = sidePort(false, x, y, portOnRight);
        } else {
            portOnRight = pin.isFlipped();
            b.inputPorts = sidePort(true, x, y, portOnRight);
        }
        b.closeBtnBounds = new RectBounds(portOnRight ? x + 2 : x + 21, y + 2, 9, 9);
        return b;
    }

    private static Bounds computeRerouteLayout(CoreModelNode node, boolean targetBatchEditing) {
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        boolean isFlipped = node.isFlipped();
        Bounds b = smallSquare(x, y, REROUTE_SIZE);
        if (node.hasTargetBatch() || targetBatchEditing) {
            b.targetBatchBadgeBounds = new RectBounds(x - 16, y + 18, 64, 28);
        }
        b.inputPorts = sidePort(true, x, y, isFlipped);
        b.outputPorts = sidePort(false, x, y, !isFlipped);
        if (node.isLinkedJunction()) {
            b.linkedBadgeBounds = new RectBounds(x - 12, y - 13, 56, 12);
        }
        return b;
    }

    /** Height of the name strip at the top of a machine card. Slot rows start right below it. */
    public static final int STRIP_HEIGHT = 18;
    public static final int ROW_HEIGHT = 18;
    /** The count is drawn this much larger than normal text. */
    public static final float COUNT_SCALE = 1.5f;

    /**
     * The compact machine card: a name strip, input slots down the left edge and outputs down the right
     * (swapped when flipped), and the machine with its count in the middle. Small buttons show on hover.
     */
    private static Bounds computeStandardLayout(CoreModelNode node, int fontCountBoxW) {
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        int cardW = node.getCardWidth();
        Bounds b = new Bounds();
        b.autoHeight = node.getAutoCardHeight();
        b.cardHeight = node.getDisplayHeight();
        int h = b.cardHeight;

        b.headerBounds = new RectBounds(x, y, cardW, STRIP_HEIGHT - 2);
        RectBounds switchOrExpand = new RectBounds(x + cardW - 53, y + 2, 12, 12);
        if (node.isModule()) {
            b.expandBtnBounds = switchOrExpand;
        } else {
            b.switchBtnBounds = switchOrExpand;
        }
        b.flipBtnBounds = new RectBounds(x + cardW - 40, y + 2, 12, 12);
        b.targetBtnBounds = new RectBounds(x + cardW - 27, y + 2, 12, 12);
        b.closeBtnBounds = new RectBounds(x + cardW - 14, y + 2, 12, 12);

        int iconY = y + STRIP_HEIGHT + Math.max(1, (h - STRIP_HEIGHT - 4 - 46) / 2);
        if (!node.isModule() && node.getMachineIcon() != null) {
            b.machineIconBounds = new RectBounds(x + (cardW - 32) / 2, iconY, 32, 32);
        }
        int countBoxW = (int) ((fontCountBoxW + 6) * COUNT_SCALE) + 6;
        int countBoxX = x + (cardW - countBoxW) / 2;
        int countY = iconY + 34;
        b.countBoxBounds = new RectBounds(countBoxX, countY, countBoxW, 14);
        b.countMinusBtnBounds = new RectBounds(countBoxX - 13, countY + 1, 12, 12);
        b.countPlusBtnBounds = new RectBounds(countBoxX + countBoxW + 1, countY + 1, 12, 12);
        if (node.getCircuitNumber() >= 0) {
            b.circuitIconBounds = new RectBounds(x + cardW - 38, y + STRIP_HEIGHT + 1, 16, 16);
        }

        b.separatorY = y + STRIP_HEIGHT - 2;
        b.contentStartY = y + STRIP_HEIGHT;
        List<Integer> visInputs = node.getVisibleInputIndices();
        List<Integer> visOutputs = node.getVisibleOutputIndices();
        b.inputPorts = cardPorts(visInputs, true, node.isFlipped(), x, cardW, b.contentStartY);
        b.outputPorts = cardPorts(visOutputs, false, !node.isFlipped(), x, cardW, b.contentStartY);

        b.cardBounds = new RectBounds(x, y, cardW, h);
        b.resizeHandleBounds = new RectBounds(x + cardW - 8, y + h - 8, 8, 8);
        if (node.getTotalHiddenCount() > 0) {
            int rows = Math.max(visInputs.size(), visOutputs.size());
            b.hiddenPortsBadgeBounds = new RectBounds(x + 3, b.contentStartY + rows * ROW_HEIGHT + 1, 18, 10);
        }
        return b;
    }

    /** One 16px slot per row on one edge. The wire meets the card edge, level with the slot. */
    private static List<PortBounds> cardPorts(List<Integer> visible, boolean input, boolean onRight, int x, int cardW, int startY) {
        int slotX = onRight ? x + cardW - 19 : x + 3;
        int hitX = onRight ? x + cardW - 20 : x - 6;
        float anchorX = onRight ? x + cardW : x;
        List<PortBounds> ports = new ArrayList<>(visible.size());
        for (int r = 0; r < visible.size(); r++) {
            int rowY = startY + r * ROW_HEIGHT;
            ports.add(new PortBounds(visible.get(r), input, new RectBounds(hitX, rowY - 1, 26, 18),
                    new RectBounds(slotX - 1, rowY - 1, 18, 18), anchorX, rowY + 8));
        }
        return ports;
    }

    public static class Bounds {

        public record RectBounds(int x, int y, int width, int height) {
            public static final RectBounds EMPTY = new RectBounds(0, 0, 0, 0);

            public boolean contains(double px, double py) {
                return !isEmpty() && px >= x && px <= x + width && py >= y && py <= y + height;
            }

            public boolean isEmpty() {
                return width <= 0 || height <= 0;
            }
        }

        public record PortBounds(
                int portIndex,
                boolean isInput,
                RectBounds hitBox,
                RectBounds slotBounds,
                float anchorX,
                float anchorY
        ) {}

        private RectBounds cardBounds = RectBounds.EMPTY, headerBounds = RectBounds.EMPTY,
                machineIconBounds = RectBounds.EMPTY, countMinusBtnBounds = RectBounds.EMPTY,
                countBoxBounds = RectBounds.EMPTY, countPlusBtnBounds = RectBounds.EMPTY,
                switchBtnBounds = RectBounds.EMPTY, expandBtnBounds = RectBounds.EMPTY,
                flipBtnBounds = RectBounds.EMPTY, targetBtnBounds = RectBounds.EMPTY,
                closeBtnBounds = RectBounds.EMPTY, resizeHandleBounds = RectBounds.EMPTY,
                circuitIconBounds = RectBounds.EMPTY, linkedBadgeBounds = RectBounds.EMPTY,
                hiddenPortsBadgeBounds = RectBounds.EMPTY, targetBatchBadgeBounds = RectBounds.EMPTY;
        private int separatorY, contentStartY, autoHeight, cardHeight;
        private List<PortBounds> inputPorts = List.of(), outputPorts = List.of();

        private Bounds() {}

        public RectBounds getCountMinusBtnBounds() { return countMinusBtnBounds; }
        public RectBounds getCountBoxBounds() { return countBoxBounds; }
        public RectBounds getCountPlusBtnBounds() { return countPlusBtnBounds; }
        public RectBounds getCircuitIconBounds() { return circuitIconBounds; }
        public RectBounds getHiddenPortsBadgeBounds() { return hiddenPortsBadgeBounds; }
        public RectBounds getSwitchBtnBounds() { return switchBtnBounds; }
        public RectBounds getExpandBtnBounds() { return expandBtnBounds; }
        public RectBounds getFlipBtnBounds() { return flipBtnBounds; }
        public RectBounds getTargetBtnBounds() { return targetBtnBounds; }
        public RectBounds getCloseBtnBounds() { return closeBtnBounds; }
        public int getSeparatorY() { return separatorY; }
        public int getContentStartY() { return contentStartY; }
        public int getAutoHeight() { return autoHeight; }
        public int getCardHeight() { return cardHeight; }

        private static PortBounds hovered(List<PortBounds> ports, double mouseX, double mouseY) {
            for (PortBounds port : ports) {
                if (port.hitBox().contains(mouseX, mouseY)) return port;
            }
            return null;
        }

        public boolean isPointInside(double mouseX, double mouseY) {
            return cardBounds.contains(mouseX, mouseY)
                    || hovered(inputPorts, mouseX, mouseY) != null
                    || hovered(outputPorts, mouseX, mouseY) != null
                    || linkedBadgeBounds.contains(mouseX, mouseY)
                    || targetBatchBadgeBounds.contains(mouseX, mouseY);
        }

        public int getHoveredInputPortIndex(double mouseX, double mouseY) {
            PortBounds port = hovered(inputPorts, mouseX, mouseY);
            return port != null ? port.portIndex() : -1;
        }

        public int getHoveredOutputPortIndex(double mouseX, double mouseY) {
            PortBounds port = hovered(outputPorts, mouseX, mouseY);
            return port != null ? port.portIndex() : -1;
        }

        public PortBounds findPort(boolean isInput, int index) {
            for (PortBounds port : isInput ? inputPorts : outputPorts) {
                if (port.portIndex() == index) return port;
            }
            return null;
        }

        public double[] getPortBounds(boolean isInput, int index) {
            PortBounds port = findPort(isInput, index);
            if (port == null) return null;
            RectBounds sb = port.slotBounds();
            return new double[]{sb.x(), sb.y(), sb.x() + sb.width(), sb.y() + sb.height()};
        }

        public boolean isHeaderHovered(double mouseX, double mouseY) {
            return !machineIconBounds.contains(mouseX, mouseY)
                    && !targetBatchBadgeBounds.contains(mouseX, mouseY)
                    && hovered(inputPorts, mouseX, mouseY) == null
                    && hovered(outputPorts, mouseX, mouseY) == null
                    && !closeBtnBounds.contains(mouseX, mouseY)
                    && headerBounds.contains(mouseX, mouseY);
        }

        public boolean isMachineIconHovered(double mouseX, double mouseY) { return machineIconBounds.contains(mouseX, mouseY); }
        public boolean isSwitchButtonHovered(double mouseX, double mouseY) { return switchBtnBounds.contains(mouseX, mouseY); }
        public boolean isExpandButtonHovered(double mouseX, double mouseY) { return expandBtnBounds.contains(mouseX, mouseY); }
        public boolean isFlipButtonHovered(double mouseX, double mouseY) { return flipBtnBounds.contains(mouseX, mouseY); }
        public boolean isTargetButtonHovered(double mouseX, double mouseY) { return targetBtnBounds.contains(mouseX, mouseY); }
        public boolean isCloseButtonHovered(double mouseX, double mouseY) { return closeBtnBounds.contains(mouseX, mouseY); }
        public boolean isResizeHandleHovered(double mouseX, double mouseY) { return resizeHandleBounds.contains(mouseX, mouseY); }
        public boolean isHiddenPortsBadgeHovered(double mouseX, double mouseY) { return hiddenPortsBadgeBounds.contains(mouseX, mouseY); }
        public boolean isTargetBatchBadgeHovered(double mouseX, double mouseY) { return targetBatchBadgeBounds.contains(mouseX, mouseY); }
        public boolean isLinkedBadgeHovered(double mouseX, double mouseY) { return linkedBadgeBounds.contains(mouseX, mouseY); }
    }

    /** Bounds of a machine card shown inside a shared machine frame. */
    public record SubCardBounds(
            RectBounds cardBounds,
            RectBounds headerBounds,
            RectBounds nameBounds,
            RectBounds deleteBtnBounds,
            RectBounds plusBtnBounds,
            RectBounds dutyTextBounds,
            RectBounds minusBtnBounds,
            List<SubCardPortBounds> inputPorts,
            List<SubCardPortBounds> outputPorts,
            RectBounds centerArrowBounds
    ) {

        public record SubCardPortBounds(
                int portIndex,
                boolean isInput,
                RectBounds pinHitBox,
                RectBounds slotHitBox,
                RectBounds totalHitBox,
                float anchorX,
                float anchorY
        ) {
            public boolean isHovered(double x, double y) {
                return totalHitBox.contains(x, y);
            }
        }

        public SubCardPortBounds findHoveredPort(double x, double y) {
            for (SubCardPortBounds port : inputPorts) {
                if (port.isHovered(x, y)) return port;
            }
            for (SubCardPortBounds port : outputPorts) {
                if (port.isHovered(x, y)) return port;
            }
            return null;
        }

        public SubCardPortBounds findPort(boolean isInput, int index) {
            for (SubCardPortBounds p : isInput ? inputPorts : outputPorts) {
                if (p.portIndex() == index) return p;
            }
            return null;
        }
    }

    public static final class SubCard {

        private static final int HEADER_HEIGHT = 18;
        private static final int PORT_ROW_HEIGHT = 16;
        private static final int BTN_SIZE = 12;

        private SubCard() {}

        public static SubCardBounds compute(CoreModelBox frame, CoreModelNode subNode) {
            int cardX = (int) subNode.getPosX();
            int cardY = (int) subNode.getPosY();
            int cardW = subNode.getCardWidth() > 0
                    ? subNode.getCardWidth()
                    : (int) Math.max(200.0, (frame != null ? frame.getWidth() - 12.0 : 200.0));
            int cardH = subNode.getCardHeight() > 0 ? subNode.getCardHeight() : 56;

            int curX = cardX + cardW - 16;
            RectBounds deleteBtnBounds = new RectBounds(curX, cardY + 2, BTN_SIZE, BTN_SIZE);
            curX -= 14;
            RectBounds plusBtnBounds = new RectBounds(curX, cardY + 2, BTN_SIZE, BTN_SIZE);
            int dutyW = 42;
            curX -= dutyW + 4;
            RectBounds dutyTextBounds = new RectBounds(curX + 2, cardY + 4, dutyW, 10);
            curX -= 14;
            RectBounds minusBtnBounds = new RectBounds(curX, cardY + 2, BTN_SIZE, BTN_SIZE);
            RectBounds nameBounds = new RectBounds(cardX + 6, cardY + 4, Math.max(20, curX - cardX - 10), 10);

            boolean flipped = frame != null && frame.isFlipped();
            int inCount = subNode.getInputs().size();
            int outCount = subNode.getOutputs().size();
            int maxPorts = Math.max(inCount, outCount);
            int midY = cardY + HEADER_HEIGHT + (maxPorts > 0 ? (maxPorts * PORT_ROW_HEIGHT) / 2 - 4 : 0);

            return new SubCardBounds(
                    new RectBounds(cardX, cardY, cardW, cardH),
                    new RectBounds(cardX, cardY, cardW, HEADER_HEIGHT),
                    nameBounds,
                    deleteBtnBounds,
                    plusBtnBounds,
                    dutyTextBounds,
                    minusBtnBounds,
                    subPorts(inCount, true, cardX, cardY, cardW, flipped),
                    subPorts(outCount, false, cardX, cardY, cardW, !flipped),
                    new RectBounds(cardX + cardW / 2 - 6, midY, 12, 10)
            );
        }

        private static List<SubCardPortBounds> subPorts(int count, boolean isInput, int cardX, int cardY, int cardW, boolean onRight) {
            List<SubCardPortBounds> ports = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int portY = cardY + HEADER_HEIGHT + i * PORT_ROW_HEIGHT;
                if (onRight) {
                    ports.add(new SubCardPortBounds(i, isInput,
                            new RectBounds(cardX + cardW - 10, portY + 4, 8, 8),
                            new RectBounds(cardX + cardW - 24, portY, 16, 16),
                            new RectBounds(cardX + cardW - 28, portY, 26, 16),
                            cardX + cardW - 6, portY + 8));
                } else {
                    ports.add(new SubCardPortBounds(i, isInput,
                            new RectBounds(cardX + 2, portY + 4, 8, 8),
                            new RectBounds(cardX + 12, portY, 16, 16),
                            new RectBounds(cardX + 2, portY, 28, 16),
                            cardX + 6, portY + 8));
                }
            }
            return ports;
        }
    }
}
