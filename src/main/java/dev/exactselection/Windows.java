package dev.exactselection;

import static dev.exactselection.Theme.ACCENT;

import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * What all windows share: opening and closing them, their frame and title, and the shared buttons. Each window
 * describes itself in a {@link Window}; {@link #window()} is the one place that lists them.
 */
final class Windows extends UiPart {
    /** A docked window's place: at the left edge, right of the tool's switch. */
    static final int DOCKED_X = 26, DOCKED_WIDTH = 234;

    Windows(ExactSelectionController ui) {
        super(ui);
    }

    void openDialog(Dialog next) {
        if (!ui.polygonTool.draft.isEmpty() || ui.holding() || ui.waypointsWindow.pending != null) return;
        ui.polygonTool.forgetDraftHistory();
        ui.dialog = next;
        if (next == Dialog.AREAS) ui.areasWindow.resetForOpening();
        else if (next == Dialog.EXACT) ui.exactNumbers.reset();
        else if (next == Dialog.SETTINGS) ui.settingsWindow.reset();
        ui.focus(null);
    }

    /** The open window, or null when none is open. */
    Window window() {
        return switch (ui.dialog) {
            case EXACT -> ui.exactNumbers.window;
            case AREAS -> ui.areasWindow.window;
            case AREA_NAME -> ui.newAreaWindow.window;
            case PICKER -> ui.colorWindows.pickerWindow;
            case COLOR -> ui.colorWindows.colorWindow;
            case IMPORT -> ui.transferWindow.importWindow;
            case GROUP -> ui.groupsWindow.window;
            case WAYPOINTS -> ui.waypointsWindow.window;
            case EXPORT -> ui.mapExport.window;
            case SETTINGS -> ui.settingsWindow.window;
            case SEARCH -> ui.searchWindow.window;
            case NONE -> null;
        };
    }

    void cancelDialog() {
        if (ui.dialog == Dialog.WAYPOINTS) ui.waypointsWindow.dropPending();
        ui.areaEdits.flushDraft();
        Window open = window();
        ui.dialog = open == null ? Dialog.NONE : open.returnTo();
        ui.focus(null);
    }

    /** Whether a window in the middle of the screen makes the map wait. */
    boolean modal() {
        Window open = window();
        return open != null && open.mode() == Window.Mode.MODAL;
    }

    /** Whether the open window takes the hotbar's place on the screen. */
    boolean hidesHotbar() {
        Window open = window();
        return open != null && open.mode() == Window.Mode.MODAL && !open.keepsHotbar();
    }

    /** Where the open window sits, never larger than the screen allows: docked at the left, or else centred. */
    Rect dialogRect() {
        Window open = window();
        if (open != null && open.mode() == Window.Mode.DOCKED) {
            // The hotbar stands to the right of a docked window or is hidden, so the window may reach the bottom.
            int bottom = ui.screen.height - 4;
            int height = Math.min(open.height(), bottom - open.minTop());
            int y = Math.max(open.minTop(), Math.min(open.top(), bottom - height));
            return new Rect(DOCKED_X, y, Math.min(open.width(), ui.screen.width - DOCKED_X - 4), height);
        }
        int width = Math.min(open == null ? 560 : open.width(), ui.screen.width - 20);
        int height = open == null ? 0 : Math.min(open.height(), ui.screen.height - 16);
        if (open != null && open.keepsHotbar())
            return new Rect(
                    (ui.screen.width - width) / 2,
                    Math.max(4, Math.min(open.top(), ui.screen.height - height - 4)),
                    width,
                    height);
        return new Rect((ui.screen.width - width) / 2, (ui.screen.height - height) / 2, width, height);
    }

    /** Whether the open window takes the pointer there. */
    boolean covers(double x, double y) {
        Window open = window();
        return open != null && open.covers(dialogRect(), x, y);
    }

    void layoutDialog() {
        if (ui.dialog == Dialog.NONE) return;
        Rect r = dialogRect();
        // The bottom row of buttons, shared by every window.
        window().layout(r, r.y() + r.height() - 28);
    }

    /** The fields and buttons every window shares. */
    void createWindowWidgets() {
        for (DialogField kind : DialogField.values()) {
            EditBox field = new SkinField(ui.mc.font, Component.empty());
            field.setMaxLength(kind.maxLength);
            if (kind == DialogField.HEX) field.setHint(Component.literal("#RRGGBB"));
            ui.dialogFields[kind.ordinal()] = field;
            ui.widgets.add(field);
        }
        ui.modalApply = ui.button("apply_short", this::applyDialog);
        ui.modalCancel = ui.button("cancel", this::cancelDialog);
        ui.managementClose = ui.button("done", this::cancelDialog);
        ui.managementUndo = ui.arrowButton("↶", ui::undo);
        ui.managementRedo = ui.arrowButton("↷", ui::redo);
    }

    /** Makes the open window's widgets visible. */
    void showWindowWidgets() {
        Window open = window();
        if (open != null) open.show();
    }

    /** The shared buttons' labels and states for the open window. */
    void updateWindowWidgets() {
        ui.tip(ui.managementUndo, ui.hotbar.historyTooltip("undo_tooltip", ui.history.undoLabel()));
        ui.tip(ui.managementRedo, ui.hotbar.historyTooltip("redo_tooltip", ui.history.redoLabel()));
        ui.managementUndo.active = ui.history.canUndo();
        ui.managementRedo.active = ui.history.canRedo();
        ui.managementClose.setMessage(ui.tr("back"));
        ui.modalCancel.setMessage(ui.tr("cancel"));
        ui.modalApply.setMessage(ui.tr(ui.dialog == Dialog.AREA_NAME ? "button_save" : "apply_short"));
        boolean naming = ui.dialog == Dialog.AREA_NAME;
        ui.modalApply.kind = naming ? Skin.Kind.PRIMARY : Skin.Kind.NORMAL;
        ui.modalApply.item = naming ? Item.EMERALD : null;
        ui.modalApply.active = switch (ui.dialog) {
            case AREA_NAME -> !ui.field(DialogField.NEW_AREA).getValue().trim().isEmpty() && !ui.loadFailed;
            default -> true;
        };
    }

    void applyDialog() {
        if (ui.dialog == Dialog.AREA_NAME) {
            ui.newAreaWindow.saveArea();
            return;
        }
        if (ui.dialog == Dialog.PICKER) {
            ui.colorWindows.applyPicker();
            return;
        }
    }

    void renderDialog(GuiGraphicsExtractor g) {
        Rect r = dialogRect();
        int x = r.x(), y = r.y(), w = r.width(), h = r.height();
        g.nextStratum();
        Window open = window();
        if (open.mode() == Window.Mode.ON_MAP) {
            open.render(g, r);
            return;
        }
        if (open.mode() == Window.Mode.DOCKED) {
            Skin.window(g, x, y, w, h);
            Font font = ui.mc.font;
            Component heading = open.heading() == null ? ui.tr(open.title()) : open.heading();
            g.text(font, heading, x + 8, y + open.titleY(), Skin.TITLE, true);
            open.render(g, r);
            return;
        }
        // Its own map layer has already darkened what is behind such a window.
        if (open.keepsHotbar()) {
            Skin.window(g, x, y, w, h);
            open.render(g, r);
            return;
        }
        g.fill(0, 0, ui.screen.width, ui.screen.height, 0xC0080D12);
        g.fill(x, y, x + w, y + h, 0xFF141E29);
        g.outline(x, y, w, h, Theme.BORDER);
        if (open.titleOnLeft()) g.text(ui.mc.font, ui.tr(open.title()), x + 12, y + 12, ACCENT);
        else g.centeredText(ui.mc.font, ui.tr(open.title()), x + w / 2, y + 10, ACCENT);
        open.render(g, r);
    }
}
