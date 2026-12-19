package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientGuiLayout.Bounds.PortBounds;
import com.gtceu.calcboard.ClientGuiLayout.Bounds.RectBounds;
import com.gtceu.calcboard.ClientGuiLayout.SubCardBounds.SubCardPortBounds;
import java.util.ArrayList;
import java.util.List;

public final class ClientGuiLayout {

    private static final int HEADER_HEIGHT = 20;
    private static final int REROUTE_SIZE = 32;

    private ClientGuiLayout() {}

    public static Bounds compute(ApiModelNode node, boolean isSlimMode, int fontCountBoxW, boolean targetBatchEditing) {
        if (node.isReroute()) {
            return computeRerouteLayout(node, targetBatchEditing);
        }
        if (node.isBoundaryPin()) {
            return computeBoundaryPinLayout((ApiModelPorts.BoundaryPin) node);
        }
        return computeStandardLayout(node, isSlimMode, fontCountBoxW);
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

    private static Bounds computeBoundaryPinLayout(ApiModelPorts.BoundaryPin pin) {
        int x = (int) pin.getPosX();
        int y = (int) pin.getPosY();
        Bounds b = smallSquare(x, y, 32);
        boolean portOnRight;
        if (pin.getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT) {
            portOnRight = !pin.isFlipped();
            b.outputPorts = sidePort(false, x, y, portOnRight);
        } else {
            portOnRight = pin.isFlipped();
            b.inputPorts = sidePort(true, x, y, portOnRight);
        }
        b.closeBtnBounds = new RectBounds(portOnRight ? x + 2 : x + 21, y + 2, 9, 9);
        return b;
    }

    private static Bounds computeRerouteLayout(ApiModelNode node, boolean targetBatchEditing) {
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

    private static Bounds computeStandardLayout(ApiModelNode node, boolean isSlimMode, int fontCountBoxW) {
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        int cardW = node.getCardWidth();
        boolean isModule = node.isModule();
        Bounds b = new Bounds();

        b.headerBounds = new RectBounds(x, y, cardW - 74, HEADER_HEIGHT);
        if (!isModule && node.getMachineIcon() != null) {
            b.machineIconBounds = new RectBounds(x + 2, y + 2, 18, 16);
        }
        RectBounds switchOrExpand = new RectBounds(x + cardW - 72, y + 2, 16, 16);
        if (isModule) {
            b.expandBtnBounds = switchOrExpand;
        } else {
            b.switchBtnBounds = switchOrExpand;
        }
        b.flipBtnBounds = new RectBounds(x + cardW - 54, y + 2, 16, 16);
        b.targetBtnBounds = new RectBounds(x + cardW - 36, y + 2, 18, 16);
        b.closeBtnBounds = new RectBounds(x + cardW - 18, y + 2, 16, 16);

        int ctrlY = y + HEADER_HEIGHT + 6;
        b.countMinusBtnBounds = new RectBounds(x + 36, ctrlY, 14, 14);
        int countBoxW = Math.max(28, fontCountBoxW + 6);
        int countBoxX = x + 52;
        b.countBoxBounds = new RectBounds(countBoxX, ctrlY, countBoxW, 14);
        int afterCountX = countBoxX + countBoxW + 2;
        b.countPlusBtnBounds = new RectBounds(afterCountX, ctrlY, 14, 14);
        b.countHalfBtnBounds = new RectBounds(afterCountX + 16, ctrlY, 16, 14);
        b.countDoubleBtnBounds = new RectBounds(afterCountX + 34, ctrlY, 16, 14);

        if (isModule) {
            b.moduleBadgeBounds = new RectBounds(x + cardW - 70, ctrlY, 64, 16);
        }
        int addons = node.getAddons().size();
        if (!isModule && !isSlimMode && addons > 0) {
            int trayW = Math.min(addons, 3) * 16 + (addons > 3 ? 16 : 0);
            b.addonTrayBounds = new RectBounds(x + cardW - 6 - trayW, ctrlY - 2, trayW, 18);
        }

        if (node.getCircuitNumber() >= 0) {
            int circuitX = afterCountX + 54;
            int rightLimit = !b.addonTrayBounds.isEmpty() ? b.addonTrayBounds.x()
                    : !b.moduleBadgeBounds.isEmpty() ? b.moduleBadgeBounds.x() : x + cardW - 6;
            if (circuitX + 16 <= rightLimit) {
                b.circuitIconBounds = new RectBounds(circuitX, ctrlY - 1, 16, 16);
            }
        }

        b.hasRow2Controls = !isSlimMode && !isModule;
        int row2Y = ctrlY + 18;
        if (b.hasRow2Controls) {
            if (node.getEnergyType() == ApiModelTypes.Energy.NONE) {
                b.tierBtnBounds = new RectBounds(x + 6, row2Y, cardW - 12, 14);
            } else {
                b.tierBtnBounds = new RectBounds(x + 6, row2Y, 34, 14);
                int cfgX = x + 6 + 34 + 4 + 74 + 4;
                b.configBtnBounds = new RectBounds(cfgX, row2Y, Math.max(30, (x + cardW - 6) - cfgX), 14);
            }
        }

        b.separatorY = isSlimMode ? ctrlY + 16 : (isModule ? ctrlY + 18 : row2Y + 18) + 14;
        b.contentStartY = b.separatorY + 4;

        List<Integer> visInputs = node.getVisibleInputIndices();
        List<Integer> visOutputs = node.getVisibleOutputIndices();
        boolean isFlipped = node.isFlipped();
        boolean hasBoth = !node.getInputs().isEmpty() && !node.getOutputs().isEmpty();
        b.inputPorts = cardPorts(visInputs, true, isFlipped, x, cardW, b.contentStartY, hasBoth);
        b.outputPorts = cardPorts(visOutputs, false, !isFlipped, x, cardW, b.contentStartY, hasBoth);

        int maxRows = Math.max(visInputs.size(), visOutputs.size());
        boolean hasHidden = node.getTotalHiddenCount() > 0;
        int contentEndY = b.contentStartY + Math.max(1, maxRows) * 18 + 8 + (hasHidden ? 14 : 0);
        b.autoHeight = contentEndY - y;
        b.cardHeight = Math.max(b.autoHeight, node.getCardHeight());

        b.cardBounds = new RectBounds(x, y, cardW, b.cardHeight);
        b.resizeHandleBounds = new RectBounds(x + cardW - 12, y + b.cardHeight - 12, 12, 12);
        if (hasHidden) {
            b.hiddenPortsBadgeBounds = new RectBounds(x + cardW - 120, y + b.cardHeight - 16, 116, 16);
        }
        return b;
    }

    private static List<PortBounds> cardPorts(List<Integer> visible, boolean input, boolean onRight,
                                              int x, int cardW, int startY, boolean hasBoth) {
        int slotW = hasBoth ? cardW / 2 - 4 : cardW - 4;
        int slotX = onRight && hasBoth ? x + cardW / 2 + 2 : x + 2;
        int hitX = onRight ? x + cardW - 40 : x;
        float anchorX = x + (onRight ? cardW - 6 : 6);
        List<PortBounds> ports = new ArrayList<>(visible.size());
        for (int r = 0; r < visible.size(); r++) {
            int rowY = startY + r * 18;
            ports.add(new PortBounds(visible.get(r), input, new RectBounds(hitX, rowY - 3, 44, 22),
                    new RectBounds(slotX, rowY - 2, slotW, 18), anchorX, rowY + 8));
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
                countHalfBtnBounds = RectBounds.EMPTY, countDoubleBtnBounds = RectBounds.EMPTY,
                switchBtnBounds = RectBounds.EMPTY, expandBtnBounds = RectBounds.EMPTY,
                flipBtnBounds = RectBounds.EMPTY, targetBtnBounds = RectBounds.EMPTY,
                closeBtnBounds = RectBounds.EMPTY, resizeHandleBounds = RectBounds.EMPTY,
                tierBtnBounds = RectBounds.EMPTY, configBtnBounds = RectBounds.EMPTY,
                addonTrayBounds = RectBounds.EMPTY, moduleBadgeBounds = RectBounds.EMPTY,
                circuitIconBounds = RectBounds.EMPTY, linkedBadgeBounds = RectBounds.EMPTY,
                hiddenPortsBadgeBounds = RectBounds.EMPTY, targetBatchBadgeBounds = RectBounds.EMPTY;
        private boolean hasRow2Controls;
        private int separatorY, contentStartY, autoHeight, cardHeight;
        private List<PortBounds> inputPorts = List.of(), outputPorts = List.of();

        private Bounds() {}

        public RectBounds getCountMinusBtnBounds() { return countMinusBtnBounds; }
        public RectBounds getCountBoxBounds() { return countBoxBounds; }
        public RectBounds getCountPlusBtnBounds() { return countPlusBtnBounds; }
        public RectBounds getCountHalfBtnBounds() { return countHalfBtnBounds; }
        public RectBounds getCountDoubleBtnBounds() { return countDoubleBtnBounds; }
        public RectBounds getCircuitIconBounds() { return circuitIconBounds; }
        public boolean hasRow2Controls() { return hasRow2Controls; }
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
        public boolean isTierButtonHovered(double mouseX, double mouseY) { return hasRow2Controls && tierBtnBounds.contains(mouseX, mouseY); }
        public boolean isMachineConfigButtonHovered(double mouseX, double mouseY) { return hasRow2Controls && configBtnBounds.contains(mouseX, mouseY); }
        public boolean isAddonTrayHovered(double mouseX, double mouseY) { return addonTrayBounds.contains(mouseX, mouseY); }
        public boolean isModuleBadgeHovered(double mouseX, double mouseY) { return moduleBadgeBounds.contains(mouseX, mouseY); }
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

        public static SubCardBounds compute(ApiModelBox frame, ApiModelNode subNode) {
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
