package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.FluidUnit
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.RateUnit
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.SplitMode
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.formatCompactNumber
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.core.CoreUtil.toggle
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.lwjgl.opengl.GL11
object ClientRenderTooltips {
    fun percent(value: Double) = fmt("%.1f%%", value)

    /** Tooltip lines: the first bright, the rest grey. Give a colour only when it means something. */
    class Tip : ArrayList<Component>() {
        fun line(text: String): Tip = apply { add(Component.literal(text)) }
        fun line(color: Int, text: String): Tip = apply { add(colored(color, text)) }
        /** "Label: value", with the value brighter than its label. */
        fun value(label: String, shown: String): Tip = value(label, Theme.TEXT, shown, "")
        fun value(label: String, color: Int, shown: String, after: String): Tip = apply { add(Component.literal(label + (if (label.endsWith(":")) " " else ": ")).append(colored(color, shown)).append(after)) }
        fun hint(text: String): Tip = line(Theme.FAINT, text)
        /** A key or click and what it does. */
        fun keys(keys: String, does: String): Tip = hint("$keys: $does")
        fun debug(label: String, value: Any?): Tip = hint("[Debug] $label: $value")

        /** Why a machine can't run. */
        fun problems(warnings: List<Component>): Tip = apply {
            line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.node_warning.inactive"))
            for (w in warnings) { line(Theme.PROBLEM, w.string) }
        }

        companion object { fun colored(color: Int, text: String): Component = Component.literal(text).withStyle { it.withColor(color) } }
    }

