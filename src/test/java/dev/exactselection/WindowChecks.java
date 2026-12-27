package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import xaero.map.gui.GuiMap;

/** The waypoint, color and export windows. */
final class WindowChecks {
    private WindowChecks() {}

    static void checkExportNotice(ExactSelectionController controller, GuiMap map, Path directory) throws Exception {
        Toasts toasts = (Toasts) get(controller, "toasts");
        // Earlier scenarios exported files; this one starts without any messages.
        toasts.shown.clear();
        controller.updateVisibility();
        require(fileToast(controller) == null, "A file is offered before an export");
        Method completed = declared("exportCompleted", AreaExportService.Result.class);
        completed.setAccessible(true);
        Path first = directory.resolve("export with spaces.png");
        Files.write(first, new byte[] {1});
        completed.invoke(receiver(controller, completed), new AreaExportService.Result(first, 100, 200));
        controller.updateVisibility();
        Toasts.Toast toast = fileToast(controller);
        require(
                toast != null && toast.text.getString().equals("100 × 200"),
                "Successful export did not offer to show the file");
        require(
                !get(controller, "message").toString().contains(directory.toString()),
                "Full export path leaked into the strip");
        // Messages in the strip come and go; the offer stays for its own time.
        set(controller, "message", "x");
        call(controller, "expireMessage");
        set(controller, "messageShownAt", net.minecraft.util.Util.getMillis() - 7000);
        call(controller, "expireMessage");
        require(get(controller, "message").equals(""), "An expired message was kept");
        require(fileToast(controller) == toast, "The offer went away with a message");
        int width = map.width, height = map.height;
        for (int[] size : new int[][] {{800, 450}, {640, 360}, {480, 270}, {427, 240}}) {
            map.width = size[0];
            map.height = size[1];
            checkMainLayout(controller, map);
        }
        map.width = width;
        map.height = height;
        // It stays over a window opened meanwhile, and after that window closes.
        press(controller, "areasButton");
        require(fileToast(controller) == toast, "Opening a window dropped the offer");
        press(controller, "managementClose");
        toast.shownAt = net.minecraft.util.Util.getMillis() - 9000;
        toasts.tick(0, 0);
        require(fileToast(controller) == null, "An old message was kept");
        Path second = directory.resolve("new export.png");
        Files.write(second, new byte[] {2});
        completed.invoke(receiver(controller, completed), new AreaExportService.Result(second, 300, 400));
        controller.updateVisibility();
        Files.delete(second);
        Rect card = toasts.rect(toasts.shown.size() - 1);
        mapClick(controller, card.right() - 9, card.y() + 18, InputConstants.MOUSE_BUTTON_LEFT);
        controller.updateVisibility();
        require(
                fileToast(controller) == null
                        && get(controller, "message").toString().contains("export_file_missing"),
                "Missing file did not produce a useful message");
        set(controller, "message", "");
        System.out.println(
                "PASS: exported file offered in a message, latest PNG path, responsive layouts, and missing-file handling");
    }

