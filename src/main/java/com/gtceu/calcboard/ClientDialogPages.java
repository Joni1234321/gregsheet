package com.gtceu.calcboard;

import java.util.ArrayList;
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
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class ClientDialogPages {
    private ClientDialogPages() {}

    /**
     * Modal dialog for searching and selecting remote source junctions across workspace pages.
     * Supports filtering candidates by page name, junction label, or resource display name.
     */
    public static class SourceSearch implements ClientDialog.Modal {

        private final ClientGuiScreen screen;
        private boolean visible = false;

        private ApiModelNode consumerNode;
        private String selectedPageId;
        private String selectedNodeId;
        private BiConsumer<String, String> onSelectCallback;

        private EditBox searchBox;
        private int selectedIndex = 0;
        private double scrollY = 0;
        private final List<SourceCandidate> allCandidates = new ArrayList<>();
        private final List<SourceCandidate> filteredCandidates = new ArrayList<>();

        private static final int DIALOG_WIDTH = 350;
        private static final int DIALOG_HEIGHT = 230;
        private static final int ROW_HEIGHT = 26;

        public record SourceCandidate(
                ApiStoragePages.Page page,
                ApiModelNode junctionNode,
                ApiModelRecipe.Stack resource,
                double surplus,
                boolean matchesTargetResource
        ) {}

        public SourceSearch(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public boolean isVisible() {
            return visible;
        }

        public void open(ApiModelNode consumerNode, String initialPageId, String initialNodeId, BiConsumer<String, String> onSelect) {
            this.consumerNode = consumerNode;
            this.selectedPageId = initialPageId;
            this.selectedNodeId = initialNodeId;
            this.onSelectCallback = onSelect;
            this.visible = true;
            this.scrollY = 0;
            this.selectedIndex = 0;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc != null ? mc.font : null;
            int cx = (screen.width - DIALOG_WIDTH) / 2;
            int cy = (screen.height - DIALOG_HEIGHT) / 2;

            if (font != null) {
                this.searchBox = new EditBox(font, cx + 12, cy + 28, DIALOG_WIDTH - 24, 16, Component.translatable("gui.gtcalcboard.cross_page_search.hint"));
                this.searchBox.setMaxLength(64);
                this.searchBox.setFocused(true);
                this.searchBox.setValue("");
            } else {
                this.searchBox = null;
            }

            collectCandidates();
            updateSearchResults();
        }

        public void close() {
            this.visible = false;
            this.consumerNode = null;
            this.onSelectCallback = null;
            this.searchBox = null;
            this.allCandidates.clear();
            this.filteredCandidates.clear();
        }

        private void collectCandidates() {
            allCandidates.clear();
            List<ApiStoragePages.Page> pages = ApiStorage.getInstance() != null ? ApiStorage.getInstance().getPages() : List.of();
            String activeId = ApiStorage.getInstance() != null && ApiStorage.getInstance().getActivePage() != null ? ApiStorage.getInstance().getActivePage().getId() : "";
            ApiModelRecipe.Stack targetResource = consumerNode != null ? consumerNode.getRerouteIngredient() : null;

            for (ApiStoragePages.Page page : pages) {
                if (page == null || page.getId().equals(activeId) || page.getGraph() == null) continue;
                collectCandidatesFromPage(page, targetResource);
            }
        }

        private void collectCandidatesFromPage(ApiStoragePages.Page page, ApiModelRecipe.Stack targetResource) {
            for (ApiModelNode node : page.getGraph().getNodes()) {
                if (!node.isReroute()) continue;

                ApiModelRecipe.Stack rStack = node.getRerouteIngredient();
                boolean matches = (targetResource != null && rStack != null && targetResource.matches(rStack));
                ApiSolverWorkspace.SourceJunctionMetrics metrics = ApiSolverWorkspace.calculateSourceJunctionMetrics(page, node);
                double surplus = metrics.availableSurplus();

                allCandidates.add(new SourceCandidate(page, node, rStack, surplus, matches));
            }
        }

        private void updateSearchResults() {
            filteredCandidates.clear();
            String query = searchBox != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
            ApiModelRecipe.Stack targetResource = consumerNode != null ? consumerNode.getRerouteIngredient() : null;

            List<SourceCandidate> matchingTarget = new ArrayList<>();
            List<SourceCandidate> others = new ArrayList<>();

            for (SourceCandidate candidate : allCandidates) {
                if (!matchesQuery(candidate, query)) continue;

                if (targetResource != null && !candidate.matchesTargetResource() && query.isEmpty()) {
                    continue;
                }

                if (candidate.matchesTargetResource()) {
                    matchingTarget.add(candidate);
                } else {
                    others.add(candidate);
                }
            }

            filteredCandidates.addAll(matchingTarget);
            filteredCandidates.addAll(others);

            if (selectedIndex >= filteredCandidates.size()) {
                selectedIndex = Math.max(0, filteredCandidates.size() - 1);
            }
        }

        private boolean matchesQuery(SourceCandidate candidate, String query) {
            if (query.isEmpty()) return true;

            String pageName = candidate.page().getName();
            if (pageName != null && pageName.toLowerCase(Locale.ROOT).contains(query)) return true;

            String folder = candidate.page().getFolderPath();
            if (folder != null && folder.toLowerCase(Locale.ROOT).contains(query)) return true;

            String junctionName = candidate.junctionNode().getName();
            if (junctionName != null && junctionName.toLowerCase(Locale.ROOT).contains(query)) return true;

            if (candidate.resource() != null) {
                String resourceName = candidate.resource().getDisplayName();
                if (resourceName != null && resourceName.toLowerCase(Locale.ROOT).contains(query)) return true;
            }

            return false;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY) {
            if (!visible) return;

            Font font = Minecraft.getInstance().font;
            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            graphics.fill(0, 0, screenWidth, screenHeight, 0x99000000);
            graphics.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xF0161A22);
            graphics.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF353C4D);
            graphics.renderOutline(x + 1, y + 1, DIALOG_WIDTH - 2, DIALOG_HEIGHT - 2, 0xFF0D1117);

            graphics.drawString(font, "§6🔍 " + Component.translatable("gui.gtcalcboard.cross_page_search.title").getString(), x + 12, y + 10, 0xFFFFFFFF, false);
            graphics.drawString(font, "§7[ESC] " + Component.translatable("gui.gtcalcboard.dialog.btn_close").getString(), x + DIALOG_WIDTH - 50, y + 10, 0xFFAAAAAA, false);

            if (searchBox != null) {
                searchBox.setX(x + 12);
                searchBox.setY(y + 28);
                searchBox.render(graphics, mouseX, mouseY, 0.0f);
            }

            renderResultsList(graphics, font, x, y, mouseX, mouseY);
            graphics.drawString(font, "§8[↑/↓] " + Component.translatable("gui.gtcalcboard.cross_page_search.nav_hint").getString() + "  [Enter] " + Component.translatable("gui.gtcalcboard.cross_page_search.select_hint").getString(), x + 12, y + DIALOG_HEIGHT - 12, 0xFF777777, false);
        }

        private void renderResultsList(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            int listX = x + 10;
            int listY = y + 50;
            int listW = DIALOG_WIDTH - 20;
            int listH = DIALOG_HEIGHT - 64;

            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF0F131A);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF2A303C);

            int visibleRows = listH / ROW_HEIGHT;
            int maxScroll = Math.max(0, filteredCandidates.size() - visibleRows);
            scrollY = Math.max(0, Math.min(maxScroll, scrollY));

            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);

            if (filteredCandidates.isEmpty()) {
                graphics.drawCenteredString(font, "§7" + Component.translatable("gui.gtcalcboard.cross_page_search.no_results").getString(), listX + listW / 2, listY + listH / 2 - 4, 0xFF888888);
                ClientGui.Scissor.disableScissor(graphics);
                return;
            }

            int startIdx = (int) scrollY;
            for (int i = startIdx; i < filteredCandidates.size() && (i - startIdx) < visibleRows + 1; i++) {
                renderCandidateRow(graphics, font, filteredCandidates.get(i), i, listX, listY, listW, i - startIdx, mouseX, mouseY);
            }

            ClientGui.Scissor.disableScissor(graphics);
        }

        private void renderCandidateRow(GuiGraphics graphics, Font font, SourceCandidate candidate, int index, int listX, int listY, int listW, int rowOffset, int mouseX, int mouseY) {
            int rowY = listY + 2 + rowOffset * ROW_HEIGHT;
            boolean isSelected = (index == selectedIndex);
            boolean isHovered = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT - 2;
            boolean isCurrentLinked = candidate.page().getId().equals(selectedPageId) && candidate.junctionNode().getId().equals(selectedNodeId);

            int bg = isSelected ? 0xFF26334D : (isHovered ? 0xFF1C2433 : (isCurrentLinked ? 0xFF18281F : 0x00000000));
            int border = isSelected ? 0xFF5588DD : (isCurrentLinked ? 0xFF356B48 : 0x00000000);

            if (bg != 0) {
                graphics.fill(listX + 2, rowY, listX + listW - 2, rowY + ROW_HEIGHT - 2, bg);
            }
            if (border != 0) {
                graphics.renderOutline(listX + 2, rowY, listW - 4, ROW_HEIGHT - 2, border);
            }

            ApiModelRecipe.Stack resource = candidate.resource();
            if (resource != null) {
                ClientRender.Ingredients.render(graphics, resource, listX + 6, rowY + 4);
            } else {
                graphics.drawString(font, "↔", listX + 10, rowY + 8, 0xFF94A3B8, false);
            }

            String resName = resource != null ? resource.getDisplayName() : Component.translatable("gui.gtcalcboard.cross_page_search.any_resource").getString();
            graphics.drawString(font, "§f" + font.plainSubstrByWidth(resName, 130), listX + 26, rowY + 3, 0xFFFFFFFF, false);

            String pageName = candidate.page().getName() != null && !candidate.page().getName().isEmpty() ? candidate.page().getName() : candidate.page().getId();
            String jName = candidate.junctionNode().getName() != null ? candidate.junctionNode().getName() : candidate.junctionNode().getId();
            String pathStr = "§8" + pageName + " §7> §b" + jName;
            graphics.drawString(font, font.plainSubstrByWidth(pathStr, 170), listX + 26, rowY + 13, 0xFFCBD5E1, false);

            renderSurplusBadge(graphics, font, candidate, listX + listW - 70, rowY + 6);

            if (isCurrentLinked) {
                graphics.drawString(font, "§a✔", listX + listW - 14, rowY + 7, 0xFF55FF88, false);
            }
        }

        private void renderSurplusBadge(GuiGraphics graphics, Font font, SourceCandidate candidate, int bx, int by) {
            double surplus = candidate.surplus();
            ApiModelRecipe.Stack rStack = candidate.resource();
            String rateText;
            int rateColor;

            if (surplus > 0.0001) {
                rateText = "+" + ClientGuiFormat.formatRate(surplus, rStack);
                rateColor = 0xFF34D399;
            } else {
                rateText = "0/s";
                rateColor = 0xFF94A3B8;
            }

            graphics.drawString(font, font.plainSubstrByWidth(rateText, 54), bx, by, rateColor, false);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            if (!visible) return false;

            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            if (mouseX < x || mouseX > x + DIALOG_WIDTH || mouseY < y || mouseY > y + DIALOG_HEIGHT) {
                close();
                return true;
            }

            int listX = x + 10;
            int listY = y + 50;
            int listW = DIALOG_WIDTH - 20;
            int listH = DIALOG_HEIGHT - 64;

            if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
                int relY = (int) (mouseY - listY - 2);
                int clickedIdx = (int) scrollY + (relY / ROW_HEIGHT);
                if (clickedIdx >= 0 && clickedIdx < filteredCandidates.size()) {
                    selectedIndex = clickedIdx;
                    confirmSelection();
                    return true;
                }
            }

            if (searchBox != null) {
                searchBox.mouseClicked(mouseX, mouseY, button);
            }
            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;
            scrollY = Math.max(0, scrollY - delta);
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_UP) {
                if (!filteredCandidates.isEmpty()) {
                    selectedIndex = (selectedIndex - 1 + filteredCandidates.size()) % filteredCandidates.size();
                    ensureSelectionVisible();
                }
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                if (!filteredCandidates.isEmpty()) {
                    selectedIndex = (selectedIndex + 1) % filteredCandidates.size();
                    ensureSelectionVisible();
                }
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                confirmSelection();
                return true;
            }

            if (searchBox != null) {
                searchBox.keyPressed(keyCode, scanCode, modifiers);
                updateSearchResults();
                return true;
            }

            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (searchBox != null && searchBox.charTyped(codePoint, modifiers)) {
                updateSearchResults();
                return true;
            }
            return true;
        }

        private void ensureSelectionVisible() {
            int visibleRows = (DIALOG_HEIGHT - 64) / ROW_HEIGHT;
            if (selectedIndex < scrollY) {
                scrollY = selectedIndex;
            } else if (selectedIndex >= scrollY + visibleRows) {
                scrollY = selectedIndex - visibleRows + 1;
            }
        }

        private void confirmSelection() {
            if (selectedIndex >= 0 && selectedIndex < filteredCandidates.size()) {
                SourceCandidate candidate = filteredCandidates.get(selectedIndex);
                if (onSelectCallback != null) {
                    onSelectCallback.accept(candidate.page().getId(), candidate.junctionNode().getId());
                }
                playClickSound();
            }
            close();
        }

        private void playClickSound() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
        }
    }

    public static class QuickSwitcher implements ClientDialog.Modal {
        private final ClientGuiScreen screen;
        private boolean visible = false;

        private EditBox searchBox;
        private int selectedIndex = 0;
        private double scrollY = 0;
        private final List<SearchResult> results = new ArrayList<>();

        private static final int DIALOG_WIDTH = 340;
        private static final int DIALOG_HEIGHT = 210;
        private static final int ROW_HEIGHT = 24;

        public record SearchResult(int pageIndex, ApiStoragePages.Page page, String displayName, String folderPath) {}

        public QuickSwitcher(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public boolean isVisible() {
            return visible;
        }

        public void open() {
            this.visible = true;
            this.scrollY = 0;
            this.selectedIndex = 0;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc != null ? mc.font : null;
            int cx = (screen.width - DIALOG_WIDTH) / 2;
            int cy = (screen.height - DIALOG_HEIGHT) / 2;

            if (font != null) {
                this.searchBox = new EditBox(font, cx + 12, cy + 28, DIALOG_WIDTH - 24, 16, Component.translatable("gui.gtcalcboard.quick_switcher.hint"));
                this.searchBox.setMaxLength(64);
                this.searchBox.setFocused(true);
                this.searchBox.setValue("");
            } else {
                this.searchBox = null;
            }

            updateSearchResults();
        }

        public void close() {
            this.visible = false;
            this.searchBox = null;
        }

        private void updateSearchResults() {
            results.clear();
            String query = searchBox != null ? searchBox.getValue().trim().toLowerCase() : "";
            ApiStorage bm = ApiStorage.getInstance();
            List<ApiStoragePages.Page> pages = bm.getPages();

            for (int i = 0; i < pages.size(); i++) {
                ApiStoragePages.Page page = pages.get(i);
                String name = page.getName();
                String folder = page.getFolderPath();

                if (query.isEmpty() || name.toLowerCase().contains(query) || folder.toLowerCase().contains(query)) {
                    results.add(new SearchResult(i, page, name, folder));
                }
            }

            if (selectedIndex >= results.size()) {
                selectedIndex = Math.max(0, results.size() - 1);
            }
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY) {
            if (!visible) return;

            Font font = Minecraft.getInstance().font;
            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            graphics.fill(0, 0, screenWidth, screenHeight, 0x99000000);
            graphics.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xF0161A22);
            graphics.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF353C4D);
            graphics.renderOutline(x + 1, y + 1, DIALOG_WIDTH - 2, DIALOG_HEIGHT - 2, 0xFF0D1117);

            graphics.drawString(font, "§6⚡ " + Component.translatable("gui.gtcalcboard.quick_switcher.title").getString(), x + 12, y + 10, 0xFFFFFFFF, false);
            graphics.drawString(font, "§7[ESC] " + Component.translatable("gui.gtcalcboard.dialog.btn_close").getString(), x + DIALOG_WIDTH - 50, y + 10, 0xFFAAAAAA, false);

            if (searchBox != null) {
                searchBox.setX(x + 12);
                searchBox.setY(y + 28);
                searchBox.render(graphics, mouseX, mouseY, 0.0f);
            }

            renderResultsList(graphics, font, x, y, mouseX, mouseY);
            graphics.drawString(font, "§8[↑/↓] " + Component.translatable("gui.gtcalcboard.quick_switcher.nav_hint").getString() + "  [Enter] " + Component.translatable("gui.gtcalcboard.quick_switcher.select_hint").getString(), x + 12, y + DIALOG_HEIGHT - 12, 0xFF777777, false);
        }

        private void renderResultsList(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            int listX = x + 10;
            int listY = y + 50;
            int listW = DIALOG_WIDTH - 20;
            int listH = DIALOG_HEIGHT - 60;

            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF0F131A);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF2A303C);

            int visibleRows = listH / ROW_HEIGHT;
            int maxScroll = Math.max(0, results.size() - visibleRows);
            scrollY = Math.max(0, Math.min(maxScroll, scrollY));

            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);

            if (results.isEmpty()) {
                graphics.drawCenteredString(font, "§7" + Component.translatable("gui.gtcalcboard.quick_switcher.no_results").getString(), listX + listW / 2, listY + listH / 2 - 4, 0xFF888888);
                ClientGui.Scissor.disableScissor(graphics);
                return;
            }

            int activeIdx = ApiStorage.getInstance().getActivePageIndex();
            int startIdx = (int) scrollY;
            for (int i = startIdx; i < results.size() && (i - startIdx) < visibleRows + 1; i++) {
                renderResultRow(graphics, font, results.get(i), i, activeIdx, listX, listY, listW, i - startIdx, mouseX, mouseY);
            }

            ClientGui.Scissor.disableScissor(graphics);
        }

        private void renderResultRow(GuiGraphics graphics, Font font, SearchResult sr, int index, int activeIdx, int listX, int listY, int listW, int rowOffset, int mouseX, int mouseY) {
            int rowY = listY + 2 + rowOffset * ROW_HEIGHT;
            boolean isSelected = (index == selectedIndex);
            boolean isHovered = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= rowY && mouseY < rowY + ROW_HEIGHT - 2;
            boolean isActive = (sr.pageIndex == activeIdx);

            int bg = isSelected ? 0xFF26334D : (isHovered ? 0xFF1C2433 : (isActive ? 0xFF18281F : 0x00000000));
            int border = isSelected ? 0xFF5588DD : (isActive ? 0xFF356B48 : 0x00000000);

            if (bg != 0) {
                graphics.fill(listX + 2, rowY, listX + listW - 2, rowY + ROW_HEIGHT - 2, bg);
            }
            if (border != 0) {
                graphics.renderOutline(listX + 2, rowY, listW - 4, ROW_HEIGHT - 2, border);
            }

            ItemStack icon = sr.page.getEffectiveRepresentativeIcon();
            if (!icon.isEmpty()) {
                graphics.renderItem(icon, listX + 6, rowY + 3);
            } else {
                graphics.drawString(font, sr.page.isPinned() ? "§e★" : "§7▪", listX + 8, rowY + 6, 0xFFFFFFFF, false);
            }

            boolean isAe2 = com.gtceu.calcboard.IntegrationAe2.Patterns.getInstance().isPageBound(sr.page.getId());
            String title = (isAe2 && !sr.displayName.startsWith("[AE2]") ? "§b[AE2] " : "") + sr.displayName;
            if (!sr.folderPath.isEmpty()) {
                graphics.drawString(font, "§8≡ " + sr.folderPath + " >", listX + 26, rowY + 3, 0xFF888888, false);
                graphics.drawString(font, (isActive ? "§a" : "§f") + title, listX + 26, rowY + 12, 0xFFFFFFFF, false);
            } else {
                graphics.drawString(font, (isActive ? "§a" : "§f") + title, listX + 26, rowY + 7, 0xFFFFFFFF, false);
            }

            if (isActive) {
                graphics.drawString(font, "§a✔", listX + listW - 16, rowY + 7, 0xFF55FF88, false);
            }
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            if (!visible) return false;

            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            if (mouseX < x || mouseX > x + DIALOG_WIDTH || mouseY < y || mouseY > y + DIALOG_HEIGHT) {
                close();
                return true;
            }

            int listX = x + 10;
            int listY = y + 50;
            int listW = DIALOG_WIDTH - 20;
            int listH = DIALOG_HEIGHT - 60;

            if (mouseX >= listX && mouseX <= listX + listW && mouseY >= listY && mouseY <= listY + listH) {
                int relY = (int) (mouseY - listY - 2);
                int clickedIdx = (int) scrollY + (relY / ROW_HEIGHT);
                if (clickedIdx >= 0 && clickedIdx < results.size()) {
                    selectedIndex = clickedIdx;
                    confirmSelection();
                    return true;
                }
            }

            if (searchBox != null) {
                searchBox.mouseClicked(mouseX, mouseY, button);
            }
            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;
            scrollY = Math.max(0, scrollY - delta);
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_UP) {
                if (!results.isEmpty()) {
                    selectedIndex = (selectedIndex - 1 + results.size()) % results.size();
                    ensureSelectionVisible();
                }
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                if (!results.isEmpty()) {
                    selectedIndex = (selectedIndex + 1) % results.size();
                    ensureSelectionVisible();
                }
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                confirmSelection();
                return true;
            }

            if (searchBox != null) {
                searchBox.keyPressed(keyCode, scanCode, modifiers);
                updateSearchResults();
                return true;
            }

            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (searchBox != null && searchBox.charTyped(codePoint, modifiers)) {
                updateSearchResults();
                return true;
            }
            return true;
        }

        private void ensureSelectionVisible() {
            int visibleRows = (DIALOG_HEIGHT - 60) / ROW_HEIGHT;
            if (selectedIndex < scrollY) {
                scrollY = selectedIndex;
            } else if (selectedIndex >= scrollY + visibleRows) {
                scrollY = selectedIndex - visibleRows + 1;
            }
        }

        private void confirmSelection() {
            if (selectedIndex >= 0 && selectedIndex < results.size()) {
                SearchResult sr = results.get(selectedIndex);
                screen.openPage(sr.page.getId());
                Minecraft.getInstance().getSoundManager().play(
                        net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
                );
                ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(Component.translatable("gui.gtcalcboard.toast.switched_to_page", sr.displayName)));
            }
            close();
        }
    }

    /**
     * Confirmation dialog shown before deleting a board page tab.
     * Informs the user that this action cannot be undone.
     */
    public static class DeleteConfirm implements ClientDialog.Modal {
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
            this.targetMultiplePageIds = pageIds != null ? new java.util.ArrayList<>(pageIds) : null;
            this.visible = true;
        }

        public void close() {
            this.visible = false;
            this.targetPageIndex = -1;
            this.targetPageName = "";
            this.targetMultiplePageIds = null;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenW, int screenH, int mouseX, int mouseY) {
            if (!visible) return;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

            // 1. Dark semi-transparent full screen backdrop
            graphics.fill(0, 0, screenW, screenH, 0x88000000);

            int modalW = Math.min(320, screenW - 24);
            int modalH = 115;
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;
            Font font = Minecraft.getInstance().font;

            // 2. Modal Window Box
            graphics.fill(modalX, modalY, modalX + modalW, modalY + modalH, 0xF5161C26);
            graphics.renderOutline(modalX, modalY, modalW, modalH, 0xFFFF4444);
            graphics.renderOutline(modalX + 1, modalY + 1, modalW - 2, modalH - 2, 0x66FF4444);

            // Header Title
            graphics.drawString(font, "§c[!] " + Component.translatable("gui.gtcalcboard.page_delete.title").getString(), modalX + 12, modalY + 10, 0xFFFFFFFF, false);

            // Description / Warning Text (supporting explicit \n and auto word wrap)
            String desc;
            if (targetMultiplePageIds != null && !targetMultiplePageIds.isEmpty()) {
                desc = Component.translatable("gui.gtcalcboard.dialog.delete_multiple_pages_desc", String.valueOf(targetMultiplePageIds.size())).getString();
            } else {
                desc = Component.translatable("gui.gtcalcboard.page_delete.desc", targetPageName).getString();
            }
            desc = desc.replace("\\n", "\n");
            List<net.minecraft.util.FormattedCharSequence> allLines = new java.util.ArrayList<>();
            for (String paragraph : desc.split("\n")) {
                allLines.addAll(font.split(Component.literal("§7" + paragraph), modalW - 24));
            }
            for (int i = 0; i < Math.min(4, allLines.size()); i++) {
                graphics.drawString(font, allLines.get(i), modalX + 12, modalY + 28 + i * 11, 0xFFDDDDDD, false);
            }

            int btnW = (modalW - 32) / 2;
            int btnH = 20;
            int cancelBtnX = modalX + 12;
            int cancelBtnY = modalY + modalH - btnH - 10;

            int deleteBtnX = modalX + modalW - btnW - 12;
            int deleteBtnY = cancelBtnY;

            drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.page_delete.cancel").getString(), cancelBtnX, cancelBtnY, btnW, btnH, mouseX, mouseY, 0xFFFFFFFF, 0xFF282E3B, 0xFF3D4455);
            drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.page_delete.confirm").getString(), deleteBtnX, deleteBtnY, btnW, btnH, mouseX, mouseY, 0xFFFF6666, 0xFF551111, 0xFFAA2222);

            graphics.pose().popPose();
        }

        private void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol, int bg, int border) {
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            int activeBg = hover ? (bg + 0x00151515) : bg;
            int activeBorder = hover ? 0xFFFFFFFF : border;
            graphics.fill(bx, by, bx + bw, by + bh, activeBg);
            graphics.renderOutline(bx, by, bw, bh, activeBorder);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, textCol);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
            if (!visible || button != 0) return false;

            int modalW = Math.min(320, screenW - 24);
            int modalH = 115;
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;

            int btnW = (modalW - 32) / 2;
            int btnH = 20;
            int cancelBtnX = modalX + 12;
            int cancelBtnY = modalY + modalH - btnH - 10;

            int deleteBtnX = modalX + modalW - btnW - 12;
            int deleteBtnY = cancelBtnY;

            // Clicked Cancel
            if (mouseX >= cancelBtnX && mouseX <= cancelBtnX + btnW && mouseY >= cancelBtnY && mouseY <= cancelBtnY + btnH) {
                close();
                Minecraft.getInstance().getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
                );
                return true;
            }

            // Clicked Delete
            if (mouseX >= deleteBtnX && mouseX <= deleteBtnX + btnW && mouseY >= deleteBtnY && mouseY <= deleteBtnY + btnH) {
                executeDelete();
                return true;
            }

            // Absorb clicks inside modal
            if (mouseX >= modalX && mouseX <= modalX + modalW && mouseY >= modalY && mouseY <= modalY + modalH) {
                return true;
            }

            // Clicked outside modal -> cancel
            close();
            return true;
        }

        private void executeDelete() {
            if (targetMultiplePageIds != null && !targetMultiplePageIds.isEmpty()) {
                for (String pid : targetMultiplePageIds) {
                    ApiStorage.getInstance().removePage(pid);
                }
                ApiStorage.getInstance().cleanupOrphanSubpages();
                int activeIdx = Math.max(0, Math.min(ApiStorage.getInstance().getActivePageIndex(), ApiStorage.getInstance().getPages().size() - 1));
                ApiStorage.getInstance().switchPage(activeIdx);
                syncCameraToActivePage();
                if (parent.getPageBrowserDrawer() != null) {
                    parent.getPageBrowserDrawer().onMultiplePagesDeleted(targetMultiplePageIds);
                }
                parent.rebuildWidgets();
            } else if (targetPageIndex >= 0) {
                List<com.gtceu.calcboard.ApiStoragePages.Page> pages = ApiStorage.getInstance().getPages();
                String removedId = (targetPageIndex < pages.size()) ? pages.get(targetPageIndex).getId() : null;
                ApiStorage.getInstance().removePage(targetPageIndex);
                syncCameraToActivePage();
                if (removedId != null && parent.getPageBrowserDrawer() != null) {
                    parent.getPageBrowserDrawer().onPageDeleted(removedId);
                }
                parent.rebuildWidgets();
            }
            close();
            Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.0F)
            );
        }

        private void syncCameraToActivePage() {
            com.gtceu.calcboard.ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
            if (active != null) {
                parent.setPanX(active.getPanX());
                parent.setPanY(active.getPanY());
                parent.setZoom(active.getZoom());
                ClientGuiScreen.lastPanX = active.getPanX();
                ClientGuiScreen.lastPanY = active.getPanY();
                ClientGuiScreen.lastZoom = active.getZoom();
            }
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                executeDelete();
                return true;
            }
            return true;
        }
    }

    /**
     * Dedicated modal dialog for configuring page-level target voltage tier,
     * multiblock energy hatch auto-provisioning, and batch tier application.
     */
    public static class Settings implements ClientDialog.Modal {

        private final ClientGuiScreen parent;
        private ApiStoragePages.Page targetPage;
        private boolean visible = false;

        private static final int DIALOG_WIDTH = 320;
        private static final int DIALOG_HEIGHT = 230;

        private Component pendingTooltip = null;

        public Settings(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public void open(ApiStoragePages.Page page) {
            this.targetPage = (page != null) ? page : (parent != null ? parent.getActiveBoardPage() : ApiStorage.getInstance().getActivePage());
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

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible || targetPage == null) return;

            GuiGraphics graphics = context.graphics();
            Font font = Minecraft.getInstance().font;
            int screenWidth = context.screenWidth();
            int screenHeight = context.screenHeight();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();

            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            renderBackground(graphics, font, x, y, mouseX, mouseY);
            renderPageInfo(graphics, font, x + 16, y + 28, DIALOG_WIDTH - 32);
            renderVoltageGrid(graphics, font, x + 16, y + 68, DIALOG_WIDTH - 32, mouseX, mouseY);
            renderAutoHatchToggle(graphics, font, x + 16, y + 158, DIALOG_WIDTH - 32, mouseX, mouseY);
            renderBatchApplyButton(graphics, font, x + 16, y + 188, DIALOG_WIDTH - 32, mouseX, mouseY);

            if (pendingTooltip != null) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, pendingTooltip, mouseX, mouseY, screenWidth, screenHeight);
                pendingTooltip = null;
            }
        }

        private void renderBackground(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            graphics.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xF5101522);
            graphics.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF334155);

            graphics.fill(x, y, x + DIALOG_WIDTH, y + 22, 0xFF1E293B);
            graphics.renderOutline(x, y, DIALOG_WIDTH, 22, 0xFF475569);

            String title = "📄 " + Component.translatable("gui.gtcalcboard.page_settings.title").getString();
            graphics.drawString(font, title, x + 8, y + 7, 0xFFE2E8F0, false);

            int closeX = x + DIALOG_WIDTH - 18;
            int closeY = y + 6;
            boolean closeHover = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
            graphics.drawString(font, "✕", closeX, closeY, closeHover ? 0xFFEF4444 : 0xFF94A3B8, false);
        }

        private void renderPageInfo(GuiGraphics graphics, Font font, int x, int y, int w) {
            graphics.fill(x, y, x + w, y + 26, 0xFF182234);
            graphics.renderOutline(x, y, w, 26, 0xFF334155);

            graphics.drawString(font, font.plainSubstrByWidth(targetPage.getName(), w - 12), x + 6, y + 4, 0xFFE2E8F0, false);
            String folder = targetPage.getFolderPath().isEmpty() ? "/" : targetPage.getFolderPath();
            graphics.drawString(font, "📁 " + font.plainSubstrByWidth(folder, w - 20), x + 6, y + 15, 0xFF94A3B8, false);
        }

        private void renderVoltageGrid(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            String label = Component.translatable("gui.gtcalcboard.page_settings.target_voltage").getString();
            graphics.drawString(font, label, x, y - 11, 0xFF94A3B8, false);

            int cols = 4;
            int gap = 6;
            int rowGap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;
            int chipH = 16;
            ApiModelTypes.Voltage currentTier = targetPage.getDefaultVoltageTier();

            for (int i = 0; i < 16; i++) {
                int col = i % cols;
                int row = i / cols;
                int cx = x + col * (chipW + gap);
                int cy = y + row * (chipH + rowGap);
                boolean isCur = (i == 0) ? (currentTier == null) : (currentTier == ApiModelTypes.Voltage.getByIndex(i - 1));
                boolean hov = mouseX >= cx && mouseX <= cx + chipW && mouseY >= cy && mouseY <= cy + chipH;

                int bg = isCur ? 0xFF0284C7 : (hov ? 0xFF334155 : 0xFF1E293B);
                int border = isCur ? 0xFF38BDF8 : (hov ? 0xFF64748B : 0xFF334155);
                int textColor = isCur ? 0xFFFFFFFF : 0xFF94A3B8;

                graphics.fill(cx, cy, cx + chipW, cy + chipH, bg);
                graphics.renderOutline(cx, cy, chipW, chipH, border);

                String chipLabel = (i == 0) ? "Auto" : ApiModelTypes.Voltage.getByIndex(i - 1).name();
                graphics.drawCenteredString(font, chipLabel, cx + chipW / 2, cy + 4, textColor);

                if (hov) {
                    this.pendingTooltip = (i == 0)
                            ? Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto")
                            : Component.literal(ApiModelTypes.Voltage.getByIndex(i - 1).getFormatCode() + ApiModelTypes.Voltage.getByIndex(i - 1).getName() + " §7(" + String.format(Locale.ROOT, "%,d", ApiModelTypes.Voltage.getByIndex(i - 1).getVoltage()) + " EU/t)");
                }
            }
        }

        private void renderAutoHatchToggle(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            boolean autoHatch = targetPage.isAutoEquipEnergyHatches();
            boolean checkHov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 16;

            graphics.fill(x, y + 1, x + 14, y + 15, autoHatch ? 0xFF0284C7 : (checkHov ? 0xFF334155 : 0xFF1E293B));
            graphics.renderOutline(x, y + 1, 14, 14, autoHatch ? 0xFF38BDF8 : 0xFF475569);
            if (autoHatch) {
                graphics.drawString(font, "✔", x + 3, y + 4, 0xFFFFFFFF, false);
            }

            String toggleText = Component.translatable("gui.gtcalcboard.page_settings.autohatch_toggle").getString();
            graphics.drawString(font, toggleText, x + 18, y + 4, checkHov ? 0xFFFFFFFF : 0xFFCBD5E1, false);

            if (checkHov) {
                this.pendingTooltip = Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip");
            }
        }

        private void renderBatchApplyButton(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            int applicableCount = ClientGuiActions.countBatchApplicableNodes(parent.getGraph(), targetPage.getDefaultVoltageTier());
            boolean canApply = targetPage.getDefaultVoltageTier() != null && applicableCount > 0;
            boolean btnHov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 22;

            int btnBg = canApply ? (btnHov ? 0xFF0369A1 : 0xFF0C4A6E) : 0xFF1E293B;
            int btnBorder = canApply ? (btnHov ? 0xFF38BDF8 : 0xFF0284C7) : 0xFF334155;
            int btnTextCol = canApply ? 0xFFFFFFFF : 0xFF64748B;

            graphics.fill(x, y, x + w, y + 22, btnBg);
            graphics.renderOutline(x, y, w, 22, btnBorder);

            String btnLabel = "⚡ " + Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing", applicableCount).getString();
            graphics.drawCenteredString(font, btnLabel, x + w / 2, y + 7, btnTextCol);

            if (btnHov) {
                this.pendingTooltip = Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip");
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || targetPage == null) return false;

            int screenWidth = parent.width;
            int screenHeight = parent.height;
            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            if (mouseX < x || mouseX > x + DIALOG_WIDTH || mouseY < y || mouseY > y + DIALOG_HEIGHT) {
                close();
                return true;
            }

            int closeX = x + DIALOG_WIDTH - 18;
            int closeY = y + 6;
            if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
                close();
                playClickSound();
                return true;
            }

            if (handleTierGridClick(x + 16, y + 68, DIALOG_WIDTH - 32, mouseX, mouseY)) {
                return true;
            }

            if (handleAutoHatchClick(x + 16, y + 158, DIALOG_WIDTH - 32, mouseX, mouseY)) {
                return true;
            }

            return handleBatchApplyClick(x + 16, y + 188, DIALOG_WIDTH - 32, mouseX, mouseY);
        }

        private boolean handleTierGridClick(int x, int y, int w, double mouseX, double mouseY) {
            int cols = 4;
            int gap = 6;
            int rowGap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;
            int chipH = 16;

            for (int i = 0; i < 16; i++) {
                int col = i % cols;
                int row = i / cols;
                int cx = x + col * (chipW + gap);
                int cy = y + row * (chipH + rowGap);
                if (mouseX >= cx && mouseX <= cx + chipW && mouseY >= cy && mouseY <= cy + chipH) {
                    if (i == 0) {
                        targetPage.setDefaultVoltageTier(null);
                    } else {
                        targetPage.setDefaultVoltageTier(ApiModelTypes.Voltage.getByIndex(i - 1));
                    }
                    ApiStorage.getInstance().saveForCurrentContext();
                    parent.rebuildBoardWidgets();
                    ClientTutorial.getInstance().onPageSettingsConfigured();
                    playClickSound();
                    return true;
                }
            }
            return false;
        }

        private boolean handleAutoHatchClick(int x, int y, int w, double mouseX, double mouseY) {
            if (mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 16) {
                targetPage.setAutoEquipEnergyHatches(!targetPage.isAutoEquipEnergyHatches());
                ApiStorage.getInstance().saveForCurrentContext();
                ClientTutorial.getInstance().onPageSettingsConfigured();
                playClickSound();
                return true;
            }
            return false;
        }

        private boolean handleBatchApplyClick(int x, int y, int w, double mouseX, double mouseY) {
            if (mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 22) {
                ApiModelTypes.Voltage currentTier = targetPage.getDefaultVoltageTier();
                int applicableCount = ClientGuiActions.countBatchApplicableNodes(parent.getGraph(), currentTier);
                if (currentTier != null && applicableCount > 0) {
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

        private void playClickSound() {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    /**
     * Modal dialog for inspecting and managing the 1:1 binding between the active page and an AE2 autocrafting pattern.
     */
    public static class PatternBinding implements ClientDialog.Modal {

        private final ClientGuiScreen parent;
        private boolean visible = false;
        private ApiStoragePages.Page targetPage = null;

        public PatternBinding(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public void open(ApiStoragePages.Page page) {
            this.targetPage = page != null ? page : ApiStorage.getInstance().getActivePage();
            this.visible = true;
        }

        public void close() {
            this.visible = false;
            this.targetPage = null;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenW, int screenH, int mouseX, int mouseY) {
            if (!visible || targetPage == null) return;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

            graphics.fill(0, 0, screenW, screenH, 0x88000000);

            int modalW = Math.min(280, screenW - 24);
            int modalH = 130;
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;
            Font font = Minecraft.getInstance().font;

            graphics.fill(modalX, modalY, modalX + modalW, modalY + modalH, 0xF5161C26);
            graphics.renderOutline(modalX, modalY, modalW, modalH, 0xFF38BDF8);
            graphics.renderOutline(modalX + 1, modalY + 1, modalW - 2, modalH - 2, 0x6638BDF8);

            Component title = Component.translatable("gui.gtcalcboard.ae2.pattern.bind_title");
            graphics.drawString(font, "§b⚡ " + title.getString(), modalX + 12, modalY + 10, 0xFFFFFFFF, false);

            graphics.drawString(font, "§7Page: §f" + targetPage.getName(), modalX + 12, modalY + 28, 0xFFFFFFFF, false);

            Optional<IntegrationAe2.Binding> bindingOpt = IntegrationAe2.Patterns.getInstance().getBindingForPage(targetPage.getId());
            if (bindingOpt.isPresent()) {
                IntegrationAe2.Binding entry = bindingOpt.get();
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

            int btnW = 80;
            int btnH = 20;
            int btnY = modalY + modalH - btnH - 10;

            if (bindingOpt.isPresent()) {
                int unbindBtnX = modalX + 12;
                int closeBtnX = modalX + modalW - btnW - 12;
                drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.ae2.pattern.unbind").getString(), unbindBtnX, btnY, btnW, btnH, mouseX, mouseY, 0xFFFF6666, 0xFF551111, 0xFFAA2222);
                drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.dialog.btn_close").getString(), closeBtnX, btnY, btnW, btnH, mouseX, mouseY, 0xFFFFFFFF, 0xFF282E3B, 0xFF3D4455);
            } else {
                int closeBtnX = modalX + (modalW - btnW) / 2;
                drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.dialog.btn_close").getString(), closeBtnX, btnY, btnW, btnH, mouseX, mouseY, 0xFFFFFFFF, 0xFF282E3B, 0xFF3D4455);
            }

            graphics.pose().popPose();
        }

        private void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol, int bg, int border) {
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            int activeBg = hover ? (bg + 0x00151515) : bg;
            int activeBorder = hover ? 0xFFFFFFFF : border;
            graphics.fill(bx, by, bx + bw, by + bh, activeBg);
            graphics.renderOutline(bx, by, bw, bh, activeBorder);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, textCol);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
            if (!visible || targetPage == null || button != 0) return false;

            int modalW = Math.min(280, screenW - 24);
            int modalH = 130;
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;

            int btnW = 80;
            int btnH = 20;
            int btnY = modalY + modalH - btnH - 10;

            Optional<IntegrationAe2.Binding> bindingOpt = IntegrationAe2.Patterns.getInstance().getBindingForPage(targetPage.getId());
            if (bindingOpt.isPresent()) {
                int unbindBtnX = modalX + 12;
                int closeBtnX = modalX + modalW - btnW - 12;

                if (mouseX >= unbindBtnX && mouseX <= unbindBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                    IntegrationAe2.Patterns.getInstance().unbindPage(targetPage.getId());
                    playClickSound();
                    close();
                    return true;
                }

                if (mouseX >= closeBtnX && mouseX <= closeBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                    playClickSound();
                    close();
                    return true;
                }
            } else {
                int closeBtnX = modalX + (modalW - btnW) / 2;
                if (mouseX >= closeBtnX && mouseX <= closeBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                    playClickSound();
                    close();
                    return true;
                }
            }

            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return true;
        }

        private void playClickSound() {
            if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.6f, 1.0f);
            }
        }
    }
}
