package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import dev.exactselection.SavedAreaStore.State;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;
import xaero.map.gui.GuiMap;
import xaero.map.region.MapBlock;

/** One check for each fault found while polishing: it failed before the fault was put right. */
final class FixChecks {
    private FixChecks() {}

    static void checkSmallSearched(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Allocator unsafe,
            Path directory,
            MapBridge.Context context)
            throws Exception {
        ExactSelectionController controller = toolOn(map, bridge, minecraft, directory, context, true, "fix-small");
        Area small = SavedAreaStore.create("Tiny", new SelectionBounds(0, 0, 4, 4), 0x123456, 25, null);
        Area route = SavedAreaStore.create(
                "Stub", new PolylineGeometry(List.of(new GridPoint(0, 20), new GridPoint(9, 20))), 0x654321, 25, null);
        for (Area area : List.of(small, route)) {
            RecordingGraphics graphics = graphics(unsafe);
            controller.mapOverlays.renderHighlight(graphics, controller.checkedFrame(), area);
            require(
                    graphics.events.stream().anyMatch(event -> area.name().equals(event.text())),
                    "The found area " + area.name() + " is drawn without its name");
        }
        System.out.println("PASS: a small area found by search keeps its name");
    }

    static void checkImportFileRewritten(
            GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        ExactSelectionController controller = toolOn(map, bridge, minecraft, directory, context, true, "fix-import");
        SavedAreaStore store = (SavedAreaStore) get(controller, "areaStore");
        TransferWindow transfer = controller.transferWindow;
        Path folder = AreaTransfer.folder(store.root());
        Area there = SavedAreaStore.create("There", new SelectionBounds(200, 200, 209, 209), 0x123456, 25, null);
        Path file = AreaTransfer.export(folder, "one", List.of(there), List.of());
        transfer.openImport(Dialog.NONE);
        for (int i = 0; i < 500 && transfer.chosenFile() == null; i++) Thread.sleep(10);
        require(file.equals(transfer.chosenFile()), "The exported file was not offered");
        transfer.importPick = file;
        controller.updateVisibility();

        // The file is being read again after it was written over.
        transfer.importInfos = Map.of(file, new CompletableFuture<>());
        controller.updateVisibility();
        require(transfer.chosenFile() == null, "A file still being read was taken for a read one");
        key(controller, InputConstants.KEY_RETURN, 0);
        require(store.state().areas().size() == 1, "Enter added from a file still being read");

        transfer.importInfos =
                Map.of(file, CompletableFuture.completedFuture(new TransferWindow.FileInfo(null, "file_broken", 0)));
        controller.updateVisibility();
        key(controller, InputConstants.KEY_RETURN, 0);
        require(store.state().areas().size() == 1, "Enter added from a broken file");
        System.out.println("PASS: a file rewritten under the import window");
    }

    static void checkTypedNumbers(
            GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        ExactSelectionController controller = toolOn(map, bridge, minecraft, directory, context, true, "fix-numbers");
        SelectionState selection = (SelectionState) get(controller, "state");
        selection.set(new SelectionBounds(0, 0, 19, 9));
        controller.exactNumbers.open(DialogField.WIDTH);
        controller.updateVisibility();
        controller.field(DialogField.WIDTH).setValue("30");
        key(controller, InputConstants.KEY_TAB, 0);
        controller.updateVisibility();
        require(
                selection.bounds().width() == 30,
                "Tab lost the typed width: " + selection.bounds().width());
        require(controller.screen.getFocused() == controller.field(DialogField.LENGTH), "Tab did not move on");
        require(
                controller.field(DialogField.LENGTH).getHighlighted().equals("10"),
                "The next field's text is not selected to be typed over");

        controller.field(DialogField.LENGTH).setValue("abc");
        key(controller, InputConstants.KEY_TAB, 0);
        controller.updateVisibility();
        require(
                controller.field(DialogField.LENGTH).getValue().equals("abc")
                        && selection.bounds().length() == 10,
                "A refused text did not stay in its field");

        controller.exactNumbers.open(DialogField.WIDTH);
        controller.updateVisibility();
        controller.field(DialogField.WIDTH).setValue("50");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        controller.updateVisibility();
        require(selection.bounds().width() == 30, "Esc applied what was typed");
        System.out.println("PASS: a typed number is kept when its field is left");
    }

