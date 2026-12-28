package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;

import dev.exactselection.ModSettings.Field;
import dev.exactselection.ModSettings.Rounding;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * The settings that the map's window and Mod Menu's screen share: the three lamps of what saves at once and the three
 * ways of rounding copied numbers.
 */
final class SettingsControls {
    final SkinButton autosaveNames, autosaveLook, autosaveBorders, roundUp, roundDown, roundExact;
    private final ModSettings settings;

    /** {@code add} puts a button on the screen. */
    SettingsControls(ModSettings settings, UnaryOperator<SkinButton> add) {
        this.settings = settings;
        autosaveNames = lamp(add, "set_name_group", Field.NAME, Field.GROUP);
        autosaveLook = lamp(add, "set_color_fill", Field.COLOR, Field.OPACITY);
        autosaveBorders = lamp(add, "set_borders", Field.GEOMETRY);
        roundUp = rounding(add, "set_up", Rounding.UP);
        roundDown = rounding(add, "set_down", Rounding.DOWN);
        roundExact = rounding(add, "set_exact", Rounding.EXACT);
    }

    private static Component tr(String key) {
        return Component.translatable("exactselection." + key);
    }

    private SkinButton lamp(UnaryOperator<SkinButton> add, String key, Field... fields) {
        return add.apply(
                new SkinButton(SkinButton.Look.LAMP, null, tr(key), button -> settings.set(!lit(fields), fields)));
    }

    private SkinButton rounding(UnaryOperator<SkinButton> add, String key, Rounding rounding) {
        return add.apply(SkinButton.of(Skin.Kind.NORMAL, null, tr(key), button -> settings.setRounding(rounding)));
    }

    private boolean lit(Field... fields) {
        for (Field field : fields) if (!settings.covers(field)) return false;
        return true;
    }

    /** Shows each button and lights the ones that hold. */
    void update() {
        autosaveNames.on = lit(Field.NAME, Field.GROUP);
        autosaveLook.on = lit(Field.COLOR, Field.OPACITY);
        autosaveBorders.on = lit(Field.GEOMETRY);
        roundUp.on = settings.rounding() == Rounding.UP;
        roundDown.on = settings.rounding() == Rounding.DOWN;
        roundExact.on = settings.rounding() == Rounding.EXACT;
    }

    void show(ExactSelectionController ui) {
        ui.show(true, autosaveNames, autosaveLook, autosaveBorders, roundUp, roundDown, roundExact);
        update();
    }

    /** The lamps stand in a column of 105, the rounding buttons in a row of 218. */
    void layout(int lampX, int lampY, int x, int roundingY) {
        place(autosaveNames, lampX, lampY, 107, 18);
        place(autosaveLook, lampX, lampY + 18, 107, 18);
        place(autosaveBorders, lampX, lampY + 36, 107, 18);
        place(roundUp, x, roundingY, 70, 18);
        place(roundDown, x + 74, roundingY, 70, 18);
        place(roundExact, x + 148, roundingY, 70, 18);
    }

    /** The headings and the rounding example. */
    void render(GuiGraphicsExtractor g, Font font, int lampX, int lampHeadY, int x, int roundingHeadY) {
        g.text(font, tr("set_save_now"), lampX, lampHeadY, Skin.MUTED, false);
        g.text(font, tr("set_fractions"), x, roundingHeadY, Skin.MUTED, false);
        g.text(
                font,
                Skin.fit(font, SettingsWindow.example(settings).getString(), 218),
                x,
                roundingHeadY + 35,
                Skin.MUTED,
                false);
    }
}
