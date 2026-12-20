package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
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
    private static boolean hit(double mouseX, double mouseY, int x, int y, int w, int h) { return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h; }
    private static void click() { Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)); }

    /** The voltage-tier label on page rows and tabs, in the GTNH wiki style. "Auto" when the page has no tier. */
    private static void drawTierBadge(GuiGraphics graphics, CoreModelTypes.Voltage tier, int x, int y, int w, Toggle hover) {
        ClientGui.TierLabel.draw(graphics, tier, x, y + 1);
        if (hover == Toggle.ON) graphics.renderOutline(x - 1, y, w + 2, 12, ClientGui.Theme.HOVER_LINE);
    }

    private static void renderTierTooltip(GuiGraphics graphics, Font font, CoreStoragePages.Page page, int mouseX, int mouseY, ClientGuiScreen screen) {
        CoreModelTypes.Voltage tier = page.defaultVoltageTier;
        String tierText = tier != null ? tier.name : "Auto";
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, List.of(Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_title", tierText), Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_cycle"), Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_settings")), mouseX, mouseY, screen.width, screen.height);
    }

    private static void cycleTier(ClientGuiScreen screen, CoreStoragePages.Page page, Toggle forward) {
        page.cycleVoltageTier(forward);
        CoreStorage.getInstance().saveForCurrentContext();
        screen.rebuildWidgets();
    }

    /**
     * The Pages tab of the left dock ({@link ClientGuiDock}), laid out like the file list in VS Code: one-line rows,
     * folders that fold, indent lines, renaming in the row itself, and New Page / New Folder / Collapse All beside the search box.
     */
    public static class Browser {
        private static final int ROW_H = 14;
        private static final int INDENT = 8;
        private static final float ICON_SCALE = 0.625f;
        private static final java.util.regex.Pattern NUMBER = java.util.regex.Pattern.compile("\\d+");
        private record TreeItemRef(Toggle isFolder, String idOrPath) {}

        /** A row: a folder (page == null) or a page; a module page sits {@code sub} levels under its page. */
        private record Row(FolderTreeNode node, CoreStoragePages.Page page, int sub) {
            int depth() { return page == null ? node.depth - 1 : node.depth + sub; }
            boolean isModule() { return page != null && page.isModuleSubPage(); }
            TreeItemRef ref() { return page == null ? new TreeItemRef(Toggle.ON, node.folderPath) : new TreeItemRef(Toggle.OFF, page.id); }
        }

        private static final class FolderTreeNode {
            final String folderPath;
            final String simpleName;
            final int depth;
            /** By name, with the Archive last. */
            final Map<String, FolderTreeNode> subFolders = new TreeMap<>(Comparator.comparing((String s) -> s.equals(CoreStoragePages.ARCHIVE)).thenComparing(Comparator.naturalOrder()));
            final List<CoreStoragePages.Page> pages = new ArrayList<>();

            FolderTreeNode(String folderPath, String simpleName, int depth) {
                this.folderPath = folderPath;
                this.simpleName = simpleName;
                this.depth = depth;
            }
        }

        private final ClientGuiScreen screen;
        private final ClientDialog.Kit kit = new ClientDialog.Kit();
        private final ClientDialog.Menu menu = new ClientDialog.Menu();
        private final Set<String> collapsedFolders;
        private final Set<String> selectedPageIds = new LinkedHashSet<>();
        private final Set<String> selectedFolderPaths = new LinkedHashSet<>();
        private final EditBox searchBox;
        /** Where the dock last drew this tab. */
        private int x, top, w, bottom;
        private double scrollY = 0;
        private double maxScrollY = 0;
        /** The Archive sits at the bottom edge of the panel with its own scroll, up to a third of the panel high. */
        private double archiveScrollY = 0;

        /** One scrolling part of the list: the pages, or the Archive below them. */
        private record Section(List<Row> rows, int top, int bottom, Toggle archive) {
            int scroll(Browser b) { return (int) (archive == Toggle.ON ? b.archiveScrollY : b.scrollY); }
            int maxScroll() { return Math.max(0, rows.size() * ROW_H + (archive == Toggle.ON ? 0 : ROW_H) - (bottom - top)); }
        }

        /** The row being renamed and its text box, else null. */
        private TreeItemRef renaming = null;
        private EditBox renameBox = null;
        /** The row the keyboard is on. The list takes keys after a click in it, until a click somewhere else. */
        private TreeItemRef cursor = null;
        private Toggle listFocused = Toggle.OFF;
        private TreeItemRef dragging = null;
        private double dragStartX = 0;
        private double dragStartY = 0;
        private Toggle isDragging = Toggle.OFF;
        private CoreStoragePages.Page hoveredBadgePage = null;
        private Component tip = null;
        /** The tree's rows and the module pages by parent, as last worked out, and what they were worked out for. */
        private List<Row> treeRows = null;
        private Map<String, List<CoreStoragePages.Page>> treeModules = Map.of();
        private int treeKey;

        public Browser(ClientGuiScreen screen) {
            this.screen = screen;
            this.collapsedFolders = CoreStorage.getInstance().getCollapsedFolders();
            this.searchBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.browser.search_hint"), 64);
            searchBox.setResponder(query -> scrollY = 0);
        }

        /** The dock switched to another tab or folded. */
        public void onHidden() {
            finishRename(Toggle.ON);
            searchBox.setFocused(false);
            listFocused = Toggle.OFF;
            menu.clear();
            dragging = null;
            isDragging = Toggle.OFF;
        }

        public EditBox getFocusedEditBox() {
            if (renameBox != null) return renameBox;
            return searchBox.isFocused() ? searchBox : null;
        }

        public void clearSearchFocus() { searchBox.setFocused(false); }

        public void onPagesDeleted(Collection<String> pageIds) {
            selectedPageIds.removeAll(pageIds);
            if (cursor != null && cursor.isFolder() == Toggle.OFF && pageIds.contains(cursor.idOrPath())) cursor = null;
        }

        private boolean inArea(double mouseX, double mouseY) { return hit(mouseX, mouseY, x, top, w, bottom - top); }
        private int listTop() { return top + 24; }
        private boolean inList(double mouseX, double mouseY) { return hit(mouseX, mouseY, x, listTop(), w, bottom - listTop()); }
        private int searchW() { return w - 12 - 3 * 17; }
        private String searchQuery() { return searchBox.getValue().trim().toLowerCase(Locale.ROOT); }
        private static CoreStoragePages pages() { return CoreStorage.getInstance().pageManager; }
        private int badgeX(Font font, CoreStoragePages.Page page) { return x + w - 8 - ClientGui.TierLabel.width(page.defaultVoltageTier); }

        // ---------------------------------------------------------------- tree
        /** By name, with "Page 10" after "Page 9". */
        private static List<CoreStoragePages.Page> byName(List<CoreStoragePages.Page> list) {
            var keys = new HashMap<CoreStoragePages.Page, String>();
            for (CoreStoragePages.Page p : list) keys.put(p, NUMBER.matcher(p.name.toLowerCase(Locale.ROOT)).replaceAll(m -> "0".repeat(Math.max(0, 9 - m.group().length())) + m.group()));
            var sorted = new ArrayList<CoreStoragePages.Page>(list);
            sorted.sort(Comparator.comparing(keys::get));
            return sorted;
        }

        /** The module pages inside each page, by the parent page's id. */
        private static Map<String, List<CoreStoragePages.Page>> modulesByParent() {
            var map = new HashMap<String, List<CoreStoragePages.Page>>();
            for (CoreStoragePages.Page p : byName(pages().getPages())) { if (p.isModuleSubPage()) map.computeIfAbsent(p.parentPageId, k -> new ArrayList<>()).add(p); }
            return map;
        }

        /** A page matches a search by its name, its folder, or the name of a module inside it. */
        private static boolean matches(CoreStoragePages.Page p, String query, Map<String, List<CoreStoragePages.Page>> modules) {
            if (p.name.toLowerCase(Locale.ROOT).contains(query) || p.folderPath.toLowerCase(Locale.ROOT).contains(query)) return true;
            return modules.getOrDefault(p.id, List.of()).stream().anyMatch(m -> matches(m, query, modules));
        }

        /** Folders and normal pages; module pages are listed under their page by {@link #addRows}. */
        private static FolderTreeNode buildFolderTree(String query, Map<String, List<CoreStoragePages.Page>> modules) {
            FolderTreeNode root = new FolderTreeNode("", "", 0);
            for (CoreStoragePages.Page p : byName(pages().getPages())) {
                if (p.isModuleSubPage() || (!query.isEmpty() && !matches(p, query, modules))) continue;
                String f = p.folderPath;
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
                node.pages.add(p);
            }
            return root;
        }

        private void addRows(FolderTreeNode node, Toggle searching, Map<String, List<CoreStoragePages.Page>> modules, List<Row> rows) {
            if (node.depth > 0) {
                rows.add(new Row(node, null, 0));
                if (collapsedFolders.contains(node.folderPath) && searching == Toggle.OFF) return;
            }
            for (FolderTreeNode sub : node.subFolders.values()) addRows(sub, searching, modules, rows);
            for (CoreStoragePages.Page page : node.pages) addPageRows(node, page, 0, searching, modules, rows);
        }

        /** A page, then the modules inside it unless it is folded. Folding is kept by page id with the folders. */
        private void addPageRows(FolderTreeNode node, CoreStoragePages.Page page, int sub, Toggle searching, Map<String, List<CoreStoragePages.Page>> modules, List<Row> rows) {
            rows.add(new Row(node, page, sub));
            if (collapsedFolders.contains(page.id) && searching == Toggle.OFF) return;
            for (CoreStoragePages.Page m : modules.getOrDefault(page.id, List.of())) addPageRows(node, m, sub + 1, searching, modules, rows);
        }

        /** The tree's rows, worked out again only when a page's name, folder or parent, the search or a fold changed. */
        private List<Row> visibleRows() {
            String query = searchQuery();
            int key = query.hashCode() * 31 + collapsedFolders.hashCode();
            for (CoreStoragePages.Page p : pages().getPages()) key = key * 31 + Objects.hash(p, p.name, p.folderPath, p.parentPageId, p.isModuleSubPage());
            if (treeRows != null && key == treeKey) return treeRows;
            treeModules = modulesByParent();
            List<Row> rows = new ArrayList<>();
            addRows(buildFolderTree(query, treeModules), query.isEmpty() ? Toggle.OFF : Toggle.ON, treeModules, rows);
            treeKey = key;
            return treeRows = rows;
        }

        private boolean hasModules(CoreStoragePages.Page page) { return treeModules.containsKey(page.id); }
        /** Where a page row's fold arrow is drawn. */
        private int chevronX(Row row) { return x + 5 + row.depth() * INDENT; }
        private static boolean inArchive(Row row) { return (row.node().folderPath + "/").startsWith(CoreStoragePages.ARCHIVE + "/"); }

        /** The pages on top, and the Archive pinned to the bottom edge when there is one. */
        private List<Section> sections() {
            List<Row> rows = visibleRows();
            List<Row> archive = rows.stream().filter(Browser::inArchive).toList();
            if (archive.isEmpty()) return List.of(new Section(rows, listTop(), bottom, Toggle.OFF));
            int split = bottom - Math.min(archive.size() * ROW_H, Math.max(ROW_H, (bottom - listTop()) / 3));
            return List.of(new Section(rows.stream().filter(r -> !inArchive(r)).toList(), listTop(), split - 1, Toggle.OFF), new Section(archive, split, bottom, Toggle.ON));
        }

        private Section sectionAt(double mouseY) {
            for (Section s : sections()) { if (mouseY >= s.top() && mouseY < s.bottom()) return s; }
            return null;
        }

        private Row rowAt(double mouseY) {
            Section s = sectionAt(mouseY);
            if (s == null) return null;
            int i = (int) Math.floor((mouseY - s.top() + s.scroll(this)) / ROW_H);
            return i >= 0 && i < s.rows().size() ? s.rows().get(i) : null;
        }

        private boolean isSelected(TreeItemRef ref) { return (ref.isFolder() == Toggle.ON ? selectedFolderPaths : selectedPageIds).contains(ref.idOrPath()); }
        private int selectedCount() { return selectedFolderPaths.size() + selectedPageIds.size(); }
        private void addToSelection(TreeItemRef ref) { (ref.isFolder() == Toggle.ON ? selectedFolderPaths : selectedPageIds).add(ref.idOrPath()); }

        private void selectOnly(TreeItemRef ref) {
            selectedFolderPaths.clear();
            selectedPageIds.clear();
            addToSelection(ref);
            cursor = ref;
        }

        /** Shift-click: selects every visible row between the last clicked one and this one. */
        private void selectRange(TreeItemRef end) {
            var items = visibleRows().stream().map(Row::ref).toList();
            int a = items.indexOf(cursor);
            int b = items.indexOf(end);
            if (a < 0 || b < 0) {
                addToSelection(end);
                return;
            }
            for (int i = Math.min(a, b); i <= Math.max(a, b); i++) addToSelection(items.get(i));
        }

        private static void flip(Set<String> set, String id) { if (!set.remove(id)) set.add(id); }

        /** Selects a row and scrolls it into view. */
        private void reveal(TreeItemRef ref) {
            selectOnly(ref);
            for (Section s : sections()) {
                int y = s.rows().stream().map(Row::ref).toList().indexOf(ref) * ROW_H;
                if (y < 0) continue;
                double scroll = Math.max(y + ROW_H - (s.bottom() - s.top()), Math.min(s.scroll(this), y));
                if (s.archive() == Toggle.ON) archiveScrollY = scroll; else scrollY = scroll;
            }
        }

        /** The folder a new or dropped page goes in when it lands on this row. */
        private static String folderOf(Row row) { return row == null ? "" : row.node().folderPath; }

        // ---------------------------------------------------------------- drawing
        /** Draws the tab in the dock's content area: x, top and width w, down to bottom. */
        public void render(GuiGraphics graphics, int x, int top, int w, int bottom, int mouseX, int mouseY, float partialTicks) {
            this.x = x;
            this.top = top;
            this.w = w;
            this.bottom = bottom;
            hoveredBadgePage = null;
            tip = null;
            Font font = Minecraft.getInstance().font;
            int mx = menu.open == Toggle.ON ? -1 : mouseX;
            int my = menu.open == Toggle.ON ? -1 : mouseY;
            kit.begin(graphics, mx, my);
            ClientGuiDock.field(graphics, searchBox, x + 6, top + 4, searchW(), 16, mouseX, mouseY, partialTicks);
            int bx = x + 6 + searchW() + 3;
            int color = headerButton(bx, "gui.gtcalcboard.browser.new_page", () -> newPage(selectedFolder()));
            drawPageIcon(graphics, bx + 3, top + 7, color);
            drawPlus(graphics, bx + 8, top + 12, color);
            color = headerButton(bx + 17, "gui.gtcalcboard.browser.new_folder", () -> newFolder(selectedFolder()));
            drawFolderIcon(graphics, bx + 19, top + 8, color);
            drawPlus(graphics, bx + 26, top + 12, color);
            color = headerButton(bx + 34, "gui.gtcalcboard.browser.collapse_all", this::collapseAll);
            graphics.renderOutline(bx + 37, top + 7, 8, 8, ClientGui.Theme.FAINT);
            graphics.fill(bx + 39, top + 9, bx + 47, top + 17, ClientGui.Theme.PANEL);
            graphics.renderOutline(bx + 39, top + 9, 8, 8, color);
            graphics.fill(bx + 41, top + 12, bx + 45, top + 13, color);
            renderTree(graphics, font, mx, my, partialTicks);
            renderDragGhost(graphics, font, mouseX, mouseY);
            menu.render(graphics, font, mouseX, mouseY);
        }

        private static String text(String key) { return Component.translatable(key).getString(); }

        /** One 16x16 button beside the search box. Returns the colour for its icon. */
        private int headerButton(int bx, String key, Runnable action) {
            if (!kit.hit(bx, top + 4, 16, 16, action)) return ClientGui.Theme.MUTED;
            ClientGui.Theme.hoverBox(kit.g, bx, top + 4, 16, 16);
            tip = Component.translatable(key);
            return ClientGui.Theme.TEXT;
        }

        private static void drawPageIcon(GuiGraphics g, int ix, int iy, int color) {
            g.renderOutline(ix, iy, 7, 9, color);
            g.fill(ix + 2, iy + 3, ix + 5, iy + 4, color);
            g.fill(ix + 2, iy + 5, ix + 5, iy + 6, color);
        }

        /** A module: a box holding two machines. */
        private static void drawModuleIcon(GuiGraphics g, int ix, int iy, int color) {
            g.renderOutline(ix, iy, 9, 8, color);
            g.fill(ix + 2, iy + 2, ix + 4, iy + 6, color);
            g.fill(ix + 5, iy + 2, ix + 7, iy + 6, color);
        }

        private static void drawFolderIcon(GuiGraphics g, int ix, int iy, int color) {
            g.fill(ix, iy, ix + 4, iy + 1, color);
            g.fill(ix, iy + 1, ix + 10, iy + 8, color);
        }

        /** A storage box with a lid and a handle, so the Archive stands out from the folders. */
        private static void drawArchiveIcon(GuiGraphics g, int ix, int iy, int color) {
            g.fill(ix, iy, ix + 10, iy + 2, color);
            g.fill(ix + 1, iy + 3, ix + 9, iy + 8, color);
            g.fill(ix + 3, iy + 4, ix + 7, iy + 5, ClientGui.Theme.PANEL);
        }

        private static void drawPlus(GuiGraphics g, int ix, int iy, int color) {
            g.fill(ix - 1, iy - 1, ix + 6, iy + 6, ClientGui.Theme.PANEL);
            g.fill(ix, iy + 2, ix + 5, iy + 3, color);
            g.fill(ix + 2, iy, ix + 3, iy + 5, color);
        }

        /** The small arrow before a folder: pointing right when folded, down when open. */
        private static void drawChevron(GuiGraphics g, int cx, int cy, Toggle folded, int color) {
            for (int i = 0; i < 5; i++) {
                int d = 2 - Math.abs(i - 2);
                if (folded == Toggle.ON) g.fill(cx + 1 + d, cy + i, cx + 2 + d, cy + i + 1, color);
                else g.fill(cx + i, cy + 1 + d, cx + i + 1, cy + 2 + d, color);
            }
        }

        private void renderTree(GuiGraphics graphics, Font font, int mouseX, int mouseY, float partialTicks) {
            var sections = sections();
            if (sections.stream().allMatch(sec -> sec.rows().isEmpty())) {
                graphics.drawString(font, text("gui.gtcalcboard.none"), x + 10, listTop() + 4, ClientGui.Theme.FAINT, false);
                return;
            }
            CoreStoragePages.Page active = pages().getActivePage();
            Row under = inList(mouseX, mouseY) ? rowAt(mouseY) : null;
            String dropFolder = isDragging == Toggle.ON && inList(mouseX, mouseY) ? folderOf(under) : null;
            for (Section sec : sections) {
                if (sec.archive() == Toggle.ON) graphics.fill(x, sec.top() - 1, x + w, sec.top(), ClientGui.Theme.LINE);
                int max = sec.maxScroll();
                if (sec.archive() == Toggle.ON) archiveScrollY = Math.max(0, Math.min(max, archiveScrollY)); else maxScrollY = max;
                if (sec.archive() == Toggle.OFF) scrollY = Math.max(0, Math.min(max, scrollY));
                int scroll = sec.scroll(this);
                ClientGui.Scissor.enableScissor(graphics, x, sec.top(), x + w, sec.bottom());
                if ("".equals(dropFolder) && sec.archive() == Toggle.OFF) graphics.fill(x, sec.top(), x + w, sec.bottom(), ClientGui.Theme.ROW_HOVER);
                for (int i = scroll / ROW_H; i < sec.rows().size(); i++) {
                    int y = sec.top() - scroll + i * ROW_H;
                    if (y > sec.bottom()) break;
                    Row row = sec.rows().get(i);
                    boolean drop = dropFolder != null && !dropFolder.isEmpty() && (row.node().folderPath + "/").startsWith(dropFolder + "/");
                    renderRow(graphics, font, row, y, row.page() != null && row.page() == active ? Toggle.ON : Toggle.OFF, drop ? Toggle.ON : Toggle.OFF, dragging == null && row == under ? Toggle.ON : Toggle.OFF, mouseX, mouseY, partialTicks);
                }
                if (max > 0) {
                    int view = sec.bottom() - sec.top();
                    int barH = Math.max(14, (int) ((long) view * view / (view + max)));
                    int barY = sec.top() + (int) ((long) (view - barH) * scroll / max);
                    graphics.fill(x + w - 3, barY, x + w - 1, barY + barH, ClientGui.Theme.HOVER_LINE);
                }
                graphics.disableScissor();
            }
        }

        private void renderRow(GuiGraphics graphics, Font font, Row row, int y, Toggle active, Toggle drop, Toggle hover, int mouseX, int mouseY, float partialTicks) {
            TreeItemRef ref = row.ref();
            if (drop == Toggle.ON || isSelected(ref)) graphics.fill(x, y, x + w, y + ROW_H, ClientGui.Theme.CARD_LINE);
            else if (active == Toggle.ON || hover == Toggle.ON) graphics.fill(x, y, x + w, y + ROW_H, ClientGui.Theme.ROW_HOVER);
            if (active == Toggle.ON) graphics.fill(x, y, x + 2, y + ROW_H, ClientGui.Theme.SELECTED);
            if (listFocused == Toggle.ON && ref.equals(cursor)) graphics.renderOutline(x, y, w, ROW_H, ClientGui.Theme.HOVER_LINE);
            int left = x + 5;
            for (int d = 0; d < row.depth(); d++) { graphics.fill(left + d * INDENT + 2, y, left + d * INDENT + 3, y + ROW_H, ClientGui.Theme.HOVER_LINE); }
            int cx = left + row.depth() * INDENT;
            int ix = cx + 8;
            int nameX = ix + 14;
            int right = x + w - 6;
            if (row.page() == null) {
                boolean folded = collapsedFolders.contains(ref.idOrPath()) && searchQuery().isEmpty();
                drawChevron(graphics, cx, y + 4, folded ? Toggle.ON : Toggle.OFF, hover == Toggle.ON ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED);
                int iconColor = hover == Toggle.ON ? ClientGui.Theme.MUTED : ClientGui.Theme.FAINT;
                if (ref.idOrPath().equals(CoreStoragePages.ARCHIVE)) drawArchiveIcon(graphics, ix, y + 3, iconColor); else drawFolderIcon(graphics, ix, y + 3, iconColor);
            } else if (row.isModule()) {
                if (hasModules(row.page())) drawChevron(graphics, cx, y + 4, collapsedFolders.contains(ref.idOrPath()) && searchQuery().isEmpty() ? Toggle.ON : Toggle.OFF, hover == Toggle.ON ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED);
                drawModuleIcon(graphics, ix + 1, y + 3, active == Toggle.ON || hover == Toggle.ON ? ClientGui.Theme.POWER : ClientGui.Theme.FAINT);
            } else {
                if (hasModules(row.page())) drawChevron(graphics, cx, y + 4, collapsedFolders.contains(ref.idOrPath()) && searchQuery().isEmpty() ? Toggle.ON : Toggle.OFF, hover == Toggle.ON ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED);
                ItemStack icon = row.page().getEffectiveRepresentativeIcon();
                if (icon.isEmpty()) { drawPageIcon(graphics, ix + 2, y + 2, ClientGui.Theme.FAINT); }
                else {
                    graphics.pose().pushPose();
                    graphics.pose().translate(ix, y + 2, 0);
                    graphics.pose().scale(ICON_SCALE, ICON_SCALE, ICON_SCALE);
                    graphics.renderItem(icon, 0, 0);
                    graphics.pose().popPose();
                }
            }
            if (ref.equals(renaming)) {
                ClientGuiDock.field(graphics, renameBox, nameX - 3, y, right - nameX + 3, ROW_H, mouseX, mouseY, partialTicks);
                return;
            }
            // The tier shows when the page has one; "Auto" only on hover, where a click sets it.
            if (row.page() != null && !row.isModule() && (row.page().defaultVoltageTier != null || hover == Toggle.ON)) {
                int badgeX = badgeX(font, row.page());
                int badgeW = ClientGui.TierLabel.width(row.page().defaultVoltageTier);
                boolean badgeHover = hover == Toggle.ON && hit(mouseX, mouseY, badgeX, y, badgeW, ROW_H);
                drawTierBadge(graphics, row.page().defaultVoltageTier, badgeX, y + 1, badgeW, badgeHover ? Toggle.ON : Toggle.OFF);
                if (badgeHover) hoveredBadgePage = row.page();
                right = badgeX - 4;
            }
            if (row.page() != null && CompatAe2.Patterns.getInstance().isPageBound(row.page().id) && !row.page().name.startsWith("[AE2]")) { nameX = graphics.drawString(font, "AE2 ", nameX, y + 3, ClientGui.Theme.INPUT, false); }
            String full = row.page() == null ? row.node().simpleName : row.page().name;
            String name = font.width(full) <= right - nameX ? full : font.plainSubstrByWidth(full, right - nameX - font.width("..")) + "..";
            if (hover == Toggle.ON && !name.equals(full)) tip = Component.literal(full);
            graphics.drawString(font, name, nameX, y + 3, row.page() == null || active == Toggle.ON || hover == Toggle.ON ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED, false);
        }

        private void renderDragGhost(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (isDragging == Toggle.OFF) return;
            int total = selectedCount();
            String name = nameOf(dragging);
            String ghost = total > 1 && isSelected(dragging) ? Component.translatable("gui.gtcalcboard.browser.drag_multiple_ghost", name, total - 1, total).getString() : name;
            int gw = font.width(ghost) + 12;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 420.0f);
            graphics.fill(mouseX + 8, mouseY + 4, mouseX + 8 + gw, mouseY + 18, ClientGui.Theme.PANEL);
            graphics.renderOutline(mouseX + 8, mouseY + 4, gw, 14, ClientGui.Theme.HOVER_LINE);
            graphics.drawString(font, ghost, mouseX + 14, mouseY + 7, ClientGui.Theme.TEXT, false);
            graphics.pose().popPose();
        }

        private static String nameOf(TreeItemRef ref) {
            String id = ref.idOrPath();
            return ref.isFolder() == Toggle.ON ? id.substring(id.lastIndexOf('/') + 1) : CoreStorage.PageRegistry.resolvePage(id).name;
        }

        // ---------------------------------------------------------------- actions
        private void openRowMenu(double mouseX, double mouseY, Row row) {
            menu.clear();
            TreeItemRef ref = row.ref();
            String folder = row.node().folderPath;
            if (selectedCount() > 1) { menu.addDanger(Component.translatable("gui.gtcalcboard.browser.delete_multiple_pages", selectedCount()).getString(), this::deleteSelected); }
            else if (row.isModule()) { menu.add(text("gui.gtcalcboard.subpage.open_canvas"), () -> screen.openPage(row.page().id)); }
            else if (row.page() != null) {
                CoreStoragePages.Page page = row.page();
                menu.add(text("gui.gtcalcboard.browser.rename_page"), () -> startRename(ref))
                        .add(text("gui.gtcalcboard.browser.clone_recipe"), () -> screen.dialogManager.openTemplateCloneDialog(page))
                        .add(text("gui.gtcalcboard.browser.page_settings"), () -> {
                            screen.openPage(page.id);
                            screen.dialogManager.openPageSettingsDialog(page);
                        })
                        .addDanger(text(CoreStoragePages.isArchived(page) ? "gui.gtcalcboard.browser.delete_forever" : "gui.gtcalcboard.browser.delete_page"), this::deleteSelected);
            }
            else if (folder.equals(CoreStoragePages.ARCHIVE)) { menu.addDanger(text("gui.gtcalcboard.browser.empty_archive"), this::deleteSelected); }
            else { menu.add(text("gui.gtcalcboard.browser.new_page"), () -> newPage(folder)).add(text("gui.gtcalcboard.browser.new_subfolder"), () -> newFolder(folder)).add(text("gui.gtcalcboard.browser.export_folder"), () -> screen.dialogManager.openExportFolder(folder)).add(text("gui.gtcalcboard.browser.rename_folder"), () -> startRename(ref)).addDanger(text("gui.gtcalcboard.browser.delete_folder"), this::deleteSelected); }
            menu.openAt(mouseX, mouseY, x + 4, x + w - 4, bottom - 4);
        }

        /** Right-click on the empty part of the list. */
        private void openListMenu(double mouseX, double mouseY) { menu.clear().add(text("gui.gtcalcboard.browser.new_folder"), () -> newFolder("")).add(text("gui.gtcalcboard.browser.import_folder"), () -> screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.IMPORT)).openAt(mouseX, mouseY, x + 4, x + w - 4, bottom - 4); }

        /** Archives the selected pages and folders; those already archived are deleted, after asking. */
        private void deleteSelected() {
            Set<String> ids = new LinkedHashSet<>(selectedPageIds);
            for (String f : selectedFolderPaths) {
                for (CoreStoragePages.Page p : pages().getPages()) { if (!p.isModuleSubPage() && (p.folderPath.equals(f) || p.folderPath.startsWith(f + "/"))) ids.add(p.id); }
            }
            selectedFolderPaths.clear();
            ids.removeIf(id -> CoreStorage.PageRegistry.resolvePage(id).isModuleSubPage());
            if (!ids.isEmpty()) screen.dialogManager.openDeletePagesDialog(new ArrayList<>(ids));
        }

        /** The folder of the selected row, where a new page or folder goes. */
        private String selectedFolder() { return visibleRows().stream().filter(r -> r.ref().equals(cursor) && isSelected(cursor)).findFirst().map(Browser::folderOf).orElse(""); }

        /** Pages live in folders, so a new page needs one that isn't the Archive. */
        private void newPage(String folder) {
            if (folder.isEmpty() || folder.equals(CoreStoragePages.ARCHIVE)) {
                ClientGuiWidgets.Notice.problem(Component.translatable("gui.gtcalcboard.browser.pick_folder"));
                return;
            }
            searchBox.setValue("");
            collapsedFolders.remove(folder);
            screen.pageTabBar.addPage(folder);
            startRename(new TreeItemRef(Toggle.OFF, pages().getActivePage().id));
        }

        /** A folder only exists while it holds a page, so a new folder starts with one. */
        private void newFolder(String parent) {
            searchBox.setValue("");
            collapsedFolders.remove(parent);
            String base = (parent.isEmpty() ? "" : parent + "/") + text("gui.gtcalcboard.browser.new_folder");
            var taken = pages().getAllFolders();
            String path = base;
            for (int n = 2; taken.contains(path); n++) path = base + " " + n;
            pages().notifyFolderCreated(path);
            screen.pageTabBar.addPage(path);
            startRename(new TreeItemRef(Toggle.ON, path));
        }

        private void collapseAll() {
            for (String folder : pages().getAllFolders()) {
                for (int i = folder.indexOf('/'); i > 0; i = folder.indexOf('/', i + 1)) collapsedFolders.add(folder.substring(0, i));
                collapsedFolders.add(folder);
            }
        }

        private void startRename(TreeItemRef ref) {
            if (ref.equals(new TreeItemRef(Toggle.ON, CoreStoragePages.ARCHIVE)) || (ref.isFolder() == Toggle.OFF && CoreStorage.PageRegistry.resolvePage(ref.idOrPath()).isModuleSubPage())) return;
            renaming = ref;
            renameBox = ClientGuiDock.newField(Component.empty(), 64);
            renameBox.setValue(nameOf(ref));
            renameBox.moveCursorToEnd();
            renameBox.setHighlightPos(0);
            renameBox.setFocused(true);
            searchBox.setFocused(false);
            listFocused = Toggle.ON;
            reveal(ref);
        }

        private void finishRename(Toggle keep) {
            if (renaming == null) return;
            String name = renameBox.getValue().trim();
            String id = renaming.idOrPath();
            boolean folder = renaming.isFolder() == Toggle.ON;
            renaming = null;
            renameBox = null;
            if (keep == Toggle.OFF || name.isEmpty()) return;
            if (!folder) {
                CoreStoragePages.Page page = CoreStorage.PageRegistry.resolvePage(id);
                CoreModelNode module = page.isModuleSubPage() ? pages().getPage(page.parentPageId).map(p -> p.graph.findNodeById(page.parentModuleNodeId)).orElse(null) : null;
                if (module != null) CoreSolverModules.rename(module, name); else page.setName(name);
                return;
            }
            String path = id.substring(0, id.lastIndexOf('/') + 1) + name;
            if (path.equals(id)) return;
            pages().renameFolder(id, path);
            for (String f : List.copyOf(collapsedFolders)) { if ((f + "/").startsWith(id + "/") && collapsedFolders.remove(f)) collapsedFolders.add(path + f.substring(id.length())); }
            selectOnly(new TreeItemRef(Toggle.ON, path));
        }

        // ---------------------------------------------------------------- mouse and keys
        /** Takes clicks inside the tab's content, and any click while the menu is open. */
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (renameBox != null) {
                if (renameBox.mouseClicked(mouseX, mouseY, button)) return true;
                finishRename(Toggle.ON);
            }
            if (menu.mouseClicked(mouseX, mouseY)) return true;
            searchBox.setFocused(false);
            listFocused = inList(mouseX, mouseY) ? Toggle.ON : Toggle.OFF;
            if (!inArea(mouseX, mouseY)) return false;
            if (button == 0 && kit.click(mouseX, mouseY)) return true;
            if (hit(mouseX, mouseY, x + 6, top + 4, searchW(), 16)) {
                if (button == 1) searchBox.setValue("");
                else searchBox.mouseClicked(mouseX, mouseY, button);
                searchBox.setFocused(true);
            } else if (listFocused == Toggle.ON) {
                Row row = rowAt(mouseY);
                if (row != null) { clickRow(row, mouseX, mouseY, button); }
                else {
                    selectedFolderPaths.clear();
                    selectedPageIds.clear();
                    if (button == 1) openListMenu(mouseX, mouseY);
                }
            }
            return true;
        }

        private void clickRow(Row row, double mouseX, double mouseY, int button) {
            TreeItemRef ref = row.ref();
            CoreStoragePages.Page page = row.page();
            if (page != null && button == 0 && mouseX >= chevronX(row) - 1 && mouseX < chevronX(row) + 7 && hasModules(page)) {
                flip(collapsedFolders, page.id);
                click();
            } else if (page != null && !row.isModule() && button <= 1 && mouseX >= badgeX(Minecraft.getInstance().font, page) && mouseX <= x + w - 8) {
                if (button == 0) cycleTier(screen, page, Toggle.ON);
                else screen.dialogManager.openPageSettingsDialog(page);
                click();
            } else if (button == 1) {
                if (!isSelected(ref)) selectOnly(ref);
                openRowMenu(mouseX, mouseY, row);
            } else if (button == 0) {
                if (Screen.hasControlDown()) {
                    flip(ref.isFolder() == Toggle.ON ? selectedFolderPaths : selectedPageIds, ref.idOrPath());
                    cursor = ref;
                }
                else if (Screen.hasShiftDown() && cursor != null) { selectRange(ref); }
                else {
                    if (!isSelected(ref)) selectOnly(ref);
                    cursor = ref;
                    if (page != null) screen.openPage(page.id);
                    if (!row.isModule()) dragging = ref;
                    dragStartX = mouseX;
                    dragStartY = mouseY;
                }
                click();
            }
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (dragging == null) return false;
            if (Math.abs(mouseX - dragStartX) > 3 || Math.abs(mouseY - dragStartY) > 3) isDragging = Toggle.ON;
            return true;
        }

        /** Drops a dragged selection into the folder under the mouse. Folders may go to the top level, pages may not. */
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (dragging == null) return false;
            if (isDragging == Toggle.OFF) {
                // A plain click selects just that row once the mouse is released, and folds or unfolds a folder.
                selectOnly(dragging);
                if (dragging.isFolder() == Toggle.ON) flip(collapsedFolders, dragging.idOrPath());
            } else if (inList(mouseX, mouseY)) {
                String target = folderOf(rowAt(mouseY));
                if (!isSelected(dragging)) selectOnly(dragging);
                for (String f : selectedFolderPaths) if (!f.equals(CoreStoragePages.ARCHIVE)) pages().moveFolder(f, target);
                // Pages can't go to the top level, and dropped into the Archive their tabs close.
                if (target.equals(CoreStoragePages.ARCHIVE)) pages().archive(selectedPageIds);
                else if (!target.isEmpty()) pages().getPages().stream().filter(p -> selectedPageIds.contains(p.id) && !p.isModuleSubPage()).forEach(p -> p.setFolderPath(target));
                selectedFolderPaths.clear();
                click();
            }
            dragging = null;
            isDragging = Toggle.OFF;
            return true;
        }

        public void mouseScrolled(double mouseX, double mouseY, double delta) {
            if (hoveredBadgePage != null) {
                cycleTier(screen, hoveredBadgePage, delta > 0 ? Toggle.ON : Toggle.OFF);
                click();
                return;
            }
            Section sec = sectionAt(mouseY);
            if (sec != null && sec.archive() == Toggle.ON) archiveScrollY = Math.max(0, Math.min(sec.maxScroll(), archiveScrollY - delta * 2 * ROW_H));
            else scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 2 * ROW_H));
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            boolean enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
            if (renameBox != null) {
                if (enter || keyCode == GLFW.GLFW_KEY_ESCAPE) finishRename(enter ? Toggle.ON : Toggle.OFF);
                else renameBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            if (menu.open == Toggle.ON && keyCode == GLFW.GLFW_KEY_ESCAPE) {
                menu.open = Toggle.OFF;
                return true;
            }
            if (searchBox.isFocused()) {
                if (enter || keyCode == GLFW.GLFW_KEY_ESCAPE) searchBox.setFocused(false);
                else searchBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            return listFocused == Toggle.ON && modifiers == 0 && listKey(keyCode, enter ? Toggle.ON : Toggle.OFF);
        }

        /** Arrows move through the rows and fold folders, Enter opens, F2 renames and Delete deletes. */
        private boolean listKey(int keyCode, Toggle enter) {
            List<Row> rows = visibleRows();
            int i = rows.stream().map(Row::ref).toList().indexOf(cursor);
            if (i < 0) return false;
            String folder = rows.get(i).node().folderPath;
            boolean onFolder = cursor.isFolder() == Toggle.ON;
            switch (keyCode) {
                case GLFW.GLFW_KEY_UP -> reveal(rows.get(Math.max(0, i - 1)).ref());
                case GLFW.GLFW_KEY_DOWN -> reveal(rows.get(Math.min(rows.size() - 1, i + 1)).ref());
                case GLFW.GLFW_KEY_RIGHT -> { if (onFolder) collapsedFolders.remove(folder); }
                case GLFW.GLFW_KEY_LEFT -> {
                    if (onFolder && !collapsedFolders.contains(folder)) collapsedFolders.add(folder);
                    else if (onFolder && folder.contains("/")) reveal(new TreeItemRef(Toggle.ON, folder.substring(0, folder.lastIndexOf('/'))));
                    else if (!onFolder && !folder.isEmpty()) reveal(new TreeItemRef(Toggle.ON, folder));
                }
                case GLFW.GLFW_KEY_F2 -> startRename(cursor);
                case GLFW.GLFW_KEY_DELETE -> {
                    // Machines selected on the board come first.
                    if (!screen.selectionModel.isEmpty() || selectedCount() == 0) return false;
                    deleteSelected();
                }
                default -> {
                    if (enter == Toggle.OFF || rows.get(i).page() == pages().getActivePage()) return false;
                    if (onFolder) flip(collapsedFolders, folder);
                    else screen.openPage(cursor.idOrPath());
                }
            }
            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (renameBox != null) return renameBox.charTyped(codePoint, modifiers);
            return searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers);
        }

        public void tick() {
            searchBox.tick();
            if (renameBox != null) renameBox.tick();
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (hoveredBadgePage != null) renderTierTooltip(graphics, font, hoveredBadgePage, mouseX, mouseY, screen);
            else if (tip != null && isDragging == Toggle.OFF) ClientRenderTooltips.Board.renderTooltip(graphics, font, tip, mouseX, mouseY);
        }
    }

    /**
     * The tab bar above the board: one tab per open page, all the same width, with the tier on the left, the name
     * (cut with ".." when long), a close x on the right, inline renaming and horizontal scrolling.
     * On a module's page it shows a back link and the parent page's name instead.
     */
    public static class Tabs {
        public static final int TAB_HEIGHT = 18;
        private static final int NAV_W = 16;
        private static final int TAB_W = 120;
        /** As wide as the widest tier label, so the name starts at the same spot whatever the tier. */
        private static int tierSlot = 0;
        /** One tab as laid out this frame; x is before horizontal scrolling. */
        private record Tab(int index, String name, Toggle ae2, CoreModelTypes.Voltage tier, Toggle active, int x, int w) {}
        private final ClientGuiScreen screen;
        private int editingPageIndex = -1;
        public EditBox renameBox = null;
        private double scrollX = 0;
        private double maxScrollX = 0;
        private Toggle isDraggingTabBar = Toggle.OFF;
        private double dragStartX = 0;
        private double initialScrollX = 0;
        private long lastClickTime = 0;
        private int lastClickedTabIdx = -1;
        /** The full name of the hovered tab when it was cut, else null. */
        private String tip = null;
        public Tabs(ClientGuiScreen screen) { this.screen = screen; }

        private int activeIndex() {
            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            if (active == null) return 0;
            active = CoreStorage.getInstance().pageManager.rootOf(active);
            var open = CoreStorage.getInstance().pageManager.getOpenPages();
            for (int i = 0; i < open.size(); i++) { if (open.get(i).id.equals(active.id)) return i; }
            return 0;
        }

        /** With no open pages a single placeholder tab "Page 1" is shown. */
        private List<Tab> layoutTabs(Font font) {
            var open = CoreStorage.getInstance().pageManager.getOpenPages();
            int activeIdx = activeIndex();
            int count = Math.max(1, open.size());
            List<Tab> tabs = new ArrayList<>();
            int x = screen.getDynamicLeftMargin();
            for (int i = 0; i < count; i++) {
                CoreStoragePages.Page page = i < open.size() ? open.get(i) : null;
                String name = page != null ? page.name : "Page 1";
                boolean ae2 = page != null && CompatAe2.Patterns.getInstance().isPageBound(page.id);
                CoreModelTypes.Voltage tier = page != null ? page.defaultVoltageTier : null;
                tabs.add(new Tab(i, name, ae2 ? Toggle.ON : Toggle.OFF, tier, i == activeIdx ? Toggle.ON : Toggle.OFF, x, TAB_W));
                x += TAB_W + 3;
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

        /** The name after the tier, "AE2" first when linked to a pattern, cut with ".." to fit. True if cut. */
        private static boolean drawName(GuiGraphics graphics, Font font, Tab tab, int maxX, int y, int color) {
            int x = tab.x() + 4 + tierSlot(font) + 4;
            if (tab.ae2() == Toggle.ON) x = graphics.drawString(font, "AE2 ", x, y, ClientGui.Theme.INPUT, false);
            String full = tab.name();
            boolean cut = font.width(full) > maxX - x;
            graphics.drawString(font, cut ? font.plainSubstrByWidth(full, maxX - x - font.width("..")) + ".." : full, x, y, color, false);
            return cut;
        }

        private static int tierSlot(Font font) {
            if (tierSlot == 0) {
                tierSlot = ClientGui.TierLabel.width(null);
                for (CoreModelTypes.Voltage v : CoreModelTypes.Voltage.values()) tierSlot = Math.max(tierSlot, ClientGui.TierLabel.width(v));
            }
            return tierSlot;
        }

        private boolean overBadge(Font font, Tab tab, double virtualMouseX, double mouseY, int tabY) { return editingPageIndex != tab.index() && hit(virtualMouseX, mouseY, tab.x() + 4, tabY + 3, ClientGui.TierLabel.width(tab.tier()), 12); }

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
            tip = null;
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
            ClientGui.Scissor.enableScissor(graphics, hasLeftBtn ? leftMargin + NAV_W + 2 : leftMargin - 2, tabY - 2, hasRightBtn ? screen.width - NAV_W - 2 : screen.width, tabY + TAB_HEIGHT + 4);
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
            if (tab.active() == Toggle.ON) {
                graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT + 2, ClientGui.Theme.PANEL);
                graphics.fill(x, tabY, x + 1, tabY + TAB_HEIGHT + 2, ClientGui.Theme.LINE);
                graphics.fill(x + w - 1, tabY, x + w, tabY + TAB_HEIGHT + 2, ClientGui.Theme.LINE);
                graphics.fill(x, tabY, x + w, tabY + 2, ClientGui.Theme.SELECTED);
            }
            else if (hover) { graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT, ClientGui.Theme.ROW_HOVER); }
            if (editingPageIndex == tab.index() && renameBox != null) {
                ClientGuiDock.field(graphics, renameBox, x + 2, tabY + 2, Math.max(w - 4, 70), TAB_HEIGHT - 3, (int) virtualMouseX, mouseY, partialTicks);
                return;
            }
            drawTierBadge(graphics, tab.tier(), x + 4, tabY + 3, ClientGui.TierLabel.width(tab.tier()), overBadge(font, tab, virtualMouseX, mouseY, tabY) ? Toggle.ON : Toggle.OFF);
            boolean cut = drawName(graphics, font, tab, x + w - (count > 1 ? 15 : 4), tabY + 5, tab.active() == Toggle.ON || hover ? ClientGui.Theme.TEXT : ClientGui.Theme.MUTED);
            if (cut && hover) tip = tab.name();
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
            if (activePage != null && activePage.isModuleSubPage()) { return cleanUpOrphan(activePage) || handleBreadcrumbClick(activePage, mouseX, mouseY, button, tabY); }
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
                if (virtualMouseX >= tab.x() && virtualMouseX <= tab.x() + tab.w()) { return handleTabClick(font, tab, button, virtualMouseX, mouseY, tabY); }
            }
            int addX = endX(tabs);
            if (virtualMouseX >= addX && virtualMouseX <= addX + 18 && button == 0) {
                addPage();
                return true;
            }
            if (maxScrollX > 0 && mouseX <= addX + 38 && (button == 0 || button == 2)) {
                commitRename();
                resetCanvasInteraction();
                isDraggingTabBar = Toggle.ON;
                dragStartX = mouseX;
                initialScrollX = scrollX;
                return true;
            }
            commitRename();
            return false;
        }

        private boolean handleTabClick(Font font, Tab tab, int button, double virtualMouseX, double mouseY, int tabY) {
            int index = tab.index();
            var open = CoreStorage.getInstance().pageManager.getOpenPages();
            boolean closeClicked = open.size() > 1 && button == 0 && virtualMouseX >= tab.x() + tab.w() - 14 && virtualMouseX <= tab.x() + tab.w() - 2;
            if (closeClicked || button == 2) return handleCloseTabClick(index);
            CoreStoragePages.Page page = index < open.size() ? open.get(index) : null;
            if (overBadge(font, tab, virtualMouseX, mouseY, tabY)) {
                if (page == null || (button != 0 && button != 1)) return false;
                if (button == 0) { cycleTier(screen, page, Toggle.ON); }
                else {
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
            var open = bm.pageManager.getOpenPages();
            int index = open.indexOf(bm.pageManager.getActivePage());
            if (index < 0 || open.size() < 2) return false;
            return handleCloseTabClick(index);
        }

        private boolean handleCloseTabClick(int index) {
            commitRename();
            CoreStorage bm = CoreStorage.getInstance();
            var open = bm.pageManager.getOpenPages();
            if (index >= open.size()) return false;
            CoreStoragePages.Page target = open.get(index);
            if (Screen.hasShiftDown()) {
                screen.dialogManager.openDeletePagesDialog(List.of(target.id));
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
            if (ClientTutorial.INSTANCE.active == Toggle.ON && index != activeIndex()) {
                screen.dialogManager.openTutorialExitDialog(index);
                return true;
            }
            var open = CoreStorage.getInstance().pageManager.getOpenPages();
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

        /** A new page in the open page's folder (else Unsorted), opened in a new tab. */
        public void addPage() {
            CoreStoragePages pm = CoreStorage.getInstance().pageManager;
            CoreStoragePages.Page cur = pm.rootOf(pm.getActivePage());
            addPage(CoreStoragePages.isArchived(cur) ? "" : cur.folderPath);
        }

        public void addPage(String folder) {
            commitRename();
            resetCanvasInteraction();
            CoreStorage bm = CoreStorage.getInstance();
            CoreStoragePages.Page cur = bm.pageManager.getActivePage();
            if (cur != null) {
                cur.panX = screen.panX;
                cur.panY = screen.panY;
                cur.setZoom(screen.zoom);
            }
            bm.pageManager.addPage("Page " + (bm.pageManager.getPages().size() + 1), folder);
            applyView(bm.pageManager.getActivePage());
            screen.rebuildWidgets();
            click();
        }

        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (isDraggingTabBar == Toggle.OFF) return false;
            isDraggingTabBar = Toggle.OFF;
            return true;
        }

        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
            if (isDraggingTabBar == Toggle.OFF || maxScrollX <= 0) return false;
            scrollX = Math.max(0, Math.min(maxScrollX, initialScrollX + dragStartX - mouseX));
            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            int tabY = screen.getPageTabY();
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) return false;
            CoreStoragePages.Page page = hoveredBadgePage(mouseX, mouseY);
            if (page != null) {
                cycleTier(screen, page, delta > 0 ? Toggle.ON : Toggle.OFF);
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

        public boolean isEditing() { return editingPageIndex >= 0 && renameBox != null; }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!isEditing()) return false;
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { commitRename(); }
            else if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                editingPageIndex = -1;
                renameBox = null;
            }
            else { renameBox.keyPressed(keyCode, scanCode, modifiers); }
            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) { return isEditing() && renameBox.charTyped(codePoint, modifiers); }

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
                var open = bm.pageManager.getOpenPages();
                if (pageIdx < open.size()) {
                    int actualIndex = bm.pageManager.getPages().indexOf(open.get(pageIdx));
                    if (actualIndex >= 0) bm.pageManager.renamePage(actualIndex, newName);
                }
            }
            screen.rebuildWidgets();
        }

        // ---------------------------------------------------------------- module page bar
        private static String backLabel() { return Component.translatable("gui.gtcalcboard.subpage.back").getString(); }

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
            graphics.pose().popPose();
        }

        private boolean handleBreadcrumbClick(CoreStoragePages.Page activePage, double mouseX, double mouseY, int button, int tabY) {
            if (button != 0) return false;
            // The back link and the parent's name both go back to the parent page.
            Font font = Minecraft.getInstance().font;
            int backX = screen.getDynamicLeftMargin();
            int backW = font.width(backLabel()) + 10;
            int parentX = backX + backW + 8;
            if ((mouseX >= backX && mouseX <= backX + backW) || (mouseX >= parentX && mouseX <= parentX + font.width(parentText(activePage)))) {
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
            var open = CoreStorage.getInstance().pageManager.getOpenPages();
            for (Tab tab : tabs) {
                if (overBadge(font, tab, mouseX + scrollX, mouseY, tabY)) { return tab.index() < open.size() ? open.get(tab.index()) : null; }
            }
            return null;
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            CoreStoragePages.Page page = hoveredBadgePage(mouseX, mouseY);
            if (page != null) renderTierTooltip(graphics, font, page, mouseX, mouseY, screen);
            else if (tip != null) ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal(tip), mouseX, mouseY);
        }
    }
}
