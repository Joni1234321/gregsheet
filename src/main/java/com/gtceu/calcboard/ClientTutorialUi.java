package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

public final class ClientTutorialUi {
    private ClientTutorialUi() {}

    /** Draws text wrapped to a width, at most {@code max} lines. */
    private static void wrapped(Kit k, Component text, int x, int y, int width, int lineH, int max, int color) {
        List<FormattedCharSequence> lines = k.font.split(text, width);
        for (int i = 0; i < Math.min(max, lines.size()); i++) {
            k.g.drawString(k.font, lines.get(i), x, y + i * lineH, color, false);
        }
    }

    /**
     * A centred pop-up that shrinks to fit a small window.
     * Welcome and Launcher are made before the screen exists, and get it through the screen field.
     */
    abstract static class Fitted extends ClientDialog.Popup {
        public ClientGuiScreen screen;
        private final int maxW, maxH;

        Fitted(ClientGuiScreen screen, int maxW, int maxH) {
            super(screen, maxW, maxH);
            this.screen = screen;
            this.maxW = maxW;
            this.maxH = maxH;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            w = Math.min(maxW, screen.width - 24);
            h = Math.min(maxH, screen.height - 24);
            super.renderModal(context);
        }

        @Override protected int x() { return (screen.width - w) / 2; }
        @Override protected int y() { return (screen.height - h) / 2; }
    }

    /** The tutorial card at the bottom of the board, with its Back, Skip and Next buttons. */
    public static class Overlay {
        private static final Kit KIT = new Kit();

        public static void render(GuiGraphics graphics, Font font, ClientGuiScreen screen, int screenW, int screenH, int mouseX, int mouseY) {
            ClientTutorial mgr = ClientTutorial.INSTANCE;
            if (!mgr.active) return;
            Kit k = KIT.begin(graphics, mouseX, mouseY);
            boolean completed = mgr.currentStep == ClientTutorial.Step.COMPLETED;
            boolean done = mgr.stepActionCompleted;
            boolean hasPrev = !completed && mgr.hasPreviousStep();

            String nextText = text(completed ? "gui.gtcalcboard.tutorial.finish"
                    : done ? "gui.gtcalcboard.tutorial.continue_btn" : "gui.gtcalcboard.tutorial.next");
            String skipText = text("gui.gtcalcboard.tutorial.skip");
            String prevText = text("gui.gtcalcboard.tutorial.prev");
            int nextW = Math.max(64, font.width(nextText) + 16);
            int skipW = Math.max(54, font.width(skipText) + 16);
            int prevW = Math.max(54, font.width(prevText) + 16);
            int w = Math.min(620, screenW - 32);
            int textW = Math.max(160, w - nextW - (completed ? 0 : skipW + 6) - (hasPrev ? prevW + 6 : 0) - 24);

            String[] card = titleAndText(mgr);
            List<FormattedCharSequence> lines = font.split(Component.literal(card[1]), textW);
            int h = Math.max(72, 32 + lines.size() * 11);
            int x = (screenW - w) / 2, y = screenH - h - 12;
            k.box(x, y, w, h, Theme.PANEL, done ? ClientTutorial.getGlowBorderColor(Theme.POWER) : Theme.POWER);
            k.text(card[0], x + 10, y + 8, Theme.POWER);
            for (int i = 0; i < lines.size(); i++) {
                graphics.drawString(font, lines.get(i), x + 10, y + 22 + i * 11, done ? Theme.TEXT : Theme.MUTED, false);
            }

            int btnY = y + h - 26, nextX = x + w - nextW - 10, skipX = nextX - skipW - 6;
            k.button(nextText, nextX, btnY, nextW, 18, completed || done ? Kit.Style.PRIMARY : Kit.Style.NORMAL,
                    completed ? mgr::stopTutorial : mgr::nextStep);
            if (!completed) k.button(skipText, skipX, btnY, skipW, 18, mgr::stopTutorial);
            if (hasPrev) k.button(prevText, skipX - prevW - 6, btnY, prevW, 18, mgr::previousStep);
        }

        public static boolean mouseClicked(ClientGuiScreen screen, int screenW, int screenH, double mouseX, double mouseY, int button) {
            return ClientTutorial.INSTANCE.active && button == 0 && KIT.click(mouseX, mouseY);
        }

