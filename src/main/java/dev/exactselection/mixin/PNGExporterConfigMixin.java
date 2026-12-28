package dev.exactselection.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.exactselection.AreaExportConfigOverride;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import xaero.lib.common.config.option.ConfigOption;
import xaero.lib.common.config.single.SingleConfigManager;
import xaero.map.file.export.PNGExporter;

/**
 * Lets one export of ours use its own settings and light: every setting the exporter reads, and the brightness it
 * draws with, goes through {@link AreaExportConfigOverride}.
 */
@Pseudo
@Mixin(value = PNGExporter.class, remap = false)
public abstract class PNGExporterConfigMixin {
    @WrapOperation(
            method = "export",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lxaero/lib/common/config/single/SingleConfigManager;getEffective(Lxaero/lib/common/config/option/ConfigOption;)Ljava/lang/Object;"))
    private Object exactselection$overrideConfig(
            SingleConfigManager<?> manager, ConfigOption<?> option, Operation<Object> original) {
        return AreaExportConfigOverride.override(option, original.call(manager, option));
    }

    @WrapOperation(
            method = "export",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lxaero/lib/client/graphics/shader/WorldMapShaderHelper;setBrightness(F)V"))
    private void exactselection$brightness(float brightness, Operation<Void> original) {
        original.call(AreaExportConfigOverride.brightness(brightness));
    }

    // spotless:off
    //? if <26.2 {
    /*/^*
     * On 26.1 the exporter waits for the graphics card without a time limit, but does not send it the commands that are
     * still queued, and the wait may never end. The endless time limit marks its place; 1.21.11 has no such wait, and
     * from 26.2 on the exporter sends the commands itself.
     ^/
    @org.spongepowered.asm.mixin.injection.ModifyConstant(
            method = "export",
            constant = @org.spongepowered.asm.mixin.injection.Constant(longValue = Long.MAX_VALUE),
            require = 0)
    private long exactselection$sendQueued(long timeout) {
        org.lwjgl.opengl.GL11C.glFlush();
        return timeout;
    }
    *///?}
    // spotless:on
}
