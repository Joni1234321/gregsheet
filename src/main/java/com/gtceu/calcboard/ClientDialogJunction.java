package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Modal dialog for configuring external supply mode, priority flow allocation,
 * and batch accumulation buffer for Junction/Reroute nodes (RFC-020).
 */
public class ClientDialogJunction implements ClientDialog.Modal {

    private static final int DIALOG_WIDTH = 340;
    private static final int DIALOG_HEIGHT = 250;
    private static final int SRC_SELECTOR_LEFT_X = 104;
    private static final int SRC_SELECTOR_RIGHT_X = 224;
    private static final CoreModelTypes.SplitMode[] SPLIT_MODES = {
            CoreModelTypes.SplitMode.PROPORTIONAL, CoreModelTypes.SplitMode.EQUAL, CoreModelTypes.SplitMode.WEIGHTED};
    private static final String[] SPLIT_KEYS = {"proportional", "equal", "weighted"};

    private final ClientGuiScreen parent;
    private CoreModelNode targetNode;
    private boolean visible = false;

    private int activeTab = 0;
    private CoreModelTypes.Supply selectedMode = CoreModelTypes.Supply.NONE;
    private CoreModelTypes.SplitMode splitMode = CoreModelTypes.SplitMode.PROPORTIONAL;
    // Created in open(); render() draws the rate and buffer boxes, so they exist whenever the dialog is shown.
    private EditBox rateEditBox;
    private EditBox nameEditBox;
    private boolean isAnchor = false;

    private boolean isBuffer = false;
    private EditBox bufferSizeEditBox;
    private int outgoingScrollOffset = 0;
    private final List<CoreModelGraph.ConnectionEdge> outgoingEdges = new ArrayList<>();
    private final Map<CoreModelGraph.ConnectionEdge, EditBox> edgeLimitEditBoxes = new LinkedHashMap<>();
    private final Map<CoreModelGraph.ConnectionEdge, EditBox> edgePriorityEditBoxes = new LinkedHashMap<>();
    private final Map<CoreModelGraph.ConnectionEdge, EditBox> edgeWeightEditBoxes = new LinkedHashMap<>();

    private String linkedSourcePageId;
    private String linkedSourceNodeId;
    private final List<CoreModelPorts.CrossPageTarget> exportTargets = new ArrayList<>();
    private final Map<CoreModelPorts.CrossPageTarget, EditBox> targetPriorityEditBoxes = new LinkedHashMap<>();
    private final Map<CoreModelPorts.CrossPageTarget, EditBox> targetLimitEditBoxes = new LinkedHashMap<>();

    public ClientDialogJunction(ClientGuiScreen parent) {
        this.parent = parent;
    }

    private static EditBox newBox(int x, int y, int w, int maxLength, String key, String value) {
        EditBox box = new EditBox(Minecraft.getInstance().font, x, y, w, 14, Component.translatable("gui.gtcalcboard.junction." + key));
        box.setMaxLength(maxLength);
        box.setValue(value);
        return box;
    }

    private static String tr(String key, Object... args) {
        return Component.translatable("gui.gtcalcboard." + key, args).getString();
    }

    private static boolean isRateMode(CoreModelTypes.Supply mode) {
        return mode == CoreModelTypes.Supply.FIXED_RATE || mode == CoreModelTypes.Supply.FIXED_DRAIN;
    }

    /** Factor from per-second rates to the rate unit shown on screen. */
    private static double timeFactor(CoreModelTypes.RateUnit unit) {
        return unit != null && !unit.isRecipeBatchMode() ? unit.getFactor() : 1.0;
    }

    private static String nameOr(String name, String fallback) {
        return name != null && !name.isEmpty() ? name : fallback;
    }

    private int left() {
        int w = parent.width > 0 ? parent.width : Minecraft.getInstance().getWindow().getGuiScaledWidth();
        return (w - DIALOG_WIDTH) / 2;
    }

    private int top() {
        int h = parent.height > 0 ? parent.height : Minecraft.getInstance().getWindow().getGuiScaledHeight();
        return (h - DIALOG_HEIGHT) / 2;
    }

    public void open(CoreModelNode node) {
        if (node == null || !node.isReroute()) return;
        targetNode = node;
        selectedMode = node.getSupplyMode();
        splitMode = node.getJunctionSplitMode();
        isBuffer = node.isJunctionBuffer();
        isAnchor = node.isBaseNode();
        activeTab = 0;
        outgoingScrollOffset = 0;
        visible = true;

        int x = left();
        int y = top();
        nameEditBox = new EditBox(Minecraft.getInstance().font, x + 32, y + 24, DIALOG_WIDTH - 42, 16, Component.translatable("gui.gtcalcboard.junction.name_hint"));
        nameEditBox.setMaxLength(48);
        nameEditBox.setValue(node.hasCustomName() ? node.getName() : "");
        updateNameHintFromBound();

        double curRate = selectedMode == CoreModelTypes.Supply.FIXED_DRAIN ? node.getExternalDrainRate() : node.getExternalSupplyRate();
        String rateText = curRate > 0 ? formatRateForEditBox(curRate * timeFactor(ClientGuiFormat.getActiveTimeUnit())) : "100.0";
        rateEditBox = newBox(x + DIALOG_WIDTH - 85, y + 74 + CoreModelTypes.Supply.FIXED_RATE.ordinal() * 18, 75, 16, "supply_rate", rateText);

        double curBufSize = node.getJunctionBufferSize();
        bufferSizeEditBox = newBox(x + DIALOG_WIDTH - 90, y + 84, 75, 16, "buffer_size", curBufSize > 0.0 ? String.format(Locale.ROOT, "%.2f", curBufSize) : "500.0");

        initOutgoingEdges(x);
        linkedSourcePageId = node.getLinkedSourcePageId();
        linkedSourceNodeId = node.getLinkedSourceNodeId();
        exportTargets.clear();
        exportTargets.addAll(node.getExportTargets());
        initExportTargets(x);
    }

    private void initExportTargets(int x) {
        targetPriorityEditBoxes.clear();
        targetLimitEditBoxes.clear();
        for (CoreModelPorts.CrossPageTarget target : exportTargets) {
            targetPriorityEditBoxes.put(target, newBox(x + 115, -1000, 24, 6, "priority_label", String.valueOf(target.priority())));
            String limit = target.hasLimit() ? String.format(Locale.ROOT, "%.2f", target.fixedLimit()) : "0.0";
            targetLimitEditBoxes.put(target, newBox(x + 172, -1000, DIALOG_WIDTH - 210, 16, "fixed_limit", limit));
        }
    }

