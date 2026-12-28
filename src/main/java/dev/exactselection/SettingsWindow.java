package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.SelectionTip.shown;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** The settings window: what is shown, what saves at once, how copied numbers are rounded and the tool's keys. */
final class SettingsWindow extends UiPart {
    /** Where the parts stand, down from the window's top. */
    private static final int HEAD = 31, KEY_HEAD = 160, KEYS = 172, KEY_ROW = 20, COLUMN = 111;
    /** The two columns of keys on a low screen: the second holds the longer names. */
    private static final int LEFT_KEYS = 90, RIGHT_KEYS = 122, BETWEEN_KEYS = 96;

    SkinButton areaMapVisibility,
            areaMinimapVisibility,
            areaNames,
            keySearch,
            keyContour,
            keyRuler,
            keyUnits,
            tutorialButton;
    SettingsControls controls;
    /** The key binding waiting for its new key; null when none is. */
    KeyMapping listening;
    /** Why the last pressed key was not taken; null when it was. */
    private Component refused;

    /** A key binding with its row's name and button. */
    private record Key(KeyMapping mapping, String label, SkinButton button) {}

    final Window window = new Window() {
        @Override
        int width() {
            return Windows.DOCKED_WIDTH;
        }

        @Override
        int height() {
            return KEYS + keyRows() * KEY_ROW + 6;
        }

        @Override
        String title() {
            return "tool_settings";
        }

        @Override
        void show() {
            ui.show(true, areaMapVisibility, areaMinimapVisibility, areaNames, tutorialButton);
            controls.show(ui);
            SavedAreaStore.State state = ui.areaStore.state();
            areaMapVisibility.on = state.showOnMap();
            areaMinimapVisibility.on = state.showOnMinimap();
            areaNames.on = state.showNames();
            areaMapVisibility.active = areaMinimapVisibility.active = areaNames.active = !ui.loadFailed;
            for (Key key : keys()) {
                ui.show(true, key.button());
                key.button()
                        .setMessage(
                                key.mapping() == listening
                                        ? Component.literal("…")
                                        : key.mapping().getTranslatedKeyMessage());
                key.button().on = key.mapping() == listening;
            }
        }

        @Override
        void layout(Rect r, int buttonY) {
            int x = r.x() + 8, y = r.y();
            // In the title's row, left of the cross: the window has no height to spare.
            int tutorial = Math.min(90, tutorialButton.fittingWidth(ui.mc.font));
            place(tutorialButton, r.right() - 24 - tutorial, y + 5, tutorial, 16);
            place(areaMapVisibility, x, y + 43, 105, 18);
            place(areaMinimapVisibility, x, y + 61, 105, 18);
            place(areaNames, x, y + 79, 105, 18);
            controls.layout(x + COLUMN, y + 43, x, y + 118);
            // A low screen puts the keys in two columns.
            boolean paired = keyRows() == 2;
            int i = 0;
            for (Key key : keys()) {
                int row = paired ? i / 2 : i;
                int width = Math.min(
                        paired ? 44 : 100,
                        Math.max(22, ui.mc.font.width(key.button().getMessage()) + 10));
                int right = !paired ? r.right() - 8 : x + (i % 2 == 0 ? LEFT_KEYS : BETWEEN_KEYS + RIGHT_KEYS);
                place(key.button(), right - width, y + KEYS + row * KEY_ROW, width, 18);
                i++;
            }
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            Font font = ui.mc.font;
            int x = r.x() + 8, y = r.y();
            g.text(font, ui.tr("set_show"), x, y + HEAD, Skin.MUTED, false);
            controls.render(g, font, x + COLUMN, y + HEAD, x, y + 106);
            g.text(font, ui.tr("set_keys"), x, y + KEY_HEAD, Skin.MUTED, false);
            if (refused != null) {
                String text = Skin.fit(font, refused.getString(), r.width() - 80);
                g.text(font, text, r.right() - 8 - font.width(text), y + KEY_HEAD, Skin.RED, false);
            }
            boolean paired = keyRows() == 2;
            int i = 0;
            for (Key key : keys()) {
                int row = paired ? i / 2 : i;
                boolean second = paired && i % 2 == 1;
                int column = !paired ? r.width() - 16 : second ? RIGHT_KEYS : LEFT_KEYS;
                g.text(
                        font,
                        Skin.fit(
                                font,
                                ui.tr(key.label()).getString(),
                                column - key.button().getWidth() - 4),
                        second ? x + BETWEEN_KEYS : x,
                        y + KEYS + row * KEY_ROW + 5,
                        Skin.TEXT,
                        true);
                i++;
            }
        }

        @Override
        boolean key(KeyEvent event) {
            if (listening == null) return false;
            if (event.key() != InputConstants.KEY_ESCAPE) bind(InputConstants.getKey(event));
            listening = null;
            return true;
        }
    };

