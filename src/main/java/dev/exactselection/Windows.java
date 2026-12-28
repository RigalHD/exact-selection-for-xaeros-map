package dev.exactselection;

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

    /** The height of a docked window's title row, which drags it. */
    private static final int TITLE_ROW = 24;

    /** The cross at the right of a docked window's title. */
    SkinButton close;

    /** The window held by its title: where it stood and where the pointer took it; null while none is held. */
    private Rect held;

    private Dialog heldDialog;
    private double heldX, heldY;
    private boolean moved;

    Windows(ExactSelectionController ui) {
        super(ui);
    }

    void openDialog(Dialog next) {
        if (!ui.polygonTool.draft.isEmpty() || ui.holding() || ui.waypointsWindow.pending != null) return;
        ui.polygonTool.forgetDraftHistory();
        dropTitle();
        ui.dialog = next;
        if (next == Dialog.AREAS) ui.areasWindow.resetForOpening();
        else if (next == Dialog.EXACT) ui.exactNumbers.reset();
        else if (next == Dialog.SETTINGS) ui.settingsWindow.reset();
        else if (next == Dialog.BRUSH) ui.brushTool.reset();
        ui.focus(null);
    }

    /** The open window, or null when none is open. */
    Window window() {
        return switch (ui.dialog) {
            case EXACT -> ui.exactNumbers.window;
            case AREAS -> ui.areasWindow.window;
            case AREA_NAME -> ui.newAreaWindow.window;
            case IMPORT -> ui.transferWindow.importWindow;
            case GROUP -> ui.groupsWindow.window;
            case WAYPOINTS -> ui.waypointsWindow.window;
            case EXPORT -> ui.mapExport.window;
            case SETTINGS -> ui.settingsWindow.window;
            case SEARCH -> ui.searchWindow.window;
            case BRUSH -> ui.brushTool.window;
            case NONE -> null;
        };
    }

    void cancelDialog() {
        if (ui.dialog == Dialog.WAYPOINTS) ui.waypointsWindow.dropPending();
        ui.areaEdits.flushDraft();
        dropTitle();
        Window open = window();
        ui.dialog = open == null ? Dialog.NONE : open.returnTo();
        ui.focus(null);
    }

    /** Whether a window in the middle of the screen makes the map wait. */
    boolean modal() {
        Window open = window();
        return open != null && open.mode() == Window.Mode.MODAL;
    }

    /**
     * Where the open window sits, never larger than the screen allows: docked at the left edge or where the player
     * left it, or else centred.
     */
    Rect dialogRect() {
        Window open = window();
        if (open.mode() == Window.Mode.DOCKED) {
            // The hotbar stands beside a docked window or is hidden, so the window may reach the bottom.
            int bottom = ui.screen.height - 4;
            int width = Math.min(open.width(), ui.screen.width - DOCKED_X - 4);
            int height = Math.min(open.height(), bottom - open.minTop());
            int[] left = ui.uiState.places.get(ui.dialog.name());
            int x = left == null ? DOCKED_X : Math.max(0, Math.min(left[0], ui.screen.width - width));
            int y = Math.max(open.minTop(), Math.min(left == null ? open.top() : left[1], bottom - open.grownHeight()));
            return new Rect(x, y, width, height);
        }
        int width = Math.min(open.width(), ui.screen.width - 20);
        int height = Math.min(open.height(), ui.screen.height - 16);
        // A window in the middle stands down from the screen's top, over the hotbar; one drawn on the map is centred.
        int y = open.mode() == Window.Mode.MODAL
                ? Math.max(4, Math.min(open.top(), ui.screen.height - height - 4))
                : (ui.screen.height - height) / 2;
        return new Rect((ui.screen.width - width) / 2, y, width, height);
    }

    /**
     * A press on a docked window's title row, which then follows the pointer; a double press puts the window back.
     */
    boolean pressTitle(double x, double y, boolean twice) {
        Window open = window();
        if (open == null || open.mode() != Window.Mode.DOCKED) return false;
        Rect r = dialogRect();
        if (!r.contains(x, y) || y >= r.y() + TITLE_ROW) return false;
        if (twice) {
            if (ui.uiState.places.remove(ui.dialog.name()) != null) ui.uiState.save();
            return true;
        }
        held = r;
        heldDialog = ui.dialog;
        heldX = x;
        heldY = y;
        moved = false;
        ui.windowPressed = true;
        return true;
    }

    /** Moves the held window after the pointer; false while none is held. */
    boolean dragTitle(double x, double y) {
        if (held == null || heldDialog != ui.dialog) return false;
        if (!moved && Math.hypot(x - heldX, y - heldY) < ExactSelectionController.CLICK_SLOP) return true;
        moved = true;
        int[] at = {held.x() + (int) (x - heldX), held.y() + (int) (y - heldY)};
        ui.uiState.places.put(ui.dialog.name(), at);
        // What is kept is where the window could go.
        Rect r = dialogRect();
        at[0] = r.x();
        at[1] = r.y();
        return true;
    }

    /** Lets the held window go where the pointer is; false when none was held. */
    boolean releaseTitle(double x, double y) {
        boolean holding = dragTitle(x, y);
        if (holding && moved) ui.uiState.save();
        dropTitle();
        return holding;
    }

    void dropTitle() {
        held = null;
    }

    /**
     * What the bottom of the screen keeps clear of: the docked window, or where it stood when it was taken, so that
     * nothing moves under a window on its way; null without one.
     */
    Rect obstacle() {
        Window open = window();
        if (open == null || open.mode() != Window.Mode.DOCKED) return null;
        return held != null && heldDialog == ui.dialog ? held : dialogRect();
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
        ExactSelectionController.place(close, r.right() - 20, r.y() + 6, 14, 14);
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
        ui.modalApply = ui.button("button_save", () -> ui.newAreaWindow.saveArea());
        ui.modalApply.kind = Skin.Kind.PRIMARY;
        ui.modalApply.item = Item.EMERALD;
        ui.modalCancel = ui.button("cancel", this::cancelDialog);
        close = ui.add(new SkinButton(SkinButton.Look.PLAIN, null, ui.tr("close"), b -> cancelDialog()));
        close.glyph = PixelIcons.CLOSE;
    }

    /** Makes the open window's widgets visible. */
    void showWindowWidgets() {
        Window open = window();
        if (open == null) return;
        open.show();
        ui.show(open.closeCross(), close);
    }

    /** Whether the window of a new area or route can save it. */
    void updateWindowWidgets() {
        ui.modalApply.active = !ui.field(DialogField.NEW_AREA).getValue().trim().isEmpty()
                && !ui.loadFailed
                && !ui.newAreaWindow.full();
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
        Skin.window(g, x, y, w, h);
        // A window in the middle draws its own title; its map layer has already darkened what is behind it.
        if (open.mode() == Window.Mode.DOCKED) {
            Font font = ui.mc.font;
            Component heading = open.heading() == null ? ui.tr(open.title()) : open.heading();
            g.text(font, heading, x + 8, y + open.titleY(), Skin.TITLE, true);
        }
        open.render(g, r);
    }
}
