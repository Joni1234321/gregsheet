package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreSolverOres.OreChoice;
import com.gtceu.calcboard.CoreSolverOres.OreSlot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

public final class ClientDialogEdit {
    private ClientDialogEdit() {}

    private static final int SWATCH_SIZE = 14;
    private static final int SWATCH_STEP = SWATCH_SIZE + 5;
    private static final int SAVE_BTN_W = 70;
    private static final int SAVE_BTN_H = 18;

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static void playClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), pitch));
    }

    /** Backdrop, body and coloured header shared by the Box and Note editors. */
    private static void renderEditorFrame(GuiGraphics graphics, Font font, int screenW, int screenH, int x, int y, int w, int h, int color, String titleKey) {
        graphics.fill(0, 0, screenW, screenH, 0x88000000);
        graphics.fill(x, y, x + w, y + h, 0xF0181F2A);
        graphics.renderOutline(x, y, w, h, (color & 0x00FFFFFF) | 0xCC000000);
        graphics.fill(x, y, x + w, y + 24, (color & 0x00FFFFFF) | 0x99000000);
        graphics.drawString(font, Component.translatable(titleKey).getString(), x + 10, y + 8, 0xFFFFFFFF, true);
    }

    private static void renderSwatches(GuiGraphics graphics, int[] palette, int x, int y, int selectedColor, int mouseX, int mouseY) {
        for (int i = 0; i < palette.length; i++) {
            int col = palette[i];
            int sx = x + i * SWATCH_STEP;
            boolean isCur = col == selectedColor;
            boolean hover = inside(mouseX, mouseY, sx, y, SWATCH_SIZE, SWATCH_SIZE);
            graphics.fill(sx, y, sx + SWATCH_SIZE, y + SWATCH_SIZE, col);
            graphics.renderOutline(sx, y, SWATCH_SIZE, SWATCH_SIZE, isCur ? 0xFFFFFFFF : (hover ? 0xCCFFFFFF : 0x44000000));
            if (isCur) {
                graphics.renderOutline(sx - 1, y - 1, SWATCH_SIZE + 2, SWATCH_SIZE + 2, 0xFF00FFFF);
            }
        }
    }

    /** Index of the swatch under the mouse, or -1. */
    private static int swatchAt(int[] palette, int x, int y, double mouseX, double mouseY) {
        for (int i = 0; i < palette.length; i++) {
            if (inside(mouseX, mouseY, x + i * SWATCH_STEP, y, SWATCH_SIZE, SWATCH_SIZE)) return i;
        }
        return -1;
    }

    /** The [Save] [Cancel] pair in the bottom-right corner; the Cancel button is the right one. */
    private static void renderSaveCancel(GuiGraphics graphics, Font font, int right, int btnY, int mouseX, int mouseY) {
        int saveX = right - SAVE_BTN_W * 2 - 18;
        int cancelX = right - SAVE_BTN_W - 12;
        boolean saveHover = inside(mouseX, mouseY, saveX, btnY, SAVE_BTN_W, SAVE_BTN_H);
        boolean cancelHover = inside(mouseX, mouseY, cancelX, btnY, SAVE_BTN_W, SAVE_BTN_H);

        graphics.fill(saveX, btnY, saveX + SAVE_BTN_W, btnY + SAVE_BTN_H, saveHover ? 0xFF2A5A38 : 0xFF1C3524);
        graphics.renderOutline(saveX, btnY, SAVE_BTN_W, SAVE_BTN_H, saveHover ? 0xFF55FF88 : 0xFF3B774E);
        String saveTxt = "✔ " + Component.translatable("gui.gtcalcboard.save").getString();
        graphics.drawString(font, saveTxt, saveX + (SAVE_BTN_W - font.width(saveTxt)) / 2, btnY + 5, 0xFF55FF88, false);

        graphics.fill(cancelX, btnY, cancelX + SAVE_BTN_W, btnY + SAVE_BTN_H, cancelHover ? 0xFF444444 : 0xFF2A2A2A);
        graphics.renderOutline(cancelX, btnY, SAVE_BTN_W, SAVE_BTN_H, cancelHover ? 0xFFCCCCCC : 0xFF666666);
        String cancelTxt = "✕ " + Component.translatable("gui.gtcalcboard.cancel").getString();
        graphics.drawString(font, cancelTxt, cancelX + (SAVE_BTN_W - font.width(cancelTxt)) / 2, btnY + 5, 0xFFCCCCCC, false);
    }

    /** 1 for Save, 2 for Cancel, 0 for neither. */
    private static int saveCancelAt(int right, int btnY, double mouseX, double mouseY) {
        if (inside(mouseX, mouseY, right - SAVE_BTN_W * 2 - 18, btnY, SAVE_BTN_W, SAVE_BTN_H)) return 1;
        if (inside(mouseX, mouseY, right - SAVE_BTN_W - 12, btnY, SAVE_BTN_W, SAVE_BTN_H)) return 2;
        return 0;
    }

    private static boolean isEnter(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
    }

    /**
     * Modal dialog for editing Frame Title and Theme Color.
     */
    public static class Box implements ClientDialog.Modal {
        private static final int DIALOG_W = 300;

        private final ClientGuiScreen parent;
        private boolean visible = false;
        private CoreModelBox targetFrame = null;

        private EditBox titleInput;
        private EditBox targetCapacityInput;
        private int selectedColor;
        private boolean sharedMachineMode;
        private String initialTitle;
        private int initialColor;
        private boolean initialSharedMode;
        private double initialTargetCapacity;

        public Box(ClientGuiScreen parent) {
            this.parent = parent;
        }

        private int dialogHeight() {
            return sharedMachineMode ? 186 : 158;
        }

        public void open(CoreModelBox frame) {
            if (frame == null) return;
            this.targetFrame = frame;
            this.selectedColor = frame.getColor();
            this.sharedMachineMode = frame.isSharedMachineFrame();
            this.initialTitle = frame.getTitle() != null ? frame.getTitle() : "";
            this.initialColor = frame.getColor();
            this.initialSharedMode = frame.isSharedMachineFrame();
            this.initialTargetCapacity = frame.getTargetPoolCapacity();
            this.visible = true;

            Font font = Minecraft.getInstance().font;
            int x = (parent.width - DIALOG_W) / 2;
            int y = (parent.height - dialogHeight()) / 2;

            this.titleInput = new EditBox(font, x + 16, y + 42, DIALOG_W - 32, 18, Component.literal("Title"));
            this.titleInput.setMaxLength(64);
            this.titleInput.setCanLoseFocus(true);
            this.titleInput.setValue(initialTitle);

            this.targetCapacityInput = new EditBox(font, x + 120, y + 124, 45, 16, Component.literal("Capacity"));
            this.targetCapacityInput.setMaxLength(8);
            this.targetCapacityInput.setCanLoseFocus(true);
            this.targetCapacityInput.setValue(String.format(Locale.ROOT, "%.1f", frame.getTargetPoolCapacity()));
            switchFocus(this.titleInput);
        }

        private void switchFocus(EditBox target) {
            titleInput.setFocused(titleInput == target);
            targetCapacityInput.setFocused(targetCapacityInput == target);
        }

        @Override
        public void close() {
            this.visible = false;
            this.targetFrame = null;
            this.titleInput = null;
            this.targetCapacityInput = null;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        /** The capacity box starts after its label, or at x + 120 when the label is short. */
        private static int capacityInputX(Font font, int x) {
            return Math.max(x + 16 + font.width(Component.translatable("gui.gtcalcboard.frame.target_capacity").getString()) + 6, x + 120);
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible || targetFrame == null) return;
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            int dialogH = dialogHeight();
            int x = (context.screenWidth() - DIALOG_W) / 2;
            int y = (context.screenHeight() - dialogH) / 2;

            renderEditorFrame(graphics, font, context.screenWidth(), context.screenHeight(), x, y, DIALOG_W, dialogH, selectedColor, "gui.gtcalcboard.frame_edit_title");
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame_label_title").getString(), x + 16, y + 31, 0xFF94A3B8, false);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame_label_color").getString(), x + 16, y + 68, 0xFF94A3B8, false);
            renderSwatches(graphics, CoreModelBox.PALETTE, x + 16, y + 80, selectedColor, mouseX, mouseY);

            // Shared machine pool checkbox
            int cbY = y + 104;
            int cbX = x + 16;
            boolean cbHover = mouseX >= cbX && mouseX <= x + DIALOG_W - 16 && mouseY >= cbY - 2 && mouseY <= cbY + 14;
            graphics.fill(cbX, cbY, cbX + 12, cbY + 12, sharedMachineMode ? 0xFF10B981 : 0xFF1E293B);
            graphics.renderOutline(cbX, cbY, 12, 12, cbHover ? 0xFFFFFFFF : 0xFF64748B);
            if (sharedMachineMode) {
                graphics.drawString(font, "✔", cbX + 2, cbY + 2, 0xFFFFFFFF, false);
            }
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame_label_shared_machine").getString(), cbX + 18, cbY + 2, cbHover ? 0xFFFFFFFF : 0xFFCBD5E1, false);

            // Target capacity and Balance button, shared machine mode only
            if (sharedMachineMode) {
                int capY = y + 124;
                graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame.target_capacity").getString(), x + 16, capY + 4, 0xFF94A3B8, false);
                int capInputX = capacityInputX(font, x);
                targetCapacityInput.setX(capInputX);
                targetCapacityInput.setY(capY + 1);
                targetCapacityInput.render(graphics, mouseX, mouseY, 0);

                int ratioBtnX = capInputX + 48;
                int ratioBtnW = (x + DIALOG_W - 16) - ratioBtnX;
                boolean ratioHover = inside(mouseX, mouseY, ratioBtnX, capY, ratioBtnW, 16);
                graphics.fill(ratioBtnX, capY, ratioBtnX + ratioBtnW, capY + 16, ratioHover ? 0xFF2563EB : 0xFF1D4ED8);
                graphics.renderOutline(ratioBtnX, capY, ratioBtnW, 16, ratioHover ? 0xFF93C5FD : 0xFF3B82F6);
                String ratioTxt = "⚖ " + Component.translatable("gui.gtcalcboard.frame.btn_auto_ratio").getString();
                graphics.drawString(font, ratioTxt, ratioBtnX + Math.max(2, (ratioBtnW - font.width(ratioTxt)) / 2), capY + 4, 0xFFFFFFFF, false);
            }

            titleInput.setX(x + 16);
            titleInput.setY(y + 42);
            titleInput.render(graphics, mouseX, mouseY, 0);

            renderSaveCancel(graphics, font, x + DIALOG_W, y + dialogH - SAVE_BTN_H - 8, mouseX, mouseY);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || targetFrame == null) return false;

            int dialogH = dialogHeight();
            int x = (parent.width - DIALOG_W) / 2;
            int y = (parent.height - dialogH) / 2;

            if (!inside(mouseX, mouseY, x, y, DIALOG_W, dialogH)) {
                close();
                return true;
            }

            int swatch = swatchAt(CoreModelBox.PALETTE, x + 16, y + 80, mouseX, mouseY);
            if (swatch >= 0) {
                selectedColor = CoreModelBox.PALETTE[swatch];
                playClick(1.2F);
                return true;
            }

            int cbY = y + 104;
            if (mouseX >= x + 16 && mouseX <= x + DIALOG_W - 16 && mouseY >= cbY - 2 && mouseY <= cbY + 14) {
                sharedMachineMode = !sharedMachineMode;
                playClick(1.1F);
                return true;
            }

            if (sharedMachineMode) {
                int capY = y + 124;
                int capInputX = capacityInputX(Minecraft.getInstance().font, x);
                targetCapacityInput.setX(capInputX);
                targetCapacityInput.setY(capY + 1);
                if (targetCapacityInput.mouseClicked(mouseX, mouseY, button)) {
                    switchFocus(targetCapacityInput);
                    return true;
                }
                int ratioBtnX = capInputX + 48;
                if (inside(mouseX, mouseY, ratioBtnX, capY, (x + DIALOG_W - 16) - ratioBtnX, 16)) {
                    double cap = parseTargetCapacity();
                    commitSave();
                    executeAutoRatioFromDialog(cap);
                    return true;
                }
            }

            titleInput.setX(x + 16);
            titleInput.setY(y + 42);
            if (titleInput.mouseClicked(mouseX, mouseY, button)) {
                switchFocus(titleInput);
                return true;
            }

            int clicked = saveCancelAt(x + DIALOG_W, y + dialogH - SAVE_BTN_H - 8, mouseX, mouseY);
            if (clicked == 1) {
                commitSave();
            } else if (clicked == 2) {
                close();
            }
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (isEnter(keyCode)) {
                commitSave();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_TAB && sharedMachineMode) {
                switchFocus(titleInput.isFocused() ? targetCapacityInput : titleInput);
                return true;
            }
            if (titleInput.isFocused() && titleInput.keyPressed(keyCode, scanCode, modifiers)) return true;
            if (targetCapacityInput.isFocused()) targetCapacityInput.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (titleInput.isFocused()) {
                return titleInput.charTyped(codePoint, modifiers);
            }
            if (targetCapacityInput.isFocused()) {
                return targetCapacityInput.charTyped(codePoint, modifiers);
            }
            return true;
        }

        private void commitSave() {
            if (targetFrame != null) {
                String newTitle = titleInput.getValue().trim();
                if (newTitle.isEmpty()) {
                    newTitle = initialTitle;
                }
                double newCapacity = parseTargetCapacity();
                boolean changed = !Objects.equals(initialTitle, newTitle)
                        || initialColor != selectedColor
                        || initialSharedMode != sharedMachineMode
                        || Math.abs(initialTargetCapacity - newCapacity) > 0.0001;

                if (changed) {
                    CoreHistoryCommands.LayoutSnapshot layoutBefore = CoreHistoryCommands.LayoutSnapshot.capture(parent.getGraph(), targetFrame);
                    targetFrame.setTitle(newTitle);
                    targetFrame.setColor(selectedColor);
                    targetFrame.setSharedMachineFrame(sharedMachineMode);
                    targetFrame.setTargetPoolCapacity(newCapacity);
                    CoreHistory.Command command = new CoreHistoryCommands.ModifyFrame(
                            targetFrame.getId(),
                            initialTitle, newTitle,
                            initialColor, selectedColor,
                            initialSharedMode, sharedMachineMode,
                            initialTargetCapacity, newCapacity
                    );
                    // Turning the shared machine layout on or off restacks the machines, so undo must restore their positions.
                    parent.recordCommand(initialSharedMode != sharedMachineMode
                            ? new CoreHistoryCommands.RestoreLayoutOnUndo(command, layoutBefore)
                            : command);
                    parent.markSummaryDirty();
                }
                playClick(1.0F);
            }
            close();
        }

        private double parseTargetCapacity() {
            if (targetCapacityInput == null) return initialTargetCapacity;
            try {
                return Math.max(0.01, Double.parseDouble(targetCapacityInput.getValue().trim()));
            } catch (NumberFormatException ignored) {
                return initialTargetCapacity;
            }
        }

        private void executeAutoRatioFromDialog(double targetCapacity) {
            CoreModelGraph graph = parent.getGraph();
            if (graph == null || targetFrame == null) return;

            Map<String, Double> oldCounts = new HashMap<>();
            for (CoreModelNode n : graph.getNodes()) {
                oldCounts.put(n.getId(), n.getMachineCount());
            }

            CoreSolverBalance.Mode mode = Screen.hasAltDown() ? CoreSolverBalance.Mode.FRACTIONAL
                    : (Screen.hasShiftDown() ? CoreSolverBalance.Mode.HARMONIZED
                    : (CoreStorage.getInstance().isAutoRatioFractionalDefault() ? CoreSolverBalance.Mode.FRACTIONAL : CoreSolverBalance.Mode.INTEGER_CEIL));

            int changed = CoreSolver.autoRatioFromSharedPool(graph, targetFrame, targetCapacity, mode);
            if (changed <= 0) {
                ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.pool_auto_ratio_empty")));
                playClick(0.8F);
                return;
            }

            List<CoreHistory.Command> subCmds = new ArrayList<>();
            for (CoreModelNode n : graph.getNodes()) {
                double oldC = oldCounts.getOrDefault(n.getId(), 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) {
                    subCmds.add(CoreHistoryCommands.ModifyProperty.machineCount(n.getId(), oldC, newC));
                }
            }
            if (!subCmds.isEmpty()) {
                parent.recordCommand(new CoreHistoryCommands.Compound(subCmds, "Pool Auto Ratio: " + targetFrame.getTitle()));
            }

            String capStr = String.format(Locale.ROOT, "%.1f", targetCapacity);
            ClientGuiWidgets.Notice.show(Component.literal("§a⚖ ").append(Component.translatable("message.gtcalcboard.pool_auto_ratio_success", changed, targetFrame.getTitle(), capStr)));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
            parent.rebuildWidgets();
        }
    }

    /**
     * Modal dialog for editing Sticky Note Title, Multi-line Content, and Theme Color.
     */
    public static class Note implements ClientDialog.Modal {
        private static final int DIALOG_W = 320;
        private static final int DIALOG_H = 240;

        private final ClientGuiScreen parent;
        private boolean visible = false;
        private CoreModelBox.Note targetNote = null;

        private EditBox titleInput;
        private ClientGuiWidgets.BoardEditBox contentInput;
        private int selectedColor;
        private String initialTitle;
        private String initialContent;
        private int initialColor;

        public Note(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public void open(CoreModelBox.Note note) {
            if (note == null) return;
            this.targetNote = note;
            this.selectedColor = note.getColor();
            this.initialTitle = note.getTitle() != null ? note.getTitle() : "";
            this.initialContent = note.getContent() != null ? note.getContent() : "";
            this.initialColor = note.getColor();
            this.visible = true;

            Font font = Minecraft.getInstance().font;
            int x = (parent.width - DIALOG_W) / 2;
            int y = (parent.height - DIALOG_H) / 2;

            this.titleInput = new EditBox(font, x + 16, y + 42, DIALOG_W - 32, 18, Component.literal("Title"));
            this.titleInput.setMaxLength(64);
            this.titleInput.setCanLoseFocus(true);
            this.titleInput.setValue(initialTitle);
            this.titleInput.setFocused(false);

            this.contentInput = new ClientGuiWidgets.BoardEditBox(font, x + 16, y + 82, DIALOG_W - 32, 90, Component.literal(""), Component.literal("Content"));
            this.contentInput.setCharacterLimit(1024);
            this.contentInput.setValue(initialContent);
            this.contentInput.setFocused(true);
        }

        @Override
        public void close() {
            this.visible = false;
            this.targetNote = null;
            this.titleInput = null;
            this.contentInput = null;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible || targetNote == null) return;
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            int x = (context.screenWidth() - DIALOG_W) / 2;
            int y = (context.screenHeight() - DIALOG_H) / 2;

            renderEditorFrame(graphics, font, context.screenWidth(), context.screenHeight(), x, y, DIALOG_W, DIALOG_H, selectedColor, "gui.gtcalcboard.note_edit_title");
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.note_label_title").getString(), x + 16, y + 31, 0xFF94A3B8, false);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.note_label_content").getString(), x + 16, y + 71, 0xFF94A3B8, false);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame_label_color").getString(), x + 16, y + 180, 0xFF94A3B8, false);
            renderSwatches(graphics, CoreModelBox.Note.PALETTE, x + 16, y + 192, selectedColor, mouseX, mouseY);

            titleInput.setX(x + 16);
            titleInput.setY(y + 42);
            titleInput.render(graphics, mouseX, mouseY, 0);
            contentInput.setX(x + 16);
            contentInput.setY(y + 82);
            contentInput.render(graphics, mouseX, mouseY, 0);

            renderSaveCancel(graphics, font, x + DIALOG_W, y + DIALOG_H - SAVE_BTN_H - 10, mouseX, mouseY);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || targetNote == null) return false;

            int x = (parent.width - DIALOG_W) / 2;
            int y = (parent.height - DIALOG_H) / 2;

            if (!inside(mouseX, mouseY, x, y, DIALOG_W, DIALOG_H)) {
                close();
                return true;
            }

            int swatch = swatchAt(CoreModelBox.Note.PALETTE, x + 16, y + 192, mouseX, mouseY);
            if (swatch >= 0) {
                selectedColor = CoreModelBox.Note.PALETTE[swatch];
                playClick(1.2F);
                return true;
            }

            titleInput.setX(x + 16);
            titleInput.setY(y + 42);
            if (titleInput.mouseClicked(mouseX, mouseY, button)) {
                titleInput.setFocused(true);
                contentInput.setFocused(false);
                return true;
            }
            contentInput.setX(x + 16);
            contentInput.setY(y + 82);
            if (contentInput.mouseClicked(mouseX, mouseY, button)) {
                contentInput.setFocused(true);
                titleInput.setFocused(false);
                return true;
            }

            int clicked = saveCancelAt(x + DIALOG_W, y + DIALOG_H - SAVE_BTN_H - 10, mouseX, mouseY);
            if (clicked == 1) {
                commitSave();
            } else if (clicked == 2) {
                close();
            }
            return true;
        }

        @Override
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            return visible && contentInput.mouseReleased(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
            return visible && contentInput.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;
            contentInput.mouseScrolled(mouseX, mouseY, delta);
            return true;
        }

        @Override
        public void tick() {
            if (!visible) return;
            titleInput.tick();
            contentInput.tick();
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            // Ctrl+Enter saves from anywhere in the dialog
            if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && isEnter(keyCode)) {
                commitSave();
                return true;
            }
            if (titleInput.isFocused()) {
                if (isEnter(keyCode)) {
                    titleInput.setFocused(false);
                    contentInput.setFocused(true);
                    return true;
                }
                if (titleInput.keyPressed(keyCode, scanCode, modifiers)) return true;
            }
            if (contentInput.isFocused()) contentInput.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (titleInput.isFocused()) {
                return titleInput.charTyped(codePoint, modifiers);
            }
            if (contentInput.isFocused()) {
                return contentInput.charTyped(codePoint, modifiers);
            }
            return true;
        }

        private void commitSave() {
            if (targetNote != null) {
                String newTitle = titleInput.getValue().trim();
                if (newTitle.isEmpty()) {
                    newTitle = initialTitle;
                }
                String newContent = contentInput.getValue();
                boolean changed = !Objects.equals(initialTitle, newTitle)
                        || !Objects.equals(initialContent, newContent)
                        || initialColor != selectedColor;

                if (changed) {
                    targetNote.setTitle(newTitle);
                    targetNote.setContent(newContent);
                    targetNote.setColor(selectedColor);
                    parent.recordCommand(new CoreHistoryCommands.ModifyNote(
                            targetNote.getId(),
                            initialTitle, newTitle,
                            initialContent, newContent,
                            initialColor, selectedColor
                    ));
                    parent.markSummaryDirty();
                }
                playClick(1.0F);
            }
            close();
        }
    }

    /**
     * Searchable list of the ores a processing line can be swapped to.
     */
    public static class SwapOre implements ClientDialog.Modal {

        private static final int WIDTH = 260;
        private static final int HEIGHT = 210;
        private static final int ROW_HEIGHT = 20;
        private static final int LIST_TOP = 50;
        private static final int LIST_HEIGHT = HEIGHT - LIST_TOP - 18;
        private static final int VISIBLE_ROWS = (LIST_HEIGHT - 4) / ROW_HEIGHT;

        private record Row(OreChoice choice, ItemStack icon, String name) {}

        private final ClientGuiScreen screen;
        private final List<Row> ores = new ArrayList<>();
        private final List<Row> results = new ArrayList<>();
        private boolean visible = false;
        private boolean loading = false;
        private OreSlot slot;
        private EditBox searchBox;
        private int selectedIndex = 0;
        private int scroll = 0;

        public SwapOre(ClientGuiScreen screen) {
            this.screen = screen;
        }

        public void open(OreSlot slot) {
            this.slot = slot;
            this.visible = true;
            this.ores.clear();
            this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, WIDTH - 24, 16, Component.translatable("gui.gtcalcboard.swap_ore.hint"));
            this.searchBox.setMaxLength(64);
            this.searchBox.setHint(Component.translatable("gui.gtcalcboard.swap_ore.hint"));
            this.searchBox.setFocused(true);
            this.loading = true;
            ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null);
            loadWhenReady();
        }

        @Override
        public void tick() {
            if (visible && loading) loadWhenReady();
        }

        private void loadWhenReady() {
            if (!ClientSearch.Cache.isGlobalCached()) {
                updateResults();
                return;
            }
            loading = false;
            for (OreChoice choice : new CoreSolverOres(screen.getGraph(), new ClientSearch.Source()).listOres(slot)) {
                var item = ForgeRegistries.ITEMS.getValue(choice.itemId());
                ItemStack icon = item != null && item != Items.AIR ? new ItemStack(item) : ItemStack.EMPTY;
                String name = icon.isEmpty() ? choice.material().replace('_', ' ') : icon.getHoverName().getString();
                ores.add(new Row(choice, icon, name));
            }
            ores.sort(Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER));
            updateResults();
        }

        private void updateResults() {
            String query = searchBox.getValue().trim().toLowerCase(Locale.ROOT);
            results.clear();
            for (Row row : ores) {
                if (row.name().toLowerCase(Locale.ROOT).contains(query)) results.add(row);
            }
            selectedIndex = 0;
            scroll = 0;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        @Override
        public void close() {
            visible = false;
            slot = null;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            GuiGraphics graphics = context.graphics();
            Font font = Minecraft.getInstance().font;
            int x = (context.screenWidth() - WIDTH) / 2;
            int y = (context.screenHeight() - HEIGHT) / 2;

            graphics.fill(0, 0, context.screenWidth(), context.screenHeight(), 0x99000000);
            graphics.fill(x, y, x + WIDTH, y + HEIGHT, 0xF0161A22);
            graphics.renderOutline(x, y, WIDTH, HEIGHT, 0xFF353C4D);

            String close = "[ESC] " + Component.translatable("gui.gtcalcboard.dialog.btn_close").getString();
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.swap_ore.title"), x + 12, y + 10, 0xFFFFAA00, false);
            graphics.drawString(font, close, x + WIDTH - 12 - font.width(close), y + 10, 0xFFAAAAAA, false);

            searchBox.setX(x + 12);
            searchBox.setY(y + 28);
            searchBox.render(graphics, context.mouseX(), context.mouseY(), 0.0f);

            renderList(graphics, font, x + 10, y + LIST_TOP, context.mouseX(), context.mouseY());

            String help = "[↑/↓] " + Component.translatable("gui.gtcalcboard.quick_switcher.nav_hint").getString()
                    + "  [Enter] " + Component.translatable("gui.gtcalcboard.swap_ore.select_hint").getString();
            graphics.drawString(font, help, x + 12, y + HEIGHT - 12, 0xFF777777, false);
        }

        private void renderList(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            int width = WIDTH - 20;
            graphics.fill(x, y, x + width, y + LIST_HEIGHT, 0xFF0F131A);
            graphics.renderOutline(x, y, width, LIST_HEIGHT, 0xFF2A303C);
            if (results.isEmpty()) {
                String key = loading ? "gui.gtcalcboard.swap_ore.loading" : "gui.gtcalcboard.swap_ore.no_results";
                graphics.drawCenteredString(font, Component.translatable(key), x + width / 2, y + LIST_HEIGHT / 2 - 4, 0xFF888888);
                return;
            }

            ClientGui.Scissor.enableScissor(graphics, x + 1, y + 1, x + width - 1, y + LIST_HEIGHT - 1);
            for (int i = 0; i < VISIBLE_ROWS && scroll + i < results.size(); i++) {
                Row row = results.get(scroll + i);
                int rowY = y + 2 + i * ROW_HEIGHT;
                boolean hovered = rowAt(mouseX, mouseY, x, y) == scroll + i;
                if (scroll + i == selectedIndex) {
                    graphics.fill(x + 2, rowY, x + width - 2, rowY + ROW_HEIGHT - 1, 0xFF26334D);
                } else if (hovered) {
                    graphics.fill(x + 2, rowY, x + width - 2, rowY + ROW_HEIGHT - 1, 0xFF1C2433);
                }
                if (!row.icon().isEmpty()) graphics.renderItem(row.icon(), x + 5, rowY + 1);
                graphics.drawString(font, row.name(), x + 26, rowY + 6, 0xFFFFFFFF, false);
            }
            ClientGui.Scissor.disableScissor(graphics);

            if (results.size() > VISIBLE_ROWS) {
                int track = LIST_HEIGHT - 4;
                int bar = Math.max(12, track * VISIBLE_ROWS / results.size());
                int barY = y + 2 + (track - bar) * scroll / (results.size() - VISIBLE_ROWS);
                graphics.fill(x + width - 4, barY, x + width - 2, barY + bar, 0xFF4B5563);
            }
        }

        /** Index of the row under the mouse, or -1. */
        private int rowAt(double mouseX, double mouseY, int listX, int listY) {
            if (mouseX < listX || mouseX > listX + WIDTH - 20 || mouseY < listY + 2) return -1;
            int offset = (int) (mouseY - listY - 2) / ROW_HEIGHT;
            int index = scroll + offset;
            return offset < VISIBLE_ROWS && index < results.size() ? index : -1;
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
            int x = (screenWidth - WIDTH) / 2;
            int y = (screenHeight - HEIGHT) / 2;
            if (mouseX < x || mouseX > x + WIDTH || mouseY < y || mouseY > y + HEIGHT) {
                close();
                return true;
            }
            int row = button == 0 ? rowAt(mouseX, mouseY, x + 10, y + LIST_TOP) : -1;
            if (row >= 0) {
                selectedIndex = row;
                confirm();
            }
            return true;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            scrollTo(scroll - (int) Math.signum(delta));
            return true;
        }

        private void scrollTo(int row) {
            scroll = Math.max(0, Math.min(Math.max(0, results.size() - VISIBLE_ROWS), row));
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            switch (keyCode) {
                case GLFW.GLFW_KEY_ESCAPE -> close();
                case GLFW.GLFW_KEY_UP -> moveSelection(-1);
                case GLFW.GLFW_KEY_DOWN -> moveSelection(1);
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> confirm();
                default -> {
                    String query = searchBox.getValue();
                    searchBox.keyPressed(keyCode, scanCode, modifiers);
                    if (!query.equals(searchBox.getValue())) updateResults();
                }
            }
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (searchBox.charTyped(codePoint, modifiers)) updateResults();
            return true;
        }

        private void moveSelection(int step) {
            if (results.isEmpty()) return;
            selectedIndex = Math.floorMod(selectedIndex + step, results.size());
            if (selectedIndex < scroll) scrollTo(selectedIndex);
            else if (selectedIndex >= scroll + VISIBLE_ROWS) scrollTo(selectedIndex - VISIBLE_ROWS + 1);
        }

        private void confirm() {
            if (selectedIndex >= results.size()) return;
            Row row = results.get(selectedIndex);
            OreSlot target = slot;
            close();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            screen.swapOre(target, row.choice(), row.name());
        }
    }

    public static class TargetRate implements ClientDialog.Modal {

        private static final int DIALOG_WIDTH = 280;
        private static final int DIALOG_HEIGHT = 155;

        private final ClientGuiScreen parent;
        private CoreModelNode targetNode;
        private int outputIndex = -1;
        private boolean visible = false;
        private EditBox rateEditBox;

        public TargetRate(ClientGuiScreen parent) {
            this.parent = parent;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }

        public void open(CoreModelNode node, int outputIndex) {
            if (node == null || outputIndex < 0 || outputIndex >= node.getOutputs().size()) return;
            this.targetNode = node;
            this.outputIndex = outputIndex;
            this.visible = true;

            int x = (parent.width - DIALOG_WIDTH) / 2;
            int y = (parent.height - DIALOG_HEIGHT) / 2;
            this.rateEditBox = new EditBox(Minecraft.getInstance().font, x + 16, y + 80, DIALOG_WIDTH - 32, 16,
                    Component.translatable("gui.gtcalcboard.editor.target_rate_title"));
            this.rateEditBox.setMaxLength(32);
            this.rateEditBox.setFocused(true);

            CoreModelRecipe.Stack outStack = node.getOutputs().get(outputIndex);
            double currentRate = singleMachineRate(node, outStack) * node.getMachineCount();
            this.rateEditBox.setValue(currentRate <= 0.0001 ? "1.0/s" : ClientGuiFormat.formatRate(currentRate, outStack).replace("§r", "").trim());
        }

        @Override
        public void close() {
            this.visible = false;
            this.targetNode = null;
            this.outputIndex = -1;
            this.rateEditBox = null;
        }

        private static double singleMachineRate(CoreModelNode node, CoreModelRecipe.Stack stack) {
            double singleCps = node.getEffectiveCyclesPerSecond() / Math.max(0.0001, node.getMachineCount());
            return stack.getAmount() * stack.getChance() * singleCps;
        }

        /** Machine count that gives the typed rate, rounded to 4 decimals; empty when the text is not a rate. */
        private OptionalDouble requiredCount(CoreModelRecipe.Stack stack) {
            OptionalDouble parsed = ClientGui.RateParser.parseRate(rateEditBox.getValue(), stack.isFluid(), ClientGuiFormat.getActiveTimeUnit());
            double singleRate = singleMachineRate(targetNode, stack);
            if (parsed.isEmpty() || singleRate <= 0.00001) return OptionalDouble.empty();
            return OptionalDouble.of(Math.max(0.0001, Math.round(parsed.getAsDouble() / singleRate * 10000.0) / 10000.0));
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            if (!visible || targetNode == null || outputIndex < 0) return;
            GuiGraphics graphics = context.graphics();
            int mouseX = context.mouseX();
            int mouseY = context.mouseY();
            Font font = Minecraft.getInstance().font;
            int x = (parent.width - DIALOG_WIDTH) / 2;
            int y = (parent.height - DIALOG_HEIGHT) / 2;

            graphics.fill(0, 0, parent.width, parent.height, 0x77000000);
            graphics.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xEE161B22);
            graphics.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF35445E);
            graphics.fill(x, y, x + DIALOG_WIDTH, y + 20, 0xFF222834);
            graphics.renderOutline(x, y, DIALOG_WIDTH, 20, 0xFF35445E);
            graphics.drawString(font, "§e🎯 " + Component.translatable("gui.gtcalcboard.editor.target_rate_title").getString(), x + 8, y + 6, 0xFFFFFFFF, false);

            CoreModelRecipe.Stack stack = targetNode.getOutputs().get(outputIndex);
            ClientRender.Ingredients.render(graphics, stack, x + 16, y + 26);
            graphics.drawString(font, stack.getDisplayName(), x + 38, y + 30, 0xFFFFFFFF, false);
            String singleStr = ClientGuiFormat.formatRate(singleMachineRate(targetNode, stack), stack);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.editor.target_rate_single", singleStr).getString(), x + 16, y + 48, 0xFFAABBCC, false);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.editor.target_rate_current",
                    String.format(Locale.ROOT, "%.4f", targetNode.getMachineCount())).getString(), x + 16, y + 60, 0xFFAABBCC, false);

            rateEditBox.render(graphics, mouseX, mouseY, 0);

            OptionalDouble count = requiredCount(stack);
            if (count.isPresent()) {
                String preview = Component.translatable("gui.gtcalcboard.editor.target_rate_preview", String.format(Locale.ROOT, "%.4f", count.getAsDouble())).getString();
                graphics.drawString(font, "§a✔ " + preview, x + 16, y + 102, 0xFF55FF88, false);
            } else {
                graphics.drawString(font, "§7" + Component.translatable("gui.gtcalcboard.editor.target_rate_hint").getString(), x + 16, y + 102, 0xFF888888, false);
            }

            int btnY = y + DIALOG_HEIGHT - 26;
            drawButton(graphics, font, Component.translatable("gui.gtcalcboard.apply_btn").getString(), x + DIALOG_WIDTH - 120, btnY, 54, mouseX, mouseY, 0xFF355E3B, 0xFF55FF88);
            drawButton(graphics, font, Component.translatable("gui.gtcalcboard.cancel_btn").getString(), x + DIALOG_WIDTH - 60, btnY, 48, mouseX, mouseY, 0xFF4A2B2B, 0xFFFF7777);
        }

        private static void drawButton(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int mouseX, int mouseY, int bg, int border) {
            boolean hover = inside(mouseX, mouseY, bx, by, bw, 18);
            graphics.fill(bx, by, bx + bw, by + 18, hover ? 0xFF3A475C : bg);
            graphics.renderOutline(bx, by, bw, 18, hover ? 0xFFFFFFFF : border);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + 5, hover ? 0xFFFFFFFF : 0xFFDDDDDD);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;
            int x = (parent.width - DIALOG_WIDTH) / 2;
            int y = (parent.height - DIALOG_HEIGHT) / 2;
            if (rateEditBox.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
            int btnY = y + DIALOG_HEIGHT - 26;
            if (button == 0 && inside(mouseX, mouseY, x + DIALOG_WIDTH - 120, btnY, 54, 18)) {
                apply();
                return true;
            }
            if (button == 0 && inside(mouseX, mouseY, x + DIALOG_WIDTH - 60, btnY, 48, 18)) {
                close();
                return true;
            }
            return inside(mouseX, mouseY, x, y, DIALOG_WIDTH, DIALOG_HEIGHT);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (isEnter(keyCode)) {
                apply();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return rateEditBox.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            return visible && rateEditBox.charTyped(codePoint, modifiers);
        }

        private void apply() {
            OptionalDouble count = requiredCount(targetNode.getOutputs().get(outputIndex));
            if (count.isEmpty()) return;
            double finalCount = count.getAsDouble();

            double oldC = targetNode.getMachineCount();
            targetNode.setMachineCount(finalCount);
            targetNode.setBaseNode(true);
            if (targetNode.isCompoundNode() && parent.getGraph() != null) {
                parent.getGraph().syncCompoundParameters(targetNode);
            }
            parent.recordCommand(CoreHistoryCommands.ModifyProperty.machineCount(targetNode.getId(), oldC, finalCount));
            parent.markSummaryDirty();

            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            String msg = Component.translatable("gui.gtcalcboard.editor.target_rate_applied",
                    targetNode.getName(), String.format(Locale.ROOT, "%.4f", finalCount)).getString();
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ " + msg));
            close();
        }
    }
}
