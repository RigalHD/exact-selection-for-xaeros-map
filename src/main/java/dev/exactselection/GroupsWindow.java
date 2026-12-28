package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.SelectionTip.formatLength;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import dev.exactselection.SavedAreaStore.State;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * The window of one group: its name and icon, what is in it, where it is shown, and taking the group apart. A new group
 * is a draft in the same window, and nothing is written until it is saved.
 */
final class GroupsWindow extends UiPart {
    /** The pictures a group can take, in the order the window offers them. */
    static final List<Item> ICONS = List.of(
            Item.EMERALD,
            Item.GRASS,
            Item.PISTON,
            Item.ANVIL,
            Item.CHEST,
            Item.COMPASS,
            Item.FEATHER,
            Item.PAINT,
            Item.CLOCK,
            Item.BANNER,
            Item.MAP,
            Item.BOOK);

    private SkinButton groupVisibility, groupMinimapVisibility, groupDelete, groupSave, groupCancel;
    private String groupId;
    /** The group being made, null while the window shows a saved one; and the areas that will go into it. */
    private Group draft;

    private Set<String> draftAreas = Set.of();
    /** The name the field was last filled with: a different one was typed and waits to be saved. */
    private String shownName = "";

    private State indexedState;
    private Map<String, Group> groupsById = Map.of();

    final Window window = new Window() {
        @Override
        int width() {
            return Windows.DOCKED_WIDTH;
        }

        @Override
        int height() {
            return lampsTop() + (note() == null ? 70 : 85);
        }

        @Override
        String title() {
            return draft == null ? "group_title" : "tab_new_group";
        }

        @Override
        int titleY() {
            return 12;
        }

        @Override
        Dialog returnTo() {
            return Dialog.AREAS;
        }

        @Override
        void show() {
            ui.show(true, ui.field(DialogField.GROUP_NAME), groupVisibility, groupMinimapVisibility);
            if (draft == null) ui.show(true, ui.transferWindow.groupExport, groupDelete);
            else ui.show(true, groupSave, groupCancel);
        }

        @Override
        void layout(Rect r, int buttonY) {
            int x = r.x(), y = r.y();
            place(ui.field(DialogField.GROUP_NAME), x + 36, y + 29, r.width() - 44, 22);
            int lamps = y + lampsTop(), buttons = lamps + 42;
            place(groupVisibility, x + 8, lamps, r.width() - 16, 18);
            place(groupMinimapVisibility, x + 8, lamps + 18, r.width() - 16, 18);
            place(ui.transferWindow.groupExport, x + 8, buttons, 101, 20);
            place(groupDelete, x + 113, buttons, r.width() - 121, 20);
            int save = r.width() - 16 - 4 - 70;
            place(groupSave, x + 8, buttons, save, 20);
            place(groupCancel, x + 12 + save, buttons, 70, 20);
        }

        @Override
        boolean key(KeyEvent event) {
            boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
            // Enter saves the draft, unless it is on a button.
            if (draft == null || !enter || ui.screen.getFocused() instanceof Button) return false;
            saveDraft();
            return true;
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderGroup(g, r);
        }

        @Override
        void renderOver(GuiGraphicsExtractor g, Rect r) {
            for (int i = 0; i < ICONS.size(); i++) if (iconRect(i).contains(ui.lastMouseX, ui.lastMouseY)) iconTip(g);
            EditBox field = ui.field(DialogField.GROUP_NAME);
            if (nameTaken())
                g.outline(field.getX() - 1, field.getY() - 1, field.getWidth() + 2, field.getHeight() + 2, Skin.RED);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            for (int i = 0; i < ICONS.size(); i++) if (iconRect(i).contains(event.x(), event.y())) choose(ICONS.get(i));
        }
    };

    GroupsWindow(ExactSelectionController ui) {
        super(ui);
    }

    static Item icon(Group group) {
        for (Item item : ICONS) if (item.name().equalsIgnoreCase(group.icon())) return item;
        return Item.CHEST;
    }

    Rect iconRect(int index) {
        Rect r = ui.windows.dialogRect();
        return new Rect(r.x() + 8 + index * Skin.SLOT, r.y() + 55, Skin.SLOT, Skin.SLOT);
    }

    /** The window of a group that will hold {@code areas}, its name selected and ready to be typed over. */
    void openNew(Set<String> areas) {
        if (ui.loadFailed || !open(null)) return;
        draft = new Group(UUID.randomUUID().toString(), freeName(), true);
        draftAreas = areas;
        groupId = draft.id();
        fillName();
        EditBox field = ui.field(DialogField.GROUP_NAME);
        ui.focus(field);
        field.moveCursorToEnd(false);
        field.setHighlightPos(0);
    }

    /** Opens the window of one group. */
    void openGroup(String id) {
        if (findGroup(id) == null || !open(id)) return;
        fillName();
        ui.focus(null);
    }

    private boolean open(String id) {
        if (ui.waypointsWindow.pending != null || !ui.polygonTool.draft.isEmpty() || ui.holding()) return false;
        ui.areaEdits.flushDraft();
        ui.dropdown.close();
        dropDraft();
        groupId = id;
        ui.dialog = Dialog.GROUP;
        ui.message = "";
        return true;
    }

