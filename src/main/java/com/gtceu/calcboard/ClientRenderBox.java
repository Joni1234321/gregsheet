package com.gtceu.calcboard;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.*;

import com.gtceu.calcboard.CoreModelTypes.PoolView;
import static com.gtceu.calcboard.ClientRenderBox.drawBtn;
import static com.gtceu.calcboard.ClientRenderBox.isMouseOver;

/**
 * Renders group frames, their headers, action buttons and resize handles on the canvas.
 */
public class ClientRenderBox {

    public enum FrameAction {
        NONE, COLOR, COLLAPSE, DELETE, RESIZE, CONFIG, AUTOFIT, AUTO_RATIO, EXPAND, ADD_RECIPE, FLIP
    }

    public enum ResizeDirection {
        NONE, NORTH, SOUTH, WEST, EAST, NORTH_WEST, NORTH_EAST, SOUTH_WEST, SOUTH_EAST
    }

    private static final int BTN_SIZE = 16;
    private static final int BTN_SPACING = 3;
    private static final double RESIZE_MARGIN = 6.0;
    private static final double CORNER_SIZE = 14.0;

    // Header buttons, right to left, for each kind of frame.
    private static final FrameAction[] PLAIN_BUTTONS = {FrameAction.DELETE, FrameAction.COLLAPSE, FrameAction.AUTOFIT, FrameAction.COLOR, FrameAction.AUTO_RATIO};
    private static final FrameAction[] SHARED_BUTTONS = {FrameAction.DELETE, FrameAction.COLLAPSE, FrameAction.AUTOFIT, FrameAction.FLIP, FrameAction.COLOR, FrameAction.CONFIG, FrameAction.AUTO_RATIO};
    private static final FrameAction[] PANEL_BUTTONS = {FrameAction.DELETE, FrameAction.COLLAPSE, FrameAction.EXPAND, FrameAction.FLIP, FrameAction.COLOR, FrameAction.CONFIG, FrameAction.AUTO_RATIO};
    private static final FrameAction[] FOLDED_BUTTONS = {FrameAction.DELETE, FrameAction.COLLAPSE, FrameAction.FLIP, FrameAction.AUTO_RATIO, FrameAction.CONFIG};

    public record FoldedPortHit(
            CoreModelBox frame,
            boolean isInput,
            int portIndex,
            CoreSolverTopology.AggregatedFoldedPort port
    ) {}

    public static void renderFrames(GuiGraphics graphics, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, String activeEditingFrameId, java.util.Set<String> selectedFrameIds,
                                    double screenLeft, double screenRight, double screenTop, double screenBottom) {
        if (graph == null) return;
        Font font = net.minecraft.client.Minecraft.getInstance().font;
        for (CoreModelBox frame : graph.getFrames()) {
            if (frame == null) continue;
            double fx = frame.posX;
            double fy = frame.posY;
            if (fx + frame.width < screenLeft || fx > screenRight || fy + frame.height < screenTop || fy > screenBottom) {
                continue;
            }
            boolean isSelected = selectedFrameIds != null && selectedFrameIds.contains(frame.id);
            renderSingleFrame(graphics, font, graph, frame, canvasMouseX, canvasMouseY, isSelected);
        }
    }

    private static FrameAction[] headerButtons(CoreModelBox frame) {
        if (!frame.isSharedMachineFrame) return PLAIN_BUTTONS;
        return switch (frame.poolViewMode) {
            case FOLDED_CARD -> FOLDED_BUTTONS;
            case EMBEDDED_PANEL -> PANEL_BUTTONS;
            default -> SHARED_BUTTONS;
        };
    }

    private static int buttonX(int x, int w, int i) {
        return x + w - BTN_SIZE - 5 - i * (BTN_SIZE + BTN_SPACING);
    }

    /** Index of the header button under the mouse, or -1. */
    private static int hoveredButton(CoreModelBox frame, double mx, double my) {
        int x = (int) frame.posX;
        int y = (int) frame.posY;
        int w = (int) frame.width;
        int count = headerButtons(frame).length;
        for (int i = 0; i < count; i++) {
            if (isMouseOver(mx, my, buttonX(x, w, i), y + 4, BTN_SIZE, BTN_SIZE)) return i;
        }
        return -1;
    }

    /** Draws the header buttons right to left; warn colours the config button red. */
    static void drawHeaderButtons(GuiGraphics graphics, Font font, CoreModelBox frame, int x, int y, int w, int color, boolean warn, double mouseX, double mouseY) {
        FrameAction[] buttons = headerButtons(frame);
        int by = y + 4;
        for (int i = 0; i < buttons.length; i++) {
            int bx = buttonX(x, w, i);
            boolean hover = isMouseOver(mouseX, mouseY, bx, by, BTN_SIZE, BTN_SIZE);
            switch (buttons[i]) {
                case DELETE -> drawIconButton(graphics, font, "✕", bx, by, hover, 0xFFFF5555, 0x55FF0000, false);
                case COLLAPSE -> {
                    if (buttons == FOLDED_BUTTONS) {
                        drawIconButton(graphics, font, "⤢", bx, by, hover, 0xFF38BDF8, 0x550284C7, false);
                    } else if (buttons == PANEL_BUTTONS) {
                        drawIconButton(graphics, font, "⤡", bx, by, hover, 0xFF38BDF8, 0x550284C7, false);
                    } else {
                        boolean glowing = !ClientRender.ExportScope.isActive() && ClientTutorial.INSTANCE.isFrameCollapseButtonGlowing(frame.id);
                        drawIconButton(graphics, font, "▦", bx, by, hover, 0xFF60A5FA, 0x553B82F6, glowing);
                    }
                }
                case AUTOFIT -> drawIconButton(graphics, font, "⛶", bx, by, hover, 0xFF34D399, 0x55059669, false);
                case EXPAND -> drawIconButton(graphics, font, "⛶", bx, by, hover, 0xFF4ADE80, 0x5516A34A, false);
                case FLIP -> drawIconButton(graphics, font, frame.isFlipped ? "⬅" : "➔", bx, by, hover, 0xFF38BDF8, 0x550284C7, false);
                case COLOR -> drawColorCycleButton(graphics, bx, by, BTN_SIZE, BTN_SIZE, hover, color);
                case CONFIG -> drawIconButton(graphics, font, "⚙", bx, by, hover, warn ? 0xFFFF5555 : 0xFFFCD34D, warn ? 0x77FF0000 : 0x55F59E0B, false);
                case AUTO_RATIO -> drawIconButton(graphics, font, "⚖", bx, by, hover, 0xFF60A5FA, 0x553B82F6, false);
                default -> {}
            }
        }
    }

    private static String clip(Font font, String text, int maxW) {
        if (maxW > 0 && font.width(text) > maxW) {
            return font.plainSubstrByWidth(text, Math.max(0, maxW - font.width("..."))) + "...";
        }
        return text;
    }

