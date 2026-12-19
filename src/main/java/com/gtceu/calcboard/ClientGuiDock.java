package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientGui.Theme;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * The folding panel on the left edge, under the top bar, with the tabs Overview, Pages and Favorites.
 * Folded it is a thin strip. {@link ClientGuiScreen#getCanvasLeft()} starts the board right of it.
 * The tabs' contents are {@link ClientGuiSummary}, {@link ClientGuiPages.Browser} and {@link ClientGuiWidgets.FavoritesDock}.
 */
public class ClientGuiDock {
    public enum Tab {
        OVERVIEW("gui.gtcalcboard.summary"), PAGES("gui.gtcalcboard.dock.pages"), FAVORITES("gui.gtcalcboard.favorites");

        final String key;

        Tab(String key) {
            this.key = key;
        }
    }

    private static final int MAX_W = 240;
    private static final int STRIP_W = 14;
    private static final int HEADER_H = 22;

    private final ClientGuiScreen screen;
    private final ClientDialog.Kit kit = new ClientDialog.Kit();
    private Tab tab;
    private boolean folded;
    /** Folded only to make room for the Details panel on a narrow window: unfolds again when it closes. */
    private boolean foldedForDetails;
    private Tab hoveredTab;

    public ClientGuiDock(ClientGuiScreen screen) {
        this.screen = screen;
        CoreStorage storage = CoreStorage.getInstance();
        this.folded = storage.isSummaryOverlayCollapsed();
        this.tab = Tab.OVERVIEW;
        for (Tab t : tabs()) if (t.name().equals(storage.getDockTab())) tab = t;
    }

    // ---------------------------------------------------------------- state

    public Tab tab() {
        return tab;
    }

    public boolean isFolded() {
        return folded;
    }

    /** Open on this tab. */
    public boolean shows(Tab t) {
        return !folded && tab == t;
    }

    private List<Tab> tabs() {
        List<Tab> list = new ArrayList<>(List.of(Tab.OVERVIEW, Tab.PAGES));
        if (screen.favoritesDockWidget.available()) list.add(Tab.FAVORITES);
        return list;
    }

    public void setFolded(boolean folded) {
        if (this.folded == folded) return;
        if (folded) leave(tab);
        this.folded = folded;
        CoreStorage.getInstance().setSummaryOverlayCollapsed(folded);
        if (!folded) enter(tab);
    }

    /** Unfolds the dock on this tab. */
    public void show(Tab t) {
        foldedForDetails = false;
        if (t != tab && !folded) leave(tab);
        boolean changed = t != tab || folded;
        tab = t;
        CoreStorage.getInstance().setDockTab(t.name());
        if (folded) {
            folded = false;
            CoreStorage.getInstance().setSummaryOverlayCollapsed(false);
        }
        if (changed) enter(t);
    }

    /** Tab key: the Pages tab, or back to the Overview when it already shows. */
    public void togglePages() {
        show(shows(Tab.PAGES) ? Tab.OVERVIEW : Tab.PAGES);
    }

    /** A click on the open tab folds the dock; a click on another one switches to it. */
    private void clickTab(Tab t) {
        if (tab == t) {
            foldedForDetails = false;
            setFolded(true);
        } else {
            show(t);
        }
    }

    private void enter(Tab t) {
        if (t == Tab.PAGES) ClientTutorial.INSTANCE.onPagesTabOpened();
    }

    private void leave(Tab t) {
        if (t == Tab.PAGES) screen.pageBrowserDrawer.onHidden();
        if (t == Tab.FAVORITES) screen.favoritesDockWidget.onHidden();
        if (t == Tab.OVERVIEW) screen.summaryOverlay.clearHover();
    }

    public void onDetailsOpened() {
        if (screen.width < 760 && !folded) {
            setFolded(true);
            foldedForDetails = true;
        }
    }

    public void onDetailsClosed() {
        if (foldedForDetails) setFolded(false);
        foldedForDetails = false;
    }

    // ---------------------------------------------------------------- geometry

    public int top() {
        return screen.getHeaderBottomY();
    }

    public int bottom() {
        return screen.height - ClientGuiWidgets.StatusBar.BAR_HEIGHT;
    }

    /** Width when open. */
    public int width() {
        return Math.min(MAX_W, Math.max(160, screen.width / 3));
    }

    /** How much of the left edge the dock covers, open or folded. */
    public int reservedWidth() {
        return folded ? STRIP_W : width();
    }

    /** Where the open tab's content starts, under the tab buttons. */
    public int contentTop() {
        return top() + HEADER_H;
    }

    public boolean isMouseOver(double mouseX, double mouseY) {
        return mouseX >= 0 && mouseX <= reservedWidth() && mouseY >= top() && mouseY <= bottom();
    }

    // ---------------------------------------------------------------- drawing

    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        kit.begin(graphics, mouseX, mouseY);
        hoveredTab = null;
        graphics.pose().pushPose();
        RenderSystem.disableDepthTest();
        int top = top();
        int bottom = bottom();

        if (folded) {
            screen.summaryOverlay.clearHover();
            boolean hover = kit.hit(0, top, STRIP_W, bottom - top, () -> setFolded(false));
            graphics.fill(0, top, STRIP_W, bottom, hover ? Theme.ROW_HOVER : Theme.PANEL);
            graphics.fill(STRIP_W - 1, top, STRIP_W, bottom, Theme.LINE);
            graphics.drawString(kit.font, "»", 4, top + 8, hover ? Theme.TEXT : Theme.MUTED, false);
            graphics.pose().popPose();
            return;
        }

        int w = width();
        graphics.fill(0, top, w, bottom, Theme.PANEL);
        graphics.fill(w - 1, top, w, bottom, Theme.LINE);
        renderTabs(w, top);
        graphics.fill(0, top + HEADER_H - 1, w - 1, top + HEADER_H, Theme.LINE);

        int contentTop = contentTop();
        switch (tab) {
            case OVERVIEW -> screen.summaryOverlay.render(graphics, 0, contentTop, w - 1, bottom, screen.getActiveSummary(), mouseX, mouseY);
            case PAGES -> screen.pageBrowserDrawer.render(graphics, 0, contentTop, w - 1, bottom, mouseX, mouseY, partialTicks);
            case FAVORITES -> screen.favoritesDockWidget.render(graphics, mouseX, mouseY, partialTicks);
        }
        if (tab != Tab.OVERVIEW) screen.summaryOverlay.clearHover();
        graphics.pose().popPose();
    }

    /** The tab buttons share the header; each gets its word plus an even part of the space left. */
    private void renderTabs(int w, int top) {
        List<Tab> tabs = tabs();
        int gap = 3;
        int room = w - 8 - gap * (tabs.size() - 1);
        int textW = 0;
        for (Tab t : tabs) textW += kit.font.width(label(t));
        int extra = Math.max(0, (room - textW) / tabs.size());
        int x = 4;
        for (int i = 0; i < tabs.size(); i++) {
            Tab t = tabs.get(i);
            int tw = i == tabs.size() - 1 ? w - 4 - x : kit.font.width(label(t)) + extra;
            if (kit.tab(label(t), x, top + 4, tw, 14, t == tab, () -> clickTab(t))) hoveredTab = t;
            x += tw + gap;
        }
    }

    private String label(Tab t) {
        String text = Component.translatable(t.key).getString();
        int selected = screen.selectionModel.selectedNodeIds.size();
        return t == Tab.OVERVIEW && selected > 0 ? text + " (" + selected + ")" : text;
    }

    /** Draws the dock's tooltips. Returns true when the mouse is on the dock or something it opened, so the board shows none. */
    public boolean renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.renderTooltips(graphics, font, mouseX, mouseY)) return true;
        if (!isMouseOver(mouseX, mouseY)) return false;
        if (folded) {
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.dock.unfold_hint"), mouseX, mouseY);
        } else if (hoveredTab == tab) {
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.dock.fold_hint"), mouseX, mouseY);
        } else if (tab == Tab.OVERVIEW) {
            screen.summaryOverlay.renderTooltips(graphics, font, mouseX, mouseY);
        } else if (tab == Tab.PAGES) {
            screen.pageBrowserDrawer.renderTooltips(graphics, font, mouseX, mouseY);
        }
        return true;
    }

    // ---------------------------------------------------------------- input

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseClicked(mouseX, mouseY, button)) return true;
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseClicked(mouseX, mouseY, button)) return true;
        if (!isMouseOver(mouseX, mouseY)) return false;
        if (button == 0 && kit.click(mouseX, mouseY)) return true;
        if (shows(Tab.OVERVIEW)) screen.summaryOverlay.mouseClicked(mouseX, mouseY, button);
        return true; // the rest of the dock swallows clicks, so they don't reach the board
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseReleased(mouseX, mouseY, button))
                || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseReleased(mouseX, mouseY, button));
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseDragged(mouseX, mouseY, button, dragX, dragY))
                || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseDragged(mouseX, mouseY, button, dragX, dragY));
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseScrolled(mouseX, mouseY, delta)) return true;
        if (!isMouseOver(mouseX, mouseY)) return false;
        if (shows(Tab.PAGES)) screen.pageBrowserDrawer.mouseScrolled(mouseX, mouseY, delta);
        if (shows(Tab.OVERVIEW)) screen.summaryOverlay.mouseScrolled(mouseX, mouseY, delta);
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return (shows(Tab.PAGES) && screen.pageBrowserDrawer.keyPressed(keyCode, scanCode, modifiers))
                || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.keyPressed(keyCode, scanCode, modifiers));
    }

    public boolean charTyped(char codePoint, int modifiers) {
        return shows(Tab.PAGES) && screen.pageBrowserDrawer.charTyped(codePoint, modifiers);
    }

    /** The Pages tab's search or name box while it has the keyboard, else null. */
    public EditBox getFocusedEditBox() {
        return shows(Tab.PAGES) ? screen.pageBrowserDrawer.getFocusedEditBox() : null;
    }

    public void tick() {
        if (shows(Tab.PAGES)) screen.pageBrowserDrawer.tick();
    }

    // ---------------------------------------------------------------- shared parts for the dock's tabs

    /** A text box without the game's own border, to sit inside {@link #field}. */
    static EditBox newField(Component hint, int maxLength) {
        EditBox box = new EditBox(Minecraft.getInstance().font, 0, 0, 100, 10, hint);
        box.setBordered(false);
        box.setTextColor(Theme.TEXT);
        box.setHint(hint);
        box.setMaxLength(maxLength);
        return box;
    }

    /** Draws a text box made by {@link #newField} in the board's colours, and moves it there. */
    static void field(GuiGraphics graphics, EditBox box, int x, int y, int w, int h, int mouseX, int mouseY, float partialTicks) {
        graphics.fill(x, y, x + w, y + h, Theme.SLOT);
        graphics.renderOutline(x, y, w, h, box.isFocused() ? Theme.HOVER_LINE : Theme.SLOT_LINE);
        box.setX(x + 4);
        box.setY(y + (h - 8) / 2);
        box.setWidth(w - 8);
        box.render(graphics, mouseX, mouseY, partialTicks);
    }

    /** A small right-click menu of words. Red rows are for deleting. It opens at the mouse and stays inside the given right and bottom edges. */
    static final class Menu {
        private static final int ROW_H = 14;

        private record Item(String label, boolean danger, Runnable action) {}

        private final List<Item> items = new ArrayList<>();
        private int x, y, w;
        boolean open;

        Menu clear() {
            items.clear();
            open = false;
            return this;
        }

        Menu add(String label, Runnable action) {
            items.add(new Item(label, false, action));
            return this;
        }

        Menu addDanger(String label, Runnable action) {
            items.add(new Item(label, true, action));
            return this;
        }

        void openAt(double mouseX, double mouseY, int left, int right, int bottom) {
            Font font = Minecraft.getInstance().font;
            w = 100;
            for (Item it : items) w = Math.max(w, font.width(it.label()) + 16);
            x = Math.max(left, Math.min((int) mouseX, right - w));
            y = Math.min((int) mouseY, bottom - height());
            open = !items.isEmpty();
        }

        private int height() {
            return items.size() * ROW_H + 4;
        }

        private int rowAt(double mouseX, double mouseY) {
            if (mouseX < x || mouseX > x + w || mouseY < y + 2) return -1;
            int row = (int) (mouseY - y - 2) / ROW_H;
            return row < items.size() ? row : -1;
        }

        void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
            if (!open) return;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 420.0f);
            graphics.fill(x, y, x + w, y + height(), Theme.PANEL);
            graphics.renderOutline(x, y, w, height(), Theme.CARD_LINE);
            int hovered = rowAt(mouseX, mouseY);
            for (int i = 0; i < items.size(); i++) {
                Item it = items.get(i);
                int ry = y + 2 + i * ROW_H;
                if (i == hovered) Theme.hoverBox(graphics, x + 2, ry, w - 4, ROW_H);
                int color = it.danger() ? Theme.PROBLEM : i == hovered ? Theme.TEXT : Theme.MUTED;
                graphics.drawString(font, it.label(), x + 6, ry + 3, color, false);
            }
            graphics.pose().popPose();
        }

        /** While open it takes every click: a row runs, anything else just closes the menu. */
        boolean mouseClicked(double mouseX, double mouseY) {
            if (!open) return false;
            int row = rowAt(mouseX, mouseY);
            open = false;
            if (row >= 0) {
                ClientDialog.clickSound(1.0F);
                items.get(row).action().run();
            }
            return true;
        }
    }
}
