package com.gtceu.calcboard;

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class ClientGuiPages {
    private ClientGuiPages() {}

    public static class Browser {
        private final ClientGui.ScreenContext screen;
        private boolean open = false;

        private EditBox searchBox;
        private double scrollY = 0;
        private double maxScrollY = 0;

        private boolean contextMenuOpen = false;
        private int contextMenuX = 0;
        private int contextMenuY = 0;
        private ApiStoragePages.Page contextPage = null;
        private int contextPageIndex = -1;
        private String contextFolder = null;

        public enum PromptMode { NONE, NEW_FOLDER, NEW_SUBFOLDER, RENAME_FOLDER, RENAME_PAGE }

        private PromptMode promptMode = PromptMode.NONE;
        private EditBox promptBox = null;
        private String promptTargetFolder = "";
        private ApiStoragePages.Page promptTargetPage = null;

        private final Set<String> collapsedFolders;
        private final Set<String> selectedPageIds = new LinkedHashSet<>();
        private final Set<String> selectedFolderPaths = new LinkedHashSet<>();
        private Tree.TreeItemRef lastClickedItem = null;

        private String draggingFolder = null;
        private ApiStoragePages.Page draggingPage = null;
        private int draggingPageIndex = -1;
        private double dragStartX = 0;
        private double dragStartY = 0;
        private boolean isDragging = false;

        public static final int DRAWER_X = ClientGuiWidgets.ActivityBar.BAR_WIDTH;
        public static final int DRAWER_WIDTH = 230;
        public static final int ITEM_HEIGHT = 20;

        public Browser(ClientGui.ScreenContext screen) {
            this.screen = screen;
            this.collapsedFolders = ApiStorage.getInstance().getCollapsedFolders();
        }

        public boolean isOpen() {
            return open;
        }

        public boolean isMouseOver(double mouseX, double mouseY) {
            if (!open) return false;
            int topY = screen.getHeaderBottomY();
            int drawerH = screen.getScreenHeight() - topY - 4;
            return mouseX >= DRAWER_X && mouseX <= DRAWER_X + DRAWER_WIDTH && mouseY >= topY && mouseY <= topY + drawerH;
        }

        public void setOpen(boolean open) {
            this.open = open;
            if (open) {
                initSearchBox();
                this.contextMenuOpen = false;
                this.promptMode = PromptMode.NONE;
                if (screen.getFavoritesDockWidget() != null) {
                    screen.getFavoritesDockWidget().setExpanded(false);
                    screen.getFavoritesDockWidget().closeFlyout();
                }
                com.gtceu.calcboard.ClientTutorial.getInstance().onFolderBrowserOpened();
            } else {
                this.searchBox = null;
                this.contextMenuOpen = false;
                this.promptMode = PromptMode.NONE;
                this.promptBox = null;
                this.selectedFolderPaths.clear();
                this.selectedPageIds.clear();
                this.lastClickedItem = null;
                this.draggingFolder = null;
                this.draggingPage = null;
                this.isDragging = false;
            }
        }

        public void toggle() {
            setOpen(!this.open);
        }

        private void initSearchBox() {
            Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
            int topY = screen.getHeaderBottomY() + 2;
            this.searchBox = new EditBox(font, DRAWER_X + 8, topY + 24, DRAWER_WIDTH - 16, 16, Component.translatable("gui.gtcalcboard.browser.search_hint"));
            this.searchBox.setHint(Component.translatable("gui.gtcalcboard.browser.search_hint"));
            this.searchBox.setMaxLength(64);
            this.searchBox.setValue("");
            this.searchBox.setResponder(query -> scrollY = 0);
        }

        private ApiStoragePages.Page hoveredBadgePage = null;

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            this.hoveredBadgePage = null;
            BrowserRenderer.render(this, graphics, mouseX, mouseY, partialTicks);
        }

        public ApiStoragePages.Page getHoveredBadgePage() {
            return hoveredBadgePage;
        }

        public void setHoveredBadgePage(ApiStoragePages.Page page) {
            this.hoveredBadgePage = page;
        }

        public ClientGui.ScreenContext getScreen() {
            return screen;
        }

        public EditBox getSearchBox() {
            return searchBox;
        }

        public EditBox getFocusedEditBox() {
            if (promptBox != null && promptBox.isFocused()) return promptBox;
            if (searchBox != null && searchBox.isFocused()) return searchBox;
            return null;
        }

        public double getScrollY() {
            return scrollY;
        }

        public void setScrollY(double scrollY) {
            this.scrollY = scrollY;
        }

        public double getMaxScrollY() {
            return maxScrollY;
        }

        public void setMaxScrollY(double maxScrollY) {
            this.maxScrollY = maxScrollY;
        }

        public Set<String> getCollapsedFolders() {
            return collapsedFolders;
        }

        public Set<String> getSelectedPageIds() {
            return selectedPageIds;
        }

        public Set<String> getSelectedFolderPaths() {
            return selectedFolderPaths;
        }

        public boolean isDragging() {
            return isDragging;
        }

        public String getDraggingFolder() {
            return draggingFolder;
        }

        public ApiStoragePages.Page getDraggingPage() {
            return draggingPage;
        }

        public boolean isContextMenuOpen() {
            return contextMenuOpen;
        }

        public int getContextMenuX() {
            return contextMenuX;
        }

        public int getContextMenuY() {
            return contextMenuY;
        }

        public PromptMode getPromptMode() {
            return promptMode;
        }

        public EditBox getPromptBox() {
            return promptBox;
        }

        record ContextMenuItem(String label, Runnable action) {}

        List<ContextMenuItem> buildContextMenuItems() {
            List<ContextMenuItem> items = new ArrayList<>();
            int totalSelected = selectedFolderPaths.size() + selectedPageIds.size();

            if (totalSelected > 1) {
                if (!selectedPageIds.isEmpty()) {
                    List<ApiStoragePages.Page> selectedPages = getSelectedPagesList();
                    boolean anyPinned = selectedPages.stream().anyMatch(ApiStoragePages.Page::isPinned);
                    String pinKey = anyPinned ? "gui.gtcalcboard.browser.unpin_multiple_pages" : "gui.gtcalcboard.browser.pin_multiple_pages";
                    items.add(new ContextMenuItem("§e★ " + Component.translatable(pinKey, String.valueOf(selectedPages.size())).getString(), () -> {
                        boolean newPinState = !anyPinned;
                        for (ApiStoragePages.Page p : selectedPages) {
                            p.setPinned(newPinState);
                        }
                        contextMenuOpen = false;
                    }));
                }

                items.add(new ContextMenuItem("§c✕ " + Component.translatable("gui.gtcalcboard.browser.delete_multiple_pages", String.valueOf(totalSelected)).getString(), () -> {
                    deleteSelectedItems();
                }));
            } else if (contextPage != null) {
                String pinKey = contextPage.isPinned() ? "gui.gtcalcboard.browser.unpin" : "gui.gtcalcboard.browser.pin";
                items.add(new ContextMenuItem("§e★ " + Component.translatable(pinKey).getString(), () -> {
                    contextPage.setPinned(!contextPage.isPinned());
                    contextMenuOpen = false;
                }));
                items.add(new ContextMenuItem("§f✎ " + Component.translatable("gui.gtcalcboard.browser.rename_page").getString(), () -> {
                    promptMode = PromptMode.RENAME_PAGE;
                    promptTargetPage = contextPage;
                    Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
                    promptBox = new EditBox(font, 0, 0, 160, 16, Component.literal(""));
                    promptBox.setValue(contextPage.getName());
                    promptBox.setFocused(true);
                    contextMenuOpen = false;
                }));
                items.add(new ContextMenuItem("§b⚡ " + Component.translatable("gui.gtcalcboard.browser.clone_recipe").getString(), () -> {
                    screen.openTemplateCloneDialog(contextPage);
                    contextMenuOpen = false;
                    setOpen(false);
                }));
                items.add(new ContextMenuItem("§6⚙ " + Component.translatable("gui.gtcalcboard.browser.page_settings").getString(), () -> {
                    screen.openPage(contextPage.getId());
                    screen.openPageSettingsDialog(contextPage);
                    contextMenuOpen = false;
                    setOpen(false);
                }));
                items.add(new ContextMenuItem("§c✕ " + Component.translatable("gui.gtcalcboard.browser.delete_page").getString(), () -> {
                    screen.openDeletePageDialog(contextPageIndex, contextPage.getName());
                    contextMenuOpen = false;
                }));
            } else if (contextFolder != null && !contextFolder.isEmpty()) {
                items.add(new ContextMenuItem("§e≡ " + Component.translatable("gui.gtcalcboard.browser.new_subfolder").getString(), () -> {
                    promptMode = PromptMode.NEW_SUBFOLDER;
                    promptTargetFolder = contextFolder;
                    Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
                    promptBox = new EditBox(font, 0, 0, 160, 16, Component.literal(""));
                    promptBox.setValue("New Subfolder");
                    promptBox.setFocused(true);
                    contextMenuOpen = false;
                }));
                items.add(new ContextMenuItem("§6» " + Component.translatable("gui.gtcalcboard.browser.export_folder").getString(), () -> {
                    screen.openExportFolderDialog(contextFolder);
                    contextMenuOpen = false;
                    setOpen(false);
                }));
                items.add(new ContextMenuItem("§f✎ " + Component.translatable("gui.gtcalcboard.browser.rename_folder").getString(), () -> {
                    promptMode = PromptMode.RENAME_FOLDER;
                    promptTargetFolder = contextFolder;
                    Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
                    promptBox = new EditBox(font, 0, 0, 160, 16, Component.literal(""));
                    promptBox.setValue(contextFolder);
                    promptBox.setFocused(true);
                    contextMenuOpen = false;
                }));
                items.add(new ContextMenuItem("§c✕ " + Component.translatable("gui.gtcalcboard.browser.delete_folder").getString(), () -> {
                    deleteFolder(contextFolder);
                    selectedFolderPaths.remove(contextFolder);
                    contextMenuOpen = false;
                }));
            }
            return items;
        }

        private void deleteSelectedItems() {
            for (String f : new ArrayList<>(selectedFolderPaths)) {
                deleteFolder(f);
            }
            if (!selectedPageIds.isEmpty()) {
                screen.openDeleteMultiplePagesDialog(new ArrayList<>(selectedPageIds));
                selectedPageIds.clear();
            }
            selectedFolderPaths.clear();
            contextMenuOpen = false;
        }

        public void onPageDeleted(String pageId) {
            if (pageId == null) return;
            selectedPageIds.remove(pageId);
            if (contextPage != null && pageId.equals(contextPage.getId())) {
                contextPage = null;
                contextPageIndex = -1;
            }
            if (lastClickedItem != null && !lastClickedItem.isFolder() && pageId.equals(lastClickedItem.idOrPath())) {
                lastClickedItem = null;
            }
        }

        public void onMultiplePagesDeleted(Collection<String> pageIds) {
            if (pageIds == null || pageIds.isEmpty()) return;
            for (String pid : pageIds) {
                onPageDeleted(pid);
            }
        }

        private void deleteFolder(String folder) {
            ApiStorage.getInstance().deleteFolder(folder);
        }

        private List<ApiStoragePages.Page> getSelectedPagesList() {
            List<ApiStoragePages.Page> allPages = ApiStorage.getInstance().getPages();
            List<ApiStoragePages.Page> list = new ArrayList<>();
            for (ApiStoragePages.Page p : allPages) {
                if (selectedPageIds.contains(p.getId())) {
                    list.add(p);
                }
            }
            return list;
        }

        public void clearSearchFocus() {
            if (searchBox != null) {
                searchBox.setFocused(false);
            }
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!open) return false;
            if (mouseY < screen.getHeaderBottomY()) {
                return false;
            }
            if (mouseX < DRAWER_X) {
                return false;
            }
            if (mouseX > DRAWER_X + DRAWER_WIDTH) {
                setOpen(false);
                return true;
            }
            if (handlePromptClicks(mouseX, mouseY, button)) {
                return true;
            }
            if (promptMode != PromptMode.NONE) {
                return true;
            }
            if (handleContextMenuClicks(mouseX, mouseY, button)) {
                return true;
            }
            if (handleHeaderButtonClicks(mouseX, mouseY, button)) {
                if (searchBox != null) {
                    searchBox.setFocused(false);
                }
                return true;
            }
            if (searchBox != null) {
                int topY = screen.getHeaderBottomY() + 2;
                int searchBoxX = DRAWER_X + 8;
                int searchBoxY = topY + 24;
                int searchBoxW = DRAWER_WIDTH - 16;
                int searchBoxH = 16;
                searchBox.setX(searchBoxX);
                searchBox.setY(searchBoxY);
                searchBox.setWidth(searchBoxW);
                searchBox.setHeight(searchBoxH);

                boolean clickedInside = mouseX >= searchBoxX && mouseX <= searchBoxX + searchBoxW
                        && mouseY >= searchBoxY && mouseY <= searchBoxY + searchBoxH;

                if (clickedInside) {
                    searchBox.setFocused(true);
                    if (button == 1) {
                        searchBox.setValue("");
                    } else if (Minecraft.getInstance() != null) {
                        searchBox.mouseClicked(mouseX, mouseY, button);
                    }
                    return true;
                } else {
                    searchBox.setFocused(false);
                }
            }

            handleTreeClicks(mouseX, mouseY, button);
            return true;
        }

        private boolean handlePromptClicks(double mouseX, double mouseY, int button) {
            if (promptMode == PromptMode.NONE) return false;

            int pw = 180;
            int ph = 70;
            int px = DRAWER_X + (DRAWER_WIDTH - pw) / 2;
            int py = (screen.getScreenHeight() - ph) / 2;
            int btnY = py + 46;

            if (mouseX >= px + 10 && mouseX <= px + 80 && mouseY >= btnY && mouseY <= btnY + 16) {
                confirmPrompt();
                return true;
            }
            if (mouseX >= px + 95 && mouseX <= px + 165 && mouseY >= btnY && mouseY <= btnY + 16) {
                promptMode = PromptMode.NONE;
                promptBox = null;
                return true;
            }
            if (promptBox != null) {
                promptBox.mouseClicked(mouseX, mouseY, button);
            }
            return true;
        }

        private boolean handleContextMenuClicks(double mouseX, double mouseY, int button) {
            if (!contextMenuOpen) return false;

            List<ContextMenuItem> items = buildContextMenuItems();
            int menuW = 140;
            int menuH = items.size() * 18 + 6;
            int mx = Math.max(DRAWER_X + 4, Math.min(contextMenuX, DRAWER_X + DRAWER_WIDTH - menuW - 4));
            int my = Math.min(contextMenuY, screen.getScreenHeight() - menuH - 10);

            if (mouseX >= mx && mouseX <= mx + menuW && mouseY >= my && mouseY <= my + menuH) {
                int relY = (int) (mouseY - my - 3);
                int idx = relY / 18;
                if (idx >= 0 && idx < items.size()) {
                    items.get(idx).action.run();
                    return true;
                }
            }
            contextMenuOpen = false;
            return true;
        }

        private boolean handleHeaderButtonClicks(double mouseX, double mouseY, int button) {
            if (button != 0) return false;
            int topY = screen.getHeaderBottomY() + 2;
            int btnY = topY + 6;
            int closeX = DRAWER_X + DRAWER_WIDTH - 20;
            int importX = closeX - 22;
            int addPageX = importX - 22;
            int addFolderX = addPageX - 24;

            if (mouseX >= closeX && mouseX <= closeX + 14 && mouseY >= btnY && mouseY <= btnY + 14) {
                setOpen(false);
                return true;
            }
            if (mouseX >= importX && mouseX <= importX + 20 && mouseY >= btnY && mouseY <= btnY + 14) {
                screen.openImportFolderDialog();
                setOpen(false);
                playClickSound();
                return true;
            }
            if (mouseX >= addPageX && mouseX <= addPageX + 20 && mouseY >= btnY && mouseY <= btnY + 14) {
                handleAddPage();
                playClickSound();
                return true;
            }
            if (mouseX >= addFolderX && mouseX <= addFolderX + 20 && mouseY >= btnY && mouseY <= btnY + 14) {
                promptMode = PromptMode.NEW_FOLDER;
                Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
                promptBox = new EditBox(font, 0, 0, 160, 16, Component.literal(""));
                promptBox.setValue("New Folder");
                promptBox.setFocused(true);
                return true;
            }
            return false;
        }

        private void handleAddPage() {
            ApiStorage.getInstance().addPage("Page " + (ApiStorage.getInstance().getPages().size() + 1));
            screen.rebuildBoardWidgets();
        }

        private boolean handleTreeClicks(double mouseX, double mouseY, int button) {
            int topY = screen.getHeaderBottomY() + 2;
            int listX = DRAWER_X + 6;
            int listY = topY + 44;
            int listW = DRAWER_WIDTH - 12;
            int listH = screen.getScreenHeight() - topY - 54;

            if (mouseX < listX || mouseX > listX + listW || mouseY < listY || mouseY > listY + listH) {
                return false;
            }

            String query = searchBox != null ? searchBox.getValue().trim().toLowerCase() : "";
            Tree.FolderTreeNode root = Tree.buildFolderTree(query);
            int curY = listY + 4 - (int) scrollY;

            return handleTreeNodeClickRecursive(root, listX, curY, mouseX, mouseY, button, query);
        }

        private boolean handleTreeNodeClickRecursive(Tree.FolderTreeNode node, int listX, int curY, double mouseX, double mouseY, int button, String query) {
            if (!node.folderPath.isEmpty()) {
                if (mouseY >= curY && mouseY <= curY + 16) {
                    return handleFolderClick(node, listX, mouseX, mouseY, button);
                }
                curY += 18;
                if (collapsedFolders.contains(node.folderPath) && query.isEmpty()) {
                    return false;
                }
            }

            for (Tree.FolderTreeNode sub : node.subFolders.values()) {
                if (handleTreeNodeClickRecursive(sub, listX, curY, mouseX, mouseY, button, query)) {
                    return true;
                }
                curY = Tree.calculateNodeHeight(sub, curY, query, collapsedFolders, ITEM_HEIGHT);
            }

            for (Tree.IndexedPage ip : node.directPages) {
                if (mouseY >= curY && mouseY <= curY + ITEM_HEIGHT) {
                    return handlePageClick(ip, node.depth, listX, mouseX, mouseY, button);
                }
                curY += ITEM_HEIGHT + 2;
            }

            return false;
        }

        private boolean handleFolderClick(Tree.FolderTreeNode node, int listX, double mouseX, double mouseY, int button) {
            String folder = node.folderPath;
            int indent = (node.depth - 1) * 10 + 6;
            boolean arrowClicked = (mouseX >= listX + indent && mouseX <= listX + indent + 14);

            if (button == 0) {
                if (arrowClicked) {
                    if (collapsedFolders.contains(folder)) {
                        collapsedFolders.remove(folder);
                    } else {
                        collapsedFolders.add(folder);
                    }
                    playClickSound();
                    return true;
                }

                if (net.minecraft.client.gui.screens.Screen.hasControlDown()) {
                    if (selectedFolderPaths.contains(folder)) {
                        selectedFolderPaths.remove(folder);
                    } else {
                        selectedFolderPaths.add(folder);
                    }
                    lastClickedItem = new Tree.TreeItemRef(true, folder);
                    playClickSound();
                    return true;
                }

                if (net.minecraft.client.gui.screens.Screen.hasShiftDown() && lastClickedItem != null) {
                    String query = searchBox != null ? searchBox.getValue().trim().toLowerCase() : "";
                    Tree.FolderTreeNode root = Tree.buildFolderTree(query);
                    Tree.applyRangeSelection(root, lastClickedItem, new Tree.TreeItemRef(true, folder), query, collapsedFolders, selectedFolderPaths, selectedPageIds);
                    playClickSound();
                    return true;
                }

                if (!selectedFolderPaths.contains(folder)) {
                    selectedPageIds.clear();
                    selectedFolderPaths.clear();
                    selectedFolderPaths.add(folder);
                }
                lastClickedItem = new Tree.TreeItemRef(true, folder);

                draggingFolder = folder;
                draggingPage = null;
                draggingPageIndex = -1;
                dragStartX = mouseX;
                dragStartY = mouseY;
                isDragging = false;
                return true;
            }

            if (button == 1) {
                if (!selectedFolderPaths.contains(folder)) {
                    selectedPageIds.clear();
                    selectedFolderPaths.clear();
                    selectedFolderPaths.add(folder);
                    lastClickedItem = new Tree.TreeItemRef(true, folder);
                }
                contextMenuOpen = true;
                contextMenuX = (int) mouseX;
                contextMenuY = (int) mouseY;
                contextPage = null;
                contextPageIndex = -1;
                contextFolder = folder;
                return true;
            }
            return false;
        }

        private boolean handlePageClick(Tree.IndexedPage ip, int depth, int listX, double mouseX, double mouseY, int button) {
            int indent = depth * 10 + 6;
            if (mouseX >= listX + indent && mouseX <= listX + indent + 10 && button == 0) {
                return handlePinClick(ip);
            }

            ApiStoragePages.Page page = ip.page();
            Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
            if (font != null) {
                ApiModelTypes.Voltage vTier = page.getDefaultVoltageTier();
                String badgeText = (vTier != null) ? (vTier.getFormatCode() + "⚡" + vTier.getName()) : "⚡Auto";
                int badgeW = font.width(badgeText) + 4;
                int listW = DRAWER_WIDTH - 12;
                int badgeX = listX + listW - 6 - badgeW;

                if (mouseX >= badgeX && mouseX <= badgeX + badgeW) {
                    if (button == 0) {
                        page.cycleVoltageTier(true);
                        ApiStorage.getInstance().saveForCurrentContext();
                        screen.rebuildBoardWidgets();
                        playClickSound();
                        return true;
                    } else if (button == 1) {
                        screen.openPageSettingsDialog(page);
                        playClickSound();
                        return true;
                    }
                }
            }

            if (button == 0) {
                return handlePageLeftClick(ip, mouseX, mouseY);
            }
            if (button == 1) {
                return handlePageRightClick(ip, mouseX, mouseY);
            }
            return false;
        }

        private boolean handlePinClick(Tree.IndexedPage ip) {
            if (selectedPageIds.contains(ip.page().getId()) && selectedPageIds.size() > 1) {
                List<ApiStoragePages.Page> selectedPages = getSelectedPagesList();
                boolean anyPinned = selectedPages.stream().anyMatch(ApiStoragePages.Page::isPinned);
                boolean newPin = !anyPinned;
                for (ApiStoragePages.Page p : selectedPages) {
                    p.setPinned(newPin);
                }
            } else {
                ip.page().setPinned(!ip.page().isPinned());
            }
            playClickSound();
            return true;
        }

        private boolean handlePageLeftClick(Tree.IndexedPage ip, double mouseX, double mouseY) {
            String pageId = ip.page().getId();
            if (net.minecraft.client.gui.screens.Screen.hasControlDown()) {
                if (selectedPageIds.contains(pageId)) {
                    selectedPageIds.remove(pageId);
                } else {
                    selectedPageIds.add(pageId);
                }
                lastClickedItem = new Tree.TreeItemRef(false, pageId);
                playClickSound();
                return true;
            }

            if (net.minecraft.client.gui.screens.Screen.hasShiftDown() && lastClickedItem != null) {
                String query = searchBox != null ? searchBox.getValue().trim().toLowerCase() : "";
                Tree.FolderTreeNode root = Tree.buildFolderTree(query);
                Tree.applyRangeSelection(root, lastClickedItem, new Tree.TreeItemRef(false, pageId), query, collapsedFolders, selectedFolderPaths, selectedPageIds);
                playClickSound();
                return true;
            }

            if (!selectedPageIds.contains(pageId)) {
                selectedFolderPaths.clear();
                selectedPageIds.clear();
                selectedPageIds.add(pageId);
            }
            lastClickedItem = new Tree.TreeItemRef(false, pageId);

            screen.openPage(pageId);
            playClickSound();

            draggingPage = ip.page();
            draggingPageIndex = ip.index();
            draggingFolder = null;
            dragStartX = mouseX;
            dragStartY = mouseY;
            isDragging = false;
            return true;
        }

        private boolean handlePageRightClick(Tree.IndexedPage ip, double mouseX, double mouseY) {
            String pageId = ip.page().getId();
            if (!selectedPageIds.contains(pageId)) {
                selectedFolderPaths.clear();
                selectedPageIds.clear();
                selectedPageIds.add(pageId);
                lastClickedItem = new Tree.TreeItemRef(false, pageId);
            }
            contextMenuOpen = true;
            contextMenuX = (int) mouseX;
            contextMenuY = (int) mouseY;
            contextPage = ip.page();
            contextPageIndex = ip.index();
            contextFolder = null;
            return true;
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (!open) return false;
            if ((draggingPage != null || draggingFolder != null) && (Math.abs(mouseX - dragStartX) > 3 || Math.abs(mouseY - dragStartY) > 3)) {
                isDragging = true;
                return true;
            }
            return false;
        }

        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (!open) return false;
            if (isDragging && (draggingPage != null || draggingFolder != null)) {
                String targetFolder = resolveFolderUnderMouse(mouseY);
                executeDrop(targetFolder != null ? targetFolder : "");
            } else if (!isDragging && (draggingPage != null || draggingFolder != null) && !net.minecraft.client.gui.screens.Screen.hasControlDown() && !net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
                int totalSelected = selectedFolderPaths.size() + selectedPageIds.size();
                if (totalSelected > 1) {
                    selectedFolderPaths.clear();
                    selectedPageIds.clear();
                    if (draggingFolder != null) {
                        selectedFolderPaths.add(draggingFolder);
                    } else if (draggingPage != null) {
                        selectedPageIds.add(draggingPage.getId());
                    }
                }
            }
            boolean wasInteracting = (draggingPage != null || draggingFolder != null);
            draggingFolder = null;
            draggingPage = null;
            draggingPageIndex = -1;
            isDragging = false;
            return wasInteracting || isMouseOver(mouseX, mouseY);
        }

        private void executeDrop(String targetFolder) {
            int totalSelected = selectedFolderPaths.size() + selectedPageIds.size();

            if (totalSelected > 1 && isDraggingSelection()) {
                executeMultiDrop(targetFolder);
            } else {
                executeSingleDrop(targetFolder);
            }
            playClickSound();
        }

        private boolean isDraggingSelection() {
            return (draggingFolder != null && selectedFolderPaths.contains(draggingFolder)) ||
                    (draggingPage != null && selectedPageIds.contains(draggingPage.getId()));
        }

        private void executeMultiDrop(String targetFolder) {
            ApiStorage bm = ApiStorage.getInstance();
            for (String f : new ArrayList<>(selectedFolderPaths)) {
                bm.moveFolder(f, targetFolder);
            }
            for (ApiStoragePages.Page p : getSelectedPagesList()) {
                p.setFolderPath(targetFolder);
            }
        }

        private void executeSingleDrop(String targetFolder) {
            ApiStorage bm = ApiStorage.getInstance();
            if (draggingFolder != null) {
                bm.moveFolder(draggingFolder, targetFolder);
            } else if (draggingPage != null) {
                draggingPage.setFolderPath(targetFolder);
            }
        }

        private String resolveFolderUnderMouse(double mouseY) {
            int topY = screen.getHeaderBottomY() + 2;
            int listY = topY + 44;
            String query = searchBox != null ? searchBox.getValue().trim().toLowerCase() : "";
            Tree.FolderTreeNode root = Tree.buildFolderTree(query);
            return Tree.resolveFolderUnderMouse(root, listY, scrollY, mouseY, query, collapsedFolders, ITEM_HEIGHT);
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!open || mouseX < DRAWER_X || mouseX > DRAWER_X + DRAWER_WIDTH) return false;
            int topY = screen.getHeaderBottomY();
            if (mouseY < topY || mouseY > screen.getScreenHeight() - 4) return false;

            if (hoveredBadgePage != null) {
                hoveredBadgePage.cycleVoltageTier(delta > 0);
                ApiStorage.getInstance().saveForCurrentContext();
                screen.rebuildBoardWidgets();
                playClickSound();
                return true;
            }

            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 20.0));
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!open) return false;

            if (keyCode == GLFW.GLFW_KEY_TAB && modifiers == 0) {
                if (promptMode != PromptMode.NONE) {
                    promptMode = PromptMode.NONE;
                    promptBox = null;
                }
                if (contextMenuOpen) {
                    contextMenuOpen = false;
                }
                setOpen(false);
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                if (promptMode != PromptMode.NONE) {
                    promptMode = PromptMode.NONE;
                    promptBox = null;
                    return true;
                }
                if (contextMenuOpen) {
                    contextMenuOpen = false;
                    return true;
                }
                if (searchBox != null && searchBox.isFocused()) {
                    searchBox.setFocused(false);
                    return true;
                }
                setOpen(false);
                return true;
            }

            if (promptMode != PromptMode.NONE && promptBox != null) {
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    confirmPrompt();
                    return true;
                }
                promptBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }

            if (searchBox != null && searchBox.isFocused()) {
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    searchBox.setFocused(false);
                    return true;
                }
                searchBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }

            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!open) return false;
            if (promptMode != PromptMode.NONE && promptBox != null) {
                return promptBox.charTyped(codePoint, modifiers);
            }
            if (searchBox != null && searchBox.isFocused()) {
                searchBox.charTyped(codePoint, modifiers);
                return true;
            }
            return false;
        }

        public void tick() {
            if (!open) return;
            if (searchBox != null) {
                searchBox.tick();
            }
            if (promptBox != null) {
                promptBox.tick();
            }
        }

        private void confirmPrompt() {
            if (promptBox == null) return;
            String val = promptBox.getValue().trim();
            if (!val.isEmpty()) {
                switch (promptMode) {
                    case NEW_FOLDER -> handleNewFolderPrompt(val);
                    case NEW_SUBFOLDER -> handleNewSubfolderPrompt(val);
                    case RENAME_FOLDER -> handleRenameFolderPrompt(val);
                    case RENAME_PAGE -> handleRenamePagePrompt(val);
                }
                playClickSound();
            }
            promptMode = PromptMode.NONE;
            promptBox = null;
        }

        private void handleNewFolderPrompt(String folderName) {
            ApiStorage.getInstance().notifyFolderCreated(folderName);
            ApiStorage.getInstance().addPage("Page " + (ApiStorage.getInstance().getPages().size() + 1), folderName);
            screen.rebuildBoardWidgets();
        }

        private void handleNewSubfolderPrompt(String val) {
            String subPath = promptTargetFolder.isEmpty() ? val : (promptTargetFolder + "/" + val);
            handleNewFolderPrompt(subPath);
        }

        private void handleRenameFolderPrompt(String newFolder) {
            ApiStorage.getInstance().renameFolder(promptTargetFolder, newFolder);
        }

        private void handleRenamePagePrompt(String newName) {
            if (promptTargetPage == null) return;
            promptTargetPage.setName(newName);
        }

        private void playClickSound() {
            if (Minecraft.getInstance() != null && Minecraft.getInstance().getSoundManager() != null) {
                Minecraft.getInstance().getSoundManager().play(
                        net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
                );
            }
        }

        public static class FolderTreeNode extends Tree.FolderTreeNode {
            public FolderTreeNode(String folderPath, String simpleName, int depth) {
                super(folderPath, simpleName, depth);
            }
        }
    }

    public static final class BrowserRenderer {

        private BrowserRenderer() {}

        public static void render(Browser drawer, GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!drawer.isOpen()) return;

            ClientGui.ScreenContext screen = drawer.getScreen();
            Font font = Minecraft.getInstance().font;
            int height = screen.getScreenHeight();
            int topY = screen.getHeaderBottomY() + 2;
            int drawerH = height - topY - 4;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 400.0f);
            RenderSystem.disableDepthTest();

            renderBackground(graphics, topY, drawerH);
            renderHeader(graphics, font, topY, mouseX, mouseY);
            renderSearchBox(drawer, graphics, mouseX, mouseY, partialTicks, topY);
            renderTreeView(drawer, graphics, font, topY, drawerH, mouseX, mouseY);
            renderBadgeTooltip(drawer, graphics, font, mouseX, mouseY);
            renderDragGhost(drawer, graphics, font, mouseX, mouseY);
            renderContextMenuOverlay(drawer, graphics, font, mouseX, mouseY);
            renderPromptModalOverlay(drawer, graphics, font, mouseX, mouseY, partialTicks);

            graphics.pose().popPose();
        }

        private static void renderBackground(GuiGraphics graphics, int topY, int drawerH) {
            graphics.fill(Browser.DRAWER_X, topY, Browser.DRAWER_X + Browser.DRAWER_WIDTH, topY + drawerH, 0xF5141822);
            graphics.renderOutline(Browser.DRAWER_X, topY, Browser.DRAWER_WIDTH, drawerH, 0xFF353C4D);
            graphics.renderOutline(Browser.DRAWER_X + 1, topY + 1, Browser.DRAWER_WIDTH - 2, drawerH - 2, 0xFF0D1117);
        }

        private static void renderHeader(GuiGraphics graphics, Font font, int topY, int mouseX, int mouseY) {
            graphics.drawString(font, "§6≡ " + Component.translatable("gui.gtcalcboard.browser.title").getString(), Browser.DRAWER_X + 8, topY + 8, 0xFFFFFFFF, false);

            int btnY = topY + 6;
            int closeX = Browser.DRAWER_X + Browser.DRAWER_WIDTH - 20;
            int importX = closeX - 22;
            int addPageX = importX - 22;
            int addFolderX = addPageX - 24;

            boolean addFolderHover = mouseX >= addFolderX && mouseX <= addFolderX + 20 && mouseY >= btnY && mouseY <= btnY + 14;
            graphics.fill(addFolderX, btnY, addFolderX + 20, btnY + 14, addFolderHover ? 0xFF2A364C : 0xFF1C2230);
            graphics.renderOutline(addFolderX, btnY, 20, 14, addFolderHover ? 0xFF5588DD : 0xFF353C4D);
            graphics.drawString(font, "§b+≡", addFolderX + 2, btnY + 3, 0xFFFFFFFF, false);

            boolean addPageHover = mouseX >= addPageX && mouseX <= addPageX + 20 && mouseY >= btnY && mouseY <= btnY + 14;
            graphics.fill(addPageX, btnY, addPageX + 20, btnY + 14, addPageHover ? 0xFF2A4C36 : 0xFF1C3024);
            graphics.renderOutline(addPageX, btnY, 20, 14, addPageHover ? 0xFF55FF88 : 0xFF356B48);
            graphics.drawString(font, "§a+▪", addPageX + 2, btnY + 3, 0xFFFFFFFF, false);

            boolean importHover = mouseX >= importX && mouseX <= importX + 20 && mouseY >= btnY && mouseY <= btnY + 14;
            graphics.fill(importX, btnY, importX + 20, btnY + 14, importHover ? 0xFF3D3A2A : 0xFF26241C);
            graphics.renderOutline(importX, btnY, 20, 14, importHover ? 0xFFFFDD55 : 0xFF66582B);
            graphics.drawString(font, "§e«", importX + 3, btnY + 3, 0xFFFFFFFF, false);

            boolean closeHover = mouseX >= closeX && mouseX <= closeX + 14 && mouseY >= btnY && mouseY <= btnY + 14;
            graphics.drawString(font, "§c✕", closeX + 2, btnY + 3, closeHover ? 0xFFFF6666 : 0xFFAAAAAA, false);
        }

        private static void renderSearchBox(Browser drawer, GuiGraphics graphics, int mouseX, int mouseY, float partialTicks, int topY) {
            if (drawer.getSearchBox() == null) return;
            drawer.getSearchBox().setX(Browser.DRAWER_X + 8);
            drawer.getSearchBox().setY(topY + 24);
            drawer.getSearchBox().setWidth(Browser.DRAWER_WIDTH - 16);
            drawer.getSearchBox().setHeight(16);
            drawer.getSearchBox().render(graphics, mouseX, mouseY, partialTicks);
        }

        private static void renderTreeView(Browser drawer, GuiGraphics graphics, Font font, int topY, int drawerH, int mouseX, int mouseY) {
            int listX = Browser.DRAWER_X + 6;
            int listY = topY + 44;
            int listW = Browser.DRAWER_WIDTH - 12;
            int listH = drawerH - 50;

            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF0D1017);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF222733);
            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);

            String query = drawer.getSearchBox() != null ? drawer.getSearchBox().getValue().trim().toLowerCase() : "";
            Tree.FolderTreeNode root = Tree.buildFolderTree(query);
            String activePageId = ApiStorage.getInstance().getActivePage() != null ? ApiStorage.getInstance().getActivePage().getId() : "";

            int curY = listY + 4 - (int) drawer.getScrollY();
            curY = renderTreeNodeRecursive(drawer, graphics, font, root, activePageId, listX, listW, curY, mouseX, mouseY, query);

            int totalContentH = (curY + (int) drawer.getScrollY()) - listY;
            drawer.setMaxScrollY(Math.max(0, totalContentH - listH));
            ClientGui.Scissor.disableScissor(graphics);
        }

        private static int renderTreeNodeRecursive(Browser drawer, GuiGraphics graphics, Font font, Tree.FolderTreeNode node, String activePageId, int listX, int listW, int curY, int mouseX, int mouseY, String query) {
            if (!node.folderPath.isEmpty()) {
                curY = renderFolderRow(drawer, graphics, font, node, listX, listW, curY, mouseX, mouseY);
                if (drawer.getCollapsedFolders().contains(node.folderPath) && query.isEmpty()) {
                    return curY;
                }
            }

            for (Tree.FolderTreeNode sub : node.subFolders.values()) {
                curY = renderTreeNodeRecursive(drawer, graphics, font, sub, activePageId, listX, listW, curY, mouseX, mouseY, query);
            }

            for (Tree.IndexedPage ip : node.directPages) {
                curY = renderPageRow(drawer, graphics, font, ip, node.depth, activePageId, listX, listW, curY, mouseX, mouseY);
            }

            return curY;
        }

        private static int renderFolderRow(Browser drawer, GuiGraphics graphics, Font font, Tree.FolderTreeNode node, int listX, int listW, int curY, int mouseX, int mouseY) {
            boolean isCollapsed = drawer.getCollapsedFolders().contains(node.folderPath);
            boolean isSelected = drawer.getSelectedFolderPaths().contains(node.folderPath);
            boolean folderHover = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= curY && mouseY <= curY + 16;

            int bg = isSelected ? 0x662563EB : (folderHover ? 0xFF1C2433 : 0xFF141924);
            int border = isSelected ? 0xFF60A5FA : (folderHover ? 0xFF3D4B66 : 0xFF222B3D);

            graphics.fill(listX + 2, curY, listX + listW - 2, curY + 16, bg);
            graphics.renderOutline(listX + 2, curY, listW - 4, 16, border);

            int indent = (node.depth - 1) * 10 + 6;
            String toggleIcon = isCollapsed ? "▶ " : "▼ ";
            String nameColor = isSelected ? "§b" : "§e";
            graphics.drawString(font, nameColor + toggleIcon + "≡ " + node.simpleName + " §8(" + node.getTotalPageCount() + ")", listX + indent, curY + 4, 0xFFFFFFFF, false);

            return curY + 18;
        }

        private static int renderPageRow(Browser drawer, GuiGraphics graphics, Font font, Tree.IndexedPage ip, int depth, String activePageId, int listX, int listW, int curY, int mouseX, int mouseY) {
            int pageIdx = ip.index();
            ApiStoragePages.Page page = ip.page();
            boolean isActive = activePageId != null && activePageId.equals(page.getId());
            boolean isSelected = drawer.getSelectedPageIds().contains(page.getId());
            int indent = depth * 10 + 6;

            boolean pageHover = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= curY && mouseY <= curY + Browser.ITEM_HEIGHT;
            int bg = isSelected ? 0x662563EB : (isActive ? 0xFF1C3D26 : (pageHover ? 0xFF222B3D : 0x00000000));
            int border = isSelected ? 0xFF60A5FA : (isActive ? 0xFF55FF88 : (pageHover ? 0xFF354460 : 0x00000000));

            if (bg != 0) {
                graphics.fill(listX + 2, curY, listX + listW - 2, curY + Browser.ITEM_HEIGHT, bg);
            }
            if (border != 0) {
                graphics.renderOutline(listX + 2, curY, listW - 4, Browser.ITEM_HEIGHT, border);
            }

            int iconOffset = 12;
            boolean pinHover = mouseX >= listX + indent && mouseX <= listX + indent + 10 && mouseY >= curY + 3 && mouseY <= curY + 15;
            String pinStr = page.isPinned() ? "§e★" : (pinHover ? "§7★" : "§8·");
            graphics.drawString(font, pinStr, listX + indent, curY + 5, 0xFFFFFFFF, false);

            ItemStack icon = page.getEffectiveRepresentativeIcon();
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, listX + indent + iconOffset, curY + 2);
            } else {
                graphics.drawString(font, "§7▪", listX + indent + iconOffset, curY + 5, 0xFFFFFFFF, false);
            }

            int badgeX = listX + listW - 6;
            com.gtceu.calcboard.ApiModelTypes.Voltage vTier = page.getDefaultVoltageTier();
            String badgeText = (vTier != null) ? (vTier.getFormatCode() + "⚡" + vTier.getName()) : "⚡Auto";
            int badgeW = font.width(badgeText) + 4;
            badgeX = listX + listW - 6 - badgeW;
            int badgeY = curY + 4;
            int badgeH = 12;

            boolean badgeHover = mouseX >= badgeX && mouseX <= badgeX + badgeW && mouseY >= badgeY && mouseY <= badgeY + badgeH;
            int badgeBg = badgeHover ? 0xCC2A364C : 0x8811151C;
            int badgeBorder = (vTier != null) ? (vTier.getColor() | 0xFF000000) : (badgeHover ? 0xFF66AACC : 0xFF446688);
            String badgeRenderStr = (vTier != null) ? badgeText : (badgeHover ? "§b⚡Auto" : "§7⚡§fAuto");

            graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + badgeH, badgeBg);
            graphics.renderOutline(badgeX, badgeY, badgeW, badgeH, badgeBorder);
            graphics.drawString(font, badgeRenderStr, badgeX + 2, badgeY + 2, 0xFFFFFFFF, false);

            if (badgeHover) {
                drawer.setHoveredBadgePage(page);
            }

            boolean isAe2 = com.gtceu.calcboard.IntegrationAe2.Patterns.getInstance().isPageBound(page.getId());
            String nameColor = isSelected ? "§b" : (isActive ? "§a" : (isAe2 ? "§b" : "§f"));
            int nameX = listX + indent + iconOffset + 18;
            int maxNameW = Math.max(10, badgeX - nameX - 4);
            String prefixTag = isAe2 && !page.getName().startsWith("[AE2]") ? "§b[AE2] " : "";
            String trimmedName = font.plainSubstrByWidth(prefixTag + page.getName(), maxNameW);
            graphics.drawString(font, nameColor + trimmedName, nameX, curY + 6, 0xFFFFFFFF, false);

            return curY + Browser.ITEM_HEIGHT + 2;
        }

        private static void renderBadgeTooltip(Browser drawer, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (drawer.isContextMenuOpen() || drawer.getPromptMode() != Browser.PromptMode.NONE) return;
            ApiStoragePages.Page page = drawer.getHoveredBadgePage();
            if (page == null) return;

            com.gtceu.calcboard.ApiModelTypes.Voltage vTier = page.getDefaultVoltageTier();
            String tierText = (vTier != null) ? (vTier.getFormatCode() + vTier.getName()) : "§bAuto";

            List<Component> tooltipLines = new java.util.ArrayList<>();
            tooltipLines.add(Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_title", tierText));
            tooltipLines.add(Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_cycle"));
            tooltipLines.add(Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_settings"));

            com.gtceu.calcboard.ClientRenderTooltips.Board.renderComponentTooltip(
                    graphics, font, tooltipLines, mouseX, mouseY, drawer.getScreen().getScreenWidth(), drawer.getScreen().getScreenHeight()
            );
        }

        private static void renderDragGhost(Browser drawer, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!drawer.isDragging() || (drawer.getDraggingPage() == null && drawer.getDraggingFolder() == null)) return;
            String ghostText;
            int totalSelectedCount = drawer.getSelectedFolderPaths().size() + drawer.getSelectedPageIds().size();
            if (drawer.getDraggingFolder() != null) {
                String folder = drawer.getDraggingFolder();
                String simpleName = folder.contains("/") ? folder.substring(folder.lastIndexOf('/') + 1) : folder;
                if (totalSelectedCount > 1 && drawer.getSelectedFolderPaths().contains(folder)) {
                    ghostText = "§b≡ " + Component.translatable("gui.gtcalcboard.browser.drag_multiple_ghost",
                            simpleName,
                            String.valueOf(totalSelectedCount - 1),
                            String.valueOf(totalSelectedCount)).getString();
                } else {
                    ghostText = "§e≡ " + simpleName;
                }
            } else {
                ApiStoragePages.Page page = drawer.getDraggingPage();
                if (totalSelectedCount > 1 && drawer.getSelectedPageIds().contains(page.getId())) {
                    ghostText = "§b▪ " + Component.translatable("gui.gtcalcboard.browser.drag_multiple_ghost",
                            page.getName(),
                            String.valueOf(totalSelectedCount - 1),
                            String.valueOf(totalSelectedCount)).getString();
                } else {
                    ghostText = "§a▪ " + page.getName();
                }
            }
            int gw = font.width(ghostText) + 16;
            graphics.fill(mouseX + 4, mouseY + 4, mouseX + 4 + gw, mouseY + 22, 0xDD1C2C44);
            graphics.renderOutline(mouseX + 4, mouseY + 4, gw, 18, 0xFF5588DD);
            graphics.drawString(font, ghostText, mouseX + 8, mouseY + 9, 0xFFFFFFFF, false);
        }

        private static void renderContextMenuOverlay(Browser drawer, GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!drawer.isContextMenuOpen()) return;
            List<Browser.ContextMenuItem> items = drawer.buildContextMenuItems();
            int menuW = 140;
            int menuH = items.size() * 18 + 6;

            int mx = Math.max(Browser.DRAWER_X + 4, Math.min(drawer.getContextMenuX(), Browser.DRAWER_X + Browser.DRAWER_WIDTH - menuW - 4));
            int my = Math.min(drawer.getContextMenuY(), drawer.getScreen().getScreenHeight() - menuH - 10);

            graphics.fill(mx, my, mx + menuW, my + menuH, 0xF5181C26);
            graphics.renderOutline(mx, my, menuW, menuH, 0xFF3D4B66);

            for (int i = 0; i < items.size(); i++) {
                Browser.ContextMenuItem it = items.get(i);
                int iy = my + 3 + i * 18;
                boolean hov = mouseX >= mx + 2 && mouseX <= mx + menuW - 2 && mouseY >= iy && mouseY <= iy + 16;
                if (hov) {
                    graphics.fill(mx + 2, iy, mx + menuW - 2, iy + 16, 0xFF2A364C);
                }
                graphics.drawString(font, it.label(), mx + 8, iy + 4, hov ? 0xFFFFFFFF : 0xFFCCCCCC, false);
            }
        }

        private static void renderPromptModalOverlay(Browser drawer, GuiGraphics graphics, Font font, int mouseX, int mouseY, float partialTicks) {
            if (drawer.getPromptMode() == Browser.PromptMode.NONE) return;

            ClientGui.ScreenContext screen = drawer.getScreen();
            int topY = screen.getHeaderBottomY() + 2;
            int drawerH = screen.getScreenHeight() - topY - 4;
            graphics.fill(Browser.DRAWER_X, topY, Browser.DRAWER_X + Browser.DRAWER_WIDTH, topY + drawerH, 0xAA000000);

            int pw = 180;
            int ph = 70;
            int px = Browser.DRAWER_X + (Browser.DRAWER_WIDTH - pw) / 2;
            int py = (screen.getScreenHeight() - ph) / 2;

            graphics.fill(px, py, px + pw, py + ph, 0xF5161A24);
            graphics.renderOutline(px, py, pw, ph, 0xFF5588DD);

            String title = switch (drawer.getPromptMode()) {
                case NEW_FOLDER -> "gui.gtcalcboard.browser.prompt_new_folder";
                case NEW_SUBFOLDER -> "gui.gtcalcboard.browser.prompt_new_subfolder";
                case RENAME_FOLDER -> "gui.gtcalcboard.browser.prompt_rename_folder";
                case RENAME_PAGE -> "gui.gtcalcboard.browser.prompt_rename_page";
                default -> "";
            };
            graphics.drawString(font, Component.translatable(title).getString(), px + 10, py + 8, 0xFFFFFFFF, false);

            if (drawer.getPromptBox() != null) {
                drawer.getPromptBox().setX(px + 10);
                drawer.getPromptBox().setY(py + 24);
                drawer.getPromptBox().render(graphics, mouseX, mouseY, partialTicks);
            }

            int btnY = py + 46;
            boolean okHov = mouseX >= px + 10 && mouseX <= px + 80 && mouseY >= btnY && mouseY <= btnY + 16;
            graphics.fill(px + 10, btnY, px + 80, btnY + 16, okHov ? 0xFF2A5A38 : 0xFF1C3D26);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.dialog.btn_ok").getString(), px + 45, btnY + 4, 0xFFFFFFFF);

            boolean cancelHov = mouseX >= px + 95 && mouseX <= px + 165 && mouseY >= btnY && mouseY <= btnY + 16;
            graphics.fill(px + 95, btnY, px + 165, btnY + 16, cancelHov ? 0xFF3D2A2A : 0xFF261D1D);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.dialog.btn_cancel").getString(), px + 130, btnY + 4, 0xFFFFFFFF);
        }
    }

    public static final class Tree {

        private Tree() {}

        public record TreeItemRef(boolean isFolder, String idOrPath) {}

        public record IndexedPage(int index, ApiStoragePages.Page page) {}

        public static class FolderTreeNode {
            public final String folderPath;
            public final String simpleName;
            public final int depth;
            public final Map<String, FolderTreeNode> subFolders = new TreeMap<>();
            public final List<IndexedPage> directPages = new ArrayList<>();

            public FolderTreeNode(String folderPath, String simpleName, int depth) {
                this.folderPath = folderPath;
                this.simpleName = simpleName;
                this.depth = depth;
            }

            public int getTotalPageCount() {
                int count = directPages.size();
                for (FolderTreeNode sub : subFolders.values()) {
                    count += sub.getTotalPageCount();
                }
                return count;
            }
        }

        public static FolderTreeNode buildFolderTree(String query) {
            return buildFolderTree(ApiStorage.getInstance().getPages(), query);
        }

        public static FolderTreeNode buildFolderTree(List<ApiStoragePages.Page> pages, String query) {
            FolderTreeNode root = new FolderTreeNode("", "", 0);
            if (pages == null) return root;
            for (int i = 0; i < pages.size(); i++) {
                ApiStoragePages.Page p = pages.get(i);
                boolean isModule = p.isModuleSubPage();
                String f = isModule
                        ? ("📦 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.subpage.module_section").getString())
                        : (p.getFolderPath() != null ? p.getFolderPath().trim() : "");
                if (!query.isEmpty() && !p.getName().toLowerCase().contains(query) && !f.toLowerCase().contains(query)) {
                    continue;
                }
                if (f.isEmpty()) {
                    root.directPages.add(new IndexedPage(i, p));
                } else {
                    insertPageIntoTree(root, f, new IndexedPage(i, p));
                }
            }
            return root;
        }

        private static void insertPageIntoTree(FolderTreeNode root, String folderPath, IndexedPage indexedPage) {
            String[] parts = folderPath.split("/");
            FolderTreeNode current = root;
            StringBuilder pathAcc = new StringBuilder();
            for (int depth = 0; depth < parts.length; depth++) {
                String part = parts[depth];
                if (pathAcc.length() > 0) pathAcc.append("/");
                pathAcc.append(part);
                String curPath = pathAcc.toString();
                int curDepth = depth + 1;
                current = current.subFolders.computeIfAbsent(part, k -> new FolderTreeNode(curPath, part, curDepth));
            }
            current.directPages.add(indexedPage);
        }

        public static void collectVisibleItems(FolderTreeNode node, List<TreeItemRef> result, String query, Set<String> collapsedFolders) {
            if (!node.folderPath.isEmpty()) {
                result.add(new TreeItemRef(true, node.folderPath));
                if (collapsedFolders.contains(node.folderPath) && query.isEmpty()) {
                    return;
                }
            }
            for (FolderTreeNode sub : node.subFolders.values()) {
                collectVisibleItems(sub, result, query, collapsedFolders);
            }
            for (IndexedPage ip : node.directPages) {
                result.add(new TreeItemRef(false, ip.page().getId()));
            }
        }

        public static void applyRangeSelection(
                FolderTreeNode root,
                TreeItemRef startRef,
                TreeItemRef endRef,
                String query,
                Set<String> collapsedFolders,
                Set<String> selectedFolderPaths,
                Set<String> selectedPageIds
        ) {
            List<TreeItemRef> visibleItems = new ArrayList<>();
            collectVisibleItems(root, visibleItems, query, collapsedFolders);

            int startIdx = visibleItems.indexOf(startRef);
            int endIdx = visibleItems.indexOf(endRef);
            if (startIdx >= 0 && endIdx >= 0) {
                int min = Math.min(startIdx, endIdx);
                int max = Math.max(startIdx, endIdx);
                for (int i = min; i <= max; i++) {
                    TreeItemRef ref = visibleItems.get(i);
                    if (ref.isFolder()) {
                        selectedFolderPaths.add(ref.idOrPath());
                    } else {
                        selectedPageIds.add(ref.idOrPath());
                    }
                }
            } else {
                if (endRef.isFolder()) {
                    selectedFolderPaths.add(endRef.idOrPath());
                } else {
                    selectedPageIds.add(endRef.idOrPath());
                }
            }
        }

        public static int calculateNodeHeight(FolderTreeNode node, int startY, String query, Set<String> collapsedFolders, int itemHeight) {
            int curY = startY;
            if (!node.folderPath.isEmpty()) {
                curY += 18;
                if (collapsedFolders.contains(node.folderPath) && query.isEmpty()) {
                    return curY;
                }
            }
            for (FolderTreeNode sub : node.subFolders.values()) {
                curY = calculateNodeHeight(sub, curY, query, collapsedFolders, itemHeight);
            }
            curY += node.directPages.size() * (itemHeight + 2);
            return curY;
        }

        public static String resolveFolderUnderMouse(FolderTreeNode root, int listY, double scrollY, double mouseY, String query, Set<String> collapsedFolders, int itemHeight) {
            int curY = listY + 4 - (int) scrollY;
            String found = resolveFolderUnderMouseRecursive(root, curY, mouseY, query, collapsedFolders, itemHeight);
            return found != null ? found : "";
        }

        private static String resolveFolderUnderMouseRecursive(FolderTreeNode node, int curY, double mouseY, String query, Set<String> collapsedFolders, int itemHeight) {
            if (!node.folderPath.isEmpty()) {
                if (mouseY >= curY && mouseY <= curY + 16) {
                    return node.folderPath;
                }
                curY += 18;
                if (collapsedFolders.contains(node.folderPath) && query.isEmpty()) {
                    return null;
                }
            }
            for (FolderTreeNode sub : node.subFolders.values()) {
                String found = resolveFolderUnderMouseRecursive(sub, curY, mouseY, query, collapsedFolders, itemHeight);
                if (found != null) return found;
                curY = calculateNodeHeight(sub, curY, query, collapsedFolders, itemHeight);
            }
            for (IndexedPage ignored : node.directPages) {
                if (mouseY >= curY && mouseY <= curY + itemHeight) {
                    return node.folderPath;
                }
                curY += itemHeight + 2;
            }
            return null;
        }
    }

    /**
     * Top bar widget for managing and switching between multiple open board preset pages / tabs (IDE/Browser style).
     * Supports Local Board open tabs and Team Board pages, inline renaming, horizontal drag/wheel scrolling,
     * tab close (undock), middle-click close, and confirmation modal on tab deletion.
     */
    public static class Tabs {
        public static final int TAB_HEIGHT = 18;
        public static final int TAB_Y = 22;
        private final ClientGui.ScreenContext screen;
        private int addPinsButtonX = 0;
        private int addPinsButtonWidth = 0;

        private int editingPageIndex = -1;
        private EditBox renameBox = null;

        private double scrollX = 0;
        private double maxScrollX = 0;
        private boolean isDraggingTabBar = false;
        private double dragStartX = 0;
        private double initialScrollX = 0;
        private boolean hasDragged = false;

        private long lastClickTime = 0;
        private int lastClickedTabIdx = -1;

        public Tabs(ClientGui.ScreenContext screen) {
            this.screen = screen;
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
            if (font == null) return;
            int tabY = screen.getPageTabY();

            ApiStoragePages.Page activePage = ApiStorage.getInstance().getActivePage();
            if (activePage != null && activePage.isModuleSubPage()) {
                if (activePage.getParentPageId().isEmpty() || ApiStorage.PageRegistry.resolvePage(activePage.getParentPageId()) == null) {
                    ApiStorage.getInstance().cleanupOrphanSubpages();
                    screen.rebuildBoardWidgets();
                    return;
                }
                renderBreadcrumbBar(graphics, font, activePage, mouseX, mouseY, tabY);
                return;
            }

            List<String> pageTitles = getPageTitles();
            int activeIdx = getActivePageIndex();

            int leftMargin = screen.getDynamicLeftMargin();
            int totalWidth = calculateTotalWidth(pageTitles, font, activeIdx);
            int navBtnW = 16;
            int rightPadding = 16;
            this.maxScrollX = Math.max(0, (totalWidth + rightPadding) - (screen.getScreenWidth() - leftMargin));
            this.scrollX = Math.max(0, Math.min(maxScrollX, scrollX));

            boolean hasLeftBtn = maxScrollX > 0 && scrollX > 1;
            boolean hasRightBtn = maxScrollX > 0 && scrollX < maxScrollX - 1;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300.0f);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

            int scissorLeft = hasLeftBtn ? (leftMargin + navBtnW + 2) : (leftMargin - 2);
            int scissorRight = hasRightBtn ? (screen.getScreenWidth() - navBtnW - 2) : screen.getScreenWidth();
            ClientGui.Scissor.enableScissor(graphics, scissorLeft, tabY - 2, scissorRight, tabY + TAB_HEIGHT + 4);

            graphics.pose().pushPose();
            graphics.pose().translate((float) -scrollX, 0, 0);

            int curX = renderTabList(graphics, font, pageTitles, activeIdx, leftMargin, tabY, mouseX, mouseY, partialTicks);
            renderAddTabButton(graphics, font, curX, tabY, mouseX);

            graphics.pose().popPose();
            ClientGui.Scissor.disableScissor(graphics);

            renderScrollButtons(graphics, font, hasLeftBtn, hasRightBtn, leftMargin, navBtnW, tabY, mouseX, mouseY);
            graphics.pose().popPose();
        }

        private int renderTabList(GuiGraphics graphics, Font font, List<String> pageTitles, int activeIdx, int leftMargin, int tabY, int mouseX, int mouseY, float partialTicks) {
            int curX = leftMargin;

            for (int i = 0; i < pageTitles.size(); i++) {
                String pageName = pageTitles.get(i);
                boolean isActive = (i == activeIdx);
                String prefix = resolveTabPrefix(i, isActive);
                ApiModelTypes.Voltage vTier = resolveTabVoltageTier(i);
                int tabW = computeTabWidth(font, pageName, prefix, pageTitles.size(), vTier);

                double virtualMouseX = mouseX + scrollX;
                boolean hover = virtualMouseX >= curX && virtualMouseX <= curX + tabW && mouseY >= tabY && mouseY <= tabY + TAB_HEIGHT;

                int bg = isActive ? 0xFF2A623A : (hover ? 0xFF353C4D : 0xFF222630);
                int border = isActive ? 0xFF55FF88 : (hover ? 0xFF5577AA : 0xFF3D4455);
                graphics.fill(curX, tabY, curX + tabW, tabY + TAB_HEIGHT, bg);
                graphics.renderOutline(curX, tabY, tabW, TAB_HEIGHT, border);

                if (editingPageIndex == i && renameBox != null) {
                    renameBox.setX(curX + 16);
                    renameBox.setY(tabY + 1);
                    renameBox.render(graphics, (int) virtualMouseX, mouseY, partialTicks);
                } else {
                    graphics.drawString(font, prefix + pageName, curX + 4, tabY + 5, isActive ? 0xFFFFFFFF : 0xFFAAAAAA, false);
                }

                if (editingPageIndex != i) {
                    int badgeW = getBadgeWidth(font, vTier);
                    boolean hasClose = pageTitles.size() > 1;
                    int badgeX = hasClose ? (curX + tabW - 14 - badgeW) : (curX + tabW - 4 - badgeW);
                    int badgeY = tabY + 3;
                    int badgeH = 12;

                    boolean badgeHover = virtualMouseX >= badgeX && virtualMouseX <= badgeX + badgeW && mouseY >= badgeY && mouseY <= badgeY + badgeH;
                    int badgeBg = badgeHover ? 0xCC2A364C : 0x8811151C;
                    int badgeBorder = (vTier != null) ? (vTier.getColor() | 0xFF000000) : (badgeHover ? 0xFF66AACC : 0xFF446688);
                    String badgeText = (vTier != null) ? (vTier.getFormatCode() + "⚡" + vTier.getName()) : (badgeHover ? "§b⚡Auto" : "§7⚡§fAuto");

                    graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + badgeH, badgeBg);
                    graphics.renderOutline(badgeX, badgeY, badgeW, badgeH, badgeBorder);
                    graphics.drawString(font, badgeText, badgeX + 2, badgeY + 2, 0xFFFFFFFF, false);
                }

                if (pageTitles.size() > 1 && editingPageIndex != i) {
                    int closeX = curX + tabW - 12;
                    int closeY = tabY + 4;
                    boolean closeHover = virtualMouseX >= closeX && virtualMouseX <= closeX + 10 && mouseY >= closeY && mouseY <= closeY + 10;
                    graphics.drawString(font, "x", closeX + 1, closeY, closeHover ? 0xFFFF4444 : 0x88888888, false);
                }

                curX += tabW + 3;
            }
            return curX;
        }

        private void renderAddTabButton(GuiGraphics graphics, Font font, int curX, int tabY, int mouseX) {
            int addW = 18;
            double virtualMouseX = mouseX + scrollX;
            boolean addHover = virtualMouseX >= curX && virtualMouseX <= curX + addW;
            graphics.fill(curX, tabY, curX + addW, tabY + TAB_HEIGHT, addHover ? 0xFF2A623A : 0xFF222630);
            graphics.renderOutline(curX, tabY, addW, TAB_HEIGHT, addHover ? 0xFF55FF88 : 0xFF3D4455);
            graphics.drawCenteredString(font, "§a+", curX + addW / 2, tabY + 5, 0xFFFFFFFF);
        }

        private void renderScrollButtons(GuiGraphics graphics, Font font, boolean hasLeft, boolean hasRight, int leftMargin, int navBtnW, int tabY, int mouseX, int mouseY) {
            if (hasLeft) {
                int btnX = leftMargin;
                boolean btnHover = mouseX >= btnX && mouseX <= btnX + navBtnW && mouseY >= tabY && mouseY <= tabY + TAB_HEIGHT;
                graphics.fill(btnX, tabY, btnX + navBtnW, tabY + TAB_HEIGHT, btnHover ? 0xFF2A364C : 0xEE11151C);
                graphics.renderOutline(btnX, tabY, navBtnW, TAB_HEIGHT, btnHover ? 0xFF55FF88 : 0xFF353C4D);
                graphics.drawCenteredString(font, "§a«", btnX + navBtnW / 2, tabY + 5, btnHover ? 0xFF55FF88 : 0xFF88AA99);
            }
            if (hasRight) {
                int btnX = screen.getScreenWidth() - navBtnW - 2;
                boolean btnHover = mouseX >= btnX && mouseX <= btnX + navBtnW && mouseY >= tabY && mouseY <= tabY + TAB_HEIGHT;
                graphics.fill(btnX, tabY, btnX + navBtnW, tabY + TAB_HEIGHT, btnHover ? 0xFF2A364C : 0xEE11151C);
                graphics.renderOutline(btnX, tabY, navBtnW, TAB_HEIGHT, btnHover ? 0xFF55FF88 : 0xFF353C4D);
                graphics.drawCenteredString(font, "§a»", btnX + navBtnW / 2, tabY + 5, btnHover ? 0xFF55FF88 : 0xFF88AA99);
            }
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int tabY = screen.getPageTabY();
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) {
                commitRename();
                return false;
            }

            ApiStoragePages.Page activePage = ApiStorage.getInstance().getActivePage();
            if (activePage != null && activePage.isModuleSubPage()) {
                if (activePage.getParentPageId().isEmpty() || ApiStorage.PageRegistry.resolvePage(activePage.getParentPageId()) == null) {
                    ApiStorage.getInstance().cleanupOrphanSubpages();
                    screen.rebuildBoardWidgets();
                    return true;
                }
                return handleBreadcrumbClick(activePage, mouseX, mouseY, button, tabY);
            }

            Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
            List<String> pageTitles = getPageTitles();
            int activeIdx = getActivePageIndex();

            int leftMargin = screen.getDynamicLeftMargin();
            int totalWidth = calculateTotalWidth(pageTitles, font, activeIdx);
            int navBtnW = 16;
            int rightPadding = 16;
            this.maxScrollX = Math.max(0, (totalWidth + rightPadding) - (screen.getScreenWidth() - leftMargin));
            this.scrollX = Math.max(0, Math.min(maxScrollX, scrollX));

            if (handleNavigationButtonClick(mouseX, button, leftMargin, navBtnW)) {
                return true;
            }

            double virtualMouseX = mouseX + scrollX;
            int curX = leftMargin;

            for (int i = 0; i < pageTitles.size(); i++) {
                String pageName = pageTitles.get(i);
                boolean isActive = (i == activeIdx);
                String prefix = resolveTabPrefix(i, isActive);
                ApiModelTypes.Voltage vTier = resolveTabVoltageTier(i);
                int textW = CalcBoardClient.Safety.getStringWidth(font, prefix + pageName);
                int tabW = computeTabWidth(font, pageName, prefix, pageTitles.size(), vTier);

                if (virtualMouseX >= curX && virtualMouseX <= curX + tabW) {
                    return handleTabItemClick(i, pageName, activeIdx, button, virtualMouseX, mouseY, curX, tabW, textW, tabY, vTier);
                }
                curX += tabW + 3;
            }

            int addW = 18;
            if (virtualMouseX >= curX && virtualMouseX <= curX + addW && button == 0) {
                return handleAddPageClick();
            }

            if (maxScrollX > 0 && mouseX <= (curX + addW + 20) && (button == 0 || button == 2)) {
                commitRename();
                resetCanvasInteraction();
                this.isDraggingTabBar = true;
                this.dragStartX = mouseX;
                this.initialScrollX = this.scrollX;
                this.hasDragged = false;
                return true;
            }

            commitRename();
            return false;
        }

        private List<String> getPageTitles() {
            List<String> titles = new ArrayList<>();
            for (ApiStoragePages.Page p : ApiStorage.getInstance().getOpenPages()) {
                titles.add(p.getName());
            }
            if (titles.isEmpty()) {
                titles.add("Page 1");
            }
            return titles;
        }

        private int getActivePageIndex() {
            ApiStorage bm = ApiStorage.getInstance();
            ApiStoragePages.Page activePage = bm.getActivePage();
            String activeId = (activePage != null) ? activePage.getId() : null;
            if (activeId == null) return 0;
            List<ApiStoragePages.Page> openPages = bm.getOpenPages();
            for (int i = 0; i < openPages.size(); i++) {
                if (openPages.get(i).getId().equals(activeId)) {
                    return i;
                }
            }
            return 0;
        }

        private boolean handleNavigationButtonClick(double mouseX, int button, int leftMargin, int navBtnW) {
            boolean hasLeftBtn = maxScrollX > 0 && scrollX > 1;
            if (hasLeftBtn && mouseX <= leftMargin + navBtnW + 2 && button == 0) {
                commitRename();
                this.scrollX = Math.max(0, this.scrollX - 80);
                playClickSound();
                return true;
            }

            boolean hasRightBtn = maxScrollX > 0 && scrollX < maxScrollX - 1;
            if (hasRightBtn && mouseX >= screen.getScreenWidth() - navBtnW - 4 && mouseX <= screen.getScreenWidth() && button == 0) {
                commitRename();
                this.scrollX = Math.min(maxScrollX, this.scrollX + 80);
                playClickSound();
                return true;
            }

            return false;
        }

        private boolean handleTabItemClick(int index, String pageName, int activeIdx, int button, double virtualMouseX, double mouseY, int curX, int tabW, int textW, int tabY, ApiModelTypes.Voltage vTier) {
            int pageCount = ApiStorage.getInstance().getOpenPages().size();
            boolean isCloseIconClicked = pageCount > 1 && virtualMouseX >= curX + tabW - 14 && virtualMouseX <= curX + tabW - 2 && button == 0;
            boolean isMiddleClicked = (button == 2);
            if (isCloseIconClicked || isMiddleClicked) {
                return handleCloseTabClick(index, pageName);
            }

            if (editingPageIndex != index) {
                Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
                int badgeW = getBadgeWidth(font, vTier);
                boolean hasClose = pageCount > 1;
                int badgeX = hasClose ? (curX + tabW - 14 - badgeW) : (curX + tabW - 4 - badgeW);
                int badgeY = tabY + 3;
                int badgeH = 12;

                if (virtualMouseX >= badgeX && virtualMouseX <= badgeX + badgeW && mouseY >= badgeY && mouseY <= badgeY + badgeH) {
                    return handleBadgeClick(index, activeIdx, button);
                }
            }

            long now = System.currentTimeMillis();
            boolean isDoubleClick = (now - lastClickTime < 350 && lastClickedTabIdx == index && button == 0);
            boolean isRightClick = (button == 1);

            if (isRightClick && CalcBoardClient.Safety.isShiftDown()) {
                ApiStorage bm = ApiStorage.getInstance();
                List<ApiStoragePages.Page> openPages = bm.getOpenPages();
                if (index < openPages.size()) {
                    screen.openTemplateCloneDialog(openPages.get(index));
                    return true;
                }
            }

            if (isRightClick) {
                ApiStorage bm = ApiStorage.getInstance();
                List<ApiStoragePages.Page> openPages = bm.getOpenPages();
                if (index < openPages.size()) {
                    performTabSwitch(index, activeIdx);
                    screen.openPageSettingsDialog(openPages.get(index));
                    playClickSound();
                    return true;
                }
            }

            if (isDoubleClick) {
                startRename(index, pageName, curX + 16, tabY + 1, textW + 10);
                lastClickTime = 0;
                lastClickedTabIdx = -1;
                return true;
            }

            if (button == 0) {
                lastClickTime = now;
                lastClickedTabIdx = index;
                commitRename();
                return performTabSwitch(index, activeIdx);
            }

            return true;
        }

        private boolean handleBadgeClick(int index, int activeIdx, int button) {
            ApiStorage bm = ApiStorage.getInstance();
            List<ApiStoragePages.Page> openPages = bm.getOpenPages();
            if (index >= openPages.size()) return false;
            ApiStoragePages.Page page = openPages.get(index);

            if (button == 0) {
                cyclePageVoltageTier(page, true);
                playClickSound();
                return true;
            } else if (button == 1) {
                performTabSwitch(index, activeIdx);
                screen.openPageSettingsDialog(page);
                playClickSound();
                return true;
            }
            return false;
        }

        private boolean handleCloseTabClick(int index, String pageName) {
            commitRename();

            ApiStorage bm = ApiStorage.getInstance();
            List<ApiStoragePages.Page> openPages = bm.getOpenPages();
            if (index >= openPages.size()) return false;
            ApiStoragePages.Page targetPage = openPages.get(index);

            if (CalcBoardClient.Safety.isShiftDown()) {
                int actualPageIndex = bm.getPages().indexOf(targetPage);
                if (actualPageIndex >= 0) {
                    screen.openDeletePageDialog(actualPageIndex, pageName);
                }
                return true;
            }

            resetCanvasInteraction();

            bm.closeTab(targetPage.getId());
            ApiStoragePages.Page active = bm.getActivePage();
            if (active != null) {
                screen.setPanX(active.getPanX());
                screen.setPanY(active.getPanY());
                screen.setZoom(active.getZoom());
            }
            screen.rebuildBoardWidgets();
            playClickSound();
            return true;
        }

        private void resetCanvasInteraction() {
            if (screen.getCanvasHandler() != null) {
                screen.getCanvasHandler().getStateMachine().returnToIdle();
                screen.getCanvasHandler().getWireHandler().cancelWireDrag();
            }
        }

        private boolean performTabSwitch(int index, int activeIdx) {
            resetCanvasInteraction();

            if (ClientTutorial.getInstance().isActive() && index != activeIdx) {
                screen.openTutorialExitDialog(index);
                return true;
            }

            ApiStorage bm = ApiStorage.getInstance();
            List<ApiStoragePages.Page> openPages = bm.getOpenPages();
            if (index < openPages.size()) {
                ApiStoragePages.Page targetPage = openPages.get(index);
                ApiStoragePages.Page activePage = bm.getActivePage();
                String activeId = (activePage != null) ? activePage.getId() : null;
                if (!targetPage.getId().equals(activeId)) {
                    screen.openPage(targetPage.getId());
                    playClickSound();
                }
            }
            return true;
        }

        private boolean handleAddPageClick() {
            commitRename();

            resetCanvasInteraction();

            ApiStorage bm = ApiStorage.getInstance();
            ApiStoragePages.Page cur = bm.getActivePage();
            if (cur != null) {
                cur.setPanX(screen.getPanX());
                cur.setPanY(screen.getPanY());
                cur.setZoom(screen.getZoom());
            }

            bm.addPage("Page " + (bm.getPages().size() + 1));
            ApiStoragePages.Page next = bm.getActivePage();
            if (next != null) {
                screen.setPanX(next.getPanX());
                screen.setPanY(next.getPanY());
                screen.setZoom(next.getZoom());
            }
            screen.rebuildBoardWidgets();
            playClickSound();
            return true;
        }

        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (isDraggingTabBar) {
                isDraggingTabBar = false;
                return true;
            }
            return false;
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (isDraggingTabBar && maxScrollX > 0) {
                double delta = dragStartX - mouseX;
                this.scrollX = Math.max(0, Math.min(maxScrollX, initialScrollX + delta));
                if (Math.abs(delta) > 3) {
                    this.hasDragged = true;
                }
                return true;
            }
            return false;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            int tabY = screen.getPageTabY();
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) {
                return false;
            }

            int hoveredBadgeTabIdx = findHoveredBadgeTabIndex(mouseX, mouseY);
            if (hoveredBadgeTabIdx >= 0) {
                ApiStorage bm = ApiStorage.getInstance();
                List<ApiStoragePages.Page> openPages = bm.getOpenPages();
                if (hoveredBadgeTabIdx < openPages.size()) {
                    ApiStoragePages.Page page = openPages.get(hoveredBadgeTabIdx);
                    cyclePageVoltageTier(page, delta > 0);
                    playClickSound();
                    return true;
                }
            }

            if (maxScrollX > 0) {
                commitRename();
                this.scrollX = Math.max(0, Math.min(maxScrollX, scrollX - delta * 30));
                return true;
            }
            return false;
        }

        private boolean testEditing = false;

        public boolean isEditing() {
            return testEditing || (editingPageIndex >= 0 && renameBox != null);
        }

        public void setEditingForTest(boolean editing) {
            this.testEditing = editing;
        }

        public EditBox getRenameBox() {
            return renameBox;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (isEditing()) {
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    commitRename();
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                    editingPageIndex = -1;
                    renameBox = null;
                    return true;
                }
                if (renameBox != null) {
                    renameBox.keyPressed(keyCode, scanCode, modifiers);
                }
                return true;
            }
            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (editingPageIndex >= 0 && renameBox != null) {
                return renameBox.charTyped(codePoint, modifiers);
            }
            return false;
        }

        private void startRename(int index, String currentName, int x, int y, int width) {
            if (screen.getPageBrowserDrawer() != null) {
                screen.getPageBrowserDrawer().clearSearchFocus();
            }
            this.editingPageIndex = index;
            Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
            this.renameBox = new EditBox(font, x, y, Math.max(width, 70), 16, Component.literal(""));
            this.renameBox.setValue(currentName);
            this.renameBox.setFocused(true);
        }

        private void commitRename() {
            if (editingPageIndex < 0 || renameBox == null) return;
            String newName = renameBox.getValue().trim();
            int pageIdx = editingPageIndex;
            editingPageIndex = -1;
            renameBox = null;

            if (newName.isEmpty()) {
                screen.rebuildBoardWidgets();
                return;
            }

            commitLocalPageRename(pageIdx, newName);
            screen.rebuildBoardWidgets();
        }

        private void commitLocalPageRename(int pageIndex, String newName) {
            ApiStorage bm = ApiStorage.getInstance();
            List<ApiStoragePages.Page> openPages = bm.getOpenPages();
            if (pageIndex < 0 || pageIndex >= openPages.size()) return;

            ApiStoragePages.Page targetPage = openPages.get(pageIndex);
            int actualIndex = bm.getPages().indexOf(targetPage);
            if (actualIndex >= 0) {
                bm.renamePage(actualIndex, newName);
            }
        }

        private int calculateTotalWidth(List<String> titles, Font font, int activeIdx) {
            int width = 0;
            for (int i = 0; i < titles.size(); i++) {
                String prefix = resolveTabPrefix(i, i == activeIdx);
                ApiModelTypes.Voltage vTier = resolveTabVoltageTier(i);
                width += computeTabWidth(font, titles.get(i), prefix, titles.size(), vTier) + 3;
            }
            return width;
        }

        private String resolveTabPrefix(int index, boolean isActive) {
            ApiStorage bm = ApiStorage.getInstance();
            List<ApiStoragePages.Page> openPages = bm.getOpenPages();
            if (index >= openPages.size()) return "";
            ApiStoragePages.Page page = openPages.get(index);
            boolean isPinned = page.isPinned();
            boolean isAe2 = com.gtceu.calcboard.IntegrationAe2.Patterns.getInstance().isPageBound(page.getId());
            return getTabPrefix(isAe2, isPinned, isActive);
        }

        private int computeTabWidth(Font font, String pageName, String prefix, int totalTabCount, ApiModelTypes.Voltage vTier) {
            int textW = CalcBoardClient.Safety.getStringWidth(font, prefix + pageName);
            int badgeW = getBadgeWidth(font, vTier) + 4;
            return textW + badgeW + (totalTabCount > 1 ? 26 : 16);
        }

        private int getBadgeWidth(Font font, ApiModelTypes.Voltage vTier) {
            String text = (vTier != null) ? ("⚡" + vTier.getName()) : "⚡Auto";
            return CalcBoardClient.Safety.getStringWidth(font, text) + 4;
        }

        private ApiModelTypes.Voltage resolveTabVoltageTier(int index) {
            ApiStorage bm = ApiStorage.getInstance();
            List<ApiStoragePages.Page> openPages = bm.getOpenPages();
            if (index >= openPages.size()) return null;
            return openPages.get(index).getDefaultVoltageTier();
        }

        private String getTabPrefix(boolean isAe2, boolean isPinned, boolean isActive) {
            if (isAe2 && isPinned) {
                return "§b⚡§e★ ";
            } else if (isAe2) {
                return "§b⚡ ";
            } else if (isPinned) {
                return isActive ? "§a★ " : "§e★ ";
            }
            return "";
        }

        private void playClickSound() {
            CalcBoardClient.Safety.playSoundSafely(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
            );
        }

        private void renderBreadcrumbBar(GuiGraphics graphics, Font font, ApiStoragePages.Page activePage, int mouseX, int mouseY, int tabY) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300.0f);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

            int curX = screen.getDynamicLeftMargin();
            String backLabel = "⮌ " + Component.translatable("gui.gtcalcboard.subpage.back").getString();
            int backW = font.width(backLabel) + 10;
            boolean backHover = mouseX >= curX && mouseX <= curX + backW && mouseY >= tabY && mouseY <= tabY + TAB_HEIGHT;

            graphics.fill(curX, tabY, curX + backW, tabY + TAB_HEIGHT, backHover ? 0xFF2A364C : 0xFF1C2230);
            graphics.renderOutline(curX, tabY, backW, TAB_HEIGHT, backHover ? 0xFF5588DD : 0xFF353C4D);
            graphics.drawString(font, backLabel, curX + 5, tabY + 5, backHover ? 0xFF93C5FD : 0xFF60A5FA, false);

            curX += backW + 8;
            String parentName = "";
            if (!activePage.getParentPageId().isEmpty()) {
                ApiStoragePages.Page parent = ApiStorage.PageRegistry.resolvePage(activePage.getParentPageId());
                parentName = parent != null ? parent.getName() : "";
            }
            if (parentName.isEmpty()) parentName = "Main";
            String parentText = parentName + "  >  ";
            int parentW = font.width(parentText);
            boolean parentHover = mouseX >= curX && mouseX <= curX + parentW && mouseY >= tabY && mouseY <= tabY + TAB_HEIGHT;
            graphics.drawString(font, parentText, curX, tabY + 5, parentHover ? 0xFF55FF88 : 0xFFAAAAAA, false);

            curX += parentW;
            String modName = "📦 " + activePage.getName();
            graphics.drawString(font, modName, curX, tabY + 5, 0xFFE0E7FF, false);

            renderAddPinsButton(graphics, font, curX + font.width(modName) + 10, tabY, mouseX, mouseY);

            graphics.pose().popPose();
        }

        private void renderAddPinsButton(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            String label = "⇄ " + Component.translatable("gui.gtcalcboard.menu.add_module_pins").getString();
            addPinsButtonX = x;
            addPinsButtonWidth = font.width(label) + 10;
            boolean hover = isAddPinsButtonHovered(mouseX, mouseY, y);
            graphics.fill(x, y, x + addPinsButtonWidth, y + TAB_HEIGHT, hover ? 0xFF1F4D3A : 0xFF16352A);
            graphics.renderOutline(x, y, addPinsButtonWidth, TAB_HEIGHT, hover ? 0xFF34D399 : 0xFF10B981);
            graphics.drawString(font, label, x + 5, y + 5, hover ? 0xFFFFFFFF : 0xFFA7F3D0, false);
        }

        private boolean isAddPinsButtonHovered(double mouseX, double mouseY, int y) {
            return addPinsButtonWidth > 0 && mouseX >= addPinsButtonX && mouseX <= addPinsButtonX + addPinsButtonWidth
                    && mouseY >= y && mouseY <= y + TAB_HEIGHT;
        }

        private boolean handleBreadcrumbClick(ApiStoragePages.Page activePage, double mouseX, double mouseY, int button, int tabY) {
            if (button == 0 && isAddPinsButtonHovered(mouseX, mouseY, tabY)) {
                screen.addMissingModulePins();
                playClickSound();
                return true;
            }

            Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
            int curX = screen.getDynamicLeftMargin();
            String backLabel = "⮌ " + Component.translatable("gui.gtcalcboard.subpage.back").getString();
            int backW = CalcBoardClient.Safety.getStringWidth(font, backLabel) + 10;

            if (mouseX >= curX && mouseX <= curX + backW && button == 0) {
                screen.returnToParentPage();
                return true;
            }

            curX += backW + 8;
            String parentName = "";
            if (!activePage.getParentPageId().isEmpty()) {
                ApiStoragePages.Page parent = ApiStorage.PageRegistry.resolvePage(activePage.getParentPageId());
                parentName = parent != null ? parent.getName() : "";
            }
            if (parentName.isEmpty()) parentName = "Main";
            String parentText = parentName + "  >  ";
            int parentW = CalcBoardClient.Safety.getStringWidth(font, parentText);

            if (mouseX >= curX && mouseX <= curX + parentW && button == 0) {
                screen.returnToParentPage();
                return true;
            }

            return false;
        }

        private int findHoveredBadgeTabIndex(double mouseX, double mouseY) {
            int tabY = screen.getPageTabY();
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) return -1;

            Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
            List<String> pageTitles = getPageTitles();
            int activeIdx = getActivePageIndex();
            int leftMargin = screen.getDynamicLeftMargin();
            double virtualMouseX = mouseX + scrollX;
            int curX = leftMargin;

            for (int i = 0; i < pageTitles.size(); i++) {
                String pageName = pageTitles.get(i);
                boolean isActive = (i == activeIdx);
                String prefix = resolveTabPrefix(i, isActive);
                ApiModelTypes.Voltage vTier = resolveTabVoltageTier(i);
                int tabW = computeTabWidth(font, pageName, prefix, pageTitles.size(), vTier);

                if (editingPageIndex != i) {
                    int badgeW = getBadgeWidth(font, vTier);
                    boolean hasClose = pageTitles.size() > 1;
                    int badgeX = hasClose ? (curX + tabW - 14 - badgeW) : (curX + tabW - 4 - badgeW);
                    int badgeY = tabY + 3;
                    int badgeH = 12;

                    if (virtualMouseX >= badgeX && virtualMouseX <= badgeX + badgeW && mouseY >= badgeY && mouseY <= badgeY + badgeH) {
                        return i;
                    }
                }
                curX += tabW + 3;
            }
            return -1;
        }

        private void cyclePageVoltageTier(ApiStoragePages.Page page, boolean forward) {
            page.cycleVoltageTier(forward);
            ApiStorage.getInstance().saveForCurrentContext();
            screen.rebuildBoardWidgets();
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            int hoveredBadgeTabIdx = findHoveredBadgeTabIndex(mouseX, mouseY);
            if (hoveredBadgeTabIdx < 0) return;

            ApiStorage bm = ApiStorage.getInstance();
            List<ApiStoragePages.Page> openPages = bm.getOpenPages();
            if (hoveredBadgeTabIdx >= openPages.size()) return;

            ApiStoragePages.Page page = openPages.get(hoveredBadgeTabIdx);
            ApiModelTypes.Voltage vTier = page.getDefaultVoltageTier();

            String tierText = (vTier != null) ? (vTier.getFormatCode() + vTier.getName()) : "§bAuto";

            List<Component> tooltipLines = new ArrayList<>();
            tooltipLines.add(Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_title", tierText));
            tooltipLines.add(Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_cycle"));
            tooltipLines.add(Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_settings"));
            com.gtceu.calcboard.ClientRenderTooltips.Board.renderComponentTooltip(
                    graphics, font, tooltipLines, mouseX, mouseY, screen.getScreenWidth(), screen.getScreenHeight()
            );
        }
    }
}
