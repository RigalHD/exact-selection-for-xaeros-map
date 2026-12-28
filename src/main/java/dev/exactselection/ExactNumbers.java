package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import java.util.Objects;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * The window of the selection's size and place: the sizes, the point that stays when one changes, arrows that move the
 * selection by a step, the two corners and the waypoint in the center.
 */
final class ExactNumbers extends UiPart {
    /** A step in blocks; with chunk mode on, {@link #CHUNK_STEPS} chunks. */
    private static final int[] STEPS = {1, 8, 16};

    private static final int[] CHUNK_STEPS = {1, 2, 4};
    private static final DialogField[] FIELDS = {
        DialogField.WIDTH, DialogField.LENGTH, DialogField.CORNER_A, DialogField.CORNER_B
    };
    private static final int ARROW = 20, CELL = 14, FIELD = 18, HALF = 107, SECOND = 119, BESIDE = 78;

    /** Where each part stands under the window's top, and the window's height. */
    private record Rows(
            int sizeHead,
            int sizeField,
            int grid,
            int moveHead,
            int arrows,
            int stepHead,
            int stepButtons,
            int cornerHead,
            int cornerField,
            int center,
            int height) {}

    private static final Rows ROOMY = new Rows(30, 43, 66, 117, 130, 135, 148, 179, 192, 218, 243);
    /** The same parts closer together, for a screen too low for the roomy ones. */
    private static final Rows COMPACT = new Rows(26, 37, 60, 106, 117, 120, 134, 162, 173, 196, 220);

    SkinButton moveUp, moveDown, moveLeft, moveRight, step1, step8, step16, centerCreate;
    /** The step's place in {@link #STEPS}. */
    int step;
    /** Which of the frame's nine points stays: along x {@code anchor % 3}, along z {@code anchor / 3}. */
    int anchor;
    /** The selection the fields were last filled from. */
    private SelectionBounds shown;
    /** The field whose text was not taken, outlined in red until it is typed in again. */
    private DialogField invalid;
    /** What the fields were last filled with, and the one that had the focus then. */
    private final String[] filled = new String[FIELDS.length];

    private DialogField typing;

    final Window window = new Window() {
        @Override
        int width() {
            return Windows.DOCKED_WIDTH;
        }

        @Override
        int height() {
            return rows().height;
        }

        @Override
        int top() {
            return 61;
        }

        @Override
        String title() {
            return "exact_title";
        }

        @Override
        void show() {
            for (DialogField field : FIELDS) ui.show(true, ui.field(field));
            ui.show(true, moveUp, moveDown, moveLeft, moveRight, step1, step8, step16, centerCreate);
        }

        @Override
        void layout(Rect r, int buttonY) {
            arrange(r);
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderExact(g, r);
        }

        @Override
        void renderOver(GuiGraphicsExtractor g, Rect r) {
            if (invalid == null) return;
            SkinField field = (SkinField) ui.field(invalid);
            g.outline(
                    field.getX() - field.lead,
                    field.getY(),
                    field.getWidth() + field.lead,
                    field.getHeight(),
                    Skin.RED);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            double x = event.x(), y = event.y();
            // The label inside a field's frame is not part of the field, but a click on it means the field.
            for (DialogField field : FIELDS) {
                SkinField box = (SkinField) ui.field(field);
                Rect frame = new Rect(box.getX() - box.lead, box.getY(), box.lead, box.getHeight());
                if (box.active && frame.contains(x, y)) select(field);
            }
            SelectionBounds b = ui.state.bounds();
            if (b != null && centerRect(r, b).contains(x, y)) ui.selectionTip.copyToClipboard(centerText(b, " "));
            if (ui.state.geometry() instanceof PolygonGeometry) return;
            for (int i = 0; i < 9; i++)
                if (anchorCell(i).contains(x, y)) {
                    anchor = i;
                    ui.uiState.exactAnchor = i;
                    ui.uiState.save();
                }
        }

        @Override
        boolean key(KeyEvent event) {
            int key = event.key();
            boolean shift = (event.modifiers() & InputConstants.MOD_SHIFT) != 0;
            DialogField focused = focused();
            if (key == InputConstants.KEY_TAB) {
                next(focused, shift ? -1 : 1);
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                // Enter on a focused button presses it; here only the fields have a meaning of their own.
                if (focused == null) return ui.screen.getFocused() == null;
                apply(focused);
                return true;
            }
            if (focused != null) return false;
            int by = shift ? 10 : 1;
            if (key == InputConstants.KEY_LEFT) move(-by, 0);
            else if (key == InputConstants.KEY_RIGHT) move(by, 0);
            else if (key == InputConstants.KEY_UP) move(0, -by);
            else if (key == InputConstants.KEY_DOWN) move(0, by);
            else return false;
            return true;
        }
    };

