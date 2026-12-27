package dev.exactselection;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A button of the dark inventory: raised, with an icon, a text or both. */
class SkinButton extends Button {
    /** How the button is drawn. */
    enum Look {
        /** A raised button. */
        BUTTON,
        /** A sunken slot with an icon. */
        SLOT,
        /** A place in the hotbar. */
        HOTBAR,
        /** A raised button with an arrow at its right end, which opens a list. */
        DROPDOWN,
        /** A lamp that is lit or not, with its name on the window itself. */
        LAMP,
        /** A tab over a window, which the window itself may light as a drop target. */
        TAB,
        /** Nothing at all: the button lies over words that its window draws. */
        PLAIN,
        /** A line of a menu: an icon, its name and at the right its key; lit while picked. */
        ROW
    }

    final Look look;
    /** Null when the button has only a text. */
    Item item;
    /** The color of a dye or a banner on the button. */
    int itemColor = Item.BANNER_COLOR;
    /** A one-colour picture instead of an item; null when there is none. */
    String[] glyph;

    int glyphColor = Skin.TITLE;
    /** The number of the button's key, drawn in the slot's corner; empty when there is none. */
    String digit = "";
    /** The key of the line that says what a slot of the hotbar does. */
    String about;

    Skin.Kind kind = Skin.Kind.NORMAL;
    /** Whether the slot is chosen, the tool is current or the lamp is lit. */
    boolean on;

    SkinButton(Look look, Item item, Component message, OnPress onPress) {
        super(0, 0, 0, 0, message, onPress, DEFAULT_NARRATION);
        this.look = look;
        this.item = item;
    }

    static SkinButton of(Skin.Kind kind, Item item, Component message, OnPress onPress) {
        SkinButton button = new SkinButton(Look.BUTTON, item, message, onPress);
        button.kind = kind;
        return button;
    }

    /** The width that shows the whole text. */
    int fittingWidth(Font font) {
        int text = font.width(getMessage());
        return switch (look) {
            case BUTTON -> 14 + text + (item == null && glyph == null ? 0 : text == 0 ? 6 : 17);
            case DROPDOWN -> 24 + text + (item == null ? 0 : 17);
            case LAMP -> 21 + text;
            case SLOT -> Skin.SLOT;
            case ROW -> 26 + text + (digit.isEmpty() ? 6 : 14 + font.width(digit));
            case HOTBAR -> Skin.HOTBAR_SLOT;
            case TAB, PLAIN -> width;
        };
    }

    @Override
    // spotless:off
    //? if >=26.1 {
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
    //?} else {
    /*protected void renderContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
    *///?}
    // spotless:on
        Font font = Minecraft.getInstance().font;
        boolean hovered = active && isHoveredOrFocused();
        int x = getX(), y = getY(), width = getWidth(), height = getHeight();
        switch (look) {
            case PLAIN -> {
                if (glyph == null) return;
                if (hovered) g.fill(x, y, x + width, y + height, 0x30FFFFFF);
                picture(g, x, y, width, height);
            }
            case ROW -> {
                if (on) Skin.picked(g, x, y, width, height);
                item.draw(g, x + 3, y + (height - Item.SIZE) / 2, Item.SIZE, itemColor, active ? 1 : 0.35F);
                int color = !active
                        ? Skin.PLACEHOLDER
                        : kind == Skin.Kind.DANGER ? Skin.RED : on ? Skin.CHOSEN_TEXT : Skin.TEXT;
                int key = digit.isEmpty() ? 0 : font.width(digit) + 8;
                g.text(font, text(font, width - 26 - key), x + 24, y + (height - 8) / 2, color, true);
                if (!digit.isEmpty())
                    g.text(font, digit, x + width - 4 - font.width(digit), y + (height - 8) / 2, Skin.MUTED, true);
            }
            case SLOT -> {
                Skin.slot(g, x, y, width, height, on);
                if (hovered && !on) g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0x30FFFFFF);
                picture(g, x, y, width, height);
            }
            case HOTBAR -> {
                Skin.hotbarSlot(g, x, y, on);
                if (hovered) g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0x30FFFFFF);
                picture(g, x, y, width, height);
                if (!digit.isEmpty()) Skin.digit(g, font, digit, x + width - 2, y + height - 1);
            }
            case LAMP -> {
                (on ? Item.LAMPON : Item.LAMPOFF)
                        .draw(g, x, y + (height - Item.SIZE) / 2, Item.SIZE, 0, active ? 1 : 0.35F);
                int color = !active ? Skin.PLACEHOLDER : hovered ? Skin.TITLE : Skin.TEXT;
                g.text(font, text(font, width - 21), x + 21, y + (height - 8) / 2, color, false);
            }
            case TAB -> {
                Skin.tab(g, on ? Skin.Tab.DROP : Skin.Tab.OTHER, x, y, width, height);
                if (hovered) g.fill(x + 1, y + 1, x + width - 1, y + height, 0x30FFFFFF);
                picture(g, x, y, width, height);
            }
            case BUTTON, DROPDOWN -> {
                Skin.Kind shown = active ? on ? Skin.Kind.ON : kind : Skin.Kind.OFF;
                Skin.button(g, shown, x, y, width, height, hovered);
                boolean arrow = look == Look.DROPDOWN;
                if (getMessage().getString().isEmpty()) {
                    picture(g, x, y, width, height);
                    return;
                }
                int icon = item == null ? 0 : 17;
                String text = text(font, width - (arrow ? 24 : 6) - icon);
                int left = arrow ? x + 6 : x + (width - icon - font.width(text)) / 2;
                if (item != null) {
                    item.draw(g, left - 1, y + (height - Item.SIZE) / 2, Item.SIZE, itemColor, active ? 1 : 0.35F);
                    left += icon;
                }
                g.text(font, text, left, y + (height - 8) / 2, shown.text, shown != Skin.Kind.OFF);
                if (arrow) PixelIcons.renderIcon(g, PixelIcons.DROP, x + width - 13, y + (height - 3) / 2, 0xFFD9D6CE);
            }
        }
    }

    private String text(Font font, int width) {
        return Skin.fit(font, getMessage().getString(), width);
    }

    /** The item or the one-colour picture in the middle, faded when the button cannot be pressed. */
    private void picture(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        if (glyph != null) {
            int color = active ? glyphColor : 0xFF55555C;
            PixelIcons.renderIcon(
                    g, glyph, x + (width - glyph[0].length()) / 2, y + (height - glyph.length) / 2, color);
        } else if (item != null) {
            int size = Item.SIZE;
            item.draw(g, x + (width - size) / 2, y + (height - size) / 2, size, itemColor, active ? 1 : 0.35F);
        }
    }
}
