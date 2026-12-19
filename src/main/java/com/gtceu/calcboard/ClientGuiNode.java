package com.gtceu.calcboard;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

/**
 * Interactive card widget representing a single GregTech recipe machine node on the canvas.
 */
public class ClientGuiNode {
    public static final int WIDTH = 245;
    public static final int DEFAULT_WIDTH = 245;
    public static final int HEADER_HEIGHT = 20;

    private final ApiModelNode node;
    private final ClientGui.ScreenContext parent;
    private final ClientGuiEditors.Count countEditor;
    private final ClientGuiEditors.Parallel parallelEditor;
    private final ClientGuiEditors.Name nameEditor;
    private final ClientGuiEditors.TargetBatch targetBatchEditor;
    private final ClientGuiWidgets.HiddenPortsPopup hiddenPortsPopup;
    private long lastHeaderClickTime = 0;

    // Cached rates for 144+ FPS performance
    private Map<ApiModelRecipe.Stack, Double> cachedInputRates = null;
    private Map<ApiModelRecipe.Stack, Double> cachedOutputRates = null;

    public ClientGuiNode(ApiModelNode node) {
        this(node, (ClientGui.ScreenContext) null);
    }

    public ClientGuiNode(ApiModelNode node, ClientGui.ScreenContext parent) {
        this.node = node;
        this.parent = parent;
        this.countEditor = new ClientGuiEditors.Count(this);
        this.parallelEditor = new ClientGuiEditors.Parallel(this);
        this.nameEditor = new ClientGuiEditors.Name(this, node);
        this.targetBatchEditor = new ClientGuiEditors.TargetBatch(this);
        this.hiddenPortsPopup = new ClientGuiWidgets.HiddenPortsPopup(this);
        invalidateCache();
    }

    private final com.gtceu.calcboard.ClientRenderCard.TextCache textCache = new com.gtceu.calcboard.ClientRenderCard.TextCache();
    private com.gtceu.calcboard.ClientGuiLayout.Bounds layoutBounds = null;
    private double lastPosX = Double.NaN;
    private double lastPosY = Double.NaN;
    private int lastCardWidth = -1;
    private int lastCardHeight = -1;
    private boolean lastFlipped = false;
    private int lastInCount = -1;
    private int lastOutCount = -1;
    private int lastVisInCount = -1;
    private int lastVisOutCount = -1;
    private int lastHiddenCount = -1;
    private int lastAddonCount = -1;
    private com.gtceu.calcboard.ApiModelTypes.Energy lastEnergyType = null;
    private boolean lastHasTargetBatch = false;
    private boolean lastIsModule = false;
    private boolean lastSlimMode = false;
    private boolean lastTargetBatchEditing = false;
    private String lastCountText = null;
    private int lastCircuitNumber = -1;

    public com.gtceu.calcboard.ClientRenderCard.TextCache getTextCache() {
        return textCache;
    }

    private boolean isLayoutDirty(boolean slim, boolean targetBatchEditing, String countText) {
        if (layoutBounds == null) return true;
        return node.getPosX() != lastPosX
                || node.getPosY() != lastPosY
                || node.getCardWidth() != lastCardWidth
                || node.getCardHeight() != lastCardHeight
                || node.isFlipped() != lastFlipped
                || node.getInputs().size() != lastInCount
                || node.getOutputs().size() != lastOutCount
                || node.getVisibleInputIndices().size() != lastVisInCount
                || node.getVisibleOutputIndices().size() != lastVisOutCount
                || node.getTotalHiddenCount() != lastHiddenCount
                || node.getAddons().size() != lastAddonCount
                || node.getEnergyType() != lastEnergyType
                || node.hasTargetBatch() != lastHasTargetBatch
                || node.isModule() != lastIsModule
                || node.getCircuitNumber() != lastCircuitNumber
                || slim != lastSlimMode
                || targetBatchEditing != lastTargetBatchEditing
                || !Objects.equals(countText, lastCountText);
    }

    public com.gtceu.calcboard.ClientGuiLayout.Bounds getLayoutBounds() {
        boolean slim = com.gtceu.calcboard.ApiStorage.getInstance().isSlimCardMode();
        boolean targetBatchEditing = targetBatchEditor != null && targetBatchEditor.isEditing();
        String countText = countEditor != null ? countEditor.getDisplayText() : "";

        if (isLayoutDirty(slim, targetBatchEditing, countText)) {
            int fontW = 20;
            try {
                var mc = Minecraft.getInstance();
                if (mc != null && mc.font != null) {
                    fontW = mc.font.width(countText);
                }
            } catch (Throwable ignored) {}
            this.layoutBounds = com.gtceu.calcboard.ClientGuiLayout.compute(node, slim, fontW, targetBatchEditing);
            this.lastPosX = node.getPosX();
            this.lastPosY = node.getPosY();
            this.lastCardWidth = node.getCardWidth();
            this.lastCardHeight = node.getCardHeight();
            this.lastFlipped = node.isFlipped();
            this.lastInCount = node.getInputs().size();
            this.lastOutCount = node.getOutputs().size();
            this.lastVisInCount = node.getVisibleInputIndices().size();
            this.lastVisOutCount = node.getVisibleOutputIndices().size();
            this.lastHiddenCount = node.getTotalHiddenCount();
            this.lastAddonCount = node.getAddons().size();
            this.lastEnergyType = node.getEnergyType();
            this.lastHasTargetBatch = node.hasTargetBatch();
            this.lastIsModule = node.isModule();
            this.lastSlimMode = slim;
            this.lastTargetBatchEditing = targetBatchEditing;
            this.lastCountText = countText;
            this.lastCircuitNumber = node.getCircuitNumber();
        }
        return layoutBounds;
    }

    public void invalidateCache() {
        this.cachedInputRates = null;
        this.cachedOutputRates = null;
        this.layoutBounds = null;
        this.lastPosX = Double.NaN;
        this.lastCircuitNumber = -1;
        this.textCache.markDirty();
        if (parent != null) {
            parent.markSummaryDirty();
        }
    }

    public void updateCountBuffer() {
        countEditor.updateBuffer();
        parallelEditor.updateBuffer();
        targetBatchEditor.updateBuffer();
    }

    public void commitCountEdit() {
        countEditor.commit();
        parallelEditor.commit();
        nameEditor.commitEdit();
        targetBatchEditor.commit();
    }

    public ApiModelNode getNode() {
        return node;
    }

    public ClientGuiEditors.Count getCountEditor() {
        return countEditor;
    }

