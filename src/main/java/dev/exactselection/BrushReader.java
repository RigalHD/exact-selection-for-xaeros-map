package dev.exactselection;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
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
     * Whether every mapped region under the square is in memory; those that are not are asked for, as Xaero's own map
     * does for what it shows.
     */
    static boolean ready(MapProcessor map, int x0, int z0, int width, int length) {
        int layer = map.getCurrentCaveLayer();
        boolean all = true;
        for (int x = Math.floorDiv(x0, REGION); x <= Math.floorDiv(x0 + width - 1, REGION); x++)
            for (int z = Math.floorDiv(z0, REGION); z <= Math.floorDiv(z0 + length - 1, REGION); z++) {
                MapRegion region = map.getLeafMapRegion(layer, x, z, map.regionExists(layer, x, z));
                if (region == null || region.getLoadState() == 2) continue;
                all = false;
                synchronized (region) {
                    if (region.canRequestReload_unsynced())
                        map.getMapSaveLoad().requestLoad(region, "Exact selection brush");
                }
            }
        return all;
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
        read.groundUnderPlants();
        return read;
    }

    private static void block(BrushMap read, int x, int z, MapBlock block) {
        if (block == null) return;
        BlockState state = block.getState();
        if (state == null) return;
        boolean water = state.getFluidState().is(FluidTags.WATER) || state.is(BlockTags.ICE);
        if (!water && block.getOverlays() != null)
            for (Overlay overlay : block.getOverlays()) water |= overlay.isWater();
        if (water) read.set(x, z, BrushMap.WATER, block.getTopHeight());
        else if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS))
            read.set(x, z, BrushMap.PLANT, block.getHeight());
        else if (!state.isAir()) read.set(x, z, BrushMap.LAND, block.getHeight());
    }
}
