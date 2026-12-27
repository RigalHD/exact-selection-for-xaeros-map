package dev.exactselection;

import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** The interface's own 16x16 icons, drawn like items in an inventory; the pictures are GUI sprites of the mod. */
enum Item {
    FRAME,
    ROPE,
    RULER,
    MAP,
    BANNER,
    PAINT,
    BOOK,
    LEVER,
    SPY,
    CHEST,
    TAG,
    LAVA,
    WATER,
    EYE,
    EYEOFF,
    COMPASS,
    ANVIL,
    PISTON,
    FEATHER,
    DYE,
    PAPER,
    EMERALD,
    GRASS,
    CHUNK,
    CLOCK,
    LAMPON,
    LAMPOFF;

    static final int SIZE = 16;
    /** What a banner looks like before a color is chosen for it. */
    static final int BANNER_COLOR = 0xE64B4B;

    private final Identifier sprite = Skin.sprite("item/" + name().toLowerCase(Locale.ROOT));
    /** Lies over the tinted sprite: the outline and shine that keep their own colors. */
    private final Identifier over = Skin.sprite("item/" + name().toLowerCase(Locale.ROOT) + "_over");

    /** Whether the icon takes a color: a dye and a banner. */
    boolean tinted() {
        return this == DYE || this == BANNER;
    }

    void draw(GuiGraphicsExtractor g, int x, int y) {
        draw(g, x, y, SIZE, BANNER_COLOR, 1);
    }

    /** The icon {@code size} wide; {@code rgb} colors a dye or a banner, {@code alpha} fades the whole icon. */
    void draw(GuiGraphicsExtractor g, int x, int y, int size, int rgb, float alpha) {
        int opacity = Math.round(255 * alpha) << 24;
        int tint = opacity | (tinted() ? rgb & 0xFFFFFF : 0xFFFFFF);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, size, size, tint);
        if (tinted()) g.blitSprite(RenderPipelines.GUI_TEXTURED, over, x, y, size, size, opacity | 0xFFFFFF);
    }
}
