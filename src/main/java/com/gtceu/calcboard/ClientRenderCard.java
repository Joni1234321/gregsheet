package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraftforge.registries.ForgeRegistries;

/** Draws recipe cards, junctions and module pins on the board. */
public class ClientRenderCard {
    private static final Map<ResourceLocation, ItemStack> MACHINE_ICON_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    public static ItemStack getOrCreateMachineIcon(ResourceLocation iconId) {
        if (iconId == null) return ItemStack.EMPTY;
        return MACHINE_ICON_CACHE.computeIfAbsent(iconId, id -> {
            var item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR) {
                var block = ForgeRegistries.BLOCKS.getValue(id);
                if (block != null && block.asItem() != Items.AIR) {
                    item = block.asItem();
                }
            }
            return item != null && item != Items.AIR ? item.getDefaultInstance() : ItemStack.EMPTY;
        });
    }

    private static CoreModelGraph graphOf(ClientGuiCard widget) {
        if (widget.parent != null) return widget.parent.getGraph();
        return Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.getGraph() : null;
    }

    private static boolean isNodeSelected(CoreModelNode node) {
        return !ClientRender.ExportScope.isActive() && Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.selectionModel.isSelected(node.id);
    }

    public static void render(ClientGuiCard widget, GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        CoreModelNode node = widget.node;
        Font font = Minecraft.getInstance().font;
        int x = (int) node.posX;
        int y = (int) node.posY;
        int cardW = widget.node.getCardWidth();
        int height = widget.getHeight();

        if (node.isJunction()) {
            renderRerouteNode(widget, graphics, font, x, y, mouseX, mouseY);
            return;
        }
        if (node.isBoundaryPin()) {
            renderBoundaryPinNode(widget, graphics, font, node, x, y, mouseX, mouseY);
            return;
        }

        boolean exporting = ClientRender.ExportScope.isActive();
        boolean isModalOpen = Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.dialogManager.isAnyModalOpen();
        double zoom = Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.zoom : ClientGuiScreen.lastZoom;
        if (!exporting && (isModalOpen || zoom < 0.35)) {
            renderLOD(graphics, font, widget, x, y, cardW, height, node);
            return;
        }

        CoreModelGraph graph = graphOf(widget);
        boolean isOperational = node.role.isOperational(graph);

        // Hover effects only follow the mouse while it is over this card.
        boolean isCardHovered = !exporting && mouseX >= x && mouseX <= x + cardW && mouseY >= y && mouseY <= y + height;
        int activeMouseX = isCardHovered ? mouseX : -9999;
        int activeMouseY = isCardHovered ? mouseY : -9999;
        TextCache textCache = widget.textCache;
        textCache.update(widget, graph, node);
        var bounds = widget.getLayoutBounds();

        renderCardFrame(graphics, node, x, y, cardW, height, isOperational, isCardHovered);
        boolean showButtons = isCardHovered || (!exporting && ClientTutorial.INSTANCE.active);
        renderStrip(widget, graphics, font, node, x, y, cardW, textCache, showButtons);
        renderHeaderButtons(widget, graphics, font, node, activeMouseX, activeMouseY, showButtons);
        renderMachine(graphics, font, node, bounds, x, cardW, activeMouseX, activeMouseY);
        renderCount(widget, graphics, font, bounds, isCardHovered, activeMouseX, activeMouseY, isOperational);
        if (!bounds.circuitIconBounds.isEmpty()) {
            renderCircuitIcon(graphics, font, node.getCircuitNumber(), bounds.circuitIconBounds, activeMouseX, activeMouseY);
        }
        renderSlots(widget, graphics, font, node, bounds, textCache, activeMouseX, activeMouseY);

        if (node.portVisibility.getTotalHiddenCount() > 0) {
            renderHiddenPortsBadge(widget, graphics, font, node, activeMouseX, activeMouseY);
        }
        widget.hiddenPortsPopup.render(graphics, mouseX, mouseY);
        if (isCardHovered) {
            boolean handleHover = widget.getLayoutBounds().resizeHandleBounds.contains(mouseX, mouseY);
            int c = handleHover ? Theme.TEXT : Theme.FAINT;
            graphics.fill(x + cardW - 5, y + height - 2, x + cardW - 2, y + height - 1, c);
            graphics.fill(x + cardW - 2, y + height - 5, x + cardW - 1, y + height - 1, c);
        }
    }

    /** Flat card with a 1px edge. A thin top line marks modules, generators, fusion and the balance target. Short supply shows on the slot dots, not the edge. */
    private static void renderCardFrame(GuiGraphics graphics, CoreModelNode node, int x, int y, int cardW, int height,
                                        boolean isOperational, boolean hovered) {
        graphics.fill(x, y, x + cardW, y + height, isOperational ? Theme.CARD : 0xFF2E2426);
        int accent = node.isBaseNode ? Theme.SELECTED : node.isModule() ? Theme.MODULE : node.isFusion() ? 0xFFD07CE6
                : node.isGenerator() ? Theme.POWER : 0;
        if (accent != 0) graphics.fill(x + 1, y + 1, x + cardW - 1, y + 3, accent);

        int outline;
        if (isNodeSelected(node)) {
            outline = Theme.SELECTED;
            graphics.renderOutline(x - 1, y - 1, cardW + 2, height + 2, Theme.alpha(Theme.SELECTED, 0x88));
        } else if (Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.summaryOverlay.highlightIds.contains(node.id)) {
            // Lit up by the Overview row under the mouse.
            outline = Theme.TEXT;
            graphics.renderOutline(x - 1, y - 1, cardW + 2, height + 2, Theme.alpha(Theme.TEXT, 0x88));
        } else if (!isOperational) {
            outline = Theme.PROBLEM;
        } else {
            outline = hovered ? Theme.HOVER_LINE : Theme.CARD_LINE;
        }
        graphics.renderOutline(x, y, cardW, height, outline);
    }

    /** The top strip: tier and name, or the name editor. Hover buttons take the right end. */
    private static void renderStrip(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int cardW, TextCache textCache, boolean showButtons) {
        ClientGuiEditors.Name nameEditor = widget.nameEditor;
        if (nameEditor != null && nameEditor.editor.isEditing) {
            int editW = cardW - 8 - 56;
            graphics.fill(x + 3, y + 3, x + 3 + editW, y + 15, Theme.BAR);
            graphics.renderOutline(x + 3, y + 3, editW, 12, Theme.SELECTED);
            var editor = nameEditor.editor;
            if (editor != null && editor.hasSelection()) {
                drawSelectedText(graphics, font, editor.getText(), editor.getSelectionStart(), editor.getSelectionEnd(), x + 5, y + 4, y + 14, y + 5);
            } else {
                graphics.drawString(font, nameEditor.getDisplayText(), x + 5, y + 5, Theme.TEXT, false);
            }
            return;
        }
        int titleX = x + 4;
        CoreModelTypes.Voltage tier = node.getTargetTier();
        if (tier != null && !node.isModule() && node.getEnergyType() != CoreModelTypes.Energy.NONE) {
            titleX += ClientGui.TierLabel.draw(graphics, tier, titleX, y + 4) + 4;
        }
        int available = x + cardW - (showButtons ? 56 : 4) - titleX;
        String title = textCache.title;
        int bracket = title.indexOf(" (");
        if (font.width(title) > available && bracket > 0) title = title.substring(0, bracket);
        if (font.width(title) > available) {
            title = font.getSplitter().formattedHeadByWidth(title, Math.max(0, available - font.width("…")), net.minecraft.network.chat.Style.EMPTY) + "…";
        }
        graphics.drawString(font, title, titleX, y + 5, textCache.titleColor, false);
    }

    /** Draws the editor text with its selection highlighted. */
    private static void drawSelectedText(GuiGraphics graphics, Font font, String fullTxt, int selStart, int selEnd, int textX, int selTop, int selBottom, int textY) {
        int beforeW = font.width(fullTxt.substring(0, selStart));
        int selW = font.width(fullTxt.substring(selStart, selEnd));
        graphics.fill(textX + beforeW, selTop, textX + beforeW + selW, selBottom, 0xFF3A5A8A);
        graphics.drawString(font, fullTxt, textX, textY, Theme.TEXT, false);
    }

    /** A 12px square button with one symbol. */
    private static void smallButton(GuiGraphics graphics, Font font, ClientGuiLayout.Bounds.RectBounds b, String symbol, int mx, int my, int color, boolean on) {
        if (b.isEmpty()) return;
        boolean hover = b.contains(mx, my);
        graphics.fill(b.x(), b.y(), b.x() + b.width(), b.y() + b.height(), on ? Theme.alpha(color, 0x40) : hover ? 0xFF34353B : Theme.BAR);
        graphics.renderOutline(b.x(), b.y(), b.width(), b.height(), hover || on ? color : Theme.SLOT_LINE);
        graphics.drawString(font, symbol, b.x() + (b.width() - font.width(symbol) + 1) / 2, b.y() + 2, hover || on ? color : Theme.MUTED, false);
    }

    /** Buttons appear while the card is hovered. The balance target and tutorial highlights always show. */
    private static void renderHeaderButtons(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node, int mx, int my, boolean showAll) {
        var b = widget.getLayoutBounds();
        ClientTutorial tutorial = ClientTutorial.INSTANCE;
        boolean exporting = ClientRender.ExportScope.isActive();
        boolean targetGlow = !exporting && tutorial.isNodeBaseTargetButtonGlowing(node.id);
        boolean closeGlow = !exporting && tutorial.isNodeCloseButtonGlowing(node.id);
        if (showAll) {
            if (node.isModule()) smallButton(graphics, font, b.expandBtnBounds, "⤢", mx, my, Theme.MODULE, false);
            else smallButton(graphics, font, b.switchBtnBounds, "⟲", mx, my, Theme.INPUT, false);
            smallButton(graphics, font, b.flipBtnBounds, "⇄", mx, my, Theme.TEXT, false);
        }
        if (showAll || node.isBaseNode || targetGlow) {
            smallButton(graphics, font, b.targetBtnBounds, "⌖", mx, my, Theme.SELECTED, node.isBaseNode || targetGlow);
        }
        if (showAll || closeGlow) {
            smallButton(graphics, font, b.closeBtnBounds, "x", mx, my, Theme.PROBLEM, closeGlow);
        }
    }

    /** The machine, drawn twice the size of an item. Modules show their symbol. */
    private static void renderMachine(GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.Bounds bounds, int x, int cardW, int mx, int my) {
        int iconY = bounds.countBoxBounds.y() - 33;
        int iconX = x + (cardW - 32) / 2;
        ItemStack stack = getOrCreateMachineIcon(node.getMachineIcon());
        if (bounds.machineIconBounds.contains(mx, my)) Theme.hoverBox(graphics, iconX - 2, iconY - 2, 36, 36);
        if (ClientTutorial.INSTANCE.isMachineIconGlowing(node.id)) {
            graphics.renderOutline(iconX - 2, iconY - 2, 36, 36, ClientTutorial.getGlowBorderColor(Theme.SELECTED));
        }
        graphics.pose().pushPose();
        graphics.pose().translate(iconX, iconY, 0);
        graphics.pose().scale(2.0f, 2.0f, 1.0f);
        if (!node.isModule() && !stack.isEmpty()) {
            ClientRender.Ingredients.renderItemStack(graphics, stack, 0, 0);
        } else {
            String symbol = node.isModule() ? "▦" : "?";
            graphics.drawString(font, symbol, 8 - font.width(symbol) / 2, 4, node.isModule() ? Theme.MODULE : Theme.FAINT, false);
        }
        graphics.pose().popPose();
    }

    /** The machine count, large, with - and + beside it on hover. Click to type a count, scroll to change it. */
    private static void renderCount(ClientGuiCard widget, GuiGraphics graphics, Font font, ClientGuiLayout.Bounds bounds,
                                    boolean isCardHovered, int mx, int my, boolean isOperational) {
        ClientGuiEditors.Count countEditor = widget.countEditor;
        var box = bounds.countBoxBounds;
        if (countEditor.editor.isEditing) {
            graphics.fill(box.x(), box.y(), box.x() + box.width(), box.y() + box.height(), Theme.BAR);
            graphics.renderOutline(box.x(), box.y(), box.width(), box.height(), Theme.SELECTED);
            var editor = countEditor.editor;
            String text = countEditor.getDisplayText();
            int textX = box.x() + (box.width() - font.width(text)) / 2;
            if (editor != null && editor.hasSelection()) {
                drawSelectedText(graphics, font, editor.getText(), editor.getSelectionStart(), editor.getSelectionEnd(), textX, box.y() + 2, box.y() + 12, box.y() + 3);
            } else {
                graphics.drawString(font, text, textX, box.y() + 3, Theme.TEXT, false);
            }
            return;
        }
        if (box.contains(mx, my)) Theme.hoverBox(graphics, box.x(), box.y(), box.width(), box.height());
        String text = "×" + countEditor.getDisplayText();
        float scale = ClientGuiLayout.COUNT_SCALE;
        graphics.pose().pushPose();
        graphics.pose().translate(box.x() + box.width() / 2.0f, box.y() + box.height() / 2.0f, 0);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawString(font, text, -font.width(text) / 2, -4, isOperational ? Theme.TEXT : Theme.PROBLEM, false);
        graphics.pose().popPose();
        if (isCardHovered) {
            smallButton(graphics, font, bounds.countMinusBtnBounds, "-", mx, my, Theme.TEXT, false);
            smallButton(graphics, font, bounds.countPlusBtnBounds, "+", mx, my, Theme.TEXT, false);
        }
    }

    private static void renderCircuitIcon(GuiGraphics graphics, Font font, int circuit, ClientGuiLayout.Bounds.RectBounds bounds, int mouseX, int mouseY) {
        int cx = bounds.x();
        int cy = bounds.y();
        ItemStack stack = ClientRender.Ingredients.getProgrammedCircuitStack(circuit);
        if (!stack.isEmpty()) {
            graphics.renderItem(stack, cx, cy);
            // Without GregTech the fallback item gets the number drawn on it.
            if (stack.is(Items.REPEATER)) {
                String numStr = String.valueOf(circuit);
                graphics.pose().pushPose();
                graphics.pose().translate(cx + 8, cy + 8, 200.0f);
                graphics.pose().scale(0.7f, 0.7f, 1.0f);
                graphics.drawString(font, numStr, -font.width(numStr) / 2, -4, Theme.POWER, true);
                graphics.pose().popPose();
            }
        }
        if (bounds.contains(mouseX, mouseY)) {
            graphics.renderOutline(cx - 1, cy - 1, bounds.width() + 2, bounds.height() + 2, Theme.HOVER_LINE);
        }
    }

    /** Slots down both edges, each with its wire dot on the card edge, and a rate tag outside the card when unwired. */
    private static void renderSlots(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.Bounds bounds,
                                    TextCache textCache, int mx, int my) {
        for (int idx : node.getVisibleInputIndices()) {
            renderSlot(widget, graphics, font, node, bounds.findPort(true, idx), textCache.inputs.get(idx), mx, my);
        }
        for (int idx : node.getVisibleOutputIndices()) {
            renderSlot(widget, graphics, font, node, bounds.findPort(false, idx), textCache.outputs.get(idx), mx, my);
        }
    }

    private static void renderSlot(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node,
                                   ClientGuiLayout.Bounds.PortBounds port, TextCache.PortView view, int mx, int my) {
        if (port == null) return;
        int idx = port.portIndex();
        boolean isInput = port.isInput();
        CoreModelRecipe.Stack stack = (isInput ? node.inputs : node.outputs).get(idx);
        boolean exporting = ClientRender.ExportScope.isActive();
        boolean glowing = !exporting && ClientTutorial.INSTANCE.isPortGlowing(node.id, isInput, idx);
        boolean selected = !exporting && Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.selectionModel.isPortSelected(node.id, isInput, idx);
        boolean voided = !isInput && node.portVisibility.isOutputPortVoided(idx);
        boolean hover = port.hitBox().contains(mx, my);

        var slot = port.slotBounds();
        int sx = slot.x() + 1, sy = slot.y() + 1;
        graphics.fill(sx, sy, sx + 16, sy + 16, Theme.SLOT);
        int edge = selected ? Theme.SELECTED : voided ? Theme.VOIDED : glowing ? ClientTutorial.getGlowBorderColor(Theme.SELECTED) : hover ? Theme.HOVER_LINE : Theme.SLOT_LINE;
        graphics.renderOutline(sx - (selected || glowing ? 1 : 0), sy - (selected || glowing ? 1 : 0), selected || glowing ? 18 : 16, selected || glowing ? 18 : 16, edge);
        ClientRender.Ingredients.render(graphics, stack, sx, sy);
        if (isInput && stack.hasAlternatives()) {
            renderAlternativeBadge(graphics, font, sx, sy);
        }

        int ax = Math.round(port.anchorX());
        int ay = Math.round(port.anchorY());
        int pin = hover ? Theme.TEXT : view != null ? view.pinColor() : Theme.WIRE_ITEM;
        graphics.fill(ax - 3, ay - 3, ax + 3, ay + 3, Theme.CANVAS);
        graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, pin);

        if (view != null && view.tag() != null) {
            boolean outRight = ax > slot.x();
            int color = view.pinColor() == Theme.VOIDED ? Theme.VOIDED : isInput ? Theme.INPUT : Theme.OUTPUT;
            int w = font.width(view.tag()) + 6;
            int tx = outRight ? ax + 5 : ax - 5 - w;
            graphics.fill(tx, ay - 6, tx + w, ay + 6, Theme.CANVAS);
            graphics.fill(tx, ay - 6, tx + w, ay + 6, Theme.alpha(color, 0x20));
            graphics.renderOutline(tx, ay - 6, w, 12, Theme.alpha(color, 0x88));
            graphics.drawString(font, view.tag(), tx + 3, ay - 4, color, false);
        }
    }

    /** "+2" under the slots when some are hidden. Click it to show them. */
    private static void renderHiddenPortsBadge(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node, int mx, int my) {
        var badge = widget.getLayoutBounds().hiddenPortsBadgeBounds;
        boolean hover = badge.contains(mx, my);
        if (hover) Theme.hoverBox(graphics, badge.x(), badge.y(), badge.width(), badge.height());
        graphics.drawString(font, "+" + node.portVisibility.getTotalHiddenCount(), badge.x() + 1, badge.y() + 1, hover ? Theme.TEXT : Theme.FAINT, false);
    }

    private static void renderAlternativeBadge(GuiGraphics graphics, Font font, int itemX, int itemY) {
        int bx = itemX + 8;
        int by = itemY + 8;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.fill(bx, by, bx + 9, by + 9, 0xF00D1626);
        graphics.renderOutline(bx, by, 9, 9, 0xFFFFD700);
        graphics.drawString(font, "§e⟲", bx + 2, by, 0xFFFFFFFF, false);
        graphics.pose().popPose();
    }

    public static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textColor) {
        drawBtn(graphics, font, text, -1, bx, by, bw, bh, mx, my, textColor, false, false);
    }

    public static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textColor, boolean isGlowing) {
        drawBtn(graphics, font, text, -1, bx, by, bw, bh, mx, my, textColor, false, isGlowing);
    }

    public static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textColor, boolean isAlert, boolean isGlowing) {
        drawBtn(graphics, font, text, -1, bx, by, bw, bh, mx, my, textColor, isAlert, isGlowing);
    }

    /** textW < 0 measures the text. Alert buttons are red. */
    public static void drawBtn(GuiGraphics graphics, Font font, String text, int textW, int bx, int by, int bw, int bh, int mx, int my, int textColor, boolean isAlert, boolean isGlowing) {
        boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
        int defaultBg = isAlert ? 0xFF351818 : 0xFF282E3B;
        int defaultBorder = isAlert ? 0xFFFF4444 : 0xFF3D4455;
        int bg = isGlowing ? ClientTutorial.getGlowBgColor(defaultBg) : (hover ? (isAlert ? 0xFF4D2222 : 0xFF3E475A) : defaultBg);
        int border = isGlowing ? ClientTutorial.getGlowBorderColor(defaultBorder) : (hover ? (isAlert ? 0xFFFF7777 : 0xFF657595) : defaultBorder);
        graphics.fill(bx, by, bx + bw, by + bh, bg);
        graphics.renderOutline(bx, by, bw, bh, border);
        int actualW = textW >= 0 ? textW : font.width(text);
        graphics.drawString(font, text, bx + (bw - actualW) / 2, by + (bh - 8) / 2, isAlert ? 0xFFFF8888 : textColor, false);
    }

    /** Zoomed far out or behind a dialog: only the machine and its count, and the wire dots. */
    private static void renderLOD(GuiGraphics graphics, Font font, ClientGuiCard widget, int x, int y, int cardW, int height, CoreModelNode node) {
        graphics.fill(x, y, x + cardW, y + height, Theme.CARD);
        graphics.renderOutline(x, y, cardW, height, isNodeSelected(node) ? Theme.SELECTED : Theme.CARD_LINE);
        ItemStack stack = getOrCreateMachineIcon(node.getMachineIcon());
        int size = 32;
        int iconY = y + (height - size) / 2 - 8;
        if (!stack.isEmpty()) {
            graphics.pose().pushPose();
            graphics.pose().translate(x + (cardW - size) / 2.0f, iconY, 0);
            graphics.pose().scale(2.0f, 2.0f, 1.0f);
            ClientRender.Ingredients.renderItemStack(graphics, stack, 0, 0);
            graphics.pose().popPose();
        }
        String count = "×" + CoreUtil.Numbers.formatCompactNumber(node.getMachineCount());
        graphics.pose().pushPose();
        graphics.pose().translate(x + cardW / 2.0f, iconY + size + 8, 0);
        graphics.pose().scale(2.0f, 2.0f, 1.0f);
        graphics.drawString(font, count, -font.width(count) / 2, -4, Theme.TEXT, false);
        graphics.pose().popPose();
        var bounds = widget.getLayoutBounds();
        for (int idx : node.getVisibleInputIndices()) lodDot(graphics, bounds.findPort(true, idx));
        for (int idx : node.getVisibleOutputIndices()) lodDot(graphics, bounds.findPort(false, idx));
    }

    private static void lodDot(GuiGraphics graphics, ClientGuiLayout.Bounds.PortBounds port) {
        if (port == null) return;
        int ax = Math.round(port.anchorX()), ay = Math.round(port.anchorY());
        graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, Theme.WIRE_ITEM);
    }

    private static void renderSmallDot(GuiGraphics graphics, int dotX, int y, boolean hover) {
        graphics.fill(dotX - 1, y + 13, dotX + 5, y + 19, Theme.CANVAS);
        graphics.fill(dotX, y + 14, dotX + 4, y + 18, hover ? Theme.TEXT : Theme.WIRE_ITEM);
    }

    /** Small rate text centred above a junction. */
    private static void renderSmallRate(GuiGraphics graphics, Font font, String rateStr, int x, int y, int color) {
        int rw = font.width(rateStr);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.pose().scale(0.7f, 0.7f, 1.0f);
        graphics.drawString(font, rateStr, (int) ((x + 16) / 0.7f - rw / 2), (int) ((y + 1) / 0.7f), color, true);
        graphics.pose().popPose();
    }

    private static void renderRerouteNode(ClientGuiCard widget, GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        CoreModelNode node = widget.node;
        boolean isSelected = isNodeSelected(node);
        boolean isHovered = widget.isPointInside(mouseX, mouseY);
        boolean isFlipped = node.isFlipped;

        graphics.fill(x + 2, y + 2, x + 30, y + 30, isHovered ? 0xF0334155 : 0xF01E293B);

        // Border by role; most roles also get a fainter second ring.
        int border;
        int ring;
        boolean isGlow = ClientTutorial.INSTANCE.isJunctionGlowing(node.id);
        if (isGlow) {
            border = ClientTutorial.getGlowBorderColor(0xFF00FF88);
            ring = border;
        } else if (isSelected) {
            border = 0xFF00FFFF;
            ring = 0x8800FFFF;
        } else if (node.isBaseNode) {
            border = 0xFFFFD700;
            ring = 0x88FFD700;
        } else if (node.isVoidSink()) {
            border = 0xFFA855F7;
            ring = 0x44A855F7;
        } else if (node.isFixedDrain()) {
            border = 0xFFF97316;
            ring = 0x44F97316;
        } else if (node.isInfiniteSupply()) {
            border = 0xFF38BDF8;
            ring = 0x4438BDF8;
        } else if (node.isExternalSupply()) {
            border = 0xFF34D399;
            ring = 0x4434D399;
        } else {
            border = isHovered ? 0xFF94A3B8 : 0xFF64748B;
            ring = 0;
        }
        graphics.renderOutline(x + 2, y + 2, 28, 28, border);
        if (isGlow || ring != 0) {
            graphics.renderOutline(x + 1, y + 1, 30, 30, ring);
        }

        CoreModelRecipe.Stack stack = !node.inputs.isEmpty() ? node.inputs.get(0) : null;
        boolean isFluid = stack != null && stack.isFluid();
        if (node.isInfiniteSupply()) {
            graphics.fill(x + 19, y + 1, x + 31, y + 10, 0xEE0B132B);
            graphics.renderOutline(x + 19, y + 1, 12, 9, 0xFF38BDF8);
            graphics.drawString(font, "∞", x + 22, y + 1, 0xFF38BDF8, false);
        } else if (node.isVoidSink()) {
            graphics.fill(x + 13, y + 1, x + 31, y + 10, 0xEE1E1035);
            graphics.renderOutline(x + 13, y + 1, 18, 9, 0xFFA855F7);
            graphics.drawString(font, "VOID", x + 15, y + 1, 0xFFA855F7, false);
        } else if (node.isFixedDrain()) {
            renderSmallRate(graphics, font, "-" + ClientGuiFormat.formatRate(node.getExternalDrainRate(), isFluid), x, y, 0xFFF87171);
        } else if (node.isExternalSupply()) {
            renderSmallRate(graphics, font, "+" + ClientGuiFormat.formatRate(node.getExternalSupplyRate(), isFluid), x, y, 0xFF34D399);
        }

        if (node.isBaseNode) {
            graphics.fill(x + 1, y + 21, x + 11, y + 31, 0xEE2A2005);
            graphics.renderOutline(x + 1, y + 21, 10, 10, 0xFFFFD700);
            graphics.drawString(font, "⌖", x + 3, y + 22, 0xFFFFEE55, false);
        }

        renderSmallDot(graphics, isFlipped ? x + 28 : x, y, widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0);
        renderSmallDot(graphics, isFlipped ? x : x + 28, y, widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0);

        if (stack != null) {
            ClientRender.Ingredients.render(graphics, stack, x + 8, y + 8);
        } else {
            graphics.drawString(font, isFlipped ? "⬅" : "➔", x + 12, y + 12, 0xFF94A3B8, false);
        }

        // Target amount: the inline editor, or the amount (shrunk when wide).
        ClientGuiEditors.TargetBatch batchEditor = widget.targetBatchEditor;
        if (batchEditor.editor.isEditing) {
            String editStr = batchEditor.getDisplayText();
            int textW = font.width(editStr);
            int boxW = Math.max(28, textW + 6);
            int boxX = x + 16 - boxW / 2;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            graphics.fill(boxX, y + 19, boxX + boxW, y + 29, 0xF00F172A);
            graphics.renderOutline(boxX, y + 19, boxW, 10, 0xFF38BDF8);
            graphics.drawString(font, editStr, boxX + (boxW - textW) / 2, y + 20, 0xFFFFFFFF, false);
            graphics.pose().popPose();
        } else if (node.hasTargetBatch()) {
            String amountStr = ClientGuiFormat.formatBatchAmount(node.getTargetBatchAmount(), isFluid);
            int textW = font.width(amountStr);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            if (widget.getLayoutBounds().targetBatchBadgeBounds.contains(mouseX, mouseY)) {
                int shownW = textW > 26 ? (int) (textW * 0.8f) : textW;
                Theme.hoverBox(graphics, x + 16 - shownW / 2 - 3, y + 19, shownW + 6, 12);
            }
            if (textW > 26) {
                graphics.pose().scale(0.8f, 0.8f, 1.0f);
                graphics.drawString(font, amountStr, (int) ((x + 16) / 0.8f - textW / 2), (int) ((y + 21) / 0.8f), 0xFFFFEE55, true);
            } else {
                graphics.drawString(font, amountStr, x + 16 - textW / 2, y + 21, 0xFFFFEE55, true);
            }
            graphics.pose().popPose();
        }

        if (node.hasTargetBatch() || batchEditor.editor.isEditing) {
            renderJunctionTimeBadge(graphics, font, graphOf(widget), node, x, y);
        }
        if (node.isLinkedJunction()) {
            renderLinkedJunctionBadge(widget, graphics, font, x, y, mouseX, mouseY);
        }
    }

    /** Badge above a junction linked to another page: link, broken link, loop, or short supply. */
    private static void renderLinkedJunctionBadge(ClientGuiCard widget, GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        CoreModelNode node = widget.node;
        String srcPageId = node.getLinkedSourcePageId();
        String srcNodeId = node.getLinkedSourceNodeId();
        CoreStoragePages.Page srcPage = (srcPageId != null && !srcPageId.isEmpty()) ? CoreStorage.PageRegistry.resolvePage(srcPageId) : null;
        CoreModelNode srcNode = (srcPage != null && srcNodeId != null) ? srcPage.graph.findNodeById(srcNodeId) : null;
        CoreSolverWorkspace.WorkspaceFlowResult flowResult = CoreSolverWorkspace.lastResult;

        String text;
        int border, bg, textCol;
        if (srcPage == null || srcNode == null) {
            text = "\u26A0 " + Component.translatable("gui.gtcalcboard.junction.badge_broken_link").getString();
            border = 0xFFEF4444;
            bg = 0xEE3B0707;
            textCol = 0xFFFCA5A5;
        } else if (flowResult != null && flowResult.isCircular(node.id)) {
            text = "\u26A0 " + Component.translatable("gui.gtcalcboard.junction.badge_circular_loop").getString();
            border = 0xFFA855F7;
            bg = 0xEE2E0854;
            textCol = 0xFFE9D5FF;
        } else {
            CoreModelGraph graph = graphOf(widget);
            double demand = graph != null ? CoreSolverBalance.Traverser.calculateTotalConnectedPortDemand(graph, node, 0, null) : 0.0;
            double effectiveDemand = graph != null ? CoreSolverBalance.Traverser.calculateTotalConnectedPortDemand(graph, node, 0, null, true) : demand;
            double alloc = node.getAllocatedInputRate();
            if (effectiveDemand > 0.0001 && alloc < effectiveDemand - 0.0001) {
                CoreModelRecipe.Stack rStack = node.getRerouteIngredient();
                text = "\u26A0 " + ClientGuiFormat.formatRate(alloc, rStack) + " / " + ClientGuiFormat.formatRate(effectiveDemand, rStack);
                border = 0xFFF97316;
                bg = 0xEE431407;
                textCol = 0xFFFED7AA;
            } else {
                text = "\uD83D\uDD17 " + (srcPage.name != null && !srcPage.name.isEmpty() ? srcPage.name : "Page");
                border = 0xFF38BDF8;
                bg = 0xEE082F49;
                textCol = 0xFFBAE6FD;
            }
        }

        int badgeW = Math.max(36, font.width(text) + 8);
        int badgeX = x + 16 - badgeW / 2;
        int badgeY = y - 13;
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, bg);
        graphics.renderOutline(badgeX, badgeY, badgeW, 11, widget.getLayoutBounds().linkedBadgeBounds.contains(mouseX, mouseY) ? 0xFFFFFFFF : border);
        graphics.drawString(font, text, badgeX + 4, badgeY + 2, textCol, false);
    }

    /** Below a junction with a target amount: time to drain it (source junction) or to fill it. */
    private static void renderJunctionTimeBadge(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelNode node, int x, int y) {
        double targetAmount = node.getTargetBatchAmount();
        String badgeStr;
        int badgeBorder;
        int textColor;
        if (isInputSourceJunction(graph, node)) {
            double drainRate = CoreSolverEta.calculateNetOutflowRate(graph, node);
            double depletionSec = CoreSolverEta.calculateDepletionTime(graph, node, targetAmount, drainRate);
            badgeStr = "DT: " + ClientGuiFormat.formatETA(depletionSec);
            badgeBorder = Double.isInfinite(depletionSec) ? 0xFF475569 : 0xFF0284C7;
            textColor = Double.isInfinite(depletionSec) ? 0xFF94A3B8 : 0xFF7DD3FC;
        } else {
            double netRate = CoreSolverEta.calculateNetInflowRate(graph, node, 0);
            double etaSec = CoreSolverEta.calculateETA(graph, node, targetAmount, netRate);
            badgeStr = "ET: " + ClientGuiFormat.formatETA(etaSec);
            badgeBorder = Double.isInfinite(etaSec) ? 0xFF7F1D1D : (netRate > 0 ? 0xFF15803D : 0xFF475569);
            textColor = Double.isInfinite(etaSec) ? 0xFFFCA5A5 : (netRate > 0 ? 0xFF86EFAC : 0xFFCBD5E1);
        }

        int textW = font.width(badgeStr);
        int badgeW = Math.max(32, textW + 6);
        int badgeX = x + 16 - badgeW / 2;
        int badgeY = y + 33;
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, 0xEE0B132B);
        graphics.renderOutline(badgeX, badgeY, badgeW, 11, badgeBorder);
        graphics.drawString(font, badgeStr, badgeX + (badgeW - textW) / 2, badgeY + 2, textColor, false);
    }

    /** A plain junction with outgoing wires and none coming in. */
    public static boolean isInputSourceJunction(CoreModelGraph graph, CoreModelNode node) {
        if (graph == null || node == null || !node.isJunction()) return false;
        if (node.isExternalSupply() || node.isInfiniteSupply() || node.isVoidSink() || node.isFixedDrain()) return false;
        boolean hasIncoming = false;
        boolean hasOutgoing = false;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            hasIncoming |= edge.toNodeId().equals(node.id);
            hasOutgoing |= edge.fromNodeId().equals(node.id);
        }
        return !hasIncoming && hasOutgoing;
    }

    /** A module's input or output pin: IN/OUT tag, ingredient, rate, one slot dot, and a remove button on hover. */
    private static void renderBoundaryPinNode(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode pin, int x, int y, int mouseX, int mouseY) {
        boolean isSelected = isNodeSelected(pin);
        boolean isHovered = widget.isPointInside(mouseX, mouseY);
        boolean isInput = pin.asBoundaryPin().direction == CoreModelPorts.BoundaryPin.PinDirection.INPUT;
        boolean isFlipped = pin.isFlipped;
        int edgeCol = isInput ? 0xFF0D9488 : 0xFFD97706;
        int textCol = isInput ? 0xFF5EEAD4 : 0xFFFCD34D;

        graphics.fill(x + 2, y + 2, x + 30, y + 30, isHovered ? (isInput ? 0xF0133E3A : 0xF03D280A) : (isInput ? 0xF00D2825 : 0xF02A1A07));
        int border = isSelected ? 0xFF00FFFF : (isHovered ? (isInput ? 0xFF2DD4BF : 0xFFFBBF24) : edgeCol);
        graphics.renderOutline(x + 2, y + 2, 28, 28, border);
        if (isSelected) {
            graphics.renderOutline(x + 1, y + 1, 30, 30, 0x8800FFFF);
        }

        String dirText = isInput ? "IN" : "OUT";
        int dirBadgeW = font.width(dirText) + 6;
        int dirBadgeX = x + 16 - dirBadgeW / 2;
        int dirBadgeY = y - 8;
        graphics.fill(dirBadgeX, dirBadgeY, dirBadgeX + dirBadgeW, dirBadgeY + 9, isInput ? 0xEE042F2E : 0xEE331B05);
        graphics.renderOutline(dirBadgeX, dirBadgeY, dirBadgeW, 9, edgeCol);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.drawString(font, dirText, dirBadgeX + 3, dirBadgeY + 1, textCol, false);
        graphics.pose().popPose();

        CoreModelRecipe.Stack stack = pin.asBoundaryPin().boundIngredient;
        if (stack == null) {
            List<CoreModelRecipe.Stack> stacks = isInput ? pin.outputs : pin.inputs;
            stack = !stacks.isEmpty() ? stacks.get(0) : null;
        }
        if (stack != null) {
            ClientRender.Ingredients.render(graphics, stack, x + 8, y + 8);
        } else {
            graphics.drawString(font, isInput ? "»" : "«", x + 13, y + 12, textCol, false);
        }

        // Rate: what flows through the wire, else the pin's own amount.
        CoreModelGraph graph = graphOf(widget);
        CoreSolver.PortFlowStats stats = graph != null ? (isInput ? graph.getOutputPortStats(pin, 0) : graph.getInputPortStats(pin, 0)) : null;
        double rate = (stats != null && stats.isConnected() && stats.connectedRate() > 0.0001)
                ? stats.connectedRate()
                : (stack != null ? stack.amount : 0.0);
        String rateStr = (isInput ? "+" : "-") + ClientGuiFormat.formatRate(rate, stack);
        int rateTextW = font.width(rateStr);
        int rateBadgeW = Math.max(26, rateTextW + 6);
        int rateBadgeX = x + 16 - rateBadgeW / 2;
        int rateBadgeY = y + 31;
        graphics.fill(rateBadgeX, rateBadgeY, rateBadgeX + rateBadgeW, rateBadgeY + 9, 0xEE0B132B);
        graphics.renderOutline(rateBadgeX, rateBadgeY, rateBadgeW, 9, edgeCol);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.drawString(font, rateStr, rateBadgeX + (rateBadgeW - rateTextW) / 2, rateBadgeY + 1,
                (stats != null && stats.isConnected() && stats.isBalanced()) ? 0xFF4ADE80 : textCol, false);
        graphics.pose().popPose();

        // An input pin feeds the module, so its slot is an output.
        if (isInput) {
            renderSmallDot(graphics, isFlipped ? x : x + 28, y, widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0);
        } else {
            renderSmallDot(graphics, isFlipped ? x + 28 : x, y, widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0);
        }

        if (isHovered) {
            int closeX = (isInput != isFlipped) ? x + 2 : x + 21;
            int closeY = y + 2;
            boolean closeHover = widget.getLayoutBounds().closeBtnBounds.contains(mouseX, mouseY);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 250);
            graphics.fill(closeX, closeY, closeX + 9, closeY + 9, closeHover ? 0xFF7F1D1D : 0xEE0F172A);
            graphics.renderOutline(closeX, closeY, 9, 9, closeHover ? 0xFFEF4444 : 0xFF475569);
            graphics.pose().scale(0.7f, 0.7f, 1.0f);
            graphics.drawString(font, "✕", (int) ((closeX + 2) / 0.7f), (int) ((closeY + 1) / 0.7f), closeHover ? 0xFFFCA5A5 : 0xFF94A3B8, false);
            graphics.pose().popPose();
        }

        ClientGuiEditors.Name nameEditor = widget.nameEditor;
        if (nameEditor != null && nameEditor.editor.isEditing) {
            String editTxt = nameEditor.getDisplayText();
            int editW = Math.max(48, font.width(editTxt) + 8);
            int editX = x + 16 - editW / 2;
            int editY = y - 24;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            graphics.fill(editX, editY, editX + editW, editY + 14, 0xF00F172A);
            graphics.renderOutline(editX, editY, editW, 14, 0xFF55FFFF);
            graphics.drawString(font, editTxt, editX + 4, editY + 3, 0xFF55FFFF, false);
            graphics.pose().popPose();
        }
    }

    /** Card texts that only change when the board changes, rebuilt after markDirty(). */
    /** What the card shows that takes work to find: its title, and each slot's dot colour and tag. Rebuilt when marked dirty. */
    public static class TextCache {

        /** A slot's dot colour, and the rate tag shown beside it when nothing is wired to it (null for none). */
        public record PortView(String tag, int pinColor) {}

        /** Left over from the old second card row. The Compat*Gui files still fill it; nothing draws it. To be removed. */
        public record Row2Button(int relX, int width, String text, int textWidth, int color, boolean isAlert, boolean isGlowing,
                                 ButtonRole role, CoreModelProps.Badge badge) {
            public enum ButtonRole { TIER, BADGE, GEN, OC, CONFIG, BANNER }
        }

        public List<Row2Button> getRow2Buttons() {
            return List.of();
        }

        private boolean dirty = true;
        private String title = "";
        private int titleColor = Theme.MUTED;
        private final Map<Integer, PortView> inputs = new java.util.HashMap<>();
        private final Map<Integer, PortView> outputs = new java.util.HashMap<>();

        public void markDirty() {
            this.dirty = true;
        }

        void update(ClientGuiCard widget, CoreModelGraph graph, CoreModelNode node) {
            if (!dirty) return;

            CoreModelRoles.CalcSnapshot snapshot = (graph != null) ? graph.getNodeSnapshot(node.id) : CoreModelRoles.CalcSnapshot.EMPTY;
            boolean hasSnapshot = snapshot != CoreModelRoles.CalcSnapshot.EMPTY;
            boolean isOperational = hasSnapshot ? snapshot.isOperational() : node.role.isOperational(graph);

            title = (!isOperational ? "⚠ " : "") + (node.isBaseNode ? "★ " : "") + node.name;
            titleColor = !isOperational ? Theme.PROBLEM : node.isBaseNode ? Theme.SELECTED : Theme.MUTED;

            inputs.clear();
            outputs.clear();
            for (int idx : node.getVisibleInputIndices()) inputs.put(idx, inputView(widget, graph, node, idx, isOperational));
            for (int idx : node.getVisibleOutputIndices()) outputs.put(idx, outputView(widget, graph, node, idx, isOperational));
            this.dirty = false;
        }

        /** A rate without its time unit, since the top bar shows the unit. */
        private static String shortAmount(double amount, CoreModelRecipe.Stack stack, boolean batch) {
            String text = batch ? ClientGuiFormat.formatRecipeBatchAmount(amount, stack) : ClientGuiFormat.formatRate(amount, stack);
            String suffix = ClientGuiFormat.getActiveTimeUnit().suffix;
            return text.endsWith(suffix) ? text.substring(0, text.length() - suffix.length()) : text;
        }

        /** Blue tag: what an unwired input still needs. Dot: green balanced, amber short, cyan looped or throttled. */
        private PortView inputView(ClientGuiCard widget, CoreModelGraph graph, CoreModelNode node, int idx, boolean isOperational) {
            CoreModelRecipe.Stack in = node.inputs.get(idx);
            boolean batch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            double amount = batch ? in.amount : widget.getInputRate(idx);
            CoreSolver.PortFlowStats stats = graph == null ? null : (batch ? graph.getBatchInputPortStats(node, idx) : graph.getInputPortStats(node, idx));
            boolean isConnected = stats != null && stats.isConnected();
            if (!isOperational) return new PortView(null, Theme.PROBLEM);
            if (!isConnected) {
                return new PortView(amount > 1e-9 ? "-" + shortAmount(amount, in, batch) : null, Theme.INPUT);
            }
            boolean buffered = !batch && CoreSolver.findConnectedBufferNode(graph, node, idx) != null;
            int pin = stats.isBalanced() ? Theme.POWER
                    : stats.isSteadyStateRecirculating() ? Theme.WIRE_FLUID
                    : stats.isInputDeficit() ? (buffered ? 0xFFFFD700 : Theme.OUTPUT)
                    : Theme.WIRE_FLUID;
            return new PortView(null, pin);
        }

        /** Amber tag: what an unwired output makes that nothing uses. Voided outputs are purple and tagged "Voided". */
        private PortView outputView(ClientGuiCard widget, CoreModelGraph graph, CoreModelNode node, int idx, boolean isOperational) {
            CoreModelRecipe.Stack out = node.outputs.get(idx);
            boolean batch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            double amount = batch ? out.amount * out.chance : widget.getOutputRate(idx);
            CoreSolver.PortFlowStats stats = graph == null ? null : (batch ? graph.getBatchOutputPortStats(node, idx) : graph.getOutputPortStats(node, idx));
            boolean isConnected = stats != null && stats.isConnected();
            if (!isOperational) return new PortView(null, Theme.PROBLEM);
            if (node.portVisibility.isOutputPortVoided(idx)) {
                return new PortView(Component.translatable("gui.gtcalcboard.voided_outputs").getString(), Theme.VOIDED);
            }
            if (!isConnected) {
                boolean makesSome = batch || amount > 1e-9;
                return new PortView(makesSome ? "+" + shortAmount(amount, out, batch) : null, makesSome ? Theme.OUTPUT : Theme.FAINT);
            }
            return new PortView(null, stats.isBalanced() ? Theme.POWER : stats.isOutputDeficit() ? Theme.OUTPUT : Theme.WIRE_FLUID);
        }
    }
}
