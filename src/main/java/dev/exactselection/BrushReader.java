package dev.exactselection;

import java.util.Map;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import xaero.map.MapProcessor;
import xaero.map.region.MapBlock;
import xaero.map.region.MapRegion;
import xaero.map.region.MapTile;
import xaero.map.region.Overlay;

/**
 * Reads the blocks of Xaero's map into a {@link BrushMap}. It touches classes of Xaero that are no interface, so the
 * brush asks {@link #supported()} first and treats a linkage error as an unsupported version.
 */
final class BrushReader {
    private static final int REGION = 512;

    /** A part of the world by its first and past its last block each way. */
    record Square(int west, int north, int east, int south) {}

    /** Whether this version of the World Map has what the brush reads. */
    static boolean supported() {
        try {
            MapProcessor.class.getMethod("getMapTile", int.class, int.class, int.class);
            MapProcessor.class.getMethod("getCurrentCaveLayer");
            MapProcessor.class.getMethod("regionExists", int.class, int.class, int.class);
            MapProcessor.class.getMethod("getLeafMapRegion", int.class, int.class, int.class, boolean.class);
            MapProcessor.class.getMethod("getMapSaveLoad");
            MapRegion.class.getMethod("canRequestReload_unsynced");
            MapRegion.class.getMethod("getLoadState");
            MapRegion.class.getMethod("registerVisit");
            MapRegion.class.getMethod("setShouldCache", boolean.class, String.class);
            MapTile.class.getMethod("getBlock", int.class, int.class);
            MapBlock.class.getMethod("getState");
            MapBlock.class.getMethod("getHeight");
            MapBlock.class.getMethod("getTopHeight");
            MapBlock.class.getMethod("getOverlays");
            Overlay.class.getMethod("isWater");
            return true;
        } catch (NoSuchMethodException | LinkageError absent) {
            return false;
        }
    }

    /**
     * Reads the regions under the square that {@code read} does not have yet, one at a time as this is called each
     * frame, and returns how many are still to come. Away from the player Xaero loads only the picture of a region,
     * unless that picture is to be made anew, and drops the blocks a second after the last visit.
     */
    static int collect(MapProcessor map, Map<Long, BrushMap> read, Square square) {
        int layer = map.getCurrentCaveLayer(), missing = 0;
        boolean one = false;
        for (int x = square.west >> 9; x <= square.east - 1 >> 9; x++)
            for (int z = square.north >> 9; z <= square.south - 1 >> 9; z++) {
                long key = key(x, z);
                if (read.containsKey(key)) continue;
                MapRegion region = map.getLeafMapRegion(layer, x, z, map.regionExists(layer, x, z));
                if (region == null) {
                    read.put(key, null);
                    continue;
                }
                region.registerVisit();
                if (region.getLoadState() == 2 && !one) {
                    read.put(key, read(map, x * REGION, z * REGION, REGION, REGION));
                    one = true;
                    continue;
                }
                missing++;
                if (region.getLoadState() == 2) continue;
                synchronized (region) {
                    if (!region.canRequestReload_unsynced()) continue;
                    region.setShouldCache(true, "Exact selection brush");
                    map.getMapSaveLoad().requestLoad(region, "Exact selection brush");
                }
            }
        return missing;
    }

    /**
     * Takes the regions under the square that did not come for empty ones, so that they are not waited for again, and
     * returns how many that was.
     */
    static int giveUp(Map<Long, BrushMap> read, Square square) {
        int given = 0;
        for (int x = square.west >> 9; x <= square.east - 1 >> 9; x++)
            for (int z = square.north >> 9; z <= square.south - 1 >> 9; z++) {
                long key = key(x, z);
                if (read.containsKey(key)) continue;
                read.put(key, null);
                given++;
            }
        return given;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** The square as the map has it now; what is not in memory or was never mapped stays unknown. */
    static BrushMap read(MapProcessor map, int x0, int z0, int width, int length) {
        int layer = map.getCurrentCaveLayer();
        BrushMap read = new BrushMap(x0, z0, width, length);
        for (int chunkX = x0 >> 4; chunkX <= x0 + width - 1 >> 4; chunkX++)
            for (int chunkZ = z0 >> 4; chunkZ <= z0 + length - 1 >> 4; chunkZ++) {
                MapTile tile = map.getMapTile(layer, chunkX, chunkZ);
                if (tile == null || !tile.isLoaded()) continue;
                for (int x = 0; x < 16; x++)
                    for (int z = 0; z < 16; z++) {
                        int worldX = chunkX * 16 + x, worldZ = chunkZ * 16 + z;
                        if (read.index(worldX, worldZ) >= 0) block(read, worldX, worldZ, tile.getBlock(x, z));
                    }
            }
        return read;
    }

    private static void block(BrushMap read, int x, int z, MapBlock block) {
        if (block == null) return;
        BlockState state = block.getState();
        if (state == null) return;
        // The map keeps a lily pad as the top block, one above the water it floats on.
        if (state.is(Blocks.LILY_PAD)) {
            read.set(x, z, BrushMap.WATER, block.getHeight() - 1);
            return;
        }
        boolean water = state.getFluidState().is(FluidTags.WATER) || state.is(BlockTags.ICE);
        if (!water && block.getOverlays() != null)
            for (Overlay overlay : block.getOverlays()) water |= overlay.isWater();
        if (water) read.set(x, z, BrushMap.WATER, block.getTopHeight());
        else if (plant(state)) read.set(x, z, BrushMap.PLANT, block.getHeight());
        else if (!state.isAir()) read.set(x, z, BrushMap.LAND, block.getHeight());
    }

    /** What grows tall enough to hide the shape of the ground. */
    private static boolean plant(BlockState state) {
        return state.is(BlockTags.LEAVES)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.CLIMBABLE)
                || state.is(Blocks.BAMBOO)
                || state.is(Blocks.SUGAR_CANE)
                || state.is(Blocks.CACTUS)
                || state.is(Blocks.MANGROVE_ROOTS)
                || state.is(Blocks.BROWN_MUSHROOM_BLOCK)
                || state.is(Blocks.RED_MUSHROOM_BLOCK)
                || state.is(Blocks.MUSHROOM_STEM);
    }
}
