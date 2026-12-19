package com.gtceu.calcboard;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector2i;
import org.joml.Vector2ic;
import org.lwjgl.opengl.GL11;

public final class ClientRenderTooltips {
    private ClientRenderTooltips() {}

    public static final class Board {

        public record VirtualTooltipPositioner(int screenWidth, int screenHeight) implements ClientTooltipPositioner {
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

        public static ClientTooltipPositioner createPositioner(int screenWidth, int screenHeight) {
            return new VirtualTooltipPositioner(screenWidth, screenHeight);
        }

        public static void renderComponentTooltip(GuiGraphics graphics, Font font, List<Component> lines, int mouseX, int mouseY, int screenWidth, int screenHeight) {
            if (lines == null || lines.isEmpty() || font == null || graphics == null) return;
            List<Component> normalizedLines = normalizeTooltipLines(lines);
            List<FormattedCharSequence> formatted = normalizedLines.stream().map(Component::getVisualOrderText).toList();

            graphics.flush();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest();
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, 1000.0f);
            try {
                graphics.renderTooltip(font, formatted, createPositioner(screenWidth, screenHeight), mouseX, mouseY);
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

        private static List<Component> normalizeTooltipLines(List<Component> lines) {
            if (lines == null || lines.isEmpty()) return List.of();
            List<Component> result = new ArrayList<>(lines.size());
            for (Component comp : lines) {
                if (comp == null) continue;
                String text = comp.getString();
                if (text.contains("\n") || text.contains("\r")) {
                    String sanitized = text.replace("\r\n", "\n").replace('\r', '\n');
                    for (String part : sanitized.split("\n")) {
                        result.add(Component.literal(part));
                    }
                } else {
                    result.add(comp);
                }
            }
            return result;
        }

        public static void renderTooltips(ClientGuiScreen screen, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (screen == null) return;
            renderTooltipsInternal(screen, graphics, font, mouseX, mouseY);
        }

        private static void renderTooltipsInternal(ClientGuiScreen screen, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);
            ApiModelGraph graph = screen.getGraph();
            List<ClientGuiNode> nodeWidgets = screen.getNodeWidgets();

            if (renderNodeWidgetsTooltips(screen, graphics, font, nodeWidgets, graph, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return;
            }

            if (renderCanvasHandlerTooltips(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return;
            }

            if (renderWireTooltip(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return;
            }

            if (screen.getSummaryOverlay() != null) {
                screen.getSummaryOverlay().renderTooltips(graphics, font, mouseX, mouseY);
            }
        }

        private static boolean renderNodeWidgetsTooltips(ClientGuiScreen screen, GuiGraphics graphics, Font font, List<ClientGuiNode> nodeWidgets, ApiModelGraph graph, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiNode widget = nodeWidgets.get(i);
                if (graph != null && graph.isNodeInFoldedOrEmbeddedFrame(widget.getNode().getId())) {
                    continue;
                }
                if (widget.isPointInside(canvasMouseX, canvasMouseY)) {
                    if (renderWidgetHoverAction(screen, graphics, font, widget, graph, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private static boolean renderWidgetHoverAction(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiNode widget, ApiModelGraph graph, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (renderWidgetHeaderButtons(screen, graphics, font, widget, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return true;
            }
            if (Reroute.renderRerouteTooltip(graphics, font, screen, widget, graph, mouseX, mouseY)) {
                return true;
            }
            int inIdx = widget.getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
            if (NodePort.renderInputPortTooltip(graphics, font, screen, widget, inIdx, mouseX, mouseY)) {
                return true;
            }
            int outIdx = widget.getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
            if (NodePort.renderOutputPortTooltip(graphics, font, screen, widget, outIdx, mouseX, mouseY)) {
                return true;
            }
            if (BoundaryPin.renderBoundaryPinTooltip(graphics, font, screen, widget, graph, mouseX, mouseY)) {
                return true;
            }
            if (NodeControls.renderNodeInfoTooltip(graphics, font, screen, widget, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return true;
            }
            if (renderMachineIconTooltip(screen, graphics, font, widget, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return true;
            }
            if (NodeControls.renderTierButtonTooltip(graphics, font, screen, widget, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return true;
            }
            if (NodeControls.renderNodeBadgeTooltip(graphics, font, screen, widget, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return true;
            }
            if (NodeControls.renderCountBoxTooltip(graphics, font, screen, widget, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return true;
            }
            if (NodeControls.renderCircuitBadgeTooltip(graphics, font, screen, widget, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return true;
            }
            if (NodeControls.renderMachineConfigTooltip(graphics, font, screen, widget, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return true;
            }
            return renderInactiveHeaderTooltip(screen, graphics, font, widget, graph, canvasMouseX, canvasMouseY, mouseX, mouseY);
        }

        private static boolean renderWidgetHeaderButtons(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (widget.isCloseButtonHovered(canvasMouseX, canvasMouseY)) {
                renderTooltip(graphics, font, Component.literal("§c✕ ").append(Component.translatable("gui.gtcalcboard.tooltip.remove_node")), mouseX, mouseY, screen.width, screen.height);
                return true;
            }
            if (widget.isTargetButtonHovered(canvasMouseX, canvasMouseY)) {
                renderTooltip(graphics, font, Component.literal("§6⌖ ").append(Component.translatable("gui.gtcalcboard.tooltip.target_base")), mouseX, mouseY, screen.width, screen.height);
                return true;
            }
            if (widget.isFlipButtonHovered(canvasMouseX, canvasMouseY)) {
                String flipKey = widget.getNode().isFlipped() ? "gui.gtcalcboard.flip_direction.right_to_left" : "gui.gtcalcboard.flip_direction.left_to_right";
                renderTooltip(graphics, font, Component.literal("§b⇄ ").append(Component.translatable(flipKey)), mouseX, mouseY, screen.width, screen.height);
                return true;
            }
            if (widget.isExpandButtonHovered(canvasMouseX, canvasMouseY)) {
                renderTooltip(graphics, font, Component.literal("§d⤢ ").append(Component.translatable("gui.gtcalcboard.tooltip.expand_module")), mouseX, mouseY, screen.width, screen.height);
                return true;
            }
            if (widget.isSwitchButtonHovered(canvasMouseX, canvasMouseY)) {
                renderTooltip(graphics, font, Component.literal("§e⟲ ").append(Component.translatable("gui.gtcalcboard.switch_recipe.button")), mouseX, mouseY, screen.width, screen.height);
                return true;
            }
            return false;
        }

        private static boolean renderInactiveHeaderTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiNode widget, ApiModelGraph graph, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (!widget.isHeaderHovered(canvasMouseX, canvasMouseY)) {
                return false;
            }
            ApiModelNode n = widget.getNode();
            if (n.isOperational(graph)) {
                return false;
            }
            List<Component> tooltipLines = new ArrayList<>();
            tooltipLines.add(Component.literal("§c⚠ " + Component.translatable("gui.gtcalcboard.node_warning.inactive").getString()));
            List<Component> warnings = n.getOperationalWarnings(graph);
            for (Component w : warnings) {
                tooltipLines.add(Component.literal("§c❌ ").append(w));
            }
            renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        private static boolean renderMachineIconTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (!widget.isMachineIconHovered(canvasMouseX, canvasMouseY)) {
                return false;
            }
            ApiModelNode n = widget.getNode();
            List<Component> tooltipLines = new ArrayList<>();
            String mName = n.getMachineDisplayName();
            tooltipLines.add(Component.literal((n.isMultiblock() ? "§e▦ " : "§b⚡ ") + mName));
            if (!n.isOperational(screen.getGraph())) {
                tooltipLines.add(Component.literal("§c⚠ " + Component.translatable("gui.gtcalcboard.node_warning.inactive").getString()));
                List<Component> warnings = n.getOperationalWarnings(screen.getGraph());
                for (Component w : warnings) {
                    tooltipLines.add(Component.literal("§c❌ ").append(w));
                }
            }
            tooltipLines.add(Component.literal("§7[Click]: §f" + Component.translatable("gui.gtcalcboard.tooltip.switch_machine_hint").getString()));
            renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        private static boolean renderCanvasHandlerTooltips(ClientGuiScreen screen, GuiGraphics graphics, Font font, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            ClientGuiInput canvasHandler = screen.getCanvasHandler();
            if (canvasHandler == null) return false;

            ClientGuiNode wireStart = canvasHandler.getWireStartNode();
            if (wireStart != null) {
                if (renderSharedFrameWireDragTooltip(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                    return true;
                }
                renderWireHintTooltip(screen, graphics, font, mouseX, mouseY);
                return true;
            }

            if (mouseY >= screen.getHeaderBottomY() && canvasHandler.hasQuickAddMarker()) {
                double qx = canvasHandler.getQuickAddMarkerCanvasX();
                double qy = canvasHandler.getQuickAddMarkerCanvasY();
                if (QuickAdd.renderQuickAddMarkerTooltips(graphics, font, screen, canvasHandler, qx, qy, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                    return true;
                }
            }

            if (mouseY >= screen.getHeaderBottomY()) {
                ClientRenderBox.renderFrameTooltips(graphics, font, screen.getGraph(), canvasMouseX, canvasMouseY, mouseX, mouseY);
                ClientRender.Notes.renderNoteTooltips(graphics, font, screen.getGraph(), canvasMouseX, canvasMouseY, mouseX, mouseY);
            }
            return false;
        }

        private static boolean renderSharedFrameWireDragTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            for (int i = graph.getFrames().size() - 1; i >= 0; i--) {
                ApiModelBox f = graph.getFrames().get(i);
                if (f == null || !f.isSharedMachineFrame() || !f.isPointInside(canvasMouseX, canvasMouseY)) {
                    continue;
                }

                if (f.getViewMode() == com.gtceu.calcboard.ApiModelTypes.PoolView.EMBEDDED_PANEL) {
                    var portHit = ClientRenderPanel.findHoveredEmbeddedPort(graph, canvasMouseX, canvasMouseY);
                    if (portHit != null) {
                        return false;
                    }
                }

                boolean shift = Screen.hasShiftDown();
                Component baseText = Component.literal("§a+ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_add_recipe"));
                if (shift) {
                    List<Component> lines = List.of(
                            baseText,
                            Component.translatable("gui.gtcalcboard.tooltip.wire_mode_shift")
                    );
                    renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screen.width, screen.height);
                } else {
                    renderTooltip(graphics, font, baseText, mouseX, mouseY, screen.width, screen.height);
                }
                return true;
            }
            return false;
        }

        private static void renderWireHintTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            boolean shift = Screen.hasShiftDown();
            String hintKey = shift ? "gui.gtcalcboard.tooltip.wire_mode_shift" : "gui.gtcalcboard.tooltip.wire_mode_normal";
            String raw = Component.translatable(hintKey).getString();
            if (raw.contains("\n")) {
                List<Component> lines = Arrays.stream(raw.split("\n"))
                        .<Component>map(Component::literal)
                        .toList();
                renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screen.width, screen.height);
            } else {
                renderTooltip(graphics, font, Component.translatable(hintKey), mouseX, mouseY, screen.width, screen.height);
            }
        }

        private static boolean renderWireTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (mouseY < screen.getHeaderBottomY()) return false;
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;
            ApiModelGraph.ConnectionEdge edge = screen.findHoveredWire(canvasMouseX, canvasMouseY, 8.0);
            if (edge == null) return false;

            ApiModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            ApiModelNode toNode = graph.findNodeById(edge.toNodeId());
            if (fromNode == null || toNode == null) return false;

            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal("§b⚡ " + fromNode.getMachineDisplayName() + " §7→ §f" + toNode.getMachineDisplayName()));

            ApiModelRecipe.Stack stack = resolveWireIngredient(fromNode, edge.outputIndex(), toNode, edge.inputIndex());
            if (stack != null) {
                lines.add(Component.literal("§f" + stack.getDisplayName()));
            }

            double allocatedFlow = ApiSolverEdges.getEdgeAllocatedFlow(graph, edge, null);
            String flowStr = ClientGuiFormat.formatRate(allocatedFlow, stack);
            double demand = (!toNode.isVoidSink()) ? ApiSolverEdges.getConnectedConsumerDemand(graph, toNode, edge.inputIndex()) : 0.0;
            if (demand > 0.0001) {
                String demandStr = ClientGuiFormat.formatRate(demand, stack);
                double pct = Math.min(100.0, (allocatedFlow / demand) * 100.0);
                String pctColor = (allocatedFlow >= demand - 0.0001) ? "§a" : "§e";
                lines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.allocated_flow").getString() + ": " + pctColor + flowStr + " §8/ §7" + demandStr + " §8(" + pctColor + String.format(java.util.Locale.ROOT, "%.1f%%", pct) + "§8)"));
            } else {
                lines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.allocated_flow").getString() + ": §a" + flowStr));
            }

            if (edge.priority() > 0) {
                lines.add(Component.literal("§6★ " + Component.translatable("gui.gtcalcboard.tooltip.wire_priority", edge.priority()).getString()));
            } else {
                lines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.wire_priority_default").getString()));
            }

            if (fromNode.isReroute() && fromNode.getJunctionSplitMode() == com.gtceu.calcboard.ApiModelTypes.SplitMode.WEIGHTED) {
                lines.add(Component.literal("§b⚖ " + Component.translatable("gui.gtcalcboard.tooltip.wire_weight", formatWeight(edge.weight())).getString()));
            } else if (Math.abs(edge.weight() - 1.0) > 0.0001) {
                lines.add(Component.literal("§b⚖ " + Component.translatable("gui.gtcalcboard.tooltip.wire_weight", formatWeight(edge.weight())).getString()));
            }

            if (edge.hasFixedLimit()) {
                String limitStr = ClientGuiFormat.formatRate(edge.fixedFlowLimit(), stack);
                lines.add(Component.literal("§e⌖ " + Component.translatable("gui.gtcalcboard.junction.fixed_limit").getString() + ": §f" + limitStr));
            }

            lines.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.wire_scroll_priority_hint").getString()));
            renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        private static String formatWeight(double weight) {
            if (!Double.isFinite(weight) || weight < 0.0) return "1";
            if (weight == Math.floor(weight)) {
                return String.valueOf((long) weight);
            }
            return String.format(java.util.Locale.ROOT, "%.2f", weight).replaceAll("\\.?0+$", "");
        }

        private static ApiModelRecipe.Stack resolveWireIngredient(ApiModelNode fromNode, int outputIndex, ApiModelNode toNode, int inputIndex) {
            if (fromNode.isReroute() && fromNode.getRerouteIngredient() != null) {
                return fromNode.getRerouteIngredient();
            }
            if (outputIndex >= 0 && outputIndex < fromNode.getOutputs().size()) {
                return fromNode.getOutputs().get(outputIndex);
            }
            if (toNode != null && inputIndex >= 0 && inputIndex < toNode.getInputs().size()) {
                return toNode.getInputs().get(inputIndex);
            }
            return null;
        }

        public static String formatPortRate(double rate, ApiModelRecipe.Stack stack, boolean showExact, boolean[] hiddenExactRef) {
            if (stack != null && stack.isStressUnit()) {
                String compact = ClientGuiFormat.formatRate(rate, stack);
                String exact = ClientGuiFormat.formatExactRate(rate, stack);
                if (!compact.equals(exact)) {
                    if (hiddenExactRef != null && !showExact) {
                        hiddenExactRef[0] = true;
                    }
                    if (showExact) {
                        return compact + " §8(" + exact + ")";
                    }
                }
                return compact;
            }
            return formatPortRate(rate, stack != null && stack.isFluid(), showExact, hiddenExactRef);
        }

        public static String formatPortRate(double rate, boolean isFluid, boolean showExact, boolean[] hiddenExactRef) {
            String compact = ClientRenderCard.formatRate(rate, isFluid);
            String exact = ClientGuiFormat.formatExactRate(rate, isFluid);
            if (!compact.equals(exact)) {
                if (hiddenExactRef != null && !showExact) {
                    hiddenExactRef[0] = true;
                }
                if (showExact) {
                    return compact + " §8(" + exact + ")";
                }
            }
            return compact;
        }
    }

    public static final class BoundaryPin {

        private BoundaryPin() {}

        public static boolean renderBoundaryPinTooltip(
                GuiGraphics graphics,
                Font font,
                ClientGuiScreen screen,
                ClientGuiNode widget,
                ApiModelGraph graph,
                int mouseX,
                int mouseY
        ) {
            if (!(widget.getNode() instanceof ApiModelPorts.BoundaryPin pin)) {
                return false;
            }

            boolean isInput = pin.getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT;
            ApiModelRecipe.Stack bound = resolveBoundIngredient(pin, isInput);

            List<Component> tooltipLines = new ArrayList<>();
            appendHeader(tooltipLines, pin, isInput);
            appendIngredientDetails(tooltipLines, pin, bound, isInput, graph);
            appendInteractionHints(tooltipLines);
            appendDebugInfo(tooltipLines, pin, bound);

            Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        private static ApiModelRecipe.Stack resolveBoundIngredient(ApiModelPorts.BoundaryPin pin, boolean isInput) {
            ApiModelRecipe.Stack bound = pin.getBoundIngredient();
            if (bound != null) {
                return bound;
            }
            if (isInput && !pin.getOutputs().isEmpty()) {
                return pin.getOutputs().get(0);
            }
            if (!isInput && !pin.getInputs().isEmpty()) {
                return pin.getInputs().get(0);
            }
            return null;
        }

        private static void appendHeader(List<Component> lines, ApiModelPorts.BoundaryPin pin, boolean isInput) {
            String typeKey = isInput ? "gui.gtcalcboard.boundary_pin.input" : "gui.gtcalcboard.boundary_pin.output";
            String dirBadge = isInput ? "§b[» IN]" : "§6[« OUT]";
            String pinTitle = pin.getPinLabel().isEmpty() ? pin.getName() : pin.getPinLabel();
            lines.add(Component.literal(dirBadge + " §f" + pinTitle + " §7(" + Component.translatable(typeKey).getString() + ")"));
        }

        private static void appendIngredientDetails(List<Component> lines, ApiModelPorts.BoundaryPin pin, ApiModelRecipe.Stack bound, boolean isInput, ApiModelGraph graph) {
            if (bound == null) {
                return;
            }
            String icon = bound.isFluid() ? "§9◆ " : "§e■ ";
            lines.add(Component.literal(icon + "§f" + bound.getDisplayName()));

            double rate = bound.getAmount();
            String rateStr = ClientGuiFormat.formatRate(rate, bound);
            if (isInput) {
                lines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.supply").getString() + ": §a+" + rateStr));
            } else {
                lines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.demand").getString() + ": §c-" + rateStr));
            }

            appendConnectionStats(lines, pin, bound, isInput, graph);
        }

        private static void appendConnectionStats(List<Component> lines, ApiModelPorts.BoundaryPin pin, ApiModelRecipe.Stack bound, boolean isInput, ApiModelGraph graph) {
            if (graph == null) {
                return;
            }
            com.gtceu.calcboard.ApiSolver.PortFlowStats stats = isInput
                    ? graph.getOutputPortStats(pin, 0)
                    : graph.getInputPortStats(pin, 0);
            if (stats == null || !stats.isConnected()) {
                String unconnKey = isInput ? "gui.gtcalcboard.tooltip.unconnected_final" : "gui.gtcalcboard.tooltip.unconnected_raw";
                lines.add(Component.literal("§8" + Component.translatable(unconnKey).getString()));
                return;
            }

            String connStr = ClientGuiFormat.formatRate(stats.connectedRate(), bound);
            String percentCol = stats.isBalanced() ? "§a" : "§e";
            String statusBadge = stats.isBalanced() ? "§7(§a✔ 100%§7)" : "§7(" + percentCol + String.format(java.util.Locale.ROOT, "%.1f%%", stats.getPercent()) + "§7)";
            String statLabelKey = isInput ? "gui.gtcalcboard.tooltip.demand" : "gui.gtcalcboard.tooltip.supply";
            lines.add(Component.literal("§7" + Component.translatable(statLabelKey).getString() + ": " + percentCol + connStr + " " + statusBadge));

            String connCountKey = isInput ? "gui.gtcalcboard.tooltip.connected_consumers" : "gui.gtcalcboard.tooltip.connected_producers";
            lines.add(Component.literal("§8" + Component.translatable(connCountKey, String.valueOf(stats.connectionCount())).getString()));
        }

        private static void appendInteractionHints(List<Component> lines) {
            lines.add(Component.literal("§8§m------------------------"));
            lines.add(Component.literal("§7[Double-Click]: §f" + Component.translatable("gui.gtcalcboard.boundary_pin.rename_hint").getString()));
            lines.add(Component.literal("§7[Drag Port]: §f" + Component.translatable("gui.gtcalcboard.tooltip.drag_connect").getString()));
            lines.add(Component.literal("§c[✕]: §7" + Component.translatable("gui.gtcalcboard.tooltip.remove_node").getString()));
        }

        private static void appendDebugInfo(List<Component> lines, ApiModelPorts.BoundaryPin pin, ApiModelRecipe.Stack bound) {
            if (!ApiStorage.getInstance().isShowDebugInfo()) {
                return;
            }
            lines.add(Component.literal("§8§m------------------------"));
            lines.add(Component.literal("§7[Debug] §8Pin ID: §7" + pin.getId()));
            lines.add(Component.literal("§7[Debug] §8Direction: §e" + pin.getDirection()));
            if (bound != null && bound.getId() != null) {
                lines.add(Component.literal("§7[Debug] §8Bound ID: §b" + bound.getId()));
            }
        }
    }

    public static final class NodeControls {

        private NodeControls() {}

        public static boolean renderTierButtonTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (!widget.isTierButtonHovered(canvasMouseX, canvasMouseY)) {
                return false;
            }

            ApiModelNode n = widget.getNode();
            List<Component> tooltipLines;
            if (CompatSteam.Recipes.isDynamoToBoilerConvertible(n)) {
                tooltipLines = buildSysteamsTierTooltipLines(n);
            } else if (n.isMultiblock()) {
                if (ApiCatalogMultiblocks.isSteamMultiblock(n)) {
                    tooltipLines = buildSteamTierTooltipLines(n);
                } else {
                    tooltipLines = buildMultiblockTierTooltipLines(n);
                }
            } else if (n.supportsSteamMode() && n.getSteamMode() != ApiModelTypes.SteamMode.NONE) {
                tooltipLines = buildSteamTierTooltipLines(n);
            } else {
                tooltipLines = buildStandardTierTooltipLines(n);
            }

            Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        public static boolean renderNodeBadgeTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            ApiModelNode node = widget.getNode();
            if (node == null || node.isReroute()) return false;
            ApiModelGraph graph = screen != null ? screen.getGraph() : (widget != null && widget.getParent() != null ? widget.getParent().getGraph() : (node != null ? node.getParentGraph() : null));
            List<ApiModelProps.Badge> badges = ApiModelProps.Badges.getBadgesForNode(node, graph);
            if (badges.isEmpty()) return false;

            int x = (int) node.getPosX();
            int y = (int) node.getPosY();
            int row2Y = y + 20 + 6 + 18;
            if (canvasMouseY < row2Y || canvasMouseY > row2Y + 14) {
                return false;
            }

            int nextCtrlX = computeRow2ControlsStartX(node, font);
            int cardW = node.getCardWidth();

            for (ApiModelProps.Badge badge : badges) {
                int badgeW = font.width(badge.text()) + 8;
                if (nextCtrlX + badgeW > x + cardW - 46) break;
                if (canvasMouseX >= nextCtrlX && canvasMouseX <= nextCtrlX + badgeW) {
                    if (badge.tooltipLines() != null && !badge.tooltipLines().isEmpty()) {
                        Board.renderComponentTooltip(graphics, font, badge.tooltipLines(), mouseX, mouseY, screen.width, screen.height);
                        return true;
                    }
                }
                nextCtrlX += badgeW + 3;
            }
            return false;
        }

        public static boolean renderCircuitBadgeTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (widget == null || widget.getNode() == null) return false;
            var bounds = widget.getLayoutBounds();
            if (bounds == null || bounds.getCircuitIconBounds().isEmpty()) return false;
            if (!bounds.getCircuitIconBounds().contains(canvasMouseX, canvasMouseY)) return false;

            int circuit = widget.getNode().getCircuitNumber();
            if (circuit < 0) return false;

            List<Component> lines = List.of(
                    Component.translatable("gui.gtcalcboard.circuit_required", circuit),
                    Component.translatable("gui.gtcalcboard.circuit_required_desc", circuit)
            );
            Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        public static boolean renderNodeInfoTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            int nodeX = (int) widget.getNode().getPosX();
            int nodeY = (int) widget.getNode().getPosY();
            int ctrlY = nodeY + ClientGuiNode.HEADER_HEIGHT + 6;
            int row2H = widget.getNode().isModule() ? 0 : 18;
            int infoY = ctrlY + row2H + 18;

            if (canvasMouseY < infoY - 2 || canvasMouseY > infoY + 14 || canvasMouseX < nodeX || canvasMouseX > nodeX + widget.getWidth()) {
                return false;
            }

            ApiModelNode n = widget.getNode();
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(n);
            List<Component> tooltipLines = new ArrayList<>(adapter.buildEnergyTooltip(n));
            if (ApiStorage.getInstance().isShowDebugInfo()) {
                tooltipLines.add(Component.literal("§8§m------------------------"));
                tooltipLines.add(Component.literal("§7[Debug] §8Node ID: §7" + n.getId()));
                if (n.getRecipeCategoryId() != null) {
                    tooltipLines.add(Component.literal("§7[Debug] §8Category: §e" + n.getRecipeCategoryId()));
                }
                tooltipLines.add(Component.literal("§7[Debug] §8Adapter: §a" + adapter.getClass().getSimpleName() + " (Priority " + adapter.getPriority() + ")"));
                if (n.getMachineIcon() != null) {
                    tooltipLines.add(Component.literal("§7[Debug] §8Machine Icon: §6" + n.getMachineIcon()));
                }
            }
            Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        public static boolean renderCountBoxTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            int nodeX = (int) widget.getNode().getPosX();
            int nodeY = (int) widget.getNode().getPosY();
            int ctrlY = nodeY + ClientGuiNode.HEADER_HEIGHT + 6;
            int countMinusX = nodeX + 36;
            int countBoxX = countMinusX + 16;
            int countBoxW = Math.max(28, font.width(widget.getCountEditor().getDisplayText()) + 6);
            if (canvasMouseX < countBoxX || canvasMouseX > countBoxX + countBoxW || canvasMouseY < ctrlY || canvasMouseY > ctrlY + 14) {
                return false;
            }

            List<Component> tooltipLines = new ArrayList<>();
            tooltipLines.add(Component.literal("§6▦ " + Component.translatable("gui.gtcalcboard.count").getString()));
            tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§7Exact Count: §f%,.4f", widget.getNode().getMachineCount())));
            Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        public static boolean renderMachineConfigTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
            if (!widget.isMachineConfigButtonHovered(canvasMouseX, canvasMouseY) && !widget.isAddonTrayHovered(canvasMouseX, canvasMouseY)) {
                return false;
            }

            ApiModelNode n = widget.getNode();
            ApiModelGraph graph = screen.getGraph();
            List<Component> tooltipLines = new ArrayList<>();
            if (!n.isOperational(graph)) {
                tooltipLines.add(Component.literal("§c⚠ " + Component.translatable("gui.gtcalcboard.node_warning.inactive").getString()));
                List<Component> warnings = n.getOperationalWarnings(graph);
                for (Component w : warnings) {
                    tooltipLines.add(Component.literal("§c❌ ").append(w));
                }
            }
            tooltipLines.add(Component.literal("§b⚙ " + Component.translatable("gui.gtcalcboard.config_dialog_title", n.getName()).getString()));

            String modeStr = n.isMultiblock() ? "§a" + Component.translatable("gui.gtcalcboard.config.multiblock_mode").getString()
                    : "§7" + Component.translatable("gui.gtcalcboard.config.singleblock_mode").getString();
            tooltipLines.add(Component.literal(modeStr));

            appendAddonQuickListDetails(tooltipLines, n);

            tooltipLines.add(Component.literal("§e[ " + Component.translatable("gui.gtcalcboard.config.install").getString() + " / " + Component.translatable("gui.gtcalcboard.config.remove").getString() + " ]"));
            Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        private static int computeRow2ControlsStartX(ApiModelNode node, Font font) {
            int x = (int) node.getPosX();
            if (node.getEnergyType() == ApiModelTypes.Energy.NONE) {
                return x + 42;
            }
            var adapter = ApiMods.getAdapterForNode(node);
            if (node.isLiquidBoilerRecipe() || (adapter != null && adapter.isBoilerRecipe(node))) {
                var bTier = ApiModelTypes.BoilerTier.getBoilerTier(node);
                String boilerText = bTier.getDisplayName();
                if (bTier.isMultiblock() && node.getBoilerThrottle() < 100) {
                    boilerText += " (" + node.getBoilerThrottle() + "%)";
                }
                int tierBtnW = Math.max(54, font.width(boilerText) + 8);
                return x + 6 + tierBtnW + 4;
            }
            if (!node.isMultiblock() && node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                String steamText = node.getSteamMode().getDisplayName();
                int tierBtnW = Math.max(48, font.width(steamText) + 8);
                return x + 6 + tierBtnW + 4;
            }
            ApiModelTypes.Voltage tier = node.getTargetTier();
            String tierName = (tier != null ? tier.getName() : "LV");
            if (node.isMultiblock()) tierName = "▦ " + tierName;
            int tierBtnW = Math.max(32, font.width(tierName) + 8);
            return x + 6 + tierBtnW + 4;
        }

        private static List<Component> buildSysteamsTierTooltipLines(ApiModelNode n) {
            List<Component> list = new ArrayList<>();
            boolean isGen = n.isGenerator() || n.getEnergyType() == ApiModelTypes.Energy.ELECTRIC_FE;
            if (isGen) {
                list.add(Component.literal("§a⚡ " + Component.translatable("gui.gtcalcboard.dynamo_badge").getString()));
                list.add(Component.literal("§e" + Component.translatable("gui.gtcalcboard.tooltip.systeams_toggle_to_boiler").getString()));
            } else {
                list.add(Component.literal("§6♨ " + Component.translatable("gui.gtcalcboard.boiler_badge").getString()));
                list.add(Component.literal("§e" + Component.translatable("gui.gtcalcboard.tooltip.systeams_toggle_to_dynamo").getString()));
            }
            return list;
        }

        private static List<Component> buildMultiblockTierTooltipLines(ApiModelNode n) {
            List<Component> list = new ArrayList<>();
            String tierName = n.getTargetTier() != null ? n.getTargetTier().getName() : "LV";
            if (n.isTurbine()) {
                list.add(Component.literal("§e⚡ " + Component.translatable("gui.gtcalcboard.config.voltage_tier").getString() + " §7(" + tierName + ")"));
                list.add(Component.literal("§7[Click / Scroll]: §f" + Component.translatable("gui.gtcalcboard.tooltip.cycle_tier").getString()));
            } else if (!n.isGenerator()) {
                list.add(Component.literal("§e⚡ " + Component.translatable("gui.gtcalcboard.addon_cat.energy_hatch").getString() + " §7(" + tierName + ")"));
                ApiModelTypes.Voltage reqTier = CompatGregtechMachines.Validator.getRequiredRecipeTier(n);
                ApiModelTypes.Voltage hatchTier = CompatGregtechAddons.Compatibility.getPrimaryEnergyHatchTier(n);
                if (reqTier != null && (hatchTier == null || hatchTier.ordinal() < reqTier.ordinal())) {
                    String curTierName = hatchTier != null ? hatchTier.getName() : Component.translatable("gui.gtcalcboard.none_plain").getString();
                    list.add(Component.literal("§c❌ " + Component.translatable("gui.gtcalcboard.node_warning.energy_hatch_tier_deficit", curTierName, reqTier.getName()).getString()));
                }
                list.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.multiblock_energy_hatch_hint").getString()));
            } else {
                list.add(Component.literal("§e⚡ " + Component.translatable("gui.gtcalcboard.config.voltage_tier").getString() + " §7(" + tierName + ")"));
                list.add(Component.literal("§7[Click / Scroll]: §f" + Component.translatable("gui.gtcalcboard.tooltip.cycle_tier").getString()));
            }
            return list;
        }

        private static List<Component> buildSteamTierTooltipLines(ApiModelNode n) {
            List<Component> list = new ArrayList<>();
            ApiModelTypes.SteamMode mode = (n != null && n.getSteamMode() != null && n.getSteamMode().isSteam()) ? n.getSteamMode() : ApiModelTypes.SteamMode.HIGH_PRESSURE;
            list.add(Component.literal("§6♨ " + Component.translatable("gui.gtcalcboard.config.steam_tier").getString() + " §7(" + mode.name() + ")"));
            list.add(Component.literal("§7[Click / Scroll]: §f" + Component.translatable("gui.gtcalcboard.tooltip.cycle_steam_tier").getString()));
            return list;
        }

        private static List<Component> buildStandardTierTooltipLines(ApiModelNode n) {
            List<Component> list = new ArrayList<>();
            String tierName = n.getTargetTier() != null ? n.getTargetTier().getName() : "LV";
            list.add(Component.literal("§e⚡ " + Component.translatable("gui.gtcalcboard.config.voltage_tier").getString() + " §7(" + tierName + ")"));
            if (!n.isGenerator()) {
                ApiModelTypes.Voltage reqTier = CompatGregtechMachines.Validator.getRequiredRecipeTier(n);
                if (reqTier != null && n.getTargetTier() != null && n.getTargetTier().ordinal() < reqTier.ordinal()) {
                    list.add(Component.literal("§c❌ " + Component.translatable("gui.gtcalcboard.node_warning.voltage_tier_deficit", n.getTargetTier().getName(), reqTier.getName()).getString()));
                }
            }
            list.add(Component.literal("§7[Click / Scroll]: §f" + Component.translatable("gui.gtcalcboard.tooltip.cycle_tier").getString()));
            return list;
        }

        private static void appendAddonQuickListDetails(List<Component> tooltipLines, ApiModelNode n) {
            if (n.isTurbine()) {
                appendTurbineAddonDetails(tooltipLines, n);
            } else if (ApiUtil.ModCompat.isCreateMachine(n)) {
                tooltipLines.add(Component.literal("§6⚙ " + n.getRpm() + " RPM"));
            } else {
                String parStr = "§b" + Component.translatable("gui.gtcalcboard.config.base_parallel", String.valueOf(n.getParallel())).getString()
                        + " §7(" + Component.translatable("gui.gtcalcboard.config.total_effective", String.valueOf(n.getTotalParallel())).getString() + "§7)";
                tooltipLines.add(Component.literal(parStr));
            }

            appendInstalledAddonList(tooltipLines, n);
            appendDebugInfo(tooltipLines, n);
        }

        private static void appendTurbineAddonDetails(List<Component> tooltipLines, ApiModelNode n) {
            String rName = n.getRotorName();
            if (rName == null || rName.isEmpty() || rName.startsWith("Standard")) {
                rName = Component.translatable("gui.gtcalcboard.rotor.standard").getString();
            }
            tooltipLines.add(Component.literal("§6~ " + Component.translatable("gui.gtcalcboard.addon_cat.rotor").getString() + ": §f" + rName));
            int eff = n.getRotorEfficiency();
            int pwr = n.getRotorPower();
            int holderBonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(n);
            String effStr = "§b⏱ " + Component.translatable("gui.gtcalcboard.rotor.eff").getString() + ": §f" + eff + "%";
            if (holderBonus > 0) {
                int totalEff = CompatGregtechTurbines.getTotalTurbineEfficiency(n);
                effStr += " §a(+" + holderBonus + "% Holder -> " + totalEff + "%)";
            }
            tooltipLines.add(Component.literal(effStr));
            tooltipLines.add(Component.literal("§e⚡ " + Component.translatable("gui.gtcalcboard.rotor.power").getString() + ": §f" + pwr + "%"));
            if (CompatGregtechTurbines.isDynamoBottleneck(n)) {
                int pmax = CompatGregtechPower.getMaxParallelCapacity(n);
                int holderPmax = CompatGregtechTurbines.getRotorHolderMaxParallel(n);
                tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§c" + Component.translatable("gui.gtcalcboard.tooltip.pmax_dyn_bottleneck_detail").getString(), pmax, holderPmax)));
            }
            if (n.getTotalParallel() > 1) {
                tooltipLines.add(Component.literal("§b⚙ " + Component.translatable("gui.gtcalcboard.config.total_effective", String.valueOf(n.getTotalParallel())).getString()));
            }
        }

        private static void appendInstalledAddonList(List<Component> tooltipLines, ApiModelNode n) {
            List<ApiCatalogAddon> addons = n.getAddons();
            if (addons.isEmpty()) {
                tooltipLines.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.config.no_addons_installed").getString()));
                return;
            }

            tooltipLines.add(Component.literal("§6" + Component.translatable("gui.gtcalcboard.config.active_addons", String.valueOf(addons.size())).getString() + ":"));
            for (var a : addons) {
                String badge = ClientDialogMachine.formatAddonBadge(a, n);
                tooltipLines.add(Component.literal(" §7• §f" + a.getName() + (!badge.isEmpty() ? " " + badge : "")));
                if (ApiStorage.getInstance().isShowDebugInfo() && a.getDiscoverySource() != null && !a.getDiscoverySource().isEmpty()) {
                    tooltipLines.add(Component.literal("   §8↳ §b" + a.getDiscoverySource()));
                }
            }
        }

        private static void appendDebugInfo(List<Component> tooltipLines, ApiModelNode n) {
            if (!ApiStorage.getInstance().isShowDebugInfo()) return;
            tooltipLines.add(Component.literal("§8§m------------------------"));
            tooltipLines.add(Component.literal("§7[Debug] §8Node ID: §7" + n.getId()));
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(n);
            tooltipLines.add(Component.literal("§7[Debug] §8Adapter: §a" + adapter.getClass().getSimpleName() + " (Priority " + adapter.getPriority() + ")"));
            if (n.getMachineIcon() != null) {
                tooltipLines.add(Component.literal("§7[Debug] §8Machine Icon: §6" + n.getMachineIcon()));
            }
        }
    }

    public static final class NodePort {

        private NodePort() {}

        public static boolean renderInputPortTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, int inIdx, int mouseX, int mouseY) {
            if (inIdx < 0 || inIdx >= widget.getNode().getInputs().size()) {
                return false;
            }

            ApiModelRecipe.Stack in = widget.getNode().getInputs().get(inIdx);
            ApiModelGraph graph = screen.getGraph();
            boolean isBatch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            ApiSolver.PortFlowStats stats = graph != null
                    ? (isBatch ? graph.getBatchInputPortStats(widget.getNode(), inIdx) : graph.getInputPortStats(widget.getNode(), inIdx))
                    : new ApiSolver.PortFlowStats(0, 0, 0, false);
            boolean showExact = Screen.hasShiftDown();
            boolean[] hiddenRef = new boolean[]{false};

            List<Component> tooltipLines = new ArrayList<>();
            ApiModelNode node = widget.getNode();
            if (node != null && node.isAuxiliaryInputPort(inIdx)) {
                com.gtceu.calcboard.ApiModelPorts.Projected proj = node.getProjectedInput(inIdx);
                String addonText = (proj != null && proj.sourceAddonId() != null && !proj.sourceAddonId().isEmpty())
                        ? " - " + proj.sourceAddonId()
                        : "";
                tooltipLines.add(Component.literal("§6[⚙ " + Component.translatable("gui.gtcalcboard.port.auxiliary_input").getString() + addonText + "] §f" + in.getDisplayName()));
            } else {
                tooltipLines.add(Component.literal("§b[« " + Component.translatable("gui.gtcalcboard.input").getString() + "] §f" + in.getDisplayName()));
            }

            String reqDisplay = Board.formatPortRate(stats.requiredOrProducedRate(), in, showExact, hiddenRef);
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.demand").getString() + ": §f" + reqDisplay));

            appendInputPortStats(tooltipLines, stats, in, showExact, hiddenRef, graph, widget.getNode(), inIdx);

            appendInputChanceInfo(tooltipLines, widget.getNode(), in, inIdx);
            if (in.hasAlternatives()) {
                int curIdx = in.getAlternatives().indexOf(in.getId()) + 1;
                tooltipLines.add(Component.literal("§6[⟲ " + Component.translatable("gui.gtcalcboard.tooltip.scroll_cycle").getString() + "]: §e" + Component.translatable("gui.gtcalcboard.tooltip.tag_alts", String.valueOf(curIdx), String.valueOf(in.getAlternatives().size())).getString()));
            }

            if (ApiStorage.getInstance().isShowDebugInfo()) {
                tooltipLines.add(Component.literal("§8§m------------------------"));
                tooltipLines.add(Component.literal("§7[Debug] §8Port: §fInput #" + inIdx));
                if (in.getId() != null) {
                    tooltipLines.add(Component.literal("§7[Debug] §8ID: §7" + in.getId()));
                }
            }

            if (hiddenRef[0]) {
                tooltipLines.add(Component.literal("§7[Shift]: §8" + Component.translatable("gui.gtcalcboard.tooltip.shift_exact").getString()));
            }
            tooltipLines.add(Component.literal("§7[Drag]: §f" + Component.translatable("gui.gtcalcboard.tooltip.drag_connect").getString()));
            tooltipLines.add(Component.literal("§e[Shift+Drag]: §a⚡ " + Component.translatable("gui.gtcalcboard.tooltip.shift_auto_ratio").getString()));
            tooltipLines.add(Component.literal("§c[Right-Click]: §7" + Component.translatable("gui.gtcalcboard.tooltip.right_click_hide").getString()));
            tooltipLines.add(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.tooltip.recipes_uses")));
            Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        public static boolean renderOutputPortTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, int outIdx, int mouseX, int mouseY) {
            if (outIdx < 0 || outIdx >= widget.getNode().getOutputs().size()) {
                return false;
            }

            ApiModelRecipe.Stack out = widget.getNode().getOutputs().get(outIdx);
            ApiModelGraph graph = screen.getGraph();
            boolean isBatch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            ApiSolver.PortFlowStats stats = graph != null
                    ? (isBatch ? graph.getBatchOutputPortStats(widget.getNode(), outIdx) : graph.getOutputPortStats(widget.getNode(), outIdx))
                    : new ApiSolver.PortFlowStats(0, 0, 0, false);
            boolean showExact = Screen.hasShiftDown();
            boolean[] hiddenRef = new boolean[]{false};

            List<Component> tooltipLines = new ArrayList<>();
            ApiModelNode node = widget.getNode();
            if (node != null && node.isAuxiliaryOutputPort(outIdx)) {
                com.gtceu.calcboard.ApiModelPorts.Projected proj = node.getProjectedOutput(outIdx);
                String addonText = (proj != null && proj.sourceAddonId() != null && !proj.sourceAddonId().isEmpty())
                        ? " - " + proj.sourceAddonId()
                        : "";
                tooltipLines.add(Component.literal("§6[⚙ " + Component.translatable("gui.gtcalcboard.port.auxiliary_output").getString() + addonText + "] §f" + out.getDisplayName()));
            } else {
                tooltipLines.add(Component.literal("§a[» " + Component.translatable("gui.gtcalcboard.output").getString() + "] §f" + out.getDisplayName()));
            }
            if (widget.getNode().isOutputPortVoided(outIdx)) {
                tooltipLines.add(Component.literal("§d[∅] §d" + Component.translatable("gui.gtcalcboard.tooltip.voided_port").getString()));
            }

            String prodDisplay = Board.formatPortRate(stats.requiredOrProducedRate(), out, showExact, hiddenRef);
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.production").getString() + ": §f" + prodDisplay));

            appendOutputPortStats(tooltipLines, stats, out, showExact, hiddenRef);

            appendOutputChanceInfo(tooltipLines, node, out, outIdx);

            if (ApiStorage.getInstance().isShowDebugInfo()) {
                tooltipLines.add(Component.literal("§8§m------------------------"));
                tooltipLines.add(Component.literal("§7[Debug] §8Port: §fOutput #" + outIdx));
                if (out.getId() != null) {
                    tooltipLines.add(Component.literal("§7[Debug] §8ID: §7" + out.getId()));
                }
            }

            if (hiddenRef[0]) {
                tooltipLines.add(Component.literal("§7[Shift]: §8" + Component.translatable("gui.gtcalcboard.tooltip.shift_exact").getString()));
            }
            tooltipLines.add(Component.literal("§7[Drag]: §f" + Component.translatable("gui.gtcalcboard.tooltip.drag_connect").getString()));
            tooltipLines.add(Component.literal("§e[Shift+Drag]: §a⚡ " + Component.translatable("gui.gtcalcboard.tooltip.shift_auto_ratio").getString()));
            tooltipLines.add(Component.literal("§e[Ctrl+Click]: §b🎯 " + Component.translatable("gui.gtcalcboard.tooltip.port_target_rate").getString()));
            tooltipLines.add(Component.literal("§c[Right-Click]: §7" + Component.translatable("gui.gtcalcboard.tooltip.right_click_hide").getString()));
            tooltipLines.add(Component.literal("§d[Ctrl/Alt+Right-Click]: §f" + Component.translatable("gui.gtcalcboard.tooltip.alt_right_click_void").getString()));
            tooltipLines.add(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.tooltip.recipes_uses")));
            Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        private static void appendInputChanceInfo(List<Component> tooltipLines, ApiModelNode node, ApiModelRecipe.Stack in, int inIdx) {
            double effChance = node != null ? node.getEffectiveInputChance(inIdx) : in.getChance();
            if (effChance >= 1.0 && in.getChance() >= 1.0 && Math.abs(in.getTierChanceBoost()) <= 0.00001) {
                return;
            }

            String chanceLabel = Component.translatable("gui.gtcalcboard.chance").getString().replace("%s%%", "").replace(":", "").trim();
            if (effChance <= 0.0) {
                tooltipLines.add(Component.literal("§c⚠ " + chanceLabel + ": 0%"));
                return;
            }

            if (Math.abs(in.getTierChanceBoost()) > 0.00001) {
                int tierDelta = node != null ? node.getTierDelta() : 0;
                if (tierDelta > 0 && Math.abs(effChance - in.getChance()) > 0.0001) {
                    tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§e%s: %.1f%% §7(%+.1f%%/Tier §a→ %.1f%%§7)",
                            chanceLabel,
                            in.getChance() * 100.0,
                            in.getTierChanceBoost() * 100.0,
                            effChance * 100.0)));
                } else {
                    tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§e%s: %.1f%% §7(%+.1f%%/Tier)",
                            chanceLabel,
                            in.getChance() * 100.0,
                            in.getTierChanceBoost() * 100.0)));
                }
                return;
            }

            tooltipLines.add(Component.literal("§e").append(Component.translatable("gui.gtcalcboard.chance", String.format(Locale.ROOT, "%.1f", effChance * 100.0))));
        }

        private static void appendOutputChanceInfo(List<Component> tooltipLines, ApiModelNode node, ApiModelRecipe.Stack out, int outIdx) {
            double effChance = node != null ? node.getEffectiveOutputChance(outIdx) : out.getChance();
            if (effChance >= 1.0 && out.getChance() >= 1.0 && Math.abs(out.getTierChanceBoost()) <= 0.00001) {
                return;
            }

            String chanceLabel = Component.translatable("gui.gtcalcboard.chance").getString().replace("%s%%", "").replace(":", "").trim();
            if (effChance <= 0.0) {
                if (node != null && node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                    tooltipLines.add(Component.literal("§c⚠ " + chanceLabel + ": 0% (Steam Mode: No Byproducts)"));
                } else if (node != null && CompatGregtechPower.isMaceratorNode(node)) {
                    var reqTier = (node.getRecipeTier() != null && node.getRecipeTier().ordinal() > com.gtceu.calcboard.ApiModelTypes.Voltage.HV.ordinal())
                            ? node.getRecipeTier()
                            : com.gtceu.calcboard.ApiModelTypes.Voltage.HV;
                    tooltipLines.add(Component.literal("§c⚠ " + chanceLabel + ": 0% (Requires " + reqTier.getName() + "+)"));
                } else {
                    tooltipLines.add(Component.literal("§c⚠ " + chanceLabel + ": 0%"));
                }
                return;
            }

            if (Math.abs(out.getTierChanceBoost()) > 0.00001) {
                int tierDelta = node != null ? node.getTierDelta() : 0;
                if (tierDelta > 0 && Math.abs(effChance - out.getChance()) > 0.0001) {
                    tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§e%s: %.1f%% §7(%+.1f%%/Tier §a→ %.1f%%§7)",
                            chanceLabel,
                            out.getChance() * 100.0,
                            out.getTierChanceBoost() * 100.0,
                            effChance * 100.0)));
                } else {
                    tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§e%s: %.1f%% §7(%+.1f%%/Tier)",
                            chanceLabel,
                            out.getChance() * 100.0,
                            out.getTierChanceBoost() * 100.0)));
                }
                return;
            }

            tooltipLines.add(Component.literal("§e").append(Component.translatable("gui.gtcalcboard.chance", String.format(Locale.ROOT, "%.1f", effChance * 100.0))));
        }

        private static void appendInputPortStats(List<Component> tooltipLines, ApiSolver.PortFlowStats stats, ApiModelRecipe.Stack in, boolean showExact, boolean[] hiddenRef, ApiModelGraph graph, ApiModelNode node, int inIdx) {
            if (!stats.isConnected()) {
                tooltipLines.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.unconnected_raw").getString()));
                return;
            }

            ApiModelNode bufferNode = graph != null ? graph.findConnectedBufferNode(node, inIdx) : null;
            boolean isBuffered = bufferNode != null;

            String supDisplay = Board.formatPortRate(stats.connectedRate(), in, showExact, hiddenRef);
            String percentCol = stats.isBalanced() ? "§a"
                    : (stats.isSteadyStateRecirculating() ? "§b"
                    : (stats.isInputDeficit() ? (isBuffered ? "§e" : "§c")
                    : (stats.isUpstreamThrottled() ? "§3" : "§b")));

            if (stats.isBalanced()) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.supply").getString() + ": " + percentCol + supDisplay + " §7(§a✔ 100%§7)"));
                tooltipLines.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.connected_producers", String.valueOf(stats.connectionCount())).getString()));
                return;
            }

            if (stats.isSteadyStateRecirculating()) {
                appendSteadyStateRecirculatingStats(tooltipLines, stats, in, showExact, hiddenRef, node);
            } else if (stats.isInputDeficit()) {
                appendInputDeficitStats(tooltipLines, stats, in, showExact, hiddenRef, percentCol, supDisplay, isBuffered, bufferNode, graph);
            } else if (stats.isUpstreamThrottled()) {
                appendUpstreamThrottledStats(tooltipLines, stats, in, showExact, hiddenRef, percentCol, supDisplay);
            } else {
                appendInputSurplusStats(tooltipLines, stats, in, showExact, hiddenRef, percentCol, supDisplay);
            }

            tooltipLines.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.connected_producers", String.valueOf(stats.connectionCount())).getString()));
        }

