package com.gtceu.calcboard;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * Central Preferences & Customization Modal Dialog for GregTech Calculator Board.
 * Coordinates multi-tab settings for HUDs, units, auto-ratio solver, wire colors, and the web dashboard.
 */
public class ClientDialogSettings implements ClientDialog.Modal {

    private final ClientGuiScreen parent;
    private boolean visible = false;
    private int activeTab = 0;

    private static final int DIALOG_WIDTH = 510;
    private static final int DIALOG_HEIGHT = 275;
    private static final int SIDEBAR_WIDTH = 125;

    private final Tab[] tabHandlers;

    public enum SettingsTab {
        HUD("gui.gtcalcboard.settings.tab_hud"),
        UNITS("gui.gtcalcboard.settings.tab_units"),
        RATIO("gui.gtcalcboard.settings.tab_ratio"),
        WIRES("gui.gtcalcboard.settings.tab_wires"),
        PRESETS("gui.gtcalcboard.settings.tab_presets"),
        WEB("gui.gtcalcboard.settings.tab_web");

        private final String nameKey;

        SettingsTab(String nameKey) {
            this.nameKey = nameKey;
        }

        public String getDisplayName() {
            return Component.translatable(nameKey).getString();
        }
    }

    public ClientDialogSettings(ClientGuiScreen parent) {
        this.parent = parent;
        this.tabHandlers = new Tab[] {
                new Hud(this, parent),
                new Units(this, parent),
                new Ratio(this, parent),
                new Wires(this, parent),
                new Presets(this, parent),
                new Web(this, parent)
        };
    }

    public ClientGuiScreen getParent() {
        return parent;
    }

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public void openTab(SettingsTab tab) {
        if (tab != null) {
            this.activeTab = tab.ordinal();
        }
        open();
    }

    public void open() {
        this.visible = true;
        for (Tab tab : tabHandlers) {
            tab.onOpen();
        }
    }

    public void close() {
        this.visible = false;
        for (Tab tab : tabHandlers) {
            tab.onClose();
        }
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
    }

    public void render(GuiGraphics graphics, int screenWidth, int screenHeight, int mouseX, int mouseY) {
        if (!visible) return;

        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 600);

        Font font = Minecraft.getInstance().font;

        int dialogW = Math.min(DIALOG_WIDTH, screenWidth - 24);
        int dialogH = Math.min(DIALOG_HEIGHT, screenHeight - 24);
        int dialogX = (screenWidth - dialogW) / 2;
        int dialogY = (screenHeight - dialogH) / 2;

        renderDialogBackground(graphics, screenWidth, screenHeight, dialogX, dialogY, dialogW, dialogH);
        renderHeader(graphics, font, dialogX, dialogY, dialogW, mouseX, mouseY);
        renderSidebar(graphics, font, dialogX, dialogY, dialogH, mouseX, mouseY);
        renderActiveTabContent(graphics, font, dialogX, dialogY, dialogW, dialogH, mouseX, mouseY);

