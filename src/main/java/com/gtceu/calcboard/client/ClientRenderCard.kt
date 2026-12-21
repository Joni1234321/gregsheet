package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.client.ClientGuiLayout.Bounds
import com.gtceu.calcboard.client.ClientGuiLayout.Bounds.*
import com.gtceu.calcboard.client.ClientRenderTooltips.Tip
import com.gtceu.calcboard.compat.CompatPipes
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelNode.Facing
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.formatCompactNumber
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
/** Draws recipe cards, junctions and module pins on the board. */
object ClientRenderCard {
    val MACHINE_ICON_CACHE = ConcurrentHashMap<ResourceLocation, ItemStack>()
    /** The shared machine group whose tag is under the mouse, so its cards light up. Set by the tooltip pass. */
    var hoveredSharedGroup = ""
    /** Where the name starts in the head row, right of the tier label. */
    fun nameX(node: CoreModelNode) = if (ClientGuiLayout.showsTier(node)) 8 + ClientGui.TierLabel.width(node.targetTier!!) else 6
    val BOLT = arrayOf("....XX", "...XX.", "..XX..", ".XXXXX", "XXXXX.", "..XX..", ".XX...", "XX....")
    fun getOrCreateMachineIcon(iconId: ResourceLocation?): ItemStack = if (iconId == null) ItemStack.EMPTY else MACHINE_ICON_CACHE.computeIfAbsent(iconId) { CoreUtil.stackOf(it) }
    fun graphOf(widget: ClientGuiCard) = widget.parent?.graph ?: (Minecraft.getInstance().screen as? ClientGuiScreen)?.graph
    fun isNodeSelected(node: CoreModelNode) = !ClientRender.ExportScope.isActive && (Minecraft.getInstance().screen as? ClientGuiScreen)?.selectionModel?.isSelected(node.id) == true

    fun render(widget: ClientGuiCard, graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
        val node = widget.node
        val font = Minecraft.getInstance().font
        val x = node.posX.toInt()
        val y = node.posY.toInt()
        val cardW = node.cardWidth
        val height = widget.height
        if (node.isJunction) {
            renderJunction(widget, graphics, font, x, y, mouseX, mouseY)
            return
        }
        val exporting = ClientRender.ExportScope.isActive
        val screen = Minecraft.getInstance().screen as? ClientGuiScreen
        val graph = graphOf(widget)
        val reason = if (graph == null) null else CoreSolver.reason(graph, node)
        if (!exporting && (screen != null && screen.dialogManager.isAnyModalOpen || (screen?.zoom ?: ClientGuiScreen.lastZoom) < 0.35)) {
            renderLOD(graphics, font, widget, x, y, cardW, height, node, reason)
            return
        }
        val isOperational = if (node.role.isOperational(graph)) Toggle.ON else Toggle.OFF
        // Hover effects only follow the mouse while it is over this card or a wire dot on its edge.
        val bounds = widget.getLayoutBounds()
        val isCardHovered = !exporting && bounds.isPointInside(mouseX.toDouble(), mouseY.toDouble())
        val activeMouseX = if (isCardHovered) mouseX else -9999
        val activeMouseY = if (isCardHovered) mouseY else -9999
        val textCache = widget.textCache
        textCache.update(widget, graph, node)
        renderCardBorder(graphics, node, x, y, cardW, height, isOperational, if (isCardHovered) Toggle.ON else Toggle.OFF, reason)
        if (reason != null) { renderReason(graphics, font, node, bounds, reason) }
        renderHead(widget, graphics, font, node, bounds, x, y, cardW, textCache, activeMouseX, activeMouseY)
        renderTiles(graphics, font, node, bounds, textCache, reason, activeMouseX, activeMouseY)
        renderMachine(graphics, font, node, bounds, x, cardW, activeMouseX, activeMouseY)
        renderCount(widget, graphics, font, bounds, if (isCardHovered) Toggle.ON else Toggle.OFF, activeMouseX, activeMouseY, isOperational)
        if (!bounds.circuitIconBounds.isEmpty) { renderCircuitIcon(graphics, font, node.circuitNumber, bounds.circuitIconBounds, activeMouseX, activeMouseY) }
        if (node.portVisibility.totalHiddenCount > 0) { renderHiddenPortsBadge(widget, graphics, font, node, activeMouseX, activeMouseY) }
        renderSharedTag(widget, graphics, font, mouseX, mouseY)
        widget.hiddenPortsPopup.render(graphics, mouseX, mouseY)
        if (isCardHovered) {
            val c = if (bounds.resizeHandleBounds.contains(mouseX, mouseY)) Theme.TEXT else Theme.FAINT
            graphics.fill(x + cardW - 5, y + height - 2, x + cardW - 2, y + height - 1, c)
            graphics.fill(x + cardW - 2, y + height - 5, x + cardW - 1, y + height - 1, c)
        }
    }

    /** Where the shared machine tag hangs under a card, {x, y, w, h}, or null when the card has a machine of its own. */
    fun sharedTagBounds(widget: ClientGuiCard, font: Font) = sharedTag(widget)?.let { intArrayOf(widget.node.posX.toInt() + 4, widget.node.posY.toInt() + widget.height, font.width(it) + 6, 11) }

    /** The shared tag's text from the card's text cache, or null when the card has a machine of its own. */
    fun sharedTag(widget: ClientGuiCard): String? {
        if (widget.node.properties.get(CoreModelProps.SHARED_GROUP).isEmpty()) return null
        widget.textCache.update(widget, graphOf(widget), widget.node)
        return widget.textCache.shared
    }

    /** "Shared 1/3 · build 2 · 90% busy": place in group, machines needed, and how busy unless always. */
    fun sharedTagText(graph: CoreModelGraph, node: CoreModelNode): String {
        val group = graph.sharedGroup(node)
        val busy = graph.sharedBusy(group)
        val load = Math.round(CoreModelGraph.sharedLoad(busy) * 100.0)
        val build = CoreModelGraph.machinesToBuild(busy)
        return (if (load >= 100) Component.translatable("gui.gtcalcboard.shared.tag", group.indexOf(node) + 1, group.size, build) else Component.translatable("gui.gtcalcboard.shared.tag_busy", group.indexOf(node) + 1, group.size, build, load)).string
    }

