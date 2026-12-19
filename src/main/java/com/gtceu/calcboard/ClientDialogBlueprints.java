package com.gtceu.calcboard;

import com.gtceu.calcboard.ApiStorageBlueprints.Disk.SavedBlueprintEntry;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

public final class ClientDialogBlueprints {
    private ClientDialogBlueprints() {}

    /**
     * Modal dialog for browsing, loading, copying, and managing saved blueprint files (*.gtcb) from disk.
     */
    public static class Disk implements ClientDialog.Modal {

        private final ClientGuiScreen screen;
        private boolean visible = false;
        private EditBox searchInput;
        private List<SavedBlueprintEntry> allEntries = new ArrayList<>();
        private List<SavedBlueprintEntry> filteredEntries = new ArrayList<>();
        private int scrollOffset = 0;
        private File pendingDeleteFile = null;

        private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        private static final int DIALOG_W = 360;
        private static final int DIALOG_H = 230;
        private static final int ITEM_H = 36;
        private static final int VISIBLE_ITEMS = 4;

        public Disk(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void open() {
            this.visible = true;
            this.scrollOffset = 0;
            this.pendingDeleteFile = null;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int x = (screenWidth - DIALOG_W) / 2;
            int y = (screenHeight - DIALOG_H) / 2;

            this.searchInput = new EditBox(font, x + 12, y + 26, DIALOG_W - 100, 16, Component.translatable("gui.gtcalcboard.dialog.disk_bp_search"));
            this.searchInput.setHint(Component.translatable("gui.gtcalcboard.dialog.disk_bp_search_hint"));
            this.searchInput.setResponder(s -> updateFilter());

            refreshList();
        }

        public void close() {
            this.visible = false;
            this.searchInput = null;
            this.pendingDeleteFile = null;
        }

        public boolean isVisible() {
            return visible;
        }

        public void refreshList() {
            this.allEntries = ApiStorageBlueprints.Disk.listSavedBlueprints();
            updateFilter();
        }

        private void updateFilter() {
            String query = searchInput != null ? searchInput.getValue().trim().toLowerCase(Locale.ROOT) : "";
            filteredEntries = new ArrayList<>();
            for (SavedBlueprintEntry entry : allEntries) {
                String title = entry.metadata() != null && entry.metadata().getTitle() != null
                        ? entry.metadata().getTitle().toLowerCase(Locale.ROOT) : "";
                String fileName = entry.fileName().toLowerCase(Locale.ROOT);
                if (query.isEmpty() || title.contains(query) || fileName.contains(query)) {
                    filteredEntries.add(entry);
                }
            }
            int maxScroll = Math.max(0, filteredEntries.size() - VISIBLE_ITEMS);
            if (scrollOffset > maxScroll) {
                scrollOffset = maxScroll;
            }
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.mouseX(), context.mouseY(), context.partialTicks());
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!visible) return;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int x = (screenWidth - DIALOG_W) / 2;
            int y = (screenHeight - DIALOG_H) / 2;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 500.0f);

            // Dim background
            graphics.fill(0, 0, screenWidth, screenHeight, 0x88000000);

            // Dialog background frame
            graphics.fill(x, y, x + DIALOG_W, y + DIALOG_H, 0xF0181A24);
            graphics.renderOutline(x, y, DIALOG_W, DIALOG_H, 0xFF4F5B73);

            // Title bar
            graphics.fill(x, y, x + DIALOG_W, y + 22, 0xFF222634);
            String header = "✓ " + Component.translatable("gui.gtcalcboard.dialog.disk_bp_title").getString();
            graphics.drawString(font, header, x + 10, y + 7, 0xFFFFFFFF, false);

            // Open Folder button in title bar
            int folderBtnX = x + DIALOG_W - 86;
            int folderBtnY = y + 3;
            int folderBtnW = 66;
            int folderBtnH = 16;
            boolean folderHover = mouseX >= folderBtnX && mouseX <= folderBtnX + folderBtnW && mouseY >= folderBtnY && mouseY <= folderBtnY + folderBtnH;
            graphics.fill(folderBtnX, folderBtnY, folderBtnX + folderBtnW, folderBtnY + folderBtnH, folderHover ? 0xFF2B4466 : 0xFF1C2C44);
            graphics.renderOutline(folderBtnX, folderBtnY, folderBtnW, folderBtnH, 0xFF355580);
            graphics.drawCenteredString(font, "≡ " + Component.translatable("gui.gtcalcboard.dialog.btn_open_folder").getString(), folderBtnX + folderBtnW / 2, folderBtnY + 4, 0xFF66DDFF);

            // Close button (X)
            int closeBtnX = x + DIALOG_W - 18;
            int closeBtnY = y + 3;
            boolean closeHover = mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16;
            graphics.fill(closeBtnX, closeBtnY, closeBtnX + 14, closeBtnY + 16, closeHover ? 0xFF882222 : 0xFF442222);
            graphics.drawCenteredString(font, "✕", closeBtnX + 7, closeBtnY + 4, 0xFFFFFFFF);

            // Search Input
            if (searchInput != null) {
                searchInput.setX(x + 12);
                searchInput.setY(y + 26);
                searchInput.render(graphics, mouseX, mouseY, partialTicks);
            }

            // Refresh button next to search
            int refreshBtnX = x + DIALOG_W - 84;
            int refreshBtnY = y + 26;
            int refreshBtnW = 72;
            int refreshBtnH = 16;
            boolean refreshHover = mouseX >= refreshBtnX && mouseX <= refreshBtnX + refreshBtnW && mouseY >= refreshBtnY && mouseY <= refreshBtnY + refreshBtnH;
            graphics.fill(refreshBtnX, refreshBtnY, refreshBtnX + refreshBtnW, refreshBtnY + refreshBtnH, refreshHover ? 0xFF3D4558 : 0xFF282D3B);
            graphics.renderOutline(refreshBtnX, refreshBtnY, refreshBtnW, refreshBtnH, 0xFF4F5B73);
            graphics.drawCenteredString(font, "⟲ " + Component.translatable("gui.gtcalcboard.dialog.btn_refresh").getString(), refreshBtnX + refreshBtnW / 2, refreshBtnY + 4, 0xFFE0E6F0);

            // List Area
            int listY = y + 46;
            int listH = DIALOG_H - 74;
            graphics.fill(x + 10, listY, x + DIALOG_W - 10, listY + listH, 0x6610141D);
            graphics.renderOutline(x + 10, listY, DIALOG_W - 20, listH, 0xFF353E50);

            if (filteredEntries.isEmpty()) {
                graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.dialog.disk_bp_empty").getString(), x + DIALOG_W / 2, listY + listH / 2 - 4, 0xFF888888);
            } else {
                int maxScroll = Math.max(0, filteredEntries.size() - VISIBLE_ITEMS);
                if (scrollOffset > maxScroll) scrollOffset = maxScroll;

                for (int i = 0; i < VISIBLE_ITEMS; i++) {
                    int idx = scrollOffset + i;
                    if (idx >= filteredEntries.size()) break;

                    SavedBlueprintEntry entry = filteredEntries.get(idx);
                    int itemY = listY + 3 + i * (ITEM_H + 2);
                    boolean itemHover = mouseX >= x + 12 && mouseX <= x + DIALOG_W - 12 && mouseY >= itemY && mouseY <= itemY + ITEM_H;

                    graphics.fill(x + 12, itemY, x + DIALOG_W - 12, itemY + ITEM_H, itemHover ? 0xFF242A38 : 0xFF1E232E);
                    graphics.renderOutline(x + 12, itemY, DIALOG_W - 24, ITEM_H, 0xFF353C4D);

                    ApiStorageBlueprints.Metadata meta = entry.metadata();
                    String title = meta != null && meta.getTitle() != null && !meta.getTitle().isEmpty()
                            ? meta.getTitle() : entry.fileName();
                    String dateStr = DATE_FORMAT.format(new Date(entry.lastModified()));

                    // Title + Date
                    graphics.drawString(font, "§f" + font.plainSubstrByWidth(title, 170), x + 16, itemY + 4, 0xFFFFFFFF, false);
                    graphics.drawString(font, "§8" + dateStr, x + 16, itemY + 16, 0xFF888888, false);

                    // Stats preview
                    int nodeCount = meta != null ? meta.getNodeCount() : 0;
                    int machineCount = meta != null ? meta.getMachineCount() : 0;
                    String stats = machineCount > 0 && machineCount != nodeCount
                            ? String.format(Locale.ROOT, "⚙ %d (%d)", nodeCount, machineCount)
                            : String.format(Locale.ROOT, "⚙ %d", nodeCount);
                    graphics.drawString(font, "§7" + stats, x + 16, itemY + 25, 0xFFAAAAAA, false);

                    int loadBtnX = x + DIALOG_W - 130;
                    int loadBtnY = itemY + 6;
                    int loadBtnW = 38;
                    int loadBtnH = 22;
                    boolean loadHover = mouseX >= loadBtnX && mouseX <= loadBtnX + loadBtnW && mouseY >= loadBtnY && mouseY <= loadBtnY + loadBtnH;
                    graphics.fill(loadBtnX, loadBtnY, loadBtnX + loadBtnW, loadBtnY + loadBtnH, loadHover ? 0xFF2A6840 : 0xFF1E4D2F);
                    graphics.renderOutline(loadBtnX, loadBtnY, loadBtnW, loadBtnH, 0xFF359050);
                    graphics.drawCenteredString(font, "«", loadBtnX + loadBtnW / 2, loadBtnY + 7, 0xFFFFFFFF);

                    int copyBtnX = loadBtnX + loadBtnW + 4;
                    int copyBtnW = 38;
                    int copyBtnH = 22;
                    boolean copyHover = mouseX >= copyBtnX && mouseX <= copyBtnX + copyBtnW && mouseY >= loadBtnY && mouseY <= loadBtnY + copyBtnH;
                    graphics.fill(copyBtnX, loadBtnY, copyBtnX + copyBtnW, loadBtnY + copyBtnH, copyHover ? 0xFF2B4466 : 0xFF1C2C44);
                    graphics.renderOutline(copyBtnX, loadBtnY, copyBtnW, copyBtnH, 0xFF355580);
                    graphics.drawCenteredString(font, "»", copyBtnX + copyBtnW / 2, loadBtnY + 7, 0xFF66DDFF);

                    int delBtnX = copyBtnX + copyBtnW + 4;
                    int delBtnW = 28;
                    int delBtnH = 22;
                    boolean isPendingDel = pendingDeleteFile != null && pendingDeleteFile.equals(entry.file());
                    boolean delHover = mouseX >= delBtnX && mouseX <= delBtnX + delBtnW && mouseY >= loadBtnY && mouseY <= loadBtnY + delBtnH;
                    graphics.fill(delBtnX, loadBtnY, delBtnX + delBtnW, loadBtnY + delBtnH, isPendingDel ? 0xFF992222 : (delHover ? 0xFF662222 : 0xFF3D1C1C));
                    graphics.renderOutline(delBtnX, loadBtnY, delBtnW, delBtnH, isPendingDel ? 0xFFFF4444 : 0xFF773B3B);
                    graphics.drawCenteredString(font, isPendingDel ? "✔?" : "✖", delBtnX + delBtnW / 2, loadBtnY + 7, isPendingDel ? 0xFFFF8888 : 0xFFFF6B6B);
                }

                // Scroll indicator if needed
                if (filteredEntries.size() > VISIBLE_ITEMS) {
                    int scrollBarH = listH - 6;
                    int thumbH = Math.max(12, scrollBarH * VISIBLE_ITEMS / filteredEntries.size());
                    int thumbY = listY + 3 + (scrollBarH - thumbH) * scrollOffset / maxScroll;
                    graphics.fill(x + DIALOG_W - 14, listY + 3, x + DIALOG_W - 11, listY + listH - 3, 0x44000000);
                    graphics.fill(x + DIALOG_W - 14, thumbY, x + DIALOG_W - 11, thumbY + thumbH, 0xFF667788);
                }
            }

