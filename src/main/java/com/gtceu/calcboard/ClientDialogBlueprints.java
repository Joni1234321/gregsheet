package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import com.gtceu.calcboard.CoreStorageBlueprints.Disk.SavedBlueprintEntry;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

public final class ClientDialogBlueprints {
    private ClientDialogBlueprints() {}

    private static String dlg(String key, Object... args) {
        return text("gui.gtcalcboard.dialog." + key, args);
    }

    private static String author() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.getScoreboardName() : "Player";
    }

    private static EditBox input(int width, int maxLength, String key) {
        EditBox box = new EditBox(Minecraft.getInstance().font, 0, 0, width, 16, Component.translatable(key));
        box.setMaxLength(maxLength);
        return box;
    }

    private static void place(Kit k, EditBox box, int x, int y) {
        box.setX(x);
        box.setY(y);
        box.render(k.g, k.mouseX, k.mouseY, 0);
    }

    /** The first of the boxes that has focus, or null. */
    private static EditBox focused(EditBox... boxes) {
        for (EditBox box : boxes) {
            if (box.isFocused()) return box;
        }
        return null;
    }

    /** Clicks the text boxes and moves focus to the one that was hit, if any. */
    private static boolean clickInputs(double mouseX, double mouseY, int button, EditBox... boxes) {
        EditBox hit = null;
        for (EditBox box : boxes) {
            if (box.mouseClicked(mouseX, mouseY, button)) hit = box;
        }
        if (hit == null) return false;
        for (EditBox box : boxes) box.setFocused(box == hit);
        return true;
    }

    private static boolean isEnter(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
    }

    private static void copiedToClipboard(String code) {
        Minecraft.getInstance().keyboardHandler.setClipboard(code);
        ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.copy_success")));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.3F));
    }

    private static String statsLine(int nodes, int machines, int wires) {
        String nodeWord = dlg("bp_nodes");
        String wireWord = dlg("bp_wires");
        return machines > 0 && machines != nodes
                ? String.format(Locale.ROOT, "⚙ %d %s (%d %s), %d %s", nodes, nodeWord, machines, dlg("bp_machines"), wires, wireWord)
                : String.format(Locale.ROOT, "⚙ %d %s, %d %s", nodes, nodeWord, wires, wireWord);
    }

    /** Net power line of a blueprint: EU first, then FE, then SU. A positive EU value is a drain. */
    private static void drawPower(Kit k, int x, int y, double eu, double fe, double su) {
        String icon = "⚡";
        String unit;
        double made;
        if (Math.abs(eu) > 0.01) {
            unit = "EU/t";
            made = -eu;
        } else if (Math.abs(fe) > 0.01) {
            unit = "FE/t";
            made = fe;
        } else if (Math.abs(su) > 0.01) {
            icon = "⚙";
            unit = "SU";
            made = su;
        } else {
            k.text("⚡ 0 EU/t", x, y, Theme.MUTED);
            return;
        }
        String line = String.format(Locale.ROOT, "%s %s%,.1f %s", icon, made > 0 ? "+" : "-", Math.abs(made), unit);
        k.text(line, x, y, made > 0 ? Theme.POWER : Theme.OUTPUT);
    }

    /** Draws the pages of a folder blueprint in a scrolling box and returns the height of the content. */
    private static int drawPageList(Kit k, List<CoreStorageBlueprints.FolderBundle.FolderPageEntry> pages,
                                    int listX, int listY, int listW, int listH, double scrollY, boolean exportView) {
        k.box(listX, listY, listW, listH, Theme.SLOT, Theme.SLOT_LINE);
        ClientGui.Scissor.enableScissor(k.g, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        int rowY = listY + 3 - (int) scrollY;
        for (CoreStorageBlueprints.FolderBundle.FolderPageEntry entry : pages) {
            k.row(listX + 2, rowY, listW - 4, 18, false, null);
            if (entry.icon() != null && !entry.icon().isEmpty()) {
                k.g.renderItem(entry.icon(), listX + 4, rowY + 1);
            } else {
                k.text("▪", listX + 4, rowY + 4, Theme.MUTED);
            }
            k.text(entry.name(), listX + 24, rowY + 5, Theme.TEXT);
            String path = entry.relativeFolderPath();
            if (!path.isEmpty()) {
                k.text((exportView ? " (≡ " : " (") + path + ")", listX + 24 + k.font.width(entry.name()), rowY + 5, Theme.FAINT);
            }
            if (exportView && entry.graph() != null) {
                k.textRight("⚡" + entry.graph().getNodes().size() + " 〰" + entry.graph().getConnections().size(), listX + listW - 6, rowY + 5, Theme.MUTED);
            }
            rowY += 20;
        }
        k.g.disableScissor();
        return 3 + pages.size() * 20;
    }

    /** What the blueprint pop-ups share: the frame with its close box, ingredient icons, and the way to the saved files. */
    abstract static class Base extends ClientDialog.Popup {
        Base(ClientGuiScreen parent, int w, int h) {
            super(parent, w, h);
        }

        void frame(Kit k, int x, int y, String title) {
            k.frame(x, y, w, h, title);
            k.closeBox(x + w - 18, y + 3, this::close);
        }

        /** Up to six ingredient icons in a row, with a tooltip on hover. */
        void drawIcons(Kit k, List<CoreModelRecipe.Stack> stacks, int ix, int iy) {
            for (int i = 0; i < Math.min(6, stacks.size()); i++, ix += 20) {
                CoreModelRecipe.Stack stack = stacks.get(i);
                k.box(ix - 1, iy - 1, 18, 18, Theme.SLOT, Theme.SLOT_LINE);
                ClientRender.Ingredients.render(k.g, stack, ix, iy);
                if (k.hover(ix, iy, 16, 16)) {
                    Component tip = Component.literal(stack.getDisplayName() + String.format(" (%,.2f/s)", stack.amount));
                    ClientRenderTooltips.Board.renderTooltip(k.g, k.font, tip, k.mouseX, k.mouseY, k.g.guiWidth(), k.g.guiHeight());
                }
            }
        }

        void openDiskDialog() {
            close();
            parent.dialogManager.diskBlueprintsDialog.open();
        }
    }

    /** Browses, loads, copies and deletes saved blueprint files (*.gtcb). */
    public static class Disk extends Base {
        private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        private static final int ITEM_H = 36;
        private static final int VISIBLE_ITEMS = 4;

        private final EditBox searchInput = input(260, 32, "gui.gtcalcboard.dialog.disk_bp_search");
        private List<SavedBlueprintEntry> allEntries = List.of();
        private List<SavedBlueprintEntry> filteredEntries = List.of();
        private int scrollOffset = 0;
        // A delete needs a second click on the same entry.
        private File pendingDeleteFile = null;

        public Disk(ClientGuiScreen parent) {
            super(parent, 360, 230);
            searchInput.setHint(Component.translatable("gui.gtcalcboard.dialog.disk_bp_search_hint"));
            searchInput.setResponder(s -> updateFilter());
        }

        public void open() {
            visible = true;
            scrollOffset = 0;
            pendingDeleteFile = null;
            searchInput.setValue("");
            searchInput.setFocused(false);
            refreshList();
        }

        private void refreshList() {
            allEntries = CoreStorageBlueprints.Disk.listSavedBlueprints();
            updateFilter();
        }

        private void updateFilter() {
            String query = searchInput.getValue().trim().toLowerCase(Locale.ROOT);
            filteredEntries = allEntries.stream().filter(entry -> {
                String title = entry.metadata() != null && entry.metadata().title != null ? entry.metadata().title.toLowerCase(Locale.ROOT) : "";
                return query.isEmpty() || title.contains(query) || entry.fileName().toLowerCase(Locale.ROOT).contains(query);
            }).toList();
            scrollOffset = Math.min(scrollOffset, Math.max(0, filteredEntries.size() - VISIBLE_ITEMS));
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, "✓ " + dlg("disk_bp_title"));
            k.button("≡ " + dlg("btn_open_folder"), x + w - 86, y + 3, 66, 14, CoreStorageBlueprints.Disk::openBlueprintsFolder);
            place(k, searchInput, x + 12, y + 26);
            k.button("⟲ " + dlg("btn_refresh"), x + w - 84, y + 26, 72, 16, this::refreshList);

            int listY = y + 46;
            int listH = h - 74;
            k.box(x + 10, listY, w - 20, listH, Theme.SLOT, Theme.SLOT_LINE);
            if (filteredEntries.isEmpty()) {
                k.g.drawCenteredString(k.font, dlg("disk_bp_empty"), x + w / 2, listY + listH / 2 - 4, Theme.MUTED);
            } else {
                int maxScroll = Math.max(0, filteredEntries.size() - VISIBLE_ITEMS);
                scrollOffset = Math.min(scrollOffset, maxScroll);
                for (int i = 0; i < VISIBLE_ITEMS && scrollOffset + i < filteredEntries.size(); i++) {
                    drawEntry(k, filteredEntries.get(scrollOffset + i), x, listY + 3 + i * (ITEM_H + 2));
                }
                if (maxScroll > 0) {
                    int barH = listH - 6;
                    int thumbH = Math.max(12, barH * VISIBLE_ITEMS / filteredEntries.size());
                    int thumbY = listY + 3 + (barH - thumbH) * scrollOffset / maxScroll;
                    k.g.fill(x + w - 14, listY + 3, x + w - 11, listY + listH - 3, Theme.CARD);
                    k.g.fill(x + w - 14, thumbY, x + w - 11, thumbY + thumbH, Theme.HOVER_LINE);
                }
            }

            int btmY = y + h - 24;
            k.button("✓ " + dlg("btn_save_current_to_disk"), x + 12, btmY, 150, 18, Kit.Style.PRIMARY, () -> {
                close();
                parent.dialogManager.exportBlueprintDialog.open();
            });
            k.button(text("gui.gtcalcboard.cancel"), x + w - 74, btmY, 62, 18, this::close);
        }

        private void drawEntry(Kit k, SavedBlueprintEntry entry, int x, int itemY) {
            k.box(x + 12, itemY, w - 24, ITEM_H, Theme.CARD, k.hover(x + 12, itemY, w - 24, ITEM_H) ? Theme.HOVER_LINE : Theme.CARD_LINE);

            CoreStorageBlueprints.Metadata meta = entry.metadata();
            String title = meta != null && meta.title != null && !meta.title.isEmpty() ? meta.title : entry.fileName();
            k.text(k.font.plainSubstrByWidth(title, 170), x + 16, itemY + 4, Theme.TEXT);
            k.text(DATE_FORMAT.format(new Date(entry.lastModified())), x + 16, itemY + 16, Theme.FAINT);
            int nodeCount = meta != null ? meta.nodeCount : 0;
            int machineCount = meta != null ? meta.getMachineCount() : 0;
            String stats = machineCount > 0 && machineCount != nodeCount
                    ? String.format(Locale.ROOT, "⚙ %d (%d)", nodeCount, machineCount)
                    : String.format(Locale.ROOT, "⚙ %d", nodeCount);
            k.text(stats, x + 16, itemY + 25, Theme.MUTED);

            int btnX = x + w - 130;
            int btnY = itemY + 6;
            k.button("«", btnX, btnY, 38, 22, Kit.Style.PRIMARY, () -> loadBlueprintEntry(entry));
            k.button("»", btnX + 42, btnY, 38, 22, () -> copyBlueprintCode(entry));
            boolean pending = entry.file().equals(pendingDeleteFile);
            k.button(pending ? "✔?" : "✖", btnX + 84, btnY, 28, 22, Kit.Style.DANGER, () -> {
                if (entry.file().equals(pendingDeleteFile)) {
                    CoreStorageBlueprints.Disk.deleteBlueprint(entry.file());
                    pendingDeleteFile = null;
                    refreshList();
                    ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.blueprint_deleted", entry.fileName())));
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.0F));
                } else {
                    pendingDeleteFile = entry.file();
                }
            });
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return clickInputs(mouseX, mouseY, button, searchInput) || super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            int maxScroll = Math.max(0, filteredEntries.size() - VISIBLE_ITEMS);
            if (maxScroll <= 0) return false;
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.signum(delta)));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return !searchInput.isFocused() || searchInput.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            return !searchInput.isFocused() || searchInput.charTyped(codePoint, modifiers);
        }

        private void loadBlueprintEntry(SavedBlueprintEntry entry) {
            CoreStorageBlueprints.FolderBundle folderPkg = CoreStorageBlueprints.Disk.loadFolderBlueprint(entry.file());
            if (folderPkg != null) {
                close();
                parent.dialogManager.openImportFolderDialog(folderPkg);
                return;
            }
            CoreStorageBlueprints.Bundle pkg = CoreStorageBlueprints.Disk.loadBlueprint(entry.file());
            if (pkg == null) {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.import_fail")));
                return;
            }
            close();
            parent.dialogManager.importBlueprintDialog.open(pkg);
        }

        private void copyBlueprintCode(SavedBlueprintEntry entry) {
            CoreStorageBlueprints.FolderBundle folderPkg = CoreStorageBlueprints.Disk.loadFolderBlueprint(entry.file());
            if (folderPkg != null) {
                copiedToClipboard(CoreStorageBlueprints.FolderCodec.exportToString(folderPkg));
                return;
            }
            CoreStorageBlueprints.Bundle pkg = CoreStorageBlueprints.Disk.loadBlueprint(entry.file());
            if (pkg != null) {
                CoreStorageBlueprints.Metadata meta = pkg.metadata;
                String title = meta != null ? meta.title : entry.fileName();
                String desc = meta != null ? meta.description : "";
                String author = meta != null ? meta.author : "";
                copiedToClipboard(CoreStorageBlueprints.Codec.exportToString(pkg.graph, title, desc, author, pkg.panX, pkg.panY, pkg.zoom));
            }
        }
    }

    /** Packs the open page as a blueprint, with a title and description, to the clipboard or a file. */
    public static class Export extends Base {
        private final EditBox titleInput = input(312, 64, "gui.gtcalcboard.dialog.bp_title_label");
        private final EditBox descInput = input(312, 120, "gui.gtcalcboard.dialog.bp_desc_label");
        private CoreStorageBlueprints.Metadata previewMeta;

        public Export(ClientGuiScreen parent) {
            super(parent, 340, 220);
            descInput.setHint(Component.translatable("gui.gtcalcboard.dialog.export_bp_desc_hint"));
        }

        public void open() {
            visible = true;
            CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getActivePage();
            String defaultTitle = page != null && page.name != null && !page.name.isEmpty() ? page.name : "Factory Blueprint";
            previewMeta = CoreStorageBlueprints.Metadata.fromGraph(parent.getGraph(), defaultTitle, "", author());
            titleInput.setValue(defaultTitle);
            titleInput.setFocused(true);
            descInput.setValue("");
            descInput.setFocused(false);
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, "» " + dlg("export_bp_title"));
            k.button("≡ " + dlg("btn_open_folder"), x + w - 80, y + 3, 60, 14, CoreStorageBlueprints.Disk::openBlueprintsFolder);
            k.text(dlg("bp_title_label"), x + 14, y + 28, Theme.MUTED);
            place(k, titleInput, x + 14, y + 38);
            k.text(dlg("bp_desc_label"), x + 14, y + 61, Theme.MUTED);
            place(k, descInput, x + 14, y + 72);

            int panelY = y + 96;
            k.box(x + 14, panelY, w - 28, 74, Theme.SLOT, Theme.SLOT_LINE);
            k.text(statsLine(previewMeta.nodeCount, previewMeta.getMachineCount(), previewMeta.connectionCount), x + 20, panelY + 6, Theme.TEXT);
            drawPower(k, x + 20, panelY + 18, previewMeta.netEuPerTick, previewMeta.netFePerTick, previewMeta.netSuPerTick);
            k.text(dlg("bp_outputs") + ":", x + 20, panelY + 32, Theme.MUTED);
            List<CoreModelRecipe.Stack> outputs = previewMeta.getPrimaryOutputs();
            if (outputs.isEmpty()) {
                k.text("(None)", x + 20, panelY + 48, Theme.FAINT);
            } else {
                drawIcons(k, outputs, x + 20, panelY + 46);
            }

            int btnY = y + h - 28;
            k.button("» " + dlg("btn_copy_clipboard"), x + 14, btnY, 120, 20, Kit.Style.PRIMARY, this::commitExportClipboard);
            k.button("✓ " + dlg("btn_save_to_disk"), x + 140, btnY, 115, 20, this::commitExportDisk);
            k.button(text("gui.gtcalcboard.cancel"), x + 261, btnY, w - 275, 20, this::close);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return clickInputs(mouseX, mouseY, button, titleInput, descInput) || super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (isEnter(keyCode)) {
                commitExportClipboard();
            } else {
                EditBox box = focused(titleInput, descInput);
                if (box != null) box.keyPressed(keyCode, scanCode, modifiers);
            }
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            EditBox box = focused(titleInput, descInput);
            return box == null || box.charTyped(codePoint, modifiers);
        }

        private String title() {
            String title = titleInput.getValue().trim();
            return title.isEmpty() ? "Factory Blueprint" : title;
        }

        private void commitExportClipboard() {
            copiedToClipboard(CoreStorageBlueprints.Codec.exportToString(parent.getGraph(), title(), descInput.getValue().trim(), author(), parent.panX, parent.panY, parent.zoom));
            close();
        }

        private void commitExportDisk() {
            String title = title();
            CoreStorageBlueprints.Metadata meta = CoreStorageBlueprints.Metadata.fromGraph(parent.getGraph(), title, descInput.getValue().trim(), author());
            File savedFile = CoreStorageBlueprints.Disk.saveBlueprint(title, new CoreStorageBlueprints.Bundle(meta, parent.getGraph(), parent.panX, parent.panY, parent.zoom));
            if (savedFile != null) {
                ClientGuiWidgets.Notice.show(Component.literal("§a✓ ").append(Component.translatable("message.gtcalcboard.disk_save_success", savedFile.getName())));
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
                close();
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.disk_save_fail")));
            }
        }
    }

    /** Shows a blueprint before it is loaded, as a new page or over the open one. */
    public static class Import extends Base {
        private CoreStorageBlueprints.Bundle pkg;
        private CoreStorageBlueprints.Metadata meta;

        public Import(ClientGuiScreen parent) {
            super(parent, 330, 225);
        }

        public void open(CoreStorageBlueprints.Bundle pkg) {
            if (pkg == null) return;
            this.pkg = pkg;
            meta = pkg.metadata != null ? pkg.metadata : CoreStorageBlueprints.Metadata.fromGraph(pkg.graph, "", "", "");
            visible = true;
        }

        private String title() {
            return meta.title != null && !meta.title.isEmpty() ? meta.title : "Imported Factory";
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, "« " + dlg("import_bp_title"));
            k.button("≡ " + dlg("btn_disk_files"), x + w - 90, y + 3, 70, 14, this::openDiskDialog);
            k.text("★ " + title(), x + 14, y + 28, Theme.SELECTED);
            if (meta.author != null && !meta.author.isEmpty()) k.textRight("by " + meta.author, x + w - 14, y + 28, Theme.MUTED);
            if (meta.description != null && !meta.description.isEmpty()) k.text("\"" + meta.description + "\"", x + 14, y + 40, Theme.FAINT);

            int cardY = y + 54;
            k.box(x + 14, cardY, w - 28, 92, Theme.SLOT, Theme.SLOT_LINE);
            k.text(statsLine(meta.nodeCount, meta.getMachineCount(), meta.connectionCount), x + 20, cardY + 6, Theme.TEXT);
            drawPower(k, x + 20, cardY + 18, meta.netEuPerTick, meta.netFePerTick, meta.netSuPerTick);
            k.text(dlg("bp_inputs") + ":", x + 20, cardY + 36, Theme.MUTED);
            drawIcons(k, meta.getPrimaryInputs(), x + 72, cardY + 32);
            k.text(dlg("bp_outputs") + ":", x + 20, cardY + 60, Theme.MUTED);
            drawIcons(k, meta.getPrimaryOutputs(), x + 72, cardY + 56);

            int btnY = y + 154;
            int btnW = (w - 36) / 2;
            k.button("+ " + dlg("btn_import_new_page"), x + 14, btnY, btnW, 22, Kit.Style.PRIMARY, () -> applyImport(true));
            k.button("▪ " + dlg("btn_import_overwrite"), x + 22 + btnW, btnY, btnW, 22, () -> applyImport(false));
            k.button(text("gui.gtcalcboard.cancel"), x + 14, btnY + 26, w - 28, 16, this::close);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (isEnter(keyCode)) {
                applyImport(true);
            }
            return true;
        }

        private void applyImport(boolean asNewPage) {
            if (asNewPage) {
                CoreStorage storage = CoreStorage.getInstance();
                CoreStoragePages.Page newPage = new CoreStoragePages.Page(title());
                newPage.graph.copyFrom(pkg.graph);
                newPage.panX = pkg.panX;
                newPage.panY = pkg.panY;
                newPage.setZoom(pkg.zoom);
                storage.pageManager.addPage(newPage);
                storage.pageManager.switchPage(storage.pageManager.getPages().size() - 1);
            } else {
                parent.getGraph().copyFrom(pkg.graph);
            }
            parent.setPanX(pkg.panX);
            parent.setPanY(pkg.panY);
            parent.setZoom(pkg.zoom);
            if (!asNewPage) {
                ClientGuiScreen.lastPanX = parent.panX;
                ClientGuiScreen.lastPanY = parent.panY;
                ClientGuiScreen.lastZoom = parent.zoom;
            }

            parent.rebuildWidgets();
            parent.markSummaryDirty();
            String nodeCount = String.valueOf(pkg.graph.getNodes().size());
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.import_success", nodeCount)));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.1F));
            close();
        }
    }

    /** Packs every page of a folder as one blueprint. */
    public static class ExportFolder extends Base {
        private final EditBox titleInput = input(312, 64, "gui.gtcalcboard.dialog.bp_title_label");
        private final EditBox descInput = input(312, 120, "gui.gtcalcboard.dialog.bp_desc_label");
        private CoreStorageBlueprints.FolderBundle pkg;
        private double scrollY = 0;
        private double maxScrollY = 0;

        public ExportFolder(ClientGuiScreen parent) {
            super(parent, 340, 250);
            descInput.setHint(Component.translatable("gui.gtcalcboard.dialog.export_bp_desc_hint"));
        }

        public void open(String folderPath) {
            String path = folderPath != null ? folderPath.trim() : "";
            visible = true;
            scrollY = 0;
            pkg = CoreStorageBlueprints.FolderCodec.createFolderPackage(path, path, "", author());
            titleInput.setValue(pkg.rootFolderName);
            titleInput.setFocused(true);
            descInput.setValue("");
            descInput.setFocused(false);
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, "» " + dlg("export_folder_title"));
            place(k, titleInput, x + 14, y + 30);
            place(k, descInput, x + 14, y + 52);
            maxScrollY = Math.max(0, drawPageList(k, pkg.pages, x + 14, y + 74, w - 28, 138, scrollY, true) - 138);
            int btnY = y + h - 28;
            k.button("» " + dlg("btn_copy_clipboard"), x + 14, btnY, 145, 20, this::exportToClipboard);
            k.button("✓ " + dlg("btn_save_to_disk"), x + w - 159, btnY, 145, 20, Kit.Style.PRIMARY, this::exportToFile);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return clickInputs(mouseX, mouseY, button, titleInput, descInput) || super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 15.0));
            return true;
        }

        private void exportToClipboard() {
            syncPackageMeta();
            Minecraft.getInstance().keyboardHandler.setClipboard(CoreStorageBlueprints.FolderCodec.exportToString(pkg));
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_export_success"));
            close();
        }

        private void exportToFile() {
            syncPackageMeta();
            File saved = CoreStorageBlueprints.Disk.saveFolderBlueprint(pkg.rootFolderName, pkg);
            if (saved != null) {
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_save_disk_success", saved.getName()));
            }
            close();
        }

        private void syncPackageMeta() {
            String title = titleInput.getValue().trim();
            if (!title.isEmpty()) pkg.setRootFolderName(title);
            pkg.setDescription(descInput.getValue().trim());
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (isEnter(keyCode)) {
                exportToClipboard();
                return true;
            }
            EditBox box = focused(titleInput, descInput);
            return box == null || box.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            EditBox box = focused(titleInput, descInput);
            return box != null && box.charTyped(codePoint, modifiers);
        }
    }

    /** Shows a folder blueprint before its pages are added. */
    public static class ImportFolder extends Base {
        private CoreStorageBlueprints.FolderBundle pkg;
        private double scrollY = 0;
        private double maxScrollY = 0;

        public ImportFolder(ClientGuiScreen parent) {
            super(parent, 340, 230);
        }

        /** Opens with the folder blueprint on the clipboard, if there is one. */
        public void open() {
            String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
            open(clipboard != null && !clipboard.trim().isEmpty() ? CoreStorageBlueprints.FolderCodec.importPackageFromString(clipboard.trim()) : null);
        }

        public void open(CoreStorageBlueprints.FolderBundle pkg) {
            this.pkg = pkg;
            visible = true;
            scrollY = 0;
            maxScrollY = 0;
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, "« " + dlg("import_folder_title"));
            k.button("≡ " + dlg("btn_disk_files"), x + w - 90, y + 3, 70, 14, this::openDiskDialog);
            if (pkg == null) {
                k.g.drawCenteredString(k.font, text("gui.gtcalcboard.quick_switcher.no_results"), x + w / 2, y + 55, Theme.PROBLEM);
                k.g.drawCenteredString(k.font, "Copy a folder blueprint (GTFOLDER:...) or browse saved files", x + w / 2, y + 75, Theme.MUTED);
                int pasteX = x + (w - 292) / 2;
                k.button("» " + dlg("btn_paste_from_clipboard"), pasteX, y + 120, 140, 22, this::open);
                k.button("≡ " + dlg("btn_disk_files"), pasteX + 152, y + 120, 140, 22, this::openDiskDialog);
                return;
            }
            int totalNodes = pkg.pages.stream().mapToInt(p -> p.graph() != null ? p.graph().getNodes().size() : 0).sum();
            int totalWires = pkg.pages.stream().mapToInt(p -> p.graph() != null ? p.graph().getConnections().size() : 0).sum();
            k.text("≡ " + pkg.rootFolderName, x + 14, y + 28, Theme.SELECTED);
            k.text(dlg("bp_author") + ": " + pkg.author + "  •  ⚡ " + totalNodes + " ~ " + totalWires, x + 14, y + 42, Theme.MUTED);
            maxScrollY = Math.max(0, drawPageList(k, pkg.pages, x + 14, y + 56, w - 28, 125, scrollY, false) - 125);
            k.button("« " + dlg("btn_import_folder"), x + 14, y + h - 28, w - 28, 20, Kit.Style.PRIMARY, this::executeImport);
        }

        private void executeImport() {
            int targetIdx = CoreStorageBlueprints.FolderCodec.importFolderToBoardManager(pkg, "");
            if (targetIdx >= 0) {
                CoreStorage.getInstance().pageManager.switchPage(targetIdx);
                String pageCount = String.valueOf(pkg.pages.size());
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_import_success", pkg.rootFolderName, pageCount));
                parent.rebuildWidgets();
            }
            close();
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (pkg == null) return false;
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 15.0));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (isEnter(keyCode) && pkg != null) {
                executeImport();
            }
            return true;
        }
    }

    /** Makes a new page from a recipe, set up like the base machine of a page. */
    public static class TemplateClone extends Base {
        private static final int ROW_H = 22;

        private final EditBox recipeSearchBox = input(348, 64, "gui.gtcalcboard.template_clone.search_hint");
        private final EditBox folderBox = input(170, 64, "gui.gtcalcboard.template_clone.folder_hint");
        private final EditBox pageNameBox = input(170, 64, "gui.gtcalcboard.template_clone.name_hint");
        private CoreCatalog.Template template;
        private CoreModelRecipe.Searchable selectedRecipe = null;
        private final List<CoreModelRecipe.Searchable> searchResults = new ArrayList<>();
        private double searchScrollY = 0;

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
            template = fromNode != null ? fromNode : new CoreCatalog.Template(null, "Standard", null, null, null, 1, null, false);
            visible = true;
            selectedRecipe = null;
            searchScrollY = 0;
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
            String query = recipeSearchBox.getValue().trim().toLowerCase(Locale.ROOT);
            ClientSearch.Cache.getGlobalRecipes().stream()
                    .filter(r -> query.isEmpty() || r.displayName().toLowerCase(Locale.ROOT).contains(query)
                            || (r.categoryName() != null && r.categoryName().toLowerCase(Locale.ROOT).contains(query))
                            || r.modId().toLowerCase(Locale.ROOT).contains(query))
                    .limit(100)
                    .forEach(searchResults::add);
        }

        private boolean canCreate() {
            return selectedRecipe != null && !pageNameBox.getValue().trim().isEmpty();
        }

        private void select(CoreModelRecipe.Searchable recipe) {
            selectedRecipe = recipe;
            if (pageNameBox.getValue().trim().isEmpty()) pageNameBox.setValue(recipe.displayName() + " Line");
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            frame(k, x, y, "» " + text("gui.gtcalcboard.template_clone.title"));
            k.box(x + 14, y + 24, w - 28, 22, Theme.CARD, Theme.CARD_LINE);
            k.text("⚙ " + template.displayName + " (" + template.getHardwareSummary() + ")", x + 20, y + 31, Theme.TEXT);
            place(k, recipeSearchBox, x + 16, y + 54);
            drawResults(k, x + 16, y + 74, w - 32, 88);

            int labelY = y + h - 76;
            k.text(text("gui.gtcalcboard.template_clone.folder_label"), x + 16, labelY, Theme.MUTED);
            k.text(text("gui.gtcalcboard.template_clone.name_label"), x + w / 2 + 4, labelY, Theme.MUTED);
            place(k, folderBox, x + 16, y + h - 64);
            place(k, pageNameBox, x + w / 2 + 4, y + h - 64);

            int btnY = y + h - 32;
            int createX = x + w - 106;
            k.button(dlg("btn_cancel"), x + w - 204, btnY, 90, 20, this::close);
            String create = text("gui.gtcalcboard.template_clone.create_btn");
            if (canCreate()) {
                k.button(create, createX, btnY, 90, 20, Kit.Style.PRIMARY, this::performCreatePage);
            } else {
                k.box(createX, btnY, 90, 20, Theme.CARD, Theme.CARD_LINE);
                k.g.drawCenteredString(k.font, create, createX + 45, btnY + 6, Theme.FAINT);
            }
        }

        private void drawResults(Kit k, int listX, int listY, int listW, int listH) {
            k.box(listX, listY, listW, listH, Theme.SLOT, Theme.SLOT_LINE);
            int visibleRows = listH / ROW_H;
            searchScrollY = Math.max(0, Math.min(Math.max(0, searchResults.size() - visibleRows), searchScrollY));
            ClientGui.Scissor.enableScissor(k.g, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
            if (searchResults.isEmpty()) {
                k.g.drawCenteredString(k.font, text("gui.gtcalcboard.template_clone.no_recipes"), listX + listW / 2, listY + listH / 2 - 4, Theme.MUTED);
            }
            int start = (int) searchScrollY;
            for (int i = start; i < searchResults.size() && i - start < visibleRows; i++) {
                CoreModelRecipe.Searchable r = searchResults.get(i);
                int rowY = listY + 2 + (i - start) * ROW_H;
                boolean selected = r == selectedRecipe;
                k.row(listX + 2, rowY, listW - 4, ROW_H - 2, selected, () -> select(r));
                if (r.outputIds() != null && r.outputIds().length > 0 && r.outputIds()[0] != null) {
                    k.g.renderItem(new ItemStack(ForgeRegistries.ITEMS.getValue(r.outputIds()[0])), listX + 4, rowY + 2);
                }
                k.text(r.displayName(), listX + 24, rowY + 3, selected ? Theme.SELECTED : Theme.TEXT);
                k.text(r.categoryName() != null ? r.categoryName() : r.modId(), listX + 24, rowY + 12, Theme.FAINT);
            }
            k.g.disableScissor();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return clickInputs(mouseX, mouseY, button, recipeSearchBox, folderBox, pageNameBox) || super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            searchScrollY = Math.max(0, searchScrollY - delta);
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (isEnter(keyCode) && canCreate()) {
                performCreatePage();
            } else {
                EditBox box = focused(recipeSearchBox, folderBox, pageNameBox);
                if (box != null) box.keyPressed(keyCode, scanCode, modifiers);
            }
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            EditBox box = focused(recipeSearchBox, folderBox, pageNameBox);
            return box == null || box.charTyped(codePoint, modifiers);
        }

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
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            ClientGuiWidgets.Notice.show(Component.literal("§a✨ ").append(Component.translatable("gui.gtcalcboard.toast.template_cloned", pageName)));
            close();
        }
    }
}
