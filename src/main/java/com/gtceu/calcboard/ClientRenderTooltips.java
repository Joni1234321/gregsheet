package com.gtceu.calcboard;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector2i;
import org.joml.Vector2ic;
import org.lwjgl.opengl.GL11;

public final class ClientRenderTooltips {
    private ClientRenderTooltips() {}

    private static final String RULE = "§8§m------------------------";

    private static Component line(String text) {
        return Component.literal(text);
    }

    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    /** "inactive" plus one line per reason, when the machine cannot run. */
    private static void addInactiveLines(List<Component> lines, CoreModelNode n, CoreModelGraph graph) {
        if (n.isOperational(graph)) return;
        lines.add(line("§c⚠ " + tr("gui.gtcalcboard.node_warning.inactive")));
        for (Component w : n.getOperationalWarnings(graph)) {
            lines.add(Component.literal("§c❌ ").append(w));
        }
    }

    private static void show(GuiGraphics graphics, Font font, ClientGuiScreen screen, List<Component> lines, int mouseX, int mouseY) {
        Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screen.width, screen.height);
    }

    private static boolean show(GuiGraphics graphics, Font font, ClientGuiScreen screen, Component text, int mouseX, int mouseY) {
        Board.renderTooltip(graphics, font, text, mouseX, mouseY, screen.width, screen.height);
        return true;
    }

    public static final class Board {

        /** Keeps tooltips inside the (possibly scaled) board area. */
        private record VirtualTooltipPositioner(int screenWidth, int screenHeight) implements ClientTooltipPositioner {
            @Override
            public Vector2ic positionTooltip(int ignoredW, int ignoredH, int mouseX, int mouseY, int tooltipWidth, int tooltipHeight) {
                Vector2i pos = new Vector2i(mouseX + 12, mouseY - 12);
                if (pos.x + tooltipWidth > screenWidth) {
                    pos.x = Math.max(pos.x - 24 - tooltipWidth, 4);
                }
                int totalH = tooltipHeight + 3;
                if (pos.y + totalH > screenHeight) {
                    pos.y = screenHeight - totalH;
                }
                if (pos.y < 4) {
                    pos.y = 4;
                }
                return pos;
            }
        }

        private Board() {}

        public static void renderComponentTooltip(GuiGraphics graphics, Font font, List<Component> lines, int mouseX, int mouseY, int screenWidth, int screenHeight) {
            if (lines == null || lines.isEmpty() || font == null || graphics == null) return;
            // Text with line breaks becomes several lines.
            List<FormattedCharSequence> formatted = new ArrayList<>(lines.size());
            for (Component comp : lines) {
                if (comp == null) continue;
                String text = comp.getString();
                if (text.contains("\n") || text.contains("\r")) {
                    for (String part : text.replace("\r\n", "\n").replace('\r', '\n').split("\n")) {
                        formatted.add(Component.literal(part).getVisualOrderText());
                    }
                } else {
                    formatted.add(comp.getVisualOrderText());
                }
            }

            graphics.flush();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest();
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, 1000.0f);
            try {
                graphics.renderTooltip(font, formatted, new VirtualTooltipPositioner(screenWidth, screenHeight), mouseX, mouseY);
            } finally {
                graphics.pose().popPose();
                RenderSystem.enableDepthTest();
            }
        }

        public static void renderComponentTooltip(GuiGraphics graphics, Font font, List<Component> lines, int mouseX, int mouseY) {
            int sw = 800;
            int sh = 600;
            var transform = ClientGuiScreen.getCurrentTransform();
            if (transform != null && transform.isScaled()) {
                sw = transform.getVirtualWidth();
                sh = transform.getVirtualHeight();
            } else if (graphics != null) {
                sw = graphics.guiWidth();
                sh = graphics.guiHeight();
            }
            renderComponentTooltip(graphics, font, lines, mouseX, mouseY, sw, sh);
        }

        public static void renderTooltip(GuiGraphics graphics, Font font, Component component, int mouseX, int mouseY, int screenWidth, int screenHeight) {
            if (component == null) return;
            renderComponentTooltip(graphics, font, List.of(component), mouseX, mouseY, screenWidth, screenHeight);
        }

        public static void renderTooltip(GuiGraphics graphics, Font font, Component component, int mouseX, int mouseY) {
            if (component == null) return;
            renderComponentTooltip(graphics, font, List.of(component), mouseX, mouseY);
        }

        /** The board's tooltip for whatever is under the mouse: a card part, the drag hint, a box, note, or wire. */
        public static void renderTooltips(ClientGuiScreen screen, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);
            CoreModelGraph graph = screen.getGraph();
            List<ClientGuiCard> nodeWidgets = screen.getNodeWidgets();

            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard widget = nodeWidgets.get(i);
                if (graph != null && graph.isNodeInFoldedOrEmbeddedFrame(widget.getNode().getId())) continue;
                if (widget.isPointInside(canvasMouseX, canvasMouseY)
                        && renderWidgetHoverAction(screen, graphics, font, widget, graph, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                    return;
                }
            }
            if (renderCanvasHandlerTooltips(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY)
                    || renderWireTooltip(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return;
            }
            if (screen.getSummaryOverlay() != null) {
                screen.getSummaryOverlay().renderTooltips(graphics, font, mouseX, mouseY);
            }
        }

        private static boolean renderWidgetHoverAction(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, CoreModelGraph graph, double cx, double cy, int mouseX, int mouseY) {
            return renderWidgetHeaderButtons(screen, graphics, font, widget, cx, cy, mouseX, mouseY)
                    || Reroute.renderRerouteTooltip(graphics, font, screen, widget, graph, mouseX, mouseY)
                    || NodePort.renderPortTooltip(graphics, font, screen, widget, widget.getHoveredInputPortIndex(cx, cy), true, mouseX, mouseY)
                    || NodePort.renderPortTooltip(graphics, font, screen, widget, widget.getHoveredOutputPortIndex(cx, cy), false, mouseX, mouseY)
                    || BoundaryPin.renderBoundaryPinTooltip(graphics, font, screen, widget, graph, mouseX, mouseY)
                    || renderMachineIconTooltip(screen, graphics, font, widget, cx, cy, mouseX, mouseY)
                    || NodeControls.renderCountBoxTooltip(graphics, font, screen, widget, cx, cy, mouseX, mouseY)
                    || NodeControls.renderCircuitBadgeTooltip(graphics, font, screen, widget, cx, cy, mouseX, mouseY)
                    || renderInactiveHeaderTooltip(screen, graphics, font, widget, graph, cx, cy, mouseX, mouseY);
        }

        private static boolean renderWidgetHeaderButtons(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            if (widget.isCloseButtonHovered(cx, cy)) {
                return show(graphics, font, screen, Component.literal("§c✕ ").append(Component.translatable("gui.gtcalcboard.tooltip.remove_node")), mouseX, mouseY);
            }
            if (widget.isTargetButtonHovered(cx, cy)) {
                return show(graphics, font, screen, Component.literal("§6⌖ ").append(Component.translatable("gui.gtcalcboard.tooltip.target_base")), mouseX, mouseY);
            }
            if (widget.isFlipButtonHovered(cx, cy)) {
                String flipKey = widget.getNode().isFlipped() ? "gui.gtcalcboard.flip_direction.right_to_left" : "gui.gtcalcboard.flip_direction.left_to_right";
                return show(graphics, font, screen, Component.literal("§b⇄ ").append(Component.translatable(flipKey)), mouseX, mouseY);
            }
            if (widget.isExpandButtonHovered(cx, cy)) {
                return show(graphics, font, screen, Component.literal("§d⤢ ").append(Component.translatable("gui.gtcalcboard.tooltip.expand_module")), mouseX, mouseY);
            }
            if (widget.isSwitchButtonHovered(cx, cy)) {
                return show(graphics, font, screen, Component.literal("§e⟲ ").append(Component.translatable("gui.gtcalcboard.switch_recipe.button")), mouseX, mouseY);
            }
            return false;
        }

        private static boolean renderInactiveHeaderTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, CoreModelGraph graph, double cx, double cy, int mouseX, int mouseY) {
            if (!widget.isHeaderHovered(cx, cy) || widget.getNode().isOperational(graph)) {
                return false;
            }
            List<Component> lines = new ArrayList<>();
            addInactiveLines(lines, widget.getNode(), graph);
            show(graphics, font, screen, lines, mouseX, mouseY);
            return true;
        }

        /** The machine in the middle of the card: its name, power, notes, and how to switch it. */
        private static boolean renderMachineIconTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            if (!widget.isMachineIconHovered(cx, cy)) {
                return false;
            }
            CoreModelNode n = widget.getNode();
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(n);
            List<Component> lines = new ArrayList<>();
            lines.add(line((n.isMultiblock() ? "§e▦ " : "§b⚡ ") + n.getMachineDisplayName()));
            addInactiveLines(lines, n, screen.getGraph());
            lines.addAll(adapter.buildEnergyTooltip(n));
            for (CoreModelProps.Badge badge : CoreModelProps.Badges.getBadgesForNode(n, screen.getGraph())) {
                lines.add(line("§7• §f" + badge.text()));
            }
            lines.add(line("§7[Double-click]: §f" + tr("gui.gtcalcboard.tooltip.switch_machine_hint")));
            if (CoreStorage.getInstance().isShowDebugInfo()) {
                NodeControls.addDebugLines(lines, n, adapter, true);
            }
            show(graphics, font, screen, lines, mouseX, mouseY);
            return true;
        }

        private static boolean renderCanvasHandlerTooltips(ClientGuiScreen screen, GuiGraphics graphics, Font font, double cx, double cy, int mouseX, int mouseY) {
            ClientGuiInput canvasHandler = screen.getCanvasHandler();
            if (canvasHandler == null) return false;

            if (canvasHandler.getWireStartNode() != null) {
                if (!renderSharedFrameWireDragTooltip(screen, graphics, font, cx, cy, mouseX, mouseY)) {
                    String hintKey = Screen.hasShiftDown() ? "gui.gtcalcboard.tooltip.wire_mode_shift" : "gui.gtcalcboard.tooltip.wire_mode_normal";
                    show(graphics, font, screen, Component.translatable(hintKey), mouseX, mouseY);
                }
                return true;
            }

            if (mouseY >= screen.getHeaderBottomY()) {
                if (canvasHandler.hasQuickAddMarker() && QuickAdd.renderQuickAddMarkerTooltips(graphics, font, screen, canvasHandler,
                        canvasHandler.getQuickAddMarkerCanvasX(), canvasHandler.getQuickAddMarkerCanvasY(), cx, cy, mouseX, mouseY)) {
                    return true;
                }
                ClientRenderBox.renderFrameTooltips(graphics, font, screen.getGraph(), cx, cy, mouseX, mouseY);
                ClientRender.Notes.renderNoteTooltips(graphics, font, screen.getGraph(), cx, cy, mouseX, mouseY);
            }
            return false;
        }

        /** While dragging a wire over a shared machine box (but not over a panel slot): dropping adds a recipe. */
        private static boolean renderSharedFrameWireDragTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, double cx, double cy, int mouseX, int mouseY) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            for (int i = graph.getFrames().size() - 1; i >= 0; i--) {
                CoreModelBox f = graph.getFrames().get(i);
                if (f == null || !f.isSharedMachineFrame() || !f.isPointInside(cx, cy)) continue;
                if (f.getViewMode() == CoreModelTypes.PoolView.EMBEDDED_PANEL && ClientRenderPanel.findHoveredEmbeddedPort(graph, cx, cy) != null) {
                    return false;
                }
                Component baseText = Component.literal("§a+ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_add_recipe"));
                if (Screen.hasShiftDown()) {
                    show(graphics, font, screen, List.of(baseText, Component.translatable("gui.gtcalcboard.tooltip.wire_mode_shift")), mouseX, mouseY);
                } else {
                    show(graphics, font, screen, baseText, mouseX, mouseY);
                }
                return true;
            }
            return false;
        }

        private static boolean renderWireTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, double cx, double cy, int mouseX, int mouseY) {
            if (mouseY < screen.getHeaderBottomY()) return false;
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return false;
            CoreModelGraph.ConnectionEdge edge = screen.findHoveredWire(cx, cy, 8.0);
            if (edge == null) return false;

            CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            CoreModelNode toNode = graph.findNodeById(edge.toNodeId());
            if (fromNode == null || toNode == null) return false;

            List<Component> lines = new ArrayList<>();
            lines.add(line("§b⚡ " + fromNode.getMachineDisplayName() + " §7→ §f" + toNode.getMachineDisplayName()));

            // The junction's ingredient, else the wire's output slot, else its input slot.
            CoreModelRecipe.Stack stack;
            if (fromNode.isReroute() && fromNode.getRerouteIngredient() != null) {
                stack = fromNode.getRerouteIngredient();
            } else if (edge.outputIndex() >= 0 && edge.outputIndex() < fromNode.getOutputs().size()) {
                stack = fromNode.getOutputs().get(edge.outputIndex());
            } else if (edge.inputIndex() >= 0 && edge.inputIndex() < toNode.getInputs().size()) {
                stack = toNode.getInputs().get(edge.inputIndex());
            } else {
                stack = null;
            }
            if (stack != null) {
                lines.add(line("§f" + stack.getDisplayName()));
            }

            double allocatedFlow = CoreSolverEdges.getEdgeAllocatedFlow(graph, edge, null);
            String flowStr = ClientGuiFormat.formatRate(allocatedFlow, stack);
            double demand = !toNode.isVoidSink() ? CoreSolverEdges.getConnectedConsumerDemand(graph, toNode, edge.inputIndex()) : 0.0;
            String flowLabel = "§7" + tr("gui.gtcalcboard.tooltip.allocated_flow") + ": ";
            if (demand > 0.0001) {
                double pct = Math.min(100.0, (allocatedFlow / demand) * 100.0);
                String pctColor = (allocatedFlow >= demand - 0.0001) ? "§a" : "§e";
                lines.add(line(flowLabel + pctColor + flowStr + " §8/ §7" + ClientGuiFormat.formatRate(demand, stack)
                        + " §8(" + pctColor + String.format(Locale.ROOT, "%.1f%%", pct) + "§8)"));
            } else {
                lines.add(line(flowLabel + "§a" + flowStr));
            }

            lines.add(edge.priority() > 0
                    ? line("§6★ " + tr("gui.gtcalcboard.tooltip.wire_priority", edge.priority()))
                    : line("§7" + tr("gui.gtcalcboard.tooltip.wire_priority_default")));

            if ((fromNode.isReroute() && fromNode.getJunctionSplitMode() == CoreModelTypes.SplitMode.WEIGHTED) || Math.abs(edge.weight() - 1.0) > 0.0001) {
                lines.add(line("§b⚖ " + tr("gui.gtcalcboard.tooltip.wire_weight", formatWeight(edge.weight()))));
            }
            if (edge.hasFixedLimit()) {
                lines.add(line("§e⌖ " + tr("gui.gtcalcboard.junction.fixed_limit") + ": §f" + ClientGuiFormat.formatRate(edge.fixedFlowLimit(), stack)));
            }
            lines.add(line("§8" + tr("gui.gtcalcboard.tooltip.wire_scroll_priority_hint")));
            show(graphics, font, screen, lines, mouseX, mouseY);
            return true;
        }

        private static String formatWeight(double weight) {
            if (!Double.isFinite(weight) || weight < 0.0) return "1";
            if (weight == Math.floor(weight)) {
                return String.valueOf((long) weight);
            }
            return String.format(Locale.ROOT, "%.2f", weight).replaceAll("\\.?0+$", "");
        }

        /** Short rate, with the exact rate added while Shift is held; hidden[0] notes that an exact value exists. */
        private static String formatPortRate(double rate, CoreModelRecipe.Stack stack, boolean showExact, boolean[] hidden) {
            String compact = ClientGuiFormat.formatRate(rate, stack);
            String exact = ClientGuiFormat.formatExactRate(rate, stack);
            if (compact.equals(exact)) return compact;
            if (!showExact) {
                hidden[0] = true;
                return compact;
            }
            return compact + " §8(" + exact + ")";
        }
    }

    public static final class BoundaryPin {

        private BoundaryPin() {}

        static boolean renderBoundaryPinTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, CoreModelGraph graph, int mouseX, int mouseY) {
            if (!(widget.getNode() instanceof CoreModelPorts.BoundaryPin pin)) {
                return false;
            }

            boolean isInput = pin.getDirection() == CoreModelPorts.BoundaryPin.PinDirection.INPUT;
            CoreModelRecipe.Stack bound = pin.getBoundIngredient();
            if (bound == null) {
                List<CoreModelRecipe.Stack> stacks = isInput ? pin.getOutputs() : pin.getInputs();
                bound = !stacks.isEmpty() ? stacks.get(0) : null;
            }

            List<Component> lines = new ArrayList<>();
            String pinTitle = pin.getPinLabel().isEmpty() ? pin.getName() : pin.getPinLabel();
            lines.add(line((isInput ? "§b[» IN]" : "§6[« OUT]") + " §f" + pinTitle + " §7("
                    + tr(isInput ? "gui.gtcalcboard.boundary_pin.input" : "gui.gtcalcboard.boundary_pin.output") + ")"));

            if (bound != null) {
                lines.add(line((bound.isFluid() ? "§9◆ " : "§e■ ") + "§f" + bound.getDisplayName()));
                String rateStr = ClientGuiFormat.formatRate(bound.getAmount(), bound);
                lines.add(line(isInput
                        ? "§7" + tr("gui.gtcalcboard.tooltip.supply") + ": §a+" + rateStr
                        : "§7" + tr("gui.gtcalcboard.tooltip.demand") + ": §c-" + rateStr));

                if (graph != null) {
                    CoreSolver.PortFlowStats stats = isInput ? graph.getOutputPortStats(pin, 0) : graph.getInputPortStats(pin, 0);
                    if (stats == null || !stats.isConnected()) {
                        lines.add(line("§8" + tr(isInput ? "gui.gtcalcboard.tooltip.unconnected_final" : "gui.gtcalcboard.tooltip.unconnected_raw")));
                    } else {
                        String percentCol = stats.isBalanced() ? "§a" : "§e";
                        String statusBadge = stats.isBalanced() ? "§7(§a✔ 100%§7)" : "§7(" + percentCol + String.format(Locale.ROOT, "%.1f%%", stats.getPercent()) + "§7)";
                        lines.add(line("§7" + tr(isInput ? "gui.gtcalcboard.tooltip.demand" : "gui.gtcalcboard.tooltip.supply") + ": "
                                + percentCol + ClientGuiFormat.formatRate(stats.connectedRate(), bound) + " " + statusBadge));
                        lines.add(line("§8" + tr(isInput ? "gui.gtcalcboard.tooltip.connected_consumers" : "gui.gtcalcboard.tooltip.connected_producers",
                                String.valueOf(stats.connectionCount()))));
                    }
                }
            }

            lines.add(line(RULE));
            lines.add(line("§7[Double-Click]: §f" + tr("gui.gtcalcboard.boundary_pin.rename_hint")));
            lines.add(line("§7[Drag Port]: §f" + tr("gui.gtcalcboard.tooltip.drag_connect")));
            lines.add(line("§c[✕]: §7" + tr("gui.gtcalcboard.tooltip.remove_node")));

            if (CoreStorage.getInstance().isShowDebugInfo()) {
                lines.add(line(RULE));
                lines.add(line("§7[Debug] §8Pin ID: §7" + pin.getId()));
                lines.add(line("§7[Debug] §8Direction: §e" + pin.getDirection()));
                if (bound != null && bound.getId() != null) {
                    lines.add(line("§7[Debug] §8Bound ID: §b" + bound.getId()));
                }
            }
            show(graphics, font, screen, lines, mouseX, mouseY);
            return true;
        }
    }

    public static final class NodeControls {

        private NodeControls() {}

        static boolean renderCircuitBadgeTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            var circuitBounds = widget.getLayoutBounds().getCircuitIconBounds();
            if (circuitBounds.isEmpty() || !circuitBounds.contains(cx, cy)) return false;
            int circuit = widget.getNode().getCircuitNumber();
            if (circuit < 0) return false;
            show(graphics, font, screen, List.of(
                    Component.translatable("gui.gtcalcboard.circuit_required", circuit),
                    Component.translatable("gui.gtcalcboard.circuit_required_desc", circuit)), mouseX, mouseY);
            return true;
        }

        static void addDebugLines(List<Component> lines, CoreModelNode n, CoreMods.Adapter adapter, boolean withCategory) {
            lines.add(line(RULE));
            lines.add(line("§7[Debug] §8Node ID: §7" + n.getId()));
            if (withCategory && n.getRecipeCategoryId() != null) {
                lines.add(line("§7[Debug] §8Category: §e" + n.getRecipeCategoryId()));
            }
            lines.add(line("§7[Debug] §8Adapter: §a" + adapter.getClass().getSimpleName() + " (Priority " + adapter.getPriority() + ")"));
            if (n.getMachineIcon() != null) {
                lines.add(line("§7[Debug] §8Machine Icon: §6" + n.getMachineIcon()));
            }
        }

        static boolean renderCountBoxTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            if (!widget.getLayoutBounds().getCountBoxBounds().contains(cx, cy)) {
                return false;
            }
            show(graphics, font, screen, List.of(
                    line("§6▦ " + tr("gui.gtcalcboard.count")),
                    line(String.format(Locale.ROOT, "§7Exact Count: §f%,.4f", widget.getNode().getMachineCount()))), mouseX, mouseY);
            return true;
        }

    }

    public static final class NodePort {

        private NodePort() {}

        /** Tooltip for a recipe card slot: amounts, how well it is fed or used, chance, and the controls. */
        static boolean renderPortTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, int idx, boolean isInput, int mouseX, int mouseY) {
            CoreModelNode node = widget.getNode();
            List<CoreModelRecipe.Stack> stacks = isInput ? node.getInputs() : node.getOutputs();
            if (idx < 0 || idx >= stacks.size()) {
                return false;
            }

            CoreModelRecipe.Stack stack = stacks.get(idx);
            CoreModelGraph graph = screen.getGraph();
            boolean isBatch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            CoreSolver.PortFlowStats stats;
            if (graph == null) {
                stats = new CoreSolver.PortFlowStats(0, 0, 0, false);
            } else if (isInput) {
                stats = isBatch ? graph.getBatchInputPortStats(node, idx) : graph.getInputPortStats(node, idx);
            } else {
                stats = isBatch ? graph.getBatchOutputPortStats(node, idx) : graph.getOutputPortStats(node, idx);
            }
            boolean showExact = Screen.hasShiftDown();
            boolean[] hiddenRef = {false};

            List<Component> lines = new ArrayList<>();
            boolean auxiliary = isInput ? node.isAuxiliaryInputPort(idx) : node.isAuxiliaryOutputPort(idx);
            if (auxiliary) {
                CoreModelPorts.Projected proj = isInput ? node.getProjectedInput(idx) : node.getProjectedOutput(idx);
                String addonText = (proj != null && proj.sourceAddonId() != null && !proj.sourceAddonId().isEmpty()) ? " - " + proj.sourceAddonId() : "";
                lines.add(line("§6[⚙ " + tr(isInput ? "gui.gtcalcboard.port.auxiliary_input" : "gui.gtcalcboard.port.auxiliary_output") + addonText + "] §f" + stack.getDisplayName()));
            } else if (isInput) {
                lines.add(line("§b[« " + tr("gui.gtcalcboard.input") + "] §f" + stack.getDisplayName()));
            } else {
                lines.add(line("§a[» " + tr("gui.gtcalcboard.output") + "] §f" + stack.getDisplayName()));
            }
            if (!isInput && node.isOutputPortVoided(idx)) {
                lines.add(line("§d[∅] §d" + tr("gui.gtcalcboard.tooltip.voided_port")));
            }

            String rateDisplay = Board.formatPortRate(stats.requiredOrProducedRate(), stack, showExact, hiddenRef);
            lines.add(line("§7" + tr(isInput ? "gui.gtcalcboard.tooltip.demand" : "gui.gtcalcboard.tooltip.production") + ": §f" + rateDisplay));

            if (isInput) {
                appendInputPortStats(lines, stats, stack, showExact, hiddenRef, graph, node, idx);
            } else {
                appendOutputPortStats(lines, stats, stack, showExact, hiddenRef);
            }
            appendChanceInfo(lines, node, stack, idx, isInput);
            if (isInput && stack.hasAlternatives()) {
                int curIdx = stack.getAlternatives().indexOf(stack.getId()) + 1;
                lines.add(line("§6[⟲ " + tr("gui.gtcalcboard.tooltip.scroll_cycle") + "]: §e"
                        + tr("gui.gtcalcboard.tooltip.tag_alts", String.valueOf(curIdx), String.valueOf(stack.getAlternatives().size()))));
            }

            if (CoreStorage.getInstance().isShowDebugInfo()) {
                lines.add(line(RULE));
                lines.add(line("§7[Debug] §8Port: §f" + (isInput ? "Input #" : "Output #") + idx));
                if (stack.getId() != null) {
                    lines.add(line("§7[Debug] §8ID: §7" + stack.getId()));
                }
            }

            if (hiddenRef[0]) {
                lines.add(line("§7[Shift]: §8" + tr("gui.gtcalcboard.tooltip.shift_exact")));
            }
            lines.add(line("§7[Drag]: §f" + tr("gui.gtcalcboard.tooltip.drag_connect")));
            lines.add(line("§e[Shift+Drag]: §a⚡ " + tr("gui.gtcalcboard.tooltip.shift_auto_ratio")));
            if (!isInput) {
                lines.add(line("§e[Ctrl+Click]: §b🎯 " + tr("gui.gtcalcboard.tooltip.port_target_rate")));
            }
            lines.add(line("§c[Right-Click]: §7" + tr("gui.gtcalcboard.tooltip.right_click_hide")));
            if (!isInput) {
                lines.add(line("§d[Ctrl/Alt+Right-Click]: §f" + tr("gui.gtcalcboard.tooltip.alt_right_click_void")));
            }
            lines.add(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.tooltip.recipes_uses")));
            show(graphics, font, screen, lines, mouseX, mouseY);
            return true;
        }

        /** Chance line, shown only for chanced slots; per-tier boosts show the base and boosted chance. */
        private static void appendChanceInfo(List<Component> lines, CoreModelNode node, CoreModelRecipe.Stack stack, int idx, boolean isInput) {
            double effChance = isInput ? node.getEffectiveInputChance(idx) : node.getEffectiveOutputChance(idx);
            boolean boosted = Math.abs(stack.getTierChanceBoost()) > 0.00001;
            if (effChance >= 1.0 && stack.getChance() >= 1.0 && !boosted) {
                return;
            }

            String chanceLabel = tr("gui.gtcalcboard.chance").replace("%s%%", "").replace(":", "").trim();
            if (effChance <= 0.0) {
                String reason = "";
                if (!isInput && node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                    reason = " (Steam Mode: No Byproducts)";
                } else if (!isInput && CompatGregtechPower.isMaceratorNode(node)) {
                    var reqTier = (node.getRecipeTier() != null && node.getRecipeTier().ordinal() > CoreModelTypes.Voltage.HV.ordinal())
                            ? node.getRecipeTier()
                            : CoreModelTypes.Voltage.HV;
                    reason = " (Requires " + reqTier.getName() + "+)";
                }
                lines.add(line("§c⚠ " + chanceLabel + ": 0%" + reason));
                return;
            }

            if (boosted) {
                if (node.getTierDelta() > 0 && Math.abs(effChance - stack.getChance()) > 0.0001) {
                    lines.add(line(String.format(Locale.ROOT, "§e%s: %.1f%% §7(%+.1f%%/Tier §a→ %.1f%%§7)",
                            chanceLabel, stack.getChance() * 100.0, stack.getTierChanceBoost() * 100.0, effChance * 100.0)));
                } else {
                    lines.add(line(String.format(Locale.ROOT, "§e%s: %.1f%% §7(%+.1f%%/Tier)",
                            chanceLabel, stack.getChance() * 100.0, stack.getTierChanceBoost() * 100.0)));
                }
                return;
            }
            lines.add(Component.literal("§e").append(Component.translatable("gui.gtcalcboard.chance", String.format(Locale.ROOT, "%.1f", effChance * 100.0))));
        }

        /** "label: amount (xx.x% stat)" with the percent coloured. */
        private static Component rateLine(String labelKey, String percentCol, String display, String statCol, double percent, String statKey) {
            return line("§7" + tr(labelKey) + ": " + percentCol + display
                    + String.format(Locale.ROOT, " §7(" + statCol + "%.1f%% %s§7)", percent, tr(statKey)));
        }

        private static void appendInputPortStats(List<Component> lines, CoreSolver.PortFlowStats stats, CoreModelRecipe.Stack in, boolean showExact, boolean[] hiddenRef, CoreModelGraph graph, CoreModelNode node, int inIdx) {
            if (!stats.isConnected()) {
                lines.add(line("§8" + tr("gui.gtcalcboard.tooltip.unconnected_raw")));
                return;
            }

            CoreModelNode bufferNode = graph != null ? graph.findConnectedBufferNode(node, inIdx) : null;
            boolean isBuffered = bufferNode != null;
            String supDisplay = Board.formatPortRate(stats.connectedRate(), in, showExact, hiddenRef);
            String percentCol = stats.isBalanced() ? "§a"
                    : (stats.isSteadyStateRecirculating() ? "§b"
                    : (stats.isInputDeficit() ? (isBuffered ? "§e" : "§c")
                    : (stats.isUpstreamThrottled() ? "§3" : "§b")));
            String supplyKey = "gui.gtcalcboard.tooltip.supply";

            if (stats.isBalanced()) {
                lines.add(line("§7" + tr(supplyKey) + ": " + percentCol + supDisplay + " §7(§a✔ 100%§7)"));
            } else if (stats.isSteadyStateRecirculating()) {
                appendSteadyStateRecirculatingStats(lines, stats, in, showExact, hiddenRef, node);
            } else if (stats.isInputDeficit()) {
                if (stats.isUnfedDampedLoop()) {
                    lines.add(line("§6[" + tr("gui.gtcalcboard.tooltip.damped_loop_unfed_title") + "]"));
                    lines.add(line("§7" + tr("gui.gtcalcboard.tooltip.damped_loop_unfed_desc")));
                    lines.add(line(String.format(Locale.ROOT, "§7%s: §e%.1f%% §7(%s)",
                            tr("gui.gtcalcboard.tooltip.recirculation_ratio"), stats.recirculationRatio() * 100.0, tr("gui.gtcalcboard.tooltip.damped_loop_deficit_note"))));
                    lines.add(line("§e💡 " + tr("gui.gtcalcboard.tooltip.damped_loop_unfed_hint")));
                    lines.add(line("§8─────────────────────────"));
                }
                // Computed even when unused: it also notes whether Shift would show an exact value.
                String defDisplay = Board.formatPortRate(stats.requiredOrProducedRate() - stats.connectedRate(), in, showExact, hiddenRef);
                if (isBuffered) {
                    // A buffer junction feeds in bursts, so the machine runs part of the time.
                    lines.add(rateLine(supplyKey, percentCol, supDisplay, "§e", stats.getPercent(), "gui.gtcalcboard.tooltip.fulfilled"));
                    lines.add(line("§e⏳ " + tr("gui.gtcalcboard.tooltip.intermittent_duty_cycle", String.format(Locale.ROOT, "%.1f%%", stats.getPercent()))));
                    String chargeStr = String.format(Locale.ROOT, "%.2fs", bufferNode.getJunctionChargeDuration(graph));
                    String batchStr = ClientGuiFormat.formatCompactNumber(bufferNode.getJunctionBufferSize());
                    lines.add(line("§7   " + tr("gui.gtcalcboard.tooltip.buffer_charge_info", chargeStr, batchStr)));
                } else {
                    lines.add(rateLine(supplyKey, percentCol, supDisplay, "§c", stats.getPercent(), "gui.gtcalcboard.tooltip.fulfilled"));
                    lines.add(line("§c⚠ " + tr("gui.gtcalcboard.tooltip.deficit") + ": §c-" + defDisplay
                            + String.format(Locale.ROOT, " §7(-%.1f%%)", (1.0 - stats.getRatio()) * 100.0)));
                }
            } else if (stats.isUpstreamThrottled()) {
                double effRate = stats.effectiveRate();
                String effDisplay = Board.formatPortRate(effRate, in, showExact, hiddenRef);
                double surplus = Math.max(0.0, stats.connectedRate() - effRate);
                String surDisplay = Board.formatPortRate(surplus, in, showExact, hiddenRef);
                lines.add(rateLine(supplyKey, percentCol, supDisplay, "§b", stats.getPercent(), "gui.gtcalcboard.tooltip.fulfilled"));
                lines.add(line("§3↓ " + tr("gui.gtcalcboard.tooltip.upstream_throttled", effDisplay)));
                if (surplus > 0.0001) {
                    lines.add(line("§b+ " + tr("gui.gtcalcboard.tooltip.surplus") + ": §b+" + surDisplay));
                }
            } else {
                double surplus = Math.max(0.0, stats.connectedRate() - stats.requiredOrProducedRate());
                double surPercent = Math.max(0.0, (stats.getRatio() - 1.0) * 100.0);
                String surDisplay = Board.formatPortRate(surplus, in, showExact, hiddenRef);
                lines.add(rateLine(supplyKey, percentCol, supDisplay, "§b+", stats.getPercent(), "gui.gtcalcboard.tooltip.fulfilled"));
                lines.add(line("§b+ " + tr("gui.gtcalcboard.tooltip.surplus") + ": §b+" + surDisplay + String.format(Locale.ROOT, " §7(+%.1f%%)", surPercent)));
            }
            lines.add(line("§8" + tr("gui.gtcalcboard.tooltip.connected_producers", String.valueOf(stats.connectionCount()))));
        }

        /** A loop that feeds itself: outside feed, the part that goes round, and the count that matches it. */
        private static void appendSteadyStateRecirculatingStats(List<Component> lines, CoreSolver.PortFlowStats stats, CoreModelRecipe.Stack in, boolean showExact, boolean[] hiddenRef, CoreModelNode node) {
            String extDisplay = Board.formatPortRate(stats.externalSupplyRate(), in, showExact, hiddenRef);
            String loopDisplay = Board.formatPortRate(stats.loopSupplyRate(), in, showExact, hiddenRef);
            String totalDisplay = Board.formatPortRate(stats.connectedRate(), in, showExact, hiddenRef);
            String ratedDisplay = Board.formatPortRate(stats.requiredOrProducedRate(), in, showExact, hiddenRef);

            lines.add(line("§b[" + tr("gui.gtcalcboard.tooltip.steady_state_recirculating") + "]"));
            lines.add(line("§7" + tr("gui.gtcalcboard.tooltip.external_net_feed") + ": §f" + extDisplay));
            lines.add(line(String.format(Locale.ROOT, "§7%s: §f%s §7(%s %.1f%%)",
                    tr("gui.gtcalcboard.tooltip.internal_recirculation"), loopDisplay, tr("gui.gtcalcboard.tooltip.recirculation_ratio"), stats.recirculationRatio() * 100.0)));
            lines.add(line("§7" + tr("gui.gtcalcboard.tooltip.total_recirculation_throughput") + ": §a" + totalDisplay));
            lines.add(line(String.format(Locale.ROOT, "§7%s: §e%.1f%% §7(%s: %s)",
                    tr("gui.gtcalcboard.tooltip.machine_effective_duty"), node.getEfficiency() * 100.0, tr("gui.gtcalcboard.tooltip.rated_capacity"), ratedDisplay)));
            lines.add(line("§8─────────────────────────"));
            double targetCount = stats.requiredOrProducedRate() > 0.0001
                    ? Math.round(node.getMachineCount() * (stats.connectedRate() / stats.requiredOrProducedRate()) * 1000.0) / 1000.0
                    : 1.0;
            lines.add(Component.translatable("gui.gtcalcboard.tooltip.scale_to_steady_state", ClientGuiFormat.formatCompactNumber(targetCount)));
        }

        private static void appendOutputPortStats(List<Component> lines, CoreSolver.PortFlowStats stats, CoreModelRecipe.Stack out, boolean showExact, boolean[] hiddenRef) {
            if (!stats.isConnected()) {
                lines.add(line("§8" + tr("gui.gtcalcboard.tooltip.unconnected_final")));
                return;
            }

            String demDisplay = Board.formatPortRate(stats.connectedRate(), out, showExact, hiddenRef);
            String percentCol = stats.isBalanced() ? "§a" : (stats.isOutputSurplus() ? "§b" : "§c");
            String consumedKey = "gui.gtcalcboard.tooltip.consumed";

            if (stats.isBalanced()) {
                lines.add(line("§7" + tr(consumedKey) + ": " + percentCol + demDisplay + " §7(§a✔ 100%§7)"));
            } else if (stats.isOutputSurplus()) {
                String surDisplay = Board.formatPortRate(stats.requiredOrProducedRate() - stats.connectedRate(), out, showExact, hiddenRef);
                lines.add(rateLine(consumedKey, percentCol, demDisplay, "§b", stats.getPercent(), "gui.gtcalcboard.tooltip.consumed_stat"));
                lines.add(line("§b+ " + tr("gui.gtcalcboard.tooltip.surplus") + ": §b+" + surDisplay
                        + String.format(Locale.ROOT, " §7(+%.1f%%)", (1.0 - stats.getRatio()) * 100.0)));
            } else {
                String defDisplay = Board.formatPortRate(stats.connectedRate() - stats.requiredOrProducedRate(), out, showExact, hiddenRef);
                lines.add(rateLine(consumedKey, percentCol, demDisplay, "§c", stats.getPercent(), "gui.gtcalcboard.tooltip.demanded_stat"));
                lines.add(line("§c⚠ " + tr("gui.gtcalcboard.tooltip.deficit") + ": §c-" + defDisplay
                        + String.format(Locale.ROOT, " §7(-%.1f%%)", (stats.getRatio() - 1.0) * 100.0)));
            }
            lines.add(line("§8" + tr("gui.gtcalcboard.tooltip.connected_consumers", String.valueOf(stats.connectionCount()))));
        }
    }

    public static final class QuickAdd {

        private QuickAdd() {}

        /** The quick-add marker's buttons, and the extra flyout buttons when it came from a dragged wire. */
        static boolean renderQuickAddMarkerTooltips(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiInput canvasHandler,
                                                    double qx, double qy, double cx, double cy, int mouseX, int mouseY) {
            var markerHandler = canvasHandler.getQuickAddMarkerHandler();
            boolean inJunctionCol = cx >= qx - 21 && cx <= qx - 1;

            if (inJunctionCol && markerHandler.hasQuickAddWireContext()) {
                boolean inSub1 = cy >= qy - 34 && cy <= qy - 14;
                boolean inSub2 = cy >= qy - 58 && cy <= qy - 38;
                if (inSub1 || inSub2) {
                    renderFlyoutTooltip(graphics, font, screen, markerHandler, inSub1, inSub2, mouseX, mouseY);
                    return true;
                }
            }

            boolean inRow = cy >= qy - 10 && cy <= qy + 10;
            if (!inRow) return false;
            if (cx >= qx - 44 && cx <= qx - 24) {
                return show(graphics, font, screen, Component.literal("§a? ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_search")), mouseX, mouseY);
            } else if (inJunctionCol) {
                return show(graphics, font, screen, Component.literal("§b↔ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_junction")), mouseX, mouseY);
            } else if (cx >= qx + 2 && cx <= qx + 22) {
                return show(graphics, font, screen, Component.literal("§d▦ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_frame")), mouseX, mouseY);
            } else if (cx >= qx + 25 && cx <= qx + 45) {
                return show(graphics, font, screen, Component.literal("§e▪ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_note")), mouseX, mouseY);
            }
            return false;
        }

        /**
         * With a shortfall (input) or spare amount (output) there are two buttons: supply/drain below,
         * infinite/void above. Otherwise only infinite/void.
         */
        private static void renderFlyoutTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCanvas.QuickAdd markerHandler,
                                                boolean inSub1, boolean inSub2, int mouseX, int mouseY) {
            CoreModelNode srcNode = markerHandler.getQuickAddWireSourceNode();
            int portIdx = markerHandler.getQuickAddWirePortIdx();
            boolean isInput = markerHandler.isQuickAddWireInput();
            CoreModelGraph graph = screen.getGraph();
            CoreModelRecipe.Stack stack = markerHandler.getQuickAddWireStack();
            String stackName = stack != null ? stack.getDisplayName() : "Ingredient";
            boolean isFluid = stack != null && stack.isFluid();

            CoreSolver.PortFlowStats stats = (graph != null && srcNode != null)
                    ? (isInput ? graph.getInputPortStats(srcNode, portIdx) : graph.getOutputPortStats(srcNode, portIdx)) : null;
            double missing = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;
            boolean twoButtons = missing > 0.0001;

            Component tip = null;
            if (twoButtons && inSub1) {
                String rateStr = ClientGuiFormat.formatRate(missing, isFluid);
                tip = isInput
                        ? Component.literal("§a↑ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_supply", stackName, rateStr))
                        : Component.literal("§6↓ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_drain", stackName, rateStr));
            } else if (twoButtons ? inSub2 : inSub1) {
                tip = isInput
                        ? Component.literal("§b∞ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_infinite", stackName))
                        : Component.literal("§d✕ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_void_sink", stackName));
            }
            if (tip != null) {
                show(graphics, font, screen, tip, mouseX, mouseY);
            }
        }
    }

    public static final class Reroute {

        private Reroute() {}

        /** Junction tooltip: flows in and out, buffer, target amount and time, and cross-page links. */
        static boolean renderRerouteTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, CoreModelGraph graph, int mouseX, int mouseY) {
            CoreModelNode rNode = widget.getNode();
            if (!rNode.isReroute()) {
                return false;
            }

            List<Component> lines = new ArrayList<>();
            CoreModelRecipe.Stack rStack = !rNode.getInputs().isEmpty() ? rNode.getInputs().get(0) : null;
            if (rStack == null) {
                String name = rNode.hasCustomName() ? rNode.getName() : tr("gui.gtcalcboard.tooltip.reroute_junction");
                lines.add(line("§6↔ §f" + name));
                show(graphics, font, screen, lines, mouseX, mouseY);
                return true;
            }

            boolean hasIncoming = graph != null && graph.getConnections().stream().anyMatch(e -> e.toNodeId().equals(rNode.getId()) && e.inputIndex() == 0);
            double upstreamSupply = CoreSolverWorkspace.calculateJunctionProduction(rNode, graph);
            double downstreamDemand = graph != null ? CoreSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, rNode, 0, null) : 0.0;
            double downstreamEffDemand = graph != null ? CoreSolverLinear.Matrix.calculateTotalConnectedPortEffectiveDemand(graph, rNode, 0) : downstreamDemand;
            if (rNode.isFixedDrain()) {
                downstreamDemand += rNode.getExternalDrainRate();
                downstreamEffDemand += rNode.getExternalDrainRate();
            }
            if (rNode.getAllocatedExportRate() > 0.0) {
                downstreamDemand += rNode.getAllocatedExportRate();
                downstreamEffDemand += rNode.getAllocatedExportRate();
            }
            boolean hasSupply = hasIncoming || rNode.isExternalSupply() || rNode.isInfiniteSupply();
            boolean isInputSource = !hasSupply && !rNode.isVoidSink() && !rNode.isFixedDrain() && downstreamDemand > 0.0001;

            // Header
            String mainName = rNode.hasCustomName() ? rNode.getName() : rStack.getDisplayName();
            if (!rNode.hasTargetBatch()) {
                String subLabel = rNode.hasCustomName() ? rStack.getDisplayName() : tr("gui.gtcalcboard.tooltip.reroute_junction");
                lines.add(line("§6↔ §f" + mainName + " §7(" + subLabel + ")"));
            } else {
                lines.add(line((isInputSource ? "§b«" : "§6⌖") + " §f" + tr(isInputSource ? "gui.gtcalcboard.dt.tooltip.title" : "gui.gtcalcboard.eta.tooltip.title") + " §7(" + mainName + "§7)"));
            }

            if (rNode.isJunctionBuffer()) {
                double chargeSec = rNode.getJunctionChargeDuration(graph);
                lines.add(line("§d📦 " + tr("gui.gtcalcboard.junction.mode_buffer") + ": §f" + ClientGuiFormat.formatBatchAmount(rNode.getJunctionBufferSize(), rStack.isFluid())));
                if (chargeSec > 0.0) {
                    lines.add(line("§7" + tr("gui.gtcalcboard.junction.charge_duration", "§e" + String.format("%.2fs", chargeSec))));
                }
            }

            appendRerouteFlowRates(rNode, rStack, graph, upstreamSupply, downstreamDemand, downstreamEffDemand, hasSupply, isInputSource, lines);
            appendRerouteTargetBatch(rNode, rStack, graph, upstreamSupply, downstreamDemand, isInputSource, lines);
            if (rNode.isLinkedJunction()) {
                appendLinkedSourceDetails(rNode, graph, lines);
            }
            if (!rNode.getExportTargets().isEmpty()) {
                lines.add(line("§6── " + tr("gui.gtcalcboard.junction.export_targets_header") + " ──"));
                for (CoreModelPorts.CrossPageTarget target : rNode.getExportTargets()) {
                    CoreStoragePages.Page targetPage = CoreStorage.PageRegistry.resolvePage(target.targetPageId());
                    String pName = targetPage != null && targetPage.getName() != null ? targetPage.getName() : target.targetPageId();
                    String capStr = target.fixedLimit() > 0 ? String.format(Locale.ROOT, " (Cap: %.1f)", target.fixedLimit()) : "";
                    lines.add(line("§7→ §f" + pName + " §e[P" + target.priority() + "]" + capStr));
                }
            }

            show(graphics, font, screen, lines, mouseX, mouseY);
            return true;
        }

        private static void appendRerouteFlowRates(CoreModelNode rNode, CoreModelRecipe.Stack rStack, CoreModelGraph graph, double upstreamSupply,
                                                   double downstreamDemand, double downstreamEffDemand, boolean hasSupply, boolean isInputSource, List<Component> lines) {
            if (rNode.isFixedDrain()) {
                lines.add(line("§7" + tr("gui.gtcalcboard.junction.supply_mode.fixed_drain") + ": §c-" + ClientGuiFormat.formatRate(rNode.getExternalDrainRate(), rStack)));
            }
            if (rNode.getAllocatedExportRate() > 0.0) {
                lines.add(line("§7" + tr("gui.gtcalcboard.junction.tooltip.cross_page_export") + ": §c-" + ClientGuiFormat.formatRate(rNode.getAllocatedExportRate(), rStack)));
            }
            String supStr = Double.isInfinite(upstreamSupply) ? "∞" : ("+" + ClientGuiFormat.formatRate(upstreamSupply, rStack));
            if (hasSupply) {
                lines.add(line("§7" + tr("gui.gtcalcboard.tooltip.supply") + ": §a" + supStr));
            }
            if (downstreamDemand > 0.0001 && !rNode.isFixedDrain()) {
                lines.add(line("§7" + tr("gui.gtcalcboard.tooltip.demand") + ": §c-" + ClientGuiFormat.formatRate(downstreamDemand, rStack)));
            }
            if (downstreamEffDemand < downstreamDemand - 0.001 && !rNode.isFixedDrain()) {
                lines.add(line("§3↓ " + tr("gui.gtcalcboard.tooltip.upstream_throttled", ClientGuiFormat.formatRate(downstreamEffDemand, rStack))));
            }

            String rateLabel = "§7" + tr("gui.gtcalcboard.eta.tooltip.rate") + ": ";
            if (hasSupply && downstreamDemand > 0.0001) {
                double netSurplus = upstreamSupply - downstreamEffDemand;
                if (Double.isInfinite(upstreamSupply)) {
                    lines.add(line(rateLabel + "§b+∞ §7(" + tr("gui.gtcalcboard.tooltip.surplus") + ")"));
                } else if (Math.abs(netSurplus) < 0.0001) {
                    lines.add(line(rateLabel + "§a✔ " + tr("gui.gtcalcboard.tooltip.supply") + " = " + tr("gui.gtcalcboard.tooltip.demand")));
                } else if (netSurplus > 0) {
                    lines.add(line(rateLabel + "§b+" + ClientGuiFormat.formatRate(netSurplus, rStack) + " §7(" + tr("gui.gtcalcboard.tooltip.surplus") + ")"));
                } else {
                    lines.add(line(rateLabel + "§c-" + ClientGuiFormat.formatRate(-netSurplus, rStack) + " §7(" + tr("gui.gtcalcboard.tooltip.deficit") + ")"));
                }
            } else if (isInputSource) {
                double actualDrainRate = CoreSolverEta.calculateNetOutflowRate(graph, rNode);
                double displayDrain = actualDrainRate > 0.0001 ? actualDrainRate : downstreamDemand;
                lines.add(line("§7" + tr("gui.gtcalcboard.dt.tooltip.rate") + ": §e-" + ClientGuiFormat.formatRate(displayDrain, rStack) + " §7(" + tr("gui.gtcalcboard.tooltip.unconnected_raw") + ")"));
            } else if (hasSupply) {
                lines.add(line(rateLabel + "§a" + supStr));
            } else {
                lines.add(line(rateLabel + "§70/s"));
            }
        }

        private static void appendRerouteTargetBatch(CoreModelNode rNode, CoreModelRecipe.Stack rStack, CoreModelGraph graph, double upstreamSupply, double downstreamDemand, boolean isInputSource, List<Component> lines) {
            if (!rNode.hasTargetBatch()) {
                lines.add(line(RULE));
                lines.add(line("§e" + tr("gui.gtcalcboard.eta.tooltip.click_set")));
                return;
            }

            double targetAmount = rNode.getTargetBatchAmount();
            String targetKey = isInputSource ? "gui.gtcalcboard.dt.tooltip.target" : "gui.gtcalcboard.eta.tooltip.target";
            lines.add(line("§7" + tr(targetKey) + ": §e" + ClientGuiFormat.formatBatchAmount(targetAmount, rStack.isFluid())));

            if (isInputSource) {
                // How long the stored amount lasts.
                double drainRate = CoreSolverEta.calculateNetOutflowRate(graph, rNode);
                double depletionSec = CoreSolverEta.calculateDepletionTime(graph, rNode, targetAmount, drainRate);
                lines.add(line("§7" + tr("gui.gtcalcboard.dt.tooltip.duration") + ": §b" + ClientGuiFormat.formatETA(depletionSec)));
            } else {
                // How long until the target amount is collected.
                double netSurplus = upstreamSupply - downstreamDemand;
                double effectiveRate = upstreamSupply > 0.0001 ? (netSurplus > 0.0001 ? netSurplus : upstreamSupply) : 0.0;
                double etaSec = CoreSolverEta.calculateETA(graph, rNode, targetAmount, effectiveRate);
                lines.add(line("§7" + tr("gui.gtcalcboard.eta.tooltip.duration") + ": §b" + ClientGuiFormat.formatETA(etaSec)));
                double totalEU = CoreSolverEta.calculateTotalEnergyForBatch(graph, rNode, targetAmount);
                if (totalEU > 0) {
                    lines.add(line("§7" + tr("gui.gtcalcboard.eta.tooltip.total_energy") + ": §e" + ClientGuiFormat.formatCompactNumber(totalEU) + " EU"));
                }
            }

            lines.add(line(RULE));
            lines.add(line("§e" + tr("gui.gtcalcboard.eta.tooltip.click_edit")));
            lines.add(line("§7" + tr("gui.gtcalcboard.eta.tooltip.shift_reset")));
        }

        private static void appendLinkedSourceDetails(CoreModelNode rNode, CoreModelGraph graph, List<Component> lines) {
            String srcPageId = rNode.getLinkedSourcePageId();
            String srcNodeId = rNode.getLinkedSourceNodeId();
            CoreStoragePages.Page srcPage = (srcPageId != null && !srcPageId.isEmpty()) ? CoreStorage.PageRegistry.resolvePage(srcPageId) : null;
            CoreModelNode srcNode = (srcPage != null && srcNodeId != null) ? srcPage.getGraph().findNodeById(srcNodeId) : null;

            if (srcPage == null || srcNode == null) {
                lines.add(line("§c\u26A0 " + tr("gui.gtcalcboard.junction.badge_broken_link")));
            } else {
                String pageName = srcPage.getName() != null && !srcPage.getName().isEmpty() ? srcPage.getName() : srcPageId;
                String nodeName = srcNode.getName() != null && !srcNode.getName().isEmpty() ? srcNode.getName() : srcNodeId;
                lines.add(line("§b\uD83D\uDD17 " + tr("gui.gtcalcboard.junction.source_page_label") + ": §f" + pageName));
                lines.add(line("§7   " + tr("gui.gtcalcboard.junction.source_junction_label") + ": §f" + nodeName));
                int reqPri = CoreSolverWorkspace.getOutgoingMaxPriority(graph, rNode);
                if (reqPri > 0) {
                    lines.add(line("§7   " + tr("gui.gtcalcboard.junction.priority_label") + ": §e[P" + reqPri + "]"));
                }

                CoreSolverWorkspace.SourceJunctionMetrics metrics = CoreSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode);
                CoreModelRecipe.Stack rStack = srcNode.getRerouteIngredient() != null ? srcNode.getRerouteIngredient() : rNode.getRerouteIngredient();
                String prodStr = Double.isInfinite(metrics.totalProduction()) ? "∞" : ("+" + ClientGuiFormat.formatRate(metrics.totalProduction(), rStack));
                double surplus = metrics.availableSurplus();
                String surplusStr = Double.isInfinite(surplus) ? "§b+∞" : (surplus > 0.0001 ? "§a+" + ClientGuiFormat.formatRate(surplus, rStack) : "§70/s");
                lines.add(line("§7   ├ " + tr("gui.gtcalcboard.junction.source_total_production", "§a" + prodStr)));
                lines.add(line("§7   ├ " + tr("gui.gtcalcboard.junction.source_total_usage", "§c-" + ClientGuiFormat.formatRate(metrics.totalUsage(), rStack))));
                lines.add(line("§7   └ " + tr("gui.gtcalcboard.junction.source_available_surplus", surplusStr)));
                lines.add(line("§e   " + tr("gui.gtcalcboard.junction.click_to_jump")));
            }

            CoreSolverWorkspace.WorkspaceFlowResult flowResult = CoreSolverWorkspace.getLastResult();
            if (flowResult != null && flowResult.isCircular(rNode.getId())) {
                lines.add(line("§d\u26A0 " + tr("gui.gtcalcboard.junction.badge_circular_loop")));
            }
        }
    }
}
