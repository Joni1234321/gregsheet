package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreSolver.Wiring;
import com.gtceu.calcboard.core.CoreModelNode.Anchoring;
import com.gtceu.calcboard.core.CoreModelNode.Facing;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import com.gtceu.calcboard.client.ClientGui.Theme;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
/** Draws recipe cards, junctions and module pins on the board. */
public class ClientRenderCard {
    private static final Map<ResourceLocation, ItemStack> MACHINE_ICON_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    public static ItemStack getOrCreateMachineIcon(ResourceLocation iconId) {
        if (iconId == null) return ItemStack.EMPTY;
        return MACHINE_ICON_CACHE.computeIfAbsent(iconId, CoreUtil::stackOf);
    }

    static CoreModelGraph graphOf(ClientGuiCard widget) {
        if (widget.parent != null) return widget.parent.getGraph();
        return Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.getGraph() : null;
    }

    private static boolean isNodeSelected(CoreModelNode node) { return !ClientRender.ExportScope.isActive() && Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.selectionModel.isSelected(node.id); }

    public static void render(ClientGuiCard widget, GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        CoreModelNode node = widget.node;
        Font font = Minecraft.getInstance().font;
        int x = (int) node.posX;
        int y = (int) node.posY;
        int cardW = widget.node.getCardWidth();
        int height = widget.getHeight();
        if (node.isJunction()) {
            renderJunction(widget, graphics, font, x, y, mouseX, mouseY);
            return;
        }
        boolean exporting = ClientRender.ExportScope.isActive();
        boolean isModalOpen = Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.dialogManager.isAnyModalOpen();
        double zoom = Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.zoom : ClientGuiScreen.lastZoom;
        CoreModelGraph graph = graphOf(widget);
        CoreSolver.Reason reason = graph == null ? null : CoreSolver.reason(graph, node);
        if (!exporting && (isModalOpen || zoom < 0.35)) {
            renderLOD(graphics, font, widget, x, y, cardW, height, node, reason);
            return;
        }
        boolean isOperational = node.role.isOperational(graph);
        // Hover effects only follow the mouse while it is over this card or a wire dot on its edge.
        var bounds = widget.getLayoutBounds();
        boolean isCardHovered = !exporting && bounds.isPointInside(mouseX, mouseY);
        int activeMouseX = isCardHovered ? mouseX : -9999;
        int activeMouseY = isCardHovered ? mouseY : -9999;
        TextCache textCache = widget.textCache;
        textCache.update(widget, graph, node);
        renderCardBorder(graphics, node, x, y, cardW, height, isOperational ? Toggle.ON : Toggle.OFF, isCardHovered ? Toggle.ON : Toggle.OFF, reason);
        if (reason != null) renderReason(graphics, font, node, bounds, reason);
        renderHead(widget, graphics, font, node, bounds, x, y, cardW, textCache, activeMouseX, activeMouseY);
        renderTiles(graphics, font, node, bounds, textCache, reason, activeMouseX, activeMouseY);
        renderMachine(graphics, font, node, bounds, x, cardW, activeMouseX, activeMouseY);
        renderCount(widget, graphics, font, bounds, isCardHovered ? Toggle.ON : Toggle.OFF, activeMouseX, activeMouseY, isOperational ? Toggle.ON : Toggle.OFF);
        if (!bounds.circuitIconBounds.isEmpty()) { renderCircuitIcon(graphics, font, node.getCircuitNumber(), bounds.circuitIconBounds, activeMouseX, activeMouseY); }
        if (node.portVisibility.getTotalHiddenCount() > 0) { renderHiddenPortsBadge(widget, graphics, font, node, activeMouseX, activeMouseY); }
        renderSharedTag(widget, graphics, font, mouseX, mouseY);
        widget.hiddenPortsPopup.render(graphics, mouseX, mouseY);
        if (isCardHovered) {
            boolean handleHover = widget.getLayoutBounds().resizeHandleBounds.contains(mouseX, mouseY);
            int c = handleHover ? Theme.TEXT : Theme.FAINT;
            graphics.fill(x + cardW - 5, y + height - 2, x + cardW - 2, y + height - 1, c);
            graphics.fill(x + cardW - 2, y + height - 5, x + cardW - 1, y + height - 1, c);
        }
    }

    /** The shared machine group whose tag is under the mouse, so its cards light up. Set by the tooltip pass. */
    static String hoveredSharedGroup = "";

    /** Where the shared machine tag hangs under a card, {x, y, w, h}, or null when the card has a machine of its own. */
    static int[] sharedTagBounds(ClientGuiCard widget, Font font) {
        String text = sharedTag(widget);
        return text == null ? null : new int[]{(int) widget.node.posX + 4, (int) widget.node.posY + widget.getHeight(), font.width(text) + 6, 11};
    }

    /** The shared tag's text from the card's text cache, or null when the card has a machine of its own. */
    private static String sharedTag(ClientGuiCard widget) {
        if (widget.node.properties.get(CoreModelProps.SHARED_GROUP).isEmpty()) return null;
        widget.textCache.update(widget, graphOf(widget), widget.node);
        return widget.textCache.shared;
    }

    /** "Shared 1/3 · build 2 · 90% busy": place in group, machines needed, and how busy unless always. */
    static String sharedTagText(CoreModelGraph graph, CoreModelNode node) {
        var group = graph.sharedGroup(node);
        double busy = graph.sharedBusy(group);
        long load = Math.round(CoreModelGraph.sharedLoad(busy) * 100.0);
        int build = CoreModelGraph.machinesToBuild(busy);
        return (load >= 100 ? Component.translatable("gui.gtcalcboard.shared.tag", group.indexOf(node) + 1, group.size(), build) : Component.translatable("gui.gtcalcboard.shared.tag_busy", group.indexOf(node) + 1, group.size(), build, load)).getString();
    }

