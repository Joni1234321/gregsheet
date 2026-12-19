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
import org.lwjgl.glfw.GLFW;

public final class ClientGuiCanvas {
    private ClientGuiCanvas() {}

    public static class ContextMenu {

        private final ClientGuiScreen screen;
        private boolean open = false;
        private int menuX = 0;
        private int menuY = 0;
        private int menuW = 160;
        private final List<ContextMenuItem> items = new ArrayList<>();

        public ContextMenu(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public record ContextMenuItem(
                String labelKey,
                String icon,
                String shortcut,
                Runnable action,
                boolean isSeparator,
                boolean isDanger
        ) {
            public static ContextMenuItem item(String labelKey, String icon, String shortcut, Runnable action) {
                return new ContextMenuItem(labelKey, icon, shortcut, action, false, false);
            }

            public static ContextMenuItem danger(String labelKey, String icon, String shortcut, Runnable action) {
                return new ContextMenuItem(labelKey, icon, shortcut, action, false, true);
            }

            public static ContextMenuItem separator() {
                return new ContextMenuItem(null, null, null, null, true, false);
            }
        }

        public boolean isOpen() {
            return open;
        }

        public List<ContextMenuItem> getItems() {
            return java.util.Collections.unmodifiableList(items);
        }

        public void close() {
            this.open = false;
            this.items.clear();
        }

        public void openForCanvas(double screenX, double screenY, double canvasX, double canvasY) {
            this.items.clear();
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.add_recipe", "+", "Space", () -> {
                if (screen != null && screen.getSearchDialog() != null) {
                    screen.getSearchDialog().openAt(canvasX, canvasY);
                }
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.paste", "📋", "Ctrl+V", () -> {
                if (screen != null) screen.pasteSelection(canvasX, canvasY);
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.add_sticky_note", "📝", "N", () -> {
                if (screen != null) screen.createNoteAt(canvasX, canvasY);
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.add_junction", "J", "J", () -> {
                if (screen != null) screen.addRerouteNodeAt(canvasX, canvasY);
            }));
            if (screen != null && screen.isModuleSubPage()) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.add_module_pins", "⇄", null, screen::addMissingModulePins));
            }
            this.items.add(ContextMenuItem.separator());
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.auto_connect", "↔", "Shift+C", () -> {
                if (screen != null && screen.getToolbarWidget() != null) screen.getToolbarWidget().performAutoConnect();
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.auto_ratio", "⚖", "Alt+R", () -> {
                if (screen != null && screen.getToolbarWidget() != null) screen.getToolbarWidget().performDefaultAutoRatio();
            }));
            this.items.add(ContextMenuItem.separator());
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.arrange", "▤", null, () -> {
                if (screen != null) screen.arrangeBoard();
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.fit_view", "⌖", "Home", () -> {
                if (screen != null) screen.fitToView();
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.page_settings", "⚙", "Alt+P", () -> {
                if (screen != null) screen.openPageSettingsDialog();
            }));

            this.menuX = (int) screenX;
            this.menuY = (int) screenY;
            this.open = true;
        }

        public void openForNode(double screenX, double screenY, ClientGuiNode widget) {
            if (widget != null && widget.getNode() != null && widget.getNode().isReroute()) {
                openForJunctionNode(screenX, screenY, widget);
                return;
            }
            if (widget != null && widget.getNode() != null && widget.getNode().isBoundaryPin()) {
                openForBoundaryPinNode(screenX, screenY, widget);
                return;
            }

            this.items.clear();
            if (widget != null && widget.getNode() != null && widget.getNode().isModule()) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.subpage.open_canvas", "📦", "Enter", () -> {
                    if (screen != null) {
                        screen.openModuleSubPage(widget.getNode());
                    }
                }));
            }
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.switch_recipe", "⟲", null, () -> {
                if (screen != null) {
                    screen.openRecipeSwitchDialog(widget.getNode());
                }
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.toggle_base_anchor", "⌖", null, () -> ClientGuiNode.Interaction.handleTargetBaseToggle(screen, widget.getNode())));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.inspect_node", "⚙", null, () -> {
                if (screen != null) {
                    screen.selectNode(widget.getNode().getId(), false);
                    screen.openNodeInspector(widget);
                }
            }));
            this.items.add(ContextMenuItem.separator());
            if (screen != null && screen.getGraph() != null && widget != null && com.gtceu.calcboard.ApiSolverLinear.Matrix.findDampedLoopMetaForNode(screen.getGraph(), widget.getNode()) != null) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.scale_steady_state", "🔄", "Shift+R-Click", () -> {
                    screen.scaleLoopToSteadyState(widget.getNode().getId());
                }));
                this.items.add(ContextMenuItem.separator());
            }
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.duplicate_node", "⎘", "Ctrl+D", () -> {
                if (screen != null) {
                    screen.selectNode(widget.getNode().getId(), false);
                    screen.duplicateSelection();
                }
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.flip_node", "➔", "F", () -> {
                boolean oldFlipped = widget.getNode().isFlipped();
                boolean newFlipped = !oldFlipped;
                widget.getNode().setFlipped(newFlipped);
                if (screen != null) {
                    screen.recordCommand(new ApiHistoryCommands.FlipNodes(widget.getNode(), oldFlipped, newFlipped));
                    if (screen.getGraph() != null) {
                        screen.getGraph().cleanupInvalidConnections();
                    }
                    screen.markSummaryDirty();
                }
                widget.invalidateCache();
            }));
            this.items.add(ContextMenuItem.danger("gui.gtcalcboard.menu.delete_node", "✕", "Del", () -> {
                if (screen != null) {
                    screen.removeNode(widget);
                }
            }));

            this.menuX = (int) screenX;
            this.menuY = (int) screenY;
            this.open = true;
        }

        public void openForJunctionNode(double screenX, double screenY, ClientGuiNode widget) {
            this.items.clear();
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.configure_junction", "⚙", null, () -> {
                if (screen != null) {
                    screen.openJunctionSupplyDialog(widget.getNode());
                }
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.inspect_node", "ℹ", null, () -> {
                if (screen != null) {
                    screen.selectNode(widget.getNode().getId(), false);
                    screen.openNodeInspector(widget);
                }
            }));
            if (widget.getNode().hasTargetBatch()) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.reset_target_batch", "↺", null, () -> {
                    widget.getNode().setTargetBatchAmount(0.0);
                    widget.getTargetBatchEditor().updateBuffer();
                    widget.invalidateCache();
                    if (screen != null) {
                        screen.markSummaryDirty();
                    }
                }));
            }
            if (widget.getNode().isExternalSupply() || widget.getNode().isFixedDrain()) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.toggle_base_anchor", "⌖", null, () -> ClientGuiNode.Interaction.handleTargetBaseToggle(screen, widget.getNode())));
            }
            this.items.add(ContextMenuItem.separator());
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.duplicate_node", "⎘", "Ctrl+D", () -> {
                if (screen != null) {
                    screen.selectNode(widget.getNode().getId(), false);
                    screen.duplicateSelection();
                }
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.flip_node", "➔", "F", () -> {
                boolean oldFlipped = widget.getNode().isFlipped();
                boolean newFlipped = !oldFlipped;
                widget.getNode().setFlipped(newFlipped);
                if (screen != null) {
                    screen.recordCommand(new ApiHistoryCommands.FlipNodes(widget.getNode(), oldFlipped, newFlipped));
                    if (screen.getGraph() != null) {
                        screen.getGraph().cleanupInvalidConnections();
                    }
                    screen.markSummaryDirty();
                }
                widget.invalidateCache();
            }));
            this.items.add(ContextMenuItem.danger("gui.gtcalcboard.menu.delete_node", "✕", "Del", () -> {
                if (screen != null) {
                    screen.removeNode(widget);
                }
            }));

            this.menuX = (int) screenX;
            this.menuY = (int) screenY;
            this.open = true;
        }

        public void openForBoundaryPinNode(double screenX, double screenY, ClientGuiNode widget) {
            this.items.clear();
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.rename_pin", "✎", null, () -> {
                widget.getNameEditor().startEditing();
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.inspect_node", "⚙", null, () -> {
                if (screen != null) {
                    screen.selectNode(widget.getNode().getId(), false);
                    screen.openNodeInspector(widget);
                }
            }));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.flip_node", "➔", "F", () -> {
                boolean oldFlipped = widget.getNode().isFlipped();
                boolean newFlipped = !oldFlipped;
                widget.getNode().setFlipped(newFlipped);
                if (screen != null) {
                    screen.recordCommand(new ApiHistoryCommands.FlipNodes(widget.getNode(), oldFlipped, newFlipped));
                    if (screen.getGraph() != null) {
                        screen.getGraph().cleanupInvalidConnections();
                    }
                    screen.markSummaryDirty();
                }
                widget.invalidateCache();
            }));
            this.items.add(ContextMenuItem.separator());
            this.items.add(ContextMenuItem.danger("gui.gtcalcboard.menu.delete_node", "✕", "Del", () -> {
                if (screen != null) {
                    screen.removeNode(widget);
                }
            }));

            this.menuX = (int) screenX;
            this.menuY = (int) screenY;
            this.open = true;
        }

        public void openForSelection(double screenX, double screenY) {
            this.items.clear();
            if (screen != null && screen.getEffectiveSelectedNodeIds().size() >= 2) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.auto_connect", "↔", "Shift+C", screen::performAutoConnectForSelection));
            }
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.create_frame", "▤", "Ctrl+G", screen::createFrameFromSelection));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.group_module", "📦", "Ctrl+Shift+G", screen::performGroupIntoModule));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.shared_frame", "⧉", "Ctrl+Shift+S", screen::createSharedMachineFrameFromSelection));
            this.items.add(ContextMenuItem.separator());
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.auto_ratio", "⚖", "Alt+R", screen::performAutoRatio));
            this.items.add(ContextMenuItem.separator());
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.copy_selection", "📋", "Ctrl+C", screen::copySelection));
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.duplicate_selection", "⎘", "Ctrl+D", screen::duplicateSelection));
            this.items.add(ContextMenuItem.danger("gui.gtcalcboard.menu.delete_selection", "✕", "Del", screen::deleteSelection));

            this.menuX = (int) screenX;
            this.menuY = (int) screenY;
            this.open = true;
        }

        public void openForPort(double screenX, double screenY, ClientGuiNode widget, boolean isInput, int portIndex) {
            this.items.clear();
            this.items.add(ContextMenuItem.item(isInput ? "gui.gtcalcboard.menu.find_maker" : "gui.gtcalcboard.menu.find_user", "🔍", null,
                    () -> openSearchFromSlot(widget, isInput, portIndex)));
            this.items.add(ContextMenuItem.separator());
            ApiSolver.PortFlowStats portStats = isInput && screen != null && screen.getGraph() != null && widget != null
                    ? screen.getGraph().getInputPortStats(widget.getNode(), portIndex)
                    : null;
            if (portStats != null && portStats.isSteadyStateRecirculating()) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.scale_steady_state", "🔄", "Shift+R-Click", () -> {
                    screen.scaleLoopToSteadyState(widget.getNode().getId());
                }));
                this.items.add(ContextMenuItem.separator());
            }
            if (screen != null && screen.isModuleSubPage() && !ApiSolverModules.BoundaryPins.hasPin(screen.getGraph(), widget.getNode(), isInput, portIndex)) {
                String pinLabelKey = isInput ? "gui.gtcalcboard.menu.make_module_input" : "gui.gtcalcboard.menu.make_module_output";
                this.items.add(ContextMenuItem.item(pinLabelKey, "⇄", null, () -> screen.addModulePin(widget.getNode(), isInput, portIndex)));
            }
            if (!isInput) {
                boolean isVoided = widget.getNode().isOutputPortVoided(portIndex);
                String voidLabelKey = isVoided ? "gui.gtcalcboard.menu.unvoid_port" : "gui.gtcalcboard.menu.void_port";
                this.items.add(ContextMenuItem.item(voidLabelKey, "🗑", "Shift+R-Click", () -> {
                    widget.toggleOutputPortVoid(portIndex);
                }));
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.target_rate", "⚡", "Ctrl+L-Click", () -> {
                    screen.openTargetOutputRateDialog(widget.getNode(), portIndex);
                }));
            }
            if (isInput && portIndex >= 0 && portIndex < widget.getNode().getInputs().size()
                    && widget.getNode().getInputs().get(portIndex).hasAlternatives()) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.cycle_alternative", "🔄", "Wheel", () -> {
                    ClientGuiNode.Interaction.handleInputPortScroll(widget, portIndex, -1);
                }));
            }
            ApiSolverOres.OreSlot oreSlot = ApiSolverOres.findOreSlot(screen != null ? screen.getGraph() : null, widget.getNode(), isInput, portIndex);
            if (oreSlot != null) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.swap_ore", "⟲", null, () -> {
                    if (screen != null) screen.openSwapOreDialog(oreSlot);
                }));
            }
            if (widget.isPortWired(isInput, portIndex)) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.cut_port_wires", "✂", null, () -> widget.cutPortWires(isInput, portIndex)));
            }
            this.items.add(ContextMenuItem.danger("gui.gtcalcboard.menu.hide_port", "👁", null, () -> {
                widget.hidePortAndDisconnectWires(isInput, portIndex);
            }));

            this.menuX = (int) screenX;
            this.menuY = (int) screenY;
            this.open = true;
        }

        /** Searches recipes for one slot. The pick lands beside the card, already wired. */
        private void openSearchFromSlot(ClientGuiNode widget, boolean isInput, int portIndex) {
            if (screen == null || screen.getSearchDialog() == null) return;
            ApiModelNode node = widget.getNode();
            List<ApiModelRecipe.Stack> stacks = isInput ? node.getInputs() : node.getOutputs();
            if (portIndex < 0 || portIndex >= stacks.size()) return;
            double x = isInput ? node.getPosX() - 40 : node.getPosX() + widget.getWidth() + 40;
            double y = isInput ? widget.getInputPortY(portIndex) : widget.getOutputPortY(portIndex);
            screen.getSearchDialog().openForContextualWire(node, portIndex, isInput, stacks.get(portIndex), x, y, false);
        }

        public void openForFrame(double screenX, double screenY, com.gtceu.calcboard.ApiModelBox frame) {
            this.items.clear();
            if (screen != null && screen.getGraph() != null && frame != null) {
                String dampedNodeId = findDampedLoopNodeInFrame(screen.getGraph(), frame);
                if (dampedNodeId != null) {
                    this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.scale_steady_state", "🔄", "Shift+R-Click", () -> {
                        screen.scaleLoopToSteadyState(dampedNodeId);
                    }));
                    this.items.add(ContextMenuItem.separator());
                }
            }
            if (frame != null && frame.isSharedMachineFrame()) {
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.frame.btn_sync_demand", "⚡", null, () -> {
                    if (screen != null && screen.getFrameInteractionHandler() != null) {
                        screen.getFrameInteractionHandler().syncSharedPoolDemand(frame, screen);
                    }
                }));
                this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.flip_node", "➔", "F", () -> {
                    if (screen != null && screen.getFrameInteractionHandler() != null) {
                        screen.getFrameInteractionHandler().flipFrame(frame, screen);
                    }
                }));
            }
            this.items.add(ContextMenuItem.item("gui.gtcalcboard.menu.configure_frame", "⚙", null, () -> {
                if (screen != null) screen.openFrameEditDialog(frame);
            }));
            this.items.add(ContextMenuItem.danger("gui.gtcalcboard.menu.delete_frame", "✕", "Del", () -> {
                if (screen != null && screen.getGraph() != null && frame != null) {
                    screen.getGraph().removeFrame(frame);
                    screen.recordCommand(new ApiHistoryCommands.RemoveFrames(List.of(frame), "Delete frame " + frame.getTitle()));
                    screen.markSummaryDirty();
                }
            }));

            this.menuX = (int) screenX;
            this.menuY = (int) screenY;
            this.open = true;
        }

        private String findDampedLoopNodeInFrame(ApiModelGraph graph, com.gtceu.calcboard.ApiModelBox frame) {
            for (ApiModelNode n : frame.getEnclosedNodes(graph)) {
                if (n != null && !n.isReroute() && com.gtceu.calcboard.ApiSolverLinear.Matrix.findDampedLoopMetaForNode(graph, n) != null) {
                    return n.getId();
                }
            }
            return null;
        }

        public void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!open || items.isEmpty()) return;

            this.menuW = calculateMenuWidth(font);
            int menuH = calculateMenuHeight();

            int screenW = screen != null ? screen.width : 800;
            int screenH = screen != null ? screen.height : 600;
            int mx = Math.min(menuX, screenW - menuW - 8);
            int my = Math.min(menuY, screenH - menuH - 8);

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 450.0f);

            graphics.fill(mx, my, mx + menuW, my + menuH, 0xF5111827);
            graphics.renderOutline(mx, my, menuW, menuH, 0xFF374151);

            int curY = my + 3;
            for (ContextMenuItem it : items) {
                if (it.isSeparator) {
                    graphics.fill(mx + 4, curY + 2, mx + menuW - 4, curY + 3, 0xFF1F2937);
                    curY += 5;
                    continue;
                }

                boolean hovered = mouseX >= mx + 2 && mouseX <= mx + menuW - 2 && mouseY >= curY && mouseY <= curY + 16;
                if (hovered) {
                    int hoverBg = it.isDanger ? 0xFF5A1C1C : 0xFF1E293B;
                    graphics.fill(mx + 2, curY, mx + menuW - 2, curY + 16, hoverBg);
                }

                int iconCol = it.isDanger ? 0xFFEF4444 : 0xFF38BDF8;
                graphics.drawString(font, it.icon, mx + 6, curY + 4, iconCol, false);

                String label = Component.translatable(it.labelKey).getString();
                int labelCol = hovered ? 0xFFFFFFFF : (it.isDanger ? 0xFFFCA5A5 : 0xFFE2E8F0);
                graphics.drawString(font, label, mx + 18, curY + 4, labelCol, false);

                if (it.shortcut != null) {
                    int scW = font.width(it.shortcut);
                    graphics.drawString(font, it.shortcut, mx + menuW - scW - 6, curY + 4, 0xFF64748B, false);
                }

                curY += 18;
            }

            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!open) return false;

            int menuH = calculateMenuHeight();
            int screenW = screen != null ? screen.width : 800;
            int screenH = screen != null ? screen.height : 600;
            int mx = Math.min(menuX, screenW - menuW - 8);
            int my = Math.min(menuY, screenH - menuH - 8);

            if (mouseX < mx || mouseX > mx + menuW || mouseY < my || mouseY > my + menuH) {
                close();
                return false;
            }

            if (button != 0) {
                return true;
            }

            return handleItemClick(mouseY, my);
        }

        private int calculateMenuWidth(Font font) {
            int maxW = 160;
            if (font == null) return maxW;
            for (ContextMenuItem it : items) {
                if (it.isSeparator || it.labelKey == null) continue;
                String label = Component.translatable(it.labelKey).getString();
                int itemW = 18 + font.width(label) + 8;
                if (it.shortcut != null && !it.shortcut.isEmpty()) {
                    itemW += 16 + font.width(it.shortcut);
                }
                if (itemW > maxW) {
                    maxW = itemW;
                }
            }
            return maxW;
        }

        private int calculateMenuHeight() {
            int menuH = 6;
            for (ContextMenuItem it : items) {
                menuH += it.isSeparator ? 5 : 18;
            }
            return menuH;
        }

        private boolean handleItemClick(double mouseY, int my) {
            int curY = my + 3;
            for (ContextMenuItem it : items) {
                if (it.isSeparator) {
                    curY += 5;
                    continue;
                }
                if (mouseY >= curY && mouseY <= curY + 16) {
                    Runnable act = it.action;
                    close();
                    if (act != null) {
                        act.run();
                    }
                    return true;
                }
                curY += 18;
            }
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!open) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return false;
        }
    }

    public static class Boxes {

        private ApiModelBox draggingFrame = null;
        private ApiModelBox resizingFrame = null;
        private ClientRenderBox.ResizeDirection resizeFrameDir = ClientRenderBox.ResizeDirection.NONE;
        private double resizeFrameStartX, resizeFrameStartY;
        private double origFrameX, origFrameY;
        private double origFrameWidth, origFrameHeight;
        private long lastFrameHeaderClickTime = 0;
        private double dragStartMouseCanvasX, dragStartMouseCanvasY;
        private ApiModelBox lastClickedFrame = null;

        public boolean isInteracting() {
            return draggingFrame != null || resizingFrame != null;
        }

        public void cancel() {
            draggingFrame = null;
            resizingFrame = null;
            resizeFrameDir = ClientRenderBox.ResizeDirection.NONE;
        }

        public boolean handleMouseClicked(
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            for (int i = graph.getFrames().size() - 1; i >= 0; i--) {
                ApiModelBox frame = graph.getFrames().get(i);
                ClientRenderBox.FrameAction action = ClientRenderBox.getClickedAction(frame, canvasMouseX, canvasMouseY);

                if (action != ClientRenderBox.FrameAction.NONE) {
                    return executeFrameAction(action, frame, canvasMouseX, canvasMouseY, button, screen);
                }

                if (frame.isSharedMachineFrame() && frame.isFolded()) {
                    if (handleFoldedCardClick(frame, canvasMouseX, canvasMouseY, button, screen)) {
                        return true;
                    }
                }

                if (frame.isSharedMachineFrame() && frame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL) {
                    if (EmbeddedPanel.handleMouseClick(screen, graph, frame, canvasMouseX, canvasMouseY, button)) {
                        return true;
                    }
                }

                if (frame.isPointInHeader(canvasMouseX, canvasMouseY)) {
                    if (button == 0) {
                        return handleFrameHeaderClick(frame, canvasMouseX, canvasMouseY, screen, dragStartPositions);
                    }
                    if (button == 1) {
                        screen.getContextMenuManager().openForFrame(screen.toScreenX(canvasMouseX), screen.toScreenY(canvasMouseY), frame);
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean executeFrameAction(
                ClientRenderBox.FrameAction action,
                ApiModelBox frame,
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen
        ) {

            if (action == ClientRenderBox.FrameAction.RESIZE && button == 0) {
                return startFrameResize(frame, canvasMouseX, canvasMouseY);
            }
            if (action == ClientRenderBox.FrameAction.DELETE && button == 0) {
                return deleteFrame(frame, screen);
            }
            if (action == ClientRenderBox.FrameAction.COLOR && button == 0) {
                int oldColor = frame.getColor();
                frame.cycleColor();
                screen.recordCommand(new ApiHistoryCommands.ModifyFrame(
                        frame.getId(),
                        frame.getTitle(), frame.getTitle(),
                        oldColor, frame.getColor(),
                        frame.isSharedMachineFrame(), frame.isSharedMachineFrame()
                ));
                if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
                return true;
            }
            if (action == ClientRenderBox.FrameAction.COLLAPSE && button == 0) {
                return handleFrameCollapse(frame, screen);
            }
            if (action == ClientRenderBox.FrameAction.EXPAND && button == 0) {
                return handleFrameExpand(frame, screen);
            }
            if (action == ClientRenderBox.FrameAction.FLIP && button == 0) {
                return flipFrame(frame, screen);
            }
            if (action == ClientRenderBox.FrameAction.AUTOFIT && button == 0) {
                return autoFitFrame(frame, screen);
            }
            if (action == ClientRenderBox.FrameAction.CONFIG && button == 0) {
                screen.openSharedFrameConfigDialog(frame);
                return true;
            }
            if (action == ClientRenderBox.FrameAction.AUTO_RATIO && button == 0) {
                if (frame.isSharedMachineFrame()) {
                    return executeSharedPoolAutoRatio(frame, screen);
                }
                return executeGroupFrameAutoRatio(frame, screen);
            }
            return false;
        }

        public boolean flipFrame(ApiModelBox frame, ClientGuiScreen screen) {
            if (frame == null) return false;
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            boolean wasFlipped = frame.isFlipped();
            boolean newFlipped = !wasFlipped;
            frame.setFlipped(newFlipped);
            for (ApiModelNode sub : frame.getSubNodes(graph)) {
                if (sub != null) {
                    sub.setFlipped(newFlipped);
                }
            }

            screen.recordCommand(new ApiHistoryCommands.FlipFrame(frame.getId(), wasFlipped, newFlipped));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1F));

            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
            screen.markSummaryDirty();

            String msgKey = newFlipped ? "gui.gtcalcboard.flip_direction.right_to_left" : "gui.gtcalcboard.flip_direction.left_to_right";
            ClientGuiWidgets.Notice.show(Component.literal("§b⇄ ").append(Component.translatable(msgKey)));
            return true;
        }

        private boolean executeSharedPoolAutoRatio(ApiModelBox frame, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || frame == null) return false;

            ApiSolverBalance.Mode mode = resolveAutoRatioMode();
            Map<String, Double> oldCounts = snapshotMachineCounts(graph);

            int changed = ApiSolver.autoRatioFromSharedPool(graph, frame, frame.getTargetPoolCapacity(), mode);
            if (changed <= 0) {
                notifyEmptyPool();
                return true;
            }

            recordAutoRatioHistory(graph, frame, oldCounts, mode, screen);
            notifySuccessPool(frame, changed, mode);
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            return true;
        }

        public boolean syncSharedPoolDemand(ApiModelBox frame, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || frame == null || !frame.isSharedMachineFrame()) return false;

            List<ApiModelNode> enclosed = frame.getEnclosedNodes(graph);
            Map<String, Double> oldCounts = new HashMap<>();
            for (ApiModelNode n : enclosed) {
                oldCounts.put(n.getId(), n.getMachineCount());
            }

            int changed = ApiSolver.syncSharedPoolToDemand(graph, frame);
            if (changed <= 0) {
                ClientGuiWidgets.Notice.show(Component.literal("§7ℹ ").append(Component.translatable("message.gtcalcboard.sync_demand_no_change", frame.getTitle())));
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 0.8F));
                return true;
            }

            List<ApiHistory.Command> subCmds = new ArrayList<>();
            for (ApiModelNode n : enclosed) {
                double oldC = oldCounts.getOrDefault(n.getId(), 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) {
                    subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), oldC, newC));
                }
            }
            screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Sync Demand: " + frame.getTitle()));
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }

            ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(Component.translatable("message.gtcalcboard.sync_demand_success", changed, frame.getTitle())));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            return true;
        }

        private boolean executeGroupFrameAutoRatio(ApiModelBox frame, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || frame == null) return false;

            ApiSolverBalance.Mode mode = resolveAutoRatioMode();
            Map<String, Double> oldCounts = snapshotMachineCounts(graph);

            int changed = ApiSolver.autoRatioFromGroupFrame(graph, frame, mode);
            if (changed <= 0) {
                notifyEmptyGroupAutoRatio();
                return true;
            }

            recordGroupAutoRatioHistory(graph, frame, oldCounts, mode, screen);
            notifySuccessGroupAutoRatio(frame, changed, mode);
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            return true;
        }

        private ApiSolverBalance.Mode resolveAutoRatioMode() {
            if (Screen.hasAltDown()) {
                return ApiSolverBalance.Mode.FRACTIONAL;
            }
            if (Screen.hasShiftDown()) {
                return ApiSolverBalance.Mode.HARMONIZED;
            }
            return ApiStorage.getInstance().isAutoRatioFractionalDefault()
                    ? ApiSolverBalance.Mode.FRACTIONAL
                    : ApiSolverBalance.Mode.INTEGER_CEIL;
        }

        private Map<String, Double> snapshotMachineCounts(ApiModelGraph graph) {
            Map<String, Double> counts = new HashMap<>();
            for (ApiModelNode n : graph.getNodes()) {
                counts.put(n.getId(), n.getMachineCount());
            }
            return counts;
        }

        private void recordAutoRatioHistory(ApiModelGraph graph, ApiModelBox frame, Map<String, Double> oldCounts, ApiSolverBalance.Mode mode, ClientGuiScreen screen) {
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            for (ApiModelNode n : graph.getNodes()) {
                double oldC = oldCounts.getOrDefault(n.getId(), 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) {
                    subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), oldC, newC));
                }
            }
            if (subCmds.isEmpty()) return;

            String modeTag = switch (mode) {
                case FRACTIONAL -> " (exact)";
                case HARMONIZED -> " (no waste)";
                case INTEGER_CEIL -> "";
            };
            String actionName = "Balance shared machine: " + frame.getTitle() + modeTag;
            screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, actionName));
        }

        private void notifySuccessPool(ApiModelBox frame, int changedCount, ApiSolverBalance.Mode mode) {
            String capacityStr = String.format(Locale.ROOT, "%.1f", frame.getTargetPoolCapacity());
            String icon = switch (mode) {
                case FRACTIONAL -> "§b⚡ ";
                case HARMONIZED -> "§6✨ ";
                case INTEGER_CEIL -> "§a⚖ ";
            };
            ClientGuiWidgets.Notice.show(Component.literal(icon).append(Component.translatable("message.gtcalcboard.pool_auto_ratio_success", changedCount, frame.getTitle(), capacityStr)));
            SoundEvent sound = (mode == ApiSolverBalance.Mode.HARMONIZED) ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.2F));
        }

        private void notifyEmptyPool() {
            ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.pool_auto_ratio_empty")));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 0.8F));
        }

        private void recordGroupAutoRatioHistory(ApiModelGraph graph, ApiModelBox frame, Map<String, Double> oldCounts, ApiSolverBalance.Mode mode, ClientGuiScreen screen) {
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            for (ApiModelNode n : graph.getNodes()) {
                double oldC = oldCounts.getOrDefault(n.getId(), 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) {
                    subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), oldC, newC));
                }
            }
            if (subCmds.isEmpty()) return;

            String modeTag = switch (mode) {
                case FRACTIONAL -> " (exact)";
                case HARMONIZED -> " (no waste)";
                case INTEGER_CEIL -> "";
            };
            String actionName = "Balance box: " + frame.getTitle() + modeTag;
            screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, actionName));
        }

        private void notifySuccessGroupAutoRatio(ApiModelBox frame, int changedCount, ApiSolverBalance.Mode mode) {
            String icon = switch (mode) {
                case FRACTIONAL -> "§b⚡ ";
                case HARMONIZED -> "§6✨ ";
                case INTEGER_CEIL -> "§a⚖ ";
            };
            ClientGuiWidgets.Notice.show(Component.literal(icon).append(Component.translatable("message.gtcalcboard.group_auto_ratio_success", changedCount, frame.getTitle())));
            SoundEvent sound = (mode == ApiSolverBalance.Mode.HARMONIZED) ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP;
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.2F));
        }

        private void notifyEmptyGroupAutoRatio() {
            ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.group_auto_ratio_empty")));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 0.8F));
        }

        private boolean startFrameResize(ApiModelBox frame, double canvasMouseX, double canvasMouseY) {
            ClientRenderBox.ResizeDirection dir = ClientRenderBox.getResizeDirection(frame, canvasMouseX, canvasMouseY);
            if (dir == ClientRenderBox.ResizeDirection.NONE) return false;

            resizingFrame = frame;
            resizeFrameDir = dir;
            resizeFrameStartX = canvasMouseX;
            resizeFrameStartY = canvasMouseY;
            origFrameX = frame.getPosX();
            origFrameY = frame.getPosY();
            origFrameWidth = frame.getWidth();
            origFrameHeight = frame.getHeight();
            return true;
        }

        private boolean deleteFrame(ApiModelBox frame, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            if (frame.isCompoundFrame()) {
                deleteCompoundFrame(frame, graph, screen);
            } else {
                graph.removeFrame(frame);
                screen.recordCommand(new ApiHistoryCommands.RemoveFrames(List.of(frame), "Delete frame " + frame.getTitle()));
            }

            screen.rebuildWidgets();
            screen.markSummaryDirty();
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 0.9F)
            );
            return true;
        }

        private void deleteCompoundFrame(ApiModelBox frame, ApiModelGraph graph, ClientGuiScreen screen) {
            List<ApiModelNode> siblings = graph.findCompoundSiblingNodes(frame.getCompoundGroupId());
            List<ApiModelGraph.ConnectionEdge> removedEdges = new ArrayList<>();
            Set<String> siblingIds = new HashSet<>();
            for (ApiModelNode s : siblings) siblingIds.add(s.getId());
            for (ApiModelGraph.ConnectionEdge e : graph.getConnections()) {
                if (siblingIds.contains(e.fromNodeId()) || siblingIds.contains(e.toNodeId())) {
                    removedEdges.add(e);
                }
            }
            graph.deleteCompoundGroup(frame.getCompoundGroupId());
            List<ApiHistory.Command> cmds = new ArrayList<>();
            if (!siblings.isEmpty() || !removedEdges.isEmpty()) {
                cmds.add(new ApiHistoryCommands.RemoveNodes(siblings, removedEdges, "Delete compound " + frame.getTitle()));
            }
            cmds.add(new ApiHistoryCommands.RemoveFrames(List.of(frame), "Delete compound frame"));
            screen.recordCommand(new ApiHistoryCommands.Compound(cmds, "Delete " + frame.getTitle()));
        }

        private boolean handleFrameCollapse(ApiModelBox frame, ClientGuiScreen screen) {
            if (!frame.isSharedMachineFrame()) {
                screen.collapseFrameIntoModule(frame);
                return true;
            }

            ApiModelTypes.PoolView oldMode = frame.getViewMode();
            ApiModelTypes.PoolView targetMode = (oldMode == ApiModelTypes.PoolView.EMBEDDED_PANEL) ? ApiModelTypes.PoolView.FOLDED_CARD : ApiModelTypes.PoolView.EMBEDDED_PANEL;

            ApiHistoryCommands.LayoutSnapshot layoutBefore = ApiHistoryCommands.LayoutSnapshot.capture(screen.getGraph(), frame);
            frame.setViewMode(targetMode, screen.getGraph());
            if (targetMode != ApiModelTypes.PoolView.EXPANDED_FRAME) {
                deselectFoldedFrameNodes(frame, screen);
            }
            screen.recordCommand(new ApiHistoryCommands.RestoreLayoutOnUndo(
                    new ApiHistoryCommands.SetFrameViewMode(frame.getId(), oldMode, targetMode), layoutBefore));
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
            return true;
        }

        private boolean handleFrameExpand(ApiModelBox frame, ClientGuiScreen screen) {
            if (!frame.isSharedMachineFrame()) return false;
            ApiModelTypes.PoolView oldMode = frame.getViewMode();
            ApiHistoryCommands.LayoutSnapshot layoutBefore = ApiHistoryCommands.LayoutSnapshot.capture(screen.getGraph(), frame);
            frame.setViewMode(ApiModelTypes.PoolView.EXPANDED_FRAME, screen.getGraph());
            screen.recordCommand(new ApiHistoryCommands.RestoreLayoutOnUndo(
                    new ApiHistoryCommands.SetFrameViewMode(frame.getId(), oldMode, ApiModelTypes.PoolView.EXPANDED_FRAME), layoutBefore));
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
            return true;
        }

        private void deselectFoldedFrameNodes(ApiModelBox frame, ClientGuiScreen screen) {
            for (String nid : frame.getContainedNodeIds()) {
                screen.deselectNode(nid);
            }
        }

        private boolean autoFitFrame(ApiModelBox frame, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            double oldX = frame.getPosX();
            double oldY = frame.getPosY();
            double oldW = frame.getWidth();
            double oldH = frame.getHeight();
            boolean fitted = frame.autoFit(graph, ApiModelBox.DEFAULT_PADDING);
            if (fitted) {
                screen.recordCommand(new ApiHistoryCommands.ResizeFrame(
                        frame.getId(), oldX, oldY, oldW, oldH, frame.getPosX(), frame.getPosY(), frame.getWidth(), frame.getHeight(), "Auto-fit frame " + frame.getTitle()
                ));
                if (frame.isSharedMachineFrame()) {
                    screen.markSummaryDirty();
                } else if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F)
                );
            }
            return true;
        }

        private boolean handleFrameHeaderClick(
                ApiModelBox frame,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            long now = System.currentTimeMillis();
            if (now - lastFrameHeaderClickTime < 350 && frame.equals(lastClickedFrame)) {
                screen.openFrameEditDialog(frame);
                lastFrameHeaderClickTime = 0;
                lastClickedFrame = null;
                return true;
            }
            lastFrameHeaderClickTime = now;
            lastClickedFrame = frame;

            boolean isMultiSelect = Screen.hasShiftDown() || Screen.hasControlDown();
            if (isMultiSelect) {
                screen.toggleSelectFrame(frame.getId());
            } else if (!screen.isFrameSelected(frame.getId())) {
                screen.selectFrame(frame.getId(), false);
            }

            startFrameDrag(frame, canvasMouseX, canvasMouseY, screen, dragStartPositions);
            return true;
        }

        private void startFrameDrag(
                ApiModelBox frame,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            draggingFrame = frame;
            dragStartPositions.clear();
            dragStartMouseCanvasX = canvasMouseX;
            dragStartMouseCanvasY = canvasMouseY;

            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return;

            Set<String> selFrames = screen.getSelectedFrameIds();
            if (selFrames.contains(frame.getId())) {
                captureMultiSelectionPositions(graph, screen, dragStartPositions);
            } else {
                captureSingleFramePositions(frame, graph, dragStartPositions);
            }
        }

        private void captureMultiSelectionPositions(
                ApiModelGraph graph,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            for (String fid : screen.getSelectedFrameIds()) {
                ApiModelBox f = graph.findFrameById(fid);
                if (f != null) captureSingleFramePositions(f, graph, dragStartPositions);
            }
            for (String nid : screen.getSelectedNodeIds()) {
                ApiModelNode n = graph.findNodeById(nid);
                if (n == null) {
                    continue;
                }
                dragStartPositions.put(n.getId(), new double[]{n.getPosX(), n.getPosY()});
                if (n.isCompoundNode()) {
                    captureCompoundNodePositions(n, graph, dragStartPositions);
                }
            }
            for (String noteId : screen.getSelectedNoteIds()) {
                ApiModelBox.Note note = graph.findStickyNoteById(noteId);
                if (note != null) {
                    dragStartPositions.put(note.getId(), new double[]{note.getPosX(), note.getPosY()});
                }
            }
        }

        private void captureCompoundNodePositions(ApiModelNode n, ApiModelGraph graph, Map<String, double[]> dragStartPositions) {
            for (ApiModelNode sib : graph.findCompoundSiblingNodes(n.getCompoundGroupId())) {
                dragStartPositions.put(sib.getId(), new double[]{sib.getPosX(), sib.getPosY()});
            }
            ApiModelBox cf = graph.findCompoundFrame(n.getCompoundGroupId());
            if (cf != null) {
                dragStartPositions.put(cf.getId(), new double[]{cf.getPosX(), cf.getPosY()});
            }
        }

        private void captureSingleFramePositions(
                ApiModelBox frame,
                ApiModelGraph graph,
                Map<String, double[]> dragStartPositions
        ) {
            dragStartPositions.put(frame.getId(), new double[]{frame.getPosX(), frame.getPosY()});
            if (frame.isCompoundFrame()) {
                for (ApiModelNode sn : graph.findCompoundSiblingNodes(frame.getCompoundGroupId())) {
                    dragStartPositions.put(sn.getId(), new double[]{sn.getPosX(), sn.getPosY()});
                }
            } else {
                for (ApiModelNode sn : frame.getEnclosedNodes(graph)) {
                    if (!sn.isCompoundNode()) {
                        dragStartPositions.put(sn.getId(), new double[]{sn.getPosX(), sn.getPosY()});
                    }
                }
                for (ApiModelBox.Note sn : frame.getEnclosedNotes(graph)) {
                    dragStartPositions.put(sn.getId(), new double[]{sn.getPosX(), sn.getPosY()});
                }
            }
        }

        public boolean handleMouseDragged(
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen,
                double lastDragCanvasX,
                double lastDragCanvasY,
                Map<String, double[]> dragStartPositions
        ) {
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
            double rawDeltaX = canvasMouseX - resizeFrameStartX;
            double rawDeltaY = canvasMouseY - resizeFrameStartY;
            boolean isSnap = net.minecraft.client.gui.screens.Screen.hasControlDown() || com.gtceu.calcboard.ApiStorage.getInstance().isGridSnapEnabled();
            int gridSize = com.gtceu.calcboard.ApiStorage.getInstance().getGridSnapSize();
            if (gridSize <= 0) gridSize = 16;

            ApiModelGraph graph = screen != null ? screen.getGraph() : null;
            double minWidth = resizingFrame.isSharedMachineFrame() ? ApiModelBox.MIN_SHARED_FRAME_WIDTH : ApiModelBox.MIN_WIDTH;
            double minHeight = (resizingFrame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL)
                    ? resizingFrame.computeMinEmbeddedHeight(graph)
                    : ApiModelBox.MIN_HEIGHT;

            double targetRightX = origFrameX + origFrameWidth + rawDeltaX;
            double targetLeftX = origFrameX + rawDeltaX;
            double targetBottomY = origFrameY + origFrameHeight + rawDeltaY;
            double targetTopY = origFrameY + rawDeltaY;

            if (isSnap) {
                targetRightX = Math.round(targetRightX / (double) gridSize) * (double) gridSize;
                targetLeftX = Math.round(targetLeftX / (double) gridSize) * (double) gridSize;
                targetBottomY = Math.round(targetBottomY / (double) gridSize) * (double) gridSize;
                targetTopY = Math.round(targetTopY / (double) gridSize) * (double) gridSize;
            }

            switch (resizeFrameDir) {
                case EAST, NORTH_EAST, SOUTH_EAST -> resizingFrame.setWidth(Math.max(minWidth, targetRightX - origFrameX));
                case WEST, NORTH_WEST, SOUTH_WEST -> {
                    double newLeftX = Math.min(targetLeftX, origFrameX + origFrameWidth - minWidth);
                    resizingFrame.setPosX(newLeftX);
                    resizingFrame.setWidth(origFrameX + origFrameWidth - newLeftX);
                }
                default -> {}
            }

            switch (resizeFrameDir) {
                case SOUTH, SOUTH_WEST, SOUTH_EAST -> resizingFrame.setHeight(Math.max(minHeight, targetBottomY - origFrameY));
                case NORTH, NORTH_WEST, NORTH_EAST -> {
                    double newTopY = Math.min(targetTopY, origFrameY + origFrameHeight - minHeight);
                    resizingFrame.setPosY(newTopY);
                    resizingFrame.setHeight(origFrameY + origFrameHeight - newTopY);
                }
                default -> {}
            }

            if (resizingFrame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL) {
                resizingFrame.relayoutEmbeddedCards(graph);
            }
        }

        private void applyFrameDrag(
                double curCanvasX,
                double curCanvasY,
                double lastDragCanvasX,
                double lastDragCanvasY,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return;

            boolean isSnap = net.minecraft.client.gui.screens.Screen.hasControlDown() || com.gtceu.calcboard.ApiStorage.getInstance().isGridSnapEnabled();
            int gridSize = com.gtceu.calcboard.ApiStorage.getInstance().getGridSnapSize();
            if (gridSize <= 0) gridSize = 16;

            if (isSnap) {
                String primaryId = draggingFrame.getId();
                double[] primaryStartPos = dragStartPositions.get(primaryId);
                if (primaryStartPos == null) {
                    primaryStartPos = new double[]{draggingFrame.getPosX(), draggingFrame.getPosY()};
                }
                double targetPrimaryX = primaryStartPos[0] + (curCanvasX - dragStartMouseCanvasX);
                double targetPrimaryY = primaryStartPos[1] + (curCanvasY - dragStartMouseCanvasY);
                double snappedPrimaryX = Math.round(targetPrimaryX / (double) gridSize) * (double) gridSize;
                double snappedPrimaryY = Math.round(targetPrimaryY / (double) gridSize) * (double) gridSize;
                double effectiveDeltaX = snappedPrimaryX - primaryStartPos[0];
                double effectiveDeltaY = snappedPrimaryY - primaryStartPos[1];

                for (Map.Entry<String, double[]> entry : dragStartPositions.entrySet()) {
                    String id = entry.getKey();
                    double[] startPos = entry.getValue();
                    ApiModelBox f = graph.findFrameById(id);
                    if (f != null) {
                        f.setPos(startPos[0] + effectiveDeltaX, startPos[1] + effectiveDeltaY);
                        continue;
                    }
                    ApiModelNode n = graph.findNodeById(id);
                    if (n != null) {
                        n.setPos(startPos[0] + effectiveDeltaX, startPos[1] + effectiveDeltaY);
                        continue;
                    }
                    ApiModelBox.Note note = graph.findStickyNoteById(id);
                    if (note != null) {
                        note.setPos(startPos[0] + effectiveDeltaX, startPos[1] + effectiveDeltaY);
                    }
                }
            } else {
                double dx = curCanvasX - lastDragCanvasX;
                double dy = curCanvasY - lastDragCanvasY;
                for (String id : dragStartPositions.keySet()) {
                    ApiModelBox f = graph.findFrameById(id);
                    if (f != null) {
                        f.setPos(f.getPosX() + dx, f.getPosY() + dy);
                        continue;
                    }
                    ApiModelNode n = graph.findNodeById(id);
                    if (n != null) {
                        n.setPos(n.getPosX() + dx, n.getPosY() + dy);
                        continue;
                    }
                    ApiModelBox.Note note = graph.findStickyNoteById(id);
                    if (note != null) {
                        note.setPos(note.getPosX() + dx, note.getPosY() + dy);
                    }
                }
            }
        }

        public boolean handleMouseReleased(
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            if (resizingFrame != null && button == 0) {
                recordResizeCommand(screen);
                resizingFrame = null;
                resizeFrameDir = ClientRenderBox.ResizeDirection.NONE;
                return true;
            }

            if (draggingFrame != null && button == 0) {
                recordDragCommand(screen, dragStartPositions);
                draggingFrame = null;
                return true;
            }
            return false;
        }

        private void recordResizeCommand(ClientGuiScreen screen) {
            if (origFrameX != resizingFrame.getPosX() || origFrameY != resizingFrame.getPosY() ||
                    origFrameWidth != resizingFrame.getWidth() || origFrameHeight != resizingFrame.getHeight()) {
                screen.recordCommand(new ApiHistoryCommands.ResizeFrame(
                        resizingFrame.getId(),
                        origFrameX, origFrameY, origFrameWidth, origFrameHeight,
                        resizingFrame.getPosX(), resizingFrame.getPosY(), resizingFrame.getWidth(), resizingFrame.getHeight(),
                        "Resize frame " + resizingFrame.getTitle()
                ));
                if (resizingFrame.isSharedMachineFrame()) {
                    screen.markSummaryDirty();
                } else if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
            }
        }

        private void recordDragCommand(ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || dragStartPositions.isEmpty()) return;

            Map<String, double[]> nodeDeltas = new java.util.HashMap<>();
            Map<String, double[]> noteDeltas = new java.util.HashMap<>();
            Map<String, double[]> frameDeltas = new java.util.HashMap<>();

            for (Map.Entry<String, double[]> entry : dragStartPositions.entrySet()) {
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
                boolean needsSummary = !nodeDeltas.isEmpty() || hasSharedFrameDelta(graph, frameDeltas.keySet());
                if (needsSummary) {
                    screen.markSummaryDirty();
                } else if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
            }
            dragStartPositions.clear();
        }

        private boolean hasSharedFrameDelta(ApiModelGraph graph, Set<String> frameIds) {
            for (String fid : frameIds) {
                ApiModelBox f = graph.findFrameById(fid);
                if (f != null && f.isSharedMachineFrame()) return true;
            }
            return false;
        }

        private boolean handleFoldedCardClick(
                ApiModelBox frame,
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen
        ) {
            if (button != 0) return false;
            int x = (int) frame.getPosX();
            int y = (int) frame.getPosY();
            int ctrlY = y + 26;

            if (canvasMouseY < ctrlY || canvasMouseY > ctrlY + 14) return false;

            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            int countMinusX = x + 38;
            int countBoxX = countMinusX + 16;
            net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
            String countText = String.format(Locale.ROOT, "%.2f", frame.computeTotalMachineDuty(graph));
            int countBoxW = Math.max(32, font.width(countText) + 8);
            int countPlusX = countBoxX + countBoxW + 2;
            int div2X = countPlusX + 16;
            int mul2X = countPlusX + 34;

            if (canvasMouseX >= countMinusX && canvasMouseX <= countMinusX + 14) {
                double currentDuty = frame.computeTotalMachineDuty(graph);
                if (currentDuty <= 0.0001) currentDuty = 1.0;
                double targetDuty = Math.max(0.1, Math.round((currentDuty - 1.0) * 10.0) / 10.0);
                double factor = targetDuty / currentDuty;
                scaleFoldedFrameAndRefresh(frame, graph, factor, screen);
                return true;
            }

            if (canvasMouseX >= countPlusX && canvasMouseX <= countPlusX + 14) {
                double currentDuty = frame.computeTotalMachineDuty(graph);
                if (currentDuty <= 0.0001) currentDuty = 1.0;
                double targetDuty = Math.round((currentDuty + 1.0) * 10.0) / 10.0;
                double factor = targetDuty / currentDuty;
                scaleFoldedFrameAndRefresh(frame, graph, factor, screen);
                return true;
            }

            if (canvasMouseX >= div2X && canvasMouseX <= div2X + 16) {
                scaleFoldedFrameAndRefresh(frame, graph, 0.5, screen);
                return true;
            }

            if (canvasMouseX >= mul2X && canvasMouseX <= mul2X + 16) {
                scaleFoldedFrameAndRefresh(frame, graph, 2.0, screen);
                return true;
            }

            return false;
        }

        private void scaleFoldedFrameAndRefresh(ApiModelBox frame, ApiModelGraph graph, double factor, ClientGuiScreen screen) {
            List<ApiModelNode> enclosed = frame.getEnclosedNodes(graph);
            Map<String, Double> oldCounts = new HashMap<>();
            for (ApiModelNode n : enclosed) {
                oldCounts.put(n.getId(), n.getMachineCount());
            }
            frame.scaleEnclosedNodes(graph, factor);
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            for (ApiModelNode n : enclosed) {
                double oldC = oldCounts.getOrDefault(n.getId(), 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) {
                    subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), oldC, newC));
                }
            }
            if (!subCmds.isEmpty()) {
                screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Scale Folded Pool: " + frame.getTitle()));
            }
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F)
            );
        }
    }

    public static class Notes {

        private ApiModelBox.Note draggingNote = null;
        private ApiModelBox.Note resizingNote = null;
        private double resizeNoteStartX, resizeNoteStartY;
        private double origNoteWidth, origNoteHeight;
        private double dragStartMouseCanvasX, dragStartMouseCanvasY;
        private long lastNoteHeaderClickTime = 0;
        private ApiModelBox.Note lastClickedNote = null;

        public boolean isInteracting() {
            return draggingNote != null || resizingNote != null;
        }

        public void cancel() {
            draggingNote = null;
            resizingNote = null;
        }

        public boolean handleMouseClicked(
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            for (int i = graph.getStickyNotes().size() - 1; i >= 0; i--) {
                ApiModelBox.Note note = graph.getStickyNotes().get(i);
                ClientRender.Notes.NoteAction action = ClientRender.Notes.getClickedAction(note, canvasMouseX, canvasMouseY);

                if (action != ClientRender.Notes.NoteAction.NONE) {
                    return executeNoteAction(action, note, canvasMouseX, canvasMouseY, button, screen);
                }

                if (note.isPointInside(canvasMouseX, canvasMouseY) && button == 0) {
                    return handleNoteBodyClick(note, canvasMouseX, canvasMouseY, screen, dragStartPositions);
                }
            }
            return false;
        }

        private boolean executeNoteAction(
                ClientRender.Notes.NoteAction action,
                ApiModelBox.Note note,
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen
        ) {

            if (action == ClientRender.Notes.NoteAction.RESIZE && button == 0) {
                resizingNote = note;
                resizeNoteStartX = canvasMouseX;
                resizeNoteStartY = canvasMouseY;
                origNoteWidth = note.getWidth();
                origNoteHeight = note.getHeight();
                return true;
            }
            if (action == ClientRender.Notes.NoteAction.DELETE && button == 0) {
                screen.getGraph().removeStickyNote(note);
                screen.recordCommand(new ApiHistoryCommands.RemoveNotes(List.of(note), "Delete sticky note"));
                screen.markSummaryDirty();
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F)
                );
                return true;
            }
            if (action == ClientRender.Notes.NoteAction.COLOR && button == 0) {
                int oldColor = note.getColor();
                note.cycleColor();
                screen.recordCommand(new ApiHistoryCommands.ModifyNote(
                        note.getId(),
                        note.getTitle(), note.getTitle(),
                        note.getContent(), note.getContent(),
                        oldColor, note.getColor()
                ));
                if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F)
                );
                return true;
            }
            return false;
        }

        private boolean handleNoteBodyClick(
                ApiModelBox.Note note,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            long now = System.currentTimeMillis();
            if (now - lastNoteHeaderClickTime < 350 && note.equals(lastClickedNote)) {
                screen.openNoteEditDialog(note);
                lastNoteHeaderClickTime = 0;
                lastClickedNote = null;
                return true;
            }
            lastNoteHeaderClickTime = now;
            lastClickedNote = note;

            boolean shift = Screen.hasShiftDown();
            if (shift) {
                screen.toggleSelectNote(note.getId());
            } else if (!screen.isNoteSelected(note.getId())) {
                screen.selectNote(note.getId(), false);
            }

            if (note.isPointInHeader(canvasMouseX, canvasMouseY)) {
                startNoteDrag(note, canvasMouseX, canvasMouseY, screen, dragStartPositions);
            }
            return true;
        }

        private void startNoteDrag(
                ApiModelBox.Note note,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            draggingNote = note;
            dragStartPositions.clear();
            dragStartMouseCanvasX = canvasMouseX;
            dragStartMouseCanvasY = canvasMouseY;

            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return;

            if (screen.isNoteSelected(note.getId())) {
                captureSelectionPositions(graph, screen, dragStartPositions);
            } else {
                dragStartPositions.put(note.getId(), new double[]{note.getPosX(), note.getPosY()});
            }
        }

        private void captureSelectionPositions(
                ApiModelGraph graph,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            for (String selId : screen.getSelectedNodeIds()) {
                ApiModelNode sn = graph.findNodeById(selId);
                if (sn != null) dragStartPositions.put(sn.getId(), new double[]{sn.getPosX(), sn.getPosY()});
            }
            for (String selNoteId : screen.getSelectedNoteIds()) {
                ApiModelBox.Note sn = graph.findStickyNoteById(selNoteId);
                if (sn != null) dragStartPositions.put(sn.getId(), new double[]{sn.getPosX(), sn.getPosY()});
            }
            for (String selFrameId : screen.getSelectedFrameIds()) {
                ApiModelBox sf = graph.findFrameById(selFrameId);
                if (sf != null) dragStartPositions.put(sf.getId(), new double[]{sf.getPosX(), sf.getPosY()});
            }
        }

        public boolean handleMouseDragged(
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen,
                double lastDragCanvasX,
                double lastDragCanvasY,
                Map<String, double[]> dragStartPositions
        ) {
            if (resizingNote != null) {
                double rawDeltaX = canvasMouseX - resizeNoteStartX;
                double rawDeltaY = canvasMouseY - resizeNoteStartY;
                boolean isSnap = net.minecraft.client.gui.screens.Screen.hasControlDown() || com.gtceu.calcboard.ApiStorage.getInstance().isGridSnapEnabled();
                int gridSize = com.gtceu.calcboard.ApiStorage.getInstance().getGridSnapSize();
                if (gridSize <= 0) gridSize = 16;

                double targetRightX = resizingNote.getPosX() + origNoteWidth + rawDeltaX;
                double targetBottomY = resizingNote.getPosY() + origNoteHeight + rawDeltaY;

                if (isSnap) {
                    targetRightX = Math.round(targetRightX / (double) gridSize) * (double) gridSize;
                    targetBottomY = Math.round(targetBottomY / (double) gridSize) * (double) gridSize;
                }
                resizingNote.setWidth(Math.max(100, targetRightX - resizingNote.getPosX()));
                resizingNote.setHeight(Math.max(60, targetBottomY - resizingNote.getPosY()));
                return true;
            }

            if (draggingNote != null) {
                applyNoteDrag(canvasMouseX, canvasMouseY, lastDragCanvasX, lastDragCanvasY, screen, dragStartPositions);
                return true;
            }
            return false;
        }

        private void applyNoteDrag(
                double curCanvasX,
                double curCanvasY,
                double lastDragCanvasX,
                double lastDragCanvasY,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return;

            boolean isSnap = net.minecraft.client.gui.screens.Screen.hasControlDown() || com.gtceu.calcboard.ApiStorage.getInstance().isGridSnapEnabled();
            int gridSize = com.gtceu.calcboard.ApiStorage.getInstance().getGridSnapSize();
            if (gridSize <= 0) gridSize = 16;

            if (isSnap) {
                String primaryId = draggingNote.getId();
                double[] primaryStartPos = dragStartPositions.get(primaryId);
                if (primaryStartPos == null) {
                    primaryStartPos = new double[]{draggingNote.getPosX(), draggingNote.getPosY()};
                }
                double targetPrimaryX = primaryStartPos[0] + (curCanvasX - dragStartMouseCanvasX);
                double targetPrimaryY = primaryStartPos[1] + (curCanvasY - dragStartMouseCanvasY);
                double snappedPrimaryX = Math.round(targetPrimaryX / (double) gridSize) * (double) gridSize;
                double snappedPrimaryY = Math.round(targetPrimaryY / (double) gridSize) * (double) gridSize;
                double effectiveDeltaX = snappedPrimaryX - primaryStartPos[0];
                double effectiveDeltaY = snappedPrimaryY - primaryStartPos[1];

                for (Map.Entry<String, double[]> entry : dragStartPositions.entrySet()) {
                    String id = entry.getKey();
                    double[] startPos = entry.getValue();
                    ApiModelBox.Note note = graph.findStickyNoteById(id);
                    if (note != null) {
                        note.setPos(startPos[0] + effectiveDeltaX, startPos[1] + effectiveDeltaY);
                        continue;
                    }
                    ApiModelNode n = graph.findNodeById(id);
                    if (n != null) {
                        n.setPos(startPos[0] + effectiveDeltaX, startPos[1] + effectiveDeltaY);
                        continue;
                    }
                    ApiModelBox f = graph.findFrameById(id);
                    if (f != null) {
                        f.setPos(startPos[0] + effectiveDeltaX, startPos[1] + effectiveDeltaY);
                    }
                }
            } else {
                double dx = curCanvasX - lastDragCanvasX;
                double dy = curCanvasY - lastDragCanvasY;
                for (String id : dragStartPositions.keySet()) {
                    ApiModelBox.Note note = graph.findStickyNoteById(id);
                    if (note != null) {
                        note.setPos(note.getPosX() + dx, note.getPosY() + dy);
                        continue;
                    }
                    ApiModelNode n = graph.findNodeById(id);
                    if (n != null) {
                        n.setPos(n.getPosX() + dx, n.getPosY() + dy);
                        continue;
                    }
                    ApiModelBox f = graph.findFrameById(id);
                    if (f != null) {
                        f.setPos(f.getPosX() + dx, f.getPosY() + dy);
                    }
                }
            }
        }

        public boolean handleMouseReleased(
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen,
                Map<String, double[]> dragStartPositions
        ) {
            if (resizingNote != null && button == 0) {
                double newW = resizingNote.getWidth();
                double newH = resizingNote.getHeight();
                if (Math.abs(origNoteWidth - newW) > 0.1 || Math.abs(origNoteHeight - newH) > 0.1) {
                    screen.recordCommand(new ApiHistoryCommands.ResizeNote(
                            resizingNote.getId(), origNoteWidth, origNoteHeight, newW, newH, "Resize sticky note"
                    ));
                }
                resizingNote = null;
                if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
                return true;
            }

            if (draggingNote != null && button == 0) {
                recordDragCommand(screen, dragStartPositions);
                draggingNote = null;
                return true;
            }
            return false;
        }

        private void recordDragCommand(ClientGuiScreen screen, Map<String, double[]> dragStartPositions) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || dragStartPositions.isEmpty()) return;

            Map<String, double[]> nodeDeltas = new java.util.HashMap<>();
            Map<String, double[]> noteDeltas = new java.util.HashMap<>();
            Map<String, double[]> frameDeltas = new java.util.HashMap<>();

            for (Map.Entry<String, double[]> entry : dragStartPositions.entrySet()) {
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

                ApiModelBox.Note note = graph.findStickyNoteById(id);
                if (note != null) {
                    double dx = note.getPosX() - origX;
                    double dy = note.getPosY() - origY;
                    if (Math.abs(dx) > 0.001 || Math.abs(dy) > 0.001) noteDeltas.put(id, new double[]{dx, dy});
                    continue;
                }

                ApiModelBox f = graph.findFrameById(id);
                if (f != null) {
                    double dx = f.getPosX() - origX;
                    double dy = f.getPosY() - origY;
                    if (Math.abs(dx) > 0.001 || Math.abs(dy) > 0.001) frameDeltas.put(id, new double[]{dx, dy});
                }
            }

            if (!nodeDeltas.isEmpty() || !noteDeltas.isEmpty() || !frameDeltas.isEmpty()) {
                screen.recordCommand(new ApiHistoryCommands.MoveComponents(nodeDeltas, noteDeltas, frameDeltas));
                boolean needsSummary = !nodeDeltas.isEmpty() || hasSharedFrameDelta(graph, frameDeltas.keySet());
                if (needsSummary) {
                    screen.markSummaryDirty();
                } else if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
            }
            dragStartPositions.clear();
        }

        private boolean hasSharedFrameDelta(ApiModelGraph graph, Set<String> frameIds) {
            for (String fid : frameIds) {
                ApiModelBox f = graph.findFrameById(fid);
                if (f != null && f.isSharedMachineFrame()) return true;
            }
            return false;
        }
    }

    /**
     * Handles canvas panning (middle/right-click dragging) and smooth cursor-anchored zooming.
     */
    public static class PanZoom {

        private boolean isPanning = false;
        private double panStartX = 0;
        private double panStartY = 0;

        public PanZoom() {}

        public boolean isPanning() {
            return isPanning;
        }

        public void startPan(double mouseX, double mouseY) {
            this.isPanning = true;
            this.panStartX = mouseX;
            this.panStartY = mouseY;
        }

        public void stopPan() {
            this.isPanning = false;
        }

        public boolean handleMouseDragged(double mouseX, double mouseY, int button, ClientGuiScreen screen) {
            if (isPanning) {
                double dx = mouseX - panStartX;
                double dy = mouseY - panStartY;
                screen.setPanX(screen.getPanX() + dx);
                screen.setPanY(screen.getPanY() + dy);
                panStartX = mouseX;
                panStartY = mouseY;
                return true;
            }
            return false;
        }

        public boolean handleMouseScrolled(double mouseX, double mouseY, double delta, ClientGuiScreen screen) {
            if (screen == null) return false;

            double oldZoom = screen.getZoom();
            double zoomFactor = (delta > 0) ? 1.15 : (1.0 / 1.15);
            double newZoom = Math.max(0.25, Math.min(3.0, oldZoom * zoomFactor));

            if (Math.abs(newZoom - oldZoom) < 0.0001) {
                return false;
            }

            // Anchor zooming directly around current mouse pointer position
            double pivotCanvasX = screen.toCanvasX(mouseX);
            double pivotCanvasY = screen.toCanvasY(mouseY);

            screen.setZoom(newZoom);

            double newPanX = mouseX - pivotCanvasX * newZoom;
            double newPanY = mouseY - pivotCanvasY * newZoom;

            screen.setPanX(newPanX);
            screen.setPanY(newPanY);
            return true;
        }
    }

    /**
     * Handles the contextual Quick Add Marker (+) triggered by empty-space double clicks
     * or wire dragging onto empty canvas space.
     */
    public static class QuickAdd {

        private boolean hasQuickAddMarker = false;
        private double quickAddMarkerCanvasX = 0;
        private double quickAddMarkerCanvasY = 0;
        private long quickAddMarkerTime = 0;
        private long lastMarkerHoverTime = 0;

        // Quick Add Contextual Wire Binding
        private ApiModelNode quickAddWireSourceNode = null;
        private int quickAddWirePortIdx = -1;
        private boolean quickAddWireIsInput = false;
        private ApiModelRecipe.Stack quickAddWireStack = null;
        private boolean quickAddWireShiftAutoRatio = false;

        public QuickAdd() {}

        public boolean hasQuickAddMarker() {
            if (!hasQuickAddMarker) return false;
            long elapsed = System.currentTimeMillis() - quickAddMarkerTime;
            if (elapsed > 4000) {
                clearQuickAddMarker();
                return false;
            }
            return true;
        }

        public void checkMarkerCursorDistance(double canvasMouseX, double canvasMouseY) {
            if (!hasQuickAddMarker) return;
            double minX = quickAddMarkerCanvasX - 48;
            double maxX = quickAddMarkerCanvasX + 48;
            double minY = quickAddMarkerCanvasY - 14;
            double maxY = quickAddMarkerCanvasY + 14;

            double dx = Math.max(0, Math.max(minX - canvasMouseX, canvasMouseX - maxX));
            double dy = Math.max(0, Math.max(minY - canvasMouseY, canvasMouseY - maxY));
            double dist = Math.hypot(dx, dy);

            long now = System.currentTimeMillis();
            if (dist <= 15.0) {
                lastMarkerHoverTime = now;
            } else if (dist > 35.0) {
                if (dist > 60.0 || (now - lastMarkerHoverTime > 350)) {
                    clearQuickAddMarker();
                }
            }
        }

        public double getQuickAddMarkerCanvasX() {
            return quickAddMarkerCanvasX;
        }

        public double getQuickAddMarkerCanvasY() {
            return quickAddMarkerCanvasY;
        }

        public boolean hasQuickAddWireContext() {
            return quickAddWireSourceNode != null;
        }

        public ApiModelNode getQuickAddWireSourceNode() {
            return quickAddWireSourceNode;
        }

        public int getQuickAddWirePortIdx() {
            return quickAddWirePortIdx;
        }

        public boolean isQuickAddWireInput() {
            return quickAddWireIsInput;
        }

        public ApiModelRecipe.Stack getQuickAddWireStack() {
            return quickAddWireStack;
        }

        public boolean isQuickAddWireShiftAutoRatio() {
            return quickAddWireShiftAutoRatio;
        }

        public void clearQuickAddMarker() {
            this.hasQuickAddMarker = false;
            this.quickAddWireSourceNode = null;
            this.quickAddWirePortIdx = -1;
            this.quickAddWireIsInput = false;
            this.quickAddWireStack = null;
            this.quickAddWireShiftAutoRatio = false;
        }

        public void triggerContextualMarker(double canvasX, double canvasY, ApiModelNode srcNode, int portIdx, boolean isInput, ApiModelRecipe.Stack stack, boolean shiftAutoRatio) {
            this.hasQuickAddMarker = true;
            this.quickAddMarkerCanvasX = canvasX;
            this.quickAddMarkerCanvasY = canvasY;
            this.quickAddMarkerTime = System.currentTimeMillis();
            this.quickAddWireSourceNode = srcNode;
            this.quickAddWirePortIdx = portIdx;
            this.quickAddWireIsInput = isInput;
            this.quickAddWireStack = stack;
            this.quickAddWireShiftAutoRatio = shiftAutoRatio;
        }
    }

    /**
     * Handles marquee / box selection of multiple canvas entities (nodes, group frames, sticky notes).
     */
    public static class Selection {

        private boolean isBoxSelecting = false;
        private double boxSelectStartX, boxSelectStartY;
        private double boxSelectCurX, boxSelectCurY;
        private final Map<String, double[]> dragStartPositions = new HashMap<>();

        public Selection() {}

        public boolean isBoxSelecting() {
            return isBoxSelecting;
        }

        public double getBoxSelectStartX() {
            return boxSelectStartX;
        }

        public double getBoxSelectStartY() {
            return boxSelectStartY;
        }

        public double getBoxSelectCurX() {
            return boxSelectCurX;
        }

        public double getBoxSelectCurY() {
            return boxSelectCurY;
        }

        public Map<String, double[]> getDragStartPositions() {
            return dragStartPositions;
        }

        public void startBoxSelection(double canvasX, double canvasY) {
            this.isBoxSelecting = true;
            this.boxSelectStartX = canvasX;
            this.boxSelectStartY = canvasY;
            this.boxSelectCurX = canvasX;
            this.boxSelectCurY = canvasY;
        }

        public void updateBoxSelection(double canvasX, double canvasY) {
            if (isBoxSelecting) {
                this.boxSelectCurX = canvasX;
                this.boxSelectCurY = canvasY;
            }
        }

        public void stopBoxSelection() {
            this.isBoxSelecting = false;
        }

        public void finishBoxSelection(ClientGuiScreen screen, boolean shiftOrCtrlDown) {
            if (!isBoxSelecting) return;
            isBoxSelecting = false;

            double minX = Math.min(boxSelectStartX, boxSelectCurX);
            double maxX = Math.max(boxSelectStartX, boxSelectCurX);
            double minY = Math.min(boxSelectStartY, boxSelectCurY);
            double maxY = Math.max(boxSelectStartY, boxSelectCurY);

            if (!shiftOrCtrlDown) {
                screen.clearSelection();
            }

            // Select overlapping Nodes or Ports based on coverage threshold
            for (ClientGuiNode w : screen.getNodeWidgets()) {
                ApiModelNode n = w.getNode();
                if (screen.getGraph() != null && screen.getGraph().isNodeInFoldedOrEmbeddedFrame(n.getId())) {
                    continue;
                }
                double nw = w.getWidth();
                double nh = w.getHeight();
                double nx1 = n.getPosX();
                double ny1 = n.getPosY();
                double nx2 = nx1 + nw;
                double ny2 = ny1 + nh;

                double interX1 = Math.max(minX, nx1);
                double interX2 = Math.min(maxX, nx2);
                double interY1 = Math.max(minY, ny1);
                double interY2 = Math.min(maxY, ny2);

                if (interX2 > interX1 && interY2 > interY1) {
                    double interArea = (interX2 - interX1) * (interY2 - interY1);
                    double nodeArea = nw * nh;
                    double ratio = nodeArea > 0 ? (interArea / nodeArea) : 1.0;

                    if (ratio >= 0.35 || n.isReroute()) {
                        screen.selectNode(n.getId(), true);
                    } else {
                        boolean portMatched = selectOverlappingPorts(screen, n, w, minX, minY, maxX, maxY);
                        if (!portMatched && ratio > 0.15) {
                            screen.selectNode(n.getId(), true);
                        }
                    }
                }
            }

            // Select overlapping Frames
            for (ApiModelBox f : screen.getGraph().getFrames()) {
                boolean overlaps = (f.getPosX() < maxX && f.getPosX() + f.getWidth() > minX &&
                        f.getPosY() < maxY && f.getPosY() + f.getHeight() > minY);
                if (overlaps) {
                    screen.selectFrame(f.getId(), true);
                }
            }

            // Select overlapping Sticky Notes
            for (ApiModelBox.Note note : screen.getGraph().getStickyNotes()) {
                boolean overlaps = (note.getPosX() < maxX && note.getPosX() + note.getWidth() > minX &&
                        note.getPosY() < maxY && note.getPosY() + note.getHeight() > minY);
                if (overlaps) {
                    screen.selectNote(note.getId(), true);
                }
            }
        }

        public void renderMarquee(GuiGraphics graphics, ClientGuiScreen screen) {
            if (!isBoxSelecting) return;
            int minX = (int) Math.floor(Math.min(boxSelectStartX, boxSelectCurX));
            int maxX = (int) Math.ceil(Math.max(boxSelectStartX, boxSelectCurX));
            int minY = (int) Math.floor(Math.min(boxSelectStartY, boxSelectCurY));
            int maxY = (int) Math.ceil(Math.max(boxSelectStartY, boxSelectCurY));

            renderIntersectedEntitiesHighlight(graphics, screen, minX, minY, maxX, maxY);
            renderMarqueeBox(graphics, minX, minY, maxX, maxY);
        }

        private void renderMarqueeBox(GuiGraphics graphics, int minX, int minY, int maxX, int maxY) {
            graphics.fill(minX, minY, maxX, maxY, 0x3338BDF8);
            graphics.renderOutline(minX, minY, maxX - minX, maxY - minY, 0xFF38BDF8);
        }

        private void renderIntersectedEntitiesHighlight(GuiGraphics graphics, ClientGuiScreen screen, int minX, int minY, int maxX, int maxY) {
            if (screen == null) return;
            for (ClientGuiNode w : screen.getNodeWidgets()) {
                ApiModelNode n = w.getNode();
                if (screen.getGraph() != null && screen.getGraph().isNodeInFoldedOrEmbeddedFrame(n.getId())) {
                    continue;
                }
                double nx = n.getPosX();
                double ny = n.getPosY();
                int nw = w.getWidth();
                int nh = w.getHeight();
                if (nx < maxX && nx + nw > minX && ny < maxY && ny + nh > minY) {
                    renderNodeHighlight(graphics, (int) nx, (int) ny, nw, nh);
                }
            }
        }

        private void renderNodeHighlight(GuiGraphics graphics, int x, int y, int w, int h) {
            graphics.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0x2E38BDF8);
            graphics.renderOutline(x - 2, y - 2, w + 4, h + 4, 0xFF38BDF8);
        }

        private boolean selectOverlappingPorts(ClientGuiScreen screen, ApiModelNode n, ClientGuiNode w, double minX, double minY, double maxX, double maxY) {
            boolean inputMatched = selectPorts(screen, n, w, true, n.getVisibleInputIndices(), minX, minY, maxX, maxY);
            boolean outputMatched = selectPorts(screen, n, w, false, n.getVisibleOutputIndices(), minX, minY, maxX, maxY);
            return inputMatched || outputMatched;
        }

        private boolean selectPorts(ClientGuiScreen screen, ApiModelNode n, ClientGuiNode w, boolean isInput, List<Integer> indices, double minX, double minY, double maxX, double maxY) {
            boolean matched = false;
            for (int idx : indices) {
                if (w.isPortOverlapping(isInput, idx, minX, minY, maxX, maxY)) {
                    screen.selectPort(n.getId(), isInput, idx, true);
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

        public static boolean handleMouseClick(
                ClientGuiScreen screen,
                ApiModelGraph graph,
                ApiModelBox frame,
                double canvasMouseX,
                double canvasMouseY,
                int button
        ) {
            if (screen == null || graph == null || frame == null || button != 0) return false;

            int fx = (int) frame.getPosX();
            int fy = (int) frame.getPosY();
            int fw = (int) frame.getWidth();
            int fh = (int) frame.getHeight();

            int sumY = fy + (int) ApiModelBox.HEADER_HEIGHT;
            if (canvasMouseY >= sumY && canvasMouseY <= sumY + 20) {
                if (handleSummaryBarClick(screen, graph, frame, canvasMouseX, sumY, fx)) {
                    return true;
                }
            }

            if (handleSubCardsClick(screen, graph, frame, canvasMouseX, canvasMouseY)) {
                return true;
            }

            int addBtnY = fy + fh - 28;
            if (canvasMouseY >= addBtnY && canvasMouseY <= addBtnY + 22 && canvasMouseX >= fx + 6 && canvasMouseX <= fx + fw - 6) {
                openInlineRecipeSearch(screen, frame);
                return true;
            }

            return false;
        }

        private static boolean handleSubCardsClick(ClientGuiScreen screen, ApiModelGraph graph, ApiModelBox frame, double mouseX, double mouseY) {
            for (ApiModelNode subNode : frame.getSubNodes(graph)) {
                if (subNode == null || subNode.isReroute()) continue;
                if (handleSingleSubCardClick(screen, graph, frame, subNode, mouseX, mouseY)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean handleSingleSubCardClick(ClientGuiScreen screen, ApiModelGraph graph, ApiModelBox frame, ApiModelNode subNode, double mouseX, double mouseY) {
            ClientGuiLayout.SubCardBounds bounds = ClientGuiLayout.SubCard.compute(frame, subNode);
            if (!bounds.headerBounds().contains(mouseX, mouseY)) {
                return false;
            }

            if (bounds.deleteBtnBounds().contains(mouseX, mouseY)) {
                deleteSubCard(screen, graph, frame, subNode);
                return true;
            }

            if (bounds.plusBtnBounds().contains(mouseX, mouseY)) {
                adjustSubNodeCount(screen, subNode, 0.1);
                return true;
            }

            if (bounds.minusBtnBounds().contains(mouseX, mouseY)) {
                adjustSubNodeCount(screen, subNode, -0.1);
                return true;
            }

            return false;
        }

        private static boolean handleSummaryBarClick(
                ClientGuiScreen screen,
                ApiModelGraph graph,
                ApiModelBox frame,
                double canvasMouseX,
                int sumY,
                int fx
        ) {
            int countMinusX = fx + 40;
            int countPlusX = countMinusX + 16 + Math.max(30, Minecraft.getInstance().font.width(String.format(java.util.Locale.ROOT, "%.2f", frame.getTargetPoolCapacity())) + 6) + 2;
            int div2X = countPlusX + 16;
            int mul2X = countPlusX + 34;

            double oldCap = frame.getTargetPoolCapacity();

            if (canvasMouseX >= countMinusX && canvasMouseX <= countMinusX + 14) {
                double newCap = Math.max(0.1, Math.round((oldCap - 1.0) * 100.0) / 100.0);
                scaleEmbeddedFrame(screen, graph, frame, oldCap, newCap);
                return true;
            }

            if (canvasMouseX >= countPlusX && canvasMouseX <= countPlusX + 14) {
                double newCap = Math.round((oldCap + 1.0) * 100.0) / 100.0;
                scaleEmbeddedFrame(screen, graph, frame, oldCap, newCap);
                return true;
            }

            if (canvasMouseX >= div2X && canvasMouseX <= div2X + 16) {
                double newCap = Math.max(0.1, Math.round((oldCap * 0.5) * 100.0) / 100.0);
                scaleEmbeddedFrame(screen, graph, frame, oldCap, newCap);
                return true;
            }

            if (canvasMouseX >= mul2X && canvasMouseX <= mul2X + 16) {
                double newCap = Math.round((oldCap * 2.0) * 100.0) / 100.0;
                scaleEmbeddedFrame(screen, graph, frame, oldCap, newCap);
                return true;
            }

            double duty = frame.computeTotalMachineDuty(graph);
            int req = frame.computeRequiredMachines(graph);
            String dutyStr = String.format(java.util.Locale.ROOT, "%.1f%% (%dx)", duty * 100.0, req);
            int dutyX = countPlusX + 54;
            int syncBtnX = dutyX + Minecraft.getInstance().font.width(dutyStr) + 6;
            int syncBtnW = 16;

            if (canvasMouseX >= syncBtnX && canvasMouseX <= syncBtnX + syncBtnW) {
                if (screen.getFrameInteractionHandler() != null) {
                    return screen.getFrameInteractionHandler().syncSharedPoolDemand(frame, screen);
                }
                return true;
            }

            return false;
        }

        private static void adjustSubNodeCount(ClientGuiScreen screen, ApiModelNode node, double delta) {
            double oldCount = node.getMachineCount();
            double newCount = Math.max(0.01, Math.round((oldCount + delta) * 100.0) / 100.0);
            node.setMachineCount(newCount);
            screen.recordCommand(ApiHistoryCommands.ModifyProperty.machineCount(node.getId(), oldCount, newCount));
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
        }

        private static void deleteSubCard(ClientGuiScreen screen, ApiModelGraph graph, ApiModelBox frame, ApiModelNode subNode) {
            List<ApiModelGraph.ConnectionEdge> connectedEdges = new ArrayList<>();
            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.fromNodeId().equals(subNode.getId()) || edge.toNodeId().equals(subNode.getId())) {
                    connectedEdges.add(edge);
                }
            }
            frame.removeRecipe(subNode.getId(), graph);
            screen.recordCommand(new ApiHistoryCommands.RemoveRecipeFromSharedFrame(
                    frame.getId(), subNode, connectedEdges, "Remove sub-recipe " + subNode.getName()
            ));
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 0.9F));
        }

        public static void openInlineRecipeSearch(ClientGuiScreen screen, ApiModelBox frame) {
            if (screen == null || frame == null) return;
            screen.openRecipeSearchForSharedFrame(frame);
        }

        private static void scaleEmbeddedFrame(ClientGuiScreen screen, ApiModelGraph graph, ApiModelBox frame, double oldCap, double newCap) {
            frame.setTargetPoolCapacity(newCap);
            double factor = oldCap > 0.0001 ? (newCap / oldCap) : 1.0;

            List<ApiModelNode> enclosed = frame.getEnclosedNodes(graph);
            Map<String, Double> oldCounts = new HashMap<>();
            for (ApiModelNode n : enclosed) {
                oldCounts.put(n.getId(), n.getMachineCount());
            }
            if (!enclosed.isEmpty() && factor > 0.0) {
                frame.scaleEnclosedNodes(graph, factor);
            }
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            subCmds.add(new ApiHistoryCommands.ModifyFrame(
                    frame.getId(),
                    frame.getTitle(), frame.getTitle(),
                    frame.getColor(), frame.getColor(),
                    frame.isSharedMachineFrame(), frame.isSharedMachineFrame(),
                    oldCap, newCap
            ));
            for (ApiModelNode n : enclosed) {
                double oldC = oldCounts.getOrDefault(n.getId(), 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) {
                    subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), oldC, newC));
                }
            }
            screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Scale Embedded Pool: " + frame.getTitle()));
            screen.markSummaryDirty();
            screen.rebuildWidgets();
            if (screen.getWireRenderer() != null) {
                screen.getWireRenderer().markDirty();
            }
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
        }
    }
}
