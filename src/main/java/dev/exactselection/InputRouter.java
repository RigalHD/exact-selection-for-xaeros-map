package dev.exactselection;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import xaero.map.controls.ControlsRegister;

/** Mouse and keyboard from Xaero's screen: each event goes to the window, panel or map tool it belongs to. */
final class InputRouter extends UiPart {
    private static final int[] SLOT_KEYS = {
        InputConstants.KEY_1,
        InputConstants.KEY_2,
        InputConstants.KEY_3,
        InputConstants.KEY_4,
        InputConstants.KEY_5,
        InputConstants.KEY_6,
        InputConstants.KEY_7,
        InputConstants.KEY_8,
        InputConstants.KEY_9,
        InputConstants.KEY_0
    };

    /** Set while the key that pressed a button is held: its character is not for a text field. */
    private boolean swallowChar;

    InputRouter(ExactSelectionController ui) {
        super(ui);
    }

    /** A press on the open window: on one of its widgets, else on the window itself. */
    private void clickWindow(MouseButtonEvent event, boolean twice) {
        for (AbstractWidget widget : ui.widgets) {
            if (widget.visible && widget.mouseClicked(event, twice)) {
                // The click may have closed the widget's own window.
                ui.updateVisibility();
                if (widget.visible) ui.focus(widget);
                return;
            }
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (ui.windows.pressTitle(event.x(), event.y(), twice)) return;
            ui.windowPressed = true;
            ui.windows.window().click(event, ui.windows.dialogRect());
        } else if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT)
            ui.windows.window().rightClick(event, ui.windows.dialogRect());
    }

    /** A press while the color popup is open: in it, on its field, or beside it, which takes the color. */
    private boolean clickColorPopup(MouseButtonEvent event, boolean twice) {
        if (!ui.colorPick.isOpen()) return false;
        EditBox code = ui.field(DialogField.HEX);
        if (code.visible && code.mouseClicked(event, twice)) {
            ui.focus(code);
            return true;
        }
        ui.focus(null);
        ui.windowPressed = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        ui.colorPick.click(event.x(), event.y(), event.button());
        return true;
    }

    boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        ui.shiftDown = (event.modifiers() & InputConstants.MOD_SHIFT) != 0;
        ui.altDown = (event.modifiers() & InputConstants.MOD_ALT) != 0;
        ui.checkedFrame();
        boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        // Messages lie over everything, windows included.
        if (ui.toasts.click(event.x(), event.y(), left)) return true;
        // The tutorial's card works with the tool off too.
        if (ui.tutorial.click(event.x(), event.y(), left)) return true;
        if (ui.dropdown.click(event.x(), event.y(), left)) return true;
        if (clickColorPopup(event, twice)) return true;
        if (ui.windows.modal()) {
            clickWindow(event, twice);
            return true;
        }
        if (ui.hotbar.toggle.mouseClicked(event, twice)) return true;
        if (!ui.enabled()) return false;
        if (ui.actionMenu.open) {
            ui.actionMenu.click(event);
            return true;
        }
        if (ui.overInterface(event.x(), event.y())) {
            ui.focus(null);
            // A slot keeps no focus: Enter must go on meaning what the strip says.
            if (!ui.selectionTip.press(event.x(), event.y(), left, twice)) {
                for (AbstractWidget widget : ui.widgets) {
                    if (widget != ui.hotbar.toggle && widget.visible && widget.mouseClicked(event, twice)) break;
                }
            }
            return true;
        }
        if (ui.dialog != Dialog.NONE) {
            // Beside a docked window the right button still moves the map; the left one starts nothing on it.
            if (!ui.mapFree(event.x(), event.y())) clickWindow(event, twice);
            else if (!left) ui.mapPointer.pressMap(event, twice);
            else if (ui.dialog == Dialog.AREAS) ui.areasWindow.pickOnMap(event.x(), event.y(), event.modifiers());
            else if (ui.dialog == Dialog.BRUSH) ui.brushTool.click(event.x(), event.y());
            else if (ui.dialog == Dialog.EXPORT) ui.mapExport.grab(event.x(), event.y());
            // The frame whose numbers are open can still be dragged.
            else if (ui.dialog == Dialog.EXACT && ui.hitHandle(ui.checkedFrame(), event.x(), event.y()) != null)
                ui.mapPointer.pressMap(event, twice);
            return true;
        }
        ui.focus(null);
        if (ui.overNativeWidget(event.x(), event.y())) return false;
        return ui.mapPointer.pressMap(event, twice);
    }

    boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.selectionTip.pressed) {
            ui.selectionTip.release(event.x(), event.y());
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.windowPressed) {
            ui.windowPressed = false;
            ui.colorPick.release();
            if (!ui.windows.releaseTitle(event.x(), event.y()) && ui.dialog != Dialog.NONE)
                ui.windows.window().release(event.x(), event.y());
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && ui.dragging) {
            ui.dragging = false;
            // A right click that did not pan the map opens the menu of the selection or saved area under it.
            if (Math.hypot(event.x() - ui.mapPointer.rightPressX, event.y() - ui.mapPointer.rightPressY) <= 4
                    && ui.enabled()
                    && ui.actionMenu.openAt(ui.checkedFrame(), event.x(), event.y())) return true;
        }

        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.waypointsWindow.scrollbarDragging) {
            ui.waypointsWindow.dragWaypointScrollbar(event.y());
            ui.waypointsWindow.endScrollbarDrag();
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.rulerTool.pressed) {
            ui.rulerTool.releaseRuler(event);
            return true;
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.mapExport.release(event.x(), event.y()))
            return true;
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && ui.gesture instanceof MapGesture.Held held) {
            ui.mapPointer.releaseHeld(event, held);
            return true;
        }
        // Native release clears held toolbar buttons, even when released outside them.
        // Its map press flags stay false, so it cannot create a native map click.
        return false;
    }

    boolean mouseScrolled(double x, double y, double vertical) {
        // The map under the offer of the tutorial stays where it is.
        if (ui.tutorial.offerShown()) return true;
        // Zooming moves the selection away from the menu, which stays where it opened.
        ui.actionMenu.close();
        int step = vertical > 0 ? 1 : vertical < 0 ? -1 : 0;
        if (ui.dropdown.isOpen()) {
            ui.dropdown.scroll(step);
            return true;
        }
        if (ui.dialog != Dialog.NONE) {
            // Beside a docked window the wheel zooms the map, which Xaero does with what is not taken here.
            if (ui.mapFree(x, y)) return false;
            if (!ui.overInterface(x, y)) ui.windows.window().scroll(step, ui.windows.dialogRect(), x, y);
            return true;
        }
        // The wheel over the interface must not zoom the map under it.
        return ui.overInterface(x, y);
    }

    /** A list's position after one wheel step, kept within its rows beyond the ones that fit. */
    static int scrolled(int scroll, int step, int rows, int fitting) {
        return Math.max(0, Math.min(rows - fitting, scroll - step));
    }

    void keyReleased(KeyEvent event) {
        swallowChar = false;
        ui.shiftDown = event.key() != InputConstants.KEY_LSHIFT
                && event.key() != InputConstants.KEY_RSHIFT
                && (event.modifiers() & InputConstants.MOD_SHIFT) != 0;
        ui.altDown = event.key() != InputConstants.KEY_LALT
                && event.key() != InputConstants.KEY_RALT
                && (event.modifiers() & InputConstants.MOD_ALT) != 0;
    }

    boolean keyPressed(KeyEvent event) {
        ui.shiftDown = event.key() == InputConstants.KEY_LSHIFT
                || event.key() == InputConstants.KEY_RSHIFT
                || (event.modifiers() & InputConstants.MOD_SHIFT) != 0;
        ui.altDown = event.key() == InputConstants.KEY_LALT
                || event.key() == InputConstants.KEY_RALT
                || (event.modifiers() & InputConstants.MOD_ALT) != 0;
        // The offer of the tutorial is answered by Esc with the tool off too.
        if (event.key() == InputConstants.KEY_ESCAPE && ui.tutorial.offerShown()) {
            ui.tutorial.decline();
            return true;
        }
        if (!ui.enabled()) return false;
        if (ui.dropdown.key(event.key()) || ui.colorPick.key(event.key())) return true;
        if (ui.actionMenu.open && ui.actionMenu.key(event)) return true;
        if (ui.dialog != Dialog.NONE && ui.windows.window().key(event)) return true;
        if (event.key() == InputConstants.KEY_ESCAPE) {
            escape();
            return true;
        }
        boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
        boolean editing = ui.screen.getFocused() instanceof EditBox field && ui.widgets.contains(field);
        if (ui.rulerTool.mode && ui.dialog == Dialog.NONE && !editing && event.key() == InputConstants.KEY_BACKSPACE) {
            ui.rulerTool.removeLastPoint();
            return true;
        }
        if (ui.polygonTool.mode
                && ui.dialog == Dialog.NONE
                && !editing
                && event.key() == InputConstants.KEY_BACKSPACE) {
            ui.polygonTool.removeLastPolygonPoint();
            return true;
        }
        boolean onButton = ui.screen.getFocused() instanceof AbstractWidget focused && ui.widgets.contains(focused);
        if (ui.dialog == Dialog.NONE && !onButton && enter) {
            boolean closing = ui.polygonTool.mode
                    && (!ui.polygonTool.draft.isEmpty() || ui.state.phase() != SelectionState.Phase.SELECTED);
            if (closing) {
                if (!ui.holding()) ui.polygonTool.finishPolygon();
            } else if (ui.hotbar.canSave()) ui.hotbar.quickSave();
            return true;
        }
        if (!ui.windows.modal() && !editing && pressSlot(event)) return true;
        // Other windows work on what they opened with; an undo would change it behind them.
        boolean undoable = ui.dialog == Dialog.NONE
                || ui.dialog == Dialog.AREAS
                || ui.dialog == Dialog.GROUP
                || ui.dialog == Dialog.SETTINGS
                || ui.dialog == Dialog.WAYPOINTS
                || ui.dialog == Dialog.EXACT
                || ui.dialog == Dialog.BRUSH;
        if (!editing
                && undoable
                && (event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0) {
            if (event.key() == InputConstants.KEY_Z) {
                if ((event.modifiers() & InputConstants.MOD_SHIFT) != 0) ui.redo();
                else ui.undo();
                return true;
            }
            if (event.key() == InputConstants.KEY_Y) {
                ui.redo();
                return true;
            }
        }
        // Esc clears the selection step by step; the map key just closes the map, which keeps it.
        if (!editing && ui.dialog == Dialog.NONE && ControlsRegister.keyOpenMap.matches(event)) {
            ui.bridge.exactselection$closeMap();
            return true;
        }
        if (!editing && ui.dialog == Dialog.NONE) {
            // Each key presses its button, so it follows the same rules for when that is available.
            Button bound = ToolKeys.POLYGON.matches(event)
                    ? ui.hotbar.polygonModeButton
                    : ToolKeys.RULER.matches(event)
                            ? ui.hotbar.rulerButton
                            : ToolKeys.SEARCH.matches(event)
                                    ? ui.hotbar.searchButton
                                    : ToolKeys.UNITS.matches(event) ? ui.hotbar.chunkMode : null;
            if (bound != null) {
                if (bound.active) press(bound, event);
                return true;
            }
        }
        if (event.key() == InputConstants.KEY_TAB) {
            moveFocus((event.modifiers() & InputConstants.MOD_SHIFT) != 0 ? -1 : 1);
            return true;
        }
        if (ui.screen.getFocused() instanceof EditBox field && ui.widgets.contains(field)) {
            if (enter) enterInField(field);
            else field.keyPressed(event);
        } else if (ui.screen.getFocused() instanceof AbstractWidget widget && ui.widgets.contains(widget)) {
            widget.keyPressed(event);
        }
        return true;
    }

    /** The place of the digit key in the row, from 0; -1 for another key or with a shortcut's modifier. */
    private static int slotKey(KeyEvent event) {
        int modifiers = InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER | InputConstants.MOD_ALT;
        if ((event.modifiers() & modifiers) != 0) return -1;
        for (int i = 0; i < SLOT_KEYS.length; i++) if (event.key() == SLOT_KEYS[i]) return i;
        return -1;
    }

    /** The number keys press the hotbar's slots. */
    private boolean pressSlot(KeyEvent event) {
        int i = slotKey(event);
        if (i < 0) return false;
        ui.actionMenu.close();
        Button slot = ui.hotbar.slots.get(i);
        if (slot.active) press(slot, event);
        return true;
    }

    /** A key that opens a window must not type its own character into the field the window focuses. */
    private void press(Button button, KeyEvent event) {
        button.onPress(event);
        swallowChar = true;
    }

    /**
     * Esc takes one step back: what is held or open first, then the tool in use, then the selection, then the tool
     * itself.
     */
    private void escape() {
        if (ui.gesture instanceof MapGesture.VertexDrag) {
            ui.cancelGesture();
            ui.say("draft_cancelled");
        } else if (ui.gesture instanceof MapGesture.Drag) ui.cancelGesture();
        else if (ui.dialog != Dialog.NONE) ui.windows.cancelDialog();
        else if (ui.rulerTool.mode && ui.rulerTool.pointA != null) ui.rulerTool.clearRuler();
        else if (ui.rulerTool.mode) {
            ui.rulerTool.setRulerMode(false);
            ui.message = "";
        } else if (ui.polygonTool.mode) {
            ui.polygonTool.discardDraft();
            ui.polygonTool.turnOff();
            ui.say("polygon_cancelled");
            ui.updateSelection();
        } else if (ui.gesture instanceof MapGesture.Corners && ui.state.phase() == SelectionState.Phase.PREVIEW)
            ui.cancelGesture();
        else if (ui.state.bounds() != null) ui.reset();
        else ui.disable();
    }

    private void moveFocus(int step) {
        // Tab goes through what a window asks for, not to its cross.
        List<AbstractWidget> available = ui.widgets.stream()
                .filter(w -> w.visible && w.active && w != ui.windows.close)
                .toList();
        int index = available.indexOf(ui.screen.getFocused());
        if (!available.isEmpty())
            ui.focus(available.get(
                    index < 0 ? step > 0 ? 0 : available.size() - 1 : Math.floorMod(index + step, available.size())));
    }

    /** Enter in a text field does what its window is for. */
    private void enterInField(EditBox field) {
        if (ui.dialog == Dialog.AREA_NAME && ui.modalApply.active) ui.newAreaWindow.saveArea();
        else if (ui.dialog == Dialog.AREAS && field == ui.field(DialogField.AREA_NAME))
            ui.areaEdits.commitDraft(
                    ui.autosave.covers(ModSettings.Field.NAME) ? f -> f == ModSettings.Field.NAME : f -> true);
        else if (ui.dialog == Dialog.GROUP) {
            ui.groupsWindow.commitName();
            ui.focus(null);
        } else if (ui.dialog == Dialog.WAYPOINTS
                && field == ui.field(DialogField.RENAME)
                && ui.waypointsWindow.renaming) ui.waypointsWindow.renamePoints();
    }

    boolean charTyped(CharacterEvent event) {
        if (!ui.enabled()) return false;
        if (swallowChar) {
            swallowChar = false;
            return true;
        }
        if (ui.screen.getFocused() instanceof EditBox field && ui.widgets.contains(field)) field.charTyped(event);
        return true;
    }
}
