package com.gtceu.calcboard;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * High-level canvas interaction coordinator delegating events to the StateMachine.
 */
public class ClientGuiInput {

    private final ClientGuiScreen screen;

    private final ClientGuiCanvas.PanZoom panZoomHandler = new ClientGuiCanvas.PanZoom();
    private final ClientGuiCanvas.Selection selectionHandler = new ClientGuiCanvas.Selection();
    private final ClientGuiCanvas.QuickAdd quickAddMarkerHandler = new ClientGuiCanvas.QuickAdd();
    private final ClientGuiCanvas.Boxes frameHandler = new ClientGuiCanvas.Boxes();
    private final ClientGuiCanvas.Notes noteHandler = new ClientGuiCanvas.Notes();
    private final ClientGuiWires.Interaction wireHandler = new ClientGuiWires.Interaction();
    private final ClientGuiCanvas.ContextMenu contextMenuManager;

    private final Context context;
    private final StateMachine stateMachine;

    public ClientGuiInput(ClientGuiScreen screen) {
        this.screen = screen;
        this.contextMenuManager = new ClientGuiCanvas.ContextMenu(screen);

        this.context = new Context(
                screen,
                this,
                panZoomHandler,
                selectionHandler,
                quickAddMarkerHandler,
                frameHandler,
                noteHandler,
                wireHandler,
                contextMenuManager
        );
        this.stateMachine = new StateMachine(context);
    }

    public StateMachine getStateMachine() {
        return stateMachine;
    }

    public Context getContext() {
        return context;
    }

    public boolean hasQuickAddMarker() {
        return quickAddMarkerHandler.hasQuickAddMarker();
    }

    public void checkMarkerCursorDistance(double canvasMouseX, double canvasMouseY) {
        quickAddMarkerHandler.checkMarkerCursorDistance(canvasMouseX, canvasMouseY);
    }

    public double getQuickAddMarkerCanvasX() {
        return quickAddMarkerHandler.getQuickAddMarkerCanvasX();
    }

    public double getQuickAddMarkerCanvasY() {
        return quickAddMarkerHandler.getQuickAddMarkerCanvasY();
    }

    public boolean hasQuickAddWireContext() {
        return quickAddMarkerHandler.hasQuickAddWireContext();
    }

    public void clearQuickAddMarker() {
        quickAddMarkerHandler.clearQuickAddMarker();
    }

    public ClientGuiCanvas.PanZoom getPanZoomHandler() {
        return panZoomHandler;
    }

    public ClientGuiCanvas.Selection getSelectionHandler() {
        return selectionHandler;
    }

    public ClientGuiCanvas.QuickAdd getQuickAddMarkerHandler() {
        return quickAddMarkerHandler;
    }

    public ClientGuiCanvas.Boxes getFrameHandler() {
        return frameHandler;
    }

    public ClientGuiCanvas.Notes getNoteHandler() {
        return noteHandler;
    }

    public ClientGuiWires.Interaction getWireHandler() {
        return wireHandler;
    }

    public ClientGuiNode getWireStartNode() {
        return wireHandler.getWireStartNode();
    }

    public int getWireStartPortIdx() {
        return wireHandler.getWireStartPortIdx();
    }

    public boolean isWireStartInput() {
        return wireHandler.isWireStartInput();
    }

    public boolean isDraggingWire() {
        return stateMachine.isInState(WireConnecting.class) || wireHandler.isDraggingWire();
    }

    public boolean isPanning() {
        return stateMachine.isInState(Panning.class) || panZoomHandler.isPanning();
    }

    public ClientGuiCanvas.ContextMenu getContextMenuManager() {
        return contextMenuManager;
    }

    public void cancelWireDrag() {
        stateMachine.cancelCurrentInteraction();
        wireHandler.cancelWireDrag();
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double canvasMouseX = screen != null ? screen.toCanvasX(mouseX) : mouseX;
        double canvasMouseY = screen != null ? screen.toCanvasY(mouseY) : mouseY;
        return stateMachine.dispatchMouseDown(canvasMouseX, canvasMouseY, button);
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double canvasMouseX = screen != null ? screen.toCanvasX(mouseX) : mouseX;
        double canvasMouseY = screen != null ? screen.toCanvasY(mouseY) : mouseY;

        if (screen != null) {
            for (ClientGuiNode w : screen.getNodeWidgets()) {
                if (w.isAnyEditorActive() && w.mouseDragged(canvasMouseX, canvasMouseY, button, dragX, dragY)) {
                    return true;
                }
            }
        }

        return stateMachine.dispatchMouseDrag(canvasMouseX, canvasMouseY, button, dragX, dragY);
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        double canvasMouseX = screen != null ? screen.toCanvasX(mouseX) : mouseX;
        double canvasMouseY = screen != null ? screen.toCanvasY(mouseY) : mouseY;
        return stateMachine.dispatchMouseUp(canvasMouseX, canvasMouseY, button);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        boolean handled = panZoomHandler.handleMouseScrolled(mouseX, mouseY, delta, screen);
        if (handled) {
            ClientTutorial.getInstance().onPanOrZoom();
        }
        return handled;
    }

    public void renderMarquee(GuiGraphics graphics) {
        selectionHandler.renderMarquee(graphics, screen);
    }

    public void renderWireDrag(GuiGraphics graphics, double mouseX, double mouseY) {
        wireHandler.renderWireDrag(graphics, screen, mouseX, mouseY);
    }

    /**
     * State active while dragging a marquee selection box across the canvas.
     */
    public static final class BoxSelecting implements State {

        public static final String STATE_NAME = "BOX_SELECTING";

        @Override
        public String getStateName() {
            return STATE_NAME;
        }

        @Override
        public void onExit(Context ctx) {
            ctx.getSelectionHandler().stopBoxSelection();
        }

        @Override
        public void cancel(Context ctx) {
            ctx.getSelectionHandler().stopBoxSelection();
            ctx.getStateMachine().returnToIdle();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            if (button == 0 && ctx.getSelectionHandler().isBoxSelecting()) {
                ctx.getSelectionHandler().updateBoxSelection(canvasX, canvasY);
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button == 0) {
                finishMarqueeBoxSelection(ctx);
                ctx.getStateMachine().returnToIdle();
                return true;
            }
            return false;
        }

        @Override
        public boolean onKeyPressed(Context ctx, int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancel(ctx);
                return true;
            }
            return false;
        }