    fun renderSharedTag(widget: ClientGuiCard, graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
        val b = sharedTagBounds(widget, font) ?: return
        val hover = !ClientRender.ExportScope.isActive && mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3]
        if (hover) { Theme.hoverBox(graphics, b[0], b[1], b[2], b[3]) }
        else {
            graphics.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], Theme.BAR)
            graphics.renderOutline(b[0], b[1], b[2], b[3], Theme.CARD_LINE)
        }
        graphics.drawString(font, sharedTag(widget), b[0] + 3, b[1] + 2, if (hover) Theme.TEXT else Theme.MUTED, false)
    }

    /** Card with a 1px edge whose corner pixels are cut, and a soft shadow down and to the right. A top line marks modules, generators, fusion and the Balance target; a stopped machine's edge is red, and a dead loop's pulses. */
    fun renderCardBorder(graphics: GuiGraphics, node: CoreModelNode, x: Int, y: Int, cardW: Int, height: Int, isOperational: Toggle, hovered: Toggle, reason: CoreSolver.Reason?) {
        graphics.fill(x + 2, y + height, x + cardW, y + height + 2, 0x55000000)
        graphics.fill(x + cardW, y + 2, x + cardW + 2, y + height, 0x55000000)
        graphics.fill(x + 1, y + 1, x + cardW - 1, y + height - 1, if (isOperational == Toggle.ON) Theme.CARD else Theme.PROBLEM_FILL)
        val accent = if (node.anchoring == Anchoring.ANCHOR) Theme.SELECTED else if (node.isModule) Theme.MODULE else if (node.isFusion) Theme.FUSION else if (node.isGenerator) Theme.POWER else 0
        if (accent != 0) { graphics.fill(x + 1, y + 1, x + cardW - 1, y + 3, accent) }
        val outline: Int
        if (isNodeSelected(node)) {
            outline = Theme.SELECTED
            cutOutline(graphics, x - 1, y - 1, x + cardW + 1, y + height + 1, Theme.alpha(Theme.SELECTED, 0x88))
        } else if ((Minecraft.getInstance().screen as? ClientGuiScreen)?.summaryOverlay?.highlightIds?.contains(node.id) == true || hoveredSharedGroup.isNotEmpty() && hoveredSharedGroup == node.properties.get(CoreModelProps.SHARED_GROUP)) {
            // Lit up by the Overview row or the shared machine tag under the mouse.
            outline = Theme.TEXT
            cutOutline(graphics, x - 1, y - 1, x + cardW + 1, y + height + 1, Theme.alpha(Theme.TEXT, 0x88))
        }
        else if (isOperational == Toggle.OFF || reason != null && reason.kind != CoreSolver.Reason.Kind.SHORT) { outline = Theme.PROBLEM }
        else { outline = if (hovered == Toggle.ON) Theme.HOVER_LINE else Theme.CARD_LINE }
        cutOutline(graphics, x, y, x + cardW, y + height, outline)
        if (reason != null && reason.kind == CoreSolver.Reason.Kind.DEAD_LOOP) { cutOutline(graphics, x - 2, y - 2, x + cardW + 2, y + height + 2, Theme.alpha(Theme.PROBLEM, pulse())) }
    }

    /** A dead loop's outline alpha, rising and falling about every 1.6 s; steady in an image export. */
    fun pulse() = if (ClientRender.ExportScope.isActive) 0xFF else 0x40 + (0xBF * (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 250.0))).toInt()
    /** The reason bar's colour: amber when short, red when stopped. */
    fun reasonColor(reason: CoreSolver.Reason) = if (reason.kind == CoreSolver.Reason.Kind.SHORT) Theme.OUTPUT else Theme.PROBLEM

    /** The bar along the foot, "62% · short Iron Dust". The input tile it names is tinted by renderTile. */
    fun renderReason(graphics: GuiGraphics, font: Font, node: CoreModelNode, bounds: Bounds, reason: CoreSolver.Reason) {
        val color = reasonColor(reason)
        val bar = bounds.reasonBarBounds
        if (bar.isEmpty) return
        graphics.fill(bar.x + 1, bar.y, bar.x + bar.width - 1, bar.y + bar.height - 1, Theme.alpha(color, 0x30))
        graphics.fill(bar.x + 1, bar.y, bar.x + bar.width - 1, bar.y + 1, Theme.alpha(color, 0x99))
        graphics.drawString(font, fit(font, reason.text(node), bar.width - 8), bar.x + 4, bar.y + 2, color, false)
    }

    /** Text cut with ".." to fit the room. */
    fun fit(font: Font, text: String, room: Int) = if (font.width(text) <= room) text else font.plainSubstrByWidth(text, Math.max(0, room - font.width(".."))) + ".."

    /** The head row: the tier label, the name (click the machine part to pick another machine, "(recipe) ▾" for another recipe) or the name editor, and the menu button at the right. */
    fun renderHead(widget: ClientGuiCard, graphics: GuiGraphics, font: Font, node: CoreModelNode, b: Bounds, x: Int, y: Int, cardW: Int, textCache: TextCache, mx: Int, my: Int) {
        val menu = b.menuBtnBounds
        val menuHover = menu.contains(mx, my)
        if (menuHover) { Theme.hoverBox(graphics, menu.x, menu.y, menu.width, menu.height) }
        if (!ClientRender.ExportScope.isActive && ClientTutorial.isNodeMenuGlowing(node.id)) { graphics.renderOutline(menu.x - 1, menu.y - 1, menu.width + 2, menu.height + 2, ClientTutorial.getGlowBorderColor(Theme.SELECTED)) }
        for (i in 0 until 3) { graphics.fill(menu.x + 3, menu.y + 3 + 3 * i, menu.x + menu.width - 3, menu.y + 4 + 3 * i, if (menuHover) Theme.TEXT else Theme.MUTED) }
        if (ClientGuiLayout.showsTier(node)) { ClientGui.TierLabel.draw(graphics, node.targetTier!!, x + 4, y + 4) }
        val right = menu.x - 4
        val nameEditor = widget.nameEditor
        if (nameEditor.editor.isEditing == Toggle.ON) {
            graphics.fill(x + nameX(node) - 2, y + 3, right, y + 15, Theme.BAR)
            graphics.renderOutline(x + nameX(node) - 2, y + 3, right - x - nameX(node) + 2, 12, Theme.SELECTED)
            val editor = nameEditor.editor
            if (editor.hasSelection()) { drawSelectedText(graphics, font, editor.text, editor.selectionStart, editor.selectionEnd, x + nameX(node), y + 4, y + 14, y + 5) }
            else { graphics.drawString(font, nameEditor.displayText, x + nameX(node), y + 5, Theme.TEXT, false) }
            return
        }
        val name = b.nameBtnBounds
        val nameHover = name.contains(mx, my)
        val recipe = b.recipeBtnBounds
        if (recipe.contains(mx, my)) { Theme.hoverBox(graphics, recipe.x, recipe.y, recipe.width, recipe.height) }
        else if (nameHover) { Theme.hoverBox(graphics, name.x, name.y, recipe.x - name.x, name.height) }
        val room = if (name.isEmpty) right - x - nameX(node) else name.width - 14
        val bracket = textCache.title.indexOf(" (")
        val title = fit(font, if (font.width(textCache.title) > room && bracket > 0) textCache.title.substring(0, bracket) else textCache.title, room)
        graphics.drawString(font, title, x + nameX(node), y + 5, if (nameHover) Theme.TEXT else textCache.titleColor, false)
        if (name.isEmpty) return
        val ax = x + nameX(node) + font.width(title) + 4
        val color = if (nameHover) Theme.TEXT else Theme.FAINT
        for (r in 0 until 3) { graphics.fill(ax + r, y + 8 + r, ax + 5 - r, y + 9 + r, color) }
    }

    /** Draws the editor text with its selection highlighted. */
    fun drawSelectedText(graphics: GuiGraphics, font: Font, fullTxt: String, selStart: Int, selEnd: Int, textX: Int, selTop: Int, selBottom: Int, textY: Int) {
        val beforeW = font.width(fullTxt.substring(0, selStart))
        graphics.fill(textX + beforeW, selTop, textX + beforeW + font.width(fullTxt.substring(selStart, selEnd)), selBottom, Theme.alpha(Theme.INPUT, 0x66))
        graphics.drawString(font, fullTxt, textX, textY, Theme.TEXT, false)
    }

    /** A 12px square button with one symbol. */
    fun smallButton(graphics: GuiGraphics, font: Font, b: RectBounds, symbol: String, mx: Int, my: Int, color: Int, on: Toggle) {
        if (b.isEmpty) return
        val hover = b.contains(mx, my)
        graphics.fill(b.x, b.y, b.x + b.width, b.y + b.height, if (on == Toggle.ON) Theme.alpha(color, 0x40) else if (hover) Theme.ROW_HOVER else Theme.BAR)
        graphics.renderOutline(b.x, b.y, b.width, b.height, if (hover || on == Toggle.ON) color else Theme.SLOT_LINE)
        graphics.drawString(font, symbol, b.x + (b.width - font.width(symbol) + 1) / 2, b.y + 2, if (hover || on == Toggle.ON) color else Theme.MUTED, false)
    }

    /** The machine, drawn twice the size of an item. A module shows its main output, or its symbol when it makes nothing. */
    fun renderMachine(graphics: GuiGraphics, font: Font, node: CoreModelNode, bounds: Bounds, x: Int, cardW: Int, mx: Int, my: Int) {
        val iconY = bounds.countBoxBounds.y - 34
        val iconX = x + (cardW - 32) / 2
        val stack = if (node.isModule) CoreSolverModules.main(node.outputs).orElse(null)?.let { if (it.isFluid) ItemStack.EMPTY else getOrCreateMachineIcon(it.id) } ?: ItemStack.EMPTY else getOrCreateMachineIcon(node.machineIcon)
        if (bounds.machineIconBounds.contains(mx, my)) { Theme.hoverBox(graphics, iconX - 2, iconY - 2, 36, 36) }
        if (ClientTutorial.isMachineIconGlowing(node.id)) { graphics.renderOutline(iconX - 2, iconY - 2, 36, 36, ClientTutorial.getGlowBorderColor(Theme.SELECTED)) }
        graphics.pose().pushPose()
        graphics.pose().translate(iconX.toFloat(), iconY.toFloat(), 0f)
        graphics.pose().scale(2.0f, 2.0f, 1.0f)
        if (!stack.isEmpty) { ClientRender.Ingredients.renderItemStack(graphics, stack, 0, 0) }
        else {
            val symbol = if (node.isModule) "▦" else "?"
            graphics.drawString(font, symbol, 8 - font.width(symbol) / 2, 4, if (node.isModule) Theme.MODULE else Theme.FAINT, false)
        }
        graphics.pose().popPose()
    }

    /** The machine count, large, with - and + beside it on hover. Click to type a count, scroll to change it. */
    fun renderCount(widget: ClientGuiCard, graphics: GuiGraphics, font: Font, bounds: Bounds, isCardHovered: Toggle, mx: Int, my: Int, isOperational: Toggle) {
        val countEditor = widget.countEditor
        val box = bounds.countBoxBounds
        if (countEditor.editor.isEditing == Toggle.ON) {
            graphics.fill(box.x, box.y, box.x + box.width, box.y + box.height, Theme.BAR)
            graphics.renderOutline(box.x, box.y, box.width, box.height, Theme.SELECTED)
            val editor = countEditor.editor
            val text = countEditor.displayText
            val textX = box.x + (box.width - font.width(text)) / 2
            if (editor.hasSelection()) { drawSelectedText(graphics, font, editor.text, editor.selectionStart, editor.selectionEnd, textX, box.y + 2, box.y + 12, box.y + 3) }
            else { graphics.drawString(font, text, textX, box.y + 3, Theme.TEXT, false) }
            return
        }
        if (box.contains(mx, my)) { Theme.hoverBox(graphics, box.x, box.y, box.width, box.height) }
        val text = "×" + countEditor.displayText
        graphics.pose().pushPose()
        graphics.pose().translate(box.x + box.width / 2.0f, box.y + box.height / 2.0f, 0f)
        val scale = ClientGui.crisp(graphics, bounds.countScale)
        graphics.pose().scale(scale, scale, 1.0f)
        graphics.drawString(font, text, -font.width(text) / 2, -4, if (isOperational == Toggle.ON) Theme.TEXT else Theme.PROBLEM, false)
        graphics.pose().popPose()
        if (isCardHovered == Toggle.ON) {
            smallButton(graphics, font, bounds.countMinusBtnBounds, "-", mx, my, Theme.TEXT, Toggle.OFF)
            smallButton(graphics, font, bounds.countPlusBtnBounds, "+", mx, my, Theme.TEXT, Toggle.OFF)
        }
    }

    fun renderCircuitIcon(graphics: GuiGraphics, font: Font, circuit: Int, bounds: RectBounds, mouseX: Int, mouseY: Int) {
        val cx = bounds.x
        val cy = bounds.y
        val stack = ClientRender.Ingredients.getProgrammedCircuitStack(circuit)
        if (!stack.isEmpty) {
            graphics.renderItem(stack, cx, cy)
            // Without GregTech the fallback item gets the number drawn on it.
            if (stack.`is`(Items.REPEATER)) {
                val numStr = circuit.toString()
                graphics.pose().pushPose()
                graphics.pose().translate(cx + 8f, cy + 8f, 200.0f)
                graphics.pose().scale(0.7f, 0.7f, 1.0f)
                graphics.drawString(font, numStr, -font.width(numStr) / 2, -4, Theme.POWER, true)
                graphics.pose().popPose()
            }
        }
        if (bounds.contains(mouseX, mouseY)) { graphics.renderOutline(cx - 1, cy - 1, bounds.width + 2, bounds.height + 2, Theme.HOVER_LINE) }
    }

    /** The slot tiles down both edges, each with its wire dot on the card edge (not steam, which takes no wire), and the power tile when it is no slot. */
    fun renderTiles(graphics: GuiGraphics, font: Font, node: CoreModelNode, bounds: Bounds, textCache: TextCache, reason: CoreSolver.Reason?, mx: Int, my: Int) {
        val power = bounds.powerTileBounds
        if (!power.isEmpty && bounds.findPort(Side.INPUT, node.powerSlot()) == null) { powerTile(graphics, font, power, if (node.facing == Facing.NORMAL) Toggle.ON else Toggle.OFF, textCache.power, textCache.powerColor, textCache.powerNote, Theme.alpha(Theme.WIRE_POWER, 0x88), bounds.powerTierBounds.width) }
        val tier = bounds.powerTierBounds
        if (!tier.isEmpty) {
            ClientGui.TierLabel.draw(graphics, node.powerTier, tier.x, tier.y)
            if (tier.contains(mx, my) && node.powerTiers().size > 1) { graphics.renderOutline(tier.x - 1, tier.y - 1, tier.width + 2, tier.height + 2, Theme.HOVER_LINE) }
        }
        for (port in bounds.ports(Side.INPUT)) { renderTile(graphics, font, node, port, textCache, reason, mx, my) }
        for (port in bounds.ports(Side.OUTPUT)) { renderTile(graphics, font, node, port, textCache, reason, mx, my) }
    }

    /**
     * A slot tile like GTNH Planner's: the item at the outer edge, the rate big and the name small beside it. Unwired inputs are tinted blue and
     * unwired outputs amber, a voided output says so in purple, and the input a slow machine's reason names gets the reason's colour.
     */
    fun renderTile(graphics: GuiGraphics, font: Font, node: CoreModelNode, port: PortBounds, textCache: TextCache, reason: CoreSolver.Reason?, mx: Int, my: Int) {
        val idx = port.portIndex
        val side = port.side
        val exporting = ClientRender.ExportScope.isActive
        val glowing = !exporting && ClientTutorial.isPortGlowing(node.id, side, idx)
        val selected = !exporting && (Minecraft.getInstance().screen as? ClientGuiScreen)?.selectionModel?.isPortSelected(node.id, side, idx) == true
        val view = (if (side == Side.INPUT) textCache.inputs else textCache.outputs)[idx]
        val t = port.slotBounds
        val iconLeft = if (port.anchorX <= t.x) Toggle.ON else Toggle.OFF
        val power = node.isPowerPort(side, idx)
        val tint = if (power) Theme.WIRE_POWER else view?.tint ?: 0
        val edge = if (selected) Theme.SELECTED else if (glowing) ClientTutorial.getGlowBorderColor(Theme.SELECTED) else if (port.hitBox.contains(mx, my)) Theme.HOVER_LINE else if (tint != 0) Theme.alpha(tint, 0x88) else Theme.SLOT_LINE
        if (power && side == Side.INPUT) { powerTile(graphics, font, t, iconLeft, textCache.power, textCache.powerColor, textCache.powerNote, edge) }
        else if (power) { powerTile(graphics, font, t, iconLeft, view?.rate ?: "", Theme.POWER, view?.name ?: "", edge) }
        else {
            tileBox(graphics, t, tint, edge)
            val stack = (if (side == Side.INPUT) node.inputs else node.outputs)[idx]
            val ix = if (iconLeft == Toggle.ON) t.x + 4 else t.x + t.width - 20
            val iy = t.y + 4
            ClientRender.Ingredients.render(graphics, stack, ix, iy)
            if (side == Side.INPUT && stack.hasAlternatives()) { renderAlternativeBadge(graphics, font, ix, iy) }
            if (view != null) { tileText(graphics, font, t, iconLeft, view.rate, view.rateColor, view.name, view.nameColor) }
        }
        if (reason != null && side == Side.INPUT && reason.port == idx) {
            val color = reasonColor(reason)
            graphics.fill(t.x + 1, t.y + 1, t.x + t.width - 1, t.y + t.height - 1, Theme.alpha(color, 0x26))
            graphics.fill(if (iconLeft == Toggle.ON) t.x else t.x + t.width - 2, t.y + 1, if (iconLeft == Toggle.ON) t.x + 2 else t.x + t.width, t.y + t.height - 1, color)
        }
        if (power) return
        val ax = Math.round(port.anchorX)
        val ay = Math.round(port.anchorY)
        graphics.fill(ax - 3, ay - 3, ax + 3, ay + 3, Theme.CANVAS)
        graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, if (port.hitBox.contains(mx, my)) Theme.TEXT else view?.pinColor ?: Theme.WIRE_ITEM)
    }

    /** A tile's dark box with its corner pixels cut, so it reads as rounded; tinted when tint is not 0. */
    fun tileBox(graphics: GuiGraphics, t: RectBounds, tint: Int, edge: Int) {
        graphics.fill(t.x + 1, t.y + 1, t.x + t.width - 1, t.y + t.height - 1, Theme.SLOT)
        if (tint != 0) { graphics.fill(t.x + 1, t.y + 1, t.x + t.width - 1, t.y + t.height - 1, Theme.alpha(tint, 0x1E)) }
        cutOutline(graphics, t.x, t.y, t.x + t.width, t.y + t.height, edge)
    }

    /** A 1px edge without its corner pixels, so the box reads as rounded in the pixel style. */
    fun cutOutline(graphics: GuiGraphics, l: Int, top: Int, r: Int, bottom: Int, edge: Int) {
        graphics.fill(l + 1, top, r - 1, top + 1, edge)
        graphics.fill(l + 1, bottom - 1, r - 1, bottom, edge)
        graphics.fill(l, top + 1, l + 1, bottom - 1, edge)
        graphics.fill(r - 1, top + 1, r, bottom - 1, edge)
    }

    /** The big line and the small line (drawn at 3/4 size) beside the icon, cut to fit, set against the icon's side. */
    fun tileText(graphics: GuiGraphics, font: Font, t: RectBounds, iconLeft: Toggle, big: String, bigColor: Int, small: String, smallColor: Int, tierW: Int = 0) {
        val room = t.width - 27
        val textX = if (iconLeft == Toggle.ON) t.x + 23 else t.x + t.width - 23
        val line = fit(font, big, room)
        graphics.drawString(font, line, if (iconLeft == Toggle.ON) textX else textX - font.width(line), t.y + 3, bigColor, false)
        graphics.pose().pushPose()
        graphics.pose().translate(textX.toFloat(), (t.y + 14).toFloat(), 0f)
        val scale = ClientGui.crisp(graphics, 0.75f)
        graphics.pose().scale(scale, scale, 1.0f)
        val smallRoom = ((room - tierW) / scale).toInt()
        // Beside a tier label "Power · 4A" that does not fit is just "4A".
        val under = fit(font, if (tierW > 0 && font.width(small) > smallRoom) small.substringAfter(" · ") else small, smallRoom)
        graphics.drawString(font, under, if (iconLeft == Toggle.ON) 0 else -font.width(under), 0, smallColor, false)
        graphics.pose().popPose()
    }

    /**
     * A power tile like GTNH Planner's, with a yellow bolt: last on the input side "128 EU/t" over "Power · 4A", the steam it burns, or for a generator
     * the EU it makes over its steam; on the output side the steam a boiler makes. Steam rates end in their pipe size when Pipes is on.
     */
    fun powerTile(graphics: GuiGraphics, font: Font, t: RectBounds, iconLeft: Toggle, big: String, bigColor: Int, small: String, edge: Int, tierW: Int = 0) {
        tileBox(graphics, t, Theme.WIRE_POWER, edge)
        val sx = if (iconLeft == Toggle.ON) t.x + 4 else t.x + t.width - 20
        val sy = t.y + 4
        graphics.fill(sx, sy, sx + 16, sy + 16, Theme.alpha(Theme.WIRE_POWER, 0x30))
        graphics.fill(sx + 1, sy + 1, sx + 15, sy + 15, Theme.SLOT)
        graphics.renderOutline(sx, sy, 16, 16, Theme.WIRE_POWER)
        for (r in BOLT.indices) { for (c in 0 until 6) { if (BOLT[r][c] == 'X') graphics.fill(sx + 5 + c, sy + 4 + r, sx + 6 + c, sy + 5 + r, Theme.WIRE_POWER) } }
        tileText(graphics, font, t, iconLeft, big, bigColor, small, Theme.MUTED, tierW)
    }

    /** "+2" under the slots when some are hidden. Click it to show them. */
    fun renderHiddenPortsBadge(widget: ClientGuiCard, graphics: GuiGraphics, font: Font, node: CoreModelNode, mx: Int, my: Int) {
        val badge = widget.getLayoutBounds().hiddenPortsBadgeBounds
        val hover = badge.contains(mx, my)
        if (hover) { Theme.hoverBox(graphics, badge.x, badge.y, badge.width, badge.height) }
        graphics.drawString(font, "+" + node.portVisibility.totalHiddenCount, badge.x + 1, badge.y + 1, if (hover) Theme.TEXT else Theme.FAINT, false)
    }

    fun renderAlternativeBadge(graphics: GuiGraphics, font: Font, itemX: Int, itemY: Int) {
        val bx = itemX + 8
        val by = itemY + 8
        graphics.pose().pushPose()
        graphics.pose().translate(0f, 0f, 200f)
        graphics.fill(bx, by, bx + 9, by + 9, Theme.BAR)
        graphics.renderOutline(bx, by, 9, 9, Theme.CARD_LINE)
        graphics.drawString(font, "⟲", bx + 2, by, Theme.TEXT, false)
        graphics.pose().popPose()
    }

    /** Zoomed far out or behind a dialog: only the machine and its count, the wire dots, and a slow machine's reason as a tint and a solid foot bar. */
    fun renderLOD(graphics: GuiGraphics, font: Font, widget: ClientGuiCard, x: Int, y: Int, cardW: Int, height: Int, node: CoreModelNode, reason: CoreSolver.Reason?) {
        graphics.fill(x, y, x + cardW, y + height, Theme.CARD)
        if (reason != null) {
            graphics.fill(x, y, x + cardW, y + height, Theme.alpha(reasonColor(reason), 0x30))
            graphics.fill(x + 1, y + height - 11, x + cardW - 1, y + height - 1, reasonColor(reason))
        }
        graphics.renderOutline(x, y, cardW, height, if (isNodeSelected(node)) Theme.SELECTED else if (reason != null && reason.kind != CoreSolver.Reason.Kind.SHORT) Theme.PROBLEM else Theme.CARD_LINE)
        if (reason != null && reason.kind == CoreSolver.Reason.Kind.DEAD_LOOP) { graphics.renderOutline(x - 2, y - 2, cardW + 4, height + 4, Theme.alpha(Theme.PROBLEM, pulse())) }
        val stack = getOrCreateMachineIcon(node.machineIcon)
        val size = 32
        val iconY = y + (height - size) / 2 - 8
        if (!stack.isEmpty) {
            graphics.pose().pushPose()
            graphics.pose().translate(x + (cardW - size) / 2.0f, iconY.toFloat(), 0f)
            graphics.pose().scale(2.0f, 2.0f, 1.0f)
            ClientRender.Ingredients.renderItemStack(graphics, stack, 0, 0)
            graphics.pose().popPose()
        }
        val count = "×" + formatCompactNumber(node.machineCount)
        graphics.pose().pushPose()
        graphics.pose().translate(x + cardW / 2.0f, (iconY + size + 8).toFloat(), 0f)
        graphics.pose().scale(2.0f, 2.0f, 1.0f)
        graphics.drawString(font, count, -font.width(count) / 2, -4, Theme.TEXT, false)
        graphics.pose().popPose()
        val bounds = widget.getLayoutBounds()
        for (idx in node.visibleInputIndices) { lodDot(graphics, bounds.findPort(Side.INPUT, idx)) }
        for (idx in node.visibleOutputIndices) { lodDot(graphics, bounds.findPort(Side.OUTPUT, idx)) }
    }

    fun lodDot(graphics: GuiGraphics, port: PortBounds?) {
        if (port == null) return
        val ax = Math.round(port.anchorX)
        val ay = Math.round(port.anchorY)
        graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, Theme.WIRE_ITEM)
    }

    fun renderSmallDot(graphics: GuiGraphics, dotX: Int, y: Int, hover: Toggle) {
        graphics.fill(dotX - 1, y + 13, dotX + 5, y + 19, Theme.CANVAS)
        graphics.fill(dotX, y + 14, dotX + 4, y + 18, if (hover == Toggle.ON) Theme.TEXT else Theme.WIRE_ITEM)
    }

    /** Small rate text centred above a junction. */
    fun renderSmallRate(graphics: GuiGraphics, font: Font, rateStr: String, x: Int, y: Int, color: Int) {
        graphics.pose().pushPose()
        graphics.pose().translate(x + 16f, y + 1f, 200f)
        val scale = ClientGui.crisp(graphics, 0.7f)
        graphics.pose().scale(scale, scale, 1.0f)
        graphics.drawString(font, rateStr, -font.width(rateStr) / 2, 0, color, true)
        graphics.pose().popPose()
    }

    fun renderJunction(widget: ClientGuiCard, graphics: GuiGraphics, font: Font, x: Int, y: Int, mouseX: Int, mouseY: Int) {
        val node = widget.node
        if (node.isSupplyTile()) {
            renderSupplyTile(widget, graphics, font, x, y, mouseX, mouseY)
            return
        }
        val isHovered = widget.isPointInside(mouseX.toDouble(), mouseY.toDouble())
        val facing = node.facing
        graphics.fill(x + 2, y + 2, x + 30, y + 30, if (isHovered) Theme.ROW_HOVER else Theme.CARD)
        // Border by role, with a fainter second ring. Plain junctions have neither.
        val isGlow = ClientTutorial.isJunctionGlowing(node.id)
        val marked = isNodeSelected(node) || node.anchoring == Anchoring.ANCHOR
        val accent = if (isGlow) ClientTutorial.getGlowBorderColor(Theme.SELECTED) else if (marked) Theme.SELECTED else if (node.isVoidSink) Theme.VOIDED else if (node.isFixedDrain) Theme.OUTPUT else if (node.isInfiniteSupply || node.isExternalSupply) Theme.INPUT else 0
        graphics.renderOutline(x + 2, y + 2, 28, 28, if (accent != 0) accent else if (isHovered) Theme.HOVER_LINE else Theme.CARD_LINE)
        if (accent != 0) { graphics.renderOutline(x + 1, y + 1, 30, 30, Theme.alpha(accent, if (isGlow) 0xFF else if (marked) 0x88 else 0x44)) }
        val stack = node.inputs.firstOrNull()
        val isFluid = if (stack != null && stack.isFluid) Toggle.ON else Toggle.OFF
        if (node.isInfiniteSupply) {
            graphics.fill(x + 19, y + 1, x + 31, y + 10, Theme.BAR)
            graphics.renderOutline(x + 19, y + 1, 12, 9, Theme.INPUT)
            graphics.drawString(font, "∞", x + 22, y + 1, Theme.INPUT, false)
        } else if (node.isVoidSink) {
            graphics.fill(x + 13, y + 1, x + 31, y + 10, Theme.BAR)
            graphics.renderOutline(x + 13, y + 1, 18, 9, Theme.VOIDED)
            graphics.drawString(font, "VOID", x + 15, y + 1, Theme.VOIDED, false)
        }
        else if (node.isFixedDrain) { renderSmallRate(graphics, font, "-" + ClientGuiFormat.formatRate(node.externalDrainRate, isFluid), x, y, Theme.OUTPUT) }
        else if (node.isExternalSupply) { renderSmallRate(graphics, font, "+" + ClientGuiFormat.formatRate(node.externalSupplyRate, isFluid), x, y, Theme.INPUT) }
        if (node.anchoring == Anchoring.ANCHOR) {
            graphics.fill(x + 1, y + 21, x + 11, y + 31, Theme.BAR)
            graphics.renderOutline(x + 1, y + 21, 10, 10, Theme.SELECTED)
            graphics.drawString(font, "⌖", x + 3, y + 22, Theme.SELECTED, false)
        }
        renderSmallDot(graphics, if (facing == Facing.FLIPPED) x + 28 else x, y, if (widget.getHoveredInputPortIndex(mouseX.toDouble(), mouseY.toDouble()) >= 0) Toggle.ON else Toggle.OFF)
        renderSmallDot(graphics, if (facing == Facing.FLIPPED) x else x + 28, y, if (widget.getHoveredOutputPortIndex(mouseX.toDouble(), mouseY.toDouble()) >= 0) Toggle.ON else Toggle.OFF)
        if (stack != null) { ClientRender.Ingredients.render(graphics, stack, x + 8, y + 8) }
        else { graphics.drawString(font, if (facing == Facing.FLIPPED) "⬅" else "➔", x + 12, y + 12, Theme.MUTED, false) }
        renderTargetAmount(widget, graphics, font, x + 16, y + 19, mouseX, mouseY)
        if (node.isLinkedJunction) { renderLinkedJunctionBadge(widget, graphics, font, x, y, mouseX, mouseY) }
    }

    /**
     * A source or sink junction as one slot tile, like GTNH Planner's non-recipe nodes: the item at its wire's edge, the rate that flows over it,
     * its mark at the far end (∞, "= 0.5/s", "Void", "Drain 1/s") and the item's name. Sources are tinted blue like unwired inputs, drains amber, voids purple.
     */
    fun renderSupplyTile(widget: ClientGuiCard, graphics: GuiGraphics, font: Font, x: Int, y: Int, mouseX: Int, mouseY: Int) {
        val node = widget.node
        val bounds = widget.getLayoutBounds()
        val t = bounds.cardBounds
        val port = bounds.ports(node.supplyMode.tile!!)[0]
        val selected = isNodeSelected(node)
        val tint = if (node.isVoidSink) Theme.VOIDED else if (node.isFixedDrain) Theme.OUTPUT else Theme.INPUT
        val edge = if (ClientTutorial.isJunctionGlowing(node.id)) ClientTutorial.getGlowBorderColor(Theme.SELECTED) else if (selected || node.anchoring == Anchoring.ANCHOR) Theme.SELECTED else if (!ClientRender.ExportScope.isActive && t.contains(mouseX, mouseY)) Theme.HOVER_LINE else Theme.alpha(tint, 0x88)
        if (selected) { graphics.renderOutline(x - 1, y - 1, t.width + 2, t.height + 2, Theme.alpha(Theme.SELECTED, 0x88)) }
        graphics.fill(x + 1, y + 1, x + t.width - 1, y + t.height - 1, Theme.CARD)
        tileBox(graphics, t, tint, edge)
        val stack = node.junctionIngredient!!
        val graph = graphOf(widget)
        val iconLeft = if (port.anchorX <= x) Toggle.ON else Toggle.OFF
        val iy = y + (t.height - 24) / 2
        ClientRender.Ingredients.render(graphics, stack, if (iconLeft == Toggle.ON) x + 4 else x + t.width - 20, iy + 4)
        val mark = when (node.supplyMode) {
            Supply.INFINITE -> "∞"
            Supply.FIXED_RATE -> "= " + ClientGuiFormat.formatRate(node.externalSupplyRate, stack)
            Supply.VOID_SINK -> text("gui.gtcalcboard.junction.tile_void")
            else -> text("gui.gtcalcboard.junction.tile_drain", ClientGuiFormat.formatRate(node.externalDrainRate, stack))
        }
        val markW = font.width(mark) * 3 / 4 + 4
        graphics.pose().pushPose()
        graphics.pose().translate((if (iconLeft == Toggle.ON) x + t.width - markW else x + 4).toFloat(), (iy + 4).toFloat(), 0f)
        graphics.pose().scale(0.75f, 0.75f, 1.0f)
        graphics.drawString(font, mark, 0, 0, tint, false)
        graphics.pose().popPose()
        tileText(graphics, font, RectBounds(if (iconLeft == Toggle.ON) x else x + markW, iy, t.width - markW, 24), iconLeft, ClientGuiFormat.formatRate(if (graph == null) 0.0 else CoreSolver.tileFlow(graph, node), stack), Theme.TEXT, stack.displayName, Theme.MUTED)
        val ax = Math.round(port.anchorX)
        val ay = Math.round(port.anchorY)
        graphics.fill(ax - 3, ay - 3, ax + 3, ay + 3, Theme.CANVAS)
        graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, if (port.hitBox.contains(mouseX, mouseY)) Theme.TEXT else tint)
        renderTargetAmount(widget, graphics, font, x + t.width / 2, y + t.height + 1, mouseX, mouseY)
    }

    /** A junction's target amount centred on cx from by down: the inline editor, or the amount (shrunk when wide), and under it the time to fill or drain it. */
    fun renderTargetAmount(widget: ClientGuiCard, graphics: GuiGraphics, font: Font, cx: Int, by: Int, mouseX: Int, mouseY: Int) {
        val node = widget.node
        val batchEditor = widget.targetBatchEditor
        if (batchEditor.editor.isEditing == Toggle.ON) {
            val editStr = batchEditor.displayText
            val textW = font.width(editStr)
            val boxW = Math.max(28, textW + 6)
            val boxX = cx - boxW / 2
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 300f)
            graphics.fill(boxX, by, boxX + boxW, by + 10, Theme.BAR)
            graphics.renderOutline(boxX, by, boxW, 10, Theme.SELECTED)
            graphics.drawString(font, editStr, boxX + (boxW - textW) / 2, by + 1, Theme.TEXT, false)
            graphics.pose().popPose()
        } else if (node.hasTargetBatch()) {
            val amountStr = ClientGuiFormat.formatBatchAmount(node.targetBatchAmount, if (node.inputs.isNotEmpty() && node.inputs[0].isFluid) Toggle.ON else Toggle.OFF)
            val textW = font.width(amountStr)
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 200f)
            if (widget.getLayoutBounds().targetBatchBadgeBounds.contains(mouseX, mouseY)) {
                val shownW = if (textW > 26) (textW * 0.8f).toInt() else textW
                Theme.hoverBox(graphics, cx - shownW / 2 - 3, by, shownW + 6, 12)
            }
            if (textW > 26) {
                graphics.pose().scale(0.8f, 0.8f, 1.0f)
                graphics.drawString(font, amountStr, (cx / 0.8f - textW / 2).toInt(), ((by + 2) / 0.8f).toInt(), Theme.TEXT, true)
            }
            else { graphics.drawString(font, amountStr, cx - textW / 2, by + 2, Theme.TEXT, true) }
            graphics.pose().popPose()
        }
        if (node.hasTargetBatch() || batchEditor.editor.isEditing == Toggle.ON) { renderJunctionTimeBadge(graphics, font, graphOf(widget), node, cx, by + 14) }
    }

    /** Badge above a junction linked to another page: link, broken link, loop, or short supply. */
    fun renderLinkedJunctionBadge(widget: ClientGuiCard, graphics: GuiGraphics, font: Font, x: Int, y: Int, mouseX: Int, mouseY: Int) {
        val node = widget.node
        val srcPage = if (!blank(node.linkedSourcePageId)) CoreStorage.PageRegistry.resolvePage(node.linkedSourcePageId) else null
        val srcNode = srcPage?.graph?.findNodeById(node.linkedSourceNodeId)
        val label: String
        var color = Theme.PROBLEM
        if (srcPage == null || srcNode == null) { label = "⚠ " + text("gui.gtcalcboard.junction.badge_broken_link") }
        else if (CoreSolverWorkspace.lastResult.isCircular(node.id)) { label = "⚠ " + text("gui.gtcalcboard.junction.badge_circular_loop") }
        else {
            val graph = graphOf(widget)
            val effectiveDemand = if (graph != null) CoreSolver.portDemand(graph, node, 0, RateBasis.EFFECTIVE) else 0.0
            val alloc = node.allocatedInputRate
            if (effectiveDemand > EPS && alloc < effectiveDemand - EPS) { label = "⚠ " + ClientGuiFormat.formatRate(alloc, node.junctionIngredient) + " / " + ClientGuiFormat.formatRate(effectiveDemand, node.junctionIngredient) }
            else {
                label = if (!blank(srcPage.name)) srcPage.name else "Page"
                color = Theme.MUTED
            }
        }
        val badgeW = Math.max(36, font.width(label) + 8)
        val badgeX = x + 16 - badgeW / 2
        val badgeY = y - 13
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, Theme.BAR)
        graphics.renderOutline(badgeX, badgeY, badgeW, 11, if (widget.getLayoutBounds().linkedBadgeBounds.contains(mouseX, mouseY)) Theme.TEXT else if (color == Theme.PROBLEM) color else Theme.CARD_LINE)
        graphics.drawString(font, label, badgeX + 4, badgeY + 2, color, false)
    }

    /** Below a junction with a target amount: time to drain it (source junction) or to fill it. */
    fun renderJunctionTimeBadge(graphics: GuiGraphics, font: Font, graph: CoreModelGraph?, node: CoreModelNode, cx: Int, badgeY: Int) {
        val targetAmount = node.targetBatchAmount
        val badgeStr: String
        val color: Int
        if (isInputSourceJunction(graph, node)) {
            val depletionSec = CoreSolverSummary.Eta.calculateDepletionTime(graph, node, targetAmount, CoreSolverSummary.Eta.calculateNetOutflowRate(graph, node))
            badgeStr = "DT: " + ClientGuiFormat.formatETA(depletionSec)
            color = if (depletionSec.isInfinite()) Theme.MUTED else Theme.TEXT
        } else {
            val netRate = CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0)
            val etaSec = CoreSolverSummary.Eta.calculateETA(graph, node, targetAmount, netRate)
            badgeStr = "ET: " + ClientGuiFormat.formatETA(etaSec)
            color = if (etaSec.isInfinite()) Theme.PROBLEM else if (netRate > 0) Theme.POWER else Theme.MUTED
        }
        val textW = font.width(badgeStr)
        val badgeW = Math.max(32, textW + 6)
        val badgeX = cx - badgeW / 2
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, Theme.BAR)
        graphics.renderOutline(badgeX, badgeY, badgeW, 11, Theme.CARD_LINE)
        graphics.drawString(font, badgeStr, badgeX + (badgeW - textW) / 2, badgeY + 2, color, false)
    }

    /** A plain junction with outgoing wires and none coming in. */
    fun isInputSourceJunction(graph: CoreModelGraph?, node: CoreModelNode?): Boolean {
        if (graph == null || node == null || !node.isJunction) return false
        if (node.isExternalSupply || node.isInfiniteSupply || node.isVoidSink || node.isFixedDrain) return false
        var hasIncoming = false
        var hasOutgoing = false
        for (edge in graph.connections) {
            hasIncoming = hasIncoming || edge.toNodeId == node.id
            hasOutgoing = hasOutgoing || edge.fromNodeId == node.id
        }
        return !hasIncoming && hasOutgoing
    }

    /** Card parts that take work to find (title, shared tag, tile texts). Rebuilt when marked dirty. */
    class TextCache {
        /** A tile's rate and name lines, its tint (0 for none: wired, or nothing to show) and its wire dot colour. */
        data class PortView(val rate: String, val rateColor: Int, val name: String, val nameColor: Int, val tint: Int, val pinColor: Int)
        var dirty = Toggle.ON
        var title = ""
        var titleColor = Theme.MUTED
        var shared: String? = null
        /** The power tile's lines: "128 EU/t" or the steam rate, and "Power · 4A" or the steam's name. */
        var power = ""
        var powerNote = ""
        var powerColor = Theme.WIRE_POWER
        val inputs = HashMap<Int, PortView>()
        val outputs = HashMap<Int, PortView>()
        fun markDirty() { dirty = Toggle.ON }

        /** The card's title, for its name button. */
        fun title(widget: ClientGuiCard, graph: CoreModelGraph?, node: CoreModelNode): String {
            update(widget, graph, node)
            return title
        }

        fun update(widget: ClientGuiCard, graph: CoreModelGraph?, node: CoreModelNode) {
            if (dirty == Toggle.OFF) return
            val snapshot = graph?.getNodeSnapshot(node.id) ?: CoreModelRoles.CalcSnapshot.EMPTY
            val isOperational = if (if (snapshot !== CoreModelRoles.CalcSnapshot.EMPTY) snapshot.isOperational == Toggle.ON else node.role.isOperational(graph)) Toggle.ON else Toggle.OFF
            title = (if (isOperational == Toggle.OFF) "⚠ " else "") + node.name
            titleColor = if (isOperational == Toggle.OFF) Theme.PROBLEM else if (node.anchoring == Anchoring.ANCHOR) Theme.SELECTED else Theme.TEXT
            shared = if (graph != null && graph.isShared(node)) sharedTagText(graph, node) else null
            inputs.clear()
            outputs.clear()
            for (idx in node.visibleInputIndices) { inputs[idx] = inputView(widget, graph, node, idx, isOperational) }
            // A generator's tile shows the EU it makes over the steam it burns; a steam machine's the steam; an EU machine's the EU and amps.
            val slot = node.powerSlot()
            val eut = Math.abs(node.effectiveTotalEUt)
            val eu = (if (node.isGenerator) "+" else "") + formatCompactNumber(eut) + " EU/t"
            if (slot >= 0) {
                val steam = ClientGuiFormat.formatRate(widget.getInputRate(slot), node.inputs[slot]) + (CompatPipes.fit(node.inputs[slot], widget.getInputRate(slot))?.tag?.let { " $it" } ?: "")
                power = if (node.isGenerator) eu else steam
                powerNote = (if (node.isGenerator) "$steam " else "") + node.inputs[slot].displayName
            } else if (node.hasPowerTile()) {
                power = eu
                powerNote = text("gui.gtcalcboard.summary.power") + " · " + CoreUtil.Numbers.formatAmps(eut / (node.powerTier ?: Voltage.LV).voltage, null)
            }
            powerColor = if (node.isGenerator) Theme.POWER else Theme.WIRE_POWER
            for (idx in node.visibleOutputIndices) { outputs[idx] = outputView(widget, graph, node, idx, isOperational) }
            dirty = Toggle.OFF
        }

        /** Blue tint: an unwired input the machine still needs. Dot: green balanced, amber short, cyan looped or throttled. */
        fun inputView(widget: ClientGuiCard, graph: CoreModelGraph?, node: CoreModelNode, idx: Int, isOperational: Toggle): PortView {
            val inp = node.inputs[idx]
            val batch = ClientGuiFormat.activeTimeUnit.isRecipeBatchMode
            val amount = if (batch) inp.amount else widget.getInputRate(idx)
            val stats = if (graph == null) null else if (batch) graph.getBatchInputPortStats(node, idx) else graph.getInputPortStats(node, idx)
            val wiring = if (stats != null && stats.wiring == Wiring.WIRED) Wiring.WIRED else Wiring.UNWIRED
            val tint = if (wiring == Wiring.UNWIRED && amount > 1e-9) Theme.INPUT else 0
            val pin = if (isOperational == Toggle.OFF) Theme.PROBLEM else if (wiring == Wiring.UNWIRED) Theme.INPUT else if (stats!!.isBalanced) Theme.POWER else if (stats.recirculating == Toggle.ON) Theme.WIRE_FLUID else if (stats.isInputDeficit) (if (!batch && CoreSolver.findConnectedBufferNode(graph, node, idx) != null) Theme.CAUTION else Theme.OUTPUT) else Theme.WIRE_FLUID
            return PortView(ClientGuiFormat.formatRate(amount, inp), if (tint != 0) tint else Theme.TEXT, inp.displayName, Theme.MUTED, tint, pin)
        }

        /** Amber tint: what an unwired output makes that nothing uses. A voided output is purple and says "Voided". */
        fun outputView(widget: ClientGuiCard, graph: CoreModelGraph?, node: CoreModelNode, idx: Int, isOperational: Toggle): PortView {
            val out = node.outputs[idx]
            val batch = ClientGuiFormat.activeTimeUnit.isRecipeBatchMode
            val amount = if (batch) out.amount * out.chance else widget.getOutputRate(idx)
            val rate = ClientGuiFormat.formatRate(amount, out)
            if (node.isPowerOutput(idx)) { return PortView("+" + rate + (if (batch) "" else CompatPipes.fit(out, amount)?.tag?.let { " $it" } ?: ""), Theme.POWER, out.displayName, Theme.MUTED, 0, 0) }
            if (node.portVisibility.isOutputPortVoided(idx)) { return PortView(rate, Theme.VOIDED, text("gui.gtcalcboard.voided_outputs"), Theme.VOIDED, Theme.VOIDED, if (isOperational == Toggle.OFF) Theme.PROBLEM else Theme.VOIDED) }
            val stats = if (graph == null) null else if (batch) graph.getBatchOutputPortStats(node, idx) else graph.getOutputPortStats(node, idx)
            val wiring = if (stats != null && stats.wiring == Wiring.WIRED) Wiring.WIRED else Wiring.UNWIRED
            val tint = if (wiring == Wiring.UNWIRED && (batch || amount > 1e-9)) Theme.OUTPUT else 0
            val pin = if (isOperational == Toggle.OFF) Theme.PROBLEM else if (wiring == Wiring.UNWIRED) (if (tint != 0) Theme.OUTPUT else Theme.FAINT) else if (stats!!.isBalanced) Theme.POWER else if (stats.isOutputDeficit) Theme.OUTPUT else Theme.WIRE_FLUID
            return PortView(rate, if (tint != 0) tint else if (wiring == Wiring.UNWIRED) Theme.FAINT else Theme.TEXT, out.displayName, Theme.MUTED, tint, pin)
        }
    }
}

