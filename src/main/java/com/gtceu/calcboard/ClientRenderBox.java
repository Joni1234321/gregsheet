package com.gtceu.calcboard;

import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;

import java.util.*;

import com.gtceu.calcboard.ClientGui.Theme;
import com.gtceu.calcboard.ClientRenderTooltips.Tip;
import static com.gtceu.calcboard.ClientDialog.text;

/**
 * Renders group frames, their headers, action buttons and resize handles on the canvas.
 */
public class ClientRenderBox {

    public enum FrameAction {
        NONE, COLOR, COLLAPSE, DELETE, RESIZE, AUTOFIT, AUTO_RATIO
    }

    public enum ResizeDirection {
        NONE, NORTH, SOUTH, WEST, EAST, NORTH_WEST, NORTH_EAST, SOUTH_WEST, SOUTH_EAST
    }

    private static final int BTN_SIZE = 16;
    private static final int BTN_SPACING = 3;
    private static final double RESIZE_MARGIN = 6.0;
    private static final double CORNER_SIZE = 14.0;

    // Header buttons, right to left.
    private static final FrameAction[] BUTTONS = {FrameAction.DELETE, FrameAction.COLLAPSE, FrameAction.AUTOFIT, FrameAction.COLOR, FrameAction.AUTO_RATIO};

    public static void renderFrames(GuiGraphics graphics, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, String activeEditingFrameId, java.util.Set<String> selectedFrameIds,
                                    double screenLeft, double screenRight, double screenTop, double screenBottom) {
        if (graph == null) return;
        Font font = net.minecraft.client.Minecraft.getInstance().font;
        for (CoreModelBox frame : graph.getFrames()) {
            if (frame == null) continue;
            double fx = frame.posX;
            double fy = frame.posY;
            if (fx + frame.width < screenLeft || fx > screenRight || fy + frame.height < screenTop || fy > screenBottom) { continue; }
            boolean isSelected = selectedFrameIds != null && selectedFrameIds.contains(frame.id);
            renderSingleFrame(graphics, font, graph, frame, canvasMouseX, canvasMouseY, isSelected);
        }
    }

    private static int buttonX(int x, int w, int i) { return x + w - BTN_SIZE - 5 - i * (BTN_SIZE + BTN_SPACING); }

    /** Index of the header button under the mouse, or -1. */
    private static int hoveredButton(CoreModelBox frame, double mx, double my) {
        int x = (int) frame.posX;
        int y = (int) frame.posY;
        int w = (int) frame.width;
        int count = BUTTONS.length;
        for (int i = 0; i < count; i++) { if (isMouseOver(mx, my, buttonX(x, w, i), y + 4, BTN_SIZE, BTN_SIZE)) return i; }
        return -1;
    }

    /** Draws the header buttons right to left. */
    private static void drawHeaderButtons(GuiGraphics graphics, Font font, CoreModelBox frame, int x, int y, int w, int color, double mouseX, double mouseY) {
        FrameAction[] buttons = BUTTONS;
        int by = y + 4;
        for (int i = 0; i < buttons.length; i++) {
            int bx = buttonX(x, w, i);
            if (buttons[i] == FrameAction.COLOR) {
                drawColorCycleButton(graphics, bx, by, BTN_SIZE, BTN_SIZE, isMouseOver(mouseX, mouseY, bx, by, BTN_SIZE, BTN_SIZE), color);
                continue;
            }
            String icon = switch (buttons[i]) {
                case DELETE -> "✕";
                case COLLAPSE -> "▦";
                case AUTOFIT -> "⛶";
                default -> "⚖";
            };
            drawBtn(graphics, font, icon, bx, by, BTN_SIZE, BTN_SIZE, mouseX, mouseY, Theme.MUTED,
                    buttons[i] == FrameAction.DELETE ? Theme.PROBLEM : Theme.TEXT);
            if (icon.equals("▦") && !ClientRender.ExportScope.isActive() && ClientTutorial.INSTANCE.isFrameCollapseButtonGlowing(frame.id)) {
                graphics.renderOutline(bx, by, BTN_SIZE, BTN_SIZE, ClientTutorial.getGlowBorderColor(Theme.SELECTED));
            }
        }
    }