    private Rows rows() {
        return ui.screen.height - 8 >= ROOMY.height ? ROOMY : COMPACT;
    }

    /** The cell of the 3x3 grid that keeps this point in place. */
    Rect anchorCell(int index) {
        Rect r = ui.windows.dialogRect();
        return new Rect(r.x() + 9 + index % 3 * CELL, r.y() + rows().grid + index / 3 * CELL, CELL, CELL);
    }

    ExactNumbers(ExactSelectionController ui) {
        super(ui);
    }

    /** Opens for the finished selection, with {@code field}, if any, ready to be typed over. */
    void open(DialogField field) {
        if (ui.state.phase() != SelectionState.Phase.SELECTED) return;
        ui.windows.openDialog(Dialog.EXACT);
        if (ui.dialog != Dialog.EXACT || field == null) return;
        ui.updateVisibility();
        if (ui.field(field).active) select(field);
    }

    /** A new opening fills the fields again. */
    void reset() {
        shown = null;
        invalid = null;
        typing = null;
    }

    private static int indexOf(DialogField field) {
        for (int i = 0; i < FIELDS.length; i++) if (FIELDS[i] == field) return i;
        return 0;
    }

    private DialogField focused() {
        for (DialogField field : FIELDS) if (ui.screen.getFocused() == ui.field(field)) return field;
        return null;
    }

    private void select(DialogField field) {
        EditBox box = ui.field(field);
        ui.focus(box);
        box.moveCursorToEnd(false);
        box.setHighlightPos(0);
    }

    /** The next field that can be typed in, starting before the first one with none focused. */
    private void next(DialogField from, int direction) {
        int i = from == null ? direction > 0 ? -1 : 0 : indexOf(from);
        for (int step = 0; step < FIELDS.length; step++) {
            i = Math.floorMod(i + direction, FIELDS.length);
            if (ui.field(FIELDS[i]).active) {
                select(FIELDS[i]);
                return;
            }
        }
    }

    private boolean editable() {
        return ui.state.phase() == SelectionState.Phase.SELECTED && !ui.holding() && ui.polygonTool.draft.isEmpty();
    }

    /** Moves the selection by {@code dx, dz} steps. */
    void move(int dx, int dz) {
        SelectionBounds b = ui.state.bounds();
        if (b == null || !editable()) return;
        long size = ui.chunks ? CHUNK_STEPS[step] * 16L : STEPS[step];
        try {
            if (ui.state.geometry() instanceof PolygonGeometry) {
                SelectionState.Snapshot before = ui.state.snapshot();
                ui.state.setGeometry(ui.state.geometry().translated(dx * size, dz * size));
                ui.commitSelection(before, ui.state.snapshot(), "move");
            } else ui.setSelection(b.translated(dx * size, dz * size), "move");
            ui.message = "";
        } catch (IllegalArgumentException | ArithmeticException e) {
            ui.sayError("invalid_coordinates");
        }
    }

    private static long positive(String value) {
        long n = Long.parseLong(value.trim());
        if (n < 1 || n > 2 * WorldLimits.MAX) throw new IllegalArgumentException();
        return n;
    }

