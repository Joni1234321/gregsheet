package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.viewer.Viewer;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Build;
import com.gtceu.calcboard.client.ClientDialog.Kit;
import com.gtceu.calcboard.client.ClientGui.Theme;
import com.gtceu.calcboard.core.CoreStorageBlueprints.*;
import com.gtceu.calcboard.core.CoreStorageBlueprints.Disk.SavedBlueprintEntry;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.*;
import net.minecraft.world.item.ItemStack;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
/** The Blueprints pop-up: Files, Import and Export, for one page or a whole folder, and Backups of the board file. */
public class ClientDialogBlueprints extends ClientDialog.Popup {
    public enum Tab { FILES, IMPORT, EXPORT, BACKUPS }
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm");
    private static final int ROW_H = 20;
    private Tab tab = Tab.FILES;
    private final ClientDialog.Scroll scroll = new ClientDialog.Scroll();
    private final EditBox searchBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.dialog.disk_bp_search_hint"), 32);
    private final EditBox titleBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.dialog.bp_title_label"), 64);
    private final EditBox descBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.dialog.export_bp_desc_hint"), 120);
    private List<SavedBlueprintEntry> files = List.of();
    private List<File> backups = List.of();
    /** What the Import and Export tabs show; the import is null until there is something to import. */
    private Subject importing, exporting;

    public ClientDialogBlueprints(ClientGuiScreen parent) {
        super(parent, 440, 270);
        searchBox.setResponder(s -> scroll.toTop());
    }

    /** One page or one folder: the other is null. */
    private record Subject(Bundle page, FolderBundle folder) {
        private static Subject of(Bundle page, FolderBundle folder) { return page == null && folder == null ? null : new Subject(page, folder); }

        static Subject fromFile(File file) {
            FolderBundle folder = Disk.loadFolderBlueprint(file);
            return of(folder == null ? Disk.loadBlueprint(file) : null, folder);
        }

        static Subject fromClipboard() {
            String code = Minecraft.getInstance().keyboardHandler.getClipboard();
            FolderBundle folder = FolderCodec.importPackageFromString(code);
            return of(folder == null ? Codec.importPackageFromString(code) : null, folder);
        }

        String title() { return folder != null ? folder.rootFolderName : page.metadata.title; }
        String author() { return folder != null ? folder.author : page.metadata.author; }
        String description() { return folder != null ? folder.description : page.metadata.description; }

        void describe(String title, String description) {
            if (folder != null) {
                folder.setRootFolderName(title);
                folder.setDescription(description);
            } else {
                page.metadata.title = title;
                page.metadata.description = description;
            }
        }

        String code() { return folder != null ? FolderCodec.exportToString(folder) : Codec.exportToString(page.graph, title(), description(), author(), page.panX, page.panY, page.zoom); }
        File save() { return folder != null ? Disk.saveFolderBlueprint(title(), folder) : Disk.saveBlueprint(title(), page); }
    }

    // ---------------------------------------------------------------- opening
    public void open(Tab t) {
        visible = Toggle.ON;
        importing = null;
        exporting = null;
        searchBox.setValue("");
        showTab(t);
    }

    /** Export, with every page of a folder; an empty path is the whole board. */
    public void openExportFolder(String folderPath) {
        open(Tab.FILES);
        exporting = new Subject(null, FolderCodec.createFolderPackage(folderPath, folderPath, "", author()));
        showTab(Tab.EXPORT);
    }

    private void showTab(Tab t) {
        tab = t;
        scroll.toTop();
        searchBox.setFocused(false);
        if (t == Tab.FILES) files = Disk.listSavedBlueprints();
        if (t == Tab.BACKUPS) backups = CoreStorage.Backups.list(CoreStorage.getInstance().getDefaultSaveFile());
        if (t == Tab.IMPORT && importing == null) importing = Subject.fromClipboard();
        if (t == Tab.EXPORT) {
            if (exporting == null) {
                String name = CoreStorage.getInstance().pageManager.getActivePage().name;
                exporting = new Subject(new Bundle(Metadata.fromGraph(parent.getGraph(), name, "", author()), parent.getGraph(), parent.panX, parent.panY, parent.zoom), null);
            }
            titleBox.setValue(exporting.title());
            titleBox.setFocused(true);
            descBox.setValue(exporting.description());
            descBox.setFocused(false);
        }
    }

