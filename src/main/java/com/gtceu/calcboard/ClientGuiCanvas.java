package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

public final class ClientGuiCanvas {
    private ClientGuiCanvas() {}

    public static class ContextMenu {

        private final ClientGuiScreen screen;
        public boolean open = false;
        private int menuX = 0;
        private int menuY = 0;
        private int menuW = 160;
        private final List<Item> items = new ArrayList<>();

        public ContextMenu(ClientGuiScreen screen) {
            this.screen = screen;
        }

        /** A menu row. A null labelKey draws a dividing line. */
        private record Item(String labelKey, String icon, String shortcut, Runnable action, boolean danger) {
            int height() {
                return labelKey == null ? 5 : 18;
            }
        }

        private void add(String labelKey, String icon, String shortcut, Runnable action) {
            items.add(new Item(labelKey, icon, shortcut, action, false));
        }

        private void addDanger(String labelKey, String icon, String shortcut, Runnable action) {
            items.add(new Item(labelKey, icon, shortcut, action, true));
        }

        private void addSeparator() {
            items.add(new Item(null, null, null, null, false));
        }

        private void show(double screenX, double screenY) {
            menuX = (int) screenX;
            menuY = (int) screenY;
            open = true;
        }

        public void close() {
            open = false;
            items.clear();
        }

        public void openForCanvas(double screenX, double screenY, double canvasX, double canvasY) {
            items.clear();
            add("gui.gtcalcboard.menu.add_recipe", "+", "Space", () -> {
                if (screen.dialogManager.searchDialog != null) screen.dialogManager.searchDialog.openAt(canvasX, canvasY);
            });
            add("gui.gtcalcboard.menu.paste", "📋", "Ctrl+V", () -> screen.pasteSelection(canvasX, canvasY));
            add("gui.gtcalcboard.menu.add_sticky_note", "📝", "N", () -> screen.actionHandler.createNoteAt(canvasX, canvasY));
            add("gui.gtcalcboard.menu.add_junction", "J", "J", () -> screen.actionHandler.addRerouteNodeAt(canvasX, canvasY));
            if (screen.actionHandler.isModuleSubPage()) {
                add("gui.gtcalcboard.menu.add_module_pins", "⇄", null, screen.actionHandler::addMissingModulePins);
            }
            addSeparator();
            add("gui.gtcalcboard.menu.auto_connect", "↔", "Shift+C", () -> screen.toolbarWidget.actionHandler.performAutoConnect());
            add("gui.gtcalcboard.menu.auto_ratio", "⚖", "Alt+R", () -> screen.toolbarWidget.actionHandler.performDefaultAutoRatio());
            addSeparator();
            add("gui.gtcalcboard.arrange", "▤", null, screen.actionHandler::arrangeBoard);
            add("gui.gtcalcboard.menu.fit_view", "⌖", "Home", screen.actionHandler::fitToView);
            add("gui.gtcalcboard.menu.page_settings", "⚙", "Alt+P", screen::openPageSettingsDialog);
            show(screenX, screenY);
        }