/** Draws Boxes, their headers, action buttons and resize handles on the canvas. */
object ClientRenderBox {
    enum class BoxAction(val icon: String) { NONE(""), COLOR(""), COLLAPSE("▦"), DELETE("✕"), RESIZE(""), AUTOFIT("⛶"), BALANCE("⚖") }
    enum class ResizeDirection { NONE, NORTH, SOUTH, WEST, EAST, NORTH_WEST, NORTH_EAST, SOUTH_WEST, SOUTH_EAST }
    const val BTN_SIZE = 16
    const val BTN_SPACING = 3
    const val RESIZE_MARGIN = 6.0
    const val CORNER_SIZE = 14.0
    /** Header buttons, right to left. */
    val BUTTONS = arrayOf(BoxAction.DELETE, BoxAction.COLLAPSE, BoxAction.AUTOFIT, BoxAction.COLOR, BoxAction.BALANCE)

    fun renderBoxes(graphics: GuiGraphics, graph: CoreModelGraph?, canvasMouseX: Double, canvasMouseY: Double, activeEditingBoxId: String?, selectedBoxIds: Set<String>?, screenLeft: Double, screenRight: Double, screenTop: Double, screenBottom: Double) {
        if (graph == null) return
        val font = Minecraft.getInstance().font
        for (box in graph.boxes) {
            if (box.posX + box.width < screenLeft || box.posX > screenRight || box.posY + box.height < screenTop || box.posY > screenBottom) { continue }
            renderSingleBox(graphics, font, box, canvasMouseX, canvasMouseY, if (selectedBoxIds != null && box.id in selectedBoxIds) Toggle.ON else Toggle.OFF)
        }
    }

