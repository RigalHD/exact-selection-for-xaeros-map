package dev.exactselection;

import java.util.ArrayList;
import java.util.List;

/** Clipping and smoothed lines in screen space, shared by the world map and the minimap. */
final class ScreenGeometry {
    record Point(double x, double y) {}

    record Vertex(Point point, int color) {}

    @FunctionalInterface
    interface Triangles {
        void add(Vertex a, Vertex b, Vertex c);
    }

    private ScreenGeometry() {}

    /**
     * A convex view to draw into, prepared once. Most triangles and sides of a large shape lie wholly inside it or
     * wholly outside, which its box and the circle inside it tell without cutting anything.
     */
    static final class View {
        final List<Point> corners;
        private final double orientation, minX, minY, maxX, maxY, middleX, middleY;
        /** The square of the radius of a circle about the middle that lies inside; 0 when the view is its box. */
        private final double inner;

        View(List<Point> corners) {
            this.corners = corners;
            orientation = signedArea(corners) >= 0 ? 1 : -1;
            double x0 = Double.POSITIVE_INFINITY, y0 = x0, x1 = Double.NEGATIVE_INFINITY, y1 = x1, x = 0, y = 0;
            boolean box = corners.size() == 4;
            for (int i = 0; i < corners.size(); i++) {
                Point a = corners.get(i), b = corners.get((i + 1) % corners.size());
                box &= a.x == b.x || a.y == b.y;
                x0 = Math.min(x0, a.x);
                y0 = Math.min(y0, a.y);
                x1 = Math.max(x1, a.x);
                y1 = Math.max(y1, a.y);
                x += a.x / corners.size();
                y += a.y / corners.size();
            }
            minX = x0;
            minY = y0;
            maxX = x1;
            maxY = y1;
            middleX = x;
            middleY = y;
            double radius = Double.POSITIVE_INFINITY;
            for (int i = 0; !box && i < corners.size(); i++) {
                Point a = corners.get(i), b = corners.get((i + 1) % corners.size());
                double side = Math.hypot(b.x - a.x, b.y - a.y);
                if (side > 0) radius = Math.min(radius, Math.abs(cross(a, b, new Point(x, y))) / side);
            }
            inner = box ? 0 : radius * radius;
        }

        /** Whether the point is surely in the view. */
        boolean holds(double x, double y) {
            if (inner == 0) return x >= minX && x <= maxX && y >= minY && y <= maxY;
            double dx = x - middleX, dy = y - middleY;
            return dx * dx + dy * dy <= inner;
        }

        /** Whether the box from {@code x0, y0} to {@code x1, y1} surely has no part in the view. */
        boolean misses(double x0, double y0, double x1, double y1) {
            return x1 < minX || x0 > maxX || y1 < minY || y0 > maxY;
        }
    }

    /** Adds the part in the view of the triangle whose corners are in {@code at}, x and y in turn. */
    static void fill(View view, double[] at, int color, List<Vertex> out) {
        if (view.holds(at[0], at[1]) && view.holds(at[2], at[3]) && view.holds(at[4], at[5])) {
            for (int i = 0; i < 6; i += 2) out.add(new Vertex(new Point(at[i], at[i + 1]), color));
            return;
        }
        if (view.misses(
                Math.min(at[0], Math.min(at[2], at[4])),
                Math.min(at[1], Math.min(at[3], at[5])),
                Math.max(at[0], Math.max(at[2], at[4])),
                Math.max(at[1], Math.max(at[3], at[5])))) return;
        List<Point> clipped = clipPolygon(
                List.of(new Point(at[0], at[1]), new Point(at[2], at[3]), new Point(at[4], at[5])),
                view.corners,
                view.orientation);
        for (int i = 1; i < clipped.size() - 1; i++) {
            out.add(new Vertex(clipped.get(0), color));
            out.add(new Vertex(clipped.get(i), color));
            out.add(new Vertex(clipped.get(i + 1), color));
        }
    }

    /** Adds the part in the view of a smoothed line, as {@link #stroke} draws it. */
    static void line(View view, Point start, Point end, double half, double fringe, int color, List<Vertex> out) {
        if (!view.holds(start.x, start.y) || !view.holds(end.x, end.y)) {
            if (view.misses(
                    Math.min(start.x, end.x),
                    Math.min(start.y, end.y),
                    Math.max(start.x, end.x),
                    Math.max(start.y, end.y))) return;
            Point[] clipped = clipSegment(start, end, view.corners, view.orientation);
            if (clipped == null) return;
            start = clipped[0];
            end = clipped[1];
        }
        stroke(start, end, half, fringe, color, (a, b, c) -> {
            out.add(a);
            out.add(b);
            out.add(c);
        });
    }

