package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.Tutorial.Step;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix3x2fStack;
import xaero.map.gui.GuiMap;

/** The tutorial: the offer and its answer, each step taken by real clicks and keys, and leaving it. */
final class TutorialChecks {
    private TutorialChecks() {}

    private static ExactSelectionController controller(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Path directory,
            MapBridge.Context context,
            UiState state,
            String folder)
            throws Exception {
        SavedAreaStore store = new SavedAreaStore(Files.createDirectories(directory.resolve(folder)));
        store.useContext(context);
        store.replace(new SavedAreaStore.State(
                List.of(SavedAreaStore.create("Saved", new SelectionBounds(-250, -100, -200, -50), 1, 25, null)),
                List.of(),
                true,
                true));
        set(map, "children", new ArrayList<>());
        ExactSelectionController controller = new ExactSelectionController(map, bridge, minecraft, store, null, state);
        controller.init();
        controller.updateVisibility();
        return controller;
    }

    private static SavedAreaStore store(ExactSelectionController controller) throws Exception {
        return (SavedAreaStore) get(controller, "areaStore");
    }

    private static boolean visible(ExactSelectionController controller, String button) throws Exception {
        controller.updateVisibility();
        return ((Button) get(controller, button)).visible;
    }

    /** Lets the check of a taken step run out, so the next step begins. */
    private static void next(ExactSelectionController controller, Step taken, Step then) throws Exception {
        controller.updateVisibility();
        require(
                controller.tutorial.step == taken && (long) get(controller.tutorial, "doneAt") != 0,
                "Step " + taken + " was not taken: " + controller.tutorial.step);
        set(controller.tutorial, "doneAt", 1L);
        controller.updateVisibility();
        require(controller.tutorial.step == then, "After " + taken + " came " + controller.tutorial.step);
    }

    /** A click on the map at a place counted from the middle of the screen, where the world's origin is. */
    private static void mapAt(ExactSelectionController controller, int x, int y, int button) throws Exception {
        mapClick(controller, controller.screen.width / 2.0 + x, controller.screen.height / 2.0 + y, button);
        controller.updateVisibility();
    }

    static void checkOffer(GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        Path root = Files.createDirectories(directory.resolve("tutorial-offer-root"));
        ExactSelectionController controller =
                controller(map, bridge, minecraft, directory, context, UiState.load(root), "tutorial-offer");
        require(
                controller.tutorial.rect != null && visible(controller, "tutorialStart"),
                "A first opening does not offer the tutorial with the tool off");
        press(controller, "tutorialLater");
        require(controller.tutorial.rect == null && controller.tutorial.step == null, "The offer stayed");
        require(UiState.load(root).tutorialSeen, "The answer was not written");
        ExactSelectionController again =
                controller(map, bridge, minecraft, directory, context, UiState.load(root), "tutorial-again");
        require(again.tutorial.rect == null, "A refused tutorial is offered again");

        // The offer takes the clicks and the wheel; Esc says "not now" with the tool off too; other keys do not.
        UiState fresh = UiState.inMemory();
        fresh.tutorialSeen = false;
        ExactSelectionController asked =
                controller(map, bridge, minecraft, directory, context, fresh, "tutorial-modal");
        Rect card = asked.tutorial.rect;
        require(
                card != null && Math.abs(card.x() + card.width() / 2 - asked.screen.width / 2) <= 1,
                "The offer is not in the middle: " + card);
        for (boolean on : new boolean[] {false, true}) {
            if (on) press(asked, "toggle");
            SelectionState selection = (SelectionState) get(asked, "state");
            for (int button = 0; button < 2; button++) {
                MouseButtonEvent press =
                        new MouseButtonEvent(3, asked.screen.height / 2.0, new MouseButtonInfo(button, 0));
                require(asked.mouseClicked(press, false), "A click beside the offer got through");
                asked.mouseReleased(press);
            }
            require(asked.mouseScrolled(3, asked.screen.height / 2.0, 1), "The wheel got through");
            require(
                    selection.phase() != SelectionState.Phase.PREVIEW && selection.bounds() == null,
                    "A click beside the offer set a corner");
            require(!fresh.tutorialSeen && asked.tutorial.offerShown(), "A click beside answered the offer");
        }
        press(asked, "toggle");
        key(asked, InputConstants.KEY_A, 0);
        require(!fresh.tutorialSeen, "Another key answered the offer");
        require(asked.keyPressed(new KeyEvent(InputConstants.KEY_ESCAPE, 0, 0)), "Esc was not taken by the offer");
        asked.updateVisibility();
        require(fresh.tutorialSeen && asked.tutorial.rect == null, "Esc did not answer the offer");

        // A file from before the tutorial keeps its settings and asks once.
        Path old = Files.createDirectories(directory.resolve("tutorial-old-root"));
        Files.createDirectories(old.resolve("xaero-exact-selection"));
        Files.writeString(old.resolve("xaero-exact-selection/ui.json"), "{\"chunks\":true,\"snap\":false}");
        UiState read = UiState.load(old);
        require(read.chunks && !read.snap && !read.tutorialSeen, "An old ui.json is not read as before");
        System.out.println("PASS: the tutorial is offered once");
    }

