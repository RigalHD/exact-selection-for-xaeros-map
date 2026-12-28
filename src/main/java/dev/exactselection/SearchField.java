package dev.exactselection;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** The search box's field: a magnifying glass and the typed text twice the game's size, under a gold edge. */
final class SearchField extends SkinField {
    private static final int TEXT_X = 26;

    private final Font font;
    private final Component prompt;

    SearchField(Font font, Component prompt) {
        super(font, Component.empty());
        this.font = font;
        this.prompt = prompt;
    }

    @Override
    // spotless:off
    //? if >=26.1 {
    public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        draw(g);
    }
    //?} else {
    /*public void renderWidget(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        draw(g);
    }
    *///?}
    // spotless:on

    private void draw(GuiGraphicsExtractor g) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        g.fill(x, y, x + w, y + h, Skin.GOLD);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF0C0C0F);
        Item.SPY.draw(g, x + 6, y + (h - 16) / 2);
        // The text is drawn at twice the size, so the room for it counts half as many of the font's pixels.
        int room = (w - TEXT_X - 6) / 2;
        String value = getValue();
        String before = value.substring(0, Math.min(getCursorPosition(), value.length()));
        // A long value shows the part that ends at the caret.
        int from = 0;
        while (font.width(before.substring(from)) > room - 1) from++;
        String shown = font.plainSubstrByWidth(value.substring(from), room);
        g.pose().pushMatrix();
        g.pose().translate(x + TEXT_X, y + 6);
        g.pose().scale(2, 2);
        if (value.isEmpty()) g.text(font, prompt, 3, 0, Skin.PLACEHOLDER, true);
        else g.text(font, shown, 0, 0, Skin.TITLE, true);
        g.pose().popMatrix();
        int caret = x + TEXT_X + 2 * font.width(before.substring(from));
        g.fill(caret, y + 6, caret + 2, y + 22, Skin.GOLD);
    }
}
