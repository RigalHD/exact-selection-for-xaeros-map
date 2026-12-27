package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import xaero.map.gui.GuiMap;

/** A window docked at the left edge: it keeps what is over it, and the map beside it stays live. */
final class DockChecks {
    private DockChecks() {}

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
                    hotbar.bar != null && hotbar.bar.x() >= rect[0] + rect[2],
                    "The hotbar does not stand beside the window: " + hotbar.bar);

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
