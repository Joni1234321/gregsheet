package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.function.IntConsumer;

/**
 * Pop-up for a Junction/Reroute node: the external supply mode on one tab; buffer, split mode and the
 * priority, weight and cap of each output and other-page target on the other (RFC-020).
 */
public class ClientDialogJunction extends ClientDialog.Popup {
    private static final CoreModelTypes.SplitMode[] SPLIT_MODES = {
            CoreModelTypes.SplitMode.PROPORTIONAL, CoreModelTypes.SplitMode.EQUAL, CoreModelTypes.SplitMode.WEIGHTED};
    private static final String[] SPLIT_KEYS = {"proportional", "equal", "weighted"};
    private static final String[] TAB_KEYS = {"junction.tab_supply_mode", "junction.tab_flow_allocation"};

    private CoreModelNode targetNode;
    private int activeTab;
    private CoreModelTypes.Supply selectedMode;
    private CoreModelTypes.SplitMode splitMode;
    private boolean isAnchor, isBuffer;
    private EditBox nameEditBox, rateEditBox, bufferSizeEditBox;
    private int scroll;
    private final List<Row> rows = new ArrayList<>();
    /** The edit boxes drawn last frame: only these take clicks and keys. */
    private final List<EditBox> shown = new ArrayList<>();
    private String linkedSourcePageId, linkedSourceNodeId;

    /** One line of the allocation list: an outgoing wire, or a target on another page when edge is null. */
    private static final class Row {
        final CoreModelGraph.ConnectionEdge edge;
        String pageId;
        final EditBox priority, weight, limit;

        Row(CoreModelGraph.ConnectionEdge edge, String pageId, int priority, double weight, double limit) {
            this.edge = edge;
            this.pageId = pageId;
            this.priority = newBox(6, "priority_label", String.valueOf(priority));
            this.weight = newBox(8, "weight_label", formatWeight(weight));
            this.limit = newBox(16, "fixed_limit", limit > 0.0001 ? String.format(Locale.ROOT, "%.2f", limit) : "0.0");
        }
    }

    public ClientDialogJunction(ClientGuiScreen parent) {
        super(parent, 340, 250);
    }

    private static EditBox newBox(int maxLength, String key, String value) {
        EditBox box = new EditBox(Minecraft.getInstance().font, 0, 0, 0, 14, Component.translatable("gui.gtcalcboard.junction." + key));
        box.setMaxLength(maxLength);
        box.setValue(value);
        return box;
    }

    private static String tr(String key, Object... args) {
        return ClientDialog.text("gui.gtcalcboard." + key, args);
    }

    private static void tip(ClientDialog.Kit k, String key, Object... args) {
        k.g.renderTooltip(k.font, Component.translatable("gui.gtcalcboard." + key, args), k.mouseX, k.mouseY);
    }

    private static boolean isRateMode(CoreModelTypes.Supply mode) {
        return mode == CoreModelTypes.Supply.FIXED_RATE || mode == CoreModelTypes.Supply.FIXED_DRAIN;
    }

    /** Factor from per-second rates to the rate unit shown on screen. */
    private static double timeFactor() {
        CoreModelTypes.RateUnit unit = ClientGuiFormat.getActiveTimeUnit();
        return unit != null && !unit.isRecipeBatchMode() ? unit.factor : 1.0;
    }

    private static String nameOr(String name, String fallback) {
        return name != null && !name.isBlank() ? name : fallback;
    }

    private double storedRate(CoreModelTypes.Supply mode) {
        return mode == CoreModelTypes.Supply.FIXED_DRAIN ? targetNode.getExternalDrainRate() : targetNode.getExternalSupplyRate();
    }