    static void checkWaypointManagement(
            GuiMap map, MapBridge bridge, Minecraft minecraft, SavedAreaStore store, MapBridge.Context context)
            throws Exception {
        FakeWaypoints access = new FakeWaypoints();
        ExactSelectionController controller = new ExactSelectionController(map, bridge, minecraft, store, access);
        autosaveProperties(controller);
        controller.init();
        SelectionState selection = (SelectionState) get(controller, "state");
        selection.enable();
        set(controller, "context", context);
        set(controller, "historyContext", context);
        call(controller, "updateVisibility");
        try {
            press(controller, "pointsButton");
            checkLayout(controller);
            Set<?> chosen = (Set<?>) get(controller, "chosenPoints");
            require(chosen.isEmpty(), "Opening all waypoints selected the entire set");
            require(
                    !((Button) get(controller, "pointDelete")).active,
                    "Entire set can be deleted without explicit selection");
            require(
                    !((Button) get(controller, "scopeSelection")).active,
                    "The frame's waypoints are offered without a frame");
            clickRow(controller, 0, 0);
            rename(controller, map, "Renamed");
            require(
                    access.points.get(0).name().equals("Renamed")
                            && access.points.get(1).name().equals("Second")
                            && window(controller).equals("WAYPOINTS"),
                    "Waypoint rename changed unselected points or closed the window");
            key(controller, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
            require(access.points.get(0).name().equals("First"), "Waypoint rename undo failed");
            clickDye(controller, 2);
            require(
                    access.points.get(0).color() == 2
                            && access.points.get(1).color() == 0
                            && window(controller).equals("WAYPOINTS"),
                    "Waypoint dyes did not edit only the chosen rows");
            press(controller, "pointHide");
            require(
                    access.points.get(0).disabled() && !access.points.get(1).disabled(),
                    "Hide did not switch off the chosen waypoint alone");
            require(
                    ((Button) get(controller, "pointHide"))
                            .getMessage()
                            .getString()
                            .contains("button_show"),
                    "A hidden waypoint does not offer to be shown");
            press(controller, "pointHide");
            require(!access.points.get(0).disabled(), "Show did not switch the waypoint back on");
            key(controller, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
            require(access.points.get(0).disabled(), "Showing cannot be undone");
            key(controller, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
            require(!access.points.get(0).disabled(), "Hiding cannot be undone");
            // F2 opens the name field in place of the buttons, and Esc only closes it.
            key(controller, InputConstants.KEY_F2, 0);
            controller.updateVisibility();
            require(
                    text(controller, 8).visible && !((Button) get(controller, "pointDelete")).visible,
                    "F2 did not open the name field in place of the buttons");
            checkLayout(controller);
            key(controller, InputConstants.KEY_ESCAPE, 0);
            controller.updateVisibility();
            require(
                    !text(controller, 8).visible && window(controller).equals("WAYPOINTS"),
                    "Esc did not close the name field alone");
            clickRow(controller, 2, InputConstants.MOD_SHIFT);
            require(chosen.size() == 3, "Shift did not choose the range");
            clickRow(controller, 1, InputConstants.MOD_CONTROL);
            require(chosen.size() == 2, "Ctrl did not toggle one row");
            clickRow(controller, 0, 0);
            require(chosen.size() == 1, "A plain click did not choose its row alone");
            key(controller, InputConstants.KEY_A, InputConstants.MOD_CONTROL);
            require(chosen.size() == 3, "Ctrl+A did not choose every listed waypoint");
            clickRow(controller, 0, 0);
            access.points.set(0, access.points.get(0).with("External", 2));
            rename(controller, map, "Stale attempt");
            require(
                    access.points.get(0).name().equals("External")
                            && get(controller, "message").toString().contains("changed"),
                    "Stale waypoint edit was not rejected");
            key(controller, InputConstants.KEY_DELETE, 0);
            require(
                    access.points.size() == 2 && window(controller).equals("WAYPOINTS"),
                    "Waypoint delete did not retain the management window");
            key(controller, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
            require(access.points.size() == 3, "Waypoint deletion cannot be undone from its window");
            require(
                    ((List<?>) call(controller, "filteredPoints")).size() == 3,
                    "The window's list did not follow the undone deletion");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            require(window(controller).equals("NONE"), "Esc did not close the waypoint window");
            selection.set(new SelectionBounds(-1, -1, 15, 15));
            call(controller, "updateSelection");
            call(controller, "updateVisibility");
            press(controller, "pointsButton");
            require(chosen.size() == 2, "Opening selection did not select its two waypoints");
            press(controller, "scopeAll");
            require(chosen.size() == 2, "Entire-set switch unexpectedly selected more points");
            press(controller, "scopeSelection");
            require(chosen.size() == 2, "Selection scope did not select the contained points");
            text(controller, 6).setValue("Second");
            rename(controller, map, "Filtered");
            require(
                    access.points.stream()
                                            .filter(p -> p.name().equals("Filtered"))
                                            .count()
                                    == 1
                            && access.points.stream().anyMatch(p -> p.name().equals("External")),
                    "Waypoint rename ignored the name filter");
            text(controller, 6).setValue("");
            call(controller, "updateVisibility");
            for (int[] size : List.of(new int[] {320, 240}, new int[] {480, 270}, new int[] {960, 540})) {
                map.width = size[0];
                map.height = size[1];
                controller.init();
                checkLayout(controller);
            }
            key(controller, InputConstants.KEY_ESCAPE, 0);
            System.out.println(
                    "PASS: safe waypoint management, row choice, rename/color/hide/delete, undo, stale snapshot guards and scope");
        } finally {
            @SuppressWarnings("unchecked")
            List<AbstractWidget> added = (List<AbstractWidget>) get(controller, "widgets");
            map.children().removeIf(added::contains);
            map.width = 640;
            map.height = 360;
        }
    }

    private static void clickRow(ExactSelectionController controller, int index, int modifiers) throws Exception {
        controller.updateVisibility();
        Rect row = controller.waypointsWindow.rowRect(index);
        controller.mouseClicked(left(row.x() + 30, row.y() + 5, modifiers), false);
        controller.mouseReleased(left(row.x() + 30, row.y() + 5, modifiers));
        controller.updateVisibility();
    }

    private static void clickDye(ExactSelectionController controller, int color) throws Exception {
        Rect dye = controller.waypointsWindow.dyeRect(color);
        controller.mouseClicked(left(dye.x() + 4, dye.y() + 4, 0), false);
        controller.mouseReleased(left(dye.x() + 4, dye.y() + 4, 0));
        controller.updateVisibility();
    }

    /** The Name button, the typed name, Enter. */
    private static void rename(ExactSelectionController controller, GuiMap map, String name) throws Exception {
        press(controller, "pointRename");
        enter(controller, map, 8, name);
        controller.updateVisibility();
    }

    static void checkWaypointRows(ExactSelectionController controller) throws Exception {
        List<WaypointAccess.Point> points = new ArrayList<>();
        for (int i = 0; i < 30; i++)
            points.add(new WaypointAccess.Point(new Object(), i, 64, i, "Point " + i, false, true));
        set(controller, "pending", new WaypointAccess.Snapshot(new Object(), new Object(), "set", points));
        set(controller, "dialog", dialog(controller, "WAYPOINTS"));
        set(controller, "modalScroll", 0);
        call(controller, "updateVisibility");
        Set<?> chosen = (Set<?>) get(controller, "chosenPoints");
        chosen.clear();
        try {
            WaypointsWindow window = controller.waypointsWindow;
            int rows = window.rows();
            require(rows >= 3 && rows <= 10 && window.rowRect(rows) == null, "The list shows " + rows + " rows");
            Rect last = window.rowRect(rows - 1), first = window.rowRect(0);
            controller.mouseClicked(left(last.x() + 30, last.bottom() - 1, 0), false);
            require(
                    chosen.size() == 1 && chosen.contains(points.get(rows - 1).identity()),
                    "Last visible waypoint row is not clickable");
            controller.mouseClicked(left(last.x() + 30, last.bottom() + 4, 0), false);
            require(chosen.size() == 1, "Clicking below the waypoint list chose a hidden row");
            // The scrollbar stands beside the rows.
            controller.mouseClicked(left(last.right() + 8, last.bottom() - 1, 0), false);
            require(
                    (Integer) get(controller, "modalScroll") == 30 - rows && chosen.size() == 1,
                    "Clicking the bottom of the scrollbar did not scroll to the end (or chose a row)");
            controller.mouseReleased(left(first.right() + 8, first.y(), 0));
            require(
                    (Integer) get(controller, "modalScroll") == 0 && !(Boolean) get(controller, "scrollbarDragging"),
                    "Dragging the scrollbar thumb to the top did not scroll back");
        } finally {
            chosen.clear();
            set(controller, "pending", null);
            set(controller, "dialog", dialog(controller, "NONE"));
            call(controller, "updateVisibility");
        }
        System.out.println("PASS: waypoint rows accept clicks only where they are drawn");
    }

    static void checkColorPicker(ExactSelectionController controller) throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        int previous = (Integer) get(controller, "newAreaColor");
        try {
            require(
                    AreaPalette.hsv(0, 1, 1) == 0xFF0000
                            && AreaPalette.hsv(1 / 3.0, 1, 1) == 0x00FF00
                            && AreaPalette.hsv(0.5, 0, 0.5) == 0x808080,
                    "HSV conversion is wrong");
            for (int color : AreaPalette.COLORS) {
                double[] hsv = AreaPalette.toHsv(color);
                require(
                        AreaPalette.hsv(hsv[0], hsv[1], hsv[2]) == color,
                        "HSV round trip changed " + AreaPalette.format(color));
            }
            selection.enable();
            selection.set(new SelectionBounds(0, 0, 9, 9));
            call(controller, "openAreaNameDialog");
            EditBox code = ((EditBox[]) get(controller, "dialogFields"))[9];
            int[] r = dialogRect(controller);
            require(r[2] == 234 && r[3] == 295, "The new area window has another size");
            checkLayout(controller);
            // The picker lies in the window. A third along the hue bar is green; the square's top right is full.
            controller.mouseClicked(left(r[0] + 10 + 71, r[1] + 199, 0), false);
            controller.mouseReleased(left(r[0] + 10 + 71, r[1] + 199, 0));
            controller.mouseClicked(left(r[0] + 223, r[1] + 124, 0), false);
            controller.mouseReleased(left(r[0] + 250, r[1] + 100, 0));
            require(
                    (Integer) get(controller, "newAreaColor") == 0x00FF00
                            && code.getValue().equals("#00FF00"),
                    "Picking in the window did not give a full green at once: "
                            + AreaPalette.format((Integer) get(controller, "newAreaColor")));
            // A low screen keeps the code and the recent colors; "+" opens the square over the dyes.
            int height = controller.screen.height;
            controller.screen.height = 240;
            controller.init();
            r = dialogRect(controller);
            require(r[3] == 205, "A low screen did not drop the square and the hue bar");
            checkLayout(controller);
            controller.mouseClicked(left(r[0] + 70, r[1] + 127, 0), false);
            controller.mouseReleased(left(r[0] + 70, r[1] + 127, 0));
            controller.updateVisibility();
            require(controller.colorPick.isOpen(), "\"+\" did not open the picker");
            Rect popup = controller.colorPick.popup();
            controller.mouseClicked(left(popup.x() + 8, popup.y() + 71, 0), false);
            controller.mouseReleased(left(popup.x() + 8, popup.y() + 71, 0));
            require(controller.newAreaWindow.previewColor() == 0, "The map does not show the popup's color");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            require(
                    window(controller).equals("AREA_NAME") && (Integer) get(controller, "newAreaColor") == 0x00FF00,
                    "Esc in the picker changed the color or left the save window");
            controller.mouseClicked(left(r[0] + 70, r[1] + 127, 0), false);
            controller.mouseReleased(left(r[0] + 70, r[1] + 127, 0));
            controller.updateVisibility();
            popup = controller.colorPick.popup();
            controller.mouseClicked(left(popup.x() + 8, popup.y() + 71, 0), false);
            controller.mouseReleased(left(popup.x() + 8, popup.y() + 71, 0));
            key(controller, InputConstants.KEY_RETURN, 0);
            controller.updateVisibility();
            // The resize above made new fields.
            code = ((EditBox[]) get(controller, "dialogFields"))[9];
            require(
                    window(controller).equals("AREA_NAME")
                            && (Integer) get(controller, "newAreaColor") == 0
                            && code.getValue().equals("#000000"),
                    "Enter in the picker did not hand black back to the save window");
            controller.screen.height = height;
            controller.init();
            key(controller, InputConstants.KEY_ESCAPE, 0);
            require(!window(controller).equals("AREA_NAME"), "Esc did not close the save window");
            set(controller, "dialog", dialog(controller, "NONE"));
            // The zone color window has a preview too; the picker's Apply recolors the zone at once.
            SavedAreaStore store = (SavedAreaStore) get(controller, "areaStore");
            SavedAreaStore.State savedAreas = store.state();
            var area = SavedAreaStore.create("Picked", new SelectionBounds(0, 0, 9, 9), 0x123456, 25, null);
            store.replace(new SavedAreaStore.State(List.of(area), List.of()));
            try {
                selection.load(area.geometry(), area.id());
                call(controller, "openQuickColor");
                r = dialogRect(controller);
                controller.mouseClicked(left(r[0] + r[2] - 146 + 2, r[1] + 115, 0), false);
                require(window(controller).equals("PICKER"), "The zone color preview did not open the picker");
                int[] square = pickerRect("pickerSquare", dialogRect(controller));
                controller.mouseClicked(left(square[0], square[1] + square[3] - 1, 0), false);
                controller.mouseReleased(left(square[0], square[1] + square[3] - 1, 0));
                press(controller, "modalApply");
                require(
                        window(controller).equals("NONE")
                                && store.state().areas().get(0).color() == 0,
                        "Apply in the picker did not recolor the zone: "
                                + AreaPalette.format(
                                        store.state().areas().get(0).color()));
            } finally {
                store.replace(savedAreas);
                ((SelectionHistory) get(controller, "history")).clear();
            }
        } finally {
            set(controller, "dialog", dialog(controller, "NONE"));
            set(controller, "newAreaColor", previous);
            selection.restore(initial);
            call(controller, "updateVisibility");
        }
        System.out.println(
                "PASS: color picker from the save and zone color previews: HSV conversion, hue bar, square with clamping, Esc and Apply");
    }

    static void checkExportWindow(ExactSelectionController controller, GuiMap map, Path directory) throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        MapExport export = (MapExport) get(controller, "mapExport");
        Object loadedFont = get(controller, "pixelFont");
        try {
            selection.set(new SelectionBounds(0, 0, 99, 49));
            call(controller, "updateVisibility");
            press(controller, "selectionExportButton");
            require(window(controller).equals("EXPORT"), "Selection export did not open the viewfinder");
            Path defaultFolder = directory
                    .resolve("xaero-exact-selection")
                    .resolve("map-exports")
                    .toAbsolutePath();
            require(
                    export.folder.getValue().isEmpty()
                            && export.folder().equals(defaultFolder)
                            && !export.folder.visible,
                    "Default export folder must remain an empty field resolving to the default path: "
                            + export.folder.getValue());
            require(export.run.visible && export.run.active, "Export is unavailable for a small selection");
            // The viewfinder lies over the map, so the hotbar stays in the middle of the screen.
            Hotbar hotbar = (Hotbar) get(controller, "hotbar");
            require(
                    Math.abs(hotbar.bar.x()
                                    + hotbar.bar.right()
                                    - ((net.minecraft.client.gui.screens.Screen) get(controller, "screen")).width)
                            <= 1,
                    "The hotbar is off centre under the viewfinder: " + hotbar.bar);
            require(
                    export.ownFill.visible && !export.ownFill.active && export.unfilledArea() == null,
                    "A plain selection offered to drop its own area fill");
            set(controller, "pixelFont", null);
            call(controller, "updateVisibility");
            require(!export.labels.active, "Names are offered without the game's font");
            set(controller, "pixelFont", new PixelFont(Map.of()));
            call(controller, "updateVisibility");
            ExportPreferences preferences = export.preferences;
            require(
                    preferences.areas && export.areas.visible && export.areas.active && export.labels.active,
                    "Export must include areas by default");
            boolean previousLabels = preferences.labels;
            press(controller, export.areas, "areas");
            require(
                    !preferences.areas && !export.labels.active && preferences.labels == previousLabels,
                    "Hiding exported areas must disable labels without losing their preference");
            require(!ExportPreferences.load(directory).areas, "Area export visibility was not remembered");
            key(controller, InputConstants.KEY_O, 0);
            require(
                    preferences.areas && export.labels.active && preferences.labels == previousLabels,
                    "Enabling exported areas did not restore the label control");
            key(controller, InputConstants.KEY_L, 0);
            require(preferences.labels != previousLabels, "L did not switch the names");
            key(controller, InputConstants.KEY_L, 0);
            int scale = preferences.scale;
            press(controller, export.scale, "scale");
            require(
                    preferences.scale != scale && export.windowScale == preferences.scale,
                    "The scale's name did not take the next scale");
            scale = preferences.scale;
            key(controller, InputConstants.KEY_M, 0);
            require(preferences.scale != scale, "M did not take the next scale");
            Rect eight = export.valueRect(MapExport.Choice.SCALE, 3);
            mapClick(controller, eight.x() + 2, eight.y() + 2, InputConstants.MOUSE_BUTTON_LEFT);
            require(preferences.scale == 8 && export.windowScale == 8, "A click on a value did not take it");
            boolean night = preferences.night;
            press(controller, export.time, "time");
            require(preferences.night != night, "Day/night did not toggle");
            key(controller, InputConstants.KEY_T, 0);
            require(preferences.night == night, "T did not toggle day and night");
            export.folder.setValue("relative/path");
            call(controller, "updateVisibility");
            require(!export.run.active, "A relative folder can be exported to");
            export.folder.setValue("");
            call(controller, "updateVisibility");
            require(export.run.active && export.folder().equals(defaultFolder), "An empty folder is not the default");
            set(controller, "typing", true);
            call(controller, "updateVisibility");
            require(export.folder.visible, "Without a system folder picker no path can be typed");
            export.exportRunning = true;
            call(controller, "updateVisibility");
            require(!export.run.active, "A second picture can be taken while one is being written");
            require(
                    ((Hotbar) get(controller, "hotbar")).toolName().getString().contains("shot_running"),
                    "The strip does not say a picture is being taken");
            export.exportRunning = false;
            for (int[] size :
                    List.of(new int[] {427, 240}, new int[] {480, 270}, new int[] {960, 540}, new int[] {640, 360})) {
                map.width = size[0];
                map.height = size[1];
                // Screen.rebuildWidgets clears the old widgets before init() adds new ones.
                for (String name : List.of("children", "narratables", "renderables"))
                    ((List<?>) get(map, name)).clear();
                controller.init();
                call(controller, "updateVisibility");
                Rect options = export.optionsRect();
                require(
                        options.x() >= 0
                                && options.y() >= 0
                                && options.right() <= map.width
                                && options.bottom() <= map.height,
                        "The choices leave a screen of " + map.width + "x" + map.height + ": " + options);
                for (AbstractWidget widget :
                        List.of(export.run, export.pick, export.openFolder, export.scale, export.ownFill))
                    require(
                            widget.getX() >= 0
                                    && widget.getY() >= 0
                                    && widget.getX() + widget.getWidth() <= map.width
                                    && widget.getY() + widget.getHeight() <= map.height,
                            widget.getMessage().getString() + " leaves a screen of " + map.width + "x" + map.height);
            }
            key(controller, InputConstants.KEY_ESCAPE, 0);
            require(window(controller).equals("NONE"), "Esc did not close the viewfinder back to the map");
            // Exporting a saved area can leave out that area's own fill; the choice is remembered.
            SavedAreaStore store = (SavedAreaStore) get(controller, "areaStore");
            SavedAreaStore.State savedAreas = store.state();
            var own = SavedAreaStore.create("Own", new SelectionBounds(0, 0, 99, 49), 0x123456, 40, null);
            store.replace(new SavedAreaStore.State(List.of(own), List.of()));
            try {
                selection.load(own.geometry(), own.id());
                call(controller, "updateVisibility");
                press(controller, "selectionExportButton");
                require(
                        export.ownFill.active && export.unfilledArea() == null,
                        "Exporting a saved area did not offer its own fill, on by default");
                key(controller, InputConstants.KEY_F, 0);
                require(own.id().equals(export.unfilledArea()), "Turning off the area's fill did not reach the export");
                require(!ExportPreferences.load(directory).ownFill, "The area's own fill choice was not remembered");
                press(controller, export.areas, "areas");
                require(
                        !export.ownFill.active && export.unfilledArea() == null,
                        "The fill switch works with areas hidden");
                press(controller, export.areas, "areas");
                press(controller, export.ownFill, "ownFill");
                key(controller, InputConstants.KEY_ESCAPE, 0);
            } finally {
                store.replace(savedAreas);
            }
            preferences.scale = 4;
            selection.set(new SelectionBounds(0, 0, 3999, 3999));
            call(controller, "updateVisibility");
            press(controller, "selectionExportButton");
            require(
                    window(controller).equals("EXPORT"),
                    "The viewfinder did not reopen; message=" + get(controller, "message"));
            require(!export.run.active, "An image above the pixel limit can be exported");
            require(
                    export.windowScale == 1 && preferences.scale == 4,
                    "A large area lowered the remembered export scale instead of only this window's");
            key(controller, InputConstants.KEY_ESCAPE, 0);
        } finally {
            set(controller, "pixelFont", loadedFont);
            set(controller, "dialog", dialog(controller, "NONE"));
            selection.restore(initial);
            call(controller, "updateVisibility");
        }
        System.out.println(
                "PASS: viewfinder with default folder, path validation, keys and values, own area fill, size limit and responsive layout");
    }
}