        public void openForNode(double screenX, double screenY, ClientGuiCard widget) {
            CoreModelNode node = widget.node;
            items.clear();
            if (node.isJunction()) {
                add("gui.gtcalcboard.menu.configure_junction", "⚙", null, () -> screen.dialogManager.openJunctionSupplyDialog(node));
                addInspect(widget, "ℹ");
                if (node.hasTargetBatch()) {
                    add("gui.gtcalcboard.menu.reset_target_batch", "↺", null, () -> {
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
            } else if (node.isBoundaryPin()) {
                add("gui.gtcalcboard.menu.rename_pin", "✎", null, () -> widget.nameEditor.startEditing());
                addInspect(widget, "⚙");
                addFlip(widget);
                addSeparator();
            } else {
                if (node.isModule()) {
                    add("gui.gtcalcboard.subpage.open_canvas", "📦", "Enter", () -> screen.openModuleSubPage(node));
                }
                add("gui.gtcalcboard.menu.switch_recipe", "⟲", null, () -> screen.dialogManager.openRecipeSwitchDialog(node));
                addBaseAnchorToggle(node);
                addInspect(widget, "⚙");
                addSeparator();
                if (screen.getGraph() != null && CoreSolverEfficiency.findDampedLoopMetaForNode(screen.getGraph(), node) != null) {
                    addSteadyState(node.id);
                }
                addDuplicate(node);
                addFlip(widget);
            }
            addDanger("gui.gtcalcboard.menu.delete_node", "✕", "Del", () -> screen.actionHandler.removeNode(widget));
            show(screenX, screenY);
        }

        private void addInspect(ClientGuiCard widget, String icon) {
            add("gui.gtcalcboard.menu.inspect_node", icon, null, () -> {
                screen.selectNode(widget.node.id, false);
                screen.nodeInspectorPanel.setTargetWidget(widget);
            });
        }

        private void addBaseAnchorToggle(CoreModelNode node) {
            add("gui.gtcalcboard.menu.toggle_base_anchor", "⌖", null, () -> ClientGuiCard.Interaction.handleTargetBaseToggle(screen, node));
        }

        private void addDuplicate(CoreModelNode node) {
            add("gui.gtcalcboard.menu.duplicate_node", "⎘", "Ctrl+D", () -> {
                screen.selectNode(node.id, false);
                screen.duplicateSelection();
            });
        }

        private void addFlip(ClientGuiCard widget) {
            add("gui.gtcalcboard.menu.flip_node", "➔", "F", () -> {
                CoreModelNode node = widget.node;
                boolean oldFlipped = node.isFlipped;
                node.isFlipped = !oldFlipped;
                screen.recordCommand(new CoreHistoryCommands.FlipNodes(node, oldFlipped, !oldFlipped));
                if (screen.getGraph() != null) screen.getGraph().cleanupInvalidConnections();
                screen.markSummaryDirty();
                widget.invalidateCache();
            });
        }

        /** The steady-state item, followed by a dividing line. */
        private void addSteadyState(String nodeId) {
            add("gui.gtcalcboard.menu.scale_steady_state", "🔄", "Shift+R-Click", () -> screen.actionHandler.scaleLoopToSteadyState(nodeId));
            addSeparator();
        }

        public void openForSelection(double screenX, double screenY) {
            items.clear();
            if (screen.getEffectiveSelectedNodeIds().size() >= 2) {
                add("gui.gtcalcboard.menu.auto_connect", "↔", "Shift+C", screen::performAutoConnectForSelection);
            }
            add("gui.gtcalcboard.menu.create_frame", "▤", "Ctrl+G", screen.actionHandler::createFrameFromSelection);
            add("gui.gtcalcboard.menu.group_module", "📦", "Ctrl+Shift+G", screen.toolbarWidget.actionHandler::performGroupIntoModule);
            add("gui.gtcalcboard.menu.shared_frame", "⧉", "Ctrl+Shift+S", screen.actionHandler::createSharedMachineFrameFromSelection);
            addSeparator();
            add("gui.gtcalcboard.auto_ratio", "⚖", "Alt+R", screen.toolbarWidget.actionHandler::performAutoRatio);
            addSeparator();
            add("gui.gtcalcboard.menu.copy_selection", "📋", "Ctrl+C", screen::copySelection);
            add("gui.gtcalcboard.menu.duplicate_selection", "⎘", "Ctrl+D", screen::duplicateSelection);
            addDanger("gui.gtcalcboard.menu.delete_selection", "✕", "Del", screen::deleteSelection);
            show(screenX, screenY);
        }

        public void openForPort(double screenX, double screenY, ClientGuiCard widget, boolean isInput, int portIndex) {
            CoreModelNode node = widget.node;
            CoreModelGraph graph = screen.getGraph();
            items.clear();
            add(isInput ? "gui.gtcalcboard.menu.find_maker" : "gui.gtcalcboard.menu.find_user", "🔍", null,
                    () -> openSearchFromSlot(widget, isInput, portIndex));
            addSeparator();
            CoreSolver.PortFlowStats portStats = isInput && graph != null ? graph.getInputPortStats(node, portIndex) : null;
            if (portStats != null && portStats.isSteadyStateRecirculating()) {
                addSteadyState(node.id);
            }
            if (screen.actionHandler.isModuleSubPage() && !CoreSolverModules.BoundaryPins.hasPin(graph, node, isInput, portIndex)) {
                add(isInput ? "gui.gtcalcboard.menu.make_module_input" : "gui.gtcalcboard.menu.make_module_output", "⇄", null,
                        () -> screen.actionHandler.addModulePin(node, isInput, portIndex));
            }
            if (!isInput) {
                add(node.portVisibility.isOutputPortVoided(portIndex) ? "gui.gtcalcboard.menu.unvoid_port" : "gui.gtcalcboard.menu.void_port", "🗑", "Shift+R-Click",
                        () -> widget.toggleOutputPortVoid(portIndex));
                add("gui.gtcalcboard.menu.target_rate", "⚡", "Ctrl+L-Click", () -> screen.dialogManager.openTargetOutputRateDialog(node, portIndex));
            }
            if (isInput && portIndex >= 0 && portIndex < node.inputs.size() && node.inputs.get(portIndex).hasAlternatives()) {
                add("gui.gtcalcboard.menu.cycle_alternative", "🔄", "Wheel", () -> ClientGuiCard.Interaction.handleInputPortScroll(widget, portIndex, -1));
            }
            CoreSolverOres.OreSlot oreSlot = CoreSolverOres.findOreSlot(graph, node, isInput, portIndex);
            if (oreSlot != null) {
                add("gui.gtcalcboard.menu.swap_ore", "⟲", null, () -> screen.dialogManager.openSwapOreDialog(oreSlot));
            }
            if (widget.isPortWired(isInput, portIndex)) {
                add("gui.gtcalcboard.menu.cut_port_wires", "✂", null, () -> widget.cutPortWires(isInput, portIndex));
            }
            addDanger("gui.gtcalcboard.menu.hide_port", "👁", null, () -> widget.hidePortAndDisconnectWires(isInput, portIndex));
            show(screenX, screenY);
        }

        /** Searches recipes for one slot. The pick lands beside the card, already wired. */
        private void openSearchFromSlot(ClientGuiCard widget, boolean isInput, int portIndex) {
            if (screen.dialogManager.searchDialog == null) return;
            CoreModelNode node = widget.node;
            List<CoreModelRecipe.Stack> stacks = isInput ? node.inputs : node.outputs;
            if (portIndex < 0 || portIndex >= stacks.size()) return;
            double x = isInput ? node.posX - 40 : node.posX + widget.node.getCardWidth() + 40;
            double y = isInput ? widget.portY(true, portIndex) : widget.portY(false, portIndex);
            screen.dialogManager.searchDialog.openForContextualWire(node, portIndex, isInput, stacks.get(portIndex), x, y, false);
        }

        public void openForFrame(double screenX, double screenY, CoreModelBox frame) {
            items.clear();
            CoreModelGraph graph = screen.getGraph();
            if (graph != null) {
                for (CoreModelNode n : frame.getEnclosedNodes(graph)) {
                    if (n != null && !n.isJunction() && CoreSolverEfficiency.findDampedLoopMetaForNode(graph, n) != null) {
                        addSteadyState(n.id);
                        break;
                    }
                }
            }
            if (frame.isSharedMachineFrame) {
                add("gui.gtcalcboard.frame.btn_sync_demand", "⚡", null, () -> screen.canvasHandler.ctx.frames.syncSharedPoolDemand(frame, screen));
                add("gui.gtcalcboard.menu.flip_node", "➔", "F", () -> screen.canvasHandler.ctx.frames.flipFrame(frame, screen));
            }
            add("gui.gtcalcboard.menu.configure_frame", "⚙", null, () -> screen.dialogManager.openFrameEditDialog(frame));
            addDanger("gui.gtcalcboard.menu.delete_frame", "✕", "Del", () -> {
                if (screen.getGraph() == null) return;
                screen.getGraph().removeFrame(frame);
                screen.recordCommand(new CoreHistoryCommands.RemoveFrames(List.of(frame), "Delete frame " + frame.title));
                screen.markSummaryDirty();
            });
            show(screenX, screenY);
        }

        private int left() {
            return Math.min(menuX, screen.width - menuW - 8);
        }

        private int top(int menuH) {
            return Math.min(menuY, screen.height - menuH - 8);
        }

        private int menuHeight() {
            int menuH = 6;
            for (Item it : items) menuH += it.height();
            return menuH;
        }

        public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!open || items.isEmpty()) return;

            menuW = 160;
            for (Item it : items) {
                if (it.labelKey() == null) continue;
                int itemW = 26 + font.width(Component.translatable(it.labelKey()).getString());
                if (it.shortcut() != null && !it.shortcut().isEmpty()) itemW += 16 + font.width(it.shortcut());
                menuW = Math.max(menuW, itemW);
            }
            int menuH = menuHeight();
            int mx = left();
            int my = top(menuH);

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 450.0f);
            graphics.fill(mx, my, mx + menuW, my + menuH, 0xF5111827);
            graphics.renderOutline(mx, my, menuW, menuH, 0xFF374151);

            int curY = my + 3;
            for (Item it : items) {
                if (it.labelKey() == null) {
                    graphics.fill(mx + 4, curY + 2, mx + menuW - 4, curY + 3, 0xFF1F2937);
                } else {
                    boolean hovered = mouseX >= mx + 2 && mouseX <= mx + menuW - 2 && mouseY >= curY && mouseY <= curY + 16;
                    if (hovered) graphics.fill(mx + 2, curY, mx + menuW - 2, curY + 16, it.danger() ? 0xFF5A1C1C : 0xFF1E293B);
                    graphics.drawString(font, it.icon(), mx + 6, curY + 4, it.danger() ? 0xFFEF4444 : 0xFF38BDF8, false);
                    int labelCol = hovered ? 0xFFFFFFFF : (it.danger() ? 0xFFFCA5A5 : 0xFFE2E8F0);
                    graphics.drawString(font, Component.translatable(it.labelKey()).getString(), mx + 18, curY + 4, labelCol, false);
                    if (it.shortcut() != null) {
                        graphics.drawString(font, it.shortcut(), mx + menuW - font.width(it.shortcut()) - 6, curY + 4, 0xFF64748B, false);
                    }
                }
                curY += it.height();
            }
            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!open) return false;
            int menuH = menuHeight();
            int mx = left();
            int my = top(menuH);
            if (mouseX < mx || mouseX > mx + menuW || mouseY < my || mouseY > my + menuH) {
                close();
                return false;
            }
            if (button != 0) return true;

