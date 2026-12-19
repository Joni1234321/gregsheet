package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

public final class ClientTutorialUi {
    private ClientTutorialUi() {}

    /**
     * Renders interactive tutorial guidance cards, spotlight bounding boxes, and animated wiring hints.
     */
    public static class Overlay {

        public static void render(GuiGraphics graphics, Font font, ClientGuiScreen screen, int screenW, int screenH, int mouseX, int mouseY) {
            ClientTutorial mgr = ClientTutorial.getInstance();
            if (!mgr.isActive()) return;

            ClientTutorial.Step step = mgr.getCurrentStep();
            CardLayout layout = computeLayout(font, step, screenW, screenH);

            boolean actionDone = mgr.isStepActionCompleted();
            int outlineColor = actionDone ? ClientTutorial.getGlowBorderColor(0xFF00E676) : 0xFF00E676;
            int innerOutline = actionDone ? 0xAA00FFCC : 0x8800E676;

            graphics.fill(layout.bannerX, layout.bannerY, layout.bannerX + layout.bannerW, layout.bannerY + layout.bannerH, 0xF5161C26);
            graphics.renderOutline(layout.bannerX, layout.bannerY, layout.bannerW, layout.bannerH, outlineColor);
            graphics.renderOutline(layout.bannerX + 1, layout.bannerY + 1, layout.bannerW - 2, layout.bannerH - 2, innerOutline);

            graphics.drawString(font, layout.title, layout.bannerX + 10, layout.bannerY + 8, 0xFFFFFFFF, false);

            for (int l = 0; l < layout.lines.size(); l++) {
                graphics.drawString(font, layout.lines.get(l), layout.bannerX + 10, layout.bannerY + 22 + l * 11, 0xFFCCCCCC, false);
            }

            if (step != ClientTutorial.Step.COMPLETED) {
                if (layout.hasPrev) {
                    drawTutorialBtn(graphics, font, layout.prevText, layout.prevBtnX, layout.prevBtnY, layout.prevBtnW, layout.prevBtnH, mouseX, mouseY, 0xFF94A3B8, false);
                }
                drawTutorialBtn(graphics, font, layout.skipText, layout.skipBtnX, layout.skipBtnY, layout.skipBtnW, layout.skipBtnH, mouseX, mouseY, 0xFF888888, false);
                int nextColor = actionDone ? 0xFF00FFCC : 0xFF00E676;
                drawTutorialBtn(graphics, font, layout.nextText, layout.nextBtnX, layout.nextBtnY, layout.nextBtnW, layout.nextBtnH, mouseX, mouseY, nextColor, actionDone);
            } else {
                drawTutorialBtn(graphics, font, layout.nextText, layout.nextBtnX, layout.nextBtnY, layout.nextBtnW, layout.nextBtnH, mouseX, mouseY, 0xFF55FFFF, true);
            }
        }

        public static boolean mouseClicked(ClientGuiScreen screen, int screenW, int screenH, double mouseX, double mouseY, int button) {
            ClientTutorial mgr = ClientTutorial.getInstance();
            if (!mgr.isActive() || button != 0) return false;

            ClientTutorial.Step step = mgr.getCurrentStep();
            Font font = (screen != null && screen.getMinecraftFont() != null)
                    ? screen.getMinecraftFont()
                    : (Minecraft.getInstance() != null ? Minecraft.getInstance().font : null);
            if (font == null) return false;
            CardLayout layout = computeLayout(font, step, screenW, screenH);

            if (step != ClientTutorial.Step.COMPLETED && layout.hasPrev && isInside(mouseX, mouseY, layout.prevBtnX, layout.prevBtnY, layout.prevBtnW, layout.prevBtnH)) {
                mgr.previousStep();
                return true;
            }

            if (isInside(mouseX, mouseY, layout.nextBtnX, layout.nextBtnY, layout.nextBtnW, layout.nextBtnH)) {
                if (step == ClientTutorial.Step.COMPLETED) {
                    mgr.stopTutorial();
                } else {
                    mgr.nextStep();
                }
                return true;
            }

            if (step != ClientTutorial.Step.COMPLETED && isInside(mouseX, mouseY, layout.skipBtnX, layout.skipBtnY, layout.skipBtnW, layout.skipBtnH)) {
                mgr.stopTutorial();
                return true;
            }

            return false;
        }

