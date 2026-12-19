package com.gtceu.calcboard;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class ClientGuiPages {
    private ClientGuiPages() {}

    private static boolean hit(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
    }

    private static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    /** The voltage-tier label on page rows and tabs, in the GTNH wiki style. "Auto" when the page has no tier. */
    private static void drawTierBadge(GuiGraphics graphics, Font font, CoreModelTypes.Voltage tier, int x, int y, int w, boolean hover) {
        if (tier == null) {
            graphics.fill(x, y, x + w, y + 12, hover ? ClientGui.Theme.ROW_HOVER : ClientGui.Theme.BAR);
            graphics.renderOutline(x, y, w, 12, ClientGui.Theme.LINE);
            graphics.drawString(font, "Auto", x + 4, y + 2, hover ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED, false);
            return;
        }
        ClientGui.TierLabel.draw(graphics, tier, x, y + 1);
        if (hover) graphics.renderOutline(x - 1, y, w + 2, 12, ClientGui.Theme.HOVER_LINE);
    }

    private static void renderTierTooltip(GuiGraphics graphics, Font font, CoreStoragePages.Page page, int mouseX, int mouseY, ClientGuiScreen screen) {
        CoreModelTypes.Voltage tier = page.defaultVoltageTier;
        String tierText = tier != null ? tier.formatCode + tier.name : "§bAuto";
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, List.of(
                Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_title", tierText),
                Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_cycle"),
                Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_settings")),
                mouseX, mouseY, screen.width, screen.height);
    }

    private static void cycleTier(ClientGuiScreen screen, CoreStoragePages.Page page, boolean forward) {
        page.cycleVoltageTier(forward);
        CoreStorage.getInstance().saveForCurrentContext();
        screen.rebuildWidgets();
    }

    /** The page list drawer: a folder tree with search, multi-select, drag and drop, and a right-click menu. */
    public static class Browser {
        public static final int DRAWER_X = ClientGuiWidgets.ActivityBar.BAR_WIDTH;
        public static final int DRAWER_WIDTH = 230;
        public static final int ITEM_HEIGHT = 20;
        private static final int CLOSE_X = DRAWER_X + DRAWER_WIDTH - 20;
        private static final int IMPORT_X = CLOSE_X - 22;
        private static final int ADD_PAGE_X = IMPORT_X - 22;
        private static final int ADD_FOLDER_X = ADD_PAGE_X - 24;
        private static final int MENU_W = 140;

        private enum PromptMode {
            NONE(""),
            NEW_FOLDER("gui.gtcalcboard.browser.prompt_new_folder"),
            NEW_SUBFOLDER("gui.gtcalcboard.browser.prompt_new_subfolder"),
            RENAME_FOLDER("gui.gtcalcboard.browser.prompt_rename_folder"),
            RENAME_PAGE("gui.gtcalcboard.browser.prompt_rename_page");

            final String titleKey;

            PromptMode(String titleKey) {
                this.titleKey = titleKey;
            }
        }

        private record ContextMenuItem(String label, Runnable action) {}
        private record TreeItemRef(boolean isFolder, String idOrPath) {}
        private record IndexedPage(int index, CoreStoragePages.Page page) {}
        /** A visible tree row: a folder (page == null) or a page inside {@code node}, {@code y} pixels below the list top. */
        private record Row(FolderTreeNode node, IndexedPage page, int y) {}

        private static final class FolderTreeNode {
            final String folderPath;
            final String simpleName;
            final int depth;
            final Map<String, FolderTreeNode> subFolders = new TreeMap<>();
            final List<IndexedPage> directPages = new ArrayList<>();

            FolderTreeNode(String folderPath, String simpleName, int depth) {
                this.folderPath = folderPath;
                this.simpleName = simpleName;
                this.depth = depth;
            }

            int totalPageCount() {
                int count = directPages.size();
                for (FolderTreeNode sub : subFolders.values()) count += sub.totalPageCount();
                return count;
            }
        }

        private final ClientGuiScreen screen;
        private final Set<String> collapsedFolders;
        private final Set<String> selectedPageIds = new LinkedHashSet<>();
        private final Set<String> selectedFolderPaths = new LinkedHashSet<>();
        public boolean open = false;
        private EditBox searchBox;
        private double scrollY = 0;
        private double maxScrollY = 0;

        private boolean contextMenuOpen = false;
        private int contextMenuX = 0;
        private int contextMenuY = 0;
        private CoreStoragePages.Page contextPage = null;
        private int contextPageIndex = -1;
        private String contextFolder = null;

        private PromptMode promptMode = PromptMode.NONE;
        private EditBox promptBox = null;
        private String promptTargetFolder = "";
        private CoreStoragePages.Page promptTargetPage = null;

        private TreeItemRef lastClickedItem = null;
        private String draggingFolder = null;
        private CoreStoragePages.Page draggingPage = null;
        private double dragStartX = 0;
        private double dragStartY = 0;
        private boolean isDragging = false;
        private CoreStoragePages.Page hoveredBadgePage = null;

        public Browser(ClientGuiScreen screen) {
            this.screen = screen;
            this.collapsedFolders = CoreStorage.getInstance().getCollapsedFolders();
        }

        public boolean isMouseOver(double mouseX, double mouseY) {
            int topY = screen.getHeaderBottomY();
            return open && hit(mouseX, mouseY, DRAWER_X, topY, DRAWER_WIDTH, screen.height - topY - 4);
        }

        public void setOpen(boolean open) {
            this.open = open;
            contextMenuOpen = false;
            promptMode = PromptMode.NONE;
            if (open) {
                Component hint = Component.translatable("gui.gtcalcboard.browser.search_hint");
                searchBox = new EditBox(Minecraft.getInstance().font, DRAWER_X + 8, top() + 24, DRAWER_WIDTH - 16, 16, hint);
                searchBox.setHint(hint);
                searchBox.setMaxLength(64);
                searchBox.setResponder(query -> scrollY = 0);
                screen.favoritesDockWidget.setExpanded(false);
                screen.favoritesDockWidget.closeFlyout();
                ClientTutorial.INSTANCE.onFolderBrowserOpened();
            } else {
                searchBox = null;
                promptBox = null;
                selectedFolderPaths.clear();
                selectedPageIds.clear();
                lastClickedItem = null;
                draggingFolder = null;
                draggingPage = null;
                isDragging = false;
            }
        }

        public void toggle() {
            setOpen(!open);
        }

        public EditBox getFocusedEditBox() {
            if (promptBox != null && promptBox.isFocused()) return promptBox;
            if (searchBox != null && searchBox.isFocused()) return searchBox;
            return null;
        }

        public void clearSearchFocus() {
            if (searchBox != null) searchBox.setFocused(false);
        }

        public void onPageDeleted(String pageId) {
            if (pageId == null) return;
            selectedPageIds.remove(pageId);
            if (contextPage != null && pageId.equals(contextPage.id)) {
                contextPage = null;
                contextPageIndex = -1;
            }
            if (lastClickedItem != null && !lastClickedItem.isFolder() && pageId.equals(lastClickedItem.idOrPath())) {
                lastClickedItem = null;
            }
        }

        public void onMultiplePagesDeleted(Collection<String> pageIds) {
            if (pageIds != null) pageIds.forEach(this::onPageDeleted);
        }

        private int top() {
            return screen.getHeaderBottomY() + 2;
        }

        private String searchQuery() {
            return searchBox != null ? searchBox.getValue().trim().toLowerCase() : "";
        }

        private void layoutSearchBox() {
            searchBox.setX(DRAWER_X + 8);
            searchBox.setY(top() + 24);
            searchBox.setWidth(DRAWER_WIDTH - 16);
            searchBox.setHeight(16);
        }

        private int promptX() {
            return DRAWER_X + (DRAWER_WIDTH - 180) / 2;
        }

        private int promptY() {
            return (screen.height - 70) / 2;
        }

        private int menuX() {
            return Math.max(DRAWER_X + 4, Math.min(contextMenuX, DRAWER_X + DRAWER_WIDTH - MENU_W - 4));
        }

        private int menuY(int menuH) {
            return Math.min(contextMenuY, screen.height - menuH - 10);
        }

        private static int pageBadgeWidth(Font font, CoreModelTypes.Voltage tier) {
            return tier != null ? ClientGui.TierLabel.width(tier) : font.width("Auto") + 8;
        }

        // ---------------------------------------------------------------- tree

        private static FolderTreeNode buildFolderTree(String query) {
            FolderTreeNode root = new FolderTreeNode("", "", 0);
            List<CoreStoragePages.Page> pages = CoreStorage.getInstance().pageManager.getPages();
            for (int i = 0; i < pages.size(); i++) {
                CoreStoragePages.Page p = pages.get(i);
                String f = p.isModuleSubPage()
                        ? "📦 " + Component.translatable("gui.gtcalcboard.subpage.module_section").getString()
                        : (p.folderPath != null ? p.folderPath.trim() : "");
                if (!query.isEmpty() && !p.name.toLowerCase().contains(query) && !f.toLowerCase().contains(query)) continue;
                FolderTreeNode node = root;
                if (!f.isEmpty()) {
                    String path = "";
                    int depth = 0;
                    for (String part : f.split("/")) {
                        path = path.isEmpty() ? part : path + "/" + part;
                        String curPath = path;
                        int curDepth = ++depth;
                        node = node.subFolders.computeIfAbsent(part, k -> new FolderTreeNode(curPath, part, curDepth));
                    }
                }
                node.directPages.add(new IndexedPage(i, p));
            }
            return root;
        }

        /** Adds the visible rows under {@code node} and returns the y below the last one. */
        private int addRows(FolderTreeNode node, String query, List<Row> rows, int y) {
            if (!node.folderPath.isEmpty()) {
                rows.add(new Row(node, null, y));
                y += 18;
                if (collapsedFolders.contains(node.folderPath) && query.isEmpty()) return y;
            }
            for (FolderTreeNode sub : node.subFolders.values()) y = addRows(sub, query, rows, y);
            for (IndexedPage ip : node.directPages) {
                rows.add(new Row(node, ip, y));
                y += ITEM_HEIGHT + 2;
            }
            return y;
        }

        private List<Row> visibleRows() {
            String query = searchQuery();
            List<Row> rows = new ArrayList<>();
            addRows(buildFolderTree(query), query, rows, 0);
            return rows;
        }

        private Row rowAt(double mouseY) {
            int baseY = top() + 48 - (int) scrollY;
            for (Row row : visibleRows()) {
                int y = baseY + row.y();
                if (mouseY >= y && mouseY <= y + (row.page() == null ? 16 : ITEM_HEIGHT)) return row;
            }
            return null;
        }

        private static TreeItemRef ref(Row row) {
            return row.page() == null ? new TreeItemRef(true, row.node().folderPath) : new TreeItemRef(false, row.page().page().id);
        }

        private void addToSelection(TreeItemRef ref) {
            (ref.isFolder() ? selectedFolderPaths : selectedPageIds).add(ref.idOrPath());
        }

        private void selectOnly(TreeItemRef ref) {
            selectedFolderPaths.clear();
            selectedPageIds.clear();
            addToSelection(ref);
        }

        /** Shift-click: selects every visible row between the last clicked one and this one. */
        private void selectRange(TreeItemRef end) {
            List<TreeItemRef> items = visibleRows().stream().map(Browser::ref).toList();
            int a = items.indexOf(lastClickedItem);
            int b = items.indexOf(end);
            if (a < 0 || b < 0) {
                addToSelection(end);
                return;
            }
            for (int i = Math.min(a, b); i <= Math.max(a, b); i++) addToSelection(items.get(i));
        }

        private static void flip(Set<String> set, String id) {
            if (!set.remove(id)) set.add(id);
        }

        private List<CoreStoragePages.Page> selectedPages() {
            return CoreStorage.getInstance().pageManager.getPages().stream().filter(p -> selectedPageIds.contains(p.id)).toList();
        }

        /** Pins all selected pages, or unpins them all if any is pinned. */
        private void togglePinOfSelection() {
            List<CoreStoragePages.Page> pages = selectedPages();
            boolean pin = pages.stream().noneMatch(p -> p.isPinned);
            pages.forEach(p -> p.isPinned = pin);
        }

        // ---------------------------------------------------------------- rendering

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            hoveredBadgePage = null;
            if (!open) return;

            Font font = Minecraft.getInstance().font;
            int topY = top();
            int drawerH = screen.height - topY - 4;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 400.0f);
            RenderSystem.disableDepthTest();

            graphics.fill(DRAWER_X, topY, DRAWER_X + DRAWER_WIDTH, topY + drawerH, 0xF5141822);
            graphics.renderOutline(DRAWER_X, topY, DRAWER_WIDTH, drawerH, 0xFF353C4D);
            graphics.renderOutline(DRAWER_X + 1, topY + 1, DRAWER_WIDTH - 2, drawerH - 2, 0xFF0D1117);
            renderHeader(graphics, font, topY, mouseX, mouseY);
            if (searchBox != null) {
                layoutSearchBox();
                searchBox.render(graphics, mouseX, mouseY, partialTicks);
            }
            renderTree(graphics, font, topY, drawerH, mouseX, mouseY);
            if (!contextMenuOpen && promptMode == PromptMode.NONE && hoveredBadgePage != null) {
                renderTierTooltip(graphics, font, hoveredBadgePage, mouseX, mouseY, screen);
            }
            renderDragGhost(graphics, font, mouseX, mouseY);
            renderContextMenu(graphics, font, mouseX, mouseY);
            renderPrompt(graphics, font, mouseX, mouseY, partialTicks);

            graphics.pose().popPose();
        }

        private void renderHeader(GuiGraphics graphics, Font font, int topY, int mouseX, int mouseY) {
            graphics.drawString(font, "§6≡ " + Component.translatable("gui.gtcalcboard.browser.title").getString(), DRAWER_X + 8, topY + 8, 0xFFFFFFFF, false);
            int btnY = topY + 6;
            headerButton(graphics, font, ADD_FOLDER_X, btnY, mouseX, mouseY, 0xFF1C2230, 0xFF2A364C, 0xFF353C4D, 0xFF5588DD, "§b+≡", 2);
            headerButton(graphics, font, ADD_PAGE_X, btnY, mouseX, mouseY, 0xFF1C3024, 0xFF2A4C36, 0xFF356B48, 0xFF55FF88, "§a+▪", 2);
            headerButton(graphics, font, IMPORT_X, btnY, mouseX, mouseY, 0xFF26241C, 0xFF3D3A2A, 0xFF66582B, 0xFFFFDD55, "§e«", 3);
            boolean closeHover = hit(mouseX, mouseY, CLOSE_X, btnY, 14, 14);
            if (closeHover) ClientGui.Theme.hoverBox(graphics, CLOSE_X - 1, btnY, 14, 14);
            graphics.drawString(font, "§c✕", CLOSE_X + 2, btnY + 3, closeHover ? 0xFFFF6666 : 0xFFAAAAAA, false);
        }

        private static void headerButton(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY,
                                         int bg, int bgHover, int border, int borderHover, String label, int textDx) {
            boolean hover = hit(mouseX, mouseY, x, y, 20, 14);
            graphics.fill(x, y, x + 20, y + 14, hover ? bgHover : bg);
            graphics.renderOutline(x, y, 20, 14, hover ? borderHover : border);
            graphics.drawString(font, label, x + textDx, y + 3, 0xFFFFFFFF, false);
        }

        private void renderTree(GuiGraphics graphics, Font font, int topY, int drawerH, int mouseX, int mouseY) {
            int listX = DRAWER_X + 6;
            int listY = topY + 44;
            int listW = DRAWER_WIDTH - 12;
            int listH = drawerH - 50;

            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF0D1017);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF222733);
            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);

            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            String activePageId = active != null ? active.id : "";
            String query = searchQuery();
            List<Row> rows = new ArrayList<>();
            int contentH = addRows(buildFolderTree(query), query, rows, 0);
            int baseY = listY + 4 - (int) scrollY;
            for (Row row : rows) {
                if (row.page() == null) {
                    renderFolderRow(graphics, font, row.node(), listX, listW, baseY + row.y(), mouseX, mouseY);
                } else {
                    renderPageRow(graphics, font, row.page().page(), row.node().depth, activePageId, listX, listW, baseY + row.y(), mouseX, mouseY);
                }
            }
            maxScrollY = Math.max(0, contentH + 4 - listH);
            graphics.disableScissor();
        }

        private void renderFolderRow(GuiGraphics graphics, Font font, FolderTreeNode node, int listX, int listW, int y, int mouseX, int mouseY) {
            boolean selected = selectedFolderPaths.contains(node.folderPath);
            boolean hover = hit(mouseX, mouseY, listX + 2, y, listW - 4, 16);
            graphics.fill(listX + 2, y, listX + listW - 2, y + 16, selected ? 0x662563EB : (hover ? 0xFF1C2433 : 0xFF141924));
            graphics.renderOutline(listX + 2, y, listW - 4, 16, selected ? 0xFF60A5FA : (hover ? 0xFF3D4B66 : 0xFF222B3D));

            String toggleIcon = collapsedFolders.contains(node.folderPath) ? "▶ " : "▼ ";
            graphics.drawString(font, (selected ? "§b" : "§e") + toggleIcon + "≡ " + node.simpleName + " §8(" + node.totalPageCount() + ")",
                    listX + (node.depth - 1) * 10 + 6, y + 4, 0xFFFFFFFF, false);
        }

        private void renderPageRow(GuiGraphics graphics, Font font, CoreStoragePages.Page page, int depth, String activePageId,
                                   int listX, int listW, int y, int mouseX, int mouseY) {
            boolean isActive = activePageId != null && activePageId.equals(page.id);
            boolean selected = selectedPageIds.contains(page.id);
            int indent = depth * 10 + 6;

            boolean hover = hit(mouseX, mouseY, listX + 2, y, listW - 4, ITEM_HEIGHT);
            int bg = selected ? 0x662563EB : (isActive ? 0xFF1C3D26 : (hover ? 0xFF222B3D : 0));
            int border = selected ? 0xFF60A5FA : (isActive ? 0xFF55FF88 : (hover ? 0xFF354460 : 0));
            if (bg != 0) graphics.fill(listX + 2, y, listX + listW - 2, y + ITEM_HEIGHT, bg);
            if (border != 0) graphics.renderOutline(listX + 2, y, listW - 4, ITEM_HEIGHT, border);

            boolean pinHover = hit(mouseX, mouseY, listX + indent, y + 3, 10, 12);
            if (pinHover) ClientGui.Theme.hoverBox(graphics, listX + indent - 2, y + 2, 11, 13);
            graphics.drawString(font, page.isPinned ? "§e★" : (pinHover ? "§7★" : "§8·"), listX + indent, y + 5, 0xFFFFFFFF, false);

            ItemStack icon = page.getEffectiveRepresentativeIcon();
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, listX + indent + 12, y + 2);
            } else {
                graphics.drawString(font, "§7▪", listX + indent + 12, y + 5, 0xFFFFFFFF, false);
            }

            CoreModelTypes.Voltage tier = page.defaultVoltageTier;
            int badgeW = pageBadgeWidth(font, tier);
            int badgeX = listX + listW - 6 - badgeW;
            boolean badgeHover = hit(mouseX, mouseY, badgeX, y + 4, badgeW, 12);
            drawTierBadge(graphics, font, tier, badgeX, y + 4, badgeW, badgeHover);
            if (badgeHover) hoveredBadgePage = page;

            boolean isAe2 = CompatAe2.Patterns.getInstance().isPageBound(page.id);
            String nameColor = selected ? "§b" : (isActive ? "§a" : (isAe2 ? "§b" : "§f"));
            int nameX = listX + indent + 30;
            String prefixTag = isAe2 && !page.name.startsWith("[AE2]") ? "§b[AE2] " : "";
            String trimmedName = font.plainSubstrByWidth(prefixTag + page.name, Math.max(10, badgeX - nameX - 4));
            graphics.drawString(font, nameColor + trimmedName, nameX, y + 6, 0xFFFFFFFF, false);
        }

        private void renderDragGhost(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!isDragging || (draggingPage == null && draggingFolder == null)) return;
            int total = selectedFolderPaths.size() + selectedPageIds.size();
            boolean folder = draggingFolder != null;
            String name = folder ? draggingFolder.substring(draggingFolder.lastIndexOf('/') + 1) : draggingPage.name;
            boolean multi = total > 1 && (folder ? selectedFolderPaths.contains(draggingFolder) : selectedPageIds.contains(draggingPage.id));
            String ghostText = multi
                    ? (folder ? "§b≡ " : "§b▪ ") + Component.translatable("gui.gtcalcboard.browser.drag_multiple_ghost",
                            name, String.valueOf(total - 1), String.valueOf(total)).getString()
                    : (folder ? "§e≡ " : "§a▪ ") + name;
            int gw = font.width(ghostText) + 16;
            graphics.fill(mouseX + 4, mouseY + 4, mouseX + 4 + gw, mouseY + 22, 0xDD1C2C44);
            graphics.renderOutline(mouseX + 4, mouseY + 4, gw, 18, 0xFF5588DD);
            graphics.drawString(font, ghostText, mouseX + 8, mouseY + 9, 0xFFFFFFFF, false);
        }

        private void renderContextMenu(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!contextMenuOpen) return;
            List<ContextMenuItem> items = buildContextMenuItems();
            int menuH = items.size() * 18 + 6;
            int mx = menuX();
            int my = menuY(menuH);
            graphics.fill(mx, my, mx + MENU_W, my + menuH, 0xF5181C26);
            graphics.renderOutline(mx, my, MENU_W, menuH, 0xFF3D4B66);
            for (int i = 0; i < items.size(); i++) {
                int iy = my + 3 + i * 18;
                boolean hov = hit(mouseX, mouseY, mx + 2, iy, MENU_W - 4, 16);
                if (hov) graphics.fill(mx + 2, iy, mx + MENU_W - 2, iy + 16, 0xFF2A364C);
                graphics.drawString(font, items.get(i).label(), mx + 8, iy + 4, hov ? 0xFFFFFFFF : 0xFFCCCCCC, false);
            }
        }

        private void renderPrompt(GuiGraphics graphics, Font font, int mouseX, int mouseY, float partialTicks) {
            if (promptMode == PromptMode.NONE) return;
            graphics.fill(DRAWER_X, top(), DRAWER_X + DRAWER_WIDTH, screen.height - 4, 0xAA000000);

            int px = promptX();
            int py = promptY();
            graphics.fill(px, py, px + 180, py + 70, 0xF5161A24);
            graphics.renderOutline(px, py, 180, 70, 0xFF5588DD);
            graphics.drawString(font, Component.translatable(promptMode.titleKey).getString(), px + 10, py + 8, 0xFFFFFFFF, false);

            if (promptBox != null) {
                promptBox.setX(px + 10);
                promptBox.setY(py + 24);
                promptBox.render(graphics, mouseX, mouseY, partialTicks);
            }
            promptButton(graphics, font, px + 10, py + 46, mouseX, mouseY, 0xFF1C3D26, 0xFF2A5A38, "gui.gtcalcboard.dialog.btn_ok");
            promptButton(graphics, font, px + 95, py + 46, mouseX, mouseY, 0xFF261D1D, 0xFF3D2A2A, "gui.gtcalcboard.dialog.btn_cancel");
        }

        private static void promptButton(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY, int bg, int bgHover, String key) {
            boolean hover = hit(mouseX, mouseY, x, y, 70, 16);
            graphics.fill(x, y, x + 70, y + 16, hover ? bgHover : bg);
            if (hover) graphics.renderOutline(x, y, 70, 16, ClientGui.Theme.HOVER_LINE);
            graphics.drawCenteredString(font, Component.translatable(key).getString(), x + 35, y + 4, 0xFFFFFFFF);
        }

        // ---------------------------------------------------------------- right-click menu and prompt

        private static String label(String icon, String key, Object... args) {
            return icon + Component.translatable(key, args).getString();
        }

        /** Every menu action closes the menu afterwards. */
        private void addItem(List<ContextMenuItem> items, String label, Runnable action) {
            items.add(new ContextMenuItem(label, () -> {
                action.run();
                contextMenuOpen = false;
            }));
        }

        private List<ContextMenuItem> buildContextMenuItems() {
            List<ContextMenuItem> items = new ArrayList<>();
            int totalSelected = selectedFolderPaths.size() + selectedPageIds.size();

            if (totalSelected > 1) {
                if (!selectedPageIds.isEmpty()) {
                    List<CoreStoragePages.Page> pages = selectedPages();
                    boolean anyPinned = pages.stream().anyMatch(p -> p.isPinned);
                    addItem(items, label("§e★ ", anyPinned ? "gui.gtcalcboard.browser.unpin_multiple_pages" : "gui.gtcalcboard.browser.pin_multiple_pages",
                            String.valueOf(pages.size())), this::togglePinOfSelection);
                }
                addItem(items, label("§c✕ ", "gui.gtcalcboard.browser.delete_multiple_pages", String.valueOf(totalSelected)), this::deleteSelectedItems);
            } else if (contextPage != null) {
                addItem(items, label("§e★ ", contextPage.isPinned ? "gui.gtcalcboard.browser.unpin" : "gui.gtcalcboard.browser.pin"),
                        () -> contextPage.isPinned = !contextPage.isPinned);
                addItem(items, label("§f✎ ", "gui.gtcalcboard.browser.rename_page"), () -> {
                    promptTargetPage = contextPage;
                    openPrompt(PromptMode.RENAME_PAGE, contextPage.name);
                });
                addItem(items, label("§b⚡ ", "gui.gtcalcboard.browser.clone_recipe"), () -> {
                    screen.dialogManager.openTemplateCloneDialog(contextPage);
                    setOpen(false);
                });
                addItem(items, label("§6⚙ ", "gui.gtcalcboard.browser.page_settings"), () -> {
                    screen.openPage(contextPage.id);
                    screen.dialogManager.openPageSettingsDialog(contextPage);
                    setOpen(false);
                });
                addItem(items, label("§c✕ ", "gui.gtcalcboard.browser.delete_page"),
                        () -> screen.dialogManager.openDeletePageDialog(contextPageIndex, contextPage.name));
            } else if (contextFolder != null && !contextFolder.isEmpty()) {
                addItem(items, label("§e≡ ", "gui.gtcalcboard.browser.new_subfolder"), () -> {
                    promptTargetFolder = contextFolder;
                    openPrompt(PromptMode.NEW_SUBFOLDER, "New Subfolder");
                });
                addItem(items, label("§6» ", "gui.gtcalcboard.browser.export_folder"), () -> {
                    screen.dialogManager.openExportFolderDialog(contextFolder);
                    setOpen(false);
                });
                addItem(items, label("§f✎ ", "gui.gtcalcboard.browser.rename_folder"), () -> {
                    promptTargetFolder = contextFolder;
                    openPrompt(PromptMode.RENAME_FOLDER, contextFolder);
                });
                addItem(items, label("§c✕ ", "gui.gtcalcboard.browser.delete_folder"), () -> {
                    CoreStorage.getInstance().pageManager.deleteFolder(contextFolder);
                    selectedFolderPaths.remove(contextFolder);
                });
            }
            return items;
        }

        private void deleteSelectedItems() {
            for (String f : new ArrayList<>(selectedFolderPaths)) CoreStorage.getInstance().pageManager.deleteFolder(f);
            if (!selectedPageIds.isEmpty()) {
                screen.dialogManager.openDeleteMultiplePagesDialog(new ArrayList<>(selectedPageIds));
                selectedPageIds.clear();
            }
            selectedFolderPaths.clear();
        }

        private void openContextMenu(double mouseX, double mouseY, CoreStoragePages.Page page, int pageIndex, String folder) {
            contextMenuOpen = true;
            contextMenuX = (int) mouseX;
            contextMenuY = (int) mouseY;
            contextPage = page;
            contextPageIndex = pageIndex;
            contextFolder = folder;
        }

        private void openPrompt(PromptMode mode, String value) {
            promptMode = mode;
            promptBox = new EditBox(Minecraft.getInstance().font, 0, 0, 160, 16, Component.literal(""));
            promptBox.setValue(value);
            promptBox.setFocused(true);
            contextMenuOpen = false;
        }

        private void closePrompt() {
            promptMode = PromptMode.NONE;
            promptBox = null;
        }

        private void confirmPrompt() {
            if (promptBox == null) return;
            String val = promptBox.getValue().trim();
            if (!val.isEmpty()) {
                switch (promptMode) {
                    case NEW_FOLDER -> createFolder(val);
                    case NEW_SUBFOLDER -> createFolder(promptTargetFolder.isEmpty() ? val : promptTargetFolder + "/" + val);
                    case RENAME_FOLDER -> CoreStorage.getInstance().pageManager.renameFolder(promptTargetFolder, val);
                    case RENAME_PAGE -> {
                        if (promptTargetPage != null) promptTargetPage.setName(val);
                    }
                    default -> {}
                }
                click();
            }
            closePrompt();
        }

        /** A folder only exists while it holds a page, so a new folder starts with one. */
        private void createFolder(String folderName) {
            CoreStorage storage = CoreStorage.getInstance();
            storage.pageManager.notifyFolderCreated(folderName);
            storage.pageManager.addPage("Page " + (storage.pageManager.getPages().size() + 1), folderName);
            screen.rebuildWidgets();
        }

        // ---------------------------------------------------------------- mouse and keys

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!open || mouseY < screen.getHeaderBottomY() || mouseX < DRAWER_X) return false;
            if (mouseX > DRAWER_X + DRAWER_WIDTH) {
                setOpen(false);
                return true;
            }
            if (promptMode != PromptMode.NONE) {
                int px = promptX();
                int btnY = promptY() + 46;
                if (hit(mouseX, mouseY, px + 10, btnY, 70, 16)) {
                    confirmPrompt();
                } else if (hit(mouseX, mouseY, px + 95, btnY, 70, 16)) {
                    closePrompt();
                } else if (promptBox != null) {
                    promptBox.mouseClicked(mouseX, mouseY, button);
                }
                return true;
            }
            if (contextMenuOpen) {
                List<ContextMenuItem> items = buildContextMenuItems();
                int menuH = items.size() * 18 + 6;
                int my = menuY(menuH);
                if (hit(mouseX, mouseY, menuX(), my, MENU_W, menuH)) {
                    int idx = (int) (mouseY - my - 3) / 18;
                    if (idx >= 0 && idx < items.size()) {
                        items.get(idx).action().run();
                        return true;
                    }
                }
                contextMenuOpen = false;
                return true;
            }
            if (handleHeaderButtonClicks(mouseX, mouseY, button)) {
                clearSearchFocus();
                return true;
            }
            if (searchBox != null) {
                layoutSearchBox();
                if (hit(mouseX, mouseY, DRAWER_X + 8, top() + 24, DRAWER_WIDTH - 16, 16)) {
                    searchBox.setFocused(true);
                    if (button == 1) {
                        searchBox.setValue("");
                    } else {
                        searchBox.mouseClicked(mouseX, mouseY, button);
                    }
                    return true;
                }
                searchBox.setFocused(false);
            }

            int listX = DRAWER_X + 6;
            if (hit(mouseX, mouseY, listX, top() + 44, DRAWER_WIDTH - 12, screen.height - top() - 54)) {
                Row row = rowAt(mouseY);
                if (row != null && row.page() == null) {
                    handleFolderClick(row.node(), listX, mouseX, mouseY, button);
                } else if (row != null) {
                    handlePageClick(row.page(), row.node().depth, listX, mouseX, mouseY, button);
                }
            }
            return true;
        }

        private boolean handleHeaderButtonClicks(double mouseX, double mouseY, int button) {
            if (button != 0) return false;
            int btnY = top() + 6;
            if (hit(mouseX, mouseY, CLOSE_X, btnY, 14, 14)) {
                setOpen(false);
            } else if (hit(mouseX, mouseY, IMPORT_X, btnY, 20, 14)) {
                screen.dialogManager.openImportFolderDialog();
                setOpen(false);
                click();
            } else if (hit(mouseX, mouseY, ADD_PAGE_X, btnY, 20, 14)) {
                CoreStorage.getInstance().pageManager.addPage("Page " + (CoreStorage.getInstance().pageManager.getPages().size() + 1));
                screen.rebuildWidgets();
                click();
            } else if (hit(mouseX, mouseY, ADD_FOLDER_X, btnY, 20, 14)) {
                openPrompt(PromptMode.NEW_FOLDER, "New Folder");
            } else {
                return false;
            }
            return true;
        }

        private void startDrag(String folder, CoreStoragePages.Page page, double mouseX, double mouseY) {
            draggingFolder = folder;
            draggingPage = page;
            dragStartX = mouseX;
            dragStartY = mouseY;
            isDragging = false;
        }

        private void handleFolderClick(FolderTreeNode node, int listX, double mouseX, double mouseY, int button) {
            String folder = node.folderPath;
            TreeItemRef ref = new TreeItemRef(true, folder);
            if (button == 0) {
                int indent = (node.depth - 1) * 10 + 6;
                if (mouseX >= listX + indent && mouseX <= listX + indent + 14) {
                    flip(collapsedFolders, folder);
                    click();
                } else if (Screen.hasControlDown()) {
                    flip(selectedFolderPaths, folder);
                    lastClickedItem = ref;
                    click();
                } else if (Screen.hasShiftDown() && lastClickedItem != null) {
                    selectRange(ref);
                    click();
                } else {
                    if (!selectedFolderPaths.contains(folder)) selectOnly(ref);
                    lastClickedItem = ref;
                    startDrag(folder, null, mouseX, mouseY);
                }
            } else if (button == 1) {
                if (!selectedFolderPaths.contains(folder)) {
                    selectOnly(ref);
                    lastClickedItem = ref;
                }
                openContextMenu(mouseX, mouseY, null, -1, folder);
            }
        }

        private void handlePageClick(IndexedPage ip, int depth, int listX, double mouseX, double mouseY, int button) {
            CoreStoragePages.Page page = ip.page();
            String pageId = page.id;
            int indent = depth * 10 + 6;
            if (button == 0 && mouseX >= listX + indent && mouseX <= listX + indent + 10) {
                if (selectedPageIds.contains(pageId) && selectedPageIds.size() > 1) {
                    togglePinOfSelection();
                } else {
                    page.isPinned = !page.isPinned;
                }
                click();
                return;
            }

            int badgeW = pageBadgeWidth(Minecraft.getInstance().font, page.defaultVoltageTier);
            int badgeX = listX + DRAWER_WIDTH - 18 - badgeW;
            if (mouseX >= badgeX && mouseX <= badgeX + badgeW && (button == 0 || button == 1)) {
                if (button == 0) {
                    cycleTier(screen, page, true);
                } else {
                    screen.dialogManager.openPageSettingsDialog(page);
                }
                click();
                return;
            }

            TreeItemRef ref = new TreeItemRef(false, pageId);
            if (button == 0) {
                if (Screen.hasControlDown()) {
                    flip(selectedPageIds, pageId);
                    lastClickedItem = ref;
                    click();
                } else if (Screen.hasShiftDown() && lastClickedItem != null) {
                    selectRange(ref);
                    click();
                } else {
                    if (!selectedPageIds.contains(pageId)) selectOnly(ref);
                    lastClickedItem = ref;
                    screen.openPage(pageId);
                    click();
                    startDrag(null, page, mouseX, mouseY);
                }
            } else if (button == 1) {
                if (!selectedPageIds.contains(pageId)) {
                    selectOnly(ref);
                    lastClickedItem = ref;
                }
                openContextMenu(mouseX, mouseY, page, ip.index(), null);
            }
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (!open || (draggingPage == null && draggingFolder == null)) return false;
            if (Math.abs(mouseX - dragStartX) > 3 || Math.abs(mouseY - dragStartY) > 3) {
                isDragging = true;
                return true;
            }
            return false;
        }

        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (!open) return false;
            boolean wasInteracting = draggingPage != null || draggingFolder != null;
            int totalSelected = selectedFolderPaths.size() + selectedPageIds.size();
            if (wasInteracting && isDragging) {
                Row row = rowAt(mouseY);
                String target = row != null ? row.node().folderPath : "";
                boolean draggingSelection = draggingFolder != null ? selectedFolderPaths.contains(draggingFolder) : selectedPageIds.contains(draggingPage.id);
                if (totalSelected > 1 && draggingSelection) {
                    for (String f : new ArrayList<>(selectedFolderPaths)) CoreStorage.getInstance().pageManager.moveFolder(f, target);
                    selectedPages().forEach(p -> p.setFolderPath(target));
                } else if (draggingFolder != null) {
                    CoreStorage.getInstance().pageManager.moveFolder(draggingFolder, target);
                } else {
                    draggingPage.setFolderPath(target);
                }
                click();
            } else if (wasInteracting && totalSelected > 1 && !Screen.hasControlDown() && !Screen.hasShiftDown()) {
                // A plain click on part of a multi-selection selects just that item once the mouse is released.
                selectOnly(draggingFolder != null ? new TreeItemRef(true, draggingFolder) : new TreeItemRef(false, draggingPage.id));
            }
            draggingFolder = null;
            draggingPage = null;
            isDragging = false;
            return wasInteracting || isMouseOver(mouseX, mouseY);
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!open || mouseX < DRAWER_X || mouseX > DRAWER_X + DRAWER_WIDTH) return false;
            if (mouseY < screen.getHeaderBottomY() || mouseY > screen.height - 4) return false;
            if (hoveredBadgePage != null) {
                cycleTier(screen, hoveredBadgePage, delta > 0);
                click();
                return true;
            }
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 20.0));
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!open) return false;
            if (keyCode == GLFW.GLFW_KEY_TAB && modifiers == 0) {
                setOpen(false);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                if (promptMode != PromptMode.NONE) {
                    closePrompt();
                } else if (contextMenuOpen) {
                    contextMenuOpen = false;
                } else if (searchBox != null && searchBox.isFocused()) {
                    searchBox.setFocused(false);
                } else {
                    setOpen(false);
                }
                return true;
            }
            boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
            if (promptMode != PromptMode.NONE && promptBox != null) {
                if (enter) confirmPrompt();
                else promptBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            if (searchBox != null && searchBox.isFocused()) {
                if (enter) searchBox.setFocused(false);
                else searchBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!open) return false;
            if (promptMode != PromptMode.NONE && promptBox != null) return promptBox.charTyped(codePoint, modifiers);
            if (searchBox != null && searchBox.isFocused()) {
                searchBox.charTyped(codePoint, modifiers);
                return true;
            }
            return false;
        }

        public void tick() {
            if (!open) return;
            if (searchBox != null) searchBox.tick();
            if (promptBox != null) promptBox.tick();
        }
    }

    /**
     * The tab bar above the board: one tab per open page, with inline renaming, a voltage badge, close buttons,
     * and horizontal scrolling. On a module's page it shows a back link and the parent page's name instead.
     */
    public static class Tabs {
        public static final int TAB_HEIGHT = 18;
        private static final int NAV_W = 16;

        /** One tab as laid out this frame; x is before horizontal scrolling. */
        private record Tab(int index, String name, String prefix, CoreModelTypes.Voltage tier, boolean active, int x, int w) {}

        private final ClientGuiScreen screen;
        private int addPinsButtonX = 0;
        private int addPinsButtonWidth = 0;

        private int editingPageIndex = -1;
        public EditBox renameBox = null;

        private double scrollX = 0;
        private double maxScrollX = 0;
        private boolean isDraggingTabBar = false;
        private double dragStartX = 0;
        private double initialScrollX = 0;

        private long lastClickTime = 0;
        private int lastClickedTabIdx = -1;

        public Tabs(ClientGuiScreen screen) {
            this.screen = screen;
        }

        private int activeIndex() {
            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            if (active == null) return 0;
            List<CoreStoragePages.Page> open = CoreStorage.getInstance().pageManager.getOpenPages();
            for (int i = 0; i < open.size(); i++) {
                if (open.get(i).id.equals(active.id)) return i;
            }
            return 0;
        }

        /** With no open pages a single placeholder tab "Page 1" is shown. */
        private List<Tab> layoutTabs(Font font) {
            List<CoreStoragePages.Page> open = CoreStorage.getInstance().pageManager.getOpenPages();
            int activeIdx = activeIndex();
            int count = Math.max(1, open.size());
            List<Tab> tabs = new ArrayList<>();
            int x = screen.getDynamicLeftMargin();
            for (int i = 0; i < count; i++) {
                CoreStoragePages.Page page = i < open.size() ? open.get(i) : null;
                String name = page != null ? page.name : "Page 1";
                String prefix = page != null ? tabPrefix(page, i == activeIdx) : "";
                CoreModelTypes.Voltage tier = page != null ? page.defaultVoltageTier : null;
                int w = font.width(prefix + name) + badgeWidth(font, tier) + 4 + (count > 1 ? 26 : 16);
                tabs.add(new Tab(i, name, prefix, tier, i == activeIdx, x, w));
                x += w + 3;
            }
            return tabs;
        }

        /** Where the "+" button starts, right after the last tab. */
        private static int endX(List<Tab> tabs) {
            Tab last = tabs.get(tabs.size() - 1);
            return last.x() + last.w() + 3;
        }

        private void updateScroll(List<Tab> tabs) {
            maxScrollX = Math.max(0, endX(tabs) + 16 - screen.width);
            scrollX = Math.max(0, Math.min(maxScrollX, scrollX));
        }

        private static String tabPrefix(CoreStoragePages.Page page, boolean active) {
            if (CompatAe2.Patterns.getInstance().isPageBound(page.id)) return page.isPinned ? "§b⚡§e★ " : "§b⚡ ";
            if (page.isPinned) return active ? "§a★ " : "§e★ ";
            return "";
        }

        private static int badgeWidth(Font font, CoreModelTypes.Voltage tier) {
            return tier != null ? ClientGui.TierLabel.width(tier) : font.width("Auto") + 8;
        }

        private static int badgeX(Font font, Tab tab, int count) {
            return tab.x() + tab.w() - (count > 1 ? 14 : 4) - badgeWidth(font, tab.tier());
        }

        private boolean overBadge(Font font, Tab tab, int count, double virtualMouseX, double mouseY, int tabY) {
            return editingPageIndex != tab.index() && hit(virtualMouseX, mouseY, badgeX(font, tab, count), tabY + 3, badgeWidth(font, tab.tier()), 12);
        }

        /** A module page whose parent is gone is cleaned up instead of being shown. */
        private boolean cleanUpOrphan(CoreStoragePages.Page page) {
            if (!page.parentPageId.isEmpty() && CoreStorage.PageRegistry.resolvePage(page.parentPageId) != null) return false;
            CoreStorage.getInstance().pageManager.cleanupOrphanSubpages();
            screen.rebuildWidgets();
            return true;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            Font font = Minecraft.getInstance().font;
            int tabY = screen.getPageTabY();

            CoreStoragePages.Page activePage = CoreStorage.getInstance().pageManager.getActivePage();
            if (activePage != null && activePage.isModuleSubPage()) {
                if (!cleanUpOrphan(activePage)) renderBreadcrumbBar(graphics, font, activePage, mouseX, mouseY, tabY);
                return;
            }

            List<Tab> tabs = layoutTabs(font);
            updateScroll(tabs);
            int leftMargin = screen.getDynamicLeftMargin();
            boolean hasLeftBtn = maxScrollX > 0 && scrollX > 1;
            boolean hasRightBtn = maxScrollX > 0 && scrollX < maxScrollX - 1;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300.0f);
            RenderSystem.disableDepthTest();
            ClientGui.Scissor.enableScissor(graphics, hasLeftBtn ? leftMargin + NAV_W + 2 : leftMargin - 2, tabY - 2,
                    hasRightBtn ? screen.width - NAV_W - 2 : screen.width, tabY + TAB_HEIGHT + 4);

            graphics.pose().pushPose();
            graphics.pose().translate((float) -scrollX, 0, 0);
            double virtualMouseX = mouseX + scrollX;
            for (Tab tab : tabs) renderTab(graphics, font, tab, tabs.size(), tabY, virtualMouseX, mouseY, partialTicks);

            int addX = endX(tabs);
            boolean addHover = virtualMouseX >= addX && virtualMouseX <= addX + 18 && mouseY >= tabY && mouseY <= tabY + TAB_HEIGHT;
            graphics.fill(addX, tabY, addX + 18, tabY + TAB_HEIGHT, addHover ? ClientGui.Theme.ROW_HOVER : ClientGui.Theme.BAR);
            graphics.drawCenteredString(font, "+", addX + 9, tabY + 5, addHover ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED);
            graphics.pose().popPose();
            graphics.disableScissor();

            if (hasLeftBtn) renderNavButton(graphics, font, leftMargin, tabY, mouseX, mouseY, "«");
            if (hasRightBtn) renderNavButton(graphics, font, screen.width - NAV_W - 2, tabY, mouseX, mouseY, "»");
            graphics.pose().popPose();
        }

        private void renderTab(GuiGraphics graphics, Font font, Tab tab, int count, int tabY, double virtualMouseX, int mouseY, float partialTicks) {
            int x = tab.x();
            int w = tab.w();
            boolean hover = hit(virtualMouseX, mouseY, x, tabY, w, TAB_HEIGHT);
            // Active tab: a raised panel joined to the bar below. Others are flat text.
            if (tab.active()) {
                graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT + 2, ClientGui.Theme.PANEL);
                graphics.fill(x, tabY, x + w, tabY + 1, ClientGui.Theme.LINE);
                graphics.fill(x, tabY, x + 1, tabY + TAB_HEIGHT + 2, ClientGui.Theme.LINE);
                graphics.fill(x + w - 1, tabY, x + w, tabY + TAB_HEIGHT + 2, ClientGui.Theme.LINE);
            } else if (hover) {
                graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT, ClientGui.Theme.ROW_HOVER);
            }

            if (editingPageIndex == tab.index()) {
                if (renameBox != null) {
                    renameBox.setX(x + 16);
                    renameBox.setY(tabY + 1);
                    renameBox.render(graphics, (int) virtualMouseX, mouseY, partialTicks);
                } else {
                    graphics.drawString(font, tab.prefix() + tab.name(), x + 4, tabY + 5, tab.active() ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED, false);
                }
                return;
            }
            graphics.drawString(font, tab.prefix() + tab.name(), x + 4, tabY + 5, tab.active() || hover ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED, false);

            int bx = badgeX(font, tab, count);
            drawTierBadge(graphics, font, tab.tier(), bx, tabY + 3, badgeWidth(font, tab.tier()), overBadge(font, tab, count, virtualMouseX, mouseY, tabY));
            if (count > 1) {
                int closeX = x + w - 12;
                boolean closeHover = hit(virtualMouseX, mouseY, closeX, tabY + 4, 10, 10);
                if (closeHover) ClientGui.Theme.hoverBox(graphics, closeX - 2, tabY + 2, 11, 12);
                graphics.drawString(font, "x", closeX + 1, tabY + 4, closeHover ? ClientGui.Theme.PROBLEM : ClientGui.Theme.FAINT, false);
            }
        }

        private void renderNavButton(GuiGraphics graphics, Font font, int x, int tabY, int mouseX, int mouseY, String label) {
            boolean hover = hit(mouseX, mouseY, x, tabY, NAV_W, TAB_HEIGHT);
            graphics.fill(x, tabY, x + NAV_W, tabY + TAB_HEIGHT, hover ? ClientGui.Theme.ROW_HOVER : ClientGui.Theme.BAR);
            graphics.renderOutline(x, tabY, NAV_W, TAB_HEIGHT, hover ? 0xFF55FF88 : 0xFF353C4D);
            graphics.drawCenteredString(font, label, x + NAV_W / 2, tabY + 5, hover ? 0xFF55FF88 : 0xFF88AA99);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int tabY = screen.getPageTabY();
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) {
                commitRename();
                return false;
            }

            CoreStoragePages.Page activePage = CoreStorage.getInstance().pageManager.getActivePage();
            if (activePage != null && activePage.isModuleSubPage()) {
                return cleanUpOrphan(activePage) || handleBreadcrumbClick(activePage, mouseX, mouseY, button, tabY);
            }

            Font font = Minecraft.getInstance().font;
            List<Tab> tabs = layoutTabs(font);
            updateScroll(tabs);
            int leftMargin = screen.getDynamicLeftMargin();

            if (button == 0 && maxScrollX > 0) {
                boolean left = scrollX > 1 && mouseX <= leftMargin + NAV_W + 2;
                boolean right = scrollX < maxScrollX - 1 && mouseX >= screen.width - NAV_W - 4 && mouseX <= screen.width;
                if (left || right) {
                    commitRename();
                    scrollX = left ? Math.max(0, scrollX - 80) : Math.min(maxScrollX, scrollX + 80);
                    click();
                    return true;
                }
            }

            double virtualMouseX = mouseX + scrollX;
            for (Tab tab : tabs) {
                if (virtualMouseX >= tab.x() && virtualMouseX <= tab.x() + tab.w()) {
                    return handleTabClick(font, tab, tabs.size(), button, virtualMouseX, mouseY, tabY);
                }
            }

            int addX = endX(tabs);
            if (virtualMouseX >= addX && virtualMouseX <= addX + 18 && button == 0) return handleAddPageClick();

            if (maxScrollX > 0 && mouseX <= addX + 38 && (button == 0 || button == 2)) {
                commitRename();
                resetCanvasInteraction();
                isDraggingTabBar = true;
                dragStartX = mouseX;
                initialScrollX = scrollX;
                return true;
            }

            commitRename();
            return false;
        }

        private boolean handleTabClick(Font font, Tab tab, int count, int button, double virtualMouseX, double mouseY, int tabY) {
            int index = tab.index();
            List<CoreStoragePages.Page> open = CoreStorage.getInstance().pageManager.getOpenPages();
            boolean closeClicked = open.size() > 1 && button == 0
                    && virtualMouseX >= tab.x() + tab.w() - 14 && virtualMouseX <= tab.x() + tab.w() - 2;
            if (closeClicked || button == 2) return handleCloseTabClick(index, tab.name());

            CoreStoragePages.Page page = index < open.size() ? open.get(index) : null;
            if (overBadge(font, tab, count, virtualMouseX, mouseY, tabY)) {
                if (page == null || (button != 0 && button != 1)) return false;
                if (button == 0) {
                    cycleTier(screen, page, true);
                } else {
                    performTabSwitch(index);
                    screen.dialogManager.openPageSettingsDialog(page);
                }
                click();
                return true;
            }

            if (button == 1 && page != null) {
                if (Screen.hasShiftDown()) {
                    screen.dialogManager.openTemplateCloneDialog(page);
                    return true;
                }
                performTabSwitch(index);
                screen.dialogManager.openPageSettingsDialog(page);
                click();
                return true;
            }

            if (button != 0) return true;
            long now = System.currentTimeMillis();
            if (now - lastClickTime < 350 && lastClickedTabIdx == index) {
                startRename(index, tab.name(), tab.x() + 16, tabY + 1, font.width(tab.prefix() + tab.name()) + 10);
                lastClickTime = 0;
                lastClickedTabIdx = -1;
                return true;
            }
            lastClickTime = now;
            lastClickedTabIdx = index;
            commitRename();
            return performTabSwitch(index);
        }

        /** Closes the page tab in use, as its x does (Ctrl+W). The last open tab stays. */
        public boolean closeActiveTab() {
            CoreStorage bm = CoreStorage.getInstance();
            List<CoreStoragePages.Page> open = bm.pageManager.getOpenPages();
            int index = open.indexOf(bm.pageManager.getActivePage());
            if (index < 0 || open.size() < 2) return false;
            return handleCloseTabClick(index, open.get(index).name);
        }

        private boolean handleCloseTabClick(int index, String pageName) {
            commitRename();
            CoreStorage bm = CoreStorage.getInstance();
            List<CoreStoragePages.Page> open = bm.pageManager.getOpenPages();
            if (index >= open.size()) return false;
            CoreStoragePages.Page target = open.get(index);

            if (Screen.hasShiftDown()) {
                int actualPageIndex = bm.pageManager.getPages().indexOf(target);
                if (actualPageIndex >= 0) screen.dialogManager.openDeletePageDialog(actualPageIndex, pageName);
                return true;
            }

            resetCanvasInteraction();
            bm.pageManager.closeTab(target.id);
            applyView(bm.pageManager.getActivePage());
            screen.rebuildWidgets();
            click();
            return true;
        }

        private void applyView(CoreStoragePages.Page page) {
            if (page == null) return;
            screen.setPanX(page.panX);
            screen.setPanY(page.panY);
            screen.setZoom(page.zoom);
        }

        private void resetCanvasInteraction() {
            screen.canvasHandler.stateMachine.returnToIdle();
            screen.canvasHandler.ctx.wires.cancelWireDrag();
        }

        private boolean performTabSwitch(int index) {
            resetCanvasInteraction();
            if (ClientTutorial.INSTANCE.active && index != activeIndex()) {
                screen.dialogManager.openTutorialExitDialog(index);
                return true;
            }
            List<CoreStoragePages.Page> open = CoreStorage.getInstance().pageManager.getOpenPages();
            if (index < open.size()) {
                CoreStoragePages.Page target = open.get(index);
                CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
                if (active == null || !target.id.equals(active.id)) {
                    screen.openPage(target.id);
                    click();
                }
            }
            return true;
        }

        private boolean handleAddPageClick() {
            commitRename();
            resetCanvasInteraction();
            CoreStorage bm = CoreStorage.getInstance();
            CoreStoragePages.Page cur = bm.pageManager.getActivePage();
            if (cur != null) {
                cur.panX = screen.panX;
                cur.panY = screen.panY;
                cur.setZoom(screen.zoom);
            }
            bm.pageManager.addPage("Page " + (bm.pageManager.getPages().size() + 1));
            applyView(bm.pageManager.getActivePage());
            screen.rebuildWidgets();
            click();
            return true;
        }

        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (!isDraggingTabBar) return false;
            isDraggingTabBar = false;
            return true;
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (!isDraggingTabBar || maxScrollX <= 0) return false;
            scrollX = Math.max(0, Math.min(maxScrollX, initialScrollX + dragStartX - mouseX));
            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            int tabY = screen.getPageTabY();
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) return false;
            CoreStoragePages.Page page = hoveredBadgePage(mouseX, mouseY);
            if (page != null) {
                cycleTier(screen, page, delta > 0);
                click();
                return true;
            }
            if (maxScrollX > 0) {
                commitRename();
                scrollX = Math.max(0, Math.min(maxScrollX, scrollX - delta * 30));
                return true;
            }
            return false;
        }

        public boolean isEditing() {
            return editingPageIndex >= 0 && renameBox != null;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!isEditing()) return false;
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                commitRename();
            } else if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                editingPageIndex = -1;
                renameBox = null;
            } else {
                renameBox.keyPressed(keyCode, scanCode, modifiers);
            }
            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            return isEditing() && renameBox.charTyped(codePoint, modifiers);
        }

        private void startRename(int index, String currentName, int x, int y, int width) {
            screen.pageBrowserDrawer.clearSearchFocus();
            editingPageIndex = index;
            renameBox = new EditBox(Minecraft.getInstance().font, x, y, Math.max(width, 70), 16, Component.literal(""));
            renameBox.setValue(currentName);
            renameBox.setFocused(true);
        }

        private void commitRename() {
            if (!isEditing()) return;
            String newName = renameBox.getValue().trim();
            int pageIdx = editingPageIndex;
            editingPageIndex = -1;
            renameBox = null;

            if (!newName.isEmpty()) {
                CoreStorage bm = CoreStorage.getInstance();
                List<CoreStoragePages.Page> open = bm.pageManager.getOpenPages();
                if (pageIdx < open.size()) {
                    int actualIndex = bm.pageManager.getPages().indexOf(open.get(pageIdx));
                    if (actualIndex >= 0) bm.pageManager.renamePage(actualIndex, newName);
                }
            }
            screen.rebuildWidgets();
        }

        // ---------------------------------------------------------------- module page bar

        private static String backLabel() {
            return "⮌ " + Component.translatable("gui.gtcalcboard.subpage.back").getString();
        }

        private static String parentText(CoreStoragePages.Page activePage) {
            String name = "";
            if (!activePage.parentPageId.isEmpty()) {
                CoreStoragePages.Page parent = CoreStorage.PageRegistry.resolvePage(activePage.parentPageId);
                if (parent != null) name = parent.name;
            }
            return (name.isEmpty() ? "Main" : name) + "  >  ";
        }

        private void renderBreadcrumbBar(GuiGraphics graphics, Font font, CoreStoragePages.Page activePage, int mouseX, int mouseY, int tabY) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300.0f);
            RenderSystem.disableDepthTest();

            int curX = screen.getDynamicLeftMargin();
            String backLabel = backLabel();
            int backW = font.width(backLabel) + 10;
            boolean backHover = hit(mouseX, mouseY, curX, tabY, backW, TAB_HEIGHT);
            graphics.fill(curX, tabY, curX + backW, tabY + TAB_HEIGHT, backHover ? 0xFF2A364C : 0xFF1C2230);
            graphics.renderOutline(curX, tabY, backW, TAB_HEIGHT, backHover ? 0xFF5588DD : 0xFF353C4D);
            graphics.drawString(font, backLabel, curX + 5, tabY + 5, backHover ? 0xFF93C5FD : 0xFF60A5FA, false);

            curX += backW + 8;
            String parentText = parentText(activePage);
            int parentW = font.width(parentText);
            boolean parentHover = hit(mouseX, mouseY, curX, tabY, parentW, TAB_HEIGHT);
            if (parentHover) graphics.fill(curX, tabY + 14, curX + parentW, tabY + 15, 0xFF55FF88);
            graphics.drawString(font, parentText, curX, tabY + 5, parentHover ? 0xFF55FF88 : 0xFFAAAAAA, false);

            curX += parentW;
            String modName = "📦 " + activePage.name;
            graphics.drawString(font, modName, curX, tabY + 5, 0xFFE0E7FF, false);

            String label = "⇄ " + Component.translatable("gui.gtcalcboard.menu.add_module_pins").getString();
            int x = curX + font.width(modName) + 10;
            addPinsButtonX = x;
            addPinsButtonWidth = font.width(label) + 10;
            boolean hover = isAddPinsButtonHovered(mouseX, mouseY, tabY);
            graphics.fill(x, tabY, x + addPinsButtonWidth, tabY + TAB_HEIGHT, hover ? 0xFF1F4D3A : 0xFF16352A);
            graphics.renderOutline(x, tabY, addPinsButtonWidth, TAB_HEIGHT, hover ? 0xFF34D399 : 0xFF10B981);
            graphics.drawString(font, label, x + 5, tabY + 5, hover ? 0xFFFFFFFF : 0xFFA7F3D0, false);

            graphics.pose().popPose();
        }

        private boolean isAddPinsButtonHovered(double mouseX, double mouseY, int y) {
            return addPinsButtonWidth > 0 && hit(mouseX, mouseY, addPinsButtonX, y, addPinsButtonWidth, TAB_HEIGHT);
        }

        private boolean handleBreadcrumbClick(CoreStoragePages.Page activePage, double mouseX, double mouseY, int button, int tabY) {
            if (button != 0) return false;
            if (isAddPinsButtonHovered(mouseX, mouseY, tabY)) {
                screen.actionHandler.addMissingModulePins();
                click();
                return true;
            }
            // The back link and the parent's name both go back to the parent page.
            Font font = Minecraft.getInstance().font;
            int backX = screen.getDynamicLeftMargin();
            int backW = font.width(backLabel()) + 10;
            int parentX = backX + backW + 8;
            if ((mouseX >= backX && mouseX <= backX + backW)
                    || (mouseX >= parentX && mouseX <= parentX + font.width(parentText(activePage)))) {
                screen.returnToParentPage();
                return true;
            }
            return false;
        }

        private CoreStoragePages.Page hoveredBadgePage(double mouseX, double mouseY) {
            int tabY = screen.getPageTabY();
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) return null;
            Font font = Minecraft.getInstance().font;
            List<Tab> tabs = layoutTabs(font);
            List<CoreStoragePages.Page> open = CoreStorage.getInstance().pageManager.getOpenPages();
            for (Tab tab : tabs) {
                if (overBadge(font, tab, tabs.size(), mouseX + scrollX, mouseY, tabY)) {
                    return tab.index() < open.size() ? open.get(tab.index()) : null;
                }
            }
            return null;
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            CoreStoragePages.Page page = hoveredBadgePage(mouseX, mouseY);
            if (page != null) renderTierTooltip(graphics, font, page, mouseX, mouseY, screen);
        }
    }
}
