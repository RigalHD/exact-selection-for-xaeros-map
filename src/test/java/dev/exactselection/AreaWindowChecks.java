package dev.exactselection;

import static dev.exactselection.UiHarness.*;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/** The docked Areas window: dragging onto tabs, the fill slider, a color of one's own, lists and deleting. */
final class AreaWindowChecks {
    static void checkAreaWindow(ExactSelectionController controller, SavedAreaStore store) throws Exception {
        SavedAreaStore.State saved = store.state();
        SelectionHistory history = (SelectionHistory) get(controller, "history");
        var a = SavedAreaStore.create("A", new SelectionBounds(0, 0, 9, 9), 0x111111, 25, null);
        var b = SavedAreaStore.create("B", new SelectionBounds(20, 0, 29, 9), 0x222222, 25, null);
        try {
            store.replace(new SavedAreaStore.State(List.of(a, b), List.of(), true, true));
            history.clear();
            press(controller, "areasButton");
            AreasWindow window = areas(controller);
            require(window.tabs().equals(List.of("", "-", "+")), "Tabs without groups: " + window.tabs());

            // Both rows dragged onto "+" go into one new group, as one undo step.
            row(controller, 0, false);
            row(controller, 1, true);
            dragToTab(controller, 0, "+");
            require(
                    store.state().groups().isEmpty() && undoSteps(history) == 0,
                    "Dragging onto the new tab wrote a group before it was saved");
            press(controller, "groupSave");
            window.chooseTab(AreasWindow.ALL);
            controller.updateVisibility();
            require(
                    store.state().groups().size() == 1
                            && store.state().areas().stream().allMatch(area -> area.groupId() != null)
                            && undoSteps(history) == 1,
                    "Dragging onto the new tab did not group both areas in one step");
            String group = store.state().groups().get(0).id();
            require(window.tabs().contains(group), "The new group has no tab");

            // Dragging one of them onto "no group" takes out every chosen one.
            dragToTab(controller, 0, "-");
            require(
                    store.state().areas().stream().allMatch(area -> area.groupId() == null),
                    "Dragging onto the tab without a group left areas in it");

            // Esc cancels a drag.
            Rect row = window.rowRect(0), to = window.tabRect(window.tabs().indexOf(group));
            MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
            controller.mouseClicked(new MouseButtonEvent(row.x() + 40, row.y() + 9, left), false);
            controller.lastMouseX = to.x() + 15;
            controller.lastMouseY = to.y() + 12;
            window.window.drag(to.x() + 15, to.y() + 12);
            key(controller, InputConstants.KEY_ESCAPE, 0);
            controller.mouseReleased(new MouseButtonEvent(to.x() + 15, to.y() + 12, left));
            require(
                    window(controller).equals("AREAS")
                            && store.state().areas().stream().allMatch(area -> area.groupId() == null),
                    "Esc did not cancel the drag");
            set(controller, "lastRowId", null);

            // The window is as high as what it shows, and choosing an area leaves its rows under the pointer.
            unselect(controller);
            Rect none = controller.windows.dialogRect(), first = window.rowRect(0);
            require(window.rows() == 2, "Two areas have " + window.rows() + " rows");
            row(controller, 0, false);
            require(
                    controller.windows.dialogRect().height() > none.height() + 50 && first.equals(window.rowRect(0)),
                    "The card did not open under the list, or moved it");

            // The eye hides one area and leaves the choice as it was.
            click(controller, window.eyeRect(1));
            require(
                    !store.state().areas().get(1).visible()
                            && window.selectedAreaIds.size() == 1
                            && window.selectedAreaIds.contains(a.id()),
                    "The eye changed the choice or did not hide the area");

            // Dragging the slider writes once, when let go; the wheel over it changes the fill by 5.
            history.clear();
            Rect track = window.sliderTrack(controller.windows.dialogRect());
            controller.mouseClicked(new MouseButtonEvent(track.x() + 4, track.y() + 7, left), false);
            window.window.drag(track.x() + 60, track.y() + 7);
            window.window.drag(track.right(), track.y() + 7);
            require(undoSteps(history) == 0, "Dragging the slider wrote before it was let go");
            controller.mouseReleased(new MouseButtonEvent(track.right(), track.y() + 7, left));
            require(
                    store.state().areas().get(0).opacity() == 100 && undoSteps(history) == 1,
                    "Letting the slider go did not write the fill as one step");
            controller.mouseScrolled(track.x() + 40, track.y() + 7, -1);
            require(store.state().areas().get(0).opacity() == 95, "The wheel over the slider did not change the fill");

            // A typed color of one's own is applied and remembered, at most four of them.
            List<Integer> recent = ((UiState) get(controller, "uiState")).recentColors;
            recent.clear();
            ColorPick pick = (ColorPick) get(controller, "colorPick");
            for (int i = 1; i <= 5; i++) {
                ownColor(controller, 0);
                text(controller, 9).setValue("#00000" + i);
                key(controller, InputConstants.KEY_RETURN, 0);
                controller.updateVisibility();
                require(!pick.isOpen(), "Enter did not close the color popup");
            }
            require(
                    store.state().areas().get(0).color() == 5 && recent.equals(List.of(5, 4, 3, 2)),
                    "Own colors were not applied or remembered: " + recent);

            // A popup left open goes with its window.
            ownColor(controller, 0);
            key(controller, InputConstants.KEY_8, 0);
            controller.updateVisibility();
            require(window(controller).equals("SETTINGS"), "The settings slot did not open");
            key(controller, InputConstants.KEY_4, 0);
            controller.updateVisibility();
            require(window(controller).equals("AREAS") && !pick.isOpen(), "The color popup outlived its window");
            row(controller, 0, false);

            // A list closes on Esc, or on a press beside it that goes no further.
            Dropdown dropdown = (Dropdown) get(controller, "dropdown");
            press(controller, "groupAssign");
            require(dropdown.isOpen(), "The group list did not open");
            key(controller, InputConstants.KEY_ESCAPE, 0);
            require(!dropdown.isOpen() && window(controller).equals("AREAS"), "Esc closed more than the list");
            press(controller, "groupAssign");
            Button order = (Button) get(controller, "areaSortButton");
            require(
                    !dropdown.rect().contains(order.getX() + 1, order.getY() + 1),
                    "The group list covers the order button");
            click(controller, order.getX() + 1, order.getY() + 1, 0);
            require(!dropdown.isOpen(), "A press beside the list reached the button under it");

            // The keys walk the list: the entry above "no group" is the group made above.
            press(controller, "groupAssign");
            key(controller, InputConstants.KEY_UP, 0);
            key(controller, InputConstants.KEY_RETURN, 0);
            require(
                    !dropdown.isOpen()
                            && group.equals(store.state().areas().get(0).groupId()),
                    "The keys did not choose the group from the list");

            // "New group" in the list is a draft; saving it takes the chosen area in.
            press(controller, "groupAssign");
            choose(controller, "exactselection.tab_new_group");
            require(
                    window(controller).equals("GROUP") && store.state().groups().size() == 1,
                    "The list's new group was written before it was saved");
            press(controller, "groupSave");
            require(
                    store.state().groups().size() == 2
                            && store.state()
                                    .groups()
                                    .get(1)
                                    .id()
                                    .equals(store.state().areas().get(0).groupId()),
                    "The list's new group was not saved with the area");
            areas(controller).chooseTab(AreasWindow.ALL);

            // Del removes the chosen areas at once and one Undo brings them back.
            controller.updateVisibility();
            key(controller, InputConstants.KEY_A, InputConstants.MOD_CONTROL);
            controller.updateVisibility();
            List<String> names = names(store);
            key(controller, InputConstants.KEY_DELETE, 0);
            require(store.state().areas().isEmpty(), "Del did not delete the chosen areas");
            controller.updateVisibility();
            key(controller, InputConstants.KEY_Z, InputConstants.MOD_CONTROL);
            require(names(store).equals(names), "Undo did not bring the deleted areas back");

            // With no area at all, a group's tab still has the button for its window.
            var alone = new SavedAreaStore.Group("alone", "Alone", true);
            store.replace(new SavedAreaStore.State(List.of(), List.of(alone), true, true));
            window.chooseTab(alone.id());
            controller.updateVisibility();
            require(((Button) get(controller, "editGroupButton")).visible, "An empty map hides the group's button");
        } finally {
            store.replace(saved);
            ((UiState) get(controller, "uiState")).recentColors.clear();
            set(controller, "dialog", dialog(controller, "NONE"));
            window(controller);
            areas(controller).selectedAreaIds.clear();
            areas(controller).tab = AreasWindow.ALL;
            set(controller, "areaId", null);
            history.clear();
            set(controller, "message", "");
            call(controller, "updateVisibility");
        }
        System.out.println(
                "PASS: dragging onto group tabs, the eye, the fill slider, own colors, drop-down lists and Del");
    }

    private static int undoSteps(SelectionHistory history) throws Exception {
        return ((Deque<?>) get(history, "undo")).size();
    }

    private static List<String> names(SavedAreaStore store) {
        List<String> names = new ArrayList<>();
        for (SavedAreaStore.Area area : store.state().areas()) names.add(Objects.requireNonNull(area.name()));
        return names;
    }
}
