package com.gtceu.calcboard;

import java.util.ArrayList;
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

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    /** The translated text. Named like Component.translatable so LangKeysTest still finds the keys used here. */
    private static String translatable(String key) {
        return Component.translatable(key).getString();
    }

    private static void button(GuiGraphics graphics, Font font, String text, int x, int y, int w, int h, int mx, int my,
                               int bg, int bgHover, int border, int borderHover, int textColor) {
        boolean hover = inside(mx, my, x, y, w, h);
        graphics.fill(x, y, x + w, y + h, hover ? bgHover : bg);
        graphics.renderOutline(x, y, w, h, hover ? borderHover : border);
        graphics.drawCenteredString(font, text, x + w / 2, y + (h - 8) / 2, textColor);
    }

    /** Dark modal box with the green double outline. */
    private static void panel(GuiGraphics graphics, int x, int y, int w, int h, int innerOutline) {
        graphics.fill(x, y, x + w, y + h, 0xF5161C26);
        graphics.renderOutline(x, y, w, h, 0xFF00E676);
        graphics.renderOutline(x + 1, y + 1, w - 2, h - 2, innerOutline);
    }

    private static void play(SimpleSoundInstance sound) {
        Minecraft.getInstance().getSoundManager().play(sound);
    }

    /** The tutorial card at the bottom of the board, with its Back, Skip and Next buttons. */
    public static class Overlay {

        private record Btn(String text, int x, int y, int w, int h) {
            boolean contains(double mx, double my) {
                return inside(mx, my, x, y, w, h);
            }

            void draw(GuiGraphics graphics, Font font, int mx, int my, int textColor, boolean highlighted) {
                button(graphics, font, text, x, y, w, h, mx, my, highlighted ? 0xFF1B382B : 0xFF1C2432, 0xFF2A3649,
                        highlighted ? 0xFF00FFCC : 0xFF3D4B66, 0xFF00FFFF, textColor);
            }
        }

        /** {@code prev} is null when there is no step to go back to. */
        private record CardLayout(int x, int y, int w, int h, String title, List<FormattedCharSequence> lines, Btn next, Btn skip, Btn prev) {}

        public static void render(GuiGraphics graphics, Font font, ClientGuiScreen screen, int screenW, int screenH, int mouseX, int mouseY) {
            ClientTutorial mgr = ClientTutorial.getInstance();
            if (!mgr.isActive()) return;

            boolean completed = mgr.getCurrentStep() == ClientTutorial.Step.COMPLETED;
            CardLayout l = computeLayout(font, screenW, screenH);
            boolean actionDone = mgr.isStepActionCompleted();

            graphics.fill(l.x, l.y, l.x + l.w, l.y + l.h, 0xF5161C26);
            graphics.renderOutline(l.x, l.y, l.w, l.h, actionDone ? ClientTutorial.getGlowBorderColor(0xFF00E676) : 0xFF00E676);
            graphics.renderOutline(l.x + 1, l.y + 1, l.w - 2, l.h - 2, actionDone ? 0xAA00FFCC : 0x8800E676);
            graphics.drawString(font, l.title, l.x + 10, l.y + 8, 0xFFFFFFFF, false);
            for (int i = 0; i < l.lines.size(); i++) {
                graphics.drawString(font, l.lines.get(i), l.x + 10, l.y + 22 + i * 11, 0xFFCCCCCC, false);
            }

            if (completed) {
                l.next.draw(graphics, font, mouseX, mouseY, 0xFF55FFFF, true);
                return;
            }
            if (l.prev != null) l.prev.draw(graphics, font, mouseX, mouseY, 0xFF94A3B8, false);
            l.skip.draw(graphics, font, mouseX, mouseY, 0xFF888888, false);
            l.next.draw(graphics, font, mouseX, mouseY, actionDone ? 0xFF00FFCC : 0xFF00E676, actionDone);
        }

        public static boolean mouseClicked(ClientGuiScreen screen, int screenW, int screenH, double mouseX, double mouseY, int button) {
            ClientTutorial mgr = ClientTutorial.getInstance();
            if (!mgr.isActive() || button != 0) return false;

            boolean completed = mgr.getCurrentStep() == ClientTutorial.Step.COMPLETED;
            CardLayout l = computeLayout(screen.getMinecraftFont(), screenW, screenH);
            if (!completed && l.prev != null && l.prev.contains(mouseX, mouseY)) {
                mgr.previousStep();
            } else if (l.next.contains(mouseX, mouseY)) {
                if (completed) mgr.stopTutorial();
                else mgr.nextStep();
            } else if (!completed && l.skip.contains(mouseX, mouseY)) {
                mgr.stopTutorial();
            } else {
                return false;
            }
            return true;
        }

        private static CardLayout computeLayout(Font font, int screenW, int screenH) {
            ClientTutorial mgr = ClientTutorial.getInstance();
            ClientTutorial.Step step = mgr.getCurrentStep();
            if (step == ClientTutorial.Step.COMPLETED) {
                String title = "§a★ " + translatable("gui.gtcalcboard.tutorial.completed_tag") + " " + translatable("gui.gtcalcboard.tutorial.completed_title");
                return buildLayout(font, mgr, true, screenW, screenH, title, translatable("gui.gtcalcboard.tutorial.completed_desc"));
            }

            // Progress such as "Fast Track 2/4", "Chapter - 1/4" or "Step 3/13"
            String progress, title, desc, result;
            List<ClientTutorial.StepDef> defs = null;
            int index = 0;
            String label = null;
            if (mgr.isFastTrackActive()) {
                defs = ClientTutorialTracks.getInstance().getFastTrackSteps();
                index = mgr.getFastTrackStepIndex();
                label = translatable("gui.gtcalcboard.tutorial.fast_track.tag") + " ";
            } else if (mgr.isChapterActive()) {
                defs = ClientTutorialTracks.getInstance().getChapterSteps(mgr.getActiveChapterId());
                index = mgr.getActiveChapterStepIndex();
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
                progress = "Step " + step.getStepNumber() + "/" + (ClientTutorial.Step.values().length - 1);
                title = translatable(step.getTitleKey());
                desc = translatable(step.getDescKey());
                result = translatable(step.getResultKey());
            }

            boolean actionDone = mgr.isStepActionCompleted();
            String tag = actionDone ? "§a" + translatable("gui.gtcalcboard.tutorial.action_completed_tag") + " [" + progress + "] " : "§a▶ [" + progress + "] ";
            if (actionDone) desc = mgr.getStepResultDescKey() != null ? translatable(mgr.getStepResultDescKey()) : result;
            return buildLayout(font, mgr, false, screenW, screenH, tag + title, desc);
        }

        private static CardLayout buildLayout(Font font, ClientTutorial mgr, boolean completed, int screenW, int screenH, String title, String desc) {
            int bannerW = Math.min(620, screenW - 32);
            String nextText = translatable(completed ? "gui.gtcalcboard.tutorial.finish"
                    : mgr.isStepActionCompleted() ? "gui.gtcalcboard.tutorial.continue_btn" : "gui.gtcalcboard.tutorial.next");
            String skipText = translatable("gui.gtcalcboard.tutorial.skip");
            String prevText = translatable("gui.gtcalcboard.tutorial.prev");
            boolean hasPrev = mgr.hasPreviousStep();

            int nextW = Math.max(64, font.width(nextText) + 16);
            int skipW = Math.max(54, font.width(skipText) + 16);
            int prevW = hasPrev ? Math.max(54, font.width(prevText) + 16) : 0;
            int buttonsW = (completed ? 0 : skipW + 6) + (hasPrev ? prevW + 6 : 0) + nextW;
            int textW = Math.max(160, bannerW - buttonsW - 24);

            List<FormattedCharSequence> lines = font.split(Component.literal((mgr.isStepActionCompleted() ? "§f" : "§7") + desc), textW);
            int bannerH = Math.max(72, 22 + lines.size() * 11 + 10);
            int bannerX = (screenW - bannerW) / 2;
            int bannerY = screenH - bannerH - 12;

            int btnY = bannerY + bannerH - 18 - 8;
            int nextX = bannerX + bannerW - nextW - 10;
            int skipX = nextX - skipW - 6;
            return new CardLayout(bannerX, bannerY, bannerW, bannerH, title, lines,
                    new Btn(nextText, nextX, btnY, nextW, 18),
                    new Btn(skipText, skipX, btnY, skipW, 18),
                    hasPrev ? new Btn(prevText, skipX - prevW - 6, btnY, prevW, 18) : null);
        }
    }

    /** Shown the first time the board is opened: start the fast track or skip. */
    public static class Welcome implements ClientDialog.Modal {
        private ClientGuiScreen screen;
        private boolean visible = false;

        public void setScreen(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void show() {
            visible = true;
        }

        public void hide() {
            visible = false;
        }

        @Override
        public void close() {
            hide();
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        /** x, y, w, h of the box, then x of the Skip and Start buttons, their y and their width. */
        private static int[] layout(int screenW, int screenH) {
            int w = Math.min(380, screenW - 24);
            int h = Math.min(180, screenH - 24);
            int x = (screenW - w) / 2;
            int y = (screenH - h) / 2;
            int btnW = (w - 32) / 2;
            return new int[]{x, y, w, h, x + 12, x + w - btnW - 12, y + h - 22 - 10, btnW};
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible) return;
            GuiGraphics graphics = context.graphics();
            int screenW = context.screenWidth(), screenH = context.screenHeight(), mouseX = context.mouseX(), mouseY = context.mouseY();

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            graphics.fill(0, 0, screenW, screenH, 0xAA000000);

            Font font = Minecraft.getInstance().font;
            int[] l = layout(screenW, screenH);
            int x = l[0], w = l[2];
            panel(graphics, x, l[1], w, l[3], 0x8800E676);

            int curY = l[1] + 12;
            for (var line : font.split(Component.literal("§a▶ " + translatable("gui.gtcalcboard.welcome.title")), w - 24)) {
                graphics.drawString(font, line, x + 12, curY, 0xFFFFFFFF, false);
                curY += 11;
            }
            curY += 2;
            List<FormattedCharSequence> lines = font.split(Component.literal("§7" + translatable("gui.gtcalcboard.welcome.desc")), w - 24);
            for (int i = 0; i < Math.min(5, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), x + 12, curY + i * 11, 0xFFDDDDDD, false);
            }

            button(graphics, font, translatable("gui.gtcalcboard.welcome.skip"), l[4], l[6], l[7], 22, mouseX, mouseY, 0xFF222834, 0xFF3E475A, 0xFF3D4B66, 0xFF00E676, 0xFF888888);
            button(graphics, font, translatable("gui.gtcalcboard.welcome.start"), l[5], l[6], l[7], 22, mouseX, mouseY, 0xFF222834, 0xFF1D5A3A, 0xFF3D4B66, 0xFF00E676, 0xFF00FF88);
            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            if (!visible || button != 0) return false;
            int[] l = layout(screenWidth, screenHeight);
            if (inside(mouseX, mouseY, l[5], l[6], l[7], 22)) {
                hide();
                ClientTutorial.getInstance().startFastTrack(screen);
            } else if (inside(mouseX, mouseY, l[4], l[6], l[7], 22)) {
                hide();
            }
            return true; // the dialog blocks clicks underneath
        }
    }

    /** Asks before leaving the tutorial page, to switch to another page or make a new one. */
    public static class ExitConfirm implements ClientDialog.Modal {
        private final ClientGuiScreen parent;
        private boolean visible = false;
        private int targetPageIndex = -1;
        private boolean isCreateNewPage = false;

        public ExitConfirm(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public void openForSwitch(int targetPageIndex) {
            this.targetPageIndex = targetPageIndex;
            isCreateNewPage = false;
            visible = true;
        }

        public void openForCreateNewPage() {
            targetPageIndex = -1;
            isCreateNewPage = true;
            visible = true;
        }

        @Override
        public void close() {
            visible = false;
            targetPageIndex = -1;
            isCreateNewPage = false;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        /** x, y, w of the box, then x of the Cancel and Exit buttons, their y and their width. The box is 115 high. */
        private static int[] layout(int screenW, int screenH) {
            int w = Math.min(340, screenW - 24);
            int x = (screenW - w) / 2;
            int y = (screenH - 115) / 2;
            int btnW = (w - 32) / 2;
            return new int[]{x, y, w, x + 12, x + w - btnW - 12, y + 115 - 20 - 10, btnW};
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible) return;
            GuiGraphics graphics = context.graphics();
            int screenW = context.screenWidth(), screenH = context.screenHeight(), mouseX = context.mouseX(), mouseY = context.mouseY();

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
            graphics.fill(0, 0, screenW, screenH, 0x88000000);

            int[] l = layout(screenW, screenH);
            int x = l[0], y = l[1], w = l[2];
            Font font = Minecraft.getInstance().font;
            panel(graphics, x, y, w, 115, 0x6600E676);
            graphics.drawString(font, "§a▶ " + translatable("gui.gtcalcboard.tutorial.exit_dialog.title"), x + 12, y + 10, 0xFFFFFFFF, false);

            List<FormattedCharSequence> lines = new ArrayList<>();
            for (String paragraph : translatable("gui.gtcalcboard.tutorial.exit_dialog.desc").replace("\\n", "\n").split("\n")) {
                lines.addAll(font.split(Component.literal("§7" + paragraph), w - 24));
            }
            for (int i = 0; i < Math.min(4, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), x + 12, y + 28 + i * 11, 0xFFDDDDDD, false);
            }

            button(graphics, font, translatable("gui.gtcalcboard.tutorial.exit_dialog.cancel"), l[3], l[5], l[6], 20, mouseX, mouseY,
                    0xFF282E3B, 0xFF282E3B + 0x00151515, 0xFF3D4455, 0xFFFFFFFF, 0xFFFFFFFF);
            button(graphics, font, translatable("gui.gtcalcboard.tutorial.exit_dialog.confirm"), l[4], l[5], l[6], 20, mouseX, mouseY,
                    0xFF4A1F26, 0xFF4A1F26 + 0x00151515, 0xFF883344, 0xFFFFFFFF, 0xFFFF7777);
            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
            if (!visible || button != 0) return false;
            int[] l = layout(screenW, screenH);
            if (inside(mouseX, mouseY, l[3], l[5], l[6], 20)) {
                close();
                play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            } else if (inside(mouseX, mouseY, l[4], l[5], l[6], 20)) {
                exitAndSwitch();
            } else if (!inside(mouseX, mouseY, l[0], l[1], l[2], 115)) {
                close(); // a click outside cancels
            }
            return true;
        }

        private void exitAndSwitch() {
            ClientTutorial.getInstance().stopTutorial();
            CoreStorage bm = CoreStorage.getInstance();
            if (isCreateNewPage) {
                bm.addPage("Page " + (bm.getPages().size() + 1));
                parent.rebuildWidgets();
            } else if (targetPageIndex >= 0) {
                List<CoreStoragePages.Page> openPages = bm.getOpenPages();
                if (targetPageIndex < openPages.size()) parent.openPage(openPages.get(targetPageIndex).getId());
            }
            close();
            play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_OUT, 1.0F));
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) exitAndSwitch();
            return true;
        }
    }

    /** Picks the fast track or one of the academy chapters. */
    public static class Launcher implements ClientDialog.Modal {
        private static final int HOTKEY_BTN_W = 124;
        private static final int HOTKEY_BTN_H = 16;
        private static final int CHAPTER_CARD_H = 68;

        private ClientGuiScreen screen;
        private boolean visible = false;

        public void setScreen(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void open() {
            visible = true;
        }

        @Override
        public void close() {
            visible = false;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        /** x, y, w, h of the box. */
        private static int[] layout(int screenW, int screenH) {
            int w = Math.min(500, screenW - 20);
            int h = Math.min(320, screenH - 20);
            return new int[]{(screenW - w) / 2, (screenH - h) / 2, w, h};
        }

        /** Top-left corner of chapter card {@code i}, in a 2-column grid starting at (x, y). */
        private static int[] chapterCard(int i, int x, int y, int cardW) {
            return new int[]{x + (i % 2) * (cardW + 8), y + 14 + (i / 2) * (CHAPTER_CARD_H + 6)};
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible) return;
            GuiGraphics graphics = context.graphics();
            int mx = context.mouseX(), my = context.mouseY();

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            graphics.fill(0, 0, context.screenWidth(), context.screenHeight(), 0xAA000000);

            Font font = Minecraft.getInstance().font;
            int[] l = layout(context.screenWidth(), context.screenHeight());
            int x = l[0], y = l[1], w = l[2], h = l[3];
            panel(graphics, x, y, w, h, 0x6600E676);

            // Header with close button
            graphics.drawString(font, "§a▶ " + translatable("gui.gtcalcboard.tutorial.launcher.title"), x + 12, y + 10, 0xFFFFFFFF, false);
            graphics.drawString(font, "✕", x + w - 18, y + 10, inside(mx, my, x + w - 22, y + 8, 14, 14) ? 0xFFFFFFFF : 0xFF888888, false);

            // Fast track card
            int cx = x + 12, cw = w - 24, cy = y + 30;
            graphics.fill(cx, cy, cx + cw, cy + 58, 0xFF1C2432);
            graphics.renderOutline(cx, cy, cw, 58, 0xFF00E676);
            graphics.drawString(font, "⚡ " + translatable("gui.gtcalcboard.tutorial.fast_track.title"), cx + 8, cy + 8, 0xFF55FF88, false);
            drawLines(graphics, font, Component.literal("§7" + translatable("gui.gtcalcboard.tutorial.fast_track.desc")), cw - 110, cx + 8, cy + 24, 11, 0xFFCCCCCC);
            drawButton(graphics, font, "▶ " + translatable("gui.gtcalcboard.tutorial.launcher.start"), cx + cw - 86 - 8, cy + (58 - 20) / 2, 86, 20, mx, my, 0xFF00FF88, 0xFF1B4D3E);

            // Chapter grid
            int gridY = y + 104;
            graphics.drawCenteredString(font, "── " + translatable("gui.gtcalcboard.tutorial.launcher.academy_header") + " ──", cx + cw / 2, gridY, 0xFF888888);
            List<ClientTutorial.Chapter> chapters = ClientTutorialTracks.getInstance().getChapters();
            int cardW = (cw - 8) / 2;
            for (int i = 0; i < Math.min(4, chapters.size()); i++) {
                ClientTutorial.Chapter ch = chapters.get(i);
                int[] p = chapterCard(i, cx, gridY, cardW);
                graphics.fill(p[0], p[1], p[0] + cardW, p[1] + CHAPTER_CARD_H, 0xFF1C2432);
                graphics.renderOutline(p[0], p[1], cardW, CHAPTER_CARD_H, 0xFF3D4B66);
                graphics.drawString(font, ch.title(), p[0] + 6, p[1] + 6, 0xFFE2E8F0, false);
                drawLines(graphics, font, ch.description(), cardW - 12, p[0] + 6, p[1] + 19, 10, 0xFF94A3B8);
                drawButton(graphics, font, translatable("gui.gtcalcboard.tutorial.launcher.practice"), p[0] + cardW - 68 - 6, p[1] + CHAPTER_CARD_H - 16 - 6, 68, 16,
                        mx, my, 0xFF38BDF8, 0xFF0C4A6E);
            }

            // Footer: hint toggle and hotkey list button
            int fy = y + h - 26;
            boolean nudgesOn = ClientTutorial.Nudges.getInstance().isNudgesEnabled();
            graphics.fill(cx, fy, cx + 12, fy + 12, nudgesOn ? 0xFF0284C7 : 0xFF1E293B);
            graphics.renderOutline(cx, fy, 12, 12, nudgesOn ? 0xFF38BDF8 : 0xFF475569);
            if (nudgesOn) graphics.drawString(font, "✔", cx + 2, fy + 2, 0xFFFFFFFF, false);
            graphics.drawString(font, translatable("gui.gtcalcboard.tutorial.launcher.enable_nudges"), cx + 16, fy + 2, 0xFFCBD5E1, false);
            drawButton(graphics, font, translatable("gui.gtcalcboard.tutorial.launcher.view_hotkeys"), cx + cw - HOTKEY_BTN_W, fy - 2, HOTKEY_BTN_W, HOTKEY_BTN_H,
                    mx, my, 0xFFCBD5E1, 0xFF2A3649);

            graphics.pose().popPose();
        }

        private static void drawLines(GuiGraphics graphics, Font font, Component text, int width, int x, int y, int lineH, int color) {
            List<FormattedCharSequence> lines = font.split(text, width);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), x, y + i * lineH, color, false);
            }
        }

        private static void drawButton(GuiGraphics graphics, Font font, String text, int x, int y, int w, int h, int mx, int my, int textCol, int bgHover) {
            button(graphics, font, text, x, y, w, h, mx, my, 0xFF1C2432, bgHover, 0xFF3D4B66, textCol, textCol);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button, int screenW, int screenH) {
            if (!visible || button != 0) return false;
            int[] l = layout(screenW, screenH);
            int x = l[0], y = l[1], w = l[2], h = l[3];
            int cx = x + 12, cw = w - 24;

            if (inside(mx, my, x + w - 22, y + 8, 14, 14)) {
                close();
                return true;
            }
            if (inside(mx, my, cx, y + 30, cw, 58)) {
                close();
                ClientTutorial.getInstance().startFastTrack(screen);
                return true;
            }
            List<ClientTutorial.Chapter> chapters = ClientTutorialTracks.getInstance().getChapters();
            int cardW = (cw - 8) / 2;
            for (int i = 0; i < Math.min(4, chapters.size()); i++) {
                int[] p = chapterCard(i, cx, y + 104, cardW);
                if (inside(mx, my, p[0], p[1], cardW, CHAPTER_CARD_H)) {
                    close();
                    ClientTutorial.getInstance().startChapter(screen, chapters.get(i).id());
                    return true;
                }
            }
            int fy = y + h - 26;
            if (inside(mx, my, cx, fy, 160, 16)) {
                ClientTutorial.Nudges nudges = ClientTutorial.Nudges.getInstance();
                nudges.setNudgesEnabled(!nudges.isNudgesEnabled());
                return true;
            }
            if (inside(mx, my, cx + cw - HOTKEY_BTN_W, fy - 2, HOTKEY_BTN_W, HOTKEY_BTN_H)) {
                if (screen != null && screen.getHotkeyHudWidget() != null) screen.getHotkeyHudWidget().toggle();
                return true;
            }
            return inside(mx, my, x, y, w, h);
        }
    }

    /** The in-game guide: topics on the left, scrollable text on the right. */
    public static class Guide implements ClientDialog.Modal {
        private static final int DIALOG_WIDTH = 500;
        private static final int DIALOG_HEIGHT = 280;
        private static final int SIDEBAR_WIDTH = 145;
        private static final int TAB_H = 27;
        private static final int TAB_PITCH = 30;

        private final ClientGuiScreen parent;
        private boolean visible = false;
        private int activeCategoryIndex = 0;
        private int scrollOffset = 0;

        /** Lang keys are gui.gtcalcboard.guide.cat_NAME, NAME_title and NAME_desc. */
        public enum GuideCategory {
            BASICS, SEARCH, WIRING, MASTER, MODULE, PAGES, SHORTCUTS;

            private String text(String prefix, String suffix) {
                String key = "gui.gtcalcboard.guide." + prefix + name().toLowerCase(java.util.Locale.ROOT) + suffix;
                return Component.translatable(key).getString();
            }
        }

        public Guide(ClientGuiScreen parent) {
            this.parent = parent;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        public void open() {
            visible = true;
            scrollOffset = 0;
        }

        public void openCategory(GuideCategory category) {
            if (category != null) activeCategoryIndex = category.ordinal();
            open();
        }

        @Override
        public void close() {
            visible = false;
        }

        /** x, y, w, h of the dialog. */
        private static int[] layout(int screenW, int screenH) {
            int w = Math.min(DIALOG_WIDTH, screenW - 24);
            int h = Math.min(DIALOG_HEIGHT, screenH - 24);
            return new int[]{(screenW - w) / 2, (screenH - h) / 2, w, h};
        }

        private static String tutorialText() {
            return "▶ " + translatable("gui.gtcalcboard.tutorial_btn");
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible) return;
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX(), mouseY = context.mouseY();

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 600);
            Font font = Minecraft.getInstance().font;

            int[] l = layout(context.screenWidth(), context.screenHeight());
            int x = l[0], y = l[1], w = l[2], h = l[3];
            graphics.fill(x, y, x + w, y + h, 0xF0121722);
            graphics.renderOutline(x, y, w, h, 0xFF3D4B66);
            graphics.fill(x, y, x + w, y + 24, 0xFF1C2433);
            graphics.drawString(font, "§e? " + translatable("gui.gtcalcboard.guide.modal_title"), x + 10, y + 8, 0xFFFFFFFF, false);

            int closeX = x + w - 20;
            boolean closeHover = inside(mouseX, mouseY, closeX, y + 4, 16, 16);
            graphics.fill(closeX, y + 4, closeX + 16, y + 20, closeHover ? 0xFF992222 : 0xFF2A3345);
            graphics.renderOutline(closeX, y + 4, 16, 16, closeHover ? 0xFFFF4444 : 0xFF4A5A78);
            graphics.drawCenteredString(font, "✕", closeX + 8, y + 8, closeHover ? 0xFFFFFFFF : 0xFFAAAAAA);

            String tutText = tutorialText();
            int tutW = font.width(tutText) + 10;
            int tutX = closeX - tutW - 6;
            boolean tutHover = inside(mouseX, mouseY, tutX, y + 4, tutW, 16);
            graphics.fill(tutX, y + 4, tutX + tutW, y + 20, tutHover ? 0xFF15803D : 0xFF14532D);
            graphics.renderOutline(tutX, y + 4, tutW, 16, tutHover ? 0xFF22C55E : 0xFF166534);
            graphics.drawString(font, tutText, tutX + 5, y + 8, tutHover ? 0xFFFFFFFF : 0xFF86EFAC, false);

            int sideX = x + 6;
            GuideCategory[] categories = GuideCategory.values();
            for (int i = 0; i < categories.length; i++) {
                int tabY = y + 28 + i * TAB_PITCH;
                boolean selected = i == activeCategoryIndex;
                boolean hovered = inside(mouseX, mouseY, sideX, tabY, SIDEBAR_WIDTH, TAB_H);
                graphics.fill(sideX, tabY, sideX + SIDEBAR_WIDTH, tabY + TAB_H, selected ? 0xFF25334D : hovered ? 0xFF1A2333 : 0xFF141C29);
                graphics.renderOutline(sideX, tabY, SIDEBAR_WIDTH, TAB_H, selected ? 0xFF00E5FF : hovered ? 0xFF4A5F80 : 0xFF283448);
                if (selected) graphics.fill(sideX, tabY, sideX + 3, tabY + TAB_H, 0xFF00E5FF);

                // A tab name may have a second line after "|"
                String[] parts = categories[i].text("cat_", "").split("\\|", 2);
                if (parts.length > 1) {
                    graphics.drawString(font, parts[0], sideX + 8, tabY + 4, selected ? 0xFF00E5FF : 0xFFE0E0E0, false);
                    graphics.drawString(font, "§7" + parts[1], sideX + 8, tabY + 15, selected ? 0xFFAADFFF : 0xFF888888, false);
                } else {
                    graphics.drawString(font, parts[0], sideX + 8, tabY + 9, selected ? 0xFF00E5FF : 0xFFE0E0E0, false);
                }
            }

            graphics.fill(x + SIDEBAR_WIDTH + 10, y + 28, x + SIDEBAR_WIDTH + 11, y + h - 6, 0xFF283448);

            int contentX = x + SIDEBAR_WIDTH + 18;
            int contentY = y + 32;
            int contentW = w - SIDEBAR_WIDTH - 28;
            int contentH = h - 40;
            graphics.fill(contentX - 4, contentY - 4, contentX + contentW + 4, contentY + contentH + 4, 0xFF0D121B);
            graphics.renderOutline(contentX - 4, contentY - 4, contentW + 8, contentH + 8, 0xFF222B3B);
            ClientGui.Scissor.enableScissor(graphics, contentX - 2, contentY - 2, contentX + contentW + 2, contentY + contentH + 2);

            GuideCategory active = categories[activeCategoryIndex];
            int renderY = contentY - scrollOffset;
            graphics.drawString(font, active.text("", "_title"), contentX, renderY, 0xFFFFE066, false);
            renderY += 16;
            graphics.fill(contentX, renderY - 4, contentX + contentW - 10, renderY - 3, 0xFF3D4B66);
            renderY += 4;

            // "###" starts a heading, ">" a green tip box, a blank line adds a gap
            for (String rawLine : active.text("", "_desc").split("\n")) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    renderY += 6;
                } else if (line.startsWith("###")) {
                    renderY += 4;
                    graphics.drawString(font, line.substring(3).trim(), contentX, renderY, 0xFF00E5FF, false);
                    renderY += 12;
                } else if (line.startsWith(">")) {
                    var tipLines = font.split(Component.literal(line.substring(1).trim()), contentW - 20);
                    int boxH = tipLines.size() * 10 + 8;
                    graphics.fill(contentX, renderY, contentX + contentW - 8, renderY + boxH, 0xFF17281E);
                    graphics.renderOutline(contentX, renderY, contentW - 8, boxH, 0xFF33AA66);
                    graphics.fill(contentX, renderY, contentX + 3, renderY + boxH, 0xFF55FF88);
                    for (int i = 0; i < tipLines.size(); i++) {
                        graphics.drawString(font, tipLines.get(i), contentX + 8, renderY + 4 + i * 10, 0xFF99FFB3, false);
                    }
                    renderY += boxH + 6;
                } else {
                    for (var wrapped : font.split(Component.literal(line), contentW - 10)) {
                        graphics.drawString(font, wrapped, contentX, renderY, 0xFFDDDDDD, false);
                        renderY += 11;
                    }
                }
            }

            ClientGui.Scissor.disableScissor(graphics);
            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;
            int[] l = layout(parent.width, parent.height);
            int x = l[0], y = l[1], w = l[2];
            int closeX = x + w - 20;
            if (!inside(mouseX, mouseY, x, y, w, l[3]) || inside(mouseX, mouseY, closeX, y + 4, 16, 16)) {
                close();
                return true;
            }

            int tutW = Minecraft.getInstance().font.width(tutorialText()) + 10;
            if (inside(mouseX, mouseY, closeX - tutW - 6, y + 4, tutW, 16)) {
                close();
                ClientTutorial.getInstance().startTutorial(parent);
                return true;
            }

            for (int i = 0; i < GuideCategory.values().length; i++) {
                if (inside(mouseX, mouseY, x + 6, y + 28 + i * TAB_PITCH, SIDEBAR_WIDTH, TAB_H) && activeCategoryIndex != i) {
                    activeCategoryIndex = i;
                    scrollOffset = 0;
                    play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.1F));
                }
            }
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;
            int[] l = layout(parent.width, parent.height);
            if (!inside(mouseX, mouseY, l[0] + SIDEBAR_WIDTH + 18, l[1] + 32, l[2] - SIDEBAR_WIDTH - 28, l[3] - 40)) return false;
            scrollOffset = Math.max(0, Math.min(300, scrollOffset - (int) (delta * 20)));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            int count = GuideCategory.values().length;
            switch (keyCode) {
                case GLFW.GLFW_KEY_ESCAPE -> close();
                case GLFW.GLFW_KEY_UP -> scrollOffset = Math.max(0, scrollOffset - 20);
                case GLFW.GLFW_KEY_DOWN -> scrollOffset = Math.min(300, scrollOffset + 20);
                case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> {
                    activeCategoryIndex = (activeCategoryIndex + (keyCode == GLFW.GLFW_KEY_LEFT ? count - 1 : 1)) % count;
                    scrollOffset = 0;
                }
                default -> { }
            }
            return true;
        }
    }
}
