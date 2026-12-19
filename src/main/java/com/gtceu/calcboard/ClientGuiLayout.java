package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientGuiLayout.Bounds.PortBounds;
import com.gtceu.calcboard.ClientGuiLayout.Bounds.RectBounds;
import com.gtceu.calcboard.ClientGuiLayout.SubCardBounds.SubCardPortBounds;
import java.util.ArrayList;
import java.util.Collections;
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

    private static Bounds computeBoundaryPinLayout(ApiModelPorts.BoundaryPin pin) {
        int x = (int) pin.getPosX();
        int y = (int) pin.getPosY();
        int size = 32;
        boolean isFlipped = pin.isFlipped();

        RectBounds cardBounds = new RectBounds(x, y, size, size);
        RectBounds headerBounds = cardBounds;

        List<PortBounds> inputPorts = new ArrayList<>(1);
        List<PortBounds> outputPorts = new ArrayList<>(1);

        RectBounds closeBtnBounds;
        if (pin.getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT) {
            int outMinX = isFlipped ? (x - 4) : (x + 22);
            RectBounds outHitBox = new RectBounds(outMinX, y + 6, 14, 20);
            RectBounds outSlotBounds = new RectBounds(outMinX, y + 6, 14, 20);
            float outAnchorX = (float) (isFlipped ? x : (x + 32));
            float outAnchorY = (float) (y + 16);
            outputPorts.add(new PortBounds(0, false, outHitBox, outSlotBounds, outAnchorX, outAnchorY));

            int closeX = isFlipped ? (x + 21) : (x + 2);
            closeBtnBounds = new RectBounds(closeX, y + 2, 9, 9);
        } else {
            int inMinX = isFlipped ? (x + 22) : (x - 4);
            RectBounds inHitBox = new RectBounds(inMinX, y + 6, 14, 20);
            RectBounds inSlotBounds = new RectBounds(inMinX, y + 6, 14, 20);
            float inAnchorX = (float) (isFlipped ? (x + 32) : x);
            float inAnchorY = (float) (y + 16);
            inputPorts.add(new PortBounds(0, true, inHitBox, inSlotBounds, inAnchorX, inAnchorY));

            int closeX = isFlipped ? (x + 2) : (x + 21);
            closeBtnBounds = new RectBounds(closeX, y + 2, 9, 9);
        }

        return new Bounds(
                cardBounds,
                headerBounds,
                RectBounds.EMPTY,
                new RectBounds(x, y, size, size),
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                closeBtnBounds,
                RectBounds.EMPTY,
                false,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                y,
                y,
                size,
                size,
                inputPorts,
                outputPorts,
                RectBounds.EMPTY,
                RectBounds.EMPTY
        );
    }

    private static Bounds computeRerouteLayout(ApiModelNode node, boolean targetBatchEditing) {
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        boolean isFlipped = node.isFlipped();

        RectBounds cardBounds = new RectBounds(x, y, REROUTE_SIZE, REROUTE_SIZE);
        RectBounds targetBatchBadge = (node.hasTargetBatch() || targetBatchEditing)
                ? new RectBounds(x - 16, y + 18, 64, 28)
                : RectBounds.EMPTY;

        List<PortBounds> inputPorts = new ArrayList<>(1);
        List<PortBounds> outputPorts = new ArrayList<>(1);

        int inMinX = isFlipped ? (x + 22) : (x - 4);
        int outMinX = isFlipped ? (x - 4) : (x + 22);

        RectBounds inHitBox = new RectBounds(inMinX, y + 6, 14, 20);
        RectBounds inSlotBounds = new RectBounds(inMinX, y + 6, 14, 20);
        float inAnchorX = (float) (isFlipped ? (x + 32) : x);
        float inAnchorY = (float) (y + 16);
        inputPorts.add(new PortBounds(0, true, inHitBox, inSlotBounds, inAnchorX, inAnchorY));

        RectBounds outHitBox = new RectBounds(outMinX, y + 6, 14, 20);
        RectBounds outSlotBounds = new RectBounds(outMinX, y + 6, 14, 20);
        float outAnchorX = (float) (isFlipped ? x : (x + 32));
        float outAnchorY = (float) (y + 16);
        outputPorts.add(new PortBounds(0, false, outHitBox, outSlotBounds, outAnchorX, outAnchorY));

        RectBounds linkedBadgeBounds = node.isLinkedJunction()
                ? new RectBounds(x - 12, y - 13, 56, 12)
                : RectBounds.EMPTY;

        return new Bounds(
                cardBounds,
                cardBounds,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                false,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                RectBounds.EMPTY,
                linkedBadgeBounds,
                y,
                y,
                REROUTE_SIZE,
                REROUTE_SIZE,
                inputPorts,
                outputPorts,
                RectBounds.EMPTY,
                targetBatchBadge
        );
    }

    private static Bounds computeStandardLayout(ApiModelNode node, boolean isSlimMode, int fontCountBoxW) {
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        int cardW = node.getCardWidth();

        RectBounds headerBounds = new RectBounds(x, y, cardW - 74, HEADER_HEIGHT);
        RectBounds machineIconBounds = (node.isModule() || node.getMachineIcon() == null)
                ? RectBounds.EMPTY
                : new RectBounds(x + 2, y + 2, 18, 16);

        int titleX = x + (node.getMachineIcon() != null ? 22 : 6);
        RectBounds nameBounds = new RectBounds(titleX, y + 2, Math.max(10, cardW - 74 - (titleX - x)), 16);

        RectBounds switchBtnBounds = !node.isModule()
                ? new RectBounds(x + cardW - 72, y + 2, 16, 16)
                : RectBounds.EMPTY;
        RectBounds expandBtnBounds = node.isModule()
                ? new RectBounds(x + cardW - 72, y + 2, 16, 16)
                : RectBounds.EMPTY;
        RectBounds flipBtnBounds = new RectBounds(x + cardW - 54, y + 2, 16, 16);
        RectBounds targetBtnBounds = new RectBounds(x + cardW - 36, y + 2, 18, 16);
        RectBounds closeBtnBounds = new RectBounds(x + cardW - 18, y + 2, 16, 16);

        int ctrlY = y + HEADER_HEIGHT + 6;
        RectBounds countMinusBtnBounds = new RectBounds(x + 36, ctrlY, 14, 14);

        int countBoxW = Math.max(28, fontCountBoxW + 6);
        int countBoxX = x + 52;
        RectBounds countBoxBounds = new RectBounds(countBoxX, ctrlY, countBoxW, 14);

        int afterCountX = countBoxX + countBoxW + 2;
        RectBounds countPlusBtnBounds = new RectBounds(afterCountX, ctrlY, 14, 14);
        RectBounds countHalfBtnBounds = new RectBounds(afterCountX + 16, ctrlY, 16, 14);
        RectBounds countDoubleBtnBounds = new RectBounds(afterCountX + 34, ctrlY, 16, 14);

        RectBounds moduleBadgeBounds = RectBounds.EMPTY;
        if (node.isModule()) {
            int badgeW = 60;
            moduleBadgeBounds = new RectBounds(x + cardW - 6 - badgeW - 4, ctrlY, badgeW + 4, 16);
        }

        RectBounds addonTrayBounds = RectBounds.EMPTY;
        if (!node.isModule() && !isSlimMode && !node.getAddons().isEmpty()) {
            int trayW = Math.min(node.getAddons().size(), 3) * 16 + (node.getAddons().size() > 3 ? 16 : 0);
            addonTrayBounds = new RectBounds(x + cardW - 6 - trayW, ctrlY - 2, trayW, 18);
        }

        RectBounds circuitIconBounds = RectBounds.EMPTY;
        int circuit = node.getCircuitNumber();
        if (circuit >= 0) {
            int circuitX = afterCountX + 54;
            int rightLimit = !addonTrayBounds.isEmpty()
                    ? addonTrayBounds.x()
                    : (!moduleBadgeBounds.isEmpty() ? moduleBadgeBounds.x() : x + cardW - 6);
            if (circuitX + 16 <= rightLimit) {
                circuitIconBounds = new RectBounds(circuitX, ctrlY - 1, 16, 16);
            }
        }

        boolean hasRow2 = !isSlimMode && !node.isModule();
        RectBounds tierBtnBounds = RectBounds.EMPTY;
        RectBounds secondaryBtnBounds = RectBounds.EMPTY;
        RectBounds configBtnBounds = RectBounds.EMPTY;

        int row2Y = ctrlY + 18;
        if (hasRow2) {
            if (node.getEnergyType() == ApiModelTypes.Energy.NONE) {
                tierBtnBounds = new RectBounds(x + 6, row2Y, cardW - 12, 14);
            } else {
                int tierW = 34;
                tierBtnBounds = new RectBounds(x + 6, row2Y, tierW, 14);
                int ocX = x + 6 + tierW + 4;
                int ocW = 74;
                secondaryBtnBounds = new RectBounds(ocX, row2Y, ocW, 14);
                int cfgX = ocX + ocW + 4;
                int cfgW = Math.max(30, (x + cardW - 6) - cfgX);
                configBtnBounds = new RectBounds(cfgX, row2Y, cfgW, 14);
            }
        }

        int separatorY = isSlimMode
                ? (ctrlY + 16)
                : ((node.isModule() ? (ctrlY + 18) : (row2Y + 18)) + 14);
        int contentStartY = separatorY + 4;

        List<Integer> visInputs = node.getVisibleInputIndices();
        List<Integer> visOutputs = node.getVisibleOutputIndices();
        int maxRows = Math.max(visInputs.size(), visOutputs.size());
        boolean isFlipped = node.isFlipped();
        boolean hasBoth = !node.getInputs().isEmpty() && !node.getOutputs().isEmpty();
        int slotW = hasBoth ? ((cardW / 2) - 4) : (cardW - 4);

        List<PortBounds> inputPorts = new ArrayList<>(visInputs.size());
        for (int r = 0; r < visInputs.size(); r++) {
            int origIdx = visInputs.get(r);
            int rowY = contentStartY + r * 18;
            int minX = isFlipped ? (x + cardW - 40) : x;
            int maxX = isFlipped ? (x + cardW + 4) : (x + 40);
            RectBounds hitBox = new RectBounds(minX, rowY - 3, maxX - minX, 22);
            int slotStartX = (!isFlipped || !hasBoth) ? (x + 2) : (x + (cardW / 2) + 2);
            RectBounds slotBounds = new RectBounds(slotStartX, rowY - 2, slotW, 18);
            float anchorX = (float) (x + (isFlipped ? cardW - 6 : 6));
            float anchorY = (float) (rowY + 8);
            inputPorts.add(new PortBounds(origIdx, true, hitBox, slotBounds, anchorX, anchorY));
        }

        List<PortBounds> outputPorts = new ArrayList<>(visOutputs.size());
        for (int r = 0; r < visOutputs.size(); r++) {
            int origIdx = visOutputs.get(r);
            int rowY = contentStartY + r * 18;
            int minX = isFlipped ? x : (x + cardW - 40);
            int maxX = isFlipped ? (x + 40) : (x + cardW + 4);
            RectBounds hitBox = new RectBounds(minX, rowY - 3, maxX - minX, 22);
            int slotStartX = (isFlipped || !hasBoth) ? (x + 2) : (x + (cardW / 2) + 2);
            RectBounds slotBounds = new RectBounds(slotStartX, rowY - 2, slotW, 18);
            float anchorX = (float) (x + (isFlipped ? 6 : cardW - 6));
            float anchorY = (float) (rowY + 8);
            outputPorts.add(new PortBounds(origIdx, false, hitBox, slotBounds, anchorX, anchorY));
        }

        int extraHidden = node.getTotalHiddenCount() > 0 ? 14 : 0;
        int contentEndY = contentStartY + Math.max(1, maxRows) * 18 + 8 + extraHidden;
        int autoHeight = contentEndY - y;
        int cardHeight = Math.max(autoHeight, node.getCardHeight());

        RectBounds cardBounds = new RectBounds(x, y, cardW, cardHeight);
        RectBounds resizeHandleBounds = new RectBounds(x + cardW - 12, y + cardHeight - 12, 12, 12);
        RectBounds hiddenPortsBadgeBounds = node.getTotalHiddenCount() > 0
                ? new RectBounds(x + cardW - 120, y + cardHeight - 16, 116, 16)
                : RectBounds.EMPTY;

        return new Bounds(
                cardBounds,
                headerBounds,
                machineIconBounds,
                nameBounds,
                countMinusBtnBounds,
                countBoxBounds,
                countPlusBtnBounds,
                countHalfBtnBounds,
                countDoubleBtnBounds,
                switchBtnBounds,
                expandBtnBounds,
                flipBtnBounds,
                targetBtnBounds,
                closeBtnBounds,
                resizeHandleBounds,
                hasRow2,
                tierBtnBounds,
                secondaryBtnBounds,
                configBtnBounds,
                addonTrayBounds,
                moduleBadgeBounds,
                circuitIconBounds,
                separatorY,
                contentStartY,
                autoHeight,
                cardHeight,
                inputPorts,
                outputPorts,
                hiddenPortsBadgeBounds,
                RectBounds.EMPTY
        );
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

        private final RectBounds cardBounds;
        private final RectBounds headerBounds;
        private final RectBounds machineIconBounds;
        private final RectBounds nameBounds;
        private final RectBounds countMinusBtnBounds;
        private final RectBounds countBoxBounds;
        private final RectBounds countPlusBtnBounds;
        private final RectBounds countHalfBtnBounds;
        private final RectBounds countDoubleBtnBounds;
        private final RectBounds switchBtnBounds;
        private final RectBounds expandBtnBounds;
        private final RectBounds flipBtnBounds;
        private final RectBounds targetBtnBounds;
        private final RectBounds closeBtnBounds;
        private final RectBounds resizeHandleBounds;
        private final boolean hasRow2Controls;
        private final RectBounds tierBtnBounds;
        private final RectBounds secondaryBtnBounds;
        private final RectBounds configBtnBounds;
        private final RectBounds addonTrayBounds;
        private final RectBounds moduleBadgeBounds;
        private final RectBounds circuitIconBounds;
        private final RectBounds linkedBadgeBounds;
        private final int separatorY;
        private final int contentStartY;
        private final int autoHeight;
        private final int cardHeight;
        private final List<PortBounds> inputPorts;
        private final List<PortBounds> outputPorts;
        private final RectBounds hiddenPortsBadgeBounds;
        private final RectBounds targetBatchBadgeBounds;

        public Bounds(
                RectBounds cardBounds,
                RectBounds headerBounds,
                RectBounds machineIconBounds,
                RectBounds nameBounds,
                RectBounds countMinusBtnBounds,
                RectBounds countBoxBounds,
                RectBounds countPlusBtnBounds,
                RectBounds countHalfBtnBounds,
                RectBounds countDoubleBtnBounds,
                RectBounds switchBtnBounds,
                RectBounds expandBtnBounds,
                RectBounds flipBtnBounds,
                RectBounds targetBtnBounds,
                RectBounds closeBtnBounds,
                RectBounds resizeHandleBounds,
                boolean hasRow2Controls,
                RectBounds tierBtnBounds,
                RectBounds secondaryBtnBounds,
                RectBounds configBtnBounds,
                RectBounds addonTrayBounds,
                RectBounds moduleBadgeBounds,
                int separatorY,
                int contentStartY,
                int autoHeight,
                int cardHeight,
                List<PortBounds> inputPorts,
                List<PortBounds> outputPorts,
                RectBounds hiddenPortsBadgeBounds,
                RectBounds targetBatchBadgeBounds
        ) {
            this(
                    cardBounds,
                    headerBounds,
                    machineIconBounds,
                    nameBounds,
                    countMinusBtnBounds,
                    countBoxBounds,
                    countPlusBtnBounds,
                    countHalfBtnBounds,
                    countDoubleBtnBounds,
                    switchBtnBounds,
                    expandBtnBounds,
                    flipBtnBounds,
                    targetBtnBounds,
                    closeBtnBounds,
                    resizeHandleBounds,
                    hasRow2Controls,
                    tierBtnBounds,
                    secondaryBtnBounds,
                    configBtnBounds,
                    addonTrayBounds,
                    moduleBadgeBounds,
                    RectBounds.EMPTY,
                    separatorY,
                    contentStartY,
                    autoHeight,
                    cardHeight,
                    inputPorts,
                    outputPorts,
                    hiddenPortsBadgeBounds,
                    targetBatchBadgeBounds
            );
        }

        public Bounds(
                RectBounds cardBounds,
                RectBounds headerBounds,
                RectBounds machineIconBounds,
                RectBounds nameBounds,
                RectBounds countMinusBtnBounds,
                RectBounds countBoxBounds,
                RectBounds countPlusBtnBounds,
                RectBounds countHalfBtnBounds,
                RectBounds countDoubleBtnBounds,
                RectBounds switchBtnBounds,
                RectBounds expandBtnBounds,
                RectBounds flipBtnBounds,
                RectBounds targetBtnBounds,
                RectBounds closeBtnBounds,
                RectBounds resizeHandleBounds,
                boolean hasRow2Controls,
                RectBounds tierBtnBounds,
                RectBounds secondaryBtnBounds,
                RectBounds configBtnBounds,
                RectBounds addonTrayBounds,
                RectBounds moduleBadgeBounds,
                RectBounds circuitIconBounds,
                int separatorY,
                int contentStartY,
                int autoHeight,
                int cardHeight,
                List<PortBounds> inputPorts,
                List<PortBounds> outputPorts,
                RectBounds hiddenPortsBadgeBounds,
                RectBounds targetBatchBadgeBounds
        ) {
            this(
                    cardBounds,
                    headerBounds,
                    machineIconBounds,
                    nameBounds,
                    countMinusBtnBounds,
                    countBoxBounds,
                    countPlusBtnBounds,
                    countHalfBtnBounds,
                    countDoubleBtnBounds,
                    switchBtnBounds,
                    expandBtnBounds,
                    flipBtnBounds,
                    targetBtnBounds,
                    closeBtnBounds,
                    resizeHandleBounds,
                    hasRow2Controls,
                    tierBtnBounds,
                    secondaryBtnBounds,
                    configBtnBounds,
                    addonTrayBounds,
                    moduleBadgeBounds,
                    circuitIconBounds,
                    RectBounds.EMPTY,
                    separatorY,
                    contentStartY,
                    autoHeight,
                    cardHeight,
                    inputPorts,
                    outputPorts,
                    hiddenPortsBadgeBounds,
                    targetBatchBadgeBounds
            );
        }

        public Bounds(
                RectBounds cardBounds,
                RectBounds headerBounds,
                RectBounds machineIconBounds,
                RectBounds nameBounds,
                RectBounds countMinusBtnBounds,
                RectBounds countBoxBounds,
                RectBounds countPlusBtnBounds,
                RectBounds countHalfBtnBounds,
                RectBounds countDoubleBtnBounds,
                RectBounds switchBtnBounds,
                RectBounds expandBtnBounds,
                RectBounds flipBtnBounds,
                RectBounds targetBtnBounds,
                RectBounds closeBtnBounds,
                RectBounds resizeHandleBounds,
                boolean hasRow2Controls,
                RectBounds tierBtnBounds,
                RectBounds secondaryBtnBounds,
                RectBounds configBtnBounds,
                RectBounds addonTrayBounds,
                RectBounds moduleBadgeBounds,
                RectBounds circuitIconBounds,
                RectBounds linkedBadgeBounds,
                int separatorY,
                int contentStartY,
                int autoHeight,
                int cardHeight,
                List<PortBounds> inputPorts,
                List<PortBounds> outputPorts,
                RectBounds hiddenPortsBadgeBounds,
                RectBounds targetBatchBadgeBounds
        ) {
            this.cardBounds = cardBounds;
            this.headerBounds = headerBounds;
            this.machineIconBounds = machineIconBounds;
            this.nameBounds = nameBounds;
            this.countMinusBtnBounds = countMinusBtnBounds;
            this.countBoxBounds = countBoxBounds;
            this.countPlusBtnBounds = countPlusBtnBounds;
            this.countHalfBtnBounds = countHalfBtnBounds;
            this.countDoubleBtnBounds = countDoubleBtnBounds;
            this.switchBtnBounds = switchBtnBounds;
            this.expandBtnBounds = expandBtnBounds;
            this.flipBtnBounds = flipBtnBounds;
            this.targetBtnBounds = targetBtnBounds;
            this.closeBtnBounds = closeBtnBounds;
            this.resizeHandleBounds = resizeHandleBounds;
            this.hasRow2Controls = hasRow2Controls;
            this.tierBtnBounds = tierBtnBounds;
            this.secondaryBtnBounds = secondaryBtnBounds;
            this.configBtnBounds = configBtnBounds;
            this.addonTrayBounds = addonTrayBounds;
            this.moduleBadgeBounds = moduleBadgeBounds;
            this.circuitIconBounds = circuitIconBounds != null ? circuitIconBounds : RectBounds.EMPTY;
            this.linkedBadgeBounds = linkedBadgeBounds != null ? linkedBadgeBounds : RectBounds.EMPTY;
            this.separatorY = separatorY;
            this.contentStartY = contentStartY;
            this.autoHeight = autoHeight;
            this.cardHeight = cardHeight;
            this.inputPorts = Collections.unmodifiableList(inputPorts);
            this.outputPorts = Collections.unmodifiableList(outputPorts);
            this.hiddenPortsBadgeBounds = hiddenPortsBadgeBounds;
            this.targetBatchBadgeBounds = targetBatchBadgeBounds;
        }

        public RectBounds getCardBounds() { return cardBounds; }
        public RectBounds getCountMinusBtnBounds() { return countMinusBtnBounds; }
        public RectBounds getCountBoxBounds() { return countBoxBounds; }
        public RectBounds getCountPlusBtnBounds() { return countPlusBtnBounds; }
        public RectBounds getCountHalfBtnBounds() { return countHalfBtnBounds; }
        public RectBounds getCountDoubleBtnBounds() { return countDoubleBtnBounds; }
        public RectBounds getCircuitIconBounds() { return circuitIconBounds; }
        public boolean hasRow2Controls() { return hasRow2Controls; }
        public RectBounds getTierBtnBounds() { return tierBtnBounds; }
        public RectBounds getSecondaryBtnBounds() { return secondaryBtnBounds; }
        public RectBounds getConfigBtnBounds() { return configBtnBounds; }
        public int getSeparatorY() { return separatorY; }
        public int getContentStartY() { return contentStartY; }
        public int getAutoHeight() { return autoHeight; }
        public int getCardHeight() { return cardHeight; }
        public List<PortBounds> getInputPorts() { return inputPorts; }
        public List<PortBounds> getOutputPorts() { return outputPorts; }
        public RectBounds getTargetBatchBadgeBounds() { return targetBatchBadgeBounds; }

        public boolean isPointInside(double mouseX, double mouseY) {
            if (cardBounds.contains(mouseX, mouseY)) {
                return true;
            }
            if (findHoveredInputPort(mouseX, mouseY) != null || findHoveredOutputPort(mouseX, mouseY) != null) {
                return true;
            }
            if (linkedBadgeBounds.contains(mouseX, mouseY)) {
                return true;
            }
            return targetBatchBadgeBounds.contains(mouseX, mouseY);
        }

        public PortBounds findHoveredInputPort(double mouseX, double mouseY) {
            for (PortBounds port : inputPorts) {
                if (port.hitBox().contains(mouseX, mouseY)) {
                    return port;
                }
            }
            return null;
        }

        public PortBounds findHoveredOutputPort(double mouseX, double mouseY) {
            for (PortBounds port : outputPorts) {
                if (port.hitBox().contains(mouseX, mouseY)) {
                    return port;
                }
            }
            return null;
        }

        public int getHoveredInputPortIndex(double mouseX, double mouseY) {
            PortBounds port = findHoveredInputPort(mouseX, mouseY);
            return port != null ? port.portIndex() : -1;
        }

        public int getHoveredOutputPortIndex(double mouseX, double mouseY) {
            PortBounds port = findHoveredOutputPort(mouseX, mouseY);
            return port != null ? port.portIndex() : -1;
        }

        public PortBounds findPort(boolean isInput, int index) {
            List<PortBounds> list = isInput ? inputPorts : outputPorts;
            for (PortBounds port : list) {
                if (port.portIndex() == index) {
                    return port;
                }
            }
            return null;
        }

        public double[] getPortBounds(boolean isInput, int index) {
            PortBounds port = findPort(isInput, index);
            if (port == null) {
                return null;
            }
            RectBounds sb = port.slotBounds();
            return new double[]{sb.x(), sb.y(), sb.x() + sb.width(), sb.y() + sb.height()};
        }

        public boolean isHeaderHovered(double mouseX, double mouseY) {
            if (machineIconBounds.contains(mouseX, mouseY)) {
                return false;
            }
            if (isTargetBatchBadgeHovered(mouseX, mouseY)) {
                return false;
            }
            if (getHoveredInputPortIndex(mouseX, mouseY) >= 0 || getHoveredOutputPortIndex(mouseX, mouseY) >= 0) {
                return false;
            }
            if (closeBtnBounds.contains(mouseX, mouseY)) {
                return false;
            }
            return headerBounds.contains(mouseX, mouseY);
        }

        public boolean isMachineIconHovered(double mouseX, double mouseY) {
            return machineIconBounds.contains(mouseX, mouseY);
        }

        public boolean isSwitchButtonHovered(double mouseX, double mouseY) {
            return switchBtnBounds.contains(mouseX, mouseY);
        }

        public boolean isExpandButtonHovered(double mouseX, double mouseY) {
            return expandBtnBounds.contains(mouseX, mouseY);
        }

        public boolean isFlipButtonHovered(double mouseX, double mouseY) {
            return flipBtnBounds.contains(mouseX, mouseY);
        }

        public boolean isTargetButtonHovered(double mouseX, double mouseY) {
            return targetBtnBounds.contains(mouseX, mouseY);
        }

        public boolean isCloseButtonHovered(double mouseX, double mouseY) {
            return closeBtnBounds.contains(mouseX, mouseY);
        }

        public boolean isResizeHandleHovered(double mouseX, double mouseY) {
            return resizeHandleBounds.contains(mouseX, mouseY);
        }

        public boolean isHiddenPortsBadgeHovered(double mouseX, double mouseY) {
            return hiddenPortsBadgeBounds.contains(mouseX, mouseY);
        }

        public boolean isTargetBatchBadgeHovered(double mouseX, double mouseY) {
            return targetBatchBadgeBounds.contains(mouseX, mouseY);
        }

        public boolean isTierButtonHovered(double mouseX, double mouseY) {
            return hasRow2Controls && tierBtnBounds.contains(mouseX, mouseY);
        }

        public boolean isMachineConfigButtonHovered(double mouseX, double mouseY) {
            return hasRow2Controls && configBtnBounds.contains(mouseX, mouseY);
        }

        public boolean isAddonTrayHovered(double mouseX, double mouseY) {
            return addonTrayBounds.contains(mouseX, mouseY);
        }

        public boolean isModuleBadgeHovered(double mouseX, double mouseY) {
            return moduleBadgeBounds.contains(mouseX, mouseY);
        }

        public boolean isCircuitIconHovered(double mouseX, double mouseY) {
            return circuitIconBounds.contains(mouseX, mouseY);
        }

        public boolean isLinkedBadgeHovered(double mouseX, double mouseY) {
            return linkedBadgeBounds.contains(mouseX, mouseY);
        }
    }

    /**
     * Deductive layout bounds model for embedded sub-cards within a shared machine pool frame.
     * Precomputes deterministic bounding boxes for the header, controls, slots, and port pins.
     */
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
                return totalHitBox != null && totalHitBox.contains(x, y);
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
            List<SubCardPortBounds> list = isInput ? inputPorts : outputPorts;
            for (SubCardPortBounds p : list) {
                if (p.portIndex() == index) return p;
            }
            return null;
        }
    }

    /**
     * Deterministic layout calculator for embedded sub-cards in shared machine pools.
     * Eliminates heuristic offset guessing by calculating exact geometry in a single pass.
     */
    public static final class SubCard {

        public static final int HEADER_HEIGHT = 18;
        public static final int PORT_ROW_HEIGHT = 16;
        public static final int BTN_SIZE = 12;
        public static final int PIN_WIDTH = 6;
        public static final int PIN_HEIGHT = 6;

        private SubCard() {}

        public static SubCardBounds compute(ApiModelBox frame, ApiModelNode subNode) {
            if (subNode == null) {
                return createEmptyBounds();
            }

            int cardX = (int) subNode.getPosX();
            int cardY = (int) subNode.getPosY();
            int cardW = subNode.getCardWidth() > 0
                    ? subNode.getCardWidth()
                    : (int) Math.max(200.0, (frame != null ? frame.getWidth() - 12.0 : 200.0));
            int cardH = subNode.getCardHeight() > 0 ? subNode.getCardHeight() : 56;

            RectBounds cardBounds = new RectBounds(cardX, cardY, cardW, cardH);
            RectBounds headerBounds = new RectBounds(cardX, cardY, cardW, HEADER_HEIGHT);

            int curX = cardX + cardW - 16;
            RectBounds deleteBtnBounds = new RectBounds(curX, cardY + 2, BTN_SIZE, BTN_SIZE);

            curX -= 14;
            RectBounds plusBtnBounds = new RectBounds(curX, cardY + 2, BTN_SIZE, BTN_SIZE);

            int dutyW = 42;
            curX -= (dutyW + 4);
            RectBounds dutyTextBounds = new RectBounds(curX + 2, cardY + 4, dutyW, 10);

            curX -= 14;
            RectBounds minusBtnBounds = new RectBounds(curX, cardY + 2, BTN_SIZE, BTN_SIZE);

            RectBounds nameBounds = new RectBounds(cardX + 6, cardY + 4, Math.max(20, curX - cardX - 10), 10);

            boolean flipped = frame != null && frame.isFlipped();
            List<SubCardPortBounds> inputPorts = computeInputPortBounds(subNode, cardX, cardY, cardW, flipped);
            List<SubCardPortBounds> outputPorts = computeOutputPortBounds(subNode, cardX, cardY, cardW, flipped);

            int maxPorts = Math.max(subNode.getInputs().size(), subNode.getOutputs().size());
            int midX = cardX + cardW / 2 - 6;
            int midY = cardY + HEADER_HEIGHT + (maxPorts > 0 ? (maxPorts * PORT_ROW_HEIGHT) / 2 - 4 : 0);
            RectBounds centerArrowBounds = new RectBounds(midX, midY, 12, 10);

            return new SubCardBounds(
                    cardBounds,
                    headerBounds,
                    nameBounds,
                    deleteBtnBounds,
                    plusBtnBounds,
                    dutyTextBounds,
                    minusBtnBounds,
                    inputPorts,
                    outputPorts,
                    centerArrowBounds
            );
        }

        private static List<SubCardPortBounds> computeInputPortBounds(
                ApiModelNode subNode,
                int cardX,
                int cardY,
                int cardW,
                boolean flipped
        ) {
            int count = subNode.getInputs().size();
            if (count == 0) return Collections.emptyList();

            List<SubCardPortBounds> ports = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int portY = cardY + HEADER_HEIGHT + i * PORT_ROW_HEIGHT;
                boolean onRight = flipped;
                ports.add(createPortBounds(i, true, cardX, cardW, portY, onRight));
            }
            return Collections.unmodifiableList(ports);
        }

        private static List<SubCardPortBounds> computeOutputPortBounds(
                ApiModelNode subNode,
                int cardX,
                int cardY,
                int cardW,
                boolean flipped
        ) {
            int count = subNode.getOutputs().size();
            if (count == 0) return Collections.emptyList();

            List<SubCardPortBounds> ports = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int portY = cardY + HEADER_HEIGHT + i * PORT_ROW_HEIGHT;
                boolean onRight = !flipped;
                ports.add(createPortBounds(i, false, cardX, cardW, portY, onRight));
            }
            return Collections.unmodifiableList(ports);
        }

        private static SubCardPortBounds createPortBounds(
                int portIndex,
                boolean isInput,
                int cardX,
                int cardW,
                int portY,
                boolean onRight
        ) {
            RectBounds pinHitBox;
            RectBounds slotHitBox;
            RectBounds totalHitBox;
            float anchorX;
            float anchorY = (float) (portY + 8);

            if (onRight) {
                pinHitBox = new RectBounds(cardX + cardW - 10, portY + 4, 8, 8);
                slotHitBox = new RectBounds(cardX + cardW - 24, portY, 16, 16);
                totalHitBox = new RectBounds(cardX + cardW - 28, portY, 26, 16);
                anchorX = (float) (cardX + cardW - 6);
            } else {
                pinHitBox = new RectBounds(cardX + 2, portY + 4, 8, 8);
                slotHitBox = new RectBounds(cardX + 12, portY, 16, 16);
                totalHitBox = new RectBounds(cardX + 2, portY, 28, 16);
                anchorX = (float) (cardX + 6);
            }

            return new SubCardPortBounds(portIndex, isInput, pinHitBox, slotHitBox, totalHitBox, anchorX, anchorY);
        }

        private static SubCardBounds createEmptyBounds() {
            return new SubCardBounds(
                    RectBounds.EMPTY,
                    RectBounds.EMPTY,
                    RectBounds.EMPTY,
                    RectBounds.EMPTY,
                    RectBounds.EMPTY,
                    RectBounds.EMPTY,
                    RectBounds.EMPTY,
                    Collections.emptyList(),
                    Collections.emptyList(),
                    RectBounds.EMPTY
            );
        }
    }
}
