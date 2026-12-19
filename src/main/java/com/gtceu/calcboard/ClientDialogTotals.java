package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/**
 * All-Page Totals: net balance over the chosen pages, total power made and used,
 * and per-item drill-down into which pages make and use it.
 */
public class ClientDialogTotals extends ClientDialog.Popup {
    private static final int SIDEBAR_WIDTH = 155;
    private static final int PAGE_ROW_H = 18;
    private static final int ITEM_ROW_H = 20;

    private final Set<String> selectedPageIds = new LinkedHashSet<>();
    private CoreSolverSummary.GlobalSummary cachedSummary;
    private boolean dirty = true;

    private int filterTab = 0; // 0: All, 1: Deficits, 2: Surplus, 3: Balanced
    private final EditBox searchBox;
    /** First shown row of the page list and of the item list. */
    private int pageScroll, itemScroll;

    private final ClientGuiWidgets.ContributionPopup contributionPopup = new ClientGuiWidgets.ContributionPopup();

    private CoreModelRecipe.Stack hoveredStack;
    private double hoveredRate;
    private boolean hoveredPower, hoveredMachines;

    /** statusType: 0 deficit, 1 surplus, 2 balanced. */
    private record BalanceRowItem(CoreModelRecipe.Stack stack, double netRate, double producedRate, double consumedRate, int statusType) {}

