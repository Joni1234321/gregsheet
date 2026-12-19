package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreStorageBlueprints.Disk.SavedBlueprintEntry;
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
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

public final class ClientDialogBlueprints {
    private ClientDialogBlueprints() {}

    /** Button colours: background, hovered background, border, hovered border, text. */
    private record Style(int bg, int hoverBg, int border, int hoverBorder, int text) {}

    private static final Style BLUE = new Style(0xFF1C2C44, 0xFF2B4466, 0xFF355580, 0xFF355580, 0xFF66DDFF);
    private static final Style BLUE_BRIGHT = new Style(0xFF1C2C44, 0xFF2B4466, 0xFF355580, 0xFF66DDFF, 0xFF66DDFF);
    private static final Style GREEN = new Style(0xFF1E4D2F, 0xFF2A6840, 0xFF359050, 0xFF359050, 0xFFFFFFFF);
    private static final Style GREY = new Style(0xFF2A313E, 0xFF4A556B, 0xFF454E62, 0xFF454E62, 0xFFE0E6F0);
    private static final Style SLATE = new Style(0xFF282D3B, 0xFF3D4558, 0xFF4F5B73, 0xFF4F5B73, 0xFFE0E6F0);
    private static final Style SKY = new Style(0xFF1A3347, 0xFF2B5270, 0xFF2A5A8C, 0xFF4A90E2, 0xFFFFFFFF);
    private static final Style EMERALD = new Style(0xFF1B4332, 0xFF2D6A4F, 0xFF2D6A4F, 0xFF52B788, 0xFFFFFFFF);
    private static final Style MUTED_RED = new Style(0xFF201616, 0xFF352020, 0xFF552A2A, 0xFF552A2A, 0xFFAAAAAA);

    private static void button(GuiGraphics g, Font font, String label, int bx, int by, int bw, int bh, int mouseX, int mouseY, Style s) {
        boolean hover = ClientDialog.inside(mouseX, mouseY, bx, by, bw, bh);
        g.fill(bx, by, bx + bw, by + bh, hover ? s.hoverBg : s.bg);
        g.renderOutline(bx, by, bw, bh, hover ? s.hoverBorder : s.border);
        g.drawCenteredString(font, label, bx + bw / 2, by + (bh - 8) / 2, s.text);
    }

    private static String dlg(String key, Object... args) {
        return Component.translatable("gui.gtcalcboard.dialog." + key, args).getString();
    }

