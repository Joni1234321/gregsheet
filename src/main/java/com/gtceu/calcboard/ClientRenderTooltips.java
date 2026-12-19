package com.gtceu.calcboard;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.opengl.GL11;
import com.gtceu.calcboard.ClientGui.Theme;

public final class ClientRenderTooltips {
    private ClientRenderTooltips() {}

    private static String tr(String key, Object... args) {
        return ClientDialog.text(key, args);
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.1f%%", value);
    }

    /**
     * The lines of a tooltip. The first is drawn in TEXT and the rest in MUTED,
     * so only a line that means something else is given a colour here.
     */
    static final class Tip extends ArrayList<Component> {

        static Component colored(int color, String text) {
            return Component.literal(text).withStyle(s -> s.withColor(color));
        }

        Tip line(String text) {
            add(Component.literal(text));
            return this;
        }

        Tip line(int color, String text) {
            add(colored(color, text));
            return this;
        }

        /** "Label: value", with the value brighter than its label. */
        Tip value(String label, String value) {
            return value(label, Theme.TEXT, value, "");
        }

        Tip value(String label, int color, String value, String after) {
            add(Component.literal(label + (label.endsWith(":") ? " " : ": ")).append(colored(color, value)).append(after));
            return this;
        }

        Tip hint(String text) {
            return line(Theme.FAINT, text);
        }

        /** A key or click and what it does. */
        Tip keys(String keys, String does) {
            return hint(keys + ": " + does);
        }

        Tip debug(String label, Object value) {
            return hint("[Debug] " + label + ": " + value);
        }

        /** Why a machine can't run. */
        Tip problems(List<Component> warnings) {
            line(Theme.PROBLEM, "⚠ " + tr("gui.gtcalcboard.node_warning.inactive"));
            for (Component w : warnings) line(Theme.PROBLEM, w.getString());
            return this;
        }
    }

