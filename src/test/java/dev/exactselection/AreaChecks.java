package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.SavedAreaStore.State;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2fStack;
import xaero.map.gui.GuiMap;

/** Saved areas and groups: their windows, unsaved edits, exchange files and what shows on the map. */
final class AreaChecks {
    private AreaChecks() {}

    static void checkZonesOnTheMap(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Allocator unsafe,
            Path directory,
            MapBridge.Context context)
            throws Exception {
        Object children = get(map, "children");
        int right = InputConstants.MOUSE_BUTTON_RIGHT, left = InputConstants.MOUSE_BUTTON_LEFT;
        try {
            // Saved: 320..420 x 180..280 on screen; Small inside it: 330..340 x 190..200.
            ExactSelectionController zones = toolOn(map, bridge, minecraft, directory, context, true, "zone-menu");
            SavedAreaStore store = (SavedAreaStore) get(zones, "areaStore");
            SelectionState selection = (SelectionState) get(zones, "state");
            var saved = store.state().areas().get(0);
            var small = SavedAreaStore.create("Small", new SelectionBounds(10, 10, 19, 19), 0x123456, 25, null);
            store.replace(new SavedAreaStore.State(List.of(saved, small), List.of(), true, true));
            call(zones, "updateVisibility");

            // Nothing happens on the empty map; the menu opens on the smallest area under the pointer.
            mapClick(zones, 100, 280, right);
            require(!zones.actionMenu.open, "The menu opened on the empty map");
            mapClick(zones, 335, 195, right);
            require(zones.actionMenu.open, "The menu did not open on a saved area");
            require(zones.actionMenu.menuArea().id().equals(small.id()), "The menu did not take the smallest area");
            press(zones, "menuHide");
            require(!store.state().areas().get(1).visible() && !zones.actionMenu.open, "Hide did not hide the area");

            // A hidden area no longer catches the pointer.
            mapClick(zones, 335, 195, right);
            require(zones.actionMenu.menuArea().id().equals(saved.id()), "A hidden area caught the right click");
            // The title of the menu shows the area; a press on it copies the number and leaves the menu open.
            Object keyboardBefore = get(minecraft, "keyboardHandler");
            ClipboardKeyboard keyboard = (ClipboardKeyboard) unsafe.allocateInstance(ClipboardKeyboard.class);
            set(minecraft, "keyboardHandler", keyboard);
            try {
                var number = zones.actionMenu.menuSize;
                mapClick(zones, number.getX() + 2, number.getY() + 2, left);
                require(
                        Long.toString((long) saved.geometry().area()).equals(keyboard.copied) && zones.actionMenu.open,
                        "The number did not copy the area: " + keyboard.copied);
            } finally {
                set(minecraft, "keyboardHandler", keyboardBefore);
            }
            key(zones, InputConstants.KEY_ESCAPE, 0);

            // Edit opens the area; a right click on it then acts on the selection, as before.
            mapClick(zones, 340, 220, right);
            press(zones, "menuBorders");
            require(saved.id().equals(selection.source()), "Edit did not open the area");
            selection.reset();
            call(zones, "updateVisibility");

            // Delete removes at once, offers Undo and leaves an unrelated selection alone.
            SelectionBounds other = new SelectionBounds(-200, -100, -190, -90);
            selection.set(other);
            call(zones, "updateVisibility");
            mapClick(zones, 340, 220, right);
            press(zones, "menuDelete");
            require(!((Toasts) get(zones, "toasts")).shown.isEmpty(), "Deleting from the map offers no Undo");
            require(
                    store.state().areas().size() == 1
                            && other.equals(selection.bounds())
                            && window(zones).equals("NONE"),
                    "Deleting an area from the map lost the selection");

            // Its details are for the right-click menu; hovering, with the tool on or off, draws nothing extra.
            ExactSelectionController hover = toolOn(map, bridge, minecraft, directory, context, true, "hover");
            require(
                    !drawsLabel(
                            hover,
                            unsafe,
                            SelectionTip.shown(
                                    SelectionTip.formatNumber(saved.geometry().area())),
                            340,
                            220),
                    "Hovering a saved area showed its details");
            call(hover, "toggle");
            require(
                    !drawsLabel(
                            hover,
                            unsafe,
                            SelectionTip.shown(
                                    SelectionTip.formatNumber(saved.geometry().area())),
                            340,
                            220),
                    "Hovering with the tool off showed its details");
        } finally {
            set(map, "children", children);
            map.setFocused(null);
        }
        System.out.println(
                "PASS: menu on saved areas, smallest area first, hide, copy, edit, delete; hover shows nothing");
    }

