package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import xaero.map.gui.GuiMap;

/** A window docked at the left edge: it keeps what is over it, and the map beside it stays live. */
final class DockChecks {
    private DockChecks() {}

    private static MouseButtonEvent left(double x, double y) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
    }

    private static void drag(ExactSelectionController controller, double x, double y, double toX, double toY) {
        controller.mouseClicked(left(x, y), false);
        controller.mouseReleased(left(toX, toY));
        controller.updateVisibility();
    }

    /** A window goes where its title is dragged, stays on the screen and keeps the place; the hotbar stands. */
    static void checkMovedWindow(ExactSelectionController controller, GuiMap map) throws Exception {
        int width = map.width, height = map.height;
        UiState uiState = (UiState) get(controller, "uiState");
        Hotbar hotbar = (Hotbar) get(controller, "hotbar");
        SelectionState selection = (SelectionState) get(controller, "state");
        boolean enabled = selection.enabled();
        try {
            if (!enabled) selection.enable();
            map.width = 960;
            map.height = 540;
            controller.windows.openDialog(ExactSelectionController.Dialog.SETTINGS);
            controller.updateVisibility();
            int centered = 480 - 140;
            require(hotbar.bar.x() == centered, "The hotbar moved on a wide screen: " + hotbar.bar);
            int[] start = dialogRect(controller);
            drag(controller, start[0] + 40, start[1] + 8, start[0] + 41, start[1] + 9);
            require(uiState.places.isEmpty(), "A click on the title moved the window");

            drag(controller, start[0] + 40, start[1] + 8, start[0] + 540, start[1] - 2);
            int[] moved = dialogRect(controller);
            require(moved[0] == start[0] + 500 && moved[1] == start[1] - 10, "The window did not follow its title");
            require(uiState.places.containsKey("SETTINGS"), "The window's place was not kept");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            controller.windows.openDialog(ExactSelectionController.Dialog.SETTINGS);
            controller.updateVisibility();
            require(dialogRect(controller)[0] == moved[0], "The window forgot its place");

            drag(controller, moved[0] + 40, moved[1] + 8, 5000, 5000);
            int[] corner = dialogRect(controller);
            require(
                    corner[0] + corner[2] == map.width && corner[1] + corner[3] == map.height - 4,
                    "A dragged window left the screen");
            require(
                    hotbar.bar != null && !hotbar.bar.overlaps(new Rect(corner[0], corner[1], corner[2], corner[3])),
                    "The hotbar stayed under a window dragged onto it: " + hotbar.bar);
            map.width = 480;
            map.height = 270;
            controller.updateVisibility();
            int[] small = dialogRect(controller);
            require(small[0] + small[2] <= 480 && small[1] + small[3] <= 266, "A smaller screen lost the window");
            map.width = 960;
            map.height = 540;

            controller.mouseClicked(left(corner[0] + 40, corner[1] + 8), true);
            controller.mouseReleased(left(corner[0] + 40, corner[1] + 8));
            controller.updateVisibility();
            require(dialogRect(controller)[0] == 26 && uiState.places.isEmpty(), "A double click did not put it back");

            press(controller, "close");
            require(window(controller).equals("NONE"), "The cross did not close the window");
        } finally {
            uiState.places.clear();
            map.width = width;
            map.height = height;
            if (!enabled) controller.disable();
            controller.updateVisibility();
        }
        System.out.println("PASS: windows are dragged by their titles, keep their places and the screen");
    }

    /** Selects the blocks under this part of the screen. */
    private static void under(ExactSelectionController controller, int x1, int y1, int x2, int y2) {
        MapBridge.Frame frame = controller.checkedFrame();
        controller.state.set(new SelectionBounds(
                (int) frame.worldX(x1), (int) frame.worldZ(y1), (int) frame.worldX(x2), (int) frame.worldZ(y2)));
        controller.updateVisibility();
    }

    /** The plate leaves the left corner for the shape, comes back, and stays where it is dragged. */
    static void checkPlate(ExactSelectionController controller, GuiMap map) throws Exception {
        int width = map.width, height = map.height;
        SelectionState.Snapshot initial = controller.state.snapshot();
        boolean enabled = controller.state.enabled();
        try {
            if (!enabled) controller.state.enable();
            map.width = 960;
            map.height = 540;
            SelectionTip plate = controller.selectionTip;
            under(controller, 500, 300, 560, 360);
            require(plate.rect.x() == 28 && plate.rect.y() == 30, "The plate is not in the left corner: " + plate.rect);
            under(controller, 40, 40, 90, 90);
            require(plate.rect.right() == 960 - 44, "The plate did not leave the shape: " + plate.rect);
            int beside = 28 + plate.rect.width() + 4;
            under(controller, beside, 40, beside + 50, 90);
            require(plate.rect.right() == 960 - 44, "The plate came back to a shape at its very edge");
            under(controller, 500, 300, 560, 360);
            require(plate.rect.x() == 28, "The plate did not come back: " + plate.rect);

            controller.message = "";
            Rect line = plate.rowRect("tip_corner_a");
            controller.mouseClicked(left(line.x() + 5, line.y() + 5), false);
            controller.mouseReleased(left(line.x() + 305, line.y() + 105));
            controller.updateVisibility();
            require(plate.rect.x() == 328 && plate.rect.y() == 130, "The plate was not dragged: " + plate.rect);
            require(controller.message.isEmpty(), "Dragging the plate copied a number");
            under(controller, plate.rect.x(), plate.rect.y(), plate.rect.x() + 40, plate.rect.y() + 40);
            require(plate.rect.x() == 328, "A dragged plate moved by itself");

            controller.mouseClicked(left(plate.rect.x() + 10, plate.rect.y() + 9), true);
            controller.mouseReleased(left(plate.rect.x() + 10, plate.rect.y() + 9));
            under(controller, 500, 300, 560, 360);
            require(
                    plate.rect.x() == 28 && controller.uiState.places.isEmpty(),
                    "A double click did not put the plate back");

            controller.windows.openDialog(ExactSelectionController.Dialog.SETTINGS);
            controller.updateVisibility();
            require(
                    plate.rect.x() >= controller.windows.dialogRect().right(),
                    "The plate lies on the window: " + plate.rect);
            controller.windows.openDialog(ExactSelectionController.Dialog.EXACT);
            controller.updateVisibility();
            require(plate.rect == null, "The plate repeats the window of the numbers");
            controller.windows.cancelDialog();
        } finally {
            controller.uiState.places.clear();
            map.width = width;
            map.height = height;
            controller.state.restore(initial);
            if (!enabled) controller.disable();
            controller.updateVisibility();
        }
        System.out.println("PASS: the plate leaves the shape, comes back and stays where it is dragged");
    }

    /** Counts take the form their language asks for. */
    static void checkPlurals() {
        long[] counts = {1, 2, 5, 11, 12, 21, 22, 25, 111, 101};
        String slavic = "", simple = "";
        for (long count : counts) {
            slavic += ExactSelectionController.plural(count, true, "1", "2", "5");
            simple += ExactSelectionController.plural(count, false, "1", "2", "5");
        }
        require(slavic.equals("1255512551"), "Russian counts take the wrong form: " + slavic);
        require(simple.equals("1555555555"), "English counts take the wrong form: " + simple);
        System.out.println("PASS: counts in both grammars");
    }

    static void checkDockedImport(ExactSelectionController controller, GuiMap map) throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        SavedAreaStore store = (SavedAreaStore) get(controller, "areaStore");
        Path folder = Files.createDirectories(AreaTransfer.folder(store.root()));
        for (int i = 0; i < 30; i++) Files.writeString(folder.resolve("dock " + i + ".json"), "{}");
        try {
            if (!selection.enabled()) selection.enable();
            selection.set(new SelectionBounds(80, 80, 239, 239));
            SelectionBounds bounds = selection.bounds();
            TransferWindow transfer = (TransferWindow) get(controller, "transferWindow");
            transfer.openImport(ExactSelectionController.Dialog.NONE);
            controller.updateVisibility();
            require(window(controller).equals("IMPORT"), "The import window did not open");
            int[] rect = dialogRect(controller);
            require(rect[0] == 26 && rect[2] == 234, "The window is not docked at the left edge");
            require(rect[1] + rect[3] <= map.height - 4, "The docked window leaves the screen");
            checkLayout(controller);
            Hotbar hotbar = (Hotbar) get(controller, "hotbar");
            require(
                    hotbar.bar != null && !hotbar.bar.overlaps(new Rect(rect[0], rect[1], rect[2], rect[3])),
                    "The hotbar lies under the window: " + hotbar.bar);

            // A file put into the folder while the window is open appears by itself.
            int listed = transfer.importFiles.size();
            Files.writeString(folder.resolve("dock late.json"), "{}");
            controller.updateVisibility();
            require(transfer.importFiles.size() == listed, "The folder is read on every frame");
            transfer.listedAt = 0;
            controller.updateVisibility();
            require(transfer.importFiles.size() == listed + 1, "A new file did not appear in the open window");
            Files.delete(folder.resolve("dock late.json"));
            transfer.listedAt = 0;
            controller.updateVisibility();

            // The wheel: beside the window it is the map's, over the window it scrolls the list.
            require(!controller.mouseScrolled(500, 100, -1), "The wheel beside the window did not reach the map");
            require((int) get(controller, "importScroll") == 0, "The wheel beside the window scrolled the list");
            require(
                    controller.mouseScrolled(rect[0] + 40, rect[1] + 80, -1),
                    "The wheel over the window zooms the map");
            require((int) get(controller, "importScroll") == 1, "The wheel over the window did not scroll the list");
            controller.beforeRender(500, 100);
            require(!controller.confirmationOpen(), "The map beside a docked window cannot zoom");
            controller.beforeRender(rect[0] + 40, rect[1] + 80);
            require(controller.confirmationOpen(), "The map zooms under a docked window");

            // The right button moves the map, the left one starts nothing on it.
            mapClick(controller, 500, 100, InputConstants.MOUSE_BUTTON_LEFT);
            require(
                    selection.bounds().equals(bounds) && selection.phase() == SelectionState.Phase.SELECTED,
                    "A click beside the window changed the selection");
            controller.mouseClicked(right(500, 100), false);
            require((boolean) get(controller, "dragging"), "The right button does not move the map beside the window");
            controller.mouseReleased(right(500, 100));
            require(
                    !(boolean) get(controller, "dragging") && !(boolean) get(controller, "quickMenu"),
                    "A right click beside the window left a drag or a menu");
            controller.mouseClicked(right(rect[0] + 40, rect[1] + 80), false);
            require(!(boolean) get(controller, "dragging"), "A press on the window moved the map");

            // A window in the middle of the screen still makes the map wait.
            key(controller, InputConstants.KEY_ESCAPE, 0);
            require(
                    window(controller).equals("NONE") && selection.bounds().equals(bounds),
                    "Esc did not close only the window");

            int width = map.width, height = map.height;
            map.width = 427;
            map.height = 240;
            transfer.openImport(ExactSelectionController.Dialog.NONE);
            controller.updateVisibility();
            require(hotbar.bar == null && hotbar.strip == null, "A narrow screen kept the hotbar beside the window");
            checkLayout(controller);
            rect = dialogRect(controller);
            require(rect[1] >= 0 && rect[1] + rect[3] <= map.height, "The window does not fit a low screen");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            map.width = width;
            map.height = height;
        } finally {
            selection.restore(initial);
            controller.updateVisibility();
        }
        System.out.println("PASS: docked import window, live map beside it, hotbar beside it or hidden");
    }
}
