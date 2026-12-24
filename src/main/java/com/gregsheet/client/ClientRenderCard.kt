package com.gregsheet.client
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientGuiLayout.Bounds.*
import com.gregsheet.compat.CompatPipes
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelNode.Companion.INSIDE_INDENT
import com.gregsheet.core.CoreSolver.Wiring
import com.gregsheet.core.Numbers.formatCompactNumber
import com.mojang.blaze3d.systems.RenderSystem
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.*
/** Draws recipe cards, junctions and module pins on the board. */
object ClientRenderCard {
    val MACHINE_ICON_CACHE = ConcurrentHashMap<ResourceLocation, ItemStack>()
    /** The shared machine group whose tag is under the mouse, so its cards light up. Set by the tooltip pass. */
    var hoveredSharedGroup = ""
    /** Where the name starts in the head row, right of the tier label. */
    fun nameX(node: CoreModelNode) = if (ClientGuiLayout.showsTier(node)) 8 + ClientGui.TierLabel.WIDTH else 6
    val BOLT = arrayOf("....XX", "...XX.", "..XX..", ".XXXXX", "XXXXX.", "..XX..", ".XX...", "XX....")
    fun getOrCreateMachineIcon(iconId: ResourceLocation?): ItemStack = if (iconId == null) ItemStack.EMPTY
        else MACHINE_ICON_CACHE.computeIfAbsent(iconId) { stackOf(it) }
    /** The picture a machine goes by: a module's is its main output, empty when it makes nothing solid. */
    fun iconOf(node: CoreModelNode): ItemStack = if (!node.isModule) getOrCreateMachineIcon(node.machineIcon)
        else CoreSolverModules.main(node, Side.OUTPUT)?.let { if (it.isFluid) null else getOrCreateMachineIcon(it.id) } ?: ItemStack.EMPTY
    /** The highest tier among a module's machines of one type, or null when they show none (steam). */
    fun tierOf(inside: CoreSolverModules.Inside) = inside.nodes.filter { ClientGuiLayout.showsTier(it) }.mapNotNull { it.targetTier }.maxOrNull()
    fun graphOf(widget: ClientGuiCard) = widget.graph ?: widget.parent?.graph ?: (Minecraft.getInstance().screen as? ClientGuiScreen)?.graph
    fun isNodeSelected(node: CoreModelNode) =
        !ClientRender.ExportScope.isActive && (Minecraft.getInstance().screen as? ClientGuiScreen)?.selectionModel?.isSelected(node.id) == true

