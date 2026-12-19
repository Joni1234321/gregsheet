package com.gtceu.calcboard;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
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
        String tierText = tier != null ? tier.name : "Auto";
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

    /**
     * The Pages tab of the left dock ({@link ClientGuiDock}): a folder tree with search, multi-select, drag and drop,
     * a right-click menu, and New Page / New Folder buttons at the bottom.
     */
    public static class Browser {
        private static final int PAGE_H = 20;
        private static final int FOLDER_H = 16;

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

        private record TreeItemRef(boolean isFolder, String idOrPath) {}
        private record IndexedPage(int index, CoreStoragePages.Page page) {}
        /** A visible tree row: a folder (page == null) or a page inside {@code node}, {@code y} pixels below the list top. */
        private record Row(FolderTreeNode node, IndexedPage page, int y) {
            int height() {
                return page == null ? FOLDER_H : PAGE_H;
            }
        }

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
        private final ClientDialog.Kit kit = new ClientDialog.Kit();
        private final ClientGuiDock.Menu menu = new ClientGuiDock.Menu();
        private final Set<String> collapsedFolders;
        private final Set<String> selectedPageIds = new LinkedHashSet<>();
        private final Set<String> selectedFolderPaths = new LinkedHashSet<>();
        private final EditBox searchBox;
        /** Where the dock last drew this tab. */
        private int x, top, w, bottom;
        private double scrollY = 0;
        private double maxScrollY = 0;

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
            this.searchBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.browser.search_hint"), 64);
            searchBox.setResponder(query -> scrollY = 0);
        }

        /** The dock switched to another tab or folded. */
        public void onHidden() {
            searchBox.setFocused(false);
            menu.clear();
            closePrompt();
            draggingFolder = null;
            draggingPage = null;
            isDragging = false;
        }

        public EditBox getFocusedEditBox() {
            if (promptBox != null && promptBox.isFocused()) return promptBox;
            return searchBox.isFocused() ? searchBox : null;
        }

        public void clearSearchFocus() {
            searchBox.setFocused(false);
        }

        public void onPageDeleted(String pageId) {
            if (pageId == null) return;
            selectedPageIds.remove(pageId);
            if (lastClickedItem != null && !lastClickedItem.isFolder() && pageId.equals(lastClickedItem.idOrPath())) {
                lastClickedItem = null;
            }
        }

        public void onMultiplePagesDeleted(Collection<String> pageIds) {
            if (pageIds != null) pageIds.forEach(this::onPageDeleted);
        }

        private boolean inArea(double mouseX, double mouseY) {
            return hit(mouseX, mouseY, x, top, w, bottom - top);
        }

        private int listTop() {
            return top + 24;
        }

        private int listBottom() {
            return bottom - 24;
        }

        private boolean inList(double mouseX, double mouseY) {
            return hit(mouseX, mouseY, x, listTop(), w, listBottom() - listTop());
        }

        private String searchQuery() {
            return searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        }

        private static int pageBadgeWidth(Font font, CoreModelTypes.Voltage tier) {
            return tier != null ? ClientGui.TierLabel.width(tier) : font.width("Auto") + 8;
        }

        private int badgeX(Font font, CoreStoragePages.Page page) {
            return x + w - 8 - pageBadgeWidth(font, page.defaultVoltageTier);
        }

        private static int indent(int depth) {
            return depth * 10 + 6;
        }

        // ---------------------------------------------------------------- tree

        private static FolderTreeNode buildFolderTree(String query) {
            FolderTreeNode root = new FolderTreeNode("", "", 0);
            List<CoreStoragePages.Page> pages = CoreStorage.getInstance().pageManager.getPages();
            for (int i = 0; i < pages.size(); i++) {
                CoreStoragePages.Page p = pages.get(i);
                String f = p.isModuleSubPage()
                        ? Component.translatable("gui.gtcalcboard.subpage.module_section").getString()
                        : (p.folderPath != null ? p.folderPath.trim() : "");
                if (!query.isEmpty() && !p.name.toLowerCase(Locale.ROOT).contains(query) && !f.toLowerCase(Locale.ROOT).contains(query)) continue;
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
                y += FOLDER_H + 2;
                if (collapsedFolders.contains(node.folderPath) && query.isEmpty()) return y;
            }
            for (FolderTreeNode sub : node.subFolders.values()) y = addRows(sub, query, rows, y);
            for (IndexedPage ip : node.directPages) {
                rows.add(new Row(node, ip, y));
                y += PAGE_H + 2;
            }
            return y;
        }

        private List<Row> visibleRows() {
            String query = searchQuery();
            List<Row> rows = new ArrayList<>();
            addRows(buildFolderTree(query), query, rows, 0);
            return rows;
        }

        private int rowsTop() {
            return listTop() + 2 - (int) scrollY;
        }

        private Row rowAt(double mouseY) {
            int baseY = rowsTop();
            for (Row row : visibleRows()) {
                int y = baseY + row.y();
                if (mouseY >= y && mouseY <= y + row.height()) return row;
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

        // ---------------------------------------------------------------- drawing

        /** Draws the tab in the dock's content area: x, top and width w, down to bottom. */
        public void render(GuiGraphics graphics, int x, int top, int w, int bottom, int mouseX, int mouseY, float partialTicks) {
            this.x = x;
            this.top = top;
            this.w = w;
            this.bottom = bottom;
            hoveredBadgePage = null;
            Font font = Minecraft.getInstance().font;
            boolean busy = menu.open || promptMode != PromptMode.NONE;
            int mx = busy ? -1 : mouseX;
            int my = busy ? -1 : mouseY;
            kit.begin(graphics, mx, my);

            ClientGuiDock.field(graphics, searchBox, x + 6, top + 4, w - 12, 16, mouseX, mouseY, partialTicks);
            renderTree(graphics, font, mx, my);
            int half = (w - 15) / 2;
            kit.button(text("gui.gtcalcboard.browser.new_page"), x + 6, bottom - 20, half, 16, screen.pageTabBar::addPage);
            kit.button(text("gui.gtcalcboard.browser.new_folder"), x + 9 + half, bottom - 20, w - 15 - half, 16,
                    () -> openPrompt(PromptMode.NEW_FOLDER, text("gui.gtcalcboard.browser.new_folder")));

            renderDragGhost(graphics, font, mouseX, mouseY);
            menu.render(graphics, font, mouseX, mouseY);
            renderPrompt(graphics, font, mouseX, mouseY, partialTicks);
        }

        private static String text(String key) {
            return Component.translatable(key).getString();
        }

        private void renderTree(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            int listTop = listTop();
            int listBottom = listBottom();
            ClientGui.Scissor.enableScissor(graphics, x, listTop, x + w, listBottom);

            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            String activePageId = active != null ? active.id : "";
            String query = searchQuery();
            List<Row> rows = new ArrayList<>();
            int contentH = addRows(buildFolderTree(query), query, rows, 0);
            int baseY = rowsTop();
            boolean inList = inList(mouseX, mouseY);
            for (Row row : rows) {
                int y = baseY + row.y();
                if (y + row.height() < listTop || y > listBottom) continue;
                boolean hover = inList && mouseY >= y && mouseY <= y + row.height();
                if (row.page() == null) {
                    renderFolderRow(graphics, font, row.node(), y, hover);
                } else {
                    renderPageRow(graphics, font, row.page().page(), row.node().depth, activePageId, y, hover, mouseX, mouseY);
                }
            }
            maxScrollY = Math.max(0, contentH + 4 - (listBottom - listTop));
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY));
            graphics.disableScissor();

            if (rows.isEmpty()) {
                graphics.drawString(font, text("gui.gtcalcboard.none"), x + 10, listTop + 6, ClientGui.Theme.FAINT, false);
            }
        }

        private void rowBackground(GuiGraphics graphics, int y, int h, boolean selected, boolean hover) {
            if (selected) graphics.fill(x + 2, y, x + w - 2, y + h, ClientGui.Theme.CARD_LINE);
            else if (hover) ClientGui.Theme.hoverBox(graphics, x + 2, y, w - 4, h);
        }

        private void renderFolderRow(GuiGraphics graphics, Font font, FolderTreeNode node, int y, boolean hover) {
            rowBackground(graphics, y, FOLDER_H, selectedFolderPaths.contains(node.folderPath), hover);
            int tx = x + indent(node.depth - 1);
            graphics.drawString(font, collapsedFolders.contains(node.folderPath) ? "▶" : "▼", tx, y + 4, ClientGui.Theme.FAINT, false);
            String name = font.plainSubstrByWidth(node.simpleName, Math.max(10, x + w - 30 - tx));
            graphics.drawString(font, name, tx + 10, y + 4, ClientGui.Theme.TEXT, false);
            graphics.drawString(font, String.valueOf(node.totalPageCount()), tx + 14 + font.width(name), y + 4, ClientGui.Theme.FAINT, false);
        }

        private void renderPageRow(GuiGraphics graphics, Font font, CoreStoragePages.Page page, int depth, String activePageId,
                                   int y, boolean hover, int mouseX, int mouseY) {
            boolean isActive = activePageId.equals(page.id);
            rowBackground(graphics, y, PAGE_H, selectedPageIds.contains(page.id), hover);
            if (isActive) graphics.fill(x + 2, y, x + 4, y + PAGE_H, ClientGui.Theme.SELECTED);
            int ix = x + indent(depth);

            // The star pins the page to the tab bar; it shows on hover, and always once pinned.
            boolean pinHover = hover && hit(mouseX, mouseY, ix - 2, y + 3, 11, 14);
            if (page.isPinned || hover) {
                graphics.drawString(font, "★", ix, y + 6, page.isPinned ? ClientGui.Theme.TEXT : pinHover ? ClientGui.Theme.MUTED : ClientGui.Theme.FAINT, false);
            }
            ItemStack icon = page.getEffectiveRepresentativeIcon();
            if (!icon.isEmpty()) graphics.renderItem(icon, ix + 12, y + 2);

            int badgeX = badgeX(font, page);
            boolean badgeHover = hover && hit(mouseX, mouseY, badgeX, y + 4, pageBadgeWidth(font, page.defaultVoltageTier), 12);
            drawTierBadge(graphics, font, page.defaultVoltageTier, badgeX, y + 4, pageBadgeWidth(font, page.defaultVoltageTier), badgeHover);
            if (badgeHover) hoveredBadgePage = page;

            int nameX = ix + 30;
            if (CompatAe2.Patterns.getInstance().isPageBound(page.id) && !page.name.startsWith("[AE2]")) {
                graphics.drawString(font, "AE2", nameX, y + 6, ClientGui.Theme.INPUT, false);
                nameX += font.width("AE2 ");
            }
            String name = font.plainSubstrByWidth(page.name, Math.max(10, badgeX - nameX - 4));
            graphics.drawString(font, name, nameX, y + 6, isActive || hover ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED, false);
        }

        private void renderDragGhost(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!isDragging || (draggingPage == null && draggingFolder == null)) return;
            int total = selectedFolderPaths.size() + selectedPageIds.size();
            boolean folder = draggingFolder != null;
            String name = folder ? draggingFolder.substring(draggingFolder.lastIndexOf('/') + 1) : draggingPage.name;
            boolean multi = total > 1 && (folder ? selectedFolderPaths.contains(draggingFolder) : selectedPageIds.contains(draggingPage.id));
            String ghost = multi ? Component.translatable("gui.gtcalcboard.browser.drag_multiple_ghost", name, total - 1, total).getString() : name;
            int gw = font.width(ghost) + 12;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 420.0f);
            graphics.fill(mouseX + 4, mouseY + 4, mouseX + 4 + gw, mouseY + 20, ClientGui.Theme.PANEL);
            graphics.renderOutline(mouseX + 4, mouseY + 4, gw, 16, ClientGui.Theme.HOVER_LINE);
            graphics.drawString(font, ghost, mouseX + 10, mouseY + 8, ClientGui.Theme.TEXT, false);
            graphics.pose().popPose();
        }

        /** The name box for a new or renamed page or folder, over the middle of the tab. */
        private void renderPrompt(GuiGraphics graphics, Font font, int mouseX, int mouseY, float partialTicks) {
            if (promptMode == PromptMode.NONE) return;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 420.0f);
            graphics.fill(x, top, x + w, bottom, ClientGui.Theme.alpha(ClientGui.Theme.BAR, 0xCC));
            int pw = w - 16, px = x + 8, py = promptY();
            kit.begin(graphics, mouseX, mouseY);
            kit.panel(px, py, pw, 66);
            kit.text(text(promptMode.titleKey), px + 8, py + 7, ClientGui.Theme.TEXT);
            ClientGuiDock.field(graphics, promptBox, px + 8, py + 20, pw - 16, 16, mouseX, mouseY, partialTicks);
            int bw = (pw - 20) / 2;
            kit.button(text("gui.gtcalcboard.dialog.btn_cancel"), px + 8, py + 42, bw, 16, this::closePrompt);
            kit.button(text("gui.gtcalcboard.dialog.btn_ok"), px + pw - 8 - bw, py + 42, bw, 16, ClientDialog.Kit.Style.PRIMARY, this::confirmPrompt);
            graphics.pose().popPose();
        }

        private int promptY() {
            return top + (bottom - top - 66) / 3;
        }

        // ---------------------------------------------------------------- right-click menu and name box

        private void openMenu(double mouseX, double mouseY) {
            menu.openAt(mouseX, mouseY, x + 4, x + w - 4, bottom - 4);
        }

        private void openPageMenu(double mouseX, double mouseY, IndexedPage ip) {
            CoreStoragePages.Page page = ip.page();
            menu.clear();
            if (selectedFolderPaths.size() + selectedPageIds.size() > 1) {
                addSelectionItems();
            } else {
                menu.add(text(page.isPinned ? "gui.gtcalcboard.browser.unpin" : "gui.gtcalcboard.browser.pin"), () -> page.isPinned = !page.isPinned)
                        .add(text("gui.gtcalcboard.browser.rename_page"), () -> {
                            promptTargetPage = page;
                            openPrompt(PromptMode.RENAME_PAGE, page.name);
                        })
                        .add(text("gui.gtcalcboard.browser.clone_recipe"), () -> screen.dialogManager.openTemplateCloneDialog(page))
                        .add(text("gui.gtcalcboard.browser.page_settings"), () -> {
                            screen.openPage(page.id);
                            screen.dialogManager.openPageSettingsDialog(page);
                        })
                        .addDanger(text("gui.gtcalcboard.browser.delete_page"), () -> screen.dialogManager.openDeletePageDialog(ip.index(), page.name));
            }
            openMenu(mouseX, mouseY);
        }

        private void openFolderMenu(double mouseX, double mouseY, String folder) {
            menu.clear();
            if (selectedFolderPaths.size() + selectedPageIds.size() > 1) {
                addSelectionItems();
            } else {
                menu.add(text("gui.gtcalcboard.browser.new_subfolder"), () -> {
                            promptTargetFolder = folder;
                            openPrompt(PromptMode.NEW_SUBFOLDER, text("gui.gtcalcboard.browser.new_subfolder"));
                        })
                        .add(text("gui.gtcalcboard.browser.export_folder"), () -> screen.dialogManager.openExportFolderDialog(folder))
                        .add(text("gui.gtcalcboard.browser.rename_folder"), () -> {
                            promptTargetFolder = folder;
                            openPrompt(PromptMode.RENAME_FOLDER, folder);
                        })
                        .addDanger(text("gui.gtcalcboard.browser.delete_folder"), () -> {
                            CoreStorage.getInstance().pageManager.deleteFolder(folder);
                            selectedFolderPaths.remove(folder);
                        });
            }
            openMenu(mouseX, mouseY);
        }

        /** Right-click on the empty part of the list. */
        private void openListMenu(double mouseX, double mouseY) {
            menu.clear()
                    .add(text("gui.gtcalcboard.browser.new_page"), screen.pageTabBar::addPage)
                    .add(text("gui.gtcalcboard.browser.new_folder"), () -> openPrompt(PromptMode.NEW_FOLDER, text("gui.gtcalcboard.browser.new_folder")))
                    .add(text("gui.gtcalcboard.browser.import_folder"), screen.dialogManager::openImportFolderDialog);
            openMenu(mouseX, mouseY);
        }

        private void addSelectionItems() {
            int total = selectedFolderPaths.size() + selectedPageIds.size();
            if (!selectedPageIds.isEmpty()) {
                List<CoreStoragePages.Page> pages = selectedPages();
                boolean anyPinned = pages.stream().anyMatch(p -> p.isPinned);
                menu.add(Component.translatable(anyPinned ? "gui.gtcalcboard.browser.unpin_multiple_pages" : "gui.gtcalcboard.browser.pin_multiple_pages",
                        pages.size()).getString(), this::togglePinOfSelection);
            }
            menu.addDanger(Component.translatable("gui.gtcalcboard.browser.delete_multiple_pages", total).getString(), this::deleteSelectedItems);
        }

        private void deleteSelectedItems() {
            for (String f : new ArrayList<>(selectedFolderPaths)) CoreStorage.getInstance().pageManager.deleteFolder(f);
            if (!selectedPageIds.isEmpty()) {
                screen.dialogManager.openDeleteMultiplePagesDialog(new ArrayList<>(selectedPageIds));
                selectedPageIds.clear();
            }
            selectedFolderPaths.clear();
        }

        private void openPrompt(PromptMode mode, String value) {
            promptMode = mode;
            promptBox = ClientGuiDock.newField(Component.empty(), 64);
            promptBox.setValue(value);
            promptBox.setFocused(true);
            searchBox.setFocused(false);
        }

        private void closePrompt() {
            promptMode = PromptMode.NONE;
            promptBox = null;
        }

        private void confirmPrompt() {
            String val = promptBox.getValue().trim();
            if (!val.isEmpty()) {
                switch (promptMode) {
                    case NEW_FOLDER -> createFolder(val);
                    case NEW_SUBFOLDER -> createFolder(promptTargetFolder + "/" + val);
                    case RENAME_FOLDER -> CoreStorage.getInstance().pageManager.renameFolder(promptTargetFolder, val);
                    case RENAME_PAGE -> promptTargetPage.setName(val);
                    default -> {}
                }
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

        /** Takes clicks inside the tab's content, and any click while the menu or name box is open. */
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (promptMode != PromptMode.NONE) {
                if (!inArea(mouseX, mouseY)) {
                    closePrompt();
                    return false;
                }
                if (button == 0 && !kit.click(mouseX, mouseY)) promptBox.mouseClicked(mouseX, mouseY, button);
                if (promptBox != null) promptBox.setFocused(true);
                return true;
            }
            if (menu.mouseClicked(mouseX, mouseY)) return true;
            if (!inArea(mouseX, mouseY)) {
                searchBox.setFocused(false);
                return false;
            }
            if (button == 0 && kit.click(mouseX, mouseY)) {
                searchBox.setFocused(false);
                return true;
            }
            if (hit(mouseX, mouseY, x + 6, top + 4, w - 12, 16)) {
                if (button == 1) searchBox.setValue("");
                else searchBox.mouseClicked(mouseX, mouseY, button);
                searchBox.setFocused(true);
                return true;
            }
            searchBox.setFocused(false);

            if (inList(mouseX, mouseY)) {
                Row row = rowAt(mouseY);
                if (row != null && row.page() == null) {
                    handleFolderClick(row.node(), mouseX, mouseY, button);
                } else if (row != null) {
                    handlePageClick(row.page(), row.node().depth, mouseX, mouseY, button);
                } else if (button == 1) {
                    openListMenu(mouseX, mouseY);
                }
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

        private void handleFolderClick(FolderTreeNode node, double mouseX, double mouseY, int button) {
            String folder = node.folderPath;
            TreeItemRef ref = new TreeItemRef(true, folder);
            if (button == 0) {
                if (Screen.hasControlDown()) {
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
                openFolderMenu(mouseX, mouseY, folder);
            }
        }

        private void handlePageClick(IndexedPage ip, int depth, double mouseX, double mouseY, int button) {
            CoreStoragePages.Page page = ip.page();
            String pageId = page.id;
            int ix = x + indent(depth);
            if (button == 0 && mouseX >= ix - 2 && mouseX <= ix + 9) {
                if (selectedPageIds.contains(pageId) && selectedPageIds.size() > 1) {
                    togglePinOfSelection();
                } else {
                    page.isPinned = !page.isPinned;
                }
                click();
                return;
            }

            Font font = Minecraft.getInstance().font;
            int badgeX = badgeX(font, page);
            if (mouseX >= badgeX && mouseX <= badgeX + pageBadgeWidth(font, page.defaultVoltageTier) && (button == 0 || button == 1)) {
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
                openPageMenu(mouseX, mouseY, ip);
            }
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (draggingPage == null && draggingFolder == null) return false;
            if (Math.abs(mouseX - dragStartX) > 3 || Math.abs(mouseY - dragStartY) > 3) isDragging = true;
            return true;
        }

        /** Drops a dragged selection into the folder under the mouse, or at the top level. */
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            boolean wasInteracting = draggingPage != null || draggingFolder != null;
            if (!wasInteracting) return false;
            int totalSelected = selectedFolderPaths.size() + selectedPageIds.size();
            if (isDragging && inList(mouseX, mouseY)) {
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
            } else if (!isDragging && !Screen.hasControlDown() && !Screen.hasShiftDown()) {
                // A plain click selects just that row once the mouse is released, and folds or unfolds a folder.
                selectOnly(draggingFolder != null ? new TreeItemRef(true, draggingFolder) : new TreeItemRef(false, draggingPage.id));
                if (draggingFolder != null) {
                    flip(collapsedFolders, draggingFolder);
                    click();
                }
            }
            draggingFolder = null;
            draggingPage = null;
            isDragging = false;
            return true;
        }

        public void mouseScrolled(double mouseX, double mouseY, double delta) {
            if (hoveredBadgePage != null) {
                cycleTier(screen, hoveredBadgePage, delta > 0);
                click();
                return;
            }
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 20.0));
        }

        /** Takes keys only while the menu, the name box or the search box has them. */
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
            if (promptMode != PromptMode.NONE) {
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) closePrompt();
                else if (enter) confirmPrompt();
                else promptBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            if (menu.open && keyCode == GLFW.GLFW_KEY_ESCAPE) {
                menu.open = false;
                return true;
            }
            if (searchBox.isFocused()) {
                if (enter || keyCode == GLFW.GLFW_KEY_ESCAPE) searchBox.setFocused(false);
                else searchBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (promptMode != PromptMode.NONE) return promptBox.charTyped(codePoint, modifiers);
            return searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers);
        }

        public void tick() {
            searchBox.tick();
            if (promptBox != null) promptBox.tick();
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (hoveredBadgePage != null) renderTierTooltip(graphics, font, hoveredBadgePage, mouseX, mouseY, screen);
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
        private record Tab(int index, String name, boolean ae2, boolean pinned, CoreModelTypes.Voltage tier, boolean active, int x, int w) {}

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
                boolean ae2 = page != null && CompatAe2.Patterns.getInstance().isPageBound(page.id);
                boolean pinned = page != null && page.isPinned;
                CoreModelTypes.Voltage tier = page != null ? page.defaultVoltageTier : null;
                Tab tab = new Tab(i, name, ae2, pinned, tier, i == activeIdx, x, 0);
                int w = nameWidth(font, tab) + badgeWidth(font, tier) + 4 + (count > 1 ? 26 : 16);
                tabs.add(new Tab(i, name, ae2, pinned, tier, i == activeIdx, x, w));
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

        /** Width of the name with its "AE2" and pin marks. */
        private static int nameWidth(Font font, Tab tab) {
            return (tab.ae2() ? font.width("AE2 ") : 0) + (tab.pinned() ? font.width("★ ") : 0) + font.width(tab.name());
        }

        /** The name, after "AE2" for a page tied to an AE2 pattern and a star for a pinned page. */
        private static void drawName(GuiGraphics graphics, Font font, Tab tab, int x, int y, int color) {
            if (tab.ae2()) x = graphics.drawString(font, "AE2 ", x, y, ClientGui.Theme.INPUT, false);
            if (tab.pinned()) x = graphics.drawString(font, "★ ", x, y, ClientGui.Theme.MUTED, false);
            graphics.drawString(font, tab.name(), x, y, color, false);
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
            // Active tab: a raised panel joined to the bar below, amber along its top. Others are flat text.
            if (tab.active()) {
                graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT + 2, ClientGui.Theme.PANEL);
                graphics.fill(x, tabY, x + 1, tabY + TAB_HEIGHT + 2, ClientGui.Theme.LINE);
                graphics.fill(x + w - 1, tabY, x + w, tabY + TAB_HEIGHT + 2, ClientGui.Theme.LINE);
                graphics.fill(x, tabY, x + w, tabY + 2, ClientGui.Theme.SELECTED);
            } else if (hover) {
                graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT, ClientGui.Theme.ROW_HOVER);
            }

            if (editingPageIndex == tab.index() && renameBox != null) {
                ClientGuiDock.field(graphics, renameBox, x + 2, tabY + 2, Math.max(w - 4, 70), TAB_HEIGHT - 3, (int) virtualMouseX, mouseY, partialTicks);
                return;
            }
            drawName(graphics, font, tab, x + 4, tabY + 5, tab.active() || hover ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED);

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
            graphics.renderOutline(x, tabY, NAV_W, TAB_HEIGHT, hover ? ClientGui.Theme.HOVER_LINE : ClientGui.Theme.LINE);
            graphics.drawCenteredString(font, label, x + NAV_W / 2, tabY + 5, hover ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED);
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
            if (virtualMouseX >= addX && virtualMouseX <= addX + 18 && button == 0) {
                addPage();
                return true;
            }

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
                startRename(index, tab.name());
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

        /** A new empty page, opened in a new tab. The view of the page in use is kept. */
        public void addPage() {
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

        private void startRename(int index, String currentName) {
            screen.pageBrowserDrawer.clearSearchFocus();
            editingPageIndex = index;
            renameBox = ClientGuiDock.newField(Component.empty(), 64);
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
            return Component.translatable("gui.gtcalcboard.subpage.back").getString();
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
            graphics.fill(curX, tabY, curX + backW, tabY + TAB_HEIGHT, backHover ? ClientGui.Theme.CARD_LINE : ClientGui.Theme.CARD);
            graphics.renderOutline(curX, tabY, backW, TAB_HEIGHT, backHover ? ClientGui.Theme.HOVER_LINE : ClientGui.Theme.CARD_LINE);
            graphics.drawString(font, backLabel, curX + 5, tabY + 5, ClientGui.Theme.TEXT, false);

            curX += backW + 8;
            String parentText = parentText(activePage);
            int parentW = font.width(parentText);
            boolean parentHover = hit(mouseX, mouseY, curX, tabY, parentW, TAB_HEIGHT);
            if (parentHover) graphics.fill(curX, tabY + 14, curX + parentW, tabY + 15, ClientGui.Theme.TEXT);
            graphics.drawString(font, parentText, curX, tabY + 5, parentHover ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED, false);

            curX += parentW;
            String modName = activePage.name;
            graphics.drawString(font, modName, curX, tabY + 5, ClientGui.Theme.TEXT, false);

            String label = Component.translatable("gui.gtcalcboard.menu.add_module_pins").getString();
            int x = curX + font.width(modName) + 10;
            addPinsButtonX = x;
            addPinsButtonWidth = font.width(label) + 10;
            boolean hover = isAddPinsButtonHovered(mouseX, mouseY, tabY);
            graphics.fill(x, tabY, x + addPinsButtonWidth, tabY + TAB_HEIGHT, hover ? ClientGui.Theme.CARD_LINE : ClientGui.Theme.CARD);
            graphics.renderOutline(x, tabY, addPinsButtonWidth, TAB_HEIGHT, ClientGui.Theme.POWER);
            graphics.drawString(font, label, x + 5, tabY + 5, hover ? ClientGui.Theme.TEXT : ClientGui.Theme.POWER, false);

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
