package com.gtceu.calcboard;

import com.gtceu.calcboard.ApiSolverOres.OreChoice;
import com.gtceu.calcboard.ApiSolverOres.OreSlot;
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

    /**
     * Modal dialog for editing Frame Title and Theme Color.
     */
    public static class Box implements ClientDialog.Modal {
        private final ClientGuiScreen parent;
        private boolean visible = false;
        private ApiModelBox targetFrame = null;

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

        public void open(ApiModelBox frame) {
            if (frame == null) return;
            this.targetFrame = frame;
            this.selectedColor = frame.getColor();
            this.sharedMachineMode = frame.isSharedMachineFrame();
            this.initialTitle = frame.getTitle() != null ? frame.getTitle() : "";
            this.initialColor = frame.getColor();
            this.initialSharedMode = frame.isSharedMachineFrame();
            this.initialTargetCapacity = frame.getTargetPoolCapacity();
            this.visible = true;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc != null ? mc.font : null;
            int dialogW = 300;
            int dialogH = sharedMachineMode ? 186 : 158;
            int x = (parent.width - dialogW) / 2;
            int y = (parent.height - dialogH) / 2;

            if (font != null) {
                this.titleInput = new EditBox(font, x + 16, y + 42, dialogW - 32, 18, Component.literal("Title"));
                this.titleInput.setMaxLength(64);
                this.titleInput.setCanLoseFocus(true);
                this.titleInput.setValue(frame.getTitle() != null ? frame.getTitle() : "");

                this.targetCapacityInput = new EditBox(font, x + 120, y + 124, 45, 16, Component.literal("Capacity"));
                this.targetCapacityInput.setMaxLength(8);
                this.targetCapacityInput.setCanLoseFocus(true);
                this.targetCapacityInput.setValue(String.format(Locale.ROOT, "%.1f", frame.getTargetPoolCapacity()));
                switchFocus(this.titleInput);
            }
        }

        public void switchFocus(EditBox target) {
            if (titleInput != null) {
                titleInput.setFocused(titleInput == target);
            }
            if (targetCapacityInput != null) {
                targetCapacityInput.setFocused(targetCapacityInput == target);
            }
        }

        public void close() {
            this.visible = false;
            this.targetFrame = null;
            this.titleInput = null;
            this.targetCapacityInput = null;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenW, int screenH, int mouseX, int mouseY) {
            if (!visible || targetFrame == null) return;

            Font font = Minecraft.getInstance().font;
            int dialogW = 300;
            int dialogH = sharedMachineMode ? 186 : 158;
            int x = (screenW - dialogW) / 2;
            int y = (screenH - dialogH) / 2;

            // Modal backdrop
            graphics.fill(0, 0, screenW, screenH, 0x88000000);

            // Dialog body
            graphics.fill(x, y, x + dialogW, y + dialogH, 0xF0181F2A);
            graphics.renderOutline(x, y, dialogW, dialogH, (selectedColor & 0x00FFFFFF) | 0xCC000000);

            // Header bar
            graphics.fill(x, y, x + dialogW, y + 24, (selectedColor & 0x00FFFFFF) | 0x99000000);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame_edit_title").getString(), x + 10, y + 8, 0xFFFFFFFF, true);

            // Field labels
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame_label_title").getString(), x + 16, y + 31, 0xFF94A3B8, false);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame_label_color").getString(), x + 16, y + 68, 0xFF94A3B8, false);

            // Color Swatches
            int swatchY = y + 80;
            int swatchSize = 14;
            int swatchSpacing = 5;
            for (int i = 0; i < ApiModelBox.PALETTE.length; i++) {
                int col = ApiModelBox.PALETTE[i];
                int sx = x + 16 + i * (swatchSize + swatchSpacing);
                boolean isCur = (col == selectedColor);
                boolean hover = mouseX >= sx && mouseX <= sx + swatchSize && mouseY >= swatchY && mouseY <= swatchY + swatchSize;

                graphics.fill(sx, swatchY, sx + swatchSize, swatchY + swatchSize, col);
                graphics.renderOutline(sx, swatchY, swatchSize, swatchSize, isCur ? 0xFFFFFFFF : (hover ? 0xCCFFFFFF : 0x44000000));
                if (isCur) {
                    graphics.renderOutline(sx - 1, swatchY - 1, swatchSize + 2, swatchSize + 2, 0xFF00FFFF);
                }
            }

            // Shared Machine Pool Checkbox Option
            int cbY = y + 104;
            int cbSize = 12;
            int cbX = x + 16;
            boolean cbHover = mouseX >= cbX && mouseX <= x + dialogW - 16 && mouseY >= cbY - 2 && mouseY <= cbY + cbSize + 2;

            graphics.fill(cbX, cbY, cbX + cbSize, cbY + cbSize, sharedMachineMode ? 0xFF10B981 : 0xFF1E293B);
            graphics.renderOutline(cbX, cbY, cbSize, cbSize, cbHover ? 0xFFFFFFFF : 0xFF64748B);
            if (sharedMachineMode) {
                graphics.drawString(font, "✔", cbX + 2, cbY + 2, 0xFFFFFFFF, false);
            }
            String cbLabel = Component.translatable("gui.gtcalcboard.frame_label_shared_machine").getString();
            graphics.drawString(font, cbLabel, cbX + cbSize + 6, cbY + 2, cbHover ? 0xFFFFFFFF : 0xFFCBD5E1, false);

            // Target Capacity Field & Auto Ratio Button (Shared Machine Mode Only)
            if (sharedMachineMode) {
                int capY = y + 124;
                String capLabel = Component.translatable("gui.gtcalcboard.frame.target_capacity").getString();
                graphics.drawString(font, capLabel, x + 16, capY + 4, 0xFF94A3B8, false);

                int labelW = font.width(capLabel);
                int capInputX = Math.max(x + 16 + labelW + 6, x + 120);
                int capInputW = 42;
                if (targetCapacityInput != null) {
                    targetCapacityInput.setX(capInputX);
                    targetCapacityInput.setY(capY + 1);
                    targetCapacityInput.render(graphics, mouseX, mouseY, 0);
                }

                int ratioBtnX = capInputX + capInputW + 6;
                int ratioBtnW = (x + dialogW - 16) - ratioBtnX;
                int ratioBtnH = 16;
                boolean ratioHover = mouseX >= ratioBtnX && mouseX <= ratioBtnX + ratioBtnW && mouseY >= capY && mouseY <= capY + ratioBtnH;

                graphics.fill(ratioBtnX, capY, ratioBtnX + ratioBtnW, capY + ratioBtnH, ratioHover ? 0xFF2563EB : 0xFF1D4ED8);
                graphics.renderOutline(ratioBtnX, capY, ratioBtnW, ratioBtnH, ratioHover ? 0xFF93C5FD : 0xFF3B82F6);
                String ratioTxt = "⚖ " + Component.translatable("gui.gtcalcboard.frame.btn_auto_ratio").getString();
                int txtW = font.width(ratioTxt);
                int drawX = ratioBtnX + Math.max(2, (ratioBtnW - txtW) / 2);
                graphics.drawString(font, ratioTxt, drawX, capY + 4, 0xFFFFFFFF, false);
            }

            // Render Inputs
            if (titleInput != null) {
                titleInput.setX(x + 16);
                titleInput.setY(y + 42);
                titleInput.render(graphics, mouseX, mouseY, 0);
            }

            // Buttons [✔ Save] [✕ Cancel]
            int btnW = 70;
            int btnH = 18;
            int btnY = y + dialogH - btnH - 8;

            int saveX = x + dialogW - (btnW * 2) - 18;
            int cancelX = x + dialogW - btnW - 12;

            boolean saveHover = mouseX >= saveX && mouseX <= saveX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            boolean cancelHover = mouseX >= cancelX && mouseX <= cancelX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;

            // Save button
            graphics.fill(saveX, btnY, saveX + btnW, btnY + btnH, saveHover ? 0xFF2A5A38 : 0xFF1C3524);
            graphics.renderOutline(saveX, btnY, btnW, btnH, saveHover ? 0xFF55FF88 : 0xFF3B774E);
            String saveTxt = "✔ " + Component.translatable("gui.gtcalcboard.save").getString();
            graphics.drawString(font, saveTxt, saveX + (btnW - font.width(saveTxt)) / 2, btnY + 5, 0xFF55FF88, false);

            // Cancel button
            graphics.fill(cancelX, btnY, cancelX + btnW, btnY + btnH, cancelHover ? 0xFF444444 : 0xFF2A2A2A);
            graphics.renderOutline(cancelX, btnY, btnW, btnH, cancelHover ? 0xFFCCCCCC : 0xFF666666);
            String cancelTxt = "✕ " + Component.translatable("gui.gtcalcboard.cancel").getString();
            graphics.drawString(font, cancelTxt, cancelX + (btnW - font.width(cancelTxt)) / 2, btnY + 5, 0xFFCCCCCC, false);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || targetFrame == null) return false;

            int dialogW = 300;
            int dialogH = sharedMachineMode ? 186 : 158;
            int x = (parent.width - dialogW) / 2;
            int y = (parent.height - dialogH) / 2;

            // Click outside dialog -> close without saving
            if (mouseX < x || mouseX > x + dialogW || mouseY < y || mouseY > y + dialogH) {
                close();
                return true;
            }

            // Color swatches click
            int swatchY = y + 80;
            int swatchSize = 14;
            int swatchSpacing = 5;
            for (int i = 0; i < ApiModelBox.PALETTE.length; i++) {
                int col = ApiModelBox.PALETTE[i];
                int sx = x + 16 + i * (swatchSize + swatchSpacing);
                if (mouseX >= sx && mouseX <= sx + swatchSize && mouseY >= swatchY && mouseY <= swatchY + swatchSize) {
                    selectedColor = ApiModelBox.PALETTE[i];
                    Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F));
                    return true;
                }
            }

            // Shared Machine Pool Checkbox Click
            int cbY = y + 104;
            int cbSize = 12;
            int cbX = x + 16;
            if (mouseX >= cbX && mouseX <= x + dialogW - 16 && mouseY >= cbY - 2 && mouseY <= cbY + cbSize + 2) {
                sharedMachineMode = !sharedMachineMode;
                Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.1F));
                return true;
            }

            // Target Capacity Input and Auto Ratio Button Click
            if (sharedMachineMode && targetCapacityInput != null) {
                int capY = y + 124;
                Font font = Minecraft.getInstance() != null ? Minecraft.getInstance().font : null;
                String capLabel = Component.translatable("gui.gtcalcboard.frame.target_capacity").getString();
                int labelW = font != null ? font.width(capLabel) : 90;
                int capInputX = Math.max(x + 16 + labelW + 6, x + 120);
                int capInputW = 42;

                targetCapacityInput.setX(capInputX);
                targetCapacityInput.setY(capY + 1);
                if (targetCapacityInput.mouseClicked(mouseX, mouseY, button)) {
                    switchFocus(targetCapacityInput);
                    return true;
                }

                int ratioBtnX = capInputX + capInputW + 6;
                int ratioBtnW = (x + dialogW - 16) - ratioBtnX;
                int ratioBtnH = 16;
                if (mouseX >= ratioBtnX && mouseX <= ratioBtnX + ratioBtnW && mouseY >= capY && mouseY <= capY + ratioBtnH) {
                    double cap = parseTargetCapacity();
                    commitSave();
                    executeAutoRatioFromDialog(cap);
                    return true;
                }
            }

            if (titleInput != null) {
                titleInput.setX(x + 16);
                titleInput.setY(y + 42);
                if (titleInput.mouseClicked(mouseX, mouseY, button)) {
                    switchFocus(titleInput);
                    return true;
                }
            }

            int btnW = 70;
            int btnH = 18;
            int btnY = y + dialogH - btnH - 8;
            int saveX = x + dialogW - (btnW * 2) - 18;
            int cancelX = x + dialogW - btnW - 12;

            // Save Click
            if (mouseX >= saveX && mouseX <= saveX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                commitSave();
                return true;
            }

            // Cancel Click
            if (mouseX >= cancelX && mouseX <= cancelX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                close();
                return true;
            }

            return true;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                commitSave();
                return true;
            }

            if (keyCode == GLFW.GLFW_KEY_TAB && sharedMachineMode && targetCapacityInput != null) {
                if (titleInput != null && titleInput.isFocused()) {
                    switchFocus(targetCapacityInput);
                } else {
                    switchFocus(titleInput);
                }
                return true;
            }

            if (titleInput != null && titleInput.isFocused()) {
                if (titleInput.keyPressed(keyCode, scanCode, modifiers)) return true;
            }
            if (targetCapacityInput != null && targetCapacityInput.isFocused()) {
                if (targetCapacityInput.keyPressed(keyCode, scanCode, modifiers)) return true;
            }

            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (titleInput != null && titleInput.isFocused()) {
                return titleInput.charTyped(codePoint, modifiers);
            }
            if (targetCapacityInput != null && targetCapacityInput.isFocused()) {
                return targetCapacityInput.charTyped(codePoint, modifiers);
            }
            return true;
        }

        public boolean isTitleFocused() {
            return titleInput != null && titleInput.isFocused();
        }

        public boolean isTargetCapacityFocused() {
            return targetCapacityInput != null && targetCapacityInput.isFocused();
        }

        public void setInputsForTest(EditBox titleInput, EditBox targetCapacityInput) {
            this.titleInput = titleInput;
            this.targetCapacityInput = targetCapacityInput;
            this.visible = true;
            this.sharedMachineMode = true;
        }

        private void commitSave() {
            if (targetFrame != null) {
                String newTitle = titleInput != null ? titleInput.getValue().trim() : "";
                if (newTitle.isEmpty() && initialTitle != null) {
                    newTitle = initialTitle;
                }
                int newColor = selectedColor;
                boolean newShared = sharedMachineMode;
                double newCapacity = parseTargetCapacity();

                boolean changed = !Objects.equals(initialTitle, newTitle)
                        || initialColor != newColor
                        || initialSharedMode != newShared
                        || Math.abs(initialTargetCapacity - newCapacity) > 0.0001;

                if (changed) {
                    ApiHistoryCommands.LayoutSnapshot layoutBefore = ApiHistoryCommands.LayoutSnapshot.capture(parent.getGraph(), targetFrame);
                    targetFrame.setTitle(newTitle);
                    targetFrame.setColor(newColor);
                    targetFrame.setSharedMachineFrame(newShared);
                    targetFrame.setTargetPoolCapacity(newCapacity);
                    ApiHistory.Command command = new ApiHistoryCommands.ModifyFrame(
                            targetFrame.getId(),
                            initialTitle, newTitle,
                            initialColor, newColor,
                            initialSharedMode, newShared,
                            initialTargetCapacity, newCapacity
                    );
                    parent.recordCommand(initialSharedMode != newShared
                            ? new ApiHistoryCommands.RestoreLayoutOnUndo(command, layoutBefore)
                            : command);
                    parent.markSummaryDirty();
                }
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
            }
            close();
        }

        private double parseTargetCapacity() {
            if (targetCapacityInput == null) return initialTargetCapacity;
            try {
                double parsed = Double.parseDouble(targetCapacityInput.getValue().trim());
                return Math.max(0.01, parsed);
            } catch (NumberFormatException ignored) {
                return initialTargetCapacity;
            }
        }

        private void executeAutoRatioFromDialog(double targetCapacity) {
            ApiModelGraph graph = parent.getGraph();
            if (graph == null || targetFrame == null) return;

            Map<String, Double> oldCounts = new HashMap<>();
            for (ApiModelNode n : graph.getNodes()) {
                oldCounts.put(n.getId(), n.getMachineCount());
            }

            ApiSolverBalance.Mode mode = Screen.hasAltDown() ? ApiSolverBalance.Mode.FRACTIONAL
                    : (Screen.hasShiftDown() ? ApiSolverBalance.Mode.HARMONIZED
                    : (ApiStorage.getInstance().isAutoRatioFractionalDefault() ? ApiSolverBalance.Mode.FRACTIONAL : ApiSolverBalance.Mode.INTEGER_CEIL));

            int changed = ApiSolver.autoRatioFromSharedPool(graph, targetFrame, targetCapacity, mode);
            if (changed <= 0) {
                ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.pool_auto_ratio_empty")));
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 0.8F));
                return;
            }

            List<ApiHistory.Command> subCmds = new ArrayList<>();
            for (ApiModelNode n : graph.getNodes()) {
                double oldC = oldCounts.getOrDefault(n.getId(), 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) {
                    subCmds.add(ApiHistoryCommands.ModifyProperty.machineCount(n.getId(), oldC, newC));
                }
            }
            if (!subCmds.isEmpty()) {
                parent.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Pool Auto Ratio: " + targetFrame.getTitle()));
            }

            String capStr = String.format(Locale.ROOT, "%.1f", targetCapacity);
            ClientGuiWidgets.Notice.show(Component.literal("§a⚖ ").append(Component.translatable("message.gtcalcboard.pool_auto_ratio_success", changed, targetFrame.getTitle(), capStr)));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
            parent.markSummaryDirty();
            parent.rebuildWidgets();
        }
    }

    /**
     * Modal dialog for editing Sticky Note Title, Multi-line Content, and Theme Color.
     */
    public static class Note implements ClientDialog.Modal {
        private final ClientGuiScreen parent;
        private boolean visible = false;
        private ApiModelBox.Note targetNote = null;

        private EditBox titleInput;
        private ClientGuiWidgets.BoardEditBox contentInput;
        private int selectedColor;
        private String initialTitle;
        private String initialContent;
        private int initialColor;

        public Note(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public void open(ApiModelBox.Note note) {
            if (note == null) return;
            this.targetNote = note;
            this.selectedColor = note.getColor();
            this.initialTitle = note.getTitle() != null ? note.getTitle() : "";
            this.initialContent = note.getContent() != null ? note.getContent() : "";
            this.initialColor = note.getColor();
            this.visible = true;

            Font font = Minecraft.getInstance().font;
            int dialogW = 320;
            int dialogH = 240;
            int x = (parent.width - dialogW) / 2;
            int y = (parent.height - dialogH) / 2;

            this.titleInput = new EditBox(font, x + 16, y + 42, dialogW - 32, 18, Component.literal("Title"));
            this.titleInput.setMaxLength(64);
            this.titleInput.setCanLoseFocus(true);
            this.titleInput.setValue(note.getTitle() != null ? note.getTitle() : "");
            this.titleInput.setFocused(false);

            this.contentInput = new ClientGuiWidgets.BoardEditBox(font, x + 16, y + 82, dialogW - 32, 90, Component.literal(""), Component.literal("Content"));
            this.contentInput.setCharacterLimit(1024);
            this.contentInput.setValue(note.getContent() != null ? note.getContent() : "");
            this.contentInput.setFocused(true);
        }

        public void close() {
            this.visible = false;
            this.targetNote = null;
            this.titleInput = null;
            this.contentInput = null;
        }

        public boolean isVisible() {
            return visible;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.screenWidth(), context.screenHeight(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int screenW, int screenH, int mouseX, int mouseY) {
            if (!visible || targetNote == null) return;

            Font font = Minecraft.getInstance().font;
            int dialogW = 320;
            int dialogH = 240;
            int x = (screenW - dialogW) / 2;
            int y = (screenH - dialogH) / 2;

            // Modal backdrop
            graphics.fill(0, 0, screenW, screenH, 0x88000000);

            // Dialog body
            graphics.fill(x, y, x + dialogW, y + dialogH, 0xF0181F2A);
            graphics.renderOutline(x, y, dialogW, dialogH, (selectedColor & 0x00FFFFFF) | 0xCC000000);

            // Header bar
            graphics.fill(x, y, x + dialogW, y + 24, (selectedColor & 0x00FFFFFF) | 0x99000000);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.note_edit_title").getString(), x + 10, y + 8, 0xFFFFFFFF, true);

            // Field labels
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.note_label_title").getString(), x + 16, y + 31, 0xFF94A3B8, false);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.note_label_content").getString(), x + 16, y + 71, 0xFF94A3B8, false);
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.frame_label_color").getString(), x + 16, y + 180, 0xFF94A3B8, false);

            // Color Swatches
            int swatchY = y + 192;
            int swatchSize = 14;
            int swatchSpacing = 5;
            for (int i = 0; i < ApiModelBox.Note.PALETTE.length; i++) {
                int col = ApiModelBox.Note.PALETTE[i];
                int sx = x + 16 + i * (swatchSize + swatchSpacing);
                boolean isCur = (col == selectedColor);
                boolean hover = mouseX >= sx && mouseX <= sx + swatchSize && mouseY >= swatchY && mouseY <= swatchY + swatchSize;

                graphics.fill(sx, swatchY, sx + swatchSize, swatchY + swatchSize, col);
                graphics.renderOutline(sx, swatchY, swatchSize, swatchSize, isCur ? 0xFFFFFFFF : (hover ? 0xCCFFFFFF : 0x44000000));
                if (isCur) {
                    graphics.renderOutline(sx - 1, swatchY - 1, swatchSize + 2, swatchSize + 2, 0xFF00FFFF);
                }
            }

            // Render Inputs
            if (titleInput != null) {
                titleInput.setX(x + 16);
                titleInput.setY(y + 42);
                titleInput.render(graphics, mouseX, mouseY, 0);
            }
            if (contentInput != null) {
                contentInput.setX(x + 16);
                contentInput.setY(y + 82);
                contentInput.render(graphics, mouseX, mouseY, 0);
            }

            // Buttons [✔ Save] [✕ Cancel]
            int btnW = 70;
            int btnH = 18;
            int btnY = y + dialogH - btnH - 10;

            int saveX = x + dialogW - (btnW * 2) - 18;
            int cancelX = x + dialogW - btnW - 12;

            boolean saveHover = mouseX >= saveX && mouseX <= saveX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
            boolean cancelHover = mouseX >= cancelX && mouseX <= cancelX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;

            // Save button
            graphics.fill(saveX, btnY, saveX + btnW, btnY + btnH, saveHover ? 0xFF2A5A38 : 0xFF1C3524);
            graphics.renderOutline(saveX, btnY, btnW, btnH, saveHover ? 0xFF55FF88 : 0xFF3B774E);
            String saveTxt = "✔ " + Component.translatable("gui.gtcalcboard.save").getString();
            graphics.drawString(font, saveTxt, saveX + (btnW - font.width(saveTxt)) / 2, btnY + 5, 0xFF55FF88, false);

            // Cancel button
            graphics.fill(cancelX, btnY, cancelX + btnW, btnY + btnH, cancelHover ? 0xFF444444 : 0xFF2A2A2A);
            graphics.renderOutline(cancelX, btnY, btnW, btnH, cancelHover ? 0xFFCCCCCC : 0xFF666666);
            String cancelTxt = "✕ " + Component.translatable("gui.gtcalcboard.cancel").getString();
            graphics.drawString(font, cancelTxt, cancelX + (btnW - font.width(cancelTxt)) / 2, btnY + 5, 0xFFCCCCCC, false);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible || targetNote == null) return false;

            int dialogW = 320;
            int dialogH = 240;
            int x = (parent.width - dialogW) / 2;
            int y = (parent.height - dialogH) / 2;

            // Click outside dialog -> close without saving
            if (mouseX < x || mouseX > x + dialogW || mouseY < y || mouseY > y + dialogH) {
                close();
                return true;
            }

            // Color swatches click
            int swatchY = y + 192;
            int swatchSize = 14;
            int swatchSpacing = 5;
            for (int i = 0; i < ApiModelBox.Note.PALETTE.length; i++) {
                int sx = x + 16 + i * (swatchSize + swatchSpacing);
                if (mouseX >= sx && mouseX <= sx + swatchSize && mouseY >= swatchY && mouseY <= swatchY + swatchSize) {
                    selectedColor = ApiModelBox.Note.PALETTE[i];
                    Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.2F));
                    return true;
                }
            }

            if (titleInput != null) {
                titleInput.setX(x + 16);
                titleInput.setY(y + 42);
                if (titleInput.mouseClicked(mouseX, mouseY, button)) {
                    titleInput.setFocused(true);
                    if (contentInput != null) contentInput.setFocused(false);
                    return true;
                }
            }
            if (contentInput != null) {
                contentInput.setX(x + 16);
                contentInput.setY(y + 82);
                if (contentInput.mouseClicked(mouseX, mouseY, button)) {
                    contentInput.setFocused(true);
                    if (titleInput != null) titleInput.setFocused(false);
                    return true;
                }
            }

            int btnW = 70;
            int btnH = 18;
            int btnY = y + dialogH - btnH - 10;
            int saveX = x + dialogW - (btnW * 2) - 18;
            int cancelX = x + dialogW - btnW - 12;

            // Save Click
            if (mouseX >= saveX && mouseX <= saveX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                commitSave();
                return true;
            }

            // Cancel Click
            if (mouseX >= cancelX && mouseX <= cancelX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                close();
                return true;
            }

            return true;
        }

        @Override
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (!visible) return false;
            if (contentInput != null && contentInput.mouseReleased(mouseX, mouseY, button)) {
                return true;
            }
            return false;
        }

        @Override
        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
            if (!visible) return false;
            if (contentInput != null && contentInput.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
                return true;
            }
            return false;
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible) return false;
            if (contentInput != null && contentInput.mouseScrolled(mouseX, mouseY, delta)) {
                return true;
            }
            return true;
        }

        @Override
        public void tick() {
            if (!visible) return;
            if (titleInput != null) {
                titleInput.tick();
            }
            if (contentInput != null) {
                contentInput.tick();
            }
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            // Ctrl+Enter commits the save from anywhere in the dialog
            if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
                commitSave();
                return true;
            }

            if (titleInput != null && titleInput.isFocused()) {
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    // Move focus to content
                    titleInput.setFocused(false);
                    if (contentInput != null) contentInput.setFocused(true);
                    return true;
                }
                if (titleInput.keyPressed(keyCode, scanCode, modifiers)) return true;
            }
            if (contentInput != null && contentInput.isFocused()) {
                if (contentInput.keyPressed(keyCode, scanCode, modifiers)) return true;
            }

            return true;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible) return false;
            if (titleInput != null && titleInput.isFocused()) {
                return titleInput.charTyped(codePoint, modifiers);
            }
            if (contentInput != null && contentInput.isFocused()) {
                return contentInput.charTyped(codePoint, modifiers);
            }
            return true;
        }

        private void commitSave() {
            if (targetNote != null) {
                String newTitle = titleInput != null ? titleInput.getValue().trim() : "";
                if (newTitle.isEmpty() && initialTitle != null) {
                    newTitle = initialTitle;
                }
                String newContent = contentInput != null ? contentInput.getValue() : "";
                int newColor = selectedColor;

                boolean changed = !Objects.equals(initialTitle, newTitle)
                        || !Objects.equals(initialContent, newContent)
                        || initialColor != newColor;

                if (changed) {
                    targetNote.setTitle(newTitle);
                    targetNote.setContent(newContent);
                    targetNote.setColor(newColor);
                    parent.recordCommand(new ApiHistoryCommands.ModifyNote(
                            targetNote.getId(),
                            initialTitle, newTitle,
                            initialContent, newContent,
                            initialColor, newColor
                    ));
                    parent.markSummaryDirty();
                }
                Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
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
            for (OreChoice choice : new ApiSolverOres(screen.getGraph(), new ClientSearch.Source()).listOres(slot)) {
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
        private ApiModelNode targetNode;
        private int outputIndex = -1;
        private boolean visible = false;
        private EditBox rateEditBox;

        public TargetRate(ClientGuiScreen parent) {
            this.parent = parent;
        }

        public boolean isVisible() {
            return visible;
        }

        public void open(ApiModelNode node, int outputIndex) {
            if (node == null || outputIndex < 0 || outputIndex >= node.getOutputs().size()) return;
            this.targetNode = node;
            this.outputIndex = outputIndex;
            this.visible = true;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc != null ? mc.font : null;
            int screenWidth = parent != null ? parent.width : 400;
            int screenHeight = parent != null ? parent.height : 300;
            int x = (screenWidth - DIALOG_WIDTH) / 2;
            int y = (screenHeight - DIALOG_HEIGHT) / 2;

            if (font != null) {
                this.rateEditBox = new EditBox(font, x + 16, y + 80, DIALOG_WIDTH - 32, 16,
                        Component.translatable("gui.gtcalcboard.editor.target_rate_title"));
                this.rateEditBox.setMaxLength(32);
                this.rateEditBox.setFocused(true);

                ApiModelRecipe.Stack outStack = node.getOutputs().get(outputIndex);
                double currentRate = calculateSingleOutputRate(node, outStack) * node.getMachineCount();
                this.rateEditBox.setValue(formatInitialRate(currentRate, outStack));
            }
        }

        public void close() {
            this.visible = false;
            this.targetNode = null;
            this.outputIndex = -1;
            this.rateEditBox = null;
        }

        private String formatInitialRate(double currentRate, ApiModelRecipe.Stack stack) {
            if (currentRate <= 0.0001) return "1.0/s";
            return ClientGuiFormat.formatRate(currentRate, stack).replace("§r", "").trim();
        }

        private double calculateSingleOutputRate(ApiModelNode node, ApiModelRecipe.Stack stack) {
            double effCps = node.getEffectiveCyclesPerSecond();
            double count = Math.max(0.0001, node.getMachineCount());
            double singleCps = effCps / count;
            return stack.getAmount() * stack.getChance() * singleCps;
        }

        @Override
        public void renderModal(ClientDialog.ModalContext context) {
            render(context.graphics(), context.mouseX(), context.mouseY());
        }

        public void render(GuiGraphics graphics, int mouseX, int mouseY) {
            if (!visible || targetNode == null || outputIndex < 0) return;

            Minecraft mc = Minecraft.getInstance();
            Font font = mc.font;
            int x = (parent.width - DIALOG_WIDTH) / 2;
            int y = (parent.height - DIALOG_HEIGHT) / 2;

            renderDialogBackground(graphics, x, y);
            renderHeader(graphics, font, x, y);

            ApiModelRecipe.Stack outStack = targetNode.getOutputs().get(outputIndex);
            renderTargetInfo(graphics, font, x, y, outStack);

            if (rateEditBox != null) {
                rateEditBox.render(graphics, mouseX, mouseY, 0);
            }

            renderPreview(graphics, font, x, y, outStack);
            renderButtons(graphics, font, x, y, mouseX, mouseY);
        }

        private void renderDialogBackground(GuiGraphics graphics, int x, int y) {
            graphics.fill(0, 0, parent.width, parent.height, 0x77000000);
            graphics.fill(x, y, x + DIALOG_WIDTH, y + DIALOG_HEIGHT, 0xEE161B22);
            graphics.renderOutline(x, y, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF35445E);
        }

        private void renderHeader(GuiGraphics graphics, Font font, int x, int y) {
            graphics.fill(x, y, x + DIALOG_WIDTH, y + 20, 0xFF222834);
            graphics.renderOutline(x, y, DIALOG_WIDTH, 20, 0xFF35445E);
            String title = Component.translatable("gui.gtcalcboard.editor.target_rate_title").getString();
            graphics.drawString(font, "§e🎯 " + title, x + 8, y + 6, 0xFFFFFFFF, false);
        }

        private void renderTargetInfo(GuiGraphics graphics, Font font, int x, int y, ApiModelRecipe.Stack stack) {
            ClientRender.Ingredients.render(graphics, stack, x + 16, y + 26);
            graphics.drawString(font, stack.getDisplayName(), x + 38, y + 30, 0xFFFFFFFF, false);

            double singleRate = calculateSingleOutputRate(targetNode, stack);
            String singleStr = ClientGuiFormat.formatRate(singleRate, stack);
            String singleInfo = Component.translatable("gui.gtcalcboard.editor.target_rate_single", singleStr).getString();
            graphics.drawString(font, singleInfo, x + 16, y + 48, 0xFFAABBCC, false);

            String currentInfo = Component.translatable("gui.gtcalcboard.editor.target_rate_current",
                    String.format(Locale.ROOT, "%.4f", targetNode.getMachineCount())).getString();
            graphics.drawString(font, currentInfo, x + 16, y + 60, 0xFFAABBCC, false);
        }

        private void renderPreview(GuiGraphics graphics, Font font, int x, int y, ApiModelRecipe.Stack stack) {
            String input = rateEditBox != null ? rateEditBox.getValue() : "";
            OptionalDouble parsed = ClientGui.RateParser.parseRate(input, stack.isFluid(), ClientGuiFormat.getActiveTimeUnit());

            if (parsed.isPresent()) {
                double singleRate = calculateSingleOutputRate(targetNode, stack);
                if (singleRate > 0.00001) {
                    double reqCount = parsed.getAsDouble() / singleRate;
                    double finalCount = Math.max(0.0001, Math.round(reqCount * 10000.0) / 10000.0);
                    String preview = Component.translatable("gui.gtcalcboard.editor.target_rate_preview",
                            String.format(Locale.ROOT, "%.4f", finalCount)).getString();
                    graphics.drawString(font, "§a✔ " + preview, x + 16, y + 102, 0xFF55FF88, false);
                    return;
                }
            }
            String hint = Component.translatable("gui.gtcalcboard.editor.target_rate_hint").getString();
            graphics.drawString(font, "§7" + hint, x + 16, y + 102, 0xFF888888, false);
        }

        private void renderButtons(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
            int applyX = x + DIALOG_WIDTH - 120;
            int cancelX = x + DIALOG_WIDTH - 60;
            int btnY = y + DIALOG_HEIGHT - 26;

            boolean applyHover = mouseX >= applyX && mouseX <= applyX + 54 && mouseY >= btnY && mouseY <= btnY + 18;
            boolean cancelHover = mouseX >= cancelX && mouseX <= cancelX + 48 && mouseY >= btnY && mouseY <= btnY + 18;

            drawButton(graphics, font, Component.translatable("gui.gtcalcboard.apply_btn").getString(), applyX, btnY, 54, 18, applyHover, 0xFF355E3B, 0xFF55FF88);
            drawButton(graphics, font, Component.translatable("gui.gtcalcboard.cancel_btn").getString(), cancelX, btnY, 48, 18, cancelHover, 0xFF4A2B2B, 0xFFFF7777);
        }

        private void drawButton(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, boolean hover, int bg, int border) {
            graphics.fill(bx, by, bx + bw, by + bh, hover ? 0xFF3A475C : bg);
            graphics.renderOutline(bx, by, bw, bh, hover ? 0xFFFFFFFF : border);
            graphics.drawCenteredString(font, text, bx + bw / 2, by + 5, hover ? 0xFFFFFFFF : 0xFFDDDDDD);
        }

        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;

            int x = (parent.width - DIALOG_WIDTH) / 2;
            int y = (parent.height - DIALOG_HEIGHT) / 2;

            if (rateEditBox != null && rateEditBox.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }

            int applyX = x + DIALOG_WIDTH - 120;
            int cancelX = x + DIALOG_WIDTH - 60;
            int btnY = y + DIALOG_HEIGHT - 26;

            if (button == 0) {
                if (mouseX >= applyX && mouseX <= applyX + 54 && mouseY >= btnY && mouseY <= btnY + 18) {
                    apply();
                    return true;
                }
                if (mouseX >= cancelX && mouseX <= cancelX + 48 && mouseY >= btnY && mouseY <= btnY + 18) {
                    close();
                    return true;
                }
            }

            return mouseX >= x && mouseX <= x + DIALOG_WIDTH && mouseY >= y && mouseY <= y + DIALOG_HEIGHT;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;

            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                apply();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (rateEditBox != null) {
                return rateEditBox.keyPressed(keyCode, scanCode, modifiers);
            }
            return false;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!visible || rateEditBox == null) return false;
            return rateEditBox.charTyped(codePoint, modifiers);
        }

        private void apply() {
            if (targetNode == null || outputIndex < 0 || rateEditBox == null) return;

            ApiModelRecipe.Stack stack = targetNode.getOutputs().get(outputIndex);
            OptionalDouble parsed = ClientGui.RateParser.parseRate(rateEditBox.getValue(), stack.isFluid(), ClientGuiFormat.getActiveTimeUnit());
            if (parsed.isEmpty()) return;

            double singleRate = calculateSingleOutputRate(targetNode, stack);
            if (singleRate <= 0.00001) return;

            double reqCount = parsed.getAsDouble() / singleRate;
            double finalCount = Math.max(0.0001, Math.round(reqCount * 10000.0) / 10000.0);

            double oldC = targetNode.getMachineCount();
            targetNode.setMachineCount(finalCount);
            targetNode.setBaseNode(true);

            if (parent != null) {
                if (targetNode.isCompoundNode() && parent.getGraph() != null) {
                    parent.getGraph().syncCompoundParameters(targetNode);
                }
                parent.recordCommand(ApiHistoryCommands.ModifyProperty.machineCount(targetNode.getId(), oldC, finalCount));
                parent.markSummaryDirty();
            }

            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            }

            String msg = Component.translatable("gui.gtcalcboard.editor.target_rate_applied",
                    targetNode.getName(), String.format(Locale.ROOT, "%.4f", finalCount)).getString();
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ " + msg));

            close();
        }
    }
}
