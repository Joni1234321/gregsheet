package com.gtceu.calcboard;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/**
 * Handles keyboard input routing, dialog escapes, global shortcuts (Undo/Redo, Cut/Copy/Paste/Duplicate/Group),
 * and EMI recipe lookups for ClientGuiScreen.
 */
public final class ClientGuiHotkeys {

    private ClientGuiHotkeys() {}

    public static boolean handleKeyPressed(ClientGuiScreen screen, int keyCode, int scanCode, int modifiers, double lastMouseX, double lastMouseY) {
        if (Viewer.isAnySearchFocused()) return false;
        ClientGuiInput canvas = screen.getCanvasHandler();
        ClientGuiPages.Browser drawer = screen.getPageBrowserDrawer();

        // Escape closes the topmost thing that is open, in this order.
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (canvas.getContextMenuManager().isOpen()) {
                canvas.getContextMenuManager().close();
                return true;
            }
            if (screen.getToolbarWidget().isOverflowMenuOpen()) {
                screen.getToolbarWidget().closeDropdown();
                return true;
            }
            if (canvas.isDraggingWire()) {
                canvas.cancelWireDrag();
                return true;
            }
            if (drawer.isOpen()) {
                drawer.setOpen(false);
                return true;
            }
            if (screen.getWelcomeDialog().isVisible()) {
                screen.getWelcomeDialog().hide();
                return true;
            }
            if (screen.getDialogManager().handleKeyPressed(keyCode, scanCode, modifiers)) return true;
            CoreStoragePages.Page page = CoreStorage.getInstance().getActivePage();
            if (page != null && page.isModuleSubPage()) {
                screen.returnToParentPage();
                return true;
            }
            if (ClientTutorial.getInstance().isActive()) {
                ClientTutorial.getInstance().stopTutorial();
                return true;
            }
        }

        if (screen.getDialogManager().handleKeyPressed(keyCode, scanCode, modifiers)) return true;
        if (screen.getFavoritesDockWidget().keyPressed(keyCode, scanCode, modifiers)) return true;

