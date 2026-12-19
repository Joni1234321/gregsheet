package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Lists what auto-connect would wire, by resource, so common ones (water, oxygen, steam) can be left out before wiring.
 */
public class ClientDialogAutoConnectFilter extends ClientDialog.Popup {
    private static final int ROW_H = 22;
    private final List<ResourceEntry> entries = new ArrayList<>();
    /** First shown row. */
    private int scroll;

    private static class ResourceEntry {
        final CoreModelRecipe.Stack stack;
        int wires;
        boolean selected = true;

        ResourceEntry(CoreModelRecipe.Stack stack) {
            this.stack = stack;
        }
    }

    public ClientDialogAutoConnectFilter(ClientGuiScreen parent) {
        super(parent, 360, 280);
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
        scroll = 0;
        visible = true;
    }

    @Override
    public void close() {
        super.close();
        entries.clear();
    }

    private static List<ResourceEntry> scanCandidates(CoreModelGraph graph) {
        Map<ResourceLocation, ResourceEntry> byId = new LinkedHashMap<>();
        for (CoreModelNode from : graph.getNodes()) {
            for (int outIdx = 0; outIdx < from.outputs.size(); outIdx++) {
                CoreModelRecipe.Stack out = from.outputs.get(outIdx);
                boolean fromFeedsReroute = !from.isJunction() && isOutputFeedingReroute(graph, from.id, outIdx);
                for (CoreModelNode to : graph.getNodes()) {
                    if (from == to || (fromFeedsReroute && !to.isJunction())) continue;
                    for (int inIdx = 0; inIdx < to.inputs.size(); inIdx++) {
                        CoreModelRecipe.Stack in = to.inputs.get(inIdx);
                        if (!canConnectPort(graph, from, out, to, inIdx, in) || isPortConnected(graph, from.id, outIdx, to.id, inIdx)) continue;
                        if (!from.isJunction() && !to.isJunction()) {
                            CoreModelNode feedingReroute = findFeedingRerouteNode(graph, to.id, inIdx);
                            if (feedingReroute != null && isPortConnected(graph, from.id, outIdx, feedingReroute.id, 0)) continue;
                        }
                        ResourceLocation key = out.id != null ? out.id : in.id;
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
        CoreModelNode node = graph.findNodeById(nodeId);
        return node != null && node.isJunction();
    }

    private static boolean isOutputFeedingReroute(CoreModelGraph graph, String fromNodeId, int outIdx) {
        return graph.getConnections().stream().anyMatch(e -> e.fromNodeId().equals(fromNodeId) && e.outputIndex() == outIdx && isReroute(graph, e.toNodeId()));
    }

    private static CoreModelNode findFeedingRerouteNode(CoreModelGraph graph, String toNodeId, int inIdx) {
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (edge.toNodeId().equals(toNodeId) && edge.inputIndex() == inIdx && isReroute(graph, edge.fromNodeId())) {
                return graph.findNodeById(edge.fromNodeId());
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
        if (out.equals(in) || Objects.equals(out.id, in.id)) return true;
        boolean inputFed = graph.getConnections().stream().anyMatch(e -> e.toNodeId().equals(to.id) && e.inputIndex() == inIdx);
        return !inputFed && in.matchesOrAlternative(out) && !isReachable(graph, to.id, from.id);
    }

    private static String tr(String key, Object... args) {
        return ClientDialog.text("gui.gtcalcboard.dialog.auto_connect." + key, args);
    }

    private int getSelectedWireCount() {
        return entries.stream().filter(e -> e.selected).mapToInt(e -> e.wires).sum();
    }

    private void selectAll(boolean selected) {
        for (ResourceEntry e : entries) e.selected = selected;
    }

    @Override
    public void renderModal(ClientDialog.ModalContext ctx) {
        w = Math.min(360, parent.width - 24);
        h = Math.min(280, parent.height - 32);
        super.renderModal(ctx);
    }

    @Override
    protected void draw(Kit k, int x, int y) {
        k.frame(x, y, w, h, "↔ " + tr("title"));
        k.closeBox(x + w - 18, y + 3, this::close);

        int subY = y + 28;
        k.text(tr("desc"), x + 10, subY + 2, Theme.MUTED);
        k.button(tr("select_all"), x + w - 170, subY, 74, 14, () -> selectAll(true));
        k.button(tr("deselect_all"), x + w - 92, subY, 82, 14, () -> selectAll(false));

        int listX = x + 8, listY = subY + 18, listW = w - 16, listH = h - 80, fit = (listH - 4) / ROW_H;
        k.box(listX, listY, listW, listH, Theme.SLOT, Theme.SLOT_LINE);
        scroll = Math.max(0, Math.min(entries.size() - fit, scroll));
        for (int i = scroll; i < entries.size() && i < scroll + fit; i++) {
            ResourceEntry entry = entries.get(i);
            int rowX = listX + 2, rowY = listY + 2 + (i - scroll) * ROW_H, rowW = listW - 10;
            k.row(rowX, rowY, rowW, ROW_H - 2, false, null);
            k.checkbox("", rowX, rowY, rowW, ROW_H - 2, entry.selected, () -> entry.selected ^= true);
            ClientRender.Ingredients.render(k.g, entry.stack, rowX + 22, rowY + 1);

            String name = entry.stack.getDisplayName();
            if (k.font.width(name) > listW - 100) name = k.font.plainSubstrByWidth(name, listW - 108) + "...";
            k.text(name, rowX + 42, rowY + 5, entry.selected ? Theme.TEXT : Theme.FAINT);

            String wireTxt = tr("wire_count", String.valueOf(entry.wires));
            int badgeW = k.font.width(wireTxt) + 6;
            int badgeX = listX + listW - 12 - badgeW;
            k.box(badgeX, rowY + 3, badgeW, 12, Theme.CARD, entry.selected ? Theme.INPUT : Theme.CARD_LINE);
            k.text(wireTxt, badgeX + 3, rowY + 5, entry.selected ? Theme.INPUT : Theme.FAINT);
        }
        if (entries.size() > fit) {
            int thumbH = Math.max(16, listH * fit / entries.size());
            int thumbY = listY + (listH - thumbH) * scroll / (entries.size() - fit);
            k.g.fill(listX + listW - 5, thumbY, listX + listW - 2, thumbY + thumbH, Theme.MUTED);
        }

        int bottomY = y + h - 28;
        k.button(tr("cancel"), x + 10, bottomY, 80, 20, this::close);
        int wires = getSelectedWireCount();
        k.button("⚡ " + tr("connect_count", String.valueOf(wires)), x + 96, bottomY, w - 106, 20,
                wires > 0 ? Kit.Style.PRIMARY : Kit.Style.NORMAL, wires > 0 ? this::executeConnect : null);
    }

    @Override
    public boolean closesOnOutsideClick() {
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!ClientDialog.inside(mouseX, mouseY, x(), y(), w, h)) return false;
        scroll = Math.max(0, scroll - (int) Math.signum(delta));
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
            if (e.selected && e.stack.id != null) allowedIds.add(e.stack.id);
        }
        close();
        ClientGuiActions.Toolbar.performAutoConnectWithFilter(parent, allowedIds);
    }
}
