package com.gtceu.calcboard;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.common.MinecraftForge;

/**
 * High-level canvas interaction coordinator delegating events to the StateMachine.
 */
public class ClientGuiInput {

    private final ClientGuiScreen screen;
    private final Context ctx;
    private final StateMachine stateMachine;

    public ClientGuiInput(ClientGuiScreen screen) {
        this.screen = screen;
        this.ctx = new Context(screen);
        this.stateMachine = new StateMachine(ctx);
    }

    public StateMachine getStateMachine() {
        return stateMachine;
    }

    public boolean hasQuickAddMarker() {
        return ctx.quickAdd.hasQuickAddMarker();
    }

    public void checkMarkerCursorDistance(double canvasMouseX, double canvasMouseY) {
        ctx.quickAdd.checkMarkerCursorDistance(canvasMouseX, canvasMouseY);
    }

    public double getQuickAddMarkerCanvasX() {
        return ctx.quickAdd.getQuickAddMarkerCanvasX();
    }

    public double getQuickAddMarkerCanvasY() {
        return ctx.quickAdd.getQuickAddMarkerCanvasY();
    }

    public ClientGuiCanvas.Selection getSelectionHandler() {
        return ctx.selection;
    }

    public ClientGuiCanvas.QuickAdd getQuickAddMarkerHandler() {
        return ctx.quickAdd;
    }

    public ClientGuiCanvas.Boxes getFrameHandler() {
        return ctx.frames;
    }

    public ClientGuiWires.Interaction getWireHandler() {
        return ctx.wires;
    }

    public ClientGuiCard getWireStartNode() {
        return ctx.wires.getWireStartNode();
    }

    public int getWireStartPortIdx() {
        return ctx.wires.getWireStartPortIdx();
    }

    public boolean isWireStartInput() {
        return ctx.wires.isWireStartInput();
    }

    public boolean isDraggingWire() {
        return stateMachine.currentState instanceof WireConnecting || ctx.wires.isDraggingWire();
    }

    public ClientGuiCanvas.ContextMenu getContextMenuManager() {
        return ctx.contextMenu;
    }

    public void cancelWireDrag() {
        stateMachine.cancelCurrentInteraction();
        ctx.wires.cancelWireDrag();
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return stateMachine.currentState.onMouseDown(ctx, screen.toCanvasX(mouseX), screen.toCanvasY(mouseY), button);
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double canvasMouseX = screen.toCanvasX(mouseX);
        double canvasMouseY = screen.toCanvasY(mouseY);
        for (ClientGuiCard w : screen.getNodeWidgets()) {
            if (w.isAnyEditorActive() && w.mouseDragged(canvasMouseX, canvasMouseY, button, dragX, dragY)) return true;
        }
        return stateMachine.currentState.onMouseDrag(ctx, canvasMouseX, canvasMouseY, button, dragX, dragY);
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return stateMachine.currentState.onMouseUp(ctx, screen.toCanvasX(mouseX), screen.toCanvasY(mouseY), button);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        boolean handled = ctx.panZoom.handleMouseScrolled(mouseX, mouseY, delta, screen);
        if (handled) ClientTutorial.getInstance().onPanOrZoom();
        return handled;
    }

    public void renderMarquee(GuiGraphics graphics) {
        ctx.selection.renderMarquee(graphics, screen);
    }

    /** True if the board hides this machine inside a folded or embedded box. */
    private static boolean isHidden(ClientGuiScreen screen, ClientGuiCard widget) {
        CoreModelGraph graph = screen.getGraph();
        return graph != null && graph.isNodeInFoldedOrEmbeddedFrame(widget.getNode().getId());
    }

    /** The node, box or note with this id, or null. */
    private static Object findMovable(CoreModelGraph graph, String id) {
        Object found = graph.findNodeById(id);
        if (found == null) found = graph.findFrameById(id);
        if (found == null) found = graph.findStickyNoteById(id);
        return found;
    }

    private static double[] posOf(Object item) {
        if (item instanceof CoreModelNode n) return new double[]{n.getPosX(), n.getPosY()};
        if (item instanceof CoreModelBox f) return new double[]{f.getPosX(), f.getPosY()};
        CoreModelBox.Note note = (CoreModelBox.Note) item;
        return new double[]{note.getPosX(), note.getPosY()};
    }

    private static void setPosOf(Object item, double x, double y) {
        if (item instanceof CoreModelNode n) n.setPos(x, y);
        else if (item instanceof CoreModelBox f) f.setPos(x, y);
        else if (item instanceof CoreModelBox.Note note) note.setPos(x, y);
    }