    public void open(CoreModelNode node) {
        if (node == null || !node.isJunction()) return;
        targetNode = node;
        selectedMode = node.getSupplyMode();
        splitMode = node.getJunctionSplitMode();
        isBuffer = node.isJunctionBuffer();
        isAnchor = node.isBaseNode;
        activeTab = 0;
        scroll = 0;
        visible = true;

        nameEditBox = new EditBox(Minecraft.getInstance().font, 0, 0, w - 42, 16, Component.translatable("gui.gtcalcboard.junction.name_hint"));
        nameEditBox.setMaxLength(48);
        nameEditBox.setValue(node.hasCustomName ? node.name : "");
        updateNameHint();

        double rate = storedRate(selectedMode);
        rateEditBox = newBox(16, "supply_rate", rate > 0 ? formatRate(rate * timeFactor()) : "100.0");
        double bufSize = node.getJunctionBufferSize();
        bufferSizeEditBox = newBox(16, "buffer_size", bufSize > 0.0 ? String.format(Locale.ROOT, "%.2f", bufSize) : "500.0");

        rows.clear();
        for (CoreModelGraph.ConnectionEdge edge : parent.getGraph().getConnections()) {
            if (edge.fromNodeId().equals(node.id)) rows.add(new Row(edge, null, edge.priority(), edge.weight(), edge.fixedFlowLimit()));
        }
        for (CoreModelPorts.CrossPageTarget t : node.getExportTargets()) {
            rows.add(new Row(null, t.targetPageId(), t.priority(), 1, t.fixedLimit()));
        }
        linkedSourcePageId = node.getLinkedSourcePageId();
        linkedSourceNodeId = node.getLinkedSourceNodeId();
    }

    private void updateNameHint() {
        CoreModelRecipe.Stack bound = targetNode.getRerouteIngredient();
        String defaultName = bound != null ? bound.getDisplayName() : tr("tooltip.reroute_junction");
        nameEditBox.setHint(Component.literal(defaultName).withStyle(s -> s.withColor(Theme.FAINT)));
    }

    /** Positions and draws an edit box, and lets it take clicks and keys this frame. */
    private void place(ClientDialog.Kit k, EditBox box, int bx, int by, int bw) {
        box.setX(bx);
        box.setY(by);
        box.setWidth(bw);
        box.render(k.g, k.mouseX, k.mouseY, 0);
        shown.add(box);
    }

    @Override
    protected void draw(ClientDialog.Kit k, int x, int y) {
        shown.clear();
        k.frame(x, y, w, h, "↔ " + tr("junction.dialog_title"));
        k.closeBox(x + w - 18, y + 3, this::close);

        CoreModelRecipe.Stack bound = targetNode.getRerouteIngredient();
        if (bound != null) ClientRender.Ingredients.render(k.g, bound, x + 10, y + 24);
        else k.text("↔", x + 13, y + 28, Theme.MUTED);
        place(k, nameEditBox, x + 32, y + 24, w - 42);

        int tabW = (w - 24) / 2;
        for (int i = 0; i < 2; i++) {
            int tab = i;
            k.tab(tr(TAB_KEYS[i]), x + 10 + i * (tabW + 4), y + 46, tabW, 16, activeTab == i, () -> activeTab = tab);
        }
        if (activeTab == 0) drawSupplyTab(k, x, y);
        else drawAllocationTab(k, x, y);

        k.button(tr("cancel_btn"), x + w - 164, y + h - 24, 75, 18, this::close);
        k.button("✔ " + tr("apply_btn"), x + w - 83, y + h - 24, 75, 18, ClientDialog.Kit.Style.PRIMARY, this::applyChanges);
    }

    private void drawSupplyTab(ClientDialog.Kit k, int x, int y) {
        CoreModelTypes.Supply[] modes = CoreModelTypes.Supply.values();
        for (int i = 0; i < modes.length; i++) {
            CoreModelTypes.Supply mode = modes[i];
            int optY = y + 68 + i * 17;
            k.checkbox(ClientDialog.text(mode.translationKey), x + 10, optY, w - 20, 14, selectedMode == mode, () -> selectMode(mode));
            if (selectedMode == mode && isRateMode(mode)) drawRateBox(k, x, optY);
        }
        if (isRateMode(selectedMode)) {
            if (k.checkbox("⌖ " + tr("junction.anchor_checkbox"), x + 10, y + 176, w - 20, 16, isAnchor, () -> isAnchor = !isAnchor)) {
                tip(k, "junction.anchor_tooltip");
            }
        } else if (selectedMode == CoreModelTypes.Supply.LINKED_JUNCTION) {
            drawLinkedSource(k, x, y + 174);
        }
    }

    private void selectMode(CoreModelTypes.Supply mode) {
        if (mode == selectedMode) return;
        selectedMode = mode;
        rateEditBox.setFocused(isRateMode(mode));
        if (isRateMode(mode) && storedRate(mode) > 0.0) rateEditBox.setValue(formatRate(storedRate(mode) * timeFactor()));
    }

