package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class ClientDialogPages {
    private ClientDialogPages() {}

    private static void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static void drawButton(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol, int bg, int border) {
        boolean hover = inside(mx, my, bx, by, bw, bh);
        graphics.fill(bx, by, bx + bw, by + bh, hover ? bg + 0x00151515 : bg);
        graphics.renderOutline(bx, by, bw, bh, hover ? 0xFFFFFFFF : border);
        graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, textCol);
    }

    private static boolean contains(String text, String query) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(query);
    }

    /**
     * A searchable list dialog: typing filters the list, arrow keys move the selection,
     * and Enter or a click picks a row. Lang keys share the given prefix.
     */
    abstract static class PickList<T> implements ClientDialog.Modal {
        protected final ClientGuiScreen screen;
        private final String keyPrefix;
        private final String titleIcon;
        private final int width;
        private final int height;
        private final int rowHeight;
        private final int listHeight;

        protected boolean visible = false;
        protected EditBox searchBox;
        private int selectedIndex = 0;
        private double scrollY = 0;
        protected final List<T> results = new ArrayList<>();

        PickList(ClientGuiScreen screen, String keyPrefix, String titleIcon, int width, int height, int rowHeight, int listHeight) {
            this.screen = screen;
            this.keyPrefix = keyPrefix;
            this.titleIcon = titleIcon;
            this.width = width;
            this.height = height;
            this.rowHeight = rowHeight;
            this.listHeight = listHeight;
        }

        /** Fills {@link #results} for the lowercase query. */
        protected abstract void fillResults(String query);

        /** Whether the row is the one currently in use, which gets a green highlight. */
        protected abstract boolean isCurrent(T item);

        protected abstract void renderRowContent(GuiGraphics graphics, Font font, T item, int listX, int rowY, int listW, boolean current);

        protected abstract void onPick(T item);

        @Override
        public boolean isVisible() {
            return visible;
        }

        protected void show() {
            this.visible = true;
            this.scrollY = 0;
            this.selectedIndex = 0;
            this.searchBox = new EditBox(Minecraft.getInstance().font, (screen.width - width) / 2 + 12, (screen.height - height) / 2 + 28,
                    width - 24, 16, Component.translatable(keyPrefix + "hint"));
            this.searchBox.setMaxLength(64);
            this.searchBox.setFocused(true);
            this.searchBox.setValue("");
        }

        @Override
        public void close() {
            this.visible = false;
            this.searchBox = null;
        }

        protected void updateSearchResults() {
            results.clear();
            fillResults(searchBox != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "");
            if (selectedIndex >= results.size()) {
                selectedIndex = Math.max(0, results.size() - 1);
            }
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible) return;
            GuiGraphics graphics = context.graphics();
            int screenWidth = context.screenWidth();
            int screenHeight = context.screenHeight();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            int x = (screenWidth - width) / 2;
            int y = (screenHeight - height) / 2;

            graphics.fill(0, 0, screenWidth, screenHeight, 0x99000000);
            graphics.fill(x, y, x + width, y + height, 0xF0161A22);
            graphics.renderOutline(x, y, width, height, 0xFF353C4D);
            graphics.renderOutline(x + 1, y + 1, width - 2, height - 2, 0xFF0D1117);

            graphics.drawString(font, titleIcon + Component.translatable(keyPrefix + "title").getString(), x + 12, y + 10, 0xFFFFFFFF, false);
            graphics.drawString(font, "§7[ESC] " + Component.translatable("gui.gtcalcboard.dialog.btn_close").getString(), x + width - 50, y + 10, 0xFFAAAAAA, false);

            searchBox.setX(x + 12);
            searchBox.setY(y + 28);
            searchBox.render(graphics, mouseX, mouseY, 0.0f);

            int listX = x + 10;
            int listY = y + 50;
            int listW = width - 20;
            graphics.fill(listX, listY, listX + listW, listY + listHeight, 0xFF0F131A);
            graphics.renderOutline(listX, listY, listW, listHeight, 0xFF2A303C);

            int visibleRows = listHeight / rowHeight;
            scrollY = Math.max(0, Math.min(Math.max(0, results.size() - visibleRows), scrollY));

            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listHeight - 1);
            if (results.isEmpty()) {
                graphics.drawCenteredString(font, "§7" + Component.translatable(keyPrefix + "no_results").getString(), listX + listW / 2, listY + listHeight / 2 - 4, 0xFF888888);
            }
            int startIdx = (int) scrollY;
            for (int i = startIdx; i < results.size() && (i - startIdx) < visibleRows + 1; i++) {
                T item = results.get(i);
                int rowY = listY + 2 + (i - startIdx) * rowHeight;
                boolean selected = i == selectedIndex;
                boolean hovered = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= rowY && mouseY < rowY + rowHeight - 2;
                boolean current = isCurrent(item);
                int bg = selected ? 0xFF26334D : (hovered ? 0xFF1C2433 : (current ? 0xFF18281F : 0));
                int border = selected ? 0xFF5588DD : (current ? 0xFF356B48 : 0);
                if (bg != 0) {
                    graphics.fill(listX + 2, rowY, listX + listW - 2, rowY + rowHeight - 2, bg);
                }
                if (border != 0) {
                    graphics.renderOutline(listX + 2, rowY, listW - 4, rowHeight - 2, border);
                }
                renderRowContent(graphics, font, item, listX, rowY, listW, current);
            }
            ClientGui.Scissor.disableScissor(graphics);

            graphics.drawString(font, "§8[↑/↓] " + Component.translatable(keyPrefix + "nav_hint").getString() + "  [Enter] " + Component.translatable(keyPrefix + "select_hint").getString(), x + 12, y + height - 12, 0xFF777777, false);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            if (!visible) return false;
            int x = (screenWidth - width) / 2;
            int y = (screenHeight - height) / 2;
            if (!inside(mouseX, mouseY, x, y, width, height)) {
                close();
                return true;
            }
            int listY = y + 50;
            if (inside(mouseX, mouseY, x + 10, listY, width - 20, listHeight)) {
                int clickedIdx = (int) scrollY + ((int) (mouseY - listY - 2) / rowHeight);
                if (clickedIdx >= 0 && clickedIdx < results.size()) {
                    selectedIndex = clickedIdx;
                    confirmSelection();
                    return true;
                }
            }
            searchBox.mouseClicked(mouseX, mouseY, button);
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;
            scrollY = Math.max(0, scrollY - delta);
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
                if (!results.isEmpty()) {
                    int step = keyCode == GLFW.GLFW_KEY_UP ? -1 : 1;
                    selectedIndex = (selectedIndex + step + results.size()) % results.size();
                    int visibleRows = listHeight / rowHeight;
                    if (selectedIndex < scrollY) {
                        scrollY = selectedIndex;
                    } else if (selectedIndex >= scrollY + visibleRows) {
                        scrollY = selectedIndex - visibleRows + 1;
                    }
                }
            } else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                confirmSelection();
            } else {
                searchBox.keyPressed(keyCode, scanCode, modifiers);
                updateSearchResults();
            }
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (searchBox.charTyped(codePoint, modifiers)) {
                updateSearchResults();
            }
            return true;
        }

        private void confirmSelection() {
            if (selectedIndex >= 0 && selectedIndex < results.size()) {
                onPick(results.get(selectedIndex));
                playClickSound();
            }
            close();
        }
    }

    /**
     * Modal dialog for searching and selecting remote source junctions across workspace pages.
     * Supports filtering candidates by page name, junction label, or resource display name.
     */
    public static class SourceSearch extends PickList<SourceSearch.SourceCandidate> {

        private CoreModelNode consumerNode;
        private String selectedPageId;
        private String selectedNodeId;
        private BiConsumer<String, String> onSelectCallback;
        private final List<SourceCandidate> allCandidates = new ArrayList<>();

        public record SourceCandidate(
                CoreStoragePages.Page page,
                CoreModelNode junctionNode,
                CoreModelRecipe.Stack resource,
                double surplus,
                boolean matchesTargetResource
        ) {}

        public SourceSearch(ClientGuiScreen screen) {
            super(screen, "gui.gtcalcboard.cross_page_search.", "§6🔍 ", 350, 230, 26, 230 - 64);
        }

        public void open(CoreModelNode consumerNode, String initialPageId, String initialNodeId, BiConsumer<String, String> onSelect) {
            this.consumerNode = consumerNode;
            this.selectedPageId = initialPageId;
            this.selectedNodeId = initialNodeId;
            this.onSelectCallback = onSelect;
            show();

            allCandidates.clear();
            CoreStoragePages.Page active = CoreStorage.getInstance().getActivePage();
            String activeId = active != null ? active.getId() : "";
            CoreModelRecipe.Stack targetResource = targetResource();
            for (CoreStoragePages.Page page : CoreStorage.getInstance().getPages()) {
                if (page == null || page.getId().equals(activeId) || page.getGraph() == null) continue;
                for (CoreModelNode node : page.getGraph().getNodes()) {
                    if (!node.isReroute()) continue;
                    CoreModelRecipe.Stack rStack = node.getRerouteIngredient();
                    boolean matches = targetResource != null && rStack != null && targetResource.matches(rStack);
                    double surplus = CoreSolverWorkspace.calculateSourceJunctionMetrics(page, node).availableSurplus();
                    allCandidates.add(new SourceCandidate(page, node, rStack, surplus, matches));
                }
            }
            updateSearchResults();
        }

        private CoreModelRecipe.Stack targetResource() {
            return consumerNode != null ? consumerNode.getRerouteIngredient() : null;
        }

        @Override
        public void close() {
            super.close();
            this.consumerNode = null;
            this.onSelectCallback = null;
            this.allCandidates.clear();
            this.results.clear();
        }

        @Override
        protected void fillResults(String query) {
            boolean hideOthers = targetResource() != null && query.isEmpty();
            for (SourceCandidate candidate : allCandidates) {
                if (hideOthers && !candidate.matchesTargetResource()) continue;
                if (query.isEmpty()
                        || contains(candidate.page().getName(), query)
                        || contains(candidate.page().getFolderPath(), query)
                        || contains(candidate.junctionNode().getName(), query)
                        || (candidate.resource() != null && contains(candidate.resource().getDisplayName(), query))) {
                    results.add(candidate);
                }
            }
            // Candidates carrying the wanted resource come first; the sort keeps the order otherwise.
            results.sort(Comparator.comparing(c -> !c.matchesTargetResource()));
        }

        @Override
        protected boolean isCurrent(SourceCandidate candidate) {
            return candidate.page().getId().equals(selectedPageId) && candidate.junctionNode().getId().equals(selectedNodeId);
        }

        @Override
        protected void renderRowContent(GuiGraphics graphics, Font font, SourceCandidate candidate, int listX, int rowY, int listW, boolean current) {
            CoreModelRecipe.Stack resource = candidate.resource();
            if (resource != null) {
                ClientRender.Ingredients.render(graphics, resource, listX + 6, rowY + 4);
            } else {
                graphics.drawString(font, "↔", listX + 10, rowY + 8, 0xFF94A3B8, false);
            }

            String resName = resource != null ? resource.getDisplayName() : Component.translatable("gui.gtcalcboard.cross_page_search.any_resource").getString();
            graphics.drawString(font, "§f" + font.plainSubstrByWidth(resName, 130), listX + 26, rowY + 3, 0xFFFFFFFF, false);

            CoreStoragePages.Page page = candidate.page();
            String pageName = page.getName() != null && !page.getName().isEmpty() ? page.getName() : page.getId();
            String jName = candidate.junctionNode().getName() != null ? candidate.junctionNode().getName() : candidate.junctionNode().getId();
            graphics.drawString(font, font.plainSubstrByWidth("§8" + pageName + " §7> §b" + jName, 170), listX + 26, rowY + 13, 0xFFCBD5E1, false);

            boolean hasSurplus = candidate.surplus() > 0.0001;
            String rateText = hasSurplus ? "+" + ClientGuiFormat.formatRate(candidate.surplus(), resource) : "0/s";
            graphics.drawString(font, font.plainSubstrByWidth(rateText, 54), listX + listW - 70, rowY + 6, hasSurplus ? 0xFF34D399 : 0xFF94A3B8, false);

            if (current) {
                graphics.drawString(font, "§a✔", listX + listW - 14, rowY + 7, 0xFF55FF88, false);
            }
        }

        @Override
        protected void onPick(SourceCandidate candidate) {
            if (onSelectCallback != null) {
                onSelectCallback.accept(candidate.page().getId(), candidate.junctionNode().getId());
            }
        }
    }

    public static class QuickSwitcher extends PickList<QuickSwitcher.SearchResult> {

        public record SearchResult(int pageIndex, CoreStoragePages.Page page, String displayName, String folderPath) {}

        public QuickSwitcher(ClientGuiScreen screen) {
            super(screen, "gui.gtcalcboard.quick_switcher.", "§6⚡ ", 340, 210, 24, 210 - 60);
        }

        public void open() {
            show();
            updateSearchResults();
        }

        @Override
        protected void fillResults(String query) {
            List<CoreStoragePages.Page> pages = CoreStorage.getInstance().getPages();
            for (int i = 0; i < pages.size(); i++) {
                CoreStoragePages.Page page = pages.get(i);
                String name = page.getName();
                String folder = page.getFolderPath();
                if (query.isEmpty() || name.toLowerCase(Locale.ROOT).contains(query) || folder.toLowerCase(Locale.ROOT).contains(query)) {
                    results.add(new SearchResult(i, page, name, folder));
                }
            }
        }

        @Override
        protected boolean isCurrent(SearchResult sr) {
            return sr.pageIndex == CoreStorage.getInstance().getActivePageIndex();
        }

        @Override
        protected void renderRowContent(GuiGraphics graphics, Font font, SearchResult sr, int listX, int rowY, int listW, boolean current) {
            ItemStack icon = sr.page.getEffectiveRepresentativeIcon();
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, listX + 6, rowY + 3);
            } else {
                graphics.drawString(font, sr.page.isPinned() ? "§e★" : "§7▪", listX + 8, rowY + 6, 0xFFFFFFFF, false);
            }

            boolean isAe2 = CompatAe2.Patterns.getInstance().isPageBound(sr.page.getId());
            String title = (current ? "§a" : "§f") + (isAe2 && !sr.displayName.startsWith("[AE2]") ? "§b[AE2] " : "") + sr.displayName;
            if (!sr.folderPath.isEmpty()) {
                graphics.drawString(font, "§8≡ " + sr.folderPath + " >", listX + 26, rowY + 3, 0xFF888888, false);
                graphics.drawString(font, title, listX + 26, rowY + 12, 0xFFFFFFFF, false);
            } else {
                graphics.drawString(font, title, listX + 26, rowY + 7, 0xFFFFFFFF, false);
            }

            if (current) {
                graphics.drawString(font, "§a✔", listX + listW - 16, rowY + 7, 0xFF55FF88, false);
            }
        }

        @Override
        protected void onPick(SearchResult sr) {
            screen.openPage(sr.page.getId());
            ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(Component.translatable("gui.gtcalcboard.toast.switched_to_page", sr.displayName)));
        }
    }

    /**
     * Confirmation dialog shown before deleting a board page tab.
     * Informs the user that this action cannot be undone.
     */
    public static class DeleteConfirm implements ClientDialog.Modal {
        private static final int MODAL_H = 115;
        private static final int BTN_H = 20;

        private final ClientGuiScreen parent;
        private boolean visible = false;
        private int targetPageIndex = -1;
        private String targetPageName = "";
        private List<String> targetMultiplePageIds = null;

        public DeleteConfirm(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public void open(int pageIndex, String pageName) {
            this.targetPageIndex = pageIndex;
            this.targetPageName = pageName != null ? pageName : "Page " + (pageIndex + 1);
            this.targetMultiplePageIds = null;
            this.visible = true;
        }

        public void openMultiple(List<String> pageIds) {
            this.targetPageIndex = -1;
            this.targetPageName = "";
            this.targetMultiplePageIds = pageIds != null ? new ArrayList<>(pageIds) : null;
            this.visible = true;
        }

        @Override
        public void close() {
            this.visible = false;
            this.targetPageIndex = -1;
            this.targetPageName = "";
            this.targetMultiplePageIds = null;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        private boolean isMultiple() {
            return targetMultiplePageIds != null && !targetMultiplePageIds.isEmpty();
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible) return;
            GuiGraphics graphics = context.graphics();
            int screenW = context.screenWidth();
            int screenH = context.screenHeight();

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
            graphics.fill(0, 0, screenW, screenH, 0x88000000);

            int modalW = Math.min(320, screenW - 24);
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - MODAL_H) / 2;
            Font font = Minecraft.getInstance().font;

            graphics.fill(modalX, modalY, modalX + modalW, modalY + MODAL_H, 0xF5161C26);
            graphics.renderOutline(modalX, modalY, modalW, MODAL_H, 0xFFFF4444);
            graphics.renderOutline(modalX + 1, modalY + 1, modalW - 2, MODAL_H - 2, 0x66FF4444);
            graphics.drawString(font, "§c[!] " + Component.translatable("gui.gtcalcboard.page_delete.title").getString(), modalX + 12, modalY + 10, 0xFFFFFFFF, false);

            // The lang text may hold a literal \n; each paragraph is word-wrapped on its own.
            String desc = isMultiple()
                    ? Component.translatable("gui.gtcalcboard.dialog.delete_multiple_pages_desc", String.valueOf(targetMultiplePageIds.size())).getString()
                    : Component.translatable("gui.gtcalcboard.page_delete.desc", targetPageName).getString();
            List<FormattedCharSequence> allLines = new ArrayList<>();
            for (String paragraph : desc.replace("\\n", "\n").split("\n")) {
                allLines.addAll(font.split(Component.literal("§7" + paragraph), modalW - 24));
            }
            for (int i = 0; i < Math.min(4, allLines.size()); i++) {
                graphics.drawString(font, allLines.get(i), modalX + 12, modalY + 28 + i * 11, 0xFFDDDDDD, false);
            }

            int btnW = (modalW - 32) / 2;
            int btnY = modalY + MODAL_H - BTN_H - 10;
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            drawButton(graphics, font, Component.translatable("gui.gtcalcboard.page_delete.cancel").getString(), modalX + 12, btnY, btnW, BTN_H, mouseX, mouseY, 0xFFFFFFFF, 0xFF282E3B, 0xFF3D4455);
            drawButton(graphics, font, Component.translatable("gui.gtcalcboard.page_delete.confirm").getString(), modalX + modalW - btnW - 12, btnY, btnW, BTN_H, mouseX, mouseY, 0xFFFF6666, 0xFF551111, 0xFFAA2222);

            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
            if (!visible || button != 0) return false;

            int modalW = Math.min(320, screenW - 24);
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - MODAL_H) / 2;
            int btnW = (modalW - 32) / 2;
            int btnY = modalY + MODAL_H - BTN_H - 10;

            if (inside(mouseX, mouseY, modalX + 12, btnY, btnW, BTN_H)) {
                close();
                playClickSound();
            } else if (inside(mouseX, mouseY, modalX + modalW - btnW - 12, btnY, btnW, BTN_H)) {
                executeDelete();
            } else if (!inside(mouseX, mouseY, modalX, modalY, modalW, MODAL_H)) {
                close();
            }
            return true;
        }

        private void executeDelete() {
            CoreStorage storage = CoreStorage.getInstance();
            if (isMultiple()) {
                for (String pid : targetMultiplePageIds) {
                    storage.removePage(pid);
                }
                storage.cleanupOrphanSubpages();
                storage.switchPage(Math.max(0, Math.min(storage.getActivePageIndex(), storage.getPages().size() - 1)));
                syncCameraToActivePage();
                parent.getPageBrowserDrawer().onMultiplePagesDeleted(targetMultiplePageIds);
                parent.rebuildWidgets();
            } else if (targetPageIndex >= 0) {
                List<CoreStoragePages.Page> pages = storage.getPages();
                String removedId = targetPageIndex < pages.size() ? pages.get(targetPageIndex).getId() : null;
                storage.removePage(targetPageIndex);
                syncCameraToActivePage();
                if (removedId != null) {
                    parent.getPageBrowserDrawer().onPageDeleted(removedId);
                }
                parent.rebuildWidgets();
            }
            close();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.0F));
        }

        /** setPanX and friends also update the remembered view used when the board reopens. */
        private void syncCameraToActivePage() {
            CoreStoragePages.Page active = CoreStorage.getInstance().getActivePage();
            if (active != null) {
                parent.setPanX(active.getPanX());
                parent.setPanY(active.getPanY());
                parent.setZoom(active.getZoom());
            }
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                executeDelete();
            }
            return true;
        }
    }

    /**
     * Dedicated modal dialog for configuring page-level target voltage tier,
     * multiblock energy hatch auto-provisioning, and batch tier application.
     */
    public static class Settings implements ClientDialog.Modal {

        private static final int DIALOG_WIDTH = 320;
        private static final int DIALOG_HEIGHT = 230;
        private static final int CHIP_COLS = 4;
        private static final int CHIP_GAP = 6;
        private static final int CHIP_ROW_GAP = 4;
        private static final int CHIP_H = 16;

        private final ClientGuiScreen parent;
        private CoreStoragePages.Page targetPage;
        private boolean visible = false;
        private Component pendingTooltip = null;

        public Settings(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public void open(CoreStoragePages.Page page) {
            this.targetPage = page != null ? page : parent.getActiveBoardPage();
            this.visible = true;
            this.pendingTooltip = null;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        @Override
        public void close() {
            this.visible = false;
            this.pendingTooltip = null;
        }

        /** Chip 0 is Auto; chip i is voltage tier i - 1. */
        private static CoreModelTypes.Voltage chipTier(int i) {
            return i == 0 ? null : CoreModelTypes.Voltage.getByIndex(i - 1);
        }

        private static int chipWidth(int w) {
            return (w - CHIP_GAP * (CHIP_COLS - 1)) / CHIP_COLS;
        }

        private static int chipX(int x, int w, int i) {
            return x + (i % CHIP_COLS) * (chipWidth(w) + CHIP_GAP);
        }

        private static int chipY(int y, int i) {
            return y + (i / CHIP_COLS) * (CHIP_H + CHIP_ROW_GAP);
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible || targetPage == null) return;

            GuiGraphics graphics = context.graphics();
            Font font = Minecraft.getInstance().font;
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            int x = (context.screenWidth() - DIALOG_WIDTH) / 2;
            int y = (context.screenHeight() - DIALOG_HEIGHT) / 2;
            int innerX = x + 16;
            int innerW = DIALOG_WIDTH - 32;

            // Frame, title bar and close cross
            graphics.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xF5101522);
            graphics.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF334155);
            graphics.fill(x, y, x + DIALOG_WIDTH, y + 22, 0xFF1E293B);
            graphics.renderOutline(x, y, DIALOG_WIDTH, 22, 0xFF475569);
            graphics.drawString(font, "📄 " + Component.translatable("gui.gtcalcboard.page_settings.title").getString(), x + 8, y + 7, 0xFFE2E8F0, false);
            int closeX = x + DIALOG_WIDTH - 18;
            graphics.drawString(font, "✕", closeX, y + 6, inside(mouseX, mouseY, closeX, y + 6, 12, 12) ? 0xFFEF4444 : 0xFF94A3B8, false);

            // Page name and folder
            int infoY = y + 28;
            graphics.fill(innerX, infoY, innerX + innerW, infoY + 26, 0xFF182234);
            graphics.renderOutline(innerX, infoY, innerW, 26, 0xFF334155);
            graphics.drawString(font, font.plainSubstrByWidth(targetPage.getName(), innerW - 12), innerX + 6, infoY + 4, 0xFFE2E8F0, false);
            String folder = targetPage.getFolderPath().isEmpty() ? "/" : targetPage.getFolderPath();
            graphics.drawString(font, "📁 " + font.plainSubstrByWidth(folder, innerW - 20), innerX + 6, infoY + 15, 0xFF94A3B8, false);

            renderVoltageGrid(graphics, font, innerX, y + 68, innerW, mouseX, mouseY);
            renderAutoHatchToggle(graphics, font, innerX, y + 158, innerW, mouseX, mouseY);
            renderBatchApplyButton(graphics, font, innerX, y + 188, innerW, mouseX, mouseY);

            if (pendingTooltip != null) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, pendingTooltip, mouseX, mouseY, context.screenWidth(), context.screenHeight());
                pendingTooltip = null;
            }
        }

        private void renderVoltageGrid(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.page_settings.target_voltage").getString(), x, y - 11, 0xFF94A3B8, false);
            int chipW = chipWidth(w);
            CoreModelTypes.Voltage currentTier = targetPage.getDefaultVoltageTier();

            for (int i = 0; i < 16; i++) {
                int cx = chipX(x, w, i);
                int cy = chipY(y, i);
                CoreModelTypes.Voltage tier = chipTier(i);
                boolean isCur = currentTier == tier;
                boolean hov = inside(mouseX, mouseY, cx, cy, chipW, CHIP_H);

                graphics.fill(cx, cy, cx + chipW, cy + CHIP_H, isCur ? 0xFF0284C7 : (hov ? 0xFF334155 : 0xFF1E293B));
                graphics.renderOutline(cx, cy, chipW, CHIP_H, isCur ? 0xFF38BDF8 : (hov ? 0xFF64748B : 0xFF334155));
                graphics.drawCenteredString(font, tier == null ? "Auto" : tier.name(), cx + chipW / 2, cy + 4, isCur ? 0xFFFFFFFF : 0xFF94A3B8);

                if (hov) {
                    this.pendingTooltip = tier == null
                            ? Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto")
                            : Component.literal(tier.getFormatCode() + tier.getName() + " §7(" + String.format(Locale.ROOT, "%,d", tier.getVoltage()) + " EU/t)");
                }
            }
        }

        private void renderAutoHatchToggle(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            boolean autoHatch = targetPage.isAutoEquipEnergyHatches();
            boolean checkHov = inside(mouseX, mouseY, x, y, w, 16);

            graphics.fill(x, y + 1, x + 14, y + 15, autoHatch ? 0xFF0284C7 : (checkHov ? 0xFF334155 : 0xFF1E293B));
            graphics.renderOutline(x, y + 1, 14, 14, autoHatch ? 0xFF38BDF8 : 0xFF475569);
            if (autoHatch) {
                graphics.drawString(font, "✔", x + 3, y + 4, 0xFFFFFFFF, false);
            }
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.page_settings.autohatch_toggle").getString(), x + 18, y + 4, checkHov ? 0xFFFFFFFF : 0xFFCBD5E1, false);
            if (checkHov) {
                this.pendingTooltip = Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip");
            }
        }

        private void renderBatchApplyButton(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            int applicableCount = ClientGuiActions.countBatchApplicableNodes(parent.getGraph(), targetPage.getDefaultVoltageTier());
            boolean canApply = targetPage.getDefaultVoltageTier() != null && applicableCount > 0;
            boolean btnHov = inside(mouseX, mouseY, x, y, w, 22);

            graphics.fill(x, y, x + w, y + 22, canApply ? (btnHov ? 0xFF0369A1 : 0xFF0C4A6E) : 0xFF1E293B);
            graphics.renderOutline(x, y, w, 22, canApply ? (btnHov ? 0xFF38BDF8 : 0xFF0284C7) : 0xFF334155);
            String btnLabel = "⚡ " + Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing", applicableCount).getString();
            graphics.drawCenteredString(font, btnLabel, x + w / 2, y + 7, canApply ? 0xFFFFFFFF : 0xFF64748B);

            if (btnHov) {
                this.pendingTooltip = Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip");
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || targetPage == null) return false;

            int x = (parent.width - DIALOG_WIDTH) / 2;
            int y = (parent.height - DIALOG_HEIGHT) / 2;
            int innerX = x + 16;
            int innerW = DIALOG_WIDTH - 32;

            if (!inside(mouseX, mouseY, x, y, DIALOG_WIDTH, DIALOG_HEIGHT)) {
                close();
                return true;
            }
            if (inside(mouseX, mouseY, x + DIALOG_WIDTH - 18, y + 6, 12, 12)) {
                close();
                playClickSound();
                return true;
            }
            for (int i = 0; i < 16; i++) {
                if (inside(mouseX, mouseY, chipX(innerX, innerW, i), chipY(y + 68, i), chipWidth(innerW), CHIP_H)) {
                    targetPage.setDefaultVoltageTier(chipTier(i));
                    CoreStorage.getInstance().saveForCurrentContext();
                    parent.rebuildBoardWidgets();
                    ClientTutorial.getInstance().onPageSettingsConfigured();
                    playClickSound();
                    return true;
                }
            }
            if (inside(mouseX, mouseY, innerX, y + 158, innerW, 16)) {
                targetPage.setAutoEquipEnergyHatches(!targetPage.isAutoEquipEnergyHatches());
                CoreStorage.getInstance().saveForCurrentContext();
                ClientTutorial.getInstance().onPageSettingsConfigured();
                playClickSound();
                return true;
            }
            if (inside(mouseX, mouseY, innerX, y + 188, innerW, 22)) {
                CoreModelTypes.Voltage currentTier = targetPage.getDefaultVoltageTier();
                if (currentTier != null && ClientGuiActions.countBatchApplicableNodes(parent.getGraph(), currentTier) > 0) {
                    parent.batchApplyPageTargetVoltage();
                    ClientTutorial.getInstance().onPageSettingsConfigured();
                }
                return true;
            }
            return false;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return false;
        }
    }

    /**
     * Modal dialog for inspecting and managing the 1:1 binding between the active page and an AE2 autocrafting pattern.
     */
    public static class PatternBinding implements ClientDialog.Modal {
        private static final int MODAL_H = 130;
        private static final int BTN_W = 80;
        private static final int BTN_H = 20;

        private final ClientGuiScreen parent;
        private boolean visible = false;
        private CoreStoragePages.Page targetPage = null;

        public PatternBinding(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public void open(CoreStoragePages.Page page) {
            this.targetPage = page != null ? page : CoreStorage.getInstance().getActivePage();
            this.visible = true;
        }

        @Override
        public void close() {
            this.visible = false;
            this.targetPage = null;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        /** With a binding, Unbind sits left and Close right; without one, Close is centred. */
        private static int closeButtonX(boolean bound, int modalX, int modalW) {
            return bound ? modalX + modalW - BTN_W - 12 : modalX + (modalW - BTN_W) / 2;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible || targetPage == null) return;
            GuiGraphics graphics = context.graphics();
            int screenW = context.screenWidth();
            int screenH = context.screenHeight();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
            graphics.fill(0, 0, screenW, screenH, 0x88000000);

            int modalW = Math.min(280, screenW - 24);
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - MODAL_H) / 2;
            Font font = Minecraft.getInstance().font;

            graphics.fill(modalX, modalY, modalX + modalW, modalY + MODAL_H, 0xF5161C26);
            graphics.renderOutline(modalX, modalY, modalW, MODAL_H, 0xFF38BDF8);
            graphics.renderOutline(modalX + 1, modalY + 1, modalW - 2, MODAL_H - 2, 0x6638BDF8);
            graphics.drawString(font, "§b⚡ " + Component.translatable("gui.gtcalcboard.ae2.pattern.bind_title").getString(), modalX + 12, modalY + 10, 0xFFFFFFFF, false);
            graphics.drawString(font, "§7Page: §f" + targetPage.getName(), modalX + 12, modalY + 28, 0xFFFFFFFF, false);

            Optional<CompatAe2.Binding> bindingOpt = CompatAe2.Patterns.getInstance().getBindingForPage(targetPage.getId());
            if (bindingOpt.isPresent()) {
                CompatAe2.Binding entry = bindingOpt.get();
                graphics.drawString(font, "§a✔ " + Component.translatable("gui.gtcalcboard.ae2.pattern.bound_to", entry.patternId().getDisplayName()).getString(), modalX + 12, modalY + 46, 0xFF55FF88, false);
                graphics.drawString(font, "§8Key: " + font.plainSubstrByWidth(entry.patternId().getKey(), modalW - 54), modalX + 12, modalY + 62, 0xFFAAAAAA, false);
                if (!entry.patternId().getOutputIcon().isEmpty()) {
                    graphics.renderItem(entry.patternId().getOutputIcon(), modalX + modalW - 32, modalY + 42);
                }
            } else {
                graphics.drawString(font, "§e⚠ " + Component.translatable("gui.gtcalcboard.ae2.pattern.no_page").getString(), modalX + 12, modalY + 46, 0xFFFFAA00, false);
                graphics.drawString(font, "§7Press Shift+A in AE2 Pattern Terminal", modalX + 12, modalY + 62, 0xFF888888, false);
                graphics.drawString(font, "§7or on a pattern item to link.", modalX + 12, modalY + 74, 0xFF888888, false);
            }

            int btnY = modalY + MODAL_H - BTN_H - 10;
            if (bindingOpt.isPresent()) {
                drawButton(graphics, font, Component.translatable("gui.gtcalcboard.ae2.pattern.unbind").getString(), modalX + 12, btnY, BTN_W, BTN_H, mouseX, mouseY, 0xFFFF6666, 0xFF551111, 0xFFAA2222);
            }
            drawButton(graphics, font, Component.translatable("gui.gtcalcboard.dialog.btn_close").getString(), closeButtonX(bindingOpt.isPresent(), modalX, modalW), btnY, BTN_W, BTN_H, mouseX, mouseY, 0xFFFFFFFF, 0xFF282E3B, 0xFF3D4455);

            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
            if (!visible || targetPage == null || button != 0) return false;

            int modalW = Math.min(280, screenW - 24);
            int modalX = (screenW - modalW) / 2;
            int btnY = (screenH - MODAL_H) / 2 + MODAL_H - BTN_H - 10;
            boolean bound = CompatAe2.Patterns.getInstance().getBindingForPage(targetPage.getId()).isPresent();

            if (bound && inside(mouseX, mouseY, modalX + 12, btnY, BTN_W, BTN_H)) {
                CompatAe2.Patterns.getInstance().unbindPage(targetPage.getId());
                playPlayerClick();
                close();
            } else if (inside(mouseX, mouseY, closeButtonX(bound, modalX, modalW), btnY, BTN_W, BTN_H)) {
                playPlayerClick();
                close();
            }
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            }
            return true;
        }

        private static void playPlayerClick() {
            if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.6f, 1.0f);
            }
        }
    }
}