        /** The card's title, with progress such as "Fast Track 2/4", "Chapter - 1/4" or "Step 3/13", and its text. */
        private static String[] titleAndText(ClientTutorial mgr) {
            ClientTutorial.Step step = mgr.currentStep;
            if (step == ClientTutorial.Step.COMPLETED) {
                return new String[]{"★ " + text("gui.gtcalcboard.tutorial.completed_tag") + " " + text("gui.gtcalcboard.tutorial.completed_title"),
                        text("gui.gtcalcboard.tutorial.completed_desc")};
            }

            String progress, title, desc, result;
            List<ClientTutorial.StepDef> defs = null;
            int index = 0;
            String label = null;
            if (mgr.isFastTrackActive()) {
                defs = ClientTutorialTracks.INSTANCE.fastTrackSteps;
                index = mgr.fastTrackStepIndex;
                label = text("gui.gtcalcboard.tutorial.fast_track.tag") + " ";
            } else if (mgr.isChapterActive()) {
                defs = ClientTutorialTracks.INSTANCE.getChapterSteps(mgr.activeChapterId);
                index = mgr.activeChapterStepIndex;
                var ch = mgr.getActiveChapter();
                label = (ch != null ? ch.title().getString() : "Academy") + " - ";
            }
            if (defs != null) {
                int stepNum = Math.min(index + 1, defs.size());
                ClientTutorial.StepDef def = defs.get(stepNum - 1);
                progress = label + stepNum + "/" + defs.size();
                title = def.getTitle().getString();
                desc = def.getDescription().getString();
                result = def.getResultDescription().getString();
            } else {
                progress = "Step " + step.stepNumber + "/" + (ClientTutorial.Step.values().length - 1);
                title = text(step.getTitleKey());
                desc = text(step.getDescKey());
                result = text(step.getResultKey());
            }

            if (!mgr.stepActionCompleted) return new String[]{"▶ [" + progress + "] " + title, desc};
            return new String[]{text("gui.gtcalcboard.tutorial.action_completed_tag") + " [" + progress + "] " + title,
                    mgr.stepResultDescKey != null ? text(mgr.stepResultDescKey) : result};
        }
    }

    /** Shown the first time the board is opened: start the fast track or skip. */
    public static class Welcome extends Fitted {
        public Welcome() {
            super(null, 380, 180);
        }

        public void show() {
            visible = true;
        }

        public void hide() {
            visible = false;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.g.fill(0, 0, k.g.guiWidth(), k.g.guiHeight(), 0xAA000000);
            k.box(x, y, w, h, Theme.PANEL, Theme.POWER);
            List<FormattedCharSequence> title = k.font.split(Component.literal("▶ " + text("gui.gtcalcboard.welcome.title")), w - 24);
            for (int i = 0; i < title.size(); i++) {
                k.g.drawString(k.font, title.get(i), x + 12, y + 12 + i * 11, Theme.POWER, false);
            }
            wrapped(k, Component.literal(text("gui.gtcalcboard.welcome.desc")), x + 12, y + 14 + title.size() * 11, w - 24, 11, 5, Theme.MUTED);

            int btnW = (w - 32) / 2, btnY = y + h - 32;
            k.button(text("gui.gtcalcboard.welcome.skip"), x + 12, btnY, btnW, 22, this::hide);
            k.button(text("gui.gtcalcboard.welcome.start"), x + w - btnW - 12, btnY, btnW, 22, Kit.Style.PRIMARY, () -> {
                hide();
                ClientTutorial.INSTANCE.startFastTrack(screen);
            });
        }
    }

    /** Asks before leaving the tutorial page, to switch to another page or make a new one. */
    public static class ExitConfirm extends Fitted {
        /** The open page to go to, or -1 to make a new page. */
        private int targetPageIndex = -1;

        public ExitConfirm(ClientGuiScreen parent) {
            super(parent, 340, 115);
        }

        public void openForSwitch(int targetPageIndex) {
            this.targetPageIndex = targetPageIndex;
            visible = true;
        }

        public void openForCreateNewPage() {
            openForSwitch(-1);
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, text("gui.gtcalcboard.tutorial.exit_dialog.title"));
            wrapped(k, Component.literal(text("gui.gtcalcboard.tutorial.exit_dialog.desc").replace("\\n", "\n")), x + 12, y + 28, w - 24, 11, 4, Theme.MUTED);
            int btnW = (w - 32) / 2, btnY = y + h - 30;
            k.button(text("gui.gtcalcboard.tutorial.exit_dialog.cancel"), x + 12, btnY, btnW, 20, this::close);
            k.button(text("gui.gtcalcboard.tutorial.exit_dialog.confirm"), x + w - btnW - 12, btnY, btnW, 20, Kit.Style.DANGER, this::exitAndSwitch);
        }

