package dev.exactselection;

import java.util.Random;

/** The brush without a map: what a click covers and that its contour is always one an area can have. */
final class BrushChecks {
    private static void check(boolean good, String what) {
        if (!good) throw new AssertionError(what);
        System.out.println("ok " + what);
    }

    private static BrushMap flat(int width, int length) {
        BrushMap map = new BrushMap(0, 0, width, length);
        rect(map, 0, 0, width, length, BrushMap.LAND, 64);
        return map;
    }

    private static void rect(BrushMap map, int x0, int z0, int x1, int z1, byte kind, int y) {
        for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) map.set(x, z, kind, y);
    }

    /** A square hill, 81 blocks wide with a flat top, that rises {@code up} blocks for every 3. */
    private static BrushMap hill(int up) {
        BrushMap map = flat(160, 160);
        for (int z = 40; z <= 120; z++)
            for (int x = 40; x <= 120; x++) {
                int in = 40 - Math.max(Math.abs(x - 80), Math.abs(z - 80));
                map.set(x, z, BrushMap.LAND, 64 + Math.min(in, 30) * up / 3);
            }
        return map;
    }

    private static boolean near(int count, int wanted, double share) {
        return Math.abs(count - wanted) <= wanted * share;
    }

    public static void main(String[] args) {
        BrushMap map = flat(100, 60);
        rect(map, 10, 10, 40, 30, BrushMap.WATER, 62);
        rect(map, 20, 15, 25, 20, BrushMap.LAND, 64);
        BrushFill lake = BrushFill.from(map, 11, 11, BrushFill.USUAL);
        check(lake.count == 600 && lake.islands == 1 && !lake.cut(), "a lake with its island");
        check(BrushOutline.of(map, lake).vertices().size() == 4, "a square lake has four corners");
        BrushFill land = BrushFill.from(map, 22, 17, BrushFill.UP_TO_WATER);
        check(land.count == 25, "water stops the land");
        check(BrushFill.from(map, 200, 1, BrushFill.USUAL) == null, "outside the square");

        for (int up = 1; up <= 6; up += 5) {
            BrushMap hill = hill(up);
            BrushFill side = BrushFill.from(hill, 80, 52, BrushFill.USUAL);
            check(near(side.count, 81 * 81, .15) && side.islands == 0, "a whole hill from its side, " + up + " on 3");
            check(BrushFill.from(hill, 80, 52, 20).count <= side.count, "asked for less");
            check(BrushFill.from(hill, 80, 52, 80).count >= side.count, "asked for more");
            BrushFill all = BrushFill.from(hill, 80, 52, BrushFill.UP_TO_WATER);
            check(all.count == 25600 && all.cut(), "up to the water, or the edge");
        }
        BrushFill field = BrushFill.from(hill(6), 5, 5, BrushFill.USUAL);
        check(field.cut() && field.count > 18000, "level ground around a hill");
        BrushMap canyon = flat(120, 120);
        rect(canyon, 50, 0, 80, 120, BrushMap.LAND, 34);
        check(BrushFill.from(canyon, 65, 60, BrushFill.USUAL).count == 30 * 120, "the floor of a canyon, wall to wall");
        check(BrushFill.from(canyon, 10, 60, BrushFill.USUAL).count == 50 * 120, "the ground up to a canyon");

        BrushMap forest = flat(40, 40);
        rect(forest, 10, 10, 16, 16, BrushMap.PLANT, 71);
        rect(forest, 25, 25, 34, 32, BrushMap.LAND, 72);
        forest.ground();
        check(BrushFill.from(forest, 1, 1, BrushFill.USUAL).count == 1600, "trees and houses are no hills");
        BrushMap wooded = hill(3);
        short[] bare = wooded.height.clone();
        for (int i = 0; i < 25600; i += 7) wooded.height[i] += 12;
        wooded.ground();
        int off = 0;
        for (int i = 0; i < 25600; i++) off = Math.max(off, Math.abs(wooded.height[i] - bare[i]));
        check(off <= 2, "bamboo all over a hill leaves the hill as it was, " + off);

        BrushMap shores = flat(200, 80);
        rect(shores, 60, 0, 120, 80, BrushMap.WATER, 62);
        rect(shores, 60, 38, 120, 43, BrushMap.LAND, 64);
        BrushFill shore = BrushFill.from(shores, 20, 20, BrushFill.UP_TO_WATER);
        check(near(shore.count, 60 * 80, .03) && shore.islands == 0, "a bridge does not lead to the other shore");
        check(
                near(BrushFill.from(shores, 90, 40, BrushFill.UP_TO_WATER).count, 140 * 80 + 60 * 5, .01),
                "a click on a bridge");
        rect(shores, 60, 25, 120, 55, BrushMap.LAND, 64);
        check(
                near(BrushFill.from(shores, 20, 20, BrushFill.USUAL).count, 140 * 80 + 60 * 30, .01),
                "an isthmus is no bridge");
        BrushMap partly = new BrushMap(0, 0, 30, 30);
        rect(partly, 0, 0, 15, 30, BrushMap.LAND, 64);
        check(BrushFill.from(partly, 5, 5, BrushFill.USUAL).unexplored, "unexplored land is noticed");
        check(BrushFill.from(partly, 20, 5, BrushFill.USUAL) == null, "an unexplored click");

        // A coast of single blocks and capes: the contour goes along every one of them, and takes no water in.
        BrushMap coast = flat(300, 300);
        Random waves = new Random(7);
        for (int x = 0; x < 300; x++) {
            rect(coast, x, 0, x + 1, 20 + waves.nextInt(6), BrushMap.WATER, 62);
            rect(coast, x, 275 + waves.nextInt(6), x + 1, 300, BrushMap.WATER, 62);
        }
        rect(coast, 0, 0, 10, 300, BrushMap.WATER, 62);
        rect(coast, 290, 0, 300, 300, BrushMap.WATER, 62);
        rect(coast, 150, 12, 151, 26, BrushMap.LAND, 64);
        int ashore = 0;
        for (byte kind : coast.kind) if (kind == BrushMap.LAND) ashore++;
        BrushFill isle = BrushFill.from(coast, 150, 150, BrushFill.USUAL);
        PolygonGeometry exact = BrushOutline.of(coast, isle);
        check(near(isle.count, ashore, .005) && exact.area() == isle.count, "the contour goes along the blocks");
        for (int i = 0; i < coast.kind.length; i++)
            if (coast.kind[i] == BrushMap.LAND && !exact.containsPoint(i % 300 + .5, i / 300 + .5))
                throw new AssertionError("a block of the coast is left out: " + i % 300 + ", " + i / 300);
        System.out.println("ok no block of the coast is left out");

        for (int t = 0; t < 400; t++) {
            Random random = new Random(t);
            BrushMap noise = new BrushMap(0, 0, 60, 60);
            for (int i = 0; i < noise.kind.length; i++) {
                noise.kind[i] = random.nextInt(100) < 62 ? BrushMap.WATER : BrushMap.LAND;
                noise.height[i] = (short) (64 + random.nextInt(4));
            }
            for (int reach = 0; reach <= 100; reach += 25)
                if (BrushOutline.of(noise, BrushFill.from(noise, 30, 30, reach)) == null)
                    throw new AssertionError("noise " + t);
        }
        System.out.println("ok noise always gives a contour");
    }
}