        graphics.pose().popPose();
    }

    private void renderDialogBackground(GuiGraphics graphics, int screenWidth, int screenHeight,
                                        int dialogX, int dialogY, int dialogW, int dialogH) {
        graphics.fill(0, 0, screenWidth, screenHeight, 0x88000000);
        graphics.fill(dialogX, dialogY, dialogX + dialogW, dialogY + dialogH, 0xF0151821);
        graphics.renderOutline(dialogX, dialogY, dialogW, dialogH, 0xFF35445E);
    }

    private void renderHeader(GuiGraphics graphics, Font font, int dialogX, int dialogY, int dialogW, int mouseX, int mouseY) {
        int headerH = 26;
        graphics.fill(dialogX, dialogY, dialogX + dialogW, dialogY + headerH, 0xEE1C2433);
        graphics.fill(dialogX, dialogY + headerH - 1, dialogX + dialogW, dialogY + headerH, 0xFF2F3C54);

        String title = "⚙ " + Component.translatable("gui.gtcalcboard.settings.title").getString();
        graphics.drawString(font, title, dialogX + 10, dialogY + 8, 0xFFFFFFFF, false);

        int closeBtnX = dialogX + dialogW - 20;
        int closeBtnY = dialogY + 5;
        boolean closeHover = mouseX >= closeBtnX && mouseX <= closeBtnX + 16 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16;
        graphics.fill(closeBtnX, closeBtnY, closeBtnX + 16, closeBtnY + 16, closeHover ? 0xFFFF4444 : 0x33FF4444);
        graphics.renderOutline(closeBtnX, closeBtnY, 16, 16, closeHover ? 0xFFFF8888 : 0x66FF4444);
        graphics.drawCenteredString(font, "✕", closeBtnX + 8, closeBtnY + 4, 0xFFFFFFFF);
    }

    private void renderSidebar(GuiGraphics graphics, Font font, int dialogX, int dialogY, int dialogH, int mouseX, int mouseY) {
        int contentY = dialogY + 26;
        int sidebarW = SIDEBAR_WIDTH;

        graphics.fill(dialogX, contentY, dialogX + sidebarW, dialogY + dialogH, 0xDD12141C);
        graphics.fill(dialogX + sidebarW - 1, contentY, dialogX + sidebarW, dialogY + dialogH, 0xFF2A364D);

        SettingsTab[] tabs = SettingsTab.values();
        int tabBtnH = 24;
        for (int i = 0; i < tabs.length; i++) {
            renderSidebarTabButton(graphics, font, dialogX, contentY, sidebarW, tabBtnH, i, tabs[i], mouseX, mouseY);
        }
    }

    private void renderSidebarTabButton(GuiGraphics graphics, Font font, int dialogX, int contentY, int sidebarW,
                                        int tabBtnH, int index, SettingsTab tab, int mouseX, int mouseY) {
        int tabY = contentY + 6 + index * (tabBtnH + 4);
        boolean isSelected = (index == activeTab);
        boolean tabHover = mouseX >= dialogX + 4 && mouseX <= dialogX + sidebarW - 4 && mouseY >= tabY && mouseY <= tabY + tabBtnH;

        int tabBg = isSelected ? 0xFF253347 : (tabHover ? 0xFF1C2536 : 0);
        int tabBorder = isSelected ? 0xFF5B9BD5 : (tabHover ? 0xFF3D4B66 : 0);
        if (tabBg != 0) {
            graphics.fill(dialogX + 4, tabY, dialogX + sidebarW - 4, tabY + tabBtnH, tabBg);
        }
        if (tabBorder != 0) {
            graphics.renderOutline(dialogX + 4, tabY, sidebarW - 8, tabBtnH, tabBorder);
        }

        int textColor = isSelected ? 0xFFFFFFFF : (tabHover ? 0xFFDDDDDD : 0xFF99AABF);
        graphics.drawString(font, tab.getDisplayName(), dialogX + 8, tabY + 8, textColor, false);
    }

    private void renderActiveTabContent(GuiGraphics graphics, Font font, int dialogX, int dialogY,
                                        int dialogW, int dialogH, int mouseX, int mouseY) {
        int mainX = dialogX + SIDEBAR_WIDTH + 8;
        int mainY = dialogY + 26 + 8;
        int mainW = dialogW - SIDEBAR_WIDTH - 16;
        int mainH = dialogH - 26 - 16;

        if (activeTab >= 0 && activeTab < tabHandlers.length) {
            tabHandlers[activeTab].render(graphics, font, mainX, mainY, mainW, mainH, mouseX, mouseY);
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!visible) return false;

        int screenWidth = parent.width;
        int screenHeight = parent.height;

        int dialogW = Math.min(DIALOG_WIDTH, screenWidth - 24);
        int dialogH = Math.min(DIALOG_HEIGHT, screenHeight - 24);
        int dialogX = (screenWidth - dialogW) / 2;
        int dialogY = (screenHeight - dialogH) / 2;

        if (mouseX < dialogX || mouseX > dialogX + dialogW || mouseY < dialogY || mouseY > dialogY + dialogH) {
            close();
            playClickSound();
            return true;
        }

        int closeBtnX = dialogX + dialogW - 20;
        int closeBtnY = dialogY + 5;
        if (mouseX >= closeBtnX && mouseX <= closeBtnX + 16 && mouseY >= closeBtnY && mouseY <= closeBtnY + 16) {
            close();
            playClickSound();
            return true;
        }

        if (handleSidebarClick(mouseX, mouseY, dialogX, dialogY, dialogH)) {
            return true;
        }

        int mainX = dialogX + SIDEBAR_WIDTH + 8;
        int mainY = dialogY + 26 + 8;
        int mainW = dialogW - SIDEBAR_WIDTH - 16;
        int mainH = dialogH - 26 - 16;

        if (activeTab >= 0 && activeTab < tabHandlers.length) {
            return tabHandlers[activeTab].mouseClicked(mouseX, mouseY, mainX, mainY, mainW, mainH, button);
        }

        return true;
    }

    private boolean handleSidebarClick(double mouseX, double mouseY, int dialogX, int dialogY, int dialogH) {
        int contentY = dialogY + 26;
        int sidebarW = SIDEBAR_WIDTH;
        SettingsTab[] tabs = SettingsTab.values();
        int tabBtnH = 24;

        for (int i = 0; i < tabs.length; i++) {
            int tabY = contentY + 6 + i * (tabBtnH + 4);
            if (mouseX >= dialogX + 4 && mouseX <= dialogX + sidebarW - 4 && mouseY >= tabY && mouseY <= tabY + tabBtnH) {
                if (activeTab != i) {
                    activeTab = i;
                    playClickSound();
                }
                return true;
            }
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible) return false;
        if (activeTab >= 0 && activeTab < tabHandlers.length) {
            return tabHandlers[activeTab].mouseScrolled(mouseX, mouseY, delta);
        }
        return false;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!visible) return false;
        if (activeTab >= 0 && activeTab < tabHandlers.length) {
            return tabHandlers[activeTab].charTyped(codePoint, modifiers);
        }
        return false;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (activeTab >= 0 && activeTab < tabHandlers.length && tabHandlers[activeTab].keyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            playClickSound();
            return true;
        }
        return true;
    }

    public void onSettingsChanged() {
        playClickSound();
        ApiStorage.getInstance().saveForCurrentContext();
        parent.rebuildWidgets();
        parent.markSummaryDirty();
    }

    public void playClickSound() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
        );
    }

    /**
     * Base class for ClientDialogSettings tabs providing shared UI primitives and callbacks.
     */
    public abstract static class BaseTab implements Tab {

        protected final ClientDialogSettings dialog;
        protected final ClientGuiScreen parent;

        protected BaseTab(ClientDialogSettings dialog, ClientGuiScreen parent) {
            this.dialog = dialog;
            this.parent = parent;
        }

        protected void drawCheckbox(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY, String label, boolean checked) {
            boolean hover = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;

            int boxSize = 14;
            int boxX = x + 4;
            int boxY = y + (h - boxSize) / 2;

            int bg = hover ? 0xFF2A364D : 0xFF1B2230;
            int border = checked ? 0xFF55FF88 : (hover ? 0xFF5B9BD5 : 0xFF3A4B66);

            graphics.fill(boxX, boxY, boxX + boxSize, boxY + boxSize, bg);
            graphics.renderOutline(boxX, boxY, boxSize, boxSize, border);

            if (checked) {
                graphics.drawCenteredString(font, "✔", boxX + boxSize / 2, boxY + 3, 0xFF55FF88);
            }

            graphics.drawString(font, label, boxX + boxSize + 8, y + (h - 8) / 2, hover ? 0xFFFFFFFF : 0xFFDDDDDD, false);
        }

        protected void drawButton(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol, int bg, int border) {
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            int actualBg = hover ? (bg + 0x00151515) : bg;
            int actualBorder = hover ? 0xFF657595 : border;

            graphics.fill(bx, by, bx + bw, by + bh, actualBg);
            graphics.renderOutline(bx, by, bw, bh, actualBorder);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, hover ? 0xFFFFFFFF : textCol);
        }

        protected boolean isInsideRow(double mouseX, double mouseY, int x, int y, int w, int h) {
            return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        }

        protected void onSettingsChanged() {
            dialog.onSettingsChanged();
        }

        protected void playClickSound() {
            dialog.playClickSound();
        }
    }

    /**
     * Interface representing an individual tab within the ClientDialogSettings.
     */
    public interface Tab {

        void render(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY);

        boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h, int button);

        default boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            return false;
        }

        default boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            return false;
        }

        default boolean charTyped(char codePoint, int modifiers) {
            return false;
        }

        default void onOpen() {}

        default void onClose() {}
    }

    /**
     * Settings tab for configuring GUI scale, HUD overlays, animations, and card layouts.
     */
    public static class Hud extends BaseTab {

        public Hud(ClientDialogSettings dialog, ClientGuiScreen parent) {
            super(dialog, parent);
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            ApiStorage bm = ApiStorage.getInstance();
            graphics.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.settings.hud_desc").getString(), x, y, 0xFFFFFFFF, false);

            int rowY = y + 20;
            int rowH = 22;

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.gui_scale_label").getString(), x, rowY + 5, 0xFFCCCCCC, false);
            int btnW = 120;
            int btnX = x + w - btnW - 4;
            String scaleTxt = bm.getBoardGuiScale().getDisplayName() + " ▼";
            drawButton(graphics, font, scaleTxt, btnX, rowY, btnW, 20, mouseX, mouseY, 0xFF58D3FF, 0xFF222834, 0xFF35445E);
            rowY += 26;

            drawCheckbox(graphics, font, x, rowY, w, rowH, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.show_hotkey_hud").getString(),
                    bm.isShowHotkeyHud());
            rowY += rowH + 2;

            drawCheckbox(graphics, font, x, rowY, w, rowH, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.addon_catalog_list_view").getString(),
                    bm.isAddonCatalogListView());
            rowY += rowH + 2;

            String pulseAnimLabel = Component.translatable("gui.gtcalcboard.settings.show_pulse_anim").getString()
                    + ": §b" + bm.getWireAnimationMode().getDisplayName();
            drawCheckbox(graphics, font, x, rowY, w, rowH, mouseX, mouseY,
                    pulseAnimLabel,
                    bm.isShowWirePulseAnimation());
            rowY += rowH + 2;

            drawCheckbox(graphics, font, x, rowY, w, rowH, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.collapse_summary").getString(),
                    bm.isSummaryOverlayCollapsed());
            rowY += rowH + 2;

            drawCheckbox(graphics, font, x, rowY, w, rowH, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.grid_snap").getString(),
                    bm.isGridSnapEnabled());
            rowY += rowH + 2;

            drawCheckbox(graphics, font, x, rowY, w, rowH, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.show_debug_info").getString(),
                    bm.isShowDebugInfo());
            rowY += rowH + 2;

            drawCheckbox(graphics, font, x, rowY, w, rowH, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.slim_card_mode").getString(),
                    bm.isSlimCardMode());
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h, int button) {
            ApiStorage bm = ApiStorage.getInstance();
            int rowY = y + 20;
            int rowH = 22;

            int btnW = 120;
            int btnX = x + w - btnW - 4;
            if (mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= rowY && mouseY <= rowY + 20) {
                bm.cycleBoardGuiScale();
                onSettingsChanged();
                if (parent != null) {
                    parent.onGuiScaleChanged();
                }
                return true;
            }
            rowY += 26;

            if (isInsideRow(mouseX, mouseY, x, rowY, w, rowH)) {
                bm.setShowHotkeyHud(!bm.isShowHotkeyHud());
                onSettingsChanged();
                return true;
            }
            rowY += rowH + 2;

            if (isInsideRow(mouseX, mouseY, x, rowY, w, rowH)) {
                bm.setAddonCatalogListView(!bm.isAddonCatalogListView());
                onSettingsChanged();
                return true;
            }
            rowY += rowH + 2;

            if (isInsideRow(mouseX, mouseY, x, rowY, w, rowH)) {
                bm.cycleWireAnimationMode();
                onSettingsChanged();
                return true;
            }
            rowY += rowH + 2;

            if (isInsideRow(mouseX, mouseY, x, rowY, w, rowH)) {
                bm.setSummaryOverlayCollapsed(!bm.isSummaryOverlayCollapsed());
                onSettingsChanged();
                return true;
            }
            rowY += rowH + 2;

            if (isInsideRow(mouseX, mouseY, x, rowY, w, rowH)) {
                bm.setGridSnapEnabled(!bm.isGridSnapEnabled());
                onSettingsChanged();
                return true;
            }
            rowY += rowH + 2;

            if (isInsideRow(mouseX, mouseY, x, rowY, w, rowH)) {
                bm.setShowDebugInfo(!bm.isShowDebugInfo());
                onSettingsChanged();
                return true;
            }
            rowY += rowH + 2;

            if (isInsideRow(mouseX, mouseY, x, rowY, w, rowH)) {
                bm.setSlimCardMode(!bm.isSlimCardMode());
                onSettingsChanged();
                if (parent != null) {
                    parent.rebuildWidgets();
                }
                return true;
            }
            return false;
        }
    }

    /**
     * Settings tab for browsing and clearing machine category default presets.
     */
    public static class Presets extends BaseTab {

        private int presetScrollOffset = 0;

        public Presets(ClientDialogSettings dialog, ClientGuiScreen parent) {
            super(dialog, parent);
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            graphics.drawString(font, "§d" + Component.translatable("gui.gtcalcboard.settings.presets_desc").getString(), x, y, 0xFFFFFFFF, false);

            var presetManager = ApiModelPresets.getInstance();
            var allPresets = presetManager.getAllPresets();

            // Clear All Button (Top Right)
            if (!allPresets.isEmpty()) {
                int clearBtnW = 64;
                int clearBtnH = 16;
                int clearBtnX = x + w - clearBtnW - 4;
                int clearBtnY = y - 2;
                boolean clearHover = mouseX >= clearBtnX && mouseX <= clearBtnX + clearBtnW && mouseY >= clearBtnY && mouseY <= clearBtnY + clearBtnH;
                graphics.fill(clearBtnX, clearBtnY, clearBtnX + clearBtnW, clearBtnY + clearBtnH, clearHover ? 0xFF882222 : 0xFF442222);
                graphics.renderOutline(clearBtnX, clearBtnY, clearBtnW, clearBtnH, clearHover ? 0xFFFF6666 : 0xFF883333);
                graphics.drawCenteredString(font, "✖ " + Component.translatable("gui.gtcalcboard.settings.clear_all_presets").getString(), clearBtnX + clearBtnW / 2, clearBtnY + 4, 0xFFFFFFFF);
            }

            int startY = y + 18;
            int listH = h - 22;

            if (allPresets.isEmpty()) {
                graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.settings.no_presets").getString(), x + 4, startY + 10, 0xFF8899AA, false);
                graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.settings.no_presets_hint").getString(), x + 4, startY + 24, 0xFF667788, false);
                return;
            }

            ClientGui.Scissor.enableScissor(graphics, x, startY, x + w, startY + listH);

            int rowH = 26;
            int rowY = startY - presetScrollOffset;
            for (var entry : allPresets.entrySet()) {
                var catId = entry.getKey();
                var preset = entry.getValue();

                if (rowY + rowH >= startY && rowY <= startY + listH) {
                    renderPresetRow(graphics, font, x, rowY, w, rowH, mouseX, mouseY, catId, preset);
                }
                rowY += rowH;
            }

            ClientGui.Scissor.disableScissor(graphics);
        }

        private void renderPresetRow(GuiGraphics graphics, Font font, int x, int rowY, int w, int rowH,
                                     int mouseX, int mouseY, net.minecraft.resources.ResourceLocation catId,
                                     com.gtceu.calcboard.ApiModelPresets.Preset preset) {
            boolean rowHover = mouseX >= x && mouseX <= x + w - 4 && mouseY >= rowY && mouseY <= rowY + rowH - 2;
            graphics.fill(x, rowY, x + w - 4, rowY + rowH - 2, rowHover ? 0xFF222836 : 0xFF181C26);
            graphics.renderOutline(x, rowY, w - 4, rowH - 2, rowHover ? 0xFF5B9BD5 : 0xFF35445E);

            int iconX = x + 4;
            int iconY = rowY + 3;
            if (preset.getMachineIcon() != null) {
                var item = ForgeRegistries.ITEMS.getValue(preset.getMachineIcon());
                if (item != null && item != Items.AIR) {
                    graphics.renderItem(new ItemStack(item), iconX, iconY);
                }
            }

            int textX = iconX + 22;
            String catText = catId.toString();
            if (font.width(catText) > 120) {
                catText = font.plainSubstrByWidth(catText, 110) + "...";
            }
            graphics.drawString(font, "§f" + catText, textX, rowY + 7, 0xFFFFFFFF, false);

            int badgeX = x + 155;
            String mbBadge = preset.isMultiblock() ? "§a[MB]" : "§7[SB]";
            graphics.drawString(font, mbBadge, badgeX, rowY + 7, 0xFFFFFFFF, false);
            badgeX += font.width(mbBadge) + 4;

            if (preset.getTargetTier() != null) {
                String tierBadge = "§e" + preset.getTargetTier().name();
                graphics.drawString(font, tierBadge, badgeX, rowY + 7, 0xFFFFFFFF, false);
                badgeX += font.width(tierBadge) + 4;
            }

            if (preset.getParallel() > 1) {
                String parBadge = "§b⚡" + preset.getParallel() + "x";
                graphics.drawString(font, parBadge, badgeX, rowY + 7, 0xFFFFFFFF, false);
                badgeX += font.width(parBadge) + 4;
            }

            if (!preset.getAddons().isEmpty()) {
                String addonBadge = "§d▦" + preset.getAddons().size();
                graphics.drawString(font, addonBadge, badgeX, rowY + 7, 0xFFFFFFFF, false);
            }

            int delBtnW = 20;
            int delBtnH = 18;
            int delBtnX = x + w - 4 - delBtnW - 4;
            int delBtnY = rowY + 3;
            boolean delHover = mouseX >= delBtnX && mouseX <= delBtnX + delBtnW && mouseY >= delBtnY && mouseY <= delBtnY + delBtnH;
            graphics.fill(delBtnX, delBtnY, delBtnX + delBtnW, delBtnY + delBtnH, delHover ? 0xFF882222 : 0xFF3D2020);
            graphics.renderOutline(delBtnX, delBtnY, delBtnW, delBtnH, delHover ? 0xFFFF4444 : 0xFF663333);
            graphics.drawCenteredString(font, "✖", delBtnX + delBtnW / 2, delBtnY + 5, 0xFFFFFFFF);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h, int button) {
            var presetManager = ApiModelPresets.getInstance();
            var allPresets = presetManager.getAllPresets();
            ApiStorage bm = ApiStorage.getInstance();

            // Clear All Button Click
            if (!allPresets.isEmpty()) {
                int clearBtnW = 64;
                int clearBtnH = 16;
                int clearBtnX = x + w - clearBtnW - 4;
                int clearBtnY = y - 2;
                if (mouseX >= clearBtnX && mouseX <= clearBtnX + clearBtnW && mouseY >= clearBtnY && mouseY <= clearBtnY + clearBtnH) {
                    presetManager.clearAll();
                    bm.saveForCurrentContext();
                    onSettingsChanged();
                    playClickSound();
                    return true;
                }
            }

            int startY = y + 18;
            int listH = h - 22;
            int rowH = 26;
            int rowY = startY - presetScrollOffset;

            for (var entry : allPresets.entrySet()) {
                var catId = entry.getKey();
                if (rowY + rowH >= startY && rowY <= startY + listH) {
                    int delBtnW = 20;
                    int delBtnH = 18;
                    int delBtnX = x + w - 4 - delBtnW - 4;
                    int delBtnY = rowY + 3;
                    if (mouseX >= delBtnX && mouseX <= delBtnX + delBtnW && mouseY >= delBtnY && mouseY <= delBtnY + delBtnH) {
                        presetManager.removePreset(catId);
                        bm.saveForCurrentContext();
                        onSettingsChanged();
                        playClickSound();
                        return true;
                    }
                }
                rowY += rowH;
            }
            return false;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            var presetManager = ApiModelPresets.getInstance();
            int totalH = presetManager.getAllPresets().size() * 26;
            int maxScroll = Math.max(0, totalH - 180);
            presetScrollOffset = (int) Math.max(0, Math.min(maxScroll, presetScrollOffset - delta * 20));
            return true;
        }
    }

    /**
     * Settings tab for configuring auto ratio solver preferences, harmonize limits, and tolerances.
     */
    public static class Ratio extends BaseTab {

        private EditBox maxScaleInput;

        public Ratio(ClientDialogSettings dialog, ClientGuiScreen parent) {
            super(dialog, parent);
        }

        @Override
        public void onOpen() {
            initInputs();
        }

        @Override
        public void onClose() {
            if (maxScaleInput != null) {
                maxScaleInput.setFocused(false);
            }
        }

        private void initInputs() {
            if (maxScaleInput == null) {
                Font font = Minecraft.getInstance().font;
                maxScaleInput = new EditBox(font, 0, 0, 48, 18, Component.literal("Max Scale"));
                maxScaleInput.setFilter(s -> s.isEmpty() || (s.matches("\\d+") && s.length() <= 4));
                maxScaleInput.setResponder(s -> {
                    if (!s.isEmpty()) {
                        try {
                            int val = Integer.parseInt(s);
                            if (val > 0) {
                                ApiStorage.getInstance().setMaxHarmonizeScale(val);
                                ApiStorage.getInstance().saveForCurrentContext();
                            }
                        } catch (NumberFormatException ignored) {}
                    }
                });
            }
            maxScaleInput.setValue(String.valueOf(ApiStorage.getInstance().getMaxHarmonizeScale()));
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            ApiStorage bm = ApiStorage.getInstance();
            graphics.drawString(font, "§6" + Component.translatable("gui.gtcalcboard.settings.ratio_desc").getString(), x, y, 0xFFFFFFFF, false);

            int rowY = y + 14;
            rowY = renderAutoRatioModeRow(graphics, font, x, rowY, w, mouseX, mouseY, bm);
            rowY = renderPreserveAnchorRow(graphics, font, x, rowY, w, mouseX, mouseY, bm);
            rowY = renderHarmonizeScaleSection(graphics, font, x, rowY, w, mouseX, mouseY, bm);
            rowY = renderSurplusToleranceRow(graphics, font, x, rowY, w, mouseX, mouseY, bm);
            renderRatioHintBox(graphics, font, x, rowY, w);
        }

        private int renderAutoRatioModeRow(GuiGraphics graphics, Font font, int x, int rowY, int w, int mouseX, int mouseY, ApiStorage bm) {
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.auto_ratio_default_mode").getString(), x, rowY + 4, 0xFFCCCCCC, false);
            boolean frac = bm.isAutoRatioFractionalDefault();
            String modeTxt = frac
                    ? "§b⚡ " + Component.translatable("gui.gtcalcboard.settings.auto_ratio_mode_fractional").getString() + " ▼"
                    : "⚖ " + Component.translatable("gui.gtcalcboard.settings.auto_ratio_mode_integer").getString() + " ▼";
            int btnW = 150;
            int btnX = x + w - btnW - 4;
            drawButton(graphics, font, modeTxt, btnX, rowY, btnW, 18, mouseX, mouseY, frac ? 0xFF66E5FF : 0xFFFFFFFF, 0xFF222834, 0xFF35445E);
            return rowY + 22;
        }

        private int renderPreserveAnchorRow(GuiGraphics graphics, Font font, int x, int rowY, int w, int mouseX, int mouseY, ApiStorage bm) {
            drawCheckbox(graphics, font, x, rowY, w, 18, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.preserve_fractional_anchor").getString(),
                    bm.isPreserveFractionalAnchor());
            return rowY + 20;
        }

        private int renderHarmonizeScaleSection(GuiGraphics graphics, Font font, int x, int rowY, int w, int mouseX, int mouseY, ApiStorage bm) {
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.max_harmonize_scale_label").getString(), x, rowY + 4, 0xFFCCCCCC, false);

            int inputW = 44;
            int stepW = 16;
            int rightX = x + w - 4;
            int plusBtnX = rightX - stepW;
            int inputX = plusBtnX - inputW - 2;
            int minusBtnX = inputX - stepW - 2;

            drawButton(graphics, font, "-", minusBtnX, rowY, stepW, 16, mouseX, mouseY, 0xFFFFFFFF, 0xFF222834, 0xFF35445E);

            if (maxScaleInput != null) {
                maxScaleInput.setX(inputX);
                maxScaleInput.setY(rowY);
                maxScaleInput.setWidth(inputW);
                maxScaleInput.render(graphics, mouseX, mouseY, 0);
            }

            drawButton(graphics, font, "+", plusBtnX, rowY, stepW, 16, mouseX, mouseY, 0xFFFFFFFF, 0xFF222834, 0xFF35445E);

            rowY += 20;
            int[] presets = {4, 8, 16, 32, 64, 128};
            int presetW = 28;
            int curScale = bm.getMaxHarmonizeScale();
            int preX = x + w - (presets.length * (presetW + 3)) - 4;
            for (int p : presets) {
                boolean isCur = (p == curScale);
                int textCol = isCur ? 0xFF55FF88 : 0xFFCCCCCC;
                int bgCol = isCur ? 0xFF1C3524 : 0xFF1F2533;
                int borderCol = isCur ? 0xFF3B774E : 0xFF35445E;
                drawButton(graphics, font, p + "x", preX, rowY, presetW, 14, mouseX, mouseY, textCol, bgCol, borderCol);
                preX += presetW + 3;
            }
            return rowY + 20;
        }

        private int renderSurplusToleranceRow(GuiGraphics graphics, Font font, int x, int rowY, int w, int mouseX, int mouseY, ApiStorage bm) {
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.surplus_tolerance_label").getString(), x, rowY + 4, 0xFFCCCCCC, false);
            double curTol = bm.getHarmonizeSurplusTolerance();
            String tolPercent = String.format(Locale.ROOT, "%.0f%%", curTol * 100.0);
            String tolBtnTxt = tolPercent + " (" + (curTol <= 0.0001 ? Component.translatable("gui.gtcalcboard.settings.exact_match_only").getString() : Component.translatable("gui.gtcalcboard.settings.tolerance_allowed").getString()) + ") ▼";
            int btnW = 150;
            int btnX = x + w - btnW - 4;
            drawButton(graphics, font, tolBtnTxt, btnX, rowY, btnW, 18, mouseX, mouseY, 0xFF66E5FF, 0xFF222834, 0xFF35445E);
            return rowY + 22;
        }

        private void renderRatioHintBox(GuiGraphics graphics, Font font, int x, int rowY, int w) {
            graphics.fill(x, rowY, x + w - 4, rowY + 52, 0x55111822);
            graphics.renderOutline(x, rowY, w - 4, 52, 0xFF2C394F);
            graphics.drawString(font, "§e★ " + Component.translatable("gui.gtcalcboard.settings.ratio_hint_title").getString(), x + 8, rowY + 5, 0xFFFFF176, false);
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.settings.ratio_hint_line1").getString(), x + 8, rowY + 18, 0xFFAABBCC, false);
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.settings.ratio_hint_line2").getString(), x + 8, rowY + 30, 0xFFAABBCC, false);
            graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.settings.ratio_hint_line3").getString(), x + 8, rowY + 42, 0xFFAABBCC, false);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h, int button) {
            ApiStorage bm = ApiStorage.getInstance();
            int rowY = y + 14;
            if (handleAutoRatioModeClick(mouseX, mouseY, x, rowY, w, bm)) return true;
            rowY += 22;
            if (handlePreserveAnchorClick(mouseX, mouseY, x, rowY, w, bm)) return true;
            rowY += 20;
            rowY = handleHarmonizeScaleClick(mouseX, mouseY, x, rowY, w, bm);
            handleSurplusToleranceClick(mouseX, mouseY, x, rowY, w, bm);
            return true;
        }

        private boolean handleAutoRatioModeClick(double mouseX, double mouseY, int x, int rowY, int w, ApiStorage bm) {
            int btnW = 150;
            int btnX = x + w - btnW - 4;
            if (mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= rowY && mouseY <= rowY + 18) {
                bm.setAutoRatioFractionalDefault(!bm.isAutoRatioFractionalDefault());
                onSettingsChanged();
                return true;
            }
            return false;
        }

        private boolean handlePreserveAnchorClick(double mouseX, double mouseY, int x, int rowY, int w, ApiStorage bm) {
            if (isInsideRow(mouseX, mouseY, x, rowY, w, 18)) {
                bm.setPreserveFractionalAnchor(!bm.isPreserveFractionalAnchor());
                onSettingsChanged();
                return true;
            }
            return false;
        }

        private int handleHarmonizeScaleClick(double mouseX, double mouseY, int x, int rowY, int w, ApiStorage bm) {
            int inputW = 44;
            int stepW = 16;
            int rightX = x + w - 4;
            int plusBtnX = rightX - stepW;
            int inputX = plusBtnX - inputW - 2;
            int minusBtnX = inputX - stepW - 2;

            if (mouseX >= minusBtnX && mouseX <= minusBtnX + stepW && mouseY >= rowY && mouseY <= rowY + 16) {
                int next = Math.max(1, bm.getMaxHarmonizeScale() - 1);
                bm.setMaxHarmonizeScale(next);
                if (maxScaleInput != null) maxScaleInput.setValue(String.valueOf(next));
                onSettingsChanged();
                return rowY + 40;
            }
            if (maxScaleInput != null && mouseX >= inputX && mouseX <= inputX + inputW && mouseY >= rowY && mouseY <= rowY + 16) {
                maxScaleInput.mouseClicked(mouseX, mouseY, 0);
                return rowY + 40;
            }
            if (mouseX >= plusBtnX && mouseX <= plusBtnX + stepW && mouseY >= rowY && mouseY <= rowY + 16) {
                int next = Math.min(256, bm.getMaxHarmonizeScale() + 1);
                bm.setMaxHarmonizeScale(next);
                if (maxScaleInput != null) maxScaleInput.setValue(String.valueOf(next));
                onSettingsChanged();
                return rowY + 40;
            }

            rowY += 20;
            int[] presets = {4, 8, 16, 32, 64, 128};
            int presetW = 28;
            int preX = x + w - (presets.length * (presetW + 3)) - 4;
            for (int p : presets) {
                if (mouseX >= preX && mouseX <= preX + presetW && mouseY >= rowY && mouseY <= rowY + 14) {
                    bm.setMaxHarmonizeScale(p);
                    if (maxScaleInput != null) maxScaleInput.setValue(String.valueOf(p));
                    onSettingsChanged();
                    break;
                }
                preX += presetW + 3;
            }
            return rowY + 20;
        }

        private void handleSurplusToleranceClick(double mouseX, double mouseY, int x, int rowY, int w, ApiStorage bm) {
            int btnW = 150;
            int btnX = x + w - btnW - 4;
            if (mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= rowY && mouseY <= rowY + 18) {
                bm.cycleHarmonizeSurplusTolerance();
                onSettingsChanged();
            }
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (maxScaleInput != null && maxScaleInput.isFocused()) {
                return maxScaleInput.charTyped(codePoint, modifiers);
            }
            return false;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (maxScaleInput != null && maxScaleInput.isFocused()) {
                maxScaleInput.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
            return false;
        }
    }

    /**
     * Settings tab for configuring measurement units, rate display formats, and game pause behavior.
     */
    public static class Units extends BaseTab {

        public Units(ClientDialogSettings dialog, ClientGuiScreen parent) {
            super(dialog, parent);
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            ApiStorage bm = ApiStorage.getInstance();
            graphics.drawString(font, "§e" + Component.translatable("gui.gtcalcboard.settings.units_desc").getString(), x, y, 0xFFFFFFFF, false);

            int rowY = y + 20;
            int btnW = 150;
            int btnX = x + w - btnW - 4;

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.time_unit_label").getString(), x, rowY + 5, 0xFFCCCCCC, false);
            ApiModelTypes.RateUnit curUnit = bm.getTimeUnit();
            String timeBtnTxt = curUnit.getSuffix() + " (" + Component.translatable(curUnit.getTranslationKey()).getString() + ") ▼";
            drawButton(graphics, font, timeBtnTxt, btnX, rowY, btnW, 20, mouseX, mouseY, 0xFFFFF176, 0xFF222834, 0xFF35445E);
            rowY += 26;

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.fluid_unit_label").getString(), x, rowY + 5, 0xFFCCCCCC, false);
            ApiModelTypes.FluidUnit curFluid = bm.getFluidUnitMode();
            String fluidBtnTxt = curFluid.getLabel() + " (" + Component.translatable(curFluid.getTranslationKey()).getString() + ") ▼";
            drawButton(graphics, font, fluidBtnTxt, btnX, rowY, btnW, 20, mouseX, mouseY, 0xFF66E5FF, 0xFF222834, 0xFF35445E);
            rowY += 26;

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.power_unit_label").getString(), x, rowY + 5, 0xFFCCCCCC, false);
            ApiModelTypes.PowerDisplay curPower = bm.getPowerDisplayMode();
            String powerBtnTxt = curPower.getLabel() + " ▼";
            drawButton(graphics, font, powerBtnTxt, btnX, rowY, btnW, 20, mouseX, mouseY, 0xFFFFCC66, 0xFF222834, 0xFF35445E);
            rowY += 26;

            drawCheckbox(graphics, font, x, rowY, w, 22, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.preserve_units").getString(),
                    ClientPrefs.getInstance().isPreserveUnitPreferences());
            rowY += 24;

            Minecraft mc = Minecraft.getInstance();
            if (mc.hasSingleplayerServer()) {
                drawCheckbox(graphics, font, x, rowY, w, 22, mouseX, mouseY,
                        Component.translatable("gui.gtcalcboard.settings.singleplayer_pause").getString(),
                        bm.isPauseGameInSingleplayer());
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h, int button) {
            ApiStorage bm = ApiStorage.getInstance();
            int rowY = y + 20;
            int btnW = 150;
            int btnX = x + w - btnW - 4;

            if (mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= rowY && mouseY <= rowY + 20) {
                ApiModelTypes.RateUnit next = bm.cycleTimeUnit();
                ClientGuiFormat.setActiveTimeUnit(next);
                onSettingsChanged();
                return true;
            }
            rowY += 26;

            if (mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= rowY && mouseY <= rowY + 20) {
                ApiModelTypes.FluidUnit next = bm.cycleFluidUnitMode();
                ClientGuiFormat.setActiveFluidUnitMode(next);
                onSettingsChanged();
                return true;
            }
            rowY += 26;

            if (mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= rowY && mouseY <= rowY + 20) {
                bm.cyclePowerDisplayMode();
                onSettingsChanged();
                return true;
            }
            rowY += 26;

            if (isInsideRow(mouseX, mouseY, x, rowY, w, 22)) {
                boolean cur = ClientPrefs.getInstance().isPreserveUnitPreferences();
                ClientPrefs.getInstance().setPreserveUnitPreferences(!cur);
                if (!cur) {
                    ClientPrefs.getInstance().onTimeUnitChanged(bm.getTimeUnit());
                    ClientPrefs.getInstance().onFluidUnitModeChanged(bm.getFluidUnitMode());
                }
                onSettingsChanged();
                return true;
            }
            rowY += 24;

            Minecraft mc = Minecraft.getInstance();
            if (mc.hasSingleplayerServer() && isInsideRow(mouseX, mouseY, x, rowY, w, 22)) {
                bm.setPauseGameInSingleplayer(!bm.isPauseGameInSingleplayer());
                onSettingsChanged();
                return true;
            }
            return false;
        }
    }

    /**
     * Settings tab that turns the local web dashboard on and off.
     */
    public static class Web extends BaseTab {

        private static final int ROW_OFFSET = 12;
        private static final int ROW_HEIGHT = 20;

        public Web(ClientDialogSettings dialog, ClientGuiScreen parent) {
            super(dialog, parent);
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            graphics.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.settings.web_server_section").getString(), x, y, 0xFFFFFFFF, false);
            drawCheckbox(graphics, font, x, y + ROW_OFFSET, w, ROW_HEIGHT, mouseX, mouseY,
                    Component.translatable("gui.gtcalcboard.settings.enable_web_server").getString(),
                    CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get());
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h, int button) {
            if (isInsideRow(mouseX, mouseY, x, y + ROW_OFFSET, w, ROW_HEIGHT)) {
                toggleWebServer();
                return true;
            }
            return false;
        }

        private void toggleWebServer() {
            boolean wasEnabled = CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get();
            CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.set(!wasEnabled);
            CalcBoard.Config.SPEC.save();
            playClickSound();

            if (wasEnabled) {
                ClientWeb.getInstance().stop();
            } else {
                ClientWeb.getInstance().start();
                ClientWeb.SyncBus.publishCurrentBoard();
            }
        }
    }

    /**
     * Settings tab for customizing default and matched wire color palettes and previewing interpolation.
     */
    public static class Wires extends BaseTab {

        public Wires(ClientDialogSettings dialog, ClientGuiScreen parent) {
            super(dialog, parent);
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
            ApiStorage bm = ApiStorage.getInstance();
            graphics.drawString(font, "§a" + Component.translatable("gui.gtcalcboard.settings.wires_desc").getString(), x, y, 0xFFFFFFFF, false);

            int rowY = y + 18;

            // 1. Default Wire Color Palette
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.default_wire_color").getString(), x, rowY, 0xFFCCCCCC, false);
            rowY += 12;

            ApiModelTypes.WireColors curDef = bm.getWireColorPreset();
            ApiModelTypes.WireColors[] presets = ApiModelTypes.WireColors.values();
            int palX = x;
            int palSize = 18;
            for (ApiModelTypes.WireColors p : presets) {
                boolean isSel = (p == curDef);
                boolean hover = mouseX >= palX && mouseX <= palX + palSize && mouseY >= rowY && mouseY <= rowY + palSize;
                graphics.fill(palX, rowY, palX + palSize, rowY + palSize, p.getArgb());
                graphics.renderOutline(palX, rowY, palSize, palSize, isSel ? 0xFFFFFFFF : (hover ? 0xFFAAAAAA : 0xFF3D4B66));
                if (isSel) {
                    graphics.drawCenteredString(font, "✔", palX + palSize / 2, rowY + 5, 0xFF000000);
                }
                if (hover) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, p.getDisplayName(), mouseX, mouseY, parent.width, parent.height);
                }
                palX += palSize + 6;
            }

            rowY += palSize + 14;

            // 2. Matched / Dragging Wire Color Palette
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.matched_wire_color").getString(), x, rowY, 0xFFCCCCCC, false);
            rowY += 12;

            ApiModelTypes.WireColors curMatched = bm.getMatchedWireColorPreset();
            palX = x;
            for (ApiModelTypes.WireColors p : presets) {
                boolean isSel = (p == curMatched);
                boolean hover = mouseX >= palX && mouseX <= palX + palSize && mouseY >= rowY && mouseY <= rowY + palSize;
                graphics.fill(palX, rowY, palX + palSize, rowY + palSize, p.getArgb());
                graphics.renderOutline(palX, rowY, palSize, palSize, isSel ? 0xFFFFFFFF : (hover ? 0xFFAAAAAA : 0xFF3D4B66));
                if (isSel) {
                    graphics.drawCenteredString(font, "✔", palX + palSize / 2, rowY + 5, 0xFF000000);
                }
                if (hover) {
                    ClientRenderTooltips.Board.renderTooltip(graphics, font, p.getDisplayName(), mouseX, mouseY, parent.width, parent.height);
                }
                palX += palSize + 6;
            }

            rowY += palSize + 16;

            // 3. Live Wire Preview Box
            renderLiveWirePreview(graphics, font, x, rowY, w, curDef, curMatched);
        }

        private void renderLiveWirePreview(GuiGraphics graphics, Font font, int x, int rowY, int w,
                                           ApiModelTypes.WireColors curDef, ApiModelTypes.WireColors curMatched) {
            int previewH = 54;
            int previewW = w - 4;
            graphics.fill(x, rowY, x + previewW, rowY + previewH, 0xEE10131A);
            graphics.renderOutline(x, rowY, previewW, previewH, 0xFF2C394F);

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.settings.preview_label").getString(), x + 6, rowY + 4, 0xFF8899AA, false);

            int midColor = ClientGui.Colors.interpolateOklab(curDef.getArgb(), curMatched.getArgb(), 0.5f);
            float sectionW = (previewW - 20) / 3.0f;

            float wx1 = x + 10;
            float wy1 = rowY + 34;
            float wx2 = x + 10 + sectionW - 8;
            float wy2 = rowY + 20;
            ClientRender.Connections.renderBezier(graphics, wx1, wy1, wx2, wy2, curDef.getArgb(), 2.0f);
            graphics.drawCenteredString(font, "0%", (int) (wx1 + wx2) / 2, (int) Math.min(wy1, wy2) - 8, curDef.getArgb());

            float bx1 = x + 10 + sectionW + 4;
            float by1 = rowY + 34;
            float bx2 = x + 10 + 2 * sectionW - 4;
            float by2 = rowY + 20;
            ClientRender.Connections.renderBezier(graphics, bx1, by1, bx2, by2, midColor, 2.5f);
            graphics.drawCenteredString(font, "50%", (int) (bx1 + bx2) / 2, (int) Math.min(by1, by2) - 8, midColor);

            float mx1 = x + 10 + 2 * sectionW + 8;
            float my1 = rowY + 34;
            float mx2 = x + previewW - 10;
            float my2 = rowY + 20;
            ClientRender.Connections.renderBezier(graphics, mx1, my1, mx2, my2, curMatched.getArgb(), 2.5f);
            graphics.drawCenteredString(font, "100%", (int) (mx1 + mx2) / 2, (int) Math.min(my1, my2) - 8, curMatched.getArgb());

            int barX = x + 10;
            int barW = previewW - 20;
            int barY = rowY + previewH - 6;
            int[] lut = ClientGui.Colors.getWireColorLut(curDef.getArgb(), curMatched.getArgb());
            for (int i = 0; i < barW; i++) {
                int lutIdx = (i * (lut.length - 1)) / (barW - 1);
                graphics.fill(barX + i, barY, barX + i + 1, barY + 2, lut[lutIdx]);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int x, int y, int w, int h, int button) {
            ApiStorage bm = ApiStorage.getInstance();
            int rowY = y + 18 + 12;
            int palSize = 18;
            ApiModelTypes.WireColors[] presets = ApiModelTypes.WireColors.values();

            // Default Wire Palette
            int palX = x;
            for (ApiModelTypes.WireColors p : presets) {
                if (mouseX >= palX && mouseX <= palX + palSize && mouseY >= rowY && mouseY <= rowY + palSize) {
                    bm.setWireColorPreset(p);
                    onSettingsChanged();
                    return true;
                }
                palX += palSize + 6;
            }

            rowY += palSize + 14 + 12;

            // Matched Wire Palette
            palX = x;
            for (ApiModelTypes.WireColors p : presets) {
                if (mouseX >= palX && mouseX <= palX + palSize && mouseY >= rowY && mouseY <= rowY + palSize) {
                    bm.setMatchedWireColorPreset(p);
                    onSettingsChanged();
                    return true;
                }
                palX += palSize + 6;
            }

            return false;
        }
    }
}
