package dev.exactselection.mixin;

import dev.exactselection.ExactSelectionController;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.mods.gui.WaypointRenderer;

/** The viewfinder's waypoint choice hides Xaero's marks while it is open, leaving Xaero's settings alone. */
@Mixin(value = WaypointRenderer.class, remap = false)
public class WaypointRendererMixin {
    // An older Xaero without this method only keeps its marks under the viewfinder.
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true, require = 0)
    private void exactselection$hideUnderViewfinder(CallbackInfoReturnable<Boolean> callback) {
        if (ExactSelectionController.hidesWaypoints()) callback.setReturnValue(false);
    }
}