    private static String clip(Font font, String text, int maxW) {
        if (maxW > 0 && font.width(text) > maxW) { return font.plainSubstrByWidth(text, Math.max(0, maxW - font.width("..."))) + "..."; }
        return text;
    }

    private static void renderSingleFrame(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double mouseX, double mouseY, boolean isSelected) {
        int x = (int) frame.posX;
        int y = (int) frame.posY;
        int w = (int) frame.width;
        int h = (int) frame.height;
        int color = frame.color;

        // A faint tint of the box colour, a thin edge, and a slightly stronger header strip.
        graphics.fill(x, y, x + w, y + h, Theme.alpha(color, isSelected ? 0x1E : 0x10));
        int borderCol = isSelected ? Theme.SELECTED : Theme.alpha(color, 0x77);
        graphics.renderOutline(x, y, w, h, borderCol);
        if (isSelected) { graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, Theme.alpha(Theme.SELECTED, 0x88)); }
        graphics.fill(x + 1, y + 1, x + w - 1, y + (int) CoreModelBox.HEADER_HEIGHT, Theme.alpha(color, 0x26));

        String title = frame.title;
        if (title == null || title.isBlank()) {
            title = Component.translatable("gui.gtcalcboard.default_frame_name").getString();
        }
        String displayTitle = (frame.isCompoundFrame ? "▦ " : "") + title;

        int btnCount = BUTTONS.length;
        int rightButtonsBoundary = x + w - (BTN_SIZE * btnCount + BTN_SPACING * (btnCount - 1) + 8);

        graphics.drawString(font, clip(font, displayTitle, rightButtonsBoundary - (x + 6) - 4), x + 6, y + 5, Theme.TEXT, false);

