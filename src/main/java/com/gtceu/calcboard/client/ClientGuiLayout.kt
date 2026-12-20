package com.gtceu.calcboard.client
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelNode.Companion.CARD_HEAD
import com.gtceu.calcboard.core.CoreModelNode.Companion.TILE_H
import com.gtceu.calcboard.core.CoreModelNode.Companion.TILE_PITCH
import com.gtceu.calcboard.core.CoreModelNode.Companion.TILE_W
import com.gtceu.calcboard.core.CoreModelNode.Facing
import com.gtceu.calcboard.client.ClientGuiLayout.Bounds.*
object ClientGuiLayout {
    const val JUNCTION_SIZE = 32
    /** Tiles sit this far in from the card's edge. */
    const val TILE_INSET = 4
    /** The count is drawn this much larger than normal text, or COUNT_SCALE_NARROW when that does not fit between the tiles with its - and + buttons. */
    const val COUNT_SCALE = 2.0f
    const val COUNT_SCALE_NARROW = 1.5f

    /** countTextW and titleW are the pixel widths of the count and the card's title; they only place the count box and the name button. */
    fun compute(node: CoreModelNode, countTextW: Int, titleW: Int, machineW: Int, targetBatchEditing: Toggle) = if (node.isJunction) computeJunctionLayout(node, targetBatchEditing) else computeStandardLayout(node, countTextW, titleW, machineW)

    /** The single slot on the left or right edge of a 32x32 junction. */
    fun sidePort(side: Side, x: Int, y: Int, onRight: Toggle): List<PortBounds> {
        val box = RectBounds(if (onRight == Toggle.ON) x + 22 else x - 4, y + 6, 14, 20)
        return listOf(PortBounds(0, side, box, box, (if (onRight == Toggle.ON) x + 32 else x).toFloat(), y + 16f))
    }

    /** A card of the given size whose header is the whole card. */
    fun plainCard(x: Int, y: Int, w: Int, h: Int) = Bounds().apply {
        cardBounds = RectBounds(x, y, w, h)
        headerBounds = cardBounds
        autoHeight = h
        cardHeight = h
    }

    fun computeJunctionLayout(node: CoreModelNode, targetBatchEditing: Toggle): Bounds {
        val x = node.posX.toInt()
        val y = node.posY.toInt()
        if (node.isSupplyTile()) { return supplyTile(node, x, y, targetBatchEditing) }
        val b = plainCard(x, y, JUNCTION_SIZE, JUNCTION_SIZE)
        if (node.hasTargetBatch() || targetBatchEditing == Toggle.ON) { b.targetBatchBadgeBounds = RectBounds(x - 16, y + 18, 64, 28) }
        b.inputPorts = sidePort(Side.INPUT, x, y, if (node.facing == Facing.FLIPPED) Toggle.ON else Toggle.OFF)
        b.outputPorts = sidePort(Side.OUTPUT, x, y, if (node.facing == Facing.NORMAL) Toggle.ON else Toggle.OFF)
        if (node.isLinkedJunction) { b.linkedBadgeBounds = RectBounds(x - 12, y - 13, 56, 12) }
        return b
    }

    /**
     * A source or sink junction as one slot tile: only its one slot, on the card's outer edge level with the middle. A source's wire leaves
     * on the right and a sink's comes in on the left (swapped when flipped); a wire on the other slot, from an old board, meets the edge there.
     */
    fun supplyTile(node: CoreModelNode, x: Int, y: Int, targetBatchEditing: Toggle): Bounds {
        val w = node.getCardWidth()
        val h = node.displayHeight
        val b = plainCard(x, y, w, h)
        if (node.hasTargetBatch() || targetBatchEditing == Toggle.ON) { b.targetBatchBadgeBounds = RectBounds(x + w / 2 - 32, y + h + 1, 64, 12) }
        val side = node.supplyMode.tile
        val edge = if ((side == Side.OUTPUT) == (node.facing == Facing.NORMAL)) x + w else x
        val box = RectBounds(edge - 7, y, 14, h)
        val port = listOf(PortBounds(0, side!!, box, box, edge.toFloat(), y + h / 2f))
        if (side == Side.INPUT) { b.inputPorts = port }
        else { b.outputPorts = port }
        return b
    }

    /** Whether the head row shows a tier label. */
    fun showsTier(node: CoreModelNode) = node.targetTier != null && !node.isModule && node.energyType != CoreModelTypes.Energy.NONE

