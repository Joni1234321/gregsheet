package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.viewer.Viewer
import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
/** Keyboard: Esc for pop-ups, board shortcuts, and EMI recipe lookups. Keys go to dialogs first, then the page tabs and the left dock, then the board. */
object ClientGuiHotkeys {
    fun keyPressed(screen: ClientGuiScreen, keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (screen.dialogManager.handleKeyPressed(keyCode, scanCode, modifiers) || screen.dialogManager.isAnyModalOpen) return true
        val tabs = screen.pageTabBar
        if (tabs.isEditing) return tabs.keyPressed(keyCode, scanCode, modifiers)
        if (screen.dock.keyPressed(keyCode, scanCode, modifiers) || tabs.keyPressed(keyCode, scanCode, modifiers)) return true
        if (Viewer.isAnySearchFocused()) return false
        if (ClientTutorial.active == Toggle.ON && ClientTutorial.stepActionCompleted == Toggle.ON && (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            ClientTutorial.nextStep()
            return true
        }
        return boardKeyPressed(screen, keyCode, scanCode, modifiers)
    }

    fun charTyped(screen: ClientGuiScreen, codePoint: Char, modifiers: Int): Boolean {
        if (screen.dialogManager.handleCharTyped(codePoint, modifiers) || screen.dialogManager.isAnyModalOpen) return true
        val tabs = screen.pageTabBar
        if (tabs.isEditing) return tabs.charTyped(codePoint, modifiers)
        if (screen.dock.charTyped(codePoint, modifiers) || tabs.charTyped(codePoint, modifiers)) return true
        return !Viewer.isAnySearchFocused() && screen.nodeWidgets.any { it.charTyped(codePoint, modifiers) }
    }

    /** The board shortcuts, once no pop-up, tab or dock took the key. */
    fun boardKeyPressed(screen: ClientGuiScreen, keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && closeTopmost(screen)) return true
        val editing = screen.nodeWidgets.firstOrNull { it.isAnyEditorActive }
        if (editing != null) {
            editing.keyPressed(keyCode, scanCode, modifiers)
            return true
        }
        if (CalcBoardMod.Keys.OPEN_BOARD.isActiveAndMatches(InputConstants.getKey(keyCode, scanCode)) && screen.activeFocusedWidget == null) {
            screen.onClose()
            return true
        }
        val isControl = (modifiers and GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown()
        val isAlt = (modifiers and GLFW.GLFW_MOD_ALT) != 0 || Screen.hasAltDown()
        val isShift = (modifiers and GLFW.GLFW_MOD_SHIFT) != 0 || Screen.hasShiftDown()
        val noMods = !isControl && !isAlt && !isShift
        // The checks further down read only the event's own modifier bits, not the live key state.
        val ctrlBit = (modifiers and GLFW.GLFW_MOD_CONTROL) != 0
        val shiftBit = (modifiers and GLFW.GLFW_MOD_SHIFT) != 0
        if (isControl && controlKey(screen, keyCode, if (isShift) Toggle.ON else Toggle.OFF)) return true
        if (isAlt && !isControl && altKey(screen, keyCode, if (isShift) Toggle.ON else Toggle.OFF)) return true
        val mx = screen.toCanvasX(screen.lastMouseX)
        val my = screen.toCanvasY(screen.lastMouseY)
        val search = screen.dialogManager.searchDialog
        when (keyCode) {
            GLFW.GLFW_KEY_C -> if (isShift && !isControl && !isAlt) {
                closePopups(screen)
                if (screen.effectiveSelectedNodeIds.size >= 2) screen.performAutoConnectForSelection() else screen.toolbarWidget.actionHandler.performAutoConnect()
                return true
            }
            GLFW.GLFW_KEY_G -> if (noMods) {
                val snap = !CoreStorage.getInstance().isGridSnapEnabled
                CoreStorage.getInstance().setGridSnapEnabled(if (snap) Toggle.ON else Toggle.OFF)
                CoreStorage.getInstance().saveForCurrentContext()
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toolbar.grid_snap").append(": " + (if (snap) "ON" else "OFF")))
                clickSound()
                return true
            }
            GLFW.GLFW_KEY_TAB -> if (modifiers == 0) {
                screen.dock.togglePages()
                return true
            }
            GLFW.GLFW_KEY_J, GLFW.GLFW_KEY_N -> if (noMods) {
                if (keyCode == GLFW.GLFW_KEY_J) screen.actionHandler.addJunctionAt(mx, my) else screen.actionHandler.createNoteAt(mx, my)
                return true
            }
            GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> if (!screen.selectionModel.isEmpty) {
                screen.deleteSelection()
                return true
            }
            // Recipe lookup under the cursor: R (recipes) / U (uses)
            GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_U -> if (!isControl && !isAlt) {
                if (screen.dock.shows(ClientGuiDock.Tab.OVERVIEW) && screen.summaryOverlay.keyPressed(keyCode, scanCode, modifiers)) return true
                for (i in screen.nodeWidgets.indices.reversed()) { if (recipeLookup(screen.nodeWidgets[i], mx, my, keyCode)) return true }
            }
            GLFW.GLFW_KEY_SPACE -> if (!ctrlBit && search != null && !search.isVisible) {
                search.openAt(mx, my)
                return true
            }
            GLFW.GLFW_KEY_H -> if (!ctrlBit) {
                screen.hotkeyHudWidget.toggle()
                return true
            }
            // All Pages: B opens it on Totals, M or Shift+B on Parts. Once open, the pop-up handles these keys itself.
            GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_M -> if (!ctrlBit) {
                screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.forKey(keyCode, if (shiftBit) Toggle.ON else Toggle.OFF))
                return true
            }
            GLFW.GLFW_KEY_K -> if (noMods) {
                screen.dialogManager.openTasks()
                return true
            }
            // T cycles the time unit, Shift+T the fluid unit
            GLFW.GLFW_KEY_T -> if (!ctrlBit) {
                cycleUnit(if (shiftBit) Toggle.ON else Toggle.OFF)
                clickSound()
                screen.markSummaryDirty()
                return true
            }
            GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_0 -> if (keyCode != GLFW.GLFW_KEY_0 || ctrlBit) {
                screen.actionHandler.fitToView()
                return true
            }
            // F flips the selected machines, or fits the view with Shift or nothing selected
            GLFW.GLFW_KEY_F -> if (!ctrlBit) {
                if (shiftBit || screen.selectionModel.isEmpty) screen.actionHandler.fitToView() else screen.flipSelectedNodes()
                return true
            }
        }
        // WASD and the arrow keys pan the canvas elsewhere; here they are only swallowed when panning applies.
        return (modifiers and (GLFW.GLFW_MOD_CONTROL or GLFW.GLFW_MOD_ALT)) == 0 && screen.activeFocusedWidget == null && search?.isVisible != true && keyCode in intArrayOf(GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT)
    }

