package dev.exactselection;

import dev.exactselection.ExactSelectionController.Dialog;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/**
 * The plate with the numbers of the selection, the contour or the ruler, each copied by a click on its line. It stands
 * in a top corner, out of the shape's way, or wherever the player dragged it.
 */
final class SelectionTip extends UiPart {
    /** Blocks a player covers in a second while sprinting. */
    private static final double RUN_SPEED = 5.612;
    /** Right of Xaero's buttons and left of its compass, under the top of the screen. */
    private static final int LEFT = 28, COMPASS = 44, TOP = 30;
    /** The room the shape must leave the left corner before the plate comes back to it. */
    private static final int MARGIN = 8;
    /** The plate's place in {@link UiState#places}. */
    private static final String PLACE = "tip";

    /** Screens lower than this get the short tooltip. */
    static final int LOW_SCREEN = 260;

    /** A line of the tooltip and what a click on it does; null when it does nothing. */
    record Row(Skin.Tip.Line line, Runnable click) {}

    final List<Row> rows = new ArrayList<>();
    private Component title;
    private int titleColor, minimumWidth;
    /** A click on the title, given the pointer's distance from its start; null when it does nothing. */
    private java.util.function.IntConsumer titleClick;
    /** Where the tooltip stands; null while there is none. */
    Rect rect;
    /** Whether the shape keeps it in the right corner. */
    private boolean onRight;
    /** The press that holds it: where it was, where the plate stood, and whether it has become a drag. */
    boolean pressed;

    private double pressX, pressY;
    private Rect taken;
    private boolean dragged;

    /** A value of a shape that a click puts on the clipboard. */
    enum Metric {
        /** Corner A of a rectangle, or every vertex of a polygon or a route. */
        CORNER_A,
        CORNER_B,
        AREA,
        PERIMETER,
        LENGTH,
        WIDTH
    }

    /** The numbers on the sides of the frame, which the plate keeps off as it does the shape. */
    private Rect[] sizes = new Rect[0];

    SelectionTip(ExactSelectionController ui) {
        super(ui);
    }

    /** Lays the tooltip out again; it runs after every input event and every frame. */
    void update(MapBridge.Frame frame) {
        rows.clear();
        title = null;
        titleClick = null;
        Window open = ui.windows.window();
        // The window of the numbers shows them itself.
        boolean room = open == null || open.mode() == Window.Mode.DOCKED && ui.dialog != Dialog.EXACT;
        Rect shape = frame == null || !ui.enabled() || !room ? null : describe(frame);
        if (shape == null) {
            rect = null;
            onRight = false;
            return;
        }
        Skin.Tip tip = tip();
        sizes = ui.mapOverlays.shownSizeLabels(frame);
        rect = place(shape, Math.max(tip.width(ui.mc.font), minimumWidth), tip.height());
    }

    private Skin.Tip tip() {
        return new Skin.Tip(title, titleColor, rows.stream().map(Row::line).toList());
    }

    /** {@code rect} kept on the screen and off the hints and the hotbar at the bottom. */
    private Rect onScreen(int x, int y, int width, int height) {
        return new Rect(
                Math.max(0, Math.min(x, ui.screen.width - width)),
                Math.max(4, Math.min(y, ui.screen.height - 68 - height)),
                width,
                height);
    }

    private Rect place(Rect shape, int width, int height) {
        int[] kept = ui.uiState.places.get(PLACE);
        if (kept != null) return onScreen(kept[0], kept[1], width, height);
        // Beside a window it stands right of it, and is not shown where that leaves no room.
        int x = LEFT;
        if (ui.windows.window() != null)
            x = Math.max(LEFT, ui.windows.dialogRect().right() + 4);
        if (x + width > ui.screen.width - 4) return null;
        Rect left = onScreen(x, TOP, width, height);
        Rect right = onScreen(ui.screen.width - COMPASS - width, TOP, width, height);
        if (right.x() <= left.x()) return left;
        // While it is held it stays, and so it does under a pointer that may be about to click a number.
        if (pressed) return rect != null ? rect : left;
        if (!onRight) onRight = covered(left, shape, 0) && !covered(right, shape, 0);
        else onRight = covered(left, shape, MARGIN);
        return onRight ? right : left;
    }

    /** Whether the shape, or the pointer that is drawing it, is under {@code place}. */
    private boolean covered(Rect place, Rect shape, int margin) {
        Rect wide = new Rect(
                place.x() - margin, place.y() - margin, place.width() + 2 * margin, place.height() + 2 * margin);
        for (Rect size : sizes) if (wide.overlaps(size)) return true;
        if (ui.tutorial.rect != null && wide.overlaps(ui.tutorial.rect)) return true;
        return wide.overlaps(shape) || !catches() && wide.contains(ui.lastMouseX, ui.lastMouseY);
    }

