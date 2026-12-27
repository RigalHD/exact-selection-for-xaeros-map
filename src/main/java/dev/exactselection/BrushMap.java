package dev.exactselection;

/**
 * A square of the map as the brush sees it: for every block its kind and the height of its ground. The corner {@code
 * x0, z0} is a world block; rows go along x.
 */
final class BrushMap {
    static final byte UNKNOWN = 0, LAND = 1, WATER = 2, PLANT = 3;
    /** How far the ground under a tree is looked for, and how high its crown is taken to be when none is near. */
    private static final int CROWN_REACH = 8, CROWN_HEIGHT = 6;

    /** Steepness is told in blocks up for this many along, from the ground this far around. */
    private static final int RUN = 3, AROUND = 3;

    final int x0, z0, width, length;
    final byte[] kind;
    final short[] height;

    BrushMap(int x0, int z0, int width, int length) {
        this.x0 = x0;
        this.z0 = z0;
        this.width = width;
        this.length = length;
        kind = new byte[width * length];
        height = new short[width * length];
    }

    void set(int x, int z, byte what, int y) {
        int i = (z - z0) * width + x - x0;
        kind[i] = what;
        height[i] = (short) y;
    }

    /** The place of a world block in the arrays, or -1 outside the square. */
    int index(int x, int z) {
        return x < x0 || z < z0 || x >= x0 + width || z >= z0 + length ? -1 : (z - z0) * width + x - x0;
    }

    /** Gives every tree the height of the nearest ground, so that a forest does not look like a field of cliffs. */
    void groundUnderPlants() {
        int[] queue = new int[kind.length];
        byte[] steps = new byte[kind.length];
        int tail = 0;
        for (int i = 0; i < kind.length; i++) if (kind[i] == LAND || kind[i] == WATER) queue[tail++] = i;
        for (int head = 0; head < tail; head++) {
            int i = queue[head], x = i % width;
            if (steps[i] == CROWN_REACH) continue;
            for (int side = 0; side < 4; side++) {
                int j = neighbour(i, x, side);
                if (j < 0 || kind[j] != PLANT) continue;
                kind[j] = LAND;
                height[j] = height[i];
                steps[j] = (byte) (steps[i] + 1);
                queue[tail++] = j;
            }
        }
        for (int i = 0; i < kind.length; i++)
            if (kind[i] == PLANT) {
                kind[i] = LAND;
                height[i] -= CROWN_HEIGHT;
            }
    }

    /**
     * How steep the ground is around every block: blocks up for {@link #RUN} blocks along. Heights are averaged first,
     * or the single steps of a gentle slope would look like walls between terraces. Only land counts.
     */
    float[] steepness() {
        int w = width + 1;
        long[] sums = new long[w * (length + 1)];
        int[] counts = new int[sums.length];
        for (int z = 0; z < length; z++)
            for (int x = 0; x < width; x++) {
                int i = z * width + x, k = (z + 1) * w + x + 1;
                boolean land = kind[i] == LAND;
                sums[k] = sums[k - 1] + sums[k - w] - sums[k - w - 1] + (land ? height[i] : 0);
                counts[k] = counts[k - 1] + counts[k - w] - counts[k - w - 1] + (land ? 1 : 0);
            }
        float[] level = new float[kind.length], steep = new float[kind.length];
        for (int z = 0; z < length; z++) {
            int north = Math.max(0, z - AROUND) * w, south = Math.min(length, z + AROUND + 1) * w;
            for (int x = 0; x < width; x++) {
                int i = z * width + x;
                if (kind[i] != LAND) continue;
                int west = Math.max(0, x - AROUND), east = Math.min(width, x + AROUND + 1);
                long sum = sums[south + east] - sums[south + west] - sums[north + east] + sums[north + west];
                int count = counts[south + east] - counts[south + west] - counts[north + east] + counts[north + west];
                level[i] = (float) sum / count;
            }
        }
        for (int z = 0; z < length; z++)
            for (int x = 0; x < width; x++) {
                int i = z * width + x;
                if (kind[i] == LAND)
                    steep[i] =
                            (float) (RUN * Math.hypot(rise(level, i, x, width, 1), rise(level, i, z, length, width)));
            }
        return steep;
    }

    /** The rise for one block at place {@code at} of a row, between the farthest land on both sides within reach. */
    private float rise(float[] level, int i, int at, int size, int step) {
        int back = 0, on = 0;
        while (back < AROUND && at - back > 0 && kind[i - (back + 1) * step] == LAND) back++;
        while (on < AROUND && at + on < size - 1 && kind[i + (on + 1) * step] == LAND) on++;
        return back + on == 0 ? 0 : (level[i + on * step] - level[i - back * step]) / (back + on);
    }

    /** The block west, east, north or south of block {@code i} in column {@code x}, or -1 past the edge. */
    int neighbour(int i, int x, int side) {
        return switch (side) {
            case 0 -> x == 0 ? -1 : i - 1;
            case 1 -> x == width - 1 ? -1 : i + 1;
            case 2 -> i - width;
            default -> i + width < kind.length ? i + width : -1;
        };
    }

    boolean onEdge(int i) {
        int x = i % width, z = i / width;
        return x == 0 || z == 0 || x == width - 1 || z == length - 1;
    }
}
