package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
import com.gtceu.calcboard.CoreModelBox.BoxKind;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import java.util.*;
import com.gtceu.calcboard.ClientGui.Theme;
import com.gtceu.calcboard.ClientRenderTooltips.Tip;
import static com.gtceu.calcboard.ClientDialog.text;
/** Draws Boxes, their headers, action buttons and resize handles on the canvas. */
public class ClientRenderBox {
    public enum BoxAction {
        NONE(""), COLOR(""), COLLAPSE("▦"), DELETE("✕"), RESIZE(""), AUTOFIT("⛶"), BALANCE("⚖");
        final String icon;
        BoxAction(String icon) { this.icon = icon; }
    }

    public enum ResizeDirection {
        NONE, NORTH, SOUTH, WEST, EAST, NORTH_WEST, NORTH_EAST, SOUTH_WEST, SOUTH_EAST
    }

    private static final int BTN_SIZE = 16;
    private static final int BTN_SPACING = 3;
    private static final double RESIZE_MARGIN = 6.0;
    private static final double CORNER_SIZE = 14.0;
    // Header buttons, right to left.
    private static final BoxAction[] BUTTONS = {BoxAction.DELETE, BoxAction.COLLAPSE, BoxAction.AUTOFIT, BoxAction.COLOR, BoxAction.BALANCE};

    public static void renderBoxes(GuiGraphics graphics, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, String activeEditingBoxId, java.util.Set<String> selectedBoxIds, double screenLeft, double screenRight, double screenTop, double screenBottom) {
        if (graph == null) return;
        Font font = net.minecraft.client.Minecraft.getInstance().font;
        for (CoreModelBox box : graph.getBoxes()) {
            if (box == null) continue;
            double fx = box.posX;
            double fy = box.posY;
            if (fx + box.width < screenLeft || fx > screenRight || fy + box.height < screenTop || fy > screenBottom) { continue; }
            boolean isSelected = selectedBoxIds != null && selectedBoxIds.contains(box.id);
            renderSingleBox(graphics, font, graph, box, canvasMouseX, canvasMouseY, isSelected ? Toggle.ON : Toggle.OFF);
        }
    }

    private static int buttonX(int x, int w, int i) { return x + w - BTN_SIZE - 5 - i * (BTN_SIZE + BTN_SPACING); }

    /** Index of the header button under the mouse, or -1. */
    private static int hoveredButton(CoreModelBox box, double mx, double my) {
        int x = (int) box.posX;
        int y = (int) box.posY;
        int w = (int) box.width;
        int count = BUTTONS.length;
        for (int i = 0; i < count; i++) { if (isMouseOver(mx, my, buttonX(x, w, i), y + 4, BTN_SIZE, BTN_SIZE)) return i; }
        return -1;
    }

    /** Draws the header buttons right to left. */
    private static void drawHeaderButtons(GuiGraphics graphics, Font font, CoreModelBox box, int x, int y, int w, int color, double mouseX, double mouseY) {
        int by = y + 4;
        for (int i = 0; i < BUTTONS.length; i++) {
            int bx = buttonX(x, w, i);
            if (BUTTONS[i] == BoxAction.COLOR) {
                drawColorCycleButton(graphics, bx, by, BTN_SIZE, BTN_SIZE, isMouseOver(mouseX, mouseY, bx, by, BTN_SIZE, BTN_SIZE) ? Toggle.ON : Toggle.OFF, color);
                continue;
            }
            drawBtn(graphics, font, BUTTONS[i].icon, bx, by, BTN_SIZE, BTN_SIZE, mouseX, mouseY, Theme.MUTED, BUTTONS[i] == BoxAction.DELETE ? Theme.PROBLEM : Theme.TEXT);
            if (BUTTONS[i] == BoxAction.COLLAPSE && !ClientRender.ExportScope.isActive() && ClientTutorial.INSTANCE.isBoxCollapseButtonGlowing(box.id)) { graphics.renderOutline(bx, by, BTN_SIZE, BTN_SIZE, ClientTutorial.getGlowBorderColor(Theme.SELECTED)); }
        }
    }

    private static String clip(Font font, String text, int maxW) {
        if (maxW > 0 && font.width(text) > maxW) { return font.plainSubstrByWidth(text, Math.max(0, maxW - font.width("..."))) + "..."; }
        return text;
    }

