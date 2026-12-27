package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import xaero.map.gui.GuiMap;

/** The hotbar, the key hints and the tooltip beside the selection. */
final class PanelChecks {
    private PanelChecks() {}

    static void checkHintFitting(ExactSelectionController controller) throws Exception {
        Font font = ((Minecraft) get(controller, "mc")).font;
        Component name = Component.literal("Tool");
        List<Skin.Hint> hints = List.of(
                new Skin.Hint("Enter", Component.literal("save")),
                new Skin.Hint("RMB", Component.literal("actions")),
                new Skin.Hint("J", Component.literal("search")));
        int all = Skin.hintsWidth(font, name, hints);
        require(Hotbar.fitted(font, name, hints, all).equals(hints), "Hints that fit were dropped");
        require(Hotbar.fitted(font, name, hints, all - 1).equals(hints.subList(0, 2)), "The last hint goes first");
        require(Hotbar.fitted(font, name, hints, 10).isEmpty(), "A strip too narrow for hints keeps only the name");
        System.out.println("PASS: hints are dropped from the end until the strip fits");
    }

    static void checkSelectionPanel(ExactSelectionController controller, GuiMap map) throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot snapshot = selection.snapshot();
        call(controller, "updateVisibility");
        Button export = (Button) get(controller, "selectionExportButton");
        require(export.visible && export.active, "Finished unsaved selection cannot be exported");
        for (String name : List.of("dirty", "dragging", "loadFailed")) {
            set(controller, name, true);
            call(controller, "updateVisibility");
            require(!export.active, "Export enabled while " + name);
            set(controller, name, false);
        }
        selection.reset();
        set(controller, "selectedAreaIds", new java.util.LinkedHashSet<String>());
        set(controller, "areaId", null);
        press(controller, "selectionExportButton");
        require(
                window(controller).equals("NONE")
                        && get(controller, "message").toString().contains("nothing_to_export"),
                "Exporting nothing did not say what to do");
        set(controller, "message", "");
        selection.click(0, 0);
        selection.hover(10, 10);
        set(controller, "gesture", new MapGesture.Corners(selection.snapshot(), 0, 0));
        call(controller, "updateVisibility");
        require(!export.active, "Unfinished rectangle can be exported");
        set(controller, "gesture", null);
        selection.setGeometry(
                new PolygonGeometry(List.of(new GridPoint(0, 0), new GridPoint(10, 0), new GridPoint(0, 10))));
        call(controller, "updateVisibility");
        require(export.active, "Finished polygon cannot be exported");
        @SuppressWarnings("unchecked")
        List<GridPoint> draft = (List<GridPoint>) get(polygon(controller), "draft");
        draft.add(new GridPoint(1, 1));
        call(controller, "updateVisibility");
        require(!export.active, "Unfinished polygon can export an old selection");
        draft.clear();
        selection.restore(snapshot);
        int width = map.width, height = map.height;
        // The window sizes the interface has to fit, in GUI units.
        for (int[] size : new int[][] {{800, 450}, {640, 360}, {480, 270}, {427, 240}}) {
            map.width = size[0];
            map.height = size[1];
            checkMainLayout(controller, map);
            Hotbar hotbar = (Hotbar) get(controller, "hotbar");
            require(
                    (hotbar.strip == null) == (size[1] < SelectionTip.LOW_SCREEN),
                    "The hints do not follow the screen's height");
            Rect bar = hotbar.bar;
            require(controller.mouseScrolled(bar.x() + 5, bar.y() + 5, -1), "The wheel over the hotbar zooms the map");
            require(!controller.mouseScrolled(2, bar.y() + 5, -1), "The wheel beside the hotbar is taken");
        }
        map.width = width;
        map.height = height;
        call(controller, "updateVisibility");
        System.out.println("PASS: hotbar, strip and tooltip fit every window size, export slot guards");
    }

    static void checkFramedAreasAndMetrics(ExactSelectionController controller, SavedAreaStore store) throws Exception {
        require(
                SelectionDialogs.formatNumber(10004500.5).equals("10004500.5"),
                "A large value with a fraction was shown in scientific notation");
        require(
                SelectionTip.shown("-1234567.5").equals("−1 234 567.5"),
                "Thousands, the decimal mark or the minus are wrong: " + SelectionTip.shown("-1234567.5"));
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        SavedAreaStore.State saved = store.state();
        var inside = SavedAreaStore.create("Inside", new SelectionBounds(0, 0, 10, 10), 0x123456, 25, null);
        var touching = SavedAreaStore.create("Touching", new SelectionBounds(21, 0, 30, 10), 0x123456, 25, null);
        var far = SavedAreaStore.create(
                "Far",
                new PolygonGeometry(List.of(new GridPoint(100, 100), new GridPoint(120, 100), new GridPoint(100, 120))),
                0x123456,
                25,
                null);
        var crossing = SavedAreaStore.create(
                "Crossing",
                new PolygonGeometry(List.of(new GridPoint(15, -10), new GridPoint(40, -10), new GridPoint(15, 15))),
                0x123456,
                25,
                null);
        try {
            store.replace(new SavedAreaStore.State(List.of(inside, touching, far, crossing), List.of(), true, true));
            selection.set(new SelectionBounds(-5, -5, 20, 20));
            clickTip(controller, "tip_areas_inside");
            require(
                    window(controller).equals("AREAS")
                            && get(controller, "selectedAreaIds")
                                    .equals(new java.util.LinkedHashSet<>(List.of(inside.id(), crossing.id()))),
                    "Areas in selection must check overlapping areas only, not touching or distant ones");
            press(controller, "managementClose");
        } finally {
            store.replace(saved);
            selection.restore(initial);
            ((Set<?>) get(controller, "selectedAreaIds")).clear();
            call(controller, "syncFields");
            call(controller, "updateVisibility");
        }
        System.out.println("PASS: the tooltip counts the areas in the selection by overlap and opens them");
    }

    static void checkSeparateCorners(
            ExactSelectionController controller,
            GuiMap map,
            Minecraft minecraft,
            SavedAreaStore store,
            Allocator unsafe)
            throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot before = selection.snapshot();
        SavedAreaStore.State saved = store.state();
        Object previousKeyboard = get(minecraft, "keyboardHandler");
        ClipboardKeyboard keyboard = (ClipboardKeyboard) unsafe.allocateInstance(ClipboardKeyboard.class);
        set(minecraft, "keyboardHandler", keyboard);
        try {
            SelectionBounds bounds = new SelectionBounds(-120, 340, 56, -78);
            selection.set(bounds);
            call(controller, "syncFields");
            call(controller, "updateVisibility");
            clickTip(controller, "tip_corner_a");
            require("-120 340".equals(keyboard.copied), "Corner A clipboard format is wrong");
            clickTip(controller, "tip_corner_b");
            require("56 -78".equals(keyboard.copied), "Corner B clipboard format is wrong");
            var area = SavedAreaStore.create("Corners", bounds, AreaPalette.DEFAULT, 25, null);
            store.replace(new SavedAreaStore.State(List.of(area), List.of(), true, true));
            press(controller, "areasButton");
            pick(controller, store, area.id());
            call(controller, "layoutDialog");
            Button[] copies = areaCopies(controller);
            // Four corners by direction (north is -Z, west is -X): NW and NE on one line, SW and SE below.
            require(
                    copies[1].visible
                            && copies[7].visible
                            && copies[8].visible
                            && copies[6].visible
                            && copies[1].getY() == copies[7].getY()
                            && copies[8].getY() == copies[6].getY()
                            && copies[1].getY() < copies[8].getY()
                            && copies[1].getX() < copies[7].getX(),
                    "Saved rectangle lacks its four corner buttons");
            checkLayout(controller);
            String[] expected = {"-120 -78", "56 -78", "-120 340", "56 340"};
            int[] order = {1, 7, 8, 6};
            for (int i = 0; i < 4; i++) {
                copies[order[i]].onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
                require(expected[i].equals(keyboard.copied), "Saved corner " + i + " copied " + keyboard.copied);
            }
            var polygon = SavedAreaStore.create(
                    "Polygon",
                    new PolygonGeometry(List.of(new GridPoint(0, 0), new GridPoint(3, 0), new GridPoint(0, 4))),
                    AreaPalette.DEFAULT,
                    25,
                    null);
            store.replace(new SavedAreaStore.State(List.of(polygon), List.of(), true, true));
            pick(controller, store, polygon.id());
            call(controller, "layoutDialog");
            require(
                    copies[1].visible && !copies[6].visible && !copies[7].visible && !copies[8].visible,
                    "Polygon vertex copy exposed rectangle corners");
            copies[1].onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
            require("0 0; 3 0; 0 4".equals(keyboard.copied), "Polygon vertex coordinate pairs must use spaces");
            // Its area is 6 blocks² exactly, its perimeter 12; a sloped one has fractions, copied rounded down, up or
            // exactly.
            var sloped = SavedAreaStore.create(
                    "Sloped",
                    new PolygonGeometry(List.of(new GridPoint(0, 0), new GridPoint(3, 0), new GridPoint(0, 3))),
                    AreaPalette.DEFAULT,
                    25,
                    null);
            store.replace(new SavedAreaStore.State(List.of(sloped), List.of(), true, true));
            pick(controller, store, sloped.id());
            call(controller, "layoutDialog");
            ModSettings settings = (ModSettings) get(controller, "autosave");
            ModSettings.Rounding rounding = settings.rounding();
            try {
                settings.setRounding(ModSettings.Rounding.DOWN);
                double slopedArea = sloped.geometry().area(),
                        perimeter = sloped.geometry().perimeter();
                require(
                        slopedArea != Math.floor(slopedArea) && perimeter != Math.floor(perimeter),
                        "The sloped polygon has whole metrics");
                copies[2].onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
                require(
                        Long.toString((long) Math.floor(slopedArea)).equals(keyboard.copied),
                        "Area was not rounded down: " + keyboard.copied);
                copies[3].onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
                require(
                        Long.toString((long) Math.floor(perimeter)).equals(keyboard.copied),
                        "Perimeter was not rounded down: " + keyboard.copied);
                set(controller, "autosaveOpen", true);
                call(controller, "updateVisibility");
                call(controller, "layoutDialog");
                press(controller, "roundingButton");
                checkLayout(controller);
                require(
                        settings.rounding() == ModSettings.Rounding.UP
                                && ModSettings.load(store.root()).rounding() == ModSettings.Rounding.UP,
                        "Rounding up was not switched on and saved");
                copies[2].onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
                require(
                        Long.toString((long) Math.ceil(slopedArea)).equals(keyboard.copied),
                        "Area was not rounded up: " + keyboard.copied);
                copies[3].onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
                require(
                        Long.toString((long) Math.ceil(perimeter)).equals(keyboard.copied),
                        "Perimeter was not rounded up: " + keyboard.copied);
                press(controller, "roundingButton");
                require(settings.rounding() == ModSettings.Rounding.EXACT, "Rounding did not cycle to none");
                copies[2].onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
                require(keyboard.copied.contains("."), "Exact copying still rounded the area: " + keyboard.copied);
            } finally {
                settings.setRounding(rounding);
                set(controller, "autosaveOpen", false);
            }
            System.out.println(
                    "PASS: A/B corner copying from the tooltip, four compass corners for saved areas, space-separated coordinates, polygon vertices preserved");
        } finally {
            set(minecraft, "keyboardHandler", previousKeyboard);
            store.replace(saved);
            selection.restore(before);
            ((Set<?>) get(controller, "selectedAreaIds")).clear();
            set(controller, "areaId", null);
            set(controller, "dialog", dialog(controller, "NONE"));
            set(controller, "message", "");
            call(controller, "syncFields");
            call(controller, "updateVisibility");
        }
    }
}
