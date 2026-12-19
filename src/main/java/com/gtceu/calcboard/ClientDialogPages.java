package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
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
        private static final int ROW_H = 20;

        private final String keyPrefix;
        private final int fullW;
        private final EditBox searchBox;
        private final ClientDialog.Scroll scroll = new ClientDialog.Scroll();
        private int selectedIndex;
        protected final List<T> results = new ArrayList<>();

        PickList(ClientGuiScreen parent, String keyPrefix, int w) {
            super(parent, w, 220);
            this.keyPrefix = keyPrefix;
            this.fullW = w;
            searchBox = ClientGuiDock.newField(Component.translatable(keyPrefix + "hint"), 64);
            searchBox.setResponder(s -> updateSearchResults());
        }

        /** Fills {@link #results} for the lowercase query. */
        protected abstract void fillResults(String query);

        /** Whether the row is the one currently in use, which is drawn green. */
        protected abstract boolean isCurrent(T item);

        protected abstract void drawRow(Kit k, T item, int x, int y, int w);

        protected abstract void onPick(T item);

        public void open() {
            fitSize(fullW, 220);
            visible = true;
            scroll.toTop();
            searchBox.setValue("");
        }

        private void updateSearchResults() {
            results.clear();
            fillResults(searchBox.getValue().trim().toLowerCase(Locale.ROOT));
            selectedIndex = 0;
        }

        private void pick(T item) {
            onPick(item);
            close();
        }

        /** The name and a fainter note on the same line, up to the given right edge. */
        protected void drawName(Kit k, String name, int nameColor, String note, int x, int y, int right) {
            int end = k.text(k.fit(name, right - x), x, y, nameColor);
            if (right - end > 24) k.text(k.fit(note, right - end - 8), end + 8, y, Theme.FAINT);
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, text(keyPrefix + "title"));
            searchBox.setFocused(true);
            k.input(searchBox, x + 10, y + 26, w - 20, 16);
            int listY = y + 46, listH = h - 64;
            k.list(scroll, results, x + 10, listY, w - 20, listH, ROW_H, (item, i, rx, ry, rw) -> {
                k.row(rx, ry, rw, ROW_H, i == selectedIndex, () -> pick(item));
                drawRow(k, item, rx, ry, rw);
            });
            if (results.isEmpty()) k.textCenter(text(keyPrefix + "no_results"), x + w / 2, listY + listH / 2 - 4, Theme.MUTED);
            hint(k, text(keyPrefix + "keys"));
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void enter() {
            if (!results.isEmpty()) pick(results.get(selectedIndex));
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode != GLFW.GLFW_KEY_UP && keyCode != GLFW.GLFW_KEY_DOWN) return super.keyPressed(keyCode, scanCode, modifiers);
            if (!results.isEmpty()) {
                selectedIndex = Math.floorMod(selectedIndex + (keyCode == GLFW.GLFW_KEY_UP ? -1 : 1), results.size());
                scroll.show(selectedIndex);
            }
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
            super(parent, "gui.gtcalcboard.cross_page_search.", 400);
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
            if (resource != null) ClientRender.Ingredients.render(k.g, resource, x + 5, y + 2);
            boolean hasSurplus = c.surplus() > 0.0001;
            String rate = (hasSurplus ? "+" : "") + ClientGuiFormat.formatRate(hasSurplus ? c.surplus() : 0, resource);
            int rateX = k.textRight(rate, x + w - 6, y + 6, hasSurplus ? Theme.POWER : Theme.FAINT);

            String name = resource != null ? resource.getDisplayName() : text("gui.gtcalcboard.cross_page_search.any_resource");
            String junction = c.junctionNode().name != null ? c.junctionNode().name : c.junctionNode().id;
            drawName(k, name, isCurrent(c) ? Theme.POWER : Theme.TEXT, c.page().name + " > " + junction, x + 26, y + 6, rateX - 8);
        }

        @Override
        protected void onPick(SourceCandidate c) {
            if (onSelect != null) onSelect.accept(c.page().id, c.junctionNode().id);
        }
    }

    /** Jumps to a page by typing part of its name or folder. */
    public static class QuickSwitcher extends PickList<CoreStoragePages.Page> {
        public QuickSwitcher(ClientGuiScreen parent) {
            super(parent, "gui.gtcalcboard.quick_switcher.", 340);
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
            if (!icon.isEmpty()) k.g.renderItem(icon, x + 5, y + 2);
            boolean ae2 = CompatAe2.Patterns.getInstance().isPageBound(page.id) && !page.name.startsWith("[AE2]");
            drawName(k, (ae2 ? "[AE2] " : "") + page.name, isCurrent(page) ? Theme.POWER : Theme.TEXT, page.folderPath, x + 26, y + 6, x + w - 6);
        }

        @Override
        protected void onPick(CoreStoragePages.Page page) {
            parent.openPage(page.id);
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.switched_to_page", page.name));
        }
    }

    /** Deletes pages for good and shows the page that is open after it. */
    static void delete(ClientGuiScreen screen, List<String> pageIds) {
        CoreStoragePages pages = CoreStorage.getInstance().pageManager;
        pageIds.forEach(pages::removePage);
        // These also update the view remembered for when the board reopens.
        CoreStoragePages.Page active = pages.getActivePage();
        screen.setPanX(active.panX);
        screen.setPanY(active.panY);
        screen.setZoom(active.zoom);
        screen.pageBrowserDrawer.onPagesDeleted(pageIds);
        screen.rebuildWidgets();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.0F));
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
            frame(k, x, y, text("gui.gtcalcboard.page_settings.title"));
            int innerX = x + 16;
            int innerW = w - 32;

            k.box(innerX, y + 28, innerW, 26, Theme.CARD, Theme.CARD_LINE);
            k.text(k.fit(targetPage.name, innerW - 12), innerX + 6, y + 32, Theme.TEXT);
            k.text(k.fit(targetPage.folderPath.isEmpty() ? "/" : targetPage.folderPath, innerW - 12), innerX + 6, y + 43, Theme.FAINT);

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
                ClientDialogDetails.Sections.tierChip(k.g, k.font, tier, cx, cy, chipW, CHIP_H, targetPage.defaultVoltageTier == tier, hov, false);
                if (hov) {
                    k.tooltip = List.of(tier == null
                            ? Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto")
                            : ClientDialog.line(tier.name, String.format(Locale.ROOT, "%,d EU/t", tier.voltage), Theme.TEXT));
                }
            }

            if (k.checkbox(text("gui.gtcalcboard.page_settings.autohatch_toggle"), innerX, y + 158, innerW, 16, targetPage.autoEquipEnergyHatches, () -> {
                targetPage.autoEquipEnergyHatches = !targetPage.autoEquipEnergyHatches;
                changed();
            })) {
                k.tooltip = List.of(Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip"));
            }

            int applicable = ClientGuiActions.countBatchApplicableNodes(parent.getGraph(), targetPage.defaultVoltageTier);
            k.button(text("gui.gtcalcboard.page_settings.apply_to_existing", applicable), innerX, y + 188, innerW, 22, Kit.Style.PRIMARY,
                    targetPage.defaultVoltageTier == null || applicable == 0 ? null : () -> {
                        parent.actionHandler.batchApplyPageTargetVoltage();
                        ClientTutorial.INSTANCE.onPageSettingsConfigured();
                    });
            if (k.hover(innerX, y + 188, innerW, 22)) k.tooltip = List.of(Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip"));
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
            frame(k, x, y, text("gui.gtcalcboard.ae2.pattern.bind_title"));
            k.text(k.fit(text("gui.gtcalcboard.ae2.pattern.page", targetPage.name), w - 24), x + 12, y + 28, Theme.TEXT);

            CompatAe2.Binding entry = CompatAe2.Patterns.getInstance().getBindingForPage(targetPage.id).orElse(null);
            int btnY = y + h - 30;
            if (entry != null) {
                k.text(text("gui.gtcalcboard.ae2.pattern.bound_to", entry.patternId().displayName()), x + 12, y + 46, Theme.POWER);
                k.text(k.fit(entry.patternId().key(), w - 54), x + 12, y + 62, Theme.FAINT);
                if (!entry.patternId().outputIcon().isEmpty()) {
                    k.g.renderItem(entry.patternId().outputIcon(), x + w - 32, y + 42);
                }
                k.button(text("gui.gtcalcboard.ae2.pattern.unbind"), x + 12, btnY, BTN_W, 20, Kit.Style.DANGER, () -> {
                    CompatAe2.Patterns.getInstance().unbindPage(targetPage.id);
                    close();
                });
            } else {
                k.text(text("gui.gtcalcboard.ae2.pattern.no_page"), x + 12, y + 46, Theme.TEXT);
                k.text(text("gui.gtcalcboard.ae2.pattern.how_to_1"), x + 12, y + 62, Theme.MUTED);
                k.text(text("gui.gtcalcboard.ae2.pattern.how_to_2"), x + 12, y + 74, Theme.MUTED);
            }
            // With a binding, Unbind sits left and Close right; without one, Close is centred.
            int closeX = entry != null ? x + w - BTN_W - 12 : x + (w - BTN_W) / 2;
            k.button(text("gui.gtcalcboard.dialog.btn_close"), closeX, btnY, BTN_W, 20, this::close);
        }
    }
}
