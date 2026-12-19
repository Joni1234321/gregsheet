package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/**
 * Interactive Cross-Page Global Balance Dashboard Modal Dialog.
 * Provides multi-page process net balance aggregation, total generation vs consumption power balance,
 * and per-item drill-down source/sink contribution analysis.
 */
public class ClientDialogTotals implements ClientDialog.Modal {
    private static final int DIALOG_WIDTH = 580;
    private static final int DIALOG_HEIGHT = 320;
    private static final int SIDEBAR_WIDTH = 155;
    private static final int PAGE_ROW_H = 18;
    private static final int ITEM_ROW_H = 20;

    private final ClientGuiScreen parent;
    private boolean visible = false;

    private final Set<String> selectedPageIds = new LinkedHashSet<>();
    private CoreSolverSummary.GlobalSummary cachedSummary = null;
    private boolean dirty = true;

    private int filterTab = 0; // 0: All, 1: Deficits, 2: Surplus, 3: Balanced
    private final EditBox searchBox;
    private String searchQuery = "";

    private double pageScrollY = 0;
    private double maxPageScrollY = 0;
    private double itemScrollY = 0;
    private double maxItemScrollY = 0;

    private final ClientGuiWidgets.ContributionPopup contributionPopup = new ClientGuiWidgets.ContributionPopup();

    // Tooltip tracking
    private CoreModelRecipe.Stack hoveredStack = null;
    private double hoveredRate = 0.0;
    private boolean hoveredPower = false;
    private boolean hoveredMachines = false;

    // Layout, recomputed by layout() before drawing or hit-testing.
    private int dialogX, dialogY, dialogW, dialogH, sidebarX, sidebarY, sidebarH, mainX, mainW, btnY, btnW, allBtnX, noneBtnX, pageListY, pageListH;

