package dev.exactselection;

import java.util.Arrays;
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
    /** A slope that gives less than this is a bump on level ground, not a hill. */
    private static final int HILL = 600;
    /** Land with water on both sides is a bridge when it is no wider than twice this. */
    private static final int BRIDGE = 4;
    /** Land behind a bridge that is smaller than this stays with the rest. */
    private static final int ACROSS = 200;
    /** Averaging makes the ground by a wall look steep: so many level blocks are given back there. */
    private static final int BY_WALL = 6;

    /** Land left beside the covered blocks that is no more than one part in so many of them is taken too. */
    private static final int SCRAP = 50;

    /** Islands and gaps smaller than this are not worth telling about. */
    private static final int NOTABLE = 16;

    /** The covered blocks, places as in the map. */
    final boolean[] mask;
    /** How many blocks are covered, islands included. */
    int count;
    /** How many larger islands or lakes the outline takes in, since an area has no holes. */
    int islands;
    /** The sides of the square, west, east, north and south, that the click ran into. */
    final boolean[] cut = new boolean[4];
    /** The click ran into blocks that were never mapped. */
    boolean unexplored;

    private final BrushMap map;

    private BrushFill(BrushMap map) {
        this.map = map;
        mask = new boolean[map.kind.length];
    }

    /** Whether the click ran into any side of the square. */
    boolean cut() {
        return cut[0] || cut[1] || cut[2] || cut[3];
    }

    /** The click from a world block; null when it is outside the square or was never mapped. */
    static BrushFill from(BrushMap map, int x, int z, int reach) {
        int seed = map.index(x, z);
        if (seed < 0 || map.kind[seed] == BrushMap.UNKNOWN) return null;
        BrushFill fill = new BrushFill(map);
        if (map.kind[seed] == BrushMap.WATER || reach >= UP_TO_WATER) fill.spread(seed, i -> true);
        else fill.land(seed, reach);
        if (map.kind[seed] == BrushMap.LAND) {
            fill.takeScraps();
            fill.leaveBridges(seed);
            fill.smooth(seed);
        }
        fill.close(seed);
        fill.lookAround();
        return fill;
    }

    private void land(int seed, int reach) {
        float[] steep = map.steepness();
        float here = steep[seed], wider = (float) Math.pow(2, (reach - USUAL) / 25.);
        // Asked for less, the brush also takes a fainter slope for one, and asked for more, only a steeper one.
        if (here >= SLOPE * wider) {
            float least = Math.min(here, Math.min(STEEP, here / 2) / wider);
            if (spread(seed, i -> steep[i] >= least) >= HILL * Math.min(1, wider)) return;
            Arrays.fill(mask, false);
        }
        float most = Math.max(here, STEEP * wider);
        spread(seed, i -> steep[i] <= most);
        giveBack();
    }

    /** Covers what is joined to the seed and alike, and returns how many blocks that is. */
    private int spread(int seed, IntPredicate alike) {
        int[] queue = new int[mask.length];
        int tail = 0;
        queue[tail++] = seed;
        mask[seed] = true;
        for (int head = 0; head < tail; head++) {
            int i = queue[head], x = i % map.width;
            for (int side = 0; side < 4; side++) {
                int j = map.neighbour(i, x, side);
                if (j >= 0 && !mask[j] && map.kind[j] == map.kind[seed] && alike.test(j)) {
                    mask[j] = true;
                    queue[tail++] = j;
                }
            }
        }
        return tail;
    }

    /** Tells whether the covered blocks reach the edge of the square or unmapped ones. */
    private void lookAround() {
        for (int i = 0; i < mask.length; i++) {
            if (!mask[i]) continue;
            for (int side = 0; side < 4; side++) {
                int j = map.neighbour(i, i % map.width, side);
                if (j < 0) cut[side] = true;
                else if (map.kind[j] == BrushMap.UNKNOWN) unexplored = true;
            }
        }
    }

    /**
     * Gives up the bridges and the land behind them. The land more than {@link #BRIDGE} blocks from water falls into
     * pieces; what joins the clicked piece to another large one only by a strip near water is a bridge.
     */
    private void leaveBridges(int seed) {
        boolean[] wet = new boolean[mask.length];
        for (int i = 0; i < wet.length; i++) wet[i] = map.kind[i] == BrushMap.WATER;
        boolean[] near = grown(wet), inner = mask.clone();
        for (int i = 0; i < inner.length; i++) inner[i] &= !near[i];
        boolean[] wide = grown(inner);
        for (int i = 0; i < wide.length; i++) wide[i] &= mask[i];
        // A click on the bridge itself takes everything, as nothing tells which end is meant.
        if (!wide[seed]) return;
        boolean[] away = new boolean[mask.length], seen = component(wide, seed);
        int[] queue = new int[mask.length];
        boolean any = false;
        for (int i = 0; i < mask.length; i++) {
            if (!wide[i] || seen[i]) continue;
            seen[i] = true;
            queue[0] = i;
            int size = 1;
            for (int head = 0; head < size; head++)
                for (int side = 0; side < 4; side++) {
                    int j = map.neighbour(queue[head], queue[head] % map.width, side);
                    if (j < 0 || !wide[j] || seen[j]) continue;
                    seen[j] = true;
                    queue[size++] = j;
                }
            if (size < ACROSS) continue;
            any = true;
            for (int k = 0; k < size; k++) away[queue[k]] = true;
        }
        if (!any) return;
        // A strip that touches land being left goes with it.
        boolean[] strips = mask.clone();
        for (int i = 0; i < strips.length; i++) strips[i] &= !wide[i];
        int tail = 0;
        for (int i = 0; i < away.length; i++) if (away[i]) queue[tail++] = i;
        for (int head = 0; head < tail; head++) {
            int i = queue[head];
            for (int side = 0; side < 4; side++) {
                int j = map.neighbour(i, i % map.width, side);
                if (j < 0 || !strips[j] || away[j]) continue;
                away[j] = true;
                queue[tail++] = j;
            }
        }
        for (int i = 0; i < mask.length; i++) mask[i] &= !away[i];
    }

    /** The blocks of {@code of} and all within {@link #BRIDGE} of them. */
    private boolean[] grown(boolean[] of) {
        int w = map.width, reach = 2 * BRIDGE + 1;
        boolean[] rows = new boolean[of.length], all = new boolean[of.length];
        for (int z = 0; z < map.length; z++)
            for (int x = 0, last = -reach; x < w + BRIDGE; x++) {
                if (x < w && of[z * w + x]) last = x;
                if (x >= BRIDGE) rows[z * w + x - BRIDGE] = x - last < reach;
            }
        // Row by row down all the columns at once, which keeps to neighbouring memory.
        int[] last = new int[w];
        Arrays.fill(last, -reach);
        for (int z = 0; z < map.length + BRIDGE; z++) {
            if (z < map.length) for (int x = 0; x < w; x++) if (rows[z * w + x]) last[x] = z;
            if (z >= BRIDGE) for (int x = 0; x < w; x++) all[(z - BRIDGE) * w + x] = z - last[x] < reach;
        }
        return all;
    }

    private void giveBack() {
        int[] queue = new int[mask.length];
        int tail = 0;
        for (int i = 0; i < mask.length; i++) if (mask[i]) queue[tail++] = i;
        // Only the blocks added by one step can add others in the next: what was covered before has had its turn.
        for (int step = 0, head = 0; step < BY_WALL && head < tail; step++) {
            for (int end = tail; head < end; head++) {
                int i = queue[head], x = i % map.width;
                for (int side = 0; side < 4; side++) {
                    int j = map.neighbour(i, x, side);
                    if (j >= 0
                            && !mask[j]
                            && map.kind[j] == BrushMap.LAND
                            && Math.abs(map.height[j] - map.height[i]) <= 1) {
                        mask[j] = true;
                        queue[tail++] = j;
                    }
                }
            }
        }
    }

    /** Takes the small pieces of land that a steep shore or a lone rock kept apart from the covered blocks. */
    private void takeScraps() {
        int covered = 0;
        for (boolean is : mask) if (is) covered++;
        boolean[] seen = mask.clone(), scraps = new boolean[mask.length];
        int[] queue = new int[mask.length];
        for (int i = 0; i < mask.length; i++) {
            if (seen[i] || map.kind[i] != BrushMap.LAND) continue;
            seen[i] = true;
            queue[0] = i;
            int size = 1;
            boolean beside = false;
            for (int head = 0; head < size; head++)
                for (int side = 0; side < 4; side++) {
                    int j = map.neighbour(queue[head], queue[head] % map.width, side);
                    if (j < 0 || map.kind[j] != BrushMap.LAND) continue;
                    beside |= mask[j];
                    if (seen[j]) continue;
                    seen[j] = true;
                    queue[size++] = j;
                }
            if (beside && (long) size * SCRAP <= covered) for (int k = 0; k < size; k++) scraps[queue[k]] = true;
        }
        for (int i = 0; i < mask.length; i++) mask[i] |= scraps[i];
    }

    /**
     * Evens out the border where land goes on behind it: each block goes with most of its neighbours. At the water
     * every block stays as it is.
     */
    private void smooth(int seed) {
        boolean[] before = mask.clone();
        int w = map.width;
        for (int i = 0; i < mask.length; i++) {
            if (map.kind[i] != BrushMap.LAND || map.onEdge(i) || i == seed) continue;
            int around = 0, land = 0;
            for (int dz = -w; dz <= w; dz += w)
                for (int dx = -1; dx <= 1; dx++) {
                    if (before[i + dz + dx]) around++;
                    if (map.kind[i + dz + dx] == BrushMap.LAND) land++;
                }
            if (land == 9) mask[i] = around >= 5;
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