    static String author() { return Minecraft.getInstance().player.getScoreboardName(); }
    private static String dlg(String key, Object... args) { return text("gui.gtcalcboard.dialog." + key, args); }
    private static void notice(String key, Object... args) { ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard." + key, args)); }

    // ---------------------------------------------------------------- drawing
    @Override public void renderModal(ClientDialog.ModalContext context) {
        fitSize(440, 270);
        super.renderModal(context);
    }

    @Override protected void draw(Kit k, int x, int y) {
        frame(k, x, y, dlg("blueprints_title"));
        for (Tab t : Tab.values()) { k.tab(dlg("bp_tab_" + lower(t.name())), x + 10 + t.ordinal() * 68, y + 24, 64, 16, t == tab ? Toggle.ON : Toggle.OFF, () -> showTab(t)); }
        switch (tab) {
            case FILES -> drawFiles(k, x + 10, y + 46, w - 20);
            case IMPORT -> drawImport(k, x + 10, y + 46, w - 20);
            case EXPORT -> drawExport(k, x + 10, y + 46, w - 20);
            case BACKUPS -> drawBackups(k, x + 10, y + 46, w - 20);
        }
        hint(k, dlg("bp_hint_" + lower(tab.name())));
    }

    /** Where the row of main buttons starts, above the hint line. */
    private int buttonY() { return y() + h - 40; }

    private void drawFiles(Kit k, int x, int y, int w) {
        String query = lower(searchBox.getValue().trim());
        var rows = files.stream().filter(f -> lower(titleOf(f)).contains(query) || lower(f.fileName()).contains(query)).toList();
        k.input(searchBox, x, y, w, 16);
        int listY = y + 20, listH = buttonY() - 6 - listY;
        k.list(scroll, rows, x, listY, w, listH, ROW_H, (file, i, rx, ry, rw) -> {
            k.rightHit(rx, ry, rw, ROW_H, () -> openFileMenu(file));
            k.row(rx, ry, rw, ROW_H, Toggle.OFF, () -> importFile(file));
            int dateX = k.textRight(DATE_FORMAT.format(new Date(file.lastModified())), rx + rw - 6, ry + 6, Theme.FAINT);
            int countX = k.textRight(counts(file.metadata()), dateX - 12, ry + 6, Theme.MUTED);
            if (lower(file.fileName()).endsWith(".png")) countX = k.textRight(dlg("bp_picture"), countX - 10, ry + 6, Theme.INPUT);
            k.text(k.fit(titleOf(file), countX - rx - 14), rx + 6, ry + 6, Theme.TEXT);
        });
        if (rows.isEmpty()) k.textCenter(dlg("disk_bp_empty"), x + w / 2, listY + listH / 2 - 4, Theme.MUTED);
        int by = buttonY();
        k.button(dlg("btn_save_current_to_disk"), x, by, 150, 20, Kit.Style.PRIMARY, () -> showTab(Tab.EXPORT));
        k.button(dlg("btn_open_folder"), x + w - 160, by, 80, 20, Disk::openBlueprintsFolder);
        k.button(dlg("btn_refresh"), x + w - 76, by, 76, 20, () -> showTab(Tab.FILES));
    }

    private static String titleOf(SavedBlueprintEntry file) { return file.metadata().title; }

    private void openFileMenu(SavedBlueprintEntry file) {
        openMenu(menu -> menu
                .add(dlg("bp_tab_import"), () -> importFile(file))
                .add(dlg("btn_copy_clipboard"), () -> {
                    Subject subject = readFile(file);
                    if (subject != null) copy(subject);
                })
                .addDanger(text("gui.gtcalcboard.page_delete.confirm"), () -> parent.dialogManager.openConfirm(
                        dlg("bp_delete_title"), dlg("bp_delete_desc", titleOf(file)), text("gui.gtcalcboard.page_delete.confirm"), () -> {
                            Disk.deleteBlueprint(file.file());
                            files = Disk.listSavedBlueprints();
                            notice("blueprint_deleted", file.fileName());
                            playSound(SoundEvents.ITEM_BREAK, 1.0F);
                        })));
    }

    /** Null, with a message, if the file is not a blueprint. */
    private Subject readFile(SavedBlueprintEntry file) {
        Subject subject = Subject.fromFile(file.file());
        if (subject == null) notice("import_fail");
        return subject;
    }

    private void importFile(SavedBlueprintEntry file) {
        Subject subject = readFile(file);
        if (subject == null) return;
        importing = subject;
        showTab(Tab.IMPORT);
    }

    /** A file dropped on the board comes in as a new page (or folder), as Import does. */
    public void importDropped(File file) {
        importing = Subject.fromFile(file);
        if (importing == null) { notice(lower(file.getName()).endsWith(".png") ? "png_no_board" : "drop_fail"); }
        else {
            tab = Tab.IMPORT;
            enter();
        }
    }

    private void drawImport(Kit k, int x, int y, int w) {
        int by = buttonY();
        if (importing == null) {
            k.textCenter(dlg("bp_nothing_to_import"), x + w / 2, y + 50, Theme.TEXT);
            k.textCenter(dlg("bp_nothing_to_import_help"), x + w / 2, y + 64, Theme.MUTED);
            k.button(dlg("btn_paste_from_clipboard"), x + w / 2 - 70, y + 84, 140, 20, Kit.Style.PRIMARY, this::paste);
            return;
        }
        String author = importing.author().isEmpty() ? "" : dlg("bp_by", importing.author());
        int authorX = k.textRight(author, x + w, y + 2, Theme.MUTED);
        k.text(k.fit(importing.title(), authorX - x - 8), x, y + 2, Theme.TEXT);
        k.text(k.fit(importing.description(), w), x, y + 14, Theme.FAINT);
        drawContents(k, importing, x, y + 28, w, by - y - 34);
        k.button(dlg("btn_paste_from_clipboard"), x, by, 124, 20, this::paste);
        if (importing.folder != null) { k.button(dlg("btn_import_folder"), x + w - 140, by, 140, 20, Kit.Style.PRIMARY, this::enter); }
        else {
            k.button(dlg("btn_import_overwrite"), x + w - 270, by, 134, 20, this::importOverPage);
            k.button(dlg("btn_import_new_page"), x + w - 130, by, 130, 20, Kit.Style.PRIMARY, this::enter);
        }
    }

    private void drawExport(Kit k, int x, int y, int w) {
        k.text(dlg("bp_title_label"), x, y + 4, Theme.MUTED);
        k.input(titleBox, x + 76, y, w - 76, 16);
        k.text(dlg("bp_desc_label"), x, y + 24, Theme.MUTED);
        k.input(descBox, x + 76, y + 20, w - 76, 16);
        int by = buttonY();
        drawContents(k, exporting, x, y + 42, w, by - y - 48);
        k.button(dlg("btn_save_to_disk"), x, by, 130, 20, this::exportToFile);
        k.button(dlg("btn_copy_clipboard"), x + w - 130, by, 130, 20, Kit.Style.PRIMARY, this::enter);
    }

    /** What is in the blueprint: the list of pages of a folder, or the size, power and main items of one page. */
    private void drawContents(Kit k, Subject subject, int x, int y, int w, int h) {
        if (subject.folder != null) {
            k.list(scroll, subject.folder.pages, x, y, w, h, ROW_H, (page, i, rx, ry, rw) -> {
                k.row(rx, ry, rw, ROW_H, Toggle.OFF, null);
                if (!page.icon().isEmpty()) k.g.renderItem(page.icon(), rx + 5, ry + 2);
                int cardsX = k.textRight(count(page.graph().getNodes().size(), "card"), rx + rw - 6, ry + 6, Theme.MUTED);
                int end = k.text(k.fit(page.name(), cardsX - rx - 34), rx + 26, ry + 6, Theme.TEXT);
                k.text(k.fit(page.relativeFolderPath(), cardsX - end - 16), end + 8, ry + 6, Theme.FAINT);
            });
            return;
        }
        Metadata meta = subject.page.metadata;
        k.box(x, y, w, h, Theme.SLOT, Theme.SLOT_LINE);
        k.text(counts(meta) + ", " + count(meta.connectionCount, "wire"), x + 8, y + 8, Theme.TEXT);
        drawPower(k, x + 8, y + 21, meta);
        drawIcons(k, dlg("bp_inputs"), meta.getPrimaryInputs(), x + 8, y + 36);
        drawIcons(k, dlg("bp_outputs"), meta.getPrimaryOutputs(), x + 8, y + 58);
    }

    private static String count(int n, String what) { return n + " " + dlg("bp_" + what + (n == 1 ? "" : "s")); }
    /** "6 cards, 23 machines": a card can stand for several machines. */
    private static String counts(Metadata meta) { return count(meta.nodeCount, "card") + ", " + count(meta.getMachineCount(), "machine"); }

    /** Net power: EU first, then FE, then SU. A positive EU value is a drain. */
    private static void drawPower(Kit k, int x, int y, Metadata meta) {
        boolean eu = Math.abs(meta.netEuPerTick) > 0.01, fe = Math.abs(meta.netFePerTick) > 0.01, su = Math.abs(meta.netSuPerTick) > 0.01;
        double made = eu ? -meta.netEuPerTick : fe ? meta.netFePerTick : su ? meta.netSuPerTick : 0;
        String unit = eu || (!fe && !su) ? "EU/t" : fe ? "FE/t" : "SU";
        k.text(fmt("%s%,.1f %s", made > 0 ? "+" : "", made, unit), x, y, made > 0 ? Theme.POWER : made < 0 ? Theme.OUTPUT : Theme.MUTED);
    }

    /** A label and up to six item icons, with the rate in a tooltip. */
    private static void drawIcons(Kit k, String label, List<CoreModelRecipe.Stack> stacks, int x, int y) {
        k.text(label, x, y + 4, Theme.MUTED);
        int ix = x + 52;
        if (stacks.isEmpty()) k.text(text("gui.gtcalcboard.none"), ix, y + 4, Theme.FAINT);
        for (CoreModelRecipe.Stack stack : stacks) {
            k.box(ix - 1, y - 1, 18, 18, Theme.PANEL, Theme.SLOT_LINE);
            ClientRender.Ingredients.render(k.g, stack, ix, y);
            if (k.hover(ix, y, 16, 16)) k.tooltip = List.of(ClientDialog.line(stack.getDisplayName(), ClientGuiFormat.formatRate(stack.amount, stack), Theme.TEXT));
            ix += 20;
        }
    }

    private void drawBackups(Kit k, int x, int y, int w) {
        int listH = buttonY() - 6 - y;
        k.list(scroll, backups, x, y, w, listH, ROW_H, (file, i, rx, ry, rw) -> {
            k.rightHit(rx, ry, rw, ROW_H, () -> openMenu(menu -> menu.add(dlg("btn_open_folder"), () -> Util.getPlatform().openFile(file.getParentFile()))));
            k.row(rx, ry, rw, ROW_H, Toggle.OFF, () -> parent.dialogManager.openConfirm(dlg("backup_load_title"), dlg("backup_load_desc"), dlg("backup_load"), () -> restore(file)));
            int sizeX = k.textRight(fmt("%.0f KB", Math.ceil(file.length() / 1024.0)), rx + rw - 6, ry + 6, Theme.FAINT);
            if (CoreStorage.Backups.pages(file) >= 0) k.textRight(count(CoreStorage.Backups.pages(file), "page"), sizeX - 12, ry + 6, Theme.MUTED);
            k.text(CoreStorage.Backups.when(file), rx + 6, ry + 6, Theme.TEXT);
        });
        if (backups.isEmpty()) k.textCenter(dlg("backup_empty"), x + w / 2, y + listH / 2 - 4, Theme.MUTED);
    }

    /** Loads a backup in place of the board (backing the board up first) and reopens the screen on it. */
    private void restore(File backup) {
        try { CoreStorage.getInstance().restoreBackup(backup); } catch (Exception e) {
            notice("backup_load_fail");
            return;
        }
        ClientGui.Prefs.INSTANCE.applyPreferencesTo(CoreStorage.getInstance());
        notice("backup_loaded", CoreStorage.Backups.when(backup));
        ClientGuiScreen.openScreen(parent);
    }

    // ---------------------------------------------------------------- actions
    @Override protected void enter() {
        if (tab == Tab.IMPORT && importing != null) {
            if (importing.folder != null) importFolder();
            else importAsPage();
        } else if (tab == Tab.EXPORT) {
            applyTitle();
            copy(exporting);
            close();
        }
    }

    private void paste() {
        Subject copied = Subject.fromClipboard();
        if (copied == null) notice("import_fail");
        else importing = copied;
    }

    private static void copy(Subject subject) {
        Minecraft.getInstance().keyboardHandler.setClipboard(subject.code());
        notice("copy_success");
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.3F);
    }