    static void checkImportedGroupCase() {
        Group here = new Group("g1", "Базы", true);
        Group there = new Group("g2", "базы", true);
        Area area = SavedAreaStore.create("A", new SelectionBounds(0, 0, 9, 9), 0, 25, "g2");
        AreaTransfer.Merge merge = AreaTransfer.merge(
                new State(List.of(), List.of(here), true, true), new State(List.of(area), List.of(there)));
        require(
                merge.groupsAdded() == 0
                        && merge.state().groups().size() == 1
                        && merge.state().areas().get(0).groupId().equals("g1"),
                "Import made a second group of the same name in another case");
        System.out.println("PASS: imported groups are matched whatever the case");
    }

    /** Gives the brush a flat piece of land with a lake at 10..29 instead of Xaero's map. */
    static final class FakeSource implements BrushTool.Source {
        int layer, missing;
        /** How many regions the brush had when it last asked. */
        int had = -1;

        @Override
        public int layer() {
            return layer;
        }

        @Override
        public int collect(Map<Long, BrushMap> read, BrushReader.Square square) {
            had = read.size();
            BrushMap part = new BrushMap(-64, -64, 128, 128);
            for (int z = -64; z < 64; z++)
                for (int x = -64; x < 64; x++) {
                    boolean water = x >= 10 && x < 30 && z >= 10 && z < 30;
                    part.set(x, z, water ? BrushMap.WATER : BrushMap.LAND, 64);
                }
            read.put(-1L, part);
            return missing;
        }
    }

    private static ExactSelectionController brushOn(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Path directory,
            MapBridge.Context context,
            FakeSource source,
            String folder)
            throws Exception {
        ExactSelectionController controller = toolOn(map, bridge, minecraft, directory, context, true, folder);
        controller.brushTool.source = source;
        controller.brushTool.open();
        controller.updateVisibility();
        require(window(controller).equals("BRUSH"), "The brush did not open");
        return controller;
    }

    /** A click on the lake of the fake map: the screen's middle is the world's origin, one block a pixel. */
    private static void takeLake(ExactSelectionController controller) throws Exception {
        click(controller, controller.screen.width / 2.0 + 20, controller.screen.height / 2.0 + 20, 0);
        settle(controller);
        require(controller.brushTool.current(), "The brush took nothing");
    }

    private static void settle(ExactSelectionController controller) throws Exception {
        for (int i = 0; i < 500 && controller.brushTool.busy(); i++) {
            Thread.sleep(10);
            controller.brushTool.tick();
        }
        controller.updateVisibility();
        require(!controller.brushTool.busy(), "The brush did not finish");
    }

    private static int undoSteps(ExactSelectionController controller) throws Exception {
        return ((Deque<?>) get(get(controller, "history"), "undo")).size();
    }