    fun show(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, lines: List<Component>, mouseX: Int, mouseY: Int): Boolean {
        Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screen.width, screen.height)
        return true
    }

    fun show(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, text: String, mouseX: Int, mouseY: Int) = show(graphics, font, screen, listOf(Component.literal(text)), mouseX, mouseY)

    object Board {
        /** Draws a tooltip beside the mouse, kept inside the (possibly scaled) board area. */
        fun renderComponentTooltip(graphics: GuiGraphics, font: Font, lines: List<Component>, mouseX: Int, mouseY: Int, screenWidth: Int, screenHeight: Int) {
            if (lines.isEmpty()) return
            // Text with line breaks becomes several lines.
            val shown = ArrayList<Component>(lines.size)
            for (line in lines) {
                val text = line.string
                if (text.contains("\n")) { for (part in text.split("\n").dropLastWhile { it.isEmpty() }) shown.add(Component.literal(part).withStyle(line.style)) }
                else { shown.add(line) }
            }
            var textW = 0
            for (line in shown) { textW = Math.max(textW, font.width(line)) }
            val w = textW + 10
            val h = shown.size * 10 + (if (shown.size > 1) 9 else 7)
            var x = mouseX + 10
            if (x + w > screenWidth) { x = Math.max(4, mouseX - 10 - w) }
            val y = clamp(mouseY - 14, 4, screenHeight - h)
            graphics.flush()
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
            RenderSystem.disableDepthTest()
            graphics.pose().pushPose()
            graphics.pose().translate(0.0f, 0.0f, 1400.0f)
            graphics.fill(x, y, x + w, y + h, Theme.PANEL)
            graphics.renderOutline(x, y, w, h, Theme.LINE)
            for (i in shown.indices) { graphics.drawString(font, shown[i], x + 5, y + 4 + i * 10 + (if (i > 0) 2 else 0), if (i == 0) Theme.TEXT else Theme.MUTED, false) }
            graphics.pose().popPose()
            graphics.flush()
            RenderSystem.enableDepthTest()
        }

        fun renderComponentTooltip(graphics: GuiGraphics, font: Font, lines: List<Component>, mouseX: Int, mouseY: Int) {
            val scaled = ClientGuiScreen.currentTransform?.takeIf { it.isScaled }
            renderComponentTooltip(graphics, font, lines, mouseX, mouseY, scaled?.virtualWidth ?: graphics.guiWidth(), scaled?.virtualHeight ?: graphics.guiHeight())
        }

        fun renderTooltip(graphics: GuiGraphics, font: Font, component: Component, mouseX: Int, mouseY: Int, screenWidth: Int, screenHeight: Int) { renderComponentTooltip(graphics, font, listOf(component), mouseX, mouseY, screenWidth, screenHeight) }
        fun renderTooltip(graphics: GuiGraphics, font: Font, component: Component, mouseX: Int, mouseY: Int) { renderComponentTooltip(graphics, font, listOf(component), mouseX, mouseY) }

        /** The board's tooltip for whatever is under the mouse: a card part, the drag hint, a box, note, or wire. */
        fun renderTooltips(screen: ClientGuiScreen, graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
            val cx = screen.toCanvasX(mouseX.toDouble())
            val cy = screen.toCanvasY(mouseY.toDouble())
            val graph = screen.graph
            val nodeWidgets = screen.nodeWidgets
            ClientRenderCard.hoveredSharedGroup = ""
            for (i in nodeWidgets.indices.reversed()) { if (renderSharedTagTooltip(screen, graphics, font, nodeWidgets[i], graph, cx, cy, mouseX, mouseY)) return }
            for (i in nodeWidgets.indices.reversed()) {
                val widget = nodeWidgets[i]
                if (widget.isPointInside(cx, cy) && renderWidgetHoverAction(screen, graphics, font, widget, graph, cx, cy, mouseX, mouseY)) { return }
            }
            if (!renderCanvasHandlerTooltips(screen, graphics, font, cx, cy, mouseX, mouseY)) { renderWireTooltip(screen, graphics, font, cx, cy, mouseX, mouseY) }
        }

        /** The tag under a shared card: every recipe's share of the machine, how busy it is and how many to build. */
        fun renderSharedTagTooltip(screen: ClientGuiScreen, graphics: GuiGraphics, font: Font, widget: ClientGuiCard, graph: CoreModelGraph, cx: Double, cy: Double, mouseX: Int, mouseY: Int): Boolean {
            val b = ClientRenderCard.sharedTagBounds(widget, font)
            if (b == null || cx < b[0] || cx > b[0] + b[2] || cy < b[1] || cy > b[1] + b[3]) return false
            ClientRenderCard.hoveredSharedGroup = widget.node.properties.get(CoreModelProps.SHARED_GROUP)
            val group = graph.sharedGroup(widget.node)
            val busy = graph.sharedBusy(group)
            val tip = Tip().line(text("gui.gtcalcboard.shared.title", widget.node.machineDisplayName))
            for (n in group) { tip.value(n.name?.takeIf { it.isNotBlank() } ?: n.machineDisplayName, "×" + ClientGuiFormat.formatExactNumber(n.machineCount)) }
            tip.line(text("gui.gtcalcboard.shared.busy", CoreModelGraph.machinesToBuild(busy), fmt("%.0f%%", CoreModelGraph.sharedLoad(busy) * 100.0)))
            tip.hint(text("gui.gtcalcboard.shared.hint"))
            return show(graphics, font, screen, tip, mouseX, mouseY)
        }

        fun renderWidgetHoverAction(screen: ClientGuiScreen, graphics: GuiGraphics, font: Font, widget: ClientGuiCard, graph: CoreModelGraph, cx: Double, cy: Double, mouseX: Int, mouseY: Int) = (widget.getLayoutBounds().menuBtnBounds.contains(cx, cy) && show(graphics, font, screen, text("gui.gtcalcboard.tooltip.card_menu"), mouseX, mouseY)) || (widget.getLayoutBounds().powerTierBounds.contains(cx, cy) && show(graphics, font, screen, Tip().line(text("gui.gtcalcboard.tooltip.power_tier", widget.node.powerTier!!.name)).apply { if (!widget.node.isModule) hint(text(if (widget.node.powerTiers().size > 1) "gui.gtcalcboard.tooltip.power_tier_hint" else "gui.gtcalcboard.tooltip.machine_tier_hint")) }, mouseX, mouseY)) || (widget.getLayoutBounds().tierBounds.contains(cx, cy) && show(graphics, font, screen, Tip().line(text("gui.gtcalcboard.tooltip.machine_tier", widget.node.targetTier!!.name)).hint(text("gui.gtcalcboard.tooltip.machine_tier_hint")), mouseX, mouseY)) || JunctionTip.renderJunctionTooltip(graphics, font, screen, widget, graph, mouseX, mouseY) || NodePort.renderPortTooltip(graphics, font, screen, widget, widget.getHoveredInputPortIndex(cx, cy), Side.INPUT, mouseX, mouseY) || NodePort.renderPortTooltip(graphics, font, screen, widget, widget.getHoveredOutputPortIndex(cx, cy), Side.OUTPUT, mouseX, mouseY) || (widget.getLayoutBounds().recipeBtnBounds.contains(cx, cy) && show(graphics, font, screen, Tip().line(text("gui.gtcalcboard.tooltip.switch_recipe")).hint(text("gui.gtcalcboard.tooltip.switch_recipe_hint")), mouseX, mouseY)) || renderMachineIconTooltip(screen, graphics, font, widget, cx, cy, mouseX, mouseY) || NodeControls.renderCountBoxTooltip(graphics, font, screen, widget, cx, cy, mouseX, mouseY) || NodeControls.renderCircuitBadgeTooltip(graphics, font, screen, widget, cx, cy, mouseX, mouseY) || (widget.getLayoutBounds().isHeaderHovered(cx, cy) && !widget.node.role.isOperational(graph) && show(graphics, font, screen, Tip().problems(widget.node.getOperationalWarnings(graph)), mouseX, mouseY))

        /** The machine in the middle of the card, or its name in the head row: its name, power, notes, and how to switch it. */
        fun renderMachineIconTooltip(screen: ClientGuiScreen, graphics: GuiGraphics, font: Font, widget: ClientGuiCard, cx: Double, cy: Double, mouseX: Int, mouseY: Int): Boolean {
            if (!widget.getLayoutBounds().machineIconBounds.contains(cx, cy) && !widget.getLayoutBounds().nameBtnBounds.contains(cx, cy)) { return false }
            val n = widget.node
            val graph = screen.graph
            val adapter = CoreMods.getAdapterForNode(n)
            val tip = Tip().line(n.machineDisplayName)
            if (n.isMultiblock) { tip.line(text("gui.gtcalcboard.tooltip.multiblock_structure")) }
            if (!n.role.isOperational(graph)) { tip.problems(n.getOperationalWarnings(graph)) }
            tip.addAll(adapter.buildEnergyTooltip(n))
            for (badge in CoreModelProps.Badges.getBadgesForNode(n, graph)) { tip.line(badge.text) }
            tip.hint(text("gui.gtcalcboard.tooltip.switch_machine_hint"))
            if (CoreStorage.isShowDebugInfo) {
                tip.debug("Node ID", n.id)
                n.recipeCategoryId?.let { tip.debug("Category", it) }
                tip.debug("Adapter", adapter.javaClass.simpleName + " (Priority " + adapter.priority + ")")
                n.machineIcon?.let { tip.debug("Machine Icon", it) }
            }
            return show(graphics, font, screen, tip, mouseX, mouseY)
        }

        fun renderCanvasHandlerTooltips(screen: ClientGuiScreen, graphics: GuiGraphics, font: Font, cx: Double, cy: Double, mouseX: Int, mouseY: Int): Boolean {
            val canvasHandler = screen.canvasHandler
            if (canvasHandler.ctx.wires.wireStartNode != null) { return show(graphics, font, screen, text(if (Screen.hasShiftDown()) "gui.gtcalcboard.tooltip.wire_mode_shift" else "gui.gtcalcboard.tooltip.wire_mode_normal"), mouseX, mouseY) }
            if (mouseY >= screen.headerBottomY) {
                val quickAdd = canvasHandler.ctx.quickAdd
                if (quickAdd.hasQuickAddMarker() && QuickAdd.renderQuickAddMarkerTooltips(graphics, font, screen, canvasHandler, quickAdd.quickAddMarkerCanvasX, quickAdd.quickAddMarkerCanvasY, cx, cy, mouseX, mouseY)) { return true }
                ClientRenderBox.renderBoxTooltips(graphics, font, screen.graph, cx, cy, mouseX, mouseY)
                ClientRender.Notes.renderNoteTooltips(graphics, font, screen.graph, cx, cy, mouseX, mouseY)
            }
            return false
        }

        fun renderWireTooltip(screen: ClientGuiScreen, graphics: GuiGraphics, font: Font, cx: Double, cy: Double, mouseX: Int, mouseY: Int) {
            if (mouseY < screen.headerBottomY) return
            val graph = screen.graph
            val edge = screen.wireRenderer.findHoveredWire(cx, cy, 8.0) ?: return
            val fromNode = graph.findNodeById(edge.fromNodeId) ?: return
            val toNode = graph.findNodeById(edge.toNodeId) ?: return
            val tip = Tip().line(fromNode.machineDisplayName + " → " + toNode.machineDisplayName)
            // The junction's ingredient, else the wire's output slot, else its input slot.
            val stack = (if (fromNode.isJunction) fromNode.junctionIngredient else null) ?: fromNode.outputs.getOrNull(edge.outputIndex) ?: toNode.inputs.getOrNull(edge.inputIndex)
            if (stack != null) { tip.line(stack.displayName) }
            val flow = CoreSolver.edgeFlow(graph, edge)
            val demand = if (!toNode.isVoidSink) CoreSolver.demand(graph, toNode, edge.inputIndex) else 0.0
            val flowLabel = text("gui.gtcalcboard.tooltip.allocated_flow")
            // Not red when short: other wires may feed the rest of the slot.
            if (demand > EPS) { tip.value(flowLabel, if (flow >= demand - EPS) Theme.POWER else Theme.TEXT, ClientGuiFormat.formatRate(flow, stack), " / " + ClientGuiFormat.formatRate(demand, stack) + " (" + percent(Math.min(100.0, flow / demand * 100.0)) + ")") }
            else { tip.value(flowLabel, ClientGuiFormat.formatRate(flow, stack)) }
            tip.line(if (edge.priority > 0) text("gui.gtcalcboard.tooltip.wire_priority", edge.priority) else text("gui.gtcalcboard.tooltip.wire_priority_default"))
            if ((fromNode.isJunction && fromNode.junctionSplitMode == SplitMode.WEIGHTED) || Math.abs(edge.weight - 1.0) > EPS) { tip.line(text("gui.gtcalcboard.tooltip.wire_weight", formatWeight(edge.weight))) }
            if (edge.hasFixedLimit()) { tip.value(text("gui.gtcalcboard.junction.fixed_limit"), ClientGuiFormat.formatRate(edge.fixedFlowLimit, stack)) }
            CompatPipes.fit(stack, flow)?.let { tip.value(CoreStorage.pipeMod.displayName, it.text) }
            tip.hint(text("gui.gtcalcboard.tooltip.wire_scroll_priority_hint"))
            show(graphics, font, screen, tip, mouseX, mouseY)
        }

        fun formatWeight(weight: Double) = if (!weight.isFinite() || weight < 0.0) "1" else if (weight == Math.floor(weight)) weight.toLong().toString() else fmt("%.2f", weight).replace(ClientGuiFormat.TRAILING_ZEROS, "")
    }

    object NodeControls {
        fun renderCircuitBadgeTooltip(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, widget: ClientGuiCard, cx: Double, cy: Double, mouseX: Int, mouseY: Int): Boolean {
            val circuit = widget.node.circuitNumber
            if (!widget.getLayoutBounds().circuitIconBounds.contains(cx, cy) || circuit < 0) return false
            return show(graphics, font, screen, Tip().line(text("gui.gtcalcboard.circuit_required", circuit)).line(text("gui.gtcalcboard.circuit_required_desc", circuit)), mouseX, mouseY)
        }

        /** The exact count, only when the big "x7.53" on the card is rounded. */
        fun renderCountBoxTooltip(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, widget: ClientGuiCard, cx: Double, cy: Double, mouseX: Int, mouseY: Int): Boolean {
            val count = widget.node.machineCount
            val exact = ClientGuiFormat.formatExactNumber(count)
            if (!widget.getLayoutBounds().countBoxBounds.contains(cx, cy) || exact.replace(",", "") == ClientGuiEditors.Count.formatCount(count)) return false
            return show(graphics, font, screen, Tip().value(text("gui.gtcalcboard.count"), exact), mouseX, mouseY)
        }
    }

    object NodePort {
        /** Formats a slot's rates: short, or short with the exact rate after it while Shift is held. */
        class Rates(val stack: CoreModelRecipe.Stack) {
            val showExact = toggle(Screen.hasShiftDown())

            fun of(rate: Double): String {
                val compact = ClientGuiFormat.formatRate(rate, stack)
                val exact = ClientGuiFormat.formatExactRate(rate, stack)
                return if (compact == exact || showExact == Toggle.OFF) compact else "$compact ($exact)"
            }
        }

        /** Tooltip for a recipe card slot: amounts, how well it is fed or used, chance, and the controls. */
        fun renderPortTooltip(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, widget: ClientGuiCard, idx: Int, side: Side, mouseX: Int, mouseY: Int): Boolean {
            val node = widget.node
            val stack = (if (side == Side.INPUT) node.inputs else node.outputs).getOrNull(idx) ?: return false
            val graph = screen.graph
            val isBatch = ClientGuiFormat.activeTimeUnit.isRecipeBatchMode
            val stats = if (side == Side.INPUT) (if (isBatch) graph.getBatchInputPortStats(node, idx) else graph.getInputPortStats(node, idx)) else if (isBatch) graph.getBatchOutputPortStats(node, idx) else graph.getOutputPortStats(node, idx)
            val rates = Rates(stack)
            var kind = text(if (side == Side.INPUT) "gui.gtcalcboard.input" else "gui.gtcalcboard.output")
            if (if (side == Side.INPUT) node.isAuxiliaryInputPort(idx) else node.isAuxiliaryOutputPort(idx)) {
                val proj = if (side == Side.INPUT) node.getProjectedInput(idx) else node.getProjectedOutput(idx)
                kind = text(if (side == Side.INPUT) "gui.gtcalcboard.port.auxiliary_input" else "gui.gtcalcboard.port.auxiliary_output")
                if (proj != null && !blank(proj.sourceAddonId)) { kind += " - " + proj.sourceAddonId }
            }
            val tip = Tip().line(stack.displayName).line(if (side == Side.INPUT) Theme.INPUT else Theme.OUTPUT, kind)
            if (side == Side.OUTPUT && node.portVisibility.isOutputPortVoided(idx)) { tip.line(Theme.VOIDED, text("gui.gtcalcboard.tooltip.voided_port")) }
            tip.value(text(if (side == Side.INPUT) "gui.gtcalcboard.tooltip.demand" else "gui.gtcalcboard.tooltip.production"), rates.of(stats.requiredOrProducedRate))
            if (side == Side.INPUT) { appendInputPortStats(tip, stats, rates, graph, node, idx) }
            else { appendOutputPortStats(tip, stats, rates) }
            appendChanceInfo(tip, node, stack, idx, side)
            if (CoreStorage.isShowDebugInfo) {
                tip.debug("Port", (if (side == Side.INPUT) "Input #" else "Output #") + idx)
                stack.id?.let { tip.debug("ID", it) }
            }
            if (side == Side.INPUT && stack.hasAlternatives()) { tip.keys(text("gui.gtcalcboard.tooltip.scroll_cycle"), text("gui.gtcalcboard.tooltip.tag_alts", (stack.alternatives.indexOf(stack.id) + 1).toString(), stack.alternatives.size.toString())) }
            // The controls show only while Shift is held, so the tooltip stays short and covers less of the board.
            if (rates.showExact == Toggle.OFF) { return show(graphics, font, screen, tip.keys("Shift", text("gui.gtcalcboard.tooltip.shift_more")), mouseX, mouseY) }
            tip.keys("Drag", text("gui.gtcalcboard.tooltip.drag_connect"))
            tip.keys("Shift+Drag", text("gui.gtcalcboard.tooltip.shift_auto_ratio"))
            if (side == Side.OUTPUT) { tip.keys("Ctrl+Click", text("gui.gtcalcboard.tooltip.port_target_rate")) }
            tip.keys("Right-Click", text("gui.gtcalcboard.tooltip.slot_menu"))
            if (side == Side.OUTPUT) { tip.keys("Ctrl/Alt+Right-Click", text("gui.gtcalcboard.tooltip.alt_right_click_void")) }
            tip.hint(text("gui.gtcalcboard.tooltip.recipes_uses"))
            return show(graphics, font, screen, tip, mouseX, mouseY)
        }

        /** Chance line, shown only for chanced slots; per-tier boosts show the base and boosted chance. */
        fun appendChanceInfo(tip: Tip, node: CoreModelNode, stack: CoreModelRecipe.Stack, idx: Int, side: Side) {
            val effChance = if (side == Side.INPUT) node.getEffectiveInputChance(idx) else node.getEffectiveOutputChance(idx)
            val boosted = Math.abs(stack.tierChanceBoost) > 0.00001
            if (effChance >= 1.0 && stack.chance >= 1.0 && !boosted) { return }
            if (effChance <= 0.0) {
                val reason = if (side == Side.OUTPUT && node.steamMode.isSteam) " (Steam Mode: No Byproducts)"
                    else if (side == Side.OUTPUT && CompatGregtechPower.isMaceratorNode(node)) " (Requires " + (if (node.recipeTier.ordinal > Voltage.HV.ordinal) node.recipeTier else Voltage.HV).name + "+)"
                    else ""
                tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.chance", "0") + reason)
                return
            }
            var line = text("gui.gtcalcboard.chance", fmt("%.1f", (if (boosted) stack.chance else effChance) * 100.0))
            if (boosted) {
                line += fmt(" (%+.1f%%/Tier", stack.tierChanceBoost * 100.0)
                if (node.tierDelta > 0 && Math.abs(effChance - stack.chance) > EPS) { line += " → " + percent(effChance * 100.0) }
                line += ")"
            }
            tip.line(line)
        }

        /** " (xx.x% stat)" */
        fun share(stats: CoreSolver.PortFlowStats, statKey: String) = " (" + percent(stats.percent) + " " + text(statKey) + ")"

        fun appendInputPortStats(tip: Tip, stats: CoreSolver.PortFlowStats, rates: Rates, graph: CoreModelGraph, node: CoreModelNode, inIdx: Int) {
            if (stats.wiring == Wiring.UNWIRED) {
                tip.hint(text("gui.gtcalcboard.tooltip.unconnected_raw"))
                return
            }
            val supply = text("gui.gtcalcboard.tooltip.supply")
            val got = rates.of(stats.connectedRate)
            val fulfilled = share(stats, "gui.gtcalcboard.tooltip.fulfilled")
            if (stats.isBalanced) { tip.value(supply, Theme.POWER, got, " (100%)") }
            else if (stats.recirculating == Toggle.ON) { appendSteadyStateRecirculatingStats(tip, stats, rates, node) }
            else if (stats.isInputDeficit) {
                if (stats.unfedDampedLoop == Toggle.ON) {
                    tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.tooltip.damped_loop_unfed_title"))
                    tip.line(text("gui.gtcalcboard.tooltip.damped_loop_unfed_desc"))
                    tip.value(text("gui.gtcalcboard.tooltip.recirculation_ratio"), Theme.TEXT, percent(stats.recirculationRatio * 100.0), " (" + text("gui.gtcalcboard.tooltip.damped_loop_deficit_note") + ")")
                    tip.line(Theme.TEXT, text("gui.gtcalcboard.tooltip.damped_loop_unfed_hint"))
                }
                val bufferNode = CoreSolver.findConnectedBufferNode(graph, node, inIdx)
                if (bufferNode != null) {
                    // A buffer junction feeds in bursts, so the machine runs part of the time.
                    tip.value(supply, Theme.CAUTION, got, fulfilled)
                    tip.line(Theme.CAUTION, text("gui.gtcalcboard.tooltip.intermittent_duty_cycle", percent(stats.percent)))
                    tip.line(text("gui.gtcalcboard.tooltip.buffer_charge_info", fmt("%.2fs", bufferNode.getJunctionChargeDuration(graph)), formatCompactNumber(bufferNode.junctionBufferSize)))
                } else {
                    tip.value(supply, Theme.PROBLEM, got, fulfilled)
                    tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.tooltip.deficit") + ": -" + rates.of(stats.requiredOrProducedRate - stats.connectedRate) + " (-" + percent((1.0 - stats.ratio) * 100.0) + ")")
                }
            } else if (stats.upstreamThrottled == Toggle.ON) {
                val surplus = Math.max(0.0, stats.connectedRate - stats.effectiveRate)
                tip.value(supply, Theme.TEXT, got, fulfilled)
                tip.line(text("gui.gtcalcboard.tooltip.upstream_throttled", rates.of(stats.effectiveRate)))
                if (surplus > EPS) { tip.value(text("gui.gtcalcboard.tooltip.surplus"), "+" + rates.of(surplus)) }
            } else {
                tip.value(supply, Theme.TEXT, got, fulfilled)
                tip.value(text("gui.gtcalcboard.tooltip.surplus"), Theme.TEXT, "+" + rates.of(Math.max(0.0, stats.connectedRate - stats.requiredOrProducedRate)), " (+" + percent(Math.max(0.0, (stats.ratio - 1.0) * 100.0)) + ")")
            }
            tip.hint(text("gui.gtcalcboard.tooltip.connected_producers", stats.connectionCount.toString()))
        }

        /** A loop that feeds itself: outside feed, the part that goes round, and the count that matches it. */
        fun appendSteadyStateRecirculatingStats(tip: Tip, stats: CoreSolver.PortFlowStats, rates: Rates, node: CoreModelNode) {
            tip.line(Theme.TEXT, text("gui.gtcalcboard.tooltip.steady_state_recirculating"))
            tip.value(text("gui.gtcalcboard.tooltip.external_net_feed"), rates.of(stats.externalSupplyRate))
            tip.value(text("gui.gtcalcboard.tooltip.internal_recirculation"), Theme.TEXT, rates.of(stats.loopSupplyRate), " (" + text("gui.gtcalcboard.tooltip.recirculation_ratio") + " " + percent(stats.recirculationRatio * 100.0) + ")")
            tip.value(text("gui.gtcalcboard.tooltip.total_recirculation_throughput"), rates.of(stats.connectedRate))
            tip.value(text("gui.gtcalcboard.tooltip.machine_effective_duty"), Theme.TEXT, percent(node.efficiency * 100.0), " (" + text("gui.gtcalcboard.tooltip.rated_capacity") + ": " + rates.of(stats.requiredOrProducedRate) + ")")
            val targetCount = if (stats.requiredOrProducedRate > EPS) Math.round(node.machineCount * (stats.connectedRate / stats.requiredOrProducedRate) * 1000.0) / 1000.0 else 1.0
            tip.hint(text("gui.gtcalcboard.tooltip.scale_to_steady_state", formatCompactNumber(targetCount)))
        }

        fun appendOutputPortStats(tip: Tip, stats: CoreSolver.PortFlowStats, rates: Rates) {
            if (stats.wiring == Wiring.UNWIRED) {
                tip.hint(text("gui.gtcalcboard.tooltip.unconnected_final"))
                return
            }
            val consumed = text("gui.gtcalcboard.tooltip.consumed")
            val used = rates.of(stats.connectedRate)
            if (stats.isBalanced) { tip.value(consumed, Theme.POWER, used, " (100%)") }
            else if (stats.isOutputSurplus) {
                tip.value(consumed, Theme.TEXT, used, share(stats, "gui.gtcalcboard.tooltip.consumed_stat"))
                tip.value(text("gui.gtcalcboard.tooltip.surplus"), Theme.TEXT, "+" + rates.of(stats.requiredOrProducedRate - stats.connectedRate), " (+" + percent((1.0 - stats.ratio) * 100.0) + ")")
            } else {
                tip.value(consumed, Theme.PROBLEM, used, share(stats, "gui.gtcalcboard.tooltip.demanded_stat"))
                tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.tooltip.deficit") + ": -" + rates.of(stats.connectedRate - stats.requiredOrProducedRate) + " (-" + percent((stats.ratio - 1.0) * 100.0) + ")")
            }
            tip.hint(text("gui.gtcalcboard.tooltip.connected_consumers", stats.connectionCount.toString()))
        }
    }

    object QuickAdd {
        /** The quick-add marker's buttons, and the extra flyout buttons when it came from a dragged wire. */
        fun renderQuickAddMarkerTooltips(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, canvasHandler: ClientGuiInput, qx: Double, qy: Double, cx: Double, cy: Double, mouseX: Int, mouseY: Int): Boolean {
            val markerHandler = canvasHandler.ctx.quickAdd
            val inJunctionCol = cx >= qx - 21 && cx <= qx - 1
            if (inJunctionCol && markerHandler.hasQuickAddWireContext()) {
                val inSub1 = cy >= qy - 34 && cy <= qy - 14
                val inSub2 = cy >= qy - 58 && cy <= qy - 38
                if (inSub1 || inSub2) {
                    renderFlyoutTooltip(graphics, font, screen, markerHandler, toggle(inSub1), toggle(inSub2), mouseX, mouseY)
                    return true
                }
            }
            if (cy < qy - 10 || cy > qy + 10) return false
            val key = if (cx >= qx - 44 && cx <= qx - 24) "gui.gtcalcboard.tooltip.quick_search" else if (inJunctionCol) "gui.gtcalcboard.tooltip.quick_junction" else if (cx >= qx + 2 && cx <= qx + 22) "gui.gtcalcboard.tooltip.quick_frame" else if (cx >= qx + 25 && cx <= qx + 45) "gui.gtcalcboard.tooltip.quick_note" else null
            return key != null && show(graphics, font, screen, text(key), mouseX, mouseY)
        }

        /** Short or spare: supply/drain below, infinite/void above. Otherwise only infinite/void. */
        fun renderFlyoutTooltip(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, markerHandler: ClientGuiCanvas.QuickAdd, inSub1: Toggle, inSub2: Toggle, mouseX: Int, mouseY: Int) {
            val srcNode = markerHandler.quickAddWireSourceNode
            val portIdx = markerHandler.quickAddWirePortIdx
            val side = markerHandler.quickAddWireSide
            val stack = markerHandler.quickAddWireStack
            val stackName = stack?.displayName ?: "Ingredient"
            val stats = if (srcNode != null) (if (side == Side.INPUT) screen.graph.getInputPortStats(srcNode, portIdx) else screen.graph.getOutputPortStats(srcNode, portIdx)) else null
            val missing = if (stats != null) Math.max(0.0, stats.requiredOrProducedRate - stats.connectedRate) else 0.0
            val twoButtons = missing > EPS
            if (twoButtons && inSub1 == Toggle.ON) { show(graphics, font, screen, text(if (side == Side.INPUT) "gui.gtcalcboard.tooltip.quick_supply" else "gui.gtcalcboard.tooltip.quick_drain", stackName, ClientGuiFormat.formatRate(missing, stack)), mouseX, mouseY) }
            else if (if (twoButtons) inSub2 == Toggle.ON else inSub1 == Toggle.ON) { show(graphics, font, screen, text(if (side == Side.INPUT) "gui.gtcalcboard.tooltip.quick_infinite" else "gui.gtcalcboard.tooltip.quick_void_sink", stackName), mouseX, mouseY) }
        }
    }

    object JunctionTip {
        /** Junction tooltip: flows in and out, buffer, target amount and time, and cross-page links. */
        fun renderJunctionTooltip(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, widget: ClientGuiCard, graph: CoreModelGraph, mouseX: Int, mouseY: Int): Boolean {
            val rNode = widget.node
            if (!rNode.isJunction) { return false }
            val rStack = rNode.inputs.firstOrNull() ?: return show(graphics, font, screen, if (rNode.naming == Naming.CUSTOM) rNode.name ?: "" else text("gui.gtcalcboard.tooltip.reroute_junction"), mouseX, mouseY)
            val hasIncoming = graph.connections.any { it.toNodeId == rNode.id && it.inputIndex == 0 }
            val upstreamSupply = CoreSolverWorkspace.calculateJunctionProduction(rNode, graph)
            var downstreamDemand = CoreSolver.portDemand(graph, rNode, 0, RateBasis.NOMINAL)
            var downstreamEffDemand = CoreSolver.portDemand(graph, rNode, 0, RateBasis.EFFECTIVE)
            if (rNode.isFixedDrain) {
                downstreamDemand += rNode.externalDrainRate
                downstreamEffDemand += rNode.externalDrainRate
            }
            if (rNode.allocatedExportRate > 0.0) {
                downstreamDemand += rNode.allocatedExportRate
                downstreamEffDemand += rNode.allocatedExportRate
            }
            val hasSupply = hasIncoming || rNode.isExternalSupply || rNode.isInfiniteSupply
            val isInputSource = toggle(!hasSupply && !rNode.isVoidSink && !rNode.isFixedDrain && downstreamDemand > EPS)
            val tip = Tip().line(if (rNode.naming == Naming.CUSTOM) rNode.name ?: "" else rStack.displayName)
            if (rNode.naming == Naming.CUSTOM) { tip.line(rStack.displayName) }
            if (rNode.hasTargetBatch()) { tip.line(text(if (isInputSource == Toggle.ON) "gui.gtcalcboard.dt.tooltip.title" else "gui.gtcalcboard.eta.tooltip.title")) }
            else if (rNode.naming == Naming.AUTO) { tip.line(text("gui.gtcalcboard.tooltip.reroute_junction")) }
            if (rNode.isJunctionBuffer) {
                val chargeSec = rNode.getJunctionChargeDuration(graph)
                tip.value(text("gui.gtcalcboard.junction.mode_buffer"), ClientGuiFormat.formatBatchAmount(rNode.junctionBufferSize, rStack.type))
                if (chargeSec > 0.0) { tip.line(text("gui.gtcalcboard.junction.charge_duration", fmt("%.2fs", chargeSec))) }
            }
            appendJunctionFlowRates(tip, rNode, rStack, graph, upstreamSupply, downstreamDemand, downstreamEffDemand, toggle(hasSupply), isInputSource)
            if (rNode.hasTargetBatch()) { appendJunctionTargetBatch(tip, rNode, rStack, graph, upstreamSupply, downstreamDemand, isInputSource) }
            if (rNode.isLinkedJunction) { appendLinkedSourceDetails(tip, rNode, graph) }
            if (rNode.exportTargets.isNotEmpty()) {
                tip.line(Theme.TEXT, text("gui.gtcalcboard.junction.export_targets_header"))
                for (target in rNode.exportTargets) { tip.line("→ " + (CoreStorage.PageRegistry.resolvePage(target.targetPageId)?.name ?: target.targetPageId) + " [P" + target.priority + "]" + (if (target.fixedLimit > 0) fmt(" (Cap: %.1f)", target.fixedLimit) else "")) }
            }
            if (rNode.hasTargetBatch()) { tip.hint(text("gui.gtcalcboard.eta.tooltip.click_edit")).hint(text("gui.gtcalcboard.eta.tooltip.shift_reset")) }
            else { tip.hint(text("gui.gtcalcboard.eta.tooltip.click_set")) }
            return show(graphics, font, screen, tip, mouseX, mouseY)
        }

        fun appendJunctionFlowRates(tip: Tip, rNode: CoreModelNode, rStack: CoreModelRecipe.Stack, graph: CoreModelGraph, upstreamSupply: Double, downstreamDemand: Double, downstreamEffDemand: Double, hasSupply: Toggle, isInputSource: Toggle) {
            val supply = text("gui.gtcalcboard.tooltip.supply")
            val demand = text("gui.gtcalcboard.tooltip.demand")
            val surplus = " (" + text("gui.gtcalcboard.tooltip.surplus") + ")"
            val net = text("gui.gtcalcboard.eta.tooltip.rate")
            if (rNode.isFixedDrain) { tip.value(text("gui.gtcalcboard.junction.supply_mode.fixed_drain"), "-" + ClientGuiFormat.formatRate(rNode.externalDrainRate, rStack)) }
            if (rNode.allocatedExportRate > 0.0) { tip.value(text("gui.gtcalcboard.junction.tooltip.cross_page_export"), "-" + ClientGuiFormat.formatRate(rNode.allocatedExportRate, rStack)) }
            val supStr = if (upstreamSupply.isInfinite()) "∞" else "+" + ClientGuiFormat.formatRate(upstreamSupply, rStack)
            if (hasSupply == Toggle.ON) { tip.value(supply, supStr) }
            if (downstreamDemand > EPS && !rNode.isFixedDrain) { tip.value(demand, "-" + ClientGuiFormat.formatRate(downstreamDemand, rStack)) }
            if (downstreamEffDemand < downstreamDemand - 0.001 && !rNode.isFixedDrain) { tip.line(text("gui.gtcalcboard.tooltip.upstream_throttled", ClientGuiFormat.formatRate(downstreamEffDemand, rStack))) }
            if (hasSupply == Toggle.ON && downstreamDemand > EPS) {
                val netSurplus = upstreamSupply - downstreamEffDemand
                if (upstreamSupply.isInfinite()) { tip.value(net, Theme.TEXT, "+∞", surplus) }
                else if (Math.abs(netSurplus) < EPS) { tip.value(net, Theme.POWER, "$supply = $demand", "") }
                else if (netSurplus > 0) { tip.value(net, Theme.TEXT, "+" + ClientGuiFormat.formatRate(netSurplus, rStack), surplus) }
                else { tip.value(net, Theme.PROBLEM, "-" + ClientGuiFormat.formatRate(-netSurplus, rStack), " (" + text("gui.gtcalcboard.tooltip.deficit") + ")") }
            } else if (isInputSource == Toggle.ON) {
                val actualDrainRate = CoreSolverSummary.Eta.calculateNetOutflowRate(graph, rNode)
                tip.value(text("gui.gtcalcboard.dt.tooltip.rate"), Theme.TEXT, "-" + ClientGuiFormat.formatRate(if (actualDrainRate > EPS) actualDrainRate else downstreamDemand, rStack), " (" + text("gui.gtcalcboard.tooltip.unconnected_raw") + ")")
            }
            else { tip.value(net, if (hasSupply == Toggle.ON) supStr else "0/s") }
        }

        fun appendJunctionTargetBatch(tip: Tip, rNode: CoreModelNode, rStack: CoreModelRecipe.Stack, graph: CoreModelGraph, upstreamSupply: Double, downstreamDemand: Double, isInputSource: Toggle) {
            val targetAmount = rNode.targetBatchAmount
            tip.value(text(if (isInputSource == Toggle.ON) "gui.gtcalcboard.dt.tooltip.target" else "gui.gtcalcboard.eta.tooltip.target"), ClientGuiFormat.formatBatchAmount(targetAmount, rStack.type))
            if (isInputSource == Toggle.ON) {
                // How long the stored amount lasts.
                tip.value(text("gui.gtcalcboard.dt.tooltip.duration"), ClientGuiFormat.formatETA(CoreSolverSummary.Eta.calculateDepletionTime(graph, rNode, targetAmount, CoreSolverSummary.Eta.calculateNetOutflowRate(graph, rNode))))
            } else {
                // How long until the target amount is collected.
                val netSurplus = upstreamSupply - downstreamDemand
                val effectiveRate = if (upstreamSupply > EPS) (if (netSurplus > EPS) netSurplus else upstreamSupply) else 0.0
                tip.value(text("gui.gtcalcboard.eta.tooltip.duration"), ClientGuiFormat.formatETA(CoreSolverSummary.Eta.calculateETA(graph, rNode, targetAmount, effectiveRate)))
                val totalEU = CoreSolverSummary.Eta.calculateTotalEnergyForBatch(graph, rNode, targetAmount)
                if (totalEU > 0) { tip.value(text("gui.gtcalcboard.eta.tooltip.total_energy"), formatCompactNumber(totalEU) + " EU") }
            }
        }

        fun appendLinkedSourceDetails(tip: Tip, rNode: CoreModelNode, graph: CoreModelGraph) {
            val srcPageId = rNode.linkedSourcePageId
            val srcNodeId = rNode.linkedSourceNodeId
            val srcPage = if (!blank(srcPageId)) CoreStorage.PageRegistry.resolvePage(srcPageId) else null
            val srcNode = srcPage?.graph?.findNodeById(srcNodeId)
            if (srcPage == null || srcNode == null) { tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.junction.badge_broken_link")) }
            else {
                tip.value(text("gui.gtcalcboard.junction.source_page_label"), if (!blank(srcPage.name)) srcPage.name else srcPageId)
                tip.value(text("gui.gtcalcboard.junction.source_junction_label"), if (!blank(srcNode.name)) srcNode.name!! else srcNodeId)
                val reqPri = CoreSolverWorkspace.getOutgoingMaxPriority(graph, rNode)
                if (reqPri > 0) { tip.value(text("gui.gtcalcboard.junction.priority_label"), "P$reqPri") }
                val metrics = CoreSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode)
                val rStack = srcNode.junctionIngredient ?: rNode.junctionIngredient
                val surplus = metrics.availableSurplus
                tip.line(text("gui.gtcalcboard.junction.source_total_production", if (metrics.totalProduction.isInfinite()) "∞" else "+" + ClientGuiFormat.formatRate(metrics.totalProduction, rStack)))
                tip.line(text("gui.gtcalcboard.junction.source_total_usage", "-" + ClientGuiFormat.formatRate(metrics.totalUsage, rStack)))
                tip.line(text("gui.gtcalcboard.junction.source_available_surplus", if (surplus.isInfinite()) "+∞" else if (surplus > EPS) "+" + ClientGuiFormat.formatRate(surplus, rStack) else "0/s"))
                tip.hint(text("gui.gtcalcboard.junction.click_to_jump"))
            }
            if (CoreSolverWorkspace.lastResult.isCircular(rNode.id)) { tip.line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.junction.badge_circular_loop")) }
        }
    }
}