    private void applyTitle() {
        String title = titleBox.getValue().trim();
        exporting.describe(title.isEmpty() ? exporting.title() : title, descBox.getValue().trim());
    }

    private void exportToFile() {
        applyTitle();
        File saved = exporting.save();
        if (saved == null) {
            notice("disk_save_fail");
            return;
        }
        notice("disk_save_success", saved.getName());
        playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
        close();
    }

    private void importFolder() {
        int first = FolderCodec.importFolderToBoardManager(importing.folder, "");
        if (first >= 0) {
            CoreStorage.getInstance().pageManager.switchPage(first);
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_import_success", importing.title(), importing.folder.pages.size()));
            parent.rebuildWidgets();
        }
        close();
    }

    private void importAsPage() {
        Bundle pkg = importing.page;
        CoreStoragePages.Page page = new CoreStoragePages.Page(importing.title());
        page.graph.copyFrom(pkg.graph);
        page.panX = pkg.panX;
        page.panY = pkg.panY;
        page.setZoom(pkg.zoom);
        CoreStoragePages pages = CoreStorage.getInstance().pageManager;
        pages.addPage(page);
        pages.switchPage(pages.getPages().size() - 1);
        imported(pkg);
    }

    private void importOverPage() {
        parent.getGraph().copyFrom(importing.page.graph);
        imported(importing.page);
    }