    /** The rate box, its unit and the ⚡ button that fills in what the wires around the junction ask for. */
    private void drawRateBox(ClientDialog.Kit k, int x, int optY) {
        int matchX = x + w - 24;
        String unit = rateUnitLabel();
        int unitW = k.font.width(unit);
        int unitX = matchX - 4 - unitW;
        place(k, rateEditBox, unitX - 60, optY, 56);
        k.text(unit, unitX, optY + 3, Theme.MUTED);
        if (k.hover(unitX, optY, unitW, 14)) tip(k, "junction.supply_rate_unit_tooltip");
        if (k.button("⚡", matchX, optY, 16, 14, () -> rateEditBox.setValue(formatRate(matchRate() * timeFactor())))) {
            CoreModelRecipe.Stack stack = targetNode.getRerouteIngredient();
            String formatted = ClientGuiFormat.formatRate(matchRate(), stack != null && stack.isFluid());
            tip(k, selectedMode == CoreModelTypes.Supply.FIXED_RATE ? "junction.match_demand_tooltip" : "junction.match_inflow_tooltip", formatted);
        }
    }

    private double matchRate() {
        return selectedMode == CoreModelTypes.Supply.FIXED_RATE ? downstreamDemand() : upstreamInflow();
    }

    private String rateUnitLabel() {
        CoreModelRecipe.Stack stack = targetNode.getRerouteIngredient();
        if (stack != null && stack.isStressUnit()) return "SU";
        String suffix = ClientGuiFormat.getActiveTimeUnit().suffix;
        if (stack != null && stack.isFluid()) {
            return (ClientGuiFormat.getActiveFluidUnitMode() == CoreModelTypes.FluidUnit.ALWAYS_B ? "B" : "mB") + suffix;
        }
        return suffix;
    }

    private void drawLinkedSource(ClientDialog.Kit k, int x, int startY) {
        CoreStoragePages.Page page = sourcePage();
        CoreModelNode junction = sourceJunction(page);
        int row1Y = startY + 2;
        int row2Y = startY + 20;
        selectorRow(k, x, row1Y, tr("junction.source_page_label"), page != null ? nameOr(page.name, page.id) : "None", this::cycleSourcePage, this::openSourceSearch);
        int searchW = w - 256;
        k.button(k.font.plainSubstrByWidth("🔍 " + tr("junction.search_source"), searchW - 4), x + 242, row1Y, searchW, 14, this::openSourceSearch);
        selectorRow(k, x, row2Y, tr("junction.source_junction_label"), junction != null ? nameOr(junction.name, junction.id) : "None", this::cycleSourceJunction, null);
        drawSourceStatus(k, x + 242, row2Y + 3, page, junction);
    }

    /** Caption, ◀ arrow, name box (clickable when onBox is set) and ▶ arrow. */
    private void selectorRow(ClientDialog.Kit k, int x, int rowY, String caption, String value, IntConsumer cycle, Runnable onBox) {
        k.text(caption + ":", x + 14, rowY + 3, Theme.MUTED);
        int boxX = x + 120;
        int boxW = 100;
        k.button("◀", x + 104, rowY, 14, 14, () -> cycle.accept(-1));
        k.hit(boxX, rowY, boxW, 14, onBox);
        k.box(boxX, rowY, boxW, 14, Theme.SLOT, Theme.SLOT_LINE);
        k.text(k.font.plainSubstrByWidth(value, boxW - 8), boxX + 4, rowY + 3, Theme.TEXT);
        k.button("▶", x + 224, rowY, 14, 14, () -> cycle.accept(1));
    }