            // Bottom action bar
            int btmY = y + DIALOG_H - 24;
            int saveCurBtnX = x + 12;
            int saveCurBtnW = 150;
            int saveCurBtnH = 18;
            boolean saveCurHover = mouseX >= saveCurBtnX && mouseX <= saveCurBtnX + saveCurBtnW && mouseY >= btmY && mouseY <= btmY + saveCurBtnH;
            graphics.fill(saveCurBtnX, btmY, saveCurBtnX + saveCurBtnW, btmY + saveCurBtnH, saveCurHover ? 0xFF2B4466 : 0xFF1C2C44);
            graphics.renderOutline(saveCurBtnX, btmY, saveCurBtnW, saveCurBtnH, 0xFF355580);
            graphics.drawCenteredString(font, "✓ " + Component.translatable("gui.gtcalcboard.dialog.btn_save_current_to_disk").getString(), saveCurBtnX + saveCurBtnW / 2, btmY + 5, 0xFF66DDFF);

            int closeBottomBtnX = x + DIALOG_W - 74;
            int closeBottomBtnW = 62;
            int closeBottomBtnH = 18;
            boolean closeBottomHover = mouseX >= closeBottomBtnX && mouseX <= closeBottomBtnX + closeBottomBtnW && mouseY >= btmY && mouseY <= btmY + closeBottomBtnH;
            graphics.fill(closeBottomBtnX, btmY, closeBottomBtnX + closeBottomBtnW, btmY + closeBottomBtnH, closeBottomHover ? 0xFF4A556B : 0xFF2A313E);
            graphics.renderOutline(closeBottomBtnX, btmY, closeBottomBtnW, closeBottomBtnH, 0xFF454E62);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.cancel").getString(), closeBottomBtnX + closeBottomBtnW / 2, btmY + 5, 0xFFE0E6F0);

            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;

            Minecraft mc = Minecraft.getInstance();
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int x = (screenWidth - DIALOG_W) / 2;
            int y = (screenHeight - DIALOG_H) / 2;

            // Close button (X)
            int closeBtnX = x + DIALOG_W - 18;
            int closeBtnY = y + 3;
            if (mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16) {
                close();
                return true;
            }

            // Open Folder button
            int folderBtnX = x + DIALOG_W - 86;
            int folderBtnY = y + 3;
            int folderBtnW = 66;
            int folderBtnH = 16;
            if (mouseX >= folderBtnX && mouseX <= folderBtnX + folderBtnW && mouseY >= folderBtnY && mouseY <= folderBtnY + folderBtnH) {
                ApiStorageBlueprints.Disk.openBlueprintsFolder();
                return true;
            }

            // Search EditBox
            if (searchInput != null) {
                boolean clicked = searchInput.mouseClicked(mouseX, mouseY, button);
                searchInput.setFocused(clicked);
                if (clicked) return true;
            }

            // Refresh button
            int refreshBtnX = x + DIALOG_W - 84;
            int refreshBtnY = y + 26;
            int refreshBtnW = 72;
            int refreshBtnH = 16;
            if (mouseX >= refreshBtnX && mouseX <= refreshBtnX + refreshBtnW && mouseY >= refreshBtnY && mouseY <= refreshBtnY + refreshBtnH) {
                refreshList();
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }

