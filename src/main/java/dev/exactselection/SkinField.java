package dev.exactselection;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Minecraft's text field in the dark inventory's frame: gold while it has the focus. */
class SkinField extends EditBox {
    /** How far left of the field its frame begins, to hold a small picture. */
    int lead;
    /** A name written inside the frame before the value; null for none. It takes the room of {@link #lead}. */
    String label;

    SkinField(Font font, Component message) {
        super(font, 0, 0, 0, Skin.FIELD_HEIGHT, message);
        setTextColor(Skin.TITLE);
    }

    /** A value set before the field had its width would stay scrolled out of sight. */
    @Override
    public void setWidth(int width) {
        boolean changed = width != getWidth();
        super.setWidth(width);
        if (changed) setCursorPosition(getCursorPosition());
    }

    private void frame(GuiGraphicsExtractor g) {
        if (!isVisible()) return;
        Skin.field(g, getX() - lead, getY(), getWidth() + lead, getHeight(), isFocused());
        Font font = Minecraft.getInstance().font;
        if (label != null) g.text(font, label, getX() - lead + 4, getY() + 5, Skin.MUTED, true);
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
        frame(g);
        super.extractWidgetRenderState(g, mouseX, mouseY, delta);
    }
    //?} else {
    /*public void renderWidget(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        frame(g);
        super.renderWidget(g, mouseX, mouseY, delta);
    }
    *///?}
    // spotless:on
}
