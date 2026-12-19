package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreCatalogParts.Summary.BOMItemEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/** Parts list (BOM): the blocks needed to build every multiblock on the chosen pages. */
public class ClientDialogParts implements ClientDialog.Modal {
    private static final int DIALOG_WIDTH = 520;
    private static final int DIALOG_HEIGHT = 290;
    private static final int SIDEBAR_WIDTH = 105;
    private static final int PAGE_ROW_H = 16;
    private static final int ITEM_ROW_H = 18;
    private static final String COPY_KEY = "gui.gtcalcboard.bom.copy_clipboard";
    private static final String AE2_KEY = "gui.gtcalcboard.bom.export_ae2";
    private static final String[] CATEGORY_KEYS = {
        "gui.gtcalcboard.bom.filter.all", "gui.gtcalcboard.bom.filter.casings", "gui.gtcalcboard.bom.filter.coils",
        "gui.gtcalcboard.bom.filter.hatches", "gui.gtcalcboard.bom.filter.controllers"
    };
    /** Category shown by each filter tab; null means all. */
    private static final CoreCatalogParts.Category[] CATEGORY_FILTERS = {
        null, CoreCatalogParts.Category.CASING, CoreCatalogParts.Category.COIL,
        CoreCatalogParts.Category.HATCH_BUS, CoreCatalogParts.Category.CONTROLLER
    };
    private static final String TABLE_RULE = "| :--- | :--- | :--- | :--- |\n";

    private final ClientGuiScreen parent;
    private boolean visible = false;

    private final Set<String> selectedPageIds = new LinkedHashSet<>();
    private final Set<ResourceLocation> preparedItemIds = new HashSet<>();

    private int filterCategoryIndex = 0;
    private boolean dualLowerTierEnergyHatches = false;
    private CoreCatalogParts.HatchTierMode hatchTierMode = CoreCatalogParts.HatchTierMode.MATCH_MACHINE;

    private String searchQuery = "";
    private final EditBox searchBox;

    private double pageScrollY = 0.0;
    private double itemScrollY = 0.0;
    private double maxPageScrollY = 0.0;
    private double maxItemScrollY = 0.0;

    private CoreCatalogParts.Summary cachedSummary;
    private boolean dirty = true;
    private BOMItemEntry hoveredEntry = null;
    private BOMPageEntry hoveredPageEntry = null;

    private record BOMPageEntry(String pageId, String displayName) {}

    /** Dialog rectangle and the fixed areas inside it. */
    private record Layout(int x, int y, int w, int h) {
        static Layout of(int screenW, int screenH) {
            int w = Math.min(DIALOG_WIDTH, screenW - 16);
            int h = Math.min(DIALOG_HEIGHT, screenH - 16);
            return new Layout((screenW - w) / 2, (screenH - h) / 2, w, h);
        }
        int bannerY() { return y + 25; }
        int sidebarX() { return x + 6; }
        int bodyY() { return y + 51; }
        int bodyH() { return h - 57; }
        int mainX() { return x + SIDEBAR_WIDTH + 14; }
        int mainW() { return w - SIDEBAR_WIDTH - 22; }
        int row1Y() { return bodyY() + 1; }
        int row2Y() { return bodyY() + 18; }
        int tableY() { return bodyY() + 50; }
        int tableH() { return bodyH() - 52; }
        int pageBtnY() { return bodyY() + bodyH() - 17; }
        int listY() { return bodyY() + 18; }
        int listH() { return pageBtnY() - listY() - 2; }
    }

    /** Banner buttons, right to left: Copy, Register in EMI/JEI, AE2 export. Width 0 means hidden. */
    private record Banner(int copyX, int copyW, int regX, int regW, boolean isEmi, int ae2X, int ae2W) {}