    /** Shared state for the interaction states: the canvas handlers and what the current gesture started from. */
    public static final class Context {
        final ClientGuiScreen screen;
        final ClientGuiCanvas.PanZoom panZoom = new ClientGuiCanvas.PanZoom();
        final ClientGuiCanvas.Selection selection = new ClientGuiCanvas.Selection();
        final ClientGuiCanvas.QuickAdd quickAdd = new ClientGuiCanvas.QuickAdd();
        final ClientGuiCanvas.Boxes frames = new ClientGuiCanvas.Boxes();
        final ClientGuiCanvas.Notes notes = new ClientGuiCanvas.Notes();
        final ClientGuiWires.Interaction wires = new ClientGuiWires.Interaction();
        final ClientGuiCanvas.ContextMenu contextMenu;
        StateMachine stateMachine;

        final Map<String, double[]> dragStartPositions = new HashMap<>();
        ClientGuiCard draggingNode;
        double lastDragX, lastDragY, dragStartMouseX, dragStartMouseY;

        ClientGuiCard resizingNode;
        double resizeStartX, resizeStartY;
        int origNodeWidth, origNodeHeight, origCardWidth, origCardHeight;

        double rightClickStartMouseX, rightClickStartMouseY, rightClickStartCanvasX, rightClickStartCanvasY;
        boolean potentialRightClick;

        Context(ClientGuiScreen screen) {
            this.screen = screen;
            this.contextMenu = new ClientGuiCanvas.ContextMenu(screen);
        }
    }

    /** A user interaction state on the board canvas. */
    public interface State {
        default void onExit(Context ctx) {}

        default boolean onMouseDown(Context ctx, double canvasX, double canvasY, int button) {
            return false;
        }

        default boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            return false;
        }

