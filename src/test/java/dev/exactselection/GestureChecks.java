package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2fStack;
import xaero.map.gui.GuiMap;

/** Pressing and dragging on the map, and the right-click menu. */
final class GestureChecks {
    private GestureChecks() {}

    static void checkGeometryGestures(ExactSelectionController controller, GuiMap map, Allocator unsafe)
            throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        boolean initialChunks = (Boolean) get(controller, "chunks");
        selection.enable();
        set(controller, "chunks", false);
        selection.set(new SelectionBounds(80, 80, 239, 239));
        controller.mouseClicked(left(556, 340, 0), false);
        controller.mouseReleased(left(556, 340, 0));
        require(
                selection.bounds().equals(new SelectionBounds(80, 80, 239, 239)),
                "Clicking a rectangle handle without moving changed its inclusive edge");

        set(controller, "chunks", true);
        controller.mouseClicked(left(556, 340, 0), false);
        controller.mouseReleased(left(556, 340, 0));
        require(
                selection.bounds().equals(new SelectionBounds(80, 80, 239, 239)),
                "Clicking a chunk-snapped handle changed its edge without movement");

        set(controller, "chunks", false);
        controller.mouseClicked(left(450, 280, InputConstants.MOD_SHIFT), false);
        controller.mouseReleased(left(480, 280, InputConstants.MOD_SHIFT));
        require(
                selection.bounds().equals(new SelectionBounds(110, 80, 269, 239)),
                "Pointer movement between the last frame and release was lost");

        selection.set(new SelectionBounds(80, 80, 239, 239));
        controller.mouseClicked(left(560, 340, 0), false);
        controller.mouseReleased(left(570, 340, 0));
        require(
                selection.bounds().equals(new SelectionBounds(80, 80, 249, 239)),
                "The resize release coordinate was not applied");

        // Like a photo editor: a plain drag inside moves the selection; a click inside without moving keeps it.
        selection.set(new SelectionBounds(80, 80, 239, 239));
        controller.mouseClicked(left(450, 280, 0), false);
        controller.mouseReleased(left(480, 280, 0));
        require(
                selection.bounds().equals(new SelectionBounds(110, 80, 269, 239)),
                "A plain drag inside did not move the selection");
        controller.mouseClicked(left(450, 280, 0), false);
        controller.mouseReleased(left(450, 280, 0));
        require(
                selection.phase() == SelectionState.Phase.SELECTED
                        && selection.bounds().equals(new SelectionBounds(110, 80, 269, 239)),
                "A click inside the selection started a new one");
        // A click whose pointer jitters a pixel or two is still a click (zoomed out, a pixel is many blocks).
        controller.mouseClicked(left(450, 280, 0), false);
        controller.beforeRender(452, 281);
        require(
                selection.bounds().equals(new SelectionBounds(110, 80, 269, 239)),
                "A held jittery click moved the selection");
        controller.mouseReleased(left(452, 281, 0));
        require(
                selection.bounds().equals(new SelectionBounds(110, 80, 269, 239)),
                "A 2-pixel jitter moved the selection: " + selection.bounds());
        controller.mouseClicked(left(586, 340, 0), false);
        controller.beforeRender(588, 341);
        controller.mouseReleased(left(588, 341, 0));
        require(
                selection.bounds().equals(new SelectionBounds(110, 80, 269, 239)),
                "A 2-pixel jitter on a handle resized the selection: " + selection.bounds());
        // In contour mode a click on a handle still starts a contour instead of resizing.
        set(polygon(controller), "mode", true);
        controller.mouseClicked(left(586, 340, 0), false);
        controller.mouseReleased(left(586, 340, 0));
        require(
                ((List<?>) get(polygon(controller), "draft")).size() == 1
                        && selection.bounds().equals(new SelectionBounds(110, 80, 269, 239)),
                "A click on a handle in contour mode did not add a vertex or changed the frame");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        require(!(Boolean) get(polygon(controller), "mode"), "Esc did not leave contour mode");
        selection.set(new SelectionBounds(110, 80, 269, 239));
        selection.reset();
        call(controller, "updateVisibility");
        require(!controller.actionMenu.open, "A menu is open without a selection");
        selection.set(new SelectionBounds(80, 80, 239, 239));
        call(controller, "updateVisibility");