    private void imported(Bundle pkg) {
        parent.setPanX(pkg.panX);
        parent.setPanY(pkg.panY);
        parent.setZoom(pkg.zoom);
        parent.rebuildWidgets();
        parent.markSummaryDirty();
        notice("import_success", pkg.graph.getNodes().size());
        playSound(SoundEvents.PLAYER_LEVELUP, 1.1F);
        close();
    }

    /** Makes a new page from a recipe, set up like the base machine of a page. */
    public static class TemplateClone extends ClientDialog.Popup {
        private final EditBox recipeSearchBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.search_hint"), 64);
        private final EditBox folderBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.folder_hint"), 64);
        private final EditBox pageNameBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.name_hint"), 64);
        private CoreCatalog.Template template;
        private CoreModelRecipe.Searchable selectedRecipe = null;
        private final List<CoreModelRecipe.Searchable> searchResults = new ArrayList<>();
        private final ClientDialog.Scroll scroll = new ClientDialog.Scroll();

        public TemplateClone(ClientGuiScreen parent) {
            super(parent, 380, 270);
            recipeSearchBox.setResponder(s -> updateRecipeSearch());
        }

        /** Opens with the hardware of the page's base machine (or its first machine) as the template. */
        public void open(CoreStoragePages.Page page) {
            CoreStoragePages.Page basePage = page != null ? page : CoreStorage.getInstance().pageManager.getActivePage();
            CoreModelNode baseNode = null;
            if (basePage != null) {
                baseNode = basePage.graph.findBaseNode();
                if (baseNode == null && !basePage.graph.getNodes().isEmpty()) baseNode = basePage.graph.getNodes().get(0);
            }
            CoreCatalog.Template fromNode = baseNode != null ? CoreCatalog.Template.fromNode(baseNode) : null;
            template = fromNode != null ? fromNode : new CoreCatalog.Template(null, "Standard", null, null, null, 1, null, Build.SINGLEBLOCK);
            visible = Toggle.ON;
            selectedRecipe = null;
            scroll.toTop();
            recipeSearchBox.setValue("");
            recipeSearchBox.setFocused(true);
            folderBox.setValue(basePage != null ? basePage.folderPath : "");
            folderBox.setFocused(false);
            pageNameBox.setValue("");
            pageNameBox.setFocused(false);
        }