/** Numbers, rates and amounts in the chosen time unit and fluid unit. */
object ClientGuiFormat {
    val BATCH_AMOUNT_PATTERN = Regex("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([a-zA-Z]+)?$")
    val TRAILING_ZEROS = Regex("\\.?0+$")

    var activeTimeUnit: RateUnit
        get() = CoreStorage.timeUnit
        set(unit) {
            CoreStorage.timeUnit = unit
            ClientGui.Prefs.onTimeUnitChanged(unit)
        }

    var activeFluidUnitMode: FluidUnit
        get() = CoreStorage.fluidUnitMode
        set(mode) {
            CoreStorage.fluidUnitMode = mode
            ClientGui.Prefs.onFluidUnitModeChanged(mode)
        }

    fun formatRate(rate: Double, stack: CoreModelRecipe.Stack?): String {
        if (stack != null && stack.isStressUnit) { return formatCompactNumber(rate) + " SU" }
        if (activeTimeUnit.isRecipeBatchMode) { return formatRecipeBatchAmount(rate, stack) }
        return formatRate(rate, stack?.type ?: Stack.Type.ITEM)
    }

    fun formatRate(rate: Double, type: Stack.Type): String {
        val timeUnit = activeTimeUnit
        if (timeUnit.isRecipeBatchMode) { return formatRecipeBatchAmount(rate, type) }
        val scaled = rate * timeUnit.factor
        val suffix = timeUnit.suffix
        val fluidMode = activeFluidUnitMode
        if (scaled == 0.0) { return zeroAmount(type) + suffix }
        if (type == Stack.Type.ITEM) { return formatScaled(scaled, "", suffix, Toggle.ON) }
        if (fluidMode == FluidUnit.ALWAYS_MB) { return formatScaled(scaled, " mB", suffix, Toggle.ON) }
        if (fluidMode == FluidUnit.ALWAYS_B) { return formatScaled(scaled / 1000.0, " B", suffix, Toggle.ON) }
        val abs = Math.abs(scaled)
        return when {
            abs >= 1000.0 -> formatCompactNumber(scaled / 1000.0) + " B" + suffix
            abs >= 10.0 -> fmt("%.0f mB%s", scaled, suffix)
            abs >= 1.0 -> formatWithTrimmedZeros(scaled, 1, " mB", suffix)
            abs >= 0.01 -> formatWithTrimmedZeros(scaled, 3, " mB", suffix)
            abs >= 0.0001 -> formatWithTrimmedZeros(scaled, 4, " mB", suffix)
            else -> formatCompactNumber(scaled) + " mB" + suffix
        }
    }

