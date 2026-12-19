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
public class ClientGuiCard {
    public static final int HEADER_HEIGHT = 20;

    public final CoreModelNode node;
    public final ClientGuiScreen parent;
    public final ClientGuiEditors.Count countEditor;
    private final ClientGuiEditors.Parallel parallelEditor;
    public final ClientGuiEditors.Name nameEditor;
    public final ClientGuiEditors.TargetBatch targetBatchEditor;
    public final ClientGuiWidgets.HiddenPortsPopup hiddenPortsPopup;
    public final ClientRenderCard.TextCache textCache = new ClientRenderCard.TextCache();
    private long lastHeaderClickTime = 0;
    private long lastIconClickTime = 0;

    /** Everything the layout depends on; the layout is recomputed only when this changes. */
    private record LayoutKey(double x, double y, int cardW, int cardH, boolean flipped, int inCount, int outCount,
                             int visIn, int visOut, int hidden, int addons, CoreModelTypes.Energy energy,
                             boolean targetBatch, boolean module, int circuit,
                             boolean targetBatchEditing, String countText) {}

    private ClientGuiLayout.Bounds layoutBounds;
    private LayoutKey layoutKey;

    public ClientGuiCard(CoreModelNode node, ClientGuiScreen parent) {
        this.node = node;
        this.parent = parent;
        this.countEditor = new ClientGuiEditors.Count(this);
        this.parallelEditor = new ClientGuiEditors.Parallel(this);
        this.nameEditor = new ClientGuiEditors.Name(this, node);
        this.targetBatchEditor = new ClientGuiEditors.TargetBatch(this);
        this.hiddenPortsPopup = new ClientGuiWidgets.HiddenPortsPopup(this);
        invalidateCache();
    }