    private static void renderSingleBox(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox box, double mouseX, double mouseY, Toggle isSelected) {
        int x = (int) box.posX;
        int y = (int) box.posY;
        int w = (int) box.width;
        int h = (int) box.height;
        int color = box.color;
        // A faint tint of the box colour, a thin edge, and a slightly stronger header strip.
        graphics.fill(x, y, x + w, y + h, Theme.alpha(color, isSelected == Toggle.ON ? 0x1E : 0x10));
        int borderCol = isSelected == Toggle.ON ? Theme.SELECTED : Theme.alpha(color, 0x77);
        graphics.renderOutline(x, y, w, h, borderCol);
        if (isSelected == Toggle.ON) { graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, Theme.alpha(Theme.SELECTED, 0x88)); }
        graphics.fill(x + 1, y + 1, x + w - 1, y + (int) CoreModelBox.HEADER_HEIGHT, Theme.alpha(color, 0x26));
        String title = box.title;
        if (title == null || title.isBlank()) { title = Component.translatable("gui.gtcalcboard.default_frame_name").getString(); }
        String displayTitle = (box.boxKind == BoxKind.COMPOUND ? "▦ " : "") + title;
        int btnCount = BUTTONS.length;
        int rightButtonsBoundary = x + w - (BTN_SIZE * btnCount + BTN_SPACING * (btnCount - 1) + 8);
        graphics.drawString(font, clip(font, displayTitle, rightButtonsBoundary - (x + 6) - 4), x + 6, y + 5, Theme.TEXT, false);
        drawHeaderButtons(graphics, font, box, x, y, w, color, mouseX, mouseY);
        renderGripsAndHighlight(graphics, box, x, y, w, h, color, borderCol, mouseX, mouseY);
    }

    private static void renderGripsAndHighlight(GuiGraphics graphics, CoreModelBox box, int x, int y, int w, int h, int color, int borderCol, double mouseX, double mouseY) {
        drawCornerGrip(graphics, x, y, borderCol, Toggle.OFF, Toggle.OFF);
        drawCornerGrip(graphics, x + w, y, borderCol, Toggle.ON, Toggle.OFF);
        drawCornerGrip(graphics, x, y + h, borderCol, Toggle.OFF, Toggle.ON);
        if (!ClientRender.ExportScope.isActive()) drawResizeGrip(graphics, x + w - 12, y + h - 12, borderCol);
        ResizeDirection hoverDir = getResizeDirection(box, mouseX, mouseY);
        if (hoverDir != ResizeDirection.NONE) { renderResizeHighlight(graphics, x, y, w, h, color, hoverDir); }
    }

    public static void renderBoxTooltips(GuiGraphics graphics, Font font, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        if (graph == null) return;
        for (CoreModelBox box : graph.getBoxes()) {
            if (renderSingleBoxTooltip(graphics, font, graph, box, canvasMouseX, canvasMouseY, mouseX, mouseY)) { return; }
        }
    }

    private static boolean renderSingleBoxTooltip(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox box, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        int x = (int) box.posX;
        int y = (int) box.posY;
        if (canvasMouseY < y || canvasMouseY > y + (int) CoreModelBox.HEADER_HEIGHT || canvasMouseX < x || canvasMouseX > x + (int) box.width) { return false; }
        return renderButtonTooltip(graphics, font, box, canvasMouseX, canvasMouseY, mouseX, mouseY);
    }

    private static boolean renderButtonTooltip(GuiGraphics graphics, Font font, CoreModelBox box, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        int i = hoveredButton(box, canvasMouseX, canvasMouseY);
        if (i < 0) return false;
        Tip tip = new Tip();
        switch (BUTTONS[i]) {
            case DELETE -> tip.line(text("gui.gtcalcboard.frame.tooltip_delete"));
            case COLLAPSE -> tip.line(text("gui.gtcalcboard.frame.tooltip_collapse"));
            case AUTOFIT -> tip.line(text("gui.gtcalcboard.frame.tooltip_autofit"));
            case COLOR -> tip.line(text("gui.gtcalcboard.frame.tooltip_color"));
            case BALANCE -> {
                String key = "gui.gtcalcboard.frame.tooltip_group_auto_ratio_";
                tip.line(text(key + 1)).line(text(key + 2)).line(text(key + 3));
            }
            default -> { return false; }
        }
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tip, mouseX, mouseY);
        return true;
    }

    static void drawColorCycleButton(GuiGraphics graphics, int bx, int by, int bw, int bh, Toggle hover, int color) {
        graphics.fill(bx, by, bx + bw, by + bh, Theme.CARD);
        graphics.fill(bx + 2, by + 2, bx + bw - 2, by + bh - 2, color);
        graphics.renderOutline(bx, by, bw, bh, hover == Toggle.ON ? Theme.TEXT : Theme.CARD_LINE);
    }

    private static void drawResizeGrip(GuiGraphics graphics, int gx, int gy, int col) {
        graphics.fill(gx + 8, gy + 8, gx + 10, gy + 10, col);
        graphics.fill(gx + 4, gy + 8, gx + 6, gy + 10, col);
        graphics.fill(gx + 8, gy + 4, gx + 10, gy + 6, col);
    }

    private static void drawCornerGrip(GuiGraphics graphics, int cx, int cy, int col, Toggle right, Toggle bottom) {
        int sx = right == Toggle.ON ? cx - 8 : cx + 2;
        int sy = bottom == Toggle.ON ? cy - 8 : cy + 2;
        graphics.fill(sx, sy, sx + 6, sy + 6, Theme.alpha(col, 0x44));
    }

    private static void renderResizeHighlight(GuiGraphics graphics, int x, int y, int w, int h, int color, ResizeDirection hoverDir) {
        int c = Theme.alpha(color, 0xFF);
        switch (hoverDir) {
            case NORTH -> graphics.fill(x, y - 1, x + w, y + 2, c);
            case SOUTH -> graphics.fill(x, y + h - 2, x + w, y + h + 1, c);
            case WEST -> graphics.fill(x - 1, y, x + 2, y + h, c);
            case EAST -> graphics.fill(x + w - 2, y, x + w + 1, y + h, c);
            case NORTH_WEST -> {
                graphics.fill(x - 1, y - 1, x + 16, y + 2, c);
                graphics.fill(x - 1, y - 1, x + 2, y + 16, c);
            }
            case NORTH_EAST -> {
                graphics.fill(x + w - 16, y - 1, x + w + 1, y + 2, c);
                graphics.fill(x + w - 2, y - 1, x + w + 1, y + 16, c);
            }
            case SOUTH_WEST -> {
                graphics.fill(x - 1, y + h - 2, x + 16, y + h + 1, c);
                graphics.fill(x - 1, y + h - 16, x + 2, y + h + 1, c);
            }
            case SOUTH_EAST -> {
                graphics.fill(x + w - 16, y + h - 2, x + w + 1, y + h + 1, c);
                graphics.fill(x + w - 2, y + h - 16, x + w + 1, y + h + 1, c);
            }
            default -> {}
        }
    }

    static boolean isMouseOver(double mx, double my, int x, int y, int w, int h) { return mx >= x && mx <= x + w && my >= y && my <= y + h; }

    public static ResizeDirection getResizeDirection(CoreModelBox box, double mouseX, double mouseY) {
        if (box == null) return ResizeDirection.NONE;
        double x = box.posX;
        double y = box.posY;
        double w = box.width;
        double h = box.height;
        if (mouseX < x - RESIZE_MARGIN || mouseX > x + w + RESIZE_MARGIN || mouseY < y - RESIZE_MARGIN || mouseY > y + h + RESIZE_MARGIN) { return ResizeDirection.NONE; }
        // Header buttons take precedence over top-right resizing
        if (mouseY >= y && mouseY <= y + CoreModelBox.HEADER_HEIGHT && mouseX >= x && mouseX <= x + w) {
            double btnY = y + 4;
            double rightEdge = x + w - 5;
            int btnCount = BUTTONS.length;
            double btnsWidth = btnCount * BTN_SIZE + (btnCount - 1) * BTN_SPACING;
            if (mouseX >= rightEdge - btnsWidth && mouseX <= rightEdge && mouseY >= btnY && mouseY <= btnY + BTN_SIZE) { return ResizeDirection.NONE; }
        }
        boolean cornerLeft = mouseX <= x + CORNER_SIZE;
        boolean cornerRight = mouseX >= x + w - CORNER_SIZE;
        boolean cornerTop = mouseY <= y + CORNER_SIZE;
        boolean cornerBottom = mouseY >= y + h - CORNER_SIZE;
        if (cornerTop && cornerLeft) return ResizeDirection.NORTH_WEST;
        if (cornerTop && cornerRight) return ResizeDirection.NORTH_EAST;
        if (cornerBottom && cornerLeft) return ResizeDirection.SOUTH_WEST;
        if (cornerBottom && cornerRight) return ResizeDirection.SOUTH_EAST;
        if (mouseY <= y + RESIZE_MARGIN) return ResizeDirection.NORTH;
        if (mouseY >= y + h - RESIZE_MARGIN) return ResizeDirection.SOUTH;
        if (mouseX <= x + RESIZE_MARGIN) return ResizeDirection.WEST;
        if (mouseX >= x + w - RESIZE_MARGIN) return ResizeDirection.EAST;
        return ResizeDirection.NONE;
    }

    public static BoxAction getClickedAction(CoreModelBox box, double mouseX, double mouseY) {
        if (box == null) return BoxAction.NONE;
        int x = (int) box.posX;
        int y = (int) box.posY;
        if (mouseY >= y && mouseY <= y + (int) CoreModelBox.HEADER_HEIGHT && mouseX >= x && mouseX <= x + (int) box.width) {
            int i = hoveredButton(box, mouseX, mouseY);
            if (i >= 0) return BUTTONS[i];
        }
        if (getResizeDirection(box, mouseX, mouseY) != ResizeDirection.NONE) { return BoxAction.RESIZE; }
        return BoxAction.NONE;
    }

    /** A small button on a box or note: its symbol is color, and hoverCol under the mouse. */
    static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, double mouseX, double mouseY, int color, int hoverCol) {
        boolean hover = isMouseOver(mouseX, mouseY, bx, by, bw, bh);
        if (hover) { Theme.hoverBox(graphics, bx, by, bw, bh); }
        else {
            graphics.fill(bx, by, bx + bw, by + bh, Theme.CARD);
            graphics.renderOutline(bx, by, bw, bh, Theme.CARD_LINE);
        }
        graphics.drawString(font, text, bx + (bw - font.width(text)) / 2, by + (bh - 8) / 2, hover ? hoverCol : color, false);
    }
}
