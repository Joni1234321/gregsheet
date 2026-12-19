package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Interactive modal dialog that previews and filters auto-connect candidates by resource type (item/fluid).
 * Allows users to selectively exclude universal materials (e.g. water, oxygen, steam) before wiring.
 */
public class ClientDialogAutoConnectFilter implements ClientDialog.Modal {
    private static final int ROW_H = 22;
    private final ClientGuiScreen parent;
    private boolean visible = false;
    private final List<ResourceEntry> entries = new ArrayList<>();
    private double scrollY = 0;
    private double maxScrollY = 0;
    // Layout, recomputed by layout() before drawing or hit-testing.
    private int dialogX, dialogY, dialogW, dialogH, subY, selAllX, deselAllX, listX, listY, listW, listH, bottomY, cancelX, connectX, connectW;

    private static class ResourceEntry {
        final CoreModelRecipe.Stack stack;
        int wires;
        boolean selected = true;

        ResourceEntry(CoreModelRecipe.Stack stack) {
            this.stack = stack;
        }
    }

    public ClientDialogAutoConnectFilter(ClientGuiScreen parent) {
        this.parent = parent;
    }

    public void open() {
        CoreModelGraph graph = parent.getGraph();
        List<ResourceEntry> candidates = graph == null ? List.of() : scanCandidates(graph);
        if (candidates.isEmpty()) {
            ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("gui.gtcalcboard.dialog.auto_connect.no_connections")));
            return;
        }
        entries.clear();
        entries.addAll(candidates);
        scrollY = 0;
        visible = true;
    }

    public void close() {
        visible = false;
        entries.clear();
    }

    public boolean isVisible() {
        return visible;
    }

    private static List<ResourceEntry> scanCandidates(CoreModelGraph graph) {
        Map<ResourceLocation, ResourceEntry> byId = new LinkedHashMap<>();
        for (CoreModelNode from : graph.getNodes()) {
            for (int outIdx = 0; outIdx < from.getOutputs().size(); outIdx++) {
                CoreModelRecipe.Stack out = from.getOutputs().get(outIdx);
                boolean fromFeedsReroute = !from.isReroute() && isOutputFeedingReroute(graph, from.getId(), outIdx);
                for (CoreModelNode to : graph.getNodes()) {
                    if (from == to || (fromFeedsReroute && !to.isReroute())) continue;
                    for (int inIdx = 0; inIdx < to.getInputs().size(); inIdx++) {
                        CoreModelRecipe.Stack in = to.getInputs().get(inIdx);
                        if (!canConnectPort(graph, from, out, to, inIdx, in) || isPortConnected(graph, from.getId(), outIdx, to.getId(), inIdx)) continue;
                        if (!from.isReroute() && !to.isReroute()) {
                            CoreModelNode feedingReroute = findFeedingRerouteNode(graph, to.getId(), inIdx);
                            if (feedingReroute != null && isPortConnected(graph, from.getId(), outIdx, feedingReroute.getId(), 0)) continue;
                        }
                        ResourceLocation key = out.getId() != null ? out.getId() : in.getId();
                        if (key != null) byId.computeIfAbsent(key, k -> new ResourceEntry(out.copy())).wires++;
                    }
                }
            }
        }
        List<ResourceEntry> list = new ArrayList<>(byId.values());
        list.sort(Comparator.<ResourceEntry>comparingInt(e -> -e.wires)
                .thenComparing(e -> e.stack.getDisplayName(), String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    /** True if the output already reaches that input, directly or through reroute nodes. */
    private static boolean isPortConnected(CoreModelGraph graph, String fromNodeId, int outIdx, String toNodeId, int inIdx) {
        if (fromNodeId.equals(toNodeId)) return true;
        Set<String> visited = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        String current = null; // null: the starting output port itself
        do {
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                boolean fromHere = current == null
                        ? edge.fromNodeId().equals(fromNodeId) && edge.outputIndex() == outIdx
                        : edge.fromNodeId().equals(current);
                if (!fromHere) continue;
                if (edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx) return true;
                if (isReroute(graph, edge.toNodeId()) && visited.add(edge.toNodeId())) queue.add(edge.toNodeId());
            }
        } while ((current = queue.poll()) != null);
        return false;
    }

    private static boolean isReroute(CoreModelGraph graph, String nodeId) {
        CoreModelNode node = graph.getNode(nodeId);
        return node != null && node.isReroute();
    }

    private static boolean isOutputFeedingReroute(CoreModelGraph graph, String fromNodeId, int outIdx) {
        return graph.getConnections().stream().anyMatch(e -> e.fromNodeId().equals(fromNodeId) && e.outputIndex() == outIdx && isReroute(graph, e.toNodeId()));
    }

    private static CoreModelNode findFeedingRerouteNode(CoreModelGraph graph, String toNodeId, int inIdx) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx && isReroute(graph, edge.fromNodeId())) {
                return graph.getNode(edge.fromNodeId());
            }
        }
        return null;
    }

    private static boolean isReachable(CoreModelGraph graph, String startNodeId, String targetNodeId) {
        if (startNodeId.equals(targetNodeId)) return true;
        Set<String> visited = new HashSet<>(Set.of(startNodeId));
        Queue<String> queue = new ArrayDeque<>(visited);
        while (!queue.isEmpty()) {
            String curr = queue.poll();
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (!edge.fromNodeId().equals(curr)) continue;
                if (edge.toNodeId().equals(targetNodeId)) return true;
                if (visited.add(edge.toNodeId())) queue.add(edge.toNodeId());
            }
        }
        return false;
    }

    private static boolean canConnectPort(CoreModelGraph graph, CoreModelNode from, CoreModelRecipe.Stack out, CoreModelNode to, int inIdx, CoreModelRecipe.Stack in) {
        if (out.equals(in) || Objects.equals(out.getId(), in.getId())) return true;
        boolean inputFed = graph.getConnections().stream().anyMatch(e -> e.toNodeId().equals(to.getId()) && e.inputIndex() == inIdx);
        return !inputFed && in.matchesOrAlternative(out) && !isReachable(graph, to.getId(), from.getId());
    }

    private void layout(int screenW, int screenH) {
        dialogW = Math.min(360, screenW - 24);
        dialogH = Math.min(280, screenH - 32);
        dialogX = (screenW - dialogW) / 2;
        dialogY = (screenH - dialogH) / 2;
        subY = dialogY + 28;
        deselAllX = dialogX + dialogW - 82 - 10;
        selAllX = deselAllX - 74 - 4;
        listX = dialogX + 8;
        listY = subY + 18;
        listW = dialogW - 16;
        listH = dialogH - 80;
        bottomY = dialogY + dialogH - 20 - 8;
        cancelX = dialogX + 10;
        connectW = dialogW - 80 - 26;
        connectX = cancelX + 80 + 6;
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        GuiGraphics graphics = context.graphics();
        int screenW = context.screenWidth(), screenH = context.screenHeight();
        int mouseX = context.mouseX(), mouseY = context.mouseY();
        Font font = Minecraft.getInstance().font;
        layout(screenW, screenH);

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 700.0f);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

        graphics.fill(0, 0, screenW, screenH, 0x88000000);
        graphics.fill(dialogX, dialogY, dialogX + dialogW, dialogY + dialogH, 0xF5161C26);
        graphics.renderOutline(dialogX, dialogY, dialogW, dialogH, 0xFF3D4B66);

        graphics.fill(dialogX, dialogY, dialogX + dialogW, dialogY + 24, 0xFF1C2433);
        graphics.drawString(font, "§e↔ " + tr("title"), dialogX + 10, dialogY + 8, 0xFFFFFFFF, false);

        int closeX = dialogX + dialogW - 20;
        int closeY = dialogY + 4;
        boolean closeHover = ClientDialog.inside(mouseX, mouseY, closeX, closeY, 16, 16);
        graphics.fill(closeX, closeY, closeX + 16, closeY + 16, closeHover ? 0xFF992222 : 0xFF2A3345);
        graphics.renderOutline(closeX, closeY, 16, 16, closeHover ? 0xFFFF4444 : 0xFF4A5A78);
        graphics.drawCenteredString(font, "✕", closeX + 8, closeY + 4, closeHover ? 0xFFFFFFFF : 0xFFAAAAAA);

        graphics.drawString(font, "§7" + tr("desc"), dialogX + 10, subY + 2, 0xFFAAAAAA, false);
        drawBtn(graphics, font, tr("select_all"), selAllX, subY, 74, 14, mouseX, mouseY, 0xFF55FF88, 0xFF1C3524, 0xFF1C3524 + 0x00151515, 0xFF2A5A38);
        drawBtn(graphics, font, tr("deselect_all"), deselAllX, subY, 82, 14, mouseX, mouseY, 0xFFFF7777, 0xFF3D1C1C, 0xFF3D1C1C + 0x00151515, 0xFF5A2A2A);

        graphics.fill(listX, listY, listX + listW, listY + listH, 0xAA0D121B);
        graphics.renderOutline(listX, listY, listW, listH, 0xFF283344);

        int totalContentH = entries.size() * ROW_H;
        maxScrollY = Math.max(0, totalContentH - listH);
        scrollY = Math.max(0, Math.min(maxScrollY, scrollY));

        ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        int curY = listY + 2 - (int) scrollY;
        for (int i = 0; i < entries.size(); i++, curY += ROW_H) {
            ResourceEntry entry = entries.get(i);
            boolean sel = entry.selected;
            boolean rowHover = mouseX >= listX + 2 && mouseX <= listX + listW - 8 && mouseY >= curY && mouseY <= curY + ROW_H - 2 && mouseY >= listY && mouseY <= listY + listH;

            graphics.fill(listX + 2, curY, listX + listW - 8, curY + ROW_H - 2, rowHover ? 0xFF243042 : (i % 2 == 0 ? 0x66161F2E : 0x33161F2E));
            if (rowHover) graphics.renderOutline(listX + 2, curY, listW - 10, ROW_H - 2, 0xFF4A6080);

            int chkX = listX + 6;
            int chkY = curY + 3;
            graphics.fill(chkX, chkY, chkX + 12, chkY + 12, sel ? 0xFF1E4D2B : 0xFF222833);
            graphics.renderOutline(chkX, chkY, 12, 12, sel ? 0xFF55FF88 : 0xFF556070);
            if (sel) graphics.drawCenteredString(font, "✔", chkX + 6, chkY + 2, 0xFF55FF88);

            int iconX = chkX + 16;
            ClientRender.Ingredients.render(graphics, entry.stack, iconX, curY + 1);

            String name = entry.stack.getDisplayName();
            int maxNameW = listW - 100;
            if (font.width(name) > maxNameW) name = font.plainSubstrByWidth(name, maxNameW - 8) + "...";
            graphics.drawString(font, name, iconX + 20, curY + 5, sel ? 0xFFFFFFFF : 0xFF888888, false);

            String wireTxt = tr("wire_count", String.valueOf(entry.wires));
            int badgeW = font.width(wireTxt) + 6;
            int badgeX = listX + listW - 12 - badgeW;
            int badgeY = curY + 3;
            graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 12, sel ? 0xFF2B4466 : 0xFF1C222E);
            graphics.renderOutline(badgeX, badgeY, badgeW, 12, sel ? 0xFF55FFFF : 0xFF445060);
            graphics.drawString(font, wireTxt, badgeX + 3, badgeY + 2, sel ? 0xFF88EEFF : 0xFF777777, false);
        }
        ClientGui.Scissor.disableScissor(graphics);

        if (maxScrollY > 0) {
            int sbX = listX + listW - 5;
            graphics.fill(sbX, listY + 1, sbX + 3, listY + listH - 1, 0x55000000);
            int thumbH = Math.max(16, (int) ((double) listH / totalContentH * listH));
            int thumbY = listY + (int) ((scrollY / maxScrollY) * (listH - thumbH));
            graphics.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, 0xFFAAAAAA);
        }

        drawBtn(graphics, font, tr("cancel"), cancelX, bottomY, 80, 20, mouseX, mouseY, 0xFFFFFFFF, 0xFF282E3B, 0xFF282E3B + 0x00151515, 0xFF3D4455);
        int selectedWireCount = getSelectedWireCount();
        boolean hasSelected = selectedWireCount > 0;
        drawBtn(graphics, font, "⚡ " + tr("connect_count", String.valueOf(selectedWireCount)), connectX, bottomY, connectW, 20, mouseX, mouseY,
                hasSelected ? 0xFF55FF88 : 0xFF777777, hasSelected ? 0xFF1C3D26 : 0xFF22262E, hasSelected ? 0xFF2A5A38 : 0xFF22262E, hasSelected ? 0xFF3B774E : 0xFF3D4455);

        graphics.pose().popPose();
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.gtcalcboard.dialog.auto_connect." + key, args).getString();
    }

    private static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol, int bg, int hoverBg, int border) {
        boolean hover = ClientDialog.inside(mx, my, bx, by, bw, bh);
        graphics.fill(bx, by, bx + bw, by + bh, hover ? hoverBg : bg);
        graphics.renderOutline(bx, by, bw, bh, hover ? 0xFFFFFFFF : border);
        graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, hover ? 0xFFFFFFFF : textCol);
    }

    private int getSelectedWireCount() {
        return entries.stream().filter(e -> e.selected).mapToInt(e -> e.wires).sum();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        layout(parent.width, parent.height);

        if (ClientDialog.inside(mouseX, mouseY, dialogX + dialogW - 20, dialogY + 4, 16, 16)
                || ClientDialog.inside(mouseX, mouseY, cancelX, bottomY, 80, 20)) {
            close();
            ClientDialog.clickSound(1.0F);
            return true;
        }
        boolean selAll = ClientDialog.inside(mouseX, mouseY, selAllX, subY, 74, 14);
        if (selAll || ClientDialog.inside(mouseX, mouseY, deselAllX, subY, 82, 14)) {
            for (ResourceEntry e : entries) e.selected = selAll;
            ClientDialog.clickSound(1.0F);
            return true;
        }
        if (ClientDialog.inside(mouseX, mouseY, listX, listY, listW, listH)) {
            int clickedIdx = (int) ((mouseY - listY + scrollY) / ROW_H);
            if (clickedIdx >= 0 && clickedIdx < entries.size()) {
                entries.get(clickedIdx).selected ^= true;
                ClientDialog.clickSound(1.1F);
                return true;
            }
        }
        if (ClientDialog.inside(mouseX, mouseY, connectX, bottomY, connectW, 20)) {
            if (getSelectedWireCount() > 0) executeConnect();
            return true;
        }
        // Clicks inside the dialog are absorbed; clicks outside close it.
        if (!ClientDialog.inside(mouseX, mouseY, dialogX, dialogY, dialogW, dialogH)) close();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        layout(parent.width, parent.height);
        if (!ClientDialog.inside(mouseX, mouseY, dialogX, dialogY, dialogW, dialogH) || maxScrollY <= 0) return false;
        scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * ROW_H));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
        else if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && getSelectedWireCount() > 0) executeConnect();
        return true;
    }

    private void executeConnect() {
        Set<ResourceLocation> allowedIds = new HashSet<>();
        for (ResourceEntry e : entries) {
            if (e.selected && e.stack.getId() != null) allowedIds.add(e.stack.getId());
        }
        close();
        ClientGuiToolbar.performAutoConnectWithFilter(parent, allowedIds);
    }
}
