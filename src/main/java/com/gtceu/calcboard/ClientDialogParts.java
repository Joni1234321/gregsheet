package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import com.gtceu.calcboard.CoreCatalogParts.Summary.BOMItemEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/** Parts list (BOM): the blocks needed to build every multiblock on the chosen pages. */
public class ClientDialogParts extends ClientDialog.Popup {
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
    /** The mouse button of the click being handled: right click steps the hatch tier back. */
    private int button;
    /** Tooltip for what the mouse is over, drawn last. */
    private List<Component> tooltip;

    public ClientDialogParts(ClientGuiScreen parent) {
        super(parent, 520, 290);
        this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, 120, 14, Component.literal(""));
        this.searchBox.setMaxLength(256);
        this.searchBox.setHint(Component.translatable("gui.gtcalcboard.search.placeholder"));
        this.searchBox.setResponder(s -> {
            this.searchQuery = s.toLowerCase(Locale.ROOT).trim();
            this.itemScrollY = 0.0;
        });
    }

    public void open() {
        if (!CoreUtil.ModCompat.isBoMSupported()) return;
        visible = true;
        selectedPageIds.clear();
        CoreStoragePages.Page curPage = CoreStorage.getInstance().pageManager.getActivePage();
        if (curPage != null) {
            selectedPageIds.add(curPage.id);
        } else {
            for (CoreStoragePages.Page p : CoreStorage.getInstance().pageManager.getPages()) selectedPageIds.add(p.id);
        }
        searchBox.setValue("");
        searchBox.setFocused(false);
        searchQuery = "";
        filterCategoryIndex = 0;
        pageScrollY = 0.0;
        itemScrollY = 0.0;
        dirty = true;
        ClientTutorial.INSTANCE.onBOMOpened();
    }

    @Override
    public void close() {
        super.close();
        searchBox.setFocused(false);
    }

    public void markDirty() {
        dirty = true;
    }

    private void updateSummaryIfNeeded() {
        if (!dirty && cachedSummary != null) return;
        List<CoreCatalogParts.Summary> pageSummaries = new ArrayList<>();
        for (CoreStoragePages.Page page : CoreStorage.getInstance().pageManager.getPages()) {
            if (!selectedPageIds.contains(page.id)) continue;
            CoreModelGraph graph = CoreStorage.getInstance().pageManager.getPage(page.id).map(p -> p.graph).orElse(null);
            if (graph != null && !graph.getNodes().isEmpty()) {
                pageSummaries.add(CoreCatalogParts.calculateBOM(graph, dualLowerTierEnergyHatches, hatchTierMode));
            }
        }
        cachedSummary = CoreCatalogParts.Summary.merge(pageSummaries);
        dirty = false;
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
        w = Math.min(520, context.screenWidth() - 16);
        h = Math.min(290, context.screenHeight() - 16);
        context.graphics().pose().pushPose();
        context.graphics().pose().translate(0, 0, 600);
        super.renderModal(context);
        context.graphics().pose().popPose();
    }

    @Override
    protected void draw(Kit k, int x, int y) {
        updateSummaryIfNeeded();
        tooltip = null;
        k.frame(x, y, w, h, "» " + text("gui.gtcalcboard.bom.title"));
        k.closeBox(x + w - 18, y + 3, this::close);
        drawBanner(k, x, y + 25);
        int bodyY = y + 51, bodyH = h - 57;
        drawSidebar(k, x + 6, bodyY, bodyH);
        k.g.fill(x + SIDEBAR_WIDTH + 8, bodyY, x + SIDEBAR_WIDTH + 9, bodyY + bodyH, Theme.LINE);
        drawMain(k, x + SIDEBAR_WIDTH + 14, bodyY, w - SIDEBAR_WIDTH - 22, bodyH);
        if (tooltip != null) ClientRenderTooltips.Board.renderComponentTooltip(k.g, k.font, tooltip, k.mouseX, k.mouseY);
    }

    /** Totals on the left; Copy, Register in EMI/JEI and AE2 export buttons from the right. */
    private void drawBanner(Kit k, int x, int y) {
        k.g.fill(x + 1, y + 21, x + w - 1, y + 22, Theme.LINE);
        String multi = "▦ " + text("gui.gtcalcboard.bom.total_multiblocks", cachedSummary.totalMultiblockCount());
        k.text(multi, x + 10, y + 7, Theme.SELECTED);
        int total = cachedSummary.totalUniqueItemTypes();
        int prepared = (int) cachedSummary.aggregatedItems().stream().filter(i -> preparedItemIds.contains(i.itemId())).count();
        k.text("▦ " + (prepared > 0
                ? text("gui.gtcalcboard.bom.unique_blocks_remaining", total - prepared, total, prepared)
                : text("gui.gtcalcboard.bom.total_unique_blocks", total)), x + 24 + k.font.width(multi), y + 7, Theme.INPUT);

        int bx = x + w - 10;
        String copy = text(COPY_KEY);
        bx -= k.font.width(copy) + 14;
        k.button("» " + copy, bx, y + 3, k.font.width(copy) + 14, 16, this::copyToClipboard);
        var viewer = Viewer.getActiveAdapter();
        if (viewer.isBoMGoalRegistrationSupported()) {
            String reg = text("emi".equals(viewer.getViewerId()) ? "gui.gtcalcboard.bom.register_emi" : "gui.gtcalcboard.bom.register_jei");
            bx -= k.font.width(reg) + 20;
            k.button("⭐ " + reg, bx, y + 3, k.font.width(reg) + 14, 16, Kit.Style.PRIMARY, this::registerToBoMGoal);
        }
        if (isAe2PatternTerminalActive()) {
            String ae2 = text(AE2_KEY);
            bx -= k.font.width(ae2) + 22;
            if (k.button("⚡ " + ae2, bx, y + 3, k.font.width(ae2) + 16, 16, this::exportToAe2PatternTerminal)) {
                tooltip = List.of(Component.translatable(AE2_KEY), Component.translatable("gui.gtcalcboard.bom.export_ae2.desc"));
            }
        }
    }

    private void drawScrollbar(Kit k, int x, int y, int h, double scroll, double maxScroll, int totalH, int minThumb) {
        if (maxScroll <= 0) return;
        int thumbH = Math.max(minThumb, (int) ((double) h / totalH * h));
        int thumbY = y + (int) (scroll / maxScroll * (h - thumbH));
        k.g.fill(x, y, x + 2, y + h, Theme.SLOT);
        k.g.fill(x, thumbY, x + 2, thumbY + thumbH, Theme.HOVER_LINE);
    }

    /** Pages to include, with All / None under the list. */
    private void drawSidebar(Kit k, int x, int y, int h) {
        int w = SIDEBAR_WIDTH;
        k.box(x, y, w, h, Theme.SLOT, Theme.SLOT_LINE);
        k.box(x, y, w, 16, Theme.BAR, Theme.SLOT_LINE);
        k.text("▪ " + text("gui.gtcalcboard.global_balance.included_pages"), x + 4, y + 4, Theme.SELECTED);

        int btnY = y + h - 17, listY = y + 18, listH = btnY - listY - 2;
        List<CoreStoragePages.Page> pages = CoreStorage.getInstance().pageManager.getPages();
        int totalH = pages.size() * PAGE_ROW_H;
        maxPageScrollY = Math.max(0, totalH - listH);
        ClientGui.Scissor.enableScissor(k.g, x, listY, x + w, listY + listH);
        int rowY = (int) (listY - pageScrollY);
        for (CoreStoragePages.Page page : pages) {
            if (rowY + PAGE_ROW_H >= listY && rowY <= listY + listH) {
                String name = page.name != null && !page.name.isBlank() ? page.name : "Page";
                boolean checked = selectedPageIds.contains(page.id);
                if (k.checkbox(k.font.plainSubstrByWidth(name, w - 28), x, rowY, w - 4, PAGE_ROW_H, checked, () -> togglePage(page.id))) {
                    tooltip = List.of(Component.literal(name), Component.literal(checked
                            ? "§a✔ " + text("gui.gtcalcboard.bom.page_included")
                            : "§7" + text("gui.gtcalcboard.bom.page_click_to_include")));
                }
            }
            rowY += PAGE_ROW_H;
        }
        k.g.disableScissor();
        drawScrollbar(k, x + w - 3, listY, listH, pageScrollY, maxPageScrollY, totalH, 8);

        // Drawn after the list, so they win over a row cut off at the bottom
        int halfW = (w - 8) / 2;
        k.button(text("gui.gtcalcboard.global_balance.select_all"), x + 3, btnY, halfW, 14, () -> {
            for (CoreStoragePages.Page page : pages) selectedPageIds.add(page.id);
            dirty = true;
        });
        k.button(text("gui.gtcalcboard.global_balance.deselect_all"), x + 5 + halfW, btnY, halfW, 14, () -> {
            selectedPageIds.clear();
            dirty = true;
        });
    }

    private void togglePage(String pageId) {
        if (!selectedPageIds.remove(pageId)) selectedPageIds.add(pageId);
        dirty = true;
    }

    /** Filter tabs and options, search, then the item table. */
    private void drawMain(Kit k, int x, int y, int w, int h) {
        int row1Y = y + 1, row2Y = y + 18;
        int tabX = x;
        for (int i = 0; i < CATEGORY_KEYS.length; i++) {
            int index = i;
            String label = text(CATEGORY_KEYS[i]);
            int tabW = k.font.width(label) + 8;
            k.tab(label, tabX, row1Y, tabW, 14, filterCategoryIndex == i, () -> {
                filterCategoryIndex = index;
                itemScrollY = 0.0;
            });
            tabX += tabW + 2;
        }
        String dual = "⚡ " + text(dualLowerTierEnergyHatches ? "gui.gtcalcboard.bom.dual_hatch_2x" : "gui.gtcalcboard.bom.dual_hatch_1x");
        int dualW = k.font.width(dual) + 8;
        k.tab(dual, x + w - dualW - 2, row1Y, dualW, 14, dualLowerTierEnergyHatches, () -> {
            dualLowerTierEnergyHatches = !dualLowerTierEnergyHatches;
            dirty = true;
        });

        searchBox.setX(x);
        searchBox.setY(row2Y);
        searchBox.render(k.g, k.mouseX, k.mouseY, 0);
        if (!searchQuery.isEmpty()) {
            boolean hov = k.hit(x + 106, row2Y + 2, 10, 10, () -> {
                searchBox.setValue("");
                searchBox.setFocused(true);
            });
            k.text("✕", x + 106, row2Y + 3, hov ? Theme.PROBLEM : Theme.MUTED);
        }
        List<BOMItemEntry> filtered = filteredItems();
        k.text(String.format(Locale.ROOT, "(%d / %d items)", filtered.size(), cachedSummary.totalUniqueItemTypes()), x + 126, row2Y + 3, Theme.FAINT);

        String hatch = text("gui.gtcalcboard.bom.hatch_tier." + hatchTierMode.name().toLowerCase(Locale.ROOT));
        int hatchW = k.font.width(hatch) + 14;
        boolean match = hatchTierMode == CoreCatalogParts.HatchTierMode.MATCH_MACHINE;
        if (k.tab("📦 " + hatch, x + w - hatchW - 2, row2Y, hatchW, 14, !match, () -> {
            hatchTierMode = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT ? hatchTierMode.previous() : hatchTierMode.next();
            dirty = true;
        })) {
            tooltip = List.of(
                    Component.translatable("gui.gtcalcboard.bom.hatch_tier.title"),
                    Component.translatable("gui.gtcalcboard.bom.hatch_tier.current", hatch),
                    Component.empty(),
                    Component.translatable("gui.gtcalcboard.bom.hatch_tier.desc." + hatchTierMode.name().toLowerCase(Locale.ROOT)),
                    Component.empty(),
                    Component.translatable("gui.gtcalcboard.bom.hatch_tier.cycle_hint"));
        }

        int headerY = row2Y + 17;
        k.box(x, headerY, w, 13, Theme.BAR, Theme.LINE);
        k.text(text("gui.gtcalcboard.bom.col.item"), x + 20, headerY + 3, Theme.MUTED);
        k.text(text("gui.gtcalcboard.bom.col.required"), x + 165, headerY + 3, Theme.MUTED);
        k.text(text("gui.gtcalcboard.bom.col.stacks"), x + 215, headerY + 3, Theme.MUTED);
        k.text(text("gui.gtcalcboard.bom.col.used_in"), x + 300, headerY + 3, Theme.MUTED);

        int tableY = y + 50, tableH = h - 52;
        int totalH = filtered.size() * ITEM_ROW_H;
        maxItemScrollY = Math.max(0, totalH - tableH);
        ClientGui.Scissor.enableScissor(k.g, x, tableY, x + w, tableY + tableH);
        int rowY = (int) (tableY - itemScrollY);
        for (BOMItemEntry entry : filtered) {
            if (rowY + ITEM_ROW_H >= tableY && rowY <= tableY + tableH) drawItemRow(k, entry, x, rowY, w);
            rowY += ITEM_ROW_H;
        }
        k.g.disableScissor();
        drawScrollbar(k, x + w - 3, tableY, tableH, itemScrollY, maxItemScrollY, totalH, 10);
    }

    /** A table row; clicking it ticks the item off as prepared. */
    private void drawItemRow(Kit k, BOMItemEntry entry, int x, int y, int w) {
        ResourceLocation itemId = entry.itemId();
        boolean prepared = preparedItemIds.contains(itemId);
        boolean hov = k.row(x, y, w - 4, ITEM_ROW_H, false, () -> {
            if (!preparedItemIds.remove(itemId)) preparedItemIds.add(itemId);
        });
        k.checkbox("", x - 1, y, 16, ITEM_ROW_H, prepared, null);

        ItemStack is = entry.resolveItemStack();
        if (!is.isEmpty()) {
            k.g.renderItem(is, x + 18, y + 1);
            if (is.getCount() > 1) k.g.renderItemDecorations(k.font, is, x + 18, y + 1);
        }
        String strike = prepared ? "§m" : "";
        k.text(strike + k.font.plainSubstrByWidth(entry.displayName(), 125), x + 36, y + 5, prepared ? Theme.FAINT : Theme.TEXT);
        k.text(strike + String.format(Locale.ROOT, "%,d", entry.totalAmount()), x + 165, y + 5, prepared ? Theme.FAINT : Theme.SELECTED);
        k.text(strike + k.font.plainSubstrByWidth(entry.formatStackCount(), 78), x + 215, y + 5, prepared ? Theme.FAINT : Theme.INPUT);
        k.text(strike + k.font.plainSubstrByWidth(String.join(", ", entry.usedByMachines()), w - 305), x + 300, y + 5, prepared ? Theme.FAINT : Theme.MUTED);

        if (hov) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("§6" + entry.displayName()));
            tip.add(Component.literal(String.format(Locale.ROOT, "§eTotal Required: §f%,d blocks", entry.totalAmount())));
            tip.add(Component.literal("§bStack Breakdown: §f" + entry.formatStackCount()));
            tip.add(Component.literal("§7Category: §f" + entry.category().name()));
            tip.add(Component.empty());
            tip.add(Component.literal("§aUsed by Multiblocks:"));
            for (String usage : entry.usedByMachines()) tip.add(Component.literal(" • §f" + usage));
            tip.add(Component.empty());
            if (prepared) tip.add(Component.literal("§a✔ " + text("gui.gtcalcboard.bom.status_prepared")));
            tip.add(Component.literal("§8[Click to toggle prepared checklist]"));
            tooltip = tip;
        }
    }

    /** Every button counts, as before: right click steps the hatch tier back. A click outside closes the list. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!visible || !ClientDialog.inside(mouseX, mouseY, x(), y(), w, h)) return false;
        this.button = button;
        searchBox.setFocused(searchBox.isMouseOver(mouseX, mouseY));
        if (!kit.click(mouseX, mouseY)) searchBox.mouseClicked(mouseX, mouseY, button);
        return true;
    }

    @Override
    public boolean closesOnOutsideClick() {
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible) return false;
        int sidebarX = x() + 6, mainX = x() + SIDEBAR_WIDTH + 14;
        if (mouseX >= sidebarX && mouseX <= sidebarX + SIDEBAR_WIDTH) {
            pageScrollY = Math.max(0, Math.min(maxPageScrollY, pageScrollY - delta * PAGE_ROW_H));
        } else if (mouseX >= mainX && mouseX <= x() + w) {
            itemScrollY = Math.max(0, Math.min(maxItemScrollY, itemScrollY - delta * ITEM_ROW_H));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
        } else if (searchBox.isFocused()) {
            searchBox.keyPressed(keyCode, scanCode, modifiers);
        }
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return visible && searchBox.charTyped(codePoint, modifiers);
    }

    private void copyToClipboard() {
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
        CoreCatalogParts.Summary targetSummary = cachedSummary.filterPrepared(preparedItemIds);
        if (targetSummary.totalUniqueItemTypes() == 0) {
            showMessage(Component.translatable("message.gtcalcboard.bom_all_prepared"));
            return;
        }
        Viewer.getActiveAdapter().registerBoMGoal(targetSummary);
    }

    private boolean isAe2PatternTerminalActive() {
        return CoreUtil.ModCompat.isAe2Loaded() && CompatAe2Gui.PatternTerm.isPatternEncodingScreen(parent.previousScreen);
    }

    private void exportToAe2PatternTerminal() {
        Screen prevScreen = parent.previousScreen;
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
}