    private static void renderSharedTag(ClientGuiCard widget, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        int[] b = sharedTagBounds(widget, font);
        if (b == null) return;
        boolean hover = !ClientRender.ExportScope.isActive() && mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
        if (hover) { Theme.hoverBox(graphics, b[0], b[1], b[2], b[3]); }
        else {
            graphics.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], Theme.BAR);
            graphics.renderOutline(b[0], b[1], b[2], b[3], Theme.CARD_LINE);
        }
        graphics.drawString(font, sharedTag(widget), b[0] + 3, b[1] + 2, hover ? Theme.TEXT : Theme.MUTED, false);
    }

    /** Card with a 1px edge whose corner pixels are cut, and a soft shadow down and to the right. A top line marks modules, generators, fusion and the Balance target; a stopped machine's edge is red, and a dead loop's pulses. */
    private static void renderCardBorder(GuiGraphics graphics, CoreModelNode node, int x, int y, int cardW, int height, Toggle isOperational, Toggle hovered, CoreSolver.Reason reason) {
        graphics.fill(x + 2, y + height, x + cardW, y + height + 2, 0x55000000);
        graphics.fill(x + cardW, y + 2, x + cardW + 2, y + height, 0x55000000);
        graphics.fill(x + 1, y + 1, x + cardW - 1, y + height - 1, isOperational == Toggle.ON ? Theme.CARD : Theme.PROBLEM_FILL);
        int accent = node.anchoring == Anchoring.ANCHOR ? Theme.SELECTED : node.isModule() ? Theme.MODULE : node.isFusion() ? Theme.FUSION : node.isGenerator() ? Theme.POWER : 0;
        if (accent != 0) graphics.fill(x + 1, y + 1, x + cardW - 1, y + 3, accent);
        int outline;
        if (isNodeSelected(node)) {
            outline = Theme.SELECTED;
            cutOutline(graphics, x - 1, y - 1, x + cardW + 1, y + height + 1, Theme.alpha(Theme.SELECTED, 0x88));
        } else if (Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.summaryOverlay.highlightIds.contains(node.id) || !hoveredSharedGroup.isEmpty() && hoveredSharedGroup.equals(node.properties.get(CoreModelProps.SHARED_GROUP))) {
            // Lit up by the Overview row or the shared machine tag under the mouse.
            outline = Theme.TEXT;
            cutOutline(graphics, x - 1, y - 1, x + cardW + 1, y + height + 1, Theme.alpha(Theme.TEXT, 0x88));
        }
        else if (isOperational == Toggle.OFF || reason != null && reason.kind() != CoreSolver.Reason.Kind.SHORT) { outline = Theme.PROBLEM; }
        else { outline = hovered == Toggle.ON ? Theme.HOVER_LINE : Theme.CARD_LINE; }
        cutOutline(graphics, x, y, x + cardW, y + height, outline);
        if (reason != null && reason.kind() == CoreSolver.Reason.Kind.DEAD_LOOP) cutOutline(graphics, x - 2, y - 2, x + cardW + 2, y + height + 2, Theme.alpha(Theme.PROBLEM, pulse()));
    }

    /** A dead loop's outline alpha, rising and falling about every 1.6 s; steady in an image export. */
    private static int pulse() { return ClientRender.ExportScope.isActive() ? 0xFF : 0x40 + (int) (0xBF * (0.5 + 0.5 * Math.sin(System.currentTimeMillis() / 250.0))); }
    /** The reason bar's colour: amber when short, red when stopped. */
    static int reasonColor(CoreSolver.Reason reason) { return reason.kind() == CoreSolver.Reason.Kind.SHORT ? Theme.OUTPUT : Theme.PROBLEM; }

    /** The bar along the foot, "62% · short Iron Dust". The input tile it names is tinted by renderTile. */
    private static void renderReason(GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.Bounds bounds, CoreSolver.Reason reason) {
        int color = reasonColor(reason);
        var bar = bounds.reasonBarBounds;
        if (bar.isEmpty()) return;
        graphics.fill(bar.x() + 1, bar.y(), bar.x() + bar.width() - 1, bar.y() + bar.height() - 1, Theme.alpha(color, 0x30));
        graphics.fill(bar.x() + 1, bar.y(), bar.x() + bar.width() - 1, bar.y() + 1, Theme.alpha(color, 0x99));
        graphics.drawString(font, fit(font, reason.text(node), bar.width() - 8), bar.x() + 4, bar.y() + 2, color, false);
    }

    /** Text cut with ".." to fit the room. */
    static String fit(Font font, String text, int room) { return font.width(text) <= room ? text : font.plainSubstrByWidth(text, Math.max(0, room - font.width(".."))) + ".."; }
    /** Where the name starts in the head row, right of the menu button. */
    static final int NAME_X = 20;

    /** The head row: the menu button, the name with a ▾ (click to pick another machine) or the name editor, and the tier label at the right. */
    private static void renderHead(ClientGuiCard widget, GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.Bounds b, int x, int y, int cardW, TextCache textCache, int mx, int my) {
        var menu = b.menuBtnBounds;
        boolean menuHover = menu.contains(mx, my);
        if (menuHover) Theme.hoverBox(graphics, menu.x(), menu.y(), menu.width(), menu.height());
        if (!ClientRender.ExportScope.isActive() && ClientTutorial.INSTANCE.isNodeMenuGlowing(node.id)) { graphics.renderOutline(menu.x() - 1, menu.y() - 1, menu.width() + 2, menu.height() + 2, ClientTutorial.getGlowBorderColor(Theme.SELECTED)); }
        for (int i = 0; i < 3; i++) graphics.fill(menu.x() + 3, menu.y() + 3 + 3 * i, menu.x() + menu.width() - 3, menu.y() + 4 + 3 * i, menuHover ? Theme.TEXT : Theme.MUTED);
        int right = x + cardW - 4;
        if (ClientGuiLayout.showsTier(node)) { right -= ClientGui.TierLabel.draw(graphics, node.getTargetTier(), right - ClientGui.TierLabel.width(node.getTargetTier()), y + 4) + 4; }
        ClientGuiEditors.Name nameEditor = widget.nameEditor;
        if (nameEditor.editor.isEditing == Toggle.ON) {
            graphics.fill(x + NAME_X - 2, y + 3, right, y + 15, Theme.BAR);
            graphics.renderOutline(x + NAME_X - 2, y + 3, right - x - NAME_X + 2, 12, Theme.SELECTED);
            var editor = nameEditor.editor;
            if (editor.hasSelection()) { drawSelectedText(graphics, font, editor.getText(), editor.getSelectionStart(), editor.getSelectionEnd(), x + NAME_X, y + 4, y + 14, y + 5); }
            else { graphics.drawString(font, nameEditor.getDisplayText(), x + NAME_X, y + 5, Theme.TEXT, false); }
            return;
        }
        var name = b.nameBtnBounds;
        boolean nameHover = name.contains(mx, my);
        if (nameHover) Theme.hoverBox(graphics, name.x(), name.y(), name.width(), name.height());
        int room = name.isEmpty() ? right - x - NAME_X : name.width() - 14;
        String title = textCache.title;
        int bracket = title.indexOf(" (");
        if (font.width(title) > room && bracket > 0) title = title.substring(0, bracket);
        title = fit(font, title, room);
        graphics.drawString(font, title, x + NAME_X, y + 5, nameHover ? Theme.TEXT : textCache.titleColor, false);
        if (name.isEmpty()) return;
        int ax = x + NAME_X + font.width(title) + 4, color = nameHover ? Theme.TEXT : Theme.FAINT;
        for (int r = 0; r < 3; r++) graphics.fill(ax + r, y + 8 + r, ax + 5 - r, y + 9 + r, color);
    }

    /** Draws the editor text with its selection highlighted. */
    private static void drawSelectedText(GuiGraphics graphics, Font font, String fullTxt, int selStart, int selEnd, int textX, int selTop, int selBottom, int textY) {
        int beforeW = font.width(fullTxt.substring(0, selStart));
        int selW = font.width(fullTxt.substring(selStart, selEnd));
        graphics.fill(textX + beforeW, selTop, textX + beforeW + selW, selBottom, Theme.alpha(Theme.INPUT, 0x66));
        graphics.drawString(font, fullTxt, textX, textY, Theme.TEXT, false);
    }

    /** A 12px square button with one symbol. */
    private static void smallButton(GuiGraphics graphics, Font font, ClientGuiLayout.Bounds.RectBounds b, String symbol, int mx, int my, int color, Toggle on) {
        if (b.isEmpty()) return;
        boolean hover = b.contains(mx, my);
        graphics.fill(b.x(), b.y(), b.x() + b.width(), b.y() + b.height(), on == Toggle.ON ? Theme.alpha(color, 0x40) : hover ? Theme.ROW_HOVER : Theme.BAR);
        graphics.renderOutline(b.x(), b.y(), b.width(), b.height(), hover || on == Toggle.ON ? color : Theme.SLOT_LINE);
        graphics.drawString(font, symbol, b.x() + (b.width() - font.width(symbol) + 1) / 2, b.y() + 2, hover || on == Toggle.ON ? color : Theme.MUTED, false);
    }

    /** The machine, drawn twice the size of an item. A module shows its main output, or its symbol when it makes nothing. */
    private static void renderMachine(GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.Bounds bounds, int x, int cardW, int mx, int my) {
        int iconY = bounds.countBoxBounds.y() - 34;
        int iconX = x + (cardW - 32) / 2;
        ItemStack stack = node.isModule() ? CoreSolverModules.main(node.outputs).map(s -> s.isFluid() ? ItemStack.EMPTY : getOrCreateMachineIcon(s.id)).orElse(ItemStack.EMPTY) : getOrCreateMachineIcon(node.getMachineIcon());
        if (bounds.machineIconBounds.contains(mx, my)) Theme.hoverBox(graphics, iconX - 2, iconY - 2, 36, 36);
        if (ClientTutorial.INSTANCE.isMachineIconGlowing(node.id)) { graphics.renderOutline(iconX - 2, iconY - 2, 36, 36, ClientTutorial.getGlowBorderColor(Theme.SELECTED)); }
        graphics.pose().pushPose();
        graphics.pose().translate(iconX, iconY, 0);
        graphics.pose().scale(2.0f, 2.0f, 1.0f);
        if (!stack.isEmpty()) { ClientRender.Ingredients.renderItemStack(graphics, stack, 0, 0); }
        else {
            String symbol = node.isModule() ? "▦" : "?";
            graphics.drawString(font, symbol, 8 - font.width(symbol) / 2, 4, node.isModule() ? Theme.MODULE : Theme.FAINT, false);
        }
        graphics.pose().popPose();
    }

    /** The machine count, large, with - and + beside it on hover. Click to type a count, scroll to change it. */
    private static void renderCount(ClientGuiCard widget, GuiGraphics graphics, Font font, ClientGuiLayout.Bounds bounds, Toggle isCardHovered, int mx, int my, Toggle isOperational) {
        ClientGuiEditors.Count countEditor = widget.countEditor;
        var box = bounds.countBoxBounds;
        if (countEditor.editor.isEditing == Toggle.ON) {
            graphics.fill(box.x(), box.y(), box.x() + box.width(), box.y() + box.height(), Theme.BAR);
            graphics.renderOutline(box.x(), box.y(), box.width(), box.height(), Theme.SELECTED);
            var editor = countEditor.editor;
            String text = countEditor.getDisplayText();
            int textX = box.x() + (box.width() - font.width(text)) / 2;
            if (editor != null && editor.hasSelection()) { drawSelectedText(graphics, font, editor.getText(), editor.getSelectionStart(), editor.getSelectionEnd(), textX, box.y() + 2, box.y() + 12, box.y() + 3); }
            else { graphics.drawString(font, text, textX, box.y() + 3, Theme.TEXT, false); }
            return;
        }
        if (box.contains(mx, my)) Theme.hoverBox(graphics, box.x(), box.y(), box.width(), box.height());
        String text = "×" + countEditor.getDisplayText();
        graphics.pose().pushPose();
        graphics.pose().translate(box.x() + box.width() / 2.0f, box.y() + box.height() / 2.0f, 0);
        float scale = ClientGui.crisp(graphics, bounds.countScale);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawString(font, text, -font.width(text) / 2, -4, isOperational == Toggle.ON ? Theme.TEXT : Theme.PROBLEM, false);
        graphics.pose().popPose();
        if (isCardHovered == Toggle.ON) {
            smallButton(graphics, font, bounds.countMinusBtnBounds, "-", mx, my, Theme.TEXT, Toggle.OFF);
            smallButton(graphics, font, bounds.countPlusBtnBounds, "+", mx, my, Theme.TEXT, Toggle.OFF);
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
        if (bounds.contains(mouseX, mouseY)) { graphics.renderOutline(cx - 1, cy - 1, bounds.width() + 2, bounds.height() + 2, Theme.HOVER_LINE); }
    }

    /** The slot tiles down both edges, each with its wire dot on the card edge, and the power tile when it is no slot. */
    private static void renderTiles(GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.Bounds bounds, TextCache textCache, CoreSolver.Reason reason, int mx, int my) {
        var power = bounds.powerTileBounds;
        if (!power.isEmpty() && bounds.findPort(Side.INPUT, node.powerSlot()) == null) powerTile(graphics, font, node, power, textCache, Theme.alpha(Theme.WIRE_POWER, 0x88));
        for (var port : bounds.ports(Side.INPUT)) renderTile(graphics, font, node, port, textCache, reason, mx, my);
        for (var port : bounds.ports(Side.OUTPUT)) renderTile(graphics, font, node, port, textCache, reason, mx, my);
    }

    /**
     * A slot tile like GTNH Planner's: the item at the outer edge, the rate big and the name small beside it. Unwired inputs are tinted blue and
     * unwired outputs amber, a voided output says so in purple, and the input a slow machine's reason names gets the reason's colour.
     */
    private static void renderTile(GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.Bounds.PortBounds port, TextCache textCache, CoreSolver.Reason reason, int mx, int my) {
        int idx = port.portIndex();
        Side side = port.side();
        boolean exporting = ClientRender.ExportScope.isActive();
        boolean glowing = !exporting && ClientTutorial.INSTANCE.isPortGlowing(node.id, side, idx);
        boolean selected = !exporting && Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.selectionModel.isPortSelected(node.id, side, idx);
        TextCache.PortView view = (side == Side.INPUT ? textCache.inputs : textCache.outputs).get(idx);
        var t = port.slotBounds();
        Toggle iconLeft = port.anchorX() <= t.x() ? Toggle.ON : Toggle.OFF;
        boolean power = side == Side.INPUT && idx == node.powerSlot();
        int tint = power ? Theme.WIRE_POWER : view != null ? view.tint() : 0;
        int edge = selected ? Theme.SELECTED : glowing ? ClientTutorial.getGlowBorderColor(Theme.SELECTED) : port.hitBox().contains(mx, my) ? Theme.HOVER_LINE : tint != 0 ? Theme.alpha(tint, 0x88) : Theme.SLOT_LINE;
        if (power) { powerTile(graphics, font, node, t, textCache, edge); }
        else {
            tileBox(graphics, t, tint, edge);
            CoreModelRecipe.Stack stack = (side == Side.INPUT ? node.inputs : node.outputs).get(idx);
            int ix = iconLeft == Toggle.ON ? t.x() + 4 : t.x() + t.width() - 20, iy = t.y() + 4;
            ClientRender.Ingredients.render(graphics, stack, ix, iy);
            if (side == Side.INPUT && stack.hasAlternatives()) { renderAlternativeBadge(graphics, font, ix, iy); }
            if (view != null) tileText(graphics, font, t, iconLeft, view.rate(), view.rateColor(), view.name(), view.nameColor());
        }
        if (reason != null && side == Side.INPUT && reason.port() == idx) {
            int color = reasonColor(reason);
            graphics.fill(t.x() + 1, t.y() + 1, t.x() + t.width() - 1, t.y() + t.height() - 1, Theme.alpha(color, 0x26));
            graphics.fill(iconLeft == Toggle.ON ? t.x() : t.x() + t.width() - 2, t.y() + 1, iconLeft == Toggle.ON ? t.x() + 2 : t.x() + t.width(), t.y() + t.height() - 1, color);
        }
        int ax = Math.round(port.anchorX()), ay = Math.round(port.anchorY());
        graphics.fill(ax - 3, ay - 3, ax + 3, ay + 3, Theme.CANVAS);
        graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, port.hitBox().contains(mx, my) ? Theme.TEXT : view != null ? view.pinColor() : Theme.WIRE_ITEM);
    }

    /** A tile's dark box with its corner pixels cut, so it reads as rounded; tinted when tint is not 0. */
    private static void tileBox(GuiGraphics graphics, ClientGuiLayout.Bounds.RectBounds t, int tint, int edge) {
        int l = t.x(), r = t.x() + t.width(), top = t.y(), bottom = t.y() + t.height();
        graphics.fill(l + 1, top + 1, r - 1, bottom - 1, Theme.SLOT);
        if (tint != 0) graphics.fill(l + 1, top + 1, r - 1, bottom - 1, Theme.alpha(tint, 0x1E));
        cutOutline(graphics, l, top, r, bottom, edge);
    }

    /** A 1px edge without its corner pixels, so the box reads as rounded in the pixel style. */
    private static void cutOutline(GuiGraphics graphics, int l, int top, int r, int bottom, int edge) {
        graphics.fill(l + 1, top, r - 1, top + 1, edge);
        graphics.fill(l + 1, bottom - 1, r - 1, bottom, edge);
        graphics.fill(l, top + 1, l + 1, bottom - 1, edge);
        graphics.fill(r - 1, top + 1, r, bottom - 1, edge);
    }

    /** The big line and the small line (drawn at 3/4 size) beside the icon, cut to fit, set against the icon's side. */
    private static void tileText(GuiGraphics graphics, Font font, ClientGuiLayout.Bounds.RectBounds t, Toggle iconLeft, String big, int bigColor, String small, int smallColor) {
        int room = t.width() - 27, textX = iconLeft == Toggle.ON ? t.x() + 23 : t.x() + t.width() - 23;
        String line = fit(font, big, room);
        graphics.drawString(font, line, iconLeft == Toggle.ON ? textX : textX - font.width(line), t.y() + 3, bigColor, false);
        graphics.pose().pushPose();
        graphics.pose().translate(textX, t.y() + 14, 0);
        float scale = ClientGui.crisp(graphics, 0.75f);
        graphics.pose().scale(scale, scale, 1.0f);
        String under = fit(font, small, (int) (room / scale));
        graphics.drawString(font, under, iconLeft == Toggle.ON ? 0 : -font.width(under), 0, smallColor, false);
        graphics.pose().popPose();
    }

    private static final String[] BOLT = {"....XX", "...XX.", "..XX..", ".XXXXX", "XXXXX.", "..XX..", ".XX...", "XX...."};

    /** The power tile, last on the input side like GTNH Planner's: a yellow bolt, "128 EU/t" over "Power · 4A", the steam it burns, or for a generator the EU it makes over its steam. */
    private static void powerTile(GuiGraphics graphics, Font font, CoreModelNode node, ClientGuiLayout.Bounds.RectBounds t, TextCache textCache, int edge) {
        tileBox(graphics, t, Theme.WIRE_POWER, edge);
        Toggle iconLeft = node.facing == Facing.NORMAL ? Toggle.ON : Toggle.OFF;
        int sx = iconLeft == Toggle.ON ? t.x() + 4 : t.x() + t.width() - 20, sy = t.y() + 4;
        graphics.fill(sx, sy, sx + 16, sy + 16, Theme.alpha(Theme.WIRE_POWER, 0x30));
        graphics.fill(sx + 1, sy + 1, sx + 15, sy + 15, Theme.SLOT);
        graphics.renderOutline(sx, sy, 16, 16, Theme.WIRE_POWER);
        for (int r = 0; r < BOLT.length; r++) { for (int c = 0; c < 6; c++) if (BOLT[r].charAt(c) == 'X') graphics.fill(sx + 5 + c, sy + 4 + r, sx + 6 + c, sy + 5 + r, Theme.WIRE_POWER); }
        tileText(graphics, font, t, iconLeft, textCache.power, textCache.powerColor, textCache.powerNote, Theme.MUTED);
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
        graphics.fill(bx, by, bx + 9, by + 9, Theme.BAR);
        graphics.renderOutline(bx, by, 9, 9, Theme.CARD_LINE);
        graphics.drawString(font, "⟲", bx + 2, by, Theme.TEXT, false);
        graphics.pose().popPose();
    }

    /** Zoomed far out or behind a dialog: only the machine and its count, the wire dots, and a slow machine's reason as a tint and a solid foot bar. */
    private static void renderLOD(GuiGraphics graphics, Font font, ClientGuiCard widget, int x, int y, int cardW, int height, CoreModelNode node, CoreSolver.Reason reason) {
        graphics.fill(x, y, x + cardW, y + height, Theme.CARD);
        if (reason != null) {
            graphics.fill(x, y, x + cardW, y + height, Theme.alpha(reasonColor(reason), 0x30));
            graphics.fill(x + 1, y + height - 11, x + cardW - 1, y + height - 1, reasonColor(reason));
        }
        graphics.renderOutline(x, y, cardW, height, isNodeSelected(node) ? Theme.SELECTED : reason != null && reason.kind() != CoreSolver.Reason.Kind.SHORT ? Theme.PROBLEM : Theme.CARD_LINE);
        if (reason != null && reason.kind() == CoreSolver.Reason.Kind.DEAD_LOOP) graphics.renderOutline(x - 2, y - 2, cardW + 4, height + 4, Theme.alpha(Theme.PROBLEM, pulse()));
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
        for (int idx : node.getVisibleInputIndices()) lodDot(graphics, bounds.findPort(Side.INPUT, idx));
        for (int idx : node.getVisibleOutputIndices()) lodDot(graphics, bounds.findPort(Side.OUTPUT, idx));
    }

    private static void lodDot(GuiGraphics graphics, ClientGuiLayout.Bounds.PortBounds port) {
        if (port == null) return;
        int ax = Math.round(port.anchorX()), ay = Math.round(port.anchorY());
        graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, Theme.WIRE_ITEM);
    }

    private static void renderSmallDot(GuiGraphics graphics, int dotX, int y, Toggle hover) {
        graphics.fill(dotX - 1, y + 13, dotX + 5, y + 19, Theme.CANVAS);
        graphics.fill(dotX, y + 14, dotX + 4, y + 18, hover == Toggle.ON ? Theme.TEXT : Theme.WIRE_ITEM);
    }

    /** Small rate text centred above a junction. */
    private static void renderSmallRate(GuiGraphics graphics, Font font, String rateStr, int x, int y, int color) {
        int rw = font.width(rateStr);
        graphics.pose().pushPose();
        graphics.pose().translate(x + 16, y + 1, 200);
        float scale = ClientGui.crisp(graphics, 0.7f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawString(font, rateStr, -rw / 2, 0, color, true);
        graphics.pose().popPose();
    }

    private static void renderJunction(ClientGuiCard widget, GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        CoreModelNode node = widget.node;
        if (node.isSupplyTile()) {
            renderSupplyTile(widget, graphics, font, x, y, mouseX, mouseY);
            return;
        }
        boolean isSelected = isNodeSelected(node);
        boolean isHovered = widget.isPointInside(mouseX, mouseY);
        Facing facing = node.facing;
        graphics.fill(x + 2, y + 2, x + 30, y + 30, isHovered ? Theme.ROW_HOVER : Theme.CARD);
        // Border by role, with a fainter second ring. Plain junctions have neither.
        boolean isGlow = ClientTutorial.INSTANCE.isJunctionGlowing(node.id);
        boolean marked = isSelected || node.anchoring == Anchoring.ANCHOR;
        int accent = isGlow ? ClientTutorial.getGlowBorderColor(Theme.SELECTED) : marked ? Theme.SELECTED : node.isVoidSink() ? Theme.VOIDED : node.isFixedDrain() ? Theme.OUTPUT : node.isInfiniteSupply() || node.isExternalSupply() ? Theme.INPUT : 0;
        graphics.renderOutline(x + 2, y + 2, 28, 28, accent != 0 ? accent : isHovered ? Theme.HOVER_LINE : Theme.CARD_LINE);
        if (accent != 0) graphics.renderOutline(x + 1, y + 1, 30, 30, Theme.alpha(accent, isGlow ? 0xFF : marked ? 0x88 : 0x44));
        CoreModelRecipe.Stack stack = !node.inputs.isEmpty() ? node.inputs.get(0) : null;
        boolean isFluid = stack != null && stack.isFluid();
        if (node.isInfiniteSupply()) {
            graphics.fill(x + 19, y + 1, x + 31, y + 10, Theme.BAR);
            graphics.renderOutline(x + 19, y + 1, 12, 9, Theme.INPUT);
            graphics.drawString(font, "∞", x + 22, y + 1, Theme.INPUT, false);
        } else if (node.isVoidSink()) {
            graphics.fill(x + 13, y + 1, x + 31, y + 10, Theme.BAR);
            graphics.renderOutline(x + 13, y + 1, 18, 9, Theme.VOIDED);
            graphics.drawString(font, "VOID", x + 15, y + 1, Theme.VOIDED, false);
        }
        else if (node.isFixedDrain()) { renderSmallRate(graphics, font, "-" + ClientGuiFormat.formatRate(node.getExternalDrainRate(), isFluid ? Toggle.ON : Toggle.OFF), x, y, Theme.OUTPUT); }
        else if (node.isExternalSupply()) { renderSmallRate(graphics, font, "+" + ClientGuiFormat.formatRate(node.getExternalSupplyRate(), isFluid ? Toggle.ON : Toggle.OFF), x, y, Theme.INPUT); }
        if (node.anchoring == Anchoring.ANCHOR) {
            graphics.fill(x + 1, y + 21, x + 11, y + 31, Theme.BAR);
            graphics.renderOutline(x + 1, y + 21, 10, 10, Theme.SELECTED);
            graphics.drawString(font, "⌖", x + 3, y + 22, Theme.SELECTED, false);
        }
        renderSmallDot(graphics, facing == Facing.FLIPPED ? x + 28 : x, y, widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0 ? Toggle.ON : Toggle.OFF);
        renderSmallDot(graphics, facing == Facing.FLIPPED ? x : x + 28, y, widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0 ? Toggle.ON : Toggle.OFF);
        if (stack != null) { ClientRender.Ingredients.render(graphics, stack, x + 8, y + 8); }
        else { graphics.drawString(font, facing == Facing.FLIPPED ? "⬅" : "➔", x + 12, y + 12, Theme.MUTED, false); }
        renderTargetAmount(widget, graphics, font, x + 16, y + 19, mouseX, mouseY);
        if (node.isLinkedJunction()) { renderLinkedJunctionBadge(widget, graphics, font, x, y, mouseX, mouseY); }
    }

    /**
     * A source or sink junction as one slot tile, like GTNH Planner's non-recipe nodes: the item at its wire's edge, the rate that flows over it,
     * its mark at the far end (∞, "= 0.5/s", "Void", "Drain 1/s") and the item's name. Sources are tinted blue like unwired inputs, drains amber, voids purple.
     */
    private static void renderSupplyTile(ClientGuiCard widget, GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        CoreModelNode node = widget.node;
        var bounds = widget.getLayoutBounds();
        var t = bounds.cardBounds;
        var port = bounds.ports(node.getSupplyMode().getTile()).get(0);
        boolean selected = isNodeSelected(node);
        int tint = node.isVoidSink() ? Theme.VOIDED : node.isFixedDrain() ? Theme.OUTPUT : Theme.INPUT;
        int edge = ClientTutorial.INSTANCE.isJunctionGlowing(node.id) ? ClientTutorial.getGlowBorderColor(Theme.SELECTED) : selected || node.anchoring == Anchoring.ANCHOR ? Theme.SELECTED : !ClientRender.ExportScope.isActive() && t.contains(mouseX, mouseY) ? Theme.HOVER_LINE : Theme.alpha(tint, 0x88);
        if (selected) graphics.renderOutline(x - 1, y - 1, t.width() + 2, t.height() + 2, Theme.alpha(Theme.SELECTED, 0x88));
        graphics.fill(x + 1, y + 1, x + t.width() - 1, y + t.height() - 1, Theme.CARD);
        tileBox(graphics, t, tint, edge);
        CoreModelRecipe.Stack stack = node.getJunctionIngredient();
        CoreModelGraph graph = graphOf(widget);
        Toggle iconLeft = port.anchorX() <= x ? Toggle.ON : Toggle.OFF;
        int iy = y + (t.height() - 24) / 2;
        ClientRender.Ingredients.render(graphics, stack, iconLeft == Toggle.ON ? x + 4 : x + t.width() - 20, iy + 4);
        String mark = switch (node.getSupplyMode()) {
            case INFINITE -> "∞";
            case FIXED_RATE -> "= " + ClientGuiFormat.formatRate(node.getExternalSupplyRate(), stack);
            case VOID_SINK -> text("gui.gtcalcboard.junction.tile_void");
            default -> text("gui.gtcalcboard.junction.tile_drain", ClientGuiFormat.formatRate(node.getExternalDrainRate(), stack));
        };
        int markW = font.width(mark) * 3 / 4 + 4;
        graphics.pose().pushPose();
        graphics.pose().translate(iconLeft == Toggle.ON ? x + t.width() - markW : x + 4, iy + 4, 0);
        graphics.pose().scale(0.75f, 0.75f, 1.0f);
        graphics.drawString(font, mark, 0, 0, tint, false);
        graphics.pose().popPose();
        tileText(graphics, font, new ClientGuiLayout.Bounds.RectBounds(iconLeft == Toggle.ON ? x : x + markW, iy, t.width() - markW, 24), iconLeft, ClientGuiFormat.formatRate(graph == null ? 0.0 : CoreSolver.tileFlow(graph, node), stack), Theme.TEXT, stack.getDisplayName(), Theme.MUTED);
        int ax = Math.round(port.anchorX()), ay = Math.round(port.anchorY());
        graphics.fill(ax - 3, ay - 3, ax + 3, ay + 3, Theme.CANVAS);
        graphics.fill(ax - 2, ay - 2, ax + 2, ay + 2, port.hitBox().contains(mouseX, mouseY) ? Theme.TEXT : tint);
        renderTargetAmount(widget, graphics, font, x + t.width() / 2, y + t.height() + 1, mouseX, mouseY);
    }

    /** A junction's target amount centred on cx from by down: the inline editor, or the amount (shrunk when wide), and under it the time to fill or drain it. */
    private static void renderTargetAmount(ClientGuiCard widget, GuiGraphics graphics, Font font, int cx, int by, int mouseX, int mouseY) {
        CoreModelNode node = widget.node;
        boolean isFluid = !node.inputs.isEmpty() && node.inputs.get(0).isFluid();
        ClientGuiEditors.TargetBatch batchEditor = widget.targetBatchEditor;
        if (batchEditor.editor.isEditing == Toggle.ON) {
            String editStr = batchEditor.getDisplayText();
            int textW = font.width(editStr);
            int boxW = Math.max(28, textW + 6);
            int boxX = cx - boxW / 2;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            graphics.fill(boxX, by, boxX + boxW, by + 10, Theme.BAR);
            graphics.renderOutline(boxX, by, boxW, 10, Theme.SELECTED);
            graphics.drawString(font, editStr, boxX + (boxW - textW) / 2, by + 1, Theme.TEXT, false);
            graphics.pose().popPose();
        } else if (node.hasTargetBatch()) {
            String amountStr = ClientGuiFormat.formatBatchAmount(node.getTargetBatchAmount(), isFluid ? Toggle.ON : Toggle.OFF);
            int textW = font.width(amountStr);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            if (widget.getLayoutBounds().targetBatchBadgeBounds.contains(mouseX, mouseY)) {
                int shownW = textW > 26 ? (int) (textW * 0.8f) : textW;
                Theme.hoverBox(graphics, cx - shownW / 2 - 3, by, shownW + 6, 12);
            }
            if (textW > 26) {
                graphics.pose().scale(0.8f, 0.8f, 1.0f);
                graphics.drawString(font, amountStr, (int) (cx / 0.8f - textW / 2), (int) ((by + 2) / 0.8f), Theme.TEXT, true);
            }
            else { graphics.drawString(font, amountStr, cx - textW / 2, by + 2, Theme.TEXT, true); }
            graphics.pose().popPose();
        }
        if (node.hasTargetBatch() || batchEditor.editor.isEditing == Toggle.ON) { renderJunctionTimeBadge(graphics, font, graphOf(widget), node, cx, by + 14); }
    }

    /** Badge above a junction linked to another page: link, broken link, loop, or short supply. */
    private static void renderLinkedJunctionBadge(ClientGuiCard widget, GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        CoreModelNode node = widget.node;
        String srcPageId = node.getLinkedSourcePageId();
        String srcNodeId = node.getLinkedSourceNodeId();
        CoreStoragePages.Page srcPage = (!blank(srcPageId)) ? CoreStorage.PageRegistry.resolvePage(srcPageId) : null;
        CoreModelNode srcNode = (srcPage != null && srcNodeId != null) ? srcPage.graph.findNodeById(srcNodeId) : null;
        CoreSolverWorkspace.WorkspaceFlowResult flowResult = CoreSolverWorkspace.lastResult;
        String text;
        int color = Theme.PROBLEM;
        if (srcPage == null || srcNode == null) { text = "\u26A0 " + text("gui.gtcalcboard.junction.badge_broken_link"); }
        else if (flowResult != null && flowResult.isCircular(node.id)) { text = "\u26A0 " + text("gui.gtcalcboard.junction.badge_circular_loop"); }
        else {
            CoreModelGraph graph = graphOf(widget);
            double demand = graph != null ? CoreSolver.portDemand(graph, node, 0, RateBasis.NOMINAL) : 0.0;
            double effectiveDemand = graph != null ? CoreSolver.portDemand(graph, node, 0, RateBasis.EFFECTIVE) : demand;
            double alloc = node.getAllocatedInputRate();
            if (effectiveDemand > EPS && alloc < effectiveDemand - EPS) {
                CoreModelRecipe.Stack rStack = node.getJunctionIngredient();
                text = "\u26A0 " + ClientGuiFormat.formatRate(alloc, rStack) + " / " + ClientGuiFormat.formatRate(effectiveDemand, rStack);
            } else {
                text = (!blank(srcPage.name)) ? srcPage.name : "Page";
                color = Theme.MUTED;
            }
        }
        int badgeW = Math.max(36, font.width(text) + 8);
        int badgeX = x + 16 - badgeW / 2;
        int badgeY = y - 13;
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, Theme.BAR);
        graphics.renderOutline(badgeX, badgeY, badgeW, 11, widget.getLayoutBounds().linkedBadgeBounds.contains(mouseX, mouseY) ? Theme.TEXT : color == Theme.PROBLEM ? color : Theme.CARD_LINE);
        graphics.drawString(font, text, badgeX + 4, badgeY + 2, color, false);
    }

    /** Below a junction with a target amount: time to drain it (source junction) or to fill it. */
    private static void renderJunctionTimeBadge(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelNode node, int cx, int badgeY) {
        double targetAmount = node.getTargetBatchAmount();
        String badgeStr;
        int color;
        if (isInputSourceJunction(graph, node)) {
            double drainRate = CoreSolverSummary.Eta.calculateNetOutflowRate(graph, node);
            double depletionSec = CoreSolverSummary.Eta.calculateDepletionTime(graph, node, targetAmount, drainRate);
            badgeStr = "DT: " + ClientGuiFormat.formatETA(depletionSec);
            color = Double.isInfinite(depletionSec) ? Theme.MUTED : Theme.TEXT;
        } else {
            double netRate = CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0);
            double etaSec = CoreSolverSummary.Eta.calculateETA(graph, node, targetAmount, netRate);
            badgeStr = "ET: " + ClientGuiFormat.formatETA(etaSec);
            color = Double.isInfinite(etaSec) ? Theme.PROBLEM : netRate > 0 ? Theme.POWER : Theme.MUTED;
        }
        int textW = font.width(badgeStr);
        int badgeW = Math.max(32, textW + 6);
        int badgeX = cx - badgeW / 2;
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, Theme.BAR);
        graphics.renderOutline(badgeX, badgeY, badgeW, 11, Theme.CARD_LINE);
        graphics.drawString(font, badgeStr, badgeX + (badgeW - textW) / 2, badgeY + 2, color, false);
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

    /** Card parts that take work to find (title, shared tag, tile texts). Rebuilt when marked dirty. */
    public static class TextCache {
        /** A tile's rate and name lines, its tint (0 for none: wired, or nothing to show) and its wire dot colour. */
        public record PortView(String rate, int rateColor, String name, int nameColor, int tint, int pinColor) {}
        private Toggle dirty = Toggle.ON;
        private String title = "";
        private int titleColor = Theme.MUTED;
        private String shared;
        /** The power tile's lines: "128 EU/t" or the steam rate, and "Power · 4A" or the steam's name. */
        private String power = "", powerNote = "";
        private int powerColor = Theme.WIRE_POWER;
        private final Map<Integer, PortView> inputs = new java.util.HashMap<>();
        private final Map<Integer, PortView> outputs = new java.util.HashMap<>();
        public void markDirty() { this.dirty = Toggle.ON; }

        /** The card's title, for its name button. */
        String title(ClientGuiCard widget, CoreModelGraph graph, CoreModelNode node) {
            update(widget, graph, node);
            return title;
        }

        void update(ClientGuiCard widget, CoreModelGraph graph, CoreModelNode node) {
            if (dirty == Toggle.OFF) return;
            CoreModelRoles.CalcSnapshot snapshot = (graph != null) ? graph.getNodeSnapshot(node.id) : CoreModelRoles.CalcSnapshot.EMPTY;
            boolean isOperational = snapshot != CoreModelRoles.CalcSnapshot.EMPTY ? snapshot.isOperational() == Toggle.ON : node.role.isOperational(graph);
            title = (!isOperational ? "⚠ " : "") + node.name;
            titleColor = !isOperational ? Theme.PROBLEM : node.anchoring == Anchoring.ANCHOR ? Theme.SELECTED : Theme.TEXT;
            shared = graph != null && graph.isShared(node) ? sharedTagText(graph, node) : null;
            inputs.clear();
            outputs.clear();
            for (int idx : node.getVisibleInputIndices()) inputs.put(idx, inputView(widget, graph, node, idx, isOperational ? Toggle.ON : Toggle.OFF));
            // A generator's tile shows the EU it makes over the steam it burns; a steam machine's the steam; an EU machine's the EU and amps.
            int slot = node.powerSlot();
            double eut = Math.abs(node.getEffectiveTotalEUt());
            String eu = (node.isGenerator() ? "+" : "") + CoreUtil.Numbers.formatCompactNumber(eut) + " EU/t";
            if (slot >= 0) {
                String steam = ClientGuiFormat.formatRate(widget.getInputRate(slot), node.inputs.get(slot));
                power = node.isGenerator() ? eu : steam;
                powerNote = (node.isGenerator() ? steam + " " : "") + node.inputs.get(slot).getDisplayName();
            } else if (node.hasPowerTile()) {
                power = eu;
                powerNote = text("gui.gtcalcboard.summary.power") + " · " + CoreUtil.Numbers.formatAmps(eut / or(node.getTargetTier(), CoreModelTypes.Voltage.LV).voltage, null);
            }
            powerColor = node.isGenerator() ? Theme.POWER : Theme.WIRE_POWER;
            for (int idx : node.getVisibleOutputIndices()) outputs.put(idx, outputView(widget, graph, node, idx, isOperational ? Toggle.ON : Toggle.OFF));
            this.dirty = Toggle.OFF;
        }

        /** Blue tint: an unwired input the machine still needs. Dot: green balanced, amber short, cyan looped or throttled. */
        private PortView inputView(ClientGuiCard widget, CoreModelGraph graph, CoreModelNode node, int idx, Toggle isOperational) {
            CoreModelRecipe.Stack in = node.inputs.get(idx);
            boolean batch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            double amount = batch ? in.amount : widget.getInputRate(idx);
            CoreSolver.PortFlowStats stats = graph == null ? null : (batch ? graph.getBatchInputPortStats(node, idx) : graph.getInputPortStats(node, idx));
            Wiring wiring = stats != null && stats.wiring() == Wiring.WIRED ? Wiring.WIRED : Wiring.UNWIRED;
            int tint = wiring == Wiring.UNWIRED && amount > 1e-9 ? Theme.INPUT : 0;
            int pin = isOperational == Toggle.OFF ? Theme.PROBLEM : wiring == Wiring.UNWIRED ? Theme.INPUT : stats.isBalanced() ? Theme.POWER : stats.recirculating() == Toggle.ON ? Theme.WIRE_FLUID : stats.isInputDeficit() ? (!batch && CoreSolver.findConnectedBufferNode(graph, node, idx) != null ? Theme.CAUTION : Theme.OUTPUT) : Theme.WIRE_FLUID;
            return new PortView(ClientGuiFormat.formatRate(amount, in), tint != 0 ? tint : Theme.TEXT, in.getDisplayName(), Theme.MUTED, tint, pin);
        }

        /** Amber tint: what an unwired output makes that nothing uses. A voided output is purple and says "Voided". */
        private PortView outputView(ClientGuiCard widget, CoreModelGraph graph, CoreModelNode node, int idx, Toggle isOperational) {
            CoreModelRecipe.Stack out = node.outputs.get(idx);
            boolean batch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            double amount = batch ? out.amount * out.chance : widget.getOutputRate(idx);
            String rate = ClientGuiFormat.formatRate(amount, out);
            if (node.portVisibility.isOutputPortVoided(idx)) { return new PortView(rate, Theme.VOIDED, text("gui.gtcalcboard.voided_outputs"), Theme.VOIDED, Theme.VOIDED, isOperational == Toggle.OFF ? Theme.PROBLEM : Theme.VOIDED); }
            CoreSolver.PortFlowStats stats = graph == null ? null : (batch ? graph.getBatchOutputPortStats(node, idx) : graph.getOutputPortStats(node, idx));
            Wiring wiring = stats != null && stats.wiring() == Wiring.WIRED ? Wiring.WIRED : Wiring.UNWIRED;
            int tint = wiring == Wiring.UNWIRED && (batch || amount > 1e-9) ? Theme.OUTPUT : 0;
            int pin = isOperational == Toggle.OFF ? Theme.PROBLEM : wiring == Wiring.UNWIRED ? (tint != 0 ? Theme.OUTPUT : Theme.FAINT) : stats.isBalanced() ? Theme.POWER : stats.isOutputDeficit() ? Theme.OUTPUT : Theme.WIRE_FLUID;
            return new PortView(rate, tint != 0 ? tint : wiring == Wiring.UNWIRED ? Theme.FAINT : Theme.TEXT, out.getDisplayName(), Theme.MUTED, tint, pin);
        }
    }
}
