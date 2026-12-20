package com.gtceu.calcboard.client
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Naming
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.fmt
import kotlin.math.max
import kotlin.math.min
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
/** Text editing: cursor, selection, word jumps, and the usual Ctrl keys. */
class ClientGuiEditors(val maxLength: Int, val charFilter: (Char) -> Boolean) {
    val buffer = StringBuilder()
    var cursorPos = 0
    var highlightPos = 0
    var isEditing = Toggle.OFF

    fun startEditing(initialText: String?) {
        isEditing = Toggle.ON
        buffer.setLength(0)
        if (initialText != null) buffer.append(initialText)
        cursorPos = buffer.length
        highlightPos = cursorPos
    }

    fun stopEditing() { isEditing = Toggle.OFF }
    val text: String get() = buffer.toString()
    val selectionStart get() = min(cursorPos, highlightPos)
    val selectionEnd get() = max(cursorPos, highlightPos)
    fun hasSelection() = cursorPos != highlightPos
    val selectedText: String get() = buffer.substring(selectionStart, selectionEnd)

    fun deleteSelection() {
        val start = selectionStart
        buffer.delete(start, selectionEnd)
        cursorPos = start
        highlightPos = start
    }

    fun insertText(str: String?) {
        if (str.isNullOrEmpty()) return
        deleteSelection()
        for (c in str) { if (charFilter(c) && buffer.length < maxLength) buffer.insert(cursorPos++, c) }
        highlightPos = cursorPos
    }

    fun charTyped(codePoint: Char, modifiers: Int): Boolean {
        if (isEditing == Toggle.OFF || (codePoint.code < 32 && codePoint != '\t') || !charFilter(codePoint)) return false
        insertText(codePoint.toString())
        return true
    }

    fun charIndexAt(font: Font, relativeX: Double): Int {
        if (relativeX <= 0) return 0
        var accW = 0
        for (i in buffer.indices) {
            val charW = font.width(buffer[i].toString())
            if (relativeX < accW + charW / 2.0) return i
            accW += charW
        }
        return buffer.length
    }

    fun onClick(font: Font, relativeX: Double, shiftDown: Toggle) {
        cursorPos = charIndexAt(font, relativeX)
        if (shiftDown == Toggle.OFF) highlightPos = cursorPos
    }

    fun onDrag(font: Font, relativeX: Double) { cursorPos = charIndexAt(font, relativeX) }