    /**
     * A machine card like GTNH Planner's: a head row (menu button, machine name, tier), input tiles down the left edge and outputs down the right
     * (swapped when flipped), the power tile last on the input side, and the machine with its count in the middle.
     */
    /** machineW: the width of the title's machine part, before " (recipe)". */
    fun computeStandardLayout(node: CoreModelNode, countTextW: Int, titleW: Int, machineW: Int): Bounds {
        val x = node.posX.toInt()
        val y = node.posY.toInt()
        val cardW = node.getCardWidth()
        val b = Bounds()
        b.autoHeight = node.autoCardHeight
        b.cardHeight = node.displayHeight
        val h = b.cardHeight
        val foot = if (node.hasReasonBar()) 11 else 0
        val top = y + CARD_HEAD
        b.cardBounds = RectBounds(x, y, cardW, h)
        b.headerBounds = RectBounds(x, y, cardW, CARD_HEAD - 2)
        b.menuBtnBounds = RectBounds(x + 3, y + 3, 13, 12)
        if (!node.isModule) {
            b.nameBtnBounds = RectBounds(x + 18, y + 2, Math.min(titleW + 14, cardW - 22 - (if (showsTier(node)) ClientGui.TierLabel.width(node.targetTier!!) + 4 else 0)), 15)
            /** The "(recipe) ▾" end of the name; just the ▾ when the recipe part is cut off (as ClientRenderCard.renderHead draws it). */
            val recipeX = x + ClientRenderCard.NAME_X + Math.min(machineW, b.nameBtnBounds.width - 14)
            b.recipeBtnBounds = RectBounds(recipeX, y + 2, x + 18 + b.nameBtnBounds.width - recipeX, 15)
        }
        b.reasonBarBounds = RectBounds(x, y + h - foot, cardW, foot)
        val inputsRight = if (node.facing == Facing.FLIPPED) Toggle.ON else Toggle.OFF
        val steam = node.powerSlot()
        val visible = node.visibleInputIndices
        val visInputs = visible.filter { it != steam }
        val visOutputs = node.visibleOutputIndices
        b.inputPorts = tiles(visInputs, Side.INPUT, inputsRight, x, cardW, top)
        if (node.hasPowerTile()) {
            b.powerTileBounds = tileAt(inputsRight, x, cardW, top + visInputs.size * TILE_PITCH)
            // The steam a steam machine or a generator burns is its power tile.
            if (steam in visible) { b.inputPorts += port(steam, Side.INPUT, inputsRight, x, cardW, b.powerTileBounds) }
        }
        b.outputPorts = tiles(visOutputs, Side.OUTPUT, inputsRight.other(), x, cardW, top)
        val mid = x + cardW / 2
        val iconY = top + Math.max(0, (h - CARD_HEAD - foot - 54) / 2)
        if (!node.isModule && node.machineIcon != null) { b.machineIconBounds = RectBounds(mid - 16, iconY, 32, 32) }
        b.countScale = if ((countTextW + 6) * COUNT_SCALE + 32 <= cardW - 2 * (TILE_INSET + TILE_W) - 4) COUNT_SCALE else COUNT_SCALE_NARROW
        val countBoxW = ((countTextW + 6) * b.countScale).toInt() + 6
        val countBoxX = mid - countBoxW / 2
        val countY = iconY + 34
        b.countBoxBounds = RectBounds(countBoxX, countY, countBoxW, 18)
        b.countMinusBtnBounds = RectBounds(countBoxX - 13, countY + 3, 12, 12)
        b.countPlusBtnBounds = RectBounds(countBoxX + countBoxW + 1, countY + 3, 12, 12)
        if (node.circuitNumber >= 0) { b.circuitIconBounds = RectBounds(mid + 24, top + 1, 16, 16) }
        b.resizeHandleBounds = RectBounds(x + cardW - 8, y + h - 8, 8, 8)
        if (node.portVisibility.totalHiddenCount > 0) { b.hiddenPortsBadgeBounds = RectBounds(x + TILE_INSET, top + Math.max(visInputs.size + (if (node.hasPowerTile()) 1 else 0), visOutputs.size) * TILE_PITCH, 18, 10) }
        return b
    }

    /** A tile on the card's left or right edge. */
    fun tileAt(onRight: Toggle, x: Int, cardW: Int, tileY: Int) = RectBounds(if (onRight == Toggle.ON) x + cardW - TILE_INSET - TILE_W else x + TILE_INSET, tileY, TILE_W, TILE_H)
    /** The slot on a tile. The wire meets the card edge level with the tile's middle, and the hit box reaches over the edge to the wire's dot. */
    fun port(index: Int, side: Side, onRight: Toggle, x: Int, cardW: Int, tile: RectBounds) = PortBounds(index, side, RectBounds(if (onRight == Toggle.ON) tile.x else x - 6, tile.y, TILE_W + TILE_INSET + 6, TILE_H), tile, (if (onRight == Toggle.ON) x + cardW else x).toFloat(), tile.y + TILE_H / 2f)
    fun tiles(visible: List<Int>, side: Side, onRight: Toggle, x: Int, cardW: Int, top: Int) = visible.mapIndexed { r, i -> port(i, side, onRight, x, cardW, tileAt(onRight, x, cardW, top + r * TILE_PITCH)) }

