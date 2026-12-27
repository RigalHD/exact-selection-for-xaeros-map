package dev.exactselection;

import java.util.function.IntPredicate;

/**
 * What a click of the brush covers. On water: the water joined to it. On a slope: the whole slope with what it
 * surrounds, down to where the ground levels out. On level ground: the ground up to a steep slope. Water always stops
 * the land.
 */
final class BrushFill {
    /** How wide a click on land reaches: the usual, and all land up to the water. */
    static final int USUAL = 50, UP_TO_WATER = 100;

    /** Ground at least this steep is a slope; level ground ends where it gets steeper than {@link #STEEP}. */
    private static final float SLOPE = .7f, STEEP = 2;
    /** Averaging makes the ground by a wall look steep: so many level blocks are given back there. */
    private static final int BY_WALL = 6;

    /** Islands and gaps smaller than this are not worth telling about. */
    private static final int NOTABLE = 16;

    /** The covered blocks, places as in the map. */
    final boolean[] mask;
    /** How many blocks are covered, islands included. */
    int count;
    /** How many larger islands or lakes the outline takes in, since an area has no holes. */
    int islands;
    /** The click ran into the edge of the square, or into blocks that were never mapped. */
    boolean cut, unexplored;

    private final BrushMap map;

    private BrushFill(BrushMap map) {
        this.map = map;
        mask = new boolean[map.kind.length];
    }

    /** The click from a world block; null when it is outside the square or was never mapped. */
    static BrushFill from(BrushMap map, int x, int z, int reach) {
        int seed = map.index(x, z);
        if (seed < 0 || map.kind[seed] == BrushMap.UNKNOWN) return null;
        BrushFill fill = new BrushFill(map);
        if (map.kind[seed] == BrushMap.WATER || reach >= UP_TO_WATER) fill.spread(seed, i -> true);
        else fill.land(seed, reach);
        if (map.kind[seed] == BrushMap.LAND) fill.smooth(seed);
        fill.close(seed);
        return fill;
    }

    private void land(int seed, int reach) {
        float[] steep = map.steepness();
        float here = steep[seed], wider = (float) Math.pow(2, (reach - USUAL) / 25.);
        // Asked for less, the brush also takes a fainter slope for one.
        if (here >= SLOPE * Math.min(1, wider)) {
            float least = Math.min(here, Math.min(STEEP, here / 2) / wider);
            spread(seed, i -> steep[i] >= least);
        } else {
            float most = Math.max(here, STEEP * wider);
            spread(seed, i -> steep[i] <= most);
            giveBack();
        }
    }

    private void spread(int seed, IntPredicate alike) {
        int[] queue = new int[mask.length];
        int tail = 0;
        queue[tail++] = seed;
        mask[seed] = true;
        for (int head = 0; head < tail; head++) {
            int i = queue[head], x = i % map.width;
            for (int side = 0; side < 4; side++) {
                int j = map.neighbour(i, x, side);
                if (j < 0) cut = true;
                else if (map.kind[j] == BrushMap.UNKNOWN) unexplored = true;
                else if (!mask[j] && map.kind[j] == map.kind[seed] && alike.test(j)) {
                    mask[j] = true;
                    queue[tail++] = j;
                }
            }
        }
    }

    private void giveBack() {
        for (int step = 0; step < BY_WALL; step++) {
            boolean[] before = mask.clone();
            for (int i = 0; i < mask.length; i++) {
                if (!before[i]) continue;
                for (int side = 0; side < 4; side++) {
                    int j = map.neighbour(i, i % map.width, side);
                    if (j >= 0 && map.kind[j] == BrushMap.LAND && Math.abs(map.height[j] - map.height[i]) <= 1)
                        mask[j] = true;
                }
            }
        }
    }

    /** Takes off single blocks sticking out and fills single notches: each block goes with most of its neighbours. */
    private void smooth(int seed) {
        boolean[] before = mask.clone();
        int w = map.width;
        for (int i = 0; i < mask.length; i++) {
            if (map.onEdge(i) || i == seed) continue;
            int around = 0;
            for (int dz = -w; dz <= w; dz += w) for (int dx = -1; dx <= 1; dx++) if (before[i + dz + dx]) around++;
            mask[i] = around >= 5;
        }
    }

    private boolean[] component(boolean[] of, int seed) {
        boolean[] found = new boolean[of.length];
        if (!of[seed]) return found;
        int[] queue = new int[of.length];
        int tail = 0;
        queue[tail++] = seed;
        found[seed] = true;
        for (int head = 0; head < tail; head++) {
            int i = queue[head], x = i % map.width;
            for (int side = 0; side < 4; side++) {
                int j = map.neighbour(i, x, side);
                if (j >= 0 && of[j] && !found[j]) {
                    found[j] = true;
                    queue[tail++] = j;
                }
            }
        }
        return found;
    }

    /** Leaves one piece without holes and without places where it touches itself at a corner. */
    private void close(int seed) {
        System.arraycopy(component(mask, seed), 0, mask, 0, mask.length);
        islands = 0;
        boolean first = true;
        do {
            int filled = fillHoles(map.kind[seed]);
            if (first) islands = filled;
            first = false;
        } while (joinCorners());
        count = 0;
        for (boolean covered : mask) if (covered) count++;
    }

    /** Fills what is walled in and returns how many notable islands in water, or lakes on land, that took in. */
    private int fillHoles(byte own) {
        boolean[] seen = mask.clone();
        int[] queue = new int[mask.length];
        int notable = 0;
        // The outside first, from every free block on the edge.
        int tail = 0;
        for (int i = 0; i < mask.length; i++)
            if (!seen[i] && map.onEdge(i)) {
                seen[i] = true;
                queue[tail++] = i;
            }
        flood(seen, queue, tail);
        for (int i = 0; i < mask.length; i++) {
            if (seen[i]) continue;
            seen[i] = true;
            queue[0] = i;
            int size = flood(seen, queue, 1);
            int other = 0;
            for (int k = 0; k < size; k++) {
                mask[queue[k]] = true;
                byte kind = map.kind[queue[k]];
                if (kind != own && kind != BrushMap.UNKNOWN) other++;
            }
            if (other >= NOTABLE) notable++;
        }
        return notable;
    }

    private int flood(boolean[] seen, int[] queue, int tail) {
        for (int head = 0; head < tail; head++) {
            int i = queue[head], x = i % map.width;
            for (int side = 0; side < 4; side++) {
                int j = map.neighbour(i, x, side);
                if (j >= 0 && !seen[j]) {
                    seen[j] = true;
                    queue[tail++] = j;
                }
            }
        }
        return tail;
    }

    /** Where two covered blocks meet only at a corner, covers a third one; true when there was such a place. */
    private boolean joinCorners() {
        boolean changed = false;
        int w = map.width;
        for (int i = 0; i + w + 1 < mask.length; i++) {
            if (i % w == w - 1) continue;
            boolean a = mask[i], b = mask[i + 1], c = mask[i + w], d = mask[i + w + 1];
            if (a == d && b == c && a != b) {
                if (a) mask[i + 1] = true;
                else mask[i] = true;
                changed = true;
            }
        }
        return changed;
    }
}