    private static String author() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.getScoreboardName() : "Player";
    }

    private static String trimmed(EditBox box) {
        return box != null ? box.getValue().trim() : "";
    }

    private static void drawInput(EditBox box, int bx, int by, GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        if (box == null) return;
        box.setX(bx);
        box.setY(by);
        box.render(g, mouseX, mouseY, partialTicks);
    }

    /** The first of the boxes that has focus, or null. */
    private static EditBox focused(EditBox... boxes) {
        for (EditBox box : boxes) {
            if (box != null && box.isFocused()) return box;
        }
        return null;
    }

    /** Clicks a text box and moves focus to it (away from {@code other}) when it was hit. */
    private static boolean clickInput(EditBox box, EditBox other, double mouseX, double mouseY, int button) {
        if (box == null) return false;
        boolean clicked = box.mouseClicked(mouseX, mouseY, button);
        box.setFocused(clicked);
        if (clicked && other != null) other.setFocused(false);
        return clicked;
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
    private static void drawPower(GuiGraphics g, Font font, int px, int py, double eu, double fe, double su) {
        String text;
        int color;
        if (Math.abs(eu) > 0.01) {
            text = String.format(Locale.ROOT, eu > 0.01 ? "⚡ -%,.1f EU/t" : "⚡ +%,.1f EU/t", Math.abs(eu));
            color = eu > 0.01 ? 0xFFFF8844 : 0xFF55FF88;
        } else if (Math.abs(fe) > 0.01) {
            text = String.format(Locale.ROOT, fe > 0.01 ? "⚡ +%,.1f FE/t" : "⚡ -%,.1f FE/t", Math.abs(fe));
            color = fe > 0.01 ? 0xFF55FF88 : 0xFFFF8844;
        } else if (Math.abs(su) > 0.01) {
            text = String.format(Locale.ROOT, su > 0.01 ? "⚙ +%,.1f SU" : "⚙ -%,.1f SU", Math.abs(su));
            color = su > 0.01 ? 0xFF66DDFF : 0xFFFF6B6B;
        } else {
            text = "⚡ 0 EU/t";
            color = 0xFFAAAAAA;
        }
        g.drawString(font, text, px, py, color, false);
    }

    /** Draws the pages of a folder blueprint in a scrolling box and returns the height of the content. */
    private static int drawPageList(GuiGraphics g, Font font, List<CoreStorageBlueprints.FolderBundle.FolderPageEntry> pages,
                                    int listX, int listY, int listW, int listH, double scrollY, boolean exportView, int mouseX, int mouseY) {
        g.fill(listX, listY, listX + listW, listY + listH, 0xFF10131B);
        g.renderOutline(listX, listY, listW, listH, 0xFF2B3347);
        ClientGui.Scissor.enableScissor(g, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
        int curY = listY + 3 - (int) scrollY;
        for (CoreStorageBlueprints.FolderBundle.FolderPageEntry entry : pages) {
            if (ClientDialog.inside(mouseX, mouseY, listX + 2, curY, listW - 4, 18)) {
                g.fill(listX + 2, curY, listX + listW - 2, curY + 18, 0xFF1C2433);
            }
            ItemStack icon = entry.icon();
            if (icon != null && !icon.isEmpty()) {
                g.renderItem(icon, listX + 4, curY + 1);
            } else {
                g.drawString(font, "§7▪", listX + 4, curY + 4, 0xFFFFFFFF, false);
            }
            String path = entry.relativeFolderPath();
            String pathSuffix = path.isEmpty() ? "" : (exportView ? " §8(≡ " : " §8(") + path + ")";
            g.drawString(font, "§f" + entry.name() + pathSuffix, listX + 24, curY + 5, 0xFFFFFFFF, false);
            if (exportView) {
                int n = entry.graph() != null ? entry.graph().getNodes().size() : 0;
                int w = entry.graph() != null ? entry.graph().getConnections().size() : 0;
                String statStr = "§e⚡" + n + " §b〰" + w;
                g.drawString(font, statStr, listX + listW - font.width(statStr) - 6, curY + 5, 0xFFFFFFFF, false);
            }
            curY += 20;
        }
        ClientGui.Scissor.disableScissor(g);
        return 3 + pages.size() * 20;
    }

    /** Shared state of the blueprint dialogs: visibility and where the dialog sits on screen. */
    abstract static class Base implements ClientDialog.Modal {
        final ClientGuiScreen screen;
        final int dialogW;
        final int dialogH;
        boolean visible = false;
        // Top-left corner, updated by layout() before drawing or hit-testing.
        int x;
        int y;

        Base(ClientGuiScreen screen, int dialogW, int dialogH) {
            this.screen = screen;
            this.dialogW = dialogW;
            this.dialogH = dialogH;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        int screenW() {
            return screen.width > 0 ? screen.width : Minecraft.getInstance().getWindow().getGuiScaledWidth();
        }

        int screenH() {
            return screen.height > 0 ? screen.height : Minecraft.getInstance().getWindow().getGuiScaledHeight();
        }

        void layout() {
            x = (screenW() - dialogW) / 2;
            y = (screenH() - dialogH) / 2;
        }

        boolean outside(double mouseX, double mouseY) {
            return mouseX < x || mouseX > x + dialogW || mouseY < y || mouseY > y + dialogH;
        }

        boolean onCloseButton(double mouseX, double mouseY) {
            return ClientDialog.inside(mouseX, mouseY, x + dialogW - 18, y + 3, 14, 16);
        }

        /** Dims the screen and draws the frame, title bar and close button. Leaves the pose pushed. */
        void drawFrame(GuiGraphics g, Font font, String title, int mouseX, int mouseY) {
            layout();
            g.pose().pushPose();
            g.pose().translate(0, 0, 500.0f);
            g.fill(0, 0, screenW(), screenH(), 0x88000000);
            g.fill(x, y, x + dialogW, y + dialogH, 0xF0181A24);
            g.renderOutline(x, y, dialogW, dialogH, 0xFF4F5B73);
            g.fill(x, y, x + dialogW, y + 22, 0xFF222634);
            g.drawString(font, title, x + 10, y + 7, 0xFFFFFFFF, false);
            int closeX = x + dialogW - 18;
            int closeY = y + 3;
            g.fill(closeX, closeY, closeX + 14, closeY + 16, ClientDialog.inside(mouseX, mouseY, closeX, closeY, 14, 16) ? 0xFF882222 : 0xFF442222);
            g.drawCenteredString(font, "✕", closeX + 7, closeY + 4, 0xFFFFFFFF);
        }

        /** Up to six ingredient icons in a row, with a tooltip on hover. */
        void drawIcons(GuiGraphics g, Font font, List<CoreModelRecipe.Stack> stacks, int ix, int iy, int mouseX, int mouseY) {
            for (int i = 0; i < Math.min(6, stacks.size()); i++, ix += 20) {
                CoreModelRecipe.Stack stack = stacks.get(i);
                g.fill(ix - 1, iy - 1, ix + 17, iy + 17, 0x44222222);
                g.renderOutline(ix - 1, iy - 1, 18, 18, 0xFF445566);
                ClientRender.Ingredients.render(g, stack, ix, iy);
                if (ClientDialog.inside(mouseX, mouseY, ix, iy, 16, 16)) {
                    Component tip = Component.literal(stack.getDisplayName() + String.format(" (%,.2f/s)", stack.getAmount()));
                    ClientRenderTooltips.Board.renderTooltip(g, font, tip, mouseX, mouseY, screenW(), screenH());
                }
            }
        }

        void openDiskDialog() {
            close();
            if (screen.getDiskBlueprintsDialog() != null) {
                screen.getDiskBlueprintsDialog().open();
            }
        }
    }

    /**
     * Modal dialog for browsing, loading, copying, and managing saved blueprint files (*.gtcb) from disk.
     */
    public static class Disk extends Base {

        private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        private static final int ITEM_H = 36;
        private static final int VISIBLE_ITEMS = 4;

        private EditBox searchInput;
        private List<SavedBlueprintEntry> allEntries = new ArrayList<>();
        private List<SavedBlueprintEntry> filteredEntries = new ArrayList<>();
        private int scrollOffset = 0;
        // A delete needs a second click on the same entry.
        private File pendingDeleteFile = null;

        public Disk(ClientGuiScreen screen) {
            super(screen, 360, 230);
        }

        public void open() {
            visible = true;
            scrollOffset = 0;
            pendingDeleteFile = null;
            layout();
            searchInput = new EditBox(Minecraft.getInstance().font, x + 12, y + 26, dialogW - 100, 16, Component.translatable("gui.gtcalcboard.dialog.disk_bp_search"));
            searchInput.setHint(Component.translatable("gui.gtcalcboard.dialog.disk_bp_search_hint"));
            searchInput.setResponder(s -> updateFilter());
            refreshList();
        }

        public void close() {
            visible = false;
            searchInput = null;
            pendingDeleteFile = null;
        }

        private void refreshList() {
            allEntries = CoreStorageBlueprints.Disk.listSavedBlueprints();
            updateFilter();
        }

        private void updateFilter() {
            String query = searchInput != null ? searchInput.getValue().trim().toLowerCase(Locale.ROOT) : "";
            filteredEntries = allEntries.stream().filter(entry -> {
                String title = entry.metadata() != null && entry.metadata().getTitle() != null ? entry.metadata().getTitle().toLowerCase(Locale.ROOT) : "";
                return query.isEmpty() || title.contains(query) || entry.fileName().toLowerCase(Locale.ROOT).contains(query);
            }).toList();
            scrollOffset = Math.min(scrollOffset, Math.max(0, filteredEntries.size() - VISIBLE_ITEMS));
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            drawFrame(graphics, font, "✓ " + dlg("disk_bp_title"), mouseX, mouseY);
            button(graphics, font, "≡ " + dlg("btn_open_folder"), x + dialogW - 86, y + 3, 66, 16, mouseX, mouseY, BLUE);
            drawInput(searchInput, x + 12, y + 26, graphics, mouseX, mouseY, context.partialTicks());
            button(graphics, font, "⟲ " + dlg("btn_refresh"), x + dialogW - 84, y + 26, 72, 16, mouseX, mouseY, SLATE);

            int listY = y + 46;
            int listH = dialogH - 74;
            graphics.fill(x + 10, listY, x + dialogW - 10, listY + listH, 0x6610141D);
            graphics.renderOutline(x + 10, listY, dialogW - 20, listH, 0xFF353E50);

            if (filteredEntries.isEmpty()) {
                graphics.drawCenteredString(font, dlg("disk_bp_empty"), x + dialogW / 2, listY + listH / 2 - 4, 0xFF888888);
            } else {
                int maxScroll = Math.max(0, filteredEntries.size() - VISIBLE_ITEMS);
                scrollOffset = Math.min(scrollOffset, maxScroll);
                for (int i = 0; i < VISIBLE_ITEMS && scrollOffset + i < filteredEntries.size(); i++) {
                    renderEntry(graphics, font, filteredEntries.get(scrollOffset + i), listY + 3 + i * (ITEM_H + 2), mouseX, mouseY);
                }
                if (filteredEntries.size() > VISIBLE_ITEMS) {
                    int scrollBarH = listH - 6;
                    int thumbH = Math.max(12, scrollBarH * VISIBLE_ITEMS / filteredEntries.size());
                    int thumbY = listY + 3 + (scrollBarH - thumbH) * scrollOffset / maxScroll;
                    graphics.fill(x + dialogW - 14, listY + 3, x + dialogW - 11, listY + listH - 3, 0x44000000);
                    graphics.fill(x + dialogW - 14, thumbY, x + dialogW - 11, thumbY + thumbH, 0xFF667788);
                }
            }

            int btmY = y + dialogH - 24;
            button(graphics, font, "✓ " + dlg("btn_save_current_to_disk"), x + 12, btmY, 150, 18, mouseX, mouseY, BLUE);
            button(graphics, font, Component.translatable("gui.gtcalcboard.cancel").getString(), x + dialogW - 74, btmY, 62, 18, mouseX, mouseY, GREY);
            graphics.pose().popPose();
        }

        private void renderEntry(GuiGraphics graphics, Font font, SavedBlueprintEntry entry, int itemY, int mouseX, int mouseY) {
            boolean itemHover = ClientDialog.inside(mouseX, mouseY, x + 12, itemY, dialogW - 24, ITEM_H);
            graphics.fill(x + 12, itemY, x + dialogW - 12, itemY + ITEM_H, itemHover ? 0xFF242A38 : 0xFF1E232E);
            graphics.renderOutline(x + 12, itemY, dialogW - 24, ITEM_H, 0xFF353C4D);

            CoreStorageBlueprints.Metadata meta = entry.metadata();
            String title = meta != null && meta.getTitle() != null && !meta.getTitle().isEmpty() ? meta.getTitle() : entry.fileName();
            graphics.drawString(font, "§f" + font.plainSubstrByWidth(title, 170), x + 16, itemY + 4, 0xFFFFFFFF, false);
            graphics.drawString(font, "§8" + DATE_FORMAT.format(new Date(entry.lastModified())), x + 16, itemY + 16, 0xFF888888, false);

            int nodeCount = meta != null ? meta.getNodeCount() : 0;
            int machineCount = meta != null ? meta.getMachineCount() : 0;
            String stats = machineCount > 0 && machineCount != nodeCount
                    ? String.format(Locale.ROOT, "⚙ %d (%d)", nodeCount, machineCount)
                    : String.format(Locale.ROOT, "⚙ %d", nodeCount);
            graphics.drawString(font, "§7" + stats, x + 16, itemY + 25, 0xFFAAAAAA, false);

            int btnX = x + dialogW - 130;
            int btnY = itemY + 6;
            button(graphics, font, "«", btnX, btnY, 38, 22, mouseX, mouseY, GREEN);
            button(graphics, font, "»", btnX + 42, btnY, 38, 22, mouseX, mouseY, BLUE);

            int delX = btnX + 84;
            boolean isPendingDel = pendingDeleteFile != null && pendingDeleteFile.equals(entry.file());
            boolean delHover = ClientDialog.inside(mouseX, mouseY, delX, btnY, 28, 22);
            graphics.fill(delX, btnY, delX + 28, btnY + 22, isPendingDel ? 0xFF992222 : (delHover ? 0xFF662222 : 0xFF3D1C1C));
            graphics.renderOutline(delX, btnY, 28, 22, isPendingDel ? 0xFFFF4444 : 0xFF773B3B);
            graphics.drawCenteredString(font, isPendingDel ? "✔?" : "✖", delX + 14, btnY + 7, isPendingDel ? 0xFFFF8888 : 0xFFFF6B6B);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            layout();
            if (onCloseButton(mouseX, mouseY)) {
                close();
                return true;
            }
            if (ClientDialog.inside(mouseX, mouseY, x + dialogW - 86, y + 3, 66, 16)) {
                CoreStorageBlueprints.Disk.openBlueprintsFolder();
                return true;
            }
            if (clickInput(searchInput, null, mouseX, mouseY, button)) return true;
            if (ClientDialog.inside(mouseX, mouseY, x + dialogW - 84, y + 26, 72, 16)) {
                refreshList();
                ClientDialog.clickSound(1.0F);
                return true;
            }

            for (int i = 0; i < VISIBLE_ITEMS && scrollOffset + i < filteredEntries.size(); i++) {
                SavedBlueprintEntry entry = filteredEntries.get(scrollOffset + i);
                int btnX = x + dialogW - 130;
                int btnY = y + 46 + 3 + i * (ITEM_H + 2) + 6;
                if (ClientDialog.inside(mouseX, mouseY, btnX, btnY, 38, 22)) {
                    loadBlueprintEntry(entry);
                    return true;
                }
                if (ClientDialog.inside(mouseX, mouseY, btnX + 42, btnY, 38, 22)) {
                    copyBlueprintCode(entry);
                    return true;
                }
                if (ClientDialog.inside(mouseX, mouseY, btnX + 84, btnY, 28, 22)) {
                    if (pendingDeleteFile != null && pendingDeleteFile.equals(entry.file())) {
                        CoreStorageBlueprints.Disk.deleteBlueprint(entry.file());
                        pendingDeleteFile = null;
                        refreshList();
                        ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.blueprint_deleted", entry.fileName())));
                        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.0F));
                    } else {
                        pendingDeleteFile = entry.file();
                        ClientDialog.clickSound(1.0F);
                    }
                    return true;
                }
            }

            int btmY = y + dialogH - 24;
            if (ClientDialog.inside(mouseX, mouseY, x + 12, btmY, 150, 18)) {
                close();
                if (screen.getExportBlueprintDialog() != null) {
                    screen.getExportBlueprintDialog().open();
                }
                return true;
            }
            if (ClientDialog.inside(mouseX, mouseY, x + dialogW - 74, btmY, 62, 18)) {
                close();
            }
            return true;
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
            EditBox box = focused(searchInput);
            return box == null || box.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            EditBox box = focused(searchInput);
            return box == null || box.charTyped(codePoint, modifiers);
        }

        private void loadBlueprintEntry(SavedBlueprintEntry entry) {
            CoreStorageBlueprints.FolderBundle folderPkg = CoreStorageBlueprints.Disk.loadFolderBlueprint(entry.file());
            if (folderPkg != null) {
                close();
                screen.openImportFolderDialog(folderPkg);
                return;
            }
            CoreStorageBlueprints.Bundle pkg = CoreStorageBlueprints.Disk.loadBlueprint(entry.file());
            if (pkg == null) {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.import_fail")));
                return;
            }
            close();
            if (screen.getImportBlueprintDialog() != null) {
                screen.getImportBlueprintDialog().open(pkg);
            }
        }

        private void copyBlueprintCode(SavedBlueprintEntry entry) {
            CoreStorageBlueprints.FolderBundle folderPkg = CoreStorageBlueprints.Disk.loadFolderBlueprint(entry.file());
            if (folderPkg != null) {
                copiedToClipboard(CoreStorageBlueprints.FolderCodec.exportToString(folderPkg));
                return;
            }
            CoreStorageBlueprints.Bundle pkg = CoreStorageBlueprints.Disk.loadBlueprint(entry.file());
            if (pkg != null) {
                CoreStorageBlueprints.Metadata meta = pkg.getMetadata();
                String title = meta != null ? meta.getTitle() : entry.fileName();
                String desc = meta != null ? meta.getDescription() : "";
                String author = meta != null ? meta.getAuthor() : "";
                copiedToClipboard(CoreStorageBlueprints.Codec.exportToString(pkg.getGraph(), title, desc, author, pkg.getPanX(), pkg.getPanY(), pkg.getZoom()));
            }
        }
    }

    /**
     * Modal dialog for packaging and exporting flow blueprints with customizable title and metadata.
     */
    public static class Export extends Base {

        private EditBox titleInput;
        private EditBox descInput;
        private CoreStorageBlueprints.Metadata previewMeta;

        public Export(ClientGuiScreen screen) {
            super(screen, 340, 220);
        }

        public void open() {
            visible = true;
            layout();
            Font font = Minecraft.getInstance().font;
            CoreStoragePages.Page page = CoreStorage.getInstance().getActivePage();
            String defaultTitle = page != null && page.getName() != null && !page.getName().isEmpty() ? page.getName() : "Factory Blueprint";
            previewMeta = CoreStorageBlueprints.Metadata.fromGraph(screen.getGraph(), defaultTitle, "", author());

            titleInput = new EditBox(font, x + 14, y + 38, dialogW - 28, 16, Component.translatable("gui.gtcalcboard.dialog.bp_title_label"));
            titleInput.setMaxLength(64);
            titleInput.setValue(defaultTitle);
            titleInput.setFocused(true);

            descInput = new EditBox(font, x + 14, y + 72, dialogW - 28, 16, Component.translatable("gui.gtcalcboard.dialog.bp_desc_label"));
            descInput.setMaxLength(120);
            descInput.setHint(Component.translatable("gui.gtcalcboard.dialog.export_bp_desc_hint"));
            descInput.setFocused(false);
        }

        public void close() {
            visible = false;
            titleInput = null;
            descInput = null;
            previewMeta = null;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            drawFrame(graphics, font, "» " + dlg("export_bp_title"), mouseX, mouseY);
            button(graphics, font, "≡ " + dlg("btn_open_folder"), x + dialogW - 80, y + 3, 60, 16, mouseX, mouseY, BLUE);

            graphics.drawString(font, "§7" + dlg("bp_title_label"), x + 14, y + 28, 0xFFAAAAAA, false);
            drawInput(titleInput, x + 14, y + 38, graphics, mouseX, mouseY, context.partialTicks());
            graphics.drawString(font, "§7" + dlg("bp_desc_label"), x + 14, y + 61, 0xFFAAAAAA, false);
            drawInput(descInput, x + 14, y + 72, graphics, mouseX, mouseY, context.partialTicks());

            int panelY = y + 96;
            graphics.fill(x + 14, panelY, x + dialogW - 14, panelY + 74, 0x6610141D);
            graphics.renderOutline(x + 14, panelY, dialogW - 28, 74, 0xFF353E50);
            if (previewMeta != null) {
                String stats = statsLine(previewMeta.getNodeCount(), previewMeta.getMachineCount(), previewMeta.getConnectionCount());
                graphics.drawString(font, "§f" + stats, x + 20, panelY + 6, 0xFFFFFFFF, false);
                drawPower(graphics, font, x + 20, panelY + 18, previewMeta.getNetEuPerTick(), previewMeta.getNetFePerTick(), previewMeta.getNetSuPerTick());

                List<CoreModelRecipe.Stack> outputs = previewMeta.getPrimaryOutputs();
                graphics.drawString(font, "§7" + dlg("bp_outputs") + ":", x + 20, panelY + 32, 0xFFAAAAAA, false);
                if (outputs.isEmpty()) {
                    graphics.drawString(font, "§8(None)", x + 20, panelY + 48, 0xFF888888, false);
                } else {
                    drawIcons(graphics, font, outputs, x + 20, panelY + 46, mouseX, mouseY);
                }
            }

            int btnY = y + dialogH - 28;
            button(graphics, font, "» " + dlg("btn_copy_clipboard"), x + 14, btnY, 120, 20, mouseX, mouseY, GREEN);
            button(graphics, font, "✓ " + dlg("btn_save_to_disk"), x + 140, btnY, 115, 20, mouseX, mouseY, BLUE);
            button(graphics, font, Component.translatable("gui.gtcalcboard.cancel").getString(), x + 261, btnY, dialogW - 275, 20, mouseX, mouseY, GREY);
            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            layout();
            if (onCloseButton(mouseX, mouseY)) {
                close();
                return true;
            }
            if (ClientDialog.inside(mouseX, mouseY, x + dialogW - 80, y + 3, 60, 16)) {
                CoreStorageBlueprints.Disk.openBlueprintsFolder();
                return true;
            }
            if (clickInput(titleInput, descInput, mouseX, mouseY, button)) return true;
            if (clickInput(descInput, titleInput, mouseX, mouseY, button)) return true;

            int btnY = y + dialogH - 28;
            if (ClientDialog.inside(mouseX, mouseY, x + 14, btnY, 120, 20)) {
                commitExportClipboard();
            } else if (ClientDialog.inside(mouseX, mouseY, x + 140, btnY, 115, 20)) {
                commitExportDisk();
            } else if (ClientDialog.inside(mouseX, mouseY, x + 261, btnY, dialogW - 275, 20)) {
                close();
            }
            return true;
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
            String title = trimmed(titleInput);
            return title.isEmpty() ? "Factory Blueprint" : title;
        }

        private void commitExportClipboard() {
            copiedToClipboard(CoreStorageBlueprints.Codec.exportToString(screen.getGraph(), title(), trimmed(descInput), author(), screen.getPanX(), screen.getPanY(), screen.getZoom()));
            close();
        }

        private void commitExportDisk() {
            String title = title();
            CoreStorageBlueprints.Metadata meta = CoreStorageBlueprints.Metadata.fromGraph(screen.getGraph(), title, trimmed(descInput), author());
            CoreStorageBlueprints.Bundle pkg = new CoreStorageBlueprints.Bundle(meta, screen.getGraph(), screen.getPanX(), screen.getPanY(), screen.getZoom());
            File savedFile = CoreStorageBlueprints.Disk.saveBlueprint(title, pkg);
            if (savedFile != null) {
                ClientGuiWidgets.Notice.show(Component.literal("§a✓ ").append(Component.translatable("message.gtcalcboard.disk_save_success", savedFile.getName())));
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
                close();
            } else {
                ClientGuiWidgets.Notice.show(Component.literal("§c✖ ").append(Component.translatable("message.gtcalcboard.disk_save_fail")));
            }
        }
    }

    /**
     * Modal preview dialog for inspecting blueprint metadata and choosing how to import it (New Page vs Overwrite).
     */
    public static class Import extends Base {

        private CoreStorageBlueprints.Bundle currentPackage;

        public Import(ClientGuiScreen screen) {
            super(screen, 330, 225);
        }

        public void open(CoreStorageBlueprints.Bundle pkg) {
            if (pkg == null) return;
            currentPackage = pkg;
            visible = true;
        }

        public void close() {
            visible = false;
            currentPackage = null;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (currentPackage == null) return;
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            drawFrame(graphics, font, "« " + dlg("import_bp_title"), mouseX, mouseY);
            button(graphics, font, "≡ " + dlg("btn_disk_files"), x + dialogW - 90, y + 3, 70, 16, mouseX, mouseY, BLUE);

            CoreStorageBlueprints.Metadata meta = currentPackage.getMetadata();
            String bpTitle = meta != null && meta.getTitle() != null && !meta.getTitle().isEmpty() ? meta.getTitle() : "Factory Blueprint";
            graphics.drawString(font, "§e★ §l" + bpTitle, x + 14, y + 28, 0xFFFFFFFF, false);
            String author = meta != null ? meta.getAuthor() : "";
            if (author != null && !author.isEmpty()) {
                String authorStr = "§7by §f" + author;
                graphics.drawString(font, authorStr, x + dialogW - 14 - font.width(authorStr), y + 28, 0xFFAAAAAA, false);
            }
            String desc = meta != null ? meta.getDescription() : "";
            if (desc != null && !desc.isEmpty()) {
                graphics.drawString(font, "§8\"" + desc + "\"", x + 14, y + 40, 0xFF99AABB, false);
            }

            int cardY = y + 54;
            graphics.fill(x + 14, cardY, x + dialogW - 14, cardY + 92, 0x6610141D);
            graphics.renderOutline(x + 14, cardY, dialogW - 28, 92, 0xFF353E50);

            CoreModelGraph graph = currentPackage.getGraph();
            int nodeCount = meta != null ? meta.getNodeCount() : graph.getNodes().size();
            int machineCount = meta != null ? meta.getMachineCount() : graph.getNodes().size();
            int connCount = meta != null ? meta.getConnectionCount() : graph.getConnections().size();
            graphics.drawString(font, "§f" + statsLine(nodeCount, machineCount, connCount), x + 20, cardY + 6, 0xFFFFFFFF, false);
            drawPower(graphics, font, x + 20, cardY + 18,
                    meta != null ? meta.getNetEuPerTick() : 0.0, meta != null ? meta.getNetFePerTick() : 0.0, meta != null ? meta.getNetSuPerTick() : 0.0);

            graphics.drawString(font, "§7" + dlg("bp_inputs") + ":", x + 20, cardY + 36, 0xFFAAAAAA, false);
            drawIcons(graphics, font, meta != null ? meta.getPrimaryInputs() : List.of(), x + 72, cardY + 32, mouseX, mouseY);
            graphics.drawString(font, "§7" + dlg("bp_outputs") + ":", x + 20, cardY + 60, 0xFFAAAAAA, false);
            drawIcons(graphics, font, meta != null ? meta.getPrimaryOutputs() : List.of(), x + 72, cardY + 56, mouseX, mouseY);

            int btnY = y + 154;
            int btnW = (dialogW - 36) / 2;
            button(graphics, font, "+ " + dlg("btn_import_new_page"), x + 14, btnY, btnW, 22, mouseX, mouseY, GREEN);
            button(graphics, font, "▪ " + dlg("btn_import_overwrite"), x + 22 + btnW, btnY, btnW, 22, mouseX, mouseY, SLATE);
            button(graphics, font, Component.translatable("gui.gtcalcboard.cancel").getString(), x + 14, btnY + 26, dialogW - 28, 16, mouseX, mouseY, MUTED_RED);
            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (currentPackage == null) return false;
            layout();
            if (onCloseButton(mouseX, mouseY)) {
                close();
            } else if (ClientDialog.inside(mouseX, mouseY, x + dialogW - 90, y + 3, 70, 16)) {
                openDiskDialog();
            } else {
                int btnY = y + 154;
                int btnW = (dialogW - 36) / 2;
                if (ClientDialog.inside(mouseX, mouseY, x + 14, btnY, btnW, 22)) {
                    applyImport(true);
                } else if (ClientDialog.inside(mouseX, mouseY, x + 22 + btnW, btnY, btnW, 22)) {
                    applyImport(false);
                } else if (ClientDialog.inside(mouseX, mouseY, x + 14, btnY + 26, dialogW - 28, 16)) {
                    close();
                }
            }
            return true;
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
            if (currentPackage == null) {
                close();
                return;
            }
            CoreStorageBlueprints.Metadata meta = currentPackage.getMetadata();
            String title = meta != null && meta.getTitle() != null && !meta.getTitle().isEmpty() ? meta.getTitle() : "Imported Factory";

            if (asNewPage) {
                CoreStorage storage = CoreStorage.getInstance();
                CoreStoragePages.Page newPage = new CoreStoragePages.Page(title);
                newPage.getGraph().copyFrom(currentPackage.getGraph());
                newPage.setPanX(currentPackage.getPanX());
                newPage.setPanY(currentPackage.getPanY());
                newPage.setZoom(currentPackage.getZoom());
                storage.addPage(newPage);
                storage.setActivePageIndex(storage.getPages().size() - 1);
            } else {
                screen.getGraph().copyFrom(currentPackage.getGraph());
            }
            screen.setPanX(currentPackage.getPanX());
            screen.setPanY(currentPackage.getPanY());
            screen.setZoom(currentPackage.getZoom());
            if (!asNewPage) {
                ClientGuiScreen.lastPanX = screen.getPanX();
                ClientGuiScreen.lastPanY = screen.getPanY();
                ClientGuiScreen.lastZoom = screen.getZoom();
            }

            screen.rebuildWidgets();
            screen.markSummaryDirty();
            String nodeCount = String.valueOf(currentPackage.getGraph().getNodes().size());
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.import_success", nodeCount)));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.1F));
            close();
        }
    }

    public static class ExportFolder extends Base {
        private String folderPath = "";
        private EditBox titleInput;
        private EditBox descInput;
        private CoreStorageBlueprints.FolderBundle currentPackage;
        private double scrollY = 0;
        private double maxScrollY = 0;

        public ExportFolder(ClientGuiScreen screen) {
            super(screen, 340, 250);
        }

        public void open(String folderPath) {
            this.folderPath = folderPath != null ? folderPath.trim() : "";
            visible = true;
            scrollY = 0;
            layout();
            Font font = Minecraft.getInstance().font;
            currentPackage = CoreStorageBlueprints.FolderCodec.createFolderPackage(this.folderPath, this.folderPath, "", author());

            titleInput = new EditBox(font, x + 14, y + 30, dialogW - 28, 16, Component.translatable("gui.gtcalcboard.dialog.bp_title_label"));
            titleInput.setMaxLength(64);
            titleInput.setValue(currentPackage.getRootFolderName());
            titleInput.setFocused(true);

            descInput = new EditBox(font, x + 14, y + 52, dialogW - 28, 16, Component.translatable("gui.gtcalcboard.dialog.bp_desc_label"));
            descInput.setMaxLength(120);
            descInput.setHint(Component.translatable("gui.gtcalcboard.dialog.export_bp_desc_hint"));
            descInput.setFocused(false);
        }

        public void close() {
            visible = false;
            titleInput = null;
            descInput = null;
            currentPackage = null;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (currentPackage == null) return;
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            drawFrame(graphics, font, "» " + dlg("export_folder_title"), mouseX, mouseY);

            // The inputs stay where open() placed them.
            if (titleInput != null) titleInput.render(graphics, mouseX, mouseY, context.partialTicks());
            if (descInput != null) descInput.render(graphics, mouseX, mouseY, context.partialTicks());

            int listH = 138;
            int totalH = drawPageList(graphics, font, currentPackage.getPages(), x + 14, y + 74, dialogW - 28, listH, scrollY, true, mouseX, mouseY);
            maxScrollY = Math.max(0, totalH - listH);

            int btnY = y + dialogH - 28;
            button(graphics, font, "» " + dlg("btn_copy_clipboard"), x + 14, btnY, 145, 20, mouseX, mouseY, SKY);
            button(graphics, font, "✓ " + dlg("btn_save_to_disk"), x + dialogW - 159, btnY, 145, 20, mouseX, mouseY, EMERALD);
            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (currentPackage == null) return false;
            layout();
            if (outside(mouseX, mouseY)) {
                close();
                return true;
            }
            if (onCloseButton(mouseX, mouseY)) {
                close();
                ClientDialog.clickSound(1.0F);
                return true;
            }
            if (titleInput != null && titleInput.mouseClicked(mouseX, mouseY, button)) return true;
            if (descInput != null && descInput.mouseClicked(mouseX, mouseY, button)) return true;

            int btnY = y + dialogH - 28;
            if (button == 0 && ClientDialog.inside(mouseX, mouseY, x + 14, btnY, 145, 20)) {
                exportToClipboard();
            } else if (button == 0 && ClientDialog.inside(mouseX, mouseY, x + dialogW - 159, btnY, 145, 20)) {
                exportToFile();
            }
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (currentPackage == null) return false;
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 15.0));
            return true;
        }

        private void exportToClipboard() {
            syncPackageMeta();
            Minecraft.getInstance().keyboardHandler.setClipboard(CoreStorageBlueprints.FolderCodec.exportToString(currentPackage));
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_export_success"));
            ClientDialog.clickSound(1.0F);
            close();
        }

        private void exportToFile() {
            syncPackageMeta();
            File saved = CoreStorageBlueprints.Disk.saveFolderBlueprint(currentPackage.getRootFolderName(), currentPackage);
            if (saved != null) {
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_save_disk_success", saved.getName()));
            }
            ClientDialog.clickSound(1.0F);
            close();
        }

        private void syncPackageMeta() {
            if (!trimmed(titleInput).isEmpty()) {
                currentPackage.setRootFolderName(trimmed(titleInput));
            }
            if (descInput != null) {
                currentPackage.setDescription(trimmed(descInput));
            }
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

    public static class ImportFolder extends Base {
        private CoreStorageBlueprints.FolderBundle currentPackage;
        private double scrollY = 0;
        private double maxScrollY = 0;

        public ImportFolder(ClientGuiScreen screen) {
            super(screen, 340, 230);
        }

        /** Opens with the folder blueprint on the clipboard, if there is one. */
        public void open() {
            String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
            CoreStorageBlueprints.FolderBundle pkg = null;
            if (clipboard != null && !clipboard.trim().isEmpty()) {
                pkg = CoreStorageBlueprints.FolderCodec.importPackageFromString(clipboard.trim());
            }
            open(pkg);
        }

        public void open(CoreStorageBlueprints.FolderBundle pkg) {
            currentPackage = pkg;
            visible = true;
            scrollY = 0;
            maxScrollY = 0;
        }

        public void close() {
            visible = false;
            currentPackage = null;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            drawFrame(graphics, font, "« " + dlg("import_folder_title"), mouseX, mouseY);
            button(graphics, font, "≡ " + dlg("btn_disk_files"), x + dialogW - 90, y + 3, 70, 16, mouseX, mouseY, BLUE);

            if (currentPackage == null) {
                graphics.drawCenteredString(font, "§c" + Component.translatable("gui.gtcalcboard.quick_switcher.no_results").getString(), x + dialogW / 2, y + 55, 0xFFFFFFFF);
                graphics.drawCenteredString(font, "§7Copy a folder blueprint (GTFOLDER:...) or browse saved files", x + dialogW / 2, y + 75, 0xFFFFFFFF);
                int pasteX = x + (dialogW - 292) / 2;
                button(graphics, font, "» " + dlg("btn_paste_from_clipboard"), pasteX, y + 120, 140, 22, mouseX, mouseY, SKY);
                button(graphics, font, "≡ " + dlg("btn_disk_files"), pasteX + 152, y + 120, 140, 22, mouseX, mouseY, BLUE_BRIGHT);
            } else {
                List<CoreStorageBlueprints.FolderBundle.FolderPageEntry> pages = currentPackage.getPages();
                int totalNodes = pages.stream().mapToInt(p -> p.graph() != null ? p.graph().getNodes().size() : 0).sum();
                int totalWires = pages.stream().mapToInt(p -> p.graph() != null ? p.graph().getConnections().size() : 0).sum();
                graphics.drawString(font, "§e≡ §l" + currentPackage.getRootFolderName(), x + 14, y + 28, 0xFFFFFFFF, false);
                String info = "§7" + dlg("bp_author") + ": §f" + currentPackage.getAuthor() + "  §8•  §e⚡ " + totalNodes + " §b~ " + totalWires;
                graphics.drawString(font, info, x + 14, y + 42, 0xFFFFFFFF, false);

                int listH = 125;
                int totalH = drawPageList(graphics, font, pages, x + 14, y + 56, dialogW - 28, listH, scrollY, false, mouseX, mouseY);
                maxScrollY = Math.max(0, totalH - listH);
                button(graphics, font, "« " + dlg("btn_import_folder"), x + 14, y + dialogH - 28, dialogW - 28, 20, mouseX, mouseY, EMERALD);
            }
            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            layout();
            if (outside(mouseX, mouseY)) {
                close();
                return true;
            }
            if (onCloseButton(mouseX, mouseY)) {
                close();
                ClientDialog.clickSound(1.0F);
                return true;
            }
            if (button != 0) return true;

            int pasteX = x + (dialogW - 292) / 2;
            if (ClientDialog.inside(mouseX, mouseY, x + dialogW - 90, y + 3, 70, 16)
                    || (currentPackage == null && ClientDialog.inside(mouseX, mouseY, pasteX + 152, y + 120, 140, 22))) {
                openDiskDialog();
                ClientDialog.clickSound(1.0F);
            } else if (currentPackage == null && ClientDialog.inside(mouseX, mouseY, pasteX, y + 120, 140, 22)) {
                open();
                ClientDialog.clickSound(1.0F);
            } else if (currentPackage != null && ClientDialog.inside(mouseX, mouseY, x + 14, y + dialogH - 28, dialogW - 28, 20)) {
                executeImport();
            }
            return true;
        }

        private void executeImport() {
            if (currentPackage == null) return;
            int targetIdx = CoreStorageBlueprints.FolderCodec.importFolderToBoardManager(currentPackage, "");
            if (targetIdx >= 0) {
                CoreStorage.getInstance().switchPage(targetIdx);
                String pageCount = String.valueOf(currentPackage.getPages().size());
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_import_success", currentPackage.getRootFolderName(), pageCount));
                screen.rebuildWidgets();
            }
            ClientDialog.clickSound(1.0F);
            close();
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (currentPackage == null) return false;
            scrollY = Math.max(0, Math.min(maxScrollY, scrollY - delta * 15.0));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
            } else if (isEnter(keyCode) && currentPackage != null) {
                executeImport();
            }
            return true;
        }
    }

    public static class TemplateClone extends Base {
        private static final int RECIPE_ROW_HEIGHT = 22;

        private CoreCatalog.Template template;
        private CoreStoragePages.Page basePage;

        private EditBox recipeSearchBox;
        private EditBox pageNameBox;
        private EditBox folderBox;

        private CoreModelRecipe.Searchable selectedRecipe = null;
        private final List<CoreModelRecipe.Searchable> searchResults = new ArrayList<>();
        private double searchScrollY = 0;

        public TemplateClone(ClientGuiScreen screen) {
            super(screen, 380, 270);
        }

        /** Opens with the hardware of the page's base machine (or its first machine) as the template. */
        public void open(CoreStoragePages.Page page) {
            basePage = page != null ? page : CoreStorage.getInstance().getActivePage();
            CoreModelNode baseNode = null;
            if (basePage != null && basePage.getGraph() != null) {
                baseNode = basePage.getGraph().findBaseNode();
                if (baseNode == null && !basePage.getGraph().getNodes().isEmpty()) {
                    baseNode = basePage.getGraph().getNodes().get(0);
                }
            }
            CoreCatalog.Template fromNode = baseNode != null ? CoreCatalog.Template.fromNode(baseNode) : null;
            template = fromNode != null ? fromNode : new CoreCatalog.Template(null, "Standard", null, null, null, 1, null, false);
            visible = true;
            selectedRecipe = null;
            searchScrollY = 0;

            Font font = Minecraft.getInstance().font;
            layout();
            recipeSearchBox = new EditBox(font, x + 16, y + 54, dialogW - 32, 16, Component.translatable("gui.gtcalcboard.template_clone.search_hint"));
            recipeSearchBox.setMaxLength(64);
            recipeSearchBox.setFocused(true);
            recipeSearchBox.setValue("");

            folderBox = new EditBox(font, x + 16, y + dialogH - 64, dialogW / 2 - 20, 16, Component.translatable("gui.gtcalcboard.template_clone.folder_hint"));
            folderBox.setMaxLength(64);
            folderBox.setValue(basePage != null ? basePage.getFolderPath() : "");

            pageNameBox = new EditBox(font, x + dialogW / 2 + 4, y + dialogH - 64, dialogW / 2 - 20, 16, Component.translatable("gui.gtcalcboard.template_clone.name_hint"));
            pageNameBox.setMaxLength(64);
            pageNameBox.setValue("");

            updateRecipeSearch();
        }

        public void close() {
            visible = false;
            recipeSearchBox = null;
            pageNameBox = null;
            folderBox = null;
            selectedRecipe = null;
        }

        /** Up to 100 recipes whose name, category or mod contains the search text. */
        private void updateRecipeSearch() {
            searchResults.clear();
            String query = recipeSearchBox != null ? recipeSearchBox.getValue().trim().toLowerCase() : "";
            ClientSearch.Cache.getGlobalRecipes().stream()
                    .filter(r -> query.isEmpty() || r.displayName().toLowerCase().contains(query)
                            || (r.categoryName() != null && r.categoryName().toLowerCase().contains(query))
                            || r.modId().toLowerCase().contains(query))
                    .limit(100)
                    .forEach(searchResults::add);
        }

        private boolean canCreate() {
            return selectedRecipe != null && pageNameBox != null && !pageNameBox.getValue().trim().isEmpty();
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            float partialTick = context.partialTicks();
            Font font = Minecraft.getInstance().font;
            layout();

            graphics.fill(0, 0, screenW(), screenH(), 0x99000000);
            graphics.fill(x, y, x + dialogW, y + dialogH, 0xF0181C26);
            graphics.renderOutline(x, y, dialogW, dialogH, 0xFF3D4B66);
            graphics.renderOutline(x + 1, y + 1, dialogW - 2, dialogH - 2, 0xFF0F131C);
            graphics.drawString(font, "§6» " + Component.translatable("gui.gtcalcboard.template_clone.title").getString(), x + 16, y + 10, 0xFFFFFFFF, false);

            graphics.fill(x + 14, y + 24, x + dialogW - 14, y + 46, 0xFF222B3D);
            graphics.renderOutline(x + 14, y + 24, dialogW - 28, 22, 0xFF354460);
            graphics.drawString(font, "§b⚙ " + template.getDisplayName() + " §7(" + template.getHardwareSummary() + ")", x + 20, y + 31, 0xFFE0E0E0, false);

            drawInput(recipeSearchBox, x + 16, y + 54, graphics, mouseX, mouseY, partialTick);
            renderSearchResultsList(graphics, font, mouseX, mouseY);

            int labelY = y + dialogH - 76;
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.template_clone.folder_label").getString(), x + 16, labelY, 0xFFAAAAAA, false);
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.template_clone.name_label").getString(), x + dialogW / 2 + 4, labelY, 0xFFAAAAAA, false);
            drawInput(folderBox, x + 16, y + dialogH - 64, graphics, mouseX, mouseY, partialTick);
            drawInput(pageNameBox, x + dialogW / 2 + 4, y + dialogH - 64, graphics, mouseX, mouseY, partialTick);

            int btnY = y + dialogH - 32;
            int cancelX = x + dialogW - 204;
            boolean cancelHover = ClientDialog.inside(mouseX, mouseY, cancelX, btnY, 90, 20);
            graphics.fill(cancelX, btnY, cancelX + 90, btnY + 20, cancelHover ? 0xFF3D2A2A : 0xFF261D1D);
            graphics.renderOutline(cancelX, btnY, 90, 20, cancelHover ? 0xFFFF6666 : 0xFF553333);
            graphics.drawCenteredString(font, dlg("btn_cancel"), cancelX + 45, btnY + 6, cancelHover ? 0xFFFF8888 : 0xFFCC8888);

            int createX = x + dialogW - 106;
            boolean canCreate = canCreate();
            boolean createHover = canCreate && ClientDialog.inside(mouseX, mouseY, createX, btnY, 90, 20);
            graphics.fill(createX, btnY, createX + 90, btnY + 20, canCreate ? (createHover ? 0xFF2A5A38 : 0xFF1C3D26) : 0xFF1D222B);
            graphics.renderOutline(createX, btnY, 90, 20, canCreate ? (createHover ? 0xFF55FF88 : 0xFF358850) : 0xFF353C4D);
            graphics.drawCenteredString(font, "§a" + Component.translatable("gui.gtcalcboard.template_clone.create_btn").getString(), createX + 45, btnY + 6, canCreate ? 0xFFFFFFFF : 0xFF666666);
        }

        private void renderSearchResultsList(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            int listX = x + 16;
            int listY = y + 74;
            int listW = dialogW - 32;
            int listH = 88;
            graphics.fill(listX, listY, listX + listW, listY + listH, 0xFF10141D);
            graphics.renderOutline(listX, listY, listW, listH, 0xFF2A3447);

            int visibleRows = listH / RECIPE_ROW_HEIGHT;
            searchScrollY = Math.max(0, Math.min(Math.max(0, searchResults.size() - visibleRows), searchScrollY));

            ClientGui.Scissor.enableScissor(graphics, listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);
            if (searchResults.isEmpty()) {
                graphics.drawCenteredString(font, "§7" + Component.translatable("gui.gtcalcboard.template_clone.no_recipes").getString(), listX + listW / 2, listY + listH / 2 - 4, 0xFF888888);
            }
            int startIdx = (int) searchScrollY;
            for (int i = startIdx; i < searchResults.size() && i - startIdx < visibleRows + 1; i++) {
                CoreModelRecipe.Searchable r = searchResults.get(i);
                int rowY = listY + 2 + (i - startIdx) * RECIPE_ROW_HEIGHT;
                boolean isSelected = r == selectedRecipe;
                boolean isHovered = mouseX >= listX + 2 && mouseX <= listX + listW - 2 && mouseY >= rowY && mouseY < rowY + RECIPE_ROW_HEIGHT - 2;
                if (isSelected || isHovered) {
                    graphics.fill(listX + 2, rowY, listX + listW - 2, rowY + RECIPE_ROW_HEIGHT - 2, isSelected ? 0xFF2C4A3A : 0xFF1E2838);
                }
                if (isSelected) {
                    graphics.renderOutline(listX + 2, rowY, listW - 4, RECIPE_ROW_HEIGHT - 2, 0xFF55FF88);
                }
                if (r.outputIds() != null && r.outputIds().length > 0 && r.outputIds()[0] != null) {
                    Item item = ForgeRegistries.ITEMS.getValue(r.outputIds()[0]);
                    if (item != null && item != Items.AIR) {
                        graphics.renderItem(new ItemStack(item), listX + 4, rowY + 2);
                    }
                }
                graphics.drawString(font, (isSelected ? "§a" : "§f") + r.displayName(), listX + 24, rowY + 3, 0xFFFFFFFF, false);
                graphics.drawString(font, "§8" + (r.categoryName() != null ? r.categoryName() : r.modId()), listX + 24, rowY + 12, 0xFF888888, false);
            }
            ClientGui.Scissor.disableScissor(graphics);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            layout();
            if (outside(mouseX, mouseY)) {
                close();
                return true;
            }

            int listX = x + 16;
            int listY = y + 74;
            if (ClientDialog.inside(mouseX, mouseY, listX, listY, dialogW - 32, 88)) {
                int clickedIdx = (int) searchScrollY + (int) (mouseY - listY - 2) / RECIPE_ROW_HEIGHT;
                if (clickedIdx >= 0 && clickedIdx < searchResults.size()) {
                    selectedRecipe = searchResults.get(clickedIdx);
                    if (pageNameBox != null && pageNameBox.getValue().trim().isEmpty()) {
                        pageNameBox.setValue(selectedRecipe.displayName() + " Line");
                    }
                    ClientDialog.clickSound(1.1F);
                    return true;
                }
            }

            int btnY = y + dialogH - 32;
            if (ClientDialog.inside(mouseX, mouseY, x + dialogW - 204, btnY, 90, 20)) {
                close();
                return true;
            }
            if (ClientDialog.inside(mouseX, mouseY, x + dialogW - 106, btnY, 90, 20)) {
                performCreatePage();
                return true;
            }

            if (recipeSearchBox != null) recipeSearchBox.mouseClicked(mouseX, mouseY, button);
            if (folderBox != null) folderBox.mouseClicked(mouseX, mouseY, button);
            if (pageNameBox != null) pageNameBox.mouseClicked(mouseX, mouseY, button);
            return true;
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
                return true;
            }
            if (isEnter(keyCode) && canCreate()) {
                performCreatePage();
                return true;
            }
            EditBox box = focused(recipeSearchBox, folderBox, pageNameBox);
            if (box != null) {
                box.keyPressed(keyCode, scanCode, modifiers);
                if (box == recipeSearchBox) updateRecipeSearch();
            }
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (recipeSearchBox != null && recipeSearchBox.isFocused() && recipeSearchBox.charTyped(codePoint, modifiers)) {
                updateRecipeSearch();
                return true;
            }
            EditBox box = focused(folderBox, pageNameBox);
            return box == null || box.charTyped(codePoint, modifiers);
        }

        private void performCreatePage() {
            if (selectedRecipe == null || pageNameBox == null) return;
            String pageName = pageNameBox.getValue().trim();
            if (pageName.isEmpty()) {
                pageName = selectedRecipe.displayName() + " Line";
            }

            CoreStorage storage = CoreStorage.getInstance();
            CoreStoragePages.Page cur = storage.getActivePage();
            if (cur != null) {
                cur.setPanX(screen.getPanX());
                cur.setPanY(screen.getPanY());
                cur.setZoom(screen.getZoom());
            }

            CoreStoragePages.Page newPage = storage.addPage(pageName, trimmed(folderBox));
            CoreModelNode templateNode = Viewer.getActiveAdapter().convertToNode(selectedRecipe.recipe());
            if (newPage != null && templateNode != null) {
                CoreModelNode appliedNode = template.applyToRecipe(templateNode, 40.0, 40.0);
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
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            ClientGuiWidgets.Notice.show(Component.literal("§a✨ ").append(Component.translatable("gui.gtcalcboard.toast.template_cloned", pageName)));
            close();
        }
    }
}
