package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.CoreStorage;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.client.ClientGui.Theme;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import static com.gtceu.calcboard.core.CoreUtil.text;
/**
 * The folding panel on the left edge, under the top bar, with the tabs Overview, Pages and Favorites.
 * Folded it is a thin strip. {@link ClientGuiScreen#getCanvasLeft()} starts the board right of it.
 * The tabs' contents are {@link ClientGuiSummary}, {@link ClientGuiPages.Browser} and {@link ClientGuiWidgets.FavoritesDock}.
 */
public class ClientGuiDock {
    public enum Tab {
        OVERVIEW("gui.gtcalcboard.summary"), PAGES("gui.gtcalcboard.dock.pages"), FAVORITES("gui.gtcalcboard.favorites");
        final String key;
        Tab(String key) { this.key = key; }
    }

    private static final int MAX_W = 240;
    private static final int STRIP_W = 14;
    private static final int HEADER_H = 22;
    private final ClientGuiScreen screen;
    private final ClientDialog.Kit kit = new ClientDialog.Kit();
    private Tab tab;
    private Toggle folded = Toggle.OFF;
    /** Folded only to make room for the Details panel on a narrow window: unfolds again when it closes. */
    private Toggle foldedForDetails = Toggle.OFF;
    private Tab hoveredTab;

    public ClientGuiDock(ClientGuiScreen screen) {
        this.screen = screen;
        CoreStorage storage = CoreStorage.getInstance();
        this.folded = storage.isSummaryOverlayCollapsed() ? Toggle.ON : Toggle.OFF;
        this.tab = Tab.OVERVIEW;
        for (Tab t : tabs()) if (t.name().equals(storage.getDockTab())) tab = t;
    }

    // ---------------------------------------------------------------- state
    public Tab tab() { return tab; }
    public boolean isFolded() { return folded == Toggle.ON; }
    /** Open on this tab. */
    public boolean shows(Tab t) { return folded == Toggle.OFF && tab == t; }

    private List<Tab> tabs() {
        List<Tab> list = new ArrayList<>(List.of(Tab.OVERVIEW, Tab.PAGES));
        if (screen.favoritesDockWidget.available()) list.add(Tab.FAVORITES);
        return list;
    }

    public void setFolded(Toggle folded) {
        if (this.folded == folded) return;
        if (folded == Toggle.ON) leave(tab);
        this.folded = folded;
        CoreStorage.getInstance().setSummaryOverlayCollapsed(folded);
        if (folded == Toggle.OFF) enter(tab);
    }

    /** Unfolds the dock on this tab. */
    public void show(Tab t) {
        foldedForDetails = Toggle.OFF;
        if (t != tab && folded == Toggle.OFF) leave(tab);
        boolean changed = t != tab || folded == Toggle.ON;
        tab = t;
        CoreStorage.getInstance().setDockTab(t.name());
        if (folded == Toggle.ON) {
            folded = Toggle.OFF;
            CoreStorage.getInstance().setSummaryOverlayCollapsed(Toggle.OFF);
        }
        if (changed) enter(t);
    }

    /** Tab key: the Pages tab, or back to the Overview when it already shows. */
    public void togglePages() { show(shows(Tab.PAGES) ? Tab.OVERVIEW : Tab.PAGES); }

    /** A click on the open tab folds the dock; a click on another one switches to it. */
    private void clickTab(Tab t) {
        if (tab == t) {
            foldedForDetails = Toggle.OFF;
            setFolded(Toggle.ON);
        }
        else { show(t); }
    }

    private void enter(Tab t) { if (t == Tab.PAGES) ClientTutorial.INSTANCE.onPagesTabOpened(); }

    private void leave(Tab t) {
        if (t == Tab.PAGES) screen.pageBrowserDrawer.onHidden();
        if (t == Tab.FAVORITES) screen.favoritesDockWidget.onHidden();
        if (t == Tab.OVERVIEW) screen.summaryOverlay.clearHover();
    }

    public void onDetailsOpened() {
        if (screen.width < 760 && folded == Toggle.OFF) {
            setFolded(Toggle.ON);
            foldedForDetails = Toggle.ON;
        }
    }

    public void onDetailsClosed() {
        if (foldedForDetails == Toggle.ON) setFolded(Toggle.OFF);
        foldedForDetails = Toggle.OFF;
    }

    // ---------------------------------------------------------------- geometry
    public int top() { return screen.getHeaderBottomY(); }
    public int bottom() { return screen.height - ClientGuiWidgets.StatusBar.BAR_HEIGHT; }
    /** Width when open. */
    public int width() { return Math.min(MAX_W, Math.max(160, screen.width / 3)); }
    /** How much of the left edge the dock covers, open or folded. */
    public int reservedWidth() { return folded == Toggle.ON ? STRIP_W : width(); }
    /** Where the open tab's content starts, under the tab buttons. */
    public int contentTop() { return top() + HEADER_H; }
    public boolean isMouseOver(double mouseX, double mouseY) { return mouseX >= 0 && mouseX <= reservedWidth() && mouseY >= top() && mouseY <= bottom(); }