    private void initOutgoingEdges(int x) {
        outgoingEdges.clear();
        edgeLimitEditBoxes.clear();
        edgePriorityEditBoxes.clear();
        edgeWeightEditBoxes.clear();
        CoreModelGraph graph = parent.getGraph();
        if (graph == null) return;

        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.fromNodeId().equals(targetNode.getId())) continue;
            outgoingEdges.add(edge);
            String limit = edge.hasFixedLimit() ? String.format(Locale.ROOT, "%.2f", edge.fixedFlowLimit()) : "0.0";
            edgeLimitEditBoxes.put(edge, newBox(x + 226, -1000, DIALOG_WIDTH - 240, 16, "fixed_limit", limit));
            edgePriorityEditBoxes.put(edge, newBox(x + 168, -1000, 28, 6, "priority_label", String.valueOf(edge.priority())));
            edgeWeightEditBoxes.put(edge, newBox(x + 158, -1000, 34, 8, "weight_label", formatWeightForEditBox(edge.weight())));
        }
    }

    public void close() {
        visible = false;
        targetNode = null;
        nameEditBox = null;
        outgoingScrollOffset = 0;
        edgeLimitEditBoxes.clear();
        edgePriorityEditBoxes.clear();
        edgeWeightEditBoxes.clear();
        outgoingEdges.clear();
        exportTargets.clear();
        targetPriorityEditBoxes.clear();
        targetLimitEditBoxes.clear();
        linkedSourcePageId = null;
        linkedSourceNodeId = null;
    }

    public boolean isVisible() {
        return visible;
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (targetNode == null) return;
        GuiGraphics graphics = context.graphics();
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        Font font = Minecraft.getInstance().font;
        int x = (context.screenWidth() - DIALOG_WIDTH) / 2;
        int y = (context.screenHeight() - DIALOG_HEIGHT) / 2;

        graphics.fill(0, 0, context.screenWidth(), context.screenHeight(), 0x88000000);
        graphics.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xFF181A22);
        graphics.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF4F5B73);
        graphics.fill(x + 1, y + 1, x + DIALOG_WIDTH - 1, y + 20, 0xFF232734);

        renderHeader(graphics, font, x, y, mouseX, mouseY);

        int tabW = (DIALOG_WIDTH - 24) / 2;
        String[] tabKeys = {"junction.tab_supply_mode", "junction.tab_flow_allocation"};
        for (int i = 0; i < 2; i++) {
            int tx = x + 10 + i * (tabW + 4);
            int ty = y + 46;
            boolean selected = activeTab == i;
            boolean hover = ClientDialog.inside(mouseX, mouseY, tx, ty, tabW, 16);
            graphics.fill(tx, ty, tx + tabW, ty + 16, selected ? 0xFF283548 : (hover ? 0xFF202634 : 0xFF181C26));
            graphics.renderOutline(tx, ty, tabW, 16, selected ? 0xFF38BDF8 : (hover ? 0xFF64748B : 0xFF334155));
            graphics.drawCenteredString(font, tr(tabKeys[i]), tx + tabW / 2, ty + 4, selected ? 0xFF7DD3FC : (hover ? 0xFFE2E8F0 : 0xFF94A3B8));
        }

        if (activeTab == 0) {
            renderSupplyModeTab(graphics, font, x, y, mouseX, mouseY);
        } else {
            renderAllocationTab(graphics, font, x, y, mouseX, mouseY);
        }

        int btnY = y + DIALOG_HEIGHT - 24;
        int cancelX = x + DIALOG_WIDTH - 75 * 2 - 14;
        boolean cancelHover = ClientDialog.inside(mouseX, mouseY, cancelX, btnY, 75, 18);
        graphics.fill(cancelX, btnY, cancelX + 75, btnY + 18, cancelHover ? 0xFF475569 : 0xFF334155);
        graphics.renderOutline(cancelX, btnY, 75, 18, 0xFF64748B);
        graphics.drawCenteredString(font, tr("cancel_btn"), cancelX + 37, btnY + 5, 0xFFFFFFFF);

        int applyX = x + DIALOG_WIDTH - 75 - 8;
        boolean applyHover = ClientDialog.inside(mouseX, mouseY, applyX, btnY, 75, 18);
        graphics.fill(applyX, btnY, applyX + 75, btnY + 18, applyHover ? 0xFF2A6840 : 0xFF1E4D2F);
        graphics.renderOutline(applyX, btnY, 75, 18, 0xFF359050);
        graphics.drawCenteredString(font, "✔ " + tr("apply_btn"), applyX + 37, btnY + 5, 0xFFFFFFFF);
    }

    private void renderHeader(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        graphics.drawString(font, "↔ " + tr("junction.dialog_title"), x + 8, y + 6, 0xFFE0E6F0, false);

        int closeX = x + DIALOG_WIDTH - 18;
        int closeY = y + 4;
        graphics.fill(closeX, closeY, closeX + 14, closeY + 14, ClientDialog.inside(mouseX, mouseY, closeX, closeY, 14, 14) ? 0xFF882222 : 0xFF442222);
        graphics.drawCenteredString(font, "✕", closeX + 7, closeY + 3, 0xFFFFFFFF);

        CoreModelRecipe.Stack boundStack = targetNode.getRerouteIngredient();
        int previewY = y + 24;
        if (boundStack != null) {
            ClientRender.Ingredients.render(graphics, boundStack, x + 10, previewY);
        } else {
            graphics.drawString(font, "↔", x + 13, previewY + 4, 0xFF94A3B8, false);
        }

        if (nameEditBox != null) {
            nameEditBox.setX(x + 32);
            nameEditBox.setY(previewY);
            nameEditBox.setWidth(DIALOG_WIDTH - 42);
            nameEditBox.render(graphics, mouseX, mouseY, 0);
        }
    }

    private void updateNameHintFromBound() {
        if (nameEditBox == null || targetNode == null) return;
        CoreModelRecipe.Stack bound = targetNode.getRerouteIngredient();
        String defaultName = bound != null ? bound.getDisplayName() : tr("tooltip.reroute_junction");
        nameEditBox.setHint(Component.literal("§8" + defaultName));
    }

    private void renderSupplyModeTab(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        CoreModelTypes.Supply[] modes = CoreModelTypes.Supply.values();
        for (int i = 0; i < modes.length; i++) {
            CoreModelTypes.Supply mode = modes[i];
            int optY = y + 68 + i * 17;
            boolean isSelected = selectedMode == mode;
            boolean isHover = ClientDialog.inside(mouseX, mouseY, x + 10, optY, DIALOG_WIDTH - 20, 14);

            int radioX = x + 14;
            int radioY = optY + 2;
            graphics.fill(radioX, radioY, radioX + 10, radioY + 10, isSelected ? 0xFF38BDF8 : (isHover ? 0xFF35445C : 0xFF232B3A));
            graphics.renderOutline(radioX, radioY, 10, 10, isSelected ? 0xFF7DD3FC : 0xFF475569);
            graphics.drawString(font, Component.translatable(mode.getTranslationKey()).getString(), x + 30, optY + 3,
                    isSelected ? 0xFFFFFFFF : (isHover ? 0xFFCBD5E1 : 0xFF94A3B8), false);

            if (isRateMode(mode) && isSelected) {
                renderRateEditBoxWithMatchButton(graphics, font, x, optY, mode, mouseX, mouseY);
            }
        }

        if (isRateMode(selectedMode)) {
            renderAnchorCheckbox(graphics, font, x, y + 176, mouseX, mouseY);
        } else if (selectedMode == CoreModelTypes.Supply.LINKED_JUNCTION) {
            renderLinkedSourceSelectors(graphics, font, x, y + 174, mouseX, mouseY);
        }
    }

    private void renderRateEditBoxWithMatchButton(GuiGraphics graphics, Font font, int x, int optY, CoreModelTypes.Supply mode, int mouseX, int mouseY) {
        int matchX = x + DIALOG_WIDTH - 24;
        String unitLabel = getRateUnitLabel();
        int unitW = font.width(unitLabel);
        int unitX = matchX - 4 - unitW;

        rateEditBox.setX(unitX - 4 - 56);
        rateEditBox.setWidth(56);
        rateEditBox.setY(optY);
        rateEditBox.render(graphics, mouseX, mouseY, 0);
        graphics.drawString(font, unitLabel, unitX, optY + 3, 0xFF94A3B8, false);

        boolean matchHover = ClientDialog.inside(mouseX, mouseY, matchX, optY, 16, 14);
        graphics.fill(matchX, optY, matchX + 16, optY + 14, matchHover ? 0xFF0284C7 : 0xFF0369A1);
        graphics.renderOutline(matchX, optY, 16, 14, matchHover ? 0xFF38BDF8 : 0xFF0284C7);
        graphics.drawString(font, "⚡", matchX + 4, optY + 3, 0xFFFFFFFF, false);

        if (ClientDialog.inside(mouseX, mouseY, unitX, optY, unitW, 14)) {
            graphics.renderTooltip(font, Component.translatable("gui.gtcalcboard.junction.supply_rate_unit_tooltip"), mouseX, mouseY);
        } else if (matchHover) {
            boolean fixedRate = mode == CoreModelTypes.Supply.FIXED_RATE;
            double rate = fixedRate ? calculateConnectedDownstreamDemand() : calculateConnectedUpstreamInflow();
            CoreModelRecipe.Stack rStack = targetNode.getRerouteIngredient();
            String formatted = ClientGuiFormat.formatRate(rate, rStack != null && rStack.isFluid());
            graphics.renderTooltip(font, Component.translatable(fixedRate ? "gui.gtcalcboard.junction.match_demand_tooltip" : "gui.gtcalcboard.junction.match_inflow_tooltip", formatted), mouseX, mouseY);
        }
    }

    private String getRateUnitLabel() {
        CoreModelRecipe.Stack stack = targetNode.getRerouteIngredient();
        if (stack != null && stack.isStressUnit()) return "SU";
        String suffix = ClientGuiFormat.getActiveTimeUnit().getSuffix();
        if (stack != null && stack.isFluid()) {
            return (ClientGuiFormat.getActiveFluidUnitMode() == CoreModelTypes.FluidUnit.ALWAYS_B ? "B" : "mB") + suffix;
        }
        return suffix;
    }

    private void renderAnchorCheckbox(GuiGraphics graphics, Font font, int x, int anchorY, int mouseX, int mouseY) {
        int cbX = x + 14;
        int cbY = anchorY + 2;
        boolean isHover = ClientDialog.inside(mouseX, mouseY, x + 10, anchorY, DIALOG_WIDTH - 20, 16);
        graphics.fill(cbX, cbY, cbX + 10, cbY + 10, isAnchor ? 0xFF886600 : (isHover ? 0xFF35445C : 0xFF232B3A));
        graphics.renderOutline(cbX, cbY, 10, 10, isAnchor ? 0xFFFFD700 : 0xFF475569);
        if (isAnchor) {
            graphics.drawString(font, "✔", cbX + 2, cbY + 1, 0xFFFFEE55, false);
        }
        graphics.drawString(font, "⌖ " + tr("junction.anchor_checkbox"), x + 30, anchorY + 3, isAnchor ? 0xFFFFD700 : (isHover ? 0xFFCBD5E1 : 0xFF94A3B8), false);
        if (isHover) {
            graphics.renderTooltip(font, Component.translatable("gui.gtcalcboard.junction.anchor_tooltip"), mouseX, mouseY);
        }
    }

    private void renderLinkedSourceSelectors(GuiGraphics graphics, Font font, int x, int startY, int mouseX, int mouseY) {
        CoreStoragePages.Page curPage = findCurrentSelectedPage(getCandidatePages());
        CoreModelNode curJunction = findCurrentSelectedJunction(getCandidateJunctions(curPage));

        int leftX = x + SRC_SELECTOR_LEFT_X;
        int rightX = x + SRC_SELECTOR_RIGHT_X;
        int boxW = rightX - (leftX + 16) - 4;

        int row1Y = startY + 2;
        String pageName = curPage != null ? nameOr(curPage.getName(), curPage.getId()) : "None";
        renderSelectorRow(graphics, font, x, row1Y, tr("junction.source_page_label") + ":", pageName, leftX, rightX, boxW, mouseX, mouseY);

        int searchX = rightX + 18;
        int searchW = x + DIALOG_WIDTH - 14 - searchX;
        boolean searchHover = ClientDialog.inside(mouseX, mouseY, searchX, row1Y, searchW, 14);
        graphics.fill(searchX, row1Y, searchX + searchW, row1Y + 14, searchHover ? 0xFF0284C7 : 0xFF1E293B);
        graphics.renderOutline(searchX, row1Y, searchW, 14, searchHover ? 0xFF38BDF8 : 0xFF475569);
        String searchLabel = font.plainSubstrByWidth("🔍 " + tr("junction.search_source"), searchW - 4);
        graphics.drawCenteredString(font, searchLabel, searchX + searchW / 2, row1Y + 3, searchHover ? 0xFFFFFFFF : 0xFF94A3B8);

        int row2Y = startY + 20;
        String junctionName = curJunction != null ? nameOr(curJunction.getName(), curJunction.getId()) : "None";
        renderSelectorRow(graphics, font, x, row2Y, tr("junction.source_junction_label") + ":", junctionName, leftX, rightX, boxW, mouseX, mouseY);
        renderSourceJunctionStatus(graphics, font, rightX + 18, row2Y + 3, curPage, curJunction, mouseX, mouseY);
    }

    /** Caption, ◀ arrow, name box and ▶ arrow. */
    private static void renderSelectorRow(GuiGraphics graphics, Font font, int x, int rowY, String caption, String value, int leftX, int rightX, int boxW, int mouseX, int mouseY) {
        graphics.drawString(font, caption, x + 14, rowY + 3, 0xFF94A3B8, false);
        renderNavArrow(graphics, font, leftX, rowY, "◀", mouseX, mouseY);
        int boxX = leftX + 16;
        graphics.fill(boxX, rowY, boxX + boxW, rowY + 14, 0xFF0F172A);
        graphics.renderOutline(boxX, rowY, boxW, 14, 0xFF334155);
        graphics.drawString(font, font.plainSubstrByWidth(value, boxW - 8), boxX + 4, rowY + 3, 0xFFE2E8F0, false);
        renderNavArrow(graphics, font, rightX, rowY, "▶", mouseX, mouseY);
    }

    private static void renderNavArrow(GuiGraphics graphics, Font font, int ax, int ay, String arrow, int mouseX, int mouseY) {
        boolean hover = ClientDialog.inside(mouseX, mouseY, ax, ay, 14, 14);
        graphics.fill(ax, ay, ax + 14, ay + 14, hover ? 0xFF334155 : 0xFF1E293B);
        graphics.renderOutline(ax, ay, 14, 14, hover ? 0xFF64748B : 0xFF475569);
        graphics.drawCenteredString(font, arrow, ax + 7, ay + 3, hover ? 0xFFFFFFFF : 0xFF94A3B8);
    }

    private void renderSourceJunctionStatus(GuiGraphics graphics, Font font, int sx, int sy, CoreStoragePages.Page page, CoreModelNode junction, int mouseX, int mouseY) {
        if (page == null || junction == null || page.getGraph() == null) {
            graphics.drawString(font, "§7--", sx, sy, 0xFF94A3B8, false);
            return;
        }

        CoreModelRecipe.Stack rStack = junction.getRerouteIngredient();
        CoreSolverWorkspace.SourceJunctionMetrics metrics = CoreSolverWorkspace.calculateSourceJunctionMetrics(page, junction);
        double supply = metrics.totalProduction();
        double demand = metrics.totalUsage();
        double net = supply - demand;

        String statusText;
        int statusColor;
        if (Math.abs(net) < 0.0001 && supply < 0.0001 && demand < 0.0001) {
            statusText = "0/s";
            statusColor = 0xFF94A3B8;
        } else if (net > 0.0001) {
            statusText = "+" + ClientGuiFormat.formatRate(net, rStack);
            statusColor = 0xFF34D399;
        } else if (net < -0.0001) {
            statusText = "-" + ClientGuiFormat.formatRate(-net, rStack);
            statusColor = 0xFFF87171;
        } else {
            statusText = "✔ " + ClientGuiFormat.formatRate(supply, rStack);
            statusColor = 0xFFFBBF24;
        }
        graphics.drawString(font, statusText, sx, sy, statusColor, false);

        if (ClientDialog.inside(mouseX, mouseY, sx, sy - 2, font.width(statusText), 14)) {
            String prodStr = Double.isInfinite(metrics.totalProduction()) ? "∞" : "+" + ClientGuiFormat.formatRate(metrics.totalProduction(), rStack);
            String usageStr = "-" + ClientGuiFormat.formatRate(metrics.totalUsage(), rStack);
            String surplusStr = metrics.availableSurplus() > 0.0001 ? "§a+" + ClientGuiFormat.formatRate(metrics.availableSurplus(), rStack) : "§70/s";
            List<Component> tipLines = List.of(
                    Component.literal("§6" + nameOr(junction.getName(), junction.getId())),
                    Component.literal("§7" + tr("junction.source_total_production", "§a" + prodStr)),
                    Component.literal("§7" + tr("junction.source_total_usage", "§c" + usageStr)),
                    Component.literal("§7" + tr("junction.source_available_surplus", surplusStr)));
            graphics.renderComponentTooltip(font, tipLines, mouseX, mouseY);
        }
    }

    /** Pages a linked junction can draw from: every page except the active one. */
    private List<CoreStoragePages.Page> getCandidatePages() {
        CoreStorage storage = CoreStorage.getInstance();
        CoreStoragePages.Page active = storage.getActivePage();
        String activeId = active != null ? active.getId() : "";
        return storage.getPages().stream().filter(p -> !p.getId().equals(activeId)).toList();
    }

    /** Junctions on the page that carry the same ingredient (or any junction if either side is unbound). */
    private List<CoreModelNode> getCandidateJunctions(CoreStoragePages.Page page) {
        if (page == null || page.getGraph() == null) return List.of();
        CoreModelRecipe.Stack bound = targetNode != null ? targetNode.getRerouteIngredient() : null;
        return page.getGraph().getNodes().stream()
                .filter(n -> n.isReroute() && (bound == null || n.getRerouteIngredient() == null || bound.matches(n.getRerouteIngredient())))
                .toList();
    }

    private CoreStoragePages.Page findCurrentSelectedPage(List<CoreStoragePages.Page> pages) {
        if (pages.isEmpty()) return null;
        for (CoreStoragePages.Page p : pages) {
            if (p.getId().equals(linkedSourcePageId)) return p;
        }
        linkedSourcePageId = pages.get(0).getId();
        return pages.get(0);
    }

    private CoreModelNode findCurrentSelectedJunction(List<CoreModelNode> junctions) {
        if (junctions.isEmpty()) return null;
        for (CoreModelNode n : junctions) {
            if (n.getId().equals(linkedSourceNodeId)) return n;
        }
        linkedSourceNodeId = junctions.get(0).getId();
        return junctions.get(0);
    }

    private void syncBoundIngredientFromLinkedSource() {
        if (targetNode == null) return;
        CoreStoragePages.Page curPage = findCurrentSelectedPage(getCandidatePages());
        if (curPage == null) return;
        CoreModelNode srcNode = findCurrentSelectedJunction(getCandidateJunctions(curPage));
        if (srcNode != null && srcNode.getRerouteIngredient() != null) {
            targetNode.bindRerouteIngredient(srcNode.getRerouteIngredient().copy());
        }
    }

    private static int indexOfId(List<String> ids, String id) {
        int idx = ids.indexOf(id);
        return Math.max(idx, 0);
    }

    private void cycleSourcePage(int dir) {
        List<CoreStoragePages.Page> pages = getCandidatePages();
        if (pages.isEmpty()) return;
        int idx = indexOfId(pages.stream().map(CoreStoragePages.Page::getId).toList(), linkedSourcePageId);
        CoreStoragePages.Page next = pages.get((idx + dir + pages.size()) % pages.size());
        linkedSourcePageId = next.getId();
        List<CoreModelNode> junctions = getCandidateJunctions(next);
        linkedSourceNodeId = !junctions.isEmpty() ? junctions.get(0).getId() : null;
        ClientDialog.clickSound(1.0F);
    }

    private void cycleSourceJunction(int dir) {
        List<CoreModelNode> junctions = getCandidateJunctions(findCurrentSelectedPage(getCandidatePages()));
        if (junctions.isEmpty()) return;
        int idx = indexOfId(junctions.stream().map(CoreModelNode::getId).toList(), linkedSourceNodeId);
        linkedSourceNodeId = junctions.get((idx + dir + junctions.size()) % junctions.size()).getId();
        ClientDialog.clickSound(1.0F);
    }

    private boolean checkLinkedSourceSelectorsClicked(int x, int startY, double mouseX, double mouseY) {
        int leftX = x + SRC_SELECTOR_LEFT_X;
        int rightX = x + SRC_SELECTOR_RIGHT_X;
        int boxX = leftX + 16;
        int boxW = rightX - boxX - 4;
        int searchX = rightX + 18;
        int searchW = x + DIALOG_WIDTH - 14 - searchX;

        int row1Y = startY + 2;
        if (mouseY >= row1Y && mouseY <= row1Y + 14) {
            if (mouseX >= leftX && mouseX <= leftX + 14) {
                cycleSourcePage(-1);
                return true;
            }
            if (mouseX >= rightX && mouseX <= rightX + 14) {
                cycleSourcePage(1);
                return true;
            }
            if ((mouseX >= boxX && mouseX <= boxX + boxW) || (mouseX >= searchX && mouseX <= searchX + searchW)) {
                parent.openCrossPageSourceSearchDialog(targetNode, linkedSourcePageId, linkedSourceNodeId, (pageId, nodeId) -> {
                    linkedSourcePageId = pageId;
                    linkedSourceNodeId = nodeId;
                    syncBoundIngredientFromLinkedSource();
                    updateNameHintFromBound();
                });
                ClientDialog.clickSound(1.0F);
                return true;
            }
        }
        int row2Y = startY + 20;
        if (mouseY >= row2Y && mouseY <= row2Y + 14) {
            if (mouseX >= leftX && mouseX <= leftX + 14) {
                cycleSourceJunction(-1);
                return true;
            }
            if (mouseX >= rightX && mouseX <= rightX + 14) {
                cycleSourceJunction(1);
                return true;
            }
        }
        return false;
    }

    private void renderAllocationTab(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        CoreModelGraph graph = parent.getGraph();
        double inflow = graph != null ? CoreSolverLinear.Matrix.getEffectiveProducerOutputRate(graph, targetNode, 0) : 0.0;
        CoreModelRecipe.Stack rStack = targetNode.getRerouteIngredient();
        graphics.drawString(font, "§7" + tr("junction.total_inflow", "§b" + ClientGuiFormat.formatRate(inflow, rStack)), x + 14, y + 68, 0xFFE2E8F0, false);

        // Buffer / pass-through toggle
        int toggleY = y + 84;
        int radioX = x + 14;
        graphics.fill(radioX, toggleY + 1, radioX + 10, toggleY + 11, isBuffer ? 0xFF38BDF8 : 0xFF232B3A);
        graphics.renderOutline(radioX, toggleY + 1, 10, 10, isBuffer ? 0xFF7DD3FC : 0xFF475569);
        graphics.drawString(font, tr(isBuffer ? "junction.mode_buffer" : "junction.mode_passthrough"), x + 30, toggleY + 2, isBuffer ? 0xFFFFFFFF : 0xFF94A3B8, false);
        if (isBuffer) {
            bufferSizeEditBox.setX(x + DIALOG_WIDTH - 90);
            bufferSizeEditBox.setY(toggleY - 1);
            bufferSizeEditBox.render(graphics, mouseX, mouseY, 0);
            double bufSize = parseDoubleSafe(bufferSizeEditBox.getValue());
            double chargeDur = inflow > 0.0001 && bufSize > 0.0 ? bufSize / inflow : 0.0;
            String durStr = String.format(Locale.ROOT, "%.2fs", chargeDur);
            graphics.drawString(font, "§7" + tr("junction.charge_duration", "§e" + durStr), x + 175, y + 68, 0xFFCBD5E1, false);
        }

        // Split mode buttons
        int modeY = y + 102;
        graphics.drawString(font, font.plainSubstrByWidth(tr("junction.split_mode_label"), 54), x + 14, modeY + 3, 0xFFCBD5E1, false);
        for (int i = 0; i < SPLIT_MODES.length; i++) {
            int btnX = x + 72 + i * 87;
            boolean selected = splitMode == SPLIT_MODES[i];
            boolean hover = ClientDialog.inside(mouseX, mouseY, btnX, modeY, 82, 14);
            graphics.fill(btnX, modeY, btnX + 82, modeY + 14, selected ? 0xFF0284C7 : (hover ? 0xFF334155 : 0xFF1E293B));
            graphics.renderOutline(btnX, modeY, 82, 14, selected ? 0xFF38BDF8 : (hover ? 0xFF64748B : 0xFF475569));
            graphics.drawCenteredString(font, tr("junction.split_mode." + SPLIT_KEYS[i]), btnX + 41, modeY + 3, selected ? 0xFFFFFFFF : (hover ? 0xFFF1F5F9 : 0xFF94A3B8));
            if (hover) {
                graphics.renderTooltip(font, Component.translatable("gui.gtcalcboard.junction." + SPLIT_KEYS[i] + "_tooltip"), mouseX, mouseY);
            }
        }

        renderOutgoingList(graphics, font, x, y, mouseX, mouseY);
    }

    private void renderOutgoingList(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        int listHeaderY = y + 120;
        graphics.drawString(font, "§6── " + tr("junction.port_allocation") + " ──", x + 14, listHeaderY, 0xFFD97706, false);

        int addX = x + 160;
        int addY = listHeaderY - 2;
        boolean addHover = ClientDialog.inside(mouseX, mouseY, addX, addY, 80, 12);
        graphics.fill(addX, addY, addX + 80, addY + 12, addHover ? 0xFF0284C7 : 0xFF1E293B);
        graphics.renderOutline(addX, addY, 80, 12, addHover ? 0xFF38BDF8 : 0xFF475569);
        graphics.drawCenteredString(font, font.plainSubstrByWidth("+ " + tr("junction.add_export_target"), 76), addX + 40, addY + 2, addHover ? 0xFFFFFFFF : 0xFF94A3B8);

        int totalItems = outgoingEdges.size() + exportTargets.size();
        int maxScroll = Math.max(0, totalItems - 3);
        if (maxScroll > 0) {
            graphics.drawString(font, String.format("§7(%d/%d)", outgoingScrollOffset + 1, maxScroll + 1), x + DIALOG_WIDTH - 55, listHeaderY, 0xFF94A3B8, false);
        }

        // Boxes of rows scrolled out of view are parked off screen so they cannot be clicked.
        for (Map<?, EditBox> map : List.<Map<?, EditBox>>of(edgeLimitEditBoxes, edgePriorityEditBoxes, edgeWeightEditBoxes, targetPriorityEditBoxes, targetLimitEditBoxes)) {
            map.values().forEach(eb -> eb.setY(-1000));
        }

        int listStartY = y + 135;
        if (totalItems == 0) {
            graphics.drawString(font, "§8" + tr("junction.no_outgoing"), x + 14, listStartY + 4, 0xFF64748B, false);
            return;
        }

        CoreModelGraph graph = parent.getGraph();
        boolean isWeighted = splitMode == CoreModelTypes.SplitMode.WEIGHTED;
        int visibleCount = Math.min(3, totalItems - outgoingScrollOffset);
        for (int i = 0; i < visibleCount; i++) {
            int itemIdx = outgoingScrollOffset + i;
            int rowY = listStartY + i * 22;
            if (itemIdx < outgoingEdges.size()) {
                renderEdgeRow(graphics, font, graph, outgoingEdges.get(itemIdx), x, rowY, isWeighted, mouseX, mouseY);
            } else {
                renderExportTargetRow(graphics, font, x, rowY, exportTargets.get(itemIdx - outgoingEdges.size()), mouseX, mouseY);
            }
        }
    }

    private static void placeBox(GuiGraphics graphics, EditBox eb, int bx, int rowY, int w, int mouseX, int mouseY) {
        if (eb == null) return;
        eb.setX(bx);
        eb.setWidth(w);
        eb.setY(rowY);
        eb.render(graphics, mouseX, mouseY, 0);
    }

    private void renderEdgeRow(GuiGraphics graphics, Font font, CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, int x, int rowY, boolean isWeighted, int mouseX, int mouseY) {
        CoreModelNode toNode = graph != null ? graph.findNodeById(edge.toNodeId()) : null;
        String toName = toNode != null && toNode.getName() != null && !toNode.getName().isBlank() ? toNode.getName() : edge.toNodeId();
        String portLabel = String.format("#%d → %s", edge.outputIndex() + 1, toName);
        EditBox ebLimit = edgeLimitEditBoxes.get(edge);
        EditBox ebPri = edgePriorityEditBoxes.get(edge);

        if (isWeighted) {
            graphics.drawString(font, font.plainSubstrByWidth(portLabel, 85), x + 14, rowY + 3, 0xFFE2E8F0, false);
            graphics.drawString(font, "P:", x + 103, rowY + 3, 0xFF94A3B8, false);
            placeBox(graphics, ebPri, x + 115, rowY, 24, mouseX, mouseY);
            graphics.drawString(font, "W:", x + 144, rowY + 3, 0xFF94A3B8, false);
            placeBox(graphics, edgeWeightEditBoxes.get(edge), x + 158, rowY, 34, mouseX, mouseY);
            graphics.drawString(font, "Cap:", x + 197, rowY + 3, 0xFF94A3B8, false);
            placeBox(graphics, ebLimit, x + 224, rowY, DIALOG_WIDTH - 238, mouseX, mouseY);
        } else {
            graphics.drawString(font, font.plainSubstrByWidth(portLabel, 135), x + 14, rowY + 3, 0xFFE2E8F0, false);
            graphics.drawString(font, "P:", x + 155, rowY + 3, 0xFF94A3B8, false);
            placeBox(graphics, ebPri, x + 168, rowY, 28, mouseX, mouseY);
            graphics.drawString(font, "Cap:", x + 202, rowY + 3, 0xFF94A3B8, false);
            placeBox(graphics, ebLimit, x + 226, rowY, DIALOG_WIDTH - 240, mouseX, mouseY);
        }
    }

    private void renderExportTargetRow(GuiGraphics graphics, Font font, int x, int rowY, CoreModelPorts.CrossPageTarget target, int mouseX, int mouseY) {
        CoreStoragePages.Page targetPage = CoreStorage.PageRegistry.resolvePage(target.targetPageId());
        String pageName = targetPage != null ? nameOr(targetPage.getName(), target.targetPageId()) : target.targetPageId();
        boolean labelHover = ClientDialog.inside(mouseX, mouseY, x + 14, rowY, 85, 14);
        graphics.drawString(font, font.plainSubstrByWidth("\uD83D\uDD17 " + pageName, 85), x + 14, rowY + 3, labelHover ? 0xFF7DD3FC : 0xFF38BDF8, false);

        graphics.drawString(font, "P:", x + 103, rowY + 3, 0xFF94A3B8, false);
        placeBox(graphics, targetPriorityEditBoxes.get(target), x + 115, rowY, 24, mouseX, mouseY);
        graphics.drawString(font, "Cap:", x + 144, rowY + 3, 0xFF94A3B8, false);
        placeBox(graphics, targetLimitEditBoxes.get(target), x + 168, rowY, DIALOG_WIDTH - 200, mouseX, mouseY);

        int delX = x + DIALOG_WIDTH - 24;
        boolean delHover = ClientDialog.inside(mouseX, mouseY, delX, rowY, 14, 12);
        graphics.fill(delX, rowY + 1, delX + 14, rowY + 13, delHover ? 0xFF882222 : 0xFF3B1515);
        graphics.renderOutline(delX, rowY + 1, 14, 12, delHover ? 0xFFEF4444 : 0xFF6B2121);
        graphics.drawCenteredString(font, "✕", delX + 7, rowY + 3, 0xFFFFFFFF);
    }

    /** Adds an export target for the first page that has none yet. */
    private void addExportTarget(int x) {
        Set<String> existing = new HashSet<>();
        exportTargets.forEach(t -> existing.add(t.targetPageId()));
        for (CoreStoragePages.Page p : getCandidatePages()) {
            if (existing.contains(p.getId())) continue;
            exportTargets.add(new CoreModelPorts.CrossPageTarget(p.getId(), 0, 0.0));
            initExportTargets(x);
            ClientDialog.clickSound(1.0F);
            return;
        }
    }

    /** Moves an export target to the next page that no other target uses, keeping its edit boxes. */
    private void cycleExportTargetPage(int targetIdx) {
        if (targetIdx < 0 || targetIdx >= exportTargets.size()) return;
        List<CoreStoragePages.Page> pages = getCandidatePages();
        if (pages.size() <= 1) return;
        CoreModelPorts.CrossPageTarget current = exportTargets.get(targetIdx);

        Set<String> otherExisting = new HashSet<>();
        for (int i = 0; i < exportTargets.size(); i++) {
            if (i != targetIdx) otherExisting.add(exportTargets.get(i).targetPageId());
        }
        int curIdx = pages.stream().map(CoreStoragePages.Page::getId).toList().indexOf(current.targetPageId());

        for (int step = 1; step <= pages.size(); step++) {
            String candidateId = pages.get((curIdx + step) % pages.size()).getId();
            if (otherExisting.contains(candidateId)) continue;
            EditBox ebPri = targetPriorityEditBoxes.remove(current);
            EditBox ebLimit = targetLimitEditBoxes.remove(current);
            CoreModelPorts.CrossPageTarget updated = new CoreModelPorts.CrossPageTarget(candidateId, current.priority(), current.fixedLimit());
            exportTargets.set(targetIdx, updated);
            if (ebPri != null) targetPriorityEditBoxes.put(updated, ebPri);
            if (ebLimit != null) targetLimitEditBoxes.put(updated, ebLimit);
            ClientDialog.clickSound(1.0F);
            return;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (activeTab != 1) return false;
        int x = left();
        int y = top();
        int maxScroll = Math.max(0, outgoingEdges.size() + exportTargets.size() - 3);
        if (maxScroll <= 0 || !ClientDialog.inside(mouseX, mouseY, x, y, DIALOG_WIDTH, DIALOG_HEIGHT)) return false;
        int oldOffset = outgoingScrollOffset;
        outgoingScrollOffset = Math.max(0, Math.min(maxScroll, outgoingScrollOffset - (int) Math.signum(delta)));
        return outgoingScrollOffset != oldOffset;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (targetNode == null) return false;
        int x = left();
        int y = top();

        if (ClientDialog.inside(mouseX, mouseY, x + DIALOG_WIDTH - 18, y + 4, 14, 14)) {
            close();
            return true;
        }
        if (checkEditBoxClicked(nameEditBox, mouseX, mouseY, button)) return true;

        int tabW = (DIALOG_WIDTH - 24) / 2;
        for (int i = 0; i < 2; i++) {
            if (ClientDialog.inside(mouseX, mouseY, x + 10 + i * (tabW + 4), y + 46, tabW, 16)) {
                activeTab = i;
                ClientDialog.clickSound(1.0F);
                return true;
            }
        }

        if (activeTab == 0) {
            if (isRateMode(selectedMode)) {
                if (checkEditBoxClicked(rateEditBox, mouseX, mouseY, button)) return true;
                if (checkMatchFlowClicked(x, y, mouseX, mouseY)) return true;
                if (ClientDialog.inside(mouseX, mouseY, x + 10, y + 178, DIALOG_WIDTH - 20, 16)) {
                    isAnchor = !isAnchor;
                    ClientDialog.clickSound(1.0F);
                    return true;
                }
            } else if (selectedMode == CoreModelTypes.Supply.LINKED_JUNCTION) {
                if (checkLinkedSourceSelectorsClicked(x, y + 174, mouseX, mouseY)) return true;
            }
            if (checkRadioSelection(x, y, mouseX, mouseY)) return true;
        } else {
            if (isBuffer && checkEditBoxClicked(bufferSizeEditBox, mouseX, mouseY, button)) return true;
            if (ClientDialog.inside(mouseX, mouseY, x + 10, y + 84, 190, 16)) {
                isBuffer = !isBuffer;
                ClientDialog.clickSound(1.0F);
                return true;
            }
            if (checkSplitModeClicked(x, y, mouseX, mouseY)) return true;
            if (ClientDialog.inside(mouseX, mouseY, x + 160, y + 118, 80, 12)) {
                addExportTarget(x);
                return true;
            }
            if (checkOutgoingRowsClicked(x, y, mouseX, mouseY, button)) return true;
        }

        int btnY = y + DIALOG_HEIGHT - 24;
        if (ClientDialog.inside(mouseX, mouseY, x + DIALOG_WIDTH - 75 * 2 - 14, btnY, 75, 18)) {
            close();
            return true;
        }
        if (ClientDialog.inside(mouseX, mouseY, x + DIALOG_WIDTH - 75 - 8, btnY, 75, 18)) {
            applyChanges();
            return true;
        }
        return false;
    }

    private boolean checkOutgoingRowsClicked(int x, int y, double mouseX, double mouseY, int button) {
        int visibleCount = Math.min(3, outgoingEdges.size() + exportTargets.size() - outgoingScrollOffset);
        for (int i = 0; i < visibleCount; i++) {
            int itemIdx = outgoingScrollOffset + i;
            int rowY = y + 135 + i * 22;
            if (itemIdx < outgoingEdges.size()) {
                CoreModelGraph.ConnectionEdge edge = outgoingEdges.get(itemIdx);
                if (checkEditBoxClicked(edgeLimitEditBoxes.get(edge), mouseX, mouseY, button)) return true;
                if (checkEditBoxClicked(edgePriorityEditBoxes.get(edge), mouseX, mouseY, button)) return true;
                if (splitMode == CoreModelTypes.SplitMode.WEIGHTED && checkEditBoxClicked(edgeWeightEditBoxes.get(edge), mouseX, mouseY, button)) return true;
                continue;
            }
            int targetIdx = itemIdx - outgoingEdges.size();
            if (ClientDialog.inside(mouseX, mouseY, x + 14, rowY, 85, 14)) {
                cycleExportTargetPage(targetIdx);
                return true;
            }
            CoreModelPorts.CrossPageTarget target = exportTargets.get(targetIdx);
            if (checkEditBoxClicked(targetPriorityEditBoxes.get(target), mouseX, mouseY, button)) return true;
            if (checkEditBoxClicked(targetLimitEditBoxes.get(target), mouseX, mouseY, button)) return true;
            if (ClientDialog.inside(mouseX, mouseY, x + DIALOG_WIDTH - 24, rowY, 14, 12)) {
                exportTargets.remove(targetIdx);
                initExportTargets(left());
                ClientDialog.clickSound(1.0F);
                return true;
            }
        }
        return false;
    }

    private boolean checkSplitModeClicked(int x, int y, double mouseX, double mouseY) {
        for (int i = 0; i < SPLIT_MODES.length; i++) {
            if (!ClientDialog.inside(mouseX, mouseY, x + 72 + i * 87, y + 102, 82, 14)) continue;
            splitMode = SPLIT_MODES[i];
            if (splitMode != CoreModelTypes.SplitMode.WEIGHTED) {
                edgeWeightEditBoxes.values().forEach(eb -> eb.setFocused(false));
            }
            ClientDialog.clickSound(1.0F);
            return true;
        }
        return false;
    }

    private boolean checkMatchFlowClicked(int x, int y, double mouseX, double mouseY) {
        // Note: this hit box does not line up exactly with where the ⚡ button is drawn.
        int matchY = y + 72 + selectedMode.ordinal() * 20;
        if (!ClientDialog.inside(mouseX, mouseY, x + DIALOG_WIDTH - 24, matchY, 16, 14)) return false;
        double rate = selectedMode == CoreModelTypes.Supply.FIXED_RATE ? calculateConnectedDownstreamDemand() : calculateConnectedUpstreamInflow();
        rateEditBox.setValue(formatRateForEditBox(rate * timeFactor(ClientGuiFormat.getActiveTimeUnit())));
        ClientDialog.clickSound(1.0F);
        return true;
    }

    /** What the consumers on output 0 still need after their other suppliers. */
    private double calculateConnectedDownstreamDemand() {
        CoreModelGraph graph = parent.getGraph();
        if (graph == null || targetNode == null) return 0.0;
        double totalDeficit = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.fromNodeId().equals(targetNode.getId()) || edge.outputIndex() != 0) continue;
            CoreModelNode consumer = graph.findNodeById(edge.toNodeId());
            if (consumer == null) continue;
            double demand = CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, edge.inputIndex());
            double otherSupply = 0.0;
            for (CoreModelGraph.ConnectionEdge other : graph.getConnections()) {
                if (other.toNodeId().equals(consumer.getId()) && other.inputIndex() == edge.inputIndex() && !other.fromNodeId().equals(targetNode.getId())) {
                    otherSupply += CoreSolverEdges.getEdgeAllocatedFlow(graph, other, null);
                }
            }
            totalDeficit += Math.max(0.0, demand - otherSupply);
        }
        return totalDeficit;
    }

    /** What the producers feeding input 0 have left after their other consumers. */
    private double calculateConnectedUpstreamInflow() {
        CoreModelGraph graph = parent.getGraph();
        if (graph == null || targetNode == null) return 0.0;
        double totalAvailable = 0.0;
        for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
            if (!edge.toNodeId().equals(targetNode.getId()) || edge.inputIndex() != 0) continue;
            CoreModelNode producer = graph.findNodeById(edge.fromNodeId());
            if (producer == null) continue;
            double prodRate = CoreSolverEdges.getEffectiveProducerOutputRate(graph, producer, edge.outputIndex());
            double otherDemand = 0.0;
            for (CoreModelGraph.ConnectionEdge other : graph.getConnections()) {
                if (!other.fromNodeId().equals(producer.getId()) || other.outputIndex() != edge.outputIndex() || other.toNodeId().equals(targetNode.getId())) continue;
                CoreModelNode consumer = graph.findNodeById(other.toNodeId());
                if (consumer != null) {
                    otherDemand += CoreSolverEdges.getConnectedConsumerDemand(graph, consumer, other.inputIndex());
                }
            }
            totalAvailable += Math.max(0.0, prodRate - otherDemand);
        }
        return totalAvailable;
    }

    /** Focuses the box when it was clicked and unfocuses it otherwise. */
    private static boolean checkEditBoxClicked(EditBox box, double mouseX, double mouseY, int button) {
        if (box == null) return false;
        boolean over = ClientDialog.inside(mouseX, mouseY, box.getX(), box.getY(), box.getWidth(), box.getHeight());
        box.setFocused(over);
        if (over) box.mouseClicked(mouseX, mouseY, button);
        return over;
    }

    private boolean checkRadioSelection(int x, int y, double mouseX, double mouseY) {
        CoreModelTypes.Supply[] modes = CoreModelTypes.Supply.values();
        for (int i = 0; i < modes.length; i++) {
            CoreModelTypes.Supply mode = modes[i];
            int optY = y + 68 + i * 17;
            // The selected rate mode's row ends where its edit box starts.
            int rightBound = isRateMode(mode) && selectedMode == mode ? rateEditBox.getX() - 4 : x + DIALOG_WIDTH - 10;
            if (mouseX < x + 10 || mouseX > rightBound || mouseY < optY || mouseY > optY + 14) continue;

            selectedMode = mode;
            rateEditBox.setFocused(isRateMode(mode));
            if (isRateMode(mode)) {
                double cur = mode == CoreModelTypes.Supply.FIXED_DRAIN ? targetNode.getExternalDrainRate() : targetNode.getExternalSupplyRate();
                if (cur > 0.0) {
                    rateEditBox.setValue(formatRateForEditBox(cur * timeFactor(ClientGuiFormat.getActiveTimeUnit())));
                }
            }
            ClientDialog.clickSound(1.0F);
            return true;
        }
        return false;
    }

    private void applyChanges() {
        if (targetNode == null) return;
        CoreModelGraph graph = parent.getGraph();

        targetNode.setSupplyMode(selectedMode);
        targetNode.setJunctionSplitMode(splitMode);
        if (nameEditBox != null) {
            String entered = nameEditBox.getValue().trim();
            String oldName = targetNode.getName();
            if (entered.isEmpty()) {
                targetNode.setHasCustomName(false);
                CoreModelRecipe.Stack bound = targetNode.getRerouteIngredient();
                targetNode.setName(bound != null ? bound.getDisplayName() : "Reroute");
            } else if (!entered.equals(oldName)) {
                targetNode.setName(entered);
                targetNode.setHasCustomName(true);
                parent.recordCommand(CoreHistoryCommands.ModifyProperty.customName(targetNode.getId(), oldName, entered));
            }
        }
        if (selectedMode == CoreModelTypes.Supply.FIXED_RATE) {
            targetNode.setExternalSupplyRate(parseRateInput(rateEditBox.getValue()));
        } else if (selectedMode == CoreModelTypes.Supply.FIXED_DRAIN) {
            targetNode.setExternalDrainRate(parseRateInput(rateEditBox.getValue()));
        } else if (selectedMode == CoreModelTypes.Supply.LINKED_JUNCTION) {
            targetNode.asJunction().setLinkedSource(linkedSourcePageId, linkedSourceNodeId);
            syncBoundIngredientFromLinkedSource();
        } else {
            targetNode.asJunction().setLinkedSource("", "");
            targetNode.asJunction().setAllocatedInputRate(0.0);
        }

        targetNode.setJunctionBuffer(isBuffer);
        targetNode.setJunctionBufferSize(Math.max(0.0, parseDoubleSafe(bufferSizeEditBox.getValue())));

        List<CoreModelPorts.CrossPageTarget> updatedTargets = new ArrayList<>();
        for (CoreModelPorts.CrossPageTarget target : exportTargets) {
            EditBox pBox = targetPriorityEditBoxes.get(target);
            EditBox lBox = targetLimitEditBoxes.get(target);
            int pri = pBox != null ? Math.max(0, Math.min(99, parseIntSafe(pBox.getValue()))) : target.priority();
            double cap = lBox != null ? Math.max(0.0, parseDoubleSafe(lBox.getValue())) : target.fixedLimit();
            updatedTargets.add(new CoreModelPorts.CrossPageTarget(target.targetPageId(), pri, cap));
        }
        targetNode.asJunction().setExportTargets(updatedTargets);

        if (graph != null) {
            if (isAnchor && isRateMode(selectedMode)) {
                graph.setBaseNode(targetNode);
            } else if (targetNode.isBaseNode()) {
                graph.setBaseNode(null);
            }

            for (Map.Entry<CoreModelGraph.ConnectionEdge, EditBox> entry : edgeLimitEditBoxes.entrySet()) {
                CoreModelGraph.ConnectionEdge edge = entry.getKey();
                double limit = Math.max(0.0, parseDoubleSafe(entry.getValue().getValue()));
                EditBox priBox = edgePriorityEditBoxes.get(edge);
                int pri = priBox != null ? Math.max(0, Math.min(99, parseIntSafe(priBox.getValue()))) : edge.priority();
                EditBox weightBox = edgeWeightEditBoxes.get(edge);
                double weight = weightBox != null && !weightBox.getValue().isBlank() ? Math.max(0.0, parseDoubleSafe(weightBox.getValue())) : edge.weight();
                graph.setConnectionProperties(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex(), limit, pri, weight);
            }
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Graph.JunctionConfigured(graph, targetNode, selectedMode));
        }

        List<CoreStoragePages.Page> pages = CoreStorage.getInstance().getPages();
        if (!pages.isEmpty()) {
            CoreSolverWorkspace.coordinate(pages);
        }

        parent.markSummaryDirty();
        parent.rebuildWidgets();
        ClientDialog.clickSound(1.0F);
        close();
    }

    private double parseRateInput(String text) {
        if (text == null || text.isBlank()) return 0.0;
        String trimmed = text.trim();
        CoreModelRecipe.Stack boundStack = targetNode.getRerouteIngredient();
        CoreModelTypes.RateUnit defaultUnit = ClientGuiFormat.getActiveTimeUnit();

        java.util.OptionalDouble parsed = ClientGui.RateParser.parseRate(trimmed, boundStack != null && boundStack.isFluid(), defaultUnit);
        if (parsed.isPresent()) {
            return Math.max(0.0, parsed.getAsDouble());
        }
        try {
            double val = Double.parseDouble(trimmed);
            return val <= 0.0 ? 0.0 : Math.max(0.0, val / timeFactor(defaultUnit));
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private static String formatWeightForEditBox(double weight) {
        if (!Double.isFinite(weight) || weight < 0.0) return "1";
        if (weight == Math.floor(weight)) return String.valueOf((long) weight);
        return String.format(Locale.ROOT, "%.2f", weight).replaceAll("\\.?0+$", "");
    }

    private static String formatRateForEditBox(double rate) {
        if (rate <= 0.0) return "0.0";
        String pattern = rate >= 100.0 ? "%.2f" : (rate >= 1.0 ? "%.3f" : "%.4f");
        return String.format(Locale.ROOT, pattern, rate).replaceAll("\\.?0+$", "");
    }

    private static double parseDoubleSafe(String s) {
        if (s == null || s.isBlank()) return 0.0;
        try {
            double val = Double.parseDouble(s.trim());
            return Double.isFinite(val) ? val : 0.0;
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private static int parseIntSafe(String s) {
        if (s == null || s.isBlank()) return 0;
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /**
     * Sends a key or character to the first focused box of each allocation group in turn,
     * until one of them takes it.
     */
    private boolean forwardToAllocationBoxes(Predicate<EditBox> action) {
        List<Collection<EditBox>> groups = List.<Collection<EditBox>>of(edgeLimitEditBoxes.values(), edgePriorityEditBoxes.values(),
                targetPriorityEditBoxes.values(), targetLimitEditBoxes.values(),
                splitMode == CoreModelTypes.SplitMode.WEIGHTED ? edgeWeightEditBoxes.values() : List.<EditBox>of());
        for (Collection<EditBox> group : groups) {
            for (EditBox eb : group) {
                if (!eb.isFocused()) continue;
                if (action.test(eb)) return true;
                break;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            applyChanges();
            return true;
        }
        if (nameEditBox != null && nameEditBox.isFocused()) {
            return nameEditBox.keyPressed(keyCode, scanCode, modifiers);
        }
        if (activeTab == 0) {
            if (rateEditBox.isFocused()) return rateEditBox.keyPressed(keyCode, scanCode, modifiers);
        } else if (bufferSizeEditBox.isFocused()) {
            return bufferSizeEditBox.keyPressed(keyCode, scanCode, modifiers);
        } else {
            forwardToAllocationBoxes(eb -> eb.keyPressed(keyCode, scanCode, modifiers));
        }
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (nameEditBox != null && nameEditBox.isFocused()) {
            return nameEditBox.charTyped(codePoint, modifiers);
        }
        if (activeTab == 0) {
            return rateEditBox.isFocused() && rateEditBox.charTyped(codePoint, modifiers);
        }
        if (bufferSizeEditBox.isFocused()) {
            return bufferSizeEditBox.charTyped(codePoint, modifiers);
        }
        return forwardToAllocationBoxes(eb -> eb.charTyped(codePoint, modifiers));
    }
}
