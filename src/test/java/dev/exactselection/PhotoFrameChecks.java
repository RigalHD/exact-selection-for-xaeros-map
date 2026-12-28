package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import xaero.map.gui.GuiMap;

/**
 * Dragging the frame of the picture. The map stands at one pixel a block with the world's origin in the middle of a
 * 640 x 360 screen, so a block's place on screen is its coordinate plus (320, 180). The test font is wide, so the
 * choices stand on a plate in the lower half: the frames dragged here keep above it.
 */
final class PhotoFrameChecks {
    private static final int CONTROL = InputConstants.MOD_CONTROL, SHIFT = InputConstants.MOD_SHIFT;

    private PhotoFrameChecks() {}

    /** The tool on with the tutorial already answered: its offer would take the clicks meant for the frame. */
    private static ExactSelectionController ready(
            GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context, String folder)
            throws Exception {
        ExactSelectionController controller = toolOn(map, bridge, minecraft, directory, context, true, folder);
        controller.uiState.tutorialSeen = true;
        controller.updateVisibility();
        return controller;
    }

    private static ExactSelectionController viewfinder(ExactSelectionController controller, AreaGeometry selected)
            throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        if (window(controller).equals("EXPORT")) key(controller, InputConstants.KEY_ESCAPE, 0);
        selection.setGeometry(selected);
        controller.updateVisibility();
        press(controller, "selectionExportButton");
        require(window(controller).equals("EXPORT"), "No viewfinder");
        return controller;
    }

    private static RectangleGeometry rectangle(int x1, int z1, int x2, int z2) {
        return new RectangleGeometry(new SelectionBounds(x1, z1, x2, z2));
    }

    private static MapExport export(ExactSelectionController controller) throws Exception {
        return (MapExport) get(controller, "mapExport");
    }

    private static AreaGeometry target(ExactSelectionController controller) throws Exception {
        return (AreaGeometry) get(export(controller), "target");
    }

    private static boolean held(ExactSelectionController controller) throws Exception {
        return get(export(controller), "drag") != null;
    }

    private static void frameIs(ExactSelectionController controller, int x1, int z1, int x2, int z2, String after)
            throws Exception {
        SelectionBounds bounds = target(controller).bounds().blocks();
        require(bounds.equals(new SelectionBounds(x1, z1, x2, z2)), after + ": the frame is " + bounds);
    }

    /** Presses at the first point and moves to the second with the button held. */
    private static void take(ExactSelectionController controller, int x1, int y1, int x2, int y2) throws Exception {
        require(controller.mouseClicked(left(x1, y1, 0), false), "The press was not taken");
        controller.beforeRender(x2, y2);
        controller.updateVisibility();
    }

    private static void pull(ExactSelectionController controller, int x1, int y1, int x2, int y2) throws Exception {
        take(controller, x1, y1, x2, y2);
        controller.mouseReleased(left(x2, y2, 0));
        controller.updateVisibility();
    }

    static void checkDrag(GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        int width = map.width, height = map.height;
        try {
            map.width = 640;
            map.height = 400;
            drags(map, bridge, minecraft, directory, context);
            map.height = 360;
            small(map, bridge, minecraft, directory, context);
        } finally {
            map.width = width;
            map.height = height;
        }
        System.out.println("PASS: the picture's frame is dragged without touching the selection");
    }

    private static void drags(
            GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        ExactSelectionController controller = ready(map, bridge, minecraft, directory, context, "photo");
        SelectionState selection = (SelectionState) get(controller, "state");
        SavedAreaStore store = (SavedAreaStore) get(controller, "areaStore");
        ExportPreferences preferences = export(controller).preferences;
        int remembered = preferences.scale;
        preferences.scale = 1;
        RectangleGeometry shape = rectangle(-50, -80, 49, -21);
        viewfinder(controller, shape);
        SelectionState.Snapshot selected = selection.snapshot();
        byte[] file = Files.readAllBytes(areaFile(store));

        // Each side and a corner; one undo takes each drag back.
        int[][] drags = {
            {264, 114, 254, 104, -60, -90, 49, -21},
            {264, 150, 254, 150, -60, -80, 49, -21},
            {376, 150, 396, 150, -50, -80, 69, -21},
            {320, 114, 320, 94, -50, -100, 49, -21},
            {320, 186, 320, 196, -50, -80, 49, -11},
            // The whole frame, which the magnet stops at the saved area's edge as it does the selection's.
            {320, 150, 350, 165, -20, -60, 79, -1},
            // Across the opposite side.
            {376, 150, 220, 150, -106, -80, -51, -21},
        };
        for (int[] drag : drags) {
            pull(controller, drag[0], drag[1], drag[2], drag[3]);
            frameIs(controller, drag[4], drag[5], drag[6], drag[7], "Drag " + Arrays.toString(drag));
            key(controller, InputConstants.KEY_Z, CONTROL);
            frameIs(controller, -50, -80, 49, -21, "Undo of " + Arrays.toString(drag));
        }
        key(controller, InputConstants.KEY_Z, CONTROL | SHIFT);
        frameIs(controller, -106, -80, -51, -21, "Redo");
        key(controller, InputConstants.KEY_Z, CONTROL);
        key(controller, InputConstants.KEY_Y, CONTROL);
        frameIs(controller, -106, -80, -51, -21, "Redo by Y");
        key(controller, InputConstants.KEY_Z, CONTROL);
        key(controller, InputConstants.KEY_Z, CONTROL);
        frameIs(controller, -50, -80, 49, -21, "An undo with nothing left");
        require(
                selection.snapshot().equals(selected) && Arrays.equals(file, Files.readAllBytes(areaFile(store))),
                "Dragging the frame changed the selection or the saved areas");

        // While held the choices are put away; Esc lets go of the frame, a second one leaves.
        take(controller, 376, 150, 400, 150);
        frameIs(controller, -50, -80, 73, -21, "A held side");
        require(!export(controller).scale.visible && export(controller).run.visible, "The choices stayed while held");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        controller.updateVisibility();
        frameIs(controller, -50, -80, 49, -21, "Esc while held");
        require(window(controller).equals("EXPORT") && !held(controller), "Esc while held left the viewfinder");
        controller.mouseReleased(left(400, 150, 0));
        require(export(controller).scale.visible, "The choices did not come back");
        take(controller, 376, 150, 400, 150);
        key(controller, InputConstants.KEY_Z, CONTROL);
        frameIs(controller, -50, -80, 49, -21, "Undo while held");
        require(!held(controller), "Undo while held did not let go");

        // A closed map lets go too, and a reopened viewfinder starts from the selection.
        take(controller, 376, 150, 400, 150);
        controller.suspend();
        require(!held(controller), "Closing the map kept the frame held");
        viewfinder(controller, shape);
        frameIs(controller, -50, -80, 49, -21, "Reopening");
        pull(controller, 376, 150, 400, 150);
        key(controller, InputConstants.KEY_ESCAPE, 0);
        press(controller, "selectionExportButton");
        frameIs(controller, -50, -80, 49, -21, "Reopening after a drag");
        require(selection.snapshot().equals(selected), "The selection changed");

        // Chunks: a dragged side goes to a chunk's edge, a moved frame by whole chunks.
        set(controller, "chunks", true);
        pull(controller, 376, 150, 400, 150);
        frameIs(controller, -50, -80, 79, -21, "A side by chunks");
        pull(controller, 320, 150, 340, 150);
        frameIs(controller, -34, -80, 95, -21, "A move by chunks");
        set(controller, "chunks", false);

        // A contour becomes a rectangle once its frame moves, and undo brings the contour back.
        PolygonGeometry contour =
                new PolygonGeometry(List.of(new GridPoint(-50, -80), new GridPoint(50, -80), new GridPoint(0, -20)));
        viewfinder(controller, contour);
        pull(controller, 320, 150, 321, 151);
        require(target(controller) == contour, "A click cut the contour off");
        pull(controller, 376, 150, 396, 150);
        require(
                target(controller) instanceof RectangleGeometry
                        && ((String) get(controller, "message")).endsWith("shot_rectangle"),
                "A dragged contour stayed or said nothing");
        frameIs(controller, -50, -80, 69, -21, "A contour's side");
        key(controller, InputConstants.KEY_Z, CONTROL);
        require(target(controller) == contour, "Undo did not bring the contour back");

        // A side off the screen: a click leaves it, a drag puts it under the pointer.
        viewfinder(controller, rectangle(-400, -80, 49, -21));
        pull(controller, 6, 150, 6, 150);
        frameIs(controller, -400, -80, 49, -21, "A click on a side off the screen");
        pull(controller, 6, 150, 30, 150);
        frameIs(controller, -290, -80, 49, -21, "A drag of a side off the screen");

        // The scale steps down for a frame too large for it and comes back, the remembered one stays.
        preferences.scale = 8;
        viewfinder(controller, rectangle(-250, -250, 249, 249));
        require(export(controller).windowScale == 8, "500 x 500 does not fit at 8");
        pull(controller, 576, 170, 596, 170);
        require(
                export(controller).windowScale == 4 && preferences.scale == 8,
                "The scale did not step down: " + export(controller).windowScale);
        pull(controller, 596, 170, 576, 170);
        require(export(controller).windowScale == 8, "The scale did not come back");
        preferences.scale = remembered;
        key(controller, InputConstants.KEY_ESCAPE, 0);
    }

    private static void small(
            GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        // On a small screen the choices lie over the frame: they are pressed, and the map still moves and zooms.
        map.width = 427;
        map.height = 240;
        ExactSelectionController small = ready(map, bridge, minecraft, directory, context, "photo-small");
        viewfinder(small, rectangle(-150, -110, 149, 79));
        MapExport choices = export(small);
        ExportPreferences.Time time = choices.preferences.time;
        ExportPreferences.Time other =
                time == ExportPreferences.Time.DAY ? ExportPreferences.Time.NIGHT : ExportPreferences.Time.DAY;
        Rect value = choices.valueRect(MapExport.Choice.TIME, other.ordinal());
        int x = value.x() + 2, y = value.y() + 2;
        require(value.overlaps(choices.shownView()), "The choices are not over the frame: " + value);
        pull(small, x, y, x, y);
        require(choices.preferences.time == other && !held(small), "The choice over the frame was not pressed");
        choices.preferences.time = time;
        choices.preferences.save();
        // Above the plate, inside the frame.
        MouseButtonEvent press =
                new MouseButtonEvent(200, 20, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0));
        require(small.mouseClicked(press, false) && !held(small), "The right button took the frame");
        require((boolean) get(small, "dragging"), "The right button does not move the map");
        small.mouseReleased(press);
        require(!small.mouseScrolled(200, 20, 1), "The wheel over the frame does not zoom the map");
    }
}
