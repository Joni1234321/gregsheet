package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class ClientDialogPages {
    private ClientDialogPages() {}

    private static boolean contains(String text, String query) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(query);
    }

    /**
     * A searchable list pop-up: typing filters the list, arrow keys move the selection,
     * and Enter or a click picks a row. Lang keys share the given prefix.
     */
    abstract static class PickList<T> extends ClientDialog.Popup {
        private final String keyPrefix;
        private final String titleIcon;
        private final int rowHeight;
        private final int listHeight;
        private final EditBox searchBox;
        private int selectedIndex;
        private double scrollY;
        protected final List<T> results = new ArrayList<>();

        PickList(ClientGuiScreen parent, String keyPrefix, String titleIcon, int w, int h, int rowHeight) {
            super(parent, w, h);
            this.keyPrefix = keyPrefix;
            this.titleIcon = titleIcon;
            this.rowHeight = rowHeight;
            this.listHeight = h - 64;
            this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, w - 24, 16, Component.translatable(keyPrefix + "hint"));
            searchBox.setMaxLength(64);
        }

        /** Fills {@link #results} for the lowercase query. */
        protected abstract void fillResults(String query);

        /** Whether the row is the one currently in use, which gets a tick. */
        protected abstract boolean isCurrent(T item);

        protected abstract void drawRow(Kit k, T item, int x, int y, int w);

        protected abstract void onPick(T item);

        public void open() {
            visible = true;
            scrollY = 0;
            selectedIndex = 0;
            searchBox.setFocused(true);
            searchBox.setValue("");
            updateSearchResults();
        }

        private void updateSearchResults() {
            results.clear();
            fillResults(searchBox.getValue().trim().toLowerCase(Locale.ROOT));
            selectedIndex = Math.min(selectedIndex, Math.max(0, results.size() - 1));
        }

        private void pick(int index) {
            if (index < results.size()) onPick(results.get(index));
            close();
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, titleIcon + text(keyPrefix + "title"));
            k.closeBox(x + w - 18, y + 3, this::close);
            searchBox.setX(x + 12);
            searchBox.setY(y + 28);
            searchBox.render(k.g, k.mouseX, k.mouseY, 0);

            int listX = x + 10;
            int listY = y + 50;
            int listW = w - 20;
            k.box(listX, listY, listW, listHeight, Theme.SLOT, Theme.SLOT_LINE);
            int visibleRows = listHeight / rowHeight;
            scrollY = Math.max(0, Math.min(results.size() - visibleRows, scrollY));

            ClientGui.Scissor.enableScissor(k.g, listX + 1, listY + 1, listX + listW - 1, listY + listHeight - 1);
            if (results.isEmpty()) {
                k.g.drawCenteredString(k.font, text(keyPrefix + "no_results"), listX + listW / 2, listY + listHeight / 2 - 4, Theme.MUTED);
            }
            int start = (int) scrollY;
            for (int i = start; i < results.size() && i - start <= visibleRows; i++) {
                int index = i;
                int rowY = listY + 2 + (i - start) * rowHeight;
                T item = results.get(i);
                k.row(listX + 2, rowY, listW - 4, Math.min(rowHeight - 2, listY + listHeight - rowY), i == selectedIndex, () -> pick(index));
                drawRow(k, item, listX, rowY, listW);
                if (isCurrent(item)) k.text("✔", listX + listW - 14, rowY + 7, Theme.POWER);
            }
            k.g.disableScissor();

            k.text("[↑/↓] " + text(keyPrefix + "nav_hint") + "  [Enter] " + text(keyPrefix + "select_hint"), x + 12, y + h - 12, Theme.FAINT);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return visible && (searchBox.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button));
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            scrollY = Math.max(0, scrollY - delta);
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) {
                if (!results.isEmpty()) {
                    selectedIndex = Math.floorMod(selectedIndex + (keyCode == GLFW.GLFW_KEY_UP ? -1 : 1), results.size());
                    scrollY = Math.max(selectedIndex - listHeight / rowHeight + 1, Math.min(scrollY, selectedIndex));
                }
            } else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                ClientDialog.clickSound(1.0F);
                pick(selectedIndex);
            } else if (searchBox.keyPressed(keyCode, scanCode, modifiers)) {
                updateSearchResults();
            }
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (searchBox.charTyped(codePoint, modifiers)) updateSearchResults();
            return true;
        }
    }

    /** Picks a source junction on another page; filters by page, folder, junction or resource name. */
    public static class SourceSearch extends PickList<SourceSearch.SourceCandidate> {
        private CoreModelRecipe.Stack target;
        private String selectedPageId;
        private String selectedNodeId;
        private BiConsumer<String, String> onSelect;
        private final List<SourceCandidate> allCandidates = new ArrayList<>();

        public record SourceCandidate(CoreStoragePages.Page page, CoreModelNode junctionNode, CoreModelRecipe.Stack resource,
                                      double surplus, boolean matchesTargetResource) {}

        public SourceSearch(ClientGuiScreen parent) {
            super(parent, "gui.gtcalcboard.cross_page_search.", "🔍 ", 350, 230, 26);
        }

        public void open(CoreModelNode consumerNode, String initialPageId, String initialNodeId, BiConsumer<String, String> onSelect) {
            this.target = consumerNode != null ? consumerNode.getRerouteIngredient() : null;
            this.selectedPageId = initialPageId;
            this.selectedNodeId = initialNodeId;
            this.onSelect = onSelect;
            allCandidates.clear();
            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            for (CoreStoragePages.Page page : CoreStorage.getInstance().pageManager.getPages()) {
                if (page == active || page.graph == null) continue;
                for (CoreModelNode node : page.graph.getNodes()) {
                    if (!node.isJunction()) continue;
                    CoreModelRecipe.Stack stack = node.getRerouteIngredient();
                    double surplus = CoreSolverWorkspace.calculateSourceJunctionMetrics(page, node).availableSurplus();
                    allCandidates.add(new SourceCandidate(page, node, stack, surplus, target != null && stack != null && target.matches(stack)));
                }
            }
            open();
        }

        @Override
        protected void fillResults(String query) {
            boolean hideOthers = target != null && query.isEmpty();
            for (SourceCandidate c : allCandidates) {
                if (hideOthers && !c.matchesTargetResource()) continue;
                if (query.isEmpty() || contains(c.page().name, query) || contains(c.page().folderPath, query)
                        || contains(c.junctionNode().name, query) || (c.resource() != null && contains(c.resource().getDisplayName(), query))) {
                    results.add(c);
                }
            }
            // Candidates carrying the wanted resource come first; the sort keeps the order otherwise.
            results.sort(Comparator.comparing(c -> !c.matchesTargetResource()));
        }

        @Override
        protected boolean isCurrent(SourceCandidate c) {
            return c.page().id.equals(selectedPageId) && c.junctionNode().id.equals(selectedNodeId);
        }

        @Override
        protected void drawRow(Kit k, SourceCandidate c, int x, int y, int w) {
            CoreModelRecipe.Stack resource = c.resource();
            if (resource != null) {
                ClientRender.Ingredients.render(k.g, resource, x + 6, y + 4);
            } else {
                k.text("↔", x + 10, y + 8, Theme.MUTED);
            }
            String resName = resource != null ? resource.getDisplayName() : text("gui.gtcalcboard.cross_page_search.any_resource");
            k.text(k.font.plainSubstrByWidth(resName, 130), x + 26, y + 3, Theme.TEXT);

            CoreStoragePages.Page page = c.page();
            String pageName = page.name != null && !page.name.isEmpty() ? page.name : page.id;
            String junction = c.junctionNode().name != null ? c.junctionNode().name : c.junctionNode().id;
            k.text(k.font.plainSubstrByWidth(pageName + " > " + junction, 170), x + 26, y + 13, Theme.MUTED);

            boolean hasSurplus = c.surplus() > 0.0001;
            String rate = hasSurplus ? "+" + ClientGuiFormat.formatRate(c.surplus(), resource) : "0/s";
            k.text(k.font.plainSubstrByWidth(rate, 54), x + w - 70, y + 6, hasSurplus ? Theme.POWER : Theme.MUTED);
        }

        @Override
        protected void onPick(SourceCandidate c) {
            if (onSelect != null) onSelect.accept(c.page().id, c.junctionNode().id);
        }
    }

    /** Jumps to a page by typing part of its name or folder. */
    public static class QuickSwitcher extends PickList<CoreStoragePages.Page> {
        public QuickSwitcher(ClientGuiScreen parent) {
            super(parent, "gui.gtcalcboard.quick_switcher.", "⚡ ", 340, 210, 24);
        }

        @Override
        protected void fillResults(String query) {
            for (CoreStoragePages.Page page : CoreStorage.getInstance().pageManager.getPages()) {
                if (contains(page.name, query) || contains(page.folderPath, query)) results.add(page);
            }
        }

        @Override
        protected boolean isCurrent(CoreStoragePages.Page page) {
            return page == CoreStorage.getInstance().pageManager.getActivePage();
        }

        @Override
        protected void drawRow(Kit k, CoreStoragePages.Page page, int x, int y, int w) {
            ItemStack icon = page.getEffectiveRepresentativeIcon();
            if (!icon.isEmpty()) {
                k.g.renderItem(icon, x + 6, y + 3);
            } else if (page.isPinned) {
                k.text("★", x + 8, y + 6, Theme.SELECTED);
            } else {
                k.text("▪", x + 8, y + 6, Theme.MUTED);
            }
            boolean ae2 = CompatAe2.Patterns.getInstance().isPageBound(page.id) && !page.name.startsWith("[AE2]");
            String title = (ae2 ? "[AE2] " : "") + page.name;
            int titleColor = isCurrent(page) ? Theme.POWER : Theme.TEXT;
            if (page.folderPath.isEmpty()) {
                k.text(title, x + 26, y + 7, titleColor);
            } else {
                k.text("≡ " + page.folderPath + " >", x + 26, y + 3, Theme.FAINT);
                k.text(title, x + 26, y + 12, titleColor);
            }
        }

        @Override
        protected void onPick(CoreStoragePages.Page page) {
            parent.openPage(page.id);
            ClientGuiWidgets.Notice.show(Component.literal("§a⚡ ").append(Component.translatable("gui.gtcalcboard.toast.switched_to_page", page.name)));
        }
    }

    /** Asks before deleting one page or several; the delete cannot be undone. */
    public static class DeleteConfirm extends ClientDialog.Popup {
        private int targetPageIndex = -1;
        private String targetPageName = "";
        private List<String> multiple = List.of();

        public DeleteConfirm(ClientGuiScreen parent) {
            super(parent, 320, 115);
        }

        public void open(int pageIndex, String pageName) {
            targetPageIndex = pageIndex;
            targetPageName = pageName != null ? pageName : "Page " + (pageIndex + 1);
            multiple = List.of();
            show();
        }

        public void openMultiple(List<String> pageIds) {
            targetPageIndex = -1;
            multiple = pageIds != null ? new ArrayList<>(pageIds) : List.of();
            show();
        }

        private void show() {
            w = Math.min(320, parent.width - 24);
            visible = true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, "[!] " + text("gui.gtcalcboard.page_delete.title"));
            k.g.renderOutline(x, y, w, h, Theme.PROBLEM);

            // The lang text may hold a literal \n; each paragraph is word-wrapped on its own.
            String desc = multiple.isEmpty()
                    ? text("gui.gtcalcboard.page_delete.desc", targetPageName)
                    : text("gui.gtcalcboard.dialog.delete_multiple_pages_desc", String.valueOf(multiple.size()));
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (String paragraph : desc.replace("\\n", "\n").split("\n")) {
                lines.addAll(k.font.split(Component.literal(paragraph), w - 24));
            }
            for (int i = 0; i < Math.min(4, lines.size()); i++) {
                k.g.drawString(k.font, lines.get(i), x + 12, y + 28 + i * 11, Theme.MUTED, false);
            }

            int btnW = (w - 32) / 2;
            int btnY = y + h - 30;
            k.button(text("gui.gtcalcboard.page_delete.cancel"), x + 12, btnY, btnW, 20, this::close);
            k.button(text("gui.gtcalcboard.page_delete.confirm"), x + w - btnW - 12, btnY, btnW, 20, Kit.Style.DANGER, this::executeDelete);
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        private void executeDelete() {
            CoreStoragePages pages = CoreStorage.getInstance().pageManager;
            if (!multiple.isEmpty()) {
                for (String pid : multiple) {
                    pages.removePage(pid);
                }
                pages.cleanupOrphanSubpages();
                pages.switchPage(Math.max(0, Math.min(pages.getActivePageIndex(), pages.getPages().size() - 1)));
                syncCameraToActivePage();
                parent.pageBrowserDrawer.onMultiplePagesDeleted(multiple);
                parent.rebuildWidgets();
            } else if (targetPageIndex >= 0) {
                String removedId = targetPageIndex < pages.getPages().size() ? pages.getPages().get(targetPageIndex).id : null;
                pages.removePage(targetPageIndex);
                syncCameraToActivePage();
                if (removedId != null) parent.pageBrowserDrawer.onPageDeleted(removedId);
                parent.rebuildWidgets();
            }
            close();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.0F));
        }

        /** setPanX and friends also update the remembered view used when the board reopens. */
        private void syncCameraToActivePage() {
            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            parent.setPanX(active.panX);
            parent.setPanY(active.panY);
            parent.setZoom(active.zoom);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                executeDelete();
            }
            return true;
        }
    }

    /** Page settings: target voltage tier, energy hatch auto-provisioning, and applying the tier to existing machines. */
    public static class Settings extends ClientDialog.Popup {
        private static final int CHIP_COLS = 4;
        private static final int CHIP_GAP = 6;
        private static final int CHIP_H = 16;

        private CoreStoragePages.Page targetPage;

        public Settings(ClientGuiScreen parent) {
            super(parent, 320, 230);
        }

        public void open(CoreStoragePages.Page page) {
            targetPage = page;
            visible = true;
        }

        private void changed() {
            CoreStorage.getInstance().saveForCurrentContext();
            ClientTutorial.INSTANCE.onPageSettingsConfigured();
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, "📄 " + text("gui.gtcalcboard.page_settings.title"));
            k.closeBox(x + w - 18, y + 3, this::close);
            int innerX = x + 16;
            int innerW = w - 32;
            Component tip = null;

            k.box(innerX, y + 28, innerW, 26, Theme.CARD, Theme.CARD_LINE);
            k.text(k.font.plainSubstrByWidth(targetPage.name, innerW - 12), innerX + 6, y + 32, Theme.TEXT);
            String folder = targetPage.folderPath.isEmpty() ? "/" : targetPage.folderPath;
            k.text("📁 " + k.font.plainSubstrByWidth(folder, innerW - 20), innerX + 6, y + 43, Theme.MUTED);

            // Chip 0 is Auto; chip i is voltage tier i - 1.
            k.text(text("gui.gtcalcboard.page_settings.target_voltage"), innerX, y + 57, Theme.MUTED);
            int chipW = (innerW - CHIP_GAP * (CHIP_COLS - 1)) / CHIP_COLS;
            for (int i = 0; i < 16; i++) {
                CoreModelTypes.Voltage tier = i == 0 ? null : CoreModelTypes.Voltage.getByIndex(i - 1);
                int cx = innerX + (i % CHIP_COLS) * (chipW + CHIP_GAP);
                int cy = y + 68 + (i / CHIP_COLS) * (CHIP_H + 4);
                boolean hov = k.hit(cx, cy, chipW, CHIP_H, () -> {
                    targetPage.defaultVoltageTier = tier;
                    parent.rebuildWidgets();
                    changed();
                });
                ClientDialogDetailsSections.tierChip(k.g, k.font, tier, cx, cy, chipW, CHIP_H, targetPage.defaultVoltageTier == tier, hov, false);
                if (hov) {
                    tip = tier == null
                            ? Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto")
                            : Component.literal(tier.formatCode + tier.name + " §7(" + String.format(Locale.ROOT, "%,d", tier.voltage) + " EU/t)");
                }
            }

            if (k.checkbox(text("gui.gtcalcboard.page_settings.autohatch_toggle"), innerX, y + 158, innerW, 16, targetPage.autoEquipEnergyHatches, () -> {
                targetPage.autoEquipEnergyHatches = !targetPage.autoEquipEnergyHatches;
                changed();
            })) {
                tip = Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip");
            }

            int applicable = ClientGuiActions.countBatchApplicableNodes(parent.getGraph(), targetPage.defaultVoltageTier);
            String label = "⚡ " + text("gui.gtcalcboard.page_settings.apply_to_existing", applicable);
            boolean applyHov;
            if (targetPage.defaultVoltageTier != null && applicable > 0) {
                applyHov = k.button(label, innerX, y + 188, innerW, 22, Kit.Style.PRIMARY, () -> {
                    parent.actionHandler.batchApplyPageTargetVoltage();
                    ClientTutorial.INSTANCE.onPageSettingsConfigured();
                });
            } else {
                k.box(innerX, y + 188, innerW, 22, Theme.CARD, Theme.CARD_LINE);
                k.g.drawCenteredString(k.font, label, innerX + innerW / 2, y + 195, Theme.FAINT);
                applyHov = k.hover(innerX, y + 188, innerW, 22);
            }
            if (applyHov) tip = Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip");

            if (tip != null) {
                ClientRenderTooltips.Board.renderTooltip(k.g, k.font, tip, k.mouseX, k.mouseY, k.g.guiWidth(), k.g.guiHeight());
            }
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }
    }

    /** Shows and removes the link between a page and an AE2 autocrafting pattern. */
    public static class PatternBinding extends ClientDialog.Popup {
        private static final int BTN_W = 80;

        private CoreStoragePages.Page targetPage;

        public PatternBinding(ClientGuiScreen parent) {
            super(parent, 280, 130);
        }

        public void open(CoreStoragePages.Page page) {
            targetPage = page;
            w = Math.min(280, parent.width - 24);
            visible = true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, "⚡ " + text("gui.gtcalcboard.ae2.pattern.bind_title"));
            k.text("Page: " + targetPage.name, x + 12, y + 28, Theme.TEXT);

            CompatAe2.Binding entry = CompatAe2.Patterns.getInstance().getBindingForPage(targetPage.id).orElse(null);
            int btnY = y + h - 30;
            if (entry != null) {
                k.text("✔ " + text("gui.gtcalcboard.ae2.pattern.bound_to", entry.patternId().displayName()), x + 12, y + 46, Theme.POWER);
                k.text("Key: " + k.font.plainSubstrByWidth(entry.patternId().key(), w - 54), x + 12, y + 62, Theme.FAINT);
                if (!entry.patternId().outputIcon().isEmpty()) {
                    k.g.renderItem(entry.patternId().outputIcon(), x + w - 32, y + 42);
                }
                k.button(text("gui.gtcalcboard.ae2.pattern.unbind"), x + 12, btnY, BTN_W, 20, Kit.Style.DANGER, () -> {
                    CompatAe2.Patterns.getInstance().unbindPage(targetPage.id);
                    close();
                });
            } else {
                k.text("⚠ " + text("gui.gtcalcboard.ae2.pattern.no_page"), x + 12, y + 46, Theme.SELECTED);
                k.text("Press Shift+A in AE2 Pattern Terminal", x + 12, y + 62, Theme.MUTED);
                k.text("or on a pattern item to link.", x + 12, y + 74, Theme.MUTED);
            }
            // With a binding, Unbind sits left and Close right; without one, Close is centred.
            int closeX = entry != null ? x + w - BTN_W - 12 : x + (w - BTN_W) / 2;
            k.button(text("gui.gtcalcboard.dialog.btn_close"), closeX, btnY, BTN_W, 20, this::close);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            return true;
        }
    }
}
