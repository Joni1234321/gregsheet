package com.gtceu.calcboard;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * Inline text editing: cursor, selection, Home/End, Shift-selection, Ctrl word jumps,
 * Delete/Backspace and Ctrl+A/C/V/X.
 */
public class ClientGuiEditors {

    private final StringBuilder text = new StringBuilder();
    private int cursorPos = 0;
    private int highlightPos = 0;
    private final int maxLength;
    private boolean isEditing = false;
    private final Predicate<Character> charFilter;

    public ClientGuiEditors(int maxLength, Predicate<Character> charFilter) {
        this.maxLength = maxLength;
        this.charFilter = charFilter;
    }

    public boolean isEditing() {
        return isEditing;
    }

    public void startEditing(String initialText) {
        isEditing = true;
        text.setLength(0);
        if (initialText != null) text.append(initialText);
        cursorPos = highlightPos = text.length();
    }

    public void stopEditing() {
        isEditing = false;
    }

    public String getText() {
        return text.toString();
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
        return text.substring(getSelectionStart(), getSelectionEnd());
    }

    public void deleteSelection() {
        int start = getSelectionStart();
        text.delete(start, getSelectionEnd());
        cursorPos = highlightPos = start;
    }

    public void insertText(String str) {
        if (str == null || str.isEmpty()) return;
        deleteSelection();
        for (char c : str.toCharArray()) {
            if (charFilter.test(c) && text.length() < maxLength) {
                text.insert(cursorPos++, c);
            }
        }
        highlightPos = cursorPos;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!isEditing || (codePoint < 32 && codePoint != '\t') || !charFilter.test(codePoint)) return false;
        insertText(String.valueOf(codePoint));
        return true;
    }

    private int charIndexAt(Font font, double relativeX) {
        if (relativeX <= 0) return 0;
        int accW = 0;
        for (int i = 0; i < text.length(); i++) {
            int charW = font.width(String.valueOf(text.charAt(i)));
            if (relativeX < accW + charW / 2.0) return i;
            accW += charW;
        }
        return text.length();
    }

    public void onClick(Font font, double relativeX, boolean shiftDown) {
        cursorPos = charIndexAt(font, relativeX);
        if (!shiftDown) highlightPos = cursorPos;
    }

    public void onDrag(Font font, double relativeX) {
        cursorPos = charIndexAt(font, relativeX);
    }

    /** Always consumes the key while editing, so it does not reach the canvas shortcuts. */
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isEditing) return false;
        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown();
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 || Screen.hasShiftDown();
        var keyboard = Minecraft.getInstance().keyboardHandler;
        int len = text.length();

        if (ctrl && keyCode == GLFW.GLFW_KEY_A) {
            highlightPos = 0;
            cursorPos = len;
        } else if (ctrl && (keyCode == GLFW.GLFW_KEY_C || keyCode == GLFW.GLFW_KEY_X)) {
            if (hasSelection()) {
                keyboard.setClipboard(getSelectedText());
                if (keyCode == GLFW.GLFW_KEY_X) deleteSelection();
            }
        } else if (ctrl && keyCode == GLFW.GLFW_KEY_V) {
            insertText(keyboard.getClipboard());
        } else if (keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_END) {
            cursorPos = keyCode == GLFW.GLFW_KEY_HOME ? 0 : len;
            if (!shift) highlightPos = cursorPos;
        } else if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
            boolean left = keyCode == GLFW.GLFW_KEY_LEFT;
            if (ctrl) cursorPos = left ? previousWordBreak(cursorPos) : nextWordBreak(cursorPos);
            else if (!shift && hasSelection()) cursorPos = left ? getSelectionStart() : getSelectionEnd();
            else cursorPos = left ? Math.max(0, cursorPos - 1) : Math.min(len, cursorPos + 1);
            if (!shift) highlightPos = cursorPos;
        } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) {
            if (hasSelection()) {
                deleteSelection();
            } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE && cursorPos > 0) {
                int from = ctrl ? previousWordBreak(cursorPos) : cursorPos - 1;
                text.delete(from, cursorPos);
                cursorPos = highlightPos = from;
            } else if (keyCode == GLFW.GLFW_KEY_DELETE && cursorPos < len) {
                text.delete(cursorPos, ctrl ? nextWordBreak(cursorPos) : cursorPos + 1);
                highlightPos = cursorPos;
            }
        }
        return true;
    }

    private int previousWordBreak(int from) {
        if (from <= 0) return 0;
        int idx = from - 1;
        while (idx > 0 && Character.isWhitespace(text.charAt(idx))) idx--;
        while (idx > 0 && !Character.isWhitespace(text.charAt(idx - 1))) idx--;
        return idx;
    }

    private int nextWordBreak(int from) {
        int idx = from;
        while (idx < text.length() && !Character.isWhitespace(text.charAt(idx))) idx++;
        while (idx < text.length() && Character.isWhitespace(text.charAt(idx))) idx++;
        return idx;
    }

    /** Shared part of the inline editors on a machine card. */
    abstract static class Field {
        final ClientGuiCard widget;
        final ClientGuiEditors editor;
        private final boolean escapeCommits;

        Field(ClientGuiCard widget, ClientGuiEditors editor, boolean escapeCommits) {
            this.widget = widget;
            this.editor = editor;
            this.escapeCommits = escapeCommits;
        }

        /** Applies the trimmed text once editing has stopped. */
        abstract void apply(String text);

        abstract String idleText();

        public void commit() {
            if (!editor.isEditing()) return;
            String text = editor.getText().trim();
            editor.stopEditing();
            apply(text);
            widget.invalidateCache();
        }

        public boolean isEditing() {
            return editor.isEditing();
        }

        public ClientGuiEditors getEditor() {
            return editor;
        }

        public void updateBuffer() {
            widget.invalidateCache();
        }

        public String getDisplayText() {
            if (!editor.isEditing()) return idleText();
            String txt = editor.getText();
            int cursor = editor.cursorPos;
            if ((System.currentTimeMillis() / 500) % 2 == 0 && !editor.hasSelection()) {
                return cursor >= txt.length() ? txt + "_" : txt.substring(0, cursor) + "|" + txt.substring(cursor);
            }
            return txt;
        }

        public boolean charTyped(char codePoint, int modifiers) {
            return editor.charTyped(codePoint, modifiers);
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!editor.isEditing()) return false;
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || (escapeCommits && keyCode == GLFW.GLFW_KEY_ESCAPE)) {
                commit();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                editor.stopEditing();
                return true;
            }
            return editor.keyPressed(keyCode, scanCode, modifiers);
        }

        public void onClick(Font font, double mouseX, double textStartX, boolean shiftDown) {
            editor.onClick(font, mouseX - textStartX, shiftDown);
        }

        public void onDrag(Font font, double mouseX, double textStartX) {
            editor.onDrag(font, mouseX - textStartX);
        }
    }

    /** Machine count. */
    public static class Count extends Field {

        public Count(ClientGuiCard widget) {
            super(widget, new ClientGuiEditors(12, c -> Character.isDigit(c) || c == '.'), true);
        }

        public void startEditing() {
            editor.startEditing(formatCount(widget.getNode().getMachineCount()));
        }

        @Override
        void apply(String text) {
            CoreModelNode node = widget.getNode();
            double oldVal = node.getMachineCount();
            double parsed;
            try {
                parsed = Double.parseDouble(text);
            } catch (NumberFormatException e) {
                return;
            }
            if (parsed <= 0 || Math.abs(parsed - oldVal) <= 0.0001) return;
            if (node.isModule()) {
                CoreSolverModules.scaleModuleSubPage(node, parsed);
            } else {
                node.setMachineCount(parsed);
            }
            var parent = widget.getParent();
            if (parent == null) return;
            parent.recordCommand(CoreHistoryCommands.ModifyProperty.machineCount(node.getId(), oldVal, parsed));
            if (node.isCompoundNode()) parent.getGraph().syncCompoundParameters(node);
            if (node.isCompoundNode() || node.isModule()) {
                parent.rebuildBoardWidgets();
                parent.markSummaryDirty();
            }
        }

        @Override
        String idleText() {
            return formatCount(widget.getNode().getMachineCount());
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (!editor.isEditing()) return false;
            if (codePoint == '.' && editor.getText().contains(".") && !editor.getSelectedText().contains(".")) {
                return false;
            }
            return editor.charTyped(codePoint, modifiers);
        }

        public static String formatCount(double count) {
            return String.format(java.util.Locale.ROOT, "%.2f", count).replaceAll("\\.?0+$", "");
        }
    }

    /** Node, group and module names. Escape cancels. */
    public static class Name extends Field {

        private final CoreModelNode node;

        public Name(ClientGuiCard widget, CoreModelNode node) {
            super(widget, new ClientGuiEditors(48, c -> true), false);
            this.node = node;
        }

        public void startEditing() {
            editor.startEditing(node.getName());
        }

        public void commitEdit() {
            if (!editor.isEditing()) return;
            String text = editor.getText().trim();
            editor.stopEditing();
            apply(text);
        }

        @Override
        public void commit() {
            commitEdit();
        }

        @Override
        void apply(String text) {
            String oldName = node.getName();
            if (text.isEmpty() || text.equals(oldName)) return;
            node.setName(text);
            node.setHasCustomName(true);
            if (widget.getParent() != null) {
                widget.getParent().recordCommand(CoreHistoryCommands.ModifyProperty.customName(node.getId(), oldName, text));
            }
            ClientTutorial.getInstance().onNodeRenamed();
        }

        @Override
        String idleText() {
            return node.getName();
        }
    }

    /** Machine parallel factor. */
    public static class Parallel extends Field {

        public Parallel(ClientGuiCard widget) {
            super(widget, new ClientGuiEditors(8, Character::isDigit), true);
        }

        public void startEditing() {
            editor.startEditing(String.valueOf(widget.getNode().getParallel()));
        }

        @Override
        void apply(String text) {
            int parsed;
            try {
                parsed = Integer.parseInt(text);
            } catch (NumberFormatException e) {
                return;
            }
            CoreModelNode node = widget.getNode();
            int oldVal = node.getParallel();
            int newVal = Math.min(65536, parsed);
            if (parsed < 1 || oldVal == newVal) return;
            node.setParallel(newVal);
            widget.invalidateCache();
            var parent = widget.getParent();
            if (parent == null) return;
            parent.recordCommand(CoreHistoryCommands.ModifyProperty.parallel(node.getId(), oldVal, newVal));
            if (node.isCompoundNode() && parent.getGraph() != null) {
                parent.getGraph().syncCompoundParameters(node);
                parent.rebuildBoardWidgets();
            }
            parent.markSummaryDirty();
        }

        @Override
        String idleText() {
            return Component.translatable("gui.gtcalcboard.parallel", String.valueOf(widget.getNode().getParallel())).getString();
        }
    }

    /** Target batch amount on reroute and goal nodes. Escape cancels. */
    public static class TargetBatch extends Field {

        public TargetBatch(ClientGuiCard widget) {
            super(widget, new ClientGuiEditors(24, c -> Character.isDigit(c) || c == '.' || c == ' ' || Character.isLetter(c)), false);
        }

        public void startEditing() {
            editor.startEditing(ClientGuiFormat.formatEditAmount(widget.getNode().getTargetBatchAmount(), isFluid()));
        }

        @Override
        void apply(String text) {
            CoreModelNode node = widget.getNode();
            double parsed = ClientGuiFormat.parseBatchAmount(text, isFluid());
            if (parsed < 0 || Math.abs(parsed - node.getTargetBatchAmount()) <= 0.0001) return;
            node.setTargetBatchAmount(parsed);
            if (widget.getParent() != null) widget.getParent().markSummaryDirty();
            ClientTutorial.getInstance().onTargetBatchConfigured(node, parsed);
        }

        private boolean isFluid() {
            CoreModelNode node = widget.getNode();
            return !node.getInputs().isEmpty() && node.getInputs().get(0).isFluid();
        }

        @Override
        String idleText() {
            double amount = widget.getNode().getTargetBatchAmount();
            return amount <= 0 ? "" : ClientGuiFormat.formatBatchAmount(amount, isFluid());
        }
    }
}