    /** Escape closes the topmost thing that is open, in this order. */
    fun closeTopmost(screen: ClientGuiScreen): Boolean {
        val canvas = screen.canvasHandler
        when {
            canvas.ctx.contextMenu.open == Toggle.ON -> canvas.ctx.contextMenu.close()
            screen.toolbarWidget.menuOpen == Toggle.ON -> screen.toolbarWidget.closeDropdown()
            canvas.isDraggingWire -> canvas.cancelWireDrag()
            CoreStorage.getInstance().pageManager.activePage.isModuleSubPage -> screen.returnToParentPage()
            ClientTutorial.active == Toggle.ON -> ClientTutorial.stopTutorial()
            else -> return false
        }
        return true
    }

    fun cycleUnit(fluid: Toggle) {
        if (fluid == Toggle.ON) {
            val next = ClientGuiFormat.activeFluidUnitMode.next()
            ClientGuiFormat.activeFluidUnitMode = next
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.fluid_unit_changed", text(next.translationKey)))
        } else {
            val next = ClientGuiFormat.activeTimeUnit.next()
            ClientGuiFormat.activeTimeUnit = next
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.time_unit_changed", next.suffix, text(next.translationKey)))
            ClientTutorial.onRateUnitToggled()
        }
        CoreStorage.getInstance().saveForCurrentContext()
    }