        @Override
        public void renderOverlay(Context ctx, GuiGraphics graphics, float partialTicks) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen != null) {
                ctx.getSelectionHandler().renderMarquee(graphics, screen);
            }
        }

        private void finishMarqueeBoxSelection(Context ctx) {
            ClientGuiCanvas.Selection handler = ctx.getSelectionHandler();
            double minX = Math.min(handler.getBoxSelectStartX(), handler.getBoxSelectCurX());
            double maxX = Math.max(handler.getBoxSelectStartX(), handler.getBoxSelectCurX());
            double minY = Math.min(handler.getBoxSelectStartY(), handler.getBoxSelectCurY());
            double maxY = Math.max(handler.getBoxSelectStartY(), handler.getBoxSelectCurY());

            ctx.getQuickAddMarkerHandler().clearQuickAddMarker();
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) {
                handler.stopBoxSelection();
                return;
            }

            boolean isDrag = Math.abs(maxX - minX) > 6 || Math.abs(maxY - minY) > 6;
            if (!isDrag) {
                handler.stopBoxSelection();
                return;
            }

            handler.finishBoxSelection(screen, com.gtceu.calcboard.CalcBoardClient.Safety.isShiftDown());
            reconcileInspectorAfterBoxSelection(screen);
        }

        private void reconcileInspectorAfterBoxSelection(ClientGuiScreen screen) {
            if (screen.getSelectedNodeIds().size() == 1 && screen.getSelectedNoteIds().isEmpty() && screen.getSelectedFrameIds().isEmpty()) {
                String singleId = screen.getSelectedNodeIds().iterator().next();
                screen.selectNode(singleId, false);
                return;
            }
            boolean hasMultiSelection = !screen.getSelectedNodeIds().isEmpty() || !screen.getSelectedNoteIds().isEmpty() || !screen.getSelectedFrameIds().isEmpty();
            if (hasMultiSelection && screen.getNodeInspectorPanel() != null && screen.getNodeInspectorPanel().isPageSettingsMode()) {
                screen.getNodeInspectorPanel().close();
            }
        }
    }

    /**
     * State active while interacting with or dragging canvas group frames.
     */
    public static final class FrameInteracting implements State {

        public static final String STATE_NAME = "FRAME_INTERACTING";

        @Override
        public String getStateName() {
            return STATE_NAME;
        }

        @Override
        public void onExit(Context ctx) {
            ctx.getDragStartPositions().clear();
        }

        @Override
        public void cancel(Context ctx) {
            ctx.getDragStartPositions().clear();
            ctx.getStateMachine().returnToIdle();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return false;
            boolean handled = ctx.getFrameHandler().handleMouseDragged(
                    canvasX, canvasY, screen, ctx.getLastDragCanvasX(), ctx.getLastDragCanvasY(), ctx.getDragStartPositions());
            if (handled) {
                ctx.setLastDragCanvasX(canvasX);
                ctx.setLastDragCanvasY(canvasY);
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button == 0) {
                ClientGuiScreen screen = ctx.getScreen();
                boolean handled = ctx.getFrameHandler().handleMouseReleased(
                        canvasX, canvasY, button, screen, ctx.getDragStartPositions());
                ctx.getStateMachine().returnToIdle();
                return handled;
            }
            return false;
        }

        @Override
        public boolean onKeyPressed(Context ctx, int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancel(ctx);
                return true;
            }
            return false;
        }
    }

    /**
     * Default canvas state when idle, listening for click/hover gestures to trigger state transitions.
     */
    public static final class Idle implements State {

        public static final String STATE_NAME = "IDLE";

        @Override
        public String getStateName() {
            return STATE_NAME;
        }

        @Override
        public void cancel(Context ctx) {
            ctx.getSelectionHandler().stopBoxSelection();
            ctx.getWireHandler().cancelWireDrag();
            ctx.getPanZoomHandler().stopPan();
            ctx.getDragStartPositions().clear();
            ctx.setDraggingNode(null);
            ctx.setResizingNode(null);
            ctx.setPotentialRightClick(false);
        }

        @Override
        public boolean onMouseDown(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.getScreen();
            if (ctx.getContextMenuManager().isOpen()) {
                if (screen != null && ctx.getContextMenuManager().mouseClicked(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button)) {
                    return true;
                }
                ctx.getContextMenuManager().close();
            }

            if (handleHiddenPortsPopupClick(ctx, canvasX, canvasY, button)) {
                return true;
            }

            if (handleNodeWidgetsClick(ctx, canvasX, canvasY, button)) {
                return true;
            }

            if (handleFoldedFramePortClick(ctx, canvasX, canvasY, button)) {
                return true;
            }

            if (handleEmbeddedFramePortClick(ctx, canvasX, canvasY, button)) {
                return true;
            }

            if (screen != null && !isPointInsideAnyNode(ctx, canvasX, canvasY)
                    && ctx.getWireHandler().handleWireClick(canvasX, canvasY, button, screen)) {
                return true;
            }

            if (screen != null && ctx.getFrameHandler().handleMouseClicked(canvasX, canvasY, button, screen, ctx.getDragStartPositions())) {
                ctx.setLastDragCanvasX(canvasX);
                ctx.setLastDragCanvasY(canvasY);
                ctx.getStateMachine().transitionTo(new FrameInteracting());
                return true;
            }

            if (screen != null && ctx.getNoteHandler().handleMouseClicked(canvasX, canvasY, button, screen, ctx.getDragStartPositions())) {
                ctx.setLastDragCanvasX(canvasX);
                ctx.setLastDragCanvasY(canvasY);
                ctx.getStateMachine().transitionTo(new NoteInteracting());
                return true;
            }

            commitActiveNodeWidgetEdits(ctx);

            if (handleQuickAddButtonsClick(ctx, canvasX, canvasY, button)) {
                return true;
            }

            if (button == 0) {
                return handleEmptySpaceClick(ctx, canvasX, canvasY);
            }

            if (button == 1 || button == 2) {
                double screenX = screen != null ? screen.toScreenX(canvasX) : canvasX;
                double screenY = screen != null ? screen.toScreenY(canvasY) : canvasY;
                ctx.setRightClickStartMouseX(screenX);
                ctx.setRightClickStartMouseY(screenY);
                ctx.setRightClickStartCanvasX(canvasX);
                ctx.setRightClickStartCanvasY(canvasY);
                ctx.setPotentialRightClick(button == 1);
                ctx.getPanZoomHandler().startPan(screenX, screenY);
                ctx.getStateMachine().transitionTo(new Panning());
                return true;
            }

            return false;
        }

        private boolean handleFoldedFramePortClick(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return false;
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            var hit = com.gtceu.calcboard.ClientRenderBox.findHoveredFoldedPort(graph, canvasX, canvasY);
            if (hit == null || hit.port().internalOrigins().isEmpty()) return false;


            if (button == 0) {
                return startFoldedPortWireDrag(ctx, screen, graph, hit);
            } else if (button == 1) {
                return disconnectFoldedPortEdges(screen, graph, hit);
            }
            return false;
        }

        private boolean startFoldedPortWireDrag(
                Context ctx,
                ClientGuiScreen screen,
                ApiModelGraph graph,
                com.gtceu.calcboard.ClientRenderBox.FoldedPortHit hit
        ) {
            var origin = hit.port().internalOrigins().get(0);
            ApiModelNode originNode = graph.findNodeById(origin.internalNodeId());
            if (originNode == null) return false;

            ClientGuiNode originWidget = screen.findWidgetForNode(originNode);
            if (originWidget == null) return false;

            ctx.getWireHandler().startWireFromFolded(originWidget, origin.internalPortIndex(), hit.isInput(), hit.frame(), hit.portIndex());
            ctx.getStateMachine().transitionTo(new WireConnecting());
            return true;
        }

        private boolean disconnectFoldedPortEdges(
                ClientGuiScreen screen,
                ApiModelGraph graph,
                com.gtceu.calcboard.ClientRenderBox.FoldedPortHit hit
        ) {
            Set<ApiModelGraph.ConnectionEdge> toDisconnect = collectFoldedPortEdges(graph, hit);
            if (toDisconnect.isEmpty()) return false;

            for (ApiModelGraph.ConnectionEdge edge : toDisconnect) {
                graph.removeConnection(edge);
                screen.recordCommand(new ApiHistoryCommands.DisconnectWire(edge));
            }
            screen.markSummaryDirty();
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
            ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.disconnect_wire")));
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.2F));
            }
            return true;
        }

        private Set<ApiModelGraph.ConnectionEdge> collectFoldedPortEdges(
                ApiModelGraph graph,
                com.gtceu.calcboard.ClientRenderBox.FoldedPortHit hit
        ) {
            Set<ApiModelGraph.ConnectionEdge> toDisconnect = new HashSet<>();
            for (var origin : hit.port().internalOrigins()) {
                for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                    boolean matches = hit.isInput()
                            ? (edge.toNodeId().equals(origin.internalNodeId()) && edge.inputIndex() == origin.internalPortIndex())
                            : (edge.fromNodeId().equals(origin.internalNodeId()) && edge.outputIndex() == origin.internalPortIndex());
                    if (matches) {
                        toDisconnect.add(edge);
                    }
                }
            }
            return toDisconnect;
        }

        private boolean handleEmbeddedFramePortClick(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return false;
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            var hit = com.gtceu.calcboard.ClientRenderPanel.findHoveredEmbeddedPort(graph, canvasX, canvasY);
            if (hit == null || hit.subNode() == null) return false;


            if (button == 0) {
                return startEmbeddedPortWireDrag(ctx, screen, hit);
            } else if (button == 1) {
                return disconnectEmbeddedPortEdges(screen, graph, hit);
            }
            return false;
        }

        private boolean startEmbeddedPortWireDrag(
                Context ctx,
                ClientGuiScreen screen,
                com.gtceu.calcboard.ClientRenderPanel.EmbeddedPortHit hit
        ) {
            ClientGuiNode originWidget = screen.findWidgetForNode(hit.subNode());
            if (originWidget == null) return false;

            ctx.getWireHandler().startWireFromEmbedded(originWidget, hit.portIndex(), hit.isInput(), hit.frame());
            ctx.getStateMachine().transitionTo(new WireConnecting());
            return true;
        }

        private boolean disconnectEmbeddedPortEdges(
                ClientGuiScreen screen,
                ApiModelGraph graph,
                com.gtceu.calcboard.ClientRenderPanel.EmbeddedPortHit hit
        ) {
            Set<ApiModelGraph.ConnectionEdge> toDisconnect = collectEmbeddedPortEdges(graph, hit);
            if (toDisconnect.isEmpty()) return false;

            for (ApiModelGraph.ConnectionEdge edge : toDisconnect) {
                graph.removeConnection(edge);
                screen.recordCommand(new ApiHistoryCommands.DisconnectWire(edge));
            }
            screen.markSummaryDirty();
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
            ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.disconnect_wire")));
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.2F));
            }
            return true;
        }

        private Set<ApiModelGraph.ConnectionEdge> collectEmbeddedPortEdges(
                ApiModelGraph graph,
                com.gtceu.calcboard.ClientRenderPanel.EmbeddedPortHit hit
        ) {
            Set<ApiModelGraph.ConnectionEdge> edges = new HashSet<>();
            String nodeId = hit.subNode().getId();
            int portIdx = hit.portIndex();
            boolean isInput = hit.isInput();

            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                boolean matches = isInput
                        ? (edge.toNodeId().equals(nodeId) && edge.inputIndex() == portIdx)
                        : (edge.fromNodeId().equals(nodeId) && edge.outputIndex() == portIdx);
                if (matches) {
                    edges.add(edge);
                }
            }
            return edges;
        }

        private boolean isPointInsideAnyNode(Context ctx, double canvasX, double canvasY) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return false;
            for (ClientGuiNode nw : screen.getNodeWidgets()) {
                if (screen.getGraph() != null && screen.getGraph().isNodeInFoldedOrEmbeddedFrame(nw.getNode().getId())) {
                    continue;
                }
                if (nw.isPointInside(canvasX, canvasY)) {
                    return true;
                }
            }
            return false;
        }

        private boolean handleHiddenPortsPopupClick(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return false;
            List<ClientGuiNode> nodeWidgets = screen.getNodeWidgets();
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiNode widget = nodeWidgets.get(i);
                if (screen.getGraph() != null && screen.getGraph().isNodeInFoldedOrEmbeddedFrame(widget.getNode().getId())) {
                    continue;
                }
                var popup = widget.getHiddenPortsPopup();
                if (popup == null || !popup.isVisible()) continue;

                if (popup.isPointInside(canvasX, canvasY)) {
                    return popup.mouseClicked(canvasX, canvasY, button);
                }
                if (button == 0) {
                    popup.close();
                }
            }
            return false;
        }

        private boolean handleNodeWidgetsClick(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return false;
            List<ClientGuiNode> nodeWidgets = screen.getNodeWidgets();
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiNode widget = nodeWidgets.get(i);
                if (screen.getGraph() != null && screen.getGraph().isNodeInFoldedOrEmbeddedFrame(widget.getNode().getId())) {
                    continue;
                }
                if (!widget.isPointInside(canvasX, canvasY)) continue;

                if (button == 0) {
                    screen.bringNodeToFront(widget.getNode());
                }

                if (ctx.getWireHandler().handlePortClick(widget, canvasX, canvasY, button, screen)) {
                    if (ctx.getWireHandler().isDraggingWire()) {
                        ctx.getStateMachine().transitionTo(new WireConnecting());
                    }
                    return true;
                }

                if (button == 0 && widget.isResizeHandleHovered(canvasX, canvasY)) {
                    return startNodeResize(ctx, widget, canvasX, canvasY);
                }

                if (button == 0 && widget.checkHeaderDoubleClick(canvasX, canvasY)) {
                    return true;
                }

                if (widget.mouseClicked(canvasX, canvasY, button)) {
                    return true;
                }

                if (button == 0) {
                    handleNodeSelectionClick(ctx, widget);
                }

                if (widget.isHeaderHovered(canvasX, canvasY) && button == 0 && !widget.getNameEditor().isEditing()) {
                    startNodeDrag(ctx, widget, canvasX, canvasY);
                    return true;
                }
                if (button == 0) {
                    return true;
                }
            }
            return false;
        }

        private boolean startNodeResize(Context ctx, ClientGuiNode widget, double canvasX, double canvasY) {
            ClientGuiScreen screen = ctx.getScreen();
            ctx.setResizingNode(widget);
            ctx.setResizeStartCanvasX(canvasX);
            ctx.setResizeStartCanvasY(canvasY);
            ctx.setOrigNodeWidth(widget.getWidth());
            ctx.setOrigNodeHeight(widget.getHeight());
            ctx.setOrigCardWidth(widget.getNode().getCardWidth());
            ctx.setOrigCardHeight(widget.getNode().getCardHeight());
            ctx.getStateMachine().transitionTo(new NodeResizing());
            return true;
        }

        private void handleNodeSelectionClick(Context ctx, ClientGuiNode widget) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;
            boolean shift = isShiftDown();
            if (shift) {
                screen.toggleSelectNode(widget.getNode().getId());
            } else if (!screen.isNodeSelected(widget.getNode().getId())) {
                screen.selectNode(widget.getNode().getId(), false);
            }
        }

        private void startNodeDrag(Context ctx, ClientGuiNode widget, double canvasX, double canvasY) {
            ctx.setDraggingNode(widget);
            ctx.setLastDragCanvasX(canvasX);
            ctx.setLastDragCanvasY(canvasY);
            ctx.setDragStartMouseCanvasX(canvasX);
            ctx.setDragStartMouseCanvasY(canvasY);
            ctx.getDragStartPositions().clear();

            ClientGuiScreen screen = ctx.getScreen();
            if (screen != null) {
                ApiModelGraph graph = screen.getGraph();
                if (screen.isNodeSelected(widget.getNode().getId())) {
                    captureMultiSelectionPositions(ctx, graph, screen);
                } else {
                    captureSingleNodePositions(ctx, widget.getNode(), graph);
                }
            }
            ctx.getStateMachine().transitionTo(new NodeDragging());
        }

        private void captureMultiSelectionPositions(Context ctx, ApiModelGraph graph, ClientGuiScreen screen) {
            for (String selId : screen.getSelectedNodeIds()) {
                ApiModelNode sn = graph.findNodeById(selId);
                if (sn != null) captureSingleNodePositions(ctx, sn, graph);
            }
            for (String selNoteId : screen.getSelectedNoteIds()) {
                ApiModelBox.Note sn = graph.findStickyNoteById(selNoteId);
                if (sn != null) ctx.getDragStartPositions().put(sn.getId(), new double[]{sn.getPosX(), sn.getPosY()});
            }
            for (String selFrameId : screen.getSelectedFrameIds()) {
                ApiModelBox sf = graph.findFrameById(selFrameId);
                if (sf != null) ctx.getDragStartPositions().put(sf.getId(), new double[]{sf.getPosX(), sf.getPosY()});
            }
        }

        private void captureSingleNodePositions(Context ctx, ApiModelNode targetNode, ApiModelGraph graph) {
            ctx.getDragStartPositions().put(targetNode.getId(), new double[]{targetNode.getPosX(), targetNode.getPosY()});
            if (!targetNode.isCompoundNode()) return;

            for (ApiModelNode sib : graph.findCompoundSiblingNodes(targetNode.getCompoundGroupId())) {
                ctx.getDragStartPositions().put(sib.getId(), new double[]{sib.getPosX(), sib.getPosY()});
            }
            ApiModelBox cf = graph.findCompoundFrame(targetNode.getCompoundGroupId());
            if (cf != null) {
                ctx.getDragStartPositions().put(cf.getId(), new double[]{cf.getPosX(), cf.getPosY()});
            }
        }

        private void commitActiveNodeWidgetEdits(Context ctx) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;

            while (true) {
                ClientGuiNode activeWidget = findActiveEditingWidget(screen);
                if (activeWidget == null) {
                    break;
                }
                activeWidget.commitCountEdit();
                if (activeWidget.isAnyEditorActive()) {
                    break;
                }
            }
        }

        private ClientGuiNode findActiveEditingWidget(ClientGuiScreen screen) {
            for (ClientGuiNode w : screen.getNodeWidgets()) {
                if (w.isAnyEditorActive()) {
                    return w;
                }
            }
            return null;
        }

        private boolean handleQuickAddButtonsClick(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0 || !ctx.getQuickAddMarkerHandler().hasQuickAddMarker()) return false;

            double markerX = ctx.getQuickAddMarkerHandler().getQuickAddMarkerCanvasX();
            double markerY = ctx.getQuickAddMarkerHandler().getQuickAddMarkerCanvasY();

            if (handleQuickAddFlyoutClick(ctx, markerX, markerY, canvasX, canvasY)) {
                return true;
            }

            boolean inSearchBtn = canvasX >= markerX - 44 && canvasX <= markerX - 24 && canvasY >= markerY - 10 && canvasY <= markerY + 10;
            boolean inJunctionBtn = canvasX >= markerX - 21 && canvasX <= markerX - 1 && canvasY >= markerY - 10 && canvasY <= markerY + 10;
            boolean inFrameBtn = canvasX >= markerX + 2 && canvasX <= markerX + 22 && canvasY >= markerY - 10 && canvasY <= markerY + 10;
            boolean inNoteBtn = canvasX >= markerX + 25 && canvasX <= markerX + 45 && canvasY >= markerY - 10 && canvasY <= markerY + 10;

            if (inSearchBtn) {
                openSearchFromMarker(ctx, markerX, markerY);
                return true;
            }
            if (inJunctionBtn) {
                insertJunctionFromMarker(ctx, markerX, markerY);
                return true;
            }
            if (inFrameBtn) {
                if (ctx.getScreen() != null) ctx.getScreen().createFrameAt(markerX, markerY);
                ctx.getQuickAddMarkerHandler().clearQuickAddMarker();
                return true;
            }
            if (inNoteBtn) {
                if (ctx.getScreen() != null) ctx.getScreen().createNoteAt(markerX, markerY);
                ctx.getQuickAddMarkerHandler().clearQuickAddMarker();
                return true;
            }
            return false;
        }

        private boolean handleQuickAddFlyoutClick(Context ctx, double markerX, double markerY, double canvasX, double canvasY) {
            var markerHandler = ctx.getQuickAddMarkerHandler();
            if (!markerHandler.hasQuickAddWireContext()) return false;

            boolean inFlyoutColumn = canvasX >= markerX - 21 && canvasX <= markerX - 1;
            if (!inFlyoutColumn) return false;

            boolean inSub1 = canvasY >= markerY - 34 && canvasY <= markerY - 14;
            boolean inSub2 = canvasY >= markerY - 58 && canvasY <= markerY - 38;
            if (!inSub1 && !inSub2) return false;

            ApiModelNode srcNode = markerHandler.getQuickAddWireSourceNode();
            int portIdx = markerHandler.getQuickAddWirePortIdx();
            boolean isInput = markerHandler.isQuickAddWireInput();
            ApiModelGraph graph = ctx.getScreen() != null ? ctx.getScreen().getGraph() : null;

            if (isInput) {
                return handleInputFlyoutClick(ctx, markerX, markerY, inSub1, inSub2, srcNode, portIdx, graph);
            } else {
                return handleOutputFlyoutClick(ctx, markerX, markerY, inSub1, inSub2, srcNode, portIdx, graph);
            }
        }

        private boolean handleOutputFlyoutClick(
                Context ctx,
                double markerX,
                double markerY,
                boolean inSub1,
                boolean inSub2,
                ApiModelNode srcNode,
                int portIdx,
                ApiModelGraph graph
        ) {
            ApiSolver.PortFlowStats stats = (graph != null && srcNode != null) ? graph.getOutputPortStats(srcNode, portIdx) : null;
            double surplus = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;

            if (surplus > 0.0001) {
                if (inSub1) {
                    createAndWireJunction(ctx, markerX, markerY, ApiModelTypes.Supply.FIXED_DRAIN, surplus, false);
                    return true;
                }
                if (inSub2) {
                    createAndWireJunction(ctx, markerX, markerY, ApiModelTypes.Supply.VOID_SINK, 0.0, false);
                    return true;
                }
            } else if (inSub1) {
                createAndWireJunction(ctx, markerX, markerY, ApiModelTypes.Supply.VOID_SINK, 0.0, false);
                return true;
            }
            return false;
        }

        private boolean handleInputFlyoutClick(
                Context ctx,
                double markerX,
                double markerY,
                boolean inSub1,
                boolean inSub2,
                ApiModelNode srcNode,
                int portIdx,
                ApiModelGraph graph
        ) {
            ApiSolver.PortFlowStats stats = (graph != null && srcNode != null) ? graph.getInputPortStats(srcNode, portIdx) : null;
            double deficit = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;

            if (deficit > 0.0001) {
                if (inSub1) {
                    createAndWireJunction(ctx, markerX, markerY, ApiModelTypes.Supply.FIXED_RATE, deficit, true);
                    return true;
                }
                if (inSub2) {
                    createAndWireJunction(ctx, markerX, markerY, ApiModelTypes.Supply.INFINITE, 0.0, true);
                    return true;
                }
            } else if (inSub1) {
                createAndWireJunction(ctx, markerX, markerY, ApiModelTypes.Supply.INFINITE, 0.0, true);
                return true;
            }
            return false;
        }

        private void createAndWireJunction(
                Context ctx,
                double markerX,
                double markerY,
                ApiModelTypes.Supply mode,
                double rate,
                boolean isInput
        ) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;
            var markerHandler = ctx.getQuickAddMarkerHandler();

            ApiModelNode reroute = ApiModelNode.createReroute(markerX - 16, markerY - 16);
            if (markerHandler.getQuickAddWireStack() != null) {
                reroute.bindRerouteIngredient(markerHandler.getQuickAddWireStack());
            }
            reroute.setSupplyMode(mode);
            if (mode == ApiModelTypes.Supply.FIXED_RATE) {
                reroute.setExternalSupplyRate(rate);
            } else if (mode == ApiModelTypes.Supply.FIXED_DRAIN) {
                reroute.setExternalDrainRate(rate);
            }

            screen.getGraph().addNode(reroute);
            if (isInput) {
                screen.getGraph().addConnection(reroute.getId(), 0, markerHandler.getQuickAddWireSourceNode().getId(), markerHandler.getQuickAddWirePortIdx());
            } else {
                screen.getGraph().addConnection(markerHandler.getQuickAddWireSourceNode().getId(), markerHandler.getQuickAddWirePortIdx(), reroute.getId(), 0);
            }

            screen.recordCommand(new ApiHistoryCommands.AddNodes(List.of(reroute), List.of(), "Add " + mode.name() + " Junction Node"));
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new com.gtceu.calcboard.ApiModelEvents.Graph.JunctionInserted(screen.getGraph(), null, reroute));
            markerHandler.clearQuickAddMarker();
        }

        private void openSearchFromMarker(Context ctx, double markerX, double markerY) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;
            var markerHandler = ctx.getQuickAddMarkerHandler();
            if (markerHandler.hasQuickAddWireContext()) {
                screen.getSearchDialog().openForContextualWire(
                        markerHandler.getQuickAddWireSourceNode(),
                        markerHandler.getQuickAddWirePortIdx(),
                        markerHandler.isQuickAddWireInput(),
                        markerHandler.getQuickAddWireStack(),
                        markerX,
                        markerY,
                        markerHandler.isQuickAddWireShiftAutoRatio()
                );
            } else {
                screen.getSearchDialog().openAt(markerX, markerY);
            }
            markerHandler.clearQuickAddMarker();
        }

        private void insertJunctionFromMarker(Context ctx, double markerX, double markerY) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;
            var markerHandler = ctx.getQuickAddMarkerHandler();
            if (markerHandler.hasQuickAddWireContext()) {
                ApiModelNode reroute = ApiModelNode.createReroute(markerX - 16, markerY - 16);
                if (markerHandler.getQuickAddWireStack() != null) {
                    reroute.bindRerouteIngredient(markerHandler.getQuickAddWireStack());
                }
                screen.getGraph().addNode(reroute);
                if (markerHandler.isQuickAddWireInput()) {
                    screen.getGraph().addConnection(reroute.getId(), 0, markerHandler.getQuickAddWireSourceNode().getId(), markerHandler.getQuickAddWirePortIdx());
                } else {
                    screen.getGraph().addConnection(markerHandler.getQuickAddWireSourceNode().getId(), markerHandler.getQuickAddWirePortIdx(), reroute.getId(), 0);
                }
                screen.recordCommand(new ApiHistoryCommands.AddNodes(List.of(reroute), List.of(), "Add Junction Node"));
                screen.rebuildWidgets();
                screen.markSummaryDirty();
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new com.gtceu.calcboard.ApiModelEvents.Graph.JunctionInserted(screen.getGraph(), null, reroute));
            } else {
                screen.addRerouteNodeAt(markerX, markerY);
            }
            markerHandler.clearQuickAddMarker();
        }

        private boolean handleEmptySpaceClick(Context ctx, double canvasX, double canvasY) {
            ctx.getQuickAddMarkerHandler().clearQuickAddMarker();
            ctx.getSelectionHandler().startBoxSelection(canvasX, canvasY);
            if (!isShiftDown() && ctx.getScreen() != null) {
                ctx.getScreen().clearSelection();
            }
            ctx.getStateMachine().transitionTo(new BoxSelecting());
            return true;
        }

        private static boolean isShiftDown() {
            return CalcBoardClient.Safety.isShiftDown();
        }
    }

    /**
     * Shared execution context providing canvas handlers, geometry transforms, and buffers for interaction states.
     */
    public static class Context {

        private final ClientGuiScreen screen;
        private final ClientGuiInput interactionHandler;
        private final ClientGuiCanvas.PanZoom panZoomHandler;
        private final ClientGuiCanvas.Selection selectionHandler;
        private final ClientGuiCanvas.QuickAdd quickAddMarkerHandler;
        private final ClientGuiCanvas.Boxes frameHandler;
        private final ClientGuiCanvas.Notes noteHandler;
        private final ClientGuiWires.Interaction wireHandler;
        private final ClientGuiCanvas.ContextMenu contextMenuManager;

        private StateMachine stateMachine;

        private final Map<String, double[]> dragStartPositions = new HashMap<>();

        private ClientGuiNode draggingNode;
        private double lastDragCanvasX;
        private double lastDragCanvasY;
        private double dragStartMouseCanvasX;
        private double dragStartMouseCanvasY;

        private ClientGuiNode resizingNode;
        private double resizeStartCanvasX;
        private double resizeStartCanvasY;
        private int origNodeWidth;
        private int origNodeHeight;
        private int origCardWidth;
        private int origCardHeight;

        private double rightClickStartMouseX;
        private double rightClickStartMouseY;
        private double rightClickStartCanvasX;
        private double rightClickStartCanvasY;
        private boolean potentialRightClick;

        public Context(
                ClientGuiScreen screen,
                ClientGuiInput interactionHandler,
                ClientGuiCanvas.PanZoom panZoomHandler,
                ClientGuiCanvas.Selection selectionHandler,
                ClientGuiCanvas.QuickAdd quickAddMarkerHandler,
                ClientGuiCanvas.Boxes frameHandler,
                ClientGuiCanvas.Notes noteHandler,
                ClientGuiWires.Interaction wireHandler,
                ClientGuiCanvas.ContextMenu contextMenuManager) {
            this.screen = screen;
            this.interactionHandler = interactionHandler;
            this.panZoomHandler = Objects.requireNonNull(panZoomHandler);
            this.selectionHandler = Objects.requireNonNull(selectionHandler);
            this.quickAddMarkerHandler = Objects.requireNonNull(quickAddMarkerHandler);
            this.frameHandler = Objects.requireNonNull(frameHandler);
            this.noteHandler = Objects.requireNonNull(noteHandler);
            this.wireHandler = Objects.requireNonNull(wireHandler);
            this.contextMenuManager = Objects.requireNonNull(contextMenuManager);
        }

        public void setStateMachine(StateMachine stateMachine) {
            this.stateMachine = stateMachine;
        }

        public StateMachine getStateMachine() {
            return stateMachine;
        }

        public ClientGuiScreen getScreen() {
            return screen;
        }

        public ClientGuiCanvas.PanZoom getPanZoomHandler() {
            return panZoomHandler;
        }

        public ClientGuiCanvas.Selection getSelectionHandler() {
            return selectionHandler;
        }

        public ClientGuiCanvas.QuickAdd getQuickAddMarkerHandler() {
            return quickAddMarkerHandler;
        }

        public ClientGuiCanvas.Boxes getFrameHandler() {
            return frameHandler;
        }

        public ClientGuiCanvas.Notes getNoteHandler() {
            return noteHandler;
        }

        public ClientGuiWires.Interaction getWireHandler() {
            return wireHandler;
        }

        public ClientGuiCanvas.ContextMenu getContextMenuManager() {
            return contextMenuManager;
        }

        public Map<String, double[]> getDragStartPositions() {
            return dragStartPositions;
        }

        public ClientGuiNode getDraggingNode() {
            return draggingNode;
        }

        public void setDraggingNode(ClientGuiNode draggingNode) {
            this.draggingNode = draggingNode;
        }

        public double getLastDragCanvasX() {
            return lastDragCanvasX;
        }

        public void setLastDragCanvasX(double lastDragCanvasX) {
            this.lastDragCanvasX = lastDragCanvasX;
        }

        public double getLastDragCanvasY() {
            return lastDragCanvasY;
        }

        public void setLastDragCanvasY(double lastDragCanvasY) {
            this.lastDragCanvasY = lastDragCanvasY;
        }

        public double getDragStartMouseCanvasX() {
            return dragStartMouseCanvasX;
        }

        public void setDragStartMouseCanvasX(double dragStartMouseCanvasX) {
            this.dragStartMouseCanvasX = dragStartMouseCanvasX;
        }

        public double getDragStartMouseCanvasY() {
            return dragStartMouseCanvasY;
        }

        public void setDragStartMouseCanvasY(double dragStartMouseCanvasY) {
            this.dragStartMouseCanvasY = dragStartMouseCanvasY;
        }

        public ClientGuiNode getResizingNode() {
            return resizingNode;
        }

        public void setResizingNode(ClientGuiNode resizingNode) {
            this.resizingNode = resizingNode;
        }

        public double getResizeStartCanvasX() {
            return resizeStartCanvasX;
        }

        public void setResizeStartCanvasX(double resizeStartCanvasX) {
            this.resizeStartCanvasX = resizeStartCanvasX;
        }

        public double getResizeStartCanvasY() {
            return resizeStartCanvasY;
        }

        public void setResizeStartCanvasY(double resizeStartCanvasY) {
            this.resizeStartCanvasY = resizeStartCanvasY;
        }

        public int getOrigNodeWidth() {
            return origNodeWidth;
        }

        public void setOrigNodeWidth(int origNodeWidth) {
            this.origNodeWidth = origNodeWidth;
        }

        public int getOrigNodeHeight() {
            return origNodeHeight;
        }

        public void setOrigNodeHeight(int origNodeHeight) {
            this.origNodeHeight = origNodeHeight;
        }

        public int getOrigCardWidth() {
            return origCardWidth;
        }

        public void setOrigCardWidth(int origCardWidth) {
            this.origCardWidth = origCardWidth;
        }

        public int getOrigCardHeight() {
            return origCardHeight;
        }

        public void setOrigCardHeight(int origCardHeight) {
            this.origCardHeight = origCardHeight;
        }

        public double getRightClickStartMouseX() {
            return rightClickStartMouseX;
        }

        public void setRightClickStartMouseX(double rightClickStartMouseX) {
            this.rightClickStartMouseX = rightClickStartMouseX;
        }

        public double getRightClickStartMouseY() {
            return rightClickStartMouseY;
        }

        public void setRightClickStartMouseY(double rightClickStartMouseY) {
            this.rightClickStartMouseY = rightClickStartMouseY;
        }

        public double getRightClickStartCanvasX() {
            return rightClickStartCanvasX;
        }

        public void setRightClickStartCanvasX(double rightClickStartCanvasX) {
            this.rightClickStartCanvasX = rightClickStartCanvasX;
        }

        public double getRightClickStartCanvasY() {
            return rightClickStartCanvasY;
        }

        public void setRightClickStartCanvasY(double rightClickStartCanvasY) {
            this.rightClickStartCanvasY = rightClickStartCanvasY;
        }

        public boolean isPotentialRightClick() {
            return potentialRightClick;
        }

        public void setPotentialRightClick(boolean potentialRightClick) {
            this.potentialRightClick = potentialRightClick;
        }
    }

    /**
     * Represents a distinct user interaction state on the board canvas.
     */
    public interface State {

        String getStateName();

        default void onEnter(Context ctx) {}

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

        default boolean onKeyPressed(Context ctx, int keyCode, int scanCode, int modifiers) {
            return false;
        }

        default void renderOverlay(Context ctx, GuiGraphics graphics, float partialTicks) {}

        void cancel(Context ctx);
    }

    /**
     * State active while dragging single or multiple nodes/frames/notes across the canvas.
     */
    public static final class NodeDragging implements State {

        public static final String STATE_NAME = "NODE_DRAGGING";

        @Override
        public String getStateName() {
            return STATE_NAME;
        }

        @Override
        public void onExit(Context ctx) {
            ctx.setDraggingNode(null);
        }

        @Override
        public void cancel(Context ctx) {
            revertPositionsToStart(ctx);
            ctx.getDragStartPositions().clear();
            ctx.setDraggingNode(null);
            ctx.getStateMachine().returnToIdle();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            if (ctx.getDraggingNode() != null && button == 0) {
                applyNodeDrag(ctx, canvasX, canvasY);
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button == 0 && ctx.getDraggingNode() != null) {
                recordDragMoveCommand(ctx);
                ctx.setDraggingNode(null);
                ctx.getStateMachine().returnToIdle();
                return true;
            }
            return false;
        }

        @Override
        public boolean onKeyPressed(Context ctx, int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancel(ctx);
                return true;
            }
            return false;
        }

        private void revertPositionsToStart(Context ctx) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;
            ApiModelGraph graph = screen.getGraph();
            for (Map.Entry<String, double[]> entry : ctx.getDragStartPositions().entrySet()) {
                String id = entry.getKey();
                double[] pos = entry.getValue();
                ApiModelNode n = graph.findNodeById(id);
                if (n != null) {
                    n.setPos(pos[0], pos[1]);
                    continue;
                }
                ApiModelBox f = graph.findFrameById(id);
                if (f != null) {
                    f.setPos(pos[0], pos[1]);
                    continue;
                }
                ApiModelBox.Note note = graph.findStickyNoteById(id);
                if (note != null) {
                    note.setPos(pos[0], pos[1]);
                }
            }
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
        }

        private void applyNodeDrag(Context ctx, double curCanvasX, double curCanvasY) {
            boolean isSnap = com.gtceu.calcboard.CalcBoardClient.Safety.isControlDown() || ApiStorage.getInstance().isGridSnapEnabled();
            int gridSize = Math.max(16, ApiStorage.getInstance().getGridSnapSize());

            if (isSnap) {
                applySnappedDrag(ctx, curCanvasX, curCanvasY, gridSize);
            } else {
                applySmoothDrag(ctx, curCanvasX, curCanvasY);
            }

            ctx.setLastDragCanvasX(curCanvasX);
            ctx.setLastDragCanvasY(curCanvasY);
            ClientGuiScreen screen = ctx.getScreen();
            if (screen != null && screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
        }

        private void applySnappedDrag(Context ctx, double curCanvasX, double curCanvasY, int gridSize) {
            ClientGuiNode draggingNode = ctx.getDraggingNode();
            if (draggingNode == null) return;
            String primaryId = draggingNode.getNode().getId();
            double[] primaryStartPos = ctx.getDragStartPositions().computeIfAbsent(
                    primaryId, k -> new double[]{draggingNode.getNode().getPosX(), draggingNode.getNode().getPosY()});

            double targetPrimaryX = primaryStartPos[0] + (curCanvasX - ctx.getDragStartMouseCanvasX());
            double targetPrimaryY = primaryStartPos[1] + (curCanvasY - ctx.getDragStartMouseCanvasY());
            double snappedPrimaryX = Math.round(targetPrimaryX / (double) gridSize) * (double) gridSize;
            double snappedPrimaryY = Math.round(targetPrimaryY / (double) gridSize) * (double) gridSize;
            double effectiveDeltaX = snappedPrimaryX - primaryStartPos[0];
            double effectiveDeltaY = snappedPrimaryY - primaryStartPos[1];

            updatePositionsWithDelta(ctx, effectiveDeltaX, effectiveDeltaY, true);
        }

        private void applySmoothDrag(Context ctx, double curCanvasX, double curCanvasY) {
            double deltaX = curCanvasX - ctx.getLastDragCanvasX();
            double deltaY = curCanvasY - ctx.getLastDragCanvasY();
            updatePositionsWithDelta(ctx, deltaX, deltaY, false);
        }

        private void updatePositionsWithDelta(Context ctx, double deltaX, double deltaY, boolean isAbsoluteDeltaFromStart) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;
            ApiModelGraph graph = screen.getGraph();

            for (Map.Entry<String, double[]> entry : ctx.getDragStartPositions().entrySet()) {
                String id = entry.getKey();
                double baseX = isAbsoluteDeltaFromStart ? entry.getValue()[0] : 0;
                double baseY = isAbsoluteDeltaFromStart ? entry.getValue()[1] : 0;

                ApiModelNode n = graph.findNodeById(id);
                if (n != null) {
                    n.setPos(baseX + (isAbsoluteDeltaFromStart ? deltaX : n.getPosX() + deltaX),
                            baseY + (isAbsoluteDeltaFromStart ? deltaY : n.getPosY() + deltaY));
                    continue;
                }
                ApiModelBox f = graph.findFrameById(id);
                if (f != null) {
                    if (isAbsoluteDeltaFromStart) f.setPos(baseX + deltaX, baseY + deltaY);
                    else f.moveBy(deltaX, deltaY);
                    continue;
                }
                ApiModelBox.Note note = graph.findStickyNoteById(id);
                if (note != null) {
                    if (isAbsoluteDeltaFromStart) note.setPos(baseX + deltaX, baseY + deltaY);
                    else note.moveBy(deltaX, deltaY);
                }
            }
        }

        private void recordDragMoveCommand(Context ctx) {
            if (ctx.getDragStartPositions().isEmpty()) return;
            Map<String, double[]> nodeDeltas = new HashMap<>();
            Map<String, double[]> noteDeltas = new HashMap<>();
            Map<String, double[]> frameDeltas = new HashMap<>();
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;
            ApiModelGraph graph = screen.getGraph();

            for (Map.Entry<String, double[]> entry : ctx.getDragStartPositions().entrySet()) {
                String id = entry.getKey();
                double origX = entry.getValue()[0];
                double origY = entry.getValue()[1];

                ApiModelNode n = graph.findNodeById(id);
                if (n != null) {
                    double dx = n.getPosX() - origX;
                    double dy = n.getPosY() - origY;
                    if (Math.abs(dx) > 0.001 || Math.abs(dy) > 0.001) nodeDeltas.put(id, new double[]{dx, dy});
                    continue;
                }

                ApiModelBox f = graph.findFrameById(id);
                if (f != null) {
                    double dx = f.getPosX() - origX;
                    double dy = f.getPosY() - origY;
                    if (Math.abs(dx) > 0.001 || Math.abs(dy) > 0.001) frameDeltas.put(id, new double[]{dx, dy});
                    continue;
                }

                ApiModelBox.Note note = graph.findStickyNoteById(id);
                if (note != null) {
                    double dx = note.getPosX() - origX;
                    double dy = note.getPosY() - origY;
                    if (Math.abs(dx) > 0.001 || Math.abs(dy) > 0.001) noteDeltas.put(id, new double[]{dx, dy});
                }
            }

            if (!nodeDeltas.isEmpty() || !noteDeltas.isEmpty() || !frameDeltas.isEmpty()) {
                screen.recordCommand(new ApiHistoryCommands.MoveComponents(nodeDeltas, noteDeltas, frameDeltas));
            }
            ctx.getDragStartPositions().clear();
        }
    }

    /**
     * State active while dragging a node card resize handle.
     */
    public static final class NodeResizing implements State {

        public static final String STATE_NAME = "NODE_RESIZING";

        @Override
        public String getStateName() {
            return STATE_NAME;
        }

        @Override
        public void onExit(Context ctx) {
            ctx.setResizingNode(null);
        }

        @Override
        public void cancel(Context ctx) {
            ClientGuiNode resizingNode = ctx.getResizingNode();
            if (resizingNode != null) {
                resizingNode.getNode().setCardWidth(ctx.getOrigCardWidth());
                resizingNode.getNode().setCardHeight(ctx.getOrigCardHeight());
                resizingNode.getTextCache().markDirty();
                ClientGuiScreen screen = ctx.getScreen();
                if (screen != null && screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
            }
            ctx.setResizingNode(null);
            ctx.getStateMachine().returnToIdle();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            ClientGuiNode resizingNode = ctx.getResizingNode();
            if (resizingNode != null && button == 0) {
                applyNodeResize(ctx, resizingNode, canvasX, canvasY);
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button == 0 && ctx.getResizingNode() != null) {
                ClientGuiNode resizingNode = ctx.getResizingNode();
                resizingNode.getTextCache().markDirty();
                ClientGuiScreen screen = ctx.getScreen();
                if (screen != null && screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
                ctx.setResizingNode(null);
                ctx.getStateMachine().returnToIdle();
                return true;
            }
            return false;
        }

        @Override
        public boolean onKeyPressed(Context ctx, int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancel(ctx);
                return true;
            }
            return false;
        }

        private void applyNodeResize(Context ctx, ClientGuiNode resizingNode, double canvasX, double canvasY) {
            double origX = resizingNode.getNode().getPosX();
            double origY = resizingNode.getNode().getPosY();
            double rawDeltaX = canvasX - ctx.getResizeStartCanvasX();
            double rawDeltaY = canvasY - ctx.getResizeStartCanvasY();
            boolean isSnap = com.gtceu.calcboard.CalcBoardClient.Safety.isControlDown() || ApiStorage.getInstance().isGridSnapEnabled();
            int gridSize = Math.max(16, ApiStorage.getInstance().getGridSnapSize());

            int newWidth;
            int newHeight;
            if (isSnap) {
                double targetRightX = origX + ctx.getOrigNodeWidth() + rawDeltaX;
                double targetBottomY = origY + ctx.getOrigNodeHeight() + rawDeltaY;
                double snappedRightX = Math.round(targetRightX / (double) gridSize) * (double) gridSize;
                double snappedBottomY = Math.round(targetBottomY / (double) gridSize) * (double) gridSize;
                newWidth = (int) Math.max(190, Math.min(500, snappedRightX - origX));
                newHeight = (int) Math.max(resizingNode.calculateAutoHeight(), Math.min(600, snappedBottomY - origY));
            } else {
                newWidth = (int) Math.max(190, Math.min(500, ctx.getOrigNodeWidth() + rawDeltaX));
                newHeight = (int) Math.max(resizingNode.calculateAutoHeight(), Math.min(600, ctx.getOrigNodeHeight() + rawDeltaY));
            }
            resizingNode.getNode().setCardWidth(newWidth);
            resizingNode.getNode().setCardHeight(newHeight);
        }
    }

    /**
     * State active while interacting with or dragging sticky notes.
     */
    public static final class NoteInteracting implements State {

        public static final String STATE_NAME = "NOTE_INTERACTING";

        @Override
        public String getStateName() {
            return STATE_NAME;
        }

        @Override
        public void onExit(Context ctx) {
            ctx.getDragStartPositions().clear();
        }

        @Override
        public void cancel(Context ctx) {
            ctx.getDragStartPositions().clear();
            ctx.getStateMachine().returnToIdle();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return false;
            boolean handled = ctx.getNoteHandler().handleMouseDragged(
                    canvasX, canvasY, screen, ctx.getLastDragCanvasX(), ctx.getLastDragCanvasY(), ctx.getDragStartPositions());
            if (handled) {
                ctx.setLastDragCanvasX(canvasX);
                ctx.setLastDragCanvasY(canvasY);
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button == 0) {
                ClientGuiScreen screen = ctx.getScreen();
                boolean handled = ctx.getNoteHandler().handleMouseReleased(
                        canvasX, canvasY, button, screen, ctx.getDragStartPositions());
                ctx.getStateMachine().returnToIdle();
                return handled;
            }
            return false;
        }

        @Override
        public boolean onKeyPressed(Context ctx, int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancel(ctx);
                return true;
            }
            return false;
        }
    }

    /**
     * State active while dragging to pan the board viewport across the canvas.
     */
    public static final class Panning implements State {

        public static final String STATE_NAME = "PANNING";

        @Override
        public String getStateName() {
            return STATE_NAME;
        }

        @Override
        public void onExit(Context ctx) {
            ctx.getPanZoomHandler().stopPan();
            ctx.setPotentialRightClick(false);
        }

        @Override
        public void cancel(Context ctx) {
            ctx.getPanZoomHandler().stopPan();
            ctx.setPotentialRightClick(false);
            ctx.getStateMachine().returnToIdle();
        }

        @Override
        public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return false;

            double screenX = screen.toScreenX(canvasX);
            double screenY = screen.toScreenY(canvasY);
            ClientGuiCanvas.PanZoom panZoomHandler = ctx.getPanZoomHandler();

            if (panZoomHandler.handleMouseDragged(screenX, screenY, button, screen)) {
                return true;
            }

            if (panZoomHandler.isPanning() && (button == 1 || button == 2)) {
                screen.setPanX(screen.getPanX() + dx);
                screen.setPanY(screen.getPanY() + dy);
                ClientTutorial.getInstance().onPanOrZoom();
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.getScreen();
            double screenX = screen != null ? screen.toScreenX(canvasX) : canvasX;
            double screenY = screen != null ? screen.toScreenY(canvasY) : canvasY;

            if (button == 1 && ctx.isPotentialRightClick()) {
                ctx.setPotentialRightClick(false);
                double dist = Math.hypot(screenX - ctx.getRightClickStartMouseX(), screenY - ctx.getRightClickStartMouseY());
                if (dist < 4.5) {
                    openAppropriateContextMenu(ctx, screenX, screenY, ctx.getRightClickStartCanvasX(), ctx.getRightClickStartCanvasY());
                    ctx.getPanZoomHandler().stopPan();
                    ctx.getStateMachine().returnToIdle();
                    return true;
                }
            }

            if (button == 1 || button == 2) {
                ctx.getPanZoomHandler().stopPan();
                ctx.getStateMachine().returnToIdle();
                return true;
            }
            return false;
        }

        private void openAppropriateContextMenu(Context ctx, double mouseX, double mouseY, double canvasX, double canvasY) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) return;

            if (screen.findHoveredWire(canvasX, canvasY, 8.0) != null) {
                return;
            }

            List<ClientGuiNode> nodeWidgets = screen.getNodeWidgets();
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiNode nw = nodeWidgets.get(i);
                if (!nw.isPointInside(canvasX, canvasY)) continue;

                if (screen.getSelectedNodeIds().size() > 1 && screen.isNodeSelected(nw.getNode().getId())) {
                    ctx.getContextMenuManager().openForSelection(mouseX, mouseY);
                    return;
                }

                ctx.getContextMenuManager().openForNode(mouseX, mouseY, nw);
                return;
            }

            if (screen.getSelectedNodeIds().size() > 1 && isInsideSelectionBounds(screen, canvasX, canvasY)) {
                ctx.getContextMenuManager().openForSelection(mouseX, mouseY);
                return;
            }

            ctx.getContextMenuManager().openForCanvas(mouseX, mouseY, canvasX, canvasY);
        }

        private boolean isInsideSelectionBounds(ClientGuiScreen screen, double canvasX, double canvasY) {
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            for (ClientGuiNode nw : screen.getNodeWidgets()) {
                if (!screen.isNodeSelected(nw.getNode().getId())) continue;
                minX = Math.min(minX, nw.getNode().getPosX());
                minY = Math.min(minY, nw.getNode().getPosY());
                maxX = Math.max(maxX, nw.getNode().getPosX() + nw.getWidth());
                maxY = Math.max(maxY, nw.getNode().getPosY() + nw.getHeight());
            }
            return canvasX >= minX && canvasX <= maxX && canvasY >= minY && canvasY <= maxY;
        }
    }

    /**
     * Orchestrates canvas interaction states, ensuring deterministic lifecycle transitions and event routing.
     */
    public static final class StateMachine {

        private final Context context;
        private final Idle idleState;
        private State currentState;

        public StateMachine(Context context) {
            this.context = Objects.requireNonNull(context);
            this.context.setStateMachine(this);
            this.idleState = new Idle();
            this.currentState = this.idleState;
            this.currentState.onEnter(this.context);
        }

        public synchronized void transitionTo(State newState) {
            if (newState == null || newState == currentState) return;

            currentState.onExit(context);
            this.currentState = newState;
            this.currentState.onEnter(context);
        }

        public void returnToIdle() {
            transitionTo(idleState);
        }

        public void cancelCurrentInteraction() {
            currentState.cancel(context);
            if (currentState != idleState) {
                returnToIdle();
            }
        }

        public State getCurrentState() {
            return currentState;
        }

        public boolean isInState(Class<? extends State> stateClass) {
            return stateClass.isInstance(currentState);
        }

        public boolean dispatchMouseDown(double canvasX, double canvasY, int button) {
            return currentState.onMouseDown(context, canvasX, canvasY, button);
        }

        public boolean dispatchMouseDrag(double canvasX, double canvasY, int button, double dx, double dy) {
            return currentState.onMouseDrag(context, canvasX, canvasY, button, dx, dy);
        }

        public boolean dispatchMouseUp(double canvasX, double canvasY, int button) {
            return currentState.onMouseUp(context, canvasX, canvasY, button);
        }

        public boolean dispatchKeyPressed(int keyCode, int scanCode, int modifiers) {
            return currentState.onKeyPressed(context, keyCode, scanCode, modifiers);
        }

        public void renderOverlay(GuiGraphics graphics, float partialTicks) {
            currentState.renderOverlay(context, graphics, partialTicks);
        }
    }

    /**
     * State active while dragging a connection wire between node ports.
     */
    public static final class WireConnecting implements State {

        public static final String STATE_NAME = "WIRE_CONNECTING";

        @Override
        public String getStateName() {
            return STATE_NAME;
        }

        @Override
        public void onExit(Context ctx) {
            if (ctx.getWireHandler().isDraggingWire()) {
                ctx.getWireHandler().cancelWireDrag();
            }
        }

        @Override
        public void cancel(Context ctx) {
            ctx.getWireHandler().cancelWireDrag();
            ctx.getStateMachine().returnToIdle();
        }

        @Override
        public boolean onMouseDown(Context ctx, double canvasX, double canvasY, int button) {
            if (button == 1) {
                cancel(ctx);
                return true;
            }
            return false;
        }

        @Override
        public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0) return false;

            ClientGuiScreen screen = ctx.getScreen();
            if (screen == null) {
                ctx.getWireHandler().cancelWireDrag();
                ctx.getStateMachine().returnToIdle();
                return false;
            }

            double screenX = screen.toScreenX(canvasX);
            double screenY = screen.toScreenY(canvasY);
            boolean handled = ctx.getWireHandler().handleWireReleased(screenX, screenY, button, screen, ctx.getQuickAddMarkerHandler());
            ctx.getStateMachine().returnToIdle();
            return handled;
        }

        @Override
        public boolean onKeyPressed(Context ctx, int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancel(ctx);
                return true;
            }
            return false;
        }

        @Override
        public void renderOverlay(Context ctx, GuiGraphics graphics, float partialTicks) {
            ClientGuiScreen screen = ctx.getScreen();
            if (screen != null) {
                ctx.getWireHandler().renderWireDrag(graphics, screen, screen.getLastMouseX(), screen.getLastMouseY());
            }
        }
    }
}