    static void checkBrushSaves(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Allocator unsafe,
            Path directory,
            MapBridge.Context context)
            throws Exception {
        ExactSelectionController controller =
                brushOn(map, bridge, minecraft, directory, context, new FakeSource(), "fix-brush-saves");
        // The tag beside the title explains itself under the pointer. The test font is 6 pixels a character.
        Rect window = controller.windows.dialogRect();
        int x = window.x() + 14 + 6 * "exactselection.brush_title".length() + 4, y = window.y() + 12;
        // Only the window's own tips are drawn: buttons need a screen that the test does not have.
        controller.lastMouseX = x;
        controller.lastMouseY = y;
        RecordingGraphics over = graphics(unsafe);
        controller.windows.window().renderOver(over, window);
        controller.lastMouseY = y + 40;
        RecordingGraphics beside = graphics(unsafe);
        controller.windows.window().renderOver(beside, window);
        require(
                drawn(over, "brush_experimental_check") && !drawn(beside, "brush_experimental_check"),
                "The brush's tag does not explain itself under the pointer");
        SavedAreaStore store = (SavedAreaStore) get(controller, "areaStore");
        SelectionState selection = (SelectionState) get(controller, "state");
        takeLake(controller);
        int steps = undoSteps(controller);

        press(controller, "brushSave");
        require(window(controller).equals("AREA_NAME"), "Save did not ask for a name");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        controller.updateVisibility();
        require(
                window(controller).equals("BRUSH") && controller.brushTool.current(),
                "Cancel did not return to the brush with its contour");
        require(undoSteps(controller) == steps, "Asking for a name made an undo step");

        press(controller, "brushSave");
        key(controller, InputConstants.KEY_RETURN, 0);
        controller.updateVisibility();
        require(store.state().areas().size() == 2, "The area was not saved");
        require(window(controller).equals("BRUSH"), "Saving closed the brush: " + window(controller));
        require(
                !controller.brushTool.current()
                        && selection.bounds() == null
                        && !((List<?>) call(controller, "notes")).toString().contains("brush_"),
                "The brush kept what it had saved");
        // Saving, then clearing the selection for the next place.
        require(undoSteps(controller) == steps + 2, "Saving made other undo steps: " + (undoSteps(controller) - steps));
        key(controller, InputConstants.KEY_ESCAPE, 0);
        controller.updateVisibility();
        require(window(controller).equals("NONE"), "Esc did not close the brush");
        System.out.println("PASS: saving from the brush returns to it");
    }

    static void checkBrushNotLoaded(
            GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        require(
                BrushReader.giveUp(new java.util.HashMap<>(), new BrushReader.Square(0, 0, 1024, 512)) == 2,
                "The regions given up are not counted");
        FakeSource source = new FakeSource();
        ExactSelectionController controller =
                brushOn(map, bridge, minecraft, directory, context, source, "fix-brush-loading");
        source.missing = 1;
        // On land, so that the fill runs into what the map does not have.
        click(controller, controller.screen.width / 2.0 - 20, controller.screen.height / 2.0 - 20, 0);
        require(controller.brushTool.busy(), "The brush did not wait for the region");
        // As if the wait had run out.
        set(controller.brushTool, "waitingSince", 1L);
        settle(controller);
        String notes = ((List<?>) call(controller, "notes")).toString();
        require(
                notes.contains("brush_not_loaded") && !notes.contains("brush_unexplored"),
                "A region that did not come is called unexplored: " + notes);
        System.out.println("PASS: a map that did not load in time is said to be so");
    }

    static void checkBrushState(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Allocator unsafe,
            Path directory,
            MapBridge.Context context)
            throws Exception {
        FakeSource source = new FakeSource();
        ExactSelectionController controller =
                brushOn(map, bridge, minecraft, directory, context, source, "fix-brush-state");
        double x = controller.screen.width / 2.0 + 20, y = controller.screen.height / 2.0 + 20;

        // A change of the cave layer while the map is read starts the reading again.
        source.missing = 1;
        click(controller, x, y, 0);
        controller.brushTool.tick();
        require(source.had > 0, "The regions read are not kept between frames");
        source.layer = 5;
        controller.brushTool.tick();
        require(source.had == 0, "Regions of two cave layers are mixed");

        // A new click cancels the work of the one before.
        source.missing = 0;
        controller.brushTool.tick();
        AtomicBoolean first = (AtomicBoolean) get(controller.brushTool, "cancelled");
        click(controller, x, y, 0);
        require(first.get(), "The work of the click before was not cancelled");
        settle(controller);

        // Water leaves the slider grey only while its contour is what is selected.
        require(!(boolean) call(controller, "slidable"), "The slider works on water");
        controller.undo();
        controller.updateVisibility();
        require((boolean) call(controller, "slidable"), "The slider stays grey after the water was undone");

        takeLake(controller);
        require(hintKeys(controller).contains("Enter"), "The strip does not offer to save");
        set(controller.brushTool, "waitingSince", Util.getMillis());
        require(!hintKeys(controller).contains("Enter"), "The strip offers to save while the brush works");
        System.out.println("PASS: the brush keeps to one layer, cancels old work and says what it can do");
    }