    public ClientDialogParts(ClientGuiScreen parent) {
        this.parent = parent;
        this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 120, 14, Component.literal(""));
        this.searchBox.setMaxLength(256);
        this.searchBox.setHint(Component.translatable("gui.gtcalcboard.search.placeholder"));
        this.searchBox.setResponder(text -> {
            this.searchQuery = text.toLowerCase(Locale.ROOT).trim();
            this.itemScrollY = 0.0;
        });
    }

    public boolean isVisible() {
        return visible;
    }

    public void open() {
        if (!CoreUtil.ModCompat.isBoMSupported()) return;
        visible = true;
        selectedPageIds.clear();
        CoreStoragePages.Page curPage = CoreStorage.getInstance().getActivePage();
        if (curPage != null) {
            selectedPageIds.add(curPage.getId());
        } else {
            for (CoreStoragePages.Page p : CoreStorage.getInstance().getPages()) selectedPageIds.add(p.getId());
        }
        searchBox.setValue("");
        searchBox.setFocused(false);
        searchQuery = "";
        filterCategoryIndex = 0;
        pageScrollY = 0.0;
        itemScrollY = 0.0;
        dirty = true;
        hoveredPageEntry = null;
        ClientTutorial.getInstance().onBOMOpened();
    }

    public void close() {
        visible = false;
        hoveredPageEntry = null;
        searchBox.setFocused(false);
    }

    public void markDirty() {
        dirty = true;
    }

    private List<BOMPageEntry> collectPageEntries() {
        List<BOMPageEntry> entries = new ArrayList<>();
        for (CoreStoragePages.Page page : CoreStorage.getInstance().getPages()) {
            String name = page.getName();
            entries.add(new BOMPageEntry(page.getId(), name != null && !name.isBlank() ? name : "Page"));
        }
        return entries;
    }

    private void updateSummaryIfNeeded() {
        if (!dirty && cachedSummary != null) return;
        List<CoreCatalogParts.Summary> pageSummaries = new ArrayList<>();
        for (CoreStoragePages.Page page : CoreStorage.getInstance().getPages()) {
            if (!selectedPageIds.contains(page.getId())) continue;
            CoreModelGraph graph = CoreStorage.getInstance().getPage(page.getId()).map(CoreStoragePages.Page::getGraph).orElse(null);
            if (graph != null && !graph.getNodes().isEmpty()) {
                pageSummaries.add(CoreCatalogParts.calculateBOM(graph, dualLowerTierEnergyHatches, hatchTierMode));
            }
        }
        cachedSummary = CoreCatalogParts.Summary.merge(pageSummaries);
        dirty = false;
    }

    private Banner banner(Font font, Layout l) {
        int copyW = font.width(tr(COPY_KEY)) + 14;
        int copyX = l.x() + l.w() - 10 - copyW;
        int right = copyX - 6;
        int regW = 0;
        boolean isEmi = false;
        var viewer = Viewer.getActiveAdapter();
        if (viewer.isBoMGoalRegistrationSupported()) {
            isEmi = "emi".equals(viewer.getViewerId());
            regW = font.width(tr(isEmi ? "gui.gtcalcboard.bom.register_emi" : "gui.gtcalcboard.bom.register_jei")) + 14;
            right -= regW + 6;
        }
        int ae2W = isAe2PatternTerminalActive() ? font.width(tr(AE2_KEY)) + 16 : 0;
        return new Banner(copyX, copyW, copyX - 6 - regW, regW, isEmi, right - ae2W, ae2W);
    }

    private String dualLabel() {
        return tr(dualLowerTierEnergyHatches ? "gui.gtcalcboard.bom.dual_hatch_2x" : "gui.gtcalcboard.bom.dual_hatch_1x");
    }

    private String hatchTierName() {
        return tr("gui.gtcalcboard.bom.hatch_tier." + hatchTierMode.name().toLowerCase(Locale.ROOT));
    }

    private int hatchButtonX(Layout l, int hatchW) {
        return l.mainX() + l.mainW() - hatchW - 2;
    }

    private List<BOMItemEntry> filteredItems() {
        List<BOMItemEntry> filtered = new ArrayList<>();
        CoreCatalogParts.Category category = CATEGORY_FILTERS[filterCategoryIndex];
        for (BOMItemEntry entry : cachedSummary.aggregatedItems()) {
            if (category != null && entry.category() != category) continue;
            if (!searchQuery.isEmpty()) {
                String name = entry.displayName().toLowerCase(Locale.ROOT);
                String id = entry.itemId() != null ? entry.itemId().toString().toLowerCase(Locale.ROOT) : "";
                if (!name.contains(searchQuery) && !id.contains(searchQuery)) continue;
            }
            filtered.add(entry);
        }
        return filtered;
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (!visible) return;
        updateSummaryIfNeeded();

        GuiGraphics g = context.graphics();
        int mouseX = context.mouseX(), mouseY = context.mouseY();
        Layout l = Layout.of(context.screenWidth(), context.screenHeight());
        int dx = l.x(), dy = l.y(), dw = l.w();
        Font font = Minecraft.getInstance().font;
        hoveredEntry = null;
        hoveredPageEntry = null;

        g.pose().pushPose();
        g.pose().translate(0, 0, 600);

        g.fill(0, 0, context.screenWidth(), context.screenHeight(), 0x88000000);
        g.fill(dx, dy, dx + dw, dy + l.h(), 0xF510141C);
        g.renderOutline(dx, dy, dw, l.h(), 0xFF35445E);

        // Title bar and close button
        g.fill(dx, dy, dx + dw, dy + 24, 0xDD182232);
        g.fill(dx, dy + 23, dx + dw, dy + 24, 0xFF2A364D);
        g.drawString(font, "§6» " + tr("gui.gtcalcboard.bom.title"), dx + 8, dy + 8, 0xFFFFFFFF, false);
        int closeX = dx + dw - 20, closeY = dy + 4;
        g.fill(closeX, closeY, closeX + 16, closeY + 16, in(mouseX, mouseY, closeX, closeY, 16, 16) ? 0xFF552222 : 0x00000000);
        g.drawCenteredString(font, "§c✕", closeX + 8, closeY + 4, 0xFFFFFFFF);

        // Statistics banner
        int bannerY = l.bannerY();
        g.fill(dx + 1, bannerY, dx + dw - 1, bannerY + 22, 0xAA141C28);
        g.fill(dx + 1, bannerY + 21, dx + dw - 1, bannerY + 22, 0xFF222E40);

        String multiCountStr = "§6▦ " + Component.translatable("gui.gtcalcboard.bom.total_multiblocks", cachedSummary.totalMultiblockCount()).getString();
        g.drawString(font, multiCountStr, dx + 10, bannerY + 7, 0xFFFFFFFF, false);
        int totalUnique = cachedSummary.totalUniqueItemTypes();
        int preparedCount = (int) cachedSummary.aggregatedItems().stream().filter(i -> preparedItemIds.contains(i.itemId())).count();
        String uniqueBlocksStr = "§b▦ " + (preparedCount > 0
                ? Component.translatable("gui.gtcalcboard.bom.unique_blocks_remaining", totalUnique - preparedCount, totalUnique, preparedCount).getString()
                : Component.translatable("gui.gtcalcboard.bom.total_unique_blocks", totalUnique).getString());
        g.drawString(font, uniqueBlocksStr, dx + 10 + font.width(multiCountStr) + 14, bannerY + 7, 0xFFFFFFFF, false);

        Banner b = banner(font, l);
        int btnY = bannerY + 3;
        drawBannerButton(g, font, "§b» " + tr(COPY_KEY), b.copyX(), b.copyW(), btnY, mouseX, mouseY,
                0xFF2B4466, 0xFF1C2C44, 0xFF55AAFF, 0xFF355580);
        if (b.regW() > 0) {
            boolean emi = b.isEmi();
            String regTxt = (emi ? "§a⭐ " : "§e⭐ ") + tr(emi ? "gui.gtcalcboard.bom.register_emi" : "gui.gtcalcboard.bom.register_jei");
            drawBannerButton(g, font, regTxt, b.regX(), b.regW(), btnY, mouseX, mouseY,
                    emi ? 0xFF2B5533 : 0xFF4A3B18, emi ? 0xFF1C3A24 : 0xFF2D240E, emi ? 0xFF55FF77 : 0xFFFDE047, emi ? 0xFF358045 : 0xFF786221);
        }
        if (b.ae2W() > 0) {
            drawBannerButton(g, font, "§b⚡ " + tr(AE2_KEY), b.ae2X(), b.ae2W(), btnY, mouseX, mouseY,
                    0xFF1B3D54, 0xFF122838, 0xFF38BDF8, 0xFF1D5A7A);
        }

        renderSidebar(g, font, l, mouseX, mouseY);
        g.fill(dx + SIDEBAR_WIDTH + 8, l.bodyY(), dx + SIDEBAR_WIDTH + 9, l.bodyY() + l.bodyH(), 0xFF283448);
        renderMainContent(g, font, l, mouseX, mouseY);
        renderTooltips(g, font, l, b, mouseX, mouseY);

        g.pose().popPose();
    }

    private void drawBannerButton(GuiGraphics g, Font font, String text, int bx, int bw, int by, int mouseX, int mouseY,
                                  int hoverBg, int bg, int hoverBorder, int border) {
        boolean hover = in(mouseX, mouseY, bx, by, bw, 16);
        g.fill(bx, by, bx + bw, by + 16, hover ? hoverBg : bg);
        g.renderOutline(bx, by, bw, 16, hover ? hoverBorder : border);
        g.drawCenteredString(font, text, bx + bw / 2, by + 4, 0xFFFFFFFF);
    }

    private static void drawScrollbar(GuiGraphics g, int x, int y, int h, double scroll, double maxScroll, int totalH, int minThumb) {
        if (maxScroll <= 0) return;
        int thumbH = Math.max(minThumb, (int) ((double) h / totalH * h));
        int thumbY = y + (int) (scroll / maxScroll * (h - thumbH));
        g.fill(x, y, x + 2, y + h, 0x44000000);
        g.fill(x, thumbY, x + 2, thumbY + thumbH, 0xFF557799);
    }

    private void renderSidebar(GuiGraphics g, Font font, Layout l, int mouseX, int mouseY) {
        int x = l.sidebarX(), y = l.bodyY(), w = SIDEBAR_WIDTH, h = l.bodyH();
        g.fill(x, y, x + w, y + h, 0xDD121620);
        g.renderOutline(x, y, w, h, 0xFF253042);
        g.fill(x, y, x + w, y + 16, 0xFF18202C);
        g.drawString(font, "§6▪ " + tr("gui.gtcalcboard.global_balance.included_pages"), x + 4, y + 4, 0xFFFFFFFF, false);

        // [All] / [None]
        int btnY = l.pageBtnY();
        int halfW = (w - 8) / 2;
        int allX = x + 3;
        g.fill(allX, btnY, allX + halfW, btnY + 14, in(mouseX, mouseY, allX, btnY, halfW, 14) ? 0xFF2C3E55 : 0xFF1C2736);
        g.renderOutline(allX, btnY, halfW, 14, 0xFF3D5373);
        g.drawCenteredString(font, tr("gui.gtcalcboard.global_balance.select_all"), allX + halfW / 2, btnY + 3, 0xFFFFFFFF);
        int noneX = allX + halfW + 2;
        g.fill(noneX, btnY, noneX + halfW, btnY + 14, in(mouseX, mouseY, noneX, btnY, halfW, 14) ? 0xFF4A2525 : 0xFF2D1818);
        g.renderOutline(noneX, btnY, halfW, 14, 0xFF6B3636);
        g.drawCenteredString(font, tr("gui.gtcalcboard.global_balance.deselect_all"), noneX + halfW / 2, btnY + 3, 0xFFFFFFFF);

        int listY = l.listY(), listH = l.listH();
        List<BOMPageEntry> entries = collectPageEntries();
        int totalListH = entries.size() * PAGE_ROW_H;
        maxPageScrollY = Math.max(0, totalListH - listH);

        ClientGui.Scissor.enableScissor(g, x, listY, x + w, listY + listH);
        int curY = (int) (listY - pageScrollY);
        for (BOMPageEntry entry : entries) {
            if (curY + PAGE_ROW_H >= listY && curY <= listY + listH) {
                boolean checked = selectedPageIds.contains(entry.pageId());
                if (in(mouseX, mouseY, x + 2, curY, w - 4, PAGE_ROW_H)) {
                    g.fill(x + 2, curY, x + w - 2, curY + PAGE_ROW_H, 0x333A4D6B);
                    hoveredPageEntry = entry;
                }
                int cbX = x + 4, cbY = curY + 3;
                g.fill(cbX, cbY, cbX + 10, cbY + 10, 0xFF141A24);
                g.renderOutline(cbX, cbY, 10, 10, checked ? 0xFF55FF55 : 0xFF35445E);
                if (checked) g.drawString(font, "✔", cbX + 1, cbY + 1, 0xFF55FF55, false);
                g.drawString(font, (checked ? "§f" : "§7") + font.plainSubstrByWidth(entry.displayName(), w - 24), cbX + 14, curY + 4, 0xFFFFFFFF, false);
            }
            curY += PAGE_ROW_H;
        }
        ClientGui.Scissor.disableScissor(g);
        drawScrollbar(g, x + w - 3, listY, listH, pageScrollY, maxPageScrollY, totalListH, 8);
    }

    private void renderMainContent(GuiGraphics g, Font font, Layout l, int mouseX, int mouseY) {
        int x = l.mainX(), w = l.mainW();

        // Row 1: category filter tabs (left) and dual hatch toggle (right)
        int row1Y = l.row1Y();
        int tabX = x;
        for (int i = 0; i < CATEGORY_KEYS.length; i++) {
            String label = tr(CATEGORY_KEYS[i]);
            int tabW = font.width(label) + 8;
            boolean active = filterCategoryIndex == i;
            boolean tabHover = in(mouseX, mouseY, tabX, row1Y, tabW, 14);
            g.fill(tabX, row1Y, tabX + tabW, row1Y + 14, active ? 0xFF2A4263 : (tabHover ? 0xFF202C3E : 0xFF141C28));
            g.renderOutline(tabX, row1Y, tabW, 14, active ? 0xFF55AAFF : 0xFF35445E);
            g.drawCenteredString(font, (active ? "§e" : (tabHover ? "§f" : "§7")) + label, tabX + tabW / 2, row1Y + 3, 0xFFFFFFFF);
            tabX += tabW + 2;
        }

        String dualStr = dualLabel();
        int dualW = font.width(dualStr) + 8;
        int dualX = x + w - dualW - 2;
        boolean dualHover = in(mouseX, mouseY, dualX, row1Y, dualW, 14);
        g.fill(dualX, row1Y, dualX + dualW, row1Y + 14, dualLowerTierEnergyHatches ? 0xFF553820 : (dualHover ? 0xFF283446 : 0xFF182230));
        g.renderOutline(dualX, row1Y, dualW, 14, dualLowerTierEnergyHatches ? 0xFFFFAA00 : 0xFF3A4B62);
        g.drawCenteredString(font, (dualLowerTierEnergyHatches ? "§6⚡ " : "§7⚡ ") + dualStr, dualX + dualW / 2, row1Y + 3, 0xFFFFFFFF);

        // Row 2: search box, item count and hatch tier mode
        int row2Y = l.row2Y();
        placeSearchBox(l);
        searchBox.render(g, mouseX, mouseY, 0);
        if (!searchQuery.isEmpty()) {
            int clearX = x + 106, clearY = row2Y + 2;
            g.drawString(font, in(mouseX, mouseY, clearX, clearY, 10, 10) ? "§c✕" : "§7✕", clearX, clearY + 1, 0xFFFFFFFF, false);
        }

        List<BOMItemEntry> filtered = filteredItems();
        String filterCountStr = String.format(Locale.ROOT, "§8(%d / %d items)", filtered.size(), cachedSummary.totalUniqueItemTypes());
        g.drawString(font, filterCountStr, x + 126, row2Y + 3, 0xFF888888, false);

        String hatchStr = hatchTierName();
        int hatchW = font.width(hatchStr) + 14;
        int hatchX = hatchButtonX(l, hatchW);
        boolean hatchHover = in(mouseX, mouseY, hatchX, row2Y, hatchW, 14);
        boolean match = hatchTierMode == CoreCatalogParts.HatchTierMode.MATCH_MACHINE;
        g.fill(hatchX, row2Y, hatchX + hatchW, row2Y + 14,
                match ? (hatchHover ? 0xFF283446 : 0xFF182230) : (hatchHover ? 0xFF2B4E38 : 0xFF1B3624));
        g.renderOutline(hatchX, row2Y, hatchW, 14,
                match ? (hatchHover ? 0xFF55AAFF : 0xFF3A4B62) : (hatchHover ? 0xFF55FF88 : 0xFF35804D));
        g.drawCenteredString(font, (match ? "§7📦 " : "§a📦 ") + hatchStr, hatchX + hatchW / 2, row2Y + 3, 0xFFFFFFFF);

        // Row 3: table header
        int headerY = row2Y + 17;
        g.fill(x, headerY, x + w, headerY + 13, 0xCC1A2332);
        g.renderOutline(x, headerY, w, 13, 0xFF2A364D);
        g.drawString(font, "§7" + tr("gui.gtcalcboard.bom.col.item"), x + 20, headerY + 3, 0xFFFFFFFF, false);
        g.drawString(font, "§7" + tr("gui.gtcalcboard.bom.col.required"), x + 165, headerY + 3, 0xFFFFFFFF, false);
        g.drawString(font, "§7" + tr("gui.gtcalcboard.bom.col.stacks"), x + 215, headerY + 3, 0xFFFFFFFF, false);
        g.drawString(font, "§7" + tr("gui.gtcalcboard.bom.col.used_in"), x + 300, headerY + 3, 0xFFFFFFFF, false);

        // Row 4: scrollable table
        int tableY = l.tableY(), tableH = l.tableH();
        int totalTableH = filtered.size() * ITEM_ROW_H;
        maxItemScrollY = Math.max(0, totalTableH - tableH);
        ClientGui.Scissor.enableScissor(g, x, tableY, x + w, tableY + tableH);
        int curY = (int) (tableY - itemScrollY);
        for (BOMItemEntry entry : filtered) {
            if (curY + ITEM_ROW_H >= tableY && curY <= tableY + tableH) {
                renderBOMItemRow(g, font, entry, x, curY, w, mouseX, mouseY);
            }
            curY += ITEM_ROW_H;
        }
        ClientGui.Scissor.disableScissor(g);
        drawScrollbar(g, x + w - 3, tableY, tableH, itemScrollY, maxItemScrollY, totalTableH, 10);
    }

    private void placeSearchBox(Layout l) {
        searchBox.setX(l.mainX());
        searchBox.setY(l.row2Y());
        searchBox.setWidth(120);
        searchBox.setHeight(14);
    }

    private void renderBOMItemRow(GuiGraphics g, Font font, BOMItemEntry entry, int x, int curY, int w, int mouseX, int mouseY) {
        int rowH = ITEM_ROW_H;
        boolean prepared = preparedItemIds.contains(entry.itemId());
        boolean rowHover = in(mouseX, mouseY, x, curY, w - 4, rowH);
        g.fill(x, curY, x + w, curY + rowH, prepared ? 0x22114422 : (rowHover ? 0x3335445E : ((curY / rowH) % 2 == 0 ? 0x181A2434 : 0x0A141A26)));

        int chkX = x + 3, chkY = curY + 3;
        g.fill(chkX, chkY, chkX + 11, chkY + 11, 0xFF141A24);
        g.renderOutline(chkX, chkY, 11, 11, prepared ? 0xFF55FF55 : 0xFF35445E);
        if (prepared) g.drawString(font, "✔", chkX + 2, chkY + 2, 0xFF55FF55, false);

        int iconX = x + 17;
        ItemStack is = entry.resolveItemStack();
        if (!is.isEmpty()) {
            g.renderItem(is, iconX, curY + 1);
            if (is.getCount() > 1) g.renderItemDecorations(font, is, iconX, curY + 1);
        }

        g.drawString(font, (prepared ? "§m" : "") + font.plainSubstrByWidth(entry.displayName(), 125), iconX + 18, curY + 5, prepared ? 0xFF779977 : 0xFFFFFFFF, false);
        g.drawString(font, (prepared ? "§m" : "§e") + String.format(Locale.ROOT, "%,d", entry.totalAmount()), x + 165, curY + 5, 0xFFFFAA00, false);
        g.drawString(font, (prepared ? "§m§8" : "§b") + font.plainSubstrByWidth(entry.formatStackCount(), 78), x + 215, curY + 5, 0xFF66DDFF, false);
        g.drawString(font, (prepared ? "§m§8" : "§7") + font.plainSubstrByWidth(String.join(", ", entry.usedByMachines()), w - 305), x + 300, curY + 5, 0xFFAAAAAA, false);

        if (rowHover) hoveredEntry = entry;
    }

    private void renderTooltips(GuiGraphics g, Font font, Layout l, Banner b, int mouseX, int mouseY) {
        List<Component> tip = new ArrayList<>();
        if (hoveredPageEntry != null) {
            tip.add(Component.literal(hoveredPageEntry.displayName()));
            tip.add(Component.literal(selectedPageIds.contains(hoveredPageEntry.pageId())
                    ? "§a✔ " + tr("gui.gtcalcboard.bom.page_included")
                    : "§7" + tr("gui.gtcalcboard.bom.page_click_to_include")));
        } else if (hoveredEntry != null) {
            tip.add(Component.literal("§6" + hoveredEntry.displayName()));
            tip.add(Component.literal(String.format(Locale.ROOT, "§eTotal Required: §f%,d blocks", hoveredEntry.totalAmount())));
            tip.add(Component.literal("§bStack Breakdown: §f" + hoveredEntry.formatStackCount()));
            tip.add(Component.literal("§7Category: §f" + hoveredEntry.category().name()));
            tip.add(Component.empty());
            tip.add(Component.literal("§aUsed by Multiblocks:"));
            for (String usage : hoveredEntry.usedByMachines()) tip.add(Component.literal(" • §f" + usage));
            tip.add(Component.empty());
            if (preparedItemIds.contains(hoveredEntry.itemId())) {
                tip.add(Component.literal("§a✔ " + tr("gui.gtcalcboard.bom.status_prepared")));
            }
            tip.add(Component.literal("§8[Click to toggle prepared checklist]"));
        } else {
            String hatchStr = hatchTierName();
            int hatchW = font.width(hatchStr) + 14;
            if (in(mouseX, mouseY, hatchButtonX(l, hatchW), l.row2Y(), hatchW, 14)) {
                ClientRenderTooltips.Board.renderComponentTooltip(g, font, List.of(
                        Component.translatable("gui.gtcalcboard.bom.hatch_tier.title"),
                        Component.translatable("gui.gtcalcboard.bom.hatch_tier.current", hatchStr),
                        Component.empty(),
                        Component.translatable("gui.gtcalcboard.bom.hatch_tier.desc." + hatchTierMode.name().toLowerCase(Locale.ROOT)),
                        Component.empty(),
                        Component.translatable("gui.gtcalcboard.bom.hatch_tier.cycle_hint")), mouseX, mouseY, parent.width, parent.height);
            }
            if (b.ae2W() > 0 && in(mouseX, mouseY, b.ae2X(), l.bannerY() + 3, b.ae2W(), 16)) {
                tip.add(Component.translatable(AE2_KEY));
                tip.add(Component.translatable("gui.gtcalcboard.bom.export_ae2.desc"));
            }
        }
        if (!tip.isEmpty()) {
            ClientRenderTooltips.Board.renderComponentTooltip(g, font, tip, mouseX, mouseY, parent.width, parent.height);
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!visible) return false;
        Layout l = Layout.of(parent.width, parent.height);
        int dx = l.x(), dy = l.y();

        // Close button, or a click outside the dialog
        if (in(mouseX, mouseY, dx + l.w() - 20, dy + 4, 16, 16) || !in(mouseX, mouseY, dx, dy, l.w(), l.h())) {
            playClickSound();
            close();
            return true;
        }

        Font font = Minecraft.getInstance().font;
        Banner b = banner(font, l);
        int btnY = l.bannerY() + 3;
        if (in(mouseX, mouseY, b.copyX(), btnY, b.copyW(), 16)) {
            playClickSound();
            copyToClipboard();
            return true;
        }
        if (b.regW() > 0 && in(mouseX, mouseY, b.regX(), btnY, b.regW(), 16)) {
            playClickSound();
            registerToBoMGoal();
            return true;
        }
        if (b.ae2W() > 0 && in(mouseX, mouseY, b.ae2X(), btnY, b.ae2W(), 16)) {
            playClickSound();
            exportToAe2PatternTerminal();
            return true;
        }

        // Sidebar: [All], [None], page toggles
        int sidebarX = l.sidebarX();
        int pageBtnY = l.pageBtnY();
        int halfW = (SIDEBAR_WIDTH - 8) / 2;
        if (in(mouseX, mouseY, sidebarX + 3, pageBtnY, halfW, 14)) {
            playClickSound();
            selectedPageIds.clear();
            for (BOMPageEntry entry : collectPageEntries()) selectedPageIds.add(entry.pageId());
            dirty = true;
            return true;
        }
        if (in(mouseX, mouseY, sidebarX + 5 + halfW, pageBtnY, halfW, 14)) {
            playClickSound();
            selectedPageIds.clear();
            dirty = true;
            return true;
        }
        if (in(mouseX, mouseY, sidebarX, l.listY(), SIDEBAR_WIDTH, l.listH())) {
            List<BOMPageEntry> entries = collectPageEntries();
            int clickedIdx = (int) ((mouseY - l.listY() + pageScrollY) / PAGE_ROW_H);
            if (clickedIdx >= 0 && clickedIdx < entries.size()) {
                playClickSound();
                String pageId = entries.get(clickedIdx).pageId();
                if (!selectedPageIds.remove(pageId)) selectedPageIds.add(pageId);
                dirty = true;
                return true;
            }
        }

        // Row 1: filter tabs and dual hatch toggle
        int mainX = l.mainX(), mainW = l.mainW(), row1Y = l.row1Y();
        int tabX = mainX;
        for (int i = 0; i < CATEGORY_KEYS.length; i++) {
            int tabW = font.width(tr(CATEGORY_KEYS[i])) + 8;
            if (in(mouseX, mouseY, tabX, row1Y, tabW, 14)) {
                playClickSound();
                filterCategoryIndex = i;
                itemScrollY = 0.0;
                return true;
            }
            tabX += tabW + 2;
        }
        int dualW = font.width(dualLabel()) + 8;
        if (in(mouseX, mouseY, mainX + mainW - dualW - 2, row1Y, dualW, 14)) {
            playClickSound();
            dualLowerTierEnergyHatches = !dualLowerTierEnergyHatches;
            dirty = true;
            return true;
        }

        // Row 2: hatch tier mode (left click: next, right click: previous), search clear, search box
        int row2Y = l.row2Y();
        int hatchW = font.width(hatchTierName()) + 14;
        if (in(mouseX, mouseY, hatchButtonX(l, hatchW), row2Y, hatchW, 14)) {
            playClickSound();
            hatchTierMode = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? hatchTierMode.previous() : hatchTierMode.next();
            dirty = true;
            return true;
        }
        placeSearchBox(l);
        if (!searchQuery.isEmpty() && in(mouseX, mouseY, mainX + 106, row2Y + 2, 10, 10)) {
            playClickSound();
            searchBox.setValue("");
            searchBox.setFocused(true);
            return true;
        }
        boolean inSearchBox = in(mouseX, mouseY, mainX, row2Y, 120, 14);
        searchBox.setFocused(inSearchBox);
        if (inSearchBox) {
            searchBox.mouseClicked(mouseX, mouseY, button);
            return true;
        }

        // Table rows toggle the prepared checklist
        if (in(mouseX, mouseY, mainX, l.tableY(), mainW, l.tableH())) {
            List<BOMItemEntry> filtered = filteredItems();
            int clickedIdx = (int) ((mouseY - l.tableY() + itemScrollY) / ITEM_ROW_H);
            if (clickedIdx >= 0 && clickedIdx < filtered.size()) {
                playClickSound();
                ResourceLocation itemId = filtered.get(clickedIdx).itemId();
                if (!preparedItemIds.remove(itemId)) preparedItemIds.add(itemId);
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible) return false;
        Layout l = Layout.of(parent.width, parent.height);
        if (mouseX >= l.sidebarX() && mouseX <= l.sidebarX() + SIDEBAR_WIDTH) {
            pageScrollY = Math.max(0, Math.min(maxPageScrollY, pageScrollY - delta * 16));
        } else if (mouseX >= l.mainX() && mouseX <= l.x() + l.w()) {
            itemScrollY = Math.max(0, Math.min(maxItemScrollY, itemScrollY - delta * 18));
        }
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
        } else if (searchBox.isFocused()) {
            searchBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return true;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        return visible && searchBox.charTyped(codePoint, modifiers);
    }

    private void copyToClipboard() {
        if (cachedSummary == null) return;
        Minecraft.getInstance().keyboardHandler.setClipboard(formatClipboardMarkdown(cachedSummary, preparedItemIds));
        showMessage(Component.translatable("message.gtcalcboard.bom_copied"));
    }

    private static String formatClipboardMarkdown(CoreCatalogParts.Summary summary, Set<ResourceLocation> preparedIds) {
        CoreCatalogParts.Summary remaining = summary.filterPrepared(preparedIds);
        List<BOMItemEntry> preparedList = summary.getPreparedItems(preparedIds);

        StringBuilder sb = new StringBuilder("# » Multiblock Construction Bill of Materials (BOM)\n");
        if (preparedList.isEmpty()) {
            sb.append(String.format(Locale.ROOT, "Total Multiblocks: %d | Unique Blocks: %d\n\n",
                summary.totalMultiblockCount(), summary.totalUniqueItemTypes()));
            appendTable(sb, "Total Required", summary.aggregatedItems());
            return sb.toString();
        }

        sb.append(String.format(Locale.ROOT, "Total Multiblocks: %d | Unique Blocks: %d (Remaining: %d, Prepared: %d)\n\n",
            summary.totalMultiblockCount(), summary.totalUniqueItemTypes(), remaining.totalUniqueItemTypes(), preparedList.size()));
        if (!remaining.aggregatedItems().isEmpty()) {
            sb.append(String.format(Locale.ROOT, "### Remaining Required Materials (%d)\n", remaining.totalUniqueItemTypes()));
            appendTable(sb, "Total Required", remaining.aggregatedItems());
            sb.append("\n");
        } else {
            sb.append("> All required materials have been prepared!\n\n");
        }
        sb.append(String.format(Locale.ROOT, "### Prepared Materials (%d)\n", preparedList.size()));
        appendTable(sb, "Prepared Amount", preparedList);
        return sb.toString();
    }

    private static void appendTable(StringBuilder sb, String amountHeader, List<BOMItemEntry> items) {
        sb.append("| Block Name | ").append(amountHeader).append(" | Stacks | Used In |\n").append(TABLE_RULE);
        for (BOMItemEntry item : items) {
            sb.append(String.format(Locale.ROOT, "| %s | %d | %s | %s |\n",
                item.displayName(), item.totalAmount(), item.formatStackCount(), String.join(", ", item.usedByMachines())));
        }
    }

    private void registerToBoMGoal() {
        if (cachedSummary == null) return;
        CoreCatalogParts.Summary targetSummary = cachedSummary.filterPrepared(preparedItemIds);
        if (targetSummary.totalUniqueItemTypes() == 0) {
            showMessage(Component.translatable("message.gtcalcboard.bom_all_prepared"));
            return;
        }
        Viewer.getActiveAdapter().registerBoMGoal(targetSummary);
    }

    private boolean isAe2PatternTerminalActive() {
        return CoreUtil.ModCompat.isAe2Loaded() && CompatAe2Gui.PatternTerm.isPatternEncodingScreen(parent.getPreviousScreen());
    }

    private void exportToAe2PatternTerminal() {
        if (cachedSummary == null) return;
        Screen prevScreen = parent.getPreviousScreen();
        if (prevScreen == null) return;

        if (CompatAe2Gui.Transfer.transferBoMToPatternTerminal(prevScreen, cachedSummary, preparedItemIds)) {
            showMessage(Component.translatable("gui.gtcalcboard.bom.export_ae2_success"));
            close();
            parent.onClose();
        } else {
            showMessage(Component.translatable("gui.gtcalcboard.bom.export_ae2_empty"));
        }
    }

    private static void showMessage(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(message, true);
    }

    private static boolean in(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }
}