    /** Fills the title and the rows for what is on the map and returns its place on screen; null when nothing is. */
    private Rect describe(MapBridge.Frame frame) {
        if (ui.rulerTool.mode) return describeRuler(frame);
        if (ui.polygonTool.mode && !ui.polygonTool.draft.isEmpty()) return describeContour(frame);
        SelectionBounds b = ui.state.bounds();
        if (b == null || !ui.polygonTool.draft.isEmpty()) return null;
        AreaGeometry geometry = ui.state.geometry();
        boolean polygon = geometry instanceof PolygonGeometry, low = ui.screen.height < LOW_SCREEN;
        titleColor = Skin.AQUA;
        minimumWidth = low ? 103 : 142;
        if (polygon && !low) {
            title = ui.tr("tip_polygon", geometry.vertices().size());
            titleClick = x -> copy(Metric.CORNER_A);
        } else {
            String width = shown(Long.toString(b.width())), length = shown(Long.toString(b.length()));
            title = low ? Component.literal(width + " × " + length) : ui.tr("tip_selection", width, length);
            // The number under the pointer is the one copied.
            String text = title.getString();
            int split = ui.mc.font.width(text.substring(0, Math.max(0, text.indexOf('×'))));
            titleClick = x -> copy(x < split ? Metric.WIDTH : Metric.LENGTH);
        }
        value("tip_area", shown(SelectionTip.formatNumber(geometry.area())), () -> copy(Metric.AREA));
        value("tip_perimeter", shown(formatLength(geometry.perimeter())), () -> copy(Metric.PERIMETER));
        if (!polygon && !low) {
            long across = (b.maxX() >> 4) - (b.minX() >> 4) + 1, along = (b.maxZ() >> 4) - (b.minZ() >> 4) + 1;
            value("tip_chunks", across + " × " + along, () -> copyToClipboard(across + " " + along));
        }
        rows.add(new Row(Skin.Tip.Line.GAP, null));
        if (!polygon) {
            corner(low ? Component.literal("A") : ui.tr("tip_corner_a"), b.x1(), b.z1(), Metric.CORNER_A);
            corner(low ? Component.literal("B") : ui.tr("tip_corner_b"), b.x2(), b.z2(), Metric.CORNER_B);
        }
        if (!low) {
            String x = SelectionTip.formatNumber(b.centerX()), z = SelectionTip.formatNumber(b.centerZ());
            value("tip_center", shown(x) + ", " + shown(z), () -> copyToClipboard(x + " " + z));
            inside();
        }
        return screenRect(
                frame.screenX(b.minX()),
                frame.screenY(b.minZ()),
                frame.screenX(b.maxX() + 1.0),
                frame.screenY(b.maxZ() + 1.0));
    }

    /** The saved areas and waypoints inside a finished selection; a click opens their window. */
    private void inside() {
        if (ui.state.phase() != SelectionState.Phase.SELECTED) return;
        int areas = ui.areasWindow.areasInSelection().size();
        int points = ui.selected == null ? 0 : ui.selected.points().size();
        if (areas == 0 && points == 0) return;
        rows.add(new Row(Skin.Tip.Line.GAP, null));
        if (areas > 0) value("tip_areas_inside", shown(Long.toString(areas)), ui.areasWindow::openAreasInSelection);
        if (points > 0) value("tip_waypoints", shown(Long.toString(points)), ui.waypointsWindow::openWaypointsInside);
    }

    private Rect describeContour(MapBridge.Frame frame) {
        List<GridPoint> draft = ui.polygonTool.draft;
        GridPoint last = draft.get(draft.size() - 1), cursor = ui.polygonTool.cursor;
        title = ui.tr("tool_contour");
        titleColor = Skin.GOLD;
        minimumWidth = 145;
        value("tip_corners", Integer.toString(draft.size()), null);
        value("tip_line_length", shown(rounded1(length(draft))), null);
        AreaGeometry preview = ui.polygonTool.preview();
        if (preview != null) value("tip_area", "≈ " + shown(Long.toString(Math.round(preview.area()))), null);
        rows.add(new Row(Skin.Tip.Line.GAP, null));
        value("tip_last", shown(Long.toString(last.x())) + ", " + shown(Long.toString(last.z())), null);
        if (cursor != null)
            value("tip_to_cursor", shown(rounded1(Math.hypot(cursor.x() - last.x(), cursor.z() - last.z()))), null);
        return screenRect(frame, draft);
    }