    public ClientDialogTotals(ClientGuiScreen parent) {
        this.parent = parent;
        searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 85, 14, Component.translatable("gui.gtcalcboard.search"));
        searchBox.setMaxLength(256);
        searchBox.setResponder(text -> {
            searchQuery = text.trim().toLowerCase();
            itemScrollY = 0;
        });
    }

    public boolean isVisible() {
        return visible;
    }

    private List<CoreStoragePages.Page> getDisplayPages() {
        return CoreStorage.getInstance().getPages().stream().filter(p -> !p.isModuleSubPage()).toList();
    }

    public void open() {
        visible = true;
        pageScrollY = 0;
        itemScrollY = 0;
        contributionPopup.close();
        if (selectedPageIds.isEmpty()) {
            getDisplayPages().forEach(p -> selectedPageIds.add(p.getId()));
        }
        dirty = true;
        searchBox.setValue("");
        searchQuery = "";
        ClientTutorial.getInstance().onGlobalBalanceOpened();
    }

    public void close() {
        visible = false;
        contributionPopup.close();
        searchBox.setFocused(false);
    }

    public void markDirty() {
        dirty = true;
    }

    private void layout(int screenWidth, int screenHeight) {
        dialogW = Math.min(DIALOG_WIDTH, screenWidth - 16);
        dialogH = Math.min(DIALOG_HEIGHT, screenHeight - 16);
        dialogX = (screenWidth - dialogW) / 2;
        dialogY = (screenHeight - dialogH) / 2;
        sidebarX = dialogX + 6;
        sidebarY = dialogY + 26 + 26 + 4;
        sidebarH = dialogH - (sidebarY - dialogY) - 6;
        mainX = dialogX + SIDEBAR_WIDTH + 12;
        mainW = dialogW - SIDEBAR_WIDTH - 18;
        btnY = sidebarY + sidebarH - 15 - 3;
        btnW = (SIDEBAR_WIDTH - 9) / 2;
        allBtnX = sidebarX + 3;
        noneBtnX = allBtnX + btnW + 3;
        pageListY = sidebarY + 18;
        pageListH = btnY - pageListY - 2;
    }

    private static String tr(String key) {
        return Component.translatable("gui.gtcalcboard." + key).getString();
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        GuiGraphics graphics = context.graphics();
        int screenWidth = context.screenWidth(), screenHeight = context.screenHeight();
        int mouseX = context.mouseX(), mouseY = context.mouseY();
        if (dirty || cachedSummary == null) {
            cachedSummary = CoreSolverSummary.Global.compute(getDisplayPages().stream().filter(p -> selectedPageIds.contains(p.getId())).toList());
            dirty = false;
        }

        Font font = Minecraft.getInstance().font;
        layout(screenWidth, screenHeight);
        hoveredStack = null;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 600.0f);
        graphics.fill(0, 0, screenWidth, screenHeight, 0x88000000);
        graphics.fill(dialogX, dialogY, dialogX + dialogW, dialogY + dialogH, 0xF2121722);
        graphics.renderOutline(dialogX, dialogY, dialogW, dialogH, 0xFF3D4B66);
        graphics.fill(dialogX, dialogY, dialogX + dialogW, dialogY + 24, 0xFF1C2433);
        graphics.drawString(font, "§6∑ " + tr("global_balance.modal_title"), dialogX + 10, dialogY + 8, 0xFFFFFFFF, false);

        int closeX = dialogX + dialogW - 20;
        int closeY = dialogY + 4;
        boolean closeHover = ClientDialog.inside(mouseX, mouseY, closeX, closeY, 16, 16);
        graphics.fill(closeX, closeY, closeX + 16, closeY + 16, closeHover ? 0xFF992222 : 0xFF2A3345);
        graphics.renderOutline(closeX, closeY, 16, 16, closeHover ? 0xFFFF4444 : 0xFF4A5A78);
        graphics.drawCenteredString(font, "✕", closeX + 8, closeY + 4, closeHover ? 0xFFFFFFFF : 0xFFAAAAAA);

        int bannerY = dialogY + 26;
        graphics.fill(dialogX + 6, bannerY, dialogX + dialogW - 6, bannerY + 26, 0xDD18202E);
        graphics.renderOutline(dialogX + 6, bannerY, dialogW - 12, 26, 0xFF2A364D);

        // Net power
        int pX = dialogX + 12;
        int pY = bannerY + 5;
        double netGen = cachedSummary.totalGeneratedEUt();
        double netDrain = cachedSummary.totalConsumedEUt();
        double netEUt = netGen - netDrain;
        String powerText;
        int powerColor;
        if (Math.abs(netEUt) < 0.001) {
            powerText = "§e⚡ " + tr("global_balance.power_balanced");
            powerColor = 0xFFFFAA00;
        } else if (netEUt > 0) {
            powerText = "§a⚡ +" + ClientGuiFormat.formatEUt(netEUt) + " (" + tr("global_balance.power_surplus") + " ●)";
            powerColor = 0xFF55FF55;
        } else {
            powerText = "§c⚡ -" + ClientGuiFormat.formatEUt(-netEUt) + " (" + tr("global_balance.power_deficit") + " ●)";
            powerColor = 0xFFFF5555;
        }
        graphics.drawString(font, powerText, pX, pY, powerColor, false);
        int powerW = font.width(powerText);
        hoveredPower = ClientDialog.inside(mouseX, mouseY, pX, pY, powerW, 12);
        graphics.drawString(font, String.format("§7(+%s / -%s)", ClientGuiFormat.formatCompactNumber(netGen), ClientGuiFormat.formatCompactNumber(netDrain)), pX + powerW + 6, pY + 1, 0xFF888888, false);

        // Machine and page counts
        int machines = cachedSummary.totalMachineCount();
        String machStr = "§6▦ " + (machines >= 100_000 ? ClientGuiFormat.formatCompactNumber(machines) : String.format(Locale.ROOT, "%,d", machines)) + tr("machine_unit");
        int machW = font.width(machStr);
        int machX = dialogX + dialogW - 18 - machW;
        graphics.drawString(font, machStr, machX, pY, 0xFFFFFFFF, false);
        hoveredMachines = ClientDialog.inside(mouseX, mouseY, machX, pY, machW, 12);
        String pageCountStr = "§7(" + cachedSummary.selectedPages().size() + "/" + CoreStorage.getInstance().getPages().size() + " " + tr("global_balance.pages_selected") + ")";
        graphics.drawString(font, pageCountStr, machX - font.width(pageCountStr) - 8, pY, 0xFFAAAAAA, false);

        renderSidebar(graphics, font, mouseX, mouseY);
        graphics.fill(dialogX + SIDEBAR_WIDTH + 8, sidebarY, dialogX + SIDEBAR_WIDTH + 9, sidebarY + sidebarH, 0xFF283448);
        renderMainContent(graphics, font, mainX, sidebarY, mainW, sidebarH, mouseX, mouseY);
        graphics.pose().popPose();

        if (contributionPopup.isVisible()) {
            contributionPopup.render(graphics, screenWidth, screenHeight, mouseX, mouseY);
        } else {
            renderTooltips(graphics, font, mouseX, mouseY, screenWidth, screenHeight);
        }
    }

    private void renderSidebar(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        int x = sidebarX, y = sidebarY, w = SIDEBAR_WIDTH, h = sidebarH;
        graphics.fill(x, y, x + w, y + h, 0x88141C29);
        graphics.renderOutline(x, y, w, h, 0xFF283448);
        graphics.fill(x, y, x + w, y + 16, 0xCC1C2536);
        graphics.drawString(font, "§6▪ " + tr("global_balance.included_pages"), x + 6, y + 4, 0xFFFFFFFF, false);

        boolean allHover = ClientDialog.inside(mouseX, mouseY, allBtnX, btnY, btnW, 15);
        boolean noneHover = ClientDialog.inside(mouseX, mouseY, noneBtnX, btnY, btnW, 15);
        graphics.fill(allBtnX, btnY, allBtnX + btnW, btnY + 15, allHover ? 0xFF2B4466 : 0xFF1C2C44);
        graphics.renderOutline(allBtnX, btnY, btnW, 15, allHover ? 0xFF55AAFF : 0xFF355580);
        graphics.drawCenteredString(font, tr("global_balance.select_all"), allBtnX + btnW / 2, btnY + 4, allHover ? 0xFFFFFFFF : 0xFFAAD4FF);
        graphics.fill(noneBtnX, btnY, noneBtnX + btnW, btnY + 15, noneHover ? 0xFF442B2B : 0xFF331C1C);
        graphics.renderOutline(noneBtnX, btnY, btnW, 15, noneHover ? 0xFFFF5555 : 0xFF663535);
        graphics.drawCenteredString(font, tr("global_balance.deselect_all"), noneBtnX + btnW / 2, btnY + 4, noneHover ? 0xFFFFFFFF : 0xFFFF8888);

        List<CoreStoragePages.Page> pages = getDisplayPages();
        maxPageScrollY = Math.max(0, pages.size() * PAGE_ROW_H - pageListH);
        pageScrollY = Math.max(0, Math.min(maxPageScrollY, pageScrollY));

        ClientGui.Scissor.enableScissor(graphics, x + 2, pageListY, x + w - 2, pageListY + pageListH);
        int curY = pageListY - (int) pageScrollY;
        for (int i = 0; i < pages.size(); i++, curY += PAGE_ROW_H) {
            CoreStoragePages.Page page = pages.get(i);
            boolean isChecked = selectedPageIds.contains(page.getId());
            boolean rowHover = mouseX >= x + 3 && mouseX <= x + w - 3 && mouseY >= curY && mouseY <= curY + PAGE_ROW_H - 1 && mouseY >= pageListY && mouseY <= pageListY + pageListH;
            int rowBg = isChecked ? (rowHover ? 0x99253A55 : 0x771E2D44) : (rowHover ? 0x66222833 : 0x44181E26);
            graphics.fill(x + 3, curY, x + w - 3, curY + PAGE_ROW_H - 1, rowBg);
            graphics.drawString(font, isChecked ? "§a[✔]" : "§7[  ]", x + 6, curY + 5, 0xFFFFFFFF, false);
            String pName = (i + 1) + ". " + page.getName();
            if (font.width(pName) > w - 42) pName = font.plainSubstrByWidth(pName, w - 46) + "..";
            graphics.drawString(font, (isChecked ? "§f" : "§8") + pName, x + 28, curY + 5, 0xFFFFFFFF, false);
        }
        ClientGui.Scissor.disableScissor(graphics);
    }

    private String[] tabLabels() {
        return new String[] {
            tr("addon_cat.all") + " (" + (cachedSummary.rawInputs().size() + cachedSummary.netOutputs().size() + cachedSummary.fullyBalanced().size()) + ")",
            "§c" + tr("global_balance.tab_deficits") + " (" + cachedSummary.rawInputs().size() + ")",
            "§a" + tr("global_balance.tab_surplus") + " (" + cachedSummary.netOutputs().size() + ")",
            "§b" + tr("global_balance.tab_balanced") + " (" + cachedSummary.fullyBalanced().size() + ")"
        };
    }

    private void renderMainContent(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
        graphics.fill(x, y, x + w, y + h, 0x88141C29);
        graphics.renderOutline(x, y, w, h, 0xFF283448);

        int tabY = y + 3;
        String[] tabs = tabLabels();
        int curTabX = x + 4;
        for (int i = 0; i < tabs.length; i++) {
            int tabW = font.width(tabs[i]) + 8;
            boolean active = filterTab == i;
            boolean tabHover = ClientDialog.inside(mouseX, mouseY, curTabX, tabY, tabW, 14);
            graphics.fill(curTabX, tabY, curTabX + tabW, tabY + 14, active ? 0xFF2B4466 : (tabHover ? 0xFF1C2C44 : 0xFF181F2C));
            graphics.renderOutline(curTabX, tabY, tabW, 14, active ? 0xFF00E5FF : (tabHover ? 0xFF4A5F80 : 0xFF2A364D));
            graphics.drawString(font, tabs[i], curTabX + 4, tabY + 3, active ? 0xFFFFFFFF : 0xFFAAAAAA, false);
            curTabX += tabW + 3;
        }

        searchBox.setX(x + w - 85 - 4);
        searchBox.setY(tabY);
        searchBox.render(graphics, mouseX, mouseY, 0);

        int listY = y + 22;
        int listH = h - 26;
        List<BalanceRowItem> rows = buildDisplayRows();
        int totalH = rows.size() * ITEM_ROW_H;
        maxItemScrollY = Math.max(0, totalH - listH);
        itemScrollY = Math.max(0, Math.min(maxItemScrollY, itemScrollY));

        ClientGui.Scissor.enableScissor(graphics, x + 2, listY, x + w - 2, listY + listH);
        int curY = listY - (int) itemScrollY;
        if (rows.isEmpty()) {
            graphics.drawString(font, "  §8" + tr("none"), x + 10, curY + 8, 0xFF888888, false);
        }
        for (BalanceRowItem item : rows) {
            if (curY >= listY - ITEM_ROW_H && curY <= listY + listH) {
                renderItemRow(graphics, font, x + 3, curY, w - 6, ITEM_ROW_H - 1, item, mouseX, mouseY, listY, listH);
            }
            curY += ITEM_ROW_H;
        }
        ClientGui.Scissor.disableScissor(graphics);

        if (maxItemScrollY > 0) {
            int sbX = x + w - 4;
            graphics.fill(sbX, listY, sbX + 2, listY + listH, 0x55000000);
            int thumbH = Math.max(14, (int) ((double) listH / totalH * listH));
            int thumbY = listY + (int) ((itemScrollY / maxItemScrollY) * (listH - thumbH));
            graphics.fill(sbX, thumbY, sbX + 2, thumbY + thumbH, 0xFFAAAAAA);
        }
    }

    /** statusType: 0 deficit, 1 surplus, 2 balanced. */
    private record BalanceRowItem(CoreModelRecipe.Stack stack, double netRate, double producedRate, double consumedRate, int statusType) {}

    private List<BalanceRowItem> buildDisplayRows() {
        List<BalanceRowItem> items = new ArrayList<>();
        addRows(items, cachedSummary.rawInputs(), 0);
        addRows(items, cachedSummary.netOutputs(), 1);
        addRows(items, cachedSummary.fullyBalanced(), 2);
        return items;
    }

    private void addRows(List<BalanceRowItem> items, Map<CoreModelRecipe.Stack, Double> map, int status) {
        if (filterTab != 0 && filterTab != status + 1) return;
        for (Map.Entry<CoreModelRecipe.Stack, Double> e : map.entrySet()) {
            CoreModelRecipe.Stack stack = e.getKey();
            if (!searchQuery.isEmpty() && (stack == null || !stack.getDisplayName().toLowerCase().contains(searchQuery))) continue;
            if (status == 2) {
                items.add(new BalanceRowItem(stack, 0.0, e.getValue(), e.getValue(), 2));
            } else {
                double prod = findRate(cachedSummary.totalProduction(), stack);
                double cons = findRate(cachedSummary.totalConsumption(), stack);
                items.add(new BalanceRowItem(stack, status == 0 ? -e.getValue() : e.getValue(), prod, cons, status));
            }
        }
    }

    private void renderItemRow(GuiGraphics graphics, Font font, int x, int y, int w, int h, BalanceRowItem item, int mouseX, int mouseY, int listY, int listH) {
        boolean rowHover = ClientDialog.inside(mouseX, mouseY, x, y, w, h) && mouseY >= listY && mouseY <= listY + listH;
        graphics.fill(x, y, x + w, y + h, rowHover ? 0x8825354D : 0x55192230);
        graphics.renderOutline(x, y, w, h, rowHover ? 0xFF00E5FF : 0x44283448);
        ClientRender.Ingredients.render(graphics, item.stack, x + 4, y + 1);

        String tagStr = switch (item.statusType) {
            case 0 -> "§c[" + tr("tooltip.deficit") + " ●]";
            case 1 -> "§a[" + tr("tooltip.surplus") + " ●]";
            default -> "§b[" + tr("global_balance.balanced_tag") + " ●]";
        };
        int tagX = x + w - 6 - font.width(tagStr);
        graphics.drawString(font, tagStr, tagX, y + 5, 0xFFFFFFFF, false);

        String rateFormatted = (item.netRate > 0.0001 ? "+" : "") + (item.stack.isStressUnit() ? ClientGuiFormat.formatRate(item.netRate, item.stack) : ClientRenderCard.formatRate(item.netRate, item.stack.isFluid()));
        int rateColor = item.statusType == 0 ? 0xFFFF5555 : (item.statusType == 1 ? 0xFF55FF55 : 0xFF55FFFF);
        int rateX = tagX - 6 - font.width(rateFormatted);
        graphics.drawString(font, rateFormatted, rateX, y + 5, rateColor, false);

        String flowDetails = String.format("§7(+%s -%s)", ClientGuiFormat.formatCompactNumber(item.producedRate), ClientGuiFormat.formatCompactNumber(item.consumedRate));
        int flowX = rateX - 6 - font.width(flowDetails);
        graphics.drawString(font, flowDetails, flowX, y + 5, 0xFF888888, false);

        int maxNameW = Math.max(20, (flowX - 6) - (x + 24));
        String name = item.stack.getDisplayName();
        if (font.width(name) > maxNameW) name = font.plainSubstrByWidth(name, maxNameW - 6) + "..";
        graphics.drawString(font, "§f" + name, x + 24, y + 5, 0xFFFFFFFF, false);

        if (rowHover) {
            hoveredStack = item.stack;
            hoveredRate = item.netRate;
        }
    }

    private void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY, int screenWidth, int screenHeight) {
        List<Component> tooltip = new ArrayList<>();
        if (hoveredPower) {
            tooltip.add(Component.literal("§6⚡ " + tr("global_balance.modal_title")));
            double netEUt = cachedSummary.totalGeneratedEUt() - cachedSummary.totalConsumedEUt();
            var tier = cachedSummary.highestVoltageTier();
            if (tier == null) tier = CoreModelTypes.Voltage.LV;
            double amps = Math.abs(netEUt) / (double) tier.getVoltage();
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§a+Gen: §f%,.2f EU/t", cachedSummary.totalGeneratedEUt())));
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§c-Drain: §f%,.2f EU/t", cachedSummary.totalConsumedEUt())));
            tooltip.add(Component.literal(String.format(Locale.ROOT, "§e= Net: §f%,.2f EU/t (%,.2fA %s)", netEUt, amps, tier.getName())));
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
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY, screenWidth, screenHeight);
    }

    private void appendRecirculationBreakdown(List<Component> tooltip, CoreModelRecipe.Stack stack) {
        double internal = 0, total = 0;
        for (CoreStoragePages.Page page : getDisplayPages()) {
            CoreModelGraph graph = page.getGraph();
            if (!selectedPageIds.contains(page.getId()) || graph == null) continue;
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
        if (contributionPopup.isVisible()) {
            return contributionPopup.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight);
        }
        layout(screenWidth, screenHeight);
        boolean left = button == 0;

        if (left && ClientDialog.inside(mouseX, mouseY, dialogX + dialogW - 20, dialogY + 4, 16, 16)) {
            close();
            return true;
        }
        if (left && ClientDialog.inside(mouseX, mouseY, allBtnX, btnY, btnW, 15)) {
            getDisplayPages().forEach(p -> selectedPageIds.add(p.getId()));
            return pagesChanged();
        }
        if (left && ClientDialog.inside(mouseX, mouseY, noneBtnX, btnY, btnW, 15)) {
            selectedPageIds.clear();
            return pagesChanged();
        }
        if (left && ClientDialog.inside(mouseX, mouseY, sidebarX, pageListY, SIDEBAR_WIDTH, pageListH)) {
            List<CoreStoragePages.Page> pages = getDisplayPages();
            int clickedIdx = (int) ((mouseY - pageListY + pageScrollY) / PAGE_ROW_H);
            if (clickedIdx >= 0 && clickedIdx < pages.size()) {
                String id = pages.get(clickedIdx).getId();
                if (!selectedPageIds.remove(id)) selectedPageIds.add(id);
                return pagesChanged();
            }
        }

        Font font = Minecraft.getInstance().font;
        int tabY = sidebarY + 3;
        int curTabX = mainX + 4;
        String[] tabs = tabLabels();
        for (int i = 0; i < tabs.length; i++) {
            int curW = font.width(tabs[i]) + 8;
            if (left && ClientDialog.inside(mouseX, mouseY, curTabX, tabY, curW, 14)) {
                filterTab = i;
                itemScrollY = 0;
                ClientDialog.clickSound(1.0F);
                return true;
            }
            curTabX += curW + 3;
        }

        if (searchBox.mouseClicked(mouseX, mouseY, button)) return true;

        int itemListY = sidebarY + 22;
        if (left && ClientDialog.inside(mouseX, mouseY, mainX, itemListY, mainW, sidebarH - 26)) {
            List<BalanceRowItem> rows = buildDisplayRows();
            int clickedIdx = (int) ((mouseY - itemListY + itemScrollY) / ITEM_ROW_H);
            if (clickedIdx >= 0 && clickedIdx < rows.size()) {
                BalanceRowItem item = rows.get(clickedIdx);
                contributionPopup.open(item.stack, cachedSummary.getContributionsFor(item.stack), item.netRate);
                ClientDialog.clickSound(1.0F);
            }
        }
        return true;
    }

    private boolean pagesChanged() {
        dirty = true;
        ClientDialog.clickSound(1.0F);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (contributionPopup.isVisible()) {
            return contributionPopup.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height);
        }
        layout(parent.width, parent.height);
        if (maxPageScrollY > 0 && ClientDialog.inside(mouseX, mouseY, sidebarX, sidebarY, SIDEBAR_WIDTH, sidebarH)) {
            pageScrollY = Math.max(0, Math.min(maxPageScrollY, pageScrollY - delta * PAGE_ROW_H));
            return true;
        }
        if (maxItemScrollY > 0 && ClientDialog.inside(mouseX, mouseY, mainX, sidebarY, mainW, sidebarH)) {
            itemScrollY = Math.max(0, Math.min(maxItemScrollY, itemScrollY - delta * ITEM_ROW_H));
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (contributionPopup.isVisible()) return contributionPopup.keyPressed(keyCode, scanCode, modifiers);
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
        else if (searchBox.isFocused()) searchBox.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (contributionPopup.isVisible()) return true;
        return searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers);
    }

    private static double findRate(Map<CoreModelRecipe.Stack, Double> map, CoreModelRecipe.Stack stack) {
        if (stack == null || map == null) return 0.0;
        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : map.entrySet()) {
            if (entry.getKey().equals(stack) || entry.getKey().matchesOrAlternative(stack) || stack.matchesOrAlternative(entry.getKey())) {
                return entry.getValue();
            }
        }
        return 0.0;
    }
}
