package dev.exactselection.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.exactselection.ExactSelectionController;
import dev.exactselection.MapBridge;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.MapProcessor;
import xaero.map.animation.SlowingAnimation;
import xaero.map.gui.GuiMap;
import xaero.map.gui.MapMouseButtonPress;
import xaero.map.gui.MapTileSelection;

/**
 * Hooks the tool into Xaero's World Map screen: creates the controller with the screen, passes it input before Xaero
 * and drawing after the map, keeps the zoom anchored on the pointer, and exposes the camera as {@link MapBridge}.
 */
@Mixin(value = GuiMap.class, remap = false)
public abstract class GuiMapMixin extends Screen implements MapBridge {
    @Shadow
    private double cameraX;

    @Shadow
    private double cameraZ;

    @Shadow
    private double scale;

    @Shadow
    private double userScale;

    @Shadow
    private static double destScale;

    @Shadow
    private MapProcessor mapProcessor;

    @Shadow
    private ResourceKey<Level> lastViewedDimensionId;

    @Shadow
    private String lastViewedMultiworldId;

    @Shadow
    private MapMouseButtonPress leftMouseButton;

    @Shadow
    private MapMouseButtonPress rightMouseButton;

    @Shadow
    private MapTileSelection mapTileSelection;

    @Shadow
    private SlowingAnimation cameraDestinationAnimX;

    @Shadow
    private SlowingAnimation cameraDestinationAnimZ;

    @Shadow
    private int[] cameraDestination;

    @Shadow
    private int mouseDownPosX;

    @Shadow
    private int mouseDownPosY;

    @Unique
    private ExactSelectionController exactselection$controller;

    @Unique
    private boolean exactselection$zoomAnchorActive;

    @Unique
    private double exactselection$zoomAnchorX;

    @Unique
    private double exactselection$zoomAnchorZ;

    @Unique
    private double exactselection$previousZoomScale;

    @Unique
    private int exactselection$steadyZoomFrames;

    protected GuiMapMixin(Component title) {
        super(title);
    }

    // On 1.21.11 the build gives each of Minecraft's screen methods its intermediary name as well (see
    // stonecutter.gradle): Xaero's methods are named in development and intermediary in the game.
    @Inject(method = "init", at = @At("TAIL"))
    private void exactselection$init(CallbackInfo ci) {
        if (exactselection$controller == null)
            exactselection$controller = ExactSelectionController.forScreen((GuiMap) (Object) this, this);
        exactselection$controller.init();
    }

