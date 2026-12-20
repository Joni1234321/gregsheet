package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
import com.gtceu.calcboard.CoreModelTypes.Build;
import com.gtceu.calcboard.CoreModelNode.Anchoring;
import com.gtceu.calcboard.CoreModelNode.Facing;
import com.gtceu.calcboard.CoreModelTypes.Side;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import static com.gtceu.calcboard.CoreUtil.id;
/** Interactive card widget representing a single GregTech recipe machine node on the canvas. */
public class ClientGuiCard {
    public final CoreModelNode node;
    public final ClientGuiScreen parent;
    public final ClientGuiEditors.Count countEditor;
    private final ClientGuiEditors.Parallel parallelEditor;
    public final ClientGuiEditors.Name nameEditor;
    public final ClientGuiEditors.TargetBatch targetBatchEditor;
    public final ClientGuiWidgets.HiddenPortsPopup hiddenPortsPopup;
    public final ClientRenderCard.TextCache textCache = new ClientRenderCard.TextCache();
    private long lastHeaderClickTime = 0;
    /** Everything the layout depends on; the layout is recomputed only when this changes. */
    private record LayoutKey(double x, double y, int cardW, int cardH, Facing facing, int inCount, int outCount, int hiddenIn, int hiddenOut, int addons, CoreModelTypes.Energy energy, Toggle targetBatch, Toggle module, int circuit, Toggle targetBatchEditing, String countText) {}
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
        boolean targetBatchEditing = targetBatchEditor.editor.isEditing == Toggle.ON;
        String countText = countEditor.getDisplayText();
        LayoutKey key = new LayoutKey(node.posX, node.posY, node.getCardWidth(), node.getCardHeight(), node.facing, node.inputs.size(), node.outputs.size(), node.portVisibility.getHiddenInputIndices().size(), node.portVisibility.getHiddenOutputIndices().size(), node.getAddons().size(), node.getEnergyType(), node.hasTargetBatch() ? Toggle.ON : Toggle.OFF, node.isModule() ? Toggle.ON : Toggle.OFF, node.getCircuitNumber(), targetBatchEditing ? Toggle.ON : Toggle.OFF, countText);
        if (layoutBounds == null || !key.equals(layoutKey)) {
            layoutBounds = ClientGuiLayout.compute(node, Minecraft.getInstance().font.width(countText), targetBatchEditing ? Toggle.ON : Toggle.OFF);
            layoutKey = key;
        }
        return layoutBounds;
    }

    public void invalidateCache() {
        this.layoutBounds = null;
        this.textCache.markDirty();
        if (parent != null) { parent.markSummaryDirty(); }
    }

    public void commitCountEdit() {
        countEditor.commit();
        parallelEditor.commit();
        nameEditor.commitEdit();
        targetBatchEditor.commit();
    }

    public int calculateAutoHeight() { return getLayoutBounds().autoHeight; }
    public int getHeight() { return getLayoutBounds().cardHeight; }

    public float portX(Side side, int index) {
        var port = getLayoutBounds().findPort(side, index);
        if (port != null) return port.anchorX();
        boolean onRight = (side == Side.INPUT) == (node.facing == Facing.FLIPPED);
        if (node.isJunction()) return (float) (node.posX + (onRight ? 32 : 0));
        return (float) (node.posX + (onRight ? node.getCardWidth() - 6 : 6));
    }

    public float portY(Side side, int index) {
        var bounds = getLayoutBounds();
        var port = bounds.findPort(side, index);
        if (port != null) return port.anchorY();
        if (node.isJunction()) return (float) (node.posY + 16);
        return bounds.contentStartY + index * 18 + 8;
    }

    public boolean isPointInside(double canvasMouseX, double canvasMouseY) { return getLayoutBounds().isPointInside(canvasMouseX, canvasMouseY); }
    public int getHoveredInputPortIndex(double canvasMouseX, double canvasMouseY) { return getLayoutBounds().getHoveredInputPortIndex(canvasMouseX, canvasMouseY); }
    public int getHoveredOutputPortIndex(double canvasMouseX, double canvasMouseY) { return getLayoutBounds().getHoveredOutputPortIndex(canvasMouseX, canvasMouseY); }

    public boolean isPortOverlapping(Side side, int index, double minX, double minY, double maxX, double maxY) {
        double[] b = getLayoutBounds().getPortBounds(side, index);
        return b != null && b[0] < maxX && b[2] > minX && b[1] < maxY && b[3] > minY;
    }

    /** Right-clicking a slot offers its options. Junctions have none, so there it only cuts the wires. */
    public void handlePortRightClick(Side side, int portIndex) {
        if (parent != null && parent.openPortMenu(this, side, portIndex)) return;
        hidePortAndDisconnectWires(side, portIndex);
    }

    public void hidePortAndDisconnectWires(Side side, int portIndex) {
        if (parent != null && parent.getGraph() != null) { disconnectPortWires(parent.getGraph(), side, portIndex); }
        if (!node.isJunction()) {
            if (side == Side.INPUT) { node.hideInputPort(portIndex); }
            else { node.hideOutputPort(portIndex); }
        }
        invalidateCache();
        playClickSound(0.9F);
    }

    public boolean isPortWired(Side side, int portIndex) { return parent != null && parent.getGraph() != null && !findPortWires(parent.getGraph(), side, portIndex).isEmpty(); }

    /** Cuts the wires of one slot as a single undo step and keeps the slot visible. */
    public void cutPortWires(Side side, int portIndex) {
        if (parent == null || parent.getGraph() == null) return;
        var cuts = new ArrayList<CoreHistory.Command>();
        for (CoreModelGraph.ConnectionEdge edge : disconnectPortWires(parent.getGraph(), side, portIndex)) { cuts.add(new CoreHistory.DisconnectWire(edge)); }
        if (cuts.isEmpty()) return;
        parent.recordCommand(new CoreHistory.Compound(cuts, "Cut wires"));
        invalidateCache();
    }

    private List<CoreModelGraph.ConnectionEdge> disconnectPortWires(CoreModelGraph graph, Side side, int portIndex) {
        var wires = findPortWires(graph, side, portIndex);
        wires.forEach(graph::removeConnection);
        return wires;
    }

    private List<CoreModelGraph.ConnectionEdge> findPortWires(CoreModelGraph graph, Side side, int portIndex) {
        var wires = new ArrayList<CoreModelGraph.ConnectionEdge>();
        for (CoreModelGraph.ConnectionEdge e : graph.getConnections()) {
            boolean matches = side == Side.INPUT ? e.toNodeId().equals(node.id) && e.inputIndex() == portIndex : e.fromNodeId().equals(node.id) && e.outputIndex() == portIndex;
            if (matches) wires.add(e);
        }
        return wires;
    }

    public void toggleOutputPortVoid(int portIndex) {
        if (portIndex < 0 || portIndex >= node.outputs.size()) return;
        boolean currentlyVoided = node.portVisibility.isOutputPortVoided(portIndex);
        node.setOutputPortVoided(portIndex, currentlyVoided ? Toggle.OFF : Toggle.ON);
        invalidateCache();
        if (!currentlyVoided) { ClientTutorial.INSTANCE.onPortVoidConfigured(); }
        playClickSound(currentlyVoided ? 0.8F : 1.3F);
    }

    public static boolean isVoidToggleModifier() { return Screen.hasControlDown() || Screen.hasAltDown() || Screen.hasShiftDown(); }

    public CoreModelRecipe.Stack getHoveredIngredient(double canvasMouseX, double canvasMouseY) {
        int inIdx = getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
        if (inIdx >= 0 && inIdx < node.inputs.size()) { return node.inputs.get(inIdx); }
        int outIdx = getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
        if (outIdx >= 0 && outIdx < node.outputs.size()) { return node.outputs.get(outIdx); }
        return null;
    }

    public double getInputRate(int index) { return node.getInputSlotRate(index, RateBasis.EFFECTIVE); }
    public double getOutputRate(int index) { return node.getOutputSlotRate(index, RateBasis.EFFECTIVE); }
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) { ClientRenderCard.render(this, graphics, mouseX, mouseY, partialTicks); }
    public boolean changeTier(int direction) { return TierChange.changeTier(this, node, parent, direction); }
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) { return Interaction.mouseScrolled(this, mouseX, mouseY, delta); }
    public boolean mouseClicked(double mouseX, double mouseY, int button) { return Interaction.mouseClicked(this, mouseX, mouseY, button); }

    public boolean checkHeaderDoubleClick(double canvasMouseX, double canvasMouseY) {
        if (!getLayoutBounds().isHeaderHovered(canvasMouseX, canvasMouseY)) return false;
        long now = System.currentTimeMillis();
        if (now - lastHeaderClickTime >= 350) {
            lastHeaderClickTime = now;
            return false;
        }
        commitCountEdit();
        if (node.isModule() && !node.getSubPageId().isEmpty() && parent != null) { parent.openModuleSubPage(node); }
        else if (node.isJunction()) {
            targetBatchEditor.startEditing();
            playClickSound(1.1F);
        }
        else { nameEditor.startEditing(); }
        return true;
    }

    public boolean mouseDragged(double canvasMouseX, double canvasMouseY, int button, double dragX, double dragY) {
        if (button != 0) return false;
        Font font = Minecraft.getInstance().font;
        int x = (int) node.posX;
        if (nameEditor.editor.isEditing == Toggle.ON) {
            int textX = x + (node.getMachineIcon() != null ? 22 : 6) + 2;
            nameEditor.onDrag(font, canvasMouseX, textX);
        }
        else if (countEditor.editor.isEditing == Toggle.ON) { countEditor.onDrag(font, canvasMouseX, x + 54); }
        else if (parallelEditor.editor.isEditing == Toggle.ON) { parallelEditor.onDrag(font, canvasMouseX, x + 6); }
        else if (targetBatchEditor.editor.isEditing == Toggle.ON) { targetBatchEditor.onDrag(font, canvasMouseX, x - 10); }
        else { return false; }
        return true;
    }

    public boolean isAnyEditorActive() { return nameEditor.editor.isEditing == Toggle.ON || countEditor.editor.isEditing == Toggle.ON || parallelEditor.editor.isEditing == Toggle.ON || targetBatchEditor.editor.isEditing == Toggle.ON; }
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) { return nameEditor.keyPressed(keyCode, scanCode, modifiers) || countEditor.keyPressed(keyCode, scanCode, modifiers) || parallelEditor.keyPressed(keyCode, scanCode, modifiers) || targetBatchEditor.keyPressed(keyCode, scanCode, modifiers); }
    public boolean charTyped(char codePoint, int modifiers) { return nameEditor.charTyped(codePoint, modifiers) || countEditor.charTyped(codePoint, modifiers) || parallelEditor.charTyped(codePoint, modifiers) || targetBatchEditor.charTyped(codePoint, modifiers); }
    private static void playClickSound(float pitch) { Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch)); }

    public static final class Interaction {
        private Interaction() {}

        public static boolean mouseClicked(ClientGuiCard widget, double mouseX, double mouseY, int button) {
            CoreModelNode node = widget.node;
            ClientGuiScreen parent = widget.parent;
            if (widget.hiddenPortsPopup.mouseClicked(mouseX, mouseY, button)) { return true; }
            if (!widget.isPointInside(mouseX, mouseY)) {
                widget.commitCountEdit();
                return false;
            }
            if (button == 1 && handlePortRightClick(widget, mouseX, mouseY)) { return true; }
            if (button == 0 && widget.getLayoutBounds().hiddenPortsBadgeBounds.contains(mouseX, mouseY)) {
                widget.hiddenPortsPopup.toggle();
                playClickSound(1.1F);
                return true;
            }
            if (node.isJunction()) { return handleJunctionClick(widget, mouseX, mouseY, button); }
            // Clicking the machine in the middle of the card picks another machine, as in the author's mod.
            if (button == 0 && parent != null && widget.getLayoutBounds().machineIconBounds.contains(mouseX, mouseY)) {
                parent.selectNode(node.id, Toggle.OFF);
                parent.dialogManager.openMachineSelectorDialog(node);
                playClickSound(1.1F);
                return true;
            }
            if (widget.getLayoutBounds().switchBtnBounds.contains(mouseX, mouseY)) {
                if (parent != null) {
                    parent.dialogManager.openRecipeSwitchDialog(node);
                    playClickSound(1.1F);
                }
                return true;
            }
            if (widget.getLayoutBounds().expandBtnBounds.contains(mouseX, mouseY)) { return handleExpandModule(parent, node); }
            if (button == 0 && widget.getLayoutBounds().closeBtnBounds.contains(mouseX, mouseY)) {
                if (parent != null) parent.actionHandler.removeNode(widget);
                return true;
            }
            if (widget.getLayoutBounds().flipBtnBounds.contains(mouseX, mouseY)) {
                Facing oldFacing = node.facing;
                node.facing = oldFacing.other();
                if (parent != null) { parent.recordCommand(new CoreHistory.FlipNodes(node, oldFacing, oldFacing.other())); }
                widget.invalidateCache();
                playClickSound(1.1F);
                return true;
            }
            if (widget.getLayoutBounds().targetBtnBounds.contains(mouseX, mouseY)) { return handleTargetBaseToggle(parent, node); }
            if (handleCountButtonsAndEditors(widget, parent, node, mouseX, mouseY, button)) { return true; }
            return false;
        }

        private static boolean handlePortRightClick(ClientGuiCard widget, double mouseX, double mouseY) {
            int inPort = widget.getHoveredInputPortIndex(mouseX, mouseY);
            if (inPort >= 0) {
                if (Screen.hasShiftDown()) { scaleLoopOnShiftClick(widget, inPort); }
                else { widget.handlePortRightClick(Side.INPUT, inPort); }
                return true;
            }
            int outPort = widget.getHoveredOutputPortIndex(mouseX, mouseY);
            if (outPort >= 0) {
                if (isVoidToggleModifier()) { widget.toggleOutputPortVoid(outPort); }
                else { widget.handlePortRightClick(Side.OUTPUT, outPort); }
                return true;
            }
            return false;
        }

        private static void scaleLoopOnShiftClick(ClientGuiCard widget, int inPort) {
            ClientGuiScreen parent = widget.parent;
            if (parent == null || parent.getGraph() == null) return;
            CoreModelGraph graph = parent.getGraph();
            var stats = graph.getInputPortStats(widget.node, inPort);
            if ((stats != null && stats.recirculating() == Toggle.ON) || CoreSolver.loopOf(graph, widget.node) != null) { parent.actionHandler.scaleLoopToSteadyState(widget.node.id); }
        }

        private static List<CoreModelGraph.ConnectionEdge> edgesTouching(CoreModelGraph graph, Predicate<String> nodeId) {
            var edges = new ArrayList<CoreModelGraph.ConnectionEdge>();
            for (CoreModelGraph.ConnectionEdge e : graph.getConnections()) { if (nodeId.test(e.fromNodeId()) || nodeId.test(e.toNodeId())) edges.add(e); }
            return edges;
        }

        private static boolean handleExpandModule(ClientGuiScreen parent, CoreModelNode node) {
            if (parent == null || parent.getGraph() == null) return true;
            var moduleEdges = edgesTouching(parent.getGraph(), node.id::equals);
            CoreModelGraph sub = node.getSubGraph();
            List<CoreModelNode> subNodes = sub != null ? new ArrayList<>(sub.getNodes()) : Collections.emptyList();
            List<CoreModelGraph.ConnectionEdge> subEdges = sub != null ? new ArrayList<>(sub.getConnections()) : Collections.emptyList();
            List<CoreModelBox> subBoxes = sub != null ? new ArrayList<>(sub.getBoxes()) : Collections.emptyList();
            List<CoreModelBox.Note> subNotes = sub != null ? new ArrayList<>(sub.getStickyNotes()) : Collections.emptyList();
            CoreStoragePages.Page subPage = node.getSubPageId() != null ? CoreStorage.getInstance().pageManager.getPage(node.getSubPageId()).orElse(null) : null;
            if (CoreSolverModules.expandModule(parent.getGraph(), node)) {
                Set<String> subNodeIds = new HashSet<>();
                for (CoreModelNode sn : subNodes) subNodeIds.add(sn.id);
                var restoredEdges = edgesTouching(parent.getGraph(), subNodeIds::contains);
                parent.recordCommand(new CoreHistory.ExpandModule(node, subNodes, restoredEdges, moduleEdges, subBoxes, subNotes, subPage));
                parent.rebuildWidgets();
                parent.markSummaryDirty();
                ClientTutorial.INSTANCE.onModuleExpanded();
                ClientGui.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2F));
            }
            return true;
        }

        public static boolean handleTargetBaseToggle(ClientGuiScreen parent, CoreModelNode node) {
            if (parent == null || parent.getGraph() == null) return true;
            Anchoring now = node.anchoring == Anchoring.FREE ? Anchoring.ANCHOR : Anchoring.FREE;
            parent.recordCommand(createBaseToggleCommand(parent.getGraph().findBaseNode(), node, now));
            parent.getGraph().setBaseNode(now == Anchoring.ANCHOR ? node : null);
            parent.rebuildWidgets();
            parent.markSummaryDirty();
            if (now == Anchoring.ANCHOR) {
                ClientTutorial.INSTANCE.onAnchorConfigured();
                ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.base_set", getBaseDisplayName(node)));
                ClientGui.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            }
            else { ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.base_cleared")); }
            return true;
        }

        /** Also records the machine that loses the marker, so that undo gives it back. */
        private static CoreHistory.Command createBaseToggleCommand(CoreModelNode previousBase, CoreModelNode node, Anchoring now) {
            CoreHistory.Command toggle = CoreHistory.ModifyProperty.baseAnchor(node.id, now == Anchoring.ANCHOR ? Anchoring.FREE : Anchoring.ANCHOR, now);
            if (now == Anchoring.FREE || previousBase == null) return toggle;
            CoreHistory.Command clearPrevious = CoreHistory.ModifyProperty.baseAnchor(previousBase.id, Anchoring.ANCHOR, Anchoring.FREE);
            return new CoreHistory.Compound(List.of(clearPrevious, toggle), "Balance around " + getBaseDisplayName(node));
        }

        private static String getBaseDisplayName(CoreModelNode node) {
            CoreModelRecipe.Stack stack = node.isJunction() ? node.getJunctionIngredient() : null;
            return stack != null ? stack.getDisplayName() : node.name;
        }

        private static boolean handleCountButtonsAndEditors(ClientGuiCard widget, ClientGuiScreen parent, CoreModelNode node, double mouseX, double mouseY, int button) {
            var bounds = widget.getLayoutBounds();
            Font font = Minecraft.getInstance().font;
            if (bounds.countMinusBtnBounds.contains(mouseX, mouseY)) { return adjustMachineCount(widget, parent, node, -1, ClientGui.Safety.isShiftDown() ? Toggle.ON : Toggle.OFF); }
            if (button == 0 && widget.nameEditor.editor.isEditing == Toggle.ON) {
                if (widget.getLayoutBounds().isHeaderHovered(mouseX, mouseY)) {
                    widget.nameEditor.onClick(font, mouseX, (int) node.posX + 5, Screen.hasShiftDown() ? Toggle.ON : Toggle.OFF);
                    return true;
                }
            }
            if (bounds.countBoxBounds.contains(mouseX, mouseY)) {
                if (widget.countEditor.editor.isEditing == Toggle.OFF) { widget.countEditor.startEditing(); }
                else { widget.countEditor.onClick(font, mouseX, bounds.countBoxBounds.x() + 2, ClientGui.Safety.isShiftDown() ? Toggle.ON : Toggle.OFF); }
                return true;
            }
            if (bounds.countPlusBtnBounds.contains(mouseX, mouseY)) { return adjustMachineCount(widget, parent, node, 1, ClientGui.Safety.isShiftDown() ? Toggle.ON : Toggle.OFF); }
            if (bounds.circuitIconBounds.contains(mouseX, mouseY)) {
                playClickSound(1.1F);
                return true;
            }
            return false;
        }

        public static boolean adjustMachineCount(ClientGuiCard widget, ClientGuiScreen parent, CoreModelNode node, int sign, Toggle shift) {
            widget.commitCountEdit();
            double oldVal = node.getMachineCount();
            double step = shift == Toggle.ON ? 0.1 : (sign > 0 ? (oldVal < 1.0 ? 0.05 : 1.0) : (oldVal <= 1.0 ? 0.05 : 1.0));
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
                node.setMachineCount(newVal);
                if (parent != null) {
                    parent.recordCommand(CoreHistory.ModifyProperty.machineCount(node.id, oldVal, newVal));
                    if (node.isCompoundNode()) parent.getGraph().syncCompoundParameters(node);
                    if (node.isCompoundNode() || node.isModule()) parent.rebuildWidgets();
                    parent.markSummaryDirty();
                }
            }
            widget.invalidateCache();
        }

        private static boolean handleJunctionClick(ClientGuiCard widget, double mouseX, double mouseY, int button) {
            CoreModelNode node = widget.node;
            ClientGuiScreen parent = widget.parent;
            if (widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0 || widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0) { return false; }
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
            if (inIdx >= 0 && inIdx < node.inputs.size()) { return handleInputPortScroll(widget, inIdx, delta); }
            if (bounds.countBoxBounds.contains(mouseX, mouseY) && (node.isMachine() || node.isModule())) { return adjustMachineCount(widget, widget.parent, node, delta > 0 ? 1 : -1, ClientGui.Safety.isShiftDown() ? Toggle.ON : Toggle.OFF); }
            return false;
        }

        public static boolean handleInputPortScroll(ClientGuiCard widget, int inIdx, double delta) {
            CoreModelNode node = widget.node;
            ClientGuiScreen parent = widget.parent;
            CoreModelRecipe.Stack in = node.inputs.get(inIdx);
            boolean boilerFluid = in.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(node);
            if (boilerFluid) {
                var allFluids = CompatSteam.Recipes.getAllBoilingFluidInputs();
                if (in.alternatives.size() != allFluids.size() || in.alternatives.stream().anyMatch(id -> !allFluids.contains(id))) { in.setAlternatives(allFluids); }
            }
            if (!in.hasAlternatives()) { return false; }
            ResourceLocation oldAlt = in.id;
            in.cycleAlternative(delta > 0 ? -1 : 1);
            if (boilerFluid) { CompatSteam.Recipes.updateBoilerFluidRecipe(node, in.id); }
            widget.invalidateCache();
            if (parent != null) {
                ResourceLocation newAlt = in.id;
                if (oldAlt != null && !oldAlt.equals(newAlt)) { parent.recordCommand(new CoreHistory.SelectAlternative(node.id, inIdx, Side.INPUT, oldAlt, newAlt)); }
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
            if (CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)) { return false; }
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null && adapter.isBoilerRecipe(node)) {
                CoreModelTypes.BoilerTier[] vals = CoreModelTypes.BoilerTier.values();
                CoreModelTypes.BoilerTier nextTier = vals[(CoreModelTypes.BoilerTier.getBoilerTier(node).ordinal() + direction + vals.length) % vals.length];
                node.setMachineIcon(nextTier.getDefaultIcon());
                node.setMultiblock(nextTier.build);
                if (parent != null) parent.markSummaryDirty();
                widget.invalidateCache();
                return true;
            }
            if (CompatGregtechCombustion.isCombustionFamily(node)) { return changeCombustionTier(widget, node, parent, direction); }
            boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());
            int minIdx = node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : CoreModelTypes.Voltage.ULV.ordinal();
            if (adapter != null && !isVanillaCooking) {
                CoreModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(node);
                if (minWsTier != null) { minIdx = Math.max(minIdx, minWsTier.ordinal()); }
            }
            int maxIdx = CoreModelTypes.Voltage.values().length - 1;
            if (node.isTurbine()) {
                if (node.isMultiblock()) {
                    CoreModelTypes.Voltage baseTier = CompatGregtechTurbines.getTurbineBaseTier(node);
                    if (baseTier != null) { minIdx = Math.max(minIdx, baseTier.ordinal()); }
                }
                else { maxIdx = CoreModelTypes.Voltage.HV.ordinal(); }
            }
            if (!node.isMultiblock() && node.supportsSteamMode()) {
                Boolean steamHandled = changeSteamModeTier(widget, node, parent, direction, minIdx, isVanillaCooking ? Toggle.ON : Toggle.OFF);
                if (steamHandled != null) { return steamHandled; }
            } else if (node.getEnergyType() == CoreModelTypes.Energy.NONE) {
                if (direction <= 0) return false;
                setLowestElectric(node, minIdx, isVanillaCooking ? Toggle.ON : Toggle.OFF);
                return applied(widget, node, parent);
            }
            return changeStandardElectricOrTurbineTier(widget, node, parent, direction, minIdx, maxIdx);
        }

        /** Shared ending of every tier change that worked. */
        private static boolean applied(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent) {
            syncSharedHardware(parent, node);
            if (parent != null) parent.markSummaryDirty();
            widget.invalidateCache();
            return true;
        }

        private static boolean appliedTier(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent, CoreModelTypes.Voltage oldTier, CoreModelTypes.Voltage newTier) {
            syncSharedHardware(parent, node);
            if (parent != null) {
                parent.recordCommand(CoreHistory.ModifyProperty.targetTier(node.id, oldTier, newTier));
                parent.markSummaryDirty();
            }
            widget.invalidateCache();
            return true;
        }

        private static void setLowestElectric(CoreModelNode node, int minIdx, Toggle isVanillaCooking) {
            CoreModelTypes.Voltage lowestElectric = isVanillaCooking == Toggle.ON ? CoreModelTypes.Voltage.LV : CoreModelTypes.Voltage.getByIndex(minIdx);
            node.setTargetTier(lowestElectric);
            ResourceLocation sbWs = node.getWorkstationForTier(lowestElectric);
            if (sbWs != null) { node.setMachineIcon(sbWs); }
            else if (isVanillaCooking == Toggle.ON) { node.setMachineIcon(id("gtceu:lv_electric_furnace")); }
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
            if (nextOrdinal < CompatGregtechCombustion.getMinCombustionTier().ordinal() || nextOrdinal > CompatGregtechCombustion.getMaxCombustionTier().ordinal() || nextOrdinal == curTier.ordinal()) { return false; }
            CoreModelTypes.Voltage nextTier = CoreModelTypes.Voltage.getByIndex(nextOrdinal);
            return CompatGregtechCombustion.syncCombustionMachine(node, nextTier) && appliedTier(widget, node, parent, oldTier, nextTier);
        }

        /** Returns null when the change is not a steam one and the electric tier logic should handle it. */
        private static Boolean changeSteamModeTier(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent, int direction, int minIdx, Toggle isVanillaCooking) {
            CoreModelTypes.SteamMode curSteam = node.getSteamMode();
            if (curSteam == CoreModelTypes.SteamMode.LOW_PRESSURE) {
                if (direction > 0) { setSteam(node, CoreModelTypes.SteamMode.HIGH_PRESSURE); }
                else if (direction < 0 && isVanillaCooking == Toggle.ON) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                    node.setMachineIcon(id("minecraft:furnace"));
                }
                else { return false; }
                return applied(widget, node, parent);
            }
            if (curSteam == CoreModelTypes.SteamMode.HIGH_PRESSURE) {
                if (direction > 0) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                    setLowestElectric(node, minIdx, isVanillaCooking);
                }
                else if (direction < 0) { setSteam(node, CoreModelTypes.SteamMode.LOW_PRESSURE); }
                else { return false; }
                return applied(widget, node, parent);
            }
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE) {
                if (direction <= 0) return false;
                // supportsSteamMode() is always true here, so this step always goes to low pressure steam.
                setSteam(node, CoreModelTypes.SteamMode.LOW_PRESSURE);
                return applied(widget, node, parent);
            }
            int curIdx = node.getTargetTier() != null ? node.getTargetTier().ordinal() : CoreModelTypes.Voltage.LV.ordinal();
            int lowestAllowedElectric = isVanillaCooking == Toggle.ON ? CoreModelTypes.Voltage.LV.ordinal() : minIdx;
            if (direction >= 0 || curIdx > lowestAllowedElectric) { return null; }
            // supportsSteamMode() is always true here, so going below the lowest electric tier means high pressure steam.
            setSteam(node, CoreModelTypes.SteamMode.HIGH_PRESSURE);
            return applied(widget, node, parent);
        }

        private static boolean changeStandardElectricOrTurbineTier(ClientGuiCard widget, CoreModelNode node, ClientGuiScreen parent, int direction, int minIdx, int maxIdx) {
            int curIdx = node.isLargeTurbine() ? CompatGregtechTurbines.getRotorHolderTier(node).ordinal() : (node.getTargetTier() != null ? node.getTargetTier().ordinal() : CoreModelTypes.Voltage.LV.ordinal());
            int newIdx = curIdx + direction;
            CoreModelTypes.Voltage oldTier = node.getTargetTier();
            if (node.isTurbine() && !node.isMultiblock() && newIdx > CoreModelTypes.Voltage.HV.ordinal()) {
                if (!node.hasMultiblockOption()) return false;
                CoreModelTypes.Voltage newTier = CoreModelTypes.Voltage.getByIndex(newIdx);
                node.setMultiblock(Build.MULTIBLOCK);
                node.setTargetTier(newTier);
                CompatGregtechTurbines.setRotorHolderTier(node, newTier);
                CompatGregtechTurbines.syncTurbineMachineIcon(node);
                return appliedTier(widget, node, parent, oldTier, newTier);
            }
            if (newIdx < minIdx || newIdx > maxIdx || newIdx == curIdx) { return false; }
            CoreModelTypes.Voltage newTier = CoreModelTypes.Voltage.getByIndex(newIdx);
            node.setTargetTier(newTier);
            if (node.isLargeTurbine()) { CompatGregtechTurbines.setRotorHolderTier(node, newTier); }
            if (!node.isMultiblock()) {
                ResourceLocation sbWs = node.getWorkstationForTier(newTier);
                if (sbWs != null) { node.setMachineIcon(sbWs); }
            }
            CompatGregtechTurbines.syncTurbineMachineIcon(node);
            return appliedTier(widget, node, parent, oldTier, newTier);
        }

        /** Copies a tier change to the other layers of a compound machine and to the recipes sharing its machine. */
        public static void syncSharedHardware(ClientGuiScreen parent, CoreModelNode node) {
            if (parent == null || parent.getGraph() == null) return;
            if (node != null && node.isCompoundNode()) {
                parent.getGraph().syncCompoundParameters(node);
                parent.rebuildWidgets();
            }
            if (parent.getGraph().isShared(node)) {
                parent.getGraph().syncSharedHardware(node);
                parent.rebuildWidgets();
            }
        }

        private static void syncSteamWorkstation(CoreModelNode node, CoreModelTypes.SteamMode mode) {
            if (node.getRecipeCategoryId() == null) return;
            var cap = CoreCatalogCapabilities.INSTANCE.getCapability(node.getRecipeCategoryId());
            if (cap == null) return;
            ResourceLocation ws = mode == CoreModelTypes.SteamMode.LOW_PRESSURE ? cap.lowPressureWorkstation() : cap.highPressureWorkstation();
            if (ws != null) { node.setMachineIcon(ws); }
        }
    }
}