    /** Header of a folded card or panel: machine icon, title and buttons. */
    /** The header of a shared machine box: icon, tier label (if given), title and buttons. */
    static void renderPoolHeader(GuiGraphics graphics, Font font, CoreModelBox frame, ResourceLocation icon, CoreModelTypes.Voltage tier, String displayTitle, int x, int y, int w, int color, boolean isSelected, boolean hasWarning, double mouseX, double mouseY) {
        int headerCol = hasWarning
                ? (isSelected ? 0xEE4D161A : 0xDD3D1419)
                : ClientGui.Theme.CARD;
        graphics.fill(x, y, x + w, y + (int) CoreModelBox.HEADER_HEIGHT, headerCol);
        graphics.fill(x, y, x + 2, y + (int) CoreModelBox.HEADER_HEIGHT, color | 0xFF000000);

        int iconX = x + 4;
        int iconY = y + 4;
        boolean rendered = false;
        if (icon != null) {
            ItemStack iconStack = ClientRenderCard.getOrCreateMachineIcon(icon);
            if (!iconStack.isEmpty()) {
                rendered = ClientRender.Ingredients.renderItemStack(graphics, iconStack, iconX, iconY);
            }
        }
        if (!rendered) {
            graphics.drawString(font, "↔", iconX + 4, iconY + 4, 0xFFFFFFFF, false);
        }

        int btnCount = headerButtons(frame).length;
        int rightBoundary = x + w - (BTN_SIZE * btnCount + BTN_SPACING * (btnCount - 1) + 6);
        int titleX = iconX + 20;
        if (tier != null) titleX += ClientGui.TierLabel.draw(graphics, tier, titleX, y + 5) + 4;
        graphics.drawString(font, clip(font, displayTitle, rightBoundary - titleX - 2), titleX, y + 6, hasWarning ? 0xFFFFB3B3 : ClientGui.Theme.TEXT, false);
        drawHeaderButtons(graphics, font, frame, x, y, w, color, hasWarning, mouseX, mouseY);
    }

