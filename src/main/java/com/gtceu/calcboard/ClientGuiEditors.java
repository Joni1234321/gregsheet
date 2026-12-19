package com.gtceu.calcboard;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Reusable inline text editing engine supporting cursor positioning, selection range,
 * Home/End navigation, Shift-selection, Delete/Backspace, and Ctrl+A/C/V/X clipboard operations.
 */
public class ClientGuiEditors {

    private final StringBuilder text = new StringBuilder();
    private int cursorPos = 0;
    private int highlightPos = 0;
    private int maxLength = 64;
    private boolean isEditing = false;
    private Predicate<Character> charFilter = c -> true;

    // Fallback clipboard buffer for headless test environments
    private static String fallbackClipboard = "";

    public ClientGuiEditors() {}

    public ClientGuiEditors(int maxLength) {
        this.maxLength = maxLength;
    }

    public ClientGuiEditors(int maxLength, Predicate<Character> charFilter) {
        this.maxLength = maxLength;
        this.charFilter = charFilter != null ? charFilter : c -> true;
    }

    public void setMaxLength(int maxLength) {
        this.maxLength = maxLength;
    }

    public boolean isEditing() {
        return isEditing;
    }

    public void startEditing(String initialText) {
        this.isEditing = true;
        this.text.setLength(0);
        if (initialText != null) {
            this.text.append(initialText);
        }
        this.cursorPos = this.text.length();
        this.highlightPos = this.cursorPos;
    }

    public void stopEditing() {
        this.isEditing = false;
    }

    public String getText() {
        return text.toString();
    }

    public void setText(String newText) {
        this.text.setLength(0);
        if (newText != null) {
            this.text.append(newText);
        }
        clampCursor();
    }

    public int getCursorPos() {
        return cursorPos;
    }

    public int getHighlightPos() {
        return highlightPos;
    }

    public int getSelectionStart() {
        return Math.min(cursorPos, highlightPos);
    }

    public int getSelectionEnd() {
        return Math.max(cursorPos, highlightPos);
    }

    public boolean hasSelection() {
        return cursorPos != highlightPos;
    }

    public String getSelectedText() {
        if (!hasSelection()) return "";
        return text.substring(getSelectionStart(), getSelectionEnd());
    }

    public void deleteSelection() {
        if (!hasSelection()) return;
        int start = getSelectionStart();
        int end = getSelectionEnd();
        text.delete(start, end);
        cursorPos = start;
        highlightPos = start;
    }

    public void insertText(String str) {
        if (str == null || str.isEmpty()) return;
        if (hasSelection()) {
            deleteSelection();
        }

        StringBuilder filtered = new StringBuilder();
        for (int i = 0; i < str.length(); i++) {
            char c = str.charAt(i);
            if (charFilter.test(c) && (text.length() + filtered.length()) < maxLength) {
                filtered.append(c);
            }
        }

        if (filtered.length() > 0) {
            text.insert(cursorPos, filtered.toString());
            cursorPos += filtered.length();
            highlightPos = cursorPos;
        }
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!isEditing) return false;
        if (codePoint < 32 && codePoint != '\t') return false;
        if (!charFilter.test(codePoint)) return false;