    private Rect describeRuler(MapBridge.Frame frame) {
        List<GridPoint> route = ui.rulerTool.route();
        if (route.size() < 2) return null;
        GridPoint a = route.get(0), end = route.get(route.size() - 1);
        double distance = length(route);
        long dx = end.x() - a.x(), dz = end.z() - a.z();
        title = ui.tr("tip_line", shown(rounded1(distance)));
        titleColor = Skin.GOLD;
        titleClick = x -> ui.rulerTool.copyRulerDistance();
        minimumWidth = 125;
        number("tip_axes", Math.abs(dx) + Math.abs(dz));
        delta("ΔX", dx);
        delta("ΔZ", dz);
        String dimension = ui.rulerTool.dimension();
        if (dimension.equals("minecraft:overworld")) number("tip_nether", Math.round(distance / 8));
        if (dimension.equals("minecraft:the_nether")) number("tip_overworld", Math.round(distance * 8));
        long seconds = Math.round(distance / RUN_SPEED);
        Component time = seconds < 60 ? ui.tr("seconds", seconds) : ui.tr("minutes", seconds / 60, seconds % 60);
        rows.add(new Row(new Skin.Tip.Line(ui.tr("tip_running"), time, Skin.TIP_LABEL), null));
        return screenRect(frame, route);
    }

    private void value(String key, String value, Runnable click) {
        rows.add(new Row(Skin.Tip.Line.value(ui.tr(key), value), click));
    }

    private void number(String key, long value) {
        value(key, shown(Long.toString(value)), () -> copyToClipboard(Long.toString(value)));
    }

    private void delta(String name, long value) {
        rows.add(new Row(
                Skin.Tip.Line.value(Component.literal(name), (value > 0 ? "+" : "") + shown(Long.toString(value))),
                () -> copyToClipboard(Long.toString(value))));
    }

    private void corner(Component label, int x, int z, Metric metric) {
        rows.add(new Row(
                Skin.Tip.Line.value(label, shown(Integer.toString(x)) + ", " + shown(Integer.toString(z))),
                () -> copy(metric)));
    }

    private static double length(List<GridPoint> line) {
        double length = 0;
        for (int i = 1; i < line.size(); i++)
            length += Math.hypot(
                    line.get(i).x() - line.get(i - 1).x(),
                    line.get(i).z() - line.get(i - 1).z());
        return length;
    }

    private static Rect screenRect(MapBridge.Frame frame, List<GridPoint> points) {
        double x1 = Double.MAX_VALUE, y1 = Double.MAX_VALUE, x2 = -Double.MAX_VALUE, y2 = -Double.MAX_VALUE;
        for (GridPoint point : points) {
            x1 = Math.min(x1, frame.screenX(point.x()));
            y1 = Math.min(y1, frame.screenY(point.z()));
            x2 = Math.max(x2, frame.screenX(point.x()));
            y2 = Math.max(y2, frame.screenY(point.z()));
        }
        return screenRect(x1, y1, x2, y2);
    }

    /** Far outside the screen the place only has to stay outside, so it fits a whole number. */
    private static Rect screenRect(double x1, double y1, double x2, double y2) {
        int left = (int) Math.max(-1e6, Math.min(1e6, x1)), top = (int) Math.max(-1e6, Math.min(1e6, y1));
        int right = (int) Math.max(-1e6, Math.min(1e6, x2)), bottom = (int) Math.max(-1e6, Math.min(1e6, y2));
        return new Rect(left, top, Math.max(1, right - left), Math.max(1, bottom - top));
    }

    /** Whether the tooltip takes clicks: while a shape is being drawn they belong to the map under it. */
    private boolean catches() {
        return ui.gesture == null
                && ui.state.phase() != SelectionState.Phase.PREVIEW
                && !(ui.polygonTool.mode && !ui.polygonTool.draft.isEmpty())
                && !(ui.rulerTool.mode && ui.rulerTool.pointB == null);
    }

    boolean over(double x, double y) {
        // A window dragged over a plate that was left there keeps its own clicks.
        return rect != null && catches() && rect.contains(x, y) && !ui.windows.covers(x, y);
    }

    /** The row under the pointer: its index, -1 for the title and -2 for none. */
    private int rowAt(double x, double y) {
        if (!over(x, y)) return -2;
        Skin.Tip tip = tip();
        if (y >= rect.y() + 5 && y < rect.y() + 16) return -1;
        for (int i = 0; i < rows.size(); i++) {
            int top = rect.y() + tip.lineTop(i) - 1;
            if (rows.get(i).line().label() != null && y >= top && y < top + 11) return i;
        }
        return -2;
    }