        private static void appendSteadyStateRecirculatingStats(
                List<Component> tooltipLines,
                ApiSolver.PortFlowStats stats,
                ApiModelRecipe.Stack in,
                boolean showExact,
                boolean[] hiddenRef,
                ApiModelNode node
        ) {
            String extDisplay = Board.formatPortRate(stats.externalSupplyRate(), in, showExact, hiddenRef);
            String loopDisplay = Board.formatPortRate(stats.loopSupplyRate(), in, showExact, hiddenRef);
            String totalDisplay = Board.formatPortRate(stats.connectedRate(), in, showExact, hiddenRef);
            String ratedDisplay = Board.formatPortRate(stats.requiredOrProducedRate(), in, showExact, hiddenRef);

            tooltipLines.add(Component.literal("§b[" + Component.translatable("gui.gtcalcboard.tooltip.steady_state_recirculating").getString() + "]"));
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.external_net_feed").getString() + ": §f" + extDisplay));
            tooltipLines.add(Component.literal(String.format(
                    Locale.ROOT,
                    "§7%s: §f%s §7(%s %.1f%%)",
                    Component.translatable("gui.gtcalcboard.tooltip.internal_recirculation").getString(),
                    loopDisplay,
                    Component.translatable("gui.gtcalcboard.tooltip.recirculation_ratio").getString(),
                    stats.recirculationRatio() * 100.0
            )));
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.total_recirculation_throughput").getString() + ": §a" + totalDisplay));
            double effPercent = (node != null ? node.getEfficiency() : (stats.connectedRate() / stats.requiredOrProducedRate())) * 100.0;
            tooltipLines.add(Component.literal(String.format(
                    Locale.ROOT,
                    "§7%s: §e%.1f%% §7(%s: %s)",
                    Component.translatable("gui.gtcalcboard.tooltip.machine_effective_duty").getString(),
                    effPercent,
                    Component.translatable("gui.gtcalcboard.tooltip.rated_capacity").getString(),
                    ratedDisplay
            )));
            tooltipLines.add(Component.literal("§8─────────────────────────"));
            double targetCount = node != null && stats.requiredOrProducedRate() > 0.0001
                    ? Math.round(node.getMachineCount() * (stats.connectedRate() / stats.requiredOrProducedRate()) * 1000.0) / 1000.0
                    : 1.0;
            String countStr = ClientGuiFormat.formatCompactNumber(targetCount);
            tooltipLines.add(Component.translatable("gui.gtcalcboard.tooltip.scale_to_steady_state", countStr));
        }