            // List Item actions
            int listY = y + 46;
            for (int i = 0; i < VISIBLE_ITEMS; i++) {
                int idx = scrollOffset + i;
                if (idx >= filteredEntries.size()) break;

                SavedBlueprintEntry entry = filteredEntries.get(idx);
                int itemY = listY + 3 + i * (ITEM_H + 2);
                int loadBtnX = x + DIALOG_W - 130;
                int loadBtnY = itemY + 6;
                int loadBtnW = 38;
                int loadBtnH = 22;

                // Load («)
                if (mouseX >= loadBtnX && mouseX <= loadBtnX + loadBtnW && mouseY >= loadBtnY && mouseY <= loadBtnY + loadBtnH) {
                    loadBlueprintEntry(entry);
                    return true;
                }

                // Copy Code (»)
                int copyBtnX = loadBtnX + loadBtnW + 4;
                int copyBtnW = 38;
                if (mouseX >= copyBtnX && mouseX <= copyBtnX + copyBtnW && mouseY >= loadBtnY && mouseY <= loadBtnY + loadBtnH) {
                    copyBlueprintCode(entry);
                    return true;
                }

                // Delete (✖)
                int delBtnX = copyBtnX + copyBtnW + 4;
                int delBtnW = 28;
                if (mouseX >= delBtnX && mouseX <= delBtnX + delBtnW && mouseY >= loadBtnY && mouseY <= loadBtnY + loadBtnH) {
                    if (pendingDeleteFile != null && pendingDeleteFile.equals(entry.file())) {
                        ApiStorageBlueprints.Disk.deleteBlueprint(entry.file());
                        pendingDeleteFile = null;
                        refreshList();
                        ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.blueprint_deleted", entry.fileName())));
                        mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.0F));
                    } else {
                        pendingDeleteFile = entry.file();
                        mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    }
                    return true;
                }
            }

            // Bottom buttons:
            // Save current board to disk
            int btmY = y + DIALOG_H - 24;
            int saveCurBtnX = x + 12;
            int saveCurBtnW = 150;
            int saveCurBtnH = 18;
            if (mouseX >= saveCurBtnX && mouseX <= saveCurBtnX + saveCurBtnW && mouseY >= btmY && mouseY <= btmY + saveCurBtnH) {
                close();
                if (screen.getExportBlueprintDialog() != null) {
                    screen.getExportBlueprintDialog().open();
                }
                return true;
            }

            // Close bottom button
            int closeBottomBtnX = x + DIALOG_W - 74;
            int closeBottomBtnW = 62;
            int closeBottomBtnH = 18;
            if (mouseX >= closeBottomBtnX && mouseX <= closeBottomBtnX + closeBottomBtnW && mouseY >= btmY && mouseY <= btmY + closeBottomBtnH) {
                close();
                return true;
            }

            return true; // Block clicks outside modal
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;
            int maxScroll = Math.max(0, filteredEntries.size() - VISIBLE_ITEMS);
            if (maxScroll > 0) {
                scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.signum(delta)));
                return true;
            }
            return false;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (searchInput != null && searchInput.isFocused()) {
                return searchInput.keyPressed(keyCode, scanCode, modifiers);
            }
            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (searchInput != null && searchInput.isFocused()) {
                return searchInput.charTyped(codePoint, modifiers);
            }
            return true;
        }

        private void loadBlueprintEntry(SavedBlueprintEntry entry) {
            com.gtceu.calcboard.ApiStorageBlueprints.FolderBundle folderPkg = ApiStorageBlueprints.Disk.loadFolderBlueprint(entry.file());
            if (folderPkg != null) {
                close();
                screen.openImportFolderDialog(folderPkg);
                return;
            }

            ApiStorageBlueprints.Bundle pkg = ApiStorageBlueprints.Disk.loadBlueprint(entry.file());
            if (pkg != null) {
                close();
                if (screen.getImportBlueprintDialog() != null) {
                    screen.getImportBlueprintDialog().open(pkg);
                }
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.import_fail")));
            }
        }

        private void copyBlueprintCode(SavedBlueprintEntry entry) {
            com.gtceu.calcboard.ApiStorageBlueprints.FolderBundle folderPkg = ApiStorageBlueprints.Disk.loadFolderBlueprint(entry.file());
            if (folderPkg != null) {
                String code = com.gtceu.calcboard.ApiStorageBlueprints.FolderCodec.exportToString(folderPkg);
                Minecraft.getInstance().keyboardHandler.setClipboard(code);
                ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.copy_success")));
                Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.3F));
                return;
            }

            ApiStorageBlueprints.Bundle pkg = ApiStorageBlueprints.Disk.loadBlueprint(entry.file());
            if (pkg != null) {
                String title = pkg.getMetadata() != null ? pkg.getMetadata().getTitle() : entry.fileName();
                String desc = pkg.getMetadata() != null ? pkg.getMetadata().getDescription() : "";
                String author = pkg.getMetadata() != null ? pkg.getMetadata().getAuthor() : "";
                String code = ApiStorageBlueprints.Codec.exportToString(pkg.getGraph(), title, desc, author, pkg.getPanX(), pkg.getPanY(), pkg.getZoom());
                Minecraft.getInstance().keyboardHandler.setClipboard(code);
                ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.copy_success")));
                Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.3F));
            }
        }

        private int getScreenWidth() {
            return screen != null && screen.width > 0 ? screen.width : Minecraft.getInstance().getWindow().getGuiScaledWidth();
        }

        private int getScreenHeight() {
            return screen != null && screen.height > 0 ? screen.height : Minecraft.getInstance().getWindow().getGuiScaledHeight();
        }
    }

    /**
     * Modal dialog for packaging and exporting flow blueprints with customizable title and metadata.
     */
    public static class Export implements ClientDialog.Modal {

        private final ClientGuiScreen screen;
        private boolean visible = false;
        private EditBox titleInput;
        private EditBox descInput;
        private ApiStorageBlueprints.Metadata previewMeta;

        public Export(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void open() {
            this.visible = true;
            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 340;
            int dialogH = 220;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            ApiStoragePages.Page page = ApiStorage.getInstance().getActivePage();
            String defaultTitle = (page != null && page.getName() != null && !page.getName().isEmpty())
                    ? page.getName() : "Factory Blueprint";

            String author = mc.player != null ? mc.player.getScoreboardName() : "Player";
            ApiModelGraph graph = screen.getGraph();
            this.previewMeta = ApiStorageBlueprints.Metadata.fromGraph(graph, defaultTitle, "", author);

            this.titleInput = new EditBox(font, x + 14, y + 38, dialogW - 28, 16, Component.translatable("gui.gtcalcboard.dialog.bp_title_label"));
            this.titleInput.setMaxLength(64);
            this.titleInput.setValue(defaultTitle);
            this.titleInput.setFocused(true);

            this.descInput = new EditBox(font, x + 14, y + 72, dialogW - 28, 16, Component.translatable("gui.gtcalcboard.dialog.bp_desc_label"));
            this.descInput.setMaxLength(120);
            this.descInput.setHint(Component.translatable("gui.gtcalcboard.dialog.export_bp_desc_hint"));
            this.descInput.setFocused(false);
        }

        public void close() {
            this.visible = false;
            this.titleInput = null;
            this.descInput = null;
            this.previewMeta = null;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.mouseX(), context.mouseY(), context.partialTicks());
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!visible) return;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 340;
            int dialogH = 220;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 500.0f);

            // Dim background
            graphics.fill(0, 0, screenWidth, screenHeight, 0x88000000);

            // Dialog background frame
            graphics.fill(x, y, x + dialogW, y + dialogH, 0xF0181A24);
            graphics.renderOutline(x, y, dialogW, dialogH, 0xFF4F5B73);

            // Title bar
            graphics.fill(x, y, x + dialogW, y + 22, 0xFF222634);
            String header = "» " + Component.translatable("gui.gtcalcboard.dialog.export_bp_title").getString();
            graphics.drawString(font, header, x + 10, y + 7, 0xFFFFFFFF, false);

            // Open Folder button in title bar
            int folderBtnX = x + dialogW - 80;
            int folderBtnY = y + 3;
            int folderBtnW = 60;
            int folderBtnH = 16;
            boolean folderHover = mouseX >= folderBtnX && mouseX <= folderBtnX + folderBtnW && mouseY >= folderBtnY && mouseY <= folderBtnY + folderBtnH;
            graphics.fill(folderBtnX, folderBtnY, folderBtnX + folderBtnW, folderBtnY + folderBtnH, folderHover ? 0xFF2B4466 : 0xFF1C2C44);
            graphics.renderOutline(folderBtnX, folderBtnY, folderBtnW, folderBtnH, 0xFF355580);
            graphics.drawCenteredString(font, "≡ " + Component.translatable("gui.gtcalcboard.dialog.btn_open_folder").getString(), folderBtnX + folderBtnW / 2, folderBtnY + 4, 0xFF66DDFF);

            // Close button (X)
            int closeBtnX = x + dialogW - 18;
            int closeBtnY = y + 3;
            boolean closeHover = mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16;
            graphics.fill(closeBtnX, closeBtnY, closeBtnX + 14, closeBtnY + 16, closeHover ? 0xFF882222 : 0xFF442222);
            graphics.drawCenteredString(font, "✕", closeBtnX + 7, closeBtnY + 4, 0xFFFFFFFF);

            // Inputs
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.dialog.bp_title_label").getString(), x + 14, y + 28, 0xFFAAAAAA, false);
            if (titleInput != null) {
                titleInput.setX(x + 14);
                titleInput.setY(y + 38);
                titleInput.render(graphics, mouseX, mouseY, partialTicks);
            }

            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.dialog.bp_desc_label").getString(), x + 14, y + 61, 0xFFAAAAAA, false);
            if (descInput != null) {
                descInput.setX(x + 14);
                descInput.setY(y + 72);
                descInput.render(graphics, mouseX, mouseY, partialTicks);
            }

            // Summary Preview Panel
            int panelY = y + 96;
            int panelH = 74;
            graphics.fill(x + 14, panelY, x + dialogW - 14, panelY + panelH, 0x6610141D);
            graphics.renderOutline(x + 14, panelY, dialogW - 28, panelH, 0xFF353E50);

            if (previewMeta != null) {
                int nodeCount = previewMeta.getNodeCount();
                int machineCount = previewMeta.getMachineCount();
                int connCount = previewMeta.getConnectionCount();
                String statsStr;
                if (machineCount > 0 && machineCount != nodeCount) {
                    statsStr = String.format(java.util.Locale.ROOT, "⚙ %d %s (%d %s), %d %s",
                            nodeCount, Component.translatable("gui.gtcalcboard.dialog.bp_nodes").getString(),
                            machineCount, Component.translatable("gui.gtcalcboard.dialog.bp_machines").getString(),
                            connCount, Component.translatable("gui.gtcalcboard.dialog.bp_wires").getString());
                } else {
                    statsStr = String.format(java.util.Locale.ROOT, "⚙ %d %s, %d %s",
                            nodeCount, Component.translatable("gui.gtcalcboard.dialog.bp_nodes").getString(),
                            connCount, Component.translatable("gui.gtcalcboard.dialog.bp_wires").getString());
                }
                graphics.drawString(font, "§f" + statsStr, x + 20, panelY + 6, 0xFFFFFFFF, false);

                // Power summary
                double eu = previewMeta.getNetEuPerTick();
                double fe = previewMeta.getNetFePerTick();
                double su = previewMeta.getNetSuPerTick();

                String powerStr;
                int powerColor;
                if (Math.abs(eu) > 0.01) {
                    if (eu > 0.01) {
                        powerStr = String.format(java.util.Locale.ROOT, "⚡ -%,.1f EU/t", eu);
                        powerColor = 0xFFFF8844;
                    } else {
                        powerStr = String.format(java.util.Locale.ROOT, "⚡ +%,.1f EU/t", -eu);
                        powerColor = 0xFF55FF88;
                    }
                } else if (Math.abs(fe) > 0.01) {
                    if (fe > 0.01) {
                        powerStr = String.format(java.util.Locale.ROOT, "⚡ +%,.1f FE/t", fe);
                        powerColor = 0xFF55FF88;
                    } else {
                        powerStr = String.format(java.util.Locale.ROOT, "⚡ -%,.1f FE/t", -fe);
                        powerColor = 0xFFFF8844;
                    }
                } else if (Math.abs(su) > 0.01) {
                    if (su > 0.01) {
                        powerStr = String.format(java.util.Locale.ROOT, "⚙ +%,.1f SU", su);
                        powerColor = 0xFF66DDFF;
                    } else {
                        powerStr = String.format(java.util.Locale.ROOT, "⚙ -%,.1f SU", -su);
                        powerColor = 0xFFFF6B6B;
                    }
                } else {
                    powerStr = "⚡ 0 EU/t";
                    powerColor = 0xFFAAAAAA;
                }
                graphics.drawString(font, powerStr, x + 20, panelY + 18, powerColor, false);

                // Primary Outputs preview
                List<ApiModelRecipe.Stack> outputs = previewMeta.getPrimaryOutputs();
                graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.dialog.bp_outputs").getString() + ":", x + 20, panelY + 32, 0xFFAAAAAA, false);
                if (outputs.isEmpty()) {
                    graphics.drawString(font, "§8(None)", x + 20, panelY + 48, 0xFF888888, false);
                } else {
                    int iconX = x + 20;
                    int iconY = panelY + 46;
                    for (int i = 0; i < Math.min(6, outputs.size()); i++) {
                        ApiModelRecipe.Stack stack = outputs.get(i);
                        graphics.fill(iconX - 1, iconY - 1, iconX + 17, iconY + 17, 0x44222222);
                        graphics.renderOutline(iconX - 1, iconY - 1, 18, 18, 0xFF445566);
                        ClientRender.Ingredients.render(graphics, stack, iconX, iconY);

                        // Tooltip on hover
                        if (mouseX >= iconX && mouseX <= iconX + 16 && mouseY >= iconY && mouseY <= iconY + 16) {
                            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal(stack.getDisplayName() + String.format(" (%,.2f/s)", stack.getAmount())), mouseX, mouseY, screenWidth, screenHeight);
                        }
                        iconX += 20;
                    }
                }
            }

            // Action Buttons:
            // 1. Copy to Clipboard
            int btnY = y + dialogH - 28;
            int copyBtnX = x + 14;
            int copyBtnW = 120;
            int copyBtnH = 20;
            boolean copyHover = mouseX >= copyBtnX && mouseX <= copyBtnX + copyBtnW && mouseY >= btnY && mouseY <= btnY + copyBtnH;
            graphics.fill(copyBtnX, btnY, copyBtnX + copyBtnW, btnY + copyBtnH, copyHover ? 0xFF2A6840 : 0xFF1E4D2F);
            graphics.renderOutline(copyBtnX, btnY, copyBtnW, copyBtnH, 0xFF359050);
            graphics.drawCenteredString(font, "» " + Component.translatable("gui.gtcalcboard.dialog.btn_copy_clipboard").getString(), copyBtnX + copyBtnW / 2, btnY + 6, 0xFFFFFFFF);

            // 2. Save to Disk
            int saveDiskBtnX = copyBtnX + copyBtnW + 6;
            int saveDiskBtnW = 115;
            int saveDiskBtnH = 20;
            boolean saveDiskHover = mouseX >= saveDiskBtnX && mouseX <= saveDiskBtnX + saveDiskBtnW && mouseY >= btnY && mouseY <= btnY + saveDiskBtnH;
            graphics.fill(saveDiskBtnX, btnY, saveDiskBtnX + saveDiskBtnW, btnY + saveDiskBtnH, saveDiskHover ? 0xFF2B4466 : 0xFF1C2C44);
            graphics.renderOutline(saveDiskBtnX, btnY, saveDiskBtnW, saveDiskBtnH, 0xFF355580);
            graphics.drawCenteredString(font, "✓ " + Component.translatable("gui.gtcalcboard.dialog.btn_save_to_disk").getString(), saveDiskBtnX + saveDiskBtnW / 2, btnY + 6, 0xFF66DDFF);

            // 3. Cancel Button
            int cancelBtnX = saveDiskBtnX + saveDiskBtnW + 6;
            int cancelBtnW = dialogW - 28 - copyBtnW - saveDiskBtnW - 12;
            int cancelBtnH = 20;
            boolean cancelHover = mouseX >= cancelBtnX && mouseX <= cancelBtnX + cancelBtnW && mouseY >= btnY && mouseY <= btnY + cancelBtnH;
            graphics.fill(cancelBtnX, btnY, cancelBtnX + cancelBtnW, btnY + cancelBtnH, cancelHover ? 0xFF4A556B : 0xFF2A313E);
            graphics.renderOutline(cancelBtnX, btnY, cancelBtnW, cancelBtnH, 0xFF454E62);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.cancel").getString(), cancelBtnX + cancelBtnW / 2, btnY + 6, 0xFFE0E6F0);

            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;

            Minecraft mc = Minecraft.getInstance();
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 340;
            int dialogH = 220;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            // Close button (X)
            int closeBtnX = x + dialogW - 18;
            int closeBtnY = y + 3;
            if (mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16) {
                close();
                return true;
            }

            // Open Folder button
            int folderBtnX = x + dialogW - 80;
            int folderBtnY = y + 3;
            int folderBtnW = 60;
            int folderBtnH = 16;
            if (mouseX >= folderBtnX && mouseX <= folderBtnX + folderBtnW && mouseY >= folderBtnY && mouseY <= folderBtnY + folderBtnH) {
                com.gtceu.calcboard.ApiStorageBlueprints.Disk.openBlueprintsFolder();
                return true;
            }

            if (titleInput != null) {
                boolean tClicked = titleInput.mouseClicked(mouseX, mouseY, button);
                titleInput.setFocused(tClicked);
                if (tClicked) {
                    if (descInput != null) descInput.setFocused(false);
                    return true;
                }
            }

            if (descInput != null) {
                boolean dClicked = descInput.mouseClicked(mouseX, mouseY, button);
                descInput.setFocused(dClicked);
                if (dClicked) {
                    if (titleInput != null) titleInput.setFocused(false);
                    return true;
                }
            }

            int btnY = y + dialogH - 28;
            int copyBtnX = x + 14;
            int copyBtnW = 120;
            int copyBtnH = 20;
            if (mouseX >= copyBtnX && mouseX <= copyBtnX + copyBtnW && mouseY >= btnY && mouseY <= btnY + copyBtnH) {
                commitExportClipboard();
                return true;
            }

            int saveDiskBtnX = copyBtnX + copyBtnW + 6;
            int saveDiskBtnW = 115;
            int saveDiskBtnH = 20;
            if (mouseX >= saveDiskBtnX && mouseX <= saveDiskBtnX + saveDiskBtnW && mouseY >= btnY && mouseY <= btnY + saveDiskBtnH) {
                commitExportDisk();
                return true;
            }

            int cancelBtnX = saveDiskBtnX + saveDiskBtnW + 6;
            int cancelBtnW = dialogW - 28 - copyBtnW - saveDiskBtnW - 12;
            int cancelBtnH = 20;
            if (mouseX >= cancelBtnX && mouseX <= cancelBtnX + cancelBtnW && mouseY >= btnY && mouseY <= btnY + cancelBtnH) {
                close();
                return true;
            }

            return true; // Block clicks outside
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                commitExportClipboard();
                return true;
            }
            if (titleInput != null && titleInput.isFocused()) {
                titleInput.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            if (descInput != null && descInput.isFocused()) {
                descInput.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }

            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;

            if (titleInput != null && titleInput.isFocused()) {
                return titleInput.charTyped(codePoint, modifiers);
            }
            if (descInput != null && descInput.isFocused()) {
                return descInput.charTyped(codePoint, modifiers);
            }

            return true;
        }

        private void commitExportClipboard() {
            Minecraft mc = Minecraft.getInstance();
            String title = titleInput != null ? titleInput.getValue().trim() : "";
            if (title.isEmpty()) title = "Factory Blueprint";
            String desc = descInput != null ? descInput.getValue().trim() : "";
            String author = mc.player != null ? mc.player.getScoreboardName() : "Player";

            String code = ApiStorageBlueprints.Codec.exportToString(screen.getGraph(), title, desc, author, screen.getPanX(), screen.getPanY(), screen.getZoom());
            mc.keyboardHandler.setClipboard(code);

            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.copy_success")));
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.3F));
            close();
        }

        private void commitExportDisk() {
            Minecraft mc = Minecraft.getInstance();
            String title = titleInput != null ? titleInput.getValue().trim() : "";
            if (title.isEmpty()) title = "Factory Blueprint";
            String desc = descInput != null ? descInput.getValue().trim() : "";
            String author = mc.player != null ? mc.player.getScoreboardName() : "Player";

            ApiStorageBlueprints.Metadata meta = ApiStorageBlueprints.Metadata.fromGraph(screen.getGraph(), title, desc, author);
            ApiStorageBlueprints.Bundle pkg = new ApiStorageBlueprints.Bundle(meta, screen.getGraph(), screen.getPanX(), screen.getPanY(), screen.getZoom());
            File savedFile = com.gtceu.calcboard.ApiStorageBlueprints.Disk.saveBlueprint(title, pkg);

            if (savedFile != null) {
                ClientGuiWidgets.Notice.show(Component.literal("§a✓ ").append(Component.translatable("message.gtcalcboard.disk_save_success", savedFile.getName())));
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
                close();
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.disk_save_fail")));
            }
        }

        private int getScreenWidth() {
            return screen != null && screen.width > 0 ? screen.width : Minecraft.getInstance().getWindow().getGuiScaledWidth();
        }

        private int getScreenHeight() {
            return screen != null && screen.height > 0 ? screen.height : Minecraft.getInstance().getWindow().getGuiScaledHeight();
        }
    }

    /**
     * Modal preview dialog for inspecting blueprint metadata and choosing how to import it (New Page vs Overwrite).
     */
    public static class Import implements ClientDialog.Modal {

        private final ClientGuiScreen screen;
        private boolean visible = false;
        private ApiStorageBlueprints.Bundle currentPackage;

        public Import(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void open(ApiStorageBlueprints.Bundle pkg) {
            if (pkg == null) return;
            this.currentPackage = pkg;
            this.visible = true;
        }

        public void close() {
            this.visible = false;
            this.currentPackage = null;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.mouseX(), context.mouseY(), context.partialTicks());
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!visible || currentPackage == null) return;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 330;
            int dialogH = 225;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 500.0f);

            // Dim background
            graphics.fill(0, 0, screenWidth, screenHeight, 0x88000000);

            // Frame
            graphics.fill(x, y, x + dialogW, y + dialogH, 0xF0181A24);
            graphics.renderOutline(x, y, dialogW, dialogH, 0xFF4F5B73);

            // Title bar
            graphics.fill(x, y, x + dialogW, y + 22, 0xFF222634);
            String header = "« " + Component.translatable("gui.gtcalcboard.dialog.import_bp_title").getString();
            graphics.drawString(font, header, x + 10, y + 7, 0xFFFFFFFF, false);

            // Browse Disk Files button in title bar
            int diskBtnX = x + dialogW - 90;
            int diskBtnY = y + 3;
            int diskBtnW = 70;
            int diskBtnH = 16;
            boolean diskHover = mouseX >= diskBtnX && mouseX <= diskBtnX + diskBtnW && mouseY >= diskBtnY && mouseY <= diskBtnY + diskBtnH;
            graphics.fill(diskBtnX, diskBtnY, diskBtnX + diskBtnW, diskBtnY + diskBtnH, diskHover ? 0xFF2B4466 : 0xFF1C2C44);
            graphics.renderOutline(diskBtnX, diskBtnY, diskBtnW, diskBtnH, 0xFF355580);
            graphics.drawCenteredString(font, "≡ " + Component.translatable("gui.gtcalcboard.dialog.btn_disk_files").getString(), diskBtnX + diskBtnW / 2, diskBtnY + 4, 0xFF66DDFF);

            // Close button (X)
            int closeBtnX = x + dialogW - 18;
            int closeBtnY = y + 3;
            boolean closeHover = mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16;
            graphics.fill(closeBtnX, closeBtnY, closeBtnX + 14, closeBtnY + 16, closeHover ? 0xFF882222 : 0xFF442222);
            graphics.drawCenteredString(font, "✕", closeBtnX + 7, closeBtnY + 4, 0xFFFFFFFF);

            ApiStorageBlueprints.Metadata meta = currentPackage.getMetadata();

            // Blueprint Title & Author
            String bpTitle = meta != null && meta.getTitle() != null && !meta.getTitle().isEmpty()
                    ? meta.getTitle() : "Factory Blueprint";
            graphics.drawString(font, "§e★ §l" + bpTitle, x + 14, y + 28, 0xFFFFFFFF, false);

            String author = meta != null ? meta.getAuthor() : "";
            if (author != null && !author.isEmpty()) {
                String authorStr = "§7by §f" + author;
                graphics.drawString(font, authorStr, x + dialogW - 14 - font.width(authorStr), y + 28, 0xFFAAAAAA, false);
            }

            // Description
            String desc = meta != null ? meta.getDescription() : "";
            if (desc != null && !desc.isEmpty()) {
                graphics.drawString(font, "§8\"" + desc + "\"", x + 14, y + 40, 0xFF99AABB, false);
            }

            // Specifications Card
            int cardY = y + 54;
            int cardH = 92;
            graphics.fill(x + 14, cardY, x + dialogW - 14, cardY + cardH, 0x6610141D);
            graphics.renderOutline(x + 14, cardY, dialogW - 28, cardH, 0xFF353E50);

            int nodeCount = meta != null ? meta.getNodeCount() : currentPackage.getGraph().getNodes().size();
            int machineCount = meta != null ? meta.getMachineCount() : (meta != null ? meta.getNodeCount() : currentPackage.getGraph().getNodes().size());
            int connCount = meta != null ? meta.getConnectionCount() : currentPackage.getGraph().getConnections().size();
            String statsStr;
            if (machineCount > 0 && machineCount != nodeCount) {
                statsStr = String.format(java.util.Locale.ROOT, "⚙ %d %s (%d %s), %d %s",
                        nodeCount, Component.translatable("gui.gtcalcboard.dialog.bp_nodes").getString(),
                        machineCount, Component.translatable("gui.gtcalcboard.dialog.bp_machines").getString(),
                        connCount, Component.translatable("gui.gtcalcboard.dialog.bp_wires").getString());
            } else {
                statsStr = String.format(java.util.Locale.ROOT, "⚙ %d %s, %d %s",
                        nodeCount, Component.translatable("gui.gtcalcboard.dialog.bp_nodes").getString(),
                        connCount, Component.translatable("gui.gtcalcboard.dialog.bp_wires").getString());
            }
            graphics.drawString(font, "§f" + statsStr, x + 20, cardY + 6, 0xFFFFFFFF, false);

            // Power summary
            double eu = meta != null ? meta.getNetEuPerTick() : 0.0;
            double fe = meta != null ? meta.getNetFePerTick() : 0.0;
            double su = meta != null ? meta.getNetSuPerTick() : 0.0;

            String powerStr;
            int powerColor;
            if (Math.abs(eu) > 0.01) {
                if (eu > 0.01) {
                    powerStr = String.format(java.util.Locale.ROOT, "⚡ -%,.1f EU/t", eu);
                    powerColor = 0xFFFF8844;
                } else {
                    powerStr = String.format(java.util.Locale.ROOT, "⚡ +%,.1f EU/t", -eu);
                    powerColor = 0xFF55FF88;
                }
            } else if (Math.abs(fe) > 0.01) {
                if (fe > 0.01) {
                    powerStr = String.format(java.util.Locale.ROOT, "⚡ +%,.1f FE/t", fe);
                    powerColor = 0xFF55FF88;
                } else {
                    powerStr = String.format(java.util.Locale.ROOT, "⚡ -%,.1f FE/t", -fe);
                    powerColor = 0xFFFF8844;
                }
            } else if (Math.abs(su) > 0.01) {
                if (su > 0.01) {
                    powerStr = String.format(java.util.Locale.ROOT, "⚙ +%,.1f SU", su);
                    powerColor = 0xFF66DDFF;
                } else {
                    powerStr = String.format(java.util.Locale.ROOT, "⚙ -%,.1f SU", -su);
                    powerColor = 0xFFFF6B6B;
                }
            } else {
                powerStr = "⚡ 0 EU/t";
                powerColor = 0xFFAAAAAA;
            }
            graphics.drawString(font, powerStr, x + 20, cardY + 18, powerColor, false);

            // Inputs row
            int inY = cardY + 32;
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.dialog.bp_inputs").getString() + ":", x + 20, inY + 4, 0xFFAAAAAA, false);
            List<ApiModelRecipe.Stack> inputs = meta != null ? meta.getPrimaryInputs() : List.of();
            int iconInX = x + 72;
            for (int i = 0; i < Math.min(6, inputs.size()); i++) {
                ApiModelRecipe.Stack stack = inputs.get(i);
                graphics.fill(iconInX - 1, inY - 1, iconInX + 17, inY + 17, 0x44222222);
                graphics.renderOutline(iconInX - 1, inY - 1, 18, 18, 0xFF445566);
                ClientRender.Ingredients.render(graphics, stack, iconInX, inY);
                if (mouseX >= iconInX && mouseX <= iconInX + 16 && mouseY >= inY && mouseY <= inY + 16) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal(stack.getDisplayName() + String.format(" (%,.2f/s)", stack.getAmount())), mouseX, mouseY, screenWidth, screenHeight);
                }
                iconInX += 20;
            }

            // Outputs row
            int outY = cardY + 56;
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.dialog.bp_outputs").getString() + ":", x + 20, outY + 4, 0xFFAAAAAA, false);
            List<ApiModelRecipe.Stack> outputs = meta != null ? meta.getPrimaryOutputs() : List.of();
            int iconOutX = x + 72;
            for (int i = 0; i < Math.min(6, outputs.size()); i++) {
                ApiModelRecipe.Stack stack = outputs.get(i);
                graphics.fill(iconOutX - 1, outY - 1, iconOutX + 17, outY + 17, 0x44222222);
                graphics.renderOutline(iconOutX - 1, outY - 1, 18, 18, 0xFF445566);
                ClientRender.Ingredients.render(graphics, stack, iconOutX, outY);
                if (mouseX >= iconOutX && mouseX <= iconOutX + 16 && mouseY >= outY && mouseY <= outY + 16) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal(stack.getDisplayName() + String.format(" (%,.2f/s)", stack.getAmount())), mouseX, mouseY, screenWidth, screenHeight);
                }
                iconOutX += 20;
            }

            // Action Buttons:
            // Option 1: Open as New Page
            int btn1X = x + 14;
            int btn1Y = y + 154;
            int btnW = (dialogW - 36) / 2;
            int btnH = 22;
            boolean h1 = mouseX >= btn1X && mouseX <= btn1X + btnW && mouseY >= btn1Y && mouseY <= btn1Y + btnH;
            graphics.fill(btn1X, btn1Y, btn1X + btnW, btn1Y + btnH, h1 ? 0xFF2A6840 : 0xFF1E4D2F);
            graphics.renderOutline(btn1X, btn1Y, btnW, btnH, 0xFF359050);
            graphics.drawCenteredString(font, "+ " + Component.translatable("gui.gtcalcboard.dialog.btn_import_new_page").getString(), btn1X + btnW / 2, btn1Y + 7, 0xFFFFFFFF);

            // Option 2: Overwrite Current Page
            int btn2X = btn1X + btnW + 8;
            boolean h2 = mouseX >= btn2X && mouseX <= btn2X + btnW && mouseY >= btn1Y && mouseY <= btn1Y + btnH;
            graphics.fill(btn2X, btn1Y, btn2X + btnW, btn1Y + btnH, h2 ? 0xFF3D4558 : 0xFF282D3B);
            graphics.renderOutline(btn2X, btn1Y, btnW, btnH, 0xFF4F5B73);
            graphics.drawCenteredString(font, "▪ " + Component.translatable("gui.gtcalcboard.dialog.btn_import_overwrite").getString(), btn2X + btnW / 2, btn1Y + 7, 0xFFE0E6F0);

            // Cancel button
            int cancelY = btn1Y + 26;
            int cancelW = dialogW - 28;
            int cancelH = 16;
            boolean hc = mouseX >= btn1X && mouseX <= btn1X + cancelW && mouseY >= cancelY && mouseY <= cancelY + cancelH;
            graphics.fill(btn1X, cancelY, btn1X + cancelW, cancelY + cancelH, hc ? 0xFF352020 : 0xFF201616);
            graphics.renderOutline(btn1X, cancelY, cancelW, cancelH, 0xFF552A2A);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.cancel").getString(), btn1X + cancelW / 2, cancelY + 4, 0xFFAAAAAA);

            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || currentPackage == null) return false;

            Minecraft mc = Minecraft.getInstance();
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 330;
            int dialogH = 225;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            // Close button (X)
            int closeBtnX = x + dialogW - 18;
            int closeBtnY = y + 3;
            if (mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16) {
                close();
                return true;
            }

            // Browse Disk Files button
            int diskBtnX = x + dialogW - 90;
            int diskBtnY = y + 3;
            int diskBtnW = 70;
            int diskBtnH = 16;
            if (mouseX >= diskBtnX && mouseX <= diskBtnX + diskBtnW && mouseY >= diskBtnY && mouseY <= diskBtnY + diskBtnH) {
                close();
                if (screen.getDiskBlueprintsDialog() != null) {
                    screen.getDiskBlueprintsDialog().open();
                }
                return true;
            }

            int btn1X = x + 14;
            int btn1Y = y + 154;
            int btnW = (dialogW - 36) / 2;
            int btnH = 22;

            // Option 1: Open as New Page
            if (mouseX >= btn1X && mouseX <= btn1X + btnW && mouseY >= btn1Y && mouseY <= btn1Y + btnH) {
                applyImport(true);
                return true;
            }

            // Option 2: Overwrite Current Page
            int btn2X = btn1X + btnW + 8;
            if (mouseX >= btn2X && mouseX <= btn2X + btnW && mouseY >= btn1Y && mouseY <= btn1Y + btnH) {
                applyImport(false);
                return true;
            }

            // Cancel
            int cancelY = btn1Y + 26;
            int cancelW = dialogW - 28;
            int cancelH = 16;
            if (mouseX >= btn1X && mouseX <= btn1X + cancelW && mouseY >= cancelY && mouseY <= cancelY + cancelH) {
                close();
                return true;
            }

            return true; // Block outside clicks
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyImport(true);
                return true;
            }
            return true;
        }

        private void applyImport(boolean asNewPage) {
            if (currentPackage == null) {
                close();
                return;
            }

            Minecraft mc = Minecraft.getInstance();
            ApiStorage bm = ApiStorage.getInstance();
            ApiStorageBlueprints.Metadata meta = currentPackage.getMetadata();
            String title = meta != null && meta.getTitle() != null && !meta.getTitle().isEmpty()
                    ? meta.getTitle() : "Imported Factory";

            if (asNewPage) {
                ApiStoragePages.Page newPage = new ApiStoragePages.Page(title);
                newPage.getGraph().copyFrom(currentPackage.getGraph());
                newPage.setPanX(currentPackage.getPanX());
                newPage.setPanY(currentPackage.getPanY());
                newPage.setZoom(currentPackage.getZoom());

                bm.addPage(newPage);
                bm.setActivePageIndex(bm.getPages().size() - 1);
                screen.setPanX(currentPackage.getPanX());
                screen.setPanY(currentPackage.getPanY());
                screen.setZoom(currentPackage.getZoom());
            } else {
                screen.getGraph().copyFrom(currentPackage.getGraph());
                screen.setPanX(currentPackage.getPanX());
                screen.setPanY(currentPackage.getPanY());
                screen.setZoom(currentPackage.getZoom());
                ClientGuiScreen.lastPanX = screen.getPanX();
                ClientGuiScreen.lastPanY = screen.getPanY();
                ClientGuiScreen.lastZoom = screen.getZoom();
            }

            screen.rebuildWidgets();
            screen.markSummaryDirty();

            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.import_success", String.valueOf(currentPackage.getGraph().getNodes().size()))));
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.1F));
            close();
        }

        private int getScreenWidth() {
            return screen != null && screen.width > 0 ? screen.width : Minecraft.getInstance().getWindow().getGuiScaledWidth();
        }

        private int getScreenHeight() {
            return screen != null && screen.height > 0 ? screen.height : Minecraft.getInstance().getWindow().getGuiScaledHeight();
        }
    }

    public static class ExportFolder implements ClientDialog.Modal {
        private final ClientGuiScreen screen;
        private boolean visible = false;
        private String folderPath = "";
        private EditBox titleInput;
        private EditBox descInput;
        private ApiStorageBlueprints.FolderBundle currentPackage;
        private double scrollY = 0;
        private double maxScrollY = 0;

        public ExportFolder(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void open(String folderPath) {
            this.folderPath = folderPath != null ? folderPath.trim() : "";
            this.visible = true;
            this.scrollY = 0;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 340;
            int dialogH = 250;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            String author = mc.player != null ? mc.player.getScoreboardName() : "Player";
            this.currentPackage = ApiStorageBlueprints.FolderCodec.createFolderPackage(this.folderPath, this.folderPath, "", author);

            this.titleInput = new EditBox(font, x + 14, y + 30, dialogW - 28, 16, Component.translatable("gui.gtcalcboard.dialog.bp_title_label"));
            this.titleInput.setMaxLength(64);
            this.titleInput.setValue(this.currentPackage.getRootFolderName());
            this.titleInput.setFocused(true);

            this.descInput = new EditBox(font, x + 14, y + 52, dialogW - 28, 16, Component.translatable("gui.gtcalcboard.dialog.bp_desc_label"));
            this.descInput.setMaxLength(120);
            this.descInput.setHint(Component.translatable("gui.gtcalcboard.dialog.export_bp_desc_hint"));
            this.descInput.setFocused(false);
        }

        public void close() {
            this.visible = false;
            this.titleInput = null;
            this.descInput = null;
            this.currentPackage = null;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.mouseX(), context.mouseY(), context.partialTicks());
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!visible || currentPackage == null) return;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 340;
            int dialogH = 250;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 500.0f);

            graphics.fill(0, 0, screenWidth, screenHeight, 0x88000000);
            graphics.fill(x, y, x + dialogW, y + dialogH, 0xF0181A24);
            graphics.renderOutline(x, y, dialogW, dialogH, 0xFF4F5B73);

            // Header
            graphics.fill(x, y, x + dialogW, y + 22, 0xFF222634);
            String header = "» " + Component.translatable("gui.gtcalcboard.dialog.export_folder_title").getString();
            graphics.drawString(font, header, x + 10, y + 7, 0xFFFFFFFF, false);

            int closeBtnX = x + dialogW - 18;
            int closeBtnY = y + 3;
            boolean closeHover = mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16;
            graphics.fill(closeBtnX, closeBtnY, closeBtnX + 14, closeBtnY + 16, closeHover ? 0xFF882222 : 0xFF442222);
            graphics.drawCenteredString(font, "✕", closeBtnX + 7, closeBtnY + 4, 0xFFFFFFFF);

            // Inputs
            if (titleInput != null) titleInput.render(graphics, mouseX, mouseY, partialTicks);
            if (descInput != null) descInput.render(graphics, mouseX, mouseY, partialTicks);

            // Included Pages and Subfolders List View
            int listX = x + 14;
            int listY = y + 74;
            int listW = dialogW - 28;
            int listH = 138;

            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF10131B);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF2B3347);
            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);

            int curY = listY + 3 - (int) scrollY;
            List<ApiStorageBlueprints.FolderBundle.FolderPageEntry> pages = currentPackage.getPages();
            for (ApiStorageBlueprints.FolderBundle.FolderPageEntry entry : pages) {
                boolean itemHover = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= curY && mouseY <= curY + 18;
                if (itemHover) {
                    graphics.fill(listX + 2, curY, listX + listW - 2, curY + 18, 0xFF1C2433);
                }

                ItemStack icon = entry.icon();
                if (icon != null && !icon.isEmpty()) {
                    graphics.renderItem(icon, listX + 4, curY + 1);
                } else {
                    graphics.drawString(font, "§7▪", listX + 4, curY + 4, 0xFFFFFFFF, false);
                }

                String pathSuffix = entry.relativeFolderPath().isEmpty() ? "" : " §8(≡ " + entry.relativeFolderPath() + ")";
                graphics.drawString(font, "§f" + entry.name() + pathSuffix, listX + 24, curY + 5, 0xFFFFFFFF, false);

                int n = entry.graph() != null ? entry.graph().getNodes().size() : 0;
                int w = entry.graph() != null ? entry.graph().getConnections().size() : 0;
                String statStr = "§e⚡" + n + " §b〰" + w;
                int statW = font.width(statStr);
                graphics.drawString(font, statStr, listX + listW - statW - 6, curY + 5, 0xFFFFFFFF, false);

                curY += 20;
            }

            int totalH = (curY + (int) scrollY) - listY;
            this.maxScrollY = Math.max(0, totalH - listH);
            ClientGui.Scissor.disableScissor(graphics);

            // Buttons
            int btnY = y + dialogH - 28;
            int btnW = 145;
            int btnH = 20;

            int clipBtnX = x + 14;
            boolean clipHover = mouseX >= clipBtnX && mouseX <= clipBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            graphics.fill(clipBtnX, btnY, clipBtnX + btnW, btnY + btnH, clipHover ? 0xFF2B5270 : 0xFF1A3347);
            graphics.renderOutline(clipBtnX, btnY, btnW, btnH, clipHover ? 0xFF4A90E2 : 0xFF2A5A8C);
            graphics.drawCenteredString(font, "» " + Component.translatable("gui.gtcalcboard.dialog.btn_copy_clipboard").getString(), clipBtnX + btnW / 2, btnY + 6, 0xFFFFFFFF);

            int saveBtnX = x + dialogW - 14 - btnW;
            boolean saveHover = mouseX >= saveBtnX && mouseX <= saveBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            graphics.fill(saveBtnX, btnY, saveBtnX + btnW, btnY + btnH, saveHover ? 0xFF2D6A4F : 0xFF1B4332);
            graphics.renderOutline(saveBtnX, btnY, btnW, btnH, saveHover ? 0xFF52B788 : 0xFF2D6A4F);
            graphics.drawCenteredString(font, "✓ " + Component.translatable("gui.gtcalcboard.dialog.btn_save_to_disk").getString(), saveBtnX + btnW / 2, btnY + 6, 0xFFFFFFFF);

            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || currentPackage == null) return false;

            Minecraft mc = Minecraft.getInstance();
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 340;
            int dialogH = 250;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            if (mouseX < x || mouseX > x + dialogW || mouseY < y || mouseY > y + dialogH) {
                close();
                return true;
            }

            int closeBtnX = x + dialogW - 18;
            int closeBtnY = y + 3;
            if (mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16) {
                close();
                playClickSound();
                return true;
            }

            if (titleInput != null && titleInput.mouseClicked(mouseX, mouseY, button)) return true;
            if (descInput != null && descInput.mouseClicked(mouseX, mouseY, button)) return true;

            int btnY = y + dialogH - 28;
            int btnW = 145;
            int btnH = 20;
            int clipBtnX = x + 14;
            int saveBtnX = x + dialogW - 14 - btnW;

            if (button == 0 && mouseX >= clipBtnX && mouseX <= clipBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                exportToClipboard();
                return true;
            }

            if (button == 0 && mouseX >= saveBtnX && mouseX <= saveBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                exportToFile();
                return true;
            }

            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible || currentPackage == null) return false;
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 15.0));
            return true;
        }

        private void exportToClipboard() {
            syncPackageMeta();
            String code = ApiStorageBlueprints.FolderCodec.exportToString(currentPackage);
            Minecraft.getInstance().keyboardHandler.setClipboard(code);
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_export_success"));
            playClickSound();
            close();
        }

        private void exportToFile() {
            syncPackageMeta();
            File saved = ApiStorageBlueprints.Disk.saveFolderBlueprint(currentPackage.getRootFolderName(), currentPackage);
            if (saved != null) {
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_save_disk_success", saved.getName()));
            }
            playClickSound();
            close();
        }

        private void syncPackageMeta() {
            if (titleInput != null && !titleInput.getValue().trim().isEmpty()) {
                currentPackage.setRootFolderName(titleInput.getValue().trim());
            }
            if (descInput != null) {
                currentPackage.setDescription(descInput.getValue().trim());
            }
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                exportToClipboard();
                return true;
            }
            if (titleInput != null && titleInput.isFocused()) {
                return titleInput.keyPressed(keyCode, scanCode, modifiers);
            }
            if (descInput != null && descInput.isFocused()) {
                return descInput.keyPressed(keyCode, scanCode, modifiers);
            }
            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (titleInput != null && titleInput.isFocused()) {
                return titleInput.charTyped(codePoint, modifiers);
            }
            if (descInput != null && descInput.isFocused()) {
                return descInput.charTyped(codePoint, modifiers);
            }
            return false;
        }

        private void playClickSound() {
            Minecraft.getInstance().getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
            );
        }

        private int getScreenWidth() {
            return screen != null && screen.width > 0 ? screen.width : Minecraft.getInstance().getWindow().getGuiScaledWidth();
        }

        private int getScreenHeight() {
            return screen != null && screen.height > 0 ? screen.height : Minecraft.getInstance().getWindow().getGuiScaledHeight();
        }
    }

    public static class ImportFolder implements ClientDialog.Modal {
        private final ClientGuiScreen screen;
        private boolean visible = false;
        private ApiStorageBlueprints.FolderBundle currentPackage;
        private double scrollY = 0;
        private double maxScrollY = 0;

        public ImportFolder(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void open() {
            Minecraft mc = Minecraft.getInstance();
            String clipboard = mc.keyboardHandler.getClipboard();
            ApiStorageBlueprints.FolderBundle pkg = null;
            if (clipboard != null && !clipboard.trim().isEmpty()) {
                pkg = ApiStorageBlueprints.FolderCodec.importPackageFromString(clipboard.trim());
            }
            open(pkg);
        }

        public void open(ApiStorageBlueprints.FolderBundle pkg) {
            this.currentPackage = pkg;
            this.visible = true;
            this.scrollY = 0;
            this.maxScrollY = 0;
        }

        public void close() {
            this.visible = false;
            this.currentPackage = null;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.mouseX(), context.mouseY(), context.partialTicks());
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!visible) return;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 340;
            int dialogH = 230;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 500.0f);

            graphics.fill(0, 0, screenWidth, screenHeight, 0x88000000);
            graphics.fill(x, y, x + dialogW, y + dialogH, 0xF0181A24);
            graphics.renderOutline(x, y, dialogW, dialogH, 0xFF4F5B73);

            // Header
            graphics.fill(x, y, x + dialogW, y + 22, 0xFF222634);
            String header = "« " + Component.translatable("gui.gtcalcboard.dialog.import_folder_title").getString();
            graphics.drawString(font, header, x + 10, y + 7, 0xFFFFFFFF, false);

            // Browse Disk Files button in title bar
            int diskBtnX = x + dialogW - 90;
            int diskBtnY = y + 3;
            int diskBtnW = 70;
            int diskBtnH = 16;
            boolean diskHover = mouseX >= diskBtnX && mouseX <= diskBtnX + diskBtnW && mouseY >= diskBtnY && mouseY <= diskBtnY + diskBtnH;
            graphics.fill(diskBtnX, diskBtnY, diskBtnX + diskBtnW, diskBtnY + diskBtnH, diskHover ? 0xFF2B4466 : 0xFF1C2C44);
            graphics.renderOutline(diskBtnX, diskBtnY, diskBtnW, diskBtnH, 0xFF355580);
            graphics.drawCenteredString(font, "≡ " + Component.translatable("gui.gtcalcboard.dialog.btn_disk_files").getString(), diskBtnX + diskBtnW / 2, diskBtnY + 4, 0xFF66DDFF);

            // Close button
            int closeBtnX = x + dialogW - 18;
            int closeBtnY = y + 3;
            boolean closeHover = mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16;
            graphics.fill(closeBtnX, closeBtnY, closeBtnX + 14, closeBtnY + 16, closeHover ? 0xFF882222 : 0xFF442222);
            graphics.drawCenteredString(font, "✕", closeBtnX + 7, closeBtnY + 4, 0xFFFFFFFF);

            if (currentPackage == null) {
                renderEmptyClipboardState(graphics, font, x, y, dialogW, dialogH, mouseX, mouseY);
            } else {
                renderPackagePreviewState(graphics, font, x, y, dialogW, dialogH, mouseX, mouseY);
            }

            graphics.pose().popPose();
        }

        private void renderEmptyClipboardState(GuiGraphics graphics, Font font, int x, int y, int dialogW, int dialogH, int mouseX, int mouseY) {
            graphics.drawCenteredString(font, "§c" + Component.translatable("gui.gtcalcboard.quick_switcher.no_results").getString(), x + dialogW / 2, y + 55, 0xFFFFFFFF);
            graphics.drawCenteredString(font, "§7Copy a folder blueprint (GTFOLDER:...) or browse saved files", x + dialogW / 2, y + 75, 0xFFFFFFFF);

            int btnW = 140;
            int btnH = 22;
            int btnY = y + 120;

            int pasteBtnX = x + (dialogW - (btnW * 2 + 12)) / 2;
            boolean pasteHover = mouseX >= pasteBtnX && mouseX <= pasteBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            graphics.fill(pasteBtnX, btnY, pasteBtnX + btnW, btnY + btnH, pasteHover ? 0xFF2B5270 : 0xFF1A3347);
            graphics.renderOutline(pasteBtnX, btnY, btnW, btnH, pasteHover ? 0xFF4A90E2 : 0xFF2A5A8C);
            graphics.drawCenteredString(font, "» " + Component.translatable("gui.gtcalcboard.dialog.btn_paste_from_clipboard").getString(), pasteBtnX + btnW / 2, btnY + 7, 0xFFFFFFFF);

            int diskBrowseBtnX = pasteBtnX + btnW + 12;
            boolean diskBrowseHover = mouseX >= diskBrowseBtnX && mouseX <= diskBrowseBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            graphics.fill(diskBrowseBtnX, btnY, diskBrowseBtnX + btnW, btnY + btnH, diskBrowseHover ? 0xFF2B4466 : 0xFF1C2C44);
            graphics.renderOutline(diskBrowseBtnX, btnY, btnW, btnH, diskBrowseHover ? 0xFF66DDFF : 0xFF355580);
            graphics.drawCenteredString(font, "≡ " + Component.translatable("gui.gtcalcboard.dialog.btn_disk_files").getString(), diskBrowseBtnX + btnW / 2, btnY + 7, 0xFF66DDFF);
        }

        private void renderPackagePreviewState(GuiGraphics graphics, Font font, int x, int y, int dialogW, int dialogH, int mouseX, int mouseY) {
            String rootFolder = currentPackage.getRootFolderName();
            int pageCount = currentPackage.getPages().size();
            int totalNodes = currentPackage.getPages().stream().mapToInt(p -> p.graph() != null ? p.graph().getNodes().size() : 0).sum();
            int totalWires = currentPackage.getPages().stream().mapToInt(p -> p.graph() != null ? p.graph().getConnections().size() : 0).sum();

            graphics.drawString(font, "§e≡ §l" + rootFolder, x + 14, y + 28, 0xFFFFFFFF, false);
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.dialog.bp_author").getString() + ": §f" + currentPackage.getAuthor() + "  §8•  §e⚡ " + totalNodes + " §b~ " + totalWires, x + 14, y + 42, 0xFFFFFFFF, false);

            int listX = x + 14;
            int listY = y + 56;
            int listW = dialogW - 28;
            int listH = 125;

            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF10131B);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF2B3347);
            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);

            int curY = listY + 3 - (int) scrollY;
            List<ApiStorageBlueprints.FolderBundle.FolderPageEntry> pages = currentPackage.getPages();
            for (ApiStorageBlueprints.FolderBundle.FolderPageEntry entry : pages) {
                boolean itemHover = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= curY && mouseY <= curY + 18;
                if (itemHover) {
                    graphics.fill(listX + 2, curY, listX + listW - 2, curY + 18, 0xFF1C2433);
                }

                ItemStack icon = entry.icon();
                if (icon != null && !icon.isEmpty()) {
                    graphics.renderItem(icon, listX + 4, curY + 1);
                } else {
                    graphics.drawString(font, "§7▪", listX + 4, curY + 4, 0xFFFFFFFF, false);
                }

                String pathSuffix = entry.relativeFolderPath().isEmpty() ? "" : " §8(" + entry.relativeFolderPath() + ")";
                graphics.drawString(font, "§f" + entry.name() + pathSuffix, listX + 24, curY + 5, 0xFFFFFFFF, false);
                curY += 20;
            }

            int totalH = (curY + (int) scrollY) - listY;
            this.maxScrollY = Math.max(0, totalH - listH);
            ClientGui.Scissor.disableScissor(graphics);

            // Import Button
            int btnY = y + dialogH - 28;
            int btnW = dialogW - 28;
            int btnH = 20;
            boolean impHover = mouseX >= listX && mouseX <= listX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            graphics.fill(listX, btnY, listX + btnW, btnY + btnH, impHover ? 0xFF2D6A4F : 0xFF1B4332);
            graphics.renderOutline(listX, btnY, btnW, btnH, impHover ? 0xFF52B788 : 0xFF2D6A4F);
            graphics.drawCenteredString(font, "« " + Component.translatable("gui.gtcalcboard.dialog.btn_import_folder").getString(), listX + btnW / 2, btnY + 6, 0xFFFFFFFF);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;

            Minecraft mc = Minecraft.getInstance();
            int screenWidth = getScreenWidth();
            int screenHeight = getScreenHeight();
            int dialogW = 340;
            int dialogH = 230;
            int x = (screenWidth - dialogW) / 2;
            int y = (screenHeight - dialogH) / 2;

            if (mouseX < x || mouseX > x + dialogW || mouseY < y || mouseY > y + dialogH) {
                close();
                return true;
            }

            int closeBtnX = x + dialogW - 18;
            int closeBtnY = y + 3;
            if (mouseX >= closeBtnX && mouseX <= closeBtnX + 14 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16) {
                close();
                playClickSound();
                return true;
            }

            int diskBtnX = x + dialogW - 90;
            int diskBtnY = y + 3;
            int diskBtnW = 70;
            int diskBtnH = 16;
            if (button == 0 && mouseX >= diskBtnX && mouseX <= diskBtnX + diskBtnW && mouseY >= diskBtnY && mouseY <= diskBtnY + diskBtnH) {
                close();
                if (screen.getDiskBlueprintsDialog() != null) {
                    screen.getDiskBlueprintsDialog().open();
                }
                playClickSound();
                return true;
            }

            if (currentPackage == null) {
                int btnW = 140;
                int btnH = 22;
                int btnY = y + 120;
                int pasteBtnX = x + (dialogW - (btnW * 2 + 12)) / 2;
                int diskBrowseBtnX = pasteBtnX + btnW + 12;

                if (button == 0 && mouseX >= pasteBtnX && mouseX <= pasteBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                    open();
                    playClickSound();
                    return true;
                }

                if (button == 0 && mouseX >= diskBrowseBtnX && mouseX <= diskBrowseBtnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                    close();
                    if (screen.getDiskBlueprintsDialog() != null) {
                        screen.getDiskBlueprintsDialog().open();
                    }
                    playClickSound();
                    return true;
                }
            } else {
                int listX = x + 14;
                int btnY = y + dialogH - 28;
                int btnW = dialogW - 28;
                int btnH = 20;
                if (button == 0 && mouseX >= listX && mouseX <= listX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                    executeImport();
                    return true;
                }
            }

            return true;
        }

        private void executeImport() {
            if (currentPackage == null) return;
            int targetIdx = ApiStorageBlueprints.FolderCodec.importFolderToBoardManager(currentPackage, "");
            if (targetIdx >= 0) {
                ApiStorage.getInstance().switchPage(targetIdx);
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_import_success", currentPackage.getRootFolderName(), String.valueOf(currentPackage.getPages().size())));
                screen.rebuildWidgets();
            }
            playClickSound();
            close();
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible || currentPackage == null) return false;
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 15.0));
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                if (currentPackage != null) {
                    executeImport();
                    return true;
                }
            }
            return true;
        }

        private void playClickSound() {
            Minecraft.getInstance().getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
            );
        }

        private int getScreenWidth() {
            return screen != null && screen.width > 0 ? screen.width : Minecraft.getInstance().getWindow().getGuiScaledWidth();
        }

        private int getScreenHeight() {
            return screen != null && screen.height > 0 ? screen.height : Minecraft.getInstance().getWindow().getGuiScaledHeight();
        }
    }

    public static class TemplateClone implements ClientDialog.Modal {
        private final ClientGuiScreen screen;
        private boolean visible = false;

        private ApiCatalog.Template template;
        private ApiStoragePages.Page basePage;

        private EditBox recipeSearchBox;
        private EditBox pageNameBox;
        private EditBox folderBox;

        private ApiModelRecipe.Searchable selectedRecipe = null;
        private final List<ApiModelRecipe.Searchable> searchResults = new ArrayList<>();
        private double searchScrollY = 0;

        private static final int DIALOG_WIDTH = 380;
        private static final int DIALOG_HEIGHT = 270;
        private static final int RECIPE_ROW_HEIGHT = 22;

        public TemplateClone(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public boolean isVisible() {
            return visible;
        }

        public void open(ApiStoragePages.Page basePage) {
            this.basePage = basePage != null ? basePage : ApiStorage.getInstance().getActivePage();
            ApiModelNode baseNode = null;
            if (this.basePage != null && this.basePage.getGraph() != null) {
                baseNode = this.basePage.getGraph().findBaseNode();
                if (baseNode == null && !this.basePage.getGraph().getNodes().isEmpty()) {
                    baseNode = this.basePage.getGraph().getNodes().get(0);
                }
            }
            open(this.basePage, baseNode != null ? ApiCatalog.Template.fromNode(baseNode) : new ApiCatalog.Template(null, "Standard", null, null, null, 1, null, false));
        }

        public void open(ApiStoragePages.Page basePage, ApiCatalog.Template template) {
            this.basePage = basePage != null ? basePage : ApiStorage.getInstance().getActivePage();
            this.template = template != null ? template : new ApiCatalog.Template(null, "Standard", null, null, null, 1, null, false);
            this.visible = true;
            this.selectedRecipe = null;
            this.searchScrollY = 0;

            Font font = Minecraft.getInstance().font;
            int x = (screen.width - DIALOG_WIDTH) / 2;
            int y = (screen.height - DIALOG_HEIGHT) / 2;

            this.recipeSearchBox = new EditBox(font, x + 16, y + 54, DIALOG_WIDTH - 32, 16, Component.translatable("gui.gtcalcboard.template_clone.search_hint"));
            this.recipeSearchBox.setMaxLength(64);
            this.recipeSearchBox.setFocused(true);
            this.recipeSearchBox.setValue("");

            String initialFolder = this.basePage != null ? this.basePage.getFolderPath() : "";
            this.folderBox = new EditBox(font, x + 16, y + DIALOG_HEIGHT - 64, DIALOG_WIDTH / 2 - 20, 16, Component.translatable("gui.gtcalcboard.template_clone.folder_hint"));
            this.folderBox.setMaxLength(64);
            this.folderBox.setValue(initialFolder);

            this.pageNameBox = new EditBox(font, x + DIALOG_WIDTH / 2 + 4, y + DIALOG_HEIGHT - 64, DIALOG_WIDTH / 2 - 20, 16, Component.translatable("gui.gtcalcboard.template_clone.name_hint"));
            this.pageNameBox.setMaxLength(64);
            this.pageNameBox.setValue("");

            updateRecipeSearch();
        }

        public void close() {
            this.visible = false;
            this.recipeSearchBox = null;
            this.pageNameBox = null;
            this.folderBox = null;
            this.selectedRecipe = null;
        }

        private void updateRecipeSearch() {
            searchResults.clear();
            String query = recipeSearchBox != null ? recipeSearchBox.getValue().trim().toLowerCase() : "";
            List<ApiModelRecipe.Searchable> global = ClientSearch.Cache.getGlobalRecipes();

            int count = 0;
            for (ApiModelRecipe.Searchable r : global) {
                if (query.isEmpty() || r.displayName().toLowerCase().contains(query) || (r.categoryName() != null && r.categoryName().toLowerCase().contains(query)) || r.modId().toLowerCase().contains(query)) {
                    searchResults.add(r);
                    count++;
                    if (count >= 100) break;
                }
            }
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.mouseX(), context.mouseY(), context.partialTicks());
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (!visible) return;

            Font font = Minecraft.getInstance().font;
            int screenWidth = screen.width;
            int screenHeight = screen.height;
            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            graphics.fill(0, 0, screenWidth, screenHeight, 0x99000000);
            graphics.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xF0181C26);
            graphics.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF3D4B66);
            graphics.renderOutline(x + 1, y + 1, DIALOG_WIDTH - 2, DIALOG_HEIGHT - 2, 0xFF0F131C);

            graphics.drawString(font, "§6» " + Component.translatable("gui.gtcalcboard.template_clone.title").getString(), x + 16, y + 10, 0xFFFFFFFF, false);

            renderHardwareSummary(graphics, font, x, y);
            renderSearchInputs(graphics, mouseX, mouseY, partialTick, x, y);
            renderSearchResultsList(graphics, font, x, y, mouseX, mouseY);
            renderTargetFolderAndName(graphics, font, mouseX, mouseY, partialTick, x, y);
            renderActionButtons(graphics, font, x, y, mouseX, mouseY);
        }

        private void renderHardwareSummary(GuiGraphics graphics, Font font, int x, int y) {
            String hwName = template != null ? template.getDisplayName() : "Machine";
            String hwSummary = template != null ? template.getHardwareSummary() : "Standard";
            graphics.fill(x + 14, y + 24, x + DIALOG_WIDTH - 14, y + 46, 0xFF222B3D);
            graphics.renderOutline(x + 14, y + 24, DIALOG_WIDTH - 28, 22, 0xFF354460);
            graphics.drawString(font, "§b⚙ " + hwName + " §7(" + hwSummary + ")", x + 20, y + 31, 0xFFE0E0E0, false);
        }

        private void renderSearchInputs(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, int x, int y) {
            if (recipeSearchBox == null) return;
            recipeSearchBox.setX(x + 16);
            recipeSearchBox.setY(y + 54);
            recipeSearchBox.render(graphics, mouseX, mouseY, partialTick);
        }

        private void renderSearchResultsList(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            int listX = x + 16;
            int listY = y + 74;
            int listW = DIALOG_WIDTH - 32;
            int listH = 88;

            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF10141D);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF2A3447);

            int visibleRows = listH / RECIPE_ROW_HEIGHT;
            int maxScroll = Math.max(0, searchResults.size() - visibleRows);
            searchScrollY = Math.max(0, Math.min(maxScroll, searchScrollY));

            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);

            if (searchResults.isEmpty()) {
                graphics.drawCenteredString(font, "§7" + Component.translatable("gui.gtcalcboard.template_clone.no_recipes").getString(), listX + listW / 2, listY + listH / 2 - 4, 0xFF888888);
                ClientGui.Scissor.disableScissor(graphics);
                return;
            }

            int startIdx = (int) searchScrollY;
            for (int i = startIdx; i < searchResults.size() && (i - startIdx) < visibleRows + 1; i++) {
                renderRecipeRow(graphics, font, searchResults.get(i), listX, listY, listW, i - startIdx, mouseX, mouseY);
            }

            ClientGui.Scissor.disableScissor(graphics);
        }

        private void renderRecipeRow(GuiGraphics graphics, Font font, ApiModelRecipe.Searchable r, int listX, int listY, int listW, int rowOffset, int mouseX, int mouseY) {
            int rowY = listY + 2 + rowOffset * RECIPE_ROW_HEIGHT;
            boolean isSelected = (r == selectedRecipe);
            boolean isHovered = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= rowY && mouseY < rowY + RECIPE_ROW_HEIGHT - 2;

            int bg = isSelected ? 0xFF2C4A3A : (isHovered ? 0xFF1E2838 : 0x00000000);
            int border = isSelected ? 0xFF55FF88 : 0x00000000;

            if (bg != 0) {
                graphics.fill(listX + 2, rowY, listX + listW - 2, rowY + RECIPE_ROW_HEIGHT - 2, bg);
            }
            if (border != 0) {
                graphics.renderOutline(listX + 2, rowY, listW - 4, RECIPE_ROW_HEIGHT - 2, border);
            }

            if (r.outputIds() != null && r.outputIds().length > 0 && r.outputIds()[0] != null) {
                Item item = ForgeRegistries.ITEMS.getValue(r.outputIds()[0]);
                if (item != null && item != Items.AIR) {
                    graphics.renderItem(new ItemStack(item), listX + 4, rowY + 2);
                }
            }

            String rName = r.displayName();
            graphics.drawString(font, (isSelected ? "§a" : "§f") + rName, listX + 24, rowY + 3, 0xFFFFFFFF, false);
            String catDesc = r.categoryName() != null ? r.categoryName() : r.modId();
            graphics.drawString(font, "§8" + catDesc, listX + 24, rowY + 12, 0xFF888888, false);
        }

        private void renderTargetFolderAndName(GuiGraphics graphics, Font font, int mouseX, int mouseY, float partialTick, int x, int y) {
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.template_clone.folder_label").getString(), x + 16, y + DIALOG_HEIGHT - 76, 0xFFAAAAAA, false);
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.template_clone.name_label").getString(), x + DIALOG_WIDTH / 2 + 4, y + DIALOG_HEIGHT - 76, 0xFFAAAAAA, false);

            if (folderBox != null) {
                folderBox.setX(x + 16);
                folderBox.setY(y + DIALOG_HEIGHT - 64);
                folderBox.render(graphics, mouseX, mouseY, partialTick);
            }
            if (pageNameBox != null) {
                pageNameBox.setX(x + DIALOG_WIDTH / 2 + 4);
                pageNameBox.setY(y + DIALOG_HEIGHT - 64);
                pageNameBox.render(graphics, mouseX, mouseY, partialTick);
            }
        }

        private void renderActionButtons(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            int btnW = 90;
            int btnH = 20;
            int cancelX = x + DIALOG_WIDTH - btnW * 2 - 24;
            int createX = x + DIALOG_WIDTH - btnW - 16;
            int btnY = y + DIALOG_HEIGHT - 32;

            boolean cancelHover = mouseX >= cancelX && mouseX <= cancelX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            graphics.fill(cancelX, btnY, cancelX + btnW, btnY + btnH, cancelHover ? 0xFF3D2A2A : 0xFF261D1D);
            graphics.renderOutline(cancelX, btnY, btnW, btnH, cancelHover ? 0xFFFF6666 : 0xFF553333);
            graphics.drawCenteredString(font, Component.translatable("gui.gtcalcboard.dialog.btn_cancel").getString(), cancelX + btnW / 2, btnY + 6, cancelHover ? 0xFFFF8888 : 0xFFCC8888);

            boolean canCreate = selectedRecipe != null && pageNameBox != null && !pageNameBox.getValue().trim().isEmpty();
            boolean createHover = canCreate && mouseX >= createX && mouseX <= createX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            graphics.fill(createX, btnY, createX + btnW, btnY + btnH, canCreate ? (createHover ? 0xFF2A5A38 : 0xFF1C3D26) : 0xFF1D222B);
            graphics.renderOutline(createX, btnY, btnW, btnH, canCreate ? (createHover ? 0xFF55FF88 : 0xFF358850) : 0xFF353C4D);
            graphics.drawCenteredString(font, "§a" + Component.translatable("gui.gtcalcboard.template_clone.create_btn").getString(), createX + btnW / 2, btnY + 6, canCreate ? 0xFFFFFFFF : 0xFF666666);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;

            int screenWidth = screen.width;
            int screenHeight = screen.height;
            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            if (mouseX < x || mouseX > x + DIALOG_WIDTH || mouseY < y || mouseY > y + DIALOG_HEIGHT) {
                close();
                return true;
            }

            if (handleRecipeListClick(x, y, mouseX, mouseY)) {
                return true;
            }
            if (handleActionButtonClicks(x, y, mouseX, mouseY)) {
                return true;
            }

            if (recipeSearchBox != null) recipeSearchBox.mouseClicked(mouseX, mouseY, button);
            if (folderBox != null) folderBox.mouseClicked(mouseX, mouseY, button);
            if (pageNameBox != null) pageNameBox.mouseClicked(mouseX, mouseY, button);

            return true;
        }

        private boolean handleRecipeListClick(int x, int y, double mouseX, double mouseY) {
            int listX = x + 16;
            int listY = y + 74;
            int listW = DIALOG_WIDTH - 32;
            int listH = 88;

            if (mouseX < listX || mouseX > listX + listW || mouseY < listY || mouseY > listY + listH) {
                return false;
            }

            int relY = (int) (mouseY - listY - 2);
            int clickedIdx = (int) searchScrollY + (relY / RECIPE_ROW_HEIGHT);
            if (clickedIdx >= 0 && clickedIdx < searchResults.size()) {
                selectedRecipe = searchResults.get(clickedIdx);
                if (pageNameBox != null && pageNameBox.getValue().trim().isEmpty()) {
                    pageNameBox.setValue(selectedRecipe.displayName() + " Line");
                }
                Minecraft.getInstance().getSoundManager().play(
                        net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1F)
                );
                return true;
            }
            return false;
        }

        private boolean handleActionButtonClicks(int x, int y, double mouseX, double mouseY) {
            int btnW = 90;
            int btnH = 20;
            int cancelX = x + DIALOG_WIDTH - btnW * 2 - 24;
            int createX = x + DIALOG_WIDTH - btnW - 16;
            int btnY = y + DIALOG_HEIGHT - 32;

            if (mouseX >= cancelX && mouseX <= cancelX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                close();
                return true;
            }

            if (mouseX >= createX && mouseX <= createX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                performCreatePage();
                return true;
            }
            return false;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;
            searchScrollY = Math.max(0, searchScrollY - delta);
            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                if (selectedRecipe != null && pageNameBox != null && !pageNameBox.getValue().trim().isEmpty()) {
                    performCreatePage();
                    return true;
                }
            }

            if (recipeSearchBox != null && recipeSearchBox.isFocused()) {
                recipeSearchBox.keyPressed(keyCode, scanCode, modifiers);
                updateRecipeSearch();
                return true;
            }
            if (folderBox != null && folderBox.isFocused()) {
                folderBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            if (pageNameBox != null && pageNameBox.isFocused()) {
                pageNameBox.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }

            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;

            if (recipeSearchBox != null && recipeSearchBox.isFocused()) {
                if (recipeSearchBox.charTyped(codePoint, modifiers)) {
                    updateRecipeSearch();
                    return true;
                }
            }
            if (folderBox != null && folderBox.isFocused()) {
                return folderBox.charTyped(codePoint, modifiers);
            }
            if (pageNameBox != null && pageNameBox.isFocused()) {
                return pageNameBox.charTyped(codePoint, modifiers);
            }
            return true;
        }

        private void performCreatePage() {
            if (selectedRecipe == null || pageNameBox == null) return;
            String pageName = pageNameBox.getValue().trim();
            if (pageName.isEmpty()) {
                pageName = selectedRecipe.displayName() + " Line";
            }
            String folderPath = folderBox != null ? folderBox.getValue().trim() : "";

            ApiStorage bm = ApiStorage.getInstance();
            ApiStoragePages.Page cur = bm.getActivePage();
            if (cur != null) {
                cur.setPanX(screen.getPanX());
                cur.setPanY(screen.getPanY());
                cur.setZoom(screen.getZoom());
            }

            ApiStoragePages.Page newPage = bm.addPage(pageName, folderPath);
            ApiModelNode templateNode = Integration.getActiveAdapter().convertToNode(selectedRecipe.recipe());
            if (newPage != null && template != null && templateNode != null) {
                ApiModelNode appliedNode = template.applyToRecipe(templateNode, 40.0, 40.0);
                if (appliedNode != null) {
                    newPage.getGraph().addNode(appliedNode);
                }
                screen.setPanX(newPage.getPanX());
                screen.setPanY(newPage.getPanY());
                screen.setZoom(newPage.getZoom());
                ClientGuiScreen.lastPanX = newPage.getPanX();
                ClientGuiScreen.lastPanY = newPage.getPanY();
                ClientGuiScreen.lastZoom = newPage.getZoom();
            }

            screen.rebuildWidgets();
            Minecraft.getInstance().getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F)
            );
            ClientGuiWidgets.Notice.show(Component.literal("§a✨ ").append(Component.translatable("gui.gtcalcboard.toast.template_cloned", pageName)));
            close();
        }
    }
}
