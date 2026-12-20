package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelBox.BoxKind;
import com.gtceu.calcboard.core.CoreModelNode.Facing;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import com.gtceu.calcboard.client.ClientGui.Theme;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
public final class ClientGuiCanvas {
    private ClientGuiCanvas() {}

    public static class ContextMenu {
        private final ClientGuiScreen screen;
        public Toggle open = Toggle.OFF;
        private int menuX = 0;
        private int menuY = 0;
        private int menuW = 160;
        private final List<Item> items = new ArrayList<>();
        private final ClientDialog.Kit kit = new ClientDialog.Kit();
        public ContextMenu(ClientGuiScreen screen) { this.screen = screen; }

        /** A menu row. A null label draws a dividing line. */
        private record Item(String label, String shortcut, Runnable action, Toggle danger) {
            int height() { return label == null ? 5 : 18; }
        }

        private void add(String labelKey, String shortcut, Runnable action) { items.add(new Item(text(labelKey), shortcut, action, Toggle.OFF)); }
        /** A row whose text is not a lang key, such as a task's name. */
        private void addText(String label, Runnable action) { items.add(new Item(label, null, action, Toggle.OFF)); }
        private void addDanger(String labelKey, String shortcut, Runnable action) { items.add(new Item(text(labelKey), shortcut, action, Toggle.ON)); }
        private void addSeparator() { items.add(new Item(null, null, null, Toggle.OFF)); }

        private void show(double screenX, double screenY) {
            menuX = (int) screenX;
            menuY = (int) screenY;
            open = Toggle.ON;
        }

        public void close() {
            open = Toggle.OFF;
            items.clear();
        }

        public void openForCanvas(double screenX, double screenY, double canvasX, double canvasY) {
            items.clear();
            add("gui.gtcalcboard.menu.add_recipe", "Space", () -> { if (screen.dialogManager.searchDialog != null) screen.dialogManager.searchDialog.openAt(canvasX, canvasY); });
            add("gui.gtcalcboard.menu.paste", "Ctrl+V", () -> screen.pasteSelection(canvasX, canvasY));
            add("gui.gtcalcboard.menu.add_sticky_note", "N", () -> screen.actionHandler.createNoteAt(canvasX, canvasY));
            add("gui.gtcalcboard.menu.add_junction", "J", () -> screen.actionHandler.addJunctionAt(canvasX, canvasY));
            addSeparator();
            add("gui.gtcalcboard.menu.auto_connect", "Shift+C", () -> screen.toolbarWidget.actionHandler.performAutoConnect());
            add("gui.gtcalcboard.menu.auto_ratio", "Alt+R", () -> screen.toolbarWidget.actionHandler.performDefaultBalance());
            addSeparator();
            add("gui.gtcalcboard.arrange", null, screen.actionHandler::arrangeBoard);
            add("gui.gtcalcboard.menu.fit_view", "Home", screen.actionHandler::fitToView);
            add("gui.gtcalcboard.menu.page_settings", "Alt+P", screen::openPageSettingsDialog);
            show(screenX, screenY);
        }

        public void openForNode(double screenX, double screenY, ClientGuiCard widget) {
            CoreModelNode node = widget.node;
            items.clear();
            if (node.isJunction()) {
                add("gui.gtcalcboard.menu.configure_junction", null, () -> screen.dialogManager.openJunctionSupplyDialog(node));
                addInspect(widget);
                if (node.hasTargetBatch()) {
                    add("gui.gtcalcboard.menu.reset_target_batch", null, () -> {
                        node.setTargetBatchAmount(0.0);
                        widget.invalidateCache();
                        widget.invalidateCache();
                        screen.markSummaryDirty();
                    });
                }
                if (node.isExternalSupply() || node.isFixedDrain()) addBaseAnchorToggle(node);
                addSeparator();
                addDuplicate(node);
                addFlip(widget);
            } else {
                if (node.isModule()) {
                    add("gui.gtcalcboard.subpage.open_canvas", "Enter", () -> screen.openModuleSubPage(node));
                    add("gui.gtcalcboard.menu.expand_module", null, () -> ClientGuiCard.Interaction.handleExpandModule(screen, node));
                }
                else { add("gui.gtcalcboard.menu.switch_recipe", null, () -> screen.dialogManager.openRecipeSwitchDialog(node)); }
                add("gui.gtcalcboard.menu.rename", null, widget.nameEditor::startEditing);
                addBaseAnchorToggle(node);
                addInspect(widget);
                if (!node.isModule()) add("gui.gtcalcboard.menu.add_to_tasks", null, () -> openForTasks(menuX, menuY, node.getMachineDisplayName(), List.of(node.id)));
                addSeparator();
                if (screen.getGraph() != null && CoreSolver.loopOf(screen.getGraph(), node) != null) { addSteadyState(node.id); }
                addDuplicate(node);
                addFlip(widget);
                if (screen.getGraph() != null && screen.getGraph().isShared(node)) { add("gui.gtcalcboard.menu.unshare", null, () -> screen.actionHandler.unshare(List.of(node))); }
            }
            addDanger("gui.gtcalcboard.menu.delete_node", "Del", () -> screen.actionHandler.removeNode(widget));
            show(screenX, screenY);
        }

        private void addInspect(ClientGuiCard widget) {
            add("gui.gtcalcboard.menu.inspect_node", null, () -> {
                screen.selectNode(widget.node.id, Toggle.OFF);
                screen.detailsPanel.setTargetWidget(widget);
            });
        }

        private void addBaseAnchorToggle(CoreModelNode node) { add("gui.gtcalcboard.menu.toggle_base_anchor", null, () -> ClientGuiCard.Interaction.handleTargetBaseToggle(screen, node)); }

        private void addDuplicate(CoreModelNode node) {
            add("gui.gtcalcboard.menu.duplicate_node", "Ctrl+D", () -> {
                screen.selectNode(node.id, Toggle.OFF);
                screen.duplicateSelection();
            });
        }