    /** The part of {@code subject} inside the convex polygon {@code clip}, which may wind either way. */
    static List<Point> clipPolygon(List<Point> subject, List<Point> clip) {
        return clipPolygon(subject, clip, signedArea(clip) >= 0 ? 1 : -1);
    }

    private static List<Point> clipPolygon(List<Point> subject, List<Point> clip, double orientation) {
        List<Point> output = new ArrayList<>(subject);
        for (int i = 0; i < clip.size() && !output.isEmpty(); i++) {
            Point a = clip.get(i), b = clip.get((i + 1) % clip.size());
            // A side that the whole shape is within leaves it as it is.
            if (within(output, a, b, orientation)) continue;
            List<Point> input = output;
            output = new ArrayList<>();
            Point previous = input.get(input.size() - 1);
            double previousDistance = orientation * cross(a, b, previous);
            for (Point current : input) {
                double currentDistance = orientation * cross(a, b, current);
                boolean previousInside = previousDistance >= -1.0E-7;
                boolean currentInside = currentDistance >= -1.0E-7;
                if (currentInside != previousInside)
                    output.add(interpolate(previous, current, previousDistance / (previousDistance - currentDistance)));
                if (currentInside) output.add(current);
                previous = current;
                previousDistance = currentDistance;
            }
        }
        return output;
    }

    private static boolean within(List<Point> points, Point a, Point b, double orientation) {
        for (Point point : points) if (orientation * cross(a, b, point) < -1.0E-7) return false;
        return true;
    }

    /** The part of a segment inside the convex polygon {@code clip}, or null when none is. */
    static Point[] clipSegment(Point start, Point end, List<Point> clip) {
        return clipSegment(start, end, clip, signedArea(clip) >= 0 ? 1 : -1);
    }

    private static Point[] clipSegment(Point start, Point end, List<Point> clip, double orientation) {
        double startT = 0, endT = 1;
        for (int i = 0; i < clip.size(); i++) {
            Point a = clip.get(i), b = clip.get((i + 1) % clip.size());
            double d0 = orientation * cross(a, b, start);
            double d1 = orientation * cross(a, b, end);
            if (d0 < 0 && d1 < 0) return null;
            if (d0 < 0 || d1 < 0) {
                double t = d0 / (d0 - d1);
                if (d0 < 0) startT = Math.max(startT, t);
                else endT = Math.min(endT, t);
            }
        }
        if (startT > endT) return null;
        return new Point[] {interpolate(start, end, startT), interpolate(start, end, endT)};
    }

    /**
     * A segment {@code 2 * half} wide whose sides fade to transparent over {@code fringe}, so a diagonal side is
     * smooth instead of stepped; the solid core is narrower by the fringe so the line keeps its weight.
     */
    static void stroke(Point start, Point end, double half, double fringe, int color, Triangles out) {
        double dx = end.x() - start.x(), dy = end.y() - start.y();
        double length = Math.hypot(dx, dy);
        if (length < 0.01) return;
        double nx = -dy / length, ny = dx / length;
        double core = Math.max(0, half - fringe / 2), outer = core + fringe;
        int clear = color & 0x00FFFFFF;
        band(start, end, nx, ny, -core, core, color, color, out);
        band(start, end, nx, ny, core, outer, color, clear, out);
        band(start, end, nx, ny, -outer, -core, clear, color, out);
    }

    /** The part of a segment between offsets {@code from} and {@code to} along its normal, colored across it. */
    private static void band(
            Point start,
            Point end,
            double nx,
            double ny,
            double from,
            double to,
            int fromColor,
            int toColor,
            Triangles out) {
        Vertex a = new Vertex(new Point(start.x() + nx * from, start.y() + ny * from), fromColor);
        Vertex b = new Vertex(new Point(start.x() + nx * to, start.y() + ny * to), toColor);
        Vertex c = new Vertex(new Point(end.x() + nx * to, end.y() + ny * to), toColor);
        Vertex d = new Vertex(new Point(end.x() + nx * from, end.y() + ny * from), fromColor);
        out.add(a, b, c);
        out.add(a, c, d);
    }

    static double cross(Point a, Point b, Point p) {
        return (b.x() - a.x()) * (p.y() - a.y()) - (b.y() - a.y()) * (p.x() - a.x());
    }

    private static Point interpolate(Point a, Point b, double t) {
        return new Point(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t);
    }

    private static double signedArea(List<Point> polygon) {
        double area = 0;
        for (int i = 0; i < polygon.size(); i++) {
            Point a = polygon.get(i), b = polygon.get((i + 1) % polygon.size());
            area += a.x() * b.y() - b.x() * a.y();
        }
        return area / 2.0;
    }
}