        selection.enable();
        set(controller, "chunks", true);
        clickMap(controller, 500, 260, 0);
        RecordingGraphics previewGraphics = (RecordingGraphics) unsafe.allocateInstance(RecordingGraphics.class);
        previewGraphics.events = new ArrayList<>();
        previewGraphics.transform = new Matrix3x2fStack(16);
        previewGraphics.state = new GuiRenderState();
        controller.beforeRender(480, 240);
        controller.renderMapOverlays(previewGraphics, 480, 240);
        require(
                selection.bounds().equals(new SelectionBounds(191, 95, 160, 48)),
                "Reverse chunk preview did not cover whole chunks before confirmation");
        clickMap(controller, 480, 240, 0);
        require(
                selection.bounds().equals(new SelectionBounds(191, 95, 160, 48)),
                "Reverse chunk selection did not include both complete chunks");

        PolygonGeometry polygon = new PolygonGeometry(List.of(
                new GridPoint(80, 80), new GridPoint(100, 80), new GridPoint(100, 100), new GridPoint(80, 100)));
        selection.setGeometry(polygon);
        call(controller, "updateVisibility");
        controller.mouseClicked(left(410, 270, InputConstants.MOD_SHIFT), false);
        controller.mouseReleased(left(431, 270, InputConstants.MOD_SHIFT));
        require(
                selection.geometry().equals(polygon.translated(21, 0)),
                "Rectangle chunk snapping leaked into polygon movement");
        // A press just inside an edge moves the shape too; only double clicks and presses outside act on the side.
        MapBridge.Frame frame = (MapBridge.Frame) call(controller, "checkedFrame");
        for (String source : new String[] {null, "edited-rectangle"}) {
            AreaGeometry shape =
                    source == null ? polygon : new RectangleGeometry(new SelectionBounds(80, 80, 119, 119));
            selection.load(shape, source);
            call(controller, "updateVisibility");
            // Mid-side: a press on a polygon vertex drags that vertex instead.
            int px = (int) Math.round(frame.screenX(80)) + 3, py = (int) Math.round(frame.screenY(90));
            controller.mouseClicked(left(px, py, 0), false);
            controller.beforeRender(px + 20, py);
            controller.mouseReleased(left(px + 20, py, 0));
            require(
                    !selection.geometry().equals(shape)
                            && selection.geometry().bounds().minX() > 80,
                    "A press near the edge did not move " + shape + ": " + selection.geometry());
        }
        selection.load(polygon, null);
        // Outside a loaded polygon a click starts a new selection, which no longer edits the saved area.
        selection.load(polygon, "loaded-area");
        call(controller, "updateVisibility");
        clickMap(controller, 600, 350, 0);
        clickMap(controller, 640, 390, 0);
        require(
                selection.phase() == SelectionState.Phase.SELECTED
                        && selection.geometry() instanceof RectangleGeometry
                        && selection.source() == null,
                "A click outside a loaded polygon did not start a new selection: " + selection.snapshot());

        checkExactNumbers(controller, selection);