        insertText(String.valueOf(codePoint));
        return true;
    }

    public int getCharIndexAt(net.minecraft.client.gui.Font font, double relativeX) {
        if (font == null || relativeX <= 0) return 0;
        String s = text.toString();
        int len = s.length();
        int accW = 0;
        for (int i = 0; i < len; i++) {
            int charW = font.width(String.valueOf(s.charAt(i)));
            if (relativeX < accW + charW / 2.0) {
                return i;
            }
            accW += charW;
        }
        return len;
    }

    public void onClick(net.minecraft.client.gui.Font font, double relativeX, boolean shiftDown) {
        int idx = getCharIndexAt(font, relativeX);
        cursorPos = idx;
        if (!shiftDown) {
            highlightPos = idx;
        }
    }

    public void onDrag(net.minecraft.client.gui.Font font, double relativeX) {
        cursorPos = getCharIndexAt(font, relativeX);
    }

    private static boolean isShiftDown(int modifiers) {
        if ((modifiers & GLFW.GLFW_MOD_SHIFT) != 0) return true;
        try {
            return net.minecraft.client.gui.screens.Screen.hasShiftDown();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isControlDown(int modifiers) {
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0) return true;
        try {
            return net.minecraft.client.gui.screens.Screen.hasControlDown();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isEditing) return false;

        boolean isCtrl = isControlDown(modifiers);
        boolean isShift = isShiftDown(modifiers);

        // Clipboard: Ctrl + A (Select All)
        if (isCtrl && keyCode == GLFW.GLFW_KEY_A) {
            selectAll();
            return true;
        }

        // Clipboard: Ctrl + C (Copy)
        if (isCtrl && keyCode == GLFW.GLFW_KEY_C) {
            if (hasSelection()) {
                setClipboard(getSelectedText());
            }
            return true;
        }

        // Clipboard: Ctrl + X (Cut)
        if (isCtrl && keyCode == GLFW.GLFW_KEY_X) {
            if (hasSelection()) {
                setClipboard(getSelectedText());
                deleteSelection();
            }
            return true;
        }

        // Clipboard: Ctrl + V (Paste)
        if (isCtrl && keyCode == GLFW.GLFW_KEY_V) {
            String clip = getClipboard();
            if (clip != null && !clip.isEmpty()) {
                insertText(clip);
            }
            return true;
        }

        // Navigation: Home
        if (keyCode == GLFW.GLFW_KEY_HOME) {
            cursorPos = 0;
            if (!isShift) {
                highlightPos = 0;
            }
            return true;
        }

        // Navigation: End
        if (keyCode == GLFW.GLFW_KEY_END) {
            cursorPos = text.length();
            if (!isShift) {
                highlightPos = text.length();
            }
            return true;
        }

        // Navigation: Left Arrow
        if (keyCode == GLFW.GLFW_KEY_LEFT) {
            if (isCtrl) {
                cursorPos = findPreviousWordBreak(cursorPos);
            } else {
                if (!isShift && hasSelection()) {
                    cursorPos = getSelectionStart();
                } else {
                    cursorPos = Math.max(0, cursorPos - 1);
                }
            }
            if (!isShift) {
                highlightPos = cursorPos;
            }
            return true;
        }

        // Navigation: Right Arrow
        if (keyCode == GLFW.GLFW_KEY_RIGHT) {
            if (isCtrl) {
                cursorPos = findNextWordBreak(cursorPos);
            } else {
                if (!isShift && hasSelection()) {
                    cursorPos = getSelectionEnd();
                } else {
                    cursorPos = Math.min(text.length(), cursorPos + 1);
                }
            }
            if (!isShift) {
                highlightPos = cursorPos;
            }
            return true;
        }

        // Deletion: Backspace
        if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            if (hasSelection()) {
                deleteSelection();
            } else if (cursorPos > 0) {
                if (isCtrl) {
                    int prevWord = findPreviousWordBreak(cursorPos);
                    text.delete(prevWord, cursorPos);
                    cursorPos = prevWord;
                    highlightPos = prevWord;
                } else {
                    text.deleteCharAt(cursorPos - 1);
                    cursorPos--;
                    highlightPos = cursorPos;
                }
            }
            return true;
        }

        // Deletion: Delete
        if (keyCode == GLFW.GLFW_KEY_DELETE) {
            if (hasSelection()) {
                deleteSelection();
            } else if (cursorPos < text.length()) {
                if (isCtrl) {
                    int nextWord = findNextWordBreak(cursorPos);
                    text.delete(cursorPos, nextWord);
                    highlightPos = cursorPos;
                } else {
                    text.deleteCharAt(cursorPos);
                    highlightPos = cursorPos;
                }
            }
            return true;
        }

        // Consume other keys to prevent leaking to global canvas shortcuts while editing
        return true;
    }

    public void selectAll() {
        this.highlightPos = 0;
        this.cursorPos = text.length();
    }

    private void clampCursor() {
        if (cursorPos < 0) cursorPos = 0;
        if (cursorPos > text.length()) cursorPos = text.length();
        if (highlightPos < 0) highlightPos = 0;
        if (highlightPos > text.length()) highlightPos = text.length();
    }

    private int findPreviousWordBreak(int from) {
        if (from <= 0) return 0;
        int idx = from - 1;
        while (idx > 0 && Character.isWhitespace(text.charAt(idx))) {
            idx--;
        }
        while (idx > 0 && !Character.isWhitespace(text.charAt(idx - 1))) {
            idx--;
        }
        return Math.max(0, idx);
    }

    private int findNextWordBreak(int from) {
        int len = text.length();
        if (from >= len) return len;
        int idx = from;
        while (idx < len && !Character.isWhitespace(text.charAt(idx))) {
            idx++;
        }
        while (idx < len && Character.isWhitespace(text.charAt(idx))) {
            idx++;
        }
        return Math.min(len, idx);
    }

    public static void setClipboard(String text) {
        if (text == null) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                mc.keyboardHandler.setClipboard(text);
                return;
            }
        } catch (Throwable ignored) {}
        fallbackClipboard = text;
    }

    public static String getClipboard() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.keyboardHandler != null) {
                return mc.keyboardHandler.getClipboard();
            }
        } catch (Throwable ignored) {}
        return fallbackClipboard;
    }

    /**
     * Handles inline text editing for machine count inside a ClientGuiNode using ClientGuiEditors.
     */
    public static class Count {

        private final ClientGuiNode widget;
        private final ClientGuiEditors editor;

        public Count(ClientGuiNode widget) {
            this.widget = widget;
            this.editor = new ClientGuiEditors(12, c -> Character.isDigit(c) || c == '.');
        }

        public boolean isEditing() {
            return editor.isEditing();
        }

        public ClientGuiEditors getEditor() {
            return editor;
        }

        public void startEditing() {
            editor.startEditing(formatCount(widget.getNode().getMachineCount()));
        }

        public void commit() {
            if (!editor.isEditing()) return;
            double oldVal = widget.getNode().getMachineCount();
            String text = editor.getText().trim();
            editor.stopEditing();

            try {
                double parsed = Double.parseDouble(text);
                if (parsed > 0 && Math.abs(parsed - oldVal) > 0.0001) {
                    if (widget.getNode().isModule()) {
                        com.gtceu.calcboard.ApiSolverModules.scaleModuleSubPage(widget.getNode(), parsed);
                    } else {
                        widget.getNode().setMachineCount(parsed);
                    }
                    if (widget.getParent() != null) {
                        widget.getParent().recordCommand(ApiHistoryCommands.ModifyProperty.machineCount(
                            widget.getNode().getId(),
                            oldVal,
                            parsed
                        ));
                        if (widget.getNode().isCompoundNode()) {
                            widget.getParent().getGraph().syncCompoundParameters(widget.getNode());
                            widget.getParent().rebuildBoardWidgets();
                            widget.getParent().markSummaryDirty();
                        } else if (widget.getNode().isModule()) {
                            widget.getParent().rebuildBoardWidgets();
                            widget.getParent().markSummaryDirty();
                        }
                    }
                }
            } catch (NumberFormatException ignored) {}

            widget.invalidateCache();
        }

        public void updateBuffer() {
            if (!editor.isEditing()) {
                // No action needed when not editing
            }
            widget.invalidateCache();
        }

        public String getDisplayText() {
            if (editor.isEditing()) {
                String txt = editor.getText();
                int cursor = editor.getCursorPos();
                boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
                if (blink && !editor.hasSelection()) {
                    if (cursor >= txt.length()) {
                        return txt + "_";
                    }
                    return txt.substring(0, cursor) + "|" + txt.substring(cursor);
                }
                return txt;
            }
            return formatCount(widget.getNode().getMachineCount());
        }

        public boolean charTyped(char codePoint, int modifiers) {
            if (!editor.isEditing()) return false;
            if (codePoint == '.' && editor.getText().contains(".") && !editor.getSelectedText().contains(".")) {
                return false;
            }
            return editor.charTyped(codePoint, modifiers);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!editor.isEditing()) return false;

            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_ESCAPE) {
                commit();
                return true;
            }

            return editor.keyPressed(keyCode, scanCode, modifiers);
        }

        public void onClick(net.minecraft.client.gui.Font font, double mouseX, double textStartX, boolean shiftDown) {
            editor.onClick(font, mouseX - textStartX, shiftDown);
        }

        public void onDrag(net.minecraft.client.gui.Font font, double mouseX, double textStartX) {
            editor.onDrag(font, mouseX - textStartX);
        }

        public static String formatCount(double count) {
            return String.format(java.util.Locale.ROOT, "%.2f", count).replaceAll("\\.?0+$", "");
        }
    }

    /**
     * Handles rich inline text editing for node, group, and module names using ClientGuiEditors.
     */
    public static class Name {

        private final ClientGuiNode widget;
        private final ApiModelNode node;
        private final ClientGuiEditors editor;

        public Name(ClientGuiNode widget, ApiModelNode node) {
            this.widget = widget;
            this.node = node;
            this.editor = new ClientGuiEditors(48);
        }

        public boolean isEditing() {
            return editor.isEditing();
        }

        public ClientGuiEditors getEditor() {
            return editor;
        }

        public void startEditing() {
            editor.startEditing(node.getName());
        }

        public void commitEdit() {
            if (!editor.isEditing()) return;
            String oldName = node.getName();
            String text = editor.getText().trim();
            editor.stopEditing();

            if (!text.isEmpty() && !text.equals(oldName)) {
                node.setName(text);
                node.setHasCustomName(true);
                if (widget != null && widget.getParent() != null) {
                    widget.getParent().recordCommand(com.gtceu.calcboard.ApiHistoryCommands.ModifyProperty.customName(
                        node.getId(),
                        oldName,
                        text
                    ));
                }
                ClientTutorial.getInstance().onNodeRenamed();
            }
        }

        public void cancelEdit() {
            editor.stopEditing();
        }

        public String getDisplayText() {
            if (editor.isEditing()) {
                String txt = editor.getText();
                int cursor = editor.getCursorPos();
                boolean blink = (System.currentTimeMillis() % 1000) < 500;
                if (blink && !editor.hasSelection()) {
                    if (cursor >= txt.length()) {
                        return txt + "_";
                    }
                    return txt.substring(0, cursor) + "|" + txt.substring(cursor);
                }
                return txt;
            }
            return node.getName();
        }

        public boolean charTyped(char codePoint, int modifiers) {
            return editor.charTyped(codePoint, modifiers);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!editor.isEditing()) return false;

            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                commitEdit();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancelEdit();
                return true;
            }

            return editor.keyPressed(keyCode, scanCode, modifiers);
        }

        public void onClick(net.minecraft.client.gui.Font font, double mouseX, double textStartX, boolean shiftDown) {
            editor.onClick(font, mouseX - textStartX, shiftDown);
        }

        public void onDrag(net.minecraft.client.gui.Font font, double mouseX, double textStartX) {
            editor.onDrag(font, mouseX - textStartX);
        }
    }

    /**
     * Handles inline text editing and interactive manipulation for machine parallel factor using ClientGuiEditors.
     */
    public static class Parallel {

        private final ClientGuiNode widget;
        private final ClientGuiEditors editor;

        public Parallel(ClientGuiNode widget) {
            this.widget = widget;
            this.editor = new ClientGuiEditors(8, Character::isDigit);
        }

        public boolean isEditing() {
            return editor.isEditing();
        }

        public ClientGuiEditors getEditor() {
            return editor;
        }

        public void startEditing() {
            editor.startEditing(String.valueOf(widget.getNode().getParallel()));
        }

        public void commit() {
            if (!editor.isEditing()) return;
            int oldVal = widget.getNode().getParallel();
            String text = editor.getText().trim();
            editor.stopEditing();

            try {
                int parsed = Integer.parseInt(text);
                if (parsed >= 1) {
                    applyParallelChange(oldVal, Math.min(65536, parsed), true);
                }
            } catch (NumberFormatException ignored) {}

            widget.invalidateCache();
        }

        public void updateBuffer() {
            widget.invalidateCache();
        }

        public String getDisplayText() {
            if (editor.isEditing()) {
                String txt = editor.getText();
                int cursor = editor.getCursorPos();
                boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
                if (blink && !editor.hasSelection()) {
                    if (cursor >= txt.length()) {
                        return txt + "_";
                    }
                    return txt.substring(0, cursor) + "|" + txt.substring(cursor);
                }
                return txt;
            }
            return Component.translatable("gui.gtcalcboard.parallel", String.valueOf(widget.getNode().getParallel())).getString();
        }

        public boolean charTyped(char codePoint, int modifiers) {
            return editor.charTyped(codePoint, modifiers);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!editor.isEditing()) return false;

            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_ESCAPE) {
                commit();
                return true;
            }

            return editor.keyPressed(keyCode, scanCode, modifiers);
        }

        public void onClick(net.minecraft.client.gui.Font font, double mouseX, double textStartX, boolean shiftDown) {
            editor.onClick(font, mouseX - textStartX, shiftDown);
        }

        public void onDrag(net.minecraft.client.gui.Font font, double mouseX, double textStartX) {
            editor.onDrag(font, mouseX - textStartX);
        }

        private void applyParallelChange(int oldVal, int newVal, boolean recordHistory) {
            if (oldVal == newVal || widget.getNode() == null) return;
            var node = widget.getNode();
            node.setParallel(newVal);
            widget.invalidateCache();
            if (widget.getParent() == null) return;
            if (recordHistory) {
                widget.getParent().recordCommand(ApiHistoryCommands.ModifyProperty.parallel(node.getId(), oldVal, newVal));
            }
            if (node.isCompoundNode() && widget.getParent().getGraph() != null) {
                widget.getParent().getGraph().syncCompoundParameters(node);
                widget.getParent().rebuildBoardWidgets();
            }
            widget.getParent().markSummaryDirty();
        }
    }

    /**
     * Handles inline text editing for target batch goal quantity on reroute and goal nodes using ClientGuiEditors.
     */
    public static class TargetBatch {

        private final ClientGuiNode widget;
        private final ClientGuiEditors editor;

        public TargetBatch(ClientGuiNode widget) {
            this.widget = widget;
            this.editor = new ClientGuiEditors(24, c -> Character.isDigit(c) || c == '.' || c == ' ' || Character.isLetter(c));
        }

        public boolean isEditing() {
            return editor.isEditing();
        }

        public ClientGuiEditors getEditor() {
            return editor;
        }

        public void startEditing() {
            ApiModelNode node = widget.getNode();
            editor.startEditing(ClientGuiFormat.formatEditAmount(node.getTargetBatchAmount(), isFluid()));
        }

        public void commit() {
            if (!editor.isEditing()) return;
            ApiModelNode node = widget.getNode();
            double oldVal = node.getTargetBatchAmount();
            String text = editor.getText().trim();
            editor.stopEditing();

            try {
                double parsed = ClientGuiFormat.parseBatchAmount(text, isFluid());
                if (parsed >= 0 && Math.abs(parsed - oldVal) > 0.0001) {
                    node.setTargetBatchAmount(parsed);
                    if (widget.getParent() != null) {
                        widget.getParent().markSummaryDirty();
                    }
                    com.gtceu.calcboard.ClientTutorial.getInstance().onTargetBatchConfigured(node, parsed);
                }
            } catch (Exception ignored) {}

            widget.invalidateCache();
        }

        public void cancel() {
            editor.stopEditing();
        }

        public void updateBuffer() {
            widget.invalidateCache();
        }

        private boolean isFluid() {
            ApiModelNode node = widget.getNode();
            return !node.getInputs().isEmpty() && node.getInputs().get(0).isFluid();
        }

        public String getDisplayText() {
            if (editor.isEditing()) {
                String txt = editor.getText();
                int cursor = editor.getCursorPos();
                boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
                if (blink && !editor.hasSelection()) {
                    if (cursor >= txt.length()) {
                        return txt + "_";
                    }
                    return txt.substring(0, cursor) + "|" + txt.substring(cursor);
                }
                return txt;
            }
            double amount = widget.getNode().getTargetBatchAmount();
            if (amount <= 0) return "";
            return ClientGuiFormat.formatBatchAmount(amount, isFluid());
        }

        public boolean charTyped(char codePoint, int modifiers) {
            return editor.charTyped(codePoint, modifiers);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!editor.isEditing()) return false;

            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                commit();
                return true;
            } else if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancel();
                return true;
            }

            return editor.keyPressed(keyCode, scanCode, modifiers);
        }

        public void onClick(net.minecraft.client.gui.Font font, double mouseX, double textStartX, boolean shiftDown) {
            editor.onClick(font, mouseX - textStartX, shiftDown);
        }

        public void onDrag(net.minecraft.client.gui.Font font, double mouseX, double textStartX) {
            editor.onDrag(font, mouseX - textStartX);
        }
    }
}
