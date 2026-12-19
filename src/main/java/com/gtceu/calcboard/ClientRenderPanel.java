package com.gtceu.calcboard;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.gtceu.calcboard.ClientRenderBox.drawBtn;
import static com.gtceu.calcboard.ClientRenderBox.isMouseOver;

/**
 * Renders shared machine frames in EMBEDDED_PANEL view: header, summary bar, stacked sub-cards and the add-recipe slot.
 */
public final class ClientRenderPanel {

    public record EmbeddedPortHit(
            CoreModelBox frame,
            CoreModelNode subNode,
            boolean isInput,
            int portIndex,
            CoreModelRecipe.Stack stack
    ) {}

    private ClientRenderPanel() {}

    static void renderPanel(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelBox frame, double mouseX, double mouseY, boolean isSelected) {
        frame.relayoutEmbeddedCards(graph);

        int x = (int) frame.getPosX();
        int y = (int) frame.getPosY();
        int w = (int) frame.getWidth();
        int h = (int) frame.getHeight();
        int color = frame.getColor();
        boolean hasWarning = frame.hasOperationalWarnings(graph);
        int borderCol = ClientRenderBox.renderPoolBody(graphics, frame, x, y, w, h, isSelected, hasWarning);

        String machineName = frame.getSharedMachineName(graph);
        if (machineName == null || machineName.isEmpty()) machineName = frame.getTitle();
        CoreModelTypes.Voltage tier = frame.getSharedVoltageTier(graph);
        String tierName = tier != null ? "[" + (hasWarning ? "⚠ " : "") + tier.name() + "]" : "";
        String displayTitle = (hasWarning ? "⚠ " : "") + machineName + " " + tierName + " " + Component.translatable("gui.gtcalcboard.frame.shared_pool_suffix").getString();
        ClientRenderBox.renderPoolHeader(graphics, font, frame, frame.getSharedMachineIcon(graph), displayTitle, x, y, w, color, isSelected, hasWarning, mouseX, mouseY);

        renderSummaryBar(graphics, font, graph, frame, y + (int) CoreModelBox.HEADER_HEIGHT, hasWarning, mouseX, mouseY);

        for (CoreModelNode subNode : frame.getSubNodes(graph)) {
            if (subNode == null || subNode.isReroute()) continue;
            renderSubCard(graphics, font, graph, frame, subNode, mouseX, mouseY);
        }

        renderAddRecipeButton(graphics, font, x + 6, y + h - 28, w - 12, 22, mouseX, mouseY);
        ClientRenderBox.renderGripsAndHighlight(graphics, frame, x, y, w, h, color, borderCol, mouseX, mouseY);
    }

    /** Positions in the summary bar, shared by drawing and hover tests. */
    private record Summary(double cap, double duty, String countText, int countBoxX, int countBoxW, int countPlusX,
                           String dutyStr, int dutyX, int syncX, String eutStr, int eutX) {
        static Summary of(CoreModelBox frame, CoreModelGraph graph, Font font) {
            int x = (int) frame.getPosX();
            double cap = frame.getTargetPoolCapacity();
            String countText = String.format(Locale.ROOT, "%.2f", cap);
            int countBoxX = x + 56;
            int countBoxW = Math.max(30, font.width(countText) + 6);
            int countPlusX = countBoxX + countBoxW + 2;
            double duty = frame.computeTotalMachineDuty(graph);
            String dutyStr = String.format(Locale.ROOT, "%.1f%% (%dx)", duty * 100.0, frame.computeRequiredMachines(graph));
            int dutyX = countPlusX + 54;
            String eutStr = String.format(Locale.ROOT, "%.1f EU/t", frame.computeSharedTotalEUt(graph));
            return new Summary(cap, duty, countText, countBoxX, countBoxW, countPlusX, dutyStr, dutyX,
                    dutyX + font.width(dutyStr) + 6, eutStr, x + (int) frame.getWidth() - font.width(eutStr) - 6);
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
        int x = (int) frame.getPosX();
        int w = (int) frame.getWidth();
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
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        int w = node.getCardWidth();
        int h = node.getCardHeight();
        boolean ok = node.isOperational(graph);
        ClientGuiLayout.SubCardBounds bounds = ClientGuiLayout.SubCard.compute(frame, node);

        graphics.fill(x, y, x + w, y + h, ok ? 0xD01E293B : 0xD0251417);
        graphics.renderOutline(x, y, w, h, ok ? 0xFF475569 : 0xFF883333);

        // Header: recipe name, delete, and the machine count editor
        String name = node.getMachineDisplayName();
        if (name == null || name.isBlank()) name = node.getName();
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

        boolean flipped = frame.isFlipped();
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
        CoreModelRecipe.Stack stack = (isInput ? node.getInputs() : node.getOutputs()).get(idx);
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
            if (frame == null || !frame.isSharedMachineFrame() || frame.getViewMode() != CoreModelTypes.PoolView.EMBEDDED_PANEL
                    || !frame.isPointInside(canvasX, canvasY)) {
                continue;
            }
            for (CoreModelNode subNode : frame.getSubNodes(graph)) {
                if (subNode == null || subNode.isReroute()) continue;
                var portB = ClientGuiLayout.SubCard.compute(frame, subNode).findHoveredPort(canvasX, canvasY);
                if (portB == null) continue;
                List<CoreModelRecipe.Stack> stacks = portB.isInput() ? subNode.getInputs() : subNode.getOutputs();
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
        return new double[]{subNode.getPosX(), subNode.getPosY()};
    }

    private static boolean onSummaryRow(CoreModelBox frame, double canvasMouseY) {
        int y = (int) frame.getPosY() + (int) CoreModelBox.HEADER_HEIGHT;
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