    /** Always consumes the key while editing, so it does not reach the canvas shortcuts. */
    fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (isEditing == Toggle.OFF) return false
        val ctrl = (modifiers and GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown()
        val shift = (modifiers and GLFW.GLFW_MOD_SHIFT) != 0 || Screen.hasShiftDown()
        val keyboard = Minecraft.getInstance().keyboardHandler
        val len = buffer.length
        if (ctrl && keyCode == GLFW.GLFW_KEY_A) {
            highlightPos = 0
            cursorPos = len
        } else if (ctrl && (keyCode == GLFW.GLFW_KEY_C || keyCode == GLFW.GLFW_KEY_X)) {
            if (hasSelection()) {
                keyboard.clipboard = selectedText
                if (keyCode == GLFW.GLFW_KEY_X) deleteSelection()
            }
        }
        else if (ctrl && keyCode == GLFW.GLFW_KEY_V) { insertText(keyboard.clipboard) }
        else if (keyCode == GLFW.GLFW_KEY_HOME || keyCode == GLFW.GLFW_KEY_END) {
            cursorPos = if (keyCode == GLFW.GLFW_KEY_HOME) 0 else len
            if (!shift) highlightPos = cursorPos
        } else if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
            if (ctrl) { cursorPos = if (keyCode == GLFW.GLFW_KEY_LEFT) previousWordBreak(cursorPos) else nextWordBreak(cursorPos) }
            else if (!shift && hasSelection()) { cursorPos = if (keyCode == GLFW.GLFW_KEY_LEFT) selectionStart else selectionEnd }
            else { cursorPos = if (keyCode == GLFW.GLFW_KEY_LEFT) max(0, cursorPos - 1) else min(len, cursorPos + 1) }
            if (!shift) highlightPos = cursorPos
        } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) {
            if (hasSelection()) { deleteSelection() }
            else if (keyCode == GLFW.GLFW_KEY_BACKSPACE && cursorPos > 0) {
                val from = if (ctrl) previousWordBreak(cursorPos) else cursorPos - 1
                buffer.delete(from, cursorPos)
                cursorPos = from
                highlightPos = from
            } else if (keyCode == GLFW.GLFW_KEY_DELETE && cursorPos < len) {
                buffer.delete(cursorPos, if (ctrl) nextWordBreak(cursorPos) else cursorPos + 1)
                highlightPos = cursorPos
            }
        }
        return true
    }

    fun previousWordBreak(from: Int): Int {
        if (from <= 0) return 0
        var idx = from - 1
        while (idx > 0 && Character.isWhitespace(buffer[idx])) idx--
        while (idx > 0 && !Character.isWhitespace(buffer[idx - 1])) idx--
        return idx
    }

    fun nextWordBreak(from: Int): Int {
        var idx = from
        while (idx < buffer.length && !Character.isWhitespace(buffer[idx])) idx++
        while (idx < buffer.length && Character.isWhitespace(buffer[idx])) idx++
        return idx
    }

    /** Shared part of the inline editors on a machine card. */
    abstract class Field(val widget: ClientGuiCard, val editor: ClientGuiEditors, val escapeCommits: Toggle) {
        /** Applies the trimmed text once editing has stopped. */
        abstract fun apply(text: String)
        abstract fun idleText(): String

        open fun commit() {
            if (editor.isEditing == Toggle.OFF) return
            val text = editor.text.trim()
            editor.stopEditing()
            apply(text)
            widget.invalidateCache()
        }

        val displayText: String get() {
            if (editor.isEditing == Toggle.OFF) return idleText()
            val txt = editor.text
            val cursor = editor.cursorPos
            if ((System.currentTimeMillis() / 500) % 2 == 0L && !editor.hasSelection()) { return if (cursor >= txt.length) txt + "_" else txt.substring(0, cursor) + "|" + txt.substring(cursor) }
            return txt
        }

        open fun charTyped(codePoint: Char, modifiers: Int) = editor.charTyped(codePoint, modifiers)

        fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (editor.isEditing == Toggle.OFF) return false
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || (escapeCommits == Toggle.ON && keyCode == GLFW.GLFW_KEY_ESCAPE)) {
                commit()
                return true
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                editor.stopEditing()
                return true
            }
            return editor.keyPressed(keyCode, scanCode, modifiers)
        }

        fun onClick(font: Font, mouseX: Double, textStartX: Double, shiftDown: Toggle) { editor.onClick(font, mouseX - textStartX, shiftDown) }
        fun onDrag(font: Font, mouseX: Double, textStartX: Double) { editor.onDrag(font, mouseX - textStartX) }
    }

    /** Machine count. */
    class Count(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(12) { it.isDigit() || it == '.' }, Toggle.ON) {
        companion object { fun formatCount(count: Double) = fmt("%.2f", count).replace(Regex("\\.?0+$"), "") }
        var shownCount = Double.NaN
        var shownText = ""
        fun startEditing() { editor.startEditing(formatCount(widget.node.machineCount)) }

        override fun apply(text: String) {
            val node = widget.node
            val oldVal = node.machineCount
            val parsed = text.toDoubleOrNull() ?: return
            if (parsed <= 0 || Math.abs(parsed - oldVal) <= EPS) return
            node.machineCount = parsed
            val parent = widget.parent ?: return
            parent.recordCommand(CoreHistory.ModifyProperty.machineCount(node.id, oldVal, parsed))
            if (node.isCompoundNode) parent.graph.syncCompoundParameters(node)
            if (node.isCompoundNode || node.isModule) {
                parent.rebuildWidgets()
                parent.markSummaryDirty()
            }
        }

        /** Formatted again only when the count changes, as the card asks for it many times a frame. */
        override fun idleText(): String {
            val count = widget.node.machineCount
            if (count != shownCount) {
                shownCount = count
                shownText = formatCount(count)
            }
            return shownText
        }

        override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
            if (editor.isEditing == Toggle.OFF) return false
            if (codePoint == '.' && editor.text.contains(".") && !editor.selectedText.contains(".")) { return false }
            return editor.charTyped(codePoint, modifiers)
        }
    }

    /** Node, group and module names. Escape cancels. */
    class Name(widget: ClientGuiCard, val node: CoreModelNode) : Field(widget, ClientGuiEditors(48) { true }, Toggle.OFF) {
        fun startEditing() { editor.startEditing(node.name) }

        fun commitEdit() {
            if (editor.isEditing == Toggle.OFF) return
            val text = editor.text.trim()
            editor.stopEditing()
            apply(text)
        }

        override fun commit() { commitEdit() }

        override fun apply(text: String) {
            val oldName = node.name
            if (text.isEmpty() || text == oldName) return
            if (node.isModule) CoreSolverModules.rename(node, text)
            else node.setName(text)
            node.naming = Naming.CUSTOM
            widget.parent?.recordCommand(CoreHistory.ModifyProperty.customName(node.id, oldName, text))
            ClientTutorial.onNodeRenamed()
        }

        override fun idleText() = node.name.orEmpty()
    }

    /** Machine parallel factor. */
    class Parallel(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(8) { it.isDigit() }, Toggle.ON) {
        fun startEditing() { editor.startEditing(widget.node.parallel.toString()) }

        override fun apply(text: String) {
            val parsed = text.toIntOrNull() ?: return
            val node = widget.node
            val oldVal = node.parallel
            val newVal = min(65536, parsed)
            if (parsed < 1 || oldVal == newVal) return
            node.parallel = newVal
            widget.invalidateCache()
            val parent = widget.parent ?: return
            parent.recordCommand(CoreHistory.ModifyProperty.parallel(node.id, oldVal, newVal))
            if (node.isCompoundNode) {
                parent.graph.syncCompoundParameters(node)
                parent.rebuildWidgets()
            }
            parent.markSummaryDirty()
        }

        override fun idleText(): String = Component.translatable("gui.gtcalcboard.parallel", widget.node.parallel.toString()).string
    }

    /** Target batch amount on junctions and goal nodes. Escape cancels. */
    class TargetBatch(widget: ClientGuiCard) : Field(widget, ClientGuiEditors(24) { it.isDigit() || it == '.' || it == ' ' || it.isLetter() }, Toggle.OFF) {
        fun startEditing() { editor.startEditing(ClientGuiFormat.formatEditAmount(widget.node.targetBatchAmount, fluid())) }

        override fun apply(text: String) {
            val node = widget.node
            val parsed = ClientGuiFormat.parseBatchAmount(text, fluid())
            if (parsed < 0 || Math.abs(parsed - node.targetBatchAmount) <= EPS) return
            node.targetBatchAmount = parsed
            widget.parent?.markSummaryDirty()
            ClientTutorial.onTargetBatchConfigured(node, parsed)
        }

        /** ON when the first input is a fluid. */
        fun fluid() = if (widget.node.inputs.isNotEmpty() && widget.node.inputs[0].isFluid) Toggle.ON else Toggle.OFF
        override fun idleText(): String = widget.node.targetBatchAmount.let { if (it <= 0) "" else ClientGuiFormat.formatBatchAmount(it, fluid()) }
    }
}