    /** Takes what a field says; the frame stays as it was when that is not a size or a corner. */
    void apply(DialogField field) {
        SelectionBounds b = ui.state.bounds();
        if (b == null || !editable() || !ui.field(field).active) return;
        String typed = ui.field(field).getValue();
        try {
            SelectionBounds next;
            if (field == DialogField.WIDTH) next = b.resized(positive(typed), b.length(), anchor % 3, anchor / 3);
            else if (field == DialogField.LENGTH) next = b.resized(b.width(), positive(typed), anchor % 3, anchor / 3);
            else {
                CoordinatePair corner = CoordinatePair.parse(typed).orElseThrow(IllegalArgumentException::new);
                next = field == DialogField.CORNER_A
                        ? new SelectionBounds(corner.x(), corner.z(), b.x2(), b.z2())
                        : new SelectionBounds(b.x1(), b.z1(), corner.x(), corner.z());
            }
            if (ui.chunks) next = next.expandedToChunks();
            invalid = null;
            if (!next.equals(b))
                ui.setSelection(
                        next, field == DialogField.WIDTH || field == DialogField.LENGTH ? "resize" : "coordinates");
            // Shows what the frame has now, which chunk mode may have rounded.
            shown = null;
            ui.message = "";
        } catch (IllegalArgumentException | ArithmeticException e) {
            invalid = field;
            ui.sayError(
                    field == DialogField.WIDTH || field == DialogField.LENGTH
                            ? "invalid_dimensions"
                            : "invalid_coordinates");
        }
    }

    private static String centerText(SelectionBounds b, String between) {
        return SelectionTip.formatNumber(b.centerX()) + between + SelectionTip.formatNumber(b.centerZ());
    }

    /** The center as the tip beside the selection writes it; a click copies the plain numbers. */
    private static String shownCenter(SelectionBounds b) {
        return SelectionTip.shown(SelectionTip.formatNumber(b.centerX())) + ", "
                + SelectionTip.shown(SelectionTip.formatNumber(b.centerZ()));
    }

    void createCenterWaypoint() {
        SelectionBounds b = ui.state.bounds();
        if (b == null || ui.state.phase() != SelectionState.Phase.SELECTED || ui.waypoints == null) {
            ui.say("minimap_missing");
            return;
        }
        int y = ui.mc.player == null ? 0 : ui.mc.player.blockPosition().getY();
        createWaypoint(
                (int) Math.floor(b.centerX()),
                y,
                (int) Math.floor(b.centerZ()),
                ui.tr("center_waypoint_default").getString());
    }

    /** A new waypoint as one undo step. */
    void createWaypoint(int x, int y, int z, String name) {
        try {
            WaypointAccess.Point[] point = {ui.waypoints.create(ui.context, x, y, z, name)};
            ui.history.recordApplied(new SelectionHistory.Action() {
                @Override
                public void undo() throws Exception {
                    ui.waypoints.removeCreated(ui.context, point[0]);
                }

                @Override
                public void redo() throws Exception {
                    point[0] = ui.waypoints.recreate(ui.context, point[0]);
                }

                @Override
                public String label() {
                    return ui.tr("history_waypoint").getString();
                }
            });
            ui.say("waypoint_created");
            ui.updateSelection();
        } catch (Exception e) {
            ui.sayError("save_failed");
            LOG.error("Could not create a waypoint", e);
        }
    }

    void createWidgets() {
        step = ui.uiState.exactStep;
        anchor = ui.uiState.exactAnchor;
        moveUp = arrow(PixelIcons.UP, 0, -1);
        moveDown = arrow(PixelIcons.DOWN, 0, 1);
        moveLeft = arrow(PixelIcons.LEFT, -1, 0);
        moveRight = arrow(PixelIcons.RIGHT, 1, 0);
        step1 = stepButton(0);
        step8 = stepButton(1);
        step16 = stepButton(2);
        centerCreate = ui.add(SkinButton.of(
                Skin.Kind.NORMAL, Item.BANNER, ui.tr("exact_waypoint"), button -> createCenterWaypoint()));
        String[] labels = {"exact_width", "exact_length", null, null};
        for (int i = 0; i < FIELDS.length; i++) {
            SkinField field = (SkinField) ui.field(FIELDS[i]);
            field.label =
                    labels[i] == null ? (i == 2 ? "A" : "B") : ui.tr(labels[i]).getString();
            DialogField own = FIELDS[i];
            // Only its own field takes the red frame away: selecting another one also reports a change on 1.21.11.
            field.setResponder(value -> {
                if (invalid == own) invalid = null;
            });
        }
    }