    public ClientGuiEditors.Name getNameEditor() {
        return nameEditor;
    }

    public ClientGuiEditors.TargetBatch getTargetBatchEditor() {
        return targetBatchEditor;
    }

    public ClientGuiWidgets.HiddenPortsPopup getHiddenPortsPopup() {
        return hiddenPortsPopup;
    }

    public ClientGui.ScreenContext getParent() {
        return parent;
    }

    public int getWidth() {
        return node.getCardWidth();
    }

    public int getContentStartY() {
        return getLayoutBounds().getContentStartY();
    }

    public int calculateAutoHeight() {
        return getLayoutBounds().getAutoHeight();
    }

    public int getHeight() {
        return getLayoutBounds().getCardHeight();
    }

    public float getOutputPortX(int index) {
        var port = getLayoutBounds().findPort(false, index);
        if (port != null) return port.anchorX();
        if (node.isReroute() || node.isBoundaryPin()) return (float) (node.getPosX() + (node.isFlipped() ? 0 : 32));
        return (float) (node.getPosX() + (node.isFlipped() ? 6 : getWidth() - 6));
    }

    public float getOutputPortY(int index) {
        var port = getLayoutBounds().findPort(false, index);
        if (port != null) return port.anchorY();
        if (node.isReroute() || node.isBoundaryPin()) return (float) (node.getPosY() + 16);
        return (float) (getContentStartY() + index * 18 + 8);
    }

    public float getInputPortX(int index) {
        var port = getLayoutBounds().findPort(true, index);
        if (port != null) return port.anchorX();
        if (node.isReroute() || node.isBoundaryPin()) return (float) (node.getPosX() + (node.isFlipped() ? 32 : 0));
        return (float) (node.getPosX() + (node.isFlipped() ? getWidth() - 6 : 6));
    }

    public float getInputPortY(int index) {
        var port = getLayoutBounds().findPort(true, index);
        if (port != null) return port.anchorY();
        if (node.isReroute() || node.isBoundaryPin()) return (float) (node.getPosY() + 16);
        return (float) (getContentStartY() + index * 18 + 8);
    }