        /** Up to 100 recipes whose name, category or mod contains the search text. */
        private void updateRecipeSearch() {
            searchResults.clear();
            scroll.toTop();
            String query = lower(recipeSearchBox.getValue().trim());
            ClientSearch.Cache.getGlobalRecipes().stream().filter(r -> query.isEmpty() || lower(r.displayName()).contains(query) || (r.categoryName() != null && lower(r.categoryName()).contains(query)) || lower(r.modId()).contains(query)).limit(100).forEach(searchResults::add);
        }

        private boolean canCreate() { return selectedRecipe != null && !pageNameBox.getValue().trim().isEmpty(); }

        private void select(CoreModelRecipe.Searchable recipe) {
            selectedRecipe = recipe;
            if (pageNameBox.getValue().trim().isEmpty()) pageNameBox.setValue(recipe.displayName() + " Line");
        }

        @Override public boolean closesOnOutsideClick() { return true; }

        @Override protected void draw(Kit k, int x, int y) {
            frame(k, x, y, text("gui.gtcalcboard.template_clone.title"));
            k.box(x + 14, y + 24, w - 28, 22, Theme.CARD, Theme.CARD_LINE);
            k.text(k.fit(template.displayName + " (" + template.getHardwareSummary() + ")", w - 40), x + 20, y + 31, Theme.TEXT);
            k.input(recipeSearchBox, x + 14, y + 52, w - 28, 16);
            k.list(scroll, searchResults, x + 14, y + 72, w - 28, 112, 20, (r, i, rx, ry, rw) -> {
                k.row(rx, ry, rw, 20, r == selectedRecipe ? Toggle.ON : Toggle.OFF, () -> select(r));
                if (r.outputIds() != null && r.outputIds().length > 0 && r.outputIds()[0] != null) { k.g.renderItem(new ItemStack(item(r.outputIds()[0])), rx + 5, ry + 2); }
                int catX = k.textRight(r.categoryName() != null ? r.categoryName() : r.modId(), rx + rw - 6, ry + 6, Theme.FAINT);
                k.text(k.fit(r.displayName(), catX - rx - 34), rx + 26, ry + 6, r == selectedRecipe ? Theme.SELECTED : Theme.TEXT);
            });
            if (searchResults.isEmpty()) k.textCenter(text("gui.gtcalcboard.template_clone.no_recipes"), x + w / 2, y + 124, Theme.MUTED);
            int half = (w - 36) / 2, rightX = x + 22 + half;
            k.text(text("gui.gtcalcboard.template_clone.folder_label"), x + 14, y + 192, Theme.MUTED);
            k.text(text("gui.gtcalcboard.template_clone.name_label"), rightX, y + 192, Theme.MUTED);
            k.input(folderBox, x + 14, y + 204, half, 16);
            k.input(pageNameBox, rightX, y + 204, half, 16);
            k.button(text("gui.gtcalcboard.cancel"), x + w - 204, y + h - 30, 90, 20, this::close);
            k.button(text("gui.gtcalcboard.template_clone.create_btn"), x + w - 108, y + h - 30, 94, 20, Kit.Style.PRIMARY, canCreate() ? this::performCreatePage : null);
        }

