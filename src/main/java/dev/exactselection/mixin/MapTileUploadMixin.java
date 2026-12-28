package dev.exactselection.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRenderer;

/**
 * Sends the corners of all map tiles of a frame to the graphics card at once. Xaero writes them tile by tile, and on
 * Vulkan Minecraft makes the card wait after every write: hundreds of waits a frame, which took the map from 490 to 99
 * FPS. Optional: with a Xaero version it does not fit, the map is drawn as before. Vulkan came with Minecraft 26.2.
 */
@Pseudo
@Mixin(value = MultiTextureRenderTypeRenderer.class, remap = false)
public abstract class MapTileUploadMixin {
    // spotless:off
    //? if >=26.2 {
    @org.spongepowered.asm.mixin.Shadow
    private java.util.List<com.mojang.blaze3d.vertex.MeshData> buffersForDrawCalls;

    /** The corners of every tile, kept between frames; it grows when a frame has more tiles. */
    @org.spongepowered.asm.mixin.Unique
    private java.nio.ByteBuffer exactselection$corners;
    /** All tiles on the card, and how many tiles and bytes of them were handed out in this draw. */
    @org.spongepowered.asm.mixin.Unique
    private com.mojang.renderpearl.api.buffers.GpuBufferSlice exactselection$uploaded;
    @org.spongepowered.asm.mixin.Unique
    private int exactselection$tile, exactselection$offset;
    @org.spongepowered.asm.mixin.Unique
    private boolean exactselection$uploading;

    @org.spongepowered.asm.mixin.Shadow
    private com.mojang.renderpearl.api.buffers.GpuBufferSlice uploadImmediateVertexBuffer(java.nio.ByteBuffer corners) {
        throw new AssertionError();
    }

    @org.spongepowered.asm.mixin.injection.Inject(method = "draw", at = @org.spongepowered.asm.mixin.injection.At("HEAD"))
    private void exactselection$startDraw(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        exactselection$uploaded = null;
        exactselection$tile = exactselection$offset = 0;
        exactselection$uploading = false;
    }

    /** The first tile takes the others with it; each tile then gets its part of the one upload. */
    @org.spongepowered.asm.mixin.injection.Inject(
            method = "uploadImmediateVertexBuffer",
            at = @org.spongepowered.asm.mixin.injection.At("HEAD"),
            cancellable = true)
    private void exactselection$uploadOnce(
            java.nio.ByteBuffer corners,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<com.mojang.renderpearl.api.buffers.GpuBufferSlice> cir) {
        // The second case is the upload of all tiles itself.
        if (buffersForDrawCalls.size() < 2 || exactselection$uploading) return;
        if (exactselection$tile == 0) {
            int size = 0;
            for (var tile : buffersForDrawCalls) size += tile.vertexBuffer().remaining();
            if (exactselection$corners == null || exactselection$corners.capacity() < size)
                exactselection$corners = java.nio.ByteBuffer.allocateDirect(size).order(java.nio.ByteOrder.nativeOrder());
            exactselection$corners.clear();
            for (var tile : buffersForDrawCalls) exactselection$corners.put(tile.vertexBuffer().duplicate());
            exactselection$corners.flip();
            exactselection$uploading = true;
            exactselection$uploaded = uploadImmediateVertexBuffer(exactselection$corners);
            exactselection$uploading = false;
        }
        int size = corners.remaining();
        cir.setReturnValue(exactselection$uploaded.slice(exactselection$offset, size));
        exactselection$offset += size;
        exactselection$tile++;
    }
    //?}
    // spotless:on
}