    // The viewfinder shows the map in the light the picture will have.
    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lxaero/map/MapProcessor;getBrightness()F"))
    private float exactselection$brightness(MapProcessor processor, Operation<Float> original) {
        float now = original.call(processor);
        return exactselection$controller == null ? now : exactselection$controller.mapBrightness(now);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void exactselection$beforeRender(GuiGraphicsExtractor g, int x, int y, float delta, CallbackInfo ci) {
        if (exactselection$controller != null) exactselection$controller.beforeRender(x, y);
    }

    // spotless:off
    //? if >=26.1 {
    @Inject(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Lxaero/lib/client/gui/ScreenBase;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"),
            require = 1,
            allow = 1)
    //?} else {
    /*@Inject(
            method = "extractRenderState",
            at = {
                @At(
                        value = "INVOKE",
                        target = "Lxaero/lib/client/gui/ScreenBase;render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"),
                @At(value = "INVOKE", target = "Lxaero/lib/client/gui/ScreenBase;method_25394(Lnet/minecraft/class_332;IIF)V")
            },
            require = 1,
            allow = 1)
    *///?}
    // spotless:on
    private void exactselection$mapOverlays(GuiGraphicsExtractor g, int x, int y, float delta, CallbackInfo ci) {
        if (exactselection$controller != null) exactselection$controller.renderMapOverlays(g, x, y);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void exactselection$render(GuiGraphicsExtractor g, int x, int y, float delta, CallbackInfo ci) {
        if (exactselection$controller != null) exactselection$controller.render(g, x, y, delta);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void exactselection$click(MouseButtonEvent event, boolean twice, CallbackInfoReturnable<Boolean> cir) {
        if (exactselection$controller != null && exactselection$controller.mouseClicked(event, twice))
            cir.setReturnValue(true);
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void exactselection$release(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (exactselection$controller != null && exactselection$controller.mouseReleased(event))
            cir.setReturnValue(true);
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void exactselection$scroll(
            double x, double y, double horizontal, double vertical, CallbackInfoReturnable<Boolean> cir) {
        if (exactselection$controller != null && exactselection$controller.mouseScrolled(x, y, vertical))
            cir.setReturnValue(true);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void exactselection$key(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (exactselection$controller != null && exactselection$controller.keyPressed(event)) cir.setReturnValue(true);
    }

    @Inject(method = "keyReleased", at = @At("HEAD"))
    private void exactselection$keyReleased(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (exactselection$controller != null) exactselection$controller.keyReleased(event);
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void exactselection$character(CharacterEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (exactselection$controller != null && exactselection$controller.charTyped(event)) cir.setReturnValue(true);
    }

    @Inject(
            method = {"onInputPress", "onInputRelease"},
            at = @At("HEAD"),
            cancellable = true)
    private void exactselection$nativeShortcut(CallbackInfoReturnable<Boolean> cir) {
        if (exactselection$controller != null && exactselection$controller.enabled()) cir.setReturnValue(true);
    }

    @Inject(method = "changeZoom", at = @At("HEAD"), cancellable = true)
    private void exactselection$zoom(double factor, int zoomMethod, CallbackInfo ci) {
        if (exactselection$controller != null && exactselection$controller.confirmationOpen()) {
            exactselection$zoomAnchorActive = false;
            ci.cancel();
            return;
        }
        if (exactselection$controller != null
                && zoomMethod == 1
                && exactselection$controller.coordinateFieldFocused()) {
            exactselection$zoomAnchorActive = false;
            ci.cancel();
            return;
        }
        if (exactselection$controller == null
                || !exactselection$controller.enabled()
                || zoomMethod == 2
                || scale <= 0) {
            exactselection$zoomAnchorActive = false;
            return;
        }
        double mouseOffsetX = exactselection$mouseOffsetX();
        double mouseOffsetZ = exactselection$mouseOffsetZ();
        exactselection$zoomAnchorX = cameraX + mouseOffsetX / scale;
        exactselection$zoomAnchorZ = cameraZ + mouseOffsetZ / scale;
        exactselection$previousZoomScale = scale;
        exactselection$steadyZoomFrames = 0;
        exactselection$zoomAnchorActive = true;
    }

    @Inject(
            method = "extractRenderState",
            at =
                    @At(
                            value = "FIELD",
                            target = "Lxaero/map/file/MapSaveLoad;mainTextureLevel:I",
                            opcode = Opcodes.PUTFIELD))
    private void exactselection$keepZoomCursorAnchor(
            GuiGraphicsExtractor g, int x, int y, float delta, CallbackInfo ci) {
        if (!exactselection$zoomAnchorActive) return;
        if (exactselection$controller == null || !exactselection$controller.enabled() || scale <= 0) {
            exactselection$zoomAnchorActive = false;
            return;
        }
        double mouseOffsetX = exactselection$mouseOffsetX();
        double mouseOffsetZ = exactselection$mouseOffsetZ();
        cameraX = exactselection$zoomAnchorX - mouseOffsetX / scale;
        cameraZ = exactselection$zoomAnchorZ - mouseOffsetZ / scale;
        if (Math.abs(scale - exactselection$previousZoomScale) < 1.0E-9) exactselection$steadyZoomFrames++;
        else exactselection$steadyZoomFrames = 0;
        exactselection$previousZoomScale = scale;
        if (exactselection$steadyZoomFrames >= 2) exactselection$zoomAnchorActive = false;
    }

    // Same integer pixel math as Xaero's cursor projection, so odd window sizes do not drift by half a pixel.
    @Unique
    private static int exactselection$mouseOffsetX() {
        Minecraft mc = Minecraft.getInstance();
        return (int) mc.mouseHandler.xpos() - mc.getWindow().getWidth() / 2;
    }

    @Unique
    private static int exactselection$mouseOffsetZ() {
        Minecraft mc = Minecraft.getInstance();
        return (int) mc.mouseHandler.ypos() - mc.getWindow().getHeight() / 2;
    }

    @Inject(method = "mapClicked", at = @At("HEAD"), cancellable = true)
    private void exactselection$nativeClick(CallbackInfo ci) {
        if (exactselection$controller != null && exactselection$controller.enabled()) ci.cancel();
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void exactselection$removed(CallbackInfo ci) {
        exactselection$zoomAnchorActive = false;
        if (exactselection$controller != null) exactselection$controller.suspend();
    }

    @Override
    public Frame exactselection$frame() {
        var world = mapProcessor.getMapWorld();
        // Xaero leaves the current dimension unset while a world or dimension is still switching.
        var dimension = world == null ? null : world.getCurrentDimension();
        if (dimension == null
                || !mapProcessor.isMapWorldUsable()
                || mapProcessor.isRenderingPaused()
                || lastViewedDimensionId == null
                || scale <= 0
                || !lastViewedDimensionId.equals(world.getFutureDimensionId())
                || !Objects.equals(lastViewedMultiworldId, dimension.getCurrentMultiworld())) return null;
        var window = Minecraft.getInstance().getWindow();
        return new Frame(
                new Context(world, mapProcessor.getCurrentWorldId(), lastViewedDimensionId, lastViewedMultiworldId),
                cameraX,
                cameraZ,
                scale,
                window.getGuiScale(),
                window.getWidth(),
                window.getHeight());
    }

    @Override
    public MapProcessor exactselection$processor() {
        return mapProcessor;
    }

    @Override
    public void exactselection$pan(double dx, double dy) {
        Frame frame = exactselection$frame();
        if (frame == null) return;
        cameraDestination = null;
        cameraDestinationAnimX = cameraDestinationAnimZ = null;
        cameraX -= dx * frame.guiScale() / scale;
        cameraZ -= dy * frame.guiScale() / scale;
    }

    @Override
    public void exactselection$moveCamera(double x, double z, double pixelsPerBlock) {
        exactselection$zoomAnchorActive = false;
        cameraDestination = new int[] {(int) Math.round(x), (int) Math.round(z)};
        // scale is userScale times a window factor, and userScale follows destScale; the limits are changeZoom's.
        destScale = Math.max(0.0625, Math.min(50, pixelsPerBlock * userScale / scale));
    }

    @Override
    public void exactselection$closeMap() {
        ((GuiMap) (Object) this).goBack();
    }

    @Override
    public void exactselection$clearNativeInput() {
        leftMouseButton.isDown = rightMouseButton.isDown = false;
        leftMouseButton.clicked = rightMouseButton.clicked = false;
        mouseDownPosX = mouseDownPosY = -1;
        mapTileSelection = null;
        cameraDestination = null;
        cameraDestinationAnimX = cameraDestinationAnimZ = null;
        GuiMap map = (GuiMap) (Object) this;
        map.closeRightClick();
        map.waypointMenu = false;
        map.playersMenu = false;
    }
}