    /** Pool frame background, border, and the corner and resize grips drawn after the content. */
    static int renderPoolBody(GuiGraphics graphics, CoreModelBox frame, int x, int y, int w, int h, boolean isSelected, boolean hasWarning) {
        graphics.fill(x, y, x + w, y + h, hasWarning ? 0xFF2E2426 : ClientGui.Theme.PANEL);
        int borderCol = isSelected ? ClientGui.Theme.SELECTED : (hasWarning ? ClientGui.Theme.PROBLEM : ((frame.color & 0x00FFFFFF) | 0x88000000));
        graphics.renderOutline(x, y, w, h, borderCol);
        if (isSelected) {
            graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, ClientGui.Theme.alpha(ClientGui.Theme.SELECTED, 0x88));
        }
        return borderCol;
    }

    private static void renderSingleFrame(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double mouseX, double mouseY, boolean isSelected) {
        if (frame.isSharedMachineFrame) {
            if (frame.poolViewMode == PoolView.FOLDED_CARD) {
                renderFoldedMachineCard(graphics, font, graph, frame, mouseX, mouseY, isSelected);
                return;
            } else if (frame.poolViewMode == PoolView.EMBEDDED_PANEL) {
                ClientRenderBox.Panel.renderPanel(graphics, font, graph, frame, mouseX, mouseY, isSelected);
                return;
            }
        }

        int x = (int) frame.posX;
        int y = (int) frame.posY;
        int w = (int) frame.width;
        int h = (int) frame.height;
        int color = frame.color;
        int rgb = color & 0x00FFFFFF;

        // A faint tint of the box colour, a thin edge, and a slightly stronger header strip.
        graphics.fill(x, y, x + w, y + h, rgb | (isSelected ? 0x1E000000 : 0x10000000));
        int borderCol = isSelected ? ClientGui.Theme.SELECTED : rgb | 0x77000000;
        graphics.renderOutline(x, y, w, h, borderCol);
        if (isSelected) {
            graphics.renderOutline(x - 1, y - 1, w + 2, h + 2, ClientGui.Theme.alpha(ClientGui.Theme.SELECTED, 0x88));
        }
        graphics.fill(x + 1, y + 1, x + w - 1, y + (int) CoreModelBox.HEADER_HEIGHT, rgb | 0x26000000);

        String title = frame.title;
        if (title == null || title.isBlank()) {
            title = Component.translatable(frame.isSharedMachineFrame ? "gui.gtcalcboard.default_shared_frame_name" : "gui.gtcalcboard.default_frame_name").getString();
        }
        String displayTitle = (frame.isSharedMachineFrame ? "↔ " : (frame.isCompoundFrame ? "▦ " : "")) + title;

        int btnCount = headerButtons(frame).length;
        int rightButtonsBoundary = x + w - (BTN_SIZE * btnCount + BTN_SPACING * (btnCount - 1) + 8);

        if (frame.isSharedMachineFrame) {
            // Load badge after the title; the title is shortened so the badge always fits.
            String dutyText = String.format(Locale.ROOT, "%.1f%% (%dx)", frame.computeTotalMachineDuty(graph) * 100.0, frame.computeRequiredMachines(graph));
            boolean isCompatible = frame.isMachineCompatible(graph);
            int badgeW = font.width(dutyText) + 8;
            int badgeY = y + 6;
            int totalBadgeW = badgeW + (isCompatible ? 0 : 14);

            int badgeStartX = x + 6 + font.width(displayTitle) + 6;
            int maxTitleW = font.width(displayTitle);
            if (badgeStartX + totalBadgeW > rightButtonsBoundary) {
                badgeStartX = Math.max(x + 6, rightButtonsBoundary - totalBadgeW - 3);
                maxTitleW = Math.max(0, badgeStartX - (x + 6) - 4);
            }
            if (maxTitleW > 0) {
                graphics.drawString(font, clip(font, displayTitle, maxTitleW), x + 6, y + 5, ClientGui.Theme.TEXT, false);
            }

            if (badgeStartX + badgeW <= x + w - 4) {
                graphics.fill(badgeStartX, badgeY, badgeStartX + badgeW, badgeY + 12, 0xCC064E3B);
                graphics.renderOutline(badgeStartX, badgeY, badgeW, 12, 0xFF10B981);
                graphics.drawString(font, dutyText, badgeStartX + 4, badgeY + 2, 0xFF6EE7B7, false);
                int warnX = badgeStartX + badgeW + 4;
                if (!isCompatible && warnX + 12 <= rightButtonsBoundary + 4) {
                    graphics.drawString(font, "\u26A0", warnX, badgeY + 1, 0xFFEF4444, false);
                }
            }
        } else {
            graphics.drawString(font, clip(font, displayTitle, rightButtonsBoundary - (x + 6) - 4), x + 6, y + 5, ClientGui.Theme.TEXT, false);
        }

        drawHeaderButtons(graphics, font, frame, x, y, w, color, false, mouseX, mouseY);
        renderGripsAndHighlight(graphics, frame, x, y, w, h, color, borderCol, mouseX, mouseY);
    }

    static void renderGripsAndHighlight(GuiGraphics graphics, CoreModelBox frame, int x, int y, int w, int h, int color, int borderCol, double mouseX, double mouseY) {
        drawCornerGrip(graphics, x, y, borderCol, false, false);
        drawCornerGrip(graphics, x + w, y, borderCol, true, false);
        drawCornerGrip(graphics, x, y + h, borderCol, false, true);
        if (!ClientRender.ExportScope.isActive()) drawResizeGrip(graphics, x + w - 12, y + h - 12, borderCol);

        ResizeDirection hoverDir = getResizeDirection(frame, mouseX, mouseY);
        if (hoverDir != ResizeDirection.NONE) {
            renderResizeHighlight(graphics, x, y, w, h, color, hoverDir);
        }
    }

    public static void renderFrameTooltips(GuiGraphics graphics, Font font, CoreModelGraph graph, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        if (graph == null) return;
        for (CoreModelBox frame : graph.getFrames()) {
            if (renderSingleFrameTooltip(graphics, font, graph, frame, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                return;
            }
        }
    }

    private static boolean renderSingleFrameTooltip(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        if (frame.isSharedMachineFrame) {
            if (frame.poolViewMode == PoolView.FOLDED_CARD) {
                return renderFoldedFrameTooltip(graphics, font, graph, frame, canvasMouseX, canvasMouseY, mouseX, mouseY);
            } else if (frame.poolViewMode == PoolView.EMBEDDED_PANEL) {
                return renderEmbeddedFrameTooltip(graphics, font, graph, frame, canvasMouseX, canvasMouseY, mouseX, mouseY);
            }
        }

        int x = (int) frame.posX;
        int y = (int) frame.posY;
        if (canvasMouseY < y || canvasMouseY > y + (int) CoreModelBox.HEADER_HEIGHT || canvasMouseX < x || canvasMouseX > x + (int) frame.width) {
            return false;
        }
        if (renderButtonTooltip(graphics, font, graph, frame, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
            return true;
        }
        if (frame.isSharedMachineFrame) {
            renderSharedMachineBreakdownTooltip(graphics, font, graph, frame, mouseX, mouseY);
            return true;
        }
        return false;
    }

    private static boolean renderButtonTooltip(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        int i = hoveredButton(frame, canvasMouseX, canvasMouseY);
        if (i < 0) return false;
        FrameAction[] buttons = headerButtons(frame);
        Component tip;
        switch (buttons[i]) {
            case DELETE -> tip = Component.literal("§c✕ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_delete"));
            case COLLAPSE -> {
                if (buttons == FOLDED_BUTTONS) {
                    tip = Component.literal("§b⤢ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_unfold"));
                } else if (!frame.isSharedMachineFrame) {
                    tip = Component.literal("§b▦ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_collapse"));
                } else if (frame.poolViewMode == PoolView.EXPANDED_FRAME) {
                    tip = Component.literal("§b▦ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_panelize"));
                } else {
                    tip = Component.literal("§b⤡ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_fold"));
                }
            }
            case AUTOFIT -> tip = Component.literal("§a⛶ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_autofit"));
            case EXPAND -> tip = Component.literal("§a⛶ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_expand_panel"));
            case FLIP -> tip = Component.literal(frame.isFlipped ? "§b⬅ " : "§b➔ ").append(Component.translatable(
                    frame.isFlipped ? "gui.gtcalcboard.flip_direction.right_to_left" : "gui.gtcalcboard.flip_direction.left_to_right"));
            case COLOR -> tip = Component.literal("§e✦ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_color"));
            case CONFIG -> {
                List<Component> lines = new ArrayList<>();
                if (frame.hasOperationalWarnings(graph)) {
                    addWarningLines(lines, frame.getOperationalWarnings(graph));
                }
                lines.add(Component.literal("§e⚙ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_config")));
                ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY);
                return true;
            }
            case AUTO_RATIO -> {
                List<Component> lines = frame.isSharedMachineFrame
                        ? List.of(
                                Component.literal("§b⚖ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_auto_ratio_1", String.format(Locale.ROOT, "%.1f", frame.targetPoolCapacity))),
                                Component.literal("   ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_auto_ratio_2")),
                                Component.literal("   ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_auto_ratio_3")))
                        : List.of(
                                Component.literal("§b⚖ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_group_auto_ratio_1")),
                                Component.literal("   ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_group_auto_ratio_2")),
                                Component.literal("   ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_group_auto_ratio_3")));
                ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY);
                return true;
            }
            default -> {
                return false;
            }
        }
        ClientRenderTooltips.Board.renderTooltip(graphics, font, tip, mouseX, mouseY);
        return true;
    }

    private static boolean renderEmbeddedFrameTooltip(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        int x = (int) frame.posX;
        int y = (int) frame.posY;
        int w = (int) frame.width;
        int h = (int) frame.height;
        if (canvasMouseX < x || canvasMouseX > x + w || canvasMouseY < y || canvasMouseY > y + h) {
            return false;
        }

        int headerH = (int) CoreModelBox.HEADER_HEIGHT;
        if (canvasMouseY <= y + headerH) {
            if (!renderButtonTooltip(graphics, font, graph, frame, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
                renderSharedMachineBreakdownTooltip(graphics, font, graph, frame, mouseX, mouseY);
            }
            return true;
        }

        if (ClientRenderBox.Panel.isMouseOverSyncButton(frame, graph, font, canvasMouseX, canvasMouseY)) {
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, List.of(
                    Component.literal("§b⚡ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_sync_demand_title")),
                    Component.literal("§7").append(Component.translatable("gui.gtcalcboard.frame.tooltip_sync_demand_desc"))), mouseX, mouseY);
            return true;
        }

        var hoveredBadge = ClientRenderBox.Panel.findHoveredSummaryBadge(frame, graph, font, canvasMouseX, canvasMouseY);
        if (hoveredBadge != null && hoveredBadge.tooltipLines() != null && !hoveredBadge.tooltipLines().isEmpty()) {
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, hoveredBadge.tooltipLines(), mouseX, mouseY);
            return true;
        }

        if (canvasMouseY <= y + headerH + 20) {
            renderSharedMachineBreakdownTooltip(graphics, font, graph, frame, mouseX, mouseY);
            return true;
        }

        var portHit = ClientRenderBox.Panel.findHoveredEmbeddedPort(graph, canvasMouseX, canvasMouseY);
        if (portHit != null) {
            CoreModelRecipe.Stack is = portHit.stack();
            double rate = portHit.isInput()
                    ? portHit.subNode().getInputSlotRate(portHit.portIndex(), true)
                    : portHit.subNode().getOutputSlotRate(portHit.portIndex(), true);
            String text = (portHit.isInput() ? "§7[In] " : "§a[Out] ") + is.getDisplayName() + " (" + ClientGuiFormat.formatRate(rate, is) + ")";
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal(text), mouseX, mouseY);
            return true;
        }

        for (CoreModelNode sub : frame.getEnclosedNodes(graph)) {
            if (sub == null || sub.isJunction() || sub.role.isOperational(graph)) continue;
            if (canvasMouseX < sub.posX || canvasMouseX > sub.posX + sub.getCardWidth()) continue;
            if (canvasMouseY < sub.posY || canvasMouseY > sub.posY + sub.getCardHeight()) continue;

            List<Component> subLines = new ArrayList<>();
            subLines.add(Component.literal("§c⚠ ").append(Component.translatable("gui.gtcalcboard.node_warning.inactive")));
            for (Component warn : sub.getOperationalWarnings(graph)) {
                subLines.add(Component.literal("§c❌ ").append(warn));
            }
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, subLines, mouseX, mouseY);
            return true;
        }

        int addBtnY = y + h - 28;
        if (canvasMouseY >= addBtnY && canvasMouseY <= addBtnY + 22 && canvasMouseX >= x + 6 && canvasMouseX <= x + w - 6) {
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal("§a+ ").append(Component.translatable("gui.gtcalcboard.frame.tooltip_add_recipe")), mouseX, mouseY);
            return true;
        }
        return false;
    }

    private static void addWarningLines(List<Component> lines, List<Component> warnings) {
        lines.add(Component.literal("§c⚠ ").append(Component.translatable("gui.gtcalcboard.node_warning.inactive")));
        for (Component w : warnings) {
            lines.add(Component.literal("§c❌ ").append(w));
        }
        lines.add(Component.literal("§e⚡ ").append(Component.translatable("gui.gtcalcboard.tooltip.multiblock_energy_hatch_hint")));
    }

    private static void renderSharedMachineBreakdownTooltip(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("§b↔ " + frame.title + " §7(").append(Component.translatable("gui.gtcalcboard.frame.shared_machine_tag")).append(Component.literal("§7)")));

        List<Component> warnings = frame.getOperationalWarnings(graph);
        if (!warnings.isEmpty()) {
            addWarningLines(lines, warnings);
        }

        lines.add(Component.translatable("gui.gtcalcboard.frame.total_duty_tooltip",
                String.format(Locale.ROOT, "%.1f%%", frame.computeTotalMachineDuty(graph) * 100.0),
                String.valueOf(frame.computeRequiredMachines(graph))));

        List<CoreModelNode> enclosed = frame.getEnclosedNodes(graph);
        if (!enclosed.isEmpty()) {
            lines.add(Component.translatable("gui.gtcalcboard.frame.breakdown_header"));
            for (CoreModelNode n : enclosed) {
                if (n == null || n.isJunction()) continue;
                String nodeName = n.name != null && !n.name.isBlank() ? n.name : n.getMachineDisplayName();
                String tierTag = n.getTargetTier() != null ? " §8[" + n.getTargetTier().name() + "]" : "";
                lines.add(Component.literal("  §7• §f" + nodeName + tierTag + ": §e" + String.format(Locale.ROOT, "%.1f%%", n.getMachineCount() * 100.0)));
            }
        }

        if (!frame.isMachineCompatible(graph)) {
            lines.add(Component.literal("§c\u26A0 ").append(Component.translatable("gui.gtcalcboard.frame.incompatible_warning")));
        }
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY);
    }

    private static void drawIconButton(GuiGraphics graphics, Font font, String icon, int bx, int by, boolean hover, int textCol, int hoverBg, boolean isGlowing) {
        int bg = isGlowing ? ClientTutorial.getGlowBgColor(0x33000000) : (hover ? hoverBg : 0x33000000);
        int border = isGlowing ? ClientTutorial.getGlowBorderColor(0x55FFFFFF) : (hover ? 0xFFFFFFFF : 0x55FFFFFF);
        graphics.fill(bx, by, bx + BTN_SIZE, by + BTN_SIZE, bg);
        graphics.renderOutline(bx, by, BTN_SIZE, BTN_SIZE, border);
        graphics.drawString(font, icon, bx + (BTN_SIZE - font.width(icon)) / 2, by + (BTN_SIZE - 8) / 2, textCol, false);
    }

    static void drawColorCycleButton(GuiGraphics graphics, int bx, int by, int bw, int bh, boolean hover, int color) {
        graphics.fill(bx, by, bx + bw, by + bh, 0x44000000);
        graphics.fill(bx + 2, by + 2, bx + bw - 2, by + bh - 2, color);
        graphics.renderOutline(bx, by, bw, bh, hover ? 0xFFFFFFFF : 0x88FFFFFF);
    }

    private static void drawResizeGrip(GuiGraphics graphics, int gx, int gy, int col) {
        graphics.fill(gx + 8, gy + 8, gx + 10, gy + 10, col);
        graphics.fill(gx + 4, gy + 8, gx + 6, gy + 10, col);
        graphics.fill(gx + 8, gy + 4, gx + 10, gy + 6, col);
    }

    private static void drawCornerGrip(GuiGraphics graphics, int cx, int cy, int col, boolean right, boolean bottom) {
        int sx = right ? cx - 8 : cx + 2;
        int sy = bottom ? cy - 8 : cy + 2;
        graphics.fill(sx, sy, sx + 6, sy + 6, (col & 0x00FFFFFF) | 0x44000000);
    }

    private static void renderResizeHighlight(GuiGraphics graphics, int x, int y, int w, int h, int color, ResizeDirection hoverDir) {
        int c = (color & 0x00FFFFFF) | 0xFF000000;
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

    static boolean isMouseOver(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    public static ResizeDirection getResizeDirection(CoreModelBox frame, double mouseX, double mouseY) {
        if (frame == null || frame.isFolded()) return ResizeDirection.NONE;

        double x = frame.posX;
        double y = frame.posY;
        double w = frame.width;
        double h = frame.height;

        if (mouseX < x - RESIZE_MARGIN || mouseX > x + w + RESIZE_MARGIN ||
            mouseY < y - RESIZE_MARGIN || mouseY > y + h + RESIZE_MARGIN) {
            return ResizeDirection.NONE;
        }

        // Header buttons take precedence over top-right resizing
        if (mouseY >= y && mouseY <= y + CoreModelBox.HEADER_HEIGHT && mouseX >= x && mouseX <= x + w) {
            double btnY = y + 4;
            double rightEdge = x + w - 5;
            int btnCount = headerButtons(frame).length;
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
            if (i >= 0) return headerButtons(frame)[i];
            // Folded cards and panels have no resize edge under their header.
            if (frame.isSharedMachineFrame && frame.poolViewMode != PoolView.EXPANDED_FRAME) return FrameAction.NONE;
        }

        if (getResizeDirection(frame, mouseX, mouseY) != ResizeDirection.NONE) {
            return FrameAction.RESIZE;
        }
        return FrameAction.NONE;
    }

    private static void renderFoldedMachineCard(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double mouseX, double mouseY, boolean isSelected) {
        int targetW = (int) Math.max(frame.width, CoreModelBox.MIN_SHARED_FRAME_WIDTH);
        if (!ClientRender.ExportScope.isActive() && frame.width < targetW) {
            frame.setWidth(targetW);
        }
        int x = (int) frame.posX;
        int y = (int) frame.posY;
        int w = (int) frame.width;
        int color = frame.color;

        CoreSolverTopology.FoldedPortSummary summary = CoreSolverTopology.aggregateFoldedPorts(graph, frame);
        int portRows = summary.maxPortCount();
        int h = 64 + Math.max(portRows, 1) * 18 + 6;
        if (!ClientRender.ExportScope.isActive() && Math.abs(frame.height - h) > 0.5) {
            frame.setHeight(h);
        }

        boolean hasWarning = frame.hasOperationalWarnings(graph);
        renderPoolBody(graphics, frame, x, y, w, h, isSelected, hasWarning);

        List<CoreModelNode> enclosedNodes = frame.getEnclosedNodes(graph);
        String machineName = frame.getSharedMachineName(enclosedNodes);
        if (machineName == null || machineName.isEmpty()) machineName = frame.title;
        String displayTitle = (hasWarning ? "⚠ " : "") + machineName + " " + Component.translatable("gui.gtcalcboard.frame.shared_pool_suffix").getString();
        renderPoolHeader(graphics, font, frame, frame.getSharedMachineIcon(enclosedNodes), null, displayTitle, x, y, w, color, isSelected, hasWarning, mouseX, mouseY);

        renderFoldedCountRow(graphics, font, graph, enclosedNodes, frame, x, y, w, mouseX, mouseY);
        renderFoldedHardwareRow(graphics, font, graph, enclosedNodes, frame, x, y, w, hasWarning);
        boolean flipped = frame.isFlipped;
        for (int r = 0; r < portRows; r++) {
            int rowY = y + 64 + r * 18;
            if (r < summary.inputs().size()) {
                renderFoldedPort(graphics, font, summary.inputs().get(r), true, x, w, rowY, flipped, mouseX, mouseY);
            }
            if (r < summary.outputs().size()) {
                renderFoldedPort(graphics, font, summary.outputs().get(r), false, x, w, rowY, flipped, mouseX, mouseY);
            }
        }
    }

    private static void renderFoldedCountRow(GuiGraphics graphics, Font font, CoreModelGraph graph, List<CoreModelNode> enclosedNodes, CoreModelBox frame, int x, int y, int w, double mouseX, double mouseY) {
        int ctrlY = y + 26;
        graphics.drawString(font, "Count:", x + 6, ctrlY + 3, 0xFFAAAAAA, false);

        String countText = String.format(Locale.ROOT, "%.2f", frame.computeTotalMachineDuty(enclosedNodes, graph));
        int countMinusX = x + 38;
        drawBtn(graphics, font, "-", countMinusX, ctrlY, 14, 14, mouseX, mouseY, 0xFFFFFFFF);

        int countBoxX = countMinusX + 16;
        int countBoxW = Math.max(32, font.width(countText) + 8);
        graphics.fill(countBoxX, ctrlY, countBoxX + countBoxW, ctrlY + 14, 0xFF1E293B);
        graphics.renderOutline(countBoxX, ctrlY, countBoxW, 14, 0xFF475569);
        graphics.drawString(font, countText, countBoxX + (countBoxW - font.width(countText)) / 2, ctrlY + 3, 0xFFFFFFAA, false);

        int countPlusX = countBoxX + countBoxW + 2;
        drawBtn(graphics, font, "+", countPlusX, ctrlY, 14, 14, mouseX, mouseY, 0xFFFFFFFF);
        drawBtn(graphics, font, "/2", countPlusX + 16, ctrlY, 16, 14, mouseX, mouseY, 0xFFFFFFFF);
        drawBtn(graphics, font, "x2", countPlusX + 34, ctrlY, 16, 14, mouseX, mouseY, 0xFFFFFFFF);

        String rBadge = "■ " + Component.translatable("gui.gtcalcboard.frame.recipes_count", enclosedNodes.size()).getString();
        graphics.drawString(font, rBadge, x + w - font.width(rBadge) - 6, ctrlY + 3, 0xFF34D399, false);
    }

    private static void renderFoldedHardwareRow(GuiGraphics graphics, Font font, CoreModelGraph graph, List<CoreModelNode> enclosedNodes, CoreModelBox frame, int x, int y, int w, boolean hasWarning) {
        int hwY = y + 44;
        CoreModelTypes.Voltage tier = frame.getSharedVoltageTier(enclosedNodes);

        int tierW = 0;
        if (hasWarning) {
            graphics.drawString(font, "⚠", x + 6, hwY + 3, 0xFFFF5555, false);
            tierW = font.width("⚠ ");
        }
        tierW += ClientGui.TierLabel.draw(graphics, tier, x + 6 + tierW, hwY + 2);

        String ocStr = "[" + frame.getSharedOverclockMode(enclosedNodes).name() + "]";
        graphics.drawString(font, ocStr, x + 8 + tierW, hwY + 3, 0xFF94A3B8, false);

        String euStr = String.format(Locale.ROOT, "%.1f EU/t (%s)", frame.computeSharedTotalEUt(enclosedNodes, graph), tier.name());
        int euX = x + w - font.width(euStr) - 6;

        int curBadgeX = x + 10 + tierW + font.width(ocStr) + 4;
        for (var b : frame.getSharedBadges(graph)) {
            if (!b.isWarning()) continue;
            int bw = font.width(b.text()) + 8;
            if (curBadgeX + bw > euX - 6) break;
            graphics.fill(curBadgeX, hwY + 1, curBadgeX + bw, hwY + 15, b.bgColor());
            graphics.renderOutline(curBadgeX, hwY + 1, bw, 14, b.outlineColor());
            graphics.drawString(font, b.text(), curBadgeX + 4, hwY + 3, b.outlineColor(), false);
            curBadgeX += bw + 4;
        }

        graphics.drawString(font, euStr, euX, hwY + 3, hasWarning ? 0xFF94A3B8 : 0xFFFCD34D, false);
        graphics.fill(x + 4, y + 62, x + w - 4, y + 63, hasWarning ? 0x55E53935 : 0x33FFFFFF);
    }

    /** Inputs sit on the left and outputs on the right, swapped when the card is flipped. */
    private static void renderFoldedPort(GuiGraphics graphics, Font font, CoreSolverTopology.AggregatedFoldedPort port, boolean isInput, int x, int w, int rowY, boolean flipped, double mouseX, double mouseY) {
        boolean left = isInput != flipped;
        int portX = left ? x + 3 : x + w - 9;
        boolean hover = mouseY >= rowY && mouseY <= rowY + 16
                && (left ? mouseX >= x && mouseX <= x + 32 : mouseX >= x + w - 32 && mouseX <= x + w);
        int pinCol = isInput ? 0xFF38BDF8 : 0xFF4ADE80;

        graphics.fill(portX, rowY + 5, portX + 6, rowY + 11, hover ? (isInput ? 0xFF67E8F9 : 0xFF86EFAC) : pinCol);
        if (hover) {
            graphics.renderOutline(left ? x + 1 : x + w - 31, rowY, 30, 16, pinCol);
        }
        ClientRender.Ingredients.render(graphics, port.ingredient(), left ? x + 12 : x + w - 28, rowY - 1);

        boolean fluid = port.ingredient().isFluid();
        String rateText;
        int textCol;
        if (!isInput) {
            rateText = "+" + ClientGuiFormat.formatRate(port.nominalRate(), fluid);
            textCol = 0xFF4ADE80;
        } else if (port.hasDeficit()) {
            rateText = "+" + ClientGuiFormat.formatRate(port.actualRate(), fluid) + " -" + ClientGuiFormat.formatRate(port.nominalRate(), fluid) + " \u26A0";
            textCol = 0xFFEF4444;
        } else {
            rateText = "-" + ClientGuiFormat.formatRate(port.nominalRate(), fluid);
            textCol = 0xFFE2E8F0;
        }
        graphics.drawString(font, rateText, left ? x + 32 : x + w - 32 - font.width(rateText), rowY + 4, textCol, false);
    }

    public static FoldedPortHit findHoveredFoldedPort(CoreModelGraph graph, double canvasX, double canvasY) {
        if (graph == null) return null;
        for (CoreModelBox frame : graph.getFrames()) {
            if (frame == null || !frame.isSharedMachineFrame || !frame.isFolded()) continue;
            double fx = frame.posX;
            double fy = frame.posY;
            double fw = frame.width;
            if (canvasX < fx || canvasX > fx + fw || canvasY < fy || canvasY > fy + frame.height) continue;

            CoreSolverTopology.FoldedPortSummary summary = CoreSolverTopology.aggregateFoldedPorts(graph, frame);
            for (int r = 0; r < summary.maxPortCount(); r++) {
                double rowY = fy + 64.0 + r * 18.0;
                if (canvasY < rowY || canvasY > rowY + 16.0) continue;
                FoldedPortHit hit = pickFoldedPort(frame, summary, r,
                        canvasX >= fx && canvasX <= fx + 32.0, canvasX >= fx + fw - 32.0 && canvasX <= fx + fw);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static FoldedPortHit pickFoldedPort(CoreModelBox frame, CoreSolverTopology.FoldedPortSummary summary, int r, boolean onLeft, boolean onRight) {
        boolean flipped = frame.isFlipped;
        if (onLeft) {
            List<CoreSolverTopology.AggregatedFoldedPort> list = flipped ? summary.outputs() : summary.inputs();
            if (r < list.size()) return new FoldedPortHit(frame, !flipped, r, list.get(r));
        }
        if (onRight) {
            List<CoreSolverTopology.AggregatedFoldedPort> list = flipped ? summary.inputs() : summary.outputs();
            if (r < list.size()) return new FoldedPortHit(frame, flipped, r, list.get(r));
        }
        return null;
    }

    static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, double mouseX, double mouseY, int textCol) {
        boolean hover = isMouseOver(mouseX, mouseY, bx, by, bw, bh);
        graphics.fill(bx, by, bx + bw, by + bh, hover ? 0x66FFFFFF : 0x22000000);
        graphics.renderOutline(bx, by, bw, bh, hover ? 0xFFFFFFFF : 0x44FFFFFF);
        graphics.drawString(font, text, bx + (bw - font.width(text)) / 2, by + (bh - 8) / 2, textCol, false);
    }

    private static boolean renderFoldedFrameTooltip(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double canvasMouseX, double canvasMouseY, int mouseX, int mouseY) {
        int x = (int) frame.posX;
        int y = (int) frame.posY;
        int w = (int) frame.width;
        int h = (int) frame.height;
        if (canvasMouseX < x || canvasMouseX > x + w || canvasMouseY < y || canvasMouseY > y + h) {
            return false;
        }
        if (renderButtonTooltip(graphics, font, graph, frame, canvasMouseX, canvasMouseY, mouseX, mouseY)) {
            return true;
        }

        // The count box and the hardware row both show the breakdown.
        int ctrlY = y + 26;
        int countBoxX = x + 54;
        boolean onCount = canvasMouseY >= ctrlY && canvasMouseY <= ctrlY + 14 && canvasMouseX >= countBoxX && canvasMouseX <= countBoxX + 40;
        if (onCount || (canvasMouseY >= y + 44 && canvasMouseY <= y + 62)) {
            renderSharedMachineBreakdownTooltip(graphics, font, graph, frame, mouseX, mouseY);
            return true;
        }

        CoreSolverTopology.FoldedPortSummary summary = CoreSolverTopology.aggregateFoldedPorts(graph, frame);
        for (int r = 0; r < summary.maxPortCount(); r++) {
            int rowY = y + 64 + r * 18;
            if (canvasMouseY < rowY || canvasMouseY > rowY + 16) continue;
            FoldedPortHit hit = pickFoldedPort(frame, summary, r,
                    canvasMouseX >= x + 2 && canvasMouseX <= x + w / 2, canvasMouseX >= x + w / 2 && canvasMouseX <= x + w - 2);
            if (hit == null) continue;
            var port = hit.port();
            boolean fluid = port.ingredient().isFluid();
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(port.ingredient().getDisplayName()));
            if (hit.isInput()) {
                lines.add(Component.translatable("gui.gtcalcboard.frame.nominal_demand", "§e" + ClientGuiFormat.formatRate(port.nominalRate(), fluid)).withStyle(ChatFormatting.GRAY));
                lines.add(Component.translatable("gui.gtcalcboard.frame.actual_rate", "§f" + ClientGuiFormat.formatRate(port.actualRate(), fluid)).withStyle(ChatFormatting.GRAY));
                if (port.hasDeficit()) {
                    lines.add(Component.translatable("gui.gtcalcboard.frame.upstream_deficit").withStyle(ChatFormatting.RED));
                }
            } else {
                lines.add(Component.translatable("gui.gtcalcboard.frame.production_rate", "§a" + ClientGuiFormat.formatRate(port.nominalRate(), fluid)).withStyle(ChatFormatting.GRAY));
            }
            ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY);
            return true;
        }
        return false;
    }

    /**
     * Renders shared machine frames in EMBEDDED_PANEL view: header, summary bar, stacked sub-cards and the add-recipe slot.
     */
    public static final class Panel {

        public record EmbeddedPortHit(
                CoreModelBox frame,
                CoreModelNode subNode,
                boolean isInput,
                int portIndex,
                CoreModelRecipe.Stack stack
        ) {}

        private Panel() {}

        static void renderPanel(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double mouseX, double mouseY, boolean isSelected) {
            frame.relayoutEmbeddedCards(graph);

            int x = (int) frame.posX;
            int y = (int) frame.posY;
            int w = (int) frame.width;
            int h = (int) frame.height;
            int color = frame.color;
            boolean hasWarning = frame.hasOperationalWarnings(graph);
            int borderCol = ClientRenderBox.renderPoolBody(graphics, frame, x, y, w, h, isSelected, hasWarning);

            String machineName = frame.getSharedMachineName(graph);
            if (machineName == null || machineName.isEmpty()) machineName = frame.title;
            CoreModelTypes.Voltage tier = frame.getSharedVoltageTier(graph);
            String displayTitle = (hasWarning ? "⚠ " : "") + machineName + " " + Component.translatable("gui.gtcalcboard.frame.shared_pool_suffix").getString();
            ClientRenderBox.renderPoolHeader(graphics, font, frame, frame.getSharedMachineIcon(graph), tier, displayTitle, x, y, w, color, isSelected, hasWarning, mouseX, mouseY);

            renderSummaryBar(graphics, font, graph, frame, y + (int) CoreModelBox.HEADER_HEIGHT, hasWarning, mouseX, mouseY);

            for (CoreModelNode subNode : frame.getEnclosedNodes(graph)) {
                if (subNode == null || subNode.isJunction()) continue;
                renderSubCard(graphics, font, graph, frame, subNode, mouseX, mouseY);
            }

            renderAddRecipeButton(graphics, font, x + 6, y + h - 28, w - 12, 22, mouseX, mouseY);
            ClientRenderBox.renderGripsAndHighlight(graphics, frame, x, y, w, h, color, borderCol, mouseX, mouseY);
        }

        /** Positions in the summary bar, shared by drawing and hover tests. */
        private record Summary(double cap, double duty, String countText, int countBoxX, int countBoxW, int countPlusX,
                               String dutyStr, int dutyX, int syncX, String eutStr, int eutX) {
            static Summary of(CoreModelBox frame, CoreModelGraph graph, Font font) {
                int x = (int) frame.posX;
                double cap = frame.targetPoolCapacity;
                String countText = String.format(Locale.ROOT, "%.2f", cap);
                int countBoxX = x + 56;
                int countBoxW = Math.max(30, font.width(countText) + 6);
                int countPlusX = countBoxX + countBoxW + 2;
                double duty = frame.computeTotalMachineDuty(graph);
                String dutyStr = String.format(Locale.ROOT, "%.1f%% (%dx)", duty * 100.0, frame.computeRequiredMachines(graph));
                int dutyX = countPlusX + 54;
                String eutStr = String.format(Locale.ROOT, "%.1f EU/t", frame.computeSharedTotalEUt(graph));
                return new Summary(cap, duty, countText, countBoxX, countBoxW, countPlusX, dutyStr, dutyX,
                        dutyX + font.width(dutyStr) + 6, eutStr, x + (int) frame.width - font.width(eutStr) - 6);
            }

            /** Warning badges that fit between the sync button and the EU/t text, as {badge index, x, width}. */
            List<int[]> placeBadges(List<CoreModelProps.Badge> badges, Font font) {
                List<int[]> placed = new ArrayList<>();
                int curX = syncX + 22;
                for (int i = 0; i < badges.size(); i++) {
                    CoreModelProps.Badge b = badges.get(i);
                    if (!b.isWarning()) continue;
                    int bw = font.width(b.text()) + 8;
                    if (curX + bw > eutX - 6) break;
                    placed.add(new int[] {i, curX, bw});
                    curX += bw + 4;
                }
                return placed;
            }
        }

        private static void renderSummaryBar(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, int y, boolean hasWarning, double mouseX, double mouseY) {
            int x = (int) frame.posX;
            int w = (int) frame.width;
            Summary s = Summary.of(frame, graph, font);
            graphics.fill(x, y, x + w, y + 20, hasWarning ? 0xFF22161A : 0xFF181F2A);
            graphics.fill(x, y + 19, x + w, y + 20, hasWarning ? 0xFF552228 : 0xFF334155);

            // Count: [ - ] [ 1.25 ] [ + ] [/2] [x2]
            graphics.drawString(font, "Count:", x + 6, y + 5, 0xFFAAAAAA, false);
            drawBtn(graphics, font, "-", x + 40, y + 3, 14, 14, mouseX, mouseY, 0xFFFFFFFF);
            graphics.fill(s.countBoxX, y + 3, s.countBoxX + s.countBoxW, y + 17, 0xFF1E293B);
            graphics.renderOutline(s.countBoxX, y + 3, s.countBoxW, 14, 0xFF475569);
            graphics.drawString(font, s.countText, s.countBoxX + (s.countBoxW - font.width(s.countText)) / 2, y + 5, 0xFFFFFFAA, false);
            drawBtn(graphics, font, "+", s.countPlusX, y + 3, 14, 14, mouseX, mouseY, 0xFFFFFFFF);
            drawBtn(graphics, font, "/2", s.countPlusX + 16, y + 3, 16, 14, mouseX, mouseY, 0xFFFFFFFF);
            drawBtn(graphics, font, "x2", s.countPlusX + 34, y + 3, 16, 14, mouseX, mouseY, 0xFFFFFFFF);

            boolean deficit = s.duty > s.cap + 0.001;
            graphics.drawString(font, s.dutyStr, s.dutyX, y + 5, (deficit || hasWarning) ? 0xFFF87171 : 0xFF34D399, false);
            boolean syncHover = isMouseOver(mouseX, mouseY, s.syncX, y + 3, 16, 14);
            ClientRender.Notes.drawIconButton(graphics, font, "⚡", s.syncX, y + 3, 16, 14, syncHover, 0xFF38BDF8, 0x550284C7);

            List<CoreModelProps.Badge> badges = frame.getSharedBadges(graph);
            List<int[]> placed = s.placeBadges(badges, font);
            for (int[] p : placed) {
                CoreModelProps.Badge b = badges.get(p[0]);
                renderBadgeBox(graphics, font, b.text(), p[1], y + 3, p[2], b.outlineColor(), b.bgColor());
            }
            if (hasWarning && placed.isEmpty()) {
                String inactTxt = "⚠ " + Component.translatable("gui.gtcalcboard.node_warning.inactive").getString();
                int bw = font.width(inactTxt) + 8;
                int bx = s.syncX + 22;
                if (bx + bw <= s.eutX - 6) {
                    renderBadgeBox(graphics, font, inactTxt, bx, y + 3, bw, 0xFFFF5555, 0xEE3D1E1E);
                }
            }

            graphics.drawString(font, s.eutStr, s.eutX, y + 5, hasWarning ? 0xFF94A3B8 : 0xFFFCD34D, false);
        }

        private static void renderBadgeBox(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int outlineCol, int bgCol) {
            graphics.fill(bx, by, bx + bw, by + 14, bgCol);
            graphics.renderOutline(bx, by, bw, 14, outlineCol);
            graphics.drawString(font, text, bx + (bw - font.width(text)) / 2, by + 3, outlineCol, false);
        }

        private static void renderSubCard(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, CoreModelNode node, double mouseX, double mouseY) {
            int x = (int) node.posX;
            int y = (int) node.posY;
            int w = node.getCardWidth();
            int h = node.getCardHeight();
            boolean ok = node.role.isOperational(graph);
            ClientGuiLayout.SubCardBounds bounds = ClientGuiLayout.SubCard.compute(frame, node);

            graphics.fill(x, y, x + w, y + h, ok ? 0xD01E293B : 0xD0251417);
            graphics.renderOutline(x, y, w, h, ok ? 0xFF475569 : 0xFF883333);

            // Header: recipe name, delete, and the machine count editor
            String name = node.getMachineDisplayName();
            if (name == null || name.isBlank()) name = node.name;
            var nameB = bounds.nameBounds();
            graphics.drawString(font, font.plainSubstrByWidth((ok ? "" : "⚠ ") + name, Math.max(20, nameB.width())), nameB.x(), nameB.y(), ok ? 0xFFE2E8F0 : 0xFFFF8888, false);

            var delB = bounds.deleteBtnBounds();
            boolean delHover = isMouseOver(mouseX, mouseY, delB.x(), delB.y(), delB.width(), delB.height());
            drawBtn(graphics, font, "✕", delB.x(), delB.y(), delB.width(), delB.height(), mouseX, mouseY, delHover ? 0xFFFF5555 : 0xFF94A3B8);

            var plusB = bounds.plusBtnBounds();
            drawBtn(graphics, font, "+", plusB.x(), plusB.y(), plusB.width(), plusB.height(), mouseX, mouseY, 0xFFFFFFFF);

            String dutyStr = String.format(Locale.ROOT, (ok ? "" : "⚠ ") + "%.2fx", node.getMachineCount());
            var dutyB = bounds.dutyTextBounds();
            graphics.drawString(font, dutyStr, dutyB.x(), dutyB.y(), ok ? 0xFFFDE047 : 0xFFFF8888, false);

            var minusB = bounds.minusBtnBounds();
            drawBtn(graphics, font, "-", minusB.x(), minusB.y(), minusB.width(), minusB.height(), mouseX, mouseY, 0xFFFFFFFF);

            boolean flipped = frame.isFlipped;
            for (var portB : bounds.inputPorts()) {
                renderSubCardPort(graphics, font, node, portB, true, flipped);
            }
            for (var portB : bounds.outputPorts()) {
                renderSubCardPort(graphics, font, node, portB, false, !flipped);
            }

            var arrowB = bounds.centerArrowBounds();
            graphics.drawString(font, flipped ? "<──" : "──>", arrowB.x(), arrowB.y(), 0xFF64748B, false);
        }

        private static void renderSubCardPort(GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.SubCardBounds.SubCardPortBounds portB, boolean isInput, boolean onRight) {
            int idx = portB.portIndex();
            CoreModelRecipe.Stack stack = (isInput ? node.inputs : node.outputs).get(idx);
            if (stack == null) return;
            String rateStr = isInput
                    ? ClientGuiFormat.formatRate(node.getInputSlotRate(idx, true), stack)
                    : "+" + ClientGuiFormat.formatRate(node.getOutputSlotRate(idx, true), stack);

            var pinB = portB.pinHitBox();
            graphics.fill(pinB.x() + 2, pinB.y() + 2, pinB.x() + 6, pinB.y() + 6, isInput ? 0xFF38BDF8 : 0xFFF59E0B);
            graphics.renderOutline(pinB.x() + 1, pinB.y() + 1, 6, 6, isInput ? 0xFF0284C7 : 0xFFB45309);

            var slotB = portB.slotHitBox();
            ClientRender.Ingredients.render(graphics, stack, slotB.x(), slotB.y());
            int textX = onRight ? (slotB.x() - font.width(rateStr) - 4) : (slotB.x() + slotB.width() + 2);
            graphics.drawString(font, rateStr, textX, slotB.y() + 4, isInput ? 0xFF94A3B8 : 0xFF34D399, false);
        }

        private static void renderAddRecipeButton(GuiGraphics graphics, Font font, int x, int y, int w, int h, double mouseX, double mouseY) {
            boolean hover = isMouseOver(mouseX, mouseY, x, y, w, h);
            graphics.fill(x, y, x + w, y + h, hover ? 0x443B82F6 : 0x221E293B);
            graphics.renderOutline(x, y, w, h, hover ? 0xFF60A5FA : 0x66475569);

            String text = Component.translatable("gui.gtcalcboard.frame.inline_add_recipe_placeholder").getString();
            int tx = x + Math.max(4, (w - font.width(text)) / 2);
            graphics.drawString(font, text, tx, y + (h - 8) / 2, hover ? 0xFFFFFFFF : 0xFF94A3B8, false);
        }

        public static EmbeddedPortHit findHoveredEmbeddedPort(CoreModelGraph graph, double canvasX, double canvasY) {
            if (graph == null) return null;
            for (CoreModelBox frame : graph.getFrames()) {
                if (frame == null || !frame.isSharedMachineFrame || frame.poolViewMode != CoreModelTypes.PoolView.EMBEDDED_PANEL
                        || !frame.isPointInside(canvasX, canvasY)) {
                    continue;
                }
                for (CoreModelNode subNode : frame.getEnclosedNodes(graph)) {
                    if (subNode == null || subNode.isJunction()) continue;
                    var portB = ClientGuiLayout.SubCard.compute(frame, subNode).findHoveredPort(canvasX, canvasY);
                    if (portB == null) continue;
                    List<CoreModelRecipe.Stack> stacks = portB.isInput() ? subNode.inputs : subNode.outputs;
                    CoreModelRecipe.Stack stack = portB.portIndex() < stacks.size() ? stacks.get(portB.portIndex()) : null;
                    if (stack != null) {
                        return new EmbeddedPortHit(frame, subNode, portB.isInput(), portB.portIndex(), stack);
                    }
                }
            }
            return null;
        }

        public static double[] getEmbeddedPortAnchor(CoreModelBox frame, CoreModelNode subNode, int portIndex, boolean isInput) {
            if (frame == null || subNode == null) return new double[]{0.0, 0.0};
            var portB = ClientGuiLayout.SubCard.compute(frame, subNode).findPort(isInput, portIndex);
            if (portB != null) {
                return new double[]{portB.anchorX(), portB.anchorY()};
            }
            return new double[]{subNode.posX, subNode.posY};
        }

        private static boolean onSummaryRow(CoreModelBox frame, double canvasMouseY) {
            int y = (int) frame.posY + (int) CoreModelBox.HEADER_HEIGHT;
            return canvasMouseY >= y + 3 && canvasMouseY <= y + 17;
        }

        static CoreModelProps.Badge findHoveredSummaryBadge(CoreModelBox frame, CoreModelGraph graph, Font font, double canvasMouseX, double canvasMouseY) {
            if (!onSummaryRow(frame, canvasMouseY)) return null;
            List<CoreModelProps.Badge> badges = frame.getSharedBadges(graph);
            for (int[] p : Summary.of(frame, graph, font).placeBadges(badges, font)) {
                if (canvasMouseX >= p[1] && canvasMouseX <= p[1] + p[2]) {
                    return badges.get(p[0]);
                }
            }
            return null;
        }

        static boolean isMouseOverSyncButton(CoreModelBox frame, CoreModelGraph graph, Font font, double canvasMouseX, double canvasMouseY) {
            if (!onSummaryRow(frame, canvasMouseY)) return false;
            int syncX = Summary.of(frame, graph, font).syncX;
            return canvasMouseX >= syncX && canvasMouseX <= syncX + 16;
        }
    }
}