        private static CardLayout computeLayout(Font font, ClientTutorial.Step step, int screenW, int screenH) {
            ClientTutorial mgr = ClientTutorial.getInstance();
            if (step == ClientTutorial.Step.COMPLETED) {
                String stepTag = "§a★ " + Component.translatable("gui.gtcalcboard.tutorial.completed_tag").getString() + " ";
                String title = stepTag + Component.translatable("gui.gtcalcboard.tutorial.completed_title").getString();
                String descStr = Component.translatable("gui.gtcalcboard.tutorial.completed_desc").getString();
                return buildLayout(font, mgr, step, screenW, screenH, title, descStr);
            }

            boolean actionDone = mgr.isStepActionCompleted();
            String completedTag = Component.translatable("gui.gtcalcboard.tutorial.action_completed_tag").getString();

            if (mgr.isFastTrackActive()) {
                var fastSteps = ClientTutorialTracks.getInstance().getFastTrackSteps();
                int totalSteps = fastSteps.size();
                int stepNum = Math.min(mgr.getFastTrackStepIndex() + 1, totalSteps);
                var stepDef = fastSteps.get(stepNum - 1);
                String tagLabel = Component.translatable("gui.gtcalcboard.tutorial.fast_track.tag").getString();
                String stepTag = actionDone
                        ? String.format("§a%s [%s %d/%d] ", completedTag, tagLabel, stepNum, totalSteps)
                        : String.format("§a▶ [%s %d/%d] ", tagLabel, stepNum, totalSteps);
                String title = stepTag + stepDef.getTitle().getString();
                String descStr = actionDone
                        ? resolveResultDesc(mgr, stepDef.getResultDescription().getString())
                        : stepDef.getDescription().getString();
                return buildLayout(font, mgr, step, screenW, screenH, title, descStr);
            }

            if (mgr.isChapterActive()) {
                var steps = ClientTutorialTracks.getInstance().getChapterSteps(mgr.getActiveChapterId());
                int totalSteps = steps.size();
                int stepNum = Math.min(mgr.getActiveChapterStepIndex() + 1, totalSteps);
                var stepDef = steps.get(stepNum - 1);
                var ch = mgr.getActiveChapter();
                String chTitle = ch != null ? ch.getTitle().getString() : "Academy";
                String stepTag = actionDone
                        ? String.format("§a%s [%s - %d/%d] ", completedTag, chTitle, stepNum, totalSteps)
                        : String.format("§a▶ [%s - %d/%d] ", chTitle, stepNum, totalSteps);
                String title = stepTag + stepDef.getTitle().getString();
                String descStr = actionDone
                        ? resolveResultDesc(mgr, stepDef.getResultDescription().getString())
                        : stepDef.getDescription().getString();
                return buildLayout(font, mgr, step, screenW, screenH, title, descStr);
            }

            int totalSteps = ClientTutorial.Step.values().length - 1;
            String stepTag = actionDone
                    ? String.format("§a%s [Step %d/%d] ", completedTag, step.getStepNumber(), totalSteps)
                    : String.format("§a▶ [Step %d/%d] ", step.getStepNumber(), totalSteps);
            String title = stepTag + Component.translatable(step.getTitleKey()).getString();
            String defaultResult = step.getResultKey() != null ? Component.translatable(step.getResultKey()).getString() : Component.translatable(step.getDescKey()).getString();
            String descStr = actionDone ? resolveResultDesc(mgr, defaultResult) : Component.translatable(step.getDescKey()).getString();
            return buildLayout(font, mgr, step, screenW, screenH, title, descStr);
        }

        private static String resolveResultDesc(ClientTutorial mgr, String fallback) {
            if (mgr.getStepResultDescKey() != null) {
                return Component.translatable(mgr.getStepResultDescKey()).getString();
            }
            return fallback;
        }

        private static CardLayout buildLayout(Font font, ClientTutorial mgr, ClientTutorial.Step step, int screenW, int screenH, String title, String descStr) {
            int bannerW = Math.min(620, screenW - 32);
            String nextText;
            if (step == ClientTutorial.Step.COMPLETED) {
                nextText = Component.translatable("gui.gtcalcboard.tutorial.finish").getString();
            } else if (mgr.isStepActionCompleted()) {
                nextText = Component.translatable("gui.gtcalcboard.tutorial.continue_btn").getString();
            } else {
                nextText = Component.translatable("gui.gtcalcboard.tutorial.next").getString();
            }
            String skipText = Component.translatable("gui.gtcalcboard.tutorial.skip").getString();
            String prevText = Component.translatable("gui.gtcalcboard.tutorial.prev").getString();
            boolean hasPrev = mgr.hasPreviousStep();

            int btnH = 18;
            int nextBtnW = Math.max(64, font.width(nextText) + 16);
            int skipBtnW = Math.max(54, font.width(skipText) + 16);
            int prevBtnW = hasPrev ? Math.max(54, font.width(prevText) + 16) : 0;

            int buttonsTotalW = (step != ClientTutorial.Step.COMPLETED ? skipBtnW + 6 : 0) + (hasPrev ? prevBtnW + 6 : 0) + nextBtnW;
            int textW = Math.max(160, bannerW - buttonsTotalW - 24);

            String linePrefix = mgr.isStepActionCompleted() ? "§f" : "§7";
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(linePrefix + descStr), textW);

            int contentH = 22 + lines.size() * 11 + 10;
            int bannerH = Math.max(72, contentH);
            int bannerX = (screenW - bannerW) / 2;
            int bannerY = screenH - bannerH - 12;

            int nextBtnX = bannerX + bannerW - nextBtnW - 10;
            int nextBtnY = bannerY + bannerH - btnH - 8;
            int skipBtnX = nextBtnX - skipBtnW - 6;
            int skipBtnY = nextBtnY;
            int prevBtnX = skipBtnX - prevBtnW - 6;
            int prevBtnY = nextBtnY;

            return new CardLayout(
                bannerX, bannerY, bannerW, bannerH,
                title, lines,
                nextText, nextBtnX, nextBtnY, nextBtnW, btnH,
                skipText, skipBtnX, skipBtnY, skipBtnW, btnH,
                hasPrev, prevText, prevBtnX, prevBtnY, prevBtnW, btnH
            );
        }