        for (ClientGuiCard w : screen.getNodeWidgets()) {
            if (w.isAnyEditorActive()) {
                w.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
        }

        if (CalcBoard.Keys.OPEN_BOARD.isActiveAndMatches(InputConstants.getKey(keyCode, scanCode)) && screen.getActiveFocusedWidget() == null) {
            screen.onClose();
            return true;
        }

        boolean isControl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0 || Screen.hasControlDown();
        boolean isAlt = (modifiers & GLFW.GLFW_MOD_ALT) != 0 || Screen.hasAltDown();
        boolean isShift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 || Screen.hasShiftDown();
        boolean noMods = !isControl && !isAlt && !isShift;
        // The checks further down read only the event's own modifier bits, not the live key state.
        boolean ctrlBit = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shiftBit = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;

        if (isControl && handleControlHotkeys(screen, keyCode, isShift, lastMouseX, lastMouseY)) return true;
        if (isAlt && !isControl && handleAltHotkeys(screen, keyCode, isShift)) return true;

        if (keyCode == GLFW.GLFW_KEY_C && isShift && !isControl && !isAlt) {
            closePopups(screen);
            if (screen.getEffectiveSelectedNodeIds().size() >= 2) {
                screen.performAutoConnectForSelection();
            } else {
                screen.getToolbarWidget().performAutoConnect();
            }
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_G && noMods) {
            boolean snap = !CoreStorage.getInstance().isGridSnapEnabled();
            CoreStorage.getInstance().setGridSnapEnabled(snap);
            CoreStorage.getInstance().saveForCurrentContext();
            ClientGuiWidgets.Notice.show(Component.literal(snap ? "§a▦ " : "§7▦ ")
                    .append(Component.translatable("gui.gtcalcboard.toolbar.grid_snap"))
                    .append(": " + (snap ? "ON" : "OFF")));
            playClick();
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_TAB && modifiers == 0) {
            drawer.toggle();
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_J && noMods) {
            screen.addRerouteNodeAt(screen.toCanvasX(lastMouseX), screen.toCanvasY(lastMouseY));
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_N && noMods) {
            screen.createNoteAt(screen.toCanvasX(lastMouseX), screen.toCanvasY(lastMouseY));
            return true;
        }

        if ((keyCode == GLFW.GLFW_KEY_DELETE || keyCode == GLFW.GLFW_KEY_BACKSPACE) && !screen.getSelectionModel().isEmpty()) {
            screen.deleteSelection();
            return true;
        }

        // Recipe lookup under the cursor: R (recipes) / U (uses)
        if (!isControl && !isAlt && (keyCode == GLFW.GLFW_KEY_R || keyCode == GLFW.GLFW_KEY_U)) {
            if (screen.getSummaryOverlay().keyPressed(keyCode, scanCode, modifiers)) return true;
            double canvasMouseX = screen.toCanvasX(lastMouseX);
            double canvasMouseY = screen.toCanvasY(lastMouseY);
            List<ClientGuiCard> nodeWidgets = screen.getNodeWidgets();
            for (int i = nodeWidgets.size() - 1; i >= 0; i--) {
                if (handleHoveredRecipeLookup(nodeWidgets.get(i), canvasMouseX, canvasMouseY, keyCode)) return true;
            }
        }

        if (keyCode == GLFW.GLFW_KEY_SPACE && !ctrlBit && screen.getSearchDialog() != null && !screen.getSearchDialog().isVisible()) {
            screen.getSearchDialog().openAt(screen.toCanvasX(lastMouseX), screen.toCanvasY(lastMouseY));
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_H && !ctrlBit) {
            screen.getHotkeyHudWidget().toggle();
            return true;
        }

        // Parts list: Shift+B or M
        if ((keyCode == GLFW.GLFW_KEY_B && shiftBit) || (keyCode == GLFW.GLFW_KEY_M && !ctrlBit)) {
            if (!CoreUtil.ModCompat.isBoMSupported()) return false;
            ClientDialogParts parts = screen.getMultiblockBOMDialog();
            if (parts != null) {
                if (parts.isVisible()) parts.close();
                else parts.open();
                return true;
            }
        }

        // All-Page Totals: B
        if (keyCode == GLFW.GLFW_KEY_B && !ctrlBit && !shiftBit) {
            ClientDialogTotals totals = screen.getGlobalBalanceDialog();
            if (totals != null) {
                if (totals.isVisible()) totals.close();
                else totals.open();
                return true;
            }
        }

        // T cycles the time unit, Shift+T the fluid unit
        if (keyCode == GLFW.GLFW_KEY_T && !ctrlBit) {
            if (shiftBit) {
                CoreModelTypes.FluidUnit next = ClientGuiFormat.getActiveFluidUnitMode().next();
                ClientGuiFormat.setActiveFluidUnitMode(next);
                CoreStorage.getInstance().setFluidUnitMode(next);
                CoreStorage.getInstance().saveForCurrentContext();
                ClientGuiWidgets.Notice.show(Component.literal("§b~ ").append(Component.translatable(
                        "gui.gtcalcboard.toast.fluid_unit_changed", Component.translatable(next.getTranslationKey()).getString())));
            } else {
                CoreModelTypes.RateUnit next = ClientGuiFormat.getActiveTimeUnit().next();
                ClientGuiFormat.setActiveTimeUnit(next);
                CoreStorage.getInstance().setTimeUnit(next);
                CoreStorage.getInstance().saveForCurrentContext();
                ClientGuiWidgets.Notice.show(Component.literal("§e⏱ ").append(Component.translatable(
                        "gui.gtcalcboard.toast.time_unit_changed", next.getSuffix(), Component.translatable(next.getTranslationKey()).getString())));
                ClientTutorial.getInstance().onRateUnitToggled();
            }
            playClick();
            screen.markSummaryDirty();
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_HOME || (keyCode == GLFW.GLFW_KEY_0 && ctrlBit)) {
            screen.fitToView();
            return true;
        }

        // F flips the selected machines, or fits the view with Shift or nothing selected
        if (keyCode == GLFW.GLFW_KEY_F && !ctrlBit) {
            if (shiftBit || screen.getSelectionModel().isEmpty()) {
                screen.fitToView();
            } else {
                screen.flipSelectedNodes();
            }
            return true;
        }

        return isPanKey(screen, keyCode, modifiers);
    }