    private static boolean show(GuiGraphics graphics, Font font, ClientGuiScreen screen, List<Component> lines, int mouseX, int mouseY) {
        Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screen.width, screen.height);
        return true;
    }

    private static boolean show(GuiGraphics graphics, Font font, ClientGuiScreen screen, String text, int mouseX, int mouseY) {
        return show(graphics, font, screen, List.of(Component.literal(text)), mouseX, mouseY);
    }

    public static final class Board {

        private Board() {}

        /** Draws a tooltip beside the mouse, kept inside the (possibly scaled) board area. */
        public static void renderComponentTooltip(GuiGraphics graphics, Font font, List<Component> lines, int mouseX, int mouseY, int screenWidth, int screenHeight) {
            if (lines.isEmpty()) return;
            // Text with line breaks becomes several lines.
            List<Component> shown = new ArrayList<>(lines.size());
            for (Component line : lines) {
                String text = line.getString();
                if (text.contains("\n")) {
                    for (String part : text.split("\n")) shown.add(Component.literal(part).withStyle(line.getStyle()));
                } else {
                    shown.add(line);
                }
            }
            int textW = 0;
            for (Component line : shown) textW = Math.max(textW, font.width(line));

            int w = textW + 10;
            int h = shown.size() * 10 + (shown.size() > 1 ? 9 : 7);
            int x = mouseX + 10;
            if (x + w > screenWidth) x = Math.max(4, mouseX - 10 - w);
            int y = Math.max(4, Math.min(mouseY - 14, screenHeight - h));

            graphics.flush();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest();
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, 1400.0f);
            graphics.fill(x, y, x + w, y + h, Theme.PANEL);
            graphics.renderOutline(x, y, w, h, Theme.LINE);
            for (int i = 0; i < shown.size(); i++) {
                graphics.drawString(font, shown.get(i), x + 5, y + 4 + i * 10 + (i > 0 ? 2 : 0), i == 0 ? Theme.TEXT : Theme.MUTED, false);
            }
            graphics.pose().popPose();
            graphics.flush();
            RenderSystem.enableDepthTest();
        }

        public static void renderComponentTooltip(GuiGraphics graphics, Font font, List<Component> lines, int mouseX, int mouseY) {
            var transform = ClientGuiScreen.getCurrentTransform();
            boolean scaled = transform != null && transform.isScaled();
            renderComponentTooltip(graphics, font, lines, mouseX, mouseY,
                    scaled ? transform.virtualWidth : graphics.guiWidth(), scaled ? transform.virtualHeight : graphics.guiHeight());
        }

        public static void renderTooltip(GuiGraphics graphics, Font font, Component component, int mouseX, int mouseY, int screenWidth, int screenHeight) {
            renderComponentTooltip(graphics, font, List.of(component), mouseX, mouseY, screenWidth, screenHeight);
        }

        public static void renderTooltip(GuiGraphics graphics, Font font, Component component, int mouseX, int mouseY) {
            renderComponentTooltip(graphics, font, List.of(component), mouseX, mouseY);
        }

        /** The board's tooltip for whatever is under the mouse: a card part, the drag hint, a box, note, or wire. */
        public static void renderTooltips(ClientGuiScreen screen, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);
            CoreModelGraph graph = screen.getGraph();
            List<ClientGuiCard> nodeWidgets = screen.nodeWidgets;

            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard widget = nodeWidgets.get(i);
                if (graph != null && graph.isNodeInFoldedOrEmbeddedFrame(widget.node.id)) continue;
                if (widget.isPointInside(canvasMouseX, canvasMouseY)
                        && renderWidgetHoverAction(screen, graphics, font, widget, graph, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                    return;
                }
            }
            if (!renderCanvasHandlerTooltips(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                renderWireTooltip(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY);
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
            var b = widget.getLayoutBounds();
            String key = b.closeBtnBounds.contains(cx, cy) ? "gui.gtcalcboard.tooltip.remove_node"
                    : b.targetBtnBounds.contains(cx, cy) ? "gui.gtcalcboard.tooltip.target_base"
                    : b.flipBtnBounds.contains(cx, cy) ? (widget.node.isFlipped ? "gui.gtcalcboard.flip_direction.right_to_left" : "gui.gtcalcboard.flip_direction.left_to_right")
                    : b.expandBtnBounds.contains(cx, cy) ? "gui.gtcalcboard.tooltip.expand_module"
                    : b.switchBtnBounds.contains(cx, cy) ? "gui.gtcalcboard.switch_recipe.button" : null;
            return key != null && show(graphics, font, screen, tr(key), mouseX, mouseY);
        }

        private static boolean renderInactiveHeaderTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, CoreModelGraph graph, double cx, double cy, int mouseX, int mouseY) {
            if (!widget.getLayoutBounds().isHeaderHovered(cx, cy) || widget.node.role.isOperational(graph)) return false;
            return show(graphics, font, screen, new Tip().problems(widget.node.getOperationalWarnings(graph)), mouseX, mouseY);
        }

        /** The machine in the middle of the card: its name, power, notes, and how to switch it. */
        private static boolean renderMachineIconTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            if (!widget.getLayoutBounds().machineIconBounds.contains(cx, cy)) {
                return false;
            }
            CoreModelNode n = widget.node;
            CoreModelGraph graph = screen.getGraph();
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(n);
            Tip tip = new Tip().line(n.getMachineDisplayName());
            if (n.isMultiblock()) tip.line(tr("gui.gtcalcboard.tooltip.multiblock_structure"));
            if (!n.role.isOperational(graph)) tip.problems(n.getOperationalWarnings(graph));
            tip.addAll(adapter.buildEnergyTooltip(n));
            for (CoreModelProps.Badge badge : CoreModelProps.Badges.getBadgesForNode(n, graph)) tip.line(badge.text());
            tip.hint(tr("gui.gtcalcboard.tooltip.switch_machine_hint"));
            if (CoreStorage.getInstance().isShowDebugInfo()) {
                tip.debug("Node ID", n.id);
                if (n.getRecipeCategoryId() != null) tip.debug("Category", n.getRecipeCategoryId());
                tip.debug("Adapter", adapter.getClass().getSimpleName() + " (Priority " + adapter.getPriority() + ")");
                if (n.getMachineIcon() != null) tip.debug("Machine Icon", n.getMachineIcon());
            }
            return show(graphics, font, screen, tip, mouseX, mouseY);
        }

        private static boolean renderCanvasHandlerTooltips(ClientGuiScreen screen, GuiGraphics graphics, Font font, double cx, double cy, int mouseX, int mouseY) {
            ClientGuiInput canvasHandler = screen.canvasHandler;
            if (canvasHandler == null) return false;

            if (canvasHandler.ctx.wires.wireStartNode != null) {
                return renderSharedFrameWireDragTooltip(screen, graphics, font, cx, cy, mouseX, mouseY)
                        || show(graphics, font, screen, tr(Screen.hasShiftDown() ? "gui.gtcalcboard.tooltip.wire_mode_shift" : "gui.gtcalcboard.tooltip.wire_mode_normal"), mouseX, mouseY);
            }

            if (mouseY >= screen.getHeaderBottomY()) {
                if (canvasHandler.ctx.quickAdd.hasQuickAddMarker() && QuickAdd.renderQuickAddMarkerTooltips(graphics, font, screen, canvasHandler,
                        canvasHandler.ctx.quickAdd.quickAddMarkerCanvasX, canvasHandler.ctx.quickAdd.quickAddMarkerCanvasY, cx, cy, mouseX, mouseY)) {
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
                if (f == null || !f.isSharedMachineFrame || !f.isPointInside(cx, cy)) continue;
                if (f.poolViewMode == CoreModelTypes.PoolView.EMBEDDED_PANEL && ClientRenderBox.Panel.findHoveredEmbeddedPort(graph, cx, cy) != null) {
                    return false;
                }
                Tip tip = new Tip().line(tr("gui.gtcalcboard.frame.tooltip_add_recipe"));
                if (Screen.hasShiftDown()) tip.line(tr("gui.gtcalcboard.tooltip.wire_mode_shift"));
                return show(graphics, font, screen, tip, mouseX, mouseY);
            }
            return false;
        }

        private static void renderWireTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, double cx, double cy, int mouseX, int mouseY) {
            if (mouseY < screen.getHeaderBottomY()) return;
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return;
            CoreModelGraph.ConnectionEdge edge = screen.wireRenderer.findHoveredWire(cx, cy, 8.0);
            if (edge == null) return;

            CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
            CoreModelNode toNode = graph.findNodeById(edge.toNodeId());
            if (fromNode == null || toNode == null) return;

            Tip tip = new Tip().line(fromNode.getMachineDisplayName() + " → " + toNode.getMachineDisplayName());

            // The junction's ingredient, else the wire's output slot, else its input slot.
            CoreModelRecipe.Stack stack;
            if (fromNode.isJunction() && fromNode.getRerouteIngredient() != null) {
                stack = fromNode.getRerouteIngredient();
            } else if (edge.outputIndex() >= 0 && edge.outputIndex() < fromNode.outputs.size()) {
                stack = fromNode.outputs.get(edge.outputIndex());
            } else if (edge.inputIndex() >= 0 && edge.inputIndex() < toNode.inputs.size()) {
                stack = toNode.inputs.get(edge.inputIndex());
            } else {
                stack = null;
            }
            if (stack != null) tip.line(Theme.TEXT, stack.getDisplayName());

            double flow = CoreSolverEdges.getEdgeAllocatedFlow(graph, edge, null);
            double demand = !toNode.isVoidSink() ? CoreSolverEdges.getConnectedConsumerDemand(graph, toNode, edge.inputIndex()) : 0.0;
            String flowLabel = tr("gui.gtcalcboard.tooltip.allocated_flow");
            if (demand > 0.0001) {
                // Not red when short: other wires may feed the rest of the slot.
                tip.value(flowLabel, flow >= demand - 0.0001 ? Theme.POWER : Theme.TEXT, ClientGuiFormat.formatRate(flow, stack),
                        " / " + ClientGuiFormat.formatRate(demand, stack) + " (" + percent(Math.min(100.0, flow / demand * 100.0)) + ")");
            } else {
                tip.value(flowLabel, ClientGuiFormat.formatRate(flow, stack));
            }

            tip.line(edge.priority() > 0 ? tr("gui.gtcalcboard.tooltip.wire_priority", edge.priority()) : tr("gui.gtcalcboard.tooltip.wire_priority_default"));
            if ((fromNode.isJunction() && fromNode.getJunctionSplitMode() == CoreModelTypes.SplitMode.WEIGHTED) || Math.abs(edge.weight() - 1.0) > 0.0001) {
                tip.line(tr("gui.gtcalcboard.tooltip.wire_weight", formatWeight(edge.weight())));
            }
            if (edge.hasFixedLimit()) {
                tip.value(tr("gui.gtcalcboard.junction.fixed_limit"), ClientGuiFormat.formatRate(edge.fixedFlowLimit(), stack));
            }
            tip.hint(tr("gui.gtcalcboard.tooltip.wire_scroll_priority_hint"));
            show(graphics, font, screen, tip, mouseX, mouseY);
        }

        private static String formatWeight(double weight) {
            if (!Double.isFinite(weight) || weight < 0.0) return "1";
            if (weight == Math.floor(weight)) {
                return String.valueOf((long) weight);
            }
            return String.format(Locale.ROOT, "%.2f", weight).replaceAll("\\.?0+$", "");
        }
    }

    public static final class BoundaryPin {

        private BoundaryPin() {}

        static boolean renderBoundaryPinTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, CoreModelGraph graph, int mouseX, int mouseY) {
            if (!(widget.node instanceof CoreModelTypes.Ports.BoundaryPin pin)) {
                return false;
            }

            boolean isInput = pin.getDirection() == CoreModelTypes.Ports.BoundaryPin.PinDirection.INPUT;
            CoreModelRecipe.Stack bound = pin.getBoundIngredient();
            if (bound == null) {
                List<CoreModelRecipe.Stack> stacks = isInput ? pin.outputs : pin.inputs;
                bound = !stacks.isEmpty() ? stacks.get(0) : null;
            }

            String supply = tr("gui.gtcalcboard.tooltip.supply");
            String demand = tr("gui.gtcalcboard.tooltip.demand");
            Tip tip = new Tip().line(pin.getPinLabel().isEmpty() ? pin.name : pin.getPinLabel())
                    .line(isInput ? Theme.INPUT : Theme.OUTPUT, tr(isInput ? "gui.gtcalcboard.boundary_pin.input" : "gui.gtcalcboard.boundary_pin.output"));

            if (bound != null) {
                tip.line(Theme.TEXT, bound.getDisplayName());
                tip.value(isInput ? supply : demand, (isInput ? "+" : "-") + ClientGuiFormat.formatRate(bound.amount, bound));

                if (graph != null) {
                    CoreSolver.PortFlowStats stats = isInput ? graph.getOutputPortStats(pin, 0) : graph.getInputPortStats(pin, 0);
                    if (stats == null || !stats.isConnected()) {
                        tip.hint(tr(isInput ? "gui.gtcalcboard.tooltip.unconnected_final" : "gui.gtcalcboard.tooltip.unconnected_raw"));
                    } else {
                        tip.value(isInput ? demand : supply, stats.isBalanced() ? Theme.POWER : Theme.TEXT, ClientGuiFormat.formatRate(stats.connectedRate(), bound),
                                stats.isBalanced() ? " (100%)" : " (" + percent(stats.getPercent()) + ")");
                        tip.hint(tr(isInput ? "gui.gtcalcboard.tooltip.connected_consumers" : "gui.gtcalcboard.tooltip.connected_producers",
                                String.valueOf(stats.connectionCount())));
                    }
                }
            }

            tip.hint(tr("gui.gtcalcboard.boundary_pin.rename_hint"));
            tip.keys("Drag", tr("gui.gtcalcboard.tooltip.drag_connect"));
            if (CoreStorage.getInstance().isShowDebugInfo()) {
                tip.debug("Pin ID", pin.id).debug("Direction", pin.getDirection());
                if (bound != null && bound.id != null) tip.debug("Bound ID", bound.id);
            }
            return show(graphics, font, screen, tip, mouseX, mouseY);
        }
    }

    public static final class NodeControls {

        private NodeControls() {}

        static boolean renderCircuitBadgeTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            var circuitBounds = widget.getLayoutBounds().circuitIconBounds;
            if (circuitBounds.isEmpty() || !circuitBounds.contains(cx, cy)) return false;
            int circuit = widget.node.getCircuitNumber();
            if (circuit < 0) return false;
            return show(graphics, font, screen, new Tip().line(tr("gui.gtcalcboard.circuit_required", circuit))
                    .line(tr("gui.gtcalcboard.circuit_required_desc", circuit)), mouseX, mouseY);
        }

        static boolean renderCountBoxTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            if (!widget.getLayoutBounds().countBoxBounds.contains(cx, cy)) return false;
            return show(graphics, font, screen, new Tip().value(tr("gui.gtcalcboard.count"),
                    String.format(Locale.ROOT, "%,.4f", widget.node.getMachineCount())), mouseX, mouseY);
        }
    }

    public static final class NodePort {

        private NodePort() {}

        /** Formats a slot's rates: short, or short with the exact rate after it while Shift is held. */
        private static final class Rates {
            final CoreModelRecipe.Stack stack;
            final boolean showExact = Screen.hasShiftDown();
            /** Some rate was shortened, so holding Shift shows more. */
            boolean shortened;

            Rates(CoreModelRecipe.Stack stack) {
                this.stack = stack;
            }

            String of(double rate) {
                String compact = ClientGuiFormat.formatRate(rate, stack);
                String exact = ClientGuiFormat.formatExactRate(rate, stack);
                if (compact.equals(exact)) return compact;
                shortened = true;
                return showExact ? compact + " (" + exact + ")" : compact;
            }
        }

        /** Tooltip for a recipe card slot: amounts, how well it is fed or used, chance, and the controls. */
        static boolean renderPortTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, int idx, boolean isInput, int mouseX, int mouseY) {
            CoreModelNode node = widget.node;
            List<CoreModelRecipe.Stack> stacks = isInput ? node.inputs : node.outputs;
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
            Rates rates = new Rates(stack);

            String kind = tr(isInput ? "gui.gtcalcboard.input" : "gui.gtcalcboard.output");
            if (isInput ? node.isAuxiliaryInputPort(idx) : node.isAuxiliaryOutputPort(idx)) {
                CoreModelTypes.Ports.Projected proj = isInput ? node.getProjectedInput(idx) : node.getProjectedOutput(idx);
                kind = tr(isInput ? "gui.gtcalcboard.port.auxiliary_input" : "gui.gtcalcboard.port.auxiliary_output");
                if (proj != null && proj.sourceAddonId() != null && !proj.sourceAddonId().isEmpty()) kind += " - " + proj.sourceAddonId();
            }
            Tip tip = new Tip().line(stack.getDisplayName()).line(isInput ? Theme.INPUT : Theme.OUTPUT, kind);
            if (!isInput && node.portVisibility.isOutputPortVoided(idx)) {
                tip.line(Theme.VOIDED, tr("gui.gtcalcboard.tooltip.voided_port"));
            }
            tip.value(tr(isInput ? "gui.gtcalcboard.tooltip.demand" : "gui.gtcalcboard.tooltip.production"), rates.of(stats.requiredOrProducedRate()));

            if (isInput) {
                appendInputPortStats(tip, stats, rates, graph, node, idx);
            } else {
                appendOutputPortStats(tip, stats, rates);
            }
            appendChanceInfo(tip, node, stack, idx, isInput);

            if (CoreStorage.getInstance().isShowDebugInfo()) {
                tip.debug("Port", (isInput ? "Input #" : "Output #") + idx);
                if (stack.id != null) tip.debug("ID", stack.id);
            }

            if (isInput && stack.hasAlternatives()) {
                tip.keys(tr("gui.gtcalcboard.tooltip.scroll_cycle"), tr("gui.gtcalcboard.tooltip.tag_alts",
                        String.valueOf(stack.alternatives.indexOf(stack.id) + 1), String.valueOf(stack.alternatives.size())));
            }
            if (rates.shortened && !rates.showExact) tip.keys("Shift", tr("gui.gtcalcboard.tooltip.shift_exact"));
            tip.keys("Drag", tr("gui.gtcalcboard.tooltip.drag_connect"));
            tip.keys("Shift+Drag", tr("gui.gtcalcboard.tooltip.shift_auto_ratio"));
            if (!isInput) tip.keys("Ctrl+Click", tr("gui.gtcalcboard.tooltip.port_target_rate"));
            tip.keys("Right-Click", tr("gui.gtcalcboard.tooltip.slot_menu"));
            if (!isInput) tip.keys("Ctrl/Alt+Right-Click", tr("gui.gtcalcboard.tooltip.alt_right_click_void"));
            tip.hint(tr("gui.gtcalcboard.tooltip.recipes_uses"));
            return show(graphics, font, screen, tip, mouseX, mouseY);
        }

        /** Chance line, shown only for chanced slots; per-tier boosts show the base and boosted chance. */
        private static void appendChanceInfo(Tip tip, CoreModelNode node, CoreModelRecipe.Stack stack, int idx, boolean isInput) {
            double effChance = isInput ? node.getEffectiveInputChance(idx) : node.getEffectiveOutputChance(idx);
            boolean boosted = Math.abs(stack.tierChanceBoost) > 0.00001;
            if (effChance >= 1.0 && stack.chance >= 1.0 && !boosted) {
                return;
            }

            if (effChance <= 0.0) {
                String reason = "";
                if (!isInput && node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                    reason = " (Steam Mode: No Byproducts)";
                } else if (!isInput && CompatGregtechPower.isMaceratorNode(node)) {
                    var reqTier = (node.getRecipeTier() != null && node.getRecipeTier().ordinal() > CoreModelTypes.Voltage.HV.ordinal())
                            ? node.getRecipeTier()
                            : CoreModelTypes.Voltage.HV;
                    reason = " (Requires " + reqTier.name + "+)";
                }
                tip.line(Theme.PROBLEM, "⚠ " + tr("gui.gtcalcboard.chance", "0") + reason);
                return;
            }

            String text = tr("gui.gtcalcboard.chance", String.format(Locale.ROOT, "%.1f", (boosted ? stack.chance : effChance) * 100.0));
            if (boosted) {
                text += String.format(Locale.ROOT, " (%+.1f%%/Tier", stack.tierChanceBoost * 100.0);
                if (node.getTierDelta() > 0 && Math.abs(effChance - stack.chance) > 0.0001) text += " → " + percent(effChance * 100.0);
                text += ")";
            }
            tip.line(text);
        }

        /** " (xx.x% stat)" */
        private static String share(CoreSolver.PortFlowStats stats, String statKey) {
            return " (" + percent(stats.getPercent()) + " " + tr(statKey) + ")";
        }

        private static void appendInputPortStats(Tip tip, CoreSolver.PortFlowStats stats, Rates rates, CoreModelGraph graph, CoreModelNode node, int inIdx) {
            if (!stats.isConnected()) {
                tip.hint(tr("gui.gtcalcboard.tooltip.unconnected_raw"));
                return;
            }

            String supply = tr("gui.gtcalcboard.tooltip.supply");
            String got = rates.of(stats.connectedRate());
            String share = share(stats, "gui.gtcalcboard.tooltip.fulfilled");

            if (stats.isBalanced()) {
                tip.value(supply, Theme.POWER, got, " (100%)");
            } else if (stats.isSteadyStateRecirculating()) {
                appendSteadyStateRecirculatingStats(tip, stats, rates, node);
            } else if (stats.isInputDeficit()) {
                if (stats.isUnfedDampedLoop()) {
                    tip.line(Theme.PROBLEM, "⚠ " + tr("gui.gtcalcboard.tooltip.damped_loop_unfed_title"));
                    tip.line(tr("gui.gtcalcboard.tooltip.damped_loop_unfed_desc"));
                    tip.value(tr("gui.gtcalcboard.tooltip.recirculation_ratio"), Theme.TEXT, percent(stats.recirculationRatio() * 100.0),
                            " (" + tr("gui.gtcalcboard.tooltip.damped_loop_deficit_note") + ")");
                    tip.line(Theme.TEXT, tr("gui.gtcalcboard.tooltip.damped_loop_unfed_hint"));
                }
                CoreModelNode bufferNode = CoreSolver.findConnectedBufferNode(graph, node, inIdx);
                if (bufferNode != null) {
                    // A buffer junction feeds in bursts, so the machine runs part of the time.
                    tip.value(supply, Theme.CAUTION, got, share);
                    tip.line(Theme.CAUTION, tr("gui.gtcalcboard.tooltip.intermittent_duty_cycle", percent(stats.getPercent())));
                    tip.line(tr("gui.gtcalcboard.tooltip.buffer_charge_info", String.format(Locale.ROOT, "%.2fs", bufferNode.getJunctionChargeDuration(graph)),
                            CoreUtil.Numbers.formatCompactNumber(bufferNode.getJunctionBufferSize())));
                } else {
                    tip.value(supply, Theme.PROBLEM, got, share);
                    tip.line(Theme.PROBLEM, "⚠ " + tr("gui.gtcalcboard.tooltip.deficit") + ": -" + rates.of(stats.requiredOrProducedRate() - stats.connectedRate())
                            + " (-" + percent((1.0 - stats.getRatio()) * 100.0) + ")");
                }
            } else if (stats.isUpstreamThrottled()) {
                double surplus = Math.max(0.0, stats.connectedRate() - stats.effectiveRate());
                tip.value(supply, Theme.TEXT, got, share);
                tip.line(tr("gui.gtcalcboard.tooltip.upstream_throttled", rates.of(stats.effectiveRate())));
                if (surplus > 0.0001) tip.value(tr("gui.gtcalcboard.tooltip.surplus"), "+" + rates.of(surplus));
            } else {
                double surplus = Math.max(0.0, stats.connectedRate() - stats.requiredOrProducedRate());
                tip.value(supply, Theme.TEXT, got, share);
                tip.value(tr("gui.gtcalcboard.tooltip.surplus"), Theme.TEXT, "+" + rates.of(surplus), " (+" + percent(Math.max(0.0, (stats.getRatio() - 1.0) * 100.0)) + ")");
            }
            tip.hint(tr("gui.gtcalcboard.tooltip.connected_producers", String.valueOf(stats.connectionCount())));
        }

        /** A loop that feeds itself: outside feed, the part that goes round, and the count that matches it. */
        private static void appendSteadyStateRecirculatingStats(Tip tip, CoreSolver.PortFlowStats stats, Rates rates, CoreModelNode node) {
            tip.line(Theme.TEXT, tr("gui.gtcalcboard.tooltip.steady_state_recirculating"));
            tip.value(tr("gui.gtcalcboard.tooltip.external_net_feed"), rates.of(stats.externalSupplyRate()));
            tip.value(tr("gui.gtcalcboard.tooltip.internal_recirculation"), Theme.TEXT, rates.of(stats.loopSupplyRate()),
                    " (" + tr("gui.gtcalcboard.tooltip.recirculation_ratio") + " " + percent(stats.recirculationRatio() * 100.0) + ")");
            tip.value(tr("gui.gtcalcboard.tooltip.total_recirculation_throughput"), rates.of(stats.connectedRate()));
            tip.value(tr("gui.gtcalcboard.tooltip.machine_effective_duty"), Theme.TEXT, percent(node.getEfficiency() * 100.0),
                    " (" + tr("gui.gtcalcboard.tooltip.rated_capacity") + ": " + rates.of(stats.requiredOrProducedRate()) + ")");
            double targetCount = stats.requiredOrProducedRate() > 0.0001
                    ? Math.round(node.getMachineCount() * (stats.connectedRate() / stats.requiredOrProducedRate()) * 1000.0) / 1000.0
                    : 1.0;
            tip.hint(tr("gui.gtcalcboard.tooltip.scale_to_steady_state", CoreUtil.Numbers.formatCompactNumber(targetCount)));
        }

        private static void appendOutputPortStats(Tip tip, CoreSolver.PortFlowStats stats, Rates rates) {
            if (!stats.isConnected()) {
                tip.hint(tr("gui.gtcalcboard.tooltip.unconnected_final"));
                return;
            }

            String consumed = tr("gui.gtcalcboard.tooltip.consumed");
            String used = rates.of(stats.connectedRate());
            if (stats.isBalanced()) {
                tip.value(consumed, Theme.POWER, used, " (100%)");
            } else if (stats.isOutputSurplus()) {
                tip.value(consumed, Theme.TEXT, used, share(stats, "gui.gtcalcboard.tooltip.consumed_stat"));
                tip.value(tr("gui.gtcalcboard.tooltip.surplus"), Theme.TEXT, "+" + rates.of(stats.requiredOrProducedRate() - stats.connectedRate()),
                        " (+" + percent((1.0 - stats.getRatio()) * 100.0) + ")");
            } else {
                tip.value(consumed, Theme.PROBLEM, used, share(stats, "gui.gtcalcboard.tooltip.demanded_stat"));
                tip.line(Theme.PROBLEM, "⚠ " + tr("gui.gtcalcboard.tooltip.deficit") + ": -" + rates.of(stats.connectedRate() - stats.requiredOrProducedRate())
                        + " (-" + percent((stats.getRatio() - 1.0) * 100.0) + ")");
            }
            tip.hint(tr("gui.gtcalcboard.tooltip.connected_consumers", String.valueOf(stats.connectionCount())));
        }
    }

    public static final class QuickAdd {

        private QuickAdd() {}

        /** The quick-add marker's buttons, and the extra flyout buttons when it came from a dragged wire. */
        static boolean renderQuickAddMarkerTooltips(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiInput canvasHandler,
                                                    double qx, double qy, double cx, double cy, int mouseX, int mouseY) {
            var markerHandler = canvasHandler.ctx.quickAdd;
            boolean inJunctionCol = cx >= qx - 21 && cx <= qx - 1;

            if (inJunctionCol && markerHandler.hasQuickAddWireContext()) {
                boolean inSub1 = cy >= qy - 34 && cy <= qy - 14;
                boolean inSub2 = cy >= qy - 58 && cy <= qy - 38;
                if (inSub1 || inSub2) {
                    renderFlyoutTooltip(graphics, font, screen, markerHandler, inSub1, inSub2, mouseX, mouseY);
                    return true;
                }
            }

            if (cy < qy - 10 || cy > qy + 10) return false;
            String key = cx >= qx - 44 && cx <= qx - 24 ? "gui.gtcalcboard.tooltip.quick_search"
                    : inJunctionCol ? "gui.gtcalcboard.tooltip.quick_junction"
                    : cx >= qx + 2 && cx <= qx + 22 ? "gui.gtcalcboard.tooltip.quick_frame"
                    : cx >= qx + 25 && cx <= qx + 45 ? "gui.gtcalcboard.tooltip.quick_note" : null;
            return key != null && show(graphics, font, screen, tr(key), mouseX, mouseY);
        }

        /**
         * With a shortfall (input) or spare amount (output) there are two buttons: supply/drain below,
         * infinite/void above. Otherwise only infinite/void.
         */
        private static void renderFlyoutTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCanvas.QuickAdd markerHandler,
                                                boolean inSub1, boolean inSub2, int mouseX, int mouseY) {
            CoreModelNode srcNode = markerHandler.quickAddWireSourceNode;
            int portIdx = markerHandler.quickAddWirePortIdx;
            boolean isInput = markerHandler.quickAddWireIsInput;
            CoreModelGraph graph = screen.getGraph();
            CoreModelRecipe.Stack stack = markerHandler.quickAddWireStack;
            String stackName = stack != null ? stack.getDisplayName() : "Ingredient";

            CoreSolver.PortFlowStats stats = (graph != null && srcNode != null)
                    ? (isInput ? graph.getInputPortStats(srcNode, portIdx) : graph.getOutputPortStats(srcNode, portIdx)) : null;
            double missing = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;
            boolean twoButtons = missing > 0.0001;

            if (twoButtons && inSub1) {
                show(graphics, font, screen, tr(isInput ? "gui.gtcalcboard.tooltip.quick_supply" : "gui.gtcalcboard.tooltip.quick_drain",
                        stackName, ClientGuiFormat.formatRate(missing, stack != null && stack.isFluid())), mouseX, mouseY);
            } else if (twoButtons ? inSub2 : inSub1) {
                show(graphics, font, screen, tr(isInput ? "gui.gtcalcboard.tooltip.quick_infinite" : "gui.gtcalcboard.tooltip.quick_void_sink", stackName), mouseX, mouseY);
            }
        }
    }

    public static final class Reroute {

        private Reroute() {}

        /** Junction tooltip: flows in and out, buffer, target amount and time, and cross-page links. */
        static boolean renderRerouteTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, CoreModelGraph graph, int mouseX, int mouseY) {
            CoreModelNode rNode = widget.node;
            if (!rNode.isJunction()) {
                return false;
            }

            CoreModelRecipe.Stack rStack = !rNode.inputs.isEmpty() ? rNode.inputs.get(0) : null;
            if (rStack == null) {
                return show(graphics, font, screen, rNode.hasCustomName ? rNode.name : tr("gui.gtcalcboard.tooltip.reroute_junction"), mouseX, mouseY);
            }

            boolean hasIncoming = graph != null && graph.getConnections().stream().anyMatch(e -> e.toNodeId().equals(rNode.id) && e.inputIndex() == 0);
            double upstreamSupply = CoreSolverWorkspace.calculateJunctionProduction(rNode, graph);
            double downstreamDemand = graph != null ? CoreSolverBalance.Traverser.calculateTotalConnectedPortDemand(graph, rNode, 0, null) : 0.0;
            double downstreamEffDemand = graph != null ? CoreSolverBalance.Traverser.calculateTotalConnectedPortDemand(graph, rNode, 0, null, true) : downstreamDemand;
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

            Tip tip = new Tip().line(rNode.hasCustomName ? rNode.name : rStack.getDisplayName());
            if (rNode.hasCustomName) tip.line(rStack.getDisplayName());
            if (rNode.hasTargetBatch()) {
                tip.line(tr(isInputSource ? "gui.gtcalcboard.dt.tooltip.title" : "gui.gtcalcboard.eta.tooltip.title"));
            } else if (!rNode.hasCustomName) {
                tip.line(tr("gui.gtcalcboard.tooltip.reroute_junction"));
            }

            if (rNode.isJunctionBuffer()) {
                double chargeSec = rNode.getJunctionChargeDuration(graph);
                tip.value(tr("gui.gtcalcboard.junction.mode_buffer"), ClientGuiFormat.formatBatchAmount(rNode.getJunctionBufferSize(), rStack.isFluid()));
                if (chargeSec > 0.0) tip.line(tr("gui.gtcalcboard.junction.charge_duration", String.format(Locale.ROOT, "%.2fs", chargeSec)));
            }

            appendRerouteFlowRates(tip, rNode, rStack, graph, upstreamSupply, downstreamDemand, downstreamEffDemand, hasSupply, isInputSource);
            if (rNode.hasTargetBatch()) {
                appendRerouteTargetBatch(tip, rNode, rStack, graph, upstreamSupply, downstreamDemand, isInputSource);
            }
            if (rNode.isLinkedJunction()) appendLinkedSourceDetails(tip, rNode, graph);
            if (!rNode.getExportTargets().isEmpty()) {
                tip.line(Theme.TEXT, tr("gui.gtcalcboard.junction.export_targets_header"));
                for (CoreModelTypes.Ports.CrossPageTarget target : rNode.getExportTargets()) {
                    CoreStoragePages.Page targetPage = CoreStorage.PageRegistry.resolvePage(target.targetPageId());
                    String pName = targetPage != null && targetPage.name != null ? targetPage.name : target.targetPageId();
                    tip.line("→ " + pName + " [P" + target.priority() + "]"
                            + (target.fixedLimit() > 0 ? String.format(Locale.ROOT, " (Cap: %.1f)", target.fixedLimit()) : ""));
                }
            }
            if (rNode.hasTargetBatch()) {
                tip.hint(tr("gui.gtcalcboard.eta.tooltip.click_edit")).hint(tr("gui.gtcalcboard.eta.tooltip.shift_reset"));
            } else {
                tip.hint(tr("gui.gtcalcboard.eta.tooltip.click_set"));
            }
            return show(graphics, font, screen, tip, mouseX, mouseY);
        }

        private static void appendRerouteFlowRates(Tip tip, CoreModelNode rNode, CoreModelRecipe.Stack rStack, CoreModelGraph graph, double upstreamSupply,
                                                   double downstreamDemand, double downstreamEffDemand, boolean hasSupply, boolean isInputSource) {
            String supply = tr("gui.gtcalcboard.tooltip.supply");
            String demand = tr("gui.gtcalcboard.tooltip.demand");
            String surplus = " (" + tr("gui.gtcalcboard.tooltip.surplus") + ")";
            String net = tr("gui.gtcalcboard.eta.tooltip.rate");
            if (rNode.isFixedDrain()) {
                tip.value(tr("gui.gtcalcboard.junction.supply_mode.fixed_drain"), "-" + ClientGuiFormat.formatRate(rNode.getExternalDrainRate(), rStack));
            }
            if (rNode.getAllocatedExportRate() > 0.0) {
                tip.value(tr("gui.gtcalcboard.junction.tooltip.cross_page_export"), "-" + ClientGuiFormat.formatRate(rNode.getAllocatedExportRate(), rStack));
            }
            String supStr = Double.isInfinite(upstreamSupply) ? "∞" : ("+" + ClientGuiFormat.formatRate(upstreamSupply, rStack));
            if (hasSupply) tip.value(supply, supStr);
            if (downstreamDemand > 0.0001 && !rNode.isFixedDrain()) {
                tip.value(demand, "-" + ClientGuiFormat.formatRate(downstreamDemand, rStack));
            }
            if (downstreamEffDemand < downstreamDemand - 0.001 && !rNode.isFixedDrain()) {
                tip.line(tr("gui.gtcalcboard.tooltip.upstream_throttled", ClientGuiFormat.formatRate(downstreamEffDemand, rStack)));
            }

            if (hasSupply && downstreamDemand > 0.0001) {
                double netSurplus = upstreamSupply - downstreamEffDemand;
                if (Double.isInfinite(upstreamSupply)) {
                    tip.value(net, Theme.TEXT, "+∞", surplus);
                } else if (Math.abs(netSurplus) < 0.0001) {
                    tip.value(net, Theme.POWER, supply + " = " + demand, "");
                } else if (netSurplus > 0) {
                    tip.value(net, Theme.TEXT, "+" + ClientGuiFormat.formatRate(netSurplus, rStack), surplus);
                } else {
                    tip.value(net, Theme.PROBLEM, "-" + ClientGuiFormat.formatRate(-netSurplus, rStack), " (" + tr("gui.gtcalcboard.tooltip.deficit") + ")");
                }
            } else if (isInputSource) {
                double actualDrainRate = CoreSolverEta.calculateNetOutflowRate(graph, rNode);
                tip.value(tr("gui.gtcalcboard.dt.tooltip.rate"), Theme.TEXT, "-" + ClientGuiFormat.formatRate(actualDrainRate > 0.0001 ? actualDrainRate : downstreamDemand, rStack),
                        " (" + tr("gui.gtcalcboard.tooltip.unconnected_raw") + ")");
            } else {
                tip.value(net, hasSupply ? supStr : "0/s");
            }
        }

        private static void appendRerouteTargetBatch(Tip tip, CoreModelNode rNode, CoreModelRecipe.Stack rStack, CoreModelGraph graph, double upstreamSupply, double downstreamDemand, boolean isInputSource) {
            double targetAmount = rNode.getTargetBatchAmount();
            tip.value(tr(isInputSource ? "gui.gtcalcboard.dt.tooltip.target" : "gui.gtcalcboard.eta.tooltip.target"), ClientGuiFormat.formatBatchAmount(targetAmount, rStack.isFluid()));

            if (isInputSource) {
                // How long the stored amount lasts.
                double drainRate = CoreSolverEta.calculateNetOutflowRate(graph, rNode);
                double depletionSec = CoreSolverEta.calculateDepletionTime(graph, rNode, targetAmount, drainRate);
                tip.value(tr("gui.gtcalcboard.dt.tooltip.duration"), ClientGuiFormat.formatETA(depletionSec));
            } else {
                // How long until the target amount is collected.
                double netSurplus = upstreamSupply - downstreamDemand;
                double effectiveRate = upstreamSupply > 0.0001 ? (netSurplus > 0.0001 ? netSurplus : upstreamSupply) : 0.0;
                double etaSec = CoreSolverEta.calculateETA(graph, rNode, targetAmount, effectiveRate);
                tip.value(tr("gui.gtcalcboard.eta.tooltip.duration"), ClientGuiFormat.formatETA(etaSec));
                double totalEU = CoreSolverEta.calculateTotalEnergyForBatch(graph, rNode, targetAmount);
                if (totalEU > 0) {
                    tip.value(tr("gui.gtcalcboard.eta.tooltip.total_energy"), CoreUtil.Numbers.formatCompactNumber(totalEU) + " EU");
                }
            }
        }

        private static void appendLinkedSourceDetails(Tip tip, CoreModelNode rNode, CoreModelGraph graph) {
            String srcPageId = rNode.getLinkedSourcePageId();
            String srcNodeId = rNode.getLinkedSourceNodeId();
            CoreStoragePages.Page srcPage = (srcPageId != null && !srcPageId.isEmpty()) ? CoreStorage.PageRegistry.resolvePage(srcPageId) : null;
            CoreModelNode srcNode = (srcPage != null && srcNodeId != null) ? srcPage.graph.findNodeById(srcNodeId) : null;

            if (srcPage == null || srcNode == null) {
                tip.line(Theme.PROBLEM, "⚠ " + tr("gui.gtcalcboard.junction.badge_broken_link"));
            } else {
                tip.value(tr("gui.gtcalcboard.junction.source_page_label"), srcPage.name != null && !srcPage.name.isEmpty() ? srcPage.name : srcPageId);
                tip.value(tr("gui.gtcalcboard.junction.source_junction_label"), srcNode.name != null && !srcNode.name.isEmpty() ? srcNode.name : srcNodeId);
                int reqPri = CoreSolverWorkspace.getOutgoingMaxPriority(graph, rNode);
                if (reqPri > 0) tip.value(tr("gui.gtcalcboard.junction.priority_label"), "P" + reqPri);

                CoreSolverWorkspace.SourceJunctionMetrics metrics = CoreSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode);
                CoreModelRecipe.Stack rStack = srcNode.getRerouteIngredient() != null ? srcNode.getRerouteIngredient() : rNode.getRerouteIngredient();
                double surplus = metrics.availableSurplus();
                tip.line(tr("gui.gtcalcboard.junction.source_total_production",
                        Double.isInfinite(metrics.totalProduction()) ? "∞" : "+" + ClientGuiFormat.formatRate(metrics.totalProduction(), rStack)));
                tip.line(tr("gui.gtcalcboard.junction.source_total_usage", "-" + ClientGuiFormat.formatRate(metrics.totalUsage(), rStack)));
                tip.line(tr("gui.gtcalcboard.junction.source_available_surplus",
                        Double.isInfinite(surplus) ? "+∞" : surplus > 0.0001 ? "+" + ClientGuiFormat.formatRate(surplus, rStack) : "0/s"));
                tip.hint(tr("gui.gtcalcboard.junction.click_to_jump"));
            }

            CoreSolverWorkspace.WorkspaceFlowResult flowResult = CoreSolverWorkspace.lastResult;
            if (flowResult != null && flowResult.isCircular(rNode.id)) {
                tip.line(Theme.PROBLEM, "⚠ " + tr("gui.gtcalcboard.junction.badge_circular_loop"));
            }
        }
    }
}
