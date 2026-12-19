package com.gtceu.calcboard;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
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
    public static final int HEADER_HEIGHT = 20;

    private final ApiModelNode node;
    private final ClientGui.ScreenContext parent;
    private final ClientGuiEditors.Count countEditor;
    private final ClientGuiEditors.Parallel parallelEditor;
    private final ClientGuiEditors.Name nameEditor;
    private final ClientGuiEditors.TargetBatch targetBatchEditor;
    private final ClientGuiWidgets.HiddenPortsPopup hiddenPortsPopup;
    private final ClientRenderCard.TextCache textCache = new ClientRenderCard.TextCache();
    private long lastHeaderClickTime = 0;

    /** Everything the layout depends on; the layout is recomputed only when this changes. */
    private record LayoutKey(double x, double y, int cardW, int cardH, boolean flipped, int inCount, int outCount,
                             int visIn, int visOut, int hidden, int addons, ApiModelTypes.Energy energy,
                             boolean targetBatch, boolean module, int circuit, boolean slim,
                             boolean targetBatchEditing, String countText) {}

    private ClientGuiLayout.Bounds layoutBounds;
    private LayoutKey layoutKey;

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

    public ClientRenderCard.TextCache getTextCache() {
        return textCache;
    }

    public ClientGuiLayout.Bounds getLayoutBounds() {
        boolean slim = ApiStorage.getInstance().isSlimCardMode();
        boolean targetBatchEditing = targetBatchEditor.isEditing();
        String countText = countEditor.getDisplayText();
        LayoutKey key = new LayoutKey(node.getPosX(), node.getPosY(), node.getCardWidth(), node.getCardHeight(),
                node.isFlipped(), node.getInputs().size(), node.getOutputs().size(),
                node.getVisibleInputIndices().size(), node.getVisibleOutputIndices().size(),
                node.getTotalHiddenCount(), node.getAddons().size(), node.getEnergyType(), node.hasTargetBatch(),
                node.isModule(), node.getCircuitNumber(), slim, targetBatchEditing, countText);
        if (layoutBounds == null || !key.equals(layoutKey)) {
            layoutBounds = ClientGuiLayout.compute(node, slim, Minecraft.getInstance().font.width(countText), targetBatchEditing);
            layoutKey = key;
        }
        return layoutBounds;
    }

    public void invalidateCache() {
        this.layoutBounds = null;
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

    public int calculateAutoHeight() {
        return getLayoutBounds().getAutoHeight();
    }

    public int getHeight() {
        return getLayoutBounds().getCardHeight();
    }

    private float portX(boolean isInput, int index) {
        var port = getLayoutBounds().findPort(isInput, index);
        if (port != null) return port.anchorX();
        boolean onRight = isInput == node.isFlipped();
        if (node.isReroute() || node.isBoundaryPin()) return (float) (node.getPosX() + (onRight ? 32 : 0));
        return (float) (node.getPosX() + (onRight ? getWidth() - 6 : 6));
    }

    private float portY(boolean isInput, int index) {
        var bounds = getLayoutBounds();
        var port = bounds.findPort(isInput, index);
        if (port != null) return port.anchorY();
        if (node.isReroute() || node.isBoundaryPin()) return (float) (node.getPosY() + 16);
        return bounds.getContentStartY() + index * 18 + 8;
    }

    public float getOutputPortX(int index) { return portX(false, index); }
    public float getOutputPortY(int index) { return portY(false, index); }
    public float getInputPortX(int index) { return portX(true, index); }
    public float getInputPortY(int index) { return portY(true, index); }

    public boolean isMachineIconHovered(double x, double y) { return getLayoutBounds().isMachineIconHovered(x, y); }
    public boolean isLinkedBadgeHovered(double x, double y) { return getLayoutBounds().isLinkedBadgeHovered(x, y); }
    public boolean isHeaderHovered(double x, double y) { return getLayoutBounds().isHeaderHovered(x, y); }
    public boolean isSwitchButtonHovered(double x, double y) { return getLayoutBounds().isSwitchButtonHovered(x, y); }
    public boolean isExpandButtonHovered(double x, double y) { return getLayoutBounds().isExpandButtonHovered(x, y); }
    public boolean isFlipButtonHovered(double x, double y) { return getLayoutBounds().isFlipButtonHovered(x, y); }
    public boolean isTargetButtonHovered(double x, double y) { return getLayoutBounds().isTargetButtonHovered(x, y); }
    public boolean isCloseButtonHovered(double x, double y) { return getLayoutBounds().isCloseButtonHovered(x, y); }
    public boolean isResizeHandleHovered(double x, double y) { return getLayoutBounds().isResizeHandleHovered(x, y); }
    public boolean isHiddenPortsBadgeHovered(double x, double y) { return getLayoutBounds().isHiddenPortsBadgeHovered(x, y); }
    public boolean isAddonTrayHovered(double x, double y) { return getLayoutBounds().isAddonTrayHovered(x, y); }

    /** Cards folded or embedded in a frame are drawn by the frame, so they take no mouse input themselves. */
    private boolean isInsideFrame() {
        ApiModelGraph graph = parent != null && parent.getGraph() != null ? parent.getGraph() : node.getParentGraph();
        return graph != null && graph.isNodeInFoldedOrEmbeddedFrame(node.getId());
    }

    /** {x, y, width} of the name box shown above a boundary pin while it is renamed. */
    private int[] pinNameBox(Font font) {
        int editW = Math.max(48, font.width(nameEditor.getDisplayText()) + 8);
        return new int[]{(int) node.getPosX() + 16 - editW / 2, (int) node.getPosY() - 24, editW};
    }

    private boolean isInPinNameBox(Font font, double mouseX, double mouseY) {
        int[] box = pinNameBox(font);
        return mouseX >= box[0] && mouseX <= box[0] + box[2] && mouseY >= box[1] && mouseY <= box[1] + 14;
    }

    public boolean isPointInside(double canvasMouseX, double canvasMouseY) {
        if (isInsideFrame()) return false;
        if (nameEditor.isEditing() && node.isBoundaryPin() && isInPinNameBox(Minecraft.getInstance().font, canvasMouseX, canvasMouseY)) {
            return true;
        }
        return getLayoutBounds().isPointInside(canvasMouseX, canvasMouseY);
    }

    public int getHoveredInputPortIndex(double canvasMouseX, double canvasMouseY) {
        return isInsideFrame() ? -1 : getLayoutBounds().getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
    }

    public int getHoveredOutputPortIndex(double canvasMouseX, double canvasMouseY) {
        return isInsideFrame() ? -1 : getLayoutBounds().getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
    }

    public boolean isPortOverlapping(boolean isInput, int index, double minX, double minY, double maxX, double maxY) {
        double[] b = getLayoutBounds().getPortBounds(isInput, index);
        return b != null && b[0] < maxX && b[2] > minX && b[1] < maxY && b[3] > minY;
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
        if (!node.isBoundaryPin() && !node.isReroute()) {
            if (isInput) {
                node.hideInputPort(portIndex);
            } else {
                node.hideOutputPort(portIndex);
            }
        }
        invalidateCache();
        playClickSound(0.9F);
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
        for (ApiModelGraph.ConnectionEdge edge : disconnectPortWires(parent.getGraph(), isInput, portIndex)) {
            cuts.add(new ApiHistoryCommands.DisconnectWire(edge));
        }
        if (cuts.isEmpty()) return;
        parent.recordCommand(new ApiHistoryCommands.Compound(cuts, "Cut wires"));
        invalidateCache();
    }

    private List<ApiModelGraph.ConnectionEdge> disconnectPortWires(ApiModelGraph graph, boolean isInput, int portIndex) {
        List<ApiModelGraph.ConnectionEdge> wires = findPortWires(graph, isInput, portIndex);
        wires.forEach(graph::removeConnection);
        return wires;
    }

    private List<ApiModelGraph.ConnectionEdge> findPortWires(ApiModelGraph graph, boolean isInput, int portIndex) {
        List<ApiModelGraph.ConnectionEdge> wires = new ArrayList<>();
        for (ApiModelGraph.ConnectionEdge e : graph.getConnections()) {
            boolean matches = isInput
                    ? e.toNodeId().equals(node.getId()) && e.inputIndex() == portIndex
                    : e.fromNodeId().equals(node.getId()) && e.outputIndex() == portIndex;
            if (matches) wires.add(e);
        }
        return wires;
    }

    public void toggleOutputPortVoid(int portIndex) {
        if (portIndex < 0 || portIndex >= node.getOutputs().size()) return;
        boolean currentlyVoided = node.isOutputPortVoided(portIndex);
        node.setOutputPortVoided(portIndex, !currentlyVoided);
        invalidateCache();
        if (!currentlyVoided) {
            ClientTutorial.getInstance().onPortVoidConfigured();
        }
        playClickSound(currentlyVoided ? 0.8F : 1.3F);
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

    public boolean isTierButtonHovered(double mouseX, double mouseY) {
        return getLayoutBounds().hasRow2Controls()
                && CompatGui.getHandlerForNode(node).isTierOrSpeedControlHovered(this, node, mouseX, mouseY);
    }

    public boolean isMachineConfigButtonHovered(double mouseX, double mouseY) {
        if (!getLayoutBounds().hasRow2Controls()) return false;
        return isAddonTrayHovered(mouseX, mouseY)
                || CompatGui.getHandlerForNode(node).isMachineConfigHovered(this, node, mouseX, mouseY);
    }

    public boolean changeTier(int direction) {
        return TierChange.changeTier(this, node, parent, direction);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        return Interaction.mouseScrolled(this, mouseX, mouseY, delta);
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return Interaction.mouseClicked(this, mouseX, mouseY, button);
    }

    public boolean checkHeaderDoubleClick(double canvasMouseX, double canvasMouseY) {
        if (!isHeaderHovered(canvasMouseX, canvasMouseY)) return false;
        long now = System.currentTimeMillis();
        if (now - lastHeaderClickTime >= 350) {
            lastHeaderClickTime = now;
            return false;
        }
        commitCountEdit();
        if (node.isModule() && !node.getSubPageId().isEmpty() && parent != null) {
            parent.openModuleSubPage(node);
        } else if (node.isReroute()) {
            targetBatchEditor.startEditing();
            playClickSound(1.1F);
        } else {
            nameEditor.startEditing();
        }
        return true;
    }

    public boolean mouseDragged(double canvasMouseX, double canvasMouseY, int button, double dragX, double dragY) {
        if (button != 0) return false;
        Font font = Minecraft.getInstance().font;
        int x = (int) node.getPosX();

        if (nameEditor.isEditing()) {
            int textX = node.isBoundaryPin() ? pinNameBox(font)[0] + 4 : x + (node.getMachineIcon() != null ? 22 : 6) + 2;
            nameEditor.onDrag(font, canvasMouseX, textX);
        } else if (countEditor.isEditing()) {
            countEditor.onDrag(font, canvasMouseX, x + 54);
        } else if (parallelEditor.isEditing()) {
            parallelEditor.onDrag(font, canvasMouseX, x + 6);
        } else if (targetBatchEditor.isEditing()) {
            targetBatchEditor.onDrag(font, canvasMouseX, x - 10);
        } else {
            return false;
        }
        return true;
    }

    public boolean isAnyEditorActive() {
        return nameEditor.isEditing() || countEditor.isEditing() || parallelEditor.isEditing() || targetBatchEditor.isEditing();
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return nameEditor.keyPressed(keyCode, scanCode, modifiers)
                || countEditor.keyPressed(keyCode, scanCode, modifiers)
                || parallelEditor.keyPressed(keyCode, scanCode, modifiers)
                || targetBatchEditor.keyPressed(keyCode, scanCode, modifiers);
    }

    public boolean charTyped(char codePoint, int modifiers) {
        return nameEditor.charTyped(codePoint, modifiers)
                || countEditor.charTyped(codePoint, modifiers)
                || parallelEditor.charTyped(codePoint, modifiers)
                || targetBatchEditor.charTyped(codePoint, modifiers);
    }

    private static void playClickSound(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }

    public static final class Interaction {

        private Interaction() {}

        public static boolean mouseClicked(ClientGuiNode widget, double mouseX, double mouseY, int button) {
            ApiModelNode node = widget.getNode();
            ClientGui.ScreenContext parent = widget.getParent();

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
            if (button == 0 && parent != null && widget.isMachineIconHovered(mouseX, mouseY)) {
                parent.openMachineSelectorDialog(node);
                playClickSound(1.1F);
                return true;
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
                boolean oldFlipped = node.isFlipped();
                node.setFlipped(!oldFlipped);
                if (parent != null) {
                    parent.recordCommand(new ApiHistoryCommands.FlipNodes(node, oldFlipped, !oldFlipped));
                }
                widget.invalidateCache();
                playClickSound(1.1F);
                return true;
            }
            if (widget.isTargetButtonHovered(mouseX, mouseY)) {
                return handleTargetBaseToggle(parent, node);
            }
            if (handleCountButtonsAndEditors(widget, parent, node, mouseX, mouseY, button)) {
                return true;
            }
            if (widget.getLayoutBounds().hasRow2Controls()
                    && CompatGui.getHandlerForNode(node).handleControlClick(widget, node, mouseX, mouseY, button)) {
                syncCompound(parent, node);
                return true;
            }
            return false;
        }

        private static boolean handlePortRightClick(ClientGuiNode widget, double mouseX, double mouseY) {
            int inPort = widget.getHoveredInputPortIndex(mouseX, mouseY);
            if (inPort >= 0) {
                if (Screen.hasShiftDown()) {
                    scaleLoopOnShiftClick(widget, inPort);
                } else {
                    widget.handlePortRightClick(true, inPort);
                }
                return true;
            }
            int outPort = widget.getHoveredOutputPortIndex(mouseX, mouseY);
            if (outPort >= 0) {
                if (isVoidToggleModifier()) {
                    widget.toggleOutputPortVoid(outPort);
                } else {
                    widget.handlePortRightClick(false, outPort);
                }
                return true;
            }
            return false;
        }

        private static void scaleLoopOnShiftClick(ClientGuiNode widget, int inPort) {
            ClientGui.ScreenContext parent = widget.getParent();
            if (parent == null || parent.getGraph() == null) return;
            ApiModelGraph graph = parent.getGraph();
            var stats = graph.getInputPortStats(widget.getNode(), inPort);
            if ((stats != null && stats.isSteadyStateRecirculating())
                    || ApiSolverLinear.Matrix.findDampedLoopMetaForNode(graph, widget.getNode()) != null) {
                parent.scaleLoopToSteadyState(widget.getNode().getId());
            }
        }

        private static List<ApiModelGraph.ConnectionEdge> edgesTouching(ApiModelGraph graph, Predicate<String> nodeId) {
            List<ApiModelGraph.ConnectionEdge> edges = new ArrayList<>();
            for (ApiModelGraph.ConnectionEdge e : graph.getConnections()) {
                if (nodeId.test(e.fromNodeId()) || nodeId.test(e.toNodeId())) edges.add(e);
            }
            return edges;
        }

        private static boolean handleExpandModule(ClientGui.ScreenContext parent, ApiModelNode node) {
            if (parent == null || parent.getGraph() == null) return true;
            List<ApiModelGraph.ConnectionEdge> moduleEdges = edgesTouching(parent.getGraph(), node.getId()::equals);
            ApiModelGraph sub = node.getSubGraph();
            List<ApiModelNode> subNodes = sub != null ? new ArrayList<>(sub.getNodes()) : Collections.emptyList();
            List<ApiModelGraph.ConnectionEdge> subEdges = sub != null ? new ArrayList<>(sub.getConnections()) : Collections.emptyList();
            List<ApiModelBox> subFrames = sub != null ? new ArrayList<>(sub.getFrames()) : Collections.emptyList();
            List<ApiModelBox.Note> subNotes = sub != null ? new ArrayList<>(sub.getStickyNotes()) : Collections.emptyList();
            ApiStoragePages.Page subPage = node.getSubPageId() != null
                    ? ApiStorage.getInstance().getPage(node.getSubPageId()).orElse(null)
                    : null;

            if (parent.getGraph().expandModule(node)) {
                Set<String> subNodeIds = new HashSet<>();
                for (ApiModelNode sn : subNodes) subNodeIds.add(sn.getId());
                List<ApiModelGraph.ConnectionEdge> restoredEdges = edgesTouching(parent.getGraph(), subNodeIds::contains);
                parent.recordCommand(new ApiHistoryCommands.ExpandModule(node, subNodes, restoredEdges, moduleEdges, subFrames, subNotes, subPage));
                parent.rebuildBoardWidgets();
                parent.markSummaryDirty();
                ClientTutorial.getInstance().onModuleExpanded();
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F));
            }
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

        private static boolean handleCountButtonsAndEditors(ClientGuiNode widget, ClientGui.ScreenContext parent, ApiModelNode node, double mouseX, double mouseY, int button) {
            var bounds = widget.getLayoutBounds();
            Font font = Minecraft.getInstance().font;

            if (bounds.getCountMinusBtnBounds().contains(mouseX, mouseY)) {
                return adjustMachineCount(widget, parent, node, -1, CalcBoardClient.Safety.isShiftDown());
            }
            if (button == 0 && widget.getNameEditor().isEditing()) {
                Integer textX = null;
                if (node.isBoundaryPin()) {
                    if (widget.isInPinNameBox(font, mouseX, mouseY)) textX = widget.pinNameBox(font)[0] + 4;
                } else if (widget.isHeaderHovered(mouseX, mouseY)) {
                    textX = (int) node.getPosX() + (node.getMachineIcon() != null ? 22 : 6) + 2;
                }
                if (textX != null) {
                    widget.getNameEditor().onClick(font, mouseX, textX, Screen.hasShiftDown());
                    return true;
                }
            }
            if (bounds.getCountBoxBounds().contains(mouseX, mouseY)) {
                if (!widget.getCountEditor().isEditing()) {
                    widget.getCountEditor().startEditing();
                } else {
                    widget.getCountEditor().onClick(font, mouseX, bounds.getCountBoxBounds().x() + 2, CalcBoardClient.Safety.isShiftDown());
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
            double newVal = Math.round((oldVal * factor) * 1000.0) / 1000.0;
            applyNewCount(widget, parent, node, oldVal, factor < 1.0 ? Math.max(0.01, newVal) : newVal);
            return true;
        }

        private static void applyNewCount(ClientGuiNode widget, ClientGui.ScreenContext parent, ApiModelNode node, double oldVal, double newVal) {
            if (oldVal != newVal) {
                if (node.isModule()) {
                    ApiSolverModules.scaleModuleSubPage(node, newVal);
                } else {
                    node.setMachineCount(newVal);
                }
                if (parent != null) {
                    parent.recordCommand(ApiHistoryCommands.ModifyProperty.machineCount(node.getId(), oldVal, newVal));
                    if (node.isCompoundNode()) parent.getGraph().syncCompoundParameters(node);
                    if (node.isCompoundNode() || node.isModule()) parent.rebuildBoardWidgets();
                    parent.markSummaryDirty();
                }
            }
            widget.updateCountBuffer();
            widget.invalidateCache();
        }

        private static void syncCompound(ClientGui.ScreenContext parent, ApiModelNode node) {
            if (node.isCompoundNode() && parent != null && parent.getGraph() != null) {
                parent.getGraph().syncCompoundParameters(node);
                parent.rebuildBoardWidgets();
                parent.markSummaryDirty();
            }
        }

        private static boolean handleRerouteClick(ClientGuiNode widget, double mouseX, double mouseY, int button) {
            ApiModelNode node = widget.getNode();
            ClientGui.ScreenContext parent = widget.getParent();
            if (widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0 || widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0) {
                return false;
            }
            if (button == 0 && widget.getLayoutBounds().isTargetBatchBadgeHovered(mouseX, mouseY)) {
                widget.commitCountEdit();
                widget.getTargetBatchEditor().startEditing();
                playClickSound(1.1F);
                return true;
            }
            if (button == 0 && widget.isLinkedBadgeHovered(mouseX, mouseY) && node.isLinkedJunction() && parent != null) {
                String srcPageId = node.getLinkedSourcePageId();
                if (srcPageId != null && !srcPageId.isEmpty()) {
                    parent.openPageAndFocusNode(srcPageId, node.getLinkedSourceNodeId());
                    playClickSound(1.1F);
                    return true;
                }
            }
            if (button == 1 && Screen.hasShiftDown() && parent != null) {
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
            if (bounds.hasRow2Controls() && CompatGui.getHandlerForNode(node).handleControlScroll(widget, node, mouseX, mouseY, delta)) {
                syncCompound(widget.getParent(), node);
                return true;
            }
            return false;
        }

        public static boolean handleInputPortScroll(ClientGuiNode widget, int inIdx, double delta) {
            ApiModelNode node = widget.getNode();
            ClientGui.ScreenContext parent = widget.getParent();

            ApiModelRecipe.Stack in = node.getInputs().get(inIdx);
            boolean boilerFluid = in.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(node);
            if (boilerFluid) {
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
            if (boilerFluid) {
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
    }

    public static final class TierChange {

        private TierChange() {}

        public static boolean changeTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction) {
            if (CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) {
                return false;
            }

            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            if (adapter != null && adapter.isBoilerRecipe(node)) {
                ApiModelTypes.BoilerTier[] vals = ApiModelTypes.BoilerTier.values();
                ApiModelTypes.BoilerTier nextTier = vals[(ApiModelTypes.BoilerTier.getBoilerTier(node).ordinal() + direction + vals.length) % vals.length];
                node.setMachineIcon(nextTier.getDefaultIcon());
                node.setMultiblock(nextTier.isMultiblock());
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }

            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                return changeCombustionTier(widget, node, parent, direction);
            }

            boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());

            int minIdx = node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : ApiModelTypes.Voltage.ULV.ordinal();
            if (adapter != null && !isVanillaCooking) {
                ApiModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(node);
                if (minWsTier != null) {
                    minIdx = Math.max(minIdx, minWsTier.ordinal());
                }
            }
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
                if (direction <= 0) return false;
                setLowestElectric(node, minIdx, isVanillaCooking);
                return applied(widget, node, parent);
            }

            return changeStandardElectricOrTurbineTier(widget, node, parent, direction, minIdx, maxIdx);
        }

        /** Shared ending of every tier change that worked. */
        private static boolean applied(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent) {
            syncSharedFrameHardware(parent, node);
            if (parent != null) parent.markSummaryDirty();
            widget.invalidateCache();
            return true;
        }

        private static boolean appliedTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent,
                                           ApiModelTypes.Voltage oldTier, ApiModelTypes.Voltage newTier) {
            syncSharedFrameHardware(parent, node);
            if (parent != null) {
                parent.recordCommand(ApiHistoryCommands.ModifyProperty.targetTier(node.getId(), oldTier, newTier));
                parent.markSummaryDirty();
            }
            widget.invalidateCache();
            return true;
        }

        private static void setLowestElectric(ApiModelNode node, int minIdx, boolean isVanillaCooking) {
            ApiModelTypes.Voltage lowestElectric = isVanillaCooking ? ApiModelTypes.Voltage.LV : ApiModelTypes.Voltage.getByIndex(minIdx);
            node.setTargetTier(lowestElectric);
            ResourceLocation sbWs = node.getWorkstationForTier(lowestElectric);
            if (sbWs != null) {
                node.setMachineIcon(sbWs);
            } else if (isVanillaCooking) {
                node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_electric_furnace"));
            }
        }

        private static void setSteam(ApiModelNode node, ApiModelTypes.SteamMode mode) {
            node.setSteamMode(mode);
            syncSteamWorkstation(node, mode);
        }

        private static boolean changeCombustionTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction) {
            ApiModelTypes.Voltage oldTier = node.getTargetTier();
            ApiModelTypes.Voltage curTier = oldTier;
            if (curTier == null) {
                curTier = CompatGregtechCombustion.getCombustionTierForMachine(node.getMachineIcon());
                if (curTier == null) curTier = ApiModelTypes.Voltage.LV;
            }
            int nextOrdinal = curTier.ordinal() + direction;
            if (nextOrdinal < CompatGregtechCombustion.getMinCombustionTier().ordinal()
                    || nextOrdinal > CompatGregtechCombustion.getMaxCombustionTier().ordinal()
                    || nextOrdinal == curTier.ordinal()) {
                return false;
            }
            ApiModelTypes.Voltage nextTier = ApiModelTypes.Voltage.getByIndex(nextOrdinal);
            return CompatGregtechCombustion.syncCombustionMachine(node, nextTier) && appliedTier(widget, node, parent, oldTier, nextTier);
        }

        /** Returns null when the change is not a steam one and the electric tier logic should handle it. */
        private static Boolean changeSteamModeTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, int minIdx, boolean isVanillaCooking) {
            ApiModelTypes.SteamMode curSteam = node.getSteamMode();
            if (curSteam == ApiModelTypes.SteamMode.LOW_PRESSURE) {
                if (direction > 0) {
                    setSteam(node, ApiModelTypes.SteamMode.HIGH_PRESSURE);
                } else if (direction < 0 && isVanillaCooking) {
                    node.setSteamMode(ApiModelTypes.SteamMode.NONE);
                    node.setMachineIcon(ResourceLocation.tryParse("minecraft:furnace"));
                } else {
                    return false;
                }
                return applied(widget, node, parent);
            }
            if (curSteam == ApiModelTypes.SteamMode.HIGH_PRESSURE) {
                if (direction > 0) {
                    node.setSteamMode(ApiModelTypes.SteamMode.NONE);
                    setLowestElectric(node, minIdx, isVanillaCooking);
                } else if (direction < 0) {
                    setSteam(node, ApiModelTypes.SteamMode.LOW_PRESSURE);
                } else {
                    return false;
                }
                return applied(widget, node, parent);
            }
            if (node.getEnergyType() == ApiModelTypes.Energy.NONE) {
                if (direction <= 0) return false;
                // supportsSteamMode() is always true here, so this step always goes to low pressure steam.
                setSteam(node, ApiModelTypes.SteamMode.LOW_PRESSURE);
                return applied(widget, node, parent);
            }
            int curIdx = node.getTargetTier() != null ? node.getTargetTier().ordinal() : ApiModelTypes.Voltage.LV.ordinal();
            int lowestAllowedElectric = isVanillaCooking ? ApiModelTypes.Voltage.LV.ordinal() : minIdx;
            if (direction >= 0 || curIdx > lowestAllowedElectric) {
                return null;
            }
            // supportsSteamMode() is always true here, so going below the lowest electric tier means high pressure steam.
            setSteam(node, ApiModelTypes.SteamMode.HIGH_PRESSURE);
            return applied(widget, node, parent);
        }

        private static boolean changeStandardElectricOrTurbineTier(ClientGuiNode widget, ApiModelNode node, ClientGui.ScreenContext parent, int direction, int minIdx, int maxIdx) {
            int curIdx = node.isLargeTurbine()
                    ? CompatGregtechTurbines.getRotorHolderTier(node).ordinal()
                    : (node.getTargetTier() != null ? node.getTargetTier().ordinal() : ApiModelTypes.Voltage.LV.ordinal());
            int newIdx = curIdx + direction;
            ApiModelTypes.Voltage oldTier = node.getTargetTier();

            if (node.isTurbine() && !node.isMultiblock() && newIdx > ApiModelTypes.Voltage.HV.ordinal()) {
                if (!node.hasMultiblockOption()) return false;
                ApiModelTypes.Voltage newTier = ApiModelTypes.Voltage.getByIndex(newIdx);
                node.setMultiblock(true);
                node.setTargetTier(newTier);
                CompatGregtechTurbines.setRotorHolderTier(node, newTier);
                CompatGregtech.syncTurbineMachineIcon(node);
                return appliedTier(widget, node, parent, oldTier, newTier);
            }

            if (newIdx < minIdx || newIdx > maxIdx || newIdx == curIdx) {
                return false;
            }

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
            return appliedTier(widget, node, parent, oldTier, newTier);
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
            if (node.getRecipeCategoryId() == null) return;
            var cap = ApiCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
            if (cap == null) return;
            ResourceLocation ws = mode == ApiModelTypes.SteamMode.LOW_PRESSURE ? cap.lowPressureWorkstation() : cap.highPressureWorkstation();
            if (ws != null) {
                node.setMachineIcon(ws);
            }
        }
    }
}