    /** WASD and the arrow keys pan the canvas elsewhere; here they are only swallowed when panning applies. */
    private static boolean isPanKey(ClientGuiScreen screen, int keyCode, int modifiers) {
        if ((modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT)) != 0) return false;
        if (screen.isAnyModalOpen() || screen.getPageBrowserDrawer().isOpen() || screen.getPageTabBar().isEditing()) return false;
        if (screen.getSearchDialog() != null && screen.getSearchDialog().isVisible()) return false;
        if (Viewer.isAnySearchFocused()) return false;
        for (ClientGuiCard w : screen.getNodeWidgets()) {
            if (w.isAnyEditorActive()) return false;
        }
        return switch (keyCode) {
            case GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN,
                 GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT -> true;
            default -> false;
        };
    }

    private static boolean handleControlHotkeys(ClientGuiScreen screen, int keyCode, boolean shift, double lastMouseX, double lastMouseY) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_K, GLFW.GLFW_KEY_P -> {
                closePopups(screen);
                screen.openQuickPageSwitcher();
            }
            case GLFW.GLFW_KEY_Z -> {
                if (shift) screen.redo();
                else screen.undo();
            }
            case GLFW.GLFW_KEY_Y -> screen.redo();
            case GLFW.GLFW_KEY_W -> {
                if (!screen.getPageTabBar().closeActiveTab()) return false;
            }
            case GLFW.GLFW_KEY_X -> screen.cutSelection();
            case GLFW.GLFW_KEY_C -> screen.copySelection();
            case GLFW.GLFW_KEY_V -> screen.pasteSelection(screen.toCanvasX(lastMouseX), screen.toCanvasY(lastMouseY));
            case GLFW.GLFW_KEY_D -> screen.duplicateSelection();
            case GLFW.GLFW_KEY_A -> screen.selectAll();
            case GLFW.GLFW_KEY_G -> {
                if (shift) screen.performGroupIntoModule();
                else screen.createFrameFromSelection();
            }
            case GLFW.GLFW_KEY_S -> {
                if (!shift) return false;
                screen.createSharedMachineFrameFromSelection();
            }
            case GLFW.GLFW_KEY_F3 -> {
                CoreStorage.getInstance().toggleDebugInfo();
                CoreStorage.getInstance().saveForCurrentContext();
                boolean enabled = CoreStorage.getInstance().isShowDebugInfo();
                ClientGuiWidgets.Notice.show(Component.literal(enabled ? "§a⚙ " : "§7⚙ ").append(Component.translatable(
                        enabled ? "gui.gtcalcboard.toast.debug_enabled" : "gui.gtcalcboard.toast.debug_disabled")));
                playClick();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static boolean handleAltHotkeys(ClientGuiScreen screen, int keyCode, boolean isShift) {
        if (keyCode == GLFW.GLFW_KEY_R) {
            closePopups(screen);
            if (isShift) {
                screen.getToolbarWidget().performAutoRatio(false, true);
            } else {
                screen.getToolbarWidget().performDefaultAutoRatio();
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_P) {
            closePopups(screen);
            screen.openPageSettingsDialog();
            return true;
        }
        return false;
    }

    private static void closePopups(ClientGuiScreen screen) {
        screen.getToolbarWidget().closeDropdown();
        if (screen.getCanvasHandler().getContextMenuManager().isOpen()) {
            screen.getCanvasHandler().getContextMenuManager().close();
        }
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    private static boolean handleHoveredRecipeLookup(ClientGuiCard widget, double canvasX, double canvasY, int keyCode) {
        if (!widget.isPointInside(canvasX, canvasY)) return false;
        CoreModelRecipe.Stack hovered = widget.getHoveredIngredient(canvasX, canvasY);
        if (hovered == null) return false;
        var adapter = Viewer.getActiveAdapter();
        if (adapter == null) return false;
        if (keyCode == GLFW.GLFW_KEY_R ? adapter.displayRecipes(hovered) : adapter.displayUses(hovered)) {
            ClientTutorial.getInstance().onRecipeLookup();
            return true;
        }
        return false;
    }

    /** Key and character routing: dialogs first, then the page tabs and drawer, then the board shortcuts. */
    public static class Keybinds {

        public static boolean handleKeyPressed(ClientGuiScreen screen, int keyCode, int scanCode, int modifiers, int lastMouseX, int lastMouseY) {
            if (screen.getDialogManager().handleKeyPressed(keyCode, scanCode, modifiers) || screen.isAnyModalOpen()) return true;
            ClientGuiPages.Tabs tabs = screen.getPageTabBar();
            if (tabs.isEditing()) return tabs.keyPressed(keyCode, scanCode, modifiers);
            if (screen.getPageBrowserDrawer().isOpen() && screen.getPageBrowserDrawer().keyPressed(keyCode, scanCode, modifiers)) return true;
            if (tabs.keyPressed(keyCode, scanCode, modifiers)) return true;
            if (Viewer.isAnySearchFocused()) return false;
            ClientTutorial tutorial = ClientTutorial.getInstance();
            if (tutorial.isActive() && tutorial.isStepActionCompleted()
                    && (keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
                tutorial.nextStep();
                return true;
            }
            return ClientGuiHotkeys.handleKeyPressed(screen, keyCode, scanCode, modifiers, lastMouseX, lastMouseY);
        }

        public static boolean handleCharTyped(ClientGuiScreen screen, char codePoint, int modifiers) {
            if (screen.getDialogManager().handleCharTyped(codePoint, modifiers) || screen.isAnyModalOpen()) return true;
            ClientGuiPages.Tabs tabs = screen.getPageTabBar();
            if (tabs.isEditing()) return tabs.charTyped(codePoint, modifiers);
            if (screen.getPageBrowserDrawer().isOpen() && screen.getPageBrowserDrawer().charTyped(codePoint, modifiers)) return true;
            if (tabs.charTyped(codePoint, modifiers)) return true;
            if (Viewer.isAnySearchFocused()) return false;
            for (ClientGuiCard w : screen.getNodeWidgets()) {
                if (w.charTyped(codePoint, modifiers)) return true;
            }
            return false;
        }
    }
}