    public ClientGuiLayout.Bounds getLayoutBounds() {
        boolean targetBatchEditing = targetBatchEditor.editor.isEditing;
        String countText = countEditor.getDisplayText();
        LayoutKey key = new LayoutKey(node.posX, node.posY, node.getCardWidth(), node.getCardHeight(),
                node.isFlipped, node.inputs.size(), node.outputs.size(),
                node.getVisibleInputIndices().size(), node.getVisibleOutputIndices().size(),
                node.portVisibility.getTotalHiddenCount(), node.getAddons().size(), node.getEnergyType(), node.hasTargetBatch(),
                node.isModule(), node.getCircuitNumber(), targetBatchEditing, countText);
        if (layoutBounds == null || !key.equals(layoutKey)) {
            layoutBounds = ClientGuiLayout.compute(node, Minecraft.getInstance().font.width(countText), targetBatchEditing);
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

    public void commitCountEdit() {
        countEditor.commit();
        parallelEditor.commit();
        nameEditor.commitEdit();
        targetBatchEditor.commit();
    }

    public int calculateAutoHeight() {
        return getLayoutBounds().autoHeight;
    }

    public int getHeight() {
        return getLayoutBounds().cardHeight;
    }

    public float portX(boolean isInput, int index) {
        var port = getLayoutBounds().findPort(isInput, index);
        if (port != null) return port.anchorX();
        boolean onRight = isInput == node.isFlipped;
        if (node.isJunction() || node.isBoundaryPin()) return (float) (node.posX + (onRight ? 32 : 0));
        return (float) (node.posX + (onRight ? node.getCardWidth() - 6 : 6));
    }

    public float portY(boolean isInput, int index) {
        var bounds = getLayoutBounds();
        var port = bounds.findPort(isInput, index);
        if (port != null) return port.anchorY();
        if (node.isJunction() || node.isBoundaryPin()) return (float) (node.posY + 16);
        return bounds.contentStartY + index * 18 + 8;
    }

    /** Cards folded or embedded in a frame are drawn by the frame, so they take no mouse input themselves. */
    private boolean isInsideFrame() {
        CoreModelGraph graph = parent != null && parent.getGraph() != null ? parent.getGraph() : node.parentGraph;
        return graph != null && graph.isNodeInFoldedOrEmbeddedFrame(node.id);
    }

    /** {x, y, width} of the name box shown above a boundary pin while it is renamed. */
    private int[] pinNameBox(Font font) {
        int editW = Math.max(48, font.width(nameEditor.getDisplayText()) + 8);
        return new int[]{(int) node.posX + 16 - editW / 2, (int) node.posY - 24, editW};
    }

    private boolean isInPinNameBox(Font font, double mouseX, double mouseY) {
        int[] box = pinNameBox(font);
        return mouseX >= box[0] && mouseX <= box[0] + box[2] && mouseY >= box[1] && mouseY <= box[1] + 14;
    }

    public boolean isPointInside(double canvasMouseX, double canvasMouseY) {
        if (isInsideFrame()) return false;
        if (nameEditor.editor.isEditing && node.isBoundaryPin() && isInPinNameBox(Minecraft.getInstance().font, canvasMouseX, canvasMouseY)) {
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
        if (!node.isBoundaryPin() && !node.isJunction()) {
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
        List<CoreHistory.Command> cuts = new ArrayList<>();
        for (CoreModelGraph.ConnectionEdge edge : disconnectPortWires(parent.getGraph(), isInput, portIndex)) {
            cuts.add(new CoreHistoryCommands.DisconnectWire(edge));
        }
        if (cuts.isEmpty()) return;
        parent.recordCommand(new CoreHistoryCommands.Compound(cuts, "Cut wires"));
        invalidateCache();
    }

    private List<CoreModelGraph.ConnectionEdge> disconnectPortWires(CoreModelGraph graph, boolean isInput, int portIndex) {
        List<CoreModelGraph.ConnectionEdge> wires = findPortWires(graph, isInput, portIndex);
        wires.forEach(graph::removeConnection);
        return wires;
    }

    private List<CoreModelGraph.ConnectionEdge> findPortWires(CoreModelGraph graph, boolean isInput, int portIndex) {
        List<CoreModelGraph.ConnectionEdge> wires = new ArrayList<>();
        for (CoreModelGraph.ConnectionEdge e : graph.getConnections()) {
            boolean matches = isInput
                    ? e.toNodeId().equals(node.id) && e.inputIndex() == portIndex
                    : e.fromNodeId().equals(node.id) && e.outputIndex() == portIndex;
            if (matches) wires.add(e);
        }
        return wires;
    }

    public void toggleOutputPortVoid(int portIndex) {
        if (portIndex < 0 || portIndex >= node.outputs.size()) return;
        boolean currentlyVoided = node.portVisibility.isOutputPortVoided(portIndex);
        node.setOutputPortVoided(portIndex, !currentlyVoided);
        invalidateCache();
        if (!currentlyVoided) {
            ClientTutorial.INSTANCE.onPortVoidConfigured();
        }
        playClickSound(currentlyVoided ? 0.8F : 1.3F);
    }

    public static boolean isVoidToggleModifier() {
        return Screen.hasControlDown() || Screen.hasAltDown() || Screen.hasShiftDown();
    }

    public CoreModelRecipe.Stack getHoveredIngredient(double canvasMouseX, double canvasMouseY) {
        int inIdx = getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
        if (inIdx >= 0 && inIdx < node.inputs.size()) {
            return node.inputs.get(inIdx);
        }
        int outIdx = getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
        if (outIdx >= 0 && outIdx < node.outputs.size()) {
            return node.outputs.get(outIdx);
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
        if (!getLayoutBounds().isHeaderHovered(canvasMouseX, canvasMouseY)) return false;
        long now = System.currentTimeMillis();
        if (now - lastHeaderClickTime >= 350) {
            lastHeaderClickTime = now;
            return false;
        }
        commitCountEdit();
        if (node.isModule() && !node.getSubPageId().isEmpty() && parent != null) {
            parent.openModuleSubPage(node);
        } else if (node.isJunction()) {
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
        int x = (int) node.posX;

        if (nameEditor.editor.isEditing) {
            int textX = node.isBoundaryPin() ? pinNameBox(font)[0] + 4 : x + (node.getMachineIcon() != null ? 22 : 6) + 2;
            nameEditor.onDrag(font, canvasMouseX, textX);
        } else if (countEditor.editor.isEditing) {
            countEditor.onDrag(font, canvasMouseX, x + 54);
        } else if (parallelEditor.editor.isEditing) {
            parallelEditor.onDrag(font, canvasMouseX, x + 6);
        } else if (targetBatchEditor.editor.isEditing) {
            targetBatchEditor.onDrag(font, canvasMouseX, x - 10);
        } else {
            return false;
        }
        return true;
    }

    public boolean isAnyEditorActive() {
        return nameEditor.editor.isEditing || countEditor.editor.isEditing || parallelEditor.editor.isEditing || targetBatchEditor.editor.isEditing;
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

        public static boolean mouseClicked(ClientGuiCard widget, double mouseX, double mouseY, int button) {
            CoreModelNode node = widget.node;
            ClientGuiScreen parent = widget.parent;

            if (widget.hiddenPortsPopup.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
            if (!widget.isPointInside(mouseX, mouseY)) {
                widget.commitCountEdit();
                return false;
            }
            if (button == 1 && handlePortRightClick(widget, mouseX, mouseY)) {
                return true;
            }
            if (button == 0 && widget.getLayoutBounds().hiddenPortsBadgeBounds.contains(mouseX, mouseY)) {
                widget.hiddenPortsPopup.toggle();
                playClickSound(1.1F);
                return true;
            }
            if (node.isJunction()) {
                return handleRerouteClick(widget, mouseX, mouseY, button);
            }
            // The machine fills the middle of the card, so a single click there still selects and drags.
            if (button == 0 && parent != null && widget.getLayoutBounds().machineIconBounds.contains(mouseX, mouseY)) {
                long now = System.currentTimeMillis();
                boolean doubleClick = now - widget.lastIconClickTime < 400;
                widget.lastIconClickTime = now;
                if (doubleClick) {
                    parent.dialogManager.openMachineSelectorDialog(node);
                    playClickSound(1.1F);
                    return true;
                }
            }
            if (widget.getLayoutBounds().switchBtnBounds.contains(mouseX, mouseY)) {
                if (parent != null) {
                    parent.dialogManager.openRecipeSwitchDialog(node);
                    playClickSound(1.1F);
                }
                return true;
            }
            if (widget.getLayoutBounds().expandBtnBounds.contains(mouseX, mouseY)) {
                return handleExpandModule(parent, node);
            }
            if (button == 0 && widget.getLayoutBounds().closeBtnBounds.contains(mouseX, mouseY)) {
                if (parent != null) parent.actionHandler.removeNode(widget);
                return true;
            }
            if (widget.getLayoutBounds().flipBtnBounds.contains(mouseX, mouseY)) {
                boolean oldFlipped = node.isFlipped;
                node.isFlipped = !oldFlipped;
                if (parent != null) {
                    parent.recordCommand(new CoreHistoryCommands.FlipNodes(node, oldFlipped, !oldFlipped));
                }
                widget.invalidateCache();
                playClickSound(1.1F);
                return true;
            }
            if (widget.getLayoutBounds().targetBtnBounds.contains(mouseX, mouseY)) {
                return handleTargetBaseToggle(parent, node);
            }
            if (handleCountButtonsAndEditors(widget, parent, node, mouseX, mouseY, button)) {
                return true;
            }
            return false;
        }

        private static boolean handlePortRightClick(ClientGuiCard widget, double mouseX, double mouseY) {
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

        private static void scaleLoopOnShiftClick(ClientGuiCard widget, int inPort) {
            ClientGuiScreen parent = widget.parent;
            if (parent == null || parent.getGraph() == null) return;
            CoreModelGraph graph = parent.getGraph();
            var stats = graph.getInputPortStats(widget.node, inPort);
            if ((stats != null && stats.isSteadyStateRecirculating())
                    || CoreSolverEfficiency.findDampedLoopMetaForNode(graph, widget.node) != null) {
                parent.actionHandler.scaleLoopToSteadyState(widget.node.id);
            }
        }

        private static List<CoreModelGraph.ConnectionEdge> edgesTouching(CoreModelGraph graph, Predicate<String> nodeId) {
            List<CoreModelGraph.ConnectionEdge> edges = new ArrayList<>();
            for (CoreModelGraph.ConnectionEdge e : graph.getConnections()) {
                if (nodeId.test(e.fromNodeId()) || nodeId.test(e.toNodeId())) edges.add(e);
            }
            return edges;
        }

        private static boolean handleExpandModule(ClientGuiScreen parent, CoreModelNode node) {
            if (parent == null || parent.getGraph() == null) return true;
            List<CoreModelGraph.ConnectionEdge> moduleEdges = edgesTouching(parent.getGraph(), node.id::equals);
            CoreModelGraph sub = node.getSubGraph();
            List<CoreModelNode> subNodes = sub != null ? new ArrayList<>(sub.getNodes()) : Collections.emptyList();
            List<CoreModelGraph.ConnectionEdge> subEdges = sub != null ? new ArrayList<>(sub.getConnections()) : Collections.emptyList();
            List<CoreModelBox> subFrames = sub != null ? new ArrayList<>(sub.getFrames()) : Collections.emptyList();
            List<CoreModelBox.Note> subNotes = sub != null ? new ArrayList<>(sub.getStickyNotes()) : Collections.emptyList();
            CoreStoragePages.Page subPage = node.getSubPageId() != null
                    ? CoreStorage.getInstance().pageManager.getPage(node.getSubPageId()).orElse(null)
                    : null;

            if (CoreSolverModules.expandModule(parent.getGraph(), node)) {
                Set<String> subNodeIds = new HashSet<>();
                for (CoreModelNode sn : subNodes) subNodeIds.add(sn.id);
                List<CoreModelGraph.ConnectionEdge> restoredEdges = edgesTouching(parent.getGraph(), subNodeIds::contains);
                parent.recordCommand(new CoreHistoryCommands.ExpandModule(node, subNodes, restoredEdges, moduleEdges, subFrames, subNotes, subPage));
                parent.rebuildWidgets();
                parent.markSummaryDirty();
                ClientTutorial.INSTANCE.onModuleExpanded();
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F));
            }
            return true;
        }

        public static boolean handleTargetBaseToggle(ClientGuiScreen parent, CoreModelNode node) {
            if (parent == null || parent.getGraph() == null) return true;
            boolean nowBase = !node.isBaseNode;
            parent.recordCommand(createBaseToggleCommand(parent.getGraph().findBaseNode(), node, nowBase));
            parent.getGraph().setBaseNode(nowBase ? node : null);
            parent.rebuildWidgets();
            parent.markSummaryDirty();

            if (nowBase) {
                ClientTutorial.INSTANCE.onAnchorConfigured();
                ClientGuiWidgets.Notice.show(Component.literal("§6⌖ ").append(Component.translatable("message.gtcalcboard.base_set", getBaseDisplayName(node))));
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§7").append(Component.translatable("message.gtcalcboard.base_cleared")));
            }
            return true;
        }

        /** Also records the machine that loses the marker, so that undo gives it back. */
        private static CoreHistory.Command createBaseToggleCommand(CoreModelNode previousBase, CoreModelNode node, boolean nowBase) {
            CoreHistory.Command toggle = CoreHistoryCommands.ModifyProperty.baseAnchor(node.id, !nowBase, nowBase);
            if (!nowBase || previousBase == null) return toggle;
            CoreHistory.Command clearPrevious = CoreHistoryCommands.ModifyProperty.baseAnchor(previousBase.id, true, false);
            return new CoreHistoryCommands.Compound(List.of(clearPrevious, toggle), "Balance around " + getBaseDisplayName(node));
        }

        private static String getBaseDisplayName(CoreModelNode node) {
            CoreModelRecipe.Stack stack = node.isJunction() ? node.getRerouteIngredient() : null;
            return stack != null ? stack.getDisplayName() : node.name;
        }

        private static boolean handleCountButtonsAndEditors(ClientGuiCard widget, ClientGuiScreen parent, CoreModelNode node, double mouseX, double mouseY, int button) {
            var bounds = widget.getLayoutBounds();
            Font font = Minecraft.getInstance().font;

            if (bounds.countMinusBtnBounds.contains(mouseX, mouseY)) {
                return adjustMachineCount(widget, parent, node, -1, CalcBoardClient.Safety.isShiftDown());
            }
            if (button == 0 && widget.nameEditor.editor.isEditing) {
                Integer textX = null;
                if (node.isBoundaryPin()) {
                    if (widget.isInPinNameBox(font, mouseX, mouseY)) textX = widget.pinNameBox(font)[0] + 4;
                } else if (widget.getLayoutBounds().isHeaderHovered(mouseX, mouseY)) {
                    textX = (int) node.posX + 5;
                }
                if (textX != null) {
                    widget.nameEditor.onClick(font, mouseX, textX, Screen.hasShiftDown());
                    return true;
                }
            }
            if (bounds.countBoxBounds.contains(mouseX, mouseY)) {
                if (!widget.countEditor.editor.isEditing) {
                    widget.countEditor.startEditing();
                } else {
                    widget.countEditor.onClick(font, mouseX, bounds.countBoxBounds.x() + 2, CalcBoardClient.Safety.isShiftDown());
                }
                return true;
            }
            if (bounds.countPlusBtnBounds.contains(mouseX, mouseY)) {
                return adjustMachineCount(widget, parent, node, 1, CalcBoardClient.Safety.isShiftDown());
            }
            if (bounds.circuitIconBounds.contains(mouseX, mouseY)) {
                playClickSound(1.1F);
                return true;
            }
            return false;
        }

        public static boolean adjustMachineCount(ClientGuiCard widget, ClientGuiScreen parent, CoreModelNode node, int sign, boolean shift) {
            widget.commitCountEdit();
            double oldVal = node.getMachineCount();
            double step = shift ? 0.1 : (sign > 0 ? (oldVal < 1.0 ? 0.05 : 1.0) : (oldVal <= 1.0 ? 0.05 : 1.0));
            double newVal = sign > 0 ? Math.round((oldVal + step) * 1000.0) / 1000.0 : Math.max(0.01, Math.round((oldVal - step) * 1000.0) / 1000.0);
            applyNewCount(widget, parent, node, oldVal, newVal);
            return true;
        }

        public static boolean scaleMachineCount(ClientGuiCard widget, ClientGuiScreen parent, CoreModelNode node, double factor) {
            widget.commitCountEdit();
            double oldVal = node.getMachineCount();
            double newVal = Math.round((oldVal * factor) * 1000.0) / 1000.0;
            applyNewCount(widget, parent, node, oldVal, factor < 1.0 ? Math.max(0.01, newVal) : newVal);
            return true;
        }

        private static void applyNewCount(ClientGuiCard widget, ClientGuiScreen parent, CoreModelNode node, double oldVal, double newVal) {
            if (oldVal != newVal) {
                if (node.isModule()) {
                    CoreSolverModules.scaleModuleSubPage(node, newVal);
                } else {
                    node.setMachineCount(newVal);
                }
                if (parent != null) {
                    parent.recordCommand(CoreHistoryCommands.ModifyProperty.machineCount(node.id, oldVal, newVal));
                    if (node.isCompoundNode()) parent.getGraph().syncCompoundParameters(node);
                    if (node.isCompoundNode() || node.isModule()) parent.rebuildWidgets();
                    parent.markSummaryDirty();
                }
            }
            widget.invalidateCache();
            widget.invalidateCache();
        }

        private static boolean handleRerouteClick(ClientGuiCard widget, double mouseX, double mouseY, int button) {
            CoreModelNode node = widget.node;
            ClientGuiScreen parent = widget.parent;
            if (widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0 || widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0) {
                return false;
            }
            if (button == 0 && widget.getLayoutBounds().targetBatchBadgeBounds.contains(mouseX, mouseY)) {
                widget.commitCountEdit();
                widget.targetBatchEditor.startEditing();
                playClickSound(1.1F);
                return true;
            }
            if (button == 0 && widget.getLayoutBounds().linkedBadgeBounds.contains(mouseX, mouseY) && node.isLinkedJunction() && parent != null) {
                String srcPageId = node.getLinkedSourcePageId();
                if (srcPageId != null && !srcPageId.isEmpty()) {
                    parent.openPageAndFocusNode(srcPageId, node.getLinkedSourceNodeId());
                    playClickSound(1.1F);
                    return true;
                }
            }
            if (button == 1 && Screen.hasShiftDown() && parent != null) {
                parent.dialogManager.openJunctionSupplyDialog(node);
                playClickSound(1.1F);
                return true;
            }
            return false;
        }

        public static boolean mouseScrolled(ClientGuiCard widget, double mouseX, double mouseY, double delta) {
            var bounds = widget.getLayoutBounds();
            CoreModelNode node = widget.node;
            int inIdx = bounds.getHoveredInputPortIndex(mouseX, mouseY);
            if (inIdx >= 0 && inIdx < node.inputs.size()) {
                return handleInputPortScroll(widget, inIdx, delta);
            }
            if (bounds.countBoxBounds.contains(mouseX, mouseY) && (node.isMachine() || node.isModule())) {
                return adjustMachineCount(widget, widget.parent, node, delta > 0 ? 1 : -1, CalcBoardClient.Safety.isShiftDown());
            }
            return false;
        }

        public static boolean handleInputPortScroll(ClientGuiCard widget, int inIdx, double delta) {
            CoreModelNode node = widget.node;
            ClientGuiScreen parent = widget.parent;

            CoreModelRecipe.Stack in = node.inputs.get(inIdx);
            boolean boilerFluid = in.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(node);
            if (boilerFluid) {
                var allFluids = CompatSteam.Recipes.getAllBoilingFluidInputs();
                if (in.alternatives.size() != allFluids.size() || in.alternatives.stream().anyMatch(id -> !allFluids.contains(id))) {
                    in.setAlternatives(allFluids);
                }
            }
            if (!in.hasAlternatives()) {
                return false;
            }

            ResourceLocation oldAlt = in.id;
            in.cycleAlternative(delta > 0 ? -1 : 1);
            if (boilerFluid) {
                CompatSteam.Recipes.updateBoilerFluidRecipe(node, in.id);
            }
            widget.invalidateCache();
            if (parent != null) {
                ResourceLocation newAlt = in.id;
                if (oldAlt != null && !oldAlt.equals(newAlt)) {
                    parent.recordCommand(new CoreHistoryCommands.SelectAlternative(node.id, inIdx, true, oldAlt, newAlt));
                }
                parent.getGraph().cleanupInvalidConnections();
                parent.markSummaryDirty();
            }
            ClientTutorial.INSTANCE.onPortTagCycled();
            playClickSound(1.4F);
            return true;
        }
    }

    public static final class TierChange {

        private TierChange() {}

        public static boolean changeTier(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent, int direction) {
            if (CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)) {
                return false;
            }

            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null && adapter.isBoilerRecipe(node)) {
                CoreModelTypes.BoilerTier[] vals = CoreModelTypes.BoilerTier.values();
                CoreModelTypes.BoilerTier nextTier = vals[(CoreModelTypes.BoilerTier.getBoilerTier(node).ordinal() + direction + vals.length) % vals.length];
                node.setMachineIcon(nextTier.getDefaultIcon());
                node.setMultiblock(nextTier.isMultiblock);
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }

            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                return changeCombustionTier(widget, node, parent, direction);
            }

            boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());

            int minIdx = node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : CoreModelTypes.Voltage.ULV.ordinal();
            if (adapter != null && !isVanillaCooking) {
                CoreModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(node);
                if (minWsTier != null) {
                    minIdx = Math.max(minIdx, minWsTier.ordinal());
                }
            }
            int maxIdx = CoreModelTypes.Voltage.values().length - 1;

            if (node.isTurbine()) {
                if (node.isMultiblock()) {
                    CoreModelTypes.Voltage baseTier = CompatGregtechTurbines.getTurbineBaseTier(node);
                    if (baseTier != null) {
                        minIdx = Math.max(minIdx, baseTier.ordinal());
                    }
                } else {
                    maxIdx = CoreModelTypes.Voltage.HV.ordinal();
                }
            }

            if (!node.isMultiblock() && node.supportsSteamMode()) {
                Boolean steamHandled = changeSteamModeTier(widget, node, parent, direction, minIdx, isVanillaCooking);
                if (steamHandled != null) {
                    return steamHandled;
                }
            } else if (node.getEnergyType() == CoreModelTypes.Energy.NONE) {
                if (direction <= 0) return false;
                setLowestElectric(node, minIdx, isVanillaCooking);
                return applied(widget, node, parent);
            }

            return changeStandardElectricOrTurbineTier(widget, node, parent, direction, minIdx, maxIdx);
        }

        /** Shared ending of every tier change that worked. */
        private static boolean applied(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent) {
            syncSharedFrameHardware(parent, node);
            if (parent != null) parent.markSummaryDirty();
            widget.invalidateCache();
            return true;
        }

        private static boolean appliedTier(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent,
                                           CoreModelTypes.Voltage oldTier, CoreModelTypes.Voltage newTier) {
            syncSharedFrameHardware(parent, node);
            if (parent != null) {
                parent.recordCommand(CoreHistoryCommands.ModifyProperty.targetTier(node.id, oldTier, newTier));
                parent.markSummaryDirty();
            }
            widget.invalidateCache();
            return true;
        }

        private static void setLowestElectric(CoreModelNode node, int minIdx, boolean isVanillaCooking) {
            CoreModelTypes.Voltage lowestElectric = isVanillaCooking ? CoreModelTypes.Voltage.LV : CoreModelTypes.Voltage.getByIndex(minIdx);
            node.setTargetTier(lowestElectric);
            ResourceLocation sbWs = node.getWorkstationForTier(lowestElectric);
            if (sbWs != null) {
                node.setMachineIcon(sbWs);
            } else if (isVanillaCooking) {
                node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_electric_furnace"));
            }
        }

        private static void setSteam(CoreModelNode node, CoreModelTypes.SteamMode mode) {
            node.setSteamMode(mode);
            syncSteamWorkstation(node, mode);
        }

        private static boolean changeCombustionTier(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent, int direction) {
            CoreModelTypes.Voltage oldTier = node.getTargetTier();
            CoreModelTypes.Voltage curTier = oldTier;
            if (curTier == null) {
                curTier = CompatGregtechCombustion.getCombustionTierForMachine(node.getMachineIcon());
                if (curTier == null) curTier = CoreModelTypes.Voltage.LV;
            }
            int nextOrdinal = curTier.ordinal() + direction;
            if (nextOrdinal < CompatGregtechCombustion.getMinCombustionTier().ordinal()
                    || nextOrdinal > CompatGregtechCombustion.getMaxCombustionTier().ordinal()
                    || nextOrdinal == curTier.ordinal()) {
                return false;
            }
            CoreModelTypes.Voltage nextTier = CoreModelTypes.Voltage.getByIndex(nextOrdinal);
            return CompatGregtechCombustion.syncCombustionMachine(node, nextTier) && appliedTier(widget, node, parent, oldTier, nextTier);
        }

        /** Returns null when the change is not a steam one and the electric tier logic should handle it. */
        private static Boolean changeSteamModeTier(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent, int direction, int minIdx, boolean isVanillaCooking) {
            CoreModelTypes.SteamMode curSteam = node.getSteamMode();
            if (curSteam == CoreModelTypes.SteamMode.LOW_PRESSURE) {
                if (direction > 0) {
                    setSteam(node, CoreModelTypes.SteamMode.HIGH_PRESSURE);
                } else if (direction < 0 && isVanillaCooking) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                    node.setMachineIcon(ResourceLocation.tryParse("minecraft:furnace"));
                } else {
                    return false;
                }
                return applied(widget, node, parent);
            }
            if (curSteam == CoreModelTypes.SteamMode.HIGH_PRESSURE) {
                if (direction > 0) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                    setLowestElectric(node, minIdx, isVanillaCooking);
                } else if (direction < 0) {
                    setSteam(node, CoreModelTypes.SteamMode.LOW_PRESSURE);
                } else {
                    return false;
                }
                return applied(widget, node, parent);
            }
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE) {
                if (direction <= 0) return false;
                // supportsSteamMode() is always true here, so this step always goes to low pressure steam.
                setSteam(node, CoreModelTypes.SteamMode.LOW_PRESSURE);
                return applied(widget, node, parent);
            }
            int curIdx = node.getTargetTier() != null ? node.getTargetTier().ordinal() : CoreModelTypes.Voltage.LV.ordinal();
            int lowestAllowedElectric = isVanillaCooking ? CoreModelTypes.Voltage.LV.ordinal() : minIdx;
            if (direction >= 0 || curIdx > lowestAllowedElectric) {
                return null;
            }
            // supportsSteamMode() is always true here, so going below the lowest electric tier means high pressure steam.
            setSteam(node, CoreModelTypes.SteamMode.HIGH_PRESSURE);
            return applied(widget, node, parent);
        }