    /** The middle of the row with the label {@code key}, for the checks; null when there is no such row. */
    Rect rowRect(String key) {
        if (rect == null) return null;
        String label = ui.tr(key).getString();
        for (int i = 0; i < rows.size(); i++) {
            Component name = rows.get(i).line().label();
            if (name != null && name.getString().equals(label))
                return new Rect(rect.x() + 3, rect.y() + tip().lineTop(i) - 1, rect.width() - 6, 11);
        }
        return null;
    }

    /**
     * True when the press was on the tooltip, which then keeps it from the map. A line is copied when the press is let
     * go in place; one that moves drags the plate, and a double press on the title puts it back.
     */
    boolean press(double x, double y, boolean left, boolean twice) {
        if (!over(x, y)) return false;
        if (!left) return true;
        if (twice && rowAt(x, y) == -1 && ui.uiState.places.remove(PLACE) != null) {
            ui.uiState.save();
            return true;
        }
        pressed = true;
        dragged = false;
        pressX = x;
        pressY = y;
        taken = rect;
        return true;
    }

    void drag(double x, double y) {
        if (!pressed || !dragged && Math.hypot(x - pressX, y - pressY) < ExactSelectionController.CLICK_SLOP) return;
        dragged = true;
        rect = onScreen(taken.x() + (int) (x - pressX), taken.y() + (int) (y - pressY), taken.width(), taken.height());
        ui.uiState.places.put(PLACE, new int[] {rect.x(), rect.y()});
    }

    void release(double x, double y) {
        drag(x, y);
        pressed = false;
        if (dragged) {
            ui.uiState.save();
            return;
        }
        int row = rowAt(pressX, pressY);
        if (row == -1 && titleClick != null) titleClick.accept((int) pressX - rect.x() - 6);
        else if (row >= 0 && rows.get(row).click() != null)
            rows.get(row).click().run();
    }

    void render(GuiGraphicsExtractor g, double mouseX, double mouseY) {
        if (rect == null) return;
        int row = rowAt(mouseX, mouseY);
        boolean lit = row == -1 ? titleClick != null : row >= 0 && rows.get(row).click() != null;
        tip().draw(g, ui.mc.font, rect.x(), rect.y(), rect.width(), lit ? row : -2);
    }

    private SelectionBounds copyableBounds() {
        return ui.enabled() && ui.waypointsWindow.pending == null ? ui.state.bounds() : null;
    }

    private void copy(Metric metric) {
        SelectionBounds b = copyableBounds();
        if (b != null) copyMetric(metric, ui.state.geometry(), b);
    }

    void copyMetric(Metric metric, AreaGeometry geometry, SelectionBounds b) {
        boolean exact = ui.autosave.rounding() == ModSettings.Rounding.EXACT;
        copyToClipboard(
                switch (metric) {
                    case CORNER_A ->
                        geometry instanceof RectangleGeometry
                                ? b.x1() + " " + b.z1()
                                : geometry.vertices().stream()
                                        .map(p -> p.x() + " " + p.z())
                                        .collect(Collectors.joining("; "));
                    case CORNER_B -> b.x2() + " " + b.z2();
                    case AREA -> exact ? SelectionTip.formatNumber(geometry.area()) : rounded(geometry.area());
                    case PERIMETER -> exact ? formatLength(geometry.perimeter()) : rounded(geometry.perimeter());
                    case LENGTH -> Long.toString(b.length());
                    case WIDTH -> Long.toString(b.width());
                });
    }

    /** Whole blocks for pasting, rounded as the settings say. */
    String rounded(double value) {
        return ui.autosave.rounded(value);
    }

    /** A whole number without the ".0", and never in the form with an exponent. */
    static String formatNumber(double value) {
        return value == Math.rint(value)
                ? Long.toString((long) value)
                : BigDecimal.valueOf(value).toPlainString();
    }

    static String formatLength(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : String.format(Locale.ROOT, "%.2f", value);
    }

    private static String rounded1(double value) {
        String text = String.format(Locale.ROOT, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    /**
     * A plain number as it is shown: thousands set apart by a space that does not break, the language's decimal mark
     * and a minus sign.
     */
    static String shown(String plain) {
        int start = plain.startsWith("-") ? 1 : 0, dot = plain.indexOf('.');
        String whole = plain.substring(start, dot < 0 ? plain.length() : dot);
        StringBuilder result = new StringBuilder(start == 1 ? "−" : "");
        for (int i = 0; i < whole.length(); i++) {
            if (i > 0 && (whole.length() - i) % 3 == 0) result.append(' ');
            result.append(whole.charAt(i));
        }
        if (dot >= 0)
            result.append(Language.getInstance().getOrDefault("exactselection.decimal_mark", "."))
                    .append(plain, dot + 1, plain.length());
        return result.toString();
    }

    void copyToClipboard(String value) {
        ui.mc.keyboardHandler.setClipboard(value);
        ui.say("copied");
    }
}