    private SkinButton arrow(String[] glyph, int dx, int dz) {
        SkinButton button = ui.add(new SkinButton(SkinButton.Look.SLOT, null, Component.empty(), b -> move(dx, dz)));
        button.glyph = glyph;
        return button;
    }

    private SkinButton stepButton(int index) {
        return ui.add(SkinButton.of(Skin.Kind.NORMAL, null, Component.empty(), button -> {
            step = index;
            ui.uiState.exactStep = index;
            ui.uiState.save();
        }));
    }

    /** Fills the fields from the selection and sets what the buttons show and allow. */
    void updateWidgets() {
        DialogField left = typing;
        typing = focused();
        // A field left with something typed in it is applied, as by Enter.
        boolean applied = left != null
                && left != typing
                && Objects.equals(ui.state.bounds(), shown)
                && !ui.field(left).getValue().equals(filled[indexOf(left)]);
        if (applied) apply(left);
        SelectionBounds b = ui.state.bounds();
        if (b == null) return;
        boolean editable = editable(), rectangle = !(ui.state.geometry() instanceof PolygonGeometry);
        boolean changed = !b.equals(shown);
        shown = b;
        if (changed) invalid = null;
        String[] values = {"", "", "", ""};
        // A contour has no sides of its own to type a size or a corner for.
        if (rectangle)
            values = new String[] {
                Long.toString(b.width()), Long.toString(b.length()), b.x1() + ", " + b.z1(), b.x2() + ", " + b.z2()
            };
        for (int i = 0; i < FIELDS.length; i++) {
            EditBox field = ui.field(FIELDS[i]);
            field.active = editable && rectangle;
            filled[i] = values[i];
            // Not over what is being typed, unless the frame itself has changed or the text was refused.
            if ((changed || ui.screen.getFocused() != field) && invalid != FIELDS[i]) {
                if (!field.getValue().equals(values[i])) ui.setDialogValue(FIELDS[i], values[i]);
            }
        }
        for (SkinButton button : new SkinButton[] {moveUp, moveDown, moveLeft, moveRight}) button.active = editable;
        SkinButton[] steps = {step1, step8, step16};
        for (int i = 0; i < steps.length; i++) {
            steps[i].setMessage(Component.literal(Integer.toString(ui.chunks ? CHUNK_STEPS[i] * 16 : STEPS[i])));
            steps[i].on = i == step;
        }
        // The frame's new numbers replaced the text the next field was entered with.
        if (applied && typing != null) select(typing);
        centerCreate.active = editable && ui.waypoints != null;
        ui.tip(centerCreate, ui.waypoints == null ? ui.tr("minimap_missing") : null);
    }

    private void arrange(Rect r) {
        Rows rows = rows();
        int x = r.x() + 8, y = r.y();
        Font font = ui.mc.font;
        for (int i = 0; i < FIELDS.length; i++) {
            SkinField box = (SkinField) ui.field(FIELDS[i]);
            box.lead = font.width(box.label) + 8;
            int top = y + (i < 2 ? rows.sizeField : rows.cornerField);
            place(box, x + i % 2 * (SECOND - 8) + box.lead, top, HALF - box.lead, FIELD);
        }
        place(moveUp, x + 1 + ARROW, y + rows.arrows, ARROW, ARROW);
        place(moveLeft, x + 1, y + rows.arrows + ARROW, ARROW, ARROW);
        place(moveDown, x + 1 + ARROW, y + rows.arrows + ARROW, ARROW, ARROW);
        place(moveRight, x + 1 + 2 * ARROW, y + rows.arrows + ARROW, ARROW, ARROW);
        place(step1, r.x() + BESIDE, y + rows.stepButtons, 30, 18);
        place(step8, r.x() + BESIDE + 32, y + rows.stepButtons, 30, 18);
        place(step16, r.x() + BESIDE + 64, y + rows.stepButtons, 30, 18);
        place(centerCreate, r.x() + SECOND - 1, y + rows.center, r.right() - 7 - (r.x() + SECOND - 1), 18);
    }

