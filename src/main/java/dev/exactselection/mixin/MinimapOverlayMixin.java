package dev.exactselection.mixin;

import dev.exactselection.MinimapAreaOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.hud.minimap.element.render.MinimapElementRenderInfo;
import xaero.lib.client.graphics.XaeroBufferProvider;

/**
 * Draws saved areas on the minimap before its own elements. Optional: an unsupported Minimap only loses this overlay.
 */
@Pseudo
@Mixin(targets = "xaero.hud.minimap.element.render.over.MinimapElementOverMapRendererHandler", remap = false)
public abstract class MinimapOverlayMixin {
    @Shadow
    private double ps;

    @Shadow
    private double pc;

    @Shadow
    private double zoom;

    @Shadow
    private int halfViewW;

    @Shadow
    private int halfViewH;

    @Shadow
    private boolean circle;

    // The minimap passes Xaero's buffer provider since 26.2 and Minecraft's buffers before.
    // spotless:off
    //? if >=26.2 {
    @Inject(method = "beforeRender", at = @At("HEAD"))
    private void exactselection$renderAreas(
            MinimapElementRenderInfo info, XaeroBufferProvider buffers, CallbackInfo ci) {
        exactselection$drawAreas(info);
    }
    //?} else {
    /*@Inject(method = "beforeRender", at = @At("HEAD"))
    private void exactselection$renderAreas(
            MinimapElementRenderInfo info,
            net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers,
            CallbackInfo ci) {
        exactselection$drawAreas(info);
    }
    *///?}
    // spotless:on

    @Unique
    private void exactselection$drawAreas(MinimapElementRenderInfo info) {
        MinimapAreaOverlay.render(this, info.renderPos, info.mapDimension, zoom, ps, pc, halfViewW, halfViewH, circle);
    }
}
