package dev.exactselection;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

/** Turns the blocks under the brush into a contour an area can have: few vertices, no side crossing another. */
final class BrushOutline {
    private static final int BUCKET = 8;
    /** Cutting covered blocks off is so many times worse than taking the same area of others in. */
    private static final long INWARD = 1000;

    /** A corner that may go, with what that costs: the doubled area it changes, more when covered blocks are lost. */
    private record Corner(long area, int index, int version) implements Comparable<Corner> {
        @Override
        public int compareTo(Corner other) {
            return area != other.area ? Long.compare(area, other.area) : Integer.compare(index, other.index);
        }
    }

    private final int[] xs, zs, before, after, version;
    private final boolean[] gone;
    private final int[] bucketStart, bucketItems;
    private final int minX, minZ, columns, rows;
    private int left;

    private BrushOutline(List<int[]> corners) {
        int n = left = corners.size();
        xs = new int[n];
        zs = new int[n];
        before = new int[n];
        after = new int[n];
        version = new int[n];
        gone = new boolean[n];
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            xs[i] = corners.get(i)[0];
            zs[i] = corners.get(i)[1];
            before[i] = (i + n - 1) % n;
            after[i] = (i + 1) % n;
            x0 = Math.min(x0, xs[i]);
            z0 = Math.min(z0, zs[i]);
            x1 = Math.max(x1, xs[i]);
            z1 = Math.max(z1, zs[i]);
        }
        minX = x0;
        minZ = z0;
        columns = (x1 - x0) / BUCKET + 1;
        rows = (z1 - z0) / BUCKET + 1;
        bucketStart = new int[columns * rows + 1];
        for (int i = 0; i < n; i++) bucketStart[bucket(xs[i], zs[i]) + 1]++;
        for (int i = 0; i < columns * rows; i++) bucketStart[i + 1] += bucketStart[i];
        int[] next = bucketStart.clone();
        bucketItems = new int[n];
        for (int i = 0; i < n; i++) bucketItems[next[bucket(xs[i], zs[i])]++] = i;
    }

    /**
     * The contour of a click in world coordinates, along the edges of the blocks. Only a shape with more corners than
     * an area may have is made simpler, outwards, so that it keeps every covered block; null when it cannot be.
     */
    static PolygonGeometry of(BrushMap map, BrushFill fill) {
        List<int[]> corners = trace(map, fill.mask);
        if (corners.size() < 4) return null;
        BrushOutline outline = new BrushOutline(corners);
        outline.simplify(PolygonGeometry.MAX_VERTICES);
        if (outline.left > PolygonGeometry.MAX_VERTICES) return null;
        List<GridPoint> points = new ArrayList<>(outline.left);
        for (int i = 0; i < outline.xs.length; i++)
            if (!outline.gone[i]) points.add(new GridPoint(outline.xs[i], outline.zs[i]));
        return new PolygonGeometry(points);
    }

    /** Walks around the covered blocks with them on the right and notes every turn. */
    private static List<int[]> trace(BrushMap map, boolean[] mask) {
        int start = 0;
        while (start < mask.length && !mask[start]) start++;
        List<int[]> corners = new ArrayList<>();
        if (start == mask.length) return corners;
        int x = start % map.width, z = start / map.width, startX = x, startZ = z;
        // East, south, west, north.
        int[] dx = {1, 0, -1, 0}, dz = {0, 1, 0, -1};
        int way = 0;
        do {
            x += dx[way];
            z += dz[way];
            boolean ahead = covered(map, mask, x, z, way, false), beside = covered(map, mask, x, z, way, true);
            int turned = ahead ? (way + 3) % 4 : beside ? way : (way + 1) % 4;
            if (turned != way) corners.add(new int[] {map.x0 + x, map.z0 + z});
            way = turned;
        } while (x != startX || z != startZ);
        return corners;
    }

    /** Whether the block ahead of the corner {@code x, z} is covered, on the walker's right or on the left. */
    private static boolean covered(BrushMap map, boolean[] mask, int x, int z, int way, boolean right) {
        int bx = way == 0 ? x : way == 2 ? x - 1 : (way == 1) == right ? x - 1 : x;
        int bz = way == 1 ? z : way == 3 ? z - 1 : (way == 0) == right ? z : z - 1;
        return bx >= 0 && bz >= 0 && bx < map.width && bz < map.length && mask[bz * map.width + bx];
    }

    private void simplify(int limit) {
        PriorityQueue<Corner> queue = new PriorityQueue<>();
        for (int i = 0; i < xs.length; i++) queue.add(corner(i));
        // Corners that could not go yet; a neighbour's leaving may free them.
        List<Integer> stuck = new ArrayList<>();
        boolean freed = false;
        while (left > 4) {
            Corner next = queue.poll();
            if (next == null) {
                if (!freed || left <= limit) return;
                for (int i : stuck) if (!gone[i]) queue.add(corner(i));
                stuck.clear();
                freed = false;
                continue;
            }
            int b = next.index;
            if (gone[b] || next.version != version[b]) continue;
            if (left <= limit && next.area > 0) return;
            int a = before[b], c = after[b];
            if (next.area != 0 && occupied(a, b, c)) {
                stuck.add(b);
                continue;
            }
            gone[b] = freed = true;
            left--;
            after[a] = c;
            before[c] = a;
            version[a]++;
            version[c]++;
            queue.add(corner(a));
            queue.add(corner(c));
        }
    }

    private Corner corner(int i) {
        long turn = cross(before[i], i, after[i]);
        return new Corner(turn > 0 ? turn * INWARD : -turn, i, version[i]);
    }

    private long cross(int a, int b, int c) {
        return (long) (xs[b] - xs[a]) * (zs[c] - zs[a]) - (long) (zs[b] - zs[a]) * (xs[c] - xs[a]);
    }

    private int bucket(int x, int z) {
        return (z - minZ) / BUCKET * columns + (x - minX) / BUCKET;
    }

    /** Whether another corner lies in the triangle: then the side that would replace {@code b} crosses the contour. */
    private boolean occupied(int a, int b, int c) {
        int x0 = Math.min(xs[a], Math.min(xs[b], xs[c])), x1 = Math.max(xs[a], Math.max(xs[b], xs[c]));
        int z0 = Math.min(zs[a], Math.min(zs[b], zs[c])), z1 = Math.max(zs[a], Math.max(zs[b], zs[c]));
        for (int row = (z0 - minZ) / BUCKET; row <= (z1 - minZ) / BUCKET; row++)
            for (int column = (x0 - minX) / BUCKET; column <= (x1 - minX) / BUCKET; column++) {
                int at = row * columns + column;
                for (int k = bucketStart[at]; k < bucketStart[at + 1]; k++) {
                    int p = bucketItems[k];
                    if (gone[p] || p == a || p == b || p == c) continue;
                    long ab = cross(a, b, p), bc = cross(b, c, p), ca = cross(c, a, p);
                    if (ab >= 0 && bc >= 0 && ca >= 0 || ab <= 0 && bc <= 0 && ca <= 0) return true;
                }
            }
        return false;
    }
}
