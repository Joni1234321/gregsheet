package com.gtceu.calcboard.client;
import com.gtceu.calcboard.compat.*;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreSolver.Wiring;
import com.gtceu.calcboard.core.CoreModelNode.Naming;
import com.gtceu.calcboard.core.CoreModelNode.Facing;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.opengl.GL11;
import com.gtceu.calcboard.client.ClientGui.Theme;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
public final class ClientRenderTooltips {
    private ClientRenderTooltips() {}
    private static String percent(double value) { return fmt("%.1f%%", value); }

    /** Tooltip lines: the first bright, the rest grey. Give a colour only when it means something. */
    public static final class Tip extends ArrayList<Component> {
        static Component colored(int color, String text) { return Component.literal(text).withStyle(s -> s.withColor(color)); }

        public Tip line(String text) {
            add(Component.literal(text));
            return this;
        }

        public Tip line(int color, String text) {
            add(colored(color, text));
            return this;
        }

        /** "Label: value", with the value brighter than its label. */
        Tip value(String label, String value) { return value(label, Theme.TEXT, value, ""); }

        Tip value(String label, int color, String value, String after) {
            add(Component.literal(label + (label.endsWith(":") ? " " : ": ")).append(colored(color, value)).append(after));
            return this;
        }

        public Tip hint(String text) { return line(Theme.FAINT, text); }
        /** A key or click and what it does. */
        Tip keys(String keys, String does) { return hint(keys + ": " + does); }
        Tip debug(String label, Object value) { return hint("[Debug] " + label + ": " + value); }

        /** Why a machine can't run. */
        Tip problems(List<Component> warnings) {
            line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.node_warning.inactive"));
            for (Component w : warnings) line(Theme.PROBLEM, w.getString());
            return this;
        }
    }