    private void drawSourceStatus(ClientDialog.Kit k, int sx, int sy, CoreStoragePages.Page page, CoreModelNode junction) {
        if (page == null || junction == null || page.graph == null) {
            k.text("--", sx, sy, Theme.MUTED);
            return;
        }
        CoreModelRecipe.Stack stack = junction.getRerouteIngredient();
        CoreSolverWorkspace.SourceJunctionMetrics metrics = CoreSolverWorkspace.calculateSourceJunctionMetrics(page, junction);
        double supply = metrics.totalProduction();
        double demand = metrics.totalUsage();
        double net = supply - demand;
        String status;
        int color;
        if (supply < 0.0001 && demand < 0.0001) {
            status = "0/s";
            color = Theme.MUTED;
        } else if (net > 0.0001) {
            status = "+" + ClientGuiFormat.formatRate(net, stack);
            color = Theme.POWER;
        } else if (net < -0.0001) {
            status = "-" + ClientGuiFormat.formatRate(-net, stack);
            color = Theme.PROBLEM;
        } else {
            status = "✔ " + ClientGuiFormat.formatRate(supply, stack);
            color = Theme.SELECTED;
        }
        k.text(status, sx, sy, color);

        if (k.hover(sx, sy - 2, k.font.width(status), 14)) {
            String prod = Double.isInfinite(supply) ? "∞" : "+" + ClientGuiFormat.formatRate(supply, stack);
            String surplus = metrics.availableSurplus() > 0.0001 ? "§a+" + ClientGuiFormat.formatRate(metrics.availableSurplus(), stack) : "§70/s";
            k.g.renderComponentTooltip(k.font, List.of(
                    Component.literal("§6" + nameOr(junction.name, junction.id)),
                    Component.literal("§7" + tr("junction.source_total_production", "§a" + prod)),
                    Component.literal("§7" + tr("junction.source_total_usage", "§c-" + ClientGuiFormat.formatRate(demand, stack))),
                    Component.literal("§7" + tr("junction.source_available_surplus", surplus))), k.mouseX, k.mouseY);
        }
    }

    /** Pages a linked junction can draw from: every page except the active one. */
    private List<CoreStoragePages.Page> getCandidatePages() {
        CoreStorage storage = CoreStorage.getInstance();
        CoreStoragePages.Page active = storage.pageManager.getActivePage();
        String activeId = active != null ? active.id : "";
        return storage.pageManager.getPages().stream().filter(p -> !p.id.equals(activeId)).toList();
    }

    /** Junctions on the page that carry the same ingredient (or any junction if either side is unbound). */
    private List<CoreModelNode> getCandidateJunctions(CoreStoragePages.Page page) {
        if (page == null || page.graph == null) return List.of();
        CoreModelRecipe.Stack bound = targetNode.getRerouteIngredient();
        return page.graph.getNodes().stream()
                .filter(n -> n.isJunction() && (bound == null || n.getRerouteIngredient() == null || bound.matches(n.getRerouteIngredient())))
                .toList();
    }

    /** The linked source page, falling back to the first candidate. */
    private CoreStoragePages.Page sourcePage() {
        List<CoreStoragePages.Page> pages = getCandidatePages();
        for (CoreStoragePages.Page p : pages) {
            if (p.id.equals(linkedSourcePageId)) return p;
        }
        if (pages.isEmpty()) return null;
        linkedSourcePageId = pages.get(0).id;
        return pages.get(0);
    }

    /** The linked source junction on the page, falling back to the first candidate. */
    private CoreModelNode sourceJunction(CoreStoragePages.Page page) {
        List<CoreModelNode> junctions = getCandidateJunctions(page);
        for (CoreModelNode n : junctions) {
            if (n.id.equals(linkedSourceNodeId)) return n;
        }
        if (junctions.isEmpty()) return null;
        linkedSourceNodeId = junctions.get(0).id;
        return junctions.get(0);
    }

    private void syncBoundIngredientFromLinkedSource() {
        CoreModelNode src = sourceJunction(sourcePage());
        if (src != null && src.getRerouteIngredient() != null) {
            targetNode.bindRerouteIngredient(src.getRerouteIngredient().copy());
        }
    }

    private void cycleSourcePage(int dir) {
        List<CoreStoragePages.Page> pages = getCandidatePages();
        if (pages.isEmpty()) return;
        int idx = Math.max(0, pages.stream().map(p -> p.id).toList().indexOf(linkedSourcePageId));
        CoreStoragePages.Page next = pages.get((idx + dir + pages.size()) % pages.size());
        linkedSourcePageId = next.id;
        List<CoreModelNode> junctions = getCandidateJunctions(next);
        linkedSourceNodeId = !junctions.isEmpty() ? junctions.get(0).id : null;
    }

    private void cycleSourceJunction(int dir) {
        List<CoreModelNode> junctions = getCandidateJunctions(sourcePage());
        if (junctions.isEmpty()) return;
        int idx = Math.max(0, junctions.stream().map(n -> n.id).toList().indexOf(linkedSourceNodeId));
        linkedSourceNodeId = junctions.get((idx + dir + junctions.size()) % junctions.size()).id;
    }

