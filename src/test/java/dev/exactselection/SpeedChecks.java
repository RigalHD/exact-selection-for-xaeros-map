package dev.exactselection;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The faster ways answer as the plain ones they replaced. */
final class SpeedChecks {
    private SpeedChecks() {}

    private static void require(boolean good, String what) {
        if (!good) throw new AssertionError(what);
    }

    private static double area(List<ScreenGeometry.Vertex> triangles) {
        double total = 0;
        for (int i = 0; i + 2 < triangles.size(); i += 3)
            total += Math.abs(ScreenGeometry.cross(
                            triangles.get(i).point(),
                            triangles.get(i + 1).point(),
                            triangles.get(i + 2).point()))
                    / 2;
        return total;
    }

    static void checkClipping() {
        List<ScreenGeometry.Point> circle = MinimapAreaOverlay.viewport(50, 50, true);
        List<ScreenGeometry.Point> square = MinimapAreaOverlay.viewport(50, 40, false);
        Random random = new Random(1);
        for (List<ScreenGeometry.Point> corners : List.of(circle, square)) {
            ScreenGeometry.View view = new ScreenGeometry.View(corners);
            for (int t = 0; t < 4000; t++) {
                double spread = t % 2 == 0 ? 60 : 400;
                double[] at = new double[6];
                for (int i = 0; i < 6; i++) at[i] = (random.nextDouble() - 0.5) * spread;
                List<ScreenGeometry.Point> triangle = List.of(
                        new ScreenGeometry.Point(at[0], at[1]),
                        new ScreenGeometry.Point(at[2], at[3]),
                        new ScreenGeometry.Point(at[4], at[5]));
                List<ScreenGeometry.Point> cut = ScreenGeometry.clipPolygon(triangle, corners);
                double expected = 0;
                for (int i = 1; i < cut.size() - 1; i++)
                    expected += Math.abs(ScreenGeometry.cross(cut.get(0), cut.get(i), cut.get(i + 1))) / 2;
                List<ScreenGeometry.Vertex> out = new ArrayList<>();
                ScreenGeometry.fill(view, at, -1, out);
                require(Math.abs(area(out) - expected) < 1e-6, "A triangle is cut differently: " + triangle);

                ScreenGeometry.Point a = triangle.get(0), b = triangle.get(1);
                ScreenGeometry.Point[] segment = ScreenGeometry.clipSegment(a, b, corners);
                List<ScreenGeometry.Vertex> plain = new ArrayList<>(), fast = new ArrayList<>();
                if (segment != null)
                    ScreenGeometry.stroke(segment[0], segment[1], .75, 1, -1, (x, y, z) -> {
                        plain.add(x);
                        plain.add(y);
                        plain.add(z);
                    });
                ScreenGeometry.line(view, a, b, .75, 1, -1, fast);
                require(fast.size() == plain.size() && Math.abs(area(fast) - area(plain)) < 1e-6, "A side differs");
            }
        }
        System.out.println("PASS: the minimap cuts shapes as before");
    }