        private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }

        private record CardLayout(
            int bannerX,
            int bannerY,
            int bannerW,
            int bannerH,
            String title,
            List<net.minecraft.util.FormattedCharSequence> lines,
            String nextText,
            int nextBtnX,
            int nextBtnY,
            int nextBtnW,
            int nextBtnH,
            String skipText,
            int skipBtnX,
            int skipBtnY,
            int skipBtnW,
            int skipBtnH,
            boolean hasPrev,
            String prevText,
            int prevBtnX,
            int prevBtnY,
            int prevBtnW,
            int prevBtnH
        ) {}

        private static void drawTutorialBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textColor, boolean highlighted) {
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            int bg = hover ? 0xFF2A3649 : (highlighted ? 0xFF1B382B : 0xFF1C2432);
            int border = hover ? 0xFF00FFFF : (highlighted ? 0xFF00FFCC : 0xFF3D4B66);
            graphics.fill(bx, by, bx + bw, by + bh, bg);
            graphics.renderOutline(bx, by, bw, bh, border);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, textColor);
        }
    }

    /**
     * Onboarding welcome modal shown when a user opens the calculator board for the first time.
     */
    public static class Welcome implements ClientDialog.Modal {
        private ClientGuiScreen screen;
        private boolean visible = false;

        public Welcome() {}

        public Welcome(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void setScreen(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void show() {
            this.visible = true;
        }

        public void hide() {
            this.visible = false;
        }

        @Override
        public void close() {
            hide();
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenW, int screenH, int mouseX, int mouseY) {
            if (!visible) return;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);

            // Semi-transparent backdrop
            graphics.fill(0, 0, screenW, screenH, 0xAA000000);

            Font font = Minecraft.getInstance().font;
            int modalW = Math.min(380, screenW - 24);
            int modalH = Math.min(180, screenH - 24);
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;

            // Dialog background
            graphics.fill(modalX, modalY, modalX + modalW, modalY + modalH, 0xF5161C26);
            graphics.renderOutline(modalX, modalY, modalW, modalH, 0xFF00E676);
            graphics.renderOutline(modalX + 1, modalY + 1, modalW - 2, modalH - 2, 0x8800E676);

            // Title
            String title = "§a▶ " + Component.translatable("gui.gtcalcboard.welcome.title").getString();
            var titleLines = font.split(Component.literal(title), modalW - 24);
            int curY = modalY + 12;
            for (var tl : titleLines) {
                graphics.drawString(font, tl, modalX + 12, curY, 0xFFFFFFFF, false);
                curY += 11;
            }
            curY += 2;

            // Body Text
            String desc = Component.translatable("gui.gtcalcboard.welcome.desc").getString();
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal("§7" + desc), modalW - 24);
            for (int i = 0; i < Math.min(5, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), modalX + 12, curY + i * 11, 0xFFDDDDDD, false);
            }

            int btnW = (modalW - 32) / 2;
            int btnH = 22;
            int startBtnX = modalX + modalW - btnW - 12;
            int startBtnY = modalY + modalH - btnH - 10;

            int closeBtnX = modalX + 12;
            int closeBtnY = startBtnY;

            drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.welcome.skip").getString(), closeBtnX, closeBtnY, btnW, btnH, mouseX, mouseY, 0xFF888888, 0xFF3E475A);
            drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.welcome.start").getString(), startBtnX, startBtnY, btnW, btnH, mouseX, mouseY, 0xFF00FF88, 0xFF1D5A3A);

            graphics.pose().popPose();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int w = screen != null ? screen.width : (Minecraft.getInstance() != null && Minecraft.getInstance().getWindow() != null ? Minecraft.getInstance().getWindow().getGuiScaledWidth() : 800);
            int h = screen != null ? screen.height : (Minecraft.getInstance() != null && Minecraft.getInstance().getWindow() != null ? Minecraft.getInstance().getWindow().getGuiScaledHeight() : 600);
            return mouseClicked(mouseX, mouseY, button, w, h);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            return mouseClicked(screen, screenWidth, screenHeight, mouseX, mouseY, button);
        }

        public boolean mouseClicked(ClientGuiScreen screen, int screenW, int screenH, double mouseX, double mouseY, int button) {
            if (!visible || button != 0) return false;

            int modalW = Math.min(380, screenW - 24);
            int modalH = Math.min(180, screenH - 24);
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;

            int btnW = (modalW - 32) / 2;
            int btnH = 22;
            int startBtnX = modalX + modalW - btnW - 12;
            int startBtnY = modalY + modalH - btnH - 10;

            int closeBtnX = modalX + 12;
            int closeBtnY = startBtnY;

            if (mouseX >= startBtnX && mouseX <= startBtnX + btnW && mouseY >= startBtnY && mouseY <= startBtnY + btnH) {
                hide();
                ClientTutorial.getInstance().startFastTrack(screen);
                return true;
            }

            if (mouseX >= closeBtnX && mouseX <= closeBtnX + btnW && mouseY >= closeBtnY && mouseY <= closeBtnY + btnH) {
                hide();
                return true;
            }

            return true; // Modal blocks underlying clicks
        }

        private void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textColor, int bgHover) {
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            graphics.fill(bx, by, bx + bw, by + bh, hover ? bgHover : 0xFF222834);
            graphics.renderOutline(bx, by, bw, bh, hover ? 0xFF00E676 : 0xFF3D4B66);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, textColor);
        }
    }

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
            this.isCreateNewPage = false;
            this.visible = true;
        }

        public void openForCreateNewPage() {
            this.targetPageIndex = -1;
            this.isCreateNewPage = true;
            this.visible = true;
        }

        public void close() {
            this.visible = false;
            this.targetPageIndex = -1;
            this.isCreateNewPage = false;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenW, int screenH, int mouseX, int mouseY) {
            if (!visible) return;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();

            // 1. Dark semi-transparent full screen backdrop
            graphics.fill(0, 0, screenW, screenH, 0x88000000);

            int modalW = Math.min(340, screenW - 24);
            int modalH = 115;
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;
            Font font = Minecraft.getInstance().font;

            // 2. Modal Window Box
            graphics.fill(modalX, modalY, modalX + modalW, modalY + modalH, 0xF5161C26);
            graphics.renderOutline(modalX, modalY, modalW, modalH, 0xFF00E676);
            graphics.renderOutline(modalX + 1, modalY + 1, modalW - 2, modalH - 2, 0x6600E676);

            // Header Title
            graphics.drawString(font, "§a▶ " + Component.translatable("gui.gtcalcboard.tutorial.exit_dialog.title").getString(), modalX + 12, modalY + 10, 0xFFFFFFFF, false);

            // Description / Warning Text
            String desc = Component.translatable("gui.gtcalcboard.tutorial.exit_dialog.desc").getString();
            desc = desc.replace("\\n", "\n");
            List<net.minecraft.util.FormattedCharSequence> allLines = new ArrayList<>();
            for (String paragraph : desc.split("\n")) {
                allLines.addAll(font.split(Component.literal("§7" + paragraph), modalW - 24));
            }
            for (int i = 0; i < Math.min(4, allLines.size()); i++) {
                graphics.drawString(font, allLines.get(i), modalX + 12, modalY + 28 + i * 11, 0xFFDDDDDD, false);
            }

            int btnW = (modalW - 32) / 2;
            int btnH = 20;
            int cancelBtnX = modalX + 12;
            int cancelBtnY = modalY + modalH - btnH - 10;

            int confirmBtnX = modalX + modalW - btnW - 12;
            int confirmBtnY = cancelBtnY;

            drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.tutorial.exit_dialog.cancel").getString(), cancelBtnX, cancelBtnY, btnW, btnH, mouseX, mouseY, 0xFFFFFFFF, 0xFF282E3B, 0xFF3D4455);
            drawBtn(graphics, font, Component.translatable("gui.gtcalcboard.tutorial.exit_dialog.confirm").getString(), confirmBtnX, confirmBtnY, btnW, btnH, mouseX, mouseY, 0xFFFF7777, 0xFF4A1F26, 0xFF883344);

            graphics.pose().popPose();
        }

        private void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol, int bg, int border) {
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            int activeBg = hover ? (bg + 0x00151515) : bg;
            int activeBorder = hover ? 0xFFFFFFFF : border;
            graphics.fill(bx, by, bx + bw, by + bh, activeBg);
            graphics.renderOutline(bx, by, bw, bh, activeBorder);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, textCol);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
            if (!visible || button != 0) return false;

            int modalW = Math.min(340, screenW - 24);
            int modalH = 115;
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;

            int btnW = (modalW - 32) / 2;
            int btnH = 20;
            int cancelBtnX = modalX + 12;
            int cancelBtnY = modalY + modalH - btnH - 10;

            int confirmBtnX = modalX + modalW - btnW - 12;
            int confirmBtnY = cancelBtnY;

            // Clicked Cancel
            if (mouseX >= cancelBtnX && mouseX <= cancelBtnX + btnW && mouseY >= cancelBtnY && mouseY <= cancelBtnY + btnH) {
                close();
                Minecraft.getInstance().getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
                );
                return true;
            }

            // Clicked Confirm (Exit Tutorial & Switch)
            if (mouseX >= confirmBtnX && mouseX <= confirmBtnX + btnW && mouseY >= confirmBtnY && mouseY <= confirmBtnY + btnH) {
                executeExitAndSwitch();
                return true;
            }

            // Absorb clicks inside modal
            if (mouseX >= modalX && mouseX <= modalX + modalW && mouseY >= modalY && mouseY <= modalY + modalH) {
                return true;
            }

            // Clicked outside modal -> cancel
            close();
            return true;
        }

        private void executeExitAndSwitch() {
            ClientTutorial.getInstance().stopTutorial();

            if (isCreateNewPage) {
                ApiStorage bm = ApiStorage.getInstance();
                bm.addPage("Page " + (bm.getPages().size() + 1));
                parent.rebuildWidgets();
            } else if (targetPageIndex >= 0) {
                ApiStorage bm = ApiStorage.getInstance();
                List<ApiStoragePages.Page> openPages = bm.getOpenPages();
                if (targetPageIndex < openPages.size()) {
                    parent.openPage(openPages.get(targetPageIndex).getId());
                }
            }

            close();
            Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_OUT, 1.0F)
            );
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                executeExitAndSwitch();
                return true;
            }
            return true;
        }
    }

    /**
     * Modal dialog for selecting onboarding tracks and topic-based academy chapters.
     */
    public static class Launcher implements ClientDialog.Modal {
        private static final int FOOTER_HOTKEY_BTN_WIDTH = 124;
        private static final int FOOTER_HOTKEY_BTN_HEIGHT = 16;

        private ClientGuiScreen screen;
        private boolean visible = false;

        public Launcher() {}

        public Launcher(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void setScreen(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void open() {
            this.visible = true;
        }

        @Override
        public void close() {
            this.visible = false;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenW, int screenH, int mouseX, int mouseY) {
            if (!visible) return;

            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 700.0f);
            graphics.fill(0, 0, screenW, screenH, 0xAA000000);

            Font font = Minecraft.getInstance().font;
            int modalW = Math.min(500, screenW - 20);
            int modalH = Math.min(320, screenH - 20);
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;

            renderBackground(graphics, modalX, modalY, modalW, modalH);
            renderHeader(graphics, font, modalX, modalY, modalW, mouseX, mouseY);
            renderFastTrackCard(graphics, font, modalX + 12, modalY + 30, modalW - 24, mouseX, mouseY);
            renderChapterGrid(graphics, font, modalX + 12, modalY + 104, modalW - 24, mouseX, mouseY);
            renderFooter(graphics, font, modalX + 12, modalY + modalH - 26, modalW - 24, mouseX, mouseY);

            graphics.pose().popPose();
        }

        private void renderBackground(GuiGraphics graphics, int x, int y, int w, int h) {
            graphics.fill(x, y, x + w, y + h, 0xF5161C26);
            graphics.renderOutline(x, y, w, h, 0xFF00E676);
            graphics.renderOutline(x + 1, y + 1, w - 2, h - 2, 0x6600E676);
        }

        private void renderHeader(GuiGraphics graphics, Font font, int x, int y, int w, int mx, int my) {
            String title = "§a▶ " + Component.translatable("gui.gtcalcboard.tutorial.launcher.title").getString();
            graphics.drawString(font, title, x + 12, y + 10, 0xFFFFFFFF, false);

            boolean closeHov = mx >= x + w - 22 && mx <= x + w - 8 && my >= y + 8 && my <= y + 22;
            graphics.drawString(font, "✕", x + w - 18, y + 10, closeHov ? 0xFFFFFFFF : 0xFF888888, false);
        }

        private void renderFastTrackCard(GuiGraphics graphics, Font font, int x, int y, int w, int mx, int my) {
            int cardH = 58;
            graphics.fill(x, y, x + w, y + cardH, 0xFF1C2432);
            graphics.renderOutline(x, y, w, cardH, 0xFF00E676);

            String title = "⚡ " + Component.translatable("gui.gtcalcboard.tutorial.fast_track.title").getString();
            graphics.drawString(font, title, x + 8, y + 8, 0xFF55FF88, false);

            String desc = Component.translatable("gui.gtcalcboard.tutorial.fast_track.desc").getString();
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal("§7" + desc), w - 110);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), x + 8, y + 24 + i * 11, 0xFFCCCCCC, false);
            }

            int btnW = 86;
            int btnH = 20;
            int btnX = x + w - btnW - 8;
            int btnY = y + (cardH - btnH) / 2;
            String btnText = "▶ " + Component.translatable("gui.gtcalcboard.tutorial.launcher.start").getString();
            drawButton(graphics, font, btnText, btnX, btnY, btnW, btnH, mx, my, 0xFF00FF88, 0xFF1B4D3E);
        }

        private void renderChapterGrid(GuiGraphics graphics, Font font, int x, int y, int w, int mx, int my) {
            String header = "── " + Component.translatable("gui.gtcalcboard.tutorial.launcher.academy_header").getString() + " ──";
            graphics.drawCenteredString(font, header, x + w / 2, y, 0xFF888888);

            List<ClientTutorial.Chapter> chapterList = ClientTutorialTracks.getInstance().getChapters();
            int gridY = y + 14;
            int cardW = (w - 8) / 2;
            int cardH = 68;

            for (int i = 0; i < Math.min(4, chapterList.size()); i++) {
                ClientTutorial.Chapter ch = chapterList.get(i);
                int cx = x + (i % 2) * (cardW + 8);
                int cy = gridY + (i / 2) * (cardH + 6);
                renderChapterCard(graphics, font, ch, cx, cy, cardW, cardH, mx, my);
            }
        }

        private void renderChapterCard(GuiGraphics graphics, Font font, ClientTutorial.Chapter ch, int cx, int cy, int cw, int chH, int mx, int my) {
            graphics.fill(cx, cy, cx + cw, cy + chH, 0xFF1C2432);
            graphics.renderOutline(cx, cy, cw, chH, 0xFF3D4B66);

            graphics.drawString(font, ch.getTitle(), cx + 6, cy + 6, 0xFFE2E8F0, false);

            List<net.minecraft.util.FormattedCharSequence> lines = font.split(ch.getDescription(), cw - 12);
            for (int l = 0; l < Math.min(2, lines.size()); l++) {
                graphics.drawString(font, lines.get(l), cx + 6, cy + 19 + l * 10, 0xFF94A3B8, false);
            }

            int btnW = 68;
            int btnH = 16;
            int btnX = cx + cw - btnW - 6;
            int btnY = cy + chH - btnH - 6;
            String btnText = Component.translatable("gui.gtcalcboard.tutorial.launcher.practice").getString();
            drawButton(graphics, font, btnText, btnX, btnY, btnW, btnH, mx, my, 0xFF38BDF8, 0xFF0C4A6E);
        }

        private void renderFooter(GuiGraphics graphics, Font font, int x, int y, int w, int mx, int my) {
            boolean nudgesOn = ClientTutorial.Nudges.getInstance().isNudgesEnabled();
            int checkX = x;
            int checkY = y;
            graphics.fill(checkX, checkY, checkX + 12, checkY + 12, nudgesOn ? 0xFF0284C7 : 0xFF1E293B);
            graphics.renderOutline(checkX, checkY, 12, 12, nudgesOn ? 0xFF38BDF8 : 0xFF475569);
            if (nudgesOn) {
                graphics.drawString(font, "✔", checkX + 2, checkY + 2, 0xFFFFFFFF, false);
            }

            String nudgeLabel = Component.translatable("gui.gtcalcboard.tutorial.launcher.enable_nudges").getString();
            graphics.drawString(font, nudgeLabel, checkX + 16, checkY + 2, 0xFFCBD5E1, false);

            int hudBtnW = FOOTER_HOTKEY_BTN_WIDTH;
            int hudBtnH = FOOTER_HOTKEY_BTN_HEIGHT;
            int hudBtnX = x + w - hudBtnW;
            int hudBtnY = y - 2;
            String hudText = Component.translatable("gui.gtcalcboard.tutorial.launcher.view_hotkeys").getString();
            drawButton(graphics, font, hudText, hudBtnX, hudBtnY, hudBtnW, hudBtnH, mx, my, 0xFFCBD5E1, 0xFF2A3649);
        }

        private void drawButton(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textCol, int bgHover) {
            boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
            graphics.fill(bx, by, bx + bw, by + bh, hover ? bgHover : 0xFF1C2432);
            graphics.renderOutline(bx, by, bw, bh, hover ? textCol : 0xFF3D4B66);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + (bh - 8) / 2, textCol);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            int w = screen != null ? screen.width : (Minecraft.getInstance() != null && Minecraft.getInstance().getWindow() != null ? Minecraft.getInstance().getWindow().getGuiScaledWidth() : 800);
            int h = screen != null ? screen.height : (Minecraft.getInstance() != null && Minecraft.getInstance().getWindow() != null ? Minecraft.getInstance().getWindow().getGuiScaledHeight() : 600);
            return mouseClicked(mouseX, mouseY, button, w, h);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenW, int screenH) {
            if (!visible || button != 0) return false;

            int modalW = Math.min(500, screenW - 20);
            int modalH = Math.min(320, screenH - 20);
            int modalX = (screenW - modalW) / 2;
            int modalY = (screenH - modalH) / 2;

            if (handleHeaderClick(mouseX, mouseY, modalX, modalY, modalW)) return true;
            if (handleFastTrackClick(mouseX, mouseY, modalX + 12, modalY + 30, modalW - 24)) return true;
            if (handleChapterClick(mouseX, mouseY, modalX + 12, modalY + 104, modalW - 24)) return true;
            if (handleFooterClick(mouseX, mouseY, modalX + 12, modalY + modalH - 26, modalW - 24)) return true;

            return isInside(mouseX, mouseY, modalX, modalY, modalW, modalH);
        }

        private boolean handleHeaderClick(double mx, double my, int x, int y, int w) {
            if (isInside(mx, my, x + w - 22, y + 8, 14, 14)) {
                close();
                return true;
            }
            return false;
        }

        private boolean handleFastTrackClick(double mx, double my, int x, int y, int w) {
            int cardH = 58;
            if (isInside(mx, my, x, y, w, cardH)) {
                close();
                ClientTutorial.getInstance().startFastTrack(screen);
                return true;
            }
            return false;
        }

        private boolean handleChapterClick(double mx, double my, int x, int y, int w) {
            List<ClientTutorial.Chapter> chapterList = ClientTutorialTracks.getInstance().getChapters();
            int gridY = y + 14;
            int cardW = (w - 8) / 2;
            int cardH = 68;

            for (int i = 0; i < Math.min(4, chapterList.size()); i++) {
                ClientTutorial.Chapter ch = chapterList.get(i);
                int cx = x + (i % 2) * (cardW + 8);
                int cy = gridY + (i / 2) * (cardH + 6);

                if (isInside(mx, my, cx, cy, cardW, cardH)) {
                    close();
                    ClientTutorial.getInstance().startChapter(screen, ch.getChapterId());
                    return true;
                }
            }
            return false;
        }

        private boolean handleFooterClick(double mx, double my, int x, int y, int w) {
            if (isInside(mx, my, x, y, 160, 16)) {
                boolean current = ClientTutorial.Nudges.getInstance().isNudgesEnabled();
                ClientTutorial.Nudges.getInstance().setNudgesEnabled(!current);
                return true;
            }

            int hudBtnW = FOOTER_HOTKEY_BTN_WIDTH;
            int hudBtnH = FOOTER_HOTKEY_BTN_HEIGHT;
            int hudBtnX = x + w - hudBtnW;
            int hudBtnY = y - 2;

            if (isInside(mx, my, hudBtnX, hudBtnY, hudBtnW, hudBtnH)) {
                if (screen != null && screen.getHotkeyHudWidget() != null) {
                    screen.getHotkeyHudWidget().toggle();
                }
                return true;
            }
            return false;
        }

        private boolean isInside(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    /**
     * Interactive In-Game Manual & Tutorial Guidebook Modal Dialog.
     * Provides clear, categorized visual instructions with keycap highlights.
     */
    public static class Guide implements ClientDialog.Modal {
        private final ClientGuiScreen parent;
        private boolean visible = false;
        private int activeCategoryIndex = 0;
        private int scrollOffset = 0;

        private static final int DIALOG_WIDTH = 500;
        private static final int DIALOG_HEIGHT = 280;
        private static final int SIDEBAR_WIDTH = 145;

        public enum GuideCategory {
            BASICS("gui.gtcalcboard.guide.cat_basics", "gui.gtcalcboard.guide.basics_title", "gui.gtcalcboard.guide.basics_desc"),
            SEARCH("gui.gtcalcboard.guide.cat_search", "gui.gtcalcboard.guide.search_title", "gui.gtcalcboard.guide.search_desc"),
            WIRING("gui.gtcalcboard.guide.cat_wiring", "gui.gtcalcboard.guide.wiring_title", "gui.gtcalcboard.guide.wiring_desc"),
            MASTER("gui.gtcalcboard.guide.cat_master", "gui.gtcalcboard.guide.master_title", "gui.gtcalcboard.guide.master_desc"),
            MODULE("gui.gtcalcboard.guide.cat_module", "gui.gtcalcboard.guide.module_title", "gui.gtcalcboard.guide.module_desc"),
            PAGES("gui.gtcalcboard.guide.cat_pages", "gui.gtcalcboard.guide.pages_title", "gui.gtcalcboard.guide.pages_desc"),
            SHORTCUTS("gui.gtcalcboard.guide.cat_shortcuts", "gui.gtcalcboard.guide.shortcuts_title", "gui.gtcalcboard.guide.shortcuts_desc");

            private final String tabKey;
            private final String titleKey;
            private final String descKey;

            GuideCategory(String tabKey, String titleKey, String descKey) {
                this.tabKey = tabKey;
                this.titleKey = titleKey;
                this.descKey = descKey;
            }

            public String getTabName() {
                return Component.translatable(tabKey).getString();
            }

            public String getTitle() {
                return Component.translatable(titleKey).getString();
            }

            public String getDesc() {
                return Component.translatable(descKey).getString();
            }
        }

        public Guide(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public boolean isVisible() {
            return visible;
        }

        public void setVisible(boolean visible) {
            this.visible = visible;
            if (visible) {
                this.scrollOffset = 0;
            }
        }

        public void open() {
            setVisible(true);
        }

        public void openCategory(GuideCategory category) {
            if (category != null) {
                this.activeCategoryIndex = category.ordinal();
            }
            this.scrollOffset = 0;
            this.visible = true;
        }

        public void close() {
            setVisible(false);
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

            graphics.fill(dialogX, dialogY, dialogX + dialogW, dialogY + dialogH, 0xF0121722);
            graphics.renderOutline(dialogX, dialogY, dialogW, dialogH, 0xFF3D4B66);

            graphics.fill(dialogX, dialogY, dialogX + dialogW, dialogY + 24, 0xFF1C2433);
            graphics.drawString(font, "§e? " + Component.translatable("gui.gtcalcboard.guide.modal_title").getString(), dialogX + 10, dialogY + 8, 0xFFFFFFFF, false);

            // Close Button [✕]
            int closeX = dialogX + dialogW - 20;
            int closeY = dialogY + 4;
            boolean closeHover = mouseX >= closeX && mouseX <= closeX + 16 && mouseY >= closeY && mouseY <= closeY + 16;
            graphics.fill(closeX, closeY, closeX + 16, closeY + 16, closeHover ? 0xFF992222 : 0xFF2A3345);
            graphics.renderOutline(closeX, closeY, 16, 16, closeHover ? 0xFFFF4444 : 0xFF4A5A78);
            graphics.drawCenteredString(font, "✕", closeX + 8, closeY + 4, closeHover ? 0xFFFFFFFF : 0xFFAAAAAA);

            String tutText = "▶ " + Component.translatable("gui.gtcalcboard.tutorial_btn").getString();
            int tutBtnW = font.width(tutText) + 10;
            int tutBtnX = closeX - tutBtnW - 6;
            int tutBtnY = dialogY + 4;
            boolean tutHover = mouseX >= tutBtnX && mouseX <= tutBtnX + tutBtnW && mouseY >= tutBtnY && mouseY <= tutBtnY + 16;
            graphics.fill(tutBtnX, tutBtnY, tutBtnX + tutBtnW, tutBtnY + 16, tutHover ? 0xFF15803D : 0xFF14532D);
            graphics.renderOutline(tutBtnX, tutBtnY, tutBtnW, 16, tutHover ? 0xFF22C55E : 0xFF166534);
            graphics.drawString(font, tutText, tutBtnX + 5, tutBtnY + 4, tutHover ? 0xFFFFFFFF : 0xFF86EFAC, false);

            int sidebarX = dialogX + 6;
            int sidebarY = dialogY + 28;
            int tabH = 27;
            int tabPitch = 30;
            GuideCategory[] categories = GuideCategory.values();

            for (int i = 0; i < categories.length; i++) {
                GuideCategory cat = categories[i];
                int tabY = sidebarY + (i * tabPitch);
                boolean isSelected = (i == activeCategoryIndex);
                boolean isHovered = mouseX >= sidebarX && mouseX <= sidebarX + SIDEBAR_WIDTH && mouseY >= tabY && mouseY <= tabY + tabH;

                int tabBg = isSelected ? 0xFF25334D : (isHovered ? 0xFF1A2333 : 0xFF141C29);
                int tabBorder = isSelected ? 0xFF00E5FF : (isHovered ? 0xFF4A5F80 : 0xFF283448);

                graphics.fill(sidebarX, tabY, sidebarX + SIDEBAR_WIDTH, tabY + tabH, tabBg);
                graphics.renderOutline(sidebarX, tabY, SIDEBAR_WIDTH, tabH, tabBorder);

                if (isSelected) {
                    graphics.fill(sidebarX, tabY, sidebarX + 3, tabY + tabH, 0xFF00E5FF);
                }

                String tabText = cat.getTabName();
                String[] parts = tabText.split("\\|", 2);
                if (parts.length > 1) {
                    graphics.drawString(font, parts[0], sidebarX + 8, tabY + 4, isSelected ? 0xFF00E5FF : 0xFFE0E0E0, false);
                    graphics.drawString(font, "§7" + parts[1], sidebarX + 8, tabY + 15, isSelected ? 0xFFAADFFF : 0xFF888888, false);
                } else {
                    graphics.drawString(font, tabText, sidebarX + 8, tabY + 9, isSelected ? 0xFF00E5FF : 0xFFE0E0E0, false);
                }
            }

            graphics.fill(dialogX + SIDEBAR_WIDTH + 10, dialogY + 28, dialogX + SIDEBAR_WIDTH + 11, dialogY + dialogH - 6, 0xFF283448);

            int contentX = dialogX + SIDEBAR_WIDTH + 18;
            int contentY = dialogY + 32;
            int contentW = dialogW - SIDEBAR_WIDTH - 28;
            int contentH = dialogH - 40;

            graphics.fill(contentX - 4, contentY - 4, contentX + contentW + 4, contentY + contentH + 4, 0xFF0D121B);
            graphics.renderOutline(contentX - 4, contentY - 4, contentW + 8, contentH + 8, 0xFF222B3B);

            // Scissor viewport for smooth text scrolling
            ClientGui.Scissor.enableScissor(graphics, contentX - 2, contentY - 2, contentX + contentW + 2, contentY + contentH + 2);

            GuideCategory activeCat = categories[activeCategoryIndex];
            int renderY = contentY - scrollOffset;

            // Category Title
            graphics.drawString(font, activeCat.getTitle(), contentX, renderY, 0xFFFFE066, false);
            renderY += 16;
            graphics.fill(contentX, renderY - 4, contentX + contentW - 10, renderY - 3, 0xFF3D4B66);
            renderY += 4;

            // Description Paragraphs
            String desc = activeCat.getDesc();
            String[] lines = desc.split("\n");

            for (String rawLine : lines) {
                String trimmed = rawLine.trim();
                if (trimmed.isEmpty()) {
                    renderY += 6;
                    continue;
                }

                if (trimmed.startsWith("###")) {
                    // Sub-heading
                    String h = trimmed.substring(3).trim();
                    renderY += 4;
                    graphics.drawString(font, h, contentX, renderY, 0xFF00E5FF, false);
                    renderY += 12;
                } else if (trimmed.startsWith(">")) {
                    // Tip Box Highlight
                    String tip = trimmed.substring(1).trim();
                    var tipLines = font.split(Component.literal(tip), contentW - 20);
                    int boxH = tipLines.size() * 10 + 8;

                    graphics.fill(contentX, renderY, contentX + contentW - 8, renderY + boxH, 0xFF17281E);
                    graphics.renderOutline(contentX, renderY, contentW - 8, boxH, 0xFF33AA66);
                    graphics.fill(contentX, renderY, contentX + 3, renderY + boxH, 0xFF55FF88);

                    int ty = renderY + 4;
                    for (var tl : tipLines) {
                        graphics.drawString(font, tl, contentX + 8, ty, 0xFF99FFB3, false);
                        ty += 10;
                    }
                    renderY += boxH + 6;
                } else {
                    // Normal Bullet or text
                    var wrapped = font.split(Component.literal(trimmed), contentW - 10);
                    for (var cl : wrapped) {
                        graphics.drawString(font, cl, contentX, renderY, 0xFFDDDDDD, false);
                        renderY += 11;
                    }
                }
            }

            ClientGui.Scissor.disableScissor(graphics);
            graphics.pose().popPose();
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;

            int screenWidth = parent.width;
            int screenHeight = parent.height;
            int dialogW = Math.min(DIALOG_WIDTH, screenWidth - 24);
            int dialogH = Math.min(DIALOG_HEIGHT, screenHeight - 24);
            int dialogX = (screenWidth - dialogW) / 2;
            int dialogY = (screenHeight - dialogH) / 2;

            // Check if inside dialog
            if (mouseX < dialogX || mouseX > dialogX + dialogW || mouseY < dialogY || mouseY > dialogY + dialogH) {
                close();
                return true;
            }

            // Close button click
            int closeX = dialogX + dialogW - 20;
            int closeY = dialogY + 4;
            if (mouseX >= closeX && mouseX <= closeX + 16 && mouseY >= closeY && mouseY <= closeY + 16) {
                close();
                return true;
            }

            String tutText = "▶ " + Component.translatable("gui.gtcalcboard.tutorial_btn").getString();
            int tutBtnW = Minecraft.getInstance().font.width(tutText) + 10;
            int tutBtnX = closeX - tutBtnW - 6;
            int tutBtnY = dialogY + 4;
            if (mouseX >= tutBtnX && mouseX <= tutBtnX + tutBtnW && mouseY >= tutBtnY && mouseY <= tutBtnY + 16) {
                close();
                com.gtceu.calcboard.ClientTutorial.getInstance().startTutorial(parent);
                return true;
            }

            // Sidebar Tab selection
            int sidebarX = dialogX + 6;
            int sidebarY = dialogY + 28;
            int tabH = 27;
            int tabPitch = 30;
            GuideCategory[] categories = GuideCategory.values();

            for (int i = 0; i < categories.length; i++) {
                int tabY = sidebarY + (i * tabPitch);
                if (mouseX >= sidebarX && mouseX <= sidebarX + SIDEBAR_WIDTH && mouseY >= tabY && mouseY <= tabY + tabH) {
                    if (activeCategoryIndex != i) {
                        activeCategoryIndex = i;
                        scrollOffset = 0;
                        Minecraft.getInstance().getSoundManager().play(
                                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.1F
                                )
                        );
                    }
                    return true;
                }
            }

            return true;
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;

            int screenWidth = parent.width;
            int screenHeight = parent.height;
            int dialogW = Math.min(DIALOG_WIDTH, screenWidth - 24);
            int dialogH = Math.min(DIALOG_HEIGHT, screenHeight - 24);
            int dialogX = (screenWidth - dialogW) / 2;
            int dialogY = (screenHeight - dialogH) / 2;

            int contentX = dialogX + SIDEBAR_WIDTH + 18;
            int contentY = dialogY + 32;
            int contentW = dialogW - SIDEBAR_WIDTH - 28;
            int contentH = dialogH - 40;

            if (mouseX >= contentX && mouseX <= contentX + contentW && mouseY >= contentY && mouseY <= contentY + contentH) {
                scrollOffset = Math.max(0, Math.min(300, scrollOffset - (int) (delta * 20)));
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

            // Arrow Up / Down for scrolling
            if (keyCode == GLFW.GLFW_KEY_UP) {
                scrollOffset = Math.max(0, scrollOffset - 20);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                scrollOffset = Math.min(300, scrollOffset + 20);
                return true;
            }

            // Arrow Left / Right for tab switching
            if (keyCode == GLFW.GLFW_KEY_LEFT) {
                activeCategoryIndex = (activeCategoryIndex - 1 + GuideCategory.values().length) % GuideCategory.values().length;
                scrollOffset = 0;
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                activeCategoryIndex = (activeCategoryIndex + 1) % GuideCategory.values().length;
                scrollOffset = 0;
                return true;
            }

            return true;
        }
    }
}