    private void openSourceSearch() {
        parent.dialogManager.openCrossPageSourceSearchDialog(targetNode, linkedSourcePageId, linkedSourceNodeId, (pageId, nodeId) -> {
            linkedSourcePageId = pageId;
            linkedSourceNodeId = nodeId;
            syncBoundIngredientFromLinkedSource();
            updateNameHint();
        });
    }

    private void drawAllocationTab(ClientDialog.Kit k, int x, int y) {
        double inflow = CoreSolverEdges.getEffectiveProducerOutputRate(parent.getGraph(), targetNode, 0);
        k.text(tr("junction.total_inflow", "§b" + ClientGuiFormat.formatRate(inflow, targetNode.getRerouteIngredient())), x + 14, y + 68, Theme.MUTED);

        k.checkbox(tr(isBuffer ? "junction.mode_buffer" : "junction.mode_passthrough"), x + 10, y + 84, 190, 14, isBuffer, () -> isBuffer = !isBuffer);
        if (isBuffer) {
            place(k, bufferSizeEditBox, x + w - 90, y + 83, 75);
            double size = num(bufferSizeEditBox);
            String duration = String.format(Locale.ROOT, "%.2fs", inflow > 0.0001 && size > 0.0 ? size / inflow : 0.0);
            k.text(tr("junction.charge_duration", "§e" + duration), x + 175, y + 68, Theme.MUTED);
        }

        int modeY = y + 102;
        k.text(k.font.plainSubstrByWidth(tr("junction.split_mode_label"), 54), x + 14, modeY + 3, Theme.MUTED);
        for (int i = 0; i < SPLIT_MODES.length; i++) {
            CoreModelTypes.SplitMode mode = SPLIT_MODES[i];
            if (k.tab(tr("junction.split_mode." + SPLIT_KEYS[i]), x + 72 + i * 87, modeY, 82, 14, splitMode == mode, () -> splitMode = mode)) {
                tip(k, "junction." + SPLIT_KEYS[i] + "_tooltip");
            }
        }
        drawRows(k, x, y + 120);
    }

    private int maxScroll() {
        return Math.max(0, rows.size() - 3);
    }

    private void drawRows(ClientDialog.Kit k, int x, int headerY) {
        k.text("── " + tr("junction.port_allocation") + " ──", x + 14, headerY, Theme.SELECTED);
        k.button(k.font.plainSubstrByWidth("+ " + tr("junction.add_export_target"), 76), x + 160, headerY - 2, 80, 12, this::addExportTarget);
        scroll = Math.min(scroll, maxScroll());
        if (maxScroll() > 0) k.text("(" + (scroll + 1) + "/" + (maxScroll() + 1) + ")", x + w - 55, headerY, Theme.MUTED);
        if (rows.isEmpty()) {
            k.text(tr("junction.no_outgoing"), x + 14, headerY + 19, Theme.FAINT);
            return;
        }

        boolean weighted = splitMode == CoreModelTypes.SplitMode.WEIGHTED;
        for (int i = 0; i < Math.min(3, rows.size() - scroll); i++) {
            Row row = rows.get(scroll + i);
            int rowY = headerY + 15 + i * 22;
            if (row.edge == null) {
                CoreStoragePages.Page page = CoreStorage.PageRegistry.resolvePage(row.pageId);
                String pageName = page != null ? nameOr(page.name, row.pageId) : row.pageId;
                boolean hover = k.hit(x + 14, rowY, 85, 14, () -> cycleTargetPage(row));
                k.text(k.font.plainSubstrByWidth("\uD83D\uDD17 " + pageName, 85), x + 14, rowY + 3, hover ? Theme.TEXT : Theme.INPUT);
                k.text("P:", x + 103, rowY + 3, Theme.MUTED);
                place(k, row.priority, x + 115, rowY, 24);
                k.text("Cap:", x + 144, rowY + 3, Theme.MUTED);
                place(k, row.limit, x + 168, rowY, w - 200);
                k.button("✕", x + w - 24, rowY + 1, 14, 12, ClientDialog.Kit.Style.DANGER, () -> rows.remove(row));
                continue;
            }
            CoreModelNode to = parent.getGraph().findNodeById(row.edge.toNodeId());
            String label = "#" + (row.edge.outputIndex() + 1) + " → " + (to != null ? nameOr(to.name, row.edge.toNodeId()) : row.edge.toNodeId());
            if (weighted) {
                k.text(k.font.plainSubstrByWidth(label, 85), x + 14, rowY + 3, Theme.TEXT);
                k.text("P:", x + 103, rowY + 3, Theme.MUTED);
                place(k, row.priority, x + 115, rowY, 24);
                k.text("W:", x + 144, rowY + 3, Theme.MUTED);
                place(k, row.weight, x + 158, rowY, 34);
                k.text("Cap:", x + 197, rowY + 3, Theme.MUTED);
                place(k, row.limit, x + 224, rowY, w - 238);
            } else {
                k.text(k.font.plainSubstrByWidth(label, 135), x + 14, rowY + 3, Theme.TEXT);
                k.text("P:", x + 155, rowY + 3, Theme.MUTED);
                place(k, row.priority, x + 168, rowY, 28);
                k.text("Cap:", x + 202, rowY + 3, Theme.MUTED);
                place(k, row.limit, x + 226, rowY, w - 240);
            }
        }
    }

