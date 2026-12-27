package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Exact numbers edited on the map itself: the sizes and the two corners beside the frame, arrows that move it by a
 * step, and a plate with the step, the point that stays when a size changes and the waypoint in the center.
 */
final class ExactNumbers extends UiPart {
    /** A step in blocks; with chunk mode on, {@link #CHUNK_STEPS} chunks. */
    private static final int[] STEPS = {1, 8, 16};

    private static final int[] CHUNK_STEPS = {1, 2, 4};
    private static final DialogField[] FIELDS = {
        DialogField.WIDTH, DialogField.LENGTH, DialogField.CORNER_A, DialogField.CORNER_B
    };
    private static final int ARROW = 22, ARROW_INSET = 14, FIELD = 18, CENTER = 20, CELL = 12, PANEL = 52;
    /** How far above the screen's bottom the plate starts. */
    static final int PANEL_FROM_BOTTOM = 107;

    SkinButton moveUp, moveDown, moveLeft, moveRight, step1, step8, step16, centerCreate;
    /** The step's place in {@link #STEPS}. */
    int step;
    /** Which of the frame's nine points stays: along x {@code anchor % 3}, along z {@code anchor / 3}. */
    int anchor;
    /** The selection the fields were last filled from. */
    private SelectionBounds shown;
    /** The field whose text was not taken, outlined in red until it is typed in again. */
    private DialogField invalid;

    /** Where everything lies for the frame on screen; the fields' places are their frames, labels included. */
    private record Places(
            Rect[] fields, Rect center, Rect up, Rect down, Rect left, Rect right, Rect panel, Rect[] cells) {}

    private Places places;