    /** Compact above 10k (and below 0.0001 when tinyCompact), otherwise fewer decimals the bigger the value. */
    fun formatScaled(value: Double, unit: String, suffix: String, tinyCompact: Toggle): String {
        val abs = Math.abs(value)
        if (abs >= 10_000.0 || (tinyCompact == Toggle.ON && !(abs >= 0.0001))) { return formatCompactNumber(value) + unit + suffix }
        return formatWithTrimmedZeros(value, selectBatchDecimals(abs), unit, suffix)
    }

    fun formatWithTrimmedZeros(value: Double, decimals: Int, unit: String, suffix: String) = fmt("%.${decimals}f", value).replace(TRAILING_ZEROS, "") + unit + suffix
    fun selectBatchDecimals(abs: Double) = if (abs >= 100.0) 1 else if (abs >= 1.0) 2 else if (abs >= 0.01) 3 else 4
    fun isWhole(value: Double) = Math.abs(value - Math.round(value)) < 0.0001

    /** "+made -used" in the chosen units, both in the same one. */
    fun formatFlow(made: Double, used: Double, stack: CoreModelRecipe.Stack): String {
        if (stack.isStressUnit || activeTimeUnit.isRecipeBatchMode) { return "+" + formatRecipeBatchAmount(made, stack) + " -" + formatRecipeBatchAmount(used, stack) }
        val timeUnit = activeTimeUnit
        val sa = made * timeUnit.factor
        val sb = used * timeUnit.factor
        if (!stack.isFluid) { return "+${formatCompactNumber(sa)} -${formatCompactNumber(sb)}${timeUnit.suffix}" }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_B || (fluidMode != FluidUnit.ALWAYS_MB && (Math.abs(sa) >= 1000.0 || Math.abs(sb) >= 1000.0))) { return "+${formatCompactNumber(sa / 1000.0)} -${formatCompactNumber(sb / 1000.0)} B${timeUnit.suffix}" }
        return "+${formatCompactNumber(sa)} -${formatCompactNumber(sb)} mB${timeUnit.suffix}"
    }

    fun formatRecipeBatchAmount(rawAmount: Double, stack: CoreModelRecipe.Stack?): String {
        if (stack != null && stack.isStressUnit) { return formatCompactNumber(rawAmount) + " SU" }
        return formatRecipeBatchAmount(rawAmount, stack?.type ?: Stack.Type.ITEM)
    }

    fun zeroAmount(type: Stack.Type) = if (type == Stack.Type.FLUID) (if (activeFluidUnitMode == FluidUnit.ALWAYS_B) "0 B" else "0 mB") else "0"

    fun formatRecipeBatchAmount(rawAmount: Double, type: Stack.Type): String {
        if (rawAmount == 0.0) { return zeroAmount(type) }
        val abs = Math.abs(rawAmount)
        if (type == Stack.Type.ITEM) {
            if (abs >= 10_000.0) { return formatCompactNumber(rawAmount) }
            return if (isWhole(rawAmount)) fmt("%.0f", rawAmount) else formatWithTrimmedZeros(rawAmount, selectBatchDecimals(abs), "", "")
        }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_MB) { return formatScaled(rawAmount, " mB", "", Toggle.OFF) }
        if (fluidMode == FluidUnit.ALWAYS_B) { return formatScaled(rawAmount / 1000.0, " B", "", Toggle.OFF) }
        if (abs >= 1000.0) { return if (isWhole(rawAmount / 1000.0)) fmt("%.0f B", rawAmount / 1000.0) else formatWithTrimmedZeros(rawAmount / 1000.0, 2, " B", "") }
        return if (isWhole(rawAmount)) fmt("%.0f mB", rawAmount) else formatWithTrimmedZeros(rawAmount, selectBatchDecimals(abs), " mB", "")
    }

    fun formatExactRate(rate: Double, stack: CoreModelRecipe.Stack): String {
        if (stack.isStressUnit) { return formatExactStress(rate) }
        return formatExactRate(rate, stack.type)
    }

    fun formatExactStress(rate: Double) = if (isWhole(rate)) fmt("%,.0f SU", rate) else fmt("%,.2f SU", rate).replace(Regex("\\.?0+ SU"), " SU")

    /** Exact rate with thousand separators, e.g. "1,080,000.00 B/s" or "3,200,000/s". */
    fun formatExactRate(rate: Double, type: Stack.Type): String {
        val timeUnit = activeTimeUnit
        if (timeUnit.isRecipeBatchMode) { return formatExactBatchAmount(rate, type) }
        val scaled = rate * timeUnit.factor
        val suffix = timeUnit.suffix
        val fluidMode = activeFluidUnitMode
        if (type == Stack.Type.ITEM) { return fmt("%,.4f%s", scaled, suffix).replace(Regex("\\.?0+$suffix"), suffix) }
        val abs = Math.abs(scaled)
        if (fluidMode == FluidUnit.ALWAYS_B || (fluidMode != FluidUnit.ALWAYS_MB && abs >= 1000.0)) { return fmt("%,.4f B%s", scaled / 1000.0, suffix).replace(Regex("\\.?0+ B$suffix"), " B$suffix") }
        if (fluidMode != FluidUnit.ALWAYS_MB && abs < 1.0) { return fmt("%,.4f mB%s", scaled, suffix).replace(Regex("\\.?0+ mB$suffix"), " mB$suffix") }
        return fmt("%,.2f mB%s", scaled, suffix)
    }

    fun formatExactBatchAmount(rawAmount: Double, type: Stack.Type): String {
        if (rawAmount == 0.0) { return zeroAmount(type) }
        if (type == Stack.Type.ITEM) { return if (isWhole(rawAmount)) fmt("%,.0f", rawAmount) else formatWithTrimmedZeros(rawAmount, 4, "", "") }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_MB) { return fmt(if (isWhole(rawAmount)) "%,.0f mB" else "%,.2f mB", rawAmount) }
        val bVal = rawAmount / 1000.0
        if (fluidMode == FluidUnit.ALWAYS_B) { return if (isWhole(bVal)) fmt("%,.0f B", bVal) else fmt("%,.4f B", bVal).replace(Regex("\\.?0+ B"), " B") }
        if (Math.abs(rawAmount) >= 1000.0) { return if (isWhole(bVal)) fmt("%,.0f B", bVal) else formatWithTrimmedZeros(bVal, 4, " B", "") }
        return if (isWhole(rawAmount)) fmt("%,.0f mB", rawAmount) else formatWithTrimmedZeros(rawAmount, 4, " mB", "")
    }

    /** Exact number with thousand separators, e.g. "18,186,905,076,480". */
    fun formatExactNumber(v: Double) = if (v == v.toLong().toDouble()) fmt("%,d", v.toLong()) else fmt("%,.4f", v).replace(TRAILING_ZEROS, "")

    /** Duration like "< 1s", "24.5s", "24m 52s", "1h 30m", "2d 14h" or "∞". */
    fun formatETA(seconds: Double) = when {
        seconds.isNaN() || seconds.isInfinite() || seconds <= 0.0 -> "∞"
        seconds < 1.0 -> "< 1s"
        seconds < 60.0 -> fmt("%.1fs", seconds).replace(Regex("\\.0s$"), "s")
        seconds < 3600.0 -> twoPart(seconds, 60.0, 1.0, 60, "m", "s")
        seconds < 86400.0 -> twoPart(seconds, 3600.0, 60.0, 60, "h", "m")
        else -> twoPart(seconds, 86400.0, 3600.0, 24, "d", "h")
    }

    fun twoPart(seconds: Double, big: Double, small: Double, perBig: Long, bigUnit: String, smallUnit: String): String {
        var a = (seconds / big).toLong()
        var b = Math.round((seconds % big) / small)
        if (b >= perBig) {
            a += 1
            b = 0
        }
        return if (b > 0) "$a$bigUnit $b$smallUnit" else "$a$bigUnit"
    }

    /** Batch goal amount for cards, e.g. "100x", "1k x", "10 B", "500 mB". */
    fun formatBatchAmount(amount: Double, type: Stack.Type): String {
        if (amount <= 0.0) { return "0" }
        if (type == Stack.Type.FLUID) { return if (usesBuckets(amount)) formatCompactNumber(amount / 1000.0) + " B" else formatCompactNumber(amount) + " mB" }
        if (amount < 1_000_000.0 && amount == amount.toLong().toDouble()) { return formatExactNumber(amount) + "x" }
        return formatCompactNumber(amount) + "x"
    }

    fun usesBuckets(amount: Double) = activeFluidUnitMode.let { it == FluidUnit.ALWAYS_B || (it != FluidUnit.ALWAYS_MB && amount >= 1000.0) }

    /**
     * Parses a typed batch amount with an optional unit ("100.1B", "500mB", "10k", "2st", "64x").
     * Returns mB for fluids and a count for items. "MB" means megabuckets, any other case of "mb" means mB,
     * and "m" means mB for fluids but million for items.
     */
    fun parseBatchAmount(input: String?, type: Stack.Type): Double {
        val match = BATCH_AMOUNT_PATTERN.matchEntire(input?.trim()?.replace(",", "") ?: return 0.0) ?: return 0.0
        val value = match.groupValues[1].toDouble()
        val unit = match.groups[2]?.value ?: return value
        if (unit == "MB") { return value * 1_000_000_000.0 }
        if (unit == "m") { return if (type == Stack.Type.FLUID) value else value * 1_000_000.0 }
        return value * when (unit.lowercase()) {
            "st", "stack", "stacks", "stk" -> 64.0
            "megabucket", "megabuckets", "g" -> 1_000_000_000.0
            "b", "bucket", "buckets" -> if (type == Stack.Type.FLUID) 1000.0 else 1.0
            "kb", "m" -> 1_000_000.0
            "gb", "gigabucket", "gigabuckets", "t" -> 1_000_000_000_000.0
            "k" -> 1_000.0
            else -> 1.0
        }
    }

    /** An amount as editable text for input fields. */
    fun formatEditAmount(amount: Double, type: Stack.Type): String {
        if (amount <= 0.0) { return if (type == Stack.Type.FLUID) (if (activeFluidUnitMode == FluidUnit.ALWAYS_MB) "10000mB" else "10B") else "100" }
        if (type == Stack.Type.ITEM) { return formatCleanNumber(amount) }
        return if (usesBuckets(amount)) formatCleanNumber(amount / 1000.0) + "B" else formatCleanNumber(amount) + "mB"
    }

    fun formatCleanNumber(v: Double) = if (v == v.toLong().toDouble()) v.toLong().toString() else fmt("%.4f", v).replace(TRAILING_ZEROS, "")
}