        default boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            return false;
        }

        /** Leaving the state runs onExit, which does the cleanup for most states. */
        default void cancel(Context ctx) {
            ctx.stateMachine.returnToIdle();
        }
    }

    /** Switches between the interaction states. */
    public static final class StateMachine {
        private final Context context;
        private final Idle idleState = new Idle();
        private State currentState = idleState;

        StateMachine(Context context) {
            this.context = context;
            context.stateMachine = this;
        }

        void transitionTo(State newState) {
            if (newState == currentState) return;
            currentState.onExit(context);
            currentState = newState;
        }

        public void returnToIdle() {
            transitionTo(idleState);
        }

        void cancelCurrentInteraction() {
            currentState.cancel(context);
            returnToIdle();
        }
    }

    /** Dragging a marquee selection box across the canvas. */
    public static final class BoxSelecting implements State {
        @Override
        public void onExit(Context ctx) {
            ctx.selection.stopBoxSelection();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            if (button != 0 || !ctx.selection.isBoxSelecting()) return false;
            ctx.selection.updateBoxSelection(canvasX, canvasY);
            return true;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0) return false;
            finishMarqueeBoxSelection(ctx);
            ctx.stateMachine.returnToIdle();
            return true;
        }

        private void finishMarqueeBoxSelection(Context ctx) {
            ClientGuiCanvas.Selection handler = ctx.selection;
            ctx.quickAdd.clearQuickAddMarker();
            // A click without a real drag only ends the box; onExit stops it.
            if (Math.abs(handler.getBoxSelectCurX() - handler.getBoxSelectStartX()) <= 6
                    && Math.abs(handler.getBoxSelectCurY() - handler.getBoxSelectStartY()) <= 6) return;

            ClientGuiScreen screen = ctx.screen;
            handler.finishBoxSelection(screen, CalcBoardClient.Safety.isShiftDown());
            boolean onlyNodes = screen.getSelectedNoteIds().isEmpty() && screen.getSelectedFrameIds().isEmpty();
            if (screen.getSelectedNodeIds().size() == 1 && onlyNodes) {
                screen.selectNode(screen.getSelectedNodeIds().iterator().next(), false);
            } else if ((!screen.getSelectedNodeIds().isEmpty() || !onlyNodes) && screen.getNodeInspectorPanel().isPageSettingsMode()) {
                screen.getNodeInspectorPanel().close();
            }
        }
    }

    /** Dragging a box (frame) or a sticky note; its own handler does the work. */
    public static final class ItemInteracting implements State {
        private final boolean note;

        ItemInteracting(boolean note) {
            this.note = note;
        }

        @Override
        public void onExit(Context ctx) {
            ctx.dragStartPositions.clear();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            boolean handled = note
                    ? ctx.notes.handleMouseDragged(canvasX, canvasY, ctx.screen, ctx.lastDragX, ctx.lastDragY, ctx.dragStartPositions)
                    : ctx.frames.handleMouseDragged(canvasX, canvasY, ctx.screen, ctx.lastDragX, ctx.lastDragY, ctx.dragStartPositions);
            if (handled) {
                ctx.lastDragX = canvasX;
                ctx.lastDragY = canvasY;
            }
            return handled;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0) return false;
            boolean handled = note
                    ? ctx.notes.handleMouseReleased(canvasX, canvasY, button, ctx.screen, ctx.dragStartPositions)
                    : ctx.frames.handleMouseReleased(canvasX, canvasY, button, ctx.screen, ctx.dragStartPositions);
            ctx.stateMachine.returnToIdle();
            return handled;
        }
    }

    /** Default state, listening for clicks that start the other states. */
    public static final class Idle implements State {
        @Override
        public void cancel(Context ctx) {
            ctx.selection.stopBoxSelection();
            ctx.wires.cancelWireDrag();
            ctx.panZoom.stopPan();
            ctx.dragStartPositions.clear();
            ctx.draggingNode = null;
            ctx.resizingNode = null;
            ctx.potentialRightClick = false;
        }

        @Override
        public boolean onMouseDown(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.screen;
            if (ctx.contextMenu.isOpen()) {
                if (ctx.contextMenu.mouseClicked(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button)) return true;
                ctx.contextMenu.close();
            }

            if (handleHiddenPortsPopupClick(ctx, canvasX, canvasY, button)
                    || handleNodeWidgetsClick(ctx, canvasX, canvasY, button)
                    || handleFoldedFramePortClick(ctx, canvasX, canvasY, button)
                    || handleEmbeddedFramePortClick(ctx, canvasX, canvasY, button)) {
                return true;
            }

            if (!isPointInsideAnyNode(screen, canvasX, canvasY) && ctx.wires.handleWireClick(canvasX, canvasY, button, screen)) {
                return true;
            }

            boolean onFrame = ctx.frames.handleMouseClicked(canvasX, canvasY, button, screen, ctx.dragStartPositions);
            if (onFrame || ctx.notes.handleMouseClicked(canvasX, canvasY, button, screen, ctx.dragStartPositions)) {
                ctx.lastDragX = canvasX;
                ctx.lastDragY = canvasY;
                ctx.stateMachine.transitionTo(new ItemInteracting(!onFrame));
                return true;
            }

            commitActiveNodeWidgetEdits(screen);

            if (handleQuickAddButtonsClick(ctx, canvasX, canvasY, button)) return true;

            if (button == 0) {
                ctx.quickAdd.clearQuickAddMarker();
                ctx.selection.startBoxSelection(canvasX, canvasY);
                if (!CalcBoardClient.Safety.isShiftDown()) screen.clearSelection();
                ctx.stateMachine.transitionTo(new BoxSelecting());
                return true;
            }

            if (button == 1 || button == 2) {
                double screenX = screen.toScreenX(canvasX);
                double screenY = screen.toScreenY(canvasY);
                ctx.rightClickStartMouseX = screenX;
                ctx.rightClickStartMouseY = screenY;
                ctx.rightClickStartCanvasX = canvasX;
                ctx.rightClickStartCanvasY = canvasY;
                ctx.potentialRightClick = button == 1;
                ctx.panZoom.startPan(screenX, screenY);
                ctx.stateMachine.transitionTo(new Panning());
                return true;
            }
            return false;
        }

        private boolean handleFoldedFramePortClick(Context ctx, double canvasX, double canvasY, int button) {
            CoreModelGraph graph = ctx.screen.getGraph();
            if (graph == null) return false;
            var hit = ClientRenderBox.findHoveredFoldedPort(graph, canvasX, canvasY);
            if (hit == null || hit.port().internalOrigins().isEmpty()) return false;

            if (button == 0) {
                var origin = hit.port().internalOrigins().get(0);
                CoreModelNode originNode = graph.findNodeById(origin.internalNodeId());
                ClientGuiCard originWidget = originNode != null ? ctx.screen.findWidgetForNode(originNode) : null;
                if (originWidget == null) return false;
                ctx.wires.startWireFromFolded(originWidget, origin.internalPortIndex(), hit.isInput(), hit.frame(), hit.portIndex());
                ctx.stateMachine.transitionTo(new WireConnecting());
                return true;
            }
            if (button != 1) return false;
            Set<CoreModelGraph.ConnectionEdge> edges = new HashSet<>();
            for (var origin : hit.port().internalOrigins()) {
                collectPortEdges(graph, origin.internalNodeId(), origin.internalPortIndex(), hit.isInput(), edges);
            }
            return disconnect(ctx.screen, graph, edges);
        }

        private boolean handleEmbeddedFramePortClick(Context ctx, double canvasX, double canvasY, int button) {
            CoreModelGraph graph = ctx.screen.getGraph();
            if (graph == null) return false;
            var hit = ClientRenderPanel.findHoveredEmbeddedPort(graph, canvasX, canvasY);
            if (hit == null || hit.subNode() == null) return false;

            if (button == 0) {
                ClientGuiCard originWidget = ctx.screen.findWidgetForNode(hit.subNode());
                if (originWidget == null) return false;
                ctx.wires.startWireFromEmbedded(originWidget, hit.portIndex(), hit.isInput(), hit.frame());
                ctx.stateMachine.transitionTo(new WireConnecting());
                return true;
            }
            if (button != 1) return false;
            Set<CoreModelGraph.ConnectionEdge> edges = new HashSet<>();
            collectPortEdges(graph, hit.subNode().getId(), hit.portIndex(), hit.isInput(), edges);
            return disconnect(ctx.screen, graph, edges);
        }

        private static void collectPortEdges(CoreModelGraph graph, String nodeId, int portIdx, boolean isInput, Set<CoreModelGraph.ConnectionEdge> out) {
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                boolean matches = isInput
                        ? edge.toNodeId().equals(nodeId) && edge.inputIndex() == portIdx
                        : edge.fromNodeId().equals(nodeId) && edge.outputIndex() == portIdx;
                if (matches) out.add(edge);
            }
        }

        private static boolean disconnect(ClientGuiScreen screen, CoreModelGraph graph, Set<CoreModelGraph.ConnectionEdge> edges) {
            if (edges.isEmpty()) return false;
            for (CoreModelGraph.ConnectionEdge edge : edges) {
                graph.removeConnection(edge);
                screen.recordCommand(new CoreHistoryCommands.DisconnectWire(edge));
            }
            screen.markSummaryDirty();
            screen.getWireRenderer().markDirty();
            ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.disconnect_wire")));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.2F));
            return true;
        }

        private boolean isPointInsideAnyNode(ClientGuiScreen screen, double canvasX, double canvasY) {
            for (ClientGuiCard nw : screen.getNodeWidgets()) {
                if (!isHidden(screen, nw) && nw.isPointInside(canvasX, canvasY)) return true;
            }
            return false;
        }

        private boolean handleHiddenPortsPopupClick(Context ctx, double canvasX, double canvasY, int button) {
            List<ClientGuiCard> nodeWidgets = ctx.screen.getNodeWidgets();
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard widget = nodeWidgets.get(i);
                if (isHidden(ctx.screen, widget)) continue;
                var popup = widget.getHiddenPortsPopup();
                if (popup == null || !popup.isVisible()) continue;
                if (popup.isPointInside(canvasX, canvasY)) return popup.mouseClicked(canvasX, canvasY, button);
                if (button == 0) popup.close();
            }
            return false;
        }

        private boolean handleNodeWidgetsClick(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.screen;
            List<ClientGuiCard> nodeWidgets = screen.getNodeWidgets();
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard widget = nodeWidgets.get(i);
                if (isHidden(screen, widget) || !widget.isPointInside(canvasX, canvasY)) continue;

                if (button == 0) screen.bringNodeToFront(widget.getNode());

                if (ctx.wires.handlePortClick(widget, canvasX, canvasY, button, screen)) {
                    if (ctx.wires.isDraggingWire()) ctx.stateMachine.transitionTo(new WireConnecting());
                    return true;
                }

                if (button == 0 && widget.isResizeHandleHovered(canvasX, canvasY)) {
                    ctx.resizingNode = widget;
                    ctx.resizeStartX = canvasX;
                    ctx.resizeStartY = canvasY;
                    ctx.origNodeWidth = widget.getWidth();
                    ctx.origNodeHeight = widget.getHeight();
                    ctx.origCardWidth = widget.getNode().getCardWidth();
                    ctx.origCardHeight = widget.getNode().getCardHeight();
                    ctx.stateMachine.transitionTo(new NodeResizing());
                    return true;
                }

                if (button == 0 && widget.checkHeaderDoubleClick(canvasX, canvasY)) return true;
                if (widget.mouseClicked(canvasX, canvasY, button)) return true;

                if (button == 0) {
                    String id = widget.getNode().getId();
                    if (CalcBoardClient.Safety.isShiftDown()) {
                        screen.toggleSelectNode(id);
                    } else if (!screen.isNodeSelected(id)) {
                        screen.selectNode(id, false);
                    }
                    if (widget.isHeaderHovered(canvasX, canvasY) && !widget.getNameEditor().isEditing()) {
                        startNodeDrag(ctx, widget, canvasX, canvasY);
                    }
                    return true;
                }
            }
            return false;
        }

        private void startNodeDrag(Context ctx, ClientGuiCard widget, double canvasX, double canvasY) {
            ctx.draggingNode = widget;
            ctx.lastDragX = canvasX;
            ctx.lastDragY = canvasY;
            ctx.dragStartMouseX = canvasX;
            ctx.dragStartMouseY = canvasY;
            ctx.dragStartPositions.clear();

            ClientGuiScreen screen = ctx.screen;
            CoreModelGraph graph = screen.getGraph();
            if (screen.isNodeSelected(widget.getNode().getId())) {
                for (String id : screen.getSelectedNodeIds()) {
                    CoreModelNode n = graph.findNodeById(id);
                    if (n != null) captureNodePositions(ctx, n, graph);
                }
                for (String id : screen.getSelectedNoteIds()) {
                    CoreModelBox.Note note = graph.findStickyNoteById(id);
                    if (note != null) ctx.dragStartPositions.put(note.getId(), posOf(note));
                }
                for (String id : screen.getSelectedFrameIds()) {
                    CoreModelBox frame = graph.findFrameById(id);
                    if (frame != null) ctx.dragStartPositions.put(frame.getId(), posOf(frame));
                }
            } else {
                captureNodePositions(ctx, widget.getNode(), graph);
            }
            ctx.stateMachine.transitionTo(new NodeDragging());
        }

        /** The node, plus its compound siblings and their box, which move with it. */
        private void captureNodePositions(Context ctx, CoreModelNode node, CoreModelGraph graph) {
            ctx.dragStartPositions.put(node.getId(), posOf(node));
            if (!node.isCompoundNode()) return;
            for (CoreModelNode sib : graph.findCompoundSiblingNodes(node.getCompoundGroupId())) {
                ctx.dragStartPositions.put(sib.getId(), posOf(sib));
            }
            CoreModelBox compoundFrame = graph.findCompoundFrame(node.getCompoundGroupId());
            if (compoundFrame != null) ctx.dragStartPositions.put(compoundFrame.getId(), posOf(compoundFrame));
        }

        /** Commits open count edits one by one, stopping at an editor that stays open. */
        private void commitActiveNodeWidgetEdits(ClientGuiScreen screen) {
            while (true) {
                ClientGuiCard active = screen.getNodeWidgets().stream().filter(ClientGuiCard::isAnyEditorActive).findFirst().orElse(null);
                if (active == null) return;
                active.commitCountEdit();
                if (active.isAnyEditorActive()) return;
            }
        }

        /** The quick-add marker's buttons: search, junction, box and note, left to right. */
        private boolean handleQuickAddButtonsClick(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiCanvas.QuickAdd marker = ctx.quickAdd;
            if (button != 0 || !marker.hasQuickAddMarker()) return false;
            double markerX = marker.getQuickAddMarkerCanvasX();
            double markerY = marker.getQuickAddMarkerCanvasY();

            if (handleQuickAddFlyoutClick(ctx, markerX, markerY, canvasX, canvasY)) return true;
            if (canvasY < markerY - 10 || canvasY > markerY + 10) return false;

            if (canvasX >= markerX - 44 && canvasX <= markerX - 24) {
                if (marker.hasQuickAddWireContext()) {
                    ctx.screen.getSearchDialog().openForContextualWire(marker.getQuickAddWireSourceNode(), marker.getQuickAddWirePortIdx(),
                            marker.isQuickAddWireInput(), marker.getQuickAddWireStack(), markerX, markerY, marker.isQuickAddWireShiftAutoRatio());
                } else {
                    ctx.screen.getSearchDialog().openAt(markerX, markerY);
                }
            } else if (canvasX >= markerX - 21 && canvasX <= markerX - 1) {
                if (marker.hasQuickAddWireContext()) {
                    addWiredJunction(ctx, markerX, markerY, null, 0.0);
                    return true;
                }
                ctx.screen.addRerouteNodeAt(markerX, markerY);
            } else if (canvasX >= markerX + 2 && canvasX <= markerX + 22) {
                ctx.screen.createFrameAt(markerX, markerY);
            } else if (canvasX >= markerX + 25 && canvasX <= markerX + 45) {
                ctx.screen.createNoteAt(markerX, markerY);
            } else {
                return false;
            }
            marker.clearQuickAddMarker();
            return true;
        }

        /** The flyout above the junction button when the marker came from a wire: a fixed-rate or an endless junction. */
        private boolean handleQuickAddFlyoutClick(Context ctx, double markerX, double markerY, double canvasX, double canvasY) {
            ClientGuiCanvas.QuickAdd marker = ctx.quickAdd;
            if (!marker.hasQuickAddWireContext() || canvasX < markerX - 21 || canvasX > markerX - 1) return false;
            boolean inSub1 = canvasY >= markerY - 34 && canvasY <= markerY - 14;
            boolean inSub2 = canvasY >= markerY - 58 && canvasY <= markerY - 38;
            if (!inSub1 && !inSub2) return false;

            CoreModelNode srcNode = marker.getQuickAddWireSourceNode();
            int portIdx = marker.getQuickAddWirePortIdx();
            boolean isInput = marker.isQuickAddWireInput();
            CoreModelGraph graph = ctx.screen.getGraph();
            CoreSolver.PortFlowStats stats = graph == null || srcNode == null ? null
                    : isInput ? graph.getInputPortStats(srcNode, portIdx) : graph.getOutputPortStats(srcNode, portIdx);
            double missing = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;
            CoreModelTypes.Supply fixed = isInput ? CoreModelTypes.Supply.FIXED_RATE : CoreModelTypes.Supply.FIXED_DRAIN;
            CoreModelTypes.Supply endless = isInput ? CoreModelTypes.Supply.INFINITE : CoreModelTypes.Supply.VOID_SINK;

            if (missing > 0.0001) {
                if (inSub1) addWiredJunction(ctx, markerX, markerY, fixed, missing);
                else addWiredJunction(ctx, markerX, markerY, endless, 0.0);
                return true;
            }
            if (!inSub1) return false;
            addWiredJunction(ctx, markerX, markerY, endless, 0.0);
            return true;
        }

        /** Adds a junction at the marker wired to the marker's port; mode null keeps the junction's default supply. */
        private void addWiredJunction(Context ctx, double markerX, double markerY, CoreModelTypes.Supply mode, double rate) {
            ClientGuiScreen screen = ctx.screen;
            ClientGuiCanvas.QuickAdd marker = ctx.quickAdd;
            CoreModelNode reroute = CoreModelNode.createReroute(markerX - 16, markerY - 16);
            if (marker.getQuickAddWireStack() != null) reroute.bindRerouteIngredient(marker.getQuickAddWireStack());
            if (mode != null) {
                reroute.setSupplyMode(mode);
                if (mode == CoreModelTypes.Supply.FIXED_RATE) reroute.setExternalSupplyRate(rate);
                else if (mode == CoreModelTypes.Supply.FIXED_DRAIN) reroute.setExternalDrainRate(rate);
            }

            CoreModelGraph graph = screen.getGraph();
            graph.addNode(reroute);
            String srcId = marker.getQuickAddWireSourceNode().getId();
            int portIdx = marker.getQuickAddWirePortIdx();
            if (marker.isQuickAddWireInput()) {
                graph.addConnection(reroute.getId(), 0, srcId, portIdx);
            } else {
                graph.addConnection(srcId, portIdx, reroute.getId(), 0);
            }

            String label = mode == null ? "Add Junction Node" : "Add " + mode.name() + " Junction Node";
            screen.recordCommand(new CoreHistoryCommands.AddNodes(List.of(reroute), List.of(), label));
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Graph.JunctionInserted(graph, null, reroute));
            marker.clearQuickAddMarker();
        }
    }

    /** Dragging one or more machines, boxes and notes across the canvas. */
    public static final class NodeDragging implements State {
        @Override
        public void onExit(Context ctx) {
            ctx.draggingNode = null;
        }

        @Override
        public void cancel(Context ctx) {
            CoreModelGraph graph = ctx.screen.getGraph();
            for (Map.Entry<String, double[]> entry : ctx.dragStartPositions.entrySet()) {
                Object item = findMovable(graph, entry.getKey());
                if (item != null) setPosOf(item, entry.getValue()[0], entry.getValue()[1]);
            }
            ctx.screen.getWireRenderer().markDirty();
            ctx.dragStartPositions.clear();
            ctx.stateMachine.returnToIdle();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            if (ctx.draggingNode == null || button != 0) return false;
            if (CalcBoardClient.Safety.isControlDown() || CoreStorage.getInstance().isGridSnapEnabled()) {
                // Snap the grabbed machine to the grid and move everything else by the same amount from where it started.
                int gridSize = Math.max(16, CoreStorage.getInstance().getGridSnapSize());
                CoreModelNode primary = ctx.draggingNode.getNode();
                double[] start = ctx.dragStartPositions.computeIfAbsent(primary.getId(), k -> posOf(primary));
                double snappedX = Math.round((start[0] + (canvasX - ctx.dragStartMouseX)) / (double) gridSize) * (double) gridSize;
                double snappedY = Math.round((start[1] + (canvasY - ctx.dragStartMouseY)) / (double) gridSize) * (double) gridSize;
                moveAll(ctx, snappedX - start[0], snappedY - start[1], true);
            } else {
                moveAll(ctx, canvasX - ctx.lastDragX, canvasY - ctx.lastDragY, false);
            }
            ctx.lastDragX = canvasX;
            ctx.lastDragY = canvasY;
            ctx.screen.getWireRenderer().markDirty();
            return true;
        }

        /** Moves every dragged item by the delta, from its start position or from where it is now. */
        private void moveAll(Context ctx, double deltaX, double deltaY, boolean fromStart) {
            CoreModelGraph graph = ctx.screen.getGraph();
            for (Map.Entry<String, double[]> entry : ctx.dragStartPositions.entrySet()) {
                Object item = findMovable(graph, entry.getKey());
                if (item == null) continue;
                double[] base = fromStart ? entry.getValue() : posOf(item);
                setPosOf(item, base[0] + deltaX, base[1] + deltaY);
            }
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0 || ctx.draggingNode == null) return false;
            recordDragMoveCommand(ctx);
            ctx.stateMachine.returnToIdle();
            return true;
        }

        private void recordDragMoveCommand(Context ctx) {
            if (ctx.dragStartPositions.isEmpty()) return;
            Map<String, double[]> nodeDeltas = new HashMap<>();
            Map<String, double[]> noteDeltas = new HashMap<>();
            Map<String, double[]> frameDeltas = new HashMap<>();
            CoreModelGraph graph = ctx.screen.getGraph();

            for (Map.Entry<String, double[]> entry : ctx.dragStartPositions.entrySet()) {
                Object item = findMovable(graph, entry.getKey());
                if (item == null) continue;
                double[] now = posOf(item);
                double dx = now[0] - entry.getValue()[0];
                double dy = now[1] - entry.getValue()[1];
                if (Math.abs(dx) <= 0.001 && Math.abs(dy) <= 0.001) continue;
                Map<String, double[]> target = item instanceof CoreModelNode ? nodeDeltas : item instanceof CoreModelBox ? frameDeltas : noteDeltas;
                target.put(entry.getKey(), new double[]{dx, dy});
            }

            if (!nodeDeltas.isEmpty() || !noteDeltas.isEmpty() || !frameDeltas.isEmpty()) {
                ctx.screen.recordCommand(new CoreHistoryCommands.MoveComponents(nodeDeltas, noteDeltas, frameDeltas));
            }
            ctx.dragStartPositions.clear();
        }
    }

    /** Dragging a machine card's resize handle. */
    public static final class NodeResizing implements State {
        @Override
        public void onExit(Context ctx) {
            ctx.resizingNode = null;
        }

        @Override
        public void cancel(Context ctx) {
            ClientGuiCard resizingNode = ctx.resizingNode;
            if (resizingNode != null) {
                resizingNode.getNode().setCardWidth(ctx.origCardWidth);
                resizingNode.getNode().setCardHeight(ctx.origCardHeight);
                resizingNode.getTextCache().markDirty();
                ctx.screen.getWireRenderer().markDirty();
            }
            ctx.stateMachine.returnToIdle();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            ClientGuiCard resizingNode = ctx.resizingNode;
            if (resizingNode == null || button != 0) return false;

            double origX = resizingNode.getNode().getPosX();
            double origY = resizingNode.getNode().getPosY();
            double rawDeltaX = canvasX - ctx.resizeStartX;
            double rawDeltaY = canvasY - ctx.resizeStartY;
            double newWidth = ctx.origNodeWidth + rawDeltaX;
            double newHeight = ctx.origNodeHeight + rawDeltaY;
            if (CalcBoardClient.Safety.isControlDown() || CoreStorage.getInstance().isGridSnapEnabled()) {
                // Snap the card's right and bottom edges to the grid.
                int gridSize = Math.max(16, CoreStorage.getInstance().getGridSnapSize());
                newWidth = Math.round((origX + ctx.origNodeWidth + rawDeltaX) / (double) gridSize) * (double) gridSize - origX;
                newHeight = Math.round((origY + ctx.origNodeHeight + rawDeltaY) / (double) gridSize) * (double) gridSize - origY;
            }
            resizingNode.getNode().setCardWidth((int) Math.min(500, newWidth));
            resizingNode.getNode().setCardHeight((int) Math.max(resizingNode.calculateAutoHeight(), Math.min(600, newHeight)));
            return true;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0 || ctx.resizingNode == null) return false;
            ctx.resizingNode.getTextCache().markDirty();
            ctx.screen.getWireRenderer().markDirty();
            ctx.stateMachine.returnToIdle();
            return true;
        }
    }

    /** Dragging with the right or middle button to pan; a right click without moving opens the menu. */
    public static final class Panning implements State {
        @Override
        public void onExit(Context ctx) {
            ctx.panZoom.stopPan();
            ctx.potentialRightClick = false;
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            ClientGuiScreen screen = ctx.screen;
            if (ctx.panZoom.handleMouseDragged(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button, screen)) return true;
            if (ctx.panZoom.isPanning() && (button == 1 || button == 2)) {
                screen.setPanX(screen.getPanX() + dx);
                screen.setPanY(screen.getPanY() + dy);
                ClientTutorial.getInstance().onPanOrZoom();
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 1 && button != 2) return false;
            if (button == 1 && ctx.potentialRightClick) {
                ctx.potentialRightClick = false;
                double screenX = ctx.screen.toScreenX(canvasX);
                double screenY = ctx.screen.toScreenY(canvasY);
                if (Math.hypot(screenX - ctx.rightClickStartMouseX, screenY - ctx.rightClickStartMouseY) < 4.5) {
                    openAppropriateContextMenu(ctx, screenX, screenY, ctx.rightClickStartCanvasX, ctx.rightClickStartCanvasY);
                }
            }
            ctx.stateMachine.returnToIdle();
            return true;
        }

        private void openAppropriateContextMenu(Context ctx, double mouseX, double mouseY, double canvasX, double canvasY) {
            ClientGuiScreen screen = ctx.screen;
            if (screen.findHoveredWire(canvasX, canvasY, 8.0) != null) return;

            boolean multi = screen.getSelectedNodeIds().size() > 1;
            List<ClientGuiCard> nodeWidgets = screen.getNodeWidgets();
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard nw = nodeWidgets.get(i);
                if (!nw.isPointInside(canvasX, canvasY)) continue;
                if (multi && screen.isNodeSelected(nw.getNode().getId())) {
                    ctx.contextMenu.openForSelection(mouseX, mouseY);
                } else {
                    ctx.contextMenu.openForNode(mouseX, mouseY, nw);
                }
                return;
            }

            if (multi && isInsideSelectionBounds(screen, canvasX, canvasY)) {
                ctx.contextMenu.openForSelection(mouseX, mouseY);
            } else {
                ctx.contextMenu.openForCanvas(mouseX, mouseY, canvasX, canvasY);
            }
        }

        private boolean isInsideSelectionBounds(ClientGuiScreen screen, double canvasX, double canvasY) {
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            for (ClientGuiCard nw : screen.getNodeWidgets()) {
                if (!screen.isNodeSelected(nw.getNode().getId())) continue;
                minX = Math.min(minX, nw.getNode().getPosX());
                minY = Math.min(minY, nw.getNode().getPosY());
                maxX = Math.max(maxX, nw.getNode().getPosX() + nw.getWidth());
                maxY = Math.max(maxY, nw.getNode().getPosY() + nw.getHeight());
            }
            return canvasX >= minX && canvasX <= maxX && canvasY >= minY && canvasY <= maxY;
        }
    }

    /** Dragging a wire from a slot. */
    public static final class WireConnecting implements State {
        @Override
        public void onExit(Context ctx) {
            if (ctx.wires.isDraggingWire()) ctx.wires.cancelWireDrag();
        }

        @Override
        public void cancel(Context ctx) {
            ctx.wires.cancelWireDrag();
            ctx.stateMachine.returnToIdle();
        }

        @Override
        public boolean onMouseDown(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 1) return false;
            cancel(ctx);
            return true;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0) return false;
            ClientGuiScreen screen = ctx.screen;
            boolean handled = ctx.wires.handleWireReleased(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button, screen, ctx.quickAdd);
            ctx.stateMachine.returnToIdle();
            return handled;
        }
    }
}
