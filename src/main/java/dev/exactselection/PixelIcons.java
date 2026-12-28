package dev.exactselection;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;

/**
 * The panel's small pixel icons, drawn with fills so they stay crisp at any GUI scale: '#' is the icon's color with a
 * shadow.
 */
final class PixelIcons {
    static final String[] COPY = {
        "####...", "#..#...", "#.#####", "#.#...#", "###...#", "..#...#", "..#####",
    };

    /** Undo. */
    static final String[] UNDO = {
        "..#......", ".##......", "#######..", ".##....#.", "..#.....#", "........#", ".......#.", "..#####.."
    };

    /** Redo. */
    static final String[] REDO = {
        "......#..", "......##.", "..#######", ".#....##.", "#.....#..", "#........", ".#.......", "..#####.."
    };

    /** Sticking to saved areas. */
    static final String[] MAGNET = {
        "###...###",
        "###...###",
        "#.#...#.#",
        "#.#...#.#",
        "#.#...#.#",
        "#..#.#..#",
        ".#..#..#.",
        "..#...#..",
        "...###..."
    };

    /** The point of a frame that stays. */
    static final String[] PIN = {".###.", "#####", "##.##", "#####", ".###.", "..#..", "..#.."};

    /** Closes a window. */
    static final String[] CLOSE = {"#.....#", ".#...#.", "..#.#..", "...#...", "..#.#..", ".#...#.", "#.....#"};

    /** The arrow of a button that opens a list. */
    static final String[] DROP = {"#####", ".###.", "..#.."};

    /** Adds something new. */
    static final String[] PLUS = {
        "....#....",
        "....#....",
        "....#....",
        "....#....",
        "#########",
        "....#....",
        "....#....",
        "....#....",
        "....#...."
    };

    /** A chosen place of the 3x3 grid and a finished step. */
    static final String[] CHECK = {
        "........#", ".......##", "#.....##.", "##...##..", ".##.##...", "..###....", "...#....."
    };

    /** Arrows that move an edge by one step. */
    static final String[] UP = {
        "....#....", "...###...", "..#####..", ".#######.", "....#....", "....#....", "....#...."
    };

    static final String[] DOWN = {
        "....#....", "....#....", "....#....", ".#######.", "..#####..", "...###...", "....#...."
    };

    static final String[] LEFT = {"...#...", "..##...", ".######", "###....", ".######", "..##...", "...#..."};

    static final String[] RIGHT = {"...#...", "...##..", "######.", "#######", "######.", "...##..", "...#..."};

    private PixelIcons() {}

    /** A pixel icon centred on an empty button, with a one-pixel shadow like the button labels. */
    static void renderIcon(GuiGraphicsExtractor g, String[] icon, Button button, int color) {
        renderIcon(
                g,
                icon,
                button.getX() + (button.getWidth() - icon[0].length()) / 2,
                button.getY() + (button.getHeight() - icon.length) / 2,
                color);
    }

    static void renderIcon(GuiGraphicsExtractor g, String[] icon, int x, int y, int color) {
        int shadow = 0xFF000000 | (color & 0xFCFCFC) >> 2;
        for (int row = 0; row < icon.length; row++)
            for (int column = 0; column < icon[row].length(); column++)
                if (icon[row].charAt(column) == '#')
                    g.fill(x + column + 1, y + row + 1, x + column + 2, y + row + 2, shadow);
        for (int row = 0; row < icon.length; row++)
            for (int column = 0; column < icon[row].length(); column++)
                if (icon[row].charAt(column) == '#') g.fill(x + column, y + row, x + column + 1, y + row + 1, color);
    }
}