    /** Where the shared machine tag hangs under a card, or null when the card has a machine of its own. */
    fun sharedTagBounds(widget: ClientGuiCard) =
        sharedTag(widget)?.let { Box(widget.node.posX.toInt() + 4, widget.node.posY.toInt() + widget.height, font.width(it) + 6, 11) }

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
        return (if (load >= 100) label("shared.tag", group.indexOf(node) + 1, group.size, build)
            else label("shared.tag_busy", group.indexOf(node) + 1, group.size, build, load)).string
    }

    /** A dead loop's outline alpha, rising and falling about every 1.6 s; steady in an image export. */
    fun pulse() = if (ClientRender.ExportScope.isActive) 0xFF else 0x40 + (0xBF * (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 250.0))).toInt()
    /** The reason bar's colour: grey when only part of a machine is spare, amber when short, red when stopped. */
    fun reasonColor(reason: CoreSolver.Reason) =
        when { reason.spare > 0 -> Theme.MUTED; reason.kind == CoreSolver.Reason.Kind.SHORT -> Theme.OUTPUT; else -> Theme.PROBLEM }

    /** Text cut with ".." to fit the room. */
    fun fit(text: String, room: Int) = if (font.width(text) <= room) text else font.plainSubstrByWidth(text, Math.max(0, room - font.width(".."))) + ".."

    /** A plain junction with outgoing wires and none coming in. */
    fun isInputSourceJunction(graph: CoreModelGraph?, node: CoreModelNode): Boolean {
        if (graph == null || !node.isJunction) return false
        if (node.isExternalSupply || node.isInfiniteSupply || node.isVoidSink || node.isFixedDrain) return false
        var hasIncoming = false
        var hasOutgoing = false
        for (edge in graph.connections) {
            hasIncoming = hasIncoming || edge.toNodeId == node.id
            hasOutgoing = hasOutgoing || edge.fromNodeId == node.id
        }
        return !hasIncoming && hasOutgoing
    }

    /** The two lines of a slot tile: big on top, small under it, and what its chemical formula is of. */
    data class Lines(val big: String, val bigColor: Int, val small: String, val smallColor: Int = Theme.MUTED, val formulaOf: Stack? = null)

    /** Draws one card. mouseX and mouseY are in board units; (mx, my) is the same mouse, far away while it is not over this card or a wire dot on its edge. */
    object Metal {
        val names = HashMap<String, ResourceLocation>()
        /** A casing of GregTech, as the player's resource pack has it. */
        fun of(name: String): TextureAtlasSprite? {
            val picture = names.getOrPut(name) { id("gtceu:block/casings/$name")!! }
            return Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(picture)?.takeIf { it.contents().name() == picture }
        }
    }

    class Painter(val widget: ClientGuiCard, val graphics: GuiGraphics, val mouseX: Int, val mouseY: Int) {
        val node = widget.node
        val x = node.posX.toInt()
        val y = node.posY.toInt()
        val cardW = node.cardWidth
        val height = widget.height
        val bounds = widget.layoutBounds
        val textCache = widget.textCache
        val screen = Minecraft.getInstance().screen as? ClientGuiScreen
        val graph = graphOf(widget)
        val reason = if (graph == null || node.isJunction) null else CoreSolver.reason(graph, node)
        val hovered = toggle(!ClientRender.ExportScope.isActive && bounds.isPointInside(mouseX.toDouble(), mouseY.toDouble()))
        val mx = if (hovered == ON) mouseX else -9999
        val my = if (hovered == ON) mouseY else -9999
        val isOperational by lazy(LazyThreadSafetyMode.NONE) { toggle(node.role.isOperational(graph)) }
        /** A machine short of something still works, only slower. */
        val working get() = toggle(isOperational == ON && !node.isModule && (reason == null || reason.kind == CoreSolver.Reason.Kind.SHORT))

        fun draw() {
            if (node.isJunction) { return renderJunction() }
            val dialogOpen = screen != null && screen.dialogManager.isAnyModalOpen
            if (!ClientRender.ExportScope.isActive && (dialogOpen || (screen?.zoom ?: CoreStorage.pageManager.activePage.zoom) < 0.35)) { return renderLOD() }
            textCache.update(widget, graph, node)
            renderCardBorder()
            renderReason()
            renderHead()
            renderTiles()
            renderInside()
            renderMachine()
            renderCount()
            renderCircuitIcon()
            renderSharedTag()
            if (hovered == ON) {
                val c = if (bounds.resizeHandleBounds.contains(mouseX, mouseY)) Theme.TEXT else Theme.FAINT
                graphics.fill(x + cardW - 5, y + height - 2, x + cardW - 2, y + height - 1, c)
                graphics.fill(x + cardW - 2, y + height - 5, x + cardW - 1, y + height - 1, c)
            }
        }

        /**
         * Card with a 1px edge whose corner pixels are cut, and a soft shadow down and to the right. A top line marks modules, generators, fusion and the Balance
         * target; a stopped machine's edge is red, and a dead loop's pulses.
         */
        fun renderCardBorder() {
            graphics.fill(x + 2, y + height, x + cardW, y + height + 2, 0x55000000)
            graphics.fill(x + cardW, y + 2, x + cardW + 2, y + height, 0x55000000)
            graphics.fill(x + 1, y + 1, x + cardW - 1, y + height - 1, if (isOperational == ON) Theme.CARD else Theme.PROBLEM_FILL)
            renderMetal()
            val accent = when {
                node.anchoring == Anchoring.ANCHOR -> Theme.SELECTED
                node.isModule -> Theme.MODULE
                node.isFusion -> Theme.FUSION
                node.isGenerator -> Theme.POWER
                else -> 0
            }
            if (accent != 0) { graphics.fill(x + 1, y + 1, x + cardW - 1, y + 3, accent) }
            val outline: Int
            if (isNodeSelected(node)) {
                outline = Theme.SELECTED
                cutOutline(x - 1, y - 1, x + cardW + 1, y + height + 1, Theme.alpha(Theme.SELECTED, 0x88))
            } else if (screen?.summaryOverlay?.highlightIds?.contains(node.id) == true || hoveredSharedGroup.isNotEmpty() && hoveredSharedGroup == node.properties.get(CoreModelProps.SHARED_GROUP)) {
                // Lit up by the Overview row or the shared machine tag under the mouse.
                outline = Theme.TEXT
                cutOutline(x - 1, y - 1, x + cardW + 1, y + height + 1, Theme.alpha(Theme.TEXT, 0x88))
            }
            else if (isOperational == OFF || reason != null && reason.kind != CoreSolver.Reason.Kind.SHORT) { outline = Theme.PROBLEM }
            else { outline = if (hovered == ON) Theme.HOVER_LINE else Theme.CARD_LINE }
            cutOutline(x, y, x + cardW, y + height, outline)
            if (reason != null && reason.kind == CoreSolver.Reason.Kind.DEAD_LOOP) {
                cutOutline(x - 2, y - 2, x + cardW + 2, y + height + 2, Theme.alpha(Theme.PROBLEM, pulse()))
            }
        }

        /** Behind the name, darkened: the metal of the machine's tier, over a line in the tier's colour. The user picked it from pictures. */
        fun renderMetal() {
            val tier = node.targetTier?.takeIf { !node.isModule && ClientGuiLayout.showsTier(node) }
            val metal = when {
                tier != null -> Metal.of("voltage/${lower(tier.name)}/side_machine") ?: Metal.of("voltage/${lower(tier.name)}/side")
                node.steamMode.isSteam -> Metal.of(if (node.steamMode == SteamMode.HIGH_PRESSURE) "steam/steel/side" else "steam/bronze/side")
                else -> null
            } ?: return
            // The middle of a casing, without its frame, which is wider from EV; every other piece is mirrored, so that no seam shows.
            val from = if (tier != null && tier >= Voltage.EV) 15 / 64f else 9 / 64f
            val wide = (1 - 2 * from) * 32
            val batch = ClientRender.beginSprites(graphics)
            val pose = graphics.pose().last().pose()
            var left = x + 1f
            val right = x + cardW - 1f
            var mirrored = false
            while (left < right) {
                val end = Math.min(left + wide, right)
                val (a, b) = from to from + (end - left) / 32
                val (u, v) = if (mirrored) 1 - a to 1 - b else a to b
                for ((px, py, pu) in listOf(Triple(left, 1, u), Triple(left, 17, u), Triple(end, 17, v), Triple(end, 1, v))) {
                    batch.vertex(pose, px, (y + py).toFloat(), 0f).color(-1).uv(metal.getU(16.0 * pu), metal.getV(16.0 * (from + (py - 1) / 32f))).endVertex()
                }
                left = end
                mirrored = !mirrored
            }
            ClientRender.endQuads()
            RenderSystem.enableDepthTest()
            graphics.fill(x + 1, y + 1, x + cardW - 1, y + 17, 0x8514161B.toInt())
            graphics.fill(x + 1, y + 17, x + cardW - 1, y + 18, if (tier != null) Theme.tier(tier) else 0xFFB87A45.toInt())
        }

        /** The bar along the foot, "62% · short Iron Dust" or "0.33 machines spare". The input tile it names is tinted by renderTile. */
        fun renderReason() {
            if (reason == null) return
            val color = reasonColor(reason)
            val bar = bounds.reasonBarBounds
            if (bar.isEmpty) return
            graphics.fill(bar.x + 1, bar.y, bar.x + bar.width - 1, bar.y + bar.height - 1, Theme.alpha(color, 0x30))
            graphics.fill(bar.x + 1, bar.y, bar.x + bar.width - 1, bar.y + 1, Theme.alpha(color, 0x99))
            graphics.drawString(font, fit(reason.text(node), bar.width - 8), bar.x + 4, bar.y + 2, color, false)
        }

        /**
         * The head row: the tier label, the machine's name with ▾ (click to pick another machine) or the name editor, and the menu button at the right.
         */
        fun renderHead() {
            val menu = bounds.menuBtnBounds
            val menuHover = menu.contains(mx, my)
            if (menuHover) { Theme.hoverBox(graphics, menu) }
            if (!ClientRender.ExportScope.isActive && ClientTutorial.isNodeMenuGlowing(node.id)) {
                graphics.outline(menu.grow(1), ClientTutorial.getGlowBorderColor(Theme.SELECTED))
            }
            for (i in 0 until 3) {
                graphics.fill(menu.x + 3, menu.y + 3 + 3 * i, menu.x + menu.width - 3, menu.y + 4 + 3 * i, if (menuHover) Theme.TEXT else Theme.MUTED)
            }
            val tier = bounds.tierBounds
            if (!tier.isEmpty) {
                ClientGui.TierLabel.draw(graphics, node.targetTier!!, tier.x, tier.y)
                if (tier.contains(mx, my)) { graphics.outline(tier.grow(1), Theme.HOVER_LINE) }
            }
            val note = bounds.noteBtnBounds
            if (!note.isEmpty) {
                val over = note.contains(mx, my)
                if (over) { Theme.hoverBox(graphics, note) }
                graphics.outline(Box(note.x + 3, note.y + 2, 7, 8), if (over) Theme.TEXT else Theme.SELECTED)
                for (i in 0 until 2) graphics.fill(note.x + 5, note.y + 4 + 2 * i, note.x + 8, note.y + 5 + 2 * i, if (over) Theme.TEXT else Theme.SELECTED)
            }
            val right = (if (note.isEmpty) menu.x else note.x) - 4
            val nameEditor = widget.nameEditor
            if (nameEditor.editor.isEditing == ON) {
                graphics.fill(x + nameX(node) - 2, y + 3, right, y + 15, Theme.BAR)
                graphics.renderOutline(x + nameX(node) - 2, y + 3, right - x - nameX(node) + 2, 12, Theme.SELECTED)
                val editor = nameEditor.editor
                if (editor.hasSelection()) { drawSelectedText(editor, x + nameX(node), y + 4) }
                else { graphics.drawString(font, nameEditor.displayText, x + nameX(node), y + 5, Theme.TEXT, false) }
                return
            }
            val name = bounds.nameBtnBounds
            val nameHover = name.contains(mx, my)
            if (nameHover) { Theme.hoverBox(graphics, name) }
            val title = fit(textCache.title, if (name.isEmpty) right - x - nameX(node) else name.width - 14)
            graphics.drawString(font, title, x + nameX(node), y + 5, if (nameHover) Theme.TEXT else textCache.titleColor, false)
            if (name.isEmpty) return
            val ax = x + nameX(node) + font.width(title) + 4
            val color = if (nameHover) Theme.TEXT else Theme.FAINT
            for (r in 0 until 3) { graphics.fill(ax + r, y + 8 + r, ax + 5 - r, y + 9 + r, color) }
        }

        /** Draws the editor text with its selection highlighted. */
        fun drawSelectedText(editor: ClientGuiEditors, textX: Int, top: Int) {
            val from = textX + font.width(editor.text.substring(0, editor.selectionStart))
            val selected = editor.text.substring(editor.selectionStart, editor.selectionEnd)
            graphics.fill(from, top, from + font.width(selected), top + 10, Theme.alpha(Theme.INPUT, 0x66))
            graphics.drawString(font, editor.text, textX, top + 1, Theme.TEXT, false)
        }

        /** A 12px square button with one symbol, faint and dead when it is off. */
        fun smallButton(b: Box, symbol: String, enabled: Toggle) {
            if (b.isEmpty) return
            val hover = enabled == ON && b.contains(mx, my)
            graphics.fill(b, if (hover) Theme.ROW_HOVER else Theme.BAR)
            graphics.outline(b, if (hover) Theme.TEXT else Theme.SLOT_LINE)
            graphics.drawString(font, symbol, b.x + (b.width - font.width(symbol) + 1) / 2, b.y + 2,
                when { hover -> Theme.TEXT; enabled == OFF -> Theme.FAINT; else -> Theme.MUTED }, false)
        }

        /** The machine, drawn twice the size of an item. A module shows its main output, or its symbol when it makes nothing. */
        fun renderMachine() {
            val iconY = bounds.iconY
            val iconX = x + (cardW - 32) / 2
            val stack = iconOf(node)
            val fluid = if (node.isModule) CoreSolverModules.main(node, Side.OUTPUT)?.takeIf { it.isFluid } else null
            if (bounds.machineIconBounds.contains(mx, my)) { Theme.hoverBox(graphics, iconX - 2, iconY - 2, 36, 36) }
            if (ClientTutorial.isMachineIconGlowing(node.id)) {
                graphics.renderOutline(iconX - 2, iconY - 2, 36, 36, ClientTutorial.getGlowBorderColor(Theme.SELECTED))
            }
            graphics.at(iconX, iconY, 2.0f) {
                if (!stack.isEmpty) { ClientRender.Ingredients.renderMachine(graphics, stack, 0, 0, working) }
                else if (fluid != null) {
                    // Framed, or a dark fluid like Benzene can't be seen on the card.
                    ClientRender.Ingredients.plain(graphics, fluid, 0, 0)
                    graphics.renderOutline(0, 0, 16, 16, Theme.HOVER_LINE)
                }
                else {
                    val symbol = if (node.isModule) "▦" else "?"
                    graphics.drawString(font, symbol, 8 - font.width(symbol) / 2, 4, if (node.isModule) Theme.MODULE else Theme.FAINT, false)
                }
            }
        }

        /** The machine count (the rate of a module kept at 1 a second), large, with - and + beside it on hover. Click to type a count, scroll to change it. */
        fun renderCount() {
            val editor = widget.countEditor.editor
            val typing = editor.isEditing == ON
            val box = bounds.countBoxBounds
            if (typing) {
                graphics.fill(box, Theme.BAR)
                graphics.outline(box, Theme.SELECTED)
            }
            else if (box.contains(mx, my)) { Theme.hoverBox(graphics, box) }
            val text = widget.countEditor.shown
            graphics.at(box.x + box.width / 2.0f, box.y + box.height / 2.0f, ClientGui.crisp(graphics, bounds.countScale)) {
                val left = -font.width(text) / 2
                if (typing) {
                    /** The selection, or a thin blinking cursor. */
                    fun edge(index: Int) = left + font.width(text.take(widget.countEditor.sign.length + index))
                    if (editor.hasSelection()) { graphics.fill(edge(editor.selectionStart), -6, edge(editor.selectionEnd), 5, Theme.alpha(Theme.INPUT, 0x66)) }
                    else if (System.currentTimeMillis() / 500 % 2 == 0L) { edge(editor.cursorPos).let { graphics.fill(it - 1, -6, it, 5, Theme.SELECTED) } }
                }
                graphics.drawString(font, text, left, -4, if (typing || isOperational == ON) Theme.TEXT else Theme.PROBLEM, false)
            }
            if (hovered == ON && !typing) {
                smallButton(bounds.countMinusBtnBounds, "-", toggle(Numbers.nextCount(node.machineCount, -1, ClientGuiCard.shiftToggle()) != null))
                smallButton(bounds.countPlusBtnBounds, "+", ON)
            }
        }

        fun renderCircuitIcon() {
            val box = bounds.circuitIconBounds
            if (box.isEmpty) return
            val circuit = node.circuitNumber
            val cx = box.x
            val cy = box.y
            val stack = ClientRender.Ingredients.getProgrammedCircuitStack(circuit)
            if (!stack.isEmpty) {
                graphics.renderItem(stack, cx, cy)
                // Without GregTech the fallback item gets the number drawn on it.
                if (stack.`is`(Items.REPEATER)) {
                    val numStr = circuit.toString()
                    graphics.at(cx + 8f, cy + 8f, 0.7f, 200.0f) { graphics.drawString(font, numStr, -font.width(numStr) / 2, -4, Theme.POWER, true) }
                }
            }
            if (box.contains(mx, my)) { graphics.renderOutline(cx - 1, cy - 1, box.width + 2, box.height + 2, Theme.HOVER_LINE) }
        }

        /** The slot tiles down both edges, each with its wire dot on the card edge (not steam, which takes no wire), and the power tile when it is no slot. */
        fun renderTiles() {
            val power = bounds.powerTileBounds
            if (!power.isEmpty && bounds.findPort(Side.INPUT, node.powerSlot()) == null) {
                powerTile(power, toggle(node.facing == Facing.NORMAL), textCache.powerLines, Theme.alpha(Theme.WIRE_POWER, 0x88), bounds.powerTierBounds.width)
            }
            val tier = bounds.powerTierBounds
            if (!tier.isEmpty) {
                ClientGui.TierLabel.draw(graphics, node.powerTier, tier.x, tier.y)
                if (tier.contains(mx, my)) { graphics.outline(tier.grow(1), Theme.HOVER_LINE) }
            }
            for (port in bounds.ports(Side.INPUT)) { renderTile(port) }
            for (port in bounds.ports(Side.OUTPUT)) { renderTile(port) }
        }

        /**
         * A module's list of the machines inside it: tier, machine, name and how many this card stands for (its page's count times the card's own). A module
         * inside is purple, with its own machines indented under it along a purple line.
         */
        fun renderInside() {
            val rows = bounds.insideBounds
            if (rows.isEmpty()) return
            val head = bounds.countBoxBounds
            graphics.fill(x + 4, head.y - 3, x + cardW - 4, head.y - 2, Theme.SLOT_LINE)
            graphics.drawString(font, tr(if (CoreSolverModules.ratedBy(node) == null) "card.machines_inside" else "card.machines_for"), x + 6, head.y + 5, Theme.FAINT, false)
            for ((i, type) in CoreSolverModules.inside(node).withIndex()) {
                val row = rows.getOrNull(i) ?: break
                val overCount = bounds.insideCount(i).contains(mx, my)
                val hover = row.contains(mx, my) && !overCount
                if (hover) { Theme.hoverBox(graphics, row) }
                else if (overCount) { Theme.hoverBox(graphics, bounds.insideCount(i)) }
                val left = row.x + type.path.size * INSIDE_INDENT
                for (d in type.path.indices) {
                    val lineX = row.x + d * INSIDE_INDENT + 5
                    graphics.fill(lineX, row.y, lineX + 1, row.y + row.height, Theme.alpha(Theme.MODULE, 0x88))
                }
                tierOf(type)?.let { ClientGui.TierLabel.draw(graphics, it, left + 2, row.y + 2) }
                val iconX = left + 6 + ClientGui.TierLabel.WIDTH
                val module = type.nodes[0].isModule
                val icon = iconOf(type.nodes[0])
                if (!icon.isEmpty) { graphics.at(iconX, row.y + 1, 0.75f) { ClientRender.Ingredients.renderItemStack(graphics, icon, 0, 0) } }
                else if (module) { graphics.drawString(font, "▦", iconX + 3, row.y + 3, Theme.MODULE, false) }
                val count = "×" + ClientGuiFormat.formatExactNumber(type.count * node.machineCount)
                val countX = row.x + row.width - 4 - font.width(count)
                graphics.drawString(font, count, countX, row.y + 3, Theme.TEXT, false)
                graphics.drawString(font, fit(type.name, countX - iconX - 22), iconX + 16, row.y + 3,
                    when { hover -> Theme.TEXT; module -> Theme.MODULE; else -> Theme.MUTED }, false)
            }
        }

        /**
         * A slot tile like GTNH Planner's: the item at the outer edge, the rate big and the name small beside it. Unwired inputs are tinted blue and
         * unwired outputs amber, a voided output says so in purple, and the input a slow machine's reason names gets the reason's colour.
         */
        fun renderTile(port: PortBounds) {
            val idx = port.portIndex
            val side = port.side
            val exporting = ClientRender.ExportScope.isActive
            val glowing = !exporting && ClientTutorial.isPortGlowing(node.id, side, idx)
            val selected = !exporting && screen?.selectionModel?.isPortSelected(node.id, side, idx) == true
            val view = textCache.slots(side)[idx]
            val t = port.slotBounds
            val iconLeft = toggle(port.anchorX <= t.x)
            val power = node.isPowerPort(side, idx)
            val tint = if (power) Theme.WIRE_POWER else view?.tint ?: 0
            val edge = when {
                selected -> Theme.SELECTED
                glowing -> ClientTutorial.getGlowBorderColor(Theme.SELECTED)
                port.hitBox.contains(mx, my) -> Theme.HOVER_LINE
                tint != 0 -> Theme.alpha(tint, 0x88)
                else -> Theme.SLOT_LINE
            }
            if (power && side == Side.INPUT) { powerTile(t, iconLeft, textCache.powerLines, edge) }
            else if (power) { powerTile(t, iconLeft, Lines(view?.rate ?: "", Theme.POWER, view?.name ?: ""), edge) }
            else {
                tileBox(t, tint, edge)
                val stack = node.slots(side)[idx]
                val ix = if (iconLeft == ON) t.x + 4 else t.x + t.width - 20
                val iy = t.y + 4
                ClientRender.Ingredients.plain(graphics, stack, ix, iy)
                if (side == Side.INPUT && stack.hasAlternatives()) { renderAlternativeBadge(ix, iy) }
                if (view != null) { tileText(t, iconLeft, Lines(view.rate, view.rateColor, view.name, view.nameColor, stack)) }
            }
            if (reason != null && reason.spare == 0.0 && side == Side.INPUT && reason.port == idx) {
                val color = reasonColor(reason)
                graphics.fill(t.x + 1, t.y + 1, t.x + t.width - 1, t.y + t.height - 1, Theme.alpha(color, 0x26))
                graphics.fill(if (iconLeft == ON) t.x else t.x + t.width - 2, t.y + 1, if (iconLeft == ON) t.x + 2 else t.x + t.width,
                    t.y + t.height - 1, color)
            }
            if (power) return
            val ax = Math.round(port.anchorX)
            val ay = Math.round(port.anchorY)
            graphics.fill(ax - 3, ay - 3, ax + 3, ay + 3, Theme.CANVAS)
            graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, if (port.hitBox.contains(mx, my)) Theme.TEXT else view?.pinColor ?: Theme.WIRE_ITEM)
        }

        fun renderAlternativeBadge(itemX: Int, itemY: Int) {
            val bx = itemX + 8
            val by = itemY + 8
            graphics.layer(200f) {
                graphics.fill(bx, by, bx + 9, by + 9, Theme.BAR)
                graphics.renderOutline(bx, by, 9, 9, Theme.CARD_LINE)
                graphics.drawString(font, "⟲", bx + 2, by, Theme.TEXT, false)
            }
        }

        /** A tile's dark box with its corner pixels cut, so it reads as rounded; tinted when tint is not 0. */
        fun tileBox(t: Box, tint: Int, edge: Int) {
            graphics.fill(t.x + 1, t.y + 1, t.x + t.width - 1, t.y + t.height - 1, Theme.SLOT)
            if (tint != 0) { graphics.fill(t.x + 1, t.y + 1, t.x + t.width - 1, t.y + t.height - 1, Theme.alpha(tint, 0x1E)) }
            cutOutline(t.x, t.y, t.x + t.width, t.y + t.height, edge)
        }

        /** A 1px edge without its corner pixels, so the box reads as rounded in the pixel style. */
        fun cutOutline(l: Int, top: Int, r: Int, bottom: Int, edge: Int) {
            graphics.fill(l + 1, top, r - 1, top + 1, edge)
            graphics.fill(l + 1, bottom - 1, r - 1, bottom, edge)
            graphics.fill(l, top + 1, l + 1, bottom - 1, edge)
            graphics.fill(r - 1, top + 1, r, bottom - 1, edge)
        }

        /**
         * The big line and the small line (drawn at 3/4 size) beside the icon, cut to fit, set against the icon's side, and the chemical formula where they
         * leave room for it. [markW] is what a mark at the far end of the big line takes, which has no formula beside it.
         */
        fun tileText(t: Box, iconLeft: Toggle, lines: Lines, markW: Int = 0) {
            val room = t.width - 27
            val textX = if (iconLeft == ON) t.x + 23 else t.x + t.width - 23
            val textY = t.y + (t.height - 24) / 2
            val line = fit(lines.big, room - markW)
            graphics.drawString(font, line, if (iconLeft == ON) textX else textX - font.width(line), textY + 3, lines.bigColor, false)
            val scale = ClientGui.crisp(graphics, 0.75f)
            val under = fit(lines.small, (room / scale).toInt())
            graphics.at(textX, textY + 14, scale) { graphics.drawString(font, under, if (iconLeft == ON) 0 else -font.width(under), 0, lines.smallColor, false) }
            lines.formulaOf?.let {
                ClientFormulas.Tile(graphics, it, t, iconLeft, if (markW > 0) t.width else font.width(line), Math.round(font.width(under) * scale)).draw()
            }
        }

        /**
         * A power tile like GTNH Planner's, with a yellow bolt: last on the input side "4A" and the tier over "128 EU/t", the steam it burns, or for a generator
         * the EU it makes over its steam; on the output side the steam a boiler makes. Steam rates end in their pipe size when Pipes is on.
         */
        fun powerTile(t: Box, iconLeft: Toggle, lines: Lines, edge: Int, tierW: Int = 0) {
            tileBox(t, Theme.WIRE_POWER, edge)
            val sx = if (iconLeft == ON) t.x + 4 else t.x + t.width - 20
            val sy = t.y + 4
            graphics.fill(sx, sy, sx + 16, sy + 16, Theme.alpha(Theme.WIRE_POWER, 0x30))
            graphics.fill(sx + 1, sy + 1, sx + 15, sy + 15, Theme.SLOT)
            graphics.renderOutline(sx, sy, 16, 16, Theme.WIRE_POWER)
            for (r in BOLT.indices) {
                for (c in 0 until 6) { if (BOLT[r][c] == 'X') graphics.fill(sx + 5 + c, sy + 4 + r, sx + 6 + c, sy + 5 + r, Theme.WIRE_POWER) }
            }
            tileText(t, iconLeft, lines, tierW)
        }

        fun renderSharedTag() {
            val b = sharedTagBounds(widget) ?: return
            val hover = !ClientRender.ExportScope.isActive && b.contains(mouseX, mouseY)
            if (hover) { Theme.hoverBox(graphics, b) }
            else {
                graphics.fill(b, Theme.BAR)
                graphics.outline(b, Theme.CARD_LINE)
            }
            graphics.drawString(font, sharedTag(widget), b.x + 3, b.y + 2, if (hover) Theme.TEXT else Theme.MUTED, false)
        }

        /**
         * Zoomed far out or behind a dialog: the machine and its count on the left, what it mostly makes and its rate on the right (a generator's power), the
         * wire dots, and a slow machine's reason as a tint and a solid foot bar.
         */
        fun renderLOD() {
            graphics.fill(x, y, x + cardW, y + height, Theme.CARD)
            if (reason != null && reason.spare == 0.0) {
                graphics.fill(x, y, x + cardW, y + height, Theme.alpha(reasonColor(reason), 0x30))
                graphics.fill(x + 1, y + height - 11, x + cardW - 1, y + height - 1, reasonColor(reason))
            }
            graphics.renderOutline(x, y, cardW, height, if (isNodeSelected(node)) Theme.SELECTED
                else if (reason != null && reason.kind != CoreSolver.Reason.Kind.SHORT) Theme.PROBLEM else Theme.CARD_LINE)
            if (reason != null && reason.kind == CoreSolver.Reason.Kind.DEAD_LOOP) {
                graphics.renderOutline(x - 2, y - 2, cardW + 4, height + 4, Theme.alpha(Theme.PROBLEM, pulse()))
            }
            textCache.update(widget, graph, node)
            val room = height - (if (reason != null) 11 else 0)
            val scale = clamp((room - 20) / 16f, 2f, 4f)
            val main = CoreSolverModules.main(node, Side.OUTPUT)
            val made = when {
                main != null -> textCache.outputs[node.outputs.indexOf(main)].let { Lines(it?.rate ?: "", it?.rateColor ?: Theme.TEXT, "") }
                textCache.power.isNotEmpty() -> textCache.powerLines
                else -> null
            }
            val half = if (made == null) cardW else cardW / 2
            val stack = if (node.isModule) ItemStack.EMPTY else getOrCreateMachineIcon(node.machineIcon)
            lodGroup(x, half, y + room / 2f, scale, if (CoreSolverModules.ratedBy(node) == null) "×" + formatCompactNumber(node.machineCount) else "", Theme.TEXT, 3f) {
                if (!stack.isEmpty) { ClientRender.Ingredients.renderMachine(graphics, stack, 0, 0, working) }
                else { graphics.drawString(font, if (node.isModule) "▦" else "?", 4, 4, if (node.isModule) Theme.MODULE else Theme.FAINT, false) }
            }
            if (made != null) {
                graphics.at(x + half.toFloat(), y + room / 2f, 2f) { graphics.drawString(font, "→", -font.width("→") / 2, -4, Theme.FAINT, false) }
                lodGroup(x + half, half, y + room / 2f, scale, made.big, made.bigColor, 2f) {
                    if (main != null) {
                        ClientRender.Ingredients.plain(graphics, main, 0, 0)
                        if (CoreStorage.formulas == FormulaLook.PICTURE) graphics.layer(200f) { ClientFormulas.onPicture(graphics, main, 0, 0) }
                    }
                    else {
                        for (r in BOLT.indices) { for (c in 0 until 6) { if (BOLT[r][c] == 'X') graphics.fill(5 + c, 4 + r, 6 + c, 5 + r, Theme.WIRE_POWER) } }
                    }
                }
            }
            for (idx in node.inputs.indices) { lodDot(bounds.findPort(Side.INPUT, idx)) }
            for (idx in node.outputs.indices) { lodDot(bounds.findPort(Side.OUTPUT, idx)) }
        }

        /** An icon with a text beside it, together in the middle of a part of the card; the text shrinks to fit. */
        inline fun lodGroup(left: Int, width: Int, midY: Float, scale: Float, text: String, color: Int, maxTextScale: Float, icon: () -> Unit) {
            val textScale = Math.min(maxTextScale, (width - 30 - 16 * scale) / Math.max(1, font.width(text)))
            val gx = left + (width - 16 * scale - 6 - font.width(text) * textScale) / 2f
            graphics.at(gx, midY - 8 * scale, scale) { icon() }
            graphics.at(gx + 16 * scale + 6, midY, textScale) { graphics.drawString(font, text, 0, -4, color, false) }
        }

        fun lodDot(port: PortBounds?) {
            if (port == null) return
            val ax = Math.round(port.anchorX)
            val ay = Math.round(port.anchorY)
            graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, Theme.WIRE_ITEM)
        }

        fun renderJunction() {
            if (node.isSupplyTile()) {
                renderSupplyTile()
                return
            }
            val isHovered = widget.isPointInside(mouseX.toDouble(), mouseY.toDouble())
            val facing = node.facing
            graphics.fill(x + 2, y + 2, x + 30, y + 30, if (isHovered) Theme.ROW_HOVER else Theme.CARD)
            // Border by role, with a fainter second ring. Plain junctions have neither.
            val isGlow = ClientTutorial.isJunctionGlowing(node.id)
            val marked = isNodeSelected(node) || node.anchoring == Anchoring.ANCHOR
            val accent = when {
                isGlow -> ClientTutorial.getGlowBorderColor(Theme.SELECTED)
                marked -> Theme.SELECTED
                node.isVoidSink -> Theme.VOIDED
                node.isFixedDrain -> Theme.OUTPUT
                node.isInfiniteSupply || node.isExternalSupply -> Theme.INPUT
                else -> 0
            }
            graphics.renderOutline(x + 2, y + 2, 28, 28, when { accent != 0 -> accent; isHovered -> Theme.HOVER_LINE; else -> Theme.CARD_LINE })
            if (accent != 0) { graphics.renderOutline(x + 1, y + 1, 30, 30, Theme.alpha(accent, when { isGlow -> 0xFF; marked -> 0x88; else -> 0x44 })) }
            val stack = node.inputs.firstOrNull()
            val type = stack?.type ?: StackType.ITEM
            if (node.isInfiniteSupply) {
                graphics.fill(x + 19, y + 1, x + 31, y + 10, Theme.BAR)
                graphics.renderOutline(x + 19, y + 1, 12, 9, Theme.INPUT)
                graphics.drawString(font, "∞", x + 22, y + 1, Theme.INPUT, false)
            } else if (node.isVoidSink) {
                graphics.fill(x + 13, y + 1, x + 31, y + 10, Theme.BAR)
                graphics.renderOutline(x + 13, y + 1, 18, 9, Theme.VOIDED)
                graphics.drawString(font, "VOID", x + 15, y + 1, Theme.VOIDED, false)
            }
            else if (node.isFixedDrain) { renderSmallRate("-" + ClientGuiFormat.formatRate(node.externalDrainRate, type), Theme.OUTPUT) }
            else if (node.isExternalSupply) { renderSmallRate("+" + ClientGuiFormat.formatRate(node.externalSupplyRate, type), Theme.INPUT) }
            if (node.anchoring == Anchoring.ANCHOR) {
                graphics.fill(x + 1, y + 21, x + 11, y + 31, Theme.BAR)
                graphics.renderOutline(x + 1, y + 21, 10, 10, Theme.SELECTED)
                graphics.drawString(font, "⌖", x + 3, y + 22, Theme.SELECTED, false)
            }
            renderSmallDot(if (facing == Facing.FLIPPED) x + 28 else x, toggle(widget.getHoveredInputPortIndex(mouseX.toDouble(), mouseY.toDouble()) >= 0))
            renderSmallDot(if (facing == Facing.FLIPPED) x else x + 28, toggle(widget.getHoveredOutputPortIndex(mouseX.toDouble(), mouseY.toDouble()) >= 0))
            if (stack != null) { ClientRender.Ingredients.plain(graphics, stack, x + 8, y + 8) }
            else { graphics.drawString(font, if (facing == Facing.FLIPPED) "⬅" else "➔", x + 12, y + 12, Theme.MUTED, false) }
            renderTargetAmount(x + 16, y + 19)
            if (node.isLinkedJunction) { renderLinkedJunctionBadge() }
        }

        fun renderSmallDot(dotX: Int, hover: Toggle) {
            graphics.fill(dotX - 1, y + 13, dotX + 5, y + 19, Theme.CANVAS)
            graphics.fill(dotX, y + 14, dotX + 4, y + 18, if (hover == ON) Theme.TEXT else Theme.WIRE_ITEM)
        }

        /** Small rate text centred above a junction. */
        fun renderSmallRate(rateStr: String, color: Int) {
            graphics.at(x + 16f, y + 1f, ClientGui.crisp(graphics, 0.7f), 200f) { graphics.drawString(font, rateStr, -font.width(rateStr) / 2, 0, color, true) }
        }

        /**
         * A source or sink junction as one slot tile, like GTNH Planner's non-recipe nodes: the item at its wire's edge, the rate that flows over it,
         * its mark at the far end (∞, "Fixed", "Void", "Drain"), and under them the item's name and its chemical formula where that leaves room. When
         * less flows than a fixed one is set to, the name makes way for "of 1/s". Sources are tinted blue like unwired inputs, drains amber, voids purple.
         */
        fun renderSupplyTile() {
            val t = bounds.cardBounds
            val port = bounds.ports(node.supplyMode.tile!!)[0]
            val selected = isNodeSelected(node)
            val tint = when {
                node.isVoidSink -> Theme.VOIDED
                node.isFixedDrain -> Theme.OUTPUT
                else -> Theme.INPUT
            }
            val edge = when {
                ClientTutorial.isJunctionGlowing(node.id) -> ClientTutorial.getGlowBorderColor(Theme.SELECTED)
                selected || node.anchoring == Anchoring.ANCHOR -> Theme.SELECTED
                !ClientRender.ExportScope.isActive && t.contains(mouseX, mouseY) -> Theme.HOVER_LINE
                else -> Theme.alpha(tint, 0x88)
            }
            if (selected) { graphics.renderOutline(x - 1, y - 1, t.width + 2, t.height + 2, Theme.alpha(Theme.SELECTED, 0x88)) }
            graphics.fill(x + 1, y + 1, x + t.width - 1, y + t.height - 1, Theme.CARD)
            tileBox(t, tint, edge)
            val stack = node.junctionIngredient!!
            val iconLeft = toggle(port.anchorX <= x)
            val iy = y + (t.height - 24) / 2
            ClientRender.Ingredients.plain(graphics, stack, if (iconLeft == ON) x + 4 else x + t.width - 20, iy + 4)
            val mark = when (node.supplyMode) {
                Supply.INFINITE -> "∞"
                Supply.FIXED_RATE -> tr("junction.tile_fixed")
                Supply.VOID_SINK -> tr("junction.tile_void")
                else -> tr("junction.tile_drain")
            }
            val markW = font.width(mark) * 3 / 4
            graphics.at(if (iconLeft == ON) x + t.width - 4 - markW else x + 4, iy + 4, 0.75f) { graphics.drawString(font, mark, 0, 0, tint, false) }
            val flow = ClientGuiFormat.formatRate(if (graph == null) 0.0 else CoreSolver.tileFlow(graph, node), stack)
            val set = when {
                node.isFixedDrain -> ClientGuiFormat.formatRate(node.externalDrainRate, stack)
                node.supplyMode == Supply.FIXED_RATE -> ClientGuiFormat.formatRate(node.externalSupplyRate, stack)
                else -> flow
            }
            val under = if (set == flow) stack.displayName else tr("junction.tile_of", set)
            tileText(t, iconLeft, Lines(flow, Theme.TEXT, under, if (set == flow) Theme.MUTED else tint, stack), markW + 2)
            val ax = Math.round(port.anchorX)
            val ay = Math.round(port.anchorY)
            graphics.fill(ax - 3, ay - 3, ax + 3, ay + 3, Theme.CANVAS)
            graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, if (port.hitBox.contains(mouseX, mouseY)) Theme.TEXT else tint)
            renderTargetAmount(x + t.width / 2, y + t.height + 1)
        }

        /**
         * A junction's target amount centred on cx from by down: the inline editor, or the amount (shrunk when wide), and under it the time to fill or drain it.
         */
        fun renderTargetAmount(cx: Int, by: Int) {
            val batchEditor = widget.targetBatchEditor
            if (batchEditor.editor.isEditing == ON) {
                val editStr = batchEditor.displayText
                val textW = font.width(editStr)
                val boxW = Math.max(28, textW + 6)
                val boxX = cx - boxW / 2
                graphics.layer(300f) {
                    graphics.fill(boxX, by, boxX + boxW, by + 10, Theme.BAR)
                    graphics.renderOutline(boxX, by, boxW, 10, Theme.SELECTED)
                    graphics.drawString(font, editStr, boxX + (boxW - textW) / 2, by + 1, Theme.TEXT, false)
                }
            } else if (node.hasTargetBatch()) {
                val amountStr = ClientGuiFormat.formatBatchAmount(node.targetBatchAmount, node.inputs.firstOrNull()?.type ?: StackType.ITEM)
                val textW = font.width(amountStr)
                graphics.layer(200f) {
                    if (widget.layoutBounds.targetBatchBadgeBounds.contains(mouseX, mouseY)) {
                        val shownW = if (textW > 26) (textW * 0.8f).toInt() else textW
                        Theme.hoverBox(graphics, cx - shownW / 2 - 3, by, shownW + 6, 12)
                    }
                    if (textW > 26) {
                        graphics.pose().scale(0.8f, 0.8f, 1.0f)
                        graphics.drawString(font, amountStr, (cx / 0.8f - textW / 2).toInt(), ((by + 2) / 0.8f).toInt(), Theme.TEXT, true)
                    }
                    else { graphics.drawString(font, amountStr, cx - textW / 2, by + 2, Theme.TEXT, true) }
                }
            }
            if (node.hasTargetBatch() || batchEditor.editor.isEditing == ON) { renderJunctionTimeBadge(cx, by + 14) }
        }

        /** Badge above a junction linked to another page: link, broken link, loop, or short supply. */
        fun renderLinkedJunctionBadge() {
            val srcPage = if (!blank(node.linkedSourcePageId)) CoreStorage.PageRegistry.resolvePage(node.linkedSourcePageId) else null
            val srcNode = srcPage?.graph?.findNodeById(node.linkedSourceNodeId)
            val label: String
            var color = Theme.PROBLEM
            if (srcPage == null || srcNode == null) { label = "⚠ " + tr("junction.badge_broken_link") }
            else if (CoreSolverWorkspace.lastResult.isCircular(node.id)) { label = "⚠ " + tr("junction.badge_circular_loop") }
            else {
                val effectiveDemand = if (graph != null) CoreSolver.portDemand(graph, node, 0, RateBasis.EFFECTIVE) else 0.0
                val alloc = node.allocatedInputRate
                if (effectiveDemand > EPS && alloc < effectiveDemand - EPS) {
                    label = "⚠ " + ClientGuiFormat.formatRate(alloc, node.junctionIngredient) + " / " +
                        ClientGuiFormat.formatRate(effectiveDemand, node.junctionIngredient)
                }
                else {
                    label = if (!blank(srcPage.name)) srcPage.name else "Page"
                    color = Theme.MUTED
                }
            }
            val badgeW = Math.max(36, font.width(label) + 8)
            val badgeX = x + 16 - badgeW / 2
            val badgeY = y - 13
            graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, Theme.BAR)
            graphics.renderOutline(badgeX, badgeY, badgeW, 11, if (widget.layoutBounds.linkedBadgeBounds.contains(mouseX, mouseY)) Theme.TEXT
                else if (color == Theme.PROBLEM) color else Theme.CARD_LINE)
            graphics.drawString(font, label, badgeX + 4, badgeY + 2, color, false)
        }

        /** Below a junction with a target amount: time to drain it (source junction) or to fill it. */
        fun renderJunctionTimeBadge(cx: Int, badgeY: Int) {
            val targetAmount = node.targetBatchAmount
            val badgeStr: String
            val color: Int
            if (isInputSourceJunction(graph, node)) {
                val depletionSec = CoreSolverSummary.Eta.calculateDepletionTime(graph, node, targetAmount,
                    CoreSolverSummary.Eta.calculateNetOutflowRate(graph, node))
                badgeStr = "DT: " + ClientGuiFormat.formatETA(depletionSec)
                color = if (depletionSec.isInfinite()) Theme.MUTED else Theme.TEXT
            } else {
                val netRate = CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0)
                val etaSec = CoreSolverSummary.Eta.calculateETA(graph, node, targetAmount, netRate)
                badgeStr = "ET: " + ClientGuiFormat.formatETA(etaSec)
                color = when {
                    etaSec.isInfinite() -> Theme.PROBLEM
                    netRate > 0 -> Theme.POWER
                    else -> Theme.MUTED
                }
            }
            val textW = font.width(badgeStr)
            val badgeW = Math.max(32, textW + 6)
            val badgeX = cx - badgeW / 2
            graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, Theme.BAR)
            graphics.renderOutline(badgeX, badgeY, badgeW, 11, Theme.CARD_LINE)
            graphics.drawString(font, badgeStr, badgeX + (badgeW - textW) / 2, badgeY + 2, color, false)
        }
    }

    /** Card parts that take work to find (title, shared tag, tile texts). Rebuilt when marked dirty. */
    class TextCache {
        /** A tile's rate and name lines, its tint (0 for none: wired, or nothing to show) and its wire dot colour. */
        data class PortView(val rate: String, val rateColor: Int, val name: String, val nameColor: Int, val tint: Int, val pinColor: Int)
        fun slots(side: Side) = if (side == Side.INPUT) inputs else outputs
        var dirty = ON
        var title = ""
        var titleColor = Theme.MUTED
        var shared: String? = null
        /** The power tile's lines: "4A" or the steam rate (a steam turbine's EU/t), and "128 EU/t" or the steam's name. */
        var power = ""
        var powerNote = ""
        var powerColor = Theme.WIRE_POWER
        val powerLines get() = Lines(power, powerColor, powerNote)
        val inputs = HashMap<Int, PortView>()
        val outputs = HashMap<Int, PortView>()
        fun markDirty() { dirty = ON }

        /** The card's title, for its name button. */
        fun title(widget: ClientGuiCard, graph: CoreModelGraph?, node: CoreModelNode): String {
            update(widget, graph, node)
            return title
        }

        fun update(widget: ClientGuiCard, graph: CoreModelGraph?, node: CoreModelNode) {
            if (dirty == OFF) return
            val snapshot = graph?.getNodeSnapshot(node.id) ?: CoreModelRoles.CalcSnapshot.EMPTY
            val isOperational = toggle(if (snapshot !== CoreModelRoles.CalcSnapshot.EMPTY) snapshot.isOperational == ON else node.role.isOperational(graph))
            title = (if (isOperational == OFF) "⚠ " else "") + CoreSolverOres.headName(node)
            titleColor = when {
                isOperational == OFF -> Theme.PROBLEM
                node.anchoring == Anchoring.ANCHOR -> Theme.SELECTED
                else -> Theme.TEXT
            }
            shared = if (graph != null && graph.isShared(node)) sharedTagText(graph, node) else null
            inputs.clear()
            outputs.clear()
            for (idx in node.inputs.indices) { inputs[idx] = inputView(widget, graph, node, idx, isOperational) }
            // A generator's tile shows the EU it makes over the steam it burns; a steam machine's the steam; an EU machine's the amps over the EU.
            val slot = node.powerSlot()
            val eut = Math.abs(node.effectiveTotalEUt)
            val eu = (if (node.isGenerator) "+" else "") + formatCompactNumber(eut) + " EU/t"
            if (slot >= 0) {
                val steam = ClientGuiFormat.formatRate(widget.getInputRate(slot),
                    node.inputs[slot]) + (CompatPipes.fit(node.inputs[slot], widget.getInputRate(slot))?.tag?.let { " $it" } ?: "")
                power = if (node.isGenerator) eu else steam
                powerNote = (if (node.isGenerator) "$steam " else "") + node.inputs[slot].displayName
            } else if (node.hasPowerTile()) {
                power = (if (node.isGenerator) "+" else "") + Numbers.formatAmps(eut / (node.powerTier ?: Voltage.LV).voltage, null)
                powerNote = eu
            }
            powerColor = if (node.isGenerator) Theme.POWER else Theme.WIRE_POWER
            for (idx in node.outputs.indices) { outputs[idx] = outputView(widget, graph, node, idx, isOperational) }
            dirty = OFF
        }

        /**
         * Blue tint: an unwired input the machine still needs. An unwired slot that takes a whole tag is named after the tag ("Logs"). Dot: green balanced,
         * amber short, cyan looped or throttled.
         */
        fun inputView(widget: ClientGuiCard, graph: CoreModelGraph?, node: CoreModelNode, idx: Int, isOperational: Toggle): PortView {
            val inp = node.inputs[idx]
            val batch = ClientGuiFormat.activeTimeUnit.isRecipeBatchMode
            val amount = if (batch) node.perRun(inp) else widget.getInputRate(idx)
            val stats = when {
                graph == null -> null
                batch -> graph.getBatchInputPortStats(node, idx)
                else -> graph.getInputPortStats(node, idx)
            }
            val wiring = if (stats != null && stats.wiring == Wiring.WIRED) Wiring.WIRED else Wiring.UNWIRED
            val tint = if (wiring == Wiring.UNWIRED && amount > 1e-9) Theme.INPUT else 0
            val pin = when {
                isOperational == OFF -> Theme.PROBLEM
                wiring == Wiring.UNWIRED -> Theme.INPUT
                stats!!.isBalanced -> Theme.POWER
                stats.recirculating == ON -> Theme.WIRE_FLUID
                stats.isInputDeficit -> if (!batch && CoreSolver.findConnectedBufferNode(graph, node, idx) != null) Theme.CAUTION else Theme.OUTPUT
                else -> Theme.WIRE_FLUID
            }
            return PortView(ClientGuiFormat.formatRate(amount, inp), if (tint != 0) tint else Theme.TEXT, (if (wiring == Wiring.UNWIRED) inp.tagName else null) ?: CoreSolverOres.slotName(node, inp, Side.INPUT),
                Theme.MUTED, tint, pin)
        }

        /** Amber tint: what an unwired output makes that nothing uses. A voided output is purple and says "Voided". */
        fun outputView(widget: ClientGuiCard, graph: CoreModelGraph?, node: CoreModelNode, idx: Int, isOperational: Toggle): PortView {
            val out = node.outputs[idx]
            val batch = ClientGuiFormat.activeTimeUnit.isRecipeBatchMode
            val amount = if (batch) node.perRun(out) * out.chance else widget.getOutputRate(idx)
            val rate = ClientGuiFormat.formatRate(amount, out)
            if (node.isPowerOutput(idx)) {
                return PortView("+" + rate + (if (batch) ""
                    else CompatPipes.fit(out, amount)?.tag?.let { " $it" } ?: ""), Theme.POWER, out.displayName, Theme.MUTED, 0, 0)
            }
            if (idx in node.voidedOutputs) {
                return PortView(rate, Theme.VOIDED, tr("voided_outputs"), Theme.VOIDED, Theme.VOIDED, if (isOperational == OFF) Theme.PROBLEM else Theme.VOIDED)
            }
            val stats = when {
                graph == null -> null
                batch -> graph.getBatchOutputPortStats(node, idx)
                else -> graph.getOutputPortStats(node, idx)
            }
            val wiring = if (stats != null && stats.wiring == Wiring.WIRED) Wiring.WIRED else Wiring.UNWIRED
            val tint = if (wiring == Wiring.UNWIRED && (batch || amount > 1e-9)) Theme.OUTPUT else 0
            val pin = when {
                isOperational == OFF -> Theme.PROBLEM
                wiring == Wiring.UNWIRED -> if (tint != 0) Theme.OUTPUT else Theme.FAINT
                stats!!.isBalanced -> Theme.POWER
                stats.isOutputDeficit -> Theme.OUTPUT
                else -> Theme.WIRE_FLUID
            }
            return PortView(rate, if (tint != 0) tint
                else if (wiring == Wiring.UNWIRED) Theme.FAINT else Theme.TEXT, CoreSolverOres.slotName(node, out, Side.OUTPUT), Theme.MUTED, tint, pin)
        }
    }
}