    class Bounds {
        data class RectBounds(val x: Int, val y: Int, val width: Int, val height: Int) {
            fun contains(px: Double, py: Double) = !isEmpty && px >= x && px <= x + width && py >= y && py <= y + height
            fun contains(px: Int, py: Int) = contains(px.toDouble(), py.toDouble())
            val isEmpty get() = width <= 0 || height <= 0
            companion object { val EMPTY = RectBounds(0, 0, 0, 0) }
        }

        data class PortBounds(val portIndex: Int, val side: Side, val hitBox: RectBounds, val slotBounds: RectBounds, val anchorX: Float, val anchorY: Float)
        var cardBounds = RectBounds.EMPTY
        var headerBounds = RectBounds.EMPTY
        var menuBtnBounds = RectBounds.EMPTY
        var nameBtnBounds = RectBounds.EMPTY
        /** The recipe part of the name, inside nameBtnBounds: picks another recipe for the machine. */
        var recipeBtnBounds = RectBounds.EMPTY
        var machineIconBounds = RectBounds.EMPTY
        var countMinusBtnBounds = RectBounds.EMPTY
        var countBoxBounds = RectBounds.EMPTY
        var countPlusBtnBounds = RectBounds.EMPTY
        var resizeHandleBounds = RectBounds.EMPTY
        var circuitIconBounds = RectBounds.EMPTY
        var linkedBadgeBounds = RectBounds.EMPTY
        var hiddenPortsBadgeBounds = RectBounds.EMPTY
        var powerTileBounds = RectBounds.EMPTY
        var reasonBarBounds = RectBounds.EMPTY
        var targetBatchBadgeBounds = RectBounds.EMPTY
        var autoHeight = 0
        var cardHeight = 0
        var countScale = COUNT_SCALE
        var inputPorts: List<PortBounds> = listOf()
        var outputPorts: List<PortBounds> = listOf()

        fun hovered(ports: List<PortBounds>, mouseX: Double, mouseY: Double): PortBounds? {
            for (port in ports) { if (port.hitBox.contains(mouseX, mouseY)) return port }
            return null
        }

        fun isPointInside(mouseX: Double, mouseY: Double) = cardBounds.contains(mouseX, mouseY) || hovered(inputPorts, mouseX, mouseY) != null || hovered(outputPorts, mouseX, mouseY) != null || linkedBadgeBounds.contains(mouseX, mouseY) || targetBatchBadgeBounds.contains(mouseX, mouseY)
        fun getHoveredInputPortIndex(mouseX: Double, mouseY: Double) = hovered(inputPorts, mouseX, mouseY)?.portIndex ?: -1
        fun getHoveredOutputPortIndex(mouseX: Double, mouseY: Double) = hovered(outputPorts, mouseX, mouseY)?.portIndex ?: -1
        fun ports(side: Side) = if (side == Side.INPUT) inputPorts else outputPorts
        fun findPort(side: Side, index: Int) = ports(side).firstOrNull { it.portIndex == index }
        fun getPortBounds(side: Side, index: Int) = findPort(side, index)?.slotBounds?.let { doubleArrayOf(it.x.toDouble(), it.y.toDouble(), (it.x + it.width).toDouble(), (it.y + it.height).toDouble()) }

        /** A plain part of the card, where a press picks it up to drag: not a slot, button, count or badge. */
        fun isGrabArea(mouseX: Double, mouseY: Double): Boolean {
            for (r in arrayOf(menuBtnBounds, nameBtnBounds, machineIconBounds, countBoxBounds, countMinusBtnBounds, countPlusBtnBounds, circuitIconBounds, hiddenPortsBadgeBounds, targetBatchBadgeBounds)) { if (r.contains(mouseX, mouseY)) return false }
            return cardBounds.contains(mouseX, mouseY) && hovered(inputPorts, mouseX, mouseY) == null && hovered(outputPorts, mouseX, mouseY) == null
        }

        /** A plain part of the head row: double-click renames. */
        fun isHeaderHovered(mouseX: Double, mouseY: Double) = headerBounds.contains(mouseX, mouseY) && isGrabArea(mouseX, mouseY)
    }
}