    // ---------------------------------------------------------------- drawing
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        kit.begin(graphics, mouseX, mouseY);
        hoveredTab = null;
        graphics.pose().pushPose();
        RenderSystem.disableDepthTest();
        int top = top();
        int bottom = bottom();
        if (folded == Toggle.ON) {
            screen.summaryOverlay.clearHover();
            boolean hover = kit.hit(0, top, STRIP_W, bottom - top, () -> setFolded(Toggle.OFF));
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
            if (kit.tab(label(t), x, top + 4, tw, 14, t == tab ? Toggle.ON : Toggle.OFF, () -> clickTab(t))) hoveredTab = t;
            x += tw + gap;
        }
    }

    private String label(Tab t) {
        String text = text(t.key);
        int selected = screen.selectionModel.selectedNodeIds.size();
        return t == Tab.OVERVIEW && selected > 0 ? text + " (" + selected + ")" : text;
    }

    /** Draws the dock's tooltips. True when the mouse is on the dock, so the board shows none. */
    public boolean renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.renderTooltips(graphics, font, mouseX, mouseY)) return true;
        if (!isMouseOver(mouseX, mouseY)) return false;
        if (folded == Toggle.ON) { ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.dock.unfold_hint"), mouseX, mouseY); }
        else if (hoveredTab == tab) { ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable("gui.gtcalcboard.dock.fold_hint"), mouseX, mouseY); }
        else if (tab == Tab.OVERVIEW) { screen.summaryOverlay.renderTooltips(graphics, font, mouseX, mouseY); }
        else if (tab == Tab.PAGES) { screen.pageBrowserDrawer.renderTooltips(graphics, font, mouseX, mouseY); }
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

    public boolean mouseReleased(double mouseX, double mouseY, int button) { return (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseReleased(mouseX, mouseY, button)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseReleased(mouseX, mouseY, button)); }
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) { return (shows(Tab.PAGES) && screen.pageBrowserDrawer.mouseDragged(mouseX, mouseY, button, dragX, dragY)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseDragged(mouseX, mouseY, button, dragX, dragY)); }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (shows(Tab.FAVORITES) && screen.favoritesDockWidget.mouseScrolled(mouseX, mouseY, delta)) return true;
        if (!isMouseOver(mouseX, mouseY)) return false;
        if (shows(Tab.PAGES)) screen.pageBrowserDrawer.mouseScrolled(mouseX, mouseY, delta);
        if (shows(Tab.OVERVIEW)) screen.summaryOverlay.mouseScrolled(mouseX, mouseY, delta);
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) { return (shows(Tab.PAGES) && screen.pageBrowserDrawer.keyPressed(keyCode, scanCode, modifiers)) || (shows(Tab.FAVORITES) && screen.favoritesDockWidget.keyPressed(keyCode, scanCode, modifiers)); }
    public boolean charTyped(char codePoint, int modifiers) { return shows(Tab.PAGES) && screen.pageBrowserDrawer.charTyped(codePoint, modifiers); }
    /** The Pages tab's search or name box while it has the keyboard, else null. */
    public EditBox getFocusedEditBox() { return shows(Tab.PAGES) ? screen.pageBrowserDrawer.getFocusedEditBox() : null; }
    public void tick() { if (shows(Tab.PAGES)) screen.pageBrowserDrawer.tick(); }

    // ---------------------------------------------------------------- shared parts for the dock's tabs
    /** A text box to draw with {@link #field}. */
    static EditBox newField(Component hint, int maxLength) {
        EditBox box = new EditBox(Minecraft.getInstance().font, 0, 0, 100, 10, hint);
        box.setHint(hint);
        box.setMaxLength(maxLength);
        return box;
    }

    /** Draws a text box in the board's colours instead of the game's black one, and moves it there. */
    static void field(GuiGraphics graphics, EditBox box, int x, int y, int w, int h, int mouseX, int mouseY, float partialTicks) {
        graphics.fill(x, y, x + w, y + h, Theme.SLOT);
        graphics.renderOutline(x, y, w, h, box.isFocused() ? Theme.HOVER_LINE : Theme.SLOT_LINE);
        box.setBordered(false);
        box.setTextColor(Theme.TEXT);
        box.setX(x + 4);
        box.setY(y + (h - 8) / 2);
        box.setWidth(w - 8);
        box.render(graphics, mouseX, mouseY, partialTicks);
    }
}