    private static boolean show(GuiGraphics graphics, Font font, ClientGuiScreen screen, List<Component> lines, int mouseX, int mouseY) {
        Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screen.width, screen.height);
        return true;
    }

    private static boolean show(GuiGraphics graphics, Font font, ClientGuiScreen screen, String text, int mouseX, int mouseY) { return show(graphics, font, screen, List.of(Component.literal(text)), mouseX, mouseY); }

    public static final class Board {
        private Board() {}

        /** Draws a tooltip beside the mouse, kept inside the (possibly scaled) board area. */
        public static void renderComponentTooltip(GuiGraphics graphics, Font font, List<Component> lines, int mouseX, int mouseY, int screenWidth, int screenHeight) {
            if (lines.isEmpty()) return;
            // Text with line breaks becomes several lines.
            var shown = new ArrayList<Component>(lines.size());
            for (Component line : lines) {
                String text = line.getString();
                if (text.contains("\n")) { for (String part : text.split("\n")) shown.add(Component.literal(part).withStyle(line.getStyle())); }
                else { shown.add(line); }
            }
            int textW = 0;
            for (Component line : shown) textW = Math.max(textW, font.width(line));
            int w = textW + 10;
            int h = shown.size() * 10 + (shown.size() > 1 ? 9 : 7);
            int x = mouseX + 10;
            if (x + w > screenWidth) x = Math.max(4, mouseX - 10 - w);
            int y = clamp(mouseY - 14, 4, screenHeight - h);
            graphics.flush();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.disableDepthTest();
            graphics.pose().pushPose();
            graphics.pose().translate(0.0f, 0.0f, 1400.0f);
            graphics.fill(x, y, x + w, y + h, Theme.PANEL);
            graphics.renderOutline(x, y, w, h, Theme.LINE);
            for (int i = 0; i < shown.size(); i++) { graphics.drawString(font, shown.get(i), x + 5, y + 4 + i * 10 + (i > 0 ? 2 : 0), i == 0 ? Theme.TEXT : Theme.MUTED, false); }
            graphics.pose().popPose();
            graphics.flush();
            RenderSystem.enableDepthTest();
        }

        public static void renderComponentTooltip(GuiGraphics graphics, Font font, List<Component> lines, int mouseX, int mouseY) {
            var transform = ClientGuiScreen.getCurrentTransform();
            boolean scaled = transform != null && transform.isScaled();
            renderComponentTooltip(graphics, font, lines, mouseX, mouseY, scaled ? transform.virtualWidth : graphics.guiWidth(), scaled ? transform.virtualHeight : graphics.guiHeight());
        }

        public static void renderTooltip(GuiGraphics graphics, Font font, Component component, int mouseX, int mouseY, int screenWidth, int screenHeight) { renderComponentTooltip(graphics, font, List.of(component), mouseX, mouseY, screenWidth, screenHeight); }
        public static void renderTooltip(GuiGraphics graphics, Font font, Component component, int mouseX, int mouseY) { renderComponentTooltip(graphics, font, List.of(component), mouseX, mouseY); }

        /** The board's tooltip for whatever is under the mouse: a card part, the drag hint, a box, note, or wire. */
        public static void renderTooltips(ClientGuiScreen screen, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);
            CoreModelGraph graph = screen.getGraph();
            var nodeWidgets = screen.nodeWidgets;
            ClientRenderCard.hoveredSharedGroup = "";
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) { if (renderSharedTagTooltip(screen, graphics, font, nodeWidgets.get(i), graph, canvasMouseX, canvasMouseY, mouseX, mouseY)) return; }
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                ClientGuiCard widget = nodeWidgets.get(i);
                if (widget.isPointInside(canvasMouseX, canvasMouseY) && renderWidgetHoverAction(screen, graphics, font, widget, graph, canvasMouseX, canvasMouseY, mouseX, mouseY)) { return; }
            }
            if (!renderCanvasHandlerTooltips(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY)) { renderWireTooltip(screen, graphics, font, canvasMouseX, canvasMouseY, mouseX, mouseY); }
        }

        /** The tag under a shared card: every recipe's share of the machine, how busy it is and how many to build. */
        private static boolean renderSharedTagTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, CoreModelGraph graph, double cx, double cy, int mouseX, int mouseY) {
            int[] b = ClientRenderCard.sharedTagBounds(widget, font);
            if (b == null || cx < b[0] || cx > b[0] + b[2] || cy < b[1] || cy > b[1] + b[3]) return false;
            ClientRenderCard.hoveredSharedGroup = widget.node.properties.get(CoreModelProps.SHARED_GROUP);
            var group = graph.sharedGroup(widget.node);
            double busy = graph.sharedBusy(group);
            Tip tip = new Tip().line(text("gui.gtcalcboard.shared.title", widget.node.getMachineDisplayName()));
            for (CoreModelNode n : group) { tip.value(n.name != null && !n.name.isBlank() ? n.name : n.getMachineDisplayName(), "×" + ClientGuiFormat.formatExactNumber(n.getMachineCount())); }
            tip.line(text("gui.gtcalcboard.shared.busy", CoreModelGraph.machinesToBuild(busy), fmt("%.0f%%", CoreModelGraph.sharedLoad(busy) * 100.0)));
            tip.hint(text("gui.gtcalcboard.shared.hint"));
            return show(graphics, font, screen, tip, mouseX, mouseY);
        }

        private static boolean renderWidgetHoverAction(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, CoreModelGraph graph, double cx, double cy, int mouseX, int mouseY) { return renderWidgetHeaderButtons(screen, graphics, font, widget, cx, cy, mouseX, mouseY) || JunctionTip.renderJunctionTooltip(graphics, font, screen, widget, graph, mouseX, mouseY) || NodePort.renderPortTooltip(graphics, font, screen, widget, widget.getHoveredInputPortIndex(cx, cy), Side.INPUT, mouseX, mouseY) || NodePort.renderPortTooltip(graphics, font, screen, widget, widget.getHoveredOutputPortIndex(cx, cy), Side.OUTPUT, mouseX, mouseY) || renderMachineIconTooltip(screen, graphics, font, widget, cx, cy, mouseX, mouseY) || NodeControls.renderCountBoxTooltip(graphics, font, screen, widget, cx, cy, mouseX, mouseY) || NodeControls.renderCircuitBadgeTooltip(graphics, font, screen, widget, cx, cy, mouseX, mouseY) || renderInactiveHeaderTooltip(screen, graphics, font, widget, graph, cx, cy, mouseX, mouseY); }

        private static boolean renderWidgetHeaderButtons(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            var b = widget.getLayoutBounds();
            String key = b.closeBtnBounds.contains(cx, cy) ? "gui.gtcalcboard.tooltip.remove_node" : b.targetBtnBounds.contains(cx, cy) ? "gui.gtcalcboard.tooltip.target_base" : b.flipBtnBounds.contains(cx, cy) ? (widget.node.facing == Facing.FLIPPED ? "gui.gtcalcboard.flip_direction.right_to_left" : "gui.gtcalcboard.flip_direction.left_to_right") : b.expandBtnBounds.contains(cx, cy) ? "gui.gtcalcboard.tooltip.expand_module" : b.switchBtnBounds.contains(cx, cy) ? "gui.gtcalcboard.switch_recipe.button" : null;
            return key != null && show(graphics, font, screen, text(key), mouseX, mouseY);
        }

        private static boolean renderInactiveHeaderTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, CoreModelGraph graph, double cx, double cy, int mouseX, int mouseY) {
            if (!widget.getLayoutBounds().isHeaderHovered(cx, cy) || widget.node.role.isOperational(graph)) return false;
            return show(graphics, font, screen, new Tip().problems(widget.node.getOperationalWarnings(graph)), mouseX, mouseY);
        }

        /** The machine in the middle of the card: its name, power, notes, and how to switch it. */
        private static boolean renderMachineIconTooltip(ClientGuiScreen screen, GuiGraphics graphics, Font font, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            if (!widget.getLayoutBounds().machineIconBounds.contains(cx, cy)) { return false; }
            CoreModelNode n = widget.node;
            CoreModelGraph graph = screen.getGraph();
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(n);
            Tip tip = new Tip().line(n.getMachineDisplayName());
            if (n.isMultiblock()) tip.line(text("gui.gtcalcboard.tooltip.multiblock_structure"));
            if (!n.role.isOperational(graph)) tip.problems(n.getOperationalWarnings(graph));
            tip.addAll(adapter.buildEnergyTooltip(n));
            for (CoreModelProps.Badge badge : CoreModelProps.Badges.getBadgesForNode(n, graph)) tip.line(badge.text());
            tip.hint(text("gui.gtcalcboard.tooltip.switch_machine_hint"));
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
            if (canvasHandler.ctx.wires.wireStartNode != null) { return show(graphics, font, screen, text(Screen.hasShiftDown() ? "gui.gtcalcboard.tooltip.wire_mode_shift" : "gui.gtcalcboard.tooltip.wire_mode_normal"), mouseX, mouseY); }
            if (mouseY >= screen.getHeaderBottomY()) {
                if (canvasHandler.ctx.quickAdd.hasQuickAddMarker() && QuickAdd.renderQuickAddMarkerTooltips(graphics, font, screen, canvasHandler, canvasHandler.ctx.quickAdd.quickAddMarkerCanvasX, canvasHandler.ctx.quickAdd.quickAddMarkerCanvasY, cx, cy, mouseX, mouseY)) { return true; }
                ClientRenderBox.renderBoxTooltips(graphics, font, screen.getGraph(), cx, cy, mouseX, mouseY);
                ClientRender.Notes.renderNoteTooltips(graphics, font, screen.getGraph(), cx, cy, mouseX, mouseY);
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
            if (fromNode.isJunction() && fromNode.getJunctionIngredient() != null) { stack = fromNode.getJunctionIngredient(); }
            else if (edge.outputIndex() >= 0 && edge.outputIndex() < fromNode.outputs.size()) { stack = fromNode.outputs.get(edge.outputIndex()); }
            else if (edge.inputIndex() >= 0 && edge.inputIndex() < toNode.inputs.size()) { stack = toNode.inputs.get(edge.inputIndex()); }
            else { stack = null; }
            if (stack != null) tip.line(graph.isPowerWire(edge) ? Theme.WIRE_POWER : Theme.TEXT, graph.isPowerWire(edge) ? text("gui.gtcalcboard.tooltip.power_wire", stack.getDisplayName()) : stack.getDisplayName());
            double flow = CoreSolver.edgeFlow(graph, edge);
            double demand = !toNode.isVoidSink() ? CoreSolver.demand(graph, toNode, edge.inputIndex()) : 0.0;
            String flowLabel = text("gui.gtcalcboard.tooltip.allocated_flow");
            if (demand > EPS) {
                // Not red when short: other wires may feed the rest of the slot.
                tip.value(flowLabel, flow >= demand - EPS ? Theme.POWER : Theme.TEXT, ClientGuiFormat.formatRate(flow, stack), " / " + ClientGuiFormat.formatRate(demand, stack) + " (" + percent(Math.min(100.0, flow / demand * 100.0)) + ")");
            }
            else { tip.value(flowLabel, ClientGuiFormat.formatRate(flow, stack)); }
            tip.line(edge.priority() > 0 ? text("gui.gtcalcboard.tooltip.wire_priority", edge.priority()) : text("gui.gtcalcboard.tooltip.wire_priority_default"));
            if ((fromNode.isJunction() && fromNode.getJunctionSplitMode() == CoreModelTypes.SplitMode.WEIGHTED) || Math.abs(edge.weight() - 1.0) > EPS) { tip.line(text("gui.gtcalcboard.tooltip.wire_weight", formatWeight(edge.weight()))); }
            if (edge.hasFixedLimit()) { tip.value(text("gui.gtcalcboard.junction.fixed_limit"), ClientGuiFormat.formatRate(edge.fixedFlowLimit(), stack)); }
            CompatPipes.Fit pipe = CompatPipes.fit(stack, flow);
            if (pipe != null) tip.value(CoreStorage.getInstance().getPipeMod().getDisplayName(), pipe.text());
            tip.hint(text("gui.gtcalcboard.tooltip.wire_scroll_priority_hint"));
            show(graphics, font, screen, tip, mouseX, mouseY);
        }

        private static String formatWeight(double weight) {
            if (!Double.isFinite(weight) || weight < 0.0) return "1";
            if (weight == Math.floor(weight)) { return String.valueOf((long) weight); }
            return fmt("%.2f", weight).replaceAll("\\.?0+$", "");
        }
    }

    public static final class NodeControls {
        private NodeControls() {}

        static boolean renderCircuitBadgeTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            var circuitBounds = widget.getLayoutBounds().circuitIconBounds;
            if (circuitBounds.isEmpty() || !circuitBounds.contains(cx, cy)) return false;
            int circuit = widget.node.getCircuitNumber();
            if (circuit < 0) return false;
            return show(graphics, font, screen, new Tip().line(text("gui.gtcalcboard.circuit_required", circuit)).line(text("gui.gtcalcboard.circuit_required_desc", circuit)), mouseX, mouseY);
        }

        /** The exact count, only when the big "x7.53" on the card is rounded. */
        static boolean renderCountBoxTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, double cx, double cy, int mouseX, int mouseY) {
            double count = widget.node.getMachineCount();
            String exact = ClientGuiFormat.formatExactNumber(count);
            if (!widget.getLayoutBounds().countBoxBounds.contains(cx, cy) || exact.replace(",", "").equals(ClientGuiEditors.Count.formatCount(count))) return false;
            return show(graphics, font, screen, new Tip().value(text("gui.gtcalcboard.count"), exact), mouseX, mouseY);
        }
    }

    public static final class NodePort {
        private NodePort() {}

        /** Formats a slot's rates: short, or short with the exact rate after it while Shift is held. */
        private static final class Rates {
            final CoreModelRecipe.Stack stack;
            final Toggle showExact = Screen.hasShiftDown() ? Toggle.ON : Toggle.OFF;
            /** Some rate was shortened, so holding Shift shows more. */
            Toggle shortened = Toggle.OFF;
            Rates(CoreModelRecipe.Stack stack) { this.stack = stack; }

            String of(double rate) {
                String compact = ClientGuiFormat.formatRate(rate, stack);
                String exact = ClientGuiFormat.formatExactRate(rate, stack);
                if (compact.equals(exact)) return compact;
                shortened = Toggle.ON;
                return showExact == Toggle.ON ? compact + " (" + exact + ")" : compact;
            }
        }

        /** Tooltip for a recipe card slot: amounts, how well it is fed or used, chance, and the controls. */
        static boolean renderPortTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, int idx, Side side, int mouseX, int mouseY) {
            CoreModelNode node = widget.node;
            List<CoreModelRecipe.Stack> stacks = side == Side.INPUT ? node.inputs : node.outputs;
            if (idx < 0 || idx >= stacks.size()) { return false; }
            CoreModelRecipe.Stack stack = stacks.get(idx);
            CoreModelGraph graph = screen.getGraph();
            boolean isBatch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            CoreSolver.PortFlowStats stats;
            if (graph == null) { stats = new CoreSolver.PortFlowStats(0, 0, 0, Wiring.UNWIRED); }
            else if (side == Side.INPUT) { stats = isBatch ? graph.getBatchInputPortStats(node, idx) : graph.getInputPortStats(node, idx); }
            else { stats = isBatch ? graph.getBatchOutputPortStats(node, idx) : graph.getOutputPortStats(node, idx); }
            Rates rates = new Rates(stack);
            String kind = text(side == Side.INPUT ? "gui.gtcalcboard.input" : "gui.gtcalcboard.output");
            if (side == Side.INPUT ? node.isAuxiliaryInputPort(idx) : node.isAuxiliaryOutputPort(idx)) {
                CoreModelTypes.Ports.Projected proj = side == Side.INPUT ? node.getProjectedInput(idx) : node.getProjectedOutput(idx);
                kind = text(side == Side.INPUT ? "gui.gtcalcboard.port.auxiliary_input" : "gui.gtcalcboard.port.auxiliary_output");
                if (proj != null && !blank(proj.sourceAddonId())) kind += " - " + proj.sourceAddonId();
            }
            Tip tip = new Tip().line(stack.getDisplayName()).line(side == Side.INPUT ? Theme.INPUT : Theme.OUTPUT, kind);
            if (side == Side.OUTPUT && node.portVisibility.isOutputPortVoided(idx)) { tip.line(Theme.VOIDED, text("gui.gtcalcboard.tooltip.voided_port")); }
            tip.value(text(side == Side.INPUT ? "gui.gtcalcboard.tooltip.demand" : "gui.gtcalcboard.tooltip.production"), rates.of(stats.requiredOrProducedRate()));
            if (side == Side.INPUT) { appendInputPortStats(tip, stats, rates, graph, node, idx); }
            else { appendOutputPortStats(tip, stats, rates); }
            appendChanceInfo(tip, node, stack, idx, side);
            if (CoreStorage.getInstance().isShowDebugInfo()) {
                tip.debug("Port", (side == Side.INPUT ? "Input #" : "Output #") + idx);
                if (stack.id != null) tip.debug("ID", stack.id);
            }
            if (side == Side.INPUT && stack.hasAlternatives()) { tip.keys(text("gui.gtcalcboard.tooltip.scroll_cycle"), text("gui.gtcalcboard.tooltip.tag_alts", String.valueOf(stack.alternatives.indexOf(stack.id) + 1), String.valueOf(stack.alternatives.size()))); }
            // The controls show only while Shift is held, so the tooltip stays short and covers less of the board.
            if (rates.showExact == Toggle.OFF) { return show(graphics, font, screen, tip.keys("Shift", text("gui.gtcalcboard.tooltip.shift_more")), mouseX, mouseY); }
            tip.keys("Drag", text("gui.gtcalcboard.tooltip.drag_connect"));
            tip.keys("Shift+Drag", text("gui.gtcalcboard.tooltip.shift_auto_ratio"));
            if (side == Side.OUTPUT) tip.keys("Ctrl+Click", text("gui.gtcalcboard.tooltip.port_target_rate"));
            tip.keys("Right-Click", text("gui.gtcalcboard.tooltip.slot_menu"));
            if (side == Side.OUTPUT) tip.keys("Ctrl/Alt+Right-Click", text("gui.gtcalcboard.tooltip.alt_right_click_void"));
            tip.hint(text("gui.gtcalcboard.tooltip.recipes_uses"));
            return show(graphics, font, screen, tip, mouseX, mouseY);
        }

        /** Chance line, shown only for chanced slots; per-tier boosts show the base and boosted chance. */
        private static void appendChanceInfo(Tip tip, CoreModelNode node, CoreModelRecipe.Stack stack, int idx, Side side) {
            double effChance = side == Side.INPUT ? node.getEffectiveInputChance(idx) : node.getEffectiveOutputChance(idx);
            boolean boosted = Math.abs(stack.tierChanceBoost) > 0.00001;
            if (effChance >= 1.0 && stack.chance >= 1.0 && !boosted) { return; }
            if (effChance <= 0.0) {
                String reason = "";
                if (side == Side.OUTPUT && node.getSteamMode() != null && node.getSteamMode().isSteam()) { reason = " (Steam Mode: No Byproducts)"; }
                else if (side == Side.OUTPUT && CompatGregtechPower.isMaceratorNode(node)) {
                    var reqTier = (node.getRecipeTier() != null && node.getRecipeTier().ordinal() > CoreModelTypes.Voltage.HV.ordinal()) ? node.getRecipeTier() : CoreModelTypes.Voltage.HV;
                    reason = " (Requires " + reqTier.name() + "+)";
                }
                tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.chance", "0") + reason);
                return;
            }
            String text = text("gui.gtcalcboard.chance", fmt("%.1f", (boosted ? stack.chance : effChance) * 100.0));
            if (boosted) {
                text += fmt(" (%+.1f%%/Tier", stack.tierChanceBoost * 100.0);
                if (node.getTierDelta() > 0 && Math.abs(effChance - stack.chance) > EPS) text += " → " + percent(effChance * 100.0);
                text += ")";
            }
            tip.line(text);
        }

        /** " (xx.x% stat)" */
        private static String share(CoreSolver.PortFlowStats stats, String statKey) { return " (" + percent(stats.getPercent()) + " " + text(statKey) + ")"; }

        private static void appendInputPortStats(Tip tip, CoreSolver.PortFlowStats stats, Rates rates, CoreModelGraph graph, CoreModelNode node, int inIdx) {
            if (stats.wiring() == Wiring.UNWIRED) {
                tip.hint(text("gui.gtcalcboard.tooltip.unconnected_raw"));
                return;
            }
            String supply = text("gui.gtcalcboard.tooltip.supply");
            String got = rates.of(stats.connectedRate());
            String share = share(stats, "gui.gtcalcboard.tooltip.fulfilled");
            if (stats.isBalanced()) { tip.value(supply, Theme.POWER, got, " (100%)"); }
            else if (stats.recirculating() == Toggle.ON) { appendSteadyStateRecirculatingStats(tip, stats, rates, node); }
            else if (stats.isInputDeficit()) {
                if (stats.unfedDampedLoop() == Toggle.ON) {
                    tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.tooltip.damped_loop_unfed_title"));
                    tip.line(text("gui.gtcalcboard.tooltip.damped_loop_unfed_desc"));
                    tip.value(text("gui.gtcalcboard.tooltip.recirculation_ratio"), Theme.TEXT, percent(stats.recirculationRatio() * 100.0), " (" + text("gui.gtcalcboard.tooltip.damped_loop_deficit_note") + ")");
                    tip.line(Theme.TEXT, text("gui.gtcalcboard.tooltip.damped_loop_unfed_hint"));
                }
                CoreModelNode bufferNode = CoreSolver.findConnectedBufferNode(graph, node, inIdx);
                if (bufferNode != null) {
                    // A buffer junction feeds in bursts, so the machine runs part of the time.
                    tip.value(supply, Theme.CAUTION, got, share);
                    tip.line(Theme.CAUTION, text("gui.gtcalcboard.tooltip.intermittent_duty_cycle", percent(stats.getPercent())));
                    tip.line(text("gui.gtcalcboard.tooltip.buffer_charge_info", fmt("%.2fs", bufferNode.getJunctionChargeDuration(graph)), CoreUtil.Numbers.formatCompactNumber(bufferNode.getJunctionBufferSize())));
                } else {
                    tip.value(supply, Theme.PROBLEM, got, share);
                    tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.tooltip.deficit") + ": -" + rates.of(stats.requiredOrProducedRate() - stats.connectedRate()) + " (-" + percent((1.0 - stats.getRatio()) * 100.0) + ")");
                }
            } else if (stats.upstreamThrottled() == Toggle.ON) {
                double surplus = Math.max(0.0, stats.connectedRate() - stats.effectiveRate());
                tip.value(supply, Theme.TEXT, got, share);
                tip.line(text("gui.gtcalcboard.tooltip.upstream_throttled", rates.of(stats.effectiveRate())));
                if (surplus > EPS) tip.value(text("gui.gtcalcboard.tooltip.surplus"), "+" + rates.of(surplus));
            } else {
                double surplus = Math.max(0.0, stats.connectedRate() - stats.requiredOrProducedRate());
                tip.value(supply, Theme.TEXT, got, share);
                tip.value(text("gui.gtcalcboard.tooltip.surplus"), Theme.TEXT, "+" + rates.of(surplus), " (+" + percent(Math.max(0.0, (stats.getRatio() - 1.0) * 100.0)) + ")");
            }
            tip.hint(text("gui.gtcalcboard.tooltip.connected_producers", String.valueOf(stats.connectionCount())));
        }

        /** A loop that feeds itself: outside feed, the part that goes round, and the count that matches it. */
        private static void appendSteadyStateRecirculatingStats(Tip tip, CoreSolver.PortFlowStats stats, Rates rates, CoreModelNode node) {
            tip.line(Theme.TEXT, text("gui.gtcalcboard.tooltip.steady_state_recirculating"));
            tip.value(text("gui.gtcalcboard.tooltip.external_net_feed"), rates.of(stats.externalSupplyRate()));
            tip.value(text("gui.gtcalcboard.tooltip.internal_recirculation"), Theme.TEXT, rates.of(stats.loopSupplyRate()), " (" + text("gui.gtcalcboard.tooltip.recirculation_ratio") + " " + percent(stats.recirculationRatio() * 100.0) + ")");
            tip.value(text("gui.gtcalcboard.tooltip.total_recirculation_throughput"), rates.of(stats.connectedRate()));
            tip.value(text("gui.gtcalcboard.tooltip.machine_effective_duty"), Theme.TEXT, percent(node.getEfficiency() * 100.0), " (" + text("gui.gtcalcboard.tooltip.rated_capacity") + ": " + rates.of(stats.requiredOrProducedRate()) + ")");
            double targetCount = stats.requiredOrProducedRate() > EPS ? Math.round(node.getMachineCount() * (stats.connectedRate() / stats.requiredOrProducedRate()) * 1000.0) / 1000.0 : 1.0;
            tip.hint(text("gui.gtcalcboard.tooltip.scale_to_steady_state", CoreUtil.Numbers.formatCompactNumber(targetCount)));
        }

        private static void appendOutputPortStats(Tip tip, CoreSolver.PortFlowStats stats, Rates rates) {
            if (stats.wiring() == Wiring.UNWIRED) {
                tip.hint(text("gui.gtcalcboard.tooltip.unconnected_final"));
                return;
            }
            String consumed = text("gui.gtcalcboard.tooltip.consumed");
            String used = rates.of(stats.connectedRate());
            if (stats.isBalanced()) { tip.value(consumed, Theme.POWER, used, " (100%)"); }
            else if (stats.isOutputSurplus()) {
                tip.value(consumed, Theme.TEXT, used, share(stats, "gui.gtcalcboard.tooltip.consumed_stat"));
                tip.value(text("gui.gtcalcboard.tooltip.surplus"), Theme.TEXT, "+" + rates.of(stats.requiredOrProducedRate() - stats.connectedRate()), " (+" + percent((1.0 - stats.getRatio()) * 100.0) + ")");
            } else {
                tip.value(consumed, Theme.PROBLEM, used, share(stats, "gui.gtcalcboard.tooltip.demanded_stat"));
                tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.tooltip.deficit") + ": -" + rates.of(stats.connectedRate() - stats.requiredOrProducedRate()) + " (-" + percent((stats.getRatio() - 1.0) * 100.0) + ")");
            }
            tip.hint(text("gui.gtcalcboard.tooltip.connected_consumers", String.valueOf(stats.connectionCount())));
        }
    }

    public static final class QuickAdd {
        private QuickAdd() {}

        /** The quick-add marker's buttons, and the extra flyout buttons when it came from a dragged wire. */
        static boolean renderQuickAddMarkerTooltips(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiInput canvasHandler, double qx, double qy, double cx, double cy, int mouseX, int mouseY) {
            var markerHandler = canvasHandler.ctx.quickAdd;
            boolean inJunctionCol = cx >= qx - 21 && cx <= qx - 1;
            if (inJunctionCol && markerHandler.hasQuickAddWireContext()) {
                boolean inSub1 = cy >= qy - 34 && cy <= qy - 14;
                boolean inSub2 = cy >= qy - 58 && cy <= qy - 38;
                if (inSub1 || inSub2) {
                    renderFlyoutTooltip(graphics, font, screen, markerHandler, inSub1 ? Toggle.ON : Toggle.OFF, inSub2 ? Toggle.ON : Toggle.OFF, mouseX, mouseY);
                    return true;
                }
            }
            if (cy < qy - 10 || cy > qy + 10) return false;
            String key = cx >= qx - 44 && cx <= qx - 24 ? "gui.gtcalcboard.tooltip.quick_search" : inJunctionCol ? "gui.gtcalcboard.tooltip.quick_junction" : cx >= qx + 2 && cx <= qx + 22 ? "gui.gtcalcboard.tooltip.quick_frame" : cx >= qx + 25 && cx <= qx + 45 ? "gui.gtcalcboard.tooltip.quick_note" : null;
            return key != null && show(graphics, font, screen, text(key), mouseX, mouseY);
        }

        /** Short or spare: supply/drain below, infinite/void above. Otherwise only infinite/void. */
        private static void renderFlyoutTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCanvas.QuickAdd markerHandler, Toggle inSub1, Toggle inSub2, int mouseX, int mouseY) {
            CoreModelNode srcNode = markerHandler.quickAddWireSourceNode;
            int portIdx = markerHandler.quickAddWirePortIdx;
            Side side = markerHandler.quickAddWireSide;
            CoreModelGraph graph = screen.getGraph();
            CoreModelRecipe.Stack stack = markerHandler.quickAddWireStack;
            String stackName = stack != null ? stack.getDisplayName() : "Ingredient";
            CoreSolver.PortFlowStats stats = (graph != null && srcNode != null) ? (side == Side.INPUT ? graph.getInputPortStats(srcNode, portIdx) : graph.getOutputPortStats(srcNode, portIdx)) : null;
            double missing = stats != null ? Math.max(0.0, stats.requiredOrProducedRate() - stats.connectedRate()) : 0.0;
            boolean twoButtons = missing > EPS;
            if (twoButtons && inSub1 == Toggle.ON) { show(graphics, font, screen, text(side == Side.INPUT ? "gui.gtcalcboard.tooltip.quick_supply" : "gui.gtcalcboard.tooltip.quick_drain", stackName, ClientGuiFormat.formatRate(missing, stack)), mouseX, mouseY); }
            else if (twoButtons ? inSub2 == Toggle.ON : inSub1 == Toggle.ON) { show(graphics, font, screen, text(side == Side.INPUT ? "gui.gtcalcboard.tooltip.quick_infinite" : "gui.gtcalcboard.tooltip.quick_void_sink", stackName), mouseX, mouseY); }
        }
    }

    public static final class JunctionTip {
        private JunctionTip() {}

        /** Junction tooltip: flows in and out, buffer, target amount and time, and cross-page links. */
        static boolean renderJunctionTooltip(GuiGraphics graphics, Font font, ClientGuiScreen screen, ClientGuiCard widget, CoreModelGraph graph, int mouseX, int mouseY) {
            CoreModelNode rNode = widget.node;
            if (!rNode.isJunction()) { return false; }
            CoreModelRecipe.Stack rStack = !rNode.inputs.isEmpty() ? rNode.inputs.get(0) : null;
            if (rStack == null) { return show(graphics, font, screen, rNode.naming == Naming.CUSTOM ? rNode.name : text("gui.gtcalcboard.tooltip.reroute_junction"), mouseX, mouseY); }
            boolean hasIncoming = graph != null && graph.getConnections().stream().anyMatch(e -> e.toNodeId().equals(rNode.id) && e.inputIndex() == 0);
            double upstreamSupply = CoreSolverWorkspace.calculateJunctionProduction(rNode, graph);
            double downstreamDemand = graph != null ? CoreSolver.portDemand(graph, rNode, 0, RateBasis.NOMINAL) : 0.0;
            double downstreamEffDemand = graph != null ? CoreSolver.portDemand(graph, rNode, 0, RateBasis.EFFECTIVE) : downstreamDemand;
            if (rNode.isFixedDrain()) {
                downstreamDemand += rNode.getExternalDrainRate();
                downstreamEffDemand += rNode.getExternalDrainRate();
            }
            if (rNode.getAllocatedExportRate() > 0.0) {
                downstreamDemand += rNode.getAllocatedExportRate();
                downstreamEffDemand += rNode.getAllocatedExportRate();
            }
            boolean hasSupply = hasIncoming || rNode.isExternalSupply() || rNode.isInfiniteSupply();
            boolean isInputSource = !hasSupply && !rNode.isVoidSink() && !rNode.isFixedDrain() && downstreamDemand > EPS;
            Tip tip = new Tip().line(rNode.naming == Naming.CUSTOM ? rNode.name : rStack.getDisplayName());
            if (rNode.naming == Naming.CUSTOM) tip.line(rStack.getDisplayName());
            if (rNode.hasTargetBatch()) { tip.line(text(isInputSource ? "gui.gtcalcboard.dt.tooltip.title" : "gui.gtcalcboard.eta.tooltip.title")); }
            else if (rNode.naming == Naming.AUTO) { tip.line(text("gui.gtcalcboard.tooltip.reroute_junction")); }
            if (rNode.isJunctionBuffer()) {
                double chargeSec = rNode.getJunctionChargeDuration(graph);
                tip.value(text("gui.gtcalcboard.junction.mode_buffer"), ClientGuiFormat.formatBatchAmount(rNode.getJunctionBufferSize(), rStack.isFluid() ? Toggle.ON : Toggle.OFF));
                if (chargeSec > 0.0) tip.line(text("gui.gtcalcboard.junction.charge_duration", fmt("%.2fs", chargeSec)));
            }
            appendJunctionFlowRates(tip, rNode, rStack, graph, upstreamSupply, downstreamDemand, downstreamEffDemand, hasSupply ? Toggle.ON : Toggle.OFF, isInputSource ? Toggle.ON : Toggle.OFF);
            if (rNode.hasTargetBatch()) { appendJunctionTargetBatch(tip, rNode, rStack, graph, upstreamSupply, downstreamDemand, isInputSource ? Toggle.ON : Toggle.OFF); }
            if (rNode.isLinkedJunction()) appendLinkedSourceDetails(tip, rNode, graph);
            if (!rNode.getExportTargets().isEmpty()) {
                tip.line(Theme.TEXT, text("gui.gtcalcboard.junction.export_targets_header"));
                for (CoreModelTypes.Ports.CrossPageTarget target : rNode.getExportTargets()) {
                    CoreStoragePages.Page targetPage = CoreStorage.PageRegistry.resolvePage(target.targetPageId());
                    String pName = targetPage != null && targetPage.name != null ? targetPage.name : target.targetPageId();
                    tip.line("→ " + pName + " [P" + target.priority() + "]" + (target.fixedLimit() > 0 ? fmt(" (Cap: %.1f)", target.fixedLimit()) : ""));
                }
            }
            if (rNode.hasTargetBatch()) { tip.hint(text("gui.gtcalcboard.eta.tooltip.click_edit")).hint(text("gui.gtcalcboard.eta.tooltip.shift_reset")); }
            else { tip.hint(text("gui.gtcalcboard.eta.tooltip.click_set")); }
            return show(graphics, font, screen, tip, mouseX, mouseY);
        }

        private static void appendJunctionFlowRates(Tip tip, CoreModelNode rNode, CoreModelRecipe.Stack rStack, CoreModelGraph graph, double upstreamSupply, double downstreamDemand, double downstreamEffDemand, Toggle hasSupply, Toggle isInputSource) {
            String supply = text("gui.gtcalcboard.tooltip.supply");
            String demand = text("gui.gtcalcboard.tooltip.demand");
            String surplus = " (" + text("gui.gtcalcboard.tooltip.surplus") + ")";
            String net = text("gui.gtcalcboard.eta.tooltip.rate");
            if (rNode.isFixedDrain()) { tip.value(text("gui.gtcalcboard.junction.supply_mode.fixed_drain"), "-" + ClientGuiFormat.formatRate(rNode.getExternalDrainRate(), rStack)); }
            if (rNode.getAllocatedExportRate() > 0.0) { tip.value(text("gui.gtcalcboard.junction.tooltip.cross_page_export"), "-" + ClientGuiFormat.formatRate(rNode.getAllocatedExportRate(), rStack)); }
            String supStr = Double.isInfinite(upstreamSupply) ? "∞" : ("+" + ClientGuiFormat.formatRate(upstreamSupply, rStack));
            if (hasSupply == Toggle.ON) tip.value(supply, supStr);
            if (downstreamDemand > EPS && !rNode.isFixedDrain()) { tip.value(demand, "-" + ClientGuiFormat.formatRate(downstreamDemand, rStack)); }
            if (downstreamEffDemand < downstreamDemand - 0.001 && !rNode.isFixedDrain()) { tip.line(text("gui.gtcalcboard.tooltip.upstream_throttled", ClientGuiFormat.formatRate(downstreamEffDemand, rStack))); }
            if (hasSupply == Toggle.ON && downstreamDemand > EPS) {
                double netSurplus = upstreamSupply - downstreamEffDemand;
                if (Double.isInfinite(upstreamSupply)) { tip.value(net, Theme.TEXT, "+∞", surplus); }
                else if (Math.abs(netSurplus) < EPS) { tip.value(net, Theme.POWER, supply + " = " + demand, ""); }
                else if (netSurplus > 0) { tip.value(net, Theme.TEXT, "+" + ClientGuiFormat.formatRate(netSurplus, rStack), surplus); }
                else { tip.value(net, Theme.PROBLEM, "-" + ClientGuiFormat.formatRate(-netSurplus, rStack), " (" + text("gui.gtcalcboard.tooltip.deficit") + ")"); }
            } else if (isInputSource == Toggle.ON) {
                double actualDrainRate = CoreSolverSummary.Eta.calculateNetOutflowRate(graph, rNode);
                tip.value(text("gui.gtcalcboard.dt.tooltip.rate"), Theme.TEXT, "-" + ClientGuiFormat.formatRate(actualDrainRate > EPS ? actualDrainRate : downstreamDemand, rStack), " (" + text("gui.gtcalcboard.tooltip.unconnected_raw") + ")");
            }
            else { tip.value(net, hasSupply == Toggle.ON ? supStr : "0/s"); }
        }

        private static void appendJunctionTargetBatch(Tip tip, CoreModelNode rNode, CoreModelRecipe.Stack rStack, CoreModelGraph graph, double upstreamSupply, double downstreamDemand, Toggle isInputSource) {
            double targetAmount = rNode.getTargetBatchAmount();
            tip.value(text(isInputSource == Toggle.ON ? "gui.gtcalcboard.dt.tooltip.target" : "gui.gtcalcboard.eta.tooltip.target"), ClientGuiFormat.formatBatchAmount(targetAmount, rStack.isFluid() ? Toggle.ON : Toggle.OFF));
            if (isInputSource == Toggle.ON) {
                // How long the stored amount lasts.
                double drainRate = CoreSolverSummary.Eta.calculateNetOutflowRate(graph, rNode);
                double depletionSec = CoreSolverSummary.Eta.calculateDepletionTime(graph, rNode, targetAmount, drainRate);
                tip.value(text("gui.gtcalcboard.dt.tooltip.duration"), ClientGuiFormat.formatETA(depletionSec));
            } else {
                // How long until the target amount is collected.
                double netSurplus = upstreamSupply - downstreamDemand;
                double effectiveRate = upstreamSupply > EPS ? (netSurplus > EPS ? netSurplus : upstreamSupply) : 0.0;
                double etaSec = CoreSolverSummary.Eta.calculateETA(graph, rNode, targetAmount, effectiveRate);
                tip.value(text("gui.gtcalcboard.eta.tooltip.duration"), ClientGuiFormat.formatETA(etaSec));
                double totalEU = CoreSolverSummary.Eta.calculateTotalEnergyForBatch(graph, rNode, targetAmount);
                if (totalEU > 0) { tip.value(text("gui.gtcalcboard.eta.tooltip.total_energy"), CoreUtil.Numbers.formatCompactNumber(totalEU) + " EU"); }
            }
        }

        private static void appendLinkedSourceDetails(Tip tip, CoreModelNode rNode, CoreModelGraph graph) {
            String srcPageId = rNode.getLinkedSourcePageId();
            String srcNodeId = rNode.getLinkedSourceNodeId();
            CoreStoragePages.Page srcPage = (!blank(srcPageId)) ? CoreStorage.PageRegistry.resolvePage(srcPageId) : null;
            CoreModelNode srcNode = (srcPage != null && srcNodeId != null) ? srcPage.graph.findNodeById(srcNodeId) : null;
            if (srcPage == null || srcNode == null) { tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.junction.badge_broken_link")); }
            else {
                tip.value(text("gui.gtcalcboard.junction.source_page_label"), !blank(srcPage.name) ? srcPage.name : srcPageId);
                tip.value(text("gui.gtcalcboard.junction.source_junction_label"), !blank(srcNode.name) ? srcNode.name : srcNodeId);
                int reqPri = CoreSolverWorkspace.getOutgoingMaxPriority(graph, rNode);
                if (reqPri > 0) tip.value(text("gui.gtcalcboard.junction.priority_label"), "P" + reqPri);
                CoreSolverWorkspace.SourceJunctionMetrics metrics = CoreSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode);
                CoreModelRecipe.Stack rStack = srcNode.getJunctionIngredient() != null ? srcNode.getJunctionIngredient() : rNode.getJunctionIngredient();
                double surplus = metrics.availableSurplus();
                tip.line(text("gui.gtcalcboard.junction.source_total_production", Double.isInfinite(metrics.totalProduction()) ? "∞" : "+" + ClientGuiFormat.formatRate(metrics.totalProduction(), rStack)));
                tip.line(text("gui.gtcalcboard.junction.source_total_usage", "-" + ClientGuiFormat.formatRate(metrics.totalUsage(), rStack)));
                tip.line(text("gui.gtcalcboard.junction.source_available_surplus", Double.isInfinite(surplus) ? "+∞" : surplus > EPS ? "+" + ClientGuiFormat.formatRate(surplus, rStack) : "0/s"));
                tip.hint(text("gui.gtcalcboard.junction.click_to_jump"));
            }
            CoreSolverWorkspace.WorkspaceFlowResult flowResult = CoreSolverWorkspace.lastResult;
            if (flowResult != null && flowResult.isCircular(rNode.id)) { tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.junction.badge_circular_loop")); }
        }
    }
}