    public boolean isMachineIconHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isMachineIconHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isTargetBatchBadgeHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isTargetBatchBadgeHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isLinkedBadgeHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isLinkedBadgeHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isHeaderHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isHeaderHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isSwitchButtonHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isSwitchButtonHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isExpandButtonHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isExpandButtonHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isFlipButtonHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isFlipButtonHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isTargetButtonHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isTargetButtonHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isCloseButtonHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isCloseButtonHovered(canvasMouseX, canvasMouseY);
    }

    public boolean isResizeHandleHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isResizeHandleHovered(canvasMouseX, canvasMouseY);
    }

    private com.gtceu.calcboard.ApiModelGraph resolveGraph() {
        if (parent != null && parent.getGraph() != null) {
            return parent.getGraph();
        }
        return node.getParentGraph();
    }

    public boolean isPointInside(double canvasMouseX, double canvasMouseY) {
        var graph = resolveGraph();
        if (graph != null && graph.isNodeInFoldedOrEmbeddedFrame(node.getId())) {
            return false;
        }
        if (nameEditor != null && nameEditor.isEditing() && node.isBoundaryPin()) {
            var mc = Minecraft.getInstance();
            var font = mc != null ? mc.font : null;
            int editW = Math.max(48, (font != null ? font.width(nameEditor.getDisplayText()) : 40) + 8);
            int editX = (int) node.getPosX() + 16 - editW / 2;
            int editY = (int) node.getPosY() - 24;
            if (canvasMouseX >= editX && canvasMouseX <= editX + editW && canvasMouseY >= editY && canvasMouseY <= editY + 14) {
                return true;
            }
        }
        return getLayoutBounds().isPointInside(canvasMouseX, canvasMouseY);
    }

    public int getHoveredInputPortIndex(double canvasMouseX, double canvasMouseY) {
        var graph = resolveGraph();
        if (graph != null && graph.isNodeInFoldedOrEmbeddedFrame(node.getId())) {
            return -1;
        }
        return getLayoutBounds().getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
    }

    public int getHoveredOutputPortIndex(double canvasMouseX, double canvasMouseY) {
        var graph = resolveGraph();
        if (graph != null && graph.isNodeInFoldedOrEmbeddedFrame(node.getId())) {
            return -1;
        }
        return getLayoutBounds().getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
    }

    public double[] getPortBounds(boolean isInput, int index) {
        return getLayoutBounds().getPortBounds(isInput, index);
    }

    public boolean isPortOverlapping(boolean isInput, int index, double minX, double minY, double maxX, double maxY) {
        double[] b = getPortBounds(isInput, index);
        if (b == null) return false;
        return (b[0] < maxX && b[2] > minX && b[1] < maxY && b[3] > minY);
    }

    public boolean isHiddenPortsBadgeHovered(double canvasMouseX, double canvasMouseY) {
        return getLayoutBounds().isHiddenPortsBadgeHovered(canvasMouseX, canvasMouseY);
    }

    /**
     * Right-clicking a slot offers its options. Pins and junctions have none, so there it only cuts the wires.
     */
    public void handlePortRightClick(boolean isInput, int portIndex) {
        if (parent != null && parent.openPortMenu(this, isInput, portIndex)) return;
        hidePortAndDisconnectWires(isInput, portIndex);
    }

    public void hidePortAndDisconnectWires(boolean isInput, int portIndex) {
        if (parent != null && parent.getGraph() != null) {
            disconnectPortWires(parent.getGraph(), isInput, portIndex);
        }

        if (node.isBoundaryPin() || node.isReroute()) {
            invalidateCache();
            if (parent != null) parent.markSummaryDirty();
            Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 0.9F)
            );
            return;
        }

        if (isInput) {
            node.hideInputPort(portIndex);
        } else {
            node.hideOutputPort(portIndex);
        }
        invalidateCache();
        if (parent != null) parent.markSummaryDirty();
        Minecraft.getInstance().getSoundManager().play(
            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 0.9F)
        );
    }

    public boolean isPortWired(boolean isInput, int portIndex) {
        return parent != null && parent.getGraph() != null && !findPortWires(parent.getGraph(), isInput, portIndex).isEmpty();
    }

    /**
     * Cuts the wires of one slot as a single undo step and keeps the slot visible.
     */
    public void cutPortWires(boolean isInput, int portIndex) {
        if (parent == null || parent.getGraph() == null) return;
        List<ApiHistory.Command> cuts = new ArrayList<>();
        for (com.gtceu.calcboard.ApiModelGraph.ConnectionEdge edge : disconnectPortWires(parent.getGraph(), isInput, portIndex)) {
            cuts.add(new ApiHistoryCommands.DisconnectWire(edge));
        }
        if (cuts.isEmpty()) return;
        parent.recordCommand(new ApiHistoryCommands.Compound(cuts, "Cut wires"));
        invalidateCache();
        parent.markSummaryDirty();
    }

    private List<com.gtceu.calcboard.ApiModelGraph.ConnectionEdge> disconnectPortWires(com.gtceu.calcboard.ApiModelGraph graph, boolean isInput, int portIndex) {
        List<com.gtceu.calcboard.ApiModelGraph.ConnectionEdge> wires = findPortWires(graph, isInput, portIndex);
        for (com.gtceu.calcboard.ApiModelGraph.ConnectionEdge edge : wires) {
            graph.removeConnection(edge);
        }
        return wires;
    }

    private List<com.gtceu.calcboard.ApiModelGraph.ConnectionEdge> findPortWires(com.gtceu.calcboard.ApiModelGraph graph, boolean isInput, int portIndex) {
        List<com.gtceu.calcboard.ApiModelGraph.ConnectionEdge> wires = new ArrayList<>();
        for (com.gtceu.calcboard.ApiModelGraph.ConnectionEdge e : graph.getConnections()) {
            if (isConnectionMatchingPort(e, isInput, portIndex)) {
                wires.add(e);
            }
        }
        return wires;
    }

    private boolean isConnectionMatchingPort(com.gtceu.calcboard.ApiModelGraph.ConnectionEdge e, boolean isInput, int portIndex) {
        if (isInput) {
            return e.toNodeId().equals(node.getId()) && e.inputIndex() == portIndex;
        }
        return e.fromNodeId().equals(node.getId()) && e.outputIndex() == portIndex;
    }

    public void toggleOutputPortVoid(int portIndex) {
        if (portIndex < 0 || portIndex >= node.getOutputs().size()) return;
        boolean currentlyVoided = node.isOutputPortVoided(portIndex);
        node.setOutputPortVoided(portIndex, !currentlyVoided);
        invalidateCache();
        if (!currentlyVoided) {
            ClientTutorial.getInstance().onPortVoidConfigured();
        }
        if (parent != null) {
            parent.markSummaryDirty();
        }
        Minecraft.getInstance().getSoundManager().play(
            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, currentlyVoided ? 0.8F : 1.3F
            )
        );
    }

    public static boolean isVoidToggleModifier() {
        return Screen.hasControlDown() || Screen.hasAltDown() || Screen.hasShiftDown();
    }

    public ApiModelRecipe.Stack getHoveredIngredient(double canvasMouseX, double canvasMouseY) {
        int inIdx = getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
        if (inIdx >= 0 && inIdx < node.getInputs().size()) {
            return node.getInputs().get(inIdx);
        }
        int outIdx = getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
        if (outIdx >= 0 && outIdx < node.getOutputs().size()) {
            return node.getOutputs().get(outIdx);
        }
        return null;
    }

    public double getInputRate(int index) {
        return node.getInputSlotRate(index, true);
    }

    public double getOutputRate(int index) {
        return node.getOutputSlotRate(index, true);
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        ClientRenderCard.render(this, graphics, mouseX, mouseY, partialTicks);
    }

    public boolean isModuleBadgeHovered(double mouseX, double mouseY) {
        return getLayoutBounds().isModuleBadgeHovered(mouseX, mouseY);
    }

    public boolean isTierButtonHovered(double mouseX, double mouseY) {
        if (!getLayoutBounds().hasRow2Controls()) return false;
        var handler = com.gtceu.calcboard.CompatGui.getHandlerForNode(node);
        return handler.isTierOrSpeedControlHovered(this, node, mouseX, mouseY);
    }

    public boolean isOcButtonHovered(double mouseX, double mouseY) {
        if (!getLayoutBounds().hasRow2Controls()) return false;
        var handler = com.gtceu.calcboard.CompatGui.getHandlerForNode(node);
        return handler.isSecondaryControlHovered(this, node, mouseX, mouseY);
    }

    public boolean isAddonTrayHovered(double mouseX, double mouseY) {
        return getLayoutBounds().isAddonTrayHovered(mouseX, mouseY);
    }

    public boolean isMachineConfigButtonHovered(double mouseX, double mouseY) {
        if (!getLayoutBounds().hasRow2Controls()) return false;
        if (isAddonTrayHovered(mouseX, mouseY)) return true;
        var handler = com.gtceu.calcboard.CompatGui.getHandlerForNode(node);
        return handler.isMachineConfigHovered(this, node, mouseX, mouseY);
    }

    public boolean changeTier(int direction) {
        return TierChange.changeTier(this, node, parent, direction);
    }

    public void syncSharedFrameHardware(ApiModelNode node) {
        TierChange.syncSharedFrameHardware(parent, node);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        return Interaction.mouseScrolled(this, mouseX, mouseY, delta);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return Interaction.mouseClicked(this, mouseX, mouseY, button);
    }

    public boolean checkHeaderDoubleClick(double canvasMouseX, double canvasMouseY) {
        if (isHeaderHovered(canvasMouseX, canvasMouseY)) {
            long now = System.currentTimeMillis();
            if (now - lastHeaderClickTime < 350) {
                commitCountEdit();
                if (node.isModule() && !node.getSubPageId().isEmpty() && parent != null) {
                    parent.openModuleSubPage(node);
                    return true;
                }
                if (node.isReroute()) {
                    targetBatchEditor.startEditing();
                    Minecraft.getInstance().getSoundManager().play(
                        net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.1F)
                    );
                } else {
                    nameEditor.startEditing();
                }
                return true;
            }
            lastHeaderClickTime = now;
        }
        return false;
    }

    public boolean mouseDragged(double canvasMouseX, double canvasMouseY, int button, double dragX, double dragY) {
        if (button != 0) return false;
        var mc = Minecraft.getInstance();
        var font = mc != null ? mc.font : null;
        if (font == null) return false;

        int x = (int) node.getPosX();
        int y = (int) node.getPosY();

        if (nameEditor.isEditing()) {
            if (node.isBoundaryPin()) {
                String editTxt = nameEditor.getDisplayText();
                int editW = Math.max(48, font.width(editTxt) + 8);
                int editX = x + 16 - editW / 2;
                nameEditor.onDrag(font, canvasMouseX, editX + 4);
            } else {
                int titleX = x + (node.getMachineIcon() != null ? 22 : 6);
                nameEditor.onDrag(font, canvasMouseX, titleX + 2);
            }
            return true;
        }

        if (countEditor.isEditing()) {
            int countMinusX = x + 36;
            int countBoxX = countMinusX + 16;
            countEditor.onDrag(font, canvasMouseX, countBoxX + 2);
            return true;
        }

        if (parallelEditor.isEditing()) {
            parallelEditor.onDrag(font, canvasMouseX, x + 6);
            return true;
        }

        if (targetBatchEditor.isEditing()) {
            targetBatchEditor.onDrag(font, canvasMouseX, x - 10);
            return true;
        }

        return false;
    }

    public boolean isAnyEditorActive() {
        return nameEditor.isEditing() || countEditor.isEditing() || parallelEditor.isEditing() || targetBatchEditor.isEditing();
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (nameEditor.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (countEditor.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (parallelEditor.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (targetBatchEditor.keyPressed(keyCode, scanCode, modifiers)) return true;
        return false;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (nameEditor.charTyped(codePoint, modifiers)) return true;
        if (countEditor.charTyped(codePoint, modifiers)) return true;
        if (parallelEditor.charTyped(codePoint, modifiers)) return true;
        if (targetBatchEditor.charTyped(codePoint, modifiers)) return true;
        return false;
    }

    public static final class Interaction {

        private Interaction() {}

        public static boolean mouseClicked(ClientGuiNode widget, double mouseX, double mouseY, int button) {
            ApiModelNode node = widget.getNode();
            ClientGui.ScreenContext parent = widget.getParent();
            int x = (int) node.getPosX();

            if (widget.getHiddenPortsPopup().mouseClicked(mouseX, mouseY, button)) {
                return true;
            }

            if (!widget.isPointInside(mouseX, mouseY)) {
                widget.commitCountEdit();
                return false;
            }

            if (button == 1 && handlePortRightClick(widget, mouseX, mouseY)) {
                return true;
            }

            if (button == 0 && widget.isHiddenPortsBadgeHovered(mouseX, mouseY)) {
                widget.getHiddenPortsPopup().toggle();
                playClickSound(1.1F);
                return true;
            }

            if (node.isReroute()) {
                return handleRerouteClick(widget, mouseX, mouseY, button);
            }

            if (button == 0 && widget.isMachineIconHovered(mouseX, mouseY)) {
                if (parent != null) {
                    parent.openMachineSelectorDialog(node);
                    playClickSound(1.1F);
                    return true;
                }
            }

            if (widget.isSwitchButtonHovered(mouseX, mouseY)) {
                if (parent != null) {
                    parent.openRecipeSwitchDialog(node);
                    playClickSound(1.1F);
                }
                return true;
            }

            if (widget.isExpandButtonHovered(mouseX, mouseY)) {
                return handleExpandModule(parent, node);
            }

            if (button == 0 && widget.isCloseButtonHovered(mouseX, mouseY)) {
                if (parent != null) parent.removeNode(widget);
                return true;
            }

            if (widget.isFlipButtonHovered(mouseX, mouseY)) {
                return handleFlipNode(widget, parent, node);
            }

            if (widget.isTargetButtonHovered(mouseX, mouseY)) {
                return handleTargetBaseToggle(parent, node);
            }

            if (handleCountButtonsAndEditors(widget, parent, node, mouseX, mouseY, button, x)) {
                return true;
            }

            return handleRow2ControlClick(widget, parent, node, mouseX, mouseY, button);
        }

        private static boolean handlePortRightClick(ClientGuiNode widget, double mouseX, double mouseY) {
            int inPort = widget.getHoveredInputPortIndex(mouseX, mouseY);
            if (inPort >= 0) {
                if (net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
                    return scaleLoopOnShiftClick(widget, inPort);
                }
                widget.handlePortRightClick(true, inPort);
                return true;
            }
            int outPort = widget.getHoveredOutputPortIndex(mouseX, mouseY);
            if (outPort >= 0) {
                if (ClientGuiNode.isVoidToggleModifier()) {
                    widget.toggleOutputPortVoid(outPort);
                    return true;
                }
                widget.handlePortRightClick(false, outPort);
                return true;
            }
            return false;
        }

        private static boolean scaleLoopOnShiftClick(ClientGuiNode widget, int inPort) {
            if (widget == null || widget.getParent() == null || widget.getParent().getGraph() == null) {
                return true;
            }
            var stats = widget.getParent().getGraph().getInputPortStats(widget.getNode(), inPort);
            if (stats != null && stats.isSteadyStateRecirculating()) {
                widget.getParent().scaleLoopToSteadyState(widget.getNode().getId());
                return true;
            }
            var meta = com.gtceu.calcboard.ApiSolverLinear.Matrix.findDampedLoopMetaForNode(widget.getParent().getGraph(), widget.getNode());
            if (meta != null) {
                widget.getParent().scaleLoopToSteadyState(widget.getNode().getId());
                return true;
            }
            return true;
        }

        private static boolean handleExpandModule(ClientGui.ScreenContext parent, ApiModelNode node) {
            if (parent == null || parent.getGraph() == null) return true;
            List<ApiModelGraph.ConnectionEdge> moduleEdges = new ArrayList<>();
            for (ApiModelGraph.ConnectionEdge e : parent.getGraph().getConnections()) {
                if (e.fromNodeId().equals(node.getId()) || e.toNodeId().equals(node.getId())) {
                    moduleEdges.add(e);
                }
            }
            List<ApiModelNode> subNodes = node.getSubGraph() != null ? new ArrayList<>(node.getSubGraph().getNodes()) : Collections.emptyList();
            List<ApiModelGraph.ConnectionEdge> subEdges = node.getSubGraph() != null ? new ArrayList<>(node.getSubGraph().getConnections()) : Collections.emptyList();
            List<com.gtceu.calcboard.ApiModelBox> subFrames = node.getSubGraph() != null ? new ArrayList<>(node.getSubGraph().getFrames()) : Collections.emptyList();
            List<com.gtceu.calcboard.ApiModelBox.Note> subNotes = node.getSubGraph() != null ? new ArrayList<>(node.getSubGraph().getStickyNotes()) : Collections.emptyList();

            com.gtceu.calcboard.ApiStoragePages.Page subPage = (node.getSubPageId() != null)
                    ? com.gtceu.calcboard.ApiStorage.getInstance().getPage(node.getSubPageId()).orElse(null)
                    : null;

            boolean expanded = parent.getGraph().expandModule(node);
            if (expanded) {
                Set<String> subNodeIds = new HashSet<>();
                for (ApiModelNode sn : subNodes) subNodeIds.add(sn.getId());
                List<ApiModelGraph.ConnectionEdge> restoredEdges = new ArrayList<>();
                for (ApiModelGraph.ConnectionEdge e : parent.getGraph().getConnections()) {
                    if (subNodeIds.contains(e.fromNodeId()) || subNodeIds.contains(e.toNodeId())) {
                        restoredEdges.add(e);
                    }
                }
                parent.recordCommand(new ApiHistoryCommands.ExpandModule(node, subNodes, restoredEdges, moduleEdges, subFrames, subNotes, subPage));
                parent.rebuildBoardWidgets();
                parent.markSummaryDirty();
                ClientTutorial.getInstance().onModuleExpanded();
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F));
            }
            return true;
        }

        private static boolean handleFlipNode(ClientGuiNode widget, ClientGui.ScreenContext parent, ApiModelNode node) {
            boolean oldFlipped = node.isFlipped();
            boolean newFlipped = !oldFlipped;
            node.setFlipped(newFlipped);
            if (parent != null) {
                parent.recordCommand(new ApiHistoryCommands.FlipNodes(node, oldFlipped, newFlipped));
                parent.markSummaryDirty();
            }
            widget.invalidateCache();
            playClickSound(1.1F);
            return true;
        }

        public static boolean handleTargetBaseToggle(ClientGui.ScreenContext parent, ApiModelNode node) {
            if (parent == null || parent.getGraph() == null) return true;
            boolean nowBase = !node.isBaseNode();
            parent.recordCommand(createBaseToggleCommand(parent.getGraph().findBaseNode(), node, nowBase));
            parent.getGraph().setBaseNode(nowBase ? node : null);
            parent.rebuildBoardWidgets();
            parent.markSummaryDirty();

            if (nowBase) {
                ClientTutorial.getInstance().onAnchorConfigured();
                ClientGuiWidgets.Notice.show(Component.literal("§6⌖ ").append(Component.translatable("message.gtcalcboard.base_set", getBaseDisplayName(node))));
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§7").append(Component.translatable("message.gtcalcboard.base_cleared")));
            }
            return true;
        }

        /** Also records the machine that loses the marker, so that undo gives it back. */
        private static ApiHistory.Command createBaseToggleCommand(ApiModelNode previousBase, ApiModelNode node, boolean nowBase) {
            ApiHistory.Command toggle = ApiHistoryCommands.ModifyProperty.baseAnchor(node.getId(), !nowBase, nowBase);
            if (!nowBase || previousBase == null) return toggle;
            ApiHistory.Command clearPrevious = ApiHistoryCommands.ModifyProperty.baseAnchor(previousBase.getId(), true, false);
            return new ApiHistoryCommands.Compound(List.of(clearPrevious, toggle), "Balance around " + getBaseDisplayName(node));
        }

        private static String getBaseDisplayName(ApiModelNode node) {
            ApiModelRecipe.Stack stack = node.isReroute() ? node.getRerouteIngredient() : null;
            return stack != null ? stack.getDisplayName() : node.getName();
        }

        private static boolean handleCountButtonsAndEditors(ClientGuiNode widget, ClientGui.ScreenContext parent, ApiModelNode node, double mouseX, double mouseY, int button, int x) {
            var bounds = widget.getLayoutBounds();

            if (bounds.getCountMinusBtnBounds().contains(mouseX, mouseY)) {
                return adjustMachineCount(widget, parent, node, -1, CalcBoardClient.Safety.isShiftDown());
            }

            if (button == 0 && widget.getNameEditor().isEditing()) {
                if (handleNameEditorClick(widget, node, mouseX, mouseY, x)) {
                    return true;
                }
            }

            if (bounds.getCountBoxBounds().contains(mouseX, mouseY)) {
                if (!widget.getCountEditor().isEditing()) {
                    widget.getCountEditor().startEditing();
                } else {
                    var mc = Minecraft.getInstance();
                    if (mc != null && mc.font != null) {
                        widget.getCountEditor().onClick(mc.font, mouseX, bounds.getCountBoxBounds().x() + 2, CalcBoardClient.Safety.isShiftDown());
                    }
                }
                return true;
            }

            if (bounds.getCountPlusBtnBounds().contains(mouseX, mouseY)) {
                return adjustMachineCount(widget, parent, node, 1, CalcBoardClient.Safety.isShiftDown());
            }

            if (bounds.getCountHalfBtnBounds().contains(mouseX, mouseY)) {
                return scaleMachineCount(widget, parent, node, 0.5);
            }

            if (bounds.getCountDoubleBtnBounds().contains(mouseX, mouseY)) {
                return scaleMachineCount(widget, parent, node, 2.0);
            }

            if (bounds.getCircuitIconBounds().contains(mouseX, mouseY)) {
                playClickSound(1.1F);
                return true;
            }

            return false;
        }

        private static boolean handleNameEditorClick(ClientGuiNode widget, ApiModelNode node, double mouseX, double mouseY, int x) {
            var mc = Minecraft.getInstance();
            if (mc == null || mc.font == null) {
                return false;
            }
            if (node.isBoundaryPin()) {
                return handleBoundaryPinNameEditorClick(widget, node, mouseX, mouseY, x, mc.font);
            }
            if (widget.isHeaderHovered(mouseX, mouseY)) {
                int titleX = x + (node.getMachineIcon() != null ? 22 : 6);
                widget.getNameEditor().onClick(mc.font, mouseX, titleX + 2, net.minecraft.client.gui.screens.Screen.hasShiftDown());
                return true;
            }
            return false;
        }

        private static boolean handleBoundaryPinNameEditorClick(ClientGuiNode widget, ApiModelNode node, double mouseX, double mouseY, int x, net.minecraft.client.gui.Font font) {
            String editTxt = widget.getNameEditor().getDisplayText();
            int editW = Math.max(48, font.width(editTxt) + 8);
            int editX = x + 16 - editW / 2;
            int editY = (int) node.getPosY() - 24;
            if (mouseX >= editX && mouseX <= editX + editW && mouseY >= editY && mouseY <= editY + 14) {
                widget.getNameEditor().onClick(font, mouseX, editX + 4, net.minecraft.client.gui.screens.Screen.hasShiftDown());
                return true;
            }
            return false;
        }

        public static boolean adjustMachineCount(ClientGuiNode widget, ClientGui.ScreenContext parent, ApiModelNode node, int sign, boolean shift) {
            widget.commitCountEdit();
            double oldVal = node.getMachineCount();
            double step = shift ? 0.1 : (sign > 0 ? (oldVal < 1.0 ? 0.05 : 1.0) : (oldVal <= 1.0 ? 0.05 : 1.0));
            double newVal = sign > 0 ? Math.round((oldVal + step) * 1000.0) / 1000.0 : Math.max(0.01, Math.round((oldVal - step) * 1000.0) / 1000.0);
            applyNewCount(widget, parent, node, oldVal, newVal);
            return true;
        }

        public static boolean scaleMachineCount(ClientGuiNode widget, ClientGui.ScreenContext parent, ApiModelNode node, double factor) {
            widget.commitCountEdit();
            double oldVal = node.getMachineCount();
            double newVal = factor < 1.0 ? Math.max(0.01, Math.round((oldVal * factor) * 1000.0) / 1000.0) : Math.round((oldVal * factor) * 1000.0) / 1000.0;
            applyNewCount(widget, parent, node, oldVal, newVal);
            return true;
        }

        private static void applyNewCount(ClientGuiNode widget, ClientGui.ScreenContext parent, ApiModelNode node, double oldVal, double newVal) {
            if (oldVal != newVal) {
                if (node.isModule()) {
                    com.gtceu.calcboard.ApiSolverModules.scaleModuleSubPage(node, newVal);
                } else {
                    node.setMachineCount(newVal);
                }
                if (parent != null) {
                    parent.recordCommand(ApiHistoryCommands.ModifyProperty.machineCount(node.getId(), oldVal, newVal));
                    if (node.isCompoundNode()) {
                        parent.getGraph().syncCompoundParameters(node);
                        parent.rebuildBoardWidgets();
                        parent.markSummaryDirty();
                    } else if (node.isModule()) {
                        parent.rebuildBoardWidgets();
                        parent.markSummaryDirty();
                    } else {
                        parent.markSummaryDirty();
                    }
                }
            }
            widget.updateCountBuffer();
            widget.invalidateCache();
        }

        private static boolean handleRow2ControlClick(ClientGuiNode widget, ClientGui.ScreenContext parent, ApiModelNode node, double mouseX, double mouseY, int button) {
            var bounds = widget.getLayoutBounds();
            if (bounds.hasRow2Controls()) {
                var handler = CompatGui.getHandlerForNode(node);
                if (handler.handleControlClick(widget, node, mouseX, mouseY, button)) {
                    if (node.isCompoundNode() && parent != null) {
                        parent.getGraph().syncCompoundParameters(node);
                        parent.rebuildBoardWidgets();
                        parent.markSummaryDirty();
                    }
                    return true;
                }
            }
            return false;
        }

        public static boolean handleRerouteClick(ClientGuiNode widget, double mouseX, double mouseY, int button) {
            ApiModelNode node = widget.getNode();
            ClientGui.ScreenContext parent = widget.getParent();
            if (widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0 || widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0) {
                return false;
            }
            if (button == 0 && widget.isTargetBatchBadgeHovered(mouseX, mouseY)) {
                widget.commitCountEdit();
                widget.getTargetBatchEditor().startEditing();
                playClickSound(1.1F);
                return true;
            }
            if (button == 0 && widget.isLinkedBadgeHovered(mouseX, mouseY)) {
                if (node.isLinkedJunction() && parent != null) {
                    String srcPageId = node.getLinkedSourcePageId();
                    String srcNodeId = node.getLinkedSourceNodeId();
                    if (srcPageId != null && !srcPageId.isEmpty()) {
                        parent.openPageAndFocusNode(srcPageId, srcNodeId);
                        playClickSound(1.1F);
                        return true;
                    }
                }
            }
            if (button == 1 && net.minecraft.client.gui.screens.Screen.hasShiftDown() && parent != null) {
                parent.openJunctionSupplyDialog(node);
                playClickSound(1.1F);
                return true;
            }
            return false;
        }

        public static boolean mouseScrolled(ClientGuiNode widget, double mouseX, double mouseY, double delta) {
            var bounds = widget.getLayoutBounds();
            ApiModelNode node = widget.getNode();
            int inIdx = bounds.getHoveredInputPortIndex(mouseX, mouseY);
            if (inIdx >= 0 && inIdx < node.getInputs().size()) {
                return handleInputPortScroll(widget, inIdx, delta);
            }

            if (bounds.hasRow2Controls()) {
                var handler = CompatGui.getHandlerForNode(node);
                if (handler.handleControlScroll(widget, node, mouseX, mouseY, delta)) {
                    syncCompoundScrollIfNeeded(widget, node);
                    return true;
                }
            }
            return false;
        }

        private static void syncCompoundScrollIfNeeded(ClientGuiNode widget, ApiModelNode node) {
            ClientGui.ScreenContext parent = widget.getParent();
            if (node.isCompoundNode() && parent != null && parent.getGraph() != null) {
                parent.getGraph().syncCompoundParameters(node);
                parent.rebuildBoardWidgets();
                parent.markSummaryDirty();
            }
        }

        public static boolean handleInputPortScroll(ClientGuiNode widget, int inIdx, double delta) {
            ApiModelNode node = widget.getNode();
            ClientGui.ScreenContext parent = widget.getParent();

            ApiModelRecipe.Stack in = node.getInputs().get(inIdx);
            if (in.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(node)) {
                var allFluids = CompatSteam.Recipes.getAllBoilingFluidInputs();
                if (in.getAlternatives().size() != allFluids.size() || in.getAlternatives().stream().anyMatch(id -> !allFluids.contains(id))) {
                    in.setAlternatives(allFluids);
                }
            }
            if (!in.hasAlternatives()) {
                return false;
            }

            ResourceLocation oldAlt = in.getId();
            in.cycleAlternative(delta > 0 ? -1 : 1);
            if (in.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(node)) {
                CompatSteam.Recipes.updateBoilerFluidRecipe(node, in.getId());
            }
            widget.invalidateCache();
            if (parent != null) {
                ResourceLocation newAlt = in.getId();
                if (oldAlt != null && !oldAlt.equals(newAlt)) {
                    parent.recordCommand(new ApiHistoryCommands.SelectAlternative(node.getId(), inIdx, true, oldAlt, newAlt));
                }
                parent.getGraph().cleanupInvalidConnections();
                parent.markSummaryDirty();
            }
            ClientTutorial.getInstance().onPortTagCycled();
            playClickSound(1.4F);
            return true;
        }

        private static void playClickSound(float pitch) {
            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getSoundManager() != null) {
                    mc.getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch)
                    );
                }
            } catch (Throwable ignored) {}
        }
    }

    public static final class TierChange {

        private TierChange() {}

        public static boolean changeTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction) {
            if (com.gtceu.calcboard.CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) {
                return false;
            }

            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            if (adapter != null && adapter.isBoilerRecipe(node)) {
                return changeBoilerTier(widget, node, parent, direction);
            }

            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                return changeCombustionTier(widget, node, parent, direction);
            }

            boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());
            boolean isPassiveOrSteam = (node.getSteamMode() != null && node.getSteamMode().isSteam()) || node.getEnergyType() == ApiModelTypes.Energy.NONE;

            int minIdx = resolveMinTierIndex(node, adapter, isVanillaCooking, isPassiveOrSteam);
            int maxIdx = ApiModelTypes.Voltage.values().length - 1;

            if (node.isTurbine()) {
                if (node.isMultiblock()) {
                    ApiModelTypes.Voltage baseTier = CompatGregtechTurbines.getTurbineBaseTier(node);
                    if (baseTier != null) {
                        minIdx = Math.max(minIdx, baseTier.ordinal());
                    }
                } else {
                    maxIdx = ApiModelTypes.Voltage.HV.ordinal();
                }
            }

            if (!node.isMultiblock() && node.supportsSteamMode()) {
                Boolean steamHandled = changeSteamModeTier(widget, node, parent, direction, minIdx, isVanillaCooking);
                if (steamHandled != null) {
                    return steamHandled;
                }
            } else if (node.getEnergyType() == ApiModelTypes.Energy.NONE) {
                return transitionNoneEnergyToElectric(widget, node, parent, direction, minIdx, isVanillaCooking);
            }

            return changeStandardElectricOrTurbineTier(widget, node, parent, direction, minIdx, maxIdx);
        }

        private static boolean changeBoilerTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction) {
            ApiModelTypes.BoilerTier curTier = ApiModelTypes.BoilerTier.getBoilerTier(node);
            ApiModelTypes.BoilerTier[] vals = ApiModelTypes.BoilerTier.values();
            int newIdx = (curTier.ordinal() + direction + vals.length) % vals.length;
            ApiModelTypes.BoilerTier nextTier = vals[newIdx];
            node.setMachineIcon(nextTier.getDefaultIcon());
            node.setMultiblock(nextTier.isMultiblock());
            if (parent != null) parent.markSummaryDirty();
            widget.invalidateCache();
            return true;
        }

        private static boolean changeCombustionTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction) {
            ApiModelTypes.Voltage curTier = node.getTargetTier();
            if (curTier == null) {
                curTier = CompatGregtechCombustion.getCombustionTierForMachine(node.getMachineIcon());
                if (curTier == null) curTier = ApiModelTypes.Voltage.LV;
            }
            int curOrdinal = curTier.ordinal();
            int minOrdinal = CompatGregtechCombustion.getMinCombustionTier().ordinal();
            int maxOrdinal = CompatGregtechCombustion.getMaxCombustionTier().ordinal();
            int nextOrdinal = curOrdinal + direction;
            if (nextOrdinal < minOrdinal || nextOrdinal > maxOrdinal || nextOrdinal == curOrdinal) {
                return false;
            }
            ApiModelTypes.Voltage nextTier = ApiModelTypes.Voltage.getByIndex(nextOrdinal);
            ApiModelTypes.Voltage oldTier = node.getTargetTier();
            boolean ok = CompatGregtechCombustion.syncCombustionMachine(node, nextTier);
            if (ok) {
                syncSharedFrameHardware(parent, node);
                if (parent != null) {
                    parent.recordCommand(ApiHistoryCommands.ModifyProperty.targetTier(node.getId(), oldTier, nextTier));
                    parent.markSummaryDirty();
                }
                widget.invalidateCache();
                return true;
            }
            return false;
        }

        private static int resolveMinTierIndex(ApiModelNode node, ApiMods.Adapter adapter, boolean isVanillaCooking, boolean isPassiveOrSteam) {
            int minIdx = node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : ApiModelTypes.Voltage.ULV.ordinal();
            if (adapter != null && !isVanillaCooking) {
                ApiModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(node);
                if (minWsTier != null) {
                    minIdx = Math.max(minIdx, minWsTier.ordinal());
                }
            }
            return minIdx;
        }

        private static Boolean changeSteamModeTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, int minIdx, boolean isVanillaCooking) {
            ApiModelTypes.SteamMode curSteam = node.getSteamMode();
            if (curSteam == ApiModelTypes.SteamMode.LOW_PRESSURE) {
                return handleLowPressureSteam(widget, node, parent, direction, isVanillaCooking);
            }
            if (curSteam == ApiModelTypes.SteamMode.HIGH_PRESSURE) {
                return handleHighPressureSteam(widget, node, parent, direction, minIdx, isVanillaCooking);
            }
            if (node.getEnergyType() == ApiModelTypes.Energy.NONE) {
                return handleNoneEnergySteamTransition(widget, node, parent, direction, minIdx, isVanillaCooking);
            }
            return handleElectricToSteamDowngrade(widget, node, parent, direction, minIdx, isVanillaCooking);
        }

        private static boolean handleLowPressureSteam(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, boolean isVanillaCooking) {
            if (direction > 0) {
                node.setSteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);
                syncSteamWorkstation(node, ApiModelTypes.SteamMode.HIGH_PRESSURE);
                syncSharedFrameHardware(parent, node);
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }
            if (direction < 0 && isVanillaCooking) {
                node.setSteamMode(ApiModelTypes.SteamMode.NONE);
                node.setMachineIcon(ResourceLocation.tryParse("minecraft:furnace"));
                syncSharedFrameHardware(parent, node);
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }
            return false;
        }

        private static boolean handleHighPressureSteam(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, int minIdx, boolean isVanillaCooking) {
            if (direction > 0) {
                node.setSteamMode(ApiModelTypes.SteamMode.NONE);
                ApiModelTypes.Voltage lowestElectric = isVanillaCooking ? ApiModelTypes.Voltage.LV : ApiModelTypes.Voltage.getByIndex(minIdx);
                node.setTargetTier(lowestElectric);
                ResourceLocation sbWs = node.getWorkstationForTier(lowestElectric);
                if (sbWs != null) {
                    node.setMachineIcon(sbWs);
                } else if (isVanillaCooking) {
                    node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_electric_furnace"));
                }
                syncSharedFrameHardware(parent, node);
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }
            if (direction < 0) {
                node.setSteamMode(ApiModelTypes.SteamMode.LOW_PRESSURE);
                syncSteamWorkstation(node, ApiModelTypes.SteamMode.LOW_PRESSURE);
                syncSharedFrameHardware(parent, node);
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }
            return false;
        }

        private static Boolean handleNoneEnergySteamTransition(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, int minIdx, boolean isVanillaCooking) {
            if (direction > 0) {
                if (node.supportsSteamMode()) {
                    node.setSteamMode(ApiModelTypes.SteamMode.LOW_PRESSURE);
                    syncSteamWorkstation(node, ApiModelTypes.SteamMode.LOW_PRESSURE);
                } else {
                    ApiModelTypes.Voltage lowestElectric = isVanillaCooking ? ApiModelTypes.Voltage.LV : ApiModelTypes.Voltage.getByIndex(minIdx);
                    node.setTargetTier(lowestElectric);
                    ResourceLocation sbWs = node.getWorkstationForTier(lowestElectric);
                    if (sbWs != null) {
                        node.setMachineIcon(sbWs);
                    } else if (isVanillaCooking) {
                        node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_electric_furnace"));
                    }
                }
                syncSharedFrameHardware(parent, node);
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }
            return false;
        }

        private static Boolean handleElectricToSteamDowngrade(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, int minIdx, boolean isVanillaCooking) {
            int curIdx = node.getTargetTier() != null ? node.getTargetTier().ordinal() : ApiModelTypes.Voltage.LV.ordinal();
            int lowestAllowedElectric = isVanillaCooking ? ApiModelTypes.Voltage.LV.ordinal() : minIdx;
            if (direction < 0 && curIdx <= lowestAllowedElectric) {
                if (node.supportsSteamMode()) {
                    node.setSteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);
                    syncSteamWorkstation(node, ApiModelTypes.SteamMode.HIGH_PRESSURE);
                    syncSharedFrameHardware(parent, node);
                    if (parent != null) parent.markSummaryDirty();
                    widget.invalidateCache();
                    return true;
                }
                if (isVanillaCooking) {
                    node.setMachineIcon(ResourceLocation.tryParse("minecraft:furnace"));
                    syncSharedFrameHardware(parent, node);
                    if (parent != null) parent.markSummaryDirty();
                    widget.invalidateCache();
                    return true;
                }
                return false;
            }
            return null;
        }

        private static boolean transitionNoneEnergyToElectric(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, int minIdx, boolean isVanillaCooking) {
            if (direction > 0) {
                ApiModelTypes.Voltage lowestElectric = isVanillaCooking ? ApiModelTypes.Voltage.LV : ApiModelTypes.Voltage.getByIndex(minIdx);
                node.setTargetTier(lowestElectric);
                ResourceLocation sbWs = node.getWorkstationForTier(lowestElectric);
                if (sbWs != null) {
                    node.setMachineIcon(sbWs);
                } else if (isVanillaCooking) {
                    node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_electric_furnace"));
                }
                syncSharedFrameHardware(parent, node);
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }
            return false;
        }

        private static boolean changeStandardElectricOrTurbineTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, int minIdx, int maxIdx) {
            int curIdx = node.isLargeTurbine()
                    ? CompatGregtechTurbines.getRotorHolderTier(node).ordinal()
                    : (node.getTargetTier() != null ? node.getTargetTier().ordinal() : ApiModelTypes.Voltage.LV.ordinal());
            int newIdx = curIdx + direction;

            if (node.isTurbine() && !node.isMultiblock() && newIdx > ApiModelTypes.Voltage.HV.ordinal()) {
                if (node.hasMultiblockOption()) {
                    ApiModelTypes.Voltage oldTier = node.getTargetTier();
                    ApiModelTypes.Voltage newTier = ApiModelTypes.Voltage.getByIndex(newIdx);
                    node.setMultiblock(true);
                    node.setTargetTier(newTier);
                    CompatGregtechTurbines.setRotorHolderTier(node, newTier);
                    CompatGregtech.syncTurbineMachineIcon(node);
                    syncSharedFrameHardware(parent, node);
                    if (parent != null) {
                        parent.recordCommand(ApiHistoryCommands.ModifyProperty.targetTier(node.getId(), oldTier, newTier));
                        parent.markSummaryDirty();
                    }
                    widget.invalidateCache();
                    return true;
                }
                return false;
            }

            if (newIdx < minIdx || newIdx > maxIdx || newIdx == curIdx) {
                return false;
            }

            ApiModelTypes.Voltage oldTier = node.getTargetTier();
            ApiModelTypes.Voltage newTier = ApiModelTypes.Voltage.getByIndex(newIdx);

            node.setTargetTier(newTier);
            if (node.isLargeTurbine()) {
                CompatGregtechTurbines.setRotorHolderTier(node, newTier);
            }
            if (!node.isMultiblock()) {
                ResourceLocation sbWs = node.getWorkstationForTier(newTier);
                if (sbWs != null) {
                    node.setMachineIcon(sbWs);
                }
            }
            CompatGregtech.syncTurbineMachineIcon(node);
            syncSharedFrameHardware(parent, node);
            if (parent != null) {
                parent.recordCommand(ApiHistoryCommands.ModifyProperty.targetTier(node.getId(), oldTier, newTier));
                parent.markSummaryDirty();
            }
            widget.invalidateCache();
            return true;
        }

        public static void syncSharedFrameHardware(ClientGui.ScreenContext parent, ApiModelNode node) {
            if (parent == null || parent.getGraph() == null) return;
            if (node != null && node.isCompoundNode()) {
                parent.getGraph().syncCompoundParameters(node);
                parent.rebuildBoardWidgets();
            }
            var frame = parent.getGraph().findFrameEnclosingNode(node);
            if (frame != null && frame.isSharedMachineFrame()) {
                frame.syncHardwareConfig(node, parent.getGraph());
                parent.rebuildBoardWidgets();
            }
        }

        private static void syncSteamWorkstation(ApiModelNode node, ApiModelTypes.SteamMode mode) {
            if (node == null || node.getRecipeCategoryId() == null) return;
            var cap = com.gtceu.calcboard.ApiCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
            if (cap == null) return;
            ResourceLocation ws = (mode == ApiModelTypes.SteamMode.LOW_PRESSURE) ? cap.lowPressureWorkstation() : cap.highPressureWorkstation();
            if (ws != null) {
                node.setMachineIcon(ws);
            }
        }
    }
}