    /** Leaving the window any way forgets a group that was not saved. */
    void dropDraft() {
        draft = null;
        draftAreas = Set.of();
    }

    boolean drafting() {
        return draft != null;
    }

    /** Writes the new group and puts its areas into it, as one undo step, and shows its tab. */
    private void saveDraft() {
        String name = ui.field(DialogField.GROUP_NAME).getValue().trim();
        if (draft == null || ui.loadFailed || name.isEmpty() || nameTaken()) return;
        Group group = new Group(draft.id(), name, draft.visible(), draft.icon(), draft.minimap());
        List<Group> groups = new ArrayList<>(ui.groups());
        groups.add(group);
        Set<String> ids = draftAreas;
        List<Area> areas = ui.areas().stream()
                .map(area -> ids.contains(area.id()) ? area.withGroup(group.id()) : area)
                .toList();
        if (!ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, groups), "group_create")) return;
        dropDraft();
        ui.dialog = Dialog.AREAS;
        ui.areasWindow.chooseTab(group.id());
        ui.say("group_created", group.name());
        ui.focus(null);
    }

    private void fillName() {
        Group group = selectedGroup();
        shownName = group == null ? "" : group.name();
        ui.setDialogValue(DialogField.GROUP_NAME, shownName);
    }

    private String freeName() {
        String first = ui.tr("group_default_name", 1).getString();
        for (int i = 1; ; i++) {
            String name = ui.tr("group_default_name", i).getString();
            // A translation without the number would give the same name for ever.
            if (i > 1 && name.equals(first)) name += " " + i;
            String next = name;
            if (ui.groups().stream().noneMatch(g -> g.name().equalsIgnoreCase(next))) return next;
        }
    }

    Group selectedGroup() {
        return draft != null ? draft : findGroup(groupId);
    }

    /** Asked for every area in every frame, so the groups of the current state are indexed once. */
    Group findGroup(String id) {
        State state = ui.areaStore.state();
        if (state != indexedState) {
            indexedState = state;
            groupsById = new HashMap<>();
            for (Group group : state.groups()) groupsById.put(group.id(), group);
        }
        return id == null ? null : groupsById.get(id);
    }

    /** Import matches groups by name, so two groups cannot share one. */
    private boolean nameTaken() {
        String name = ui.field(DialogField.GROUP_NAME).getValue().trim();
        return ui.groups().stream()
                .anyMatch(g -> !g.id().equals(groupId) && g.name().equalsIgnoreCase(name));
    }

    /** Saves a typed name: on Enter and when the window is left. A taken or empty one changes nothing. */
    void commitName() {
        Group group = selectedGroup();
        String name = ui.field(DialogField.GROUP_NAME).getValue().trim();
        if (draft != null || group == null || ui.loadFailed || name.isEmpty() || name.equals(group.name())) return;
        if (nameTaken()) {
            ui.say("group_name_taken", name);
            return;
        }
        if (change(new Group(group.id(), name, group.visible(), group.icon(), group.minimap()), "group_rename")) {
            shownName = name;
            ui.say("group_renamed");
        }
    }

    private boolean change(Group next, String action) {
        if (ui.loadFailed) return false;
        if (draft != null) {
            draft = next;
            return false;
        }
        List<Group> groups = new ArrayList<>(ui.groups());
        groups.replaceAll(group -> group.id().equals(next.id()) ? next : group);
        State state = ui.areaEdits.areaState(ui.areas(), groups);
        return !ui.areaStore.state().equals(state) && ui.areaEdits.changeAreas(state, action);
    }

    private void choose(Item item) {
        Group group = selectedGroup();
        if (group == null) return;
        change(
                new Group(
                        group.id(),
                        group.name(),
                        group.visible(),
                        item.name().toLowerCase(java.util.Locale.ROOT),
                        group.minimap()),
                "group_icon");
    }

    private void toggleShown() {
        Group g = selectedGroup();
        if (g == null) return;
        if (change(new Group(g.id(), g.name(), !g.visible(), g.icon(), g.minimap()), "group_toggle"))
            ui.say(g.visible() ? "group_hidden" : "group_shown", g.name());
    }

    private void toggleMinimap() {
        Group g = selectedGroup();
        if (g == null) return;
        change(new Group(g.id(), g.name(), g.visible(), g.icon(), !g.minimap()), "group_toggle");
    }

    /** Deletes the group at once, leaving its areas in none; the message that follows can undo it. */
    private void delete() {
        Group group = selectedGroup();
        if (group == null || ui.loadFailed) return;
        List<Group> groups =
                ui.groups().stream().filter(g -> !g.id().equals(group.id())).toList();
        List<Area> areas = ui.areas().stream()
                .map(area -> Objects.equals(area.groupId(), group.id()) ? area.withGroup(null) : area)
                .toList();
        if (!ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, groups), "group_delete")) return;
        groupId = null;
        ui.dialog = Dialog.AREAS;
        ui.message = "";
        ui.toasts.deleted(1);
        ui.focus(null);
    }

    /** The map moved to another world. */
    void forgetGroups() {
        groupId = null;
        dropDraft();
    }

    private void iconTip(GuiGraphicsExtractor g) {
        Font font = ui.mc.font;
        Skin.Tip tip = new Skin.Tip(ui.tr("group_icon"), Skin.TITLE, List.of());
        tip.draw(g, font, (int) ui.lastMouseX + 12, (int) ui.lastMouseY - 12, tip.width(font), -2);
    }

    /** Where the lamps start: under what the window says of the areas, or right under the icons. */
    private int lampsTop() {
        return draft == null ? 105 : coming() > 0 ? 96 : 79;
    }

    /** How many areas will go into the group being made. */
    private long coming() {
        return ui.areas().stream()
                .filter(area -> draftAreas.contains(area.id()))
                .count();
    }

    /** The line under the buttons: why the name does not do, or what deleting a group keeps. */
    private Component note() {
        String name = ui.field(DialogField.GROUP_NAME).getValue().trim();
        if (nameTaken()) return ui.tr("group_name_taken", name);
        if (draft == null) return ui.tr("group_delete_note");
        return name.isEmpty() ? ui.tr("group_name_empty") : null;
    }

    private void renderGroup(GuiGraphicsExtractor g, Rect r) {
        Group group = selectedGroup();
        if (group == null) return;
        Font font = ui.mc.font;
        int x = r.x(), y = r.y();
        Skin.slot(g, x + 8, y + 29, 22, 22, false);
        icon(group).draw(g, x + 11, y + 32);
        for (int i = 0; i < ICONS.size(); i++) {
            Rect slot = iconRect(i);
            Skin.slot(g, slot.x(), slot.y(), slot.width(), slot.height(), ICONS.get(i) == icon(group));
            ICONS.get(i).draw(g, slot.x() + 1, slot.y() + 1);
        }
        List<Area> members = groupAreas(group.id());
        if (draft == null) {
            line(g, r, y + 80, ui.tr("areas_count"), Integer.toString(members.size()));
            line(g, r, y + 91, ui.tr("group_total_area"), SelectionTip.shown(formatLength(totalArea(members))));
        } else {
            long coming = coming();
            if (coming > 0) g.text(font, ui.tr("group_areas_coming", coming), x + 8, y + 81, Skin.TEXT, true);
        }
        Component note = note();
        if (note == null) return;
        boolean wrong = draft != null || nameTaken();
        g.text(
                font,
                Skin.fit(font, note.getString(), r.width() - 16),
                x + 8,
                y + lampsTop() + 70,
                wrong ? Skin.RED : Skin.MUTED,
                true);
    }

    private void line(GuiGraphicsExtractor g, Rect r, int y, Component label, String value) {
        Font font = ui.mc.font;
        g.text(font, label, r.x() + 8, y, Skin.MUTED, true);
        g.text(font, value, r.right() - 8 - font.width(value), y, Skin.TEXT, true);
    }

    /** The areas of one group, or with {@code groupId} null those in no group. */
    private List<Area> groupAreas(String groupId) {
        return ui.areas().stream()
                .filter(area -> Objects.equals(area.groupId(), groupId))
                .toList();
    }

    /** The sum of the areas' own areas; overlapping parts count once per area. */
    static double totalArea(List<Area> areas) {
        return areas.stream().mapToDouble(area -> area.geometry().area()).sum();
    }

    void updateGroupWidgets() {
        Group group = selectedGroup();
        if (group == null) {
            // Undo took the group away under its window.
            ui.dialog = Dialog.AREAS;
            return;
        }
        // Undo and redo change the name under the field; a name being typed stays.
        if (!group.name().equals(shownName)) fillName();
        ui.field(DialogField.GROUP_NAME).active = !ui.loadFailed;
        groupVisibility.on = group.visible();
        groupMinimapVisibility.on = group.minimap();
        groupVisibility.active = groupMinimapVisibility.active = groupDelete.active = !ui.loadFailed;
        groupSave.active =
                !ui.loadFailed && !ui.field(DialogField.GROUP_NAME).getValue().isBlank() && !nameTaken();
        ui.transferWindow.groupExport.active =
                !ui.loadFailed && ui.areas().stream().anyMatch(a -> Objects.equals(a.groupId(), group.id()));
    }

    void createGroupWidgets() {
        groupVisibility = lamp("shown_on_map", this::toggleShown);
        groupMinimapVisibility = lamp("shown_on_minimap", this::toggleMinimap);
        groupDelete =
                ui.add(SkinButton.of(Skin.Kind.DANGER, Item.LAVA, ui.tr("button_delete_group"), button -> delete()));
        groupSave = ui.add(SkinButton.of(Skin.Kind.PRIMARY, Item.EMERALD, ui.tr("group_save"), button -> saveDraft()));
        groupCancel =
                ui.add(SkinButton.of(Skin.Kind.NORMAL, null, ui.tr("cancel"), button -> ui.windows.cancelDialog()));
    }

    private SkinButton lamp(String key, Runnable action) {
        return ui.add(new SkinButton(SkinButton.Look.LAMP, null, ui.tr(key), button -> action.run()));
    }
}