        private void exitAndSwitch() {
            ClientTutorial.INSTANCE.stopTutorial();
            CoreStoragePages pages = CoreStorage.getInstance().pageManager;
            if (targetPageIndex < 0) {
                pages.addPage("Page " + (pages.getPages().size() + 1));
                screen.rebuildWidgets();
            } else if (targetPageIndex < pages.getOpenPages().size()) {
                screen.openPage(pages.getOpenPages().get(targetPageIndex).id);
            }
            close();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_OUT, 1.0F));
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) exitAndSwitch();
            return true;
        }
    }

    /** Picks the fast track or one of the academy chapters. */
    public static class Launcher extends Fitted {
        public Launcher() {
            super(null, 500, 320);
        }

        public void open() {
            visible = true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, text("gui.gtcalcboard.tutorial.launcher.title"));
            k.closeBox(x + w - 18, y + 3, this::close);

            // Fast track card: a click anywhere on it starts
            int cx = x + 12, cw = w - 24, cy = y + 30;
            boolean fastHover = k.hit(cx, cy, cw, 58, () -> {
                close();
                ClientTutorial.INSTANCE.startFastTrack(screen);
            });
            k.box(cx, cy, cw, 58, fastHover ? Theme.ROW_HOVER : Theme.CARD, fastHover ? Theme.TEXT : Theme.POWER);
            k.text("⚡ " + text("gui.gtcalcboard.tutorial.fast_track.title"), cx + 8, cy + 8, Theme.POWER);
            wrapped(k, Component.literal(text("gui.gtcalcboard.tutorial.fast_track.desc")), cx + 8, cy + 24, cw - 110, 11, 2, Theme.MUTED);
            k.button("▶ " + text("gui.gtcalcboard.tutorial.launcher.start"), cx + cw - 94, cy + 19, 86, 20, Kit.Style.PRIMARY, null);

            // Chapter cards, two to a row; a click anywhere on one starts it
            int gridY = y + 104, cardW = (cw - 8) / 2;
            k.g.drawCenteredString(k.font, "── " + text("gui.gtcalcboard.tutorial.launcher.academy_header") + " ──", cx + cw / 2, gridY, Theme.FAINT);
            List<ClientTutorial.Chapter> chapters = ClientTutorialTracks.INSTANCE.getChapters();
            for (int i = 0; i < Math.min(4, chapters.size()); i++) {
                ClientTutorial.Chapter ch = chapters.get(i);
                int px = cx + (i % 2) * (cardW + 8), py = gridY + 14 + (i / 2) * 74;
                boolean hover = k.hit(px, py, cardW, 68, () -> {
                    close();
                    ClientTutorial.INSTANCE.startChapter(screen, ch.id());
                });
                k.box(px, py, cardW, 68, Theme.CARD, hover ? Theme.HOVER_LINE : Theme.CARD_LINE);
                k.g.drawString(k.font, ch.title(), px + 6, py + 6, Theme.TEXT, false);
                wrapped(k, ch.description(), px + 6, py + 19, cardW - 12, 10, 2, Theme.MUTED);
                k.button(text("gui.gtcalcboard.tutorial.launcher.practice"), px + cardW - 74, py + 46, 68, 16, null);
            }

            // Footer: hint toggle and hotkey list button
            int fy = y + h - 28;
            ClientTutorial.Nudges nudges = ClientTutorial.Nudges.INSTANCE;
            k.checkbox(text("gui.gtcalcboard.tutorial.launcher.enable_nudges"), cx - 4, fy, 164, 16, nudges.nudgesEnabled,
                    () -> nudges.setNudgesEnabled(!nudges.nudgesEnabled));
            k.button(text("gui.gtcalcboard.tutorial.launcher.view_hotkeys"), cx + cw - 124, fy, 124, 16, screen.hotkeyHudWidget::toggle);
        }
    }

    /** The in-game guide: topics on the left, scrollable text on the right. */
    public static class Guide extends Fitted {
        private static final int SIDEBAR_WIDTH = 145;

        private int activeCategoryIndex = 0;
        private int scrollOffset = 0;

        /** Lang keys are gui.gtcalcboard.guide.cat_NAME, NAME_title and NAME_desc. */
        public enum GuideCategory {
            BASICS, SEARCH, WIRING, MASTER, MODULE, PAGES, SHORTCUTS;

            private String lang(String prefix, String suffix) {
                return ClientDialog.text("gui.gtcalcboard.guide." + prefix + name().toLowerCase(java.util.Locale.ROOT) + suffix);
            }
        }

        public Guide(ClientGuiScreen parent) {
            super(parent, 500, 280);
        }

        public void open() {
            visible = true;
            scrollOffset = 0;
        }

        public void openCategory(GuideCategory category) {
            activeCategoryIndex = category.ordinal();
            open();
        }

        private void select(int index) {
            activeCategoryIndex = index;
            scrollOffset = 0;
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, "? " + text("gui.gtcalcboard.guide.modal_title"));
            k.closeBox(x + w - 18, y + 3, this::close);
            String tutText = "▶ " + text("gui.gtcalcboard.tutorial_btn");
            int tutW = k.font.width(tutText) + 10;
            k.button(tutText, x + w - 24 - tutW, y + 2, tutW, 16, Kit.Style.PRIMARY, () -> {
                close();
                ClientTutorial.INSTANCE.startTutorial(screen);
            });

            GuideCategory[] categories = GuideCategory.values();
            for (int i = 0; i < categories.length; i++) {
                int tabY = y + 28 + i * 30, index = i;
                boolean selected = i == activeCategoryIndex;
                k.row(x + 6, tabY, SIDEBAR_WIDTH, 27, selected, () -> select(index));
                // A tab name may have a second line after "|"
                String[] parts = categories[i].lang("cat_", "").split("\\|", 2);
                k.text(parts[0], x + 14, tabY + (parts.length > 1 ? 4 : 9), selected ? Theme.SELECTED : Theme.TEXT);
                if (parts.length > 1) k.text(parts[1], x + 14, tabY + 15, Theme.MUTED);
            }
            k.g.fill(x + SIDEBAR_WIDTH + 10, y + 28, x + SIDEBAR_WIDTH + 11, y + h - 6, Theme.LINE);

            int contentX = x + SIDEBAR_WIDTH + 18, contentY = y + 32;
            int contentW = w - SIDEBAR_WIDTH - 28, contentH = h - 40;
            k.box(contentX - 4, contentY - 4, contentW + 8, contentH + 8, Theme.SLOT, Theme.SLOT_LINE);
            ClientGui.Scissor.enableScissor(k.g, contentX - 2, contentY - 2, contentX + contentW + 2, contentY + contentH + 2);

            GuideCategory active = categories[activeCategoryIndex];
            int renderY = contentY - scrollOffset;
            k.text(active.lang("", "_title"), contentX, renderY, Theme.SELECTED);
            k.g.fill(contentX, renderY + 12, contentX + contentW - 10, renderY + 13, Theme.LINE);
            renderY += 20;

            // "###" starts a heading, ">" a green tip box, a blank line adds a gap
            for (String rawLine : active.lang("", "_desc").split("\n")) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    renderY += 6;
                } else if (line.startsWith("###")) {
                    k.text(line.substring(3).trim(), contentX, renderY + 4, Theme.INPUT);
                    renderY += 16;
                } else if (line.startsWith(">")) {
                    var tipLines = k.font.split(Component.literal(line.substring(1).trim()), contentW - 20);
                    int boxH = tipLines.size() * 10 + 8;
                    k.box(contentX, renderY, contentW - 8, boxH, Theme.CARD, Theme.CARD_LINE);
                    k.g.fill(contentX, renderY, contentX + 3, renderY + boxH, Theme.POWER);
                    for (int i = 0; i < tipLines.size(); i++) {
                        k.g.drawString(k.font, tipLines.get(i), contentX + 8, renderY + 4 + i * 10, Theme.POWER, false);
                    }
                    renderY += boxH + 6;
                } else {
                    for (var wrapped : k.font.split(Component.literal(line), contentW - 10)) {
                        k.g.drawString(k.font, wrapped, contentX, renderY, Theme.TEXT, false);
                        renderY += 11;
                    }
                }
            }
            k.g.disableScissor();
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!ClientDialog.inside(mouseX, mouseY, x() + SIDEBAR_WIDTH + 18, y() + 32, w - SIDEBAR_WIDTH - 28, h - 40)) return false;
            scrollOffset = Math.max(0, Math.min(300, scrollOffset - (int) (delta * 20)));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            int count = GuideCategory.values().length;
            switch (keyCode) {
                case GLFW.GLFW_KEY_ESCAPE -> close();
                case GLFW.GLFW_KEY_UP -> scrollOffset = Math.max(0, scrollOffset - 20);
                case GLFW.GLFW_KEY_DOWN -> scrollOffset = Math.min(300, scrollOffset + 20);
                case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> select((activeCategoryIndex + (keyCode == GLFW.GLFW_KEY_LEFT ? count - 1 : 1)) % count);
                default -> { }
            }
            return true;
        }
    }
}