    final Window window = new Window() {
        @Override
        Mode mode() {
            return Mode.ON_MAP;
        }

        @Override
        int width() {
            return 0;
        }

        @Override
        int height() {
            return 0;
        }

        @Override
        String title() {
            return "tool_frame";
        }

        @Override
        boolean covers(Rect r, double x, double y) {
            if (places == null) return false;
            for (Rect field : places.fields) if (field.contains(x, y)) return true;
            for (Rect rect :
                    new Rect[] {places.center, places.up, places.down, places.left, places.right, places.panel})
                if (rect.contains(x, y)) return true;
            return false;
        }

        @Override
        void show() {
            if (ui.state.bounds() == null) return;
            for (DialogField field : FIELDS) ui.show(true, ui.field(field));
            ui.show(true, moveUp, moveDown, moveLeft, moveRight, step1, step8, step16, centerCreate);
        }

        @Override
        void layout(Rect r, int buttonY) {
            arrange();
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderExact(g);
        }

        @Override
        void renderOver(GuiGraphicsExtractor g, Rect r) {
            if (invalid == null || places == null) return;
            Rect field = places.fields[invalid.ordinal() == DialogField.WIDTH.ordinal() ? 0 : indexOf(invalid)];
            g.outline(field.x(), field.y(), field.width(), field.height(), Skin.RED);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            if (places == null) return;
            double x = event.x(), y = event.y();
            // The label inside a field's frame is not part of the field, but a click on it means the field.
            for (int i = 0; i < FIELDS.length; i++)
                if (places.fields[i].contains(x, y) && ui.field(FIELDS[i]).active) select(FIELDS[i]);
            SelectionBounds b = ui.state.bounds();
            if (b != null && places.center.contains(x, y)) ui.selectionTip.copyToClipboard(centerText(b, " "));
            for (int i = 0; i < places.cells.length; i++)
                if (places.cells[i].contains(x, y)) {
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

    /** The cell of the 3x3 grid that keeps this point in place. */
    Rect anchorCell(int index) {
        return places.cells[index];
    }

    ExactNumbers(ExactSelectionController ui) {
        super(ui);
    }

    /** Opens over the finished selection, with {@code field}, if any, ready to be typed over. */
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
        places = null;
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
            field.setResponder(value -> invalid = null);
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
        SelectionBounds b = ui.state.bounds();
        if (b == null) return;
        boolean editable = editable(), rectangle = !(ui.state.geometry() instanceof PolygonGeometry);
        boolean changed = !b.equals(shown);
        shown = b;
        if (changed) invalid = null;
        String[] values = {
            Long.toString(b.width()), Long.toString(b.length()), b.x1() + ", " + b.z1(), b.x2() + ", " + b.z2()
        };
        for (int i = 0; i < FIELDS.length; i++) {
            EditBox field = ui.field(FIELDS[i]);
            field.active = editable && rectangle;
            // Not over what is being typed, unless the frame itself has changed or the text was refused.
            if ((changed || ui.screen.getFocused() != field) && invalid != FIELDS[i]) {
                if (!field.getValue().equals(values[i])) ui.setDialogValue(FIELDS[i], values[i]);
            }
        }
        for (SkinButton button : new SkinButton[] {moveUp, moveDown, moveLeft, moveRight}) button.active = editable;
        SkinButton[] steps = {step1, step8, step16};
        for (int i = 0; i < steps.length; i++) {
            steps[i].setMessage(Component.literal(Integer.toString(ui.chunks ? CHUNK_STEPS[i] : STEPS[i])));
            steps[i].on = i == step;
        }
        centerCreate.active = editable && ui.waypoints != null;
        boolean narrow = ui.screen.width < 480;
        centerCreate.setMessage(narrow ? Component.empty() : ui.tr("exact_waypoint"));
        // The picture alone on a narrow screen: its name is in the tooltip.
        if (narrow) ui.tip(centerCreate, ui.tr("exact_waypoint"));
        else centerCreate.setTooltip(null);
    }

    private Rect clamped(int x, int y, int width, int height, int bottom) {
        return new Rect(
                Math.max(2, Math.min(x, ui.screen.width - width - 2)),
                Math.max(2, Math.min(y, bottom - height - 2)),
                width,
                height);
    }

    /** The width of a field's frame: its label and room for its value. */
    private int fieldWidth(DialogField field) {
        Font font = ui.mc.font;
        SkinField box = (SkinField) ui.field(field);
        box.lead = font.width(box.label) + 8;
        return box.lead + Math.max(font.width(box.getValue()), font.width("99999")) + 12;
    }

    private void arrange() {
        places = null;
        MapBridge.Frame frame = ui.checkedFrame();
        SelectionBounds b = ui.state.bounds();
        if (frame == null || b == null) return;
        int screenHeight = ui.screen.height, top = screenHeight - PANEL_FROM_BOTTOM;
        int x1 = (int) Math.round(frame.screenX(b.minX())), y1 = (int) Math.round(frame.screenY(b.minZ()));
        int x2 = (int) Math.round(frame.screenX((long) b.maxX() + 1));
        int y2 = (int) Math.round(frame.screenY((long) b.maxZ() + 1));
        int cx = (x1 + x2) / 2, cy = (y1 + y2) / 2;
        int[] widths = new int[4];
        for (int i = 0; i < FIELDS.length; i++) widths[i] = fieldWidth(FIELDS[i]);
        Font font = ui.mc.font;
        int centerText = font.width(shownCenter(b)), centerWidth = centerText + Item.SIZE + 20;
        // Inside the frame the plate stands between the arrows: short of room it keeps the numbers only.
        int betweenArrows = x2 - x1 - 2 * (ARROW_INSET + ARROW) - 4;
        Rect[] fields = new Rect[4];
        Rect center, up, down, left, right;
        if (betweenArrows < centerText + 10 || y2 - y1 < 2 * (ARROW_INSET + ARROW) + CENTER) {
            // Too small for anything inside: a column beside the frame.
            int column = Math.max(centerWidth, 4 * ARROW + 6);
            for (int width : widths) column = Math.max(column, width);
            int x = x2 + 8 + column <= ui.screen.width ? x2 + 8 : x1 - 8 - column;
            int y = Math.max(2, Math.min(cy - 64, top - 131));
            for (int i = 0; i < 4; i++) fields[i] = clamped(x, y + i * (FIELD + 3), widths[i], FIELD, top);
            center = clamped(x, y + 84, centerWidth, CENTER, top);
            left = clamped(x, y + 107, ARROW, ARROW, top);
            up = clamped(x + 24, y + 107, ARROW, ARROW, top);
            down = clamped(x + 48, y + 107, ARROW, ARROW, top);
            right = clamped(x + 72, y + 107, ARROW, ARROW, top);
        } else {
            // A narrow frame has no room for the width beside a corner: the corner above goes a row higher.
            int raise = x2 - x1 < 180 ? 22 : 0;
            fields[0] = clamped(cx - widths[0] / 2, y1 - 26, widths[0], FIELD, top);
            fields[1] = clamped(Math.max(x2 + 37 - widths[1] / 2, x2 + 5), cy - 9, widths[1], FIELD, top);
            // A and B stand at their own corners: whichever is on the top side goes above it.
            boolean aLeft = b.x1() <= b.x2(), aTop = b.z1() <= b.z2();
            int aWidth = widths[2], bWidth = widths[3];
            fields[2] = clamped((aLeft ? x1 : x2) - aWidth / 2, aTop ? y1 - 26 - raise : y2 + 8, aWidth, FIELD, top);
            fields[3] = clamped((aLeft ? x2 : x1) - bWidth / 2, aTop ? y2 + 8 : y1 - 26 - raise, bWidth, FIELD, top);
            // Against the top of the screen a raised corner cannot go higher: it makes way sideways.
            for (int i = 2; i < 4; i++) {
                if (!fields[i].overlaps(fields[0])) continue;
                boolean onLeft = 2 * fields[i].x() + widths[i] < 2 * fields[0].x() + widths[0];
                int x = onLeft ? fields[0].x() - widths[i] - 4 : fields[0].right() + 4;
                fields[i] = clamped(x, fields[i].y(), widths[i], FIELD, top);
            }
            if (centerWidth > betweenArrows) centerWidth = centerText + 10;
            center = clamped(cx - centerWidth / 2, cy - CENTER / 2, centerWidth, CENTER, top);
            up = clamped(cx - ARROW / 2, y1 + ARROW_INSET, ARROW, ARROW, top);
            down = clamped(cx - ARROW / 2, y2 - ARROW_INSET - ARROW, ARROW, ARROW, top);
            left = clamped(x1 + ARROW_INSET, cy - ARROW / 2, ARROW, ARROW, top);
            right = clamped(x2 - ARROW_INSET - ARROW, cy - ARROW / 2, ARROW, ARROW, top);
        }
        for (int i = 0; i < FIELDS.length; i++) {
            SkinField box = (SkinField) ui.field(FIELDS[i]);
            place(box, fields[i].x() + box.lead, fields[i].y(), widths[i] - box.lead, FIELD);
        }
        place(moveUp, up.x(), up.y(), ARROW, ARROW);
        place(moveDown, down.x(), down.y(), ARROW, ARROW);
        place(moveLeft, left.x(), left.y(), ARROW, ARROW);
        place(moveRight, right.x(), right.y(), ARROW, ARROW);
        places = arrangePanel(fields, center, up, down, left, right);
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

    /** The anchor's caption, or nothing on a screen too narrow for it. */
    private int captionWidth() {
        if (ui.screen.width < 380) return 0;
        Font font = ui.mc.font;
        return Math.max(font.width(caption()), font.width(ui.tr("exact_stays")));
    }

    private Places arrangePanel(Rect[] fields, Rect center, Rect up, Rect down, Rect left, Rect right) {
        Font font = ui.mc.font;
        int caption = captionWidth(), stepLabel = font.width(ui.tr("exact_step"));
        int waypoint = ui.screen.width < 480 ? 24 : centerCreate.fittingWidth(font);
        int width = 8 + 3 * CELL + (caption == 0 ? 0 : 6 + caption) + 13 + stepLabel + 6 + 70 + 13 + waypoint + 8;
        Rect panel = new Rect((ui.screen.width - width) / 2, ui.screen.height - PANEL_FROM_BOTTOM, width, PANEL);
        Rect[] cells = new Rect[9];
        for (int i = 0; i < cells.length; i++)
            cells[i] = new Rect(panel.x() + 8 + i % 3 * CELL, panel.y() + 8 + i / 3 * CELL, CELL, CELL);
        int x = panel.right() - 8 - waypoint, y = panel.y() + 17;
        place(centerCreate, x, y, waypoint, 18);
        x -= 13 + 70;
        place(step1, x, y, 22, 18);
        place(step8, x + 24, y, 22, 18);
        place(step16, x + 48, y, 22, 18);
        return new Places(fields, center, up, down, left, right, panel, cells);
    }

    private void renderExact(GuiGraphicsExtractor g) {
        SelectionBounds b = ui.state.bounds();
        if (places == null || b == null) return;
        Font font = ui.mc.font;
        Rect center = places.center, panel = places.panel;
        g.fill(center.x(), center.y(), center.right(), center.bottom(), 0xD90A0A0C);
        String middle = shownCenter(ui.state.bounds());
        if (center.width() > font.width(middle) + Item.SIZE) {
            Item.COMPASS.draw(g, center.x() + 3, center.y() + (CENTER - Item.SIZE) / 2);
            g.text(font, middle, center.x() + 5 + Item.SIZE, center.y() + 6, Skin.TITLE, true);
            PixelIcons.renderIcon(g, PixelIcons.COPY, center.right() - 11, center.y() + 6, Skin.TITLE);
        } else g.text(font, middle, center.x() + 5, center.y() + 6, Skin.TITLE, true);
        Skin.window(g, panel.x(), panel.y(), panel.width(), panel.height());
        for (int i = 0; i < places.cells.length; i++) {
            Rect cell = places.cells[i];
            Skin.slot(g, cell.x(), cell.y(), CELL, CELL, i == anchor);
            if (i == anchor) PixelIcons.renderIcon(g, PixelIcons.CHECK, cell.x() + 1, cell.y() + 2, Skin.GOLD);
        }
        int x = panel.x() + 8 + 3 * CELL, caption = captionWidth();
        if (caption > 0) {
            g.text(font, caption(), x + 6, panel.y() + 16, Skin.TEXT, true);
            g.text(font, ui.tr("exact_stays"), x + 6, panel.y() + 27, Skin.MUTED, true);
            x += 6 + caption;
        }
        g.fill(x + 6, panel.y() + 9, x + 7, panel.bottom() - 9, 0xFF5E5E69);
        g.text(font, ui.tr("exact_step"), x + 13, panel.y() + 22, Skin.TEXT, true);
        int second = step16.getX() + step16.getWidth() + 6;
        g.fill(second, panel.y() + 9, second + 1, panel.bottom() - 9, 0xFF5E5E69);
    }
}