    fun buttonX(x: Int, w: Int, i: Int) = x + w - BTN_SIZE - 5 - i * (BTN_SIZE + BTN_SPACING)

    /** Index of the header button under the mouse, or -1. */
    fun hoveredButton(box: CoreModelBox, mx: Double, my: Double): Int {
        for (i in BUTTONS.indices) { if (ClientDialog.inside(mx, my, buttonX(box.posX.toInt(), box.width.toInt(), i), box.posY.toInt() + 4, BTN_SIZE, BTN_SIZE)) return i }
        return -1
    }

    /** Draws the header buttons right to left. */
    fun drawHeaderButtons(graphics: GuiGraphics, font: Font, box: CoreModelBox, x: Int, y: Int, w: Int, color: Int, mouseX: Double, mouseY: Double) {
        val by = y + 4
        for (i in BUTTONS.indices) {
            val bx = buttonX(x, w, i)
            if (BUTTONS[i] == BoxAction.COLOR) {
                drawColorCycleButton(graphics, bx, by, BTN_SIZE, BTN_SIZE, if (ClientDialog.inside(mouseX, mouseY, bx, by, BTN_SIZE, BTN_SIZE)) Toggle.ON else Toggle.OFF, color)
                continue
            }
            drawBtn(graphics, font, BUTTONS[i].icon, bx, by, BTN_SIZE, BTN_SIZE, mouseX, mouseY, Theme.MUTED, if (BUTTONS[i] == BoxAction.DELETE) Theme.PROBLEM else Theme.TEXT)
            if (BUTTONS[i] == BoxAction.COLLAPSE && !ClientRender.ExportScope.isActive && ClientTutorial.isBoxCollapseButtonGlowing(box.id)) { graphics.renderOutline(bx, by, BTN_SIZE, BTN_SIZE, ClientTutorial.getGlowBorderColor(Theme.SELECTED)) }
        }
    }

