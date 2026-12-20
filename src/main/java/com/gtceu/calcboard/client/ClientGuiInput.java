package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.common.MinecraftForge;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.clamp;
/** High-level canvas interaction coordinator delegating events to the StateMachine. */
public class ClientGuiInput {
    private final ClientGuiScreen screen;
    public final Context ctx;
    public final StateMachine stateMachine;

    public ClientGuiInput(ClientGuiScreen screen) {
        this.screen = screen;
        this.ctx = new Context(screen);
        this.stateMachine = new StateMachine(ctx);
    }

    public boolean isDraggingWire() { return stateMachine.currentState instanceof WireConnecting || ctx.wires.isDraggingWire(); }

    public void cancelWireDrag() {
        stateMachine.cancelCurrentInteraction();
        ctx.wires.cancelWireDrag();
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) { return stateMachine.currentState.onMouseDown(ctx, screen.toCanvasX(mouseX), screen.toCanvasY(mouseY), button); }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        double canvasMouseX = screen.toCanvasX(mouseX);
        double canvasMouseY = screen.toCanvasY(mouseY);
        for (ClientGuiCard w : screen.nodeWidgets) { if (w.isAnyEditorActive() && w.mouseDragged(canvasMouseX, canvasMouseY, button, dragX, dragY)) return true; }
        return stateMachine.currentState.onMouseDrag(ctx, canvasMouseX, canvasMouseY, button, dragX, dragY);
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) { return stateMachine.currentState.onMouseUp(ctx, screen.toCanvasX(mouseX), screen.toCanvasY(mouseY), button); }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        boolean handled = ctx.panZoom.handleMouseScrolled(mouseX, mouseY, delta, screen);
        if (handled) ClientTutorial.INSTANCE.onPanOrZoom();
        return handled;
    }

    public void renderMarquee(GuiGraphics graphics) { ctx.selection.renderMarquee(graphics, screen); }
    /** Every frame: carried cards keep gliding to their spot while the mouse rests. */
    public void tick() { if (stateMachine.currentState instanceof NodeDragging dragging) { dragging.glide(ctx); } }

    /** The node, box or note with this id, or null. */
    private static Object findMovable(CoreModelGraph graph, String id) {
        Object found = graph.findNodeById(id);
        if (found == null) found = graph.findBoxById(id);
        if (found == null) found = graph.findStickyNoteById(id);
        return found;
    }

    private static double[] posOf(Object item) {
        if (item instanceof CoreModelNode n) return new double[]{n.posX, n.posY};
        if (item instanceof CoreModelBox f) return new double[]{f.posX, f.posY};
        CoreModelBox.Note note = (CoreModelBox.Note) item;
        return new double[]{note.posX, note.posY};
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
        final ClientGuiCanvas.Boxes boxes = new ClientGuiCanvas.Boxes();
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
        Toggle potentialRightClick = Toggle.OFF;

        Context(ClientGuiScreen screen) {
            this.screen = screen;
            this.contextMenu = new ClientGuiCanvas.ContextMenu(screen);
        }

        /** Whether the mouse at this board point has gone {@link ClientGui#DRAG_SLOP} from where it was pressed. */
        boolean pastSlop(double canvasX, double canvasY) { return ClientGui.pastSlop(screen.toScreenX(dragStartMouseX), screen.toScreenY(dragStartMouseY), screen.toScreenX(canvasX), screen.toScreenY(canvasY)); }
    }

    /** A user interaction state on the board canvas. */
    public interface State {
        default void onExit(Context ctx) {}
        default boolean onMouseDown(Context ctx, double canvasX, double canvasY, int button) { return false; }
        default boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) { return false; }
        default boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) { return false; }
        /** Leaving the state runs onExit, which does the cleanup for most states. */
        default void cancel(Context ctx) { ctx.stateMachine.returnToIdle(); }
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

        public void returnToIdle() { transitionTo(idleState); }

        void cancelCurrentInteraction() {
            currentState.cancel(context);
            returnToIdle();
        }
    }

    /** Dragging a marquee selection box across the canvas. */
    public static final class BoxSelecting implements State {
        @Override public void onExit(Context ctx) { ctx.selection.stopBoxSelection(); }

        @Override public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            if (button != 0 || ctx.selection.isBoxSelecting == Toggle.OFF) return false;
            ctx.selection.updateBoxSelection(canvasX, canvasY);
            return true;
        }

        @Override public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0) return false;
            finishMarqueeBoxSelection(ctx);
            ctx.stateMachine.returnToIdle();
            return true;
        }

        private void finishMarqueeBoxSelection(Context ctx) {
            ClientGuiCanvas.Selection handler = ctx.selection;
            ctx.quickAdd.clearQuickAddMarker();
            // A click without a real drag only ends the box; onExit stops it.
            ClientGuiScreen screen = ctx.screen;
            if (!ClientGui.pastSlop(screen.toScreenX(handler.boxSelectStartX), screen.toScreenY(handler.boxSelectStartY), screen.toScreenX(handler.boxSelectCurX), screen.toScreenY(handler.boxSelectCurY))) return;
            handler.finishBoxSelection(screen, ClientGui.Safety.isShiftDown() ? Toggle.ON : Toggle.OFF);
            boolean onlyNodes = screen.selectionModel.selectedNoteIds.isEmpty() && screen.selectionModel.selectedBoxIds.isEmpty();
            if (screen.selectionModel.selectedNodeIds.size() == 1 && onlyNodes) { screen.selectNode(screen.selectionModel.selectedNodeIds.iterator().next(), Toggle.OFF); }
            else if ((!screen.selectionModel.selectedNodeIds.isEmpty() || !onlyNodes) && screen.detailsPanel.isPageSettingsMode()) { screen.detailsPanel.close(); }
        }
    }

    /** Dragging or resizing a Box or a note, once past {@link ClientGui#DRAG_SLOP}; its own handler does the work. */
    public static final class ItemInteracting implements State {
        private final Toggle note;
        private Toggle moving = Toggle.OFF;
        ItemInteracting(Toggle note) { this.note = note; }
        @Override public void onExit(Context ctx) { ctx.dragStartPositions.clear(); }

        @Override public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            if (moving == Toggle.OFF && !ctx.pastSlop(canvasX, canvasY)) return true;
            moving = Toggle.ON;
            boolean handled = note == Toggle.ON ? ctx.notes.handleMouseDragged(canvasX, canvasY, ctx.screen, ctx.lastDragX, ctx.lastDragY, ctx.dragStartPositions) : ctx.boxes.handleMouseDragged(canvasX, canvasY, ctx.screen, ctx.lastDragX, ctx.lastDragY, ctx.dragStartPositions);
            if (handled) {
                ctx.lastDragX = canvasX;
                ctx.lastDragY = canvasY;
            }
            return handled;
        }

        @Override public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0) return false;
            boolean handled = note == Toggle.ON ? ctx.notes.handleMouseReleased(canvasX, canvasY, button, ctx.screen, ctx.dragStartPositions) : ctx.boxes.handleMouseReleased(canvasX, canvasY, button, ctx.screen, ctx.dragStartPositions);
            ctx.stateMachine.returnToIdle();
            return handled;
        }
    }

    /** Default state, listening for clicks that start the other states. */
    public static final class Idle implements State {
        @Override public void cancel(Context ctx) {
            ctx.selection.stopBoxSelection();
            ctx.wires.cancelWireDrag();
            ctx.panZoom.stopPan();
            ctx.dragStartPositions.clear();
            ctx.draggingNode = null;
            ctx.resizingNode = null;
            ctx.potentialRightClick = Toggle.OFF;
        }

        @Override public boolean onMouseDown(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.screen;
            if (ctx.contextMenu.open == Toggle.ON) {
                if (ctx.contextMenu.mouseClicked(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button)) return true;
                ctx.contextMenu.close();
            }
            if (handleHiddenPortsPopupClick(ctx, canvasX, canvasY, button) || handleNodeWidgetsClick(ctx, canvasX, canvasY, button)) { return true; }
            if (!isPointInsideAnyNode(screen, canvasX, canvasY) && ctx.wires.handleWireClick(canvasX, canvasY, button, screen)) { return true; }
            boolean onBox = ctx.boxes.handleMouseClicked(canvasX, canvasY, button, screen, ctx.dragStartPositions);
            if (onBox || ctx.notes.handleMouseClicked(canvasX, canvasY, button, screen, ctx.dragStartPositions)) {
                ctx.lastDragX = ctx.dragStartMouseX = canvasX;
                ctx.lastDragY = ctx.dragStartMouseY = canvasY;
                ctx.stateMachine.transitionTo(new ItemInteracting(onBox ? Toggle.OFF : Toggle.ON));
                return true;
            }
            commitActiveNodeWidgetEdits(screen);
            if (handleQuickAddButtonsClick(ctx, canvasX, canvasY, button)) return true;
            if (button == 0) {
                ctx.quickAdd.clearQuickAddMarker();
                ctx.selection.startBoxSelection(canvasX, canvasY);
                if (!ClientGui.Safety.isShiftDown()) screen.clearSelection();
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
                ctx.potentialRightClick = button == 1 ? Toggle.ON : Toggle.OFF;
                ctx.panZoom.startPan(screenX, screenY);
                ctx.stateMachine.transitionTo(new Panning());
                return true;
            }
            return false;
        }

        private boolean isPointInsideAnyNode(ClientGuiScreen screen, double canvasX, double canvasY) {
            for (ClientGuiCard nw : screen.nodeWidgets) { if (nw.isPointInside(canvasX, canvasY)) return true; }
            return false;
        }

        private boolean handleHiddenPortsPopupClick(Context ctx, double canvasX, double canvasY, int button) {
            var nodeWidgets = ctx.screen.nodeWidgets;
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard widget = nodeWidgets.get(i);
                var popup = widget.hiddenPortsPopup;
                if (popup == null || popup.visible == Toggle.OFF) continue;
                if (popup.isPointInside(canvasX, canvasY)) return popup.mouseClicked(canvasX, canvasY, button);
                if (button == 0) popup.close();
            }
            return false;
        }

        private boolean handleNodeWidgetsClick(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiScreen screen = ctx.screen;
            var nodeWidgets = screen.nodeWidgets;
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard widget = nodeWidgets.get(i);
                if (!widget.isPointInside(canvasX, canvasY)) continue;
                if (button == 0) screen.actionHandler.bringNodeToFront(widget.node);
                if (ctx.wires.handlePortClick(widget, canvasX, canvasY, button, screen)) {
                    ctx.dragStartMouseX = canvasX;
                    ctx.dragStartMouseY = canvasY;
                    if (ctx.wires.isDraggingWire()) ctx.stateMachine.transitionTo(new WireConnecting());
                    return true;
                }
                if (button == 0 && widget.getLayoutBounds().resizeHandleBounds.contains(canvasX, canvasY)) {
                    ctx.resizingNode = widget;
                    ctx.resizeStartX = canvasX;
                    ctx.resizeStartY = canvasY;
                    ctx.origNodeWidth = widget.node.getCardWidth();
                    ctx.origNodeHeight = widget.getHeight();
                    ctx.origCardWidth = widget.node.getCardWidth();
                    ctx.origCardHeight = widget.node.getCardHeight();
                    ctx.stateMachine.transitionTo(new NodeResizing());
                    return true;
                }
                if (button == 0 && widget.checkHeaderDoubleClick(canvasX, canvasY)) return true;
                if (widget.mouseClicked(canvasX, canvasY, button)) return true;
                if (button == 0) {
                    String id = widget.node.id;
                    if (ClientGui.Safety.isShiftDown()) { screen.selectionModel.toggle(id); }
                    else if (!screen.selectionModel.isSelected(id)) { screen.selectNode(id, Toggle.OFF); }
                    if (widget.getLayoutBounds().isHeaderHovered(canvasX, canvasY) && widget.nameEditor.editor.isEditing == Toggle.OFF) { startNodeDrag(ctx, widget, canvasX, canvasY); }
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
            if (screen.selectionModel.isSelected(widget.node.id)) {
                for (String id : screen.selectionModel.selectedNodeIds) {
                    CoreModelNode n = graph.findNodeById(id);
                    if (n != null) captureNodePositions(ctx, n, graph);
                }
                for (String id : screen.selectionModel.selectedNoteIds) {
                    CoreModelBox.Note note = graph.findStickyNoteById(id);
                    if (note != null) ctx.dragStartPositions.put(note.id, posOf(note));
                }
                for (String id : screen.selectionModel.selectedBoxIds) {
                    CoreModelBox box = graph.findBoxById(id);
                    if (box != null) ctx.dragStartPositions.put(box.id, posOf(box));
                }
            }
            else { captureNodePositions(ctx, widget.node, graph); }
            ctx.stateMachine.transitionTo(new NodeDragging());
        }

        /** The node, plus its compound siblings and their box, which move with it. */
        private void captureNodePositions(Context ctx, CoreModelNode node, CoreModelGraph graph) {
            ctx.dragStartPositions.put(node.id, posOf(node));
            if (!node.isCompoundNode()) return;
            for (CoreModelNode sib : graph.findCompoundSiblingNodes(node.getCompoundGroupId())) { ctx.dragStartPositions.put(sib.id, posOf(sib)); }
            CoreModelBox compoundBox = graph.findCompoundBox(node.getCompoundGroupId());
            if (compoundBox != null) ctx.dragStartPositions.put(compoundBox.id, posOf(compoundBox));
        }

        /** Commits open count edits one by one, stopping at an editor that stays open. */
        private void commitActiveNodeWidgetEdits(ClientGuiScreen screen) {
            while (true) {
                ClientGuiCard active = screen.nodeWidgets.stream().filter(ClientGuiCard::isAnyEditorActive).findFirst().orElse(null);
                if (active == null) return;
                active.commitCountEdit();
                if (active.isAnyEditorActive()) return;
            }
        }

        /** The quick-add marker's buttons: search, junction, box and note, left to right. */
        private boolean handleQuickAddButtonsClick(Context ctx, double canvasX, double canvasY, int button) {
            ClientGuiCanvas.QuickAdd marker = ctx.quickAdd;
            if (button != 0 || !marker.hasQuickAddMarker()) return false;
            double markerX = marker.quickAddMarkerCanvasX;
            double markerY = marker.quickAddMarkerCanvasY;
            if (handleQuickAddFlyoutClick(ctx, markerX, markerY, canvasX, canvasY)) return true;
            if (canvasY < markerY - 10 || canvasY > markerY + 10) return false;
            if (canvasX >= markerX - 44 && canvasX <= markerX - 24) {
                if (marker.hasQuickAddWireContext()) { ctx.screen.dialogManager.searchDialog.openForContextualWire(marker.quickAddWireSourceNode, marker.quickAddWirePortIdx, marker.quickAddWireSide, marker.quickAddWireStack, markerX, markerY, marker.quickAddWireShiftBalance); }
                else { ctx.screen.dialogManager.searchDialog.openAt(markerX, markerY); }
            } else if (canvasX >= markerX - 21 && canvasX <= markerX - 1) {
                if (marker.hasQuickAddWireContext()) {
                    addWiredJunction(ctx, markerX, markerY, null, 0.0);
                    return true;
                }
                ctx.screen.actionHandler.addJunctionAt(markerX, markerY);
            }
            else if (canvasX >= markerX + 2 && canvasX <= markerX + 22) { ctx.screen.actionHandler.createBoxAt(markerX, markerY); }
            else if (canvasX >= markerX + 25 && canvasX <= markerX + 45) { ctx.screen.actionHandler.createNoteAt(markerX, markerY); }
            else { return false; }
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
            CoreModelNode srcNode = marker.quickAddWireSourceNode;
            int portIdx = marker.quickAddWirePortIdx;
            Side side = marker.quickAddWireSide;
            CoreModelGraph graph = ctx.screen.getGraph();
            CoreSolver.PortFlowStats stats = graph == null || srcNode == null ? null : side == Side.INPUT ? graph.getInputPortStats(srcNode, portIdx) : graph.getOutputPortStats(srcNode, portIdx);
            double missing = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;
            CoreModelTypes.Supply fixed = side == Side.INPUT ? CoreModelTypes.Supply.FIXED_RATE : CoreModelTypes.Supply.FIXED_DRAIN;
            CoreModelTypes.Supply endless = side == Side.INPUT ? CoreModelTypes.Supply.INFINITE : CoreModelTypes.Supply.VOID_SINK;
            if (missing > EPS) {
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
            CoreModelNode junction = CoreModelNode.createJunction(markerX - 16, markerY - 16);
            if (marker.quickAddWireStack != null) junction.bindJunctionIngredient(marker.quickAddWireStack);
            if (mode != null) {
                junction.setSupplyMode(mode);
                if (mode == CoreModelTypes.Supply.FIXED_RATE) junction.setExternalSupplyRate(rate);
                else if (mode == CoreModelTypes.Supply.FIXED_DRAIN) junction.setExternalDrainRate(rate);
            }
            CoreModelGraph graph = screen.getGraph();
            graph.addNode(junction);
            String srcId = marker.quickAddWireSourceNode.id;
            int portIdx = marker.quickAddWirePortIdx;
            if (marker.quickAddWireSide == Side.INPUT) { graph.addConnection(junction.id, 0, srcId, portIdx); }
            else { graph.addConnection(srcId, portIdx, junction.id, 0); }
            String label = mode == null ? "Add Junction Node" : "Add " + mode.name() + " Junction Node";
            screen.recordCommand(new CoreHistory.AddNodes(List.of(junction), List.of(), label));
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            MinecraftForge.EVENT_BUS.post(new CoreModelTypes.Events.Graph.JunctionInserted(graph, null, junction));
            marker.clearQuickAddMarker();
        }
    }

    /**
     * Dragging one or more machines, boxes and notes across the canvas, as one block. Nothing moves until the mouse is
     * past {@link ClientGui#DRAG_SLOP}. The cards never land on another card: each move takes them to the clear spot
     * nearest the mouse, so they hug what is in the way and come out the far side once the mouse is past its middle,
     * gliding there instead of jumping. Notes pass over cards, and a card already on another when the drag began may
     * leave it.
     */
    public static final class NodeDragging implements State {
        /** The gap kept between a carried card and the cards it must not land on. */
        private static final int MARGIN = 6;
        /** The search step without the grid, in board pixels. */
        private static final int STEP = 8;
        /** How many rings of steps round the mouse are searched before the cards are let overlap. */
        private static final int RINGS = 40;
        /** How quickly the glide closes in on its spot: there in about 120 ms. */
        private static final double EASE_SECONDS = 0.035;
        /** When the spot jumps this far (board pixels) away from where the mouse wants it, it glides; otherwise it follows the mouse at once. */
        private static final double JUMP = 12;
        private static final Map<Integer, List<int[]>> RING_CACHE = new HashMap<>();
        private Toggle moving = Toggle.OFF, gliding = Toggle.OFF;
        /** The carried cards, the cards in the way and those of them near the mouse, as {x, y, w, h} when the drag began; block is the carried cards' bounds, the same way. */
        private final List<double[]> carried = new ArrayList<>(), obstacles = new ArrayList<>(), near = new ArrayList<>();
        private final double[] block = new double[4];
        private double targetDx, targetDy, glideDx, glideDy, offDx, offDy;
        private long glideNanos;
        @Override public void onExit(Context ctx) { ctx.draggingNode = null; }

        @Override public void cancel(Context ctx) {
            CoreModelGraph graph = ctx.screen.getGraph();
            for (var entry : ctx.dragStartPositions.entrySet()) {
                Object item = findMovable(graph, entry.getKey());
                if (item != null) setPosOf(item, entry.getValue()[0], entry.getValue()[1]);
            }
            ctx.screen.wireRenderer.markDirty();
            ctx.dragStartPositions.clear();
            ctx.stateMachine.returnToIdle();
        }

        @Override public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            if (ctx.draggingNode == null || button != 0) return false;
            if (moving == Toggle.OFF) {
                if (!ctx.pastSlop(canvasX, canvasY)) return true;
                moving = Toggle.ON;
                glideNanos = System.nanoTime();
                collectRects(ctx);
            }
            double wantDx = canvasX - ctx.dragStartMouseX, wantDy = canvasY - ctx.dragStartMouseY;
            int step = STEP;
            Toggle grid = ClientGui.Safety.isControlDown() || CoreStorage.getInstance().isGridSnapEnabled() ? Toggle.ON : Toggle.OFF;
            if (grid == Toggle.ON) {
                // The grabbed machine snaps to the grid; everything else moves by the same amount.
                step = Math.max(16, CoreStorage.getInstance().getGridSnapSize());
                double[] start = ctx.dragStartPositions.get(ctx.draggingNode.node.id);
                wantDx = Math.round((start[0] + wantDx) / step) * (double) step - start[0];
                wantDy = Math.round((start[1] + wantDy) / step) * (double) step - start[1];
            }
            double[] to = nearestClear(wantDx, wantDy, step);
            // With the grid every new spot glides; without it only a jump away from the mouse does, like coming out the far side of a card.
            if ((grid == Toggle.ON && (to[0] != targetDx || to[1] != targetDy)) || Math.hypot(to[0] - wantDx - offDx, to[1] - wantDy - offDy) > JUMP) gliding = Toggle.ON;
            targetDx = to[0];
            targetDy = to[1];
            offDx = to[0] - wantDx;
            offDy = to[1] - wantDy;
            glide(ctx);
            return true;
        }

        /** The carried cards, and every other card as something in the way unless a carried card already sits on it. */
        private void collectRects(Context ctx) {
            block[0] = block[1] = Double.MAX_VALUE;
            block[2] = block[3] = -Double.MAX_VALUE;
            for (ClientGuiCard w : ctx.screen.nodeWidgets) {
                var b = w.getLayoutBounds().cardBounds;
                double[] r = {b.x(), b.y(), b.width(), b.height()};
                if (!ctx.dragStartPositions.containsKey(w.node.id)) { obstacles.add(r); }
                else {
                    carried.add(r);
                    block[0] = Math.min(block[0], r[0]);
                    block[1] = Math.min(block[1], r[1]);
                    block[2] = Math.max(block[2], r[0] + r[2]);
                    block[3] = Math.max(block[3], r[1] + r[3]);
                }
            }
            block[2] -= block[0];
            block[3] -= block[1];
            obstacles.removeIf(o -> carried.stream().anyMatch(c -> overlaps(c, 0, 0, o, 0)));
        }

        /** The move nearest (wantDx, wantDy) that puts no carried card on another: itself if clear, else the first clear spot on rings of steps round it, else itself. */
        private double[] nearestClear(double wantDx, double wantDy, int step) {
            if (carried.isEmpty()) return new double[]{wantDx, wantDy};
            double reach = RINGS * step + MARGIN;
            near.clear();
            double[] area = {block[0] + wantDx - reach, block[1] + wantDy - reach, block[2] + 2 * reach, block[3] + 2 * reach};
            for (double[] o : obstacles) { if (overlaps(area, 0, 0, o, 0)) near.add(o); }
            if (clearAt(wantDx, wantDy)) return new double[]{wantDx, wantDy};
            for (int r = 1; r <= RINGS; r++) {
                for (int[] o : ring(r)) { if (clearAt(wantDx + o[0] * step, wantDy + o[1] * step)) return new double[]{wantDx + o[0] * step, wantDy + o[1] * step}; }
            }
            return new double[]{wantDx, wantDy};
        }

        private boolean clearAt(double dx, double dy) {
            for (double[] o : near) {
                if (!overlaps(block, dx, dy, o, MARGIN)) continue;
                for (double[] c : carried) { if (overlaps(c, dx, dy, o, MARGIN)) return false; }
            }
            return true;
        }

        /** Whether rectangle a, moved by (dx, dy), comes closer than margin to rectangle b. */
        private static boolean overlaps(double[] a, double dx, double dy, double[] b, double margin) { return a[0] + dx - margin < b[0] + b[2] && b[0] < a[0] + dx + a[2] + margin && a[1] + dy - margin < b[1] + b[3] && b[1] < a[1] + dy + a[3] + margin; }

        /** The steps {dx, dy} at ring r (the larger of |dx| and |dy| is r), nearest first. */
        private static List<int[]> ring(int r) {
            return RING_CACHE.computeIfAbsent(r, k -> {
                var out = new ArrayList<int[]>();
                for (int y = -k; y <= k; y++) { for (int x = -k; x <= k; x++) if (Math.max(Math.abs(x), Math.abs(y)) == k) out.add(new int[]{x, y}); }
                out.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
                return out;
            });
        }

        /** Moves the carried things a step of their glide toward the target spot; called on every move and every frame. */
        void glide(Context ctx) {
            if (moving == Toggle.OFF) return;
            long now = System.nanoTime();
            double k = 1 - Math.exp(-Math.min(0.05, (now - glideNanos) / 1e9) / EASE_SECONDS);
            glideNanos = now;
            if (gliding == Toggle.ON) {
                glideDx += (targetDx - glideDx) * k;
                glideDy += (targetDy - glideDy) * k;
                if (Math.abs(targetDx - glideDx) < 0.5 && Math.abs(targetDy - glideDy) < 0.5) { gliding = Toggle.OFF; }
            }
            if (gliding == Toggle.OFF) {
                glideDx = targetDx;
                glideDy = targetDy;
            }
            double[] start = ctx.dragStartPositions.get(ctx.draggingNode.node.id);
            if (start == null || (ctx.draggingNode.node.posX == start[0] + glideDx && ctx.draggingNode.node.posY == start[1] + glideDy)) return;
            CoreModelGraph graph = ctx.screen.getGraph();
            for (var entry : ctx.dragStartPositions.entrySet()) {
                Object item = findMovable(graph, entry.getKey());
                if (item != null) setPosOf(item, entry.getValue()[0] + glideDx, entry.getValue()[1] + glideDy);
            }
            ctx.screen.wireRenderer.markDirty();
        }

        @Override public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0 || ctx.draggingNode == null) return false;
            gliding = Toggle.OFF;
            glide(ctx);
            recordDragMoveCommand(ctx);
            ctx.stateMachine.returnToIdle();
            return true;
        }

        private void recordDragMoveCommand(Context ctx) {
            if (ctx.dragStartPositions.isEmpty()) return;
            var nodeDeltas = new HashMap<String, double[]>();
            var noteDeltas = new HashMap<String, double[]>();
            var boxDeltas = new HashMap<String, double[]>();
            CoreModelGraph graph = ctx.screen.getGraph();
            for (var entry : ctx.dragStartPositions.entrySet()) {
                Object item = findMovable(graph, entry.getKey());
                if (item == null) continue;
                double[] now = posOf(item);
                double dx = now[0] - entry.getValue()[0];
                double dy = now[1] - entry.getValue()[1];
                if (Math.abs(dx) <= 0.001 && Math.abs(dy) <= 0.001) continue;
                Map<String, double[]> target = item instanceof CoreModelNode ? nodeDeltas : item instanceof CoreModelBox ? boxDeltas : noteDeltas;
                target.put(entry.getKey(), new double[]{dx, dy});
            }
            if (!nodeDeltas.isEmpty() || !noteDeltas.isEmpty() || !boxDeltas.isEmpty()) { ctx.screen.recordCommand(new CoreHistory.MoveComponents(nodeDeltas, noteDeltas, boxDeltas)); }
            ctx.dragStartPositions.clear();
        }
    }

    /** Dragging a machine card's resize handle. */
    public static final class NodeResizing implements State {
        @Override public void onExit(Context ctx) { ctx.resizingNode = null; }

        @Override public void cancel(Context ctx) {
            ClientGuiCard resizingNode = ctx.resizingNode;
            if (resizingNode != null) {
                resizingNode.node.setCardWidth(ctx.origCardWidth);
                resizingNode.node.setCardHeight(ctx.origCardHeight);
                resizingNode.textCache.markDirty();
                ctx.screen.wireRenderer.markDirty();
            }
            ctx.stateMachine.returnToIdle();
        }

        @Override public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            ClientGuiCard resizingNode = ctx.resizingNode;
            if (resizingNode == null || button != 0) return false;
            double origX = resizingNode.node.posX;
            double origY = resizingNode.node.posY;
            double rawDeltaX = canvasX - ctx.resizeStartX;
            double rawDeltaY = canvasY - ctx.resizeStartY;
            double newWidth = ctx.origNodeWidth + rawDeltaX;
            double newHeight = ctx.origNodeHeight + rawDeltaY;
            if (ClientGui.Safety.isControlDown() || CoreStorage.getInstance().isGridSnapEnabled()) {
                // Snap the card's right and bottom edges to the grid.
                int gridSize = Math.max(16, CoreStorage.getInstance().getGridSnapSize());
                newWidth = Math.round((origX + ctx.origNodeWidth + rawDeltaX) / (double) gridSize) * (double) gridSize - origX;
                newHeight = Math.round((origY + ctx.origNodeHeight + rawDeltaY) / (double) gridSize) * (double) gridSize - origY;
            }
            resizingNode.node.setCardWidth((int) Math.min(500, newWidth));
            resizingNode.node.setCardHeight((int) clamp(newHeight, resizingNode.calculateAutoHeight(), 600));
            return true;
        }

        @Override public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0 || ctx.resizingNode == null) return false;
            ctx.resizingNode.textCache.markDirty();
            ctx.screen.wireRenderer.markDirty();
            ctx.stateMachine.returnToIdle();
            return true;
        }
    }

    /** Dragging with the right or middle button to pan; a right click without moving opens the menu. */
    public static final class Panning implements State {
        @Override public void onExit(Context ctx) {
            ctx.panZoom.stopPan();
            ctx.potentialRightClick = Toggle.OFF;
        }

        @Override public boolean onMouseDrag(Context ctx, double canvasX, double canvasY, int button, double dx, double dy) {
            ClientGuiScreen screen = ctx.screen;
            if (ctx.panZoom.handleMouseDragged(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button, screen)) return true;
            if (ctx.panZoom.isPanning == Toggle.ON && (button == 1 || button == 2)) {
                screen.setPanX(screen.panX + dx);
                screen.setPanY(screen.panY + dy);
                ClientTutorial.INSTANCE.onPanOrZoom();
                return true;
            }
            return false;
        }

        @Override public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 1 && button != 2) return false;
            if (button == 1 && ctx.potentialRightClick == Toggle.ON) {
                ctx.potentialRightClick = Toggle.OFF;
                double screenX = ctx.screen.toScreenX(canvasX);
                double screenY = ctx.screen.toScreenY(canvasY);
                if (!ClientGui.pastSlop(ctx.rightClickStartMouseX, ctx.rightClickStartMouseY, screenX, screenY)) { openAppropriateContextMenu(ctx, screenX, screenY, ctx.rightClickStartCanvasX, ctx.rightClickStartCanvasY); }
            }
            ctx.stateMachine.returnToIdle();
            return true;
        }

        private void openAppropriateContextMenu(Context ctx, double mouseX, double mouseY, double canvasX, double canvasY) {
            ClientGuiScreen screen = ctx.screen;
            if (screen.wireRenderer.findHoveredWire(canvasX, canvasY, 8.0) != null) return;
            boolean multi = screen.selectionModel.selectedNodeIds.size() > 1;
            var nodeWidgets = screen.nodeWidgets;
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard nw = nodeWidgets.get(i);
                if (!nw.isPointInside(canvasX, canvasY)) continue;
                if (multi && screen.selectionModel.isSelected(nw.node.id)) { ctx.contextMenu.openForSelection(mouseX, mouseY); }
                else { ctx.contextMenu.openForNode(mouseX, mouseY, nw); }
                return;
            }
            if (multi && isInsideSelectionBounds(screen, canvasX, canvasY)) { ctx.contextMenu.openForSelection(mouseX, mouseY); }
            else { ctx.contextMenu.openForCanvas(mouseX, mouseY, canvasX, canvasY); }
        }

        private boolean isInsideSelectionBounds(ClientGuiScreen screen, double canvasX, double canvasY) {
            double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            for (ClientGuiCard nw : screen.nodeWidgets) {
                if (!screen.selectionModel.isSelected(nw.node.id)) continue;
                minX = Math.min(minX, nw.node.posX);
                minY = Math.min(minY, nw.node.posY);
                maxX = Math.max(maxX, nw.node.posX + nw.node.getCardWidth());
                maxY = Math.max(maxY, nw.node.posY + nw.getHeight());
            }
            return canvasX >= minX && canvasX <= maxX && canvasY >= minY && canvasY <= maxY;
        }
    }

    /** Dragging a wire from a slot. */
    public static final class WireConnecting implements State {
        @Override public void onExit(Context ctx) { if (ctx.wires.isDraggingWire()) ctx.wires.cancelWireDrag(); }

        @Override public void cancel(Context ctx) {
            ctx.wires.cancelWireDrag();
            ctx.stateMachine.returnToIdle();
        }

        @Override public boolean onMouseDown(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 1) return false;
            cancel(ctx);
            return true;
        }

        @Override public boolean onMouseUp(Context ctx, double canvasX, double canvasY, int button) {
            if (button != 0) return false;
            ClientGuiScreen screen = ctx.screen;
            // A click on a slot, or a wire put back on its own card, wires nothing.
            if (ctx.pastSlop(canvasX, canvasY) && !ctx.wires.wireStartNode.isPointInside(canvasX, canvasY)) { ctx.wires.handleWireReleased(screen.toScreenX(canvasX), screen.toScreenY(canvasY), button, screen, ctx.quickAdd); }
            else { screen.selectionModel.clearPorts(); }
            ctx.stateMachine.returnToIdle();
            return true;
        }
    }
}