    fun controlKey(screen: ClientGuiScreen, keyCode: Int, shift: Toggle): Boolean {
        when (keyCode) {
            GLFW.GLFW_KEY_K, GLFW.GLFW_KEY_P -> {
                closePopups(screen)
                screen.dialogManager.openQuickPageSwitcher()
            }
            GLFW.GLFW_KEY_Z -> if (shift == Toggle.ON) screen.actionHandler.redo() else screen.actionHandler.undo()
            GLFW.GLFW_KEY_Y -> screen.actionHandler.redo()
            GLFW.GLFW_KEY_W -> if (!screen.pageTabBar.closeActiveTab()) return false
            GLFW.GLFW_KEY_X -> screen.cutSelection()
            GLFW.GLFW_KEY_C -> screen.copySelection()
            GLFW.GLFW_KEY_V -> screen.pasteSelection(screen.toCanvasX(screen.lastMouseX), screen.toCanvasY(screen.lastMouseY))
            GLFW.GLFW_KEY_D -> screen.duplicateSelection()
            GLFW.GLFW_KEY_A -> screen.selectAll()
            GLFW.GLFW_KEY_G -> if (shift == Toggle.ON) screen.toolbarWidget.actionHandler.performGroupIntoModule() else screen.actionHandler.createBoxFromSelection()
            GLFW.GLFW_KEY_S -> if (shift == Toggle.ON) screen.actionHandler.shareSelection() else return false
            GLFW.GLFW_KEY_F3 -> {
                CoreStorage.getInstance().toggleDebugInfo()
                CoreStorage.getInstance().saveForCurrentContext()
                ClientGuiWidgets.Notice.show(Component.translatable(if (CoreStorage.getInstance().isShowDebugInfo) "gui.gtcalcboard.toast.debug_enabled" else "gui.gtcalcboard.toast.debug_disabled"))
                clickSound()
            }
            else -> return false
        }
        return true
    }

    fun altKey(screen: ClientGuiScreen, keyCode: Int, shift: Toggle): Boolean {
        when (keyCode) {
            GLFW.GLFW_KEY_R -> {
                closePopups(screen)
                if (shift == Toggle.ON) screen.toolbarWidget.actionHandler.performBalance(CoreSolverBalance.Mode.FRACTIONAL) else screen.toolbarWidget.actionHandler.performDefaultBalance()
            }
            GLFW.GLFW_KEY_P -> {
                closePopups(screen)
                screen.openPageSettingsDialog()
            }
            else -> return false
        }
        return true
    }

    fun closePopups(screen: ClientGuiScreen) {
        screen.toolbarWidget.closeDropdown()
        if (screen.canvasHandler.ctx.contextMenu.open == Toggle.ON) { screen.canvasHandler.ctx.contextMenu.close() }
    }

    fun recipeLookup(widget: ClientGuiCard, canvasX: Double, canvasY: Double, keyCode: Int): Boolean {
        if (!widget.isPointInside(canvasX, canvasY)) return false
        val hovered = widget.getHoveredIngredient(canvasX, canvasY) ?: return false
        val adapter = Viewer.getActiveAdapter()
        if (!(if (keyCode == GLFW.GLFW_KEY_R) adapter.displayRecipes(hovered) else adapter.displayUses(hovered))) return false
        ClientTutorial.onRecipeLookup()
        return true
    }
}