    static void checkAreaDraftAndAutosave(
            ExactSelectionController controller, GuiMap map, SavedAreaStore store, Allocator unsafe) throws Exception {
        SelectionState selection = (SelectionState) get(controller, "state");
        SelectionState.Snapshot initial = selection.snapshot();
        SavedAreaStore.State saved = store.state();
        ModSettings autosave = (ModSettings) get(controller, "autosave");
        var group = new SavedAreaStore.Group("draft-group", "Draft group", true);
        var a = SavedAreaStore.create("Alpha", new SelectionBounds(0, 0, 9, 9), 0x123456, 25, null);
        var b = SavedAreaStore.create("Beta", new SelectionBounds(40, 40, 49, 49), 0x654321, 25, null);
        try {
            store.replace(new SavedAreaStore.State(List.of(a, b), List.of(group), true, true));
            autosave.set(false, ModSettings.Field.values());
            press(controller, "settingsButton");
            press(controller, "areaNames");
            require(
                    !store.state().showNames() && store.state().showOnMap(),
                    "Names switch did not hide only the names");
            call(controller, "updateVisibility");
            press(controller, "managementUndo");
            require(store.state().showNames(), "Undo did not bring the area names back");
            press(controller, "areasButton");
            require(
                    ((Set<?>) get(controller, "selectedAreaIds")).isEmpty(),
                    "Areas window opened with an area checked");
            pick(controller, store, a.id());
            text(controller, 4).setValue("Draft name");
            fill(controller, 50);
            press(controller, "groupAssign");
            choose(controller, "Draft group");
            dye(controller, 0);
            require(
                    window(controller).equals("AREAS")
                            && store.state().areas().get(0).equals(a),
                    "Changes were written before Save while autosave is off");
            Button save = (Button) get(controller, "areaSaveChanges");
            require(save.visible && save.active, "Save is unavailable for pending changes");
            Button load = (Button) get(controller, "editShapeButton"),
                    shown = (Button) get(controller, "areaVisibility");
            require(
                    !load.visible && ((Button) get(controller, "areaRevert")).visible,
                    "Save and Revert do not take the place of Borders, To PNG and Delete");
            int depth = ((Deque<?>) get(get(controller, "history"), "undo")).size();
            press(controller, "areaSaveChanges");
            SavedAreaStore.Area written = store.state().areas().get(0);
            require(
                    written.name().equals("Draft name")
                            && written.opacity() == 50
                            && "draft-group".equals(written.groupId())
                            && written.color() == AreaPalette.COLORS[0]
                            && store.state().areas().get(1).equals(b),
                    "Save did not write every pending property of the checked area only");
            require(
                    ((Deque<?>) get(get(controller, "history"), "undo")).size() == depth + 1,
                    "Save took more than one undo step");
            press(controller, "managementUndo");
            require(store.state().areas().get(0).equals(a), "One undo did not restore all saved properties");
            press(controller, "managementRedo");
            text(controller, 4).setValue("Lost name");
            row(controller, 1, false);
            require(
                    store.state().areas().get(0).name().equals("Draft name")
                            && get(controller, "message").toString().contains("area_changes_discarded"),
                    "Switching areas wrote or silently dropped unsaved changes");

            press(controller, "settingsButton");
            require(
                    window(controller).equals("SETTINGS")
                            && ((Button) get(controller, "autosaveNames")).visible
                            && !((Button) get(controller, "groupAssign")).visible,
                    "The hotbar's lever did not open the settings");
            checkLayout(controller);
            press(controller, "autosaveNames");
            require(
                    autosave.enabled()
                            && autosave.covers(ModSettings.Field.NAME)
                            && autosave.covers(ModSettings.Field.GROUP),
                    "The lamp of names and groups did not switch autosave on for them");
            press(controller, "autosaveNames");
            require(!autosave.enabled(), "Autosave stayed on with no lamp lit");
            press(controller, "autosaveLook");
            press(controller, "autosaveBorders");
            require(
                    autosave.covers(ModSettings.Field.COLOR)
                            && autosave.covers(ModSettings.Field.OPACITY)
                            && autosave.covers(ModSettings.Field.GEOMETRY)
                            && !autosave.covers(ModSettings.Field.NAME),
                    "The lamps did not cover their own fields only");
            press(controller, "areasButton");
            pick(controller, store, b.id());
            require(!save.visible, "Save stays visible under autosave with nothing pending");
            call(controller, "updateVisibility");
            require(load.visible, "Borders did not come back once nothing waits");
            fill(controller, 50);
            require(store.state().areas().get(1).opacity() == 50, "Autosaved fill was not written immediately");
            text(controller, 4).setValue("Manual name");
            call(controller, "updateVisibility");
            require(
                    save.visible && store.state().areas().get(1).name().equals("Beta"),
                    "A change outside autosave must keep Save visible and wait for it");
            press(controller, "areaSaveChanges");
            require(
                    store.state().areas().get(1).name().equals("Manual name"),
                    "Save did not write the non-autosaved name");
            require(copyChoices(controller).size() == 9, "The card's picture offers too few values to copy");
            key(controller, InputConstants.KEY_ESCAPE, 0);

            pick(controller, store, a.id());
            press(controller, "editShapeButton");
            @SuppressWarnings("unchecked")
            List<Skin.Hint> hints = (List<Skin.Hint>) call(controller, "hints");
            require(
                    hints.stream().noneMatch(hint -> hint.action().getString().contains("hint_save")),
                    "The hints offer to save a shape that autosaves");
            exact(controller, ExactSelectionController.DialogField.CORNER_B, "19, 19");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            SavedAreaStore.Area reshaped = store.state().areas().get(0);
            require(
                    reshaped.bounds().equals(new SelectionBounds(0, 0, 19, 19)),
                    "Edited territory shape was not autosaved");
            key(controller, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
            require(
                    store.state().areas().get(0).bounds().equals(new SelectionBounds(0, 0, 9, 9))
                            && selection.bounds().equals(new SelectionBounds(0, 0, 9, 9)),
                    "One undo did not restore both the selection and the autosaved territory");
            // While Alpha is edited its stored shape is drawn faded; Beta keeps its full outline.
            RecordingGraphics graphics = (RecordingGraphics) unsafe.allocateInstance(RecordingGraphics.class);
            graphics.events = new ArrayList<>();
            graphics.transform = new Matrix3x2fStack(16);
            graphics.state = new GuiRenderState();
            controller.renderMapOverlays(graphics, 600, 330);
            List<Integer> colors = new ArrayList<>();
            graphics.state.forEachElement(
                    element -> {
                        // Vertex colors; the outline's smoothed fringe fades to transparent and is left out.
                        var shapes = (GeometryScreenRenderer.GeometryState) element;
                        for (int i = 0; i < shapes.count(); i++)
                            if (shapes.colors()[i] >>> 24 != 0) colors.add(shapes.colors()[i]);
                    },
                    GuiRenderState.TraverseRange.ALL);
            int alpha = store.state().areas().get(0).color();
            require(
                    colors.stream().filter(c -> (c & 0xFFFFFF) == alpha).allMatch(c -> c >>> 24 <= 0x60)
                            && colors.stream().anyMatch(c -> (c & 0xFFFFFF) == alpha),
                    "The stored shape of the edited territory is not faded behind its live bounds");
            int beta = store.state().areas().get(1).color();
            require(
                    colors.stream().anyMatch(c -> c == (0xFF000000 | beta)),
                    "Areas not being edited lost their full outline");

            // Writing another change keeps an unsaved name; a deletion leaves nothing checked.
            press(controller, "areasButton");
            pick(controller, store, b.id());
            text(controller, 4).setValue("Unsaved name");
            call(controller, "toggleAreaMapVisibility");
            AreaDraft draft = (AreaDraft) get(controller, "areaDraft");
            require(
                    text(controller, 4).getValue().equals("Unsaved name") && "Unsaved name".equals(draft.name),
                    "Switching the map layer silently dropped the unsaved name");
            key(controller, InputConstants.KEY_DELETE, 0);
            require(
                    store.state().areas().size() == 1
                            && ((Set<?>) get(controller, "selectedAreaIds")).isEmpty()
                            && get(controller, "areaId") == null
                            && draft.isEmpty()
                            && text(controller, 4).getValue().isEmpty(),
                    "Deleting an area checked another one or kept its draft");
            // Deleting the area being edited leaves its shape on the map as a new selection, not as an edit of nothing.
            SelectionState edited = (SelectionState) get(controller, "state");
            SelectionState.Snapshot selectionBefore = edited.snapshot();
            SavedAreaStore.Area last = store.state().areas().get(0);
            edited.load(last.geometry(), last.id());
            pick(controller, store, last.id());
            press(controller, "deleteButton");
            require(
                    store.state().areas().isEmpty() && edited.source() == null && edited.geometry() != null,
                    "Deleting the area being edited left the selection editing it");
            press(controller, "managementUndo");
            require(store.state().areas().size() == 1, "Undo did not bring the deleted area back");
            edited.restore(selectionBefore);
        } finally {
            autosaveProperties(controller);
            store.replace(saved);
            selection.restore(initial);
            set(controller, "dialog", dialog(controller, "NONE"));
            ((Set<?>) get(controller, "selectedAreaIds")).clear();
            set(controller, "areaId", null);
            ((SelectionHistory) get(controller, "history")).clear();
            call(controller, "updateVisibility");
        }
        System.out.println(
                "PASS: area properties wait for Save as one undo step, autosave settings, Save hiding, area copy, territory shape autosave");
    }

    static void checkLayersAndOverlap(ExactSelectionController controller, SavedAreaStore store) throws Exception {
        // Exact shares, also of two separate pieces and far from the origin, where a plain shoelace sum loses
        // precision.
        AreaGeometry square = new RectangleGeometry(new SelectionBounds(0, 0, 9, 9));
        require(
                square.sharedArea(new RectangleGeometry(new SelectionBounds(5, 5, 14, 14))) == 25,
                "Overlap of two rectangles is wrong");
        require(
                square.sharedArea(new RectangleGeometry(new SelectionBounds(10, 0, 19, 9))) == 0,
                "Rectangles touching along an edge share an area");
        require(
                square.sharedArea(new PolygonGeometry(
                                List.of(new GridPoint(0, 0), new GridPoint(10, 0), new GridPoint(0, 10))))
                        == 50,
                "Overlap with a triangle is wrong");
        AreaGeometry hook = new PolygonGeometry(List.of(
                new GridPoint(0, 0),
                new GridPoint(10, 0),
                new GridPoint(10, 2),
                new GridPoint(2, 2),
                new GridPoint(2, 8),
                new GridPoint(10, 8),
                new GridPoint(10, 10),
                new GridPoint(0, 10)));
        require(
                hook.sharedArea(new RectangleGeometry(new SelectionBounds(5, 0, 9, 9))) == 20,
                "Overlap in two pieces is wrong");
        require(
                hook.translated(29_000_000, 29_000_000)
                                .sharedArea(new RectangleGeometry(
                                        new SelectionBounds(29_000_005, 29_000_000, 29_000_009, 29_000_009)))
                        == 20,
                "Overlap far from the origin is wrong");
        require(
                square.sharedArea(new PolylineGeometry(List.of(new GridPoint(0, 0), new GridPoint(9, 9)))) == 0,
                "A route shares an area");

        SavedAreaStore.State saved = store.state();
        var low = SavedAreaStore.create("Low", new SelectionBounds(0, 0, 9, 9), 0x111111, 25, null);
        var far = SavedAreaStore.create("Far", new SelectionBounds(500, 500, 509, 509), 0x222222, 25, null);
        var mid = SavedAreaStore.create("Mid", new SelectionBounds(5, 5, 14, 14), 0x333333, 25, null);
        var top = SavedAreaStore.create("Top", new SelectionBounds(8, 8, 12, 12), 0x444444, 25, null);
        java.util.function.Supplier<List<String>> order = () ->
                store.state().areas().stream().map(SavedAreaStore.Area::name).toList();
        try {
            store.replace(new SavedAreaStore.State(List.of(low, far, mid, top), List.of(), true, true));
            require(
                    controller.areaEdits.nextLayer(top, 1) < 0 && controller.areaEdits.nextLayer(low, -1) < 0,
                    "The top and bottom areas can still move on");
            // One step passes the next area it overlaps, not one elsewhere on the map.
            controller.areaEdits.moveLayer(low, 1);
            require(
                    order.get().equals(List.of("Far", "Mid", "Low", "Top")),
                    "Move up did not pass the overlapping area: " + order.get());
            controller.undo();
            require(
                    order.get().equals(List.of("Low", "Far", "Mid", "Top")),
                    "Undo did not restore the order: " + order.get());
            controller.redo();
            controller.areaEdits.moveLayer(top, -1);
            require(
                    order.get().equals(List.of("Far", "Mid", "Top", "Low")),
                    "Move down did not pass the overlapping area: " + order.get());
            // A hidden area is passed over: moving past it would show no change.
            store.replace(new SavedAreaStore.State(List.of(low, mid.withVisible(false), top), List.of(), true, true));
            controller.areaEdits.moveLayer(low, 1);
            require(
                    order.get().equals(List.of("Mid", "Top", "Low")),
                    "Move up stopped at a hidden area: " + order.get());

            store.replace(new SavedAreaStore.State(List.of(low, far, mid), List.of(), true, true));
            press(controller, "areasButton");
            controller.areasWindow.selectedAreaIds.clear();
            controller.areasWindow.selectedAreaIds.addAll(List.of(low.id(), mid.id()));
            controller.updateVisibility();
            require(controller.areasWindow.overlap() > 0, "Two overlapping areas show no overlap");
            controller.areasWindow.selectedAreaIds.clear();
            controller.areasWindow.selectedAreaIds.addAll(List.of(low.id(), far.id()));
            controller.updateVisibility();
            require(controller.areasWindow.overlap() == 0, "Areas that do not overlap show an overlap");
            controller.areasWindow.selectedAreaIds.clear();
            press(controller, "managementClose");
        } finally {
            store.replace(saved);
        }
    }

    static void checkAreaListAndTransfer(ExactSelectionController controller, SavedAreaStore store, Path directory)
            throws Exception {
        SavedAreaStore.State saved = store.state();
        var roads = new SavedAreaStore.Group("roads", "Roads", true);
        var c = SavedAreaStore.create("Charlie", new SelectionBounds(0, 0, 4, 4), 0x111111, 25, null);
        var a = SavedAreaStore.create("alpha", new SelectionBounds(10, 0, 14, 4), 0x222222, 25, "roads");
        var d = SavedAreaStore.create("Delta", new SelectionBounds(20, 0, 24, 4), 0x333333, 25, "roads");
        var b = SavedAreaStore.create("Bravo", new SelectionBounds(30, 0, 34, 4), 0x444444, 25, null);
        try {
            store.replace(new SavedAreaStore.State(List.of(c, a, d, b), List.of(roads), true, true));
            press(controller, "areasButton");
            clickRow(controller, 0, 0);
            clickRow(controller, 2, InputConstants.MOD_SHIFT);
            require(
                    checkedNames(controller, store).equals(Set.of("Charlie", "alpha", "Delta")),
                    "Shift+click did not check the range");
            clickRow(controller, 1, InputConstants.MOD_CONTROL);
            require(
                    checkedNames(controller, store).equals(Set.of("Charlie", "Delta")),
                    "Ctrl+click did not toggle one area");
            clickRow(controller, 3, InputConstants.MOD_CONTROL | InputConstants.MOD_SHIFT);
            // The Ctrl+click on alpha moved the anchor there, so the added range is alpha..Bravo.
            require(
                    checkedNames(controller, store).equals(Set.of("Charlie", "alpha", "Delta", "Bravo")),
                    "Ctrl+Shift+click did not add the range from the last clicked area");
            clickRow(controller, 1, 0);
            require(checkedNames(controller, store).equals(Set.of("alpha")), "Plain click did not check a single area");

            press(controller, "areaSortButton");
            choose(controller, "exactselection.order_name");
            List<?> order = (List<?>) call(controller, "displayedAreas");
            require(
                    order.stream()
                            .map(area -> ((SavedAreaStore.Area) area).name())
                            .toList()
                            .equals(List.of("alpha", "Bravo", "Charlie", "Delta")),
                    "Name order is wrong: " + order);
            clickRow(controller, 1, 0);
            require(checkedNames(controller, store).equals(Set.of("Bravo")), "Rows do not follow the sorted order");
            controller.areasWindow.chooseTab("roads");
            require(
                    controller.areasWindow.displayedAreas().stream()
                            .map(SavedAreaStore.Area::name)
                            .toList()
                            .equals(List.of("alpha", "Delta")),
                    "A group's tab must list that group's areas");
            controller.areasWindow.chooseTab(AreasWindow.UNGROUPED);
            require(
                    controller.areasWindow.displayedAreas().stream()
                            .map(SavedAreaStore.Area::name)
                            .toList()
                            .equals(List.of("Bravo", "Charlie")),
                    "The tab without a group must list the areas in none");
            controller.areasWindow.chooseTab(AreasWindow.ALL);
            press(controller, "areaSortButton");
            choose(controller, "exactselection.order_layers");
            require(get(controller, "areaSort").toString().equals("LAYER"), "The layer order was not chosen again");
            // Search by name, case-insensitive; All checks only what the search shows.
            EditBox search = (EditBox) get(controller, "areaSearch");
            require(search.visible, "The Areas window has no search field");
            search.setValue("RAV");
            require(
                    ((List<?>) call(controller, "displayedAreas"))
                            .stream()
                                    .map(area -> ((SavedAreaStore.Area) area).name())
                                    .toList()
                                    .equals(List.of("Bravo")),
                    "Search did not find Bravo by part of its name");
            unselect(controller);
            key(controller, InputConstants.KEY_A, InputConstants.MOD_CONTROL);
            require(checkedNames(controller, store).equals(Set.of("Bravo")), "All checked areas the search hides");
            call(controller, "updateVisibility");
            require(
                    !((Button) get(controller, "areaSelectAll")).active,
                    "All stays active with every found area checked");
            search.setValue("");
            call(controller, "updateVisibility");
            require(
                    ((Button) get(controller, "areaSelectAll")).active,
                    "All is unavailable with unchecked areas shown");
            search.setValue("RAV");
            search.setValue("nothing like it");
            require(((List<?>) call(controller, "displayedAreas")).isEmpty(), "Search kept areas that do not match");
            search.setValue("");
            require(((List<?>) call(controller, "displayedAreas")).size() == 4, "An empty search hid areas");
            checkLayout(controller);
            require(copyChoices(controller).size() == 9, "The card's picture offers too few values to copy");
            key(controller, InputConstants.KEY_ESCAPE, 0);

            unselect(controller);
            press(controller, "areaExportFile");
            Path folder = AreaTransfer.folder(directory);
            List<Path> files = AreaTransfer.list(folder);
            require(
                    files.size() == 1 && AreaTransfer.read(files.get(0)).areas().size() == 4,
                    "Exporting all areas wrote no complete file");
            require(fileToast(controller) != null, "Export did not offer to show the file");
            press(controller, "areaImport");
            require(window(controller).equals("IMPORT"), "Import window did not open");
            require(
                    ((Button) get(controller, "importOpenFolder")).visible,
                    "The import window has no button for its folder");
            readFiles(controller);
            checkLayout(controller);
            TransferWindow exchange = (TransferWindow) get(controller, "transferWindow");
            require(
                    exchange.chosenFile().equals(files.get(0))
                            && exchange.summary(files.get(0)).contains("file_summary"),
                    "The newest file is not the chosen one");
            require(
                    !((Button) get(controller, "importAdd")).active
                            && !((Button) get(controller, "importKeep")).visible
                            && exchange.incoming().isEmpty(),
                    "A file whose areas are all here offers to add them");
            key(controller, InputConstants.KEY_RETURN, 0);
            require(
                    window(controller).equals("IMPORT") && store.state().areas().size() == 4,
                    "Re-importing the same areas created duplicates");
            press(controller, "managementClose");
            checkImportChoices(controller, store, folder);
            store.replace(new SavedAreaStore.State(List.of(c), List.of(), true, true));
            press(controller, "areaImport");
            readFiles(controller);
            press(controller, "importAdd");
            require(
                    store.state().areas().size() == 4
                            && store.state().groups().size() == 1
                            && store.state().groups().get(0).name().equals("Roads")
                            && store.state().areas().stream()
                                    .filter(area -> area.name().equals("Delta"))
                                    .allMatch(area -> area.groupId()
                                            .equals(store.state()
                                                    .groups()
                                                    .get(0)
                                                    .id())),
                    "Import did not restore areas with their group matched by name");
            press(controller, "managementUndo");
            require(store.state().areas().size() == 1, "Import was not one undo step");
            press(controller, "managementRedo");

            groupWindow(controller, store.state().groups().get(0).id());
            press(controller, "groupExport");
            checkLayout(controller);
            Path groupFile = AreaTransfer.list(folder).get(0);
            require(
                    AreaTransfer.read(groupFile).areas().stream()
                            .map(SavedAreaStore.Area::name)
                            .sorted()
                            .toList()
                            .equals(List.of("Delta", "alpha")),
                    "Group export must contain exactly that group's areas");
            press(controller, "managementClose");
        } finally {
            store.replace(saved);
            set(controller, "dialog", dialog(controller, "NONE"));
            ((Set<?>) get(controller, "selectedAreaIds")).clear();
            set(controller, "areaId", null);
            set(controller, "areaSort", get(controller, "areaSort").getClass().getEnumConstants()[0]);
            ((SelectionHistory) get(controller, "history")).clear();
            set(controller, "message", "");
            call(controller, "updateVisibility");
        }
        System.out.println(
                "PASS: Shift/Ctrl area selection, sorting, name copy, export/import with duplicate skipping and group matching, group export");
    }

    /** The exchange window reads its files in the background; a test waits for them. */
    private static void readFiles(ExactSelectionController controller) throws Exception {
        TransferWindow exchange = (TransferWindow) get(controller, "transferWindow");
        exchange.importInfos.values().forEach(read -> read.join());
        controller.updateVisibility();
    }

    /** A file with a new area and a namesake: what the window says, both ways of adding, broken files and undo. */
    private static void checkImportChoices(ExactSelectionController controller, SavedAreaStore store, Path folder)
            throws Exception {
        SavedAreaStore.State before = store.state();
        var here = before.areas().get(0);
        var moved = SavedAreaStore.create(here.name(), new SelectionBounds(500, 500, 509, 509), 0x010203, 60, null);
        var fresh = SavedAreaStore.create("Fresh", new SelectionBounds(520, 500, 529, 509), 0x040506, 40, null);
        store.replace(new SavedAreaStore.State(
                before.areas().stream().map(area -> area.withGroup(null)).toList(), List.of()));
        SavedAreaStore.State ungrouped = store.state();
        Path broken = Files.writeString(folder.resolve("zz broken.json"), "{");
        Path file = AreaTransfer.export(folder, "choices", List.of(moved, fresh), List.of());
        Files.setLastModifiedTime(broken, FileTime.fromMillis(System.currentTimeMillis() + 60_000));
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() + 30_000));
        press(controller, "areaImport");
        readFiles(controller);
        TransferWindow exchange = (TransferWindow) get(controller, "transferWindow");
        require(
                exchange.importFiles.get(0).equals(broken)
                        && exchange.chosenFile().equals(file),
                "A file that cannot be read was chosen: " + exchange.chosenFile());
        require(exchange.summary(broken).contains("file_broken"), "A damaged file gives no reason");
        require(
                ((Button) get(controller, "importAdd")).active
                        && ((Button) get(controller, "importKeep")).visible
                        && exchange.incoming().size() == 2,
                "A namesake offers no choice");
        checkLayout(controller);
        // A click on a file that cannot be read picks nothing.
        Rect row = exchange.rowRect(rect(controller), 0);
        controller.mouseClicked(left(row.x() + 40, row.y() + 8, 0), false);
        controller.mouseReleased(left(row.x() + 40, row.y() + 8, 0));
        require(exchange.chosenFile().equals(file), "A click on a damaged file picked it");
        press(controller, "importReplace");
        press(controller, "importAdd");
        var replaced = store.state().areas();
        require(
                window(controller).equals("AREAS")
                        && replaced.size() == ungrouped.areas().size() + 1
                        && replaced.get(0).id().equals(here.id())
                        && replaced.get(0).color() == 0x010203,
                "Replacing by name did not keep the area here and give it the file's look");
        Toasts toasts = (Toasts) get(controller, "toasts");
        require(toasts.shown.get(toasts.shown.size() - 1).run != null, "An import offers no undo");
        toasts.shown.get(toasts.shown.size() - 1).run.run();
        require(store.state().equals(ungrouped), "Undo did not take the import back");
        press(controller, "areaImport");
        readFiles(controller);
        key(controller, InputConstants.KEY_RETURN, 0);
        require(
                store.state().areas().size() == ungrouped.areas().size() + 2,
                "Enter did not add the chosen file keeping both");
        // The offer to undo stays only while the import is the latest step.
        Toasts.Toast offer = toasts.shown.get(toasts.shown.size() - 1);
        toasts.tick(0, 0);
        require(toasts.shown.contains(offer), "The offer to undo left at once");
        controller.undo();
        toasts.tick(0, 0);
        require(!toasts.shown.contains(offer), "A message offers to undo what is already undone");
        press(controller, "areaImport");
        readFiles(controller);
        key(controller, InputConstants.KEY_RETURN, 0);
        offer = toasts.shown.get(toasts.shown.size() - 1);
        ((AreaEdits) get(controller, "areaEdits")).changeAreas(ungrouped, "area_update");
        toasts.tick(0, 0);
        require(!toasts.shown.contains(offer), "A message offers to undo a step that another has followed");
        controller.undo();
        controller.undo();
        // With a contour begun, the message's Undo still takes back the import and leaves the knot.
        press(controller, "areaImport");
        readFiles(controller);
        key(controller, InputConstants.KEY_RETURN, 0);
        offer = toasts.shown.get(toasts.shown.size() - 1);
        set(polygon(controller), "mode", true);
        List<?> begun = (List<?>) get(polygon(controller), "draft");
        List.class.getMethod("add", Object.class).invoke(begun, new GridPoint(70, 70));
        offer.run.run();
        require(
                store.state().equals(ungrouped) && begun.size() == 1,
                "The message's Undo took a knot instead of the import");
        set(polygon(controller), "mode", false);
        begun.clear();
        Files.delete(broken);
        Files.delete(file);
        store.replace(before);
    }

    private static Rect rect(ExactSelectionController controller) throws Exception {
        int[] rect = dialogRect(controller);
        return new Rect(rect[0], rect[1], rect[2], rect[3]);
    }

    /** Groups in their own window and from the Areas window: creating, assigning, hiding, undo and the layouts. */
    static void checkGroups(
            ExactSelectionController controller,
            GuiMap map,
            SavedAreaStore store,
            SavedAreaStore minimapStore,
            SelectionState selection,
            Path directory,
            MapBridge.Context context)
            throws Exception {
        controller.init();
        press(controller, "areasButton");
        require(
                ((Set<?>) get(controller, "selectedAreaIds")).isEmpty(),
                "Areas window opened with an area already checked");
        checkLayout(controller);
        // "+" opens a draft under a default name; nothing is written until it is saved.
        State untouched = store.state();
        press(controller, "newGroupTab");
        require(
                window(controller).equals("GROUP")
                        && store.state().equals(untouched)
                        && text(controller, 5).getValue().equals("exactselection.group_default_name")
                        && ((Button) get(controller, "groupSave")).visible
                        && !((Button) get(controller, "groupDelete")).visible,
                "The new tab did not open a draft of a group");
        checkLayout(controller);
        press(controller, "groupCancel");
        require(window(controller).equals("AREAS") && store.state().equals(untouched), "Cancel changed the saved file");
        press(controller, "newGroupTab");
        enter(controller, map, 5, "   ");
        require(
                store.state().equals(untouched) && !((Button) get(controller, "groupSave")).active,
                "A draft with an empty name can be saved");
        enter(controller, map, 5, "Buildings");
        require(
                window(controller).equals("AREAS")
                        && store.state().groups().size() == 1
                        && store.state().groups().get(0).name().equals("Buildings")
                        && areas(controller)
                                .tab
                                .equals(store.state().groups().get(0).id()),
                "Saving the draft did not make the group and open its tab");
        require(get(controller, "message").toString().contains("group_created"), "A new group is not announced");
        String firstGroup = store.state().groups().get(0).id();
        // The group's tab has a button for its window, where a typed name is saved at once.
        press(controller, "editGroupButton");
        require(window(controller).equals("GROUP"), "The button of the group's tab did not open it");
        enter(controller, map, 5, "Houses");
        require(
                store.state().groups().get(0).name().equals("Houses")
                        && store.state().groups().get(0).id().equals(firstGroup),
                "Enter did not rename the group in place");
        enter(controller, map, 5, "Buildings");
        press(controller, "managementClose");
        require(window(controller).equals("AREAS"), "Closing the group window left the Areas window");
        areas(controller).chooseTab(AreasWindow.ALL);
        controller.updateVisibility();
        press(controller, "newGroupTab");
        text(controller, 5).setValue("buildings");
        controller.updateVisibility();
        require(!((Button) get(controller, "groupSave")).active, "A draft took the name of another group");
        enter(controller, map, 5, "Shops");
        require(
                store.state().groups().size() == 2
                        && store.state().groups().get(1).name().equals("Shops"),
                "The second group was not made or named");
        String secondGroup = store.state().groups().get(1).id();
        areas(controller).chooseTab(secondGroup);
        controller.updateVisibility();
        press(controller, "editGroupButton");
        enter(controller, map, 5, "buildings");
        require(
                store.state().groups().get(1).name().equals("Shops")
                        && get(controller, "message").toString().contains("group_name_taken"),
                "A second group took the name of the first");
        // A typed name survives a resize and is saved on the way out.
        text(controller, 5).setValue("Stores");
        controller.init();
        require(text(controller, 5).getValue().equals("Stores"), "Resize lost the group name draft");
        press(controller, "managementClose");
        require(
                store.state().groups().get(1).name().equals("Stores")
                        && store.state().groups().get(1).id().equals(secondGroup),
                "Leaving the window did not save the typed name");
        areas(controller).chooseTab(AreasWindow.ALL);
        controller.updateVisibility();
        checkLayout(controller);
        row(controller, 0, false);
        enter(controller, map, 4, "Renamed first");
        require(
                store.state().areas().size() == 2
                        && store.state().areas().get(0).name().equals("Renamed first"),
                "Enter in area name created an area instead of renaming it");
        press(controller, "groupAssign");
        checkLayout(controller);
        choose(controller, "Stores");
        require(store.state().areas().get(0).groupId().equals(secondGroup), "Clicked group was not assigned");
        press(controller, "groupAssign");
        choose(controller, "exactselection.group_none");
        require(store.state().areas().get(0).groupId() == null, "No group did not remove the assignment");
        press(controller, "groupAssign");
        choose(controller, "Stores");
        // The feather beside a group in the list opens its window.
        press(controller, "groupAssign");
        Rect feather = controller.dropdown.editRect(0);
        click(controller, feather.x() + 4, feather.y() + 4, 0);
        require(
                window(controller).equals("GROUP")
                        && firstGroup.equals(
                                controller.groupsWindow.selectedGroup().id()),
                "The feather in the list did not open the group");
        press(controller, "managementClose");
        press(controller, "groupAssign");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        require(
                window(controller).equals("AREAS")
                        && secondGroup.equals(store.state().areas().get(0).groupId()),
                "Closing the list changed the area group");
        row(controller, 1, true);
        require(((Set<?>) get(controller, "selectedAreaIds")).size() == 2, "Checkbox did not add the second area");
        // With several areas checked, they are dragged onto a group's tab.
        dragToTab(controller, 0, firstGroup);
        require(
                store.state().areas().stream().allMatch(area -> firstGroup.equals(area.groupId())),
                "Bulk assignment missed an area");
        groupWindow(controller, firstGroup);
        press(controller, "groupVisibility");
        require(!store.state().groups().get(0).visible(), "Group hide did not persist");
        require(
                store.state().areas().stream().allMatch(SavedAreaStore.Area::visible),
                "Group hiding destroyed individual visibility");
        press(controller, "groupMinimapVisibility");
        require(!store.state().groups().get(0).minimap(), "The group's Minimap switch did not persist");
        minimapStore.useContext(context);
        require(minimapStore.state().equals(store.state()), "Minimap store did not refresh after hiding a group");
        click(controller, controller.groupsWindow.iconRect(3));
        require(store.state().groups().get(0).icon().equals("anvil"), "A click on a picture did not take it");
        press(controller, "managementClose");
        press(controller, "areaVisibility");
        require(
                store.state().areas().stream().noneMatch(SavedAreaStore.Area::visible),
                "Bulk area hide did not persist");
        press(controller, "areaVisibility");
        require(
                store.state().areas().stream().allMatch(SavedAreaStore.Area::visible),
                "Bulk area show did not persist");
        // Several areas go into a new group by dragging them onto "+", once the draft is saved.
        State before = store.state();
        dragToTab(controller, 0, "+");
        require(
                window(controller).equals("GROUP") && store.state().equals(before),
                "Dragging onto the new tab did not open a draft");
        press(controller, "groupSave");
        require(window(controller).equals("AREAS"), "Saving the draft did not return to the Areas window");
        areas(controller).chooseTab(AreasWindow.ALL);
        controller.updateVisibility();
        String thirdGroup = store.state().groups().get(2).id();
        require(
                store.state().areas().stream().allMatch(area -> thirdGroup.equals(area.groupId())),
                "New group assignment failed");
        set(polygon(controller), "mode", true);
        List<?> draft = (List<?>) get(polygon(controller), "draft");
        List.class.getMethod("add", Object.class).invoke(draft, new GridPoint(70, 70));
        press(controller, "managementUndo");
        require(draft.size() == 1, "Management undo removed a polygon vertex instead of undoing the area operation");
        set(polygon(controller), "mode", false);
        draft.clear();
        require(
                store.state().areas().stream().allMatch(area -> firstGroup.equals(area.groupId()))
                        && store.state().groups().size() == 2,
                "One undo did not take back the group and its areas");
        press(controller, "managementRedo");
        groupWindow(controller, thirdGroup);
        text(controller, 5).setValue("Harbour");
        controller.suspend();
        require(
                store.state().groups().stream().anyMatch(g -> g.name().equals("Harbour")),
                "A typed group name was lost with the map screen");
        controller.undo();
        controller.updateVisibility();
        press(controller, "areasButton");
        groupWindow(controller, thirdGroup);
        press(controller, "groupDelete");
        require(
                window(controller).equals("AREAS")
                        && store.state().groups().size() == 2
                        && store.state().areas().stream().allMatch(area -> area.groupId() == null),
                "Deleting a group failed to preserve and ungroup its areas");
        require(!((Toasts) get(controller, "toasts")).shown.isEmpty(), "Deleting a group offers no Undo");
        press(controller, "managementUndo");
        require(
                store.state().groups().size() == 3
                        && store.state().areas().stream().allMatch(area -> thirdGroup.equals(area.groupId())),
                "Undo group deletion failed");
        unselect(controller);
        press(controller, "saveSelectionButton");
        enter(controller, map, 7, "Third area");
        require(
                store.state().areas().size() == 3 && ((Set<?>) get(controller, "selectedAreaIds")).size() == 1,
                "Saved area was not selected");
        require(selection.bounds() == null, "Saving from the Areas window kept the selection");
        selection.set(new SelectionBounds(40, 40, 50, 50));
        call(controller, "updateVisibility");
        SavedAreaStore reloaded = new SavedAreaStore(directory);
        reloaded.useContext(context);
        require(reloaded.state().equals(store.state()), "Group operations were lost after reloading saved data");
        for (int[] size : List.of(new int[] {320, 240}, new int[] {480, 270}, new int[] {960, 540})) {
            map.width = size[0];
            map.height = size[1];
            controller.init();
            checkLayout(controller);
            // A low screen shows the list and the card as two pages.
            if (areas(controller).selectedAreaIds.isEmpty()) row(controller, 0, false);
            if (map.height < 330 && !areas(controller).cardPage) press(controller, "openCard");
            checkLayout(controller);
            press(controller, "groupAssign");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            if (map.height < 330) press(controller, "cardBack");
            unselect(controller);
            press(controller, "saveSelectionButton");
            checkLayout(controller);
            press(controller, "modalCancel");
            groupWindow(controller, firstGroup);
            checkLayout(controller);
            press(controller, "managementClose");
        }
    }
}