    private boolean pageTaken(String pageId, Row except) {
        return rows.stream().anyMatch(r -> r != except && pageId.equals(r.pageId));
    }

    /** Adds an other-page target for the first page that has none yet. */
    private void addExportTarget() {
        getCandidatePages().stream().map(p -> p.id).filter(id -> !pageTaken(id, null)).findFirst()
                .ifPresent(id -> rows.add(new Row(null, id, 0, 1, 0.0)));
    }

    /** Moves an other-page target to the next page that no other target uses. */
    private void cycleTargetPage(Row row) {
        List<String> pages = getCandidatePages().stream().map(p -> p.id).toList();
        int cur = pages.indexOf(row.pageId);
        for (int step = 1; step <= pages.size(); step++) {
            String id = pages.get((cur + step) % pages.size());
            if (!pageTaken(id, row)) {
                row.pageId = id;
                return;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (activeTab != 1 || maxScroll() <= 0 || !ClientDialog.inside(mouseX, mouseY, x(), y(), w, h)) return false;
        int old = scroll;
        scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(delta)));
        return scroll != old;
    }

    /** A click focuses the edit box under it and unfocuses the others; anything else goes to the parts drawn. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!visible) return false;
        EditBox hit = null;
        for (EditBox box : shown) {
            boolean over = box.isMouseOver(mouseX, mouseY);
            box.setFocused(over);
            if (over) hit = box;
        }
        if (hit != null) hit.mouseClicked(mouseX, mouseY, button);
        return hit != null || super.mouseClicked(mouseX, mouseY, button);
    }

    /** What the consumers on output 0 still need after their other suppliers. */
    private double downstreamDemand() {
        CoreModelGraph graph = parent.getGraph();
        double totalDeficit = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.fromNodeId().equals(targetNode.id) || edge.outputIndex() != 0) continue;
            CoreModelNode consumer = graph.findNodeById(edge.toNodeId());
            if (consumer == null) continue;
            double demand = CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, edge.inputIndex());
            double otherSupply = 0.0;
            for (CoreModelGraph.ConnectionEdge other : graph.getConnections()) {
                if (other.toNodeId().equals(consumer.id) && other.inputIndex() == edge.inputIndex() && !other.fromNodeId().equals(targetNode.id)) {
                    otherSupply += CoreSolverEdges.getEdgeAllocatedFlow(graph, other, null);
                }
            }
            totalDeficit += Math.max(0.0, demand - otherSupply);
        }
        return totalDeficit;
    }

    /** What the producers feeding input 0 have left after their other consumers. */
    private double upstreamInflow() {
        CoreModelGraph graph = parent.getGraph();
        double totalAvailable = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(targetNode.id) || edge.inputIndex() != 0) continue;
            CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
            if (producer == null) continue;
            double prodRate = CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, edge.outputIndex());
            double otherDemand = 0.0;
            for (CoreModelGraph.ConnectionEdge other : graph.getConnections()) {
                if (!other.fromNodeId().equals(producer.id) || other.outputIndex() != edge.outputIndex() || other.toNodeId().equals(targetNode.id)) continue;
                CoreModelNode consumer = graph.findNodeById(other.toNodeId());
                if (consumer != null) {
                    otherDemand += CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, other.inputIndex());
                }
            }
            totalAvailable += Math.max(0.0, prodRate - otherDemand);
        }
        return totalAvailable;
    }

    private void applyChanges() {
        CoreModelGraph graph = parent.getGraph();
        targetNode.setSupplyMode(selectedMode);
        targetNode.setJunctionSplitMode(splitMode);

        String entered = nameEditBox.getValue().trim();
        String oldName = targetNode.name;
        if (entered.isEmpty()) {
            targetNode.hasCustomName = false;
            CoreModelRecipe.Stack bound = targetNode.getRerouteIngredient();
            targetNode.setName(bound != null ? bound.getDisplayName() : "Reroute");
        } else if (!entered.equals(oldName)) {
            targetNode.setName(entered);
            targetNode.hasCustomName = true;
            parent.recordCommand(CoreHistoryCommands.ModifyProperty.customName(targetNode.id, oldName, entered));
        }

        if (selectedMode == CoreModelTypes.Supply.FIXED_RATE) {
            targetNode.setExternalSupplyRate(parseRateInput());
        } else if (selectedMode == CoreModelTypes.Supply.FIXED_DRAIN) {
            targetNode.setExternalDrainRate(parseRateInput());
        } else if (selectedMode == CoreModelTypes.Supply.LINKED_JUNCTION) {
            targetNode.asJunction().setLinkedSource(linkedSourcePageId, linkedSourceNodeId);
            syncBoundIngredientFromLinkedSource();
        } else {
            targetNode.asJunction().setLinkedSource("", "");
            targetNode.asJunction().setAllocatedInputRate(0.0);
        }
        targetNode.setJunctionBuffer(isBuffer);
        targetNode.setJunctionBufferSize(Math.max(0.0, num(bufferSizeEditBox)));

        if (isAnchor && isRateMode(selectedMode)) {
            graph.setBaseNode(targetNode);
        } else if (targetNode.isBaseNode) {
            graph.setBaseNode(null);
        }

        List<CoreModelPorts.CrossPageTarget> targets = new ArrayList<>();
        for (Row row : rows) {
            int priority = Math.max(0, Math.min(99, (int) num(row.priority)));
            double cap = Math.max(0.0, num(row.limit));
            CoreModelGraph.ConnectionEdge e = row.edge;
            if (e == null) {
                targets.add(new CoreModelPorts.CrossPageTarget(row.pageId, priority, cap));
                continue;
            }
            double weight = row.weight.getValue().isBlank() ? e.weight() : Math.max(0.0, num(row.weight));
            graph.setConnectionProperties(e.fromNodeId(), e.outputIndex(), e.toNodeId(), e.inputIndex(), cap, priority, weight);
        }
        targetNode.asJunction().setExportTargets(targets);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Graph.JunctionConfigured(graph, targetNode, selectedMode));

        CoreSolverWorkspace.coordinate(CoreStorage.getInstance().pageManager.getPages());
        parent.markSummaryDirty();
        parent.rebuildWidgets();
        close();
    }

    /** The typed rate per second: a rate with its own unit, or a plain number in the unit shown on screen. */
    private double parseRateInput() {
        CoreModelRecipe.Stack bound = targetNode.getRerouteIngredient();
        OptionalDouble parsed = ClientGui.RateParser.parseRate(rateEditBox.getValue(), bound != null && bound.isFluid(), ClientGuiFormat.getActiveTimeUnit());
        return Math.max(0.0, parsed.isPresent() ? parsed.getAsDouble() : num(rateEditBox) / timeFactor());
    }

    private static String formatWeight(double weight) {
        if (!Double.isFinite(weight) || weight < 0.0) return "1";
        if (weight == Math.floor(weight)) return String.valueOf((long) weight);
        return String.format(Locale.ROOT, "%.2f", weight).replaceAll("\\.?0+$", "");
    }

    private static String formatRate(double rate) {
        if (rate <= 0.0) return "0.0";
        String pattern = rate >= 100.0 ? "%.2f" : (rate >= 1.0 ? "%.3f" : "%.4f");
        return String.format(Locale.ROOT, pattern, rate).replaceAll("\\.?0+$", "");
    }

    /** The number in a box, or 0 when it is not one. */
    private static double num(EditBox box) {
        try {
            double val = Double.parseDouble(box.getValue().trim());
            return Double.isFinite(val) ? val : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private EditBox focusedBox() {
        return shown.stream().filter(EditBox::isFocused).findFirst().orElse(null);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        EditBox focused = focusedBox();
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
        else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) applyChanges();
        else if (focused != null) focused.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        EditBox focused = focusedBox();
        return focused != null && focused.charTyped(codePoint, modifiers);
    }
}