    SettingsWindow(ExactSelectionController ui) {
        super(ui);
    }

    /** Forgets a half-finished rebinding when the window opens. */
    void reset() {
        listening = null;
        refused = null;
    }

    private int keyRows() {
        return ui.screen.height - 8 >= KEYS + 4 * KEY_ROW + 6 ? 4 : 2;
    }

    private List<Key> keys() {
        return List.of(
                new Key(ToolKeys.SEARCH, "tool_search", keySearch),
                new Key(ToolKeys.POLYGON, "tool_contour", keyContour),
                new Key(ToolKeys.RULER, "tool_ruler", keyRuler),
                new Key(ToolKeys.UNITS, "set_units_key", keyUnits));
    }

    /** Gives the waiting binding a key, unless another of the tool's four has it. */
    private void bind(InputConstants.Key key) {
        for (Key other : keys())
            if (other.mapping() != listening && other.mapping().saveString().equals(key.getName())) {
                refused = ui.tr("key_taken", key.getDisplayName());
                return;
            }
        listening.setKey(key);
        KeyMapping.resetMapping();
        ui.mc.options.save();
    }

    void createSettingsWidgets() {
        tutorialButton = ui.add(SkinButton.of(
                Skin.Kind.NORMAL, null, ui.tr("tutorial_button"), button -> ui.tutorial.start(Tutorial.Part.BASICS)));
        areaMapVisibility = lamp("set_on_map", "area_map_tooltip", ui.areaEdits::toggleAreaMapVisibility);
        areaMinimapVisibility =
                lamp("set_on_minimap", "area_minimap_tooltip", ui.areaEdits::toggleAreaMinimapVisibility);
        areaNames = lamp("set_names", "area_names_tooltip", ui.areaEdits::toggleAreaNames);
        controls = new SettingsControls(ui.autosave, ui::add);
        keySearch = keyButton(ToolKeys.SEARCH);
        keyContour = keyButton(ToolKeys.POLYGON);
        keyRuler = keyButton(ToolKeys.RULER);
        keyUnits = keyButton(ToolKeys.UNITS);
    }

    private SkinButton lamp(String key, String tooltip, Runnable action) {
        SkinButton lamp = ui.add(new SkinButton(SkinButton.Look.LAMP, null, ui.tr(key), button -> action.run()));
        ui.tip(lamp, ui.tr(tooltip));
        return lamp;
    }

    private SkinButton keyButton(KeyMapping mapping) {
        return ui.add(SkinButton.of(Skin.Kind.NORMAL, null, Component.empty(), button -> {
            listening = mapping;
            refused = null;
        }));
    }

    /** The example under the rounding buttons: an area with a fraction and what copying makes of it. */
    static Component example(ModSettings settings) {
        String area = shown("10393.6");
        return settings.rounding() == ModSettings.Rounding.EXACT
                ? Component.translatable("exactselection.set_example_exact", area)
                : Component.translatable("exactselection.set_example", area, shown(settings.rounded(10393.6)));
    }
}