        private void addFlip(ClientGuiCard widget) {
            add("gui.gtcalcboard.menu.flip_node", "F", () -> {
                CoreModelNode node = widget.node;
                Facing oldFacing = node.facing;
                node.facing = oldFacing.other();
                screen.recordCommand(new CoreHistory.FlipNodes(node, oldFacing, oldFacing.other()));
                if (screen.getGraph() != null) screen.getGraph().cleanupInvalidConnections();
                screen.markSummaryDirty();
                widget.invalidateCache();
            });
        }

        /** The steady-state item, followed by a dividing line. */
        private void addSteadyState(String nodeId) {
            add("gui.gtcalcboard.menu.scale_steady_state", "Shift+R-Click", () -> screen.actionHandler.scaleLoopToSteadyState(nodeId));
            addSeparator();
        }

        /** Add to Tasks, for a card or an Overview Machines row: a new task, or one of the six last moved unfinished ones. */
        public void openForTasks(double screenX, double screenY, String machine, List<String> nodeIds) {
            CoreTasks.reloadIfOld();
            items.clear();
            add("gui.gtcalcboard.tasks.new_task", null, () -> ClientDialogTasks.addToTasks(null, machine, nodeIds));
            var recent = CoreTasks.recent(6);
            if (!recent.isEmpty()) addSeparator();
            for (CoreTasks.Task t : recent) addText(t.title, () -> ClientDialogTasks.addToTasks(t, machine, nodeIds));
            show(screenX, screenY);
        }

        public void openForSelection(double screenX, double screenY) {
            items.clear();
            if (screen.getEffectiveSelectedNodeIds().size() >= 2) { add("gui.gtcalcboard.menu.auto_connect", "Shift+C", screen::performAutoConnectForSelection); }
            add("gui.gtcalcboard.menu.create_frame", "Ctrl+G", screen.actionHandler::createBoxFromSelection);
            add("gui.gtcalcboard.menu.group_module", "Ctrl+Shift+G", screen.toolbarWidget.actionHandler::performGroupIntoModule);
            add("gui.gtcalcboard.menu.shared_frame", "Ctrl+Shift+S", screen.actionHandler::shareSelection);
            addSeparator();
            add("gui.gtcalcboard.auto_ratio", "Alt+R", screen.toolbarWidget.actionHandler::performBalance);
            addSeparator();
            add("gui.gtcalcboard.menu.copy_selection", "Ctrl+C", screen::copySelection);
            add("gui.gtcalcboard.menu.duplicate_selection", "Ctrl+D", screen::duplicateSelection);
            addDanger("gui.gtcalcboard.menu.delete_selection", "Del", screen::deleteSelection);
            show(screenX, screenY);
        }

        public void openForPort(double screenX, double screenY, ClientGuiCard widget, Side side, int portIndex) {
            CoreModelNode node = widget.node;
            CoreModelGraph graph = screen.getGraph();
            items.clear();
            add(side == Side.INPUT ? "gui.gtcalcboard.menu.find_maker" : "gui.gtcalcboard.menu.find_user", null, () -> openSearchFromSlot(widget, side, portIndex));
            List<CoreModelRecipe.Stack> stacks = side == Side.INPUT ? node.inputs : node.outputs;
            if (portIndex >= 0 && portIndex < stacks.size()) { add(side == Side.INPUT ? "gui.gtcalcboard.menu.take_from_outside" : "gui.gtcalcboard.menu.send_out", null, () -> screen.actionHandler.addOutsideTile(node, side, portIndex, stacks.get(portIndex), besideX(node, side), widget.portY(side, portIndex))); }
            addSeparator();
            CoreSolver.PortFlowStats portStats = side == Side.INPUT && graph != null ? graph.getInputPortStats(node, portIndex) : null;
            if (portStats != null && portStats.recirculating() == Toggle.ON) { addSteadyState(node.id); }
            if (side == Side.OUTPUT) {
                add(node.portVisibility.isOutputPortVoided(portIndex) ? "gui.gtcalcboard.menu.unvoid_port" : "gui.gtcalcboard.menu.void_port", "Shift+R-Click", () -> widget.toggleOutputPortVoid(portIndex));
                add("gui.gtcalcboard.menu.target_rate", "Ctrl+L-Click", () -> screen.dialogManager.openTargetOutputRateDialog(node, portIndex));
            }
            if (side == Side.INPUT && portIndex >= 0 && portIndex < node.inputs.size() && node.inputs.get(portIndex).hasAlternatives()) { add("gui.gtcalcboard.menu.cycle_alternative", "Wheel", () -> ClientGuiCard.Interaction.handleInputPortScroll(widget, portIndex, -1)); }
            CoreModelNode module = node.isModule() ? node : null;
            CoreSolverOres.OreSlot oreSlot = module != null ? CoreSolverOres.findModuleOreSlot(node, side, portIndex) : CoreSolverOres.findOreSlot(graph, node, side, portIndex);
            if (oreSlot != null) { add("gui.gtcalcboard.menu.swap_ore", null, () -> screen.dialogManager.openSwapOreDialog(oreSlot, module)); }
            if (widget.isPortWired(side, portIndex)) { add("gui.gtcalcboard.menu.cut_port_wires", null, () -> widget.cutPortWires(side, portIndex)); }
            addDanger("gui.gtcalcboard.menu.hide_port", null, () -> widget.hidePortAndDisconnectWires(side, portIndex));
            show(screenX, screenY);
        }

        /** Searches recipes for one slot. The pick lands beside the card, already wired. */
        private void openSearchFromSlot(ClientGuiCard widget, Side side, int portIndex) {
            if (screen.dialogManager.searchDialog == null) return;
            CoreModelNode node = widget.node;
            List<CoreModelRecipe.Stack> stacks = side == Side.INPUT ? node.inputs : node.outputs;
            if (portIndex < 0 || portIndex >= stacks.size()) return;
            screen.dialogManager.searchDialog.openForContextualWire(node, portIndex, side, stacks.get(portIndex), besideX(node, side), widget.portY(side, portIndex), Toggle.OFF);
        }

        /** Where something wired to a slot goes: a column gap left of the card for an input, right of it for an output. */
        private static double besideX(CoreModelNode node, Side side) { return side == Side.INPUT ? node.posX - CoreLayout.COLUMN_GAP : node.posX + node.getCardWidth() + CoreLayout.COLUMN_GAP; }