    /** The name of the point that stays: A and B where the selection's own corners are. */
    private Component caption() {
        int x = anchor % 3, z = anchor / 3;
        SelectionBounds b = ui.state.bounds();
        if (b != null && x != 1 && z != 1) {
            int cornerX = x == 0 ? b.minX() : b.maxX(), cornerZ = z == 0 ? b.minZ() : b.maxZ();
            if (cornerX == b.x1() && cornerZ == b.z1()) return ui.tr("anchor_0");
            if (cornerX == b.x2() && cornerZ == b.z2()) return ui.tr("anchor_8");
            // Neither: the corners at A's and B's places get the names of the places.
            if (anchor == 0) return ui.tr("corner_top_left");
            if (anchor == 8) return ui.tr("corner_bottom_right");
        }
        return ui.tr("anchor_" + anchor);
    }

    /** The line with the center, which a click copies. */
    private Rect centerRect(Rect r, SelectionBounds b) {
        Font font = ui.mc.font;
        int width = font.width(ui.tr("exact_center")) + 4 + font.width(shownCenter(b));
        return new Rect(r.x() + 9, r.y() + rows().center + 2, width, 14);
    }

    private void renderExact(GuiGraphicsExtractor g, Rect r) {
        SelectionBounds b = ui.state.bounds();
        if (b == null) return;
        Font font = ui.mc.font;
        Rows rows = rows();
        boolean contour = ui.state.geometry() instanceof PolygonGeometry;
        int x = r.x() + 9, y = r.y();
        g.text(font, ui.tr("exact_size"), x, y + rows.sizeHead, Skin.TEXT, true);
        if (contour) {
            var lines = font.getSplitter().splitLines(ui.tr("exact_no_size"), r.width() - 18, Style.EMPTY);
            for (int i = 0; i < lines.size(); i++)
                g.text(font, lines.get(i).getString(), x, y + rows.grid + 4 + 11 * i, Skin.GOLD, true);
        } else {
            for (int i = 0; i < 9; i++) {
                Rect cell = anchorCell(i);
                Skin.slot(g, cell.x(), cell.y(), CELL, CELL, i == anchor);
                if (i == anchor) PixelIcons.renderIcon(g, PixelIcons.PIN, cell.x() + 4, cell.y() + 3, Skin.GOLD);
            }
            int beside = x + 3 * CELL + 7, room = r.right() - 8 - beside;
            g.text(font, Skin.fit(font, caption().getString(), room), beside, y + rows.grid + 2, Skin.TEXT, true);
            String[] notes = {"exact_others", "exact_any"};
            for (int i = 0; i < notes.length; i++)
                g.text(
                        font,
                        Skin.fit(font, ui.tr(notes[i]).getString(), room),
                        beside,
                        y + rows.grid + 14 + 11 * i,
                        Skin.MUTED,
                        true);
        }
        g.text(font, ui.tr(contour ? "exact_move_contour" : "exact_move"), x, y + rows.moveHead, Skin.TEXT, true);
        g.text(font, ui.tr("exact_step"), r.x() + BESIDE, y + rows.stepHead, Skin.MUTED, true);
        g.text(font, ui.tr("exact_corners"), x, y + rows.cornerHead, Skin.TEXT, true);
        Component label = ui.tr("exact_center");
        g.text(font, label, x, y + rows.center + 5, Skin.TEXT, true);
        g.text(font, shownCenter(b), x + font.width(label) + 4, y + rows.center + 5, Skin.MUTED, true);
    }
}