            int curY = my + 3;
            for (Item it : items) {
                if (it.labelKey() != null && mouseY >= curY && mouseY <= curY + 16) {
                    Runnable act = it.action();
                    close();
                    act.run();
                    return true;
                }
                curY += it.height();
            }
            return true;
        }
    }

    public static class Boxes {

        private CoreModelBox draggingFrame = null;
        private CoreModelBox resizingFrame = null;
        private ClientRenderBox.ResizeDirection resizeFrameDir = ClientRenderBox.ResizeDirection.NONE;
        private double resizeFrameStartX, resizeFrameStartY;
        private double origFrameX, origFrameY;
        private double origFrameWidth, origFrameHeight;
        private long lastFrameHeaderClickTime = 0;
        private double dragStartMouseCanvasX, dragStartMouseCanvasY;
        private CoreModelBox lastClickedFrame = null;

        public boolean handleMouseClicked(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen,
                                          Map<String, double[]> dragStartPositions) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            for (int i = graph.getFrames().size() - 1; i >= 0; i--) {
                CoreModelBox frame = graph.getFrames().get(i);
                ClientRenderBox.FrameAction action = ClientRenderBox.getClickedAction(frame, canvasMouseX, canvasMouseY);
                if (action != ClientRenderBox.FrameAction.NONE) {
                    return button == 0 && executeFrameAction(action, frame, canvasMouseX, canvasMouseY, screen);
                }
                if (frame.isSharedMachineFrame && frame.isFolded()
                        && handleFoldedCardClick(frame, canvasMouseX, canvasMouseY, button, screen)) {
                    return true;
                }
                if (frame.isSharedMachineFrame && frame.poolViewMode == CoreModelTypes.PoolView.EMBEDDED_PANEL
                        && EmbeddedPanel.handleMouseClick(screen, graph, frame, canvasMouseX, canvasMouseY, button)) {
                    return true;
                }
                if (frame.isPointInHeader(canvasMouseX, canvasMouseY)) {
                    if (button == 0) {
                        return handleFrameHeaderClick(frame, canvasMouseX, canvasMouseY, screen, dragStartPositions);
                    }
                    if (button == 1) {
                        screen.canvasHandler.ctx.contextMenu.openForFrame(screen.toScreenX(canvasMouseX), screen.toScreenY(canvasMouseY), frame);
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean executeFrameAction(ClientRenderBox.FrameAction action, CoreModelBox frame,
                                           double canvasMouseX, double canvasMouseY, ClientGuiScreen screen) {
            return switch (action) {
                case RESIZE -> startFrameResize(frame, canvasMouseX, canvasMouseY);
                case DELETE -> deleteFrame(frame, screen);
                case COLOR -> {
                    int oldColor = frame.color;
                    frame.cycleColor();
                    screen.recordCommand(new CoreHistoryCommands.ModifyFrame(frame.id, frame.title, frame.title,
                            oldColor, frame.color, frame.isSharedMachineFrame, frame.isSharedMachineFrame));
                    screen.wireRenderer.markDirty();
                    yield true;
                }
                case COLLAPSE -> {
                    if (frame.isSharedMachineFrame) {
                        setViewMode(frame, screen, frame.poolViewMode == CoreModelTypes.PoolView.EMBEDDED_PANEL
                                ? CoreModelTypes.PoolView.FOLDED_CARD : CoreModelTypes.PoolView.EMBEDDED_PANEL);
                    } else {
                        screen.actionHandler.collapseFrameIntoModule(frame);
                    }
                    yield true;
                }
                case EXPAND -> {
                    if (!frame.isSharedMachineFrame) yield false;
                    setViewMode(frame, screen, CoreModelTypes.PoolView.EXPANDED_FRAME);
                    yield true;
                }
                case FLIP -> flipFrame(frame, screen);
                case AUTOFIT -> autoFitFrame(frame, screen);
                case CONFIG -> {
                    screen.dialogManager.openSharedFrameConfigDialog(frame);
                    yield true;
                }
                case AUTO_RATIO -> autoRatioFrame(frame, screen);
                default -> false;
            };
        }

        public boolean flipFrame(CoreModelBox frame, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (frame == null || graph == null) return false;

            boolean wasFlipped = frame.isFlipped;
            frame.isFlipped = !wasFlipped;
            for (CoreModelNode sub : frame.getEnclosedNodes(graph)) {
                if (sub != null) sub.isFlipped = !wasFlipped;
            }
            screen.recordCommand(new CoreHistoryCommands.FlipFrame(frame.id, wasFlipped, !wasFlipped));
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F);
            screen.wireRenderer.markDirty();
            screen.markSummaryDirty();
            ClientGuiWidgets.Notice.show(Component.literal("§b⇄ ").append(Component.translatable(!wasFlipped
                    ? "gui.gtcalcboard.flip_direction.right_to_left" : "gui.gtcalcboard.flip_direction.left_to_right")));
            return true;
        }

        public boolean syncSharedPoolDemand(CoreModelBox frame, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null || !frame.isSharedMachineFrame) return false;

            List<CoreModelNode> enclosed = frame.getEnclosedNodes(graph);
            Map<String, Double> oldCounts = machineCounts(enclosed);
            int changed = CoreSolverHarmonize.syncSharedPoolToDemand(graph, frame);
            if (changed <= 0) {
                ClientGuiWidgets.Notice.show(Component.literal("§7ℹ ").append(Component.translatable("message.gtcalcboard.sync_demand_no_change", frame.title)));
                playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.8F);
                return true;
            }
            screen.recordCommand(new CoreHistoryCommands.Compound(machineCountChanges(enclosed, oldCounts), "Sync Demand: " + frame.title));
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            screen.wireRenderer.markDirty();
            ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(Component.translatable("message.gtcalcboard.sync_demand_success", changed, frame.title)));
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
            return true;
        }

        /** Balance button on a box header: shared machine boxes balance against their pool, plain boxes on their own. */
        private boolean autoRatioFrame(CoreModelBox frame, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;
            boolean shared = frame.isSharedMachineFrame;

            CoreSolverBalance.Mode mode;
            if (Screen.hasAltDown()) {
                mode = CoreSolverBalance.Mode.FRACTIONAL;
            } else if (Screen.hasShiftDown()) {
                mode = CoreSolverBalance.Mode.HARMONIZED;
            } else {
                mode = CoreStorage.getInstance().isAutoRatioFractionalDefault() ? CoreSolverBalance.Mode.FRACTIONAL : CoreSolverBalance.Mode.INTEGER_CEIL;
            }
            Map<String, Double> oldCounts = machineCounts(graph.getNodes());

            int changed = shared
                    ? CoreSolverHarmonize.autoRatioFromSharedPool(graph, frame, frame.targetPoolCapacity, mode)
                    : CoreSolverBalance.Group.executeGroupAutoRatio(graph, frame, mode);
            if (changed <= 0) {
                ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable(
                        shared ? "message.gtcalcboard.pool_auto_ratio_empty" : "message.gtcalcboard.group_auto_ratio_empty")));
                playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.8F);
                return true;
            }

            List<CoreHistory.Command> subCmds = machineCountChanges(graph.getNodes(), oldCounts);
            if (!subCmds.isEmpty()) {
                String modeTag = switch (mode) {
                    case FRACTIONAL -> " (exact)";
                    case HARMONIZED -> " (no waste)";
                    case INTEGER_CEIL -> "";
                };
                screen.recordCommand(new CoreHistoryCommands.Compound(subCmds,
                        (shared ? "Balance shared machine: " : "Balance box: ") + frame.title + modeTag));
            }

            String icon = switch (mode) {
                case FRACTIONAL -> "§b⚡ ";
                case HARMONIZED -> "§6✨ ";
                case INTEGER_CEIL -> "§a⚖ ";
            };
            Component message = shared
                    ? Component.translatable("message.gtcalcboard.pool_auto_ratio_success", changed, frame.title,
                            String.format(Locale.ROOT, "%.1f", frame.targetPoolCapacity))
                    : Component.translatable("message.gtcalcboard.group_auto_ratio_success", changed, frame.title);
            ClientGuiWidgets.Notice.show(Component.literal(icon).append(message));
            playSound(mode == CoreSolverBalance.Mode.HARMONIZED ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            return true;
        }

        private boolean startFrameResize(CoreModelBox frame, double canvasMouseX, double canvasMouseY) {
            ClientRenderBox.ResizeDirection dir = ClientRenderBox.getResizeDirection(frame, canvasMouseX, canvasMouseY);
            if (dir == ClientRenderBox.ResizeDirection.NONE) return false;

            resizingFrame = frame;
            resizeFrameDir = dir;
            resizeFrameStartX = canvasMouseX;
            resizeFrameStartY = canvasMouseY;
            origFrameX = frame.posX;
            origFrameY = frame.posY;
            origFrameWidth = frame.width;
            origFrameHeight = frame.height;
            return true;
        }

        private boolean deleteFrame(CoreModelBox frame, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            if (frame.isCompoundFrame) {
                List<CoreModelNode> siblings = graph.findCompoundSiblingNodes(frame.compoundGroupId);
                Set<String> siblingIds = new HashSet<>();
                for (CoreModelNode s : siblings) siblingIds.add(s.id);
                List<CoreModelGraph.ConnectionEdge> removedEdges = new ArrayList<>();
                for (CoreModelGraph.ConnectionEdge e : graph.getConnections()) {
                    if (siblingIds.contains(e.fromNodeId()) || siblingIds.contains(e.toNodeId())) removedEdges.add(e);
                }
                graph.deleteCompoundGroup(frame.compoundGroupId);
                List<CoreHistory.Command> cmds = new ArrayList<>();
                if (!siblings.isEmpty() || !removedEdges.isEmpty()) {
                    cmds.add(new CoreHistoryCommands.RemoveNodes(siblings, removedEdges, "Delete compound " + frame.title));
                }
                cmds.add(new CoreHistoryCommands.RemoveFrames(List.of(frame), "Delete compound frame"));
                screen.recordCommand(new CoreHistoryCommands.Compound(cmds, "Delete " + frame.title));
            } else {
                graph.removeFrame(frame);
                screen.recordCommand(new CoreHistoryCommands.RemoveFrames(List.of(frame), "Delete frame " + frame.title));
            }

            screen.rebuildWidgets();
            screen.markSummaryDirty();
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.9F);
            return true;
        }

        private void setViewMode(CoreModelBox frame, ClientGuiScreen screen, CoreModelTypes.PoolView targetMode) {
            CoreModelTypes.PoolView oldMode = frame.poolViewMode;
            CoreHistoryCommands.LayoutSnapshot layoutBefore = CoreHistoryCommands.LayoutSnapshot.capture(screen.getGraph(), frame);
            frame.setViewMode(targetMode, screen.getGraph());
            if (targetMode != CoreModelTypes.PoolView.EXPANDED_FRAME) {
                for (String nid : frame.containedNodeIds) screen.deselectNode(nid);
            }
            screen.recordCommand(new CoreHistoryCommands.RestoreLayoutOnUndo(
                    new CoreHistoryCommands.SetFrameViewMode(frame.id, oldMode, targetMode), layoutBefore));
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            screen.wireRenderer.markDirty();
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
        }

        private boolean autoFitFrame(CoreModelBox frame, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            double oldX = frame.posX;
            double oldY = frame.posY;
            double oldW = frame.width;
            double oldH = frame.height;
            if (frame.autoFit(graph, CoreModelBox.DEFAULT_PADDING)) {
                screen.recordCommand(new CoreHistoryCommands.ResizeFrame(frame.id, oldX, oldY, oldW, oldH,
                        frame.posX, frame.posY, frame.width, frame.height, "Auto-fit frame " + frame.title));
                refreshAfterBoxChange(frame, screen);
                playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F);
            }
            return true;
        }

        /** Shared machine boxes change the totals; plain boxes only need their wires redrawn. */
        private static void refreshAfterBoxChange(CoreModelBox frame, ClientGuiScreen screen) {
            if (frame.isSharedMachineFrame) {
                screen.markSummaryDirty();
            } else {
                screen.wireRenderer.markDirty();
            }
        }

        private boolean handleFrameHeaderClick(CoreModelBox frame, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen,
                                               Map<String, double[]> dragStartPositions) {
            long now = System.currentTimeMillis();
            if (now - lastFrameHeaderClickTime < 350 && frame.equals(lastClickedFrame)) {
                screen.dialogManager.openFrameEditDialog(frame);
                lastFrameHeaderClickTime = 0;
                lastClickedFrame = null;
                return true;
            }
            lastFrameHeaderClickTime = now;
            lastClickedFrame = frame;

            if (Screen.hasShiftDown() || Screen.hasControlDown()) {
                screen.selectionModel.toggleFrame(frame.id);
            } else if (!screen.selectionModel.isFrameSelected(frame.id)) {
                screen.selectionModel.selectFrame(frame.id, false);
            }

            draggingFrame = frame;
            dragStartPositions.clear();
            dragStartMouseCanvasX = canvasMouseX;
            dragStartMouseCanvasY = canvasMouseY;
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return true;
            if (screen.selectionModel.selectedFrameIds.contains(frame.id)) {
                captureSelectionPositions(graph, screen, dragStartPositions);
            } else {
                captureFramePositions(frame, graph, dragStartPositions);
            }
            return true;
        }

        private static void putPos(Map<String, double[]> positions, String id, double x, double y) {
            positions.put(id, new double[]{x, y});
        }

        private void captureSelectionPositions(CoreModelGraph graph, ClientGuiScreen screen, Map<String, double[]> positions) {
            for (String fid : screen.selectionModel.selectedFrameIds) {
                CoreModelBox f = graph.findFrameById(fid);
                if (f != null) captureFramePositions(f, graph, positions);
            }
            for (String nid : screen.selectionModel.selectedNodeIds) {
                CoreModelNode n = graph.findNodeById(nid);
                if (n == null) continue;
                putPos(positions, n.id, n.posX, n.posY);
                if (n.isCompoundNode()) {
                    for (CoreModelNode sib : graph.findCompoundSiblingNodes(n.getCompoundGroupId())) {
                        putPos(positions, sib.id, sib.posX, sib.posY);
                    }
                    CoreModelBox cf = graph.findCompoundFrame(n.getCompoundGroupId());
                    if (cf != null) putPos(positions, cf.id, cf.posX, cf.posY);
                }
            }
            for (String noteId : screen.selectionModel.selectedNoteIds) {
                CoreModelBox.Note note = graph.findStickyNoteById(noteId);
                if (note != null) putPos(positions, note.id, note.posX, note.posY);
            }
        }

        private void captureFramePositions(CoreModelBox frame, CoreModelGraph graph, Map<String, double[]> positions) {
            putPos(positions, frame.id, frame.posX, frame.posY);
            if (frame.isCompoundFrame) {
                for (CoreModelNode sn : graph.findCompoundSiblingNodes(frame.compoundGroupId)) {
                    putPos(positions, sn.id, sn.posX, sn.posY);
                }
            } else {
                for (CoreModelNode sn : frame.getEnclosedNodes(graph)) {
                    if (!sn.isCompoundNode()) putPos(positions, sn.id, sn.posX, sn.posY);
                }
                for (CoreModelBox.Note sn : frame.getEnclosedNotes(graph)) {
                    putPos(positions, sn.id, sn.posX, sn.posY);
                }
            }
        }

        public boolean handleMouseDragged(double canvasMouseX, double canvasMouseY, ClientGuiScreen screen,
                                          double lastDragCanvasX, double lastDragCanvasY, Map<String, double[]> dragStartPositions) {
            if (resizingFrame != null) {
                applyFrameResize(canvasMouseX, canvasMouseY, screen);
                return true;
            }
            if (draggingFrame != null) {
                applyFrameDrag(canvasMouseX, canvasMouseY, lastDragCanvasX, lastDragCanvasY, screen, dragStartPositions);
                return true;
            }
            return false;
        }

        private void applyFrameResize(double canvasMouseX, double canvasMouseY, ClientGuiScreen screen) {
            boolean isSnap = Screen.hasControlDown() || CoreStorage.getInstance().isGridSnapEnabled();
            int gridSize = gridSize();

            CoreModelGraph graph = screen.getGraph();
            double minWidth = resizingFrame.isSharedMachineFrame ? CoreModelBox.MIN_SHARED_FRAME_WIDTH : CoreModelBox.MIN_WIDTH;
            double minHeight = resizingFrame.poolViewMode == CoreModelTypes.PoolView.EMBEDDED_PANEL
                    ? resizingFrame.computeMinEmbeddedHeight(graph)
                    : CoreModelBox.MIN_HEIGHT;

            double rawDeltaX = canvasMouseX - resizeFrameStartX;
            double rawDeltaY = canvasMouseY - resizeFrameStartY;
            double targetRightX = origFrameX + origFrameWidth + rawDeltaX;
            double targetLeftX = origFrameX + rawDeltaX;
            double targetBottomY = origFrameY + origFrameHeight + rawDeltaY;
            double targetTopY = origFrameY + rawDeltaY;
            if (isSnap) {
                targetRightX = snap(targetRightX, gridSize);
                targetLeftX = snap(targetLeftX, gridSize);
                targetBottomY = snap(targetBottomY, gridSize);
                targetTopY = snap(targetTopY, gridSize);
            }

            switch (resizeFrameDir) {
                case EAST, NORTH_EAST, SOUTH_EAST -> resizingFrame.setWidth(Math.max(minWidth, targetRightX - origFrameX));
                case WEST, NORTH_WEST, SOUTH_WEST -> {
                    double newLeftX = Math.min(targetLeftX, origFrameX + origFrameWidth - minWidth);
                    resizingFrame.posX = newLeftX;
                    resizingFrame.setWidth(origFrameX + origFrameWidth - newLeftX);
                }
                default -> {}
            }
            switch (resizeFrameDir) {
                case SOUTH, SOUTH_WEST, SOUTH_EAST -> resizingFrame.setHeight(Math.max(minHeight, targetBottomY - origFrameY));
                case NORTH, NORTH_WEST, NORTH_EAST -> {
                    double newTopY = Math.min(targetTopY, origFrameY + origFrameHeight - minHeight);
                    resizingFrame.posY = newTopY;
                    resizingFrame.setHeight(origFrameY + origFrameHeight - newTopY);
                }
                default -> {}
            }

            if (resizingFrame.poolViewMode == CoreModelTypes.PoolView.EMBEDDED_PANEL) {
                resizingFrame.relayoutEmbeddedCards(graph);
            }
        }

        private void applyFrameDrag(double curCanvasX, double curCanvasY, double lastDragCanvasX, double lastDragCanvasY,
                                    ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return;
            dragAll(graph, dragStartPositions, draggingFrame.id, draggingFrame.posX, draggingFrame.posY,
                    curCanvasX - dragStartMouseCanvasX, curCanvasY - dragStartMouseCanvasY,
                    curCanvasX - lastDragCanvasX, curCanvasY - lastDragCanvasY);
        }

        public boolean handleMouseReleased(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen,
                                           Map<String, double[]> dragStartPositions) {
            if (button != 0) return false;
            if (resizingFrame != null) {
                if (origFrameX != resizingFrame.posX || origFrameY != resizingFrame.posY
                        || origFrameWidth != resizingFrame.width || origFrameHeight != resizingFrame.height) {
                    screen.recordCommand(new CoreHistoryCommands.ResizeFrame(resizingFrame.id,
                            origFrameX, origFrameY, origFrameWidth, origFrameHeight,
                            resizingFrame.posX, resizingFrame.posY, resizingFrame.width, resizingFrame.height,
                            "Resize frame " + resizingFrame.title));
                    refreshAfterBoxChange(resizingFrame, screen);
                }
                resizingFrame = null;
                resizeFrameDir = ClientRenderBox.ResizeDirection.NONE;
                return true;
            }
            if (draggingFrame != null) {
                recordMove(screen, dragStartPositions);
                draggingFrame = null;
                return true;
            }
            return false;
        }

        /** The -, +, /2 and x2 buttons on a folded shared machine card. */
        private boolean handleFoldedCardClick(CoreModelBox frame, double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen) {
            if (button != 0) return false;
            int ctrlY = (int) frame.posY + 26;
            if (canvasMouseY < ctrlY || canvasMouseY > ctrlY + 14) return false;
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            int countMinusX = (int) frame.posX + 38;
            String countText = String.format(Locale.ROOT, "%.2f", frame.computeTotalMachineDuty(graph));
            int countBoxW = Math.max(32, Minecraft.getInstance().font.width(countText) + 8);
            int countPlusX = countMinusX + 16 + countBoxW + 2;
            int div2X = countPlusX + 16;
            int mul2X = countPlusX + 34;

            double factor;
            if (canvasMouseX >= countMinusX && canvasMouseX <= countMinusX + 14 || canvasMouseX >= countPlusX && canvasMouseX <= countPlusX + 14) {
                boolean minus = canvasMouseX <= countMinusX + 14;
                double currentDuty = frame.computeTotalMachineDuty(graph);
                if (currentDuty <= 0.0001) currentDuty = 1.0;
                double targetDuty = minus
                        ? Math.max(0.1, Math.round((currentDuty - 1.0) * 10.0) / 10.0)
                        : Math.round((currentDuty + 1.0) * 10.0) / 10.0;
                factor = targetDuty / currentDuty;
            } else if (canvasMouseX >= div2X && canvasMouseX <= div2X + 16) {
                factor = 0.5;
            } else if (canvasMouseX >= mul2X && canvasMouseX <= mul2X + 16) {
                factor = 2.0;
            } else {
                return false;
            }

            List<CoreModelNode> enclosed = frame.getEnclosedNodes(graph);
            Map<String, Double> oldCounts = machineCounts(enclosed);
            frame.scaleEnclosedNodes(graph, factor);
            List<CoreHistory.Command> subCmds = machineCountChanges(enclosed, oldCounts);
            if (!subCmds.isEmpty()) {
                screen.recordCommand(new CoreHistoryCommands.Compound(subCmds, "Scale Folded Pool: " + frame.title));
            }
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            screen.wireRenderer.markDirty();
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
            return true;
        }
    }

    private static void playSound(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    private static int gridSize() {
        int gridSize = CoreStorage.getInstance().getGridSnapSize();
        return gridSize <= 0 ? 16 : gridSize;
    }

    private static double snap(double value, int gridSize) {
        return Math.round(value / (double) gridSize) * (double) gridSize;
    }

    /**
     * Moves every box, machine and note in {@code starts} with the mouse. With grid snap, the item under the mouse
     * (primaryId) snaps to the grid and the rest move by the same amount; otherwise each moves by the last mouse step.
     */
    private static void dragAll(CoreModelGraph graph, Map<String, double[]> starts, String primaryId, double primaryX, double primaryY,
                                double totalDx, double totalDy, double stepDx, double stepDy) {
        if (Screen.hasControlDown() || CoreStorage.getInstance().isGridSnapEnabled()) {
            int gridSize = gridSize();
            double[] primaryStart = starts.getOrDefault(primaryId, new double[]{primaryX, primaryY});
            double dx = snap(primaryStart[0] + totalDx, gridSize) - primaryStart[0];
            double dy = snap(primaryStart[1] + totalDy, gridSize) - primaryStart[1];
            starts.forEach((id, start) -> moveTo(graph, id, start[0] + dx, start[1] + dy, false));
        } else {
            for (String id : starts.keySet()) moveTo(graph, id, stepDx, stepDy, true);
        }
    }

    /** Moves the box, machine or note with this id: to (x, y), or by (x, y) when {@code relative}. */
    private static void moveTo(CoreModelGraph graph, String id, double x, double y, boolean relative) {
        CoreModelBox f = graph.findFrameById(id);
        if (f != null) {
            f.setPos(relative ? f.posX + x : x, relative ? f.posY + y : y);
            return;
        }
        CoreModelNode n = graph.findNodeById(id);
        if (n != null) {
            n.setPos(relative ? n.posX + x : x, relative ? n.posY + y : y);
            return;
        }
        CoreModelBox.Note note = graph.findStickyNoteById(id);
        if (note != null) note.setPos(relative ? note.posX + x : x, relative ? note.posY + y : y);
    }

    /** Records one undo step for everything that moved since {@code starts} was captured, then clears it. */
    private static void recordMove(ClientGuiScreen screen, Map<String, double[]> starts) {
        CoreModelGraph graph = screen.getGraph();
        if (graph == null || starts.isEmpty()) return;

        Map<String, double[]> nodeDeltas = new HashMap<>();
        Map<String, double[]> noteDeltas = new HashMap<>();
        Map<String, double[]> frameDeltas = new HashMap<>();
        boolean sharedFrameMoved = false;
        for (Map.Entry<String, double[]> entry : starts.entrySet()) {
            String id = entry.getKey();
            double[] orig = entry.getValue();
            CoreModelNode n = graph.findNodeById(id);
            CoreModelBox f = graph.findFrameById(id);
            CoreModelBox.Note note = graph.findStickyNoteById(id);
            double[] delta;
            Map<String, double[]> target;
            if (n != null) {
                delta = new double[]{n.posX - orig[0], n.posY - orig[1]};
                target = nodeDeltas;
            } else if (f != null) {
                delta = new double[]{f.posX - orig[0], f.posY - orig[1]};
                target = frameDeltas;
            } else if (note != null) {
                delta = new double[]{note.posX - orig[0], note.posY - orig[1]};
                target = noteDeltas;
            } else {
                continue;
            }
            if (Math.abs(delta[0]) > 0.001 || Math.abs(delta[1]) > 0.001) {
                target.put(id, delta);
                if (target == frameDeltas && f.isSharedMachineFrame) sharedFrameMoved = true;
            }
        }

        if (!nodeDeltas.isEmpty() || !noteDeltas.isEmpty() || !frameDeltas.isEmpty()) {
            screen.recordCommand(new CoreHistoryCommands.MoveComponents(nodeDeltas, noteDeltas, frameDeltas));
            if (!nodeDeltas.isEmpty() || sharedFrameMoved) {
                screen.markSummaryDirty();
            } else {
                screen.wireRenderer.markDirty();
            }
        }
        starts.clear();
    }

    public static class Notes {

        private CoreModelBox.Note draggingNote = null;
        private CoreModelBox.Note resizingNote = null;
        private double resizeNoteStartX, resizeNoteStartY;
        private double origNoteWidth, origNoteHeight;
        private double dragStartMouseCanvasX, dragStartMouseCanvasY;
        private long lastNoteHeaderClickTime = 0;
        private CoreModelBox.Note lastClickedNote = null;

        public boolean handleMouseClicked(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen,
                                          Map<String, double[]> dragStartPositions) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            for (int i = graph.getStickyNotes().size() - 1; i >= 0; i--) {
                CoreModelBox.Note note = graph.getStickyNotes().get(i);
                ClientRender.Notes.NoteAction action = ClientRender.Notes.getClickedAction(note, canvasMouseX, canvasMouseY);
                if (action != ClientRender.Notes.NoteAction.NONE) {
                    return button == 0 && executeNoteAction(action, note, canvasMouseX, canvasMouseY, screen);
                }
                if (note.isPointInside(canvasMouseX, canvasMouseY) && button == 0) {
                    return handleNoteBodyClick(note, canvasMouseX, canvasMouseY, screen, dragStartPositions);
                }
            }
            return false;
        }

        private boolean executeNoteAction(ClientRender.Notes.NoteAction action, CoreModelBox.Note note,
                                          double canvasMouseX, double canvasMouseY, ClientGuiScreen screen) {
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
                    screen.recordCommand(new CoreHistoryCommands.RemoveNotes(List.of(note), "Delete sticky note"));
                    screen.markSummaryDirty();
                    playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
                }
                case COLOR -> {
                    int oldColor = note.color;
                    note.cycleColor();
                    screen.recordCommand(new CoreHistoryCommands.ModifyNote(note.id, note.title, note.title,
                            note.content, note.content, oldColor, note.color));
                    screen.wireRenderer.markDirty();
                    playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F);
                }
                default -> {
                    return false;
                }
            }
            return true;
        }

        private boolean handleNoteBodyClick(CoreModelBox.Note note, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen,
                                            Map<String, double[]> dragStartPositions) {
            long now = System.currentTimeMillis();
            if (now - lastNoteHeaderClickTime < 350 && note.equals(lastClickedNote)) {
                screen.dialogManager.openNoteEditDialog(note);
                lastNoteHeaderClickTime = 0;
                lastClickedNote = null;
                return true;
            }
            lastNoteHeaderClickTime = now;
            lastClickedNote = note;

            if (Screen.hasShiftDown()) {
                screen.selectionModel.toggleNote(note.id);
            } else if (!screen.selectionModel.isNoteSelected(note.id)) {
                screen.selectionModel.selectNote(note.id, false);
            }

            if (note.isPointInHeader(canvasMouseX, canvasMouseY)) {
                draggingNote = note;
                dragStartPositions.clear();
                dragStartMouseCanvasX = canvasMouseX;
                dragStartMouseCanvasY = canvasMouseY;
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
                    for (String id : screen.selectionModel.selectedFrameIds) {
                        CoreModelBox sf = graph.findFrameById(id);
                        if (sf != null) dragStartPositions.put(sf.id, new double[]{sf.posX, sf.posY});
                    }
                } else {
                    dragStartPositions.put(note.id, new double[]{note.posX, note.posY});
                }
            }
            return true;
        }

        public boolean handleMouseDragged(double canvasMouseX, double canvasMouseY, ClientGuiScreen screen,
                                          double lastDragCanvasX, double lastDragCanvasY, Map<String, double[]> dragStartPositions) {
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
            if (draggingNote != null) {
                CoreModelGraph graph = screen.getGraph();
                if (graph != null) {
                    dragAll(graph, dragStartPositions, draggingNote.id, draggingNote.posX, draggingNote.posY,
                            canvasMouseX - dragStartMouseCanvasX, canvasMouseY - dragStartMouseCanvasY,
                            canvasMouseX - lastDragCanvasX, canvasMouseY - lastDragCanvasY);
                }
                return true;
            }
            return false;
        }

        public boolean handleMouseReleased(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen,
                                           Map<String, double[]> dragStartPositions) {
            if (button != 0) return false;
            if (resizingNote != null) {
                double newW = resizingNote.width;
                double newH = resizingNote.height;
                if (Math.abs(origNoteWidth - newW) > 0.1 || Math.abs(origNoteHeight - newH) > 0.1) {
                    screen.recordCommand(new CoreHistoryCommands.ResizeNote(resizingNote.id, origNoteWidth, origNoteHeight, newW, newH, "Resize sticky note"));
                }
                resizingNote = null;
                screen.wireRenderer.markDirty();
                return true;
            }
            if (draggingNote != null) {
                recordMove(screen, dragStartPositions);
                draggingNote = null;
                return true;
            }
            return false;
        }
    }

    /**
     * Handles canvas panning (middle/right-click dragging) and smooth cursor-anchored zooming.
     */
    public static class PanZoom {

        public boolean isPanning = false;
        private double panStartX = 0;
        private double panStartY = 0;

        public void startPan(double mouseX, double mouseY) {
            isPanning = true;
            panStartX = mouseX;
            panStartY = mouseY;
        }

        public void stopPan() {
            isPanning = false;
        }

        public boolean handleMouseDragged(double mouseX, double mouseY, int button, ClientGuiScreen screen) {
            if (!isPanning) return false;
            screen.setPanX(screen.panX + (mouseX - panStartX));
            screen.setPanY(screen.panY + (mouseY - panStartY));
            panStartX = mouseX;
            panStartY = mouseY;
            return true;
        }

        /** Zooms around the mouse pointer. */
        public boolean handleMouseScrolled(double mouseX, double mouseY, double delta, ClientGuiScreen screen) {
            double oldZoom = screen.zoom;
            double newZoom = Math.max(0.25, Math.min(3.0, oldZoom * (delta > 0 ? 1.15 : 1.0 / 1.15)));
            if (Math.abs(newZoom - oldZoom) < 0.0001) return false;

            double pivotCanvasX = screen.toCanvasX(mouseX);
            double pivotCanvasY = screen.toCanvasY(mouseY);
            screen.setZoom(newZoom);
            screen.setPanX(mouseX - pivotCanvasX * newZoom);
            screen.setPanY(mouseY - pivotCanvasY * newZoom);
            return true;
        }
    }

    /**
     * Handles the contextual Quick Add Marker (+) triggered by empty-space double clicks
     * or wire dragging onto empty canvas space.
     */
    public static class QuickAdd {

        private boolean hasQuickAddMarker = false;
        public double quickAddMarkerCanvasX = 0;
        public double quickAddMarkerCanvasY = 0;
        private long quickAddMarkerTime = 0;
        private long lastMarkerHoverTime = 0;

        // Quick Add Contextual Wire Binding
        public CoreModelNode quickAddWireSourceNode = null;
        public int quickAddWirePortIdx = -1;
        public boolean quickAddWireIsInput = false;
        public CoreModelRecipe.Stack quickAddWireStack = null;
        public boolean quickAddWireShiftAutoRatio = false;

        /** The marker disappears on its own after four seconds. */
        public boolean hasQuickAddMarker() {
            if (hasQuickAddMarker && System.currentTimeMillis() - quickAddMarkerTime > 4000) clearQuickAddMarker();
            return hasQuickAddMarker;
        }

        public void checkMarkerCursorDistance(double canvasMouseX, double canvasMouseY) {
            if (!hasQuickAddMarker) return;
            // Distance from the mouse to the marker's 96x28 box.
            double dx = Math.max(0, Math.max(quickAddMarkerCanvasX - 48 - canvasMouseX, canvasMouseX - (quickAddMarkerCanvasX + 48)));
            double dy = Math.max(0, Math.max(quickAddMarkerCanvasY - 14 - canvasMouseY, canvasMouseY - (quickAddMarkerCanvasY + 14)));
            double dist = Math.hypot(dx, dy);

            long now = System.currentTimeMillis();
            if (dist <= 15.0) {
                lastMarkerHoverTime = now;
            } else if (dist > 60.0 || (dist > 35.0 && now - lastMarkerHoverTime > 350)) {
                clearQuickAddMarker();
            }
        }

        public boolean hasQuickAddWireContext() {
            return quickAddWireSourceNode != null;
        }

        public void clearQuickAddMarker() {
            hasQuickAddMarker = false;
            setWire(null, -1, false, null, false);
        }

        public void triggerContextualMarker(double canvasX, double canvasY, CoreModelNode srcNode, int portIdx, boolean isInput, CoreModelRecipe.Stack stack, boolean shiftAutoRatio) {
            hasQuickAddMarker = true;
            quickAddMarkerCanvasX = canvasX;
            quickAddMarkerCanvasY = canvasY;
            quickAddMarkerTime = System.currentTimeMillis();
            setWire(srcNode, portIdx, isInput, stack, shiftAutoRatio);
        }

        private void setWire(CoreModelNode srcNode, int portIdx, boolean isInput, CoreModelRecipe.Stack stack, boolean shiftAutoRatio) {
            quickAddWireSourceNode = srcNode;
            quickAddWirePortIdx = portIdx;
            quickAddWireIsInput = isInput;
            quickAddWireStack = stack;
            quickAddWireShiftAutoRatio = shiftAutoRatio;
        }
    }

    /**
     * Handles marquee / box selection of multiple canvas entities (nodes, group frames, sticky notes).
     */
    public static class Selection {

        public boolean isBoxSelecting = false;
        public double boxSelectStartX, boxSelectStartY;
        public double boxSelectCurX, boxSelectCurY;

        public void startBoxSelection(double canvasX, double canvasY) {
            isBoxSelecting = true;
            boxSelectStartX = boxSelectCurX = canvasX;
            boxSelectStartY = boxSelectCurY = canvasY;
        }

        public void updateBoxSelection(double canvasX, double canvasY) {
            if (isBoxSelecting) {
                boxSelectCurX = canvasX;
                boxSelectCurY = canvasY;
            }
        }

        public void stopBoxSelection() {
            isBoxSelecting = false;
        }

        public void finishBoxSelection(ClientGuiScreen screen, boolean shiftOrCtrlDown) {
            if (!isBoxSelecting) return;
            isBoxSelecting = false;

            double minX = Math.min(boxSelectStartX, boxSelectCurX);
            double maxX = Math.max(boxSelectStartX, boxSelectCurX);
            double minY = Math.min(boxSelectStartY, boxSelectCurY);
            double maxY = Math.max(boxSelectStartY, boxSelectCurY);

            if (!shiftOrCtrlDown) screen.clearSelection();

            // A machine is selected when the box covers enough of it; otherwise only the slots inside the box are.
            for (ClientGuiCard w : screen.nodeWidgets) {
                CoreModelNode n = w.node;
                if (screen.getGraph() != null && screen.getGraph().isNodeInFoldedOrEmbeddedFrame(n.id)) continue;
                double nw = w.node.getCardWidth();
                double nh = w.getHeight();
                double interW = Math.min(maxX, n.posX + nw) - Math.max(minX, n.posX);
                double interH = Math.min(maxY, n.posY + nh) - Math.max(minY, n.posY);
                if (interW <= 0 || interH <= 0) continue;

                double nodeArea = nw * nh;
                double ratio = nodeArea > 0 ? (interW * interH / nodeArea) : 1.0;
                if (ratio >= 0.35 || n.isJunction()) {
                    screen.selectNode(n.id, true);
                } else {
                    boolean inputMatched = selectPorts(screen, n, w, true, n.getVisibleInputIndices(), minX, minY, maxX, maxY);
                    boolean outputMatched = selectPorts(screen, n, w, false, n.getVisibleOutputIndices(), minX, minY, maxX, maxY);
                    if (!inputMatched && !outputMatched && ratio > 0.15) screen.selectNode(n.id, true);
                }
            }

            for (CoreModelBox f : screen.getGraph().getFrames()) {
                if (f.posX < maxX && f.posX + f.width > minX && f.posY < maxY && f.posY + f.height > minY) {
                    screen.selectionModel.selectFrame(f.id, true);
                }
            }
            for (CoreModelBox.Note note : screen.getGraph().getStickyNotes()) {
                if (note.posX < maxX && note.posX + note.width > minX && note.posY < maxY && note.posY + note.height > minY) {
                    screen.selectionModel.selectNote(note.id, true);
                }
            }
        }

        public void renderMarquee(GuiGraphics graphics, ClientGuiScreen screen) {
            if (!isBoxSelecting) return;
            int minX = (int) Math.floor(Math.min(boxSelectStartX, boxSelectCurX));
            int maxX = (int) Math.ceil(Math.max(boxSelectStartX, boxSelectCurX));
            int minY = (int) Math.floor(Math.min(boxSelectStartY, boxSelectCurY));
            int maxY = (int) Math.ceil(Math.max(boxSelectStartY, boxSelectCurY));

            // Highlight the machines the box touches.
            for (ClientGuiCard w : screen.nodeWidgets) {
                CoreModelNode n = w.node;
                if (screen.getGraph() != null && screen.getGraph().isNodeInFoldedOrEmbeddedFrame(n.id)) continue;
                double nx = n.posX;
                double ny = n.posY;
                int nw = w.node.getCardWidth();
                int nh = w.getHeight();
                if (nx < maxX && nx + nw > minX && ny < maxY && ny + nh > minY) {
                    int x = (int) nx;
                    int y = (int) ny;
                    graphics.fill(x - 2, y - 2, x + nw + 2, y + nh + 2, 0x2E38BDF8);
                    graphics.renderOutline(x - 2, y - 2, nw + 4, nh + 4, 0xFF38BDF8);
                }
            }
            graphics.fill(minX, minY, maxX, maxY, 0x3338BDF8);
            graphics.renderOutline(minX, minY, maxX - minX, maxY - minY, 0xFF38BDF8);
        }

        private boolean selectPorts(ClientGuiScreen screen, CoreModelNode n, ClientGuiCard w, boolean isInput, List<Integer> indices, double minX, double minY, double maxX, double maxY) {
            boolean matched = false;
            for (int idx : indices) {
                if (w.isPortOverlapping(isInput, idx, minX, minY, maxX, maxY)) {
                    screen.selectionModel.selectPort(n.id, isInput, idx, true);
                    matched = true;
                }
            }
            return matched;
        }
    }

    /**
     * Handles user interactions with an embedded shared machine panel,
     * including sub-card duty adjustments, inline recipe additions, and sub-card deletions.
     */
    public static final class EmbeddedPanel {

        private EmbeddedPanel() {}

        static boolean handleMouseClick(ClientGuiScreen screen, CoreModelGraph graph, CoreModelBox frame,
                                        double canvasMouseX, double canvasMouseY, int button) {
            if (button != 0) return false;

            int fx = (int) frame.posX;
            int fy = (int) frame.posY;
            int sumY = fy + (int) CoreModelBox.HEADER_HEIGHT;
            if (canvasMouseY >= sumY && canvasMouseY <= sumY + 20 && handleSummaryBarClick(screen, graph, frame, canvasMouseX, fx)) {
                return true;
            }

            for (CoreModelNode subNode : frame.getEnclosedNodes(graph)) {
                if (subNode == null || subNode.isJunction()) continue;
                ClientGuiLayout.SubCardBounds bounds = ClientGuiLayout.SubCard.compute(frame, subNode);
                if (!bounds.headerBounds().contains(canvasMouseX, canvasMouseY)) continue;
                if (bounds.deleteBtnBounds().contains(canvasMouseX, canvasMouseY)) {
                    deleteSubCard(screen, graph, frame, subNode);
                    return true;
                }
                if (bounds.plusBtnBounds().contains(canvasMouseX, canvasMouseY)) {
                    adjustSubNodeCount(screen, subNode, 0.1);
                    return true;
                }
                if (bounds.minusBtnBounds().contains(canvasMouseX, canvasMouseY)) {
                    adjustSubNodeCount(screen, subNode, -0.1);
                    return true;
                }
            }

            int addBtnY = fy + (int) frame.height - 28;
            if (canvasMouseY >= addBtnY && canvasMouseY <= addBtnY + 22 && canvasMouseX >= fx + 6 && canvasMouseX <= fx + (int) frame.width - 6) {
                screen.dialogManager.openRecipeSearchForSharedFrame(frame);
                return true;
            }
            return false;
        }

        /** The -, +, /2, x2 and sync buttons in the bar under the header. */
        private static boolean handleSummaryBarClick(ClientGuiScreen screen, CoreModelGraph graph, CoreModelBox frame, double canvasMouseX, int fx) {
            Font font = Minecraft.getInstance().font;
            double oldCap = frame.targetPoolCapacity;
            int countMinusX = fx + 40;
            int countPlusX = countMinusX + 16 + Math.max(30, font.width(String.format(Locale.ROOT, "%.2f", oldCap)) + 6) + 2;
            int div2X = countPlusX + 16;
            int mul2X = countPlusX + 34;

            double newCap;
            if (canvasMouseX >= countMinusX && canvasMouseX <= countMinusX + 14) {
                newCap = Math.max(0.1, Math.round((oldCap - 1.0) * 100.0) / 100.0);
            } else if (canvasMouseX >= countPlusX && canvasMouseX <= countPlusX + 14) {
                newCap = Math.round((oldCap + 1.0) * 100.0) / 100.0;
            } else if (canvasMouseX >= div2X && canvasMouseX <= div2X + 16) {
                newCap = Math.max(0.1, Math.round((oldCap * 0.5) * 100.0) / 100.0);
            } else if (canvasMouseX >= mul2X && canvasMouseX <= mul2X + 16) {
                newCap = Math.round((oldCap * 2.0) * 100.0) / 100.0;
            } else {
                String dutyStr = String.format(Locale.ROOT, "%.1f%% (%dx)",
                        frame.computeTotalMachineDuty(graph) * 100.0, frame.computeRequiredMachines(graph));
                int syncBtnX = countPlusX + 54 + font.width(dutyStr) + 6;
                return canvasMouseX >= syncBtnX && canvasMouseX <= syncBtnX + 16
                        && screen.canvasHandler.ctx.frames.syncSharedPoolDemand(frame, screen);
            }
            scaleEmbeddedFrame(screen, graph, frame, oldCap, newCap);
            return true;
        }

        private static void adjustSubNodeCount(ClientGuiScreen screen, CoreModelNode node, double delta) {
            double oldCount = node.getMachineCount();
            double newCount = Math.max(0.01, Math.round((oldCount + delta) * 100.0) / 100.0);
            node.setMachineCount(newCount);
            screen.recordCommand(CoreHistoryCommands.ModifyProperty.machineCount(node.id, oldCount, newCount));
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
        }

        private static void deleteSubCard(ClientGuiScreen screen, CoreModelGraph graph, CoreModelBox frame, CoreModelNode subNode) {
            List<CoreModelGraph.ConnectionEdge> connectedEdges = new ArrayList<>();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.fromNodeId().equals(subNode.id) || edge.toNodeId().equals(subNode.id)) connectedEdges.add(edge);
            }
            frame.removeRecipe(subNode.id, graph);
            screen.recordCommand(new CoreHistoryCommands.RemoveRecipeFromSharedFrame(
                    frame.id, subNode, connectedEdges, "Remove sub-recipe " + subNode.name));
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            screen.wireRenderer.markDirty();
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.9F);
        }

        private static void scaleEmbeddedFrame(ClientGuiScreen screen, CoreModelGraph graph, CoreModelBox frame, double oldCap, double newCap) {
            frame.setTargetPoolCapacity(newCap);
            double factor = oldCap > 0.0001 ? (newCap / oldCap) : 1.0;

            List<CoreModelNode> enclosed = frame.getEnclosedNodes(graph);
            Map<String, Double> oldCounts = machineCounts(enclosed);
            if (!enclosed.isEmpty() && factor > 0.0) frame.scaleEnclosedNodes(graph, factor);
            List<CoreHistory.Command> subCmds = new ArrayList<>();
            subCmds.add(new CoreHistoryCommands.ModifyFrame(frame.id, frame.title, frame.title,
                    frame.color, frame.color, frame.isSharedMachineFrame, frame.isSharedMachineFrame, oldCap, newCap));
            subCmds.addAll(machineCountChanges(enclosed, oldCounts));
            screen.recordCommand(new CoreHistoryCommands.Compound(subCmds, "Scale Embedded Pool: " + frame.title));
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            screen.wireRenderer.markDirty();
            playSound(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F);
        }
    }

    private static Map<String, Double> machineCounts(List<CoreModelNode> nodes) {
        Map<String, Double> counts = new HashMap<>();
        for (CoreModelNode n : nodes) counts.put(n.id, n.getMachineCount());
        return counts;
    }

    /** One undo step per machine whose count moved since {@code oldCounts} was taken. */
    private static List<CoreHistory.Command> machineCountChanges(List<CoreModelNode> nodes, Map<String, Double> oldCounts) {
        List<CoreHistory.Command> subCmds = new ArrayList<>();
        for (CoreModelNode n : nodes) {
            double oldC = oldCounts.getOrDefault(n.id, 1.0);
            double newC = n.getMachineCount();
            if (Math.abs(oldC - newC) > 0.0001) {
                subCmds.add(CoreHistoryCommands.ModifyProperty.machineCount(n.id, oldC, newC));
            }
        }
        return subCmds;
    }
}
