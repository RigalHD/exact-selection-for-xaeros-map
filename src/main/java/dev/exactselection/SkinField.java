package dev.exactselection;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Minecraft's text field in the dark inventory's frame: gold while it has the focus. */
class SkinField extends EditBox {
    SkinField(Font font, Component message) {
        super(font, 0, 0, 0, Skin.FIELD_HEIGHT, message);
        setTextColor(Skin.TITLE);
    }

    /** Keeps Minecraft from drawing its own frame; the text stays where a framed field has it. */
    @Override
    public boolean isBordered() {
        return false;
    }

    @Override
    public int getInnerWidth() {
        return getWidth() - 8;
    }

    @Override
    // spotless:off
    //? if >=26.1 {
    public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (isVisible()) Skin.field(g, getX(), getY(), getWidth(), getHeight(), isFocused());
        super.extractWidgetRenderState(g, mouseX, mouseY, delta);
    }
    //?} else {
    /*public void renderWidget(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (isVisible()) Skin.field(g, getX(), getY(), getWidth(), getHeight(), isFocused());
        super.renderWidget(g, mouseX, mouseY, delta);
    }
    *///?}
    // spotless:on
}