        private static void appendInputDeficitStats(List<Component> tooltipLines, ApiSolver.PortFlowStats stats, ApiModelRecipe.Stack in, boolean showExact, boolean[] hiddenRef, String percentCol, String supDisplay, boolean isBuffered, ApiModelNode bufferNode, ApiModelGraph graph) {
            if (stats.isUnfedDampedLoop()) {
                tooltipLines.add(Component.literal("§6[" + Component.translatable("gui.gtcalcboard.tooltip.damped_loop_unfed_title").getString() + "]"));
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.damped_loop_unfed_desc").getString()));
                tooltipLines.add(Component.literal(String.format(
                        Locale.ROOT,
                        "§7%s: §e%.1f%% §7(%s)",
                        Component.translatable("gui.gtcalcboard.tooltip.recirculation_ratio").getString(),
                        stats.recirculationRatio() * 100.0,
                        Component.translatable("gui.gtcalcboard.tooltip.damped_loop_deficit_note").getString()
                )));
                tooltipLines.add(Component.literal("§e💡 " + Component.translatable("gui.gtcalcboard.tooltip.damped_loop_unfed_hint").getString()));
                tooltipLines.add(Component.literal("§8─────────────────────────"));
            }

            double deficit = stats.requiredOrProducedRate() - stats.connectedRate();
            double defPercent = (1.0 - stats.getRatio()) * 100.0;
            String defDisplay = Board.formatPortRate(deficit, in, showExact, hiddenRef);

            if (isBuffered && bufferNode != null) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.supply").getString() + ": " + percentCol + supDisplay
                        + String.format(Locale.ROOT, " §7(§e%.1f%% %s§7)", stats.getPercent(), Component.translatable("gui.gtcalcboard.tooltip.fulfilled").getString())));
                tooltipLines.add(Component.literal("§e⏳ " + Component.translatable("gui.gtcalcboard.tooltip.intermittent_duty_cycle", String.format(Locale.ROOT, "%.1f%%", stats.getPercent())).getString()));
                double chargeTime = bufferNode.getJunctionChargeDuration(graph);
                double batchSize = bufferNode.getJunctionBufferSize();
                String chargeStr = String.format(Locale.ROOT, "%.2fs", chargeTime);
                String batchStr = ClientGuiFormat.formatCompactNumber(batchSize);
                tooltipLines.add(Component.literal("§7   " + Component.translatable("gui.gtcalcboard.tooltip.buffer_charge_info", chargeStr, batchStr).getString()));
            } else {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.supply").getString() + ": " + percentCol + supDisplay
                        + String.format(Locale.ROOT, " §7(§c%.1f%% %s§7)", stats.getPercent(), Component.translatable("gui.gtcalcboard.tooltip.fulfilled").getString())));
                tooltipLines.add(Component.literal("§c⚠ " + Component.translatable("gui.gtcalcboard.tooltip.deficit").getString() + ": §c-" + defDisplay
                        + String.format(Locale.ROOT, " §7(-%.1f%%)", defPercent)));
            }
        }

        private static void appendUpstreamThrottledStats(List<Component> tooltipLines, ApiSolver.PortFlowStats stats, ApiModelRecipe.Stack in, boolean showExact, boolean[] hiddenRef, String percentCol, String supDisplay) {
            double effRate = stats.effectiveRate();
            String effDisplay = Board.formatPortRate(effRate, in, showExact, hiddenRef);
            double surplus = Math.max(0.0, stats.connectedRate() - effRate);
            String surDisplay = Board.formatPortRate(surplus, in, showExact, hiddenRef);

            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.supply").getString() + ": " + percentCol + supDisplay
                    + String.format(Locale.ROOT, " §7(§b%.1f%% %s§7)", stats.getPercent(), Component.translatable("gui.gtcalcboard.tooltip.fulfilled").getString())));
            tooltipLines.add(Component.literal("§3↓ " + Component.translatable("gui.gtcalcboard.tooltip.upstream_throttled", effDisplay).getString()));
            if (surplus > 0.0001) {
                tooltipLines.add(Component.literal("§b+ " + Component.translatable("gui.gtcalcboard.tooltip.surplus").getString() + ": §b+" + surDisplay));
            }
        }

        private static void appendInputSurplusStats(List<Component> tooltipLines, ApiSolver.PortFlowStats stats, ApiModelRecipe.Stack in, boolean showExact, boolean[] hiddenRef, String percentCol, String supDisplay) {
            double surplus = Math.max(0.0, stats.connectedRate() - stats.requiredOrProducedRate());
            double surPercent = Math.max(0.0, (stats.getRatio() - 1.0) * 100.0);
            String surDisplay = Board.formatPortRate(surplus, in, showExact, hiddenRef);

            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.supply").getString() + ": " + percentCol + supDisplay
                    + String.format(Locale.ROOT, " §7(§b+%.1f%% %s§7)", stats.getPercent(), Component.translatable("gui.gtcalcboard.tooltip.fulfilled").getString())));
            tooltipLines.add(Component.literal("§b+ " + Component.translatable("gui.gtcalcboard.tooltip.surplus").getString() + ": §b+" + surDisplay
                    + String.format(Locale.ROOT, " §7(+%.1f%%)", surPercent)));
        }

        private static void appendOutputPortStats(List<Component> tooltipLines, ApiSolver.PortFlowStats stats, ApiModelRecipe.Stack out, boolean showExact, boolean[] hiddenRef) {
            if (!stats.isConnected()) {
                tooltipLines.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.unconnected_final").getString()));
                return;
            }

            String demDisplay = Board.formatPortRate(stats.connectedRate(), out, showExact, hiddenRef);
            String percentCol = stats.isBalanced() ? "§a" : (stats.isOutputSurplus() ? "§b" : "§c");

            if (stats.isBalanced()) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.consumed").getString() + ": " + percentCol + demDisplay + " §7(§a✔ 100%§7)"));
                tooltipLines.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.connected_consumers", String.valueOf(stats.connectionCount())).getString()));
                return;
            }

            if (stats.isOutputSurplus()) {
                double surplus = stats.requiredOrProducedRate() - stats.connectedRate();
                double surPercent = (1.0 - stats.getRatio()) * 100.0;
                String surDisplay = Board.formatPortRate(surplus, out, showExact, hiddenRef);

                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.consumed").getString() + ": " + percentCol + demDisplay
                        + String.format(Locale.ROOT, " §7(§b%.1f%% %s§7)", stats.getPercent(), Component.translatable("gui.gtcalcboard.tooltip.consumed_stat").getString())));
                tooltipLines.add(Component.literal("§b+ " + Component.translatable("gui.gtcalcboard.tooltip.surplus").getString() + ": §b+" + surDisplay
                        + String.format(Locale.ROOT, " §7(+%.1f%%)", surPercent)));
            } else {
                double deficit = stats.connectedRate() - stats.requiredOrProducedRate();
                double defPercent = (stats.getRatio() - 1.0) * 100.0;
                String defDisplay = Board.formatPortRate(deficit, out, showExact, hiddenRef);

                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.consumed").getString() + ": " + percentCol + demDisplay
                        + String.format(Locale.ROOT, " §7(§c%.1f%% %s§7)", stats.getPercent(), Component.translatable("gui.gtcalcboard.tooltip.demanded_stat").getString())));
                tooltipLines.add(Component.literal("§c⚠ " + Component.translatable("gui.gtcalcboard.tooltip.deficit").getString() + ": §c-" + defDisplay
                        + String.format(Locale.ROOT, " §7(-%.1f%%)", defPercent)));
            }

            tooltipLines.add(Component.literal("§8" + Component.translatable("gui.gtcalcboard.tooltip.connected_consumers", String.valueOf(stats.connectionCount())).getString()));
        }
    }

    public static final class QuickAdd {

        private QuickAdd() {}

        public static boolean renderQuickAddMarkerTooltips(
                GuiGraphics graphics,
                Font font,
                ClientGuiScreen screen,
                ClientGuiInput canvasHandler,
                double qx,
                double qy,
                double canvasMouseX,
                double canvasMouseY,
                int mouseX,
                int mouseY
        ) {
            var markerHandler = canvasHandler.getQuickAddMarkerHandler();
            boolean inJunctionCol = canvasMouseX >= qx - 21 && canvasMouseX <= qx - 1;

            if (inJunctionCol && markerHandler.hasQuickAddWireContext()) {
                boolean inSub1 = canvasMouseY >= qy - 34 && canvasMouseY <= qy - 14;
                boolean inSub2 = canvasMouseY >= qy - 58 && canvasMouseY <= qy - 38;
                if (inSub1 || inSub2) {
                    renderFlyoutTooltip(graphics, font, screen, markerHandler, inSub1, inSub2, mouseX, mouseY);
                    return true;
                }
            }

            boolean searchHovered = canvasMouseX >= qx - 44 && canvasMouseX <= qx - 24 && canvasMouseY >= qy - 10 && canvasMouseY <= qy + 10;
            boolean junctionHovered = inJunctionCol && canvasMouseY >= qy - 10 && canvasMouseY <= qy + 10;
            boolean frameHovered = canvasMouseX >= qx + 2 && canvasMouseX <= qx + 22 && canvasMouseY >= qy - 10 && canvasMouseY <= qy + 10;
            boolean noteHovered = canvasMouseX >= qx + 25 && canvasMouseX <= qx + 45 && canvasMouseY >= qy - 10 && canvasMouseY <= qy + 10;

            if (searchHovered) {
                Board.renderTooltip(graphics, font, Component.literal("§a? ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_search")), mouseX, mouseY, screen.width, screen.height);
                return true;
            } else if (junctionHovered) {
                Board.renderTooltip(graphics, font, Component.literal("§b↔ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_junction")), mouseX, mouseY, screen.width, screen.height);
                return true;
            } else if (frameHovered) {
                Board.renderTooltip(graphics, font, Component.literal("§d▦ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_frame")), mouseX, mouseY, screen.width, screen.height);
                return true;
            } else if (noteHovered) {
                Board.renderTooltip(graphics, font, Component.literal("§e▪ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_note")), mouseX, mouseY, screen.width, screen.height);
                return true;
            }
            return false;
        }

        private static void renderFlyoutTooltip(
                GuiGraphics graphics,
                Font font,
                ClientGuiScreen screen,
                ClientGuiCanvas.QuickAdd markerHandler,
                boolean inSub1,
                boolean inSub2,
                int mouseX,
                int mouseY
        ) {
            ApiModelNode srcNode = markerHandler.getQuickAddWireSourceNode();
            int portIdx = markerHandler.getQuickAddWirePortIdx();
            boolean isInput = markerHandler.isQuickAddWireInput();
            ApiModelGraph graph = screen.getGraph();
            ApiModelRecipe.Stack stack = markerHandler.getQuickAddWireStack();
            String stackName = stack != null ? stack.getDisplayName() : "Ingredient";
            boolean isFluid = stack != null && stack.isFluid();

            if (isInput) {
                renderInputFlyoutTooltip(graphics, font, screen, srcNode, portIdx, inSub1, inSub2, stackName, isFluid, graph, mouseX, mouseY);
            } else {
                renderOutputFlyoutTooltip(graphics, font, screen, srcNode, portIdx, inSub1, inSub2, stackName, isFluid, graph, mouseX, mouseY);
            }
        }

        private static void renderOutputFlyoutTooltip(
                GuiGraphics graphics,
                Font font,
                ClientGuiScreen screen,
                ApiModelNode srcNode,
                int portIdx,
                boolean inSub1,
                boolean inSub2,
                String stackName,
                boolean isFluid,
                ApiModelGraph graph,
                int mouseX,
                int mouseY
        ) {
            ApiSolver.PortFlowStats stats = (graph != null && srcNode != null) ? graph.getOutputPortStats(srcNode, portIdx) : null;
            double surplus = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;

            if (surplus > 0.0001) {
                if (inSub1) {
                    String rateStr = ClientGuiFormat.formatRate(surplus, isFluid);
                    Board.renderTooltip(graphics, font, Component.literal("§6↓ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_drain", stackName, rateStr)), mouseX, mouseY, screen.width, screen.height);
                } else if (inSub2) {
                    Board.renderTooltip(graphics, font, Component.literal("§d✕ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_void_sink", stackName)), mouseX, mouseY, screen.width, screen.height);
                }
            } else if (inSub1) {
                Board.renderTooltip(graphics, font, Component.literal("§d✕ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_void_sink", stackName)), mouseX, mouseY, screen.width, screen.height);
            }
        }

        private static void renderInputFlyoutTooltip(
                GuiGraphics graphics,
                Font font,
                ClientGuiScreen screen,
                ApiModelNode srcNode,
                int portIdx,
                boolean inSub1,
                boolean inSub2,
                String stackName,
                boolean isFluid,
                ApiModelGraph graph,
                int mouseX,
                int mouseY
        ) {
            ApiSolver.PortFlowStats stats = (graph != null && srcNode != null) ? graph.getInputPortStats(srcNode, portIdx) : null;
            double deficit = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;

            if (deficit > 0.0001) {
                if (inSub1) {
                    String rateStr = ClientGuiFormat.formatRate(deficit, isFluid);
                    Board.renderTooltip(graphics, font, Component.literal("§a↑ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_supply", stackName, rateStr)), mouseX, mouseY, screen.width, screen.height);
                } else if (inSub2) {
                    Board.renderTooltip(graphics, font, Component.literal("§b∞ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_infinite", stackName)), mouseX, mouseY, screen.width, screen.height);
                }
            } else if (inSub1) {
                Board.renderTooltip(graphics, font, Component.literal("§b∞ ").append(Component.translatable("gui.gtcalcboard.tooltip.quick_infinite", stackName)), mouseX, mouseY, screen.width, screen.height);
            }
        }
    }

    public static final class Reroute {

        private Reroute() {}

        public static boolean renderRerouteTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiNode widget, ApiModelGraph graph, int mouseX, int mouseY) {
            if (!widget.getNode().isReroute()) {
                return false;
            }

            List<Component> tooltipLines = new ArrayList<>();
            ApiModelNode rNode = widget.getNode();
            ApiModelRecipe.Stack rStack = !rNode.getInputs().isEmpty() ? rNode.getInputs().get(0) : null;

            if (rStack == null) {
                String name = rNode.hasCustomName() ? rNode.getName() : Component.translatable("gui.gtcalcboard.tooltip.reroute_junction").getString();
                tooltipLines.add(Component.literal("§6↔ §f" + name));
                Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
                return true;
            }

            boolean hasIncoming = graph != null && graph.getConnections().stream().anyMatch(e -> e.toNodeId().equals(rNode.getId()) && e.inputIndex() == 0);
            double upstreamSupply = calculateRerouteSupply(rNode, graph, hasIncoming);
            double downstreamDemand = graph != null ? ApiSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, rNode, 0, null) : 0.0;
            double downstreamEffDemand = graph != null ? ApiSolverLinear.Matrix.calculateTotalConnectedPortEffectiveDemand(graph, rNode, 0) : downstreamDemand;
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

            appendRerouteHeader(rNode, rStack, isInputSource, tooltipLines);
            appendRerouteBatchBuffer(rNode, rStack, graph, tooltipLines);
            appendRerouteFlowRates(rNode, rStack, graph, upstreamSupply, downstreamDemand, downstreamEffDemand, hasSupply, isInputSource, tooltipLines);
            appendRerouteTargetBatch(rNode, rStack, graph, upstreamSupply, downstreamDemand, isInputSource, tooltipLines);
            appendCrossPageDetails(rNode, graph, tooltipLines);

            Board.renderComponentTooltip(graphics, font, tooltipLines, mouseX, mouseY, screen.width, screen.height);
            return true;
        }

        public static double calculateRerouteSupply(ApiModelNode rNode, ApiModelGraph graph, boolean hasIncoming) {
            return ApiSolverWorkspace.calculateJunctionProduction(rNode, graph);
        }

        private static void appendRerouteHeader(ApiModelNode rNode, ApiModelRecipe.Stack rStack, boolean isInputSource, List<Component> tooltipLines) {
            String mainName = rNode.hasCustomName() ? rNode.getName() : rStack.getDisplayName();
            String subLabel = rNode.hasCustomName() ? rStack.getDisplayName() : Component.translatable("gui.gtcalcboard.tooltip.reroute_junction").getString();
            if (!rNode.hasTargetBatch()) {
                tooltipLines.add(Component.literal("§6↔ §f" + mainName + " §7(" + subLabel + ")"));
                return;
            }
            String titleKey = isInputSource ? "gui.gtcalcboard.dt.tooltip.title" : "gui.gtcalcboard.eta.tooltip.title";
            String icon = isInputSource ? "§b«" : "§6⌖";
            tooltipLines.add(Component.literal(icon + " §f" + Component.translatable(titleKey).getString() + " §7(" + mainName + "§7)"));
        }

        private static void appendRerouteBatchBuffer(ApiModelNode rNode, ApiModelRecipe.Stack rStack, ApiModelGraph graph, List<Component> tooltipLines) {
            if (!rNode.isJunctionBuffer()) return;
            double bufSize = rNode.getJunctionBufferSize();
            double chargeSec = rNode.getJunctionChargeDuration(graph);
            String sizeStr = ClientGuiFormat.formatBatchAmount(bufSize, rStack != null && rStack.isFluid());
            tooltipLines.add(Component.literal("§d📦 " + Component.translatable("gui.gtcalcboard.junction.mode_buffer").getString() + ": §f" + sizeStr));
            if (chargeSec > 0.0) {
                String durStr = String.format("%.2fs", chargeSec);
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.junction.charge_duration", "§e" + durStr).getString()));
            }
        }

        private static void appendRerouteFlowRates(
                ApiModelNode rNode,
                ApiModelRecipe.Stack rStack,
                ApiModelGraph graph,
                double upstreamSupply,
                double downstreamDemand,
                double downstreamEffDemand,
                boolean hasSupply,
                boolean isInputSource,
                List<Component> tooltipLines
        ) {
            if (rNode.isFixedDrain()) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.junction.supply_mode.fixed_drain").getString() + ": §c-" + ClientGuiFormat.formatRate(rNode.getExternalDrainRate(), rStack)));
            }
            if (rNode.getAllocatedExportRate() > 0.0) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.junction.tooltip.cross_page_export").getString() + ": §c-" + ClientGuiFormat.formatRate(rNode.getAllocatedExportRate(), rStack)));
            }
            if (hasSupply) {
                String supStr = Double.isInfinite(upstreamSupply) ? "∞" : ("+" + ClientGuiFormat.formatRate(upstreamSupply, rStack));
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.supply").getString() + ": §a" + supStr));
            }
            if (downstreamDemand > 0.0001 && !rNode.isFixedDrain()) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.tooltip.demand").getString() + ": §c-" + ClientGuiFormat.formatRate(downstreamDemand, rStack)));
            }
            if (downstreamEffDemand < downstreamDemand - 0.001 && !rNode.isFixedDrain()) {
                tooltipLines.add(Component.literal("§3↓ " + Component.translatable("gui.gtcalcboard.tooltip.upstream_throttled", ClientGuiFormat.formatRate(downstreamEffDemand, rStack)).getString()));
            }

            double netSurplus = upstreamSupply - downstreamEffDemand;
            if (hasSupply && downstreamDemand > 0.0001) {
                appendBalancedRateLine(upstreamSupply, netSurplus, rStack, tooltipLines);
                return;
            }
            if (isInputSource) {
                double actualDrainRate = ApiSolverEta.calculateNetOutflowRate(graph, rNode);
                double displayDrain = actualDrainRate > 0.0001 ? actualDrainRate : downstreamDemand;
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.dt.tooltip.rate").getString() + ": §e-" + ClientGuiFormat.formatRate(displayDrain, rStack) + " §7(" + Component.translatable("gui.gtcalcboard.tooltip.unconnected_raw").getString() + ")"));
                return;
            }
            if (hasSupply) {
                String supStr = Double.isInfinite(upstreamSupply) ? "∞" : ("+" + ClientGuiFormat.formatRate(upstreamSupply, rStack));
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.rate").getString() + ": §a" + supStr));
                return;
            }
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.rate").getString() + ": §70/s"));
        }

        private static void appendBalancedRateLine(double upstreamSupply, double netSurplus, ApiModelRecipe.Stack rStack, List<Component> tooltipLines) {
            if (Double.isInfinite(upstreamSupply)) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.rate").getString() + ": §b+∞ §7(" + Component.translatable("gui.gtcalcboard.tooltip.surplus").getString() + ")"));
                return;
            }
            if (Math.abs(netSurplus) < 0.0001) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.rate").getString() + ": §a✔ " + Component.translatable("gui.gtcalcboard.tooltip.supply").getString() + " = " + Component.translatable("gui.gtcalcboard.tooltip.demand").getString()));
                return;
            }
            if (netSurplus > 0) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.rate").getString() + ": §b+" + ClientGuiFormat.formatRate(netSurplus, rStack) + " §7(" + Component.translatable("gui.gtcalcboard.tooltip.surplus").getString() + ")"));
                return;
            }
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.rate").getString() + ": §c-" + ClientGuiFormat.formatRate(-netSurplus, rStack) + " §7(" + Component.translatable("gui.gtcalcboard.tooltip.deficit").getString() + ")"));
        }

        private static void appendRerouteTargetBatch(ApiModelNode rNode, ApiModelRecipe.Stack rStack, ApiModelGraph graph, double upstreamSupply, double downstreamDemand, boolean isInputSource, List<Component> tooltipLines) {
            if (!rNode.hasTargetBatch()) {
                tooltipLines.add(Component.literal("§8§m------------------------"));
                tooltipLines.add(Component.literal("§e" + Component.translatable("gui.gtcalcboard.eta.tooltip.click_set").getString()));
                return;
            }

            double targetAmount = rNode.getTargetBatchAmount();
            String goalStr = ClientGuiFormat.formatBatchAmount(targetAmount, rStack.isFluid());
            String targetKey = isInputSource ? "gui.gtcalcboard.dt.tooltip.target" : "gui.gtcalcboard.eta.tooltip.target";
            tooltipLines.add(Component.literal("§7" + Component.translatable(targetKey).getString() + ": §e" + goalStr));

            if (isInputSource) {
                appendRerouteDepletionTime(graph, rNode, targetAmount, tooltipLines);
            } else {
                appendRerouteEstimatedTime(graph, rNode, targetAmount, upstreamSupply, downstreamDemand, tooltipLines);
            }

            tooltipLines.add(Component.literal("§8§m------------------------"));
            tooltipLines.add(Component.literal("§e" + Component.translatable("gui.gtcalcboard.eta.tooltip.click_edit").getString()));
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.shift_reset").getString()));
        }

        private static void appendRerouteDepletionTime(ApiModelGraph graph, ApiModelNode rNode, double targetAmount, List<Component> tooltipLines) {
            double drainRate = ApiSolverEta.calculateNetOutflowRate(graph, rNode);
            double depletionSec = ApiSolverEta.calculateDepletionTime(graph, rNode, targetAmount, drainRate);
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.dt.tooltip.duration").getString() + ": §b" + ClientGuiFormat.formatETA(depletionSec)));
        }

        private static void appendRerouteEstimatedTime(ApiModelGraph graph, ApiModelNode rNode, double targetAmount, double upstreamSupply, double downstreamDemand, List<Component> tooltipLines) {
            double netSurplus = upstreamSupply - downstreamDemand;
            double effectiveRate = upstreamSupply > 0.0001 ? (netSurplus > 0.0001 ? netSurplus : upstreamSupply) : 0.0;
            double etaSec = ApiSolverEta.calculateETA(graph, rNode, targetAmount, effectiveRate);
            tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.duration").getString() + ": §b" + ClientGuiFormat.formatETA(etaSec)));

            double totalEU = ApiSolverEta.calculateTotalEnergyForBatch(graph, rNode, targetAmount);
            if (totalEU > 0) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.eta.tooltip.total_energy").getString() + ": §e" + ClientGuiFormat.formatCompactNumber(totalEU) + " EU"));
            }
        }

        private static void appendCrossPageDetails(ApiModelNode rNode, ApiModelGraph graph, List<Component> tooltipLines) {
            if (rNode.isLinkedJunction()) {
                appendLinkedSourceDetails(rNode, graph, tooltipLines);
            }
            if (!rNode.getExportTargets().isEmpty()) {
                appendExportTargetsDetails(rNode, tooltipLines);
            }
        }

        private static void appendLinkedSourceDetails(ApiModelNode rNode, ApiModelGraph graph, List<Component> tooltipLines) {
            String srcPageId = rNode.getLinkedSourcePageId();
            String srcNodeId = rNode.getLinkedSourceNodeId();
            ApiStoragePages.Page srcPage = (srcPageId != null && !srcPageId.isEmpty()) ? ApiStorage.PageRegistry.resolvePage(srcPageId) : null;
            ApiModelNode srcNode = (srcPage != null && srcNodeId != null) ? srcPage.getGraph().findNodeById(srcNodeId) : null;

            if (srcPage == null || srcNode == null) {
                tooltipLines.add(Component.literal("§c\u26A0 " + Component.translatable("gui.gtcalcboard.junction.badge_broken_link").getString()));
            } else {
                String pageName = srcPage.getName() != null && !srcPage.getName().isEmpty() ? srcPage.getName() : srcPageId;
                String nodeName = srcNode.getName() != null && !srcNode.getName().isEmpty() ? srcNode.getName() : srcNodeId;
                tooltipLines.add(Component.literal("§b\uD83D\uDD17 " + Component.translatable("gui.gtcalcboard.junction.source_page_label").getString() + ": §f" + pageName));
                tooltipLines.add(Component.literal("§7   " + Component.translatable("gui.gtcalcboard.junction.source_junction_label").getString() + ": §f" + nodeName));
                int reqPri = ApiSolverWorkspace.getOutgoingMaxPriority(graph, rNode);
                if (reqPri > 0) {
                    tooltipLines.add(Component.literal("§7   " + Component.translatable("gui.gtcalcboard.junction.priority_label").getString() + ": §e[P" + reqPri + "]"));
                }
                appendSourceMetricsLines(srcPage, srcNode, rNode, tooltipLines);
                tooltipLines.add(Component.literal("§e   " + Component.translatable("gui.gtcalcboard.junction.click_to_jump").getString()));
            }

            ApiSolverWorkspace.WorkspaceFlowResult flowResult = ApiSolverWorkspace.getLastResult();
            if (flowResult != null && flowResult.isCircular(rNode.getId())) {
                tooltipLines.add(Component.literal("§d\u26A0 " + Component.translatable("gui.gtcalcboard.junction.badge_circular_loop").getString()));
            }
        }

        private static void appendSourceMetricsLines(ApiStoragePages.Page srcPage, ApiModelNode srcNode, ApiModelNode rNode, List<Component> tooltipLines) {
            ApiSolverWorkspace.SourceJunctionMetrics metrics = ApiSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode);
            ApiModelRecipe.Stack rStack = srcNode.getRerouteIngredient() != null ? srcNode.getRerouteIngredient() : rNode.getRerouteIngredient();

            String prodStr = Double.isInfinite(metrics.totalProduction()) ? "∞" : ("+" + ClientGuiFormat.formatRate(metrics.totalProduction(), rStack));
            String usageStr = "-" + ClientGuiFormat.formatRate(metrics.totalUsage(), rStack);
            String surplusStr = formatSurplusString(metrics.availableSurplus(), rStack);

            tooltipLines.add(Component.literal("§7   ├ " + Component.translatable("gui.gtcalcboard.junction.source_total_production", "§a" + prodStr).getString()));
            tooltipLines.add(Component.literal("§7   ├ " + Component.translatable("gui.gtcalcboard.junction.source_total_usage", "§c" + usageStr).getString()));
            tooltipLines.add(Component.literal("§7   └ " + Component.translatable("gui.gtcalcboard.junction.source_available_surplus", surplusStr).getString()));
        }

        private static String formatSurplusString(double surplus, ApiModelRecipe.Stack rStack) {
            if (Double.isInfinite(surplus)) {
                return "§b+∞";
            }
            if (surplus > 0.0001) {
                return "§a+" + ClientGuiFormat.formatRate(surplus, rStack);
            }
            return "§70/s";
        }

        private static void appendExportTargetsDetails(ApiModelNode rNode, List<Component> tooltipLines) {
            tooltipLines.add(Component.literal("§6── " + Component.translatable("gui.gtcalcboard.junction.export_targets_header").getString() + " ──"));
            for (ApiModelPorts.CrossPageTarget target : rNode.getExportTargets()) {
                ApiStoragePages.Page targetPage = ApiStorage.PageRegistry.resolvePage(target.targetPageId());
                String pName = targetPage != null && targetPage.getName() != null ? targetPage.getName() : target.targetPageId();
                String capStr = target.fixedLimit() > 0 ? String.format(java.util.Locale.ROOT, " (Cap: %.1f)", target.fixedLimit()) : "";
                tooltipLines.add(Component.literal("§7→ §f" + pName + " §e[P" + target.priority() + "]" + capStr));
            }
        }
    }
}