        drawHeaderButtons(graphics, font, frame, x, y, w, color, mouseX, mouseY);
        renderGripsAndHighlight(graphics, frame, x, y, w, h, color, borderCol, mouseX, mouseY);
    }

    private static void renderGripsAndHighlight(GuiGraphics graphics, CoreModelBox frame, int x, int y, int w, int h, int color, int borderCol, double mouseX, double mouseY) {
        drawCornerGrip(graphics, x, y, borderCol, false, false);
        drawCornerGrip(graphics, x + w, y, borderCol, true, false);
        drawCornerGrip(graphics, x, y + h, borderCol, false, true);
        if (!ClientRender.ExportScope.isActive()) drawResizeGrip(graphics, x + w - 12, y + h - 12, borderCol);

        ResizeDirection hoverDir = getResizeDirection(frame, mouseX, mouseY);
        if (hoverDir != ResizeDirection.NONE) { renderResizeHighlight(graphics, x, y, w, h, color, hoverDir); }
    }

    public static void renderFrameTooltips(GuiGraphics graphics, Font font, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        if (graph == null) return;
        for (CoreModelBox frame : graph.getFrames()) {
            if (renderSingleFrameTooltip(graphics, font, graph, frame, canvasMouseX, canvasMouseY, mouseX, mouseY)) { return; }
        }
    }

    private static boolean renderSingleFrameTooltip(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        int x = (int) frame.posX;
        int y = (int) frame.posY;
        if (canvasMouseY < y || canvasMouseY > y + (int) CoreModelBox.HEADER_HEIGHT || canvasMouseX < x || canvasMouseX > x + (int) frame.width) {
            return false;
        }
        return renderButtonTooltip(graphics, font, frame, canvasMouseX, canvasMouseY, mouseX, mouseY);
    }

    private static boolean renderButtonTooltip(GuiGraphics graphics, Font font, CoreModelBox frame, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        int i = hoveredButton(frame, canvasMouseX, canvasMouseY);
        if (i < 0) return false;
        FrameAction[] buttons = BUTTONS;
        Tip tip = new Tip();
        switch (buttons[i]) {
            case DELETE -> tip.line(text("gui.gtcalcboard.frame.tooltip_delete"));
            case COLLAPSE -> tip.line(text("gui.gtcalcboard.frame.tooltip_collapse"));
            case AUTOFIT -> tip.line(text("gui.gtcalcboard.frame.tooltip_autofit"));
            case COLOR -> tip.line(text("gui.gtcalcboard.frame.tooltip_color"));
            case AUTO_RATIO -> {
                String key = "gui.gtcalcboard.frame.tooltip_group_auto_ratio_";
                tip.line(text(key + 1)).line(text(key + 2)).line(text(key + 3));
            }
            default -> { return false; }
        }
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tip, mouseX, mouseY);
        return true;
    }

    static void drawColorCycleButton(GuiGraphics graphics, int bx, int by, int bw, int bh, boolean hover, int color) {
        graphics.fill(bx, by, bx + bw, by + bh, Theme.CARD);
        graphics.fill(bx + 2, by + 2, bx + bw - 2, by + bh - 2, color);
        graphics.renderOutline(bx, by, bw, bh, hover ? Theme.TEXT : Theme.CARD_LINE);
    }

    private static void drawResizeGrip(GuiGraphics graphics, int gx, int gy, int col) {
        graphics.fill(gx + 8, gy + 8, gx + 10, gy + 10, col);
        graphics.fill(gx + 4, gy + 8, gx + 6, gy + 10, col);
        graphics.fill(gx + 8, gy + 4, gx + 10, gy + 6, col);
    }

    private static void drawCornerGrip(GuiGraphics graphics, int cx, int cy, int col, boolean right, boolean bottom) {
        int sx = right ? cx - 8 : cx + 2;
        int sy = bottom ? cy - 8 : cy + 2;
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

    public static ResizeDirection getResizeDirection(CoreModelBox frame, double mouseX, double mouseY) {
        if (frame == null) return ResizeDirection.NONE;

        double x = frame.posX;
        double y = frame.posY;
        double w = frame.width;
        double h = frame.height;

        if (mouseX < x - RESIZE_MARGIN || mouseX > x + w + RESIZE_MARGIN || mouseY < y - RESIZE_MARGIN || mouseY > y + h + RESIZE_MARGIN) {
            return ResizeDirection.NONE;
        }

        // Header buttons take precedence over top-right resizing
        if (mouseY >= y && mouseY <= y + CoreModelBox.HEADER_HEIGHT && mouseX >= x && mouseX <= x + w) {
            double btnY = y + 4;
            double rightEdge = x + w - 5;
            int btnCount = BUTTONS.length;
            double btnsWidth = btnCount * BTN_SIZE + (btnCount - 1) * BTN_SPACING;
            if (mouseX >= rightEdge - btnsWidth && mouseX <= rightEdge && mouseY >= btnY && mouseY <= btnY + BTN_SIZE) {
                return ResizeDirection.NONE;
            }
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

    public static FrameAction getClickedAction(CoreModelBox frame, double mouseX, double mouseY) {
        if (frame == null) return FrameAction.NONE;

        int x = (int) frame.posX;
        int y = (int) frame.posY;
        if (mouseY >= y && mouseY <= y + (int) CoreModelBox.HEADER_HEIGHT && mouseX >= x && mouseX <= x + (int) frame.width) {
            int i = hoveredButton(frame, mouseX, mouseY);
            if (i >= 0) return BUTTONS[i];
        }

        if (getResizeDirection(frame, mouseX, mouseY) != ResizeDirection.NONE) { return FrameAction.RESIZE; }
        return FrameAction.NONE;
    }

    /** A small button on a box or note: its symbol is color, and hoverCol under the mouse. */
    static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, double mouseX, double mouseY, int color, int hoverCol) {
        boolean hover = isMouseOver(mouseX, mouseY, bx, by, bw, bh);
        if (hover) { Theme.hoverBox(graphics, bx, by, bw, bh); } else {
            graphics.fill(bx, by, bx + bw, by + bh, Theme.CARD);
            graphics.renderOutline(bx, by, bw, bh, Theme.CARD_LINE);
        }
        graphics.drawString(font, text, bx + (bw - font.width(text)) / 2, by + (bh - 8) / 2, hover ? hoverCol : color, false);
    }
}
