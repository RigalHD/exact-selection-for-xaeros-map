package dev.exactselection;

import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** A slider from 0 to 100 percent; the value's text is drawn by the window beside it. */
class SkinSlider extends AbstractSliderButton {
    /** The color of the part left of the knob. */
    int color = 0x8C8A93;

    private final IntConsumer onChange;
    private final Runnable onDone;

    /** {@code onChange} runs at every step of a drag, {@code onDone} once when the mouse is released. */
    SkinSlider(Component message, IntConsumer onChange, Runnable onDone) {
        super(0, 0, 0, 18, message, 0);
        this.onChange = onChange;
        this.onDone = onDone;
    }

    int percent() {
        return (int) Math.round(value * 100);
    }

    /** Shows {@code percent} without telling the listener. */
    void show(int percent) {
        value = Math.max(0, Math.min(100, percent)) / 100.0;
    }

    @Override
    protected void updateMessage() {}

    @Override
    protected void applyValue() {
        onChange.accept(percent());
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        super.onRelease(event);
        onDone.run();
    }

    @Override
    // spotless:off
    //? if >=26.1 {
    public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
    //?} else {
    /*public void renderWidget(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
    *///?}
    // spotless:on
        Skin.slider(g, getX(), getY(), getWidth(), getHeight(), value, color, active && isHoveredOrFocused());
    }
}