        @Override protected void enter() { if (canCreate()) performCreatePage(); }

        private void performCreatePage() {
            String pageName = pageNameBox.getValue().trim();
            CoreStorage storage = CoreStorage.getInstance();
            CoreStoragePages.Page cur = storage.pageManager.getActivePage();
            if (cur != null) {
                cur.panX = parent.panX;
                cur.panY = parent.panY;
                cur.setZoom(parent.zoom);
            }
            CoreStoragePages.Page newPage = storage.pageManager.addPage(pageName, folderBox.getValue().trim());
            CoreModelNode templateNode = Viewer.getActiveAdapter().convertToNode(selectedRecipe.recipe());
            if (newPage != null && templateNode != null) {
                CoreModelNode appliedNode = template.applyToRecipe(templateNode, 40.0, 40.0);
                if (appliedNode != null) newPage.graph.addNode(appliedNode);
                parent.setPanX(newPage.panX);
                parent.setPanY(newPage.panY);
                parent.setZoom(newPage.zoom);
                ClientGuiScreen.lastPanX = newPage.panX;
                ClientGuiScreen.lastPanY = newPage.panY;
                ClientGuiScreen.lastZoom = newPage.zoom;
            }
            parent.rebuildWidgets();
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.template_cloned", pageName));
            close();
        }
    }
}
