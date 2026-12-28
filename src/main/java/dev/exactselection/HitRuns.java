package dev.exactselection;

import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * The vertices and sides of one shape in short runs, each with its box. A point is measured only against the runs it
 * is near, which answers as measuring all of them would: neighbours along a contour lie near each other.
 */
final class HitRuns {
    private static final int RUN = 32;

    private final List<GridPoint> vertices;
    /** Of each run, with the sides that start in it: the least x and z and the greatest. */
    private final long[] boxes;

    HitRuns(List<GridPoint> vertices) {
        this.vertices = vertices;
        int n = vertices.size();
        boxes = new long[(n + RUN - 1) / RUN * 4];
        for (int from = 0, run = 0; from < n; from += RUN, run += 4) {
            long west = Long.MAX_VALUE, north = Long.MAX_VALUE, east = Long.MIN_VALUE, south = Long.MIN_VALUE;
            for (int i = from; i <= Math.min(from + RUN, n); i++) {
                GridPoint p = vertices.get(i % n);
                west = Math.min(west, p.x());
                north = Math.min(north, p.z());
                east = Math.max(east, p.x());
                south = Math.max(south, p.z());
            }
            boxes[run] = west;
            boxes[run + 1] = north;
            boxes[run + 2] = east;
            boxes[run + 3] = south;
        }
    }

    /**
     * The vertex nearest to {@code x, y} on screen and no farther than {@code radius}, the later of equals; -1 for
     * none. {@code sx} and {@code sy} take world coordinates to the screen and grow with them.
     */
    int vertex(DoubleUnaryOperator sx, DoubleUnaryOperator sy, double x, double y, double radius) {
        int nearest = -1;
        double distance = radius * radius;
        for (int from = 0; from < vertices.size(); from += RUN) {
            if (!near(from, sx, sy, x, y, radius)) continue;
            for (int i = from; i < Math.min(from + RUN, vertices.size()); i++) {
                GridPoint point = vertices.get(i);
                double dx = sx.applyAsDouble(point.x()) - x, dy = sy.applyAsDouble(point.z()) - y;
                double candidate = dx * dx + dy * dy;
                if (candidate <= distance) {
                    nearest = i;
                    distance = candidate;
                }
            }
        }
        return nearest;
    }

    /** The side nearest to the point, by the vertex it starts at; the last vertex of an open line starts none. */
    int side(DoubleUnaryOperator sx, DoubleUnaryOperator sy, double x, double y, double radius, boolean closed) {
        int nearest = -1;
        double distance = radius * radius;
        int sides = closed ? vertices.size() : vertices.size() - 1;
        for (int from = 0; from < sides; from += RUN) {
            if (!near(from, sx, sy, x, y, radius)) continue;
            for (int i = from; i < Math.min(from + RUN, sides); i++) {
                GridPoint a = vertices.get(i), b = vertices.get((i + 1) % vertices.size());
                double ax = sx.applyAsDouble(a.x()), ay = sy.applyAsDouble(a.z());
                double dx = sx.applyAsDouble(b.x()) - ax, dy = sy.applyAsDouble(b.z()) - ay;
                double length = dx * dx + dy * dy;
                if (length == 0) continue;
                double t = Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / length));
                double ex = x - ax - t * dx, ey = y - ay - t * dy;
                double candidate = ex * ex + ey * ey;
                if (candidate <= distance) {
                    nearest = i;
                    distance = candidate;
                }
            }
        }
        return nearest;
    }

    private boolean near(int from, DoubleUnaryOperator sx, DoubleUnaryOperator sy, double x, double y, double radius) {
        int run = from / RUN * 4;
        return x >= sx.applyAsDouble(boxes[run]) - radius
                && y >= sy.applyAsDouble(boxes[run + 1]) - radius
                && x <= sx.applyAsDouble(boxes[run + 2]) + radius
                && y <= sy.applyAsDouble(boxes[run + 3]) + radius;
    }
}