        public void openForBox(double screenX, double screenY, CoreModelBox box) {
            items.clear();
            CoreModelGraph graph = screen.getGraph();
            if (graph != null) {
                for (CoreModelNode n : box.getEnclosedNodes(graph)) {
                    if (n != null && !n.isJunction() && CoreSolver.loopOf(graph, n) != null) {
                        addSteadyState(n.id);
                        break;
                    }
                }
            }
            add("gui.gtcalcboard.menu.configure_frame", null, () -> screen.dialogManager.openBoxEditDialog(box));
            addDanger("gui.gtcalcboard.menu.delete_frame", "Del", () -> {
                if (screen.getGraph() == null) return;
                screen.getGraph().removeBox(box);
                screen.recordCommand(new CoreHistory.RemoveBoxes(List.of(box), "Delete frame " + box.title));
                screen.markSummaryDirty();
            });
            show(screenX, screenY);
        }

        private int left() { return Math.min(menuX, screen.width - menuW - 8); }
        private int top(int menuH) { return Math.min(menuY, screen.height - menuH - 8); }

        private int menuHeight() {
            int menuH = 6;
            for (Item it : items) menuH += it.height();
            return menuH;
        }

        public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (open == Toggle.OFF || items.isEmpty()) return;
            menuW = 160;
            for (Item it : items) {
                if (it.label() == null) continue;
                int itemW = 16 + font.width(it.label());
                if (it.shortcut() != null) itemW += 16 + font.width(it.shortcut());
                menuW = Math.max(menuW, itemW);
            }
            int menuH = menuHeight();
            int mx = left();
            int my = top(menuH);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 450.0f);
            ClientDialog.Kit k = kit.begin(graphics, mouseX, mouseY);
            k.panel(mx, my, menuW, menuH);
            int curY = my + 3;
            for (Item it : items) {
                if (it.label() == null) { graphics.fill(mx + 4, curY + 2, mx + menuW - 4, curY + 3, Theme.LINE); }
                else {
                    boolean hovered = k.hit(mx + 2, curY, menuW - 4, 17, () -> {
                        close();
                        it.action().run();
                    });
                    if (hovered) Theme.hoverBox(graphics, mx + 2, curY, menuW - 4, 17);
                    k.text(it.label(), mx + 8, curY + 5, it.danger() == Toggle.ON ? Theme.PROBLEM : Theme.TEXT);
                    if (it.shortcut() != null) k.textRight(it.shortcut(), mx + menuW - 8, curY + 5, Theme.FAINT);
                }
                curY += it.height();
            }
            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (open == Toggle.OFF) return false;
            int menuH = menuHeight();
            int mx = left();
            int my = top(menuH);
            if (mouseX < mx || mouseX > mx + menuW || mouseY < my || mouseY > my + menuH) {
                close();
                return false;
            }
            if (button == 0) kit.click(mouseX, mouseY);
            return true;
        }
    }

    /** A Box or note carried by the mouse, with everything listed in the start positions moving along. */
    abstract static class Carrying {
        /** The id of the item under the mouse, or null when nothing is carried. */
        private String carriedId;
        private double carryStartX, carryStartY;

        void carry(String id, double canvasMouseX, double canvasMouseY, Map<String, double[]> dragStartPositions) {
            carriedId = id;
            carryStartX = canvasMouseX;
            carryStartY = canvasMouseY;
            dragStartPositions.clear();
        }

        boolean dragCarried(ClientGuiScreen screen, double canvasMouseX, double canvasMouseY, double lastDragCanvasX, double lastDragCanvasY, Map<String, double[]> dragStartPositions) {
            if (carriedId == null) return false;
            if (screen.getGraph() != null) dragAll(screen.getGraph(), dragStartPositions, carriedId, canvasMouseX - carryStartX, canvasMouseY - carryStartY, canvasMouseX - lastDragCanvasX, canvasMouseY - lastDragCanvasY);
            return true;
        }

        /** One undo step for the move. */
        boolean dropCarried(ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            if (carriedId == null) return false;
            recordMove(screen, dragStartPositions);
            carriedId = null;
            return true;
        }
    }

    public static class Boxes extends Carrying {
        private CoreModelBox resizingBox = null;
        private ClientRenderBox.ResizeDirection resizeBoxDir = ClientRenderBox.ResizeDirection.NONE;
        private double resizeBoxStartX, resizeBoxStartY;
        private double origBoxX, origBoxY;
        private double origBoxWidth, origBoxHeight;
        private long lastBoxHeaderClickTime = 0;
        private CoreModelBox lastClickedBox = null;

        public boolean handleMouseClicked(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;
            for (int i = graph.getBoxes().size() - 1; i >= 0; i--) {
                CoreModelBox box = graph.getBoxes().get(i);
                ClientRenderBox.BoxAction action = ClientRenderBox.getClickedAction(box, canvasMouseX, canvasMouseY);
                if (action != ClientRenderBox.BoxAction.NONE) { return button == 0 && executeBoxAction(action, box, canvasMouseX, canvasMouseY, screen); }
                if (box.isPointInHeader(canvasMouseX, canvasMouseY)) {
                    if (button == 0) { return handleBoxHeaderClick(box, canvasMouseX, canvasMouseY, screen, dragStartPositions); }
                    if (button == 1) {
                        screen.canvasHandler.ctx.contextMenu.openForBox(screen.toScreenX(canvasMouseX), screen.toScreenY(canvasMouseY), box);
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean executeBoxAction(ClientRenderBox.BoxAction action, CoreModelBox box, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen) {
            return switch (action) {
                case RESIZE -> startBoxResize(box, canvasMouseX, canvasMouseY);
                case DELETE -> deleteBox(box, screen);
                case COLOR -> {
                    int oldColor = box.color;
                    box.cycleColor();
                    screen.recordCommand(new CoreHistory.ModifyBox(box.id, box.title, box.title, oldColor, box.color));
                    screen.wireRenderer.markDirty();
                    yield true;
                }
                case COLLAPSE -> {
                    screen.actionHandler.collapseBoxIntoModule(box);
                    yield true;
                }
                case AUTOFIT -> autoFitBox(box, screen);
                case BALANCE -> balanceBox(box, screen);
                default -> false;
            };
        }

        /** Balance button on a box header: balances the machines in the box on their own. */
        private boolean balanceBox(CoreModelBox box, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;
            CoreSolverBalance.Mode mode;
            if (Screen.hasAltDown()) { mode = CoreSolverBalance.Mode.FRACTIONAL; }
            else if (Screen.hasShiftDown()) { mode = CoreSolverBalance.Mode.HARMONIZED; }
            else { mode = CoreStorage.getInstance().isBalanceFractionalDefault() ? CoreSolverBalance.Mode.FRACTIONAL : CoreSolverBalance.Mode.INTEGER_CEIL; }
            var oldCounts = machineCounts(graph.getNodes());
            int changed = CoreSolverBalance.Group.balanceGroup(graph, box, mode);
            if (changed <= 0) {
                ClientGuiWidgets.Notice.problem(Component.translatable("message.gtcalcboard.group_auto_ratio_empty"));
                playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.8F);
                return true;
            }
            var subCmds = machineCountChanges(graph.getNodes(), oldCounts);
            if (!subCmds.isEmpty()) {
                String modeTag = switch (mode) {
                    case FRACTIONAL -> " (exact)";
                    case HARMONIZED -> " (no waste)";
                    case INTEGER_CEIL -> "";
                };
                screen.recordCommand(new CoreHistory.Compound(subCmds, "Balance box: " + box.title + modeTag));
            }
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.group_auto_ratio_success", changed, box.title));
            playSound(mode == CoreSolverBalance.Mode.HARMONIZED ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            return true;
        }

        private boolean startBoxResize(CoreModelBox box, double canvasMouseX, double canvasMouseY) {
            ClientRenderBox.ResizeDirection dir = ClientRenderBox.getResizeDirection(box, canvasMouseX, canvasMouseY);
            if (dir == ClientRenderBox.ResizeDirection.NONE) return false;
            resizingBox = box;
            resizeBoxDir = dir;
            resizeBoxStartX = canvasMouseX;
            resizeBoxStartY = canvasMouseY;
            origBoxX = box.posX;
            origBoxY = box.posY;
            origBoxWidth = box.width;
            origBoxHeight = box.height;
            return true;
        }

        private boolean deleteBox(CoreModelBox box, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;
            if (box.boxKind == BoxKind.COMPOUND) {
                var siblings = graph.findCompoundSiblingNodes(box.compoundGroupId);
                Set<String> siblingIds = new HashSet<>();
                for (CoreModelNode s : siblings) siblingIds.add(s.id);
                var removedEdges = new ArrayList<CoreModelGraph.ConnectionEdge>();
                for (CoreModelGraph.ConnectionEdge e : graph.getConnections()) { if (siblingIds.contains(e.fromNodeId()) || siblingIds.contains(e.toNodeId())) removedEdges.add(e); }
                graph.deleteCompoundGroup(box.compoundGroupId);
                var cmds = new ArrayList<CoreHistory.Command>();
                if (!siblings.isEmpty() || !removedEdges.isEmpty()) { cmds.add(new CoreHistory.RemoveNodes(siblings, removedEdges, "Delete compound " + box.title)); }
                cmds.add(new CoreHistory.RemoveBoxes(List.of(box), "Delete compound frame"));
                screen.recordCommand(new CoreHistory.Compound(cmds, "Delete " + box.title));
            } else {
                graph.removeBox(box);
                screen.recordCommand(new CoreHistory.RemoveBoxes(List.of(box), "Delete frame " + box.title));
            }
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.9F);
            return true;
        }

        private boolean autoFitBox(CoreModelBox box, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;
            double oldX = box.posX;
            double oldY = box.posY;
            double oldW = box.width;
            double oldH = box.height;
            if (box.autoFit(graph, CoreModelBox.DEFAULT_PADDING)) {
                screen.recordCommand(new CoreHistory.ResizeBox(box.id, oldX, oldY, oldW, oldH, box.posX, box.posY, box.width, box.height, "Auto-fit frame " + box.title));
                screen.wireRenderer.markDirty();
                playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F);
            }
            return true;
        }

        private boolean handleBoxHeaderClick(CoreModelBox box, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            long now = System.currentTimeMillis();
            if (now - lastBoxHeaderClickTime < 350 && box.equals(lastClickedBox)) {
                screen.dialogManager.openBoxEditDialog(box);
                lastBoxHeaderClickTime = 0;
                lastClickedBox = null;
                return true;
            }
            lastBoxHeaderClickTime = now;
            lastClickedBox = box;
            if (Screen.hasShiftDown() || Screen.hasControlDown()) { screen.selectionModel.toggleBox(box.id); }
            else if (!screen.selectionModel.isBoxSelected(box.id)) { screen.selectionModel.selectBox(box.id, Toggle.OFF); }
            carry(box.id, canvasMouseX, canvasMouseY, dragStartPositions);
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return true;
            if (screen.selectionModel.selectedBoxIds.contains(box.id)) { captureSelectionPositions(graph, screen, dragStartPositions); }
            else { captureBoxPositions(box, graph, dragStartPositions); }
            return true;
        }

        private static void putPos(Map<String, double[]> positions, String id, double x, double y) {
            positions.put(id, new double[]{x, y});
        }

        private void captureSelectionPositions(CoreModelGraph graph, ClientGuiScreen screen, Map<String, double[]> positions) {
            for (String fid : screen.selectionModel.selectedBoxIds) {
                CoreModelBox f = graph.findBoxById(fid);
                if (f != null) captureBoxPositions(f, graph, positions);
            }
            for (String nid : screen.selectionModel.selectedNodeIds) {
                CoreModelNode n = graph.findNodeById(nid);
                if (n == null) continue;
                putPos(positions, n.id, n.posX, n.posY);
                if (n.isCompoundNode()) {
                    for (CoreModelNode sib : graph.findCompoundSiblingNodes(n.getCompoundGroupId())) { putPos(positions, sib.id, sib.posX, sib.posY); }
                    CoreModelBox cf = graph.findCompoundBox(n.getCompoundGroupId());
                    if (cf != null) putPos(positions, cf.id, cf.posX, cf.posY);
                }
            }
            for (String noteId : screen.selectionModel.selectedNoteIds) {
                CoreModelBox.Note note = graph.findStickyNoteById(noteId);
                if (note != null) putPos(positions, note.id, note.posX, note.posY);
            }
        }

        private void captureBoxPositions(CoreModelBox box, CoreModelGraph graph, Map<String, double[]> positions) {
            putPos(positions, box.id, box.posX, box.posY);
            if (box.boxKind == BoxKind.COMPOUND) {
                for (CoreModelNode sn : graph.findCompoundSiblingNodes(box.compoundGroupId)) { putPos(positions, sn.id, sn.posX, sn.posY); }
            } else {
                for (CoreModelNode sn : box.getEnclosedNodes(graph)) { if (!sn.isCompoundNode()) putPos(positions, sn.id, sn.posX, sn.posY); }
                for (CoreModelBox.Note sn : box.getEnclosedNotes(graph)) { putPos(positions, sn.id, sn.posX, sn.posY); }
            }
        }

        public boolean handleMouseDragged(double canvasMouseX, double canvasMouseY, ClientGuiScreen screen, double lastDragCanvasX, double lastDragCanvasY, Map<String, double[]> dragStartPositions) {
            if (resizingBox != null) {
                applyBoxResize(canvasMouseX, canvasMouseY, screen);
                return true;
            }
            return dragCarried(screen, canvasMouseX, canvasMouseY, lastDragCanvasX, lastDragCanvasY, dragStartPositions);
        }

        private void applyBoxResize(double canvasMouseX, double canvasMouseY, ClientGuiScreen screen) {
            boolean isSnap = Screen.hasControlDown() || CoreStorage.getInstance().isGridSnapEnabled();
            int gridSize = gridSize();
            double minWidth = CoreModelBox.MIN_WIDTH;
            double minHeight = CoreModelBox.MIN_HEIGHT;
            double rawDeltaX = canvasMouseX - resizeBoxStartX;
            double rawDeltaY = canvasMouseY - resizeBoxStartY;
            double targetRightX = origBoxX + origBoxWidth + rawDeltaX;
            double targetLeftX = origBoxX + rawDeltaX;
            double targetBottomY = origBoxY + origBoxHeight + rawDeltaY;
            double targetTopY = origBoxY + rawDeltaY;
            if (isSnap) {
                targetRightX = snap(targetRightX, gridSize);
                targetLeftX = snap(targetLeftX, gridSize);
                targetBottomY = snap(targetBottomY, gridSize);
                targetTopY = snap(targetTopY, gridSize);
            }
            switch (resizeBoxDir) {
                case EAST, NORTH_EAST, SOUTH_EAST -> resizingBox.setWidth(Math.max(minWidth, targetRightX - origBoxX));
                case WEST, NORTH_WEST, SOUTH_WEST -> {
                    double newLeftX = Math.min(targetLeftX, origBoxX + origBoxWidth - minWidth);
                    resizingBox.posX = newLeftX;
                    resizingBox.setWidth(origBoxX + origBoxWidth - newLeftX);
                }
                default -> {}
            }
            switch (resizeBoxDir) {
                case SOUTH, SOUTH_WEST, SOUTH_EAST -> resizingBox.setHeight(Math.max(minHeight, targetBottomY - origBoxY));
                case NORTH, NORTH_WEST, NORTH_EAST -> {
                    double newTopY = Math.min(targetTopY, origBoxY + origBoxHeight - minHeight);
                    resizingBox.posY = newTopY;
                    resizingBox.setHeight(origBoxY + origBoxHeight - newTopY);
                }
                default -> {}
            }
        }

        public boolean handleMouseReleased(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            if (button != 0) return false;
            if (resizingBox != null) {
                if (origBoxX != resizingBox.posX || origBoxY != resizingBox.posY || origBoxWidth != resizingBox.width || origBoxHeight != resizingBox.height) {
                    screen.recordCommand(new CoreHistory.ResizeBox(resizingBox.id, origBoxX, origBoxY, origBoxWidth, origBoxHeight, resizingBox.posX, resizingBox.posY, resizingBox.width, resizingBox.height, "Resize frame " + resizingBox.title));
                    screen.wireRenderer.markDirty();
                }
                resizingBox = null;
                resizeBoxDir = ClientRenderBox.ResizeDirection.NONE;
                return true;
            }
            return dropCarried(screen, dragStartPositions);
        }
    }

    private static int gridSize() {
        int gridSize = CoreStorage.getInstance().getGridSnapSize();
        return gridSize <= 0 ? 16 : gridSize;
    }

    private static double snap(double value, int gridSize) { return Math.round(value / (double) gridSize) * (double) gridSize; }

    /**
     * Moves every box, machine and note in {@code starts} with the mouse. With grid snap, the item under the mouse
     * (primaryId) snaps to the grid and the rest move by the same amount; otherwise each moves by the last mouse step.
     */
    private static void dragAll(CoreModelGraph graph, Map<String, double[]> starts, String primaryId, double totalDx, double totalDy, double stepDx, double stepDy) {
        if (Screen.hasControlDown() || CoreStorage.getInstance().isGridSnapEnabled()) {
            int gridSize = gridSize();
            double[] primaryStart = starts.get(primaryId);
            double dx = snap(primaryStart[0] + totalDx, gridSize) - primaryStart[0];
            double dy = snap(primaryStart[1] + totalDy, gridSize) - primaryStart[1];
            starts.forEach((id, start) -> moveTo(graph, id, start[0] + dx, start[1] + dy, Toggle.OFF));
        }
        else { for (String id : starts.keySet()) moveTo(graph, id, stepDx, stepDy, Toggle.ON); }
    }

    /** Moves the box, machine or note with this id: to (x, y), or by (x, y) when {@code relative}. */
    private static void moveTo(CoreModelGraph graph, String id, double x, double y, Toggle relative) {
        CoreModelBox f = graph.findBoxById(id);
        if (f != null) {
            f.setPos(relative == Toggle.ON ? f.posX + x : x, relative == Toggle.ON ? f.posY + y : y);
            return;
        }
        CoreModelNode n = graph.findNodeById(id);
        if (n != null) {
            n.setPos(relative == Toggle.ON ? n.posX + x : x, relative == Toggle.ON ? n.posY + y : y);
            return;
        }
        CoreModelBox.Note note = graph.findStickyNoteById(id);
        if (note != null) note.setPos(relative == Toggle.ON ? note.posX + x : x, relative == Toggle.ON ? note.posY + y : y);
    }

    /** Records one undo step for everything that moved since {@code starts} was captured, then clears it. */
    private static void recordMove(ClientGuiScreen screen, Map<String, double[]> starts) {
        CoreModelGraph graph = screen.getGraph();
        if (graph == null || starts.isEmpty()) return;
        var nodeDeltas = new HashMap<String, double[]>();
        var noteDeltas = new HashMap<String, double[]>();
        var boxDeltas = new HashMap<String, double[]>();
        for (var entry : starts.entrySet()) {
            String id = entry.getKey();
            double[] orig = entry.getValue();
            CoreModelNode n = graph.findNodeById(id);
            CoreModelBox f = graph.findBoxById(id);
            CoreModelBox.Note note = graph.findStickyNoteById(id);
            double[] delta;
            Map<String, double[]> target;
            if (n != null) {
                delta = new double[]{n.posX - orig[0], n.posY - orig[1]};
                target = nodeDeltas;
            } else if (f != null) {
                delta = new double[]{f.posX - orig[0], f.posY - orig[1]};
                target = boxDeltas;
            } else if (note != null) {
                delta = new double[]{note.posX - orig[0], note.posY - orig[1]};
                target = noteDeltas;
            }
            else { continue; }
            if (Math.abs(delta[0]) > 0.001 || Math.abs(delta[1]) > 0.001) { target.put(id, delta); }
        }
        if (!nodeDeltas.isEmpty() || !noteDeltas.isEmpty() || !boxDeltas.isEmpty()) {
            screen.recordCommand(new CoreHistory.MoveComponents(nodeDeltas, noteDeltas, boxDeltas));
            if (!nodeDeltas.isEmpty()) { screen.markSummaryDirty(); }
            else { screen.wireRenderer.markDirty(); }
        }
        starts.clear();
    }

    public static class Notes extends Carrying {
        private CoreModelBox.Note resizingNote = null;
        private double resizeNoteStartX, resizeNoteStartY;
        private double origNoteWidth, origNoteHeight;
        private long lastNoteHeaderClickTime = 0;
        private CoreModelBox.Note lastClickedNote = null;

        public boolean handleMouseClicked(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;
            for (int i = graph.getStickyNotes().size() - 1; i >= 0; i--) {
                CoreModelBox.Note note = graph.getStickyNotes().get(i);
                ClientRender.Notes.NoteAction action = ClientRender.Notes.getClickedAction(note, canvasMouseX, canvasMouseY);
                if (action != ClientRender.Notes.NoteAction.NONE) { return button == 0 && executeNoteAction(action, note, canvasMouseX, canvasMouseY, screen); }
                if (note.isPointInside(canvasMouseX, canvasMouseY) && button == 0) { return handleNoteBodyClick(note, canvasMouseX, canvasMouseY, screen, dragStartPositions); }
            }
            return false;
        }

        private boolean executeNoteAction(ClientRender.Notes.NoteAction action, CoreModelBox.Note note, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen) {
            switch (action) {
                case RESIZE -> {
                    resizingNote = note;
                    resizeNoteStartX = canvasMouseX;
                    resizeNoteStartY = canvasMouseY;
                    origNoteWidth = note.width;
                    origNoteHeight = note.height;
                }
                case DELETE -> {
                    screen.getGraph().removeStickyNote(note);
                    screen.recordCommand(new CoreHistory.RemoveNotes(List.of(note), "Delete sticky note"));
                    screen.markSummaryDirty();
                    playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
                }
                case COLOR -> {
                    int oldColor = note.color;
                    note.cycleColor();
                    screen.recordCommand(new CoreHistory.ModifyNote(note.id, note.title, note.title, note.content, note.content, oldColor, note.color));
                    screen.wireRenderer.markDirty();
                    playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F);
                }
                default -> { return false; }
            }
            return true;
        }

        private boolean handleNoteBodyClick(CoreModelBox.Note note, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            long now = System.currentTimeMillis();
            if (now - lastNoteHeaderClickTime < 350 && note.equals(lastClickedNote)) {
                screen.dialogManager.openNoteEditDialog(note);
                lastNoteHeaderClickTime = 0;
                lastClickedNote = null;
                return true;
            }
            lastNoteHeaderClickTime = now;
            lastClickedNote = note;
            if (Screen.hasShiftDown()) { screen.selectionModel.toggleNote(note.id); }
            else if (!screen.selectionModel.isNoteSelected(note.id)) { screen.selectionModel.selectNote(note.id, Toggle.OFF); }
            if (note.isPointInHeader(canvasMouseX, canvasMouseY)) {
                carry(note.id, canvasMouseX, canvasMouseY, dragStartPositions);
                CoreModelGraph graph = screen.getGraph();
                if (graph == null) return true;
                if (screen.selectionModel.isNoteSelected(note.id)) {
                    for (String id : screen.selectionModel.selectedNodeIds) {
                        CoreModelNode sn = graph.findNodeById(id);
                        if (sn != null) dragStartPositions.put(sn.id, new double[]{sn.posX, sn.posY});
                    }
                    for (String id : screen.selectionModel.selectedNoteIds) {
                        CoreModelBox.Note sn = graph.findStickyNoteById(id);
                        if (sn != null) dragStartPositions.put(sn.id, new double[]{sn.posX, sn.posY});
                    }
                    for (String id : screen.selectionModel.selectedBoxIds) {
                        CoreModelBox sf = graph.findBoxById(id);
                        if (sf != null) dragStartPositions.put(sf.id, new double[]{sf.posX, sf.posY});
                    }
                } else {
                    dragStartPositions.put(note.id, new double[]{note.posX, note.posY});
                }
            }
            return true;
        }

        public boolean handleMouseDragged(double canvasMouseX, double canvasMouseY, ClientGuiScreen screen, double lastDragCanvasX, double lastDragCanvasY, Map<String, double[]> dragStartPositions) {
            if (resizingNote != null) {
                double targetRightX = resizingNote.posX + origNoteWidth + (canvasMouseX - resizeNoteStartX);
                double targetBottomY = resizingNote.posY + origNoteHeight + (canvasMouseY - resizeNoteStartY);
                if (Screen.hasControlDown() || CoreStorage.getInstance().isGridSnapEnabled()) {
                    targetRightX = snap(targetRightX, gridSize());
                    targetBottomY = snap(targetBottomY, gridSize());
                }
                resizingNote.setWidth(Math.max(100, targetRightX - resizingNote.posX));
                resizingNote.setHeight(Math.max(60, targetBottomY - resizingNote.posY));
                return true;
            }
            return dragCarried(screen, canvasMouseX, canvasMouseY, lastDragCanvasX, lastDragCanvasY, dragStartPositions);
        }

        public boolean handleMouseReleased(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            if (button != 0) return false;
            if (resizingNote != null) {
                double newW = resizingNote.width;
                double newH = resizingNote.height;
                if (Math.abs(origNoteWidth - newW) > 0.1 || Math.abs(origNoteHeight - newH) > 0.1) { screen.recordCommand(new CoreHistory.ResizeNote(resizingNote.id, origNoteWidth, origNoteHeight, newW, newH, "Resize sticky note")); }
                resizingNote = null;
                screen.wireRenderer.markDirty();
                return true;
            }
            return dropCarried(screen, dragStartPositions);
        }
    }

    /** Handles canvas panning (middle/right-click dragging) and smooth cursor-anchored zooming. */
    public static class PanZoom {
        private double panStartX = 0;
        private double panStartY = 0;

        public void startPan(double mouseX, double mouseY) {
            panStartX = mouseX;
            panStartY = mouseY;
        }

        /** Moves the board with the mouse while the input is {@link ClientGuiInput.Panning}. */
        public void panTo(double mouseX, double mouseY, ClientGuiScreen screen) {
            screen.setPanX(screen.panX + (mouseX - panStartX));
            screen.setPanY(screen.panY + (mouseY - panStartY));
            panStartX = mouseX;
            panStartY = mouseY;
        }

        /** Zooms around the mouse pointer, one whole screen pixel per board pixel at a time so text stays sharp, and in free steps when zoomed out further. */
        public boolean handleMouseScrolled(double mouseX, double mouseY, double delta, ClientGuiScreen screen) {
            double oldZoom = screen.zoom, px = screen.viewportTransform.pixels(), p = oldZoom * px;
            double newZoom = screen.crispZoom(clamp((p < 1 || (p < 2 - EPS && delta < 0) ? p * (delta > 0 ? 1.25 : 0.8) : Math.round(p) + Math.signum(delta)) / px, 0.25, 3.0));
            if (Math.abs(newZoom - oldZoom) < EPS) return false;
            double pivotCanvasX = screen.toCanvasX(mouseX);
            double pivotCanvasY = screen.toCanvasY(mouseY);
            screen.setZoom(newZoom);
            screen.setPanX(mouseX - pivotCanvasX * newZoom);
            screen.setPanY(mouseY - pivotCanvasY * newZoom);
            return true;
        }
    }

    /** The + marker for adding a recipe, from a double-click or a wire dropped on empty board. */
    public static class QuickAdd {
        private Toggle hasQuickAddMarker = Toggle.OFF;
        public double quickAddMarkerCanvasX = 0;
        public double quickAddMarkerCanvasY = 0;
        private long quickAddMarkerTime = 0;
        private long lastMarkerHoverTime = 0;
        // Quick Add Contextual Wire Binding
        public CoreModelNode quickAddWireSourceNode = null;
        public int quickAddWirePortIdx = -1;
        public Side quickAddWireSide = Side.OUTPUT;
        public CoreModelRecipe.Stack quickAddWireStack = null;
        public Toggle quickAddWireShiftBalance = Toggle.OFF;

        /** The marker disappears on its own after four seconds. */
        public boolean hasQuickAddMarker() {
            if (hasQuickAddMarker == Toggle.ON && System.currentTimeMillis() - quickAddMarkerTime > 4000) clearQuickAddMarker();
            return hasQuickAddMarker == Toggle.ON;
        }

        public void checkMarkerCursorDistance(double canvasMouseX, double canvasMouseY) {
            if (hasQuickAddMarker == Toggle.OFF) return;
            // Distance from the mouse to the marker's 96x28 box.
            double dx = Math.max(0, Math.max(quickAddMarkerCanvasX - 48 - canvasMouseX, canvasMouseX - (quickAddMarkerCanvasX + 48)));
            double dy = Math.max(0, Math.max(quickAddMarkerCanvasY - 14 - canvasMouseY, canvasMouseY - (quickAddMarkerCanvasY + 14)));
            double dist = Math.hypot(dx, dy);
            long now = System.currentTimeMillis();
            if (dist <= 15.0) { lastMarkerHoverTime = now; }
            else if (dist > 60.0 || (dist > 35.0 && now - lastMarkerHoverTime > 350)) { clearQuickAddMarker(); }
        }

        public boolean hasQuickAddWireContext() { return quickAddWireSourceNode != null; }

        public void clearQuickAddMarker() {
            hasQuickAddMarker = Toggle.OFF;
            setWire(null, -1, Side.OUTPUT, null, Toggle.OFF);
        }

        public void triggerContextualMarker(double canvasX, double canvasY, CoreModelNode srcNode, int portIdx, Side side, CoreModelRecipe.Stack stack, Toggle shiftBalance) {
            hasQuickAddMarker = Toggle.ON;
            quickAddMarkerCanvasX = canvasX;
            quickAddMarkerCanvasY = canvasY;
            quickAddMarkerTime = System.currentTimeMillis();
            setWire(srcNode, portIdx, side, stack, shiftBalance);
        }

        private void setWire(CoreModelNode srcNode, int portIdx, Side side, CoreModelRecipe.Stack stack, Toggle shiftBalance) {
            quickAddWireSourceNode = srcNode;
            quickAddWirePortIdx = portIdx;
            quickAddWireSide = side;
            quickAddWireStack = stack;
            quickAddWireShiftBalance = shiftBalance;
        }
    }

    /** Marquee selection of machines, Boxes and notes, while the input is {@link ClientGuiInput.BoxSelecting}. */
    public static class Selection {
        public double boxSelectStartX, boxSelectStartY;
        public double boxSelectCurX, boxSelectCurY;

        public void startBoxSelection(double canvasX, double canvasY) {
            boxSelectStartX = boxSelectCurX = canvasX;
            boxSelectStartY = boxSelectCurY = canvasY;
        }

        public void updateBoxSelection(double canvasX, double canvasY) {
            boxSelectCurX = canvasX;
            boxSelectCurY = canvasY;
        }

        public void finishBoxSelection(ClientGuiScreen screen, Toggle shiftOrCtrlDown) {
            double minX = Math.min(boxSelectStartX, boxSelectCurX);
            double maxX = Math.max(boxSelectStartX, boxSelectCurX);
            double minY = Math.min(boxSelectStartY, boxSelectCurY);
            double maxY = Math.max(boxSelectStartY, boxSelectCurY);
            if (shiftOrCtrlDown == Toggle.OFF) screen.clearSelection();
            // A machine is selected when the box covers enough of it; otherwise only the slots inside the box are.
            for (ClientGuiCard w : screen.nodeWidgets) {
                CoreModelNode n = w.node;
                double nw = w.node.getCardWidth();
                double nh = w.getHeight();
                double interW = Math.min(maxX, n.posX + nw) - Math.max(minX, n.posX);
                double interH = Math.min(maxY, n.posY + nh) - Math.max(minY, n.posY);
                if (interW <= 0 || interH <= 0) continue;
                double nodeArea = nw * nh;
                double ratio = nodeArea > 0 ? (interW * interH / nodeArea) : 1.0;
                if (ratio >= 0.35 || n.isJunction()) { screen.selectNode(n.id, Toggle.ON); }
                else {
                    boolean inputMatched = selectPorts(screen, n, w, Side.INPUT, n.getVisibleInputIndices(), minX, minY, maxX, maxY);
                    boolean outputMatched = selectPorts(screen, n, w, Side.OUTPUT, n.getVisibleOutputIndices(), minX, minY, maxX, maxY);
                    if (!inputMatched && !outputMatched && ratio > 0.15) screen.selectNode(n.id, Toggle.ON);
                }
            }
            for (CoreModelBox f : screen.getGraph().getBoxes()) {
                if (f.posX < maxX && f.posX + f.width > minX && f.posY < maxY && f.posY + f.height > minY) { screen.selectionModel.selectBox(f.id, Toggle.ON); }
            }
            for (CoreModelBox.Note note : screen.getGraph().getStickyNotes()) {
                if (note.posX < maxX && note.posX + note.width > minX && note.posY < maxY && note.posY + note.height > minY) { screen.selectionModel.selectNote(note.id, Toggle.ON); }
            }
        }

        public void renderMarquee(GuiGraphics graphics, ClientGuiScreen screen) {
            int minX = (int) Math.floor(Math.min(boxSelectStartX, boxSelectCurX));
            int maxX = (int) Math.ceil(Math.max(boxSelectStartX, boxSelectCurX));
            int minY = (int) Math.floor(Math.min(boxSelectStartY, boxSelectCurY));
            int maxY = (int) Math.ceil(Math.max(boxSelectStartY, boxSelectCurY));
            // Highlight the machines the box touches.
            for (ClientGuiCard w : screen.nodeWidgets) {
                CoreModelNode n = w.node;
                double nx = n.posX;
                double ny = n.posY;
                int nw = w.node.getCardWidth();
                int nh = w.getHeight();
                if (nx < maxX && nx + nw > minX && ny < maxY && ny + nh > minY) {
                    int x = (int) nx;
                    int y = (int) ny;
                    graphics.fill(x - 2, y - 2, x + nw + 2, y + nh + 2, Theme.alpha(Theme.SELECTED, 0x2E));
                    graphics.renderOutline(x - 2, y - 2, nw + 4, nh + 4, Theme.SELECTED);
                }
            }
            graphics.fill(minX, minY, maxX, maxY, Theme.alpha(Theme.SELECTED, 0x18));
            graphics.renderOutline(minX, minY, maxX - minX, maxY - minY, Theme.SELECTED);
        }

        private boolean selectPorts(ClientGuiScreen screen, CoreModelNode n, ClientGuiCard w, Side side, List<Integer> indices, double minX, double minY, double maxX, double maxY) {
            boolean matched = false;
            for (int idx : indices) {
                if (w.isPortOverlapping(side, idx, minX, minY, maxX, maxY)) {
                    screen.selectionModel.selectPort(n.id, side, idx, Toggle.ON);
                    matched = true;
                }
            }
            return matched;
        }
    }

    private static Map<String, Double> machineCounts(List<CoreModelNode> nodes) {
        var counts = new HashMap<String, Double>();
        for (CoreModelNode n : nodes) counts.put(n.id, n.getMachineCount());
        return counts;
    }

    /** One undo step per machine whose count moved since {@code oldCounts} was taken. */
    private static List<CoreHistory.Command> machineCountChanges(List<CoreModelNode> nodes, Map<String, Double> oldCounts) {
        var subCmds = new ArrayList<CoreHistory.Command>();
        for (CoreModelNode n : nodes) {
            double oldC = oldCounts.getOrDefault(n.id, 1.0);
            double newC = n.getMachineCount();
            if (Math.abs(oldC - newC) > EPS) { subCmds.add(CoreHistory.ModifyProperty.machineCount(n.id, oldC, newC)); }
        }
        return subCmds;
    }
}