    /** Draws the card by itself, so that a fault in any of its layouts fails the check instead of hiding it. */
    private static void draw(ExactSelectionController controller, Allocator unsafe) throws Exception {
        controller.updateVisibility();
        RecordingGraphics graphics = (RecordingGraphics) unsafe.allocateInstance(RecordingGraphics.class);
        graphics.events = new ArrayList<>();
        graphics.transform = new Matrix3x2fStack(16);
        graphics.state = new GuiRenderState();
        TutorialCard card = (TutorialCard) get(controller.tutorial, "card");
        card.render(graphics);
        card.renderCursor(graphics, controller.screen.width / 2, controller.screen.height / 2);
        require(!graphics.events.isEmpty(), "Nothing was drawn for " + controller.tutorial.step);
    }

    private static void at(ExactSelectionController controller, Step step, int number, int of) {
        Tutorial tutorial = controller.tutorial;
        require(
                tutorial.step == step && tutorial.path.indexOf(step) == number - 1 && tutorial.path.size() == of,
                "Expected " + step + " as " + number + " of " + of + ", got " + tutorial.step + " in " + tutorial.path);
    }

    static void checkSteps(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Allocator unsafe,
            Path directory,
            MapBridge.Context context)
            throws Exception {
        int left = InputConstants.MOUSE_BUTTON_LEFT, right = InputConstants.MOUSE_BUTTON_RIGHT;
        UiState state = UiState.inMemory();
        state.tutorialSeen = false;
        ExactSelectionController controller =
                controller(map, bridge, minecraft, directory, context, state, "tutorial-steps");
        SelectionState selection = (SelectionState) get(controller, "state");
        FixChecks.FakeSource brush = new FixChecks.FakeSource();
        controller.brushTool.source = brush;
        press(controller, "tutorialStart");
        at(controller, Step.SELECT, 1, 5);
        require(
                controller.tutorial.asksToEnable()
                        && !visible(controller, "tutorialNext")
                        && controller.tutorial.target().equals(bounds(controller, "toggle")),
                "With the tool off the card does not ask for it");
        draw(controller, unsafe);

        press(controller, "toggle");
        controller.updateVisibility();
        at(controller, Step.SELECT, 1, 5);
        require(!controller.tutorial.asksToEnable() && visible(controller, "tutorialNext"), "No card of step 1");
        require(controller.tutorial.target().equals(bounds(controller, "frameButton")), "No arrow at the frame slot");
        draw(controller, unsafe);

        // A press on the card stays with it.
        Rect card = controller.tutorial.rect;
        mapClick(controller, card.x() + 20, card.y() + 30, left);
        require(selection.phase() == SelectionState.Phase.READY, "A click on the card set a corner");
        mapAt(controller, -60, -30, left);
        require(selection.phase() == SelectionState.Phase.PREVIEW, "A click beside the card set no corner");
        require(
                controller.tutorial.content().words().getString().endsWith("tutorial_select_second"),
                "The card does not ask for the second corner");
        mapAt(controller, 40, 40, left);
        next(controller, Step.SELECT, Step.ADJUST);
        draw(controller, unsafe);
        require(
                !controller.tutorial.rect.overlaps(controller.tutorial.target()),
                "The card covers the corner it points at");

        SelectionBounds b = selection.bounds();
        int middleX = controller.screen.width / 2, middleY = controller.screen.height / 2;
        dragHandle(controller, b, middleX - 10, middleY + 5, middleX + 20, middleY + 15);
        require(!b.equals(selection.bounds()), "The frame was not dragged");
        next(controller, Step.ADJUST, Step.MENU);
        draw(controller, unsafe);

        mapAt(controller, 0, 10, right);
        next(controller, Step.MENU, Step.SAVE);
        require(controller.tutorial.target().equals(bounds(controller, "menuSave")), "No arrow at the menu's row");
        int areas = store(controller).state().areas().size();
        press(controller, "menuSave");
        require(window(controller).equals("AREA_NAME"), "No name was asked for");
        controller.updateVisibility();
        require(
                !controller.tutorial.rect.overlaps(controller.windows.dialogRect())
                        && controller.tutorial.target() != null,
                "The card covers the name window or does not point at its button");
        press(controller, "modalApply");
        require(store(controller).state().areas().size() == areas + 1, "The area was not saved");
        next(controller, Step.SAVE, Step.LIST);
        draw(controller, unsafe);

        require(controller.tutorial.target().equals(bounds(controller, "areasButton")), "No arrow at the list");
        press(controller, "areasButton");
        next(controller, Step.LIST, Step.REST);
        draw(controller, unsafe);
        require(visible(controller, "tutorialTry") && visible(controller, "tutorialEnough"), "No choice");
        require(visible(controller, "tutorialRemove"), "The practice area cannot be removed");
        // The tools, each tried by the key or the slot the card names.
        press(controller, "tutorialTry");
        controller.updateVisibility();
        at(controller, Step.CONTOUR, 1, 6);
        require(window(controller).equals("NONE"), "The list stayed open over the tools");
        draw(controller, unsafe);
        key(controller, InputConstants.KEY_O, 0);
        controller.updateVisibility();
        require(controller.polygonTool.mode && controller.tutorial.target() == null, "The contour is not on");
        mapAt(controller, -90, 20, left);
        mapAt(controller, -20, 20, left);
        mapAt(controller, -50, 70, left);
        key(controller, InputConstants.KEY_RETURN, 0);
        // Closing is half of the step: the contour still waits to be saved, through its menu here.
        controller.updateVisibility();
        require(
                controller.tutorial.step == Step.CONTOUR
                        && controller.tutorial.unsavedContour()
                        && controller.tutorial.content().title().getString().endsWith("tutorial_contour_save_title"),
                "A closed contour was not asked to be saved");
        Rect inside = controller.tutorial.target();
        MapBridge.Frame frame = bridge.exactselection$frame();
        double spotX = inside.x() + inside.width() / 2.0, spotY = inside.y() + inside.height() / 2.0;
        require(
                selection.geometry().outline().contains(frame.worldX(spotX), frame.worldZ(spotY)),
                "The arrow points beside the contour");
        draw(controller, unsafe);
        mapClick(controller, spotX, spotY, right);
        controller.updateVisibility();
        require(controller.tutorial.target().equals(bounds(controller, "menuSave")), "No arrow at the menu's row");
        press(controller, "menuSave");
        press(controller, "modalApply");
        require(store(controller).state().areas().size() == areas + 2, "The contour was not saved");
        next(controller, Step.CONTOUR, Step.RULER);
        draw(controller, unsafe);

        key(controller, InputConstants.KEY_R, 0);
        controller.updateVisibility();
        require(controller.rulerTool.mode, "The ruler is not on");
        mapAt(controller, -80, 30, left);
        mapAt(controller, 30, 60, left);
        next(controller, Step.RULER, Step.BRUSH);
        draw(controller, unsafe);

        key(controller, InputConstants.KEY_0, 0);
        controller.updateVisibility();
        require(window(controller).equals("BRUSH"), "The brush did not open");
        mapAt(controller, 20, 20, left);
        for (int i = 0; i < 500 && controller.brushTool.busy(); i++) {
            Thread.sleep(10);
            controller.brushTool.tick();
        }
        next(controller, Step.BRUSH, Step.PICTURE);
        draw(controller, unsafe);

        press(controller, "selectionExportButton");
        require(window(controller).equals("EXPORT") && controller.tutorial.rect == null, "No viewfinder");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        next(controller, Step.PICTURE, Step.SEARCH);
        draw(controller, unsafe);

        press(controller, "searchButton");
        require(window(controller).equals("SEARCH") && controller.tutorial.rect == null, "No search");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        next(controller, Step.SEARCH, Step.CHUNKS);
        draw(controller, unsafe);

        // The brush's contour keeps the chunk button grey, and the card says how to get it back.
        require(
                controller.tutorial.content().words().getString().endsWith("tutorial_chunks_contour")
                        && controller.tutorial.target() == null,
                "Over a contour the card does not say what keeps the chunk button shut");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        controller.updateVisibility();
        require(controller.tutorial.step == Step.CHUNKS && controller.tutorial.target() != null, "Still shut");
        press(controller, "chunkMode");
        controller.updateVisibility();
        require(controller.tutorial.step == Step.CHUNKS, "Half a switch counted");
        press(controller, "chunkMode");
        next(controller, Step.CHUNKS, Step.KEYS);
        draw(controller, unsafe);
        require(visible(controller, "tutorialRemove"), "The sheet does not offer to remove the practice area");
        SavedAreaStore.State with = store(controller).state();
        require(
                ((Button) get(controller.tutorial, "tutorialRemove"))
                        .getMessage()
                        .getString()
                        .endsWith("tutorial_remove_many"),
                "Two practice areas are offered as one");
        press(controller, "tutorialRemove");
        require(
                store(controller).state().areas().size() == areas
                        && store(controller).state().areas().get(0).name().equals("Saved"),
                "Removing from the sheet took another area");
        require(!visible(controller, "tutorialRemove"), "There is nothing left to remove");
        key(controller, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
        require(store(controller).state().areas().equals(with.areas()), "Undo did not bring it back");
        press(controller, "tutorialDone");
        require(controller.tutorial.step == null && controller.tutorial.rect == null, "Done did not end it");

        // The card between the parts removes its practice area too.
        int before = store(controller).state().areas().size();
        selection.set(new SelectionBounds(300, 100, 330, 130));
        controller.tutorial.start(Tutorial.Part.BASICS);
        set(controller.tutorial, "step", Step.SAVE);
        controller.updateVisibility();
        key(controller, InputConstants.KEY_RETURN, 0);
        press(controller, "modalApply");
        next(controller, Step.SAVE, Step.LIST);
        press(controller, "tutorialNext");
        controller.updateVisibility();
        require(controller.tutorial.step == Step.REST, "No card between the parts");
        press(controller, "tutorialRemove");
        require(store(controller).state().areas().size() == before, "Removing between the parts took another area");
        press(controller, "tutorialEnough");
        // A contour saved with Enter counts; one begun instead of saving starts the half over.
        controller.tutorial.start(Tutorial.Part.TOOLS);
        controller.updateVisibility();
        if (!controller.polygonTool.mode) key(controller, InputConstants.KEY_O, 0);
        closedContour(controller, 0);
        require(controller.tutorial.unsavedContour(), "The second contour was not asked to be saved");
        mapAt(controller, 60, 40, left);
        controller.updateVisibility();
        require(!controller.tutorial.unsavedContour(), "A new contour did not start the step over");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        if (!controller.polygonTool.mode) key(controller, InputConstants.KEY_O, 0);
        closedContour(controller, 130);
        require(controller.tutorial.unsavedContour(), "The new contour was not asked to be saved");
        key(controller, InputConstants.KEY_RETURN, 0);
        press(controller, "modalApply");
        next(controller, Step.CONTOUR, Step.RULER);
        press(controller, "tutorialClose");
        // Where nothing can be saved, closing is the whole step.
        SavedAreaStore.State saved = store(controller).state();
        List<SavedAreaStore.Area> full = new ArrayList<>();
        for (int i = 0; i < SavedAreaStore.MAX_AREAS; i++)
            full.add(SavedAreaStore.create("A" + i, new SelectionBounds(900, 900, 901, 901), 0xFFFFFF, 0, null));
        store(controller).replace(new SavedAreaStore.State(full, List.of()));
        controller.tutorial.start(Tutorial.Part.TOOLS);
        controller.updateVisibility();
        if (!controller.polygonTool.mode) key(controller, InputConstants.KEY_O, 0);
        closedContour(controller, 0);
        require(!controller.tutorial.unsavedContour(), "Saving was asked for although nothing fits");
        next(controller, Step.CONTOUR, Step.RULER);
        press(controller, "tutorialClose");
        store(controller).replace(saved);
        System.out.println("PASS: both parts of the tutorial are taken by doing them");
    }

    /** A contour of three corners, {@code across} pixels right of the first one drawn here, below the card. */
    private static void closedContour(ExactSelectionController controller, int across) throws Exception {
        int left = InputConstants.MOUSE_BUTTON_LEFT;
        mapAt(controller, -90 + across, 20, left);
        mapAt(controller, -20 + across, 20, left);
        mapAt(controller, -50 + across, 70, left);
        key(controller, InputConstants.KEY_RETURN, 0);
        controller.updateVisibility();
    }

    private static Rect bounds(ExactSelectionController controller, String button) throws Exception {
        Button widget = (Button) get(controller, button);
        return new Rect(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
    }

    private static List<Step> passed(ExactSelectionController controller) throws Exception {
        List<Step> steps = new ArrayList<>(List.of(controller.tutorial.step));
        while (controller.tutorial.step.part != null) {
            press(controller, "tutorialNext");
            controller.updateVisibility();
            steps.add(controller.tutorial.step);
        }
        return steps;
    }

    static void checkLeaving(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Allocator unsafe,
            Path directory,
            MapBridge.Context context)
            throws Exception {
        ExactSelectionController controller =
                controller(map, bridge, minecraft, directory, context, UiState.inMemory(), "tutorial-leaving");
        press(controller, "toggle");
        SelectionState selection = (SelectionState) get(controller, "state");

        // Without a frame "Next" passes over the steps about one.
        controller.tutorial.start(Tutorial.Part.BASICS);
        controller.updateVisibility();
        require(passed(controller).equals(List.of(Step.SELECT, Step.LIST, Step.REST)), "Basics without a frame");
        require(!visible(controller, "tutorialRemove"), "Nothing was saved to remove");
        press(controller, "tutorialEnough");
        require(controller.tutorial.step == null, "Enough did not end it");
        controller.tutorial.start(Tutorial.Part.TOOLS);
        controller.updateVisibility();
        require(
                passed(controller)
                        .equals(List.of(Step.CONTOUR, Step.RULER, Step.BRUSH, Step.SEARCH, Step.CHUNKS, Step.KEYS)),
                "The picture is not passed over without a selection");
        press(controller, "tutorialDone");
        selection.set(new SelectionBounds(-30, -30, 30, 30));
        controller.tutorial.start(Tutorial.Part.TOOLS);
        controller.updateVisibility();
        require(passed(controller).contains(Step.PICTURE), "The picture is passed over with a selection");
        press(controller, "tutorialDone");

        // A lost frame goes back to selecting, in the basics only.
        controller.tutorial.start(Tutorial.Part.BASICS);
        controller.updateVisibility();
        press(controller, "tutorialNext");
        require(controller.tutorial.step == Step.ADJUST, "Next did not move on");
        key(controller, InputConstants.KEY_ESCAPE, 0);
        controller.updateVisibility();
        require(controller.tutorial.step == Step.SELECT, "A lost frame did not bring step 1 back");

        // The cross leaves at any step.
        for (Step step : Step.values()) {
            controller.tutorial.start(step.part == null ? Tutorial.Part.BASICS : step.part);
            set(controller.tutorial, "step", step);
            draw(controller, unsafe);
            press(controller, "tutorialClose");
            require(controller.tutorial.step == null, "The cross did not leave step " + step);
        }

        // A contour half drawn keeps the ruler shut; the card says so and loses nothing.
        controller.tutorial.start(Tutorial.Part.TOOLS);
        press(controller, "polygonModeButton");
        mapAt(controller, -90, 20, InputConstants.MOUSE_BUTTON_LEFT);
        mapAt(controller, -20, 20, InputConstants.MOUSE_BUTTON_LEFT);
        press(controller, "tutorialNext");
        require(
                controller.tutorial.content().words().getString().endsWith("tutorial_close_contour"),
                "The card does not say what keeps the ruler shut");
        require(!controller.hotbar.rulerButton.active, "The ruler is open over a draft");
        key(controller, InputConstants.KEY_R, 0);
        require(!controller.rulerTool.mode && controller.polygonTool.draft.size() == 2, "The draft was lost");
        press(controller, "tutorialClose");
        key(controller, InputConstants.KEY_ESCAPE, 0);

        // Keys are the ones assigned now.
        InputConstants.Key polygon = InputConstants.getKey(ToolKeys.POLYGON.saveString());
        try {
            controller.tutorial.start(Tutorial.Part.TOOLS);
            ToolKeys.POLYGON.setKey(InputConstants.getKey("key.keyboard.p"));
            String assigned = ToolKeys.POLYGON.getTranslatedKeyMessage().getString();
            String digit = controller.hotbar.polygonModeButton.digit;
            require(
                    controller.tutorial.content().keys().get(0).caps().equals(List.of(digit, assigned)),
                    "A changed key is not shown");
            ToolKeys.POLYGON.setKey(InputConstants.UNKNOWN);
            require(
                    controller.tutorial.content().keys().get(0).caps().equals(List.of(digit)),
                    "A key taken away is still shown");
        } finally {
            ToolKeys.POLYGON.setKey(polygon);
        }
        InputConstants.Key units = InputConstants.getKey(ToolKeys.UNITS.saveString());
        try {
            set(controller.tutorial, "step", Step.CHUNKS);
            ToolKeys.UNITS.setKey(InputConstants.UNKNOWN);
            require(
                    controller.tutorial.content().keys().isEmpty()
                            && controller.tutorial.content().words().getString().endsWith("tutorial_chunks_button"),
                    "Without a key for chunks the card does not ask for the button");
        } finally {
            ToolKeys.UNITS.setKey(units);
        }
        press(controller, "tutorialClose");

        // Where the brush does not work there is nothing about it.
        set(controller.brushTool, "supported", false);
        controller.tutorial.start(Tutorial.Part.TOOLS);
        controller.updateVisibility();
        require(
                controller.tutorial.path.size() == 5 && !controller.tutorial.path.contains(Step.BRUSH),
                "An unsupported brush is a step");
        set(controller.tutorial, "step", Step.REST);
        controller.updateVisibility();
        require(
                ((List<?>) get(get(controller.tutorial, "card"), "tools")).size() == 4,
                "An unsupported brush is listed");
        System.out.println("PASS: the tutorial can be left anywhere and names what there is");
    }

    static void checkAgain(GuiMap map, MapBridge bridge, Minecraft minecraft, Path directory, MapBridge.Context context)
            throws Exception {
        ExactSelectionController controller =
                controller(map, bridge, minecraft, directory, context, UiState.inMemory(), "tutorial-restart");
        press(controller, "toggle");
        SelectionState selection = (SelectionState) get(controller, "state");
        selection.set(new SelectionBounds(0, 0, 9, 9));
        controller.updateVisibility();
        SavedAreaStore.State saved = store(controller).state();
        for (String from : new String[] {"", "tutorial_again", "tutorial_again_tools"}) {
            if (!from.isEmpty()) {
                press(controller, "searchButton");
                ((SearchField) get(controller, "searchField")).setValue(from);
                controller.updateVisibility();
                key(controller, InputConstants.KEY_RETURN, 0);
            } else {
                controller.windows.openDialog(Dialog.SETTINGS);
                controller.updateVisibility();
                press(controller, "tutorialButton");
            }
            controller.updateVisibility();
            require(
                    controller.tutorial.step == (from.endsWith("tools") ? Step.CONTOUR : Step.SELECT)
                            && window(controller).equals("NONE"),
                    "The tutorial did not start over: " + controller.tutorial.step + " " + window(controller));
            require(
                    selection.bounds().equals(new SelectionBounds(0, 0, 9, 9))
                            && store(controller).state().equals(saved),
                    "Starting over changed the selection or the areas");
            press(controller, "tutorialClose");
        }
        // Without an offer none of the card's buttons shows anywhere.
        controller.init();
        controller.updateVisibility();
        for (String button : List.of("tutorialStart", "tutorialLater", "tutorialClose", "tutorialNext"))
            require(!visible(controller, button), button + " shows without a card");
        System.out.println("PASS: the tutorial starts again from the settings and the search");
    }
}