    @SuppressWarnings("unchecked")
    private static List<String> hintKeys(ExactSelectionController controller) throws Exception {
        List<String> keys = new ArrayList<>();
        for (Skin.Hint hint : (List<Skin.Hint>) call(get(controller, "hotbar"), "hints")) keys.add(hint.key());
        return keys;
    }

    static void checkLilyPads() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        MapBlock block = new MapBlock();
        block.setState(Blocks.LILY_PAD.defaultBlockState());
        block.setHeight(63);
        BrushMap read = new BrushMap(0, 0, 1, 1);
        var method = BrushReader.class.getDeclaredMethod("block", BrushMap.class, int.class, int.class, MapBlock.class);
        method.setAccessible(true);
        method.invoke(null, read, 0, 0, block);
        require(read.kind[0] == BrushMap.WATER, "A lily pad over water is taken for land");
        require(read.height[0] == 62, "The water under a lily pad stands at " + read.height[0]);
        System.out.println("PASS: lily pads are water");
    }

    static void checkDashes(MapBridge.Context context) throws Exception {
        // A staircase of sides two pixels long, as the brush draws along a slope.
        List<GridPoint> corners = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            corners.add(new GridPoint(i, i));
            corners.add(new GridPoint(i + 1, i));
        }
        corners.add(new GridPoint(40, 40));
        corners.add(new GridPoint(0, 40));
        PolygonGeometry stairs = new PolygonGeometry(corners);
        MapBridge.Frame frame = new MapBridge.Frame(context, 20, 20, 2, 1, 640, 360);
        GeometryScreenRenderer.Batch batch = new GeometryScreenRenderer.Batch(new Matrix3x2f(), 640, 360);
        MapOverlays.selectionOutline(batch, frame, stairs);
        float[] xy = (float[]) get(batch, "xy");
        int[] colors = (int[]) get(batch, "colors");
        int count = (int) get(batch, "count");
        double gold = 0;
        // The solid core of a stroke is the quad with the color at all four corners.
        for (int i = 0; i + 3 < count; i += 4)
            if (colors[i] == Skin.GOLD && colors[i + 1] == Skin.GOLD && colors[i + 2] == Skin.GOLD)
                gold += Math.hypot(xy[2 * (i + 3)] - xy[2 * i], xy[2 * (i + 3) + 1] - xy[2 * i + 1]);
        double share = gold / (stairs.perimeter() * 2);
        require(share > 0.5 && share < 0.7, "Dashes of 6 and gaps of 4 cover " + share + " of the outline");
        System.out.println("PASS: the dashes run on around the corners");
    }

    static void checkTooLargeFile(
            GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        ExactSelectionController controller = toolOn(map, bridge, minecraft, directory, context, true, "fix-large");
        SavedAreaStore store = (SavedAreaStore) get(controller, "areaStore");
        TransferWindow transfer = controller.transferWindow;
        Path folder = Files.createDirectories(AreaTransfer.folder(store.root()));
        Path file = folder.resolve("huge.json");
        Files.writeString(file, "{", StandardCharsets.UTF_8);
        try (RandomAccessFile sparse = new RandomAccessFile(file.toFile(), "rw")) {
            sparse.setLength(AreaTransfer.MAX_FILE_BYTES + 1);
        }
        transfer.openImport(Dialog.NONE);
        CompletableFuture<TransferWindow.FileInfo> read = transfer.importInfos.get(file);
        require(
                "file_too_large".equals(read.join().error()),
                "A file too large is called " + read.join().error());
        Files.delete(file);
        System.out.println("PASS: a file too large to read says so");
    }

    private static boolean drawn(RecordingGraphics graphics, String text) {
        return graphics.events.stream()
                .anyMatch(event -> event.text() != null && event.text().contains(text));
    }

    private static RecordingGraphics graphics(Allocator unsafe) throws Exception {
        RecordingGraphics graphics = (RecordingGraphics) unsafe.allocateInstance(RecordingGraphics.class);
        graphics.events = new ArrayList<>();
        graphics.transform = new Matrix3x2fStack(16);
        graphics.state = new GuiRenderState();
        return graphics;
    }
}
