package com.gtceu.calcboard.client
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.client.ClientRenderTooltips.Tip
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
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