    static void checkHitRuns() {
        Random random = new Random(2);
        for (int t = 0; t < 300; t++) {
            List<GridPoint> points = new ArrayList<>();
            int n = 3 + random.nextInt(200);
            long x = 0, z = 0;
            for (int i = 0; i < n; i++) {
                x += random.nextInt(21) - 10;
                z += random.nextInt(21) - 10;
                points.add(new GridPoint(x, z));
            }
            HitRuns runs = new HitRuns(points);
            MapBridge.Frame frame =
                    new MapBridge.Frame(null, random.nextInt(40), 0, 1 + random.nextInt(4), 1, 640, 360);
            boolean closed = t % 2 == 0;
            for (int q = 0; q < 200; q++) {
                GridPoint near = points.get(random.nextInt(n));
                double px = frame.screenX(near.x()) + random.nextInt(41) - 20;
                double py = frame.screenY(near.z()) + random.nextInt(41) - 20;
                int vertex = -1, side = -1;
                double best = 64;
                for (int i = 0; i < n; i++) {
                    double dx = frame.screenX(points.get(i).x()) - px,
                            dy = frame.screenY(points.get(i).z()) - py;
                    if (dx * dx + dy * dy <= best) {
                        best = dx * dx + dy * dy;
                        vertex = i;
                    }
                }
                best = 64;
                for (int i = 0; i < (closed ? n : n - 1); i++) {
                    GridPoint a = points.get(i), b = points.get((i + 1) % n);
                    double ax = frame.screenX(a.x()), ay = frame.screenY(a.z());
                    double dx = frame.screenX(b.x()) - ax, dy = frame.screenY(b.z()) - ay;
                    double length = dx * dx + dy * dy;
                    if (length == 0) continue;
                    double s = Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / length));
                    double ex = px - ax - s * dx, ey = py - ay - s * dy;
                    if (ex * ex + ey * ey <= best) {
                        best = ex * ex + ey * ey;
                        side = i;
                    }
                }
                require(runs.vertex(frame::screenX, frame::screenY, px, py, 8) == vertex, "Another vertex is hit");
                require(runs.side(frame::screenX, frame::screenY, px, py, 8, closed) == side, "Another side is hit");
            }
        }
        System.out.println("PASS: runs of a contour hit what all of it did");
    }

    /** What a polygon was refused for by comparing every side with every other, or null. */
    private static String refusal(List<GridPoint> points) {
        int n = points.size();
        for (int i = 0; i < n; i++) {
            if (points.get(i).equals(points.get((i + 1) % n))) return "Polygon has a zero-length edge";
            for (int j = i + 1; j < n; j++) if (points.get(i).equals(points.get(j))) return "Polygon repeats a vertex";
        }
        long twice = 0;
        for (int i = 0; i < n; i++)
            twice += points.get(i).x() * points.get((i + 1) % n).z()
                    - points.get((i + 1) % n).x() * points.get(i).z();
        if (twice == 0) return "Polygon has zero area";
        for (int i = 0; i < n; i++) {
            GridPoint a = points.get((i + n - 1) % n), b = points.get(i), c = points.get((i + 1) % n);
            if (side(a, b, c) == 0 && (!between(a.x(), b.x(), c.x()) || !between(a.z(), b.z(), c.z())))
                return "Polygon overlaps itself at an adjacent edge";
        }
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                if (j == (i + 1) % n || i == (j + 1) % n) continue;
                GridPoint a = points.get(i), b = points.get((i + 1) % n);
                GridPoint c = points.get(j), d = points.get((j + 1) % n);
                long abC = side(a, b, c), abD = side(a, b, d), cdA = side(c, d, a), cdB = side(c, d, b);
                if (abC * abD < 0 && cdA * cdB < 0
                        || abC == 0 && on(a, c, b)
                        || abD == 0 && on(a, d, b)
                        || cdA == 0 && on(c, a, d)
                        || cdB == 0 && on(c, b, d)) return "Polygon edges intersect or touch";
            }
        return null;
    }

    private static long side(GridPoint a, GridPoint b, GridPoint c) {
        return Long.signum((b.x() - a.x()) * (c.z() - a.z()) - (b.z() - a.z()) * (c.x() - a.x()));
    }

    private static boolean between(long a, long b, long c) {
        return b >= Math.min(a, c) && b <= Math.max(a, c);
    }

    private static boolean on(GridPoint a, GridPoint p, GridPoint b) {
        return between(a.x(), p.x(), b.x()) && between(a.z(), p.z(), b.z());
    }

    /** Level ground is given back, and a mask grown, block for block as by passes over the whole square. */
    static void checkFillPasses() throws Exception {
        var giveBack = BrushFill.class.getDeclaredMethod("giveBack");
        var grown = BrushFill.class.getDeclaredMethod("grown", boolean[].class);
        var build = BrushFill.class.getDeclaredConstructor(BrushMap.class);
        giveBack.setAccessible(true);
        grown.setAccessible(true);
        build.setAccessible(true);
        Random random = new Random(4);
        for (int t = 0; t < 400; t++) {
            int width = 2 + random.nextInt(40), length = 2 + random.nextInt(40);
            BrushMap map = new BrushMap(0, 0, width, length);
            for (int i = 0; i < map.kind.length; i++) {
                map.kind[i] = random.nextInt(8) == 0 ? BrushMap.WATER : BrushMap.LAND;
                map.height[i] = (short) (random.nextInt(10) == 0 ? 3 + random.nextInt(3) : random.nextInt(2));
            }
            BrushFill fill = build.newInstance(map);
            boolean[] some = new boolean[map.kind.length];
            for (int i = 0; i < some.length; i++) some[i] = random.nextInt(30) == 0;
            System.arraycopy(some, 0, fill.mask, 0, some.length);
            boolean[] plain = some.clone();
            for (int step = 0; step < 6; step++) {
                boolean[] before = plain.clone();
                for (int i = 0; i < plain.length; i++) {
                    if (!before[i]) continue;
                    for (int side = 0; side < 4; side++) {
                        int j = map.neighbour(i, i % width, side);
                        if (j >= 0 && map.kind[j] == BrushMap.LAND && Math.abs(map.height[j] - map.height[i]) <= 1)
                            plain[j] = true;
                    }
                }
            }
            giveBack.invoke(fill);
            require(java.util.Arrays.equals(plain, fill.mask), "Level ground is given back differently");

            boolean[] near = (boolean[]) grown.invoke(fill, (Object) some);
            for (int i = 0; i < near.length; i++) {
                boolean expected = false;
                for (int j = 0; j < some.length; j++)
                    expected |= some[j] && Math.abs(i % width - j % width) <= 4 && Math.abs(i / width - j / width) <= 4;
                require(near[i] == expected, "A mask grows differently at " + i);
            }
        }
        System.out.println("PASS: the faster passes of the brush cover the same blocks");
    }

    static void checkPolygons() {
        Random random = new Random(3);
        int accepted = 0, crossing = 0;
        for (int t = 0; t < 200000; t++) {
            int n = 3 + random.nextInt(7), span = 2 + random.nextInt(8);
            List<GridPoint> points = new ArrayList<>();
            for (int i = 0; i < n; i++) points.add(new GridPoint(random.nextInt(span) - 3, random.nextInt(span) - 3));
            String expected = refusal(points), got = null;
            try {
                new PolygonGeometry(points);
            } catch (IllegalArgumentException e) {
                got = e.getMessage();
            }
            require(java.util.Objects.equals(expected, got), points + ": " + expected + " became " + got);
            if (got == null) accepted++;
            else if (got.contains("intersect")) crossing++;
        }
        require(accepted > 1000 && crossing > 1000, "The cases do not try both: " + accepted + " " + crossing);

        PolygonGeometry shape = new PolygonGeometry(List.of(
                new GridPoint(0, 0),
                new GridPoint(10, 0),
                new GridPoint(10, 10),
                new GridPoint(5, 3),
                new GridPoint(0, 10)));
        List<List<GridPoint>> before = shape.triangulate();
        PolygonGeometry moved = (PolygonGeometry) shape.translated(7, -4);
        PolygonGeometry built = new PolygonGeometry(moved.vertices());
        require(
                moved.equals(built)
                        && moved.bounds().equals(built.bounds())
                        && moved.triangulate().equals(built.triangulate())
                        && moved.triangulate().size() == before.size(),
                "A moved polygon is not the one built there");
        System.out.println("PASS: polygons are accepted, refused and moved as before");
    }
}