        selection.restore(initial);
        set(controller, "chunks", initialChunks);
        ((SelectionHistory) get(controller, "history")).clear();
        call(controller, "updateVisibility");
        System.out.println(
                "PASS: stationary and offset handle drags, release coordinates, reverse chunk selection, polygon movement, and the exact numbers");
    }

    static void checkGestureEdgeCases(ExactSelectionController controller, MapBridge.Context context) throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        // Frame: scale 1 at the origin, so screen = world + (320, 180). Blocks X 0..15 span screen 320..336.
        SelectionBounds chunk = new SelectionBounds(0, 100, 15, 115);
        require(
                dragHandle(controller, chunk, 320, 288, 352, 288).equals(new SelectionBounds(16, 100, 31, 115)),
                "Dragging the west edge past the east edge changed the width: " + selection.bounds());
        require(
                dragHandle(controller, new SelectionBounds(16, 100, 31, 115), 352, 288, 320, 288)
                        .equals(chunk),
                "Dragging the east edge past the west edge changed the width: " + selection.bounds());
        require(
                dragHandle(controller, chunk, 328, 280, 328, 312).equals(new SelectionBounds(0, 116, 15, 131)),
                "Dragging the north edge past the south edge changed the length: " + selection.bounds());
        require(
                dragHandle(controller, chunk, 320, 288, 336, 288).equals(new SelectionBounds(16, 100, 16, 115)),
                "Dragging onto the opposite edge did not keep the one block under the cursor: " + selection.bounds());
        set(controller, "chunks", true);
        try {
            require(
                    dragHandle(controller, chunk, 320, 288, 352, 288).equals(new SelectionBounds(16, 100, 31, 115)),
                    "Chunk mode lost the 16-block grid after crossing edges: " + selection.bounds());
        } finally {
            set(controller, "chunks", false);
        }

        // Losing the map context while a handle is held must end the gesture instead of crashing on release.
        selection.set(chunk);
        controller.mouseClicked(left(336, 288, 0), false);
        Object grabbed = get(controller, "gesture");
        require(
                grabbed instanceof MapGesture.Drag d && d.handle == MapGesture.Handle.EAST,
                "East handle was not grabbed");
        MapGesture.Drag drag = (MapGesture.Drag) grabbed;
        set(controller, "context", new MapBridge.Context(new Object(), "other", null, "main"));
        require(controller.mouseReleased(left(360, 288, 0)), "Release after a context change was not consumed");
        require(get(controller, "gesture") == null && !selection.enabled(), "Context change did not end the drag");
        MapGesture.Host host = (MapGesture.Host) get(controller, "gestureHost");
        SelectionState.Snapshot afterLoss = selection.snapshot();
        require(
                !drag.finish(host) && !drag.cancel(host) && selection.snapshot().equals(afterLoss),
                "A dropped gesture still committed or restored the selection");
        set(controller, "context", context);
        selection.restore(initial);

        // A double click within the hit tolerance inserts the vertex on the side and keeps the shape.
        PolygonGeometry square = new PolygonGeometry(
                List.of(new GridPoint(0, 100), new GridPoint(40, 100), new GridPoint(40, 140), new GridPoint(0, 140)));
        selection.setGeometry(square);
        doubleClickMap(controller, 340, 285, 0);
        PolygonGeometry inserted = (PolygonGeometry) selection.geometry();
        require(
                inserted.vertices().size() == 5
                        && inserted.vertices().get(1).equals(new GridPoint(20, 100))
                        && inserted.areaTwice() == square.areaTwice(),
                "Inserted vertex bent the side: " + inserted.vertices());
        ((SelectionHistory) get(controller, "history")).clear();
        selection.restore(initial);
        call(controller, "updateVisibility");
        System.out.println("PASS: edge crossing keeps sizes, release after context loss, and on-side vertex insertion");
    }

    static void checkPrecisePointer(ExactSelectionController controller, Minecraft minecraft, Allocator unsafe)
            throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        Window window = (Window) unsafe.allocateInstance(Window.class);
        set(window, "width", 640);
        set(window, "height", 360);
        set(window, "guiScaledWidth", 640);
        set(window, "guiScaledHeight", 360);
        MouseHandler mouse = (MouseHandler) unsafe.allocateInstance(MouseHandler.class);
        set(mouse, "xpos", 400.6);
        set(mouse, "ypos", 280.2);
        set(minecraft, "window", window);
        set(minecraft, "mouseHandler", mouse);
        try {
            if (!selection.enabled()) selection.enable();
            set(polygon(controller), "mode", true);
            controller.beforeRender(400, 280);
            GridPoint cursor = (GridPoint) get(polygon(controller), "cursor");
            require(
                    new GridPoint(81, 100).equals(cursor),
                    "Polygon preview used the whole render pixel instead of the click position: " + cursor);
        } finally {
            set(minecraft, "window", null);
            set(minecraft, "mouseHandler", null);
            set(polygon(controller), "mode", false);
            set(polygon(controller), "cursor", null);
            selection.restore(initial);
        }
        System.out.println("PASS: map previews follow the fractional cursor used by clicks");
    }

    static void checkQuickMenu(ExactSelectionController controller, SavedAreaStore store) throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        SavedAreaStore.State saved = store.state();
        ActionMenu menu = controller.actionMenu;
        try {
            selection.enable();
            selection.set(new SelectionBounds(80, 80, 239, 239));
            call(controller, "updateVisibility");
            controller.mouseClicked(right(450, 280), false);
            controller.mouseReleased(right(490, 280));
            require(!menu.open, "Panning with the right button opened the menu");
            controller.mouseClicked(right(450, 280), false);
            controller.mouseReleased(right(453, 281));
            require(
                    menu.open && menu.menuSave.visible && !menu.menuDelete.visible,
                    "A right click did not offer the selection's rows");
            require(
                    menu.menuSize.visible && (menu.rect.x() == 455 || menu.rect.right() == 451),
                    "The menu does not stand beside the pointer");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            require(!menu.open && selection.bounds() != null, "Esc did not just close the menu");
            require(!menu.menuPlace.visible, "A row is still shown without the menu");

            openMenu(controller);
            press(controller, "menuPlace");
            require(window(controller).equals("EXACT") && !menu.open, "Size and place did not open");
            key(controller, InputConstants.KEY_ESCAPE, 0);

            // A digit is the hotbar's, and closes the menu.
            openMenu(controller);
            key(controller, InputConstants.KEY_4, 0);
            require(window(controller).equals("AREAS") && !menu.open, "The fourth digit did not open the areas");
            key(controller, InputConstants.KEY_ESCAPE, 0);

            // A press beside the menu only closes it.
            for (boolean rightButton : new boolean[] {false, true}) {
                openMenu(controller);
                var beside = rightButton ? right(8, 8) : left(8, 8, 0);
                controller.mouseClicked(beside, false);
                controller.mouseReleased(beside);
                require(
                        !menu.open && window(controller).equals("NONE") && selection.bounds() != null,
                        "A press beside the menu did more than close it");
            }

            // Enter saves while no row is lit; the arrows light one.
            openMenu(controller);
            key(controller, InputConstants.KEY_RETURN, 0);
            require(window(controller).equals("AREA_NAME") && !menu.open, "Enter did not ask for a name");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            openMenu(controller);
            key(controller, InputConstants.KEY_DOWN, 0);
            key(controller, InputConstants.KEY_DOWN, 0);
            require(menu.menuPlace.on && !menu.menuSave.on, "The arrows did not walk the rows");
            key(controller, InputConstants.KEY_RETURN, 0);
            require(window(controller).equals("EXACT"), "Enter did not run the lit row");
            key(controller, InputConstants.KEY_ESCAPE, 0);

            // Without the minimap the waypoint rows are grey.
            Object waypoints = get(controller, "waypoints");
            set(controller, "waypoints", null);
            openMenu(controller);
            require(
                    !menu.menuWaypoints.active && !menu.menuCenter.active && menu.menuPicture.visible,
                    "Waypoint rows work without the minimap");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            set(controller, "waypoints", waypoints);

            // At every corner of the screen the whole menu stays on it.
            selection.set(new SelectionBounds(-5000, -5000, 5000, 5000));
            call(controller, "updateVisibility");
            int w = controller.screen.width, h = controller.screen.height;
            for (int[] at : new int[][] {{2, 2}, {w - 3, 2}, {2, h - 3}, {w - 3, h - 3}}) {
                require(menu.openAt(controller.checkedFrame(), at[0], at[1]), "No menu at a corner");
                call(controller, "updateVisibility");
                Rect r = menu.rect;
                require(
                        r.x() >= 4 && r.y() >= 4 && r.right() <= w - 4 && r.bottom() <= h - 4,
                        "The menu leaves the screen: " + r);
                menu.close();
            }

            // A contour has its own title and can be moved.
            selection.setGeometry(new PolygonGeometry(List.of(
                    new GridPoint(80, 80), new GridPoint(239, 80), new GridPoint(239, 239), new GridPoint(80, 239))));
            call(controller, "updateVisibility");
            openMenu(controller);
            require(menu.menuPlace.active, "A contour cannot be moved from the menu");
            key(controller, InputConstants.KEY_ESCAPE, 0);

            var area = SavedAreaStore.create("Edited", new SelectionBounds(80, 80, 239, 239), 0x123456, 25, null);
            var under = SavedAreaStore.create("Under", new SelectionBounds(80, 80, 239, 239), 0x654321, 25, null);
            store.replace(new SavedAreaStore.State(List.of(under, area), List.of(), true, true));
            selection.load(area.geometry(), area.id());
            call(controller, "updateVisibility");
            openMenu(controller);
            require(
                    menu.menuSave.getMessage().getString().contains("menu_update") && !menu.menuSave.active,
                    "Unchanged borders offered an update");
            key(controller, InputConstants.KEY_ESCAPE, 0);

            // The edited area's old shape keeps its own menu outside the new borders.
            var away = SavedAreaStore.create("Away", new SelectionBounds(-200, -100, -190, -90), 0, 25, null);
            selection.load(away.geometry(), area.id());
            call(controller, "updateVisibility");
            openMenu(controller);
            require(menu.menuDelete.visible && !menu.menuSave.visible, "The area's rows are not shown");
            require(menu.menuLower.active && !menu.menuRaise.active, "The top area offers the wrong layers");
            press(controller, "menuLower");
            require(
                    menu.open && menu.menuRaise.active && !menu.menuLower.active,
                    "Lowering closed the menu or did nothing");
            press(controller, "menuRaise");
            require(store.state().areas().get(1).id().equals(area.id()), "Raising did not bring the area back");

            // An own color comes first; painting keeps the menu open.
            require(
                    menu.menuDyes.get(0).on
                            && menu.menuDyes.get(0).itemColor == 0x123456
                            && menu.menuDyes.get(8).visible,
                    "The area's own color is not first");
            menu.menuDyes.get(1).onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
            call(controller, "updateVisibility");
            require(
                    store.state().areas().get(1).color() == 0xFF5555
                            && menu.open
                            && menu.menuDyes.get(0).on
                            && !menu.menuDyes.get(8).visible,
                    "Painting from the menu failed");
            press(controller, "menuOwnColor");
            require(
                    window(controller).equals("AREAS")
                            && ((Set<?>) get(controller, "selectedAreaIds")).equals(Set.of(area.id())),
                    "The other color did not open the areas window at the area");
            text(controller, ExactSelectionController.DialogField.HEX.ordinal()).setValue("#FF0000");
            key(controller, InputConstants.KEY_RETURN, 0);
            require(store.state().areas().get(1).color() == 0xFF0000, "The typed color was not applied");
            key(controller, InputConstants.KEY_ESCAPE, 0);

            selection.load(away.geometry(), area.id());
            call(controller, "updateVisibility");
            openMenu(controller);
            key(controller, InputConstants.KEY_F2, 0);
            require(window(controller).equals("AREAS") && !menu.open, "F2 did not open the name");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            key(controller, InputConstants.KEY_ESCAPE, 0);

            selection.load(away.geometry(), area.id());
            call(controller, "updateVisibility");
            openMenu(controller);
            key(controller, InputConstants.KEY_DELETE, 0);
            call(controller, "updateVisibility");
            require(window(controller).equals("NONE") && !menu.open, "A quick delete did not stay on the map");
            require(
                    store.state().areas().size() == 1 && selection.bounds() == null,
                    "Quick delete kept the zone or the selection");
            require(!((Toasts) get(controller, "toasts")).shown.isEmpty(), "A quick delete offers no Undo");

            // A route keeps its borders and has no picture.
            SelectionBounds b = new SelectionBounds(80, 80, 239, 239);
            var route = SavedAreaStore.create(
                    "Route",
                    new PolylineGeometry(List.of(new GridPoint(b.x1(), b.z1()), new GridPoint(b.x2(), b.z1()))),
                    0x63A8FF,
                    25,
                    null);
            store.replace(new SavedAreaStore.State(List.of(route), List.of(), true, true));
            selection.reset();
            call(controller, "updateVisibility");
            var frame = controller.checkedFrame();
            require(menu.openAt(frame, frame.screenX(160), frame.screenY(80.5)), "No menu on a route");
            call(controller, "updateVisibility");
            require(
                    !menu.menuBorders.active && !menu.menuPicture.active && menu.menuDyes.get(5).on,
                    "A route's rows are wrong");
        } finally {
            menu.close();
            store.replace(saved);
            selection.restore(initial);
            ((SelectionHistory) get(controller, "history")).clear();
            call(controller, "updateVisibility");
        }
        System.out.println("PASS: menu: a drag pans, a click opens it, rows, digits, arrows, edges, layers, colors");
    }

    private static void openMenu(ExactSelectionController controller) throws Exception {
        controller.mouseClicked(right(450, 280), false);
        controller.mouseReleased(right(450, 280));
    }

    /** Sizes around a chosen point, corners as text, arrows by a step, Tab and a refused value. */
    private static void checkExactNumbers(ExactSelectionController controller, SelectionState selection)
            throws Exception {
        set(controller, "chunks", false);
        selection.set(new SelectionBounds(80, 80, 119, 99));
        controller.exactNumbers.open(ExactSelectionController.DialogField.WIDTH);
        controller.updateVisibility();
        require(window(controller).equals("EXACT"), "The exact numbers did not open");
        require(
                controller.screen.getFocused() == controller.field(ExactSelectionController.DialogField.WIDTH)
                        && controller
                                .field(ExactSelectionController.DialogField.WIDTH)
                                .getValue()
                                .equals("40")
                        && controller
                                .field(ExactSelectionController.DialogField.CORNER_B)
                                .getValue()
                                .equals("119, 99"),
                "The fields do not show the selection");
        Rect middle = controller.exactNumbers.anchorCell(4);
        controller.mouseClicked(left(middle.x() + 2, middle.y() + 2, 0), false);
        controller.mouseReleased(left(middle.x() + 2, middle.y() + 2, 0));
        exact(controller, ExactSelectionController.DialogField.WIDTH, "20");
        require(
                selection.bounds().equals(new SelectionBounds(90, 80, 109, 99)),
                "A width around the center moved the center: " + selection.bounds());
        exact(controller, ExactSelectionController.DialogField.LENGTH, "-5");
        require(
                selection.bounds().equals(new SelectionBounds(90, 80, 109, 99))
                        && get(controller, "message").toString().contains("invalid_dimensions"),
                "A refused size changed the frame or went unsaid");
        exact(controller, ExactSelectionController.DialogField.CORNER_A, "x 70 z 60");
        require(
                selection.bounds().equals(new SelectionBounds(70, 60, 109, 99)),
                "Corner A did not move alone: " + selection.bounds());
        press(controller, "step16");
        controller.screen.setFocused(null);
        key(controller, InputConstants.KEY_RIGHT, 0);
        key(controller, InputConstants.KEY_UP, InputConstants.MOD_SHIFT);
        require(
                selection.bounds().equals(new SelectionBounds(86, -100, 125, -61)),
                "The arrow keys did not move by the step: " + selection.bounds());
        press(controller, "moveLeft");
        require(selection.bounds().minX() == 70, "The arrow on the map did not move by the step");
        key(controller, InputConstants.KEY_TAB, 0);
        require(
                controller.screen.getFocused() == controller.field(ExactSelectionController.DialogField.WIDTH),
                "Tab did not reach the width");
        key(controller, InputConstants.KEY_TAB, 0);
        require(
                controller.screen.getFocused() == controller.field(ExactSelectionController.DialogField.LENGTH),
                "Tab did not move on to the length");
        controller.init();
        require(
                controller.exactNumbers.step == 2 && controller.exactNumbers.anchor == 4,
                "The step or the point that stays was forgotten");
        controller.exactNumbers.anchor = controller.exactNumbers.step = 0;
        controller.uiState.exactAnchor = controller.uiState.exactStep = 0;
        key(controller, InputConstants.KEY_ESCAPE, 0);
        require(window(controller).equals("NONE"), "Esc did not close the exact numbers");
    }
}