    public ClientDialogTotals(ClientGuiScreen parent) {
        super(parent, 580, 320);
        searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 85, 14, Component.translatable("gui.gtcalcboard.search"));
        searchBox.setMaxLength(256);
        searchBox.setResponder(text -> itemScroll = 0);
    }

    private List<CoreStoragePages.Page> getDisplayPages() {
        return CoreStorage.getInstance().pageManager.getPages().stream().filter(p -> !p.isModuleSubPage()).toList();
    }

    public void open() {
        visible = true;
        pageScroll = 0;
        itemScroll = 0;
        contributionPopup.close();
        if (selectedPageIds.isEmpty()) selectAll(true);
        dirty = true;
        searchBox.setValue("");
        ClientTutorial.INSTANCE.onGlobalBalanceOpened();
    }

    @Override
    public void close() {
        super.close();
        contributionPopup.close();
        searchBox.setFocused(false);
    }

    public void markDirty() {
        dirty = true;
    }

    private void selectAll(boolean all) {
        if (all) getDisplayPages().forEach(p -> selectedPageIds.add(p.id));
        else selectedPageIds.clear();
        dirty = true;
    }

    private static String tr(String key) {
        return ClientDialog.text("gui.gtcalcboard." + key);
    }

    @Override
    public void renderModal(ClientDialog.ModalContext ctx) {
        w = Math.min(580, parent.width - 16);
        h = Math.min(320, parent.height - 16);
        if (dirty) {
            cachedSummary = CoreSolverSummary.Global.compute(getDisplayPages().stream().filter(p -> selectedPageIds.contains(p.id)).toList());
            dirty = false;
        }
        hoveredStack = null;
        super.renderModal(ctx);
        if (contributionPopup.visible) {
            contributionPopup.render(ctx.graphics(), ctx.screenWidth(), ctx.screenHeight(), ctx.mouseX(), ctx.mouseY());
        } else {
            renderTooltips(ctx);
        }
    }

    @Override
    protected void draw(Kit k, int x, int y) {
        k.frame(x, y, w, h, "∑ " + tr("global_balance.modal_title"));
        k.closeBox(x + w - 18, y + 3, this::close);
        k.box(x + 6, y + 26, w - 12, 26, Theme.CARD, Theme.LINE);

        int pX = x + 12, pY = y + 31;
        double gen = cachedSummary.totalGeneratedEUt(), drain = cachedSummary.totalConsumedEUt(), net = gen - drain;
        String powerText;
        int powerColor;
        if (Math.abs(net) < 0.001) {
            powerText = "⚡ " + tr("global_balance.power_balanced");
            powerColor = Theme.SELECTED;
        } else if (net > 0) {
            powerText = "⚡ +" + CoreUtil.Numbers.formatEUt(net) + " (" + tr("global_balance.power_surplus") + " ●)";
            powerColor = Theme.POWER;
        } else {
            powerText = "⚡ -" + CoreUtil.Numbers.formatEUt(-net) + " (" + tr("global_balance.power_deficit") + " ●)";
            powerColor = Theme.PROBLEM;
        }
        k.text(powerText, pX, pY, powerColor);
        int powerW = k.font.width(powerText);
        hoveredPower = k.hover(pX, pY, powerW, 12);
        k.text("(+" + CoreUtil.Numbers.formatCompactNumber(gen) + " / -" + CoreUtil.Numbers.formatCompactNumber(drain) + ")", pX + powerW + 6, pY + 1, Theme.MUTED);

        int machines = cachedSummary.totalMachineCount();
        String machStr = "▦ " + (machines >= 100_000 ? CoreUtil.Numbers.formatCompactNumber(machines) : String.format(Locale.ROOT, "%,d", machines)) + tr("machine_unit");
        int machW = k.font.width(machStr);
        int machX = x + w - 18 - machW;
        k.text(machStr, machX, pY, Theme.SELECTED);
        hoveredMachines = k.hover(machX, pY, machW, 12);
        k.textRight("(" + cachedSummary.selectedPages().size() + "/" + CoreStorage.getInstance().pageManager.getPages().size() + " "
                + tr("global_balance.pages_selected") + ")", machX - 8, pY, Theme.MUTED);

        drawSidebar(k, x + 6, y + 56, h - 62);
        drawMain(k, x + SIDEBAR_WIDTH + 12, y + 56, w - SIDEBAR_WIDTH - 18, h - 62);
    }

    private void drawSidebar(Kit k, int x, int y, int h) {
        k.box(x, y, SIDEBAR_WIDTH, h, Theme.SLOT, Theme.SLOT_LINE);
        k.box(x, y, SIDEBAR_WIDTH, 16, Theme.BAR, Theme.SLOT_LINE);
        k.text(tr("global_balance.included_pages"), x + 6, y + 4, Theme.SELECTED);

        int btnY = y + h - 18, btnW = (SIDEBAR_WIDTH - 9) / 2;
        k.button(tr("global_balance.select_all"), x + 3, btnY, btnW, 15, () -> selectAll(true));
        k.button(tr("global_balance.deselect_all"), x + 6 + btnW, btnY, btnW, 15, () -> selectAll(false));

        List<CoreStoragePages.Page> pages = getDisplayPages();
        int listY = y + 18, rows = (btnY - 2 - listY) / PAGE_ROW_H;
        pageScroll = Math.max(0, Math.min(pages.size() - rows, pageScroll));
        for (int i = pageScroll; i < pages.size() && i < pageScroll + rows; i++) {
            CoreStoragePages.Page page = pages.get(i);
            String name = (i + 1) + ". " + page.name;
            if (k.font.width(name) > SIDEBAR_WIDTH - 30) name = k.font.plainSubstrByWidth(name, SIDEBAR_WIDTH - 34) + "..";
            k.checkbox(name, x + 3, listY + (i - pageScroll) * PAGE_ROW_H, SIDEBAR_WIDTH - 6, PAGE_ROW_H - 1, selectedPageIds.contains(page.id), () -> {
                if (!selectedPageIds.remove(page.id)) selectedPageIds.add(page.id);
                dirty = true;
            });
        }
    }

    private String[] tabLabels() {
        return new String[] {
            tr("addon_cat.all") + " (" + (cachedSummary.rawInputs().size() + cachedSummary.netOutputs().size() + cachedSummary.fullyBalanced().size()) + ")",
            tr("global_balance.tab_deficits") + " (" + cachedSummary.rawInputs().size() + ")",
            tr("global_balance.tab_surplus") + " (" + cachedSummary.netOutputs().size() + ")",
            tr("global_balance.tab_balanced") + " (" + cachedSummary.fullyBalanced().size() + ")"
        };
    }

    private void drawMain(Kit k, int x, int y, int w, int h) {
        k.box(x, y, w, h, Theme.SLOT, Theme.SLOT_LINE);
        String[] tabs = tabLabels();
        int tabX = x + 4;
        for (int i = 0; i < tabs.length; i++) {
            int tabW = k.font.width(tabs[i]) + 8, tab = i;
            k.tab(tabs[i], tabX, y + 3, tabW, 14, filterTab == i, () -> {
                filterTab = tab;
                itemScroll = 0;
            });
            tabX += tabW + 3;
        }
        searchBox.setX(x + w - 89);
        searchBox.setY(y + 3);
        searchBox.render(k.g, k.mouseX, k.mouseY, 0);

        int listY = y + 22, listH = h - 26, fit = listH / ITEM_ROW_H;
        List<BalanceRowItem> rows = buildDisplayRows();
        itemScroll = Math.max(0, Math.min(rows.size() - fit, itemScroll));
        if (rows.isEmpty()) k.text(tr("none"), x + 10, listY + 8, Theme.FAINT);
        for (int i = itemScroll; i < rows.size() && i < itemScroll + fit; i++) {
            drawItemRow(k, x + 3, listY + (i - itemScroll) * ITEM_ROW_H, w - 6, rows.get(i));
        }
        if (rows.size() > fit) {
            int thumbH = Math.max(14, listH * fit / rows.size());
            int thumbY = listY + (listH - thumbH) * itemScroll / (rows.size() - fit);
            k.g.fill(x + w - 4, thumbY, x + w - 2, thumbY + thumbH, Theme.MUTED);
        }
    }

    private List<BalanceRowItem> buildDisplayRows() {
        List<BalanceRowItem> items = new ArrayList<>();
        addRows(items, cachedSummary.rawInputs(), 0);
        addRows(items, cachedSummary.netOutputs(), 1);
        addRows(items, cachedSummary.fullyBalanced(), 2);
        return items;
    }

    private void addRows(List<BalanceRowItem> items, Map<CoreModelRecipe.Stack, Double> map, int status) {
        if (filterTab != 0 && filterTab != status + 1) return;
        String query = searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        for (Map.Entry<CoreModelRecipe.Stack, Double> e : map.entrySet()) {
            CoreModelRecipe.Stack stack = e.getKey();
            if (!query.isEmpty() && !stack.getDisplayName().toLowerCase(Locale.ROOT).contains(query)) continue;
            if (status == 2) {
                items.add(new BalanceRowItem(stack, 0.0, e.getValue(), e.getValue(), 2));
            } else {
                double prod = findRate(cachedSummary.totalProduction(), stack);
                double cons = findRate(cachedSummary.totalConsumption(), stack);
                items.add(new BalanceRowItem(stack, status == 0 ? -e.getValue() : e.getValue(), prod, cons, status));
            }
        }
    }

    private void drawItemRow(Kit k, int x, int y, int w, BalanceRowItem item) {
        CoreModelRecipe.Stack stack = item.stack;
        if (k.row(x, y, w, ITEM_ROW_H - 1, false, () -> contributionPopup.open(stack, cachedSummary.getContributionsFor(stack), item.netRate))) {
            hoveredStack = stack;
            hoveredRate = item.netRate;
        }
        ClientRender.Ingredients.render(k.g, stack, x + 4, y + 1);

        int color = item.statusType == 0 ? Theme.PROBLEM : item.statusType == 1 ? Theme.POWER : Theme.INPUT;
        String tag = "[" + tr(item.statusType == 0 ? "tooltip.deficit" : item.statusType == 1 ? "tooltip.surplus" : "global_balance.balanced_tag") + " ●]";
        int tagX = x + w - 6 - k.font.width(tag);
        k.text(tag, tagX, y + 5, color);

        String rate = (item.netRate > 0.0001 ? "+" : "") + (stack.isStressUnit() ? ClientGuiFormat.formatRate(item.netRate, stack) : ClientGuiFormat.formatRate(item.netRate, stack.isFluid()));
        int rateX = tagX - 6 - k.font.width(rate);
        k.text(rate, rateX, y + 5, color);

        String flow = "(+" + CoreUtil.Numbers.formatCompactNumber(item.producedRate) + " -" + CoreUtil.Numbers.formatCompactNumber(item.consumedRate) + ")";
        int flowX = rateX - 6 - k.font.width(flow);
        k.text(flow, flowX, y + 5, Theme.MUTED);

        int maxNameW = Math.max(20, flowX - 6 - (x + 24));
        String name = stack.getDisplayName();
        if (k.font.width(name) > maxNameW) name = k.font.plainSubstrByWidth(name, maxNameW - 6) + "..";
        k.text(name, x + 24, y + 5, Theme.TEXT);
    }

    private void renderTooltips(ClientDialog.ModalContext ctx) {
        List<Component> tooltip = new ArrayList<>();
        if (hoveredPower) {
            tooltip.add(Component.literal("§6⚡ " + tr("global_balance.modal_title")));
            double netEUt = cachedSummary.totalGeneratedEUt() - cachedSummary.totalConsumedEUt();
            var tier = cachedSummary.highestVoltageTier();
            if (tier == null) tier = CoreModelTypes.Voltage.LV;
            double amps = Math.abs(netEUt) / (double) tier.voltage;
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§a+Gen: §f%,.2f EU/t", cachedSummary.totalGeneratedEUt())));
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§c-Drain: §f%,.2f EU/t", cachedSummary.totalConsumedEUt())));
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§e= Net: §f%,.2f EU/t (%,.2fA %s)", netEUt, amps, tier.name)));
        } else if (hoveredMachines && !cachedSummary.machineBreakdown().isEmpty()) {
            tooltip.add(Component.literal("§6▦ " + tr("total_machines_breakdown")));
            cachedSummary.machineBreakdown().forEach((name, count) -> tooltip.add(Component.literal("§7• " + name + ": §f" + count + tr("machine_unit"))));
        } else if (hoveredStack != null) {
            tooltip.add(Component.literal(hoveredStack.getDisplayName()));
            tooltip.add(Component.literal("§7" + tr("global_balance.net_rate") + ": §f" + (hoveredRate > 0 ? "+" : "") + ClientGuiFormat.formatExactRate(hoveredRate, hoveredStack)));
            appendRecirculationBreakdown(tooltip, hoveredStack);
            tooltip.add(Component.literal("§8" + tr("global_balance.click_drilldown_hint")));
        } else {
            return;
        }
        ClientRenderTooltips.Board.renderComponentTooltip(ctx.graphics(), Minecraft.getInstance().font, tooltip, ctx.mouseX(), ctx.mouseY(), ctx.screenWidth(), ctx.screenHeight());
    }

    private void appendRecirculationBreakdown(List<Component> tooltip, CoreModelRecipe.Stack stack) {
        double internal = 0, total = 0;
        for (CoreStoragePages.Page page : getDisplayPages()) {
            CoreModelGraph graph = page.graph;
            if (!selectedPageIds.contains(page.id) || graph == null) continue;
            for (var meta : CoreSolverEfficiency.precomputeDampedLoopMetas(graph, null)) {
                if (!meta.resource().matches(stack)) continue;
                double sExt = meta.computeExternalSupply(graph, null, null);
                double sSteady = meta.computeSteadyStateSupply(graph, null, null);
                internal += Math.max(0.0, sSteady - sExt);
                total += sSteady;
            }
        }
        if (internal > 0.0001) {
            tooltip.add(Component.literal("§7" + tr("tooltip.internal_recirculation") + ": §b" + ClientGuiFormat.formatExactRate(internal, stack)));
            tooltip.add(Component.literal("§7" + tr("tooltip.total_recirculation_throughput") + ": §a" + ClientGuiFormat.formatExactRate(total, stack)));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (contributionPopup.visible) return contributionPopup.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight);
        return searchBox.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (contributionPopup.visible) return contributionPopup.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height);
        int step = (int) Math.signum(delta), listY = y() + 56, listH = h - 62;
        if (ClientDialog.inside(mouseX, mouseY, x() + 6, listY, SIDEBAR_WIDTH, listH)) {
            pageScroll = Math.max(0, pageScroll - step);
        } else if (ClientDialog.inside(mouseX, mouseY, x() + SIDEBAR_WIDTH + 12, listY, w - SIDEBAR_WIDTH - 18, listH)) {
            itemScroll = Math.max(0, itemScroll - step);
        } else {
            return false;
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (contributionPopup.visible) return contributionPopup.keyPressed(keyCode, scanCode, modifiers);
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
        else if (searchBox.isFocused()) searchBox.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (contributionPopup.visible) return true;
        return searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers);
    }

    private static double findRate(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack stack) {
        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : map.entrySet()) {
            if (entry.getKey().equals(stack) || entry.getKey().matchesOrAlternative(stack) || stack.matchesOrAlternative(entry.getKey())) {
                return entry.getValue();
            }
        }
        return 0.0;
    }
}