    fun clip(font: Font, text: String, maxW: Int) = if (maxW > 0 && font.width(text) > maxW) font.plainSubstrByWidth(text, Math.max(0, maxW - font.width("..."))) + "..." else text

    fun renderSingleBox(graphics: GuiGraphics, font: Font, box: CoreModelBox, mouseX: Double, mouseY: Double, isSelected: Toggle) {
        val x = box.posX.toInt()
        val y = box.posY.toInt()
        val w = box.width.toInt()
        val h = box.height.toInt()
        val color = box.color
        // A faint tint of the box colour, a thin edge, and a slightly stronger header strip.
        graphics.fill(x, y, x + w, y + h, Theme.alpha(color, if (isSelected == Toggle.ON) 0x1E else 0x10))
        val borderCol = if (isSelected == Toggle.ON) Theme.SELECTED else Theme.alpha(color, 0x77)
        graphics.renderOutline(x, y, w, h, borderCol)
        if (isSelected == Toggle.ON) { graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, Theme.alpha(Theme.SELECTED, 0x88)) }
        graphics.fill(x + 1, y + 1, x + w - 1, y + CoreModelBox.HEADER_HEIGHT.toInt(), Theme.alpha(color, 0x26))
        val title = (if (box.boxKind == BoxKind.COMPOUND) "▦ " else "") + box.title.ifBlank { text("gui.gtcalcboard.default_frame_name") }
        val rightButtonsBoundary = x + w - (BTN_SIZE * BUTTONS.size + BTN_SPACING * (BUTTONS.size - 1) + 8)
        graphics.drawString(font, clip(font, title, rightButtonsBoundary - (x + 6) - 4), x + 6, y + 5, Theme.TEXT, false)
        drawHeaderButtons(graphics, font, box, x, y, w, color, mouseX, mouseY)
        drawCornerGrip(graphics, x, y, borderCol, Toggle.OFF, Toggle.OFF)
        drawCornerGrip(graphics, x + w, y, borderCol, Toggle.ON, Toggle.OFF)
        drawCornerGrip(graphics, x, y + h, borderCol, Toggle.OFF, Toggle.ON)
        if (!ClientRender.ExportScope.isActive) { drawResizeGrip(graphics, x + w - 12, y + h - 12, borderCol) }
        renderResizeHighlight(graphics, x, y, w, h, color, getResizeDirection(box, mouseX, mouseY))
    }

    fun renderBoxTooltips(graphics: GuiGraphics, font: Font, graph: CoreModelGraph?, canvasMouseX: Double, canvasMouseY: Double, mouseX: Int, mouseY: Int) {
        if (graph == null) return
        for (box in graph.boxes) {
            val x = box.posX.toInt()
            val y = box.posY.toInt()
            if (canvasMouseY < y || canvasMouseY > y + CoreModelBox.HEADER_HEIGHT.toInt() || canvasMouseX < x || canvasMouseX > x + box.width.toInt()) { continue }
            if (renderButtonTooltip(graphics, font, box, canvasMouseX, canvasMouseY, mouseX, mouseY)) { return }
        }
    }

    fun renderButtonTooltip(graphics: GuiGraphics, font: Font, box: CoreModelBox, canvasMouseX: Double, canvasMouseY: Double, mouseX: Int, mouseY: Int): Boolean {
        val i = hoveredButton(box, canvasMouseX, canvasMouseY)
        if (i < 0) return false
        val tip = Tip()
        when (BUTTONS[i]) {
            BoxAction.DELETE -> tip.line(text("gui.gtcalcboard.frame.tooltip_delete"))
            BoxAction.COLLAPSE -> tip.line(text("gui.gtcalcboard.frame.tooltip_collapse"))
            BoxAction.AUTOFIT -> tip.line(text("gui.gtcalcboard.frame.tooltip_autofit"))
            BoxAction.COLOR -> tip.line(text("gui.gtcalcboard.frame.tooltip_color"))
            BoxAction.BALANCE -> tip.line(text("gui.gtcalcboard.frame.tooltip_group_auto_ratio_1")).line(text("gui.gtcalcboard.frame.tooltip_group_auto_ratio_2")).line(text("gui.gtcalcboard.frame.tooltip_group_auto_ratio_3"))
            else -> return false
        }
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tip, mouseX, mouseY)
        return true
    }

    fun drawColorCycleButton(graphics: GuiGraphics, bx: Int, by: Int, bw: Int, bh: Int, hover: Toggle, color: Int) {
        graphics.fill(bx, by, bx + bw, by + bh, Theme.CARD)
        graphics.fill(bx + 2, by + 2, bx + bw - 2, by + bh - 2, color)
        graphics.renderOutline(bx, by, bw, bh, if (hover == Toggle.ON) Theme.TEXT else Theme.CARD_LINE)
    }

    fun drawResizeGrip(graphics: GuiGraphics, gx: Int, gy: Int, col: Int) {
        graphics.fill(gx + 8, gy + 8, gx + 10, gy + 10, col)
        graphics.fill(gx + 4, gy + 8, gx + 6, gy + 10, col)
        graphics.fill(gx + 8, gy + 4, gx + 10, gy + 6, col)
    }

    fun drawCornerGrip(graphics: GuiGraphics, cx: Int, cy: Int, col: Int, right: Toggle, bottom: Toggle) {
        val sx = if (right == Toggle.ON) cx - 8 else cx + 2
        val sy = if (bottom == Toggle.ON) cy - 8 else cy + 2
        graphics.fill(sx, sy, sx + 6, sy + 6, Theme.alpha(col, 0x44))
    }

    fun renderResizeHighlight(graphics: GuiGraphics, x: Int, y: Int, w: Int, h: Int, color: Int, hoverDir: ResizeDirection) {
        val c = Theme.alpha(color, 0xFF)
        when (hoverDir) {
            ResizeDirection.NORTH -> graphics.fill(x, y - 1, x + w, y + 2, c)
            ResizeDirection.SOUTH -> graphics.fill(x, y + h - 2, x + w, y + h + 1, c)
            ResizeDirection.WEST -> graphics.fill(x - 1, y, x + 2, y + h, c)
            ResizeDirection.EAST -> graphics.fill(x + w - 2, y, x + w + 1, y + h, c)
            ResizeDirection.NORTH_WEST -> {
                graphics.fill(x - 1, y - 1, x + 16, y + 2, c)
                graphics.fill(x - 1, y - 1, x + 2, y + 16, c)
            }
            ResizeDirection.NORTH_EAST -> {
                graphics.fill(x + w - 16, y - 1, x + w + 1, y + 2, c)
                graphics.fill(x + w - 2, y - 1, x + w + 1, y + 16, c)
            }
            ResizeDirection.SOUTH_WEST -> {
                graphics.fill(x - 1, y + h - 2, x + 16, y + h + 1, c)
                graphics.fill(x - 1, y + h - 16, x + 2, y + h + 1, c)
            }
            ResizeDirection.SOUTH_EAST -> {
                graphics.fill(x + w - 16, y + h - 2, x + w + 1, y + h + 1, c)
                graphics.fill(x + w - 2, y + h - 16, x + w + 1, y + h + 1, c)
            }
            ResizeDirection.NONE -> {}
        }
    }

    fun getResizeDirection(box: CoreModelBox?, mouseX: Double, mouseY: Double): ResizeDirection {
        if (box == null) return ResizeDirection.NONE
        val x = box.posX
        val y = box.posY
        val w = box.width
        val h = box.height
        if (mouseX < x - RESIZE_MARGIN || mouseX > x + w + RESIZE_MARGIN || mouseY < y - RESIZE_MARGIN || mouseY > y + h + RESIZE_MARGIN) { return ResizeDirection.NONE }
        // Header buttons take precedence over top-right resizing
        if (mouseY >= y && mouseY <= y + CoreModelBox.HEADER_HEIGHT && mouseX >= x && mouseX <= x + w && mouseX >= x + w - 5 - (BUTTONS.size * BTN_SIZE + (BUTTONS.size - 1) * BTN_SPACING) && mouseX <= x + w - 5 && mouseY >= y + 4 && mouseY <= y + 4 + BTN_SIZE) { return ResizeDirection.NONE }
        val cornerLeft = mouseX <= x + CORNER_SIZE
        val cornerRight = mouseX >= x + w - CORNER_SIZE
        val cornerTop = mouseY <= y + CORNER_SIZE
        val cornerBottom = mouseY >= y + h - CORNER_SIZE
        return when {
            cornerTop && cornerLeft -> ResizeDirection.NORTH_WEST
            cornerTop && cornerRight -> ResizeDirection.NORTH_EAST
            cornerBottom && cornerLeft -> ResizeDirection.SOUTH_WEST
            cornerBottom && cornerRight -> ResizeDirection.SOUTH_EAST
            mouseY <= y + RESIZE_MARGIN -> ResizeDirection.NORTH
            mouseY >= y + h - RESIZE_MARGIN -> ResizeDirection.SOUTH
            mouseX <= x + RESIZE_MARGIN -> ResizeDirection.WEST
            mouseX >= x + w - RESIZE_MARGIN -> ResizeDirection.EAST
            else -> ResizeDirection.NONE
        }
    }

    fun getClickedAction(box: CoreModelBox?, mouseX: Double, mouseY: Double): BoxAction {
        if (box == null) return BoxAction.NONE
        val x = box.posX.toInt()
        val y = box.posY.toInt()
        if (mouseY >= y && mouseY <= y + CoreModelBox.HEADER_HEIGHT.toInt() && mouseX >= x && mouseX <= x + box.width.toInt()) { hoveredButton(box, mouseX, mouseY).let { if (it >= 0) return BUTTONS[it] } }
        return if (getResizeDirection(box, mouseX, mouseY) != ResizeDirection.NONE) BoxAction.RESIZE else BoxAction.NONE
    }

    /** A small button on a box or note: its symbol is color, and hoverCol under the mouse. */
    fun drawBtn(graphics: GuiGraphics, font: Font, text: String, bx: Int, by: Int, bw: Int, bh: Int, mouseX: Double, mouseY: Double, color: Int, hoverCol: Int) {
        val hover = ClientDialog.inside(mouseX, mouseY, bx, by, bw, bh)
        if (hover) { Theme.hoverBox(graphics, bx, by, bw, bh) }
        else {
            graphics.fill(bx, by, bx + bw, by + bh, Theme.CARD)
            graphics.renderOutline(bx, by, bw, bh, Theme.CARD_LINE)
        }
        graphics.drawString(font, text, bx + (bw - font.width(text)) / 2, by + (bh - 8) / 2, if (hover) hoverCol else color, false)
    }
}