        private static boolean changeStandardElectricOrTurbineTier(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent, int direction, int minIdx, int maxIdx) {
            int curIdx = node.isLargeTurbine()
                    ? CompatGregtechTurbines.getRotorHolderTier(node).ordinal()
                    : (node.getTargetTier() != null ? node.getTargetTier().ordinal() : CoreModelTypes.Voltage.LV.ordinal());
            int newIdx = curIdx + direction;
            CoreModelTypes.Voltage oldTier = node.getTargetTier();

            if (node.isTurbine() && !node.isMultiblock() && newIdx > CoreModelTypes.Voltage.HV.ordinal()) {
                if (!node.hasMultiblockOption()) return false;
                CoreModelTypes.Voltage newTier = CoreModelTypes.Voltage.getByIndex(newIdx);
                node.setMultiblock(true);
                node.setTargetTier(newTier);
                CompatGregtechTurbines.setRotorHolderTier(node, newTier);
                CompatGregtechTurbines.syncTurbineMachineIcon(node);
                return appliedTier(widget, node, parent, oldTier, newTier);
            }

            if (newIdx < minIdx || newIdx > maxIdx || newIdx == curIdx) {
                return false;
            }

            CoreModelTypes.Voltage newTier = CoreModelTypes.Voltage.getByIndex(newIdx);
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
            CompatGregtechTurbines.syncTurbineMachineIcon(node);
            return appliedTier(widget, node, parent, oldTier, newTier);
        }

        public static void syncSharedFrameHardware(ClientGuiScreen parent, CoreModelNode node) {
            if (parent == null || parent.getGraph() == null) return;
            if (node != null && node.isCompoundNode()) {
                parent.getGraph().syncCompoundParameters(node);
                parent.rebuildWidgets();
            }
            var frame = parent.getGraph().findFrameEnclosingNode(node);
            if (frame != null && frame.isSharedMachineFrame) {
                frame.syncHardwareConfig(node, parent.getGraph());
                parent.rebuildWidgets();
            }
        }

        private static void syncSteamWorkstation(CoreModelNode node, CoreModelTypes.SteamMode mode) {
            if (node.getRecipeCategoryId() == null) return;
            var cap = CoreCatalogCapabilities.INSTANCE.getCapability(node.getRecipeCategoryId());
            if (cap == null) return;
            ResourceLocation ws = mode == CoreModelTypes.SteamMode.LOW_PRESSURE ? cap.lowPressureWorkstation() : cap.highPressureWorkstation();
            if (ws != null) {
                node.setMachineIcon(ws);
            }
        }
    }
}
