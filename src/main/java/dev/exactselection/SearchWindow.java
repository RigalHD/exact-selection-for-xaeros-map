package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * The search box: areas, waypoints and actions by name, a place by its coordinates, and with nothing typed the recent
 * areas, the groups and a few things to do.
 */
final class SearchWindow extends UiPart {
    private static final int WIDTH = 310, TOP = 44, FIELD = 28, HEAD = 16, ROW = 22, CHIPS = 22, TEXT = 12;
    /** Above the first line and under the last. */
    private static final int ABOVE = 8 + FIELD, BELOW = 26;
    /** The height of the screen's bottom that the hotbar takes. */
    private static final int HOTBAR = 40;

    private static final String[] SIDES = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};

    private enum Type {
        HEAD,
        ROW,
        CHIPS,
        TEXT
    }

    /** One thing to choose: {@code length} letters of its name from {@code from} are what was typed. */
    record Result(
            Item item,
            Area area,
            WaypointAccess.Point point,
            String name,
            int from,
            int length,
            String note,
            Runnable run) {}

    private record Line(Type type, String text, List<Result> results) {}

    SearchField searchField;
    /** What can be chosen, in the order it is listed. */
    List<Result> searchChoices = List.of();

    int searchChosen, searchScroll;
    private List<Line> lines = List.of();
    /** Saved areas lately opened, the latest first. */
    private final List<String> recentAreas = new ArrayList<>();
    /** The waypoints as they were when the box opened; empty without Xaero's Minimap. */
    private List<WaypointAccess.Point> points = List.of();

    private String builtQuery;
    private Object builtState;
    /** The place typed as coordinates; null when the text is not one. */
    private CoordinatePair typedPlace;

    final Window window = new Window() {
        @Override
        Mode mode() {
            return Mode.MODAL;
        }

        @Override
        int width() {
            return WIDTH;
        }

        @Override
        int top() {
            return boxTop();
        }

        @Override
        int height() {
            rebuild();
            return ABOVE + Math.min(contentHeight(0), room()) + BELOW;
        }

        @Override
        String title() {
            return "tool_search";
        }

        @Override
        void show() {
            rebuild();
            ui.show(true, searchField);
        }

        @Override
        void layout(Rect r, int buttonY) {
            place(searchField, r.x() + 8, r.y() + 8, r.width() - 16, FIELD);
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderLines(g, r);
            renderFooter(g, r);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            Result result = resultAt(r, event.x(), event.y());
            if (result != null) result.run().run();
        }

        @Override
        void rightClick(MouseButtonEvent event, Rect r) {
            Result result = resultAt(r, event.x(), event.y());
            if (result != null && result.area() != null) openMenu(result.area());
        }

        @Override
        void scroll(int step, Rect r, double x, double y) {
            searchScroll = Math.max(0, Math.min(lastScroll(), searchScroll - step));
        }

        @Override
        boolean key(KeyEvent event) {
            rebuild();
            int step = event.key() == InputConstants.KEY_DOWN ? 1 : event.key() == InputConstants.KEY_UP ? -1 : 0;
            if (step != 0) {
                if (searchChoices.isEmpty()) return true;
                searchChosen = Math.floorMod(searchChosen + step, searchChoices.size());
                reveal();
                return true;
            }
            if (event.key() != InputConstants.KEY_RETURN && event.key() != InputConstants.KEY_NUMPADENTER) return false;
            if (searchChosen < searchChoices.size())
                searchChoices.get(searchChosen).run().run();
            return true;
        }
    };

    SearchWindow(ExactSelectionController ui) {
        super(ui);
    }

    void createSearchWidgets() {
        searchField = new SearchField(ui.mc.font, ui.tr("search_prompt"));
        searchField.setMaxLength(64);
        ui.widgets.add(searchField);
    }

    /** Opens the box, empty, with the waypoints as they are now. */
    void openSearch() {
        ui.windows.openDialog(Dialog.SEARCH);
        if (ui.dialog != Dialog.SEARCH) return;
        searchField.setValue("");
        WaypointAccess.Snapshot all = ui.waypoints == null ? null : ui.waypoints.all(ui.context);
        points = all == null ? List.of() : all.points();
        builtQuery = null;
        rebuild();
        ui.focus(searchField);
    }

    /** Keeps the area among the recent ones. */
    void opened(String areaId) {
        recentAreas.remove(areaId);
        recentAreas.add(0, areaId);
        if (recentAreas.size() > 3) recentAreas.remove(3);
    }

    /** The map moved to another world: its areas are no longer recent. */
    void forgetRecent() {
        recentAreas.clear();
    }

    /** The area of the chosen line while the box is open, or null. */
    private Area highlighted() {
        return ui.dialog == Dialog.SEARCH && searchChosen < searchChoices.size()
                ? searchChoices.get(searchChosen).area()
                : null;
    }

    String highlightedArea() {
        Area area = highlighted();
        return area == null ? null : area.id();
    }

    /** Under an open box the map is darker, but for what the chosen line stands for. */
    void renderMarks(GuiGraphicsExtractor g, MapBridge.Frame frame) {
        g.fill(0, 0, ui.screen.width, ui.screen.height, 0x6B08080A);
        g.nextStratum();
        Area highlighted = highlighted();
        if (highlighted != null) ui.mapOverlays.renderHighlight(g, frame, highlighted);
        if (typedPlace == null) return;
        int x = (int) Math.round(frame.screenX(typedPlace.x() + .5));
        int y = (int) Math.round(frame.screenY(typedPlace.z() + .5));
        g.fill(x - 14, y - 1, x + 14, y + 1, Skin.GOLD);
        g.fill(x - 1, y - 14, x + 1, y + 14, Skin.GOLD);
        g.outline(x - 6, y - 6, 12, 12, Skin.TITLE);
    }

    private void rebuild() {
        String query = searchField.getValue();
        Object state = ui.areaStore.state();
        if (query.equals(builtQuery) && state == builtState) return;
        if (!query.equals(builtQuery)) {
            searchChosen = 0;
            searchScroll = 0;
        }
        builtQuery = query;
        builtState = state;
        lines = new ArrayList<>();
        typedPlace = CoordinatePair.parse(query).orElse(null);
        if (typedPlace != null) listPlace(typedPlace);
        else if (query.isBlank()) listStart();
        else listFound(query);
        searchChoices = lines.stream().flatMap(line -> line.results().stream()).toList();
        searchChosen = Math.max(0, Math.min(searchChosen, searchChoices.size() - 1));
    }

    private String blocks(long count) {
        String written = SelectionTip.shown(Long.toString(count));
        return ui.counted(count, written, "blocks_one", "blocks_few", "blocks_many")
                .getString();
    }

    private String text(String key, Object... args) {
        return ui.tr(key, args).getString();
    }

    private void head(String key) {
        lines.add(new Line(Type.HEAD, text(key), List.of()));
    }

    private void row(Result result) {
        lines.add(new Line(Type.ROW, null, List.of(result)));
    }

    private Result result(Item item, String name, String note, Runnable run) {
        return new Result(item, null, null, name, 0, 0, note, run);
    }

    private Result areaResult(Area area, int from, int length) {
        Group group = ui.groupsWindow.findGroup(area.groupId());
        return new Result(
                null, area, null, area.name(), from, length, group == null ? "" : group.name(), () -> openArea(area));
    }

    private void listStart() {
        List<Area> recent = recentAreas.stream()
                .map(ui.areasWindow::area)
                .filter(area -> area != null)
                .toList();
        if (!recent.isEmpty()) {
            head("search_recent");
            for (Area area : recent) row(areaResult(area, 0, 0));
        }
        if (!ui.groups().isEmpty()) {
            head("search_groups");
            listGroups();
        }
        head("search_do");
        if (hiddenAreas() > 0) row(showHiddenResult());
        row(result(Item.LEVER, text("tool_settings"), "", () -> press(ui.hotbar.settingsButton)));
        for (Tutorial.Part part : Tutorial.Part.values()) row(tutorialResult(part));
    }

    /** The groups as buttons with their sizes, as many to a line as fit. */
    private void listGroups() {
        Font font = ui.mc.font;
        int width = Math.min(WIDTH, ui.screen.width - 20) - 16, used = 0;
        List<Result> line = new ArrayList<>();
        for (Group group : ui.groups()) {
            long count = ui.areas().stream()
                    .filter(area -> group.id().equals(area.groupId()))
                    .count();
            Result chip = result(GroupsWindow.icon(group), group.name() + " " + count, "", () -> {
                ui.windows.openDialog(Dialog.AREAS);
                if (ui.dialog == Dialog.AREAS) ui.areasWindow.chooseTab(group.id());
            });
            int wide = chipWidth(font, chip);
            if (!line.isEmpty() && used + 4 + wide > width) {
                lines.add(new Line(Type.CHIPS, null, List.copyOf(line)));
                line.clear();
                used = 0;
            }
            used += (line.isEmpty() ? 0 : 4) + wide;
            line.add(chip);
        }
        if (!line.isEmpty()) lines.add(new Line(Type.CHIPS, null, List.copyOf(line)));
    }

    private static int chipWidth(Font font, Result chip) {
        return Math.min(140, font.width(chip.name()) + 28);
    }

    private void listPlace(CoordinatePair pair) {
        head("search_place");
        double x = pair.x() + .5, z = pair.z() + .5;
        MapBridge.Frame frame = ui.checkedFrame();
        String away = "";
        if (frame != null) {
            double dx = x - frame.cameraX(), dz = z - frame.cameraZ();
            // North is towards smaller z.
            int side = Math.floorMod(Math.round((float) (Math.toDegrees(Math.atan2(dx, -dz)) / 45)), 8);
            away = text("search_away", blocks(Math.round(Math.hypot(dx, dz))), text("side_" + SIDES[side]));
        }
        row(result(Item.COMPASS, text("search_go"), away, () -> {
            ui.windows.cancelDialog();
            moveMap(x, z);
        }));
        if (ui.waypoints != null) {
            int height = pair.y() != null
                    ? pair.y()
                    : ui.mc.player == null ? 0 : ui.mc.player.blockPosition().getY();
            row(result(Item.BANNER, text("search_waypoint"), text("search_height", height), () -> {
                ui.windows.cancelDialog();
                ui.exactNumbers.createWaypoint(pair.x(), height, pair.z(), pair.x() + " " + pair.z());
            }));
        }
        row(result(Item.FRAME, text("search_corner"), "", () -> {
            ui.windows.cancelDialog();
            ui.polygonTool.turnOff();
            ui.rulerTool.setRulerMode(false);
            ui.mapPointer.placeCorner(pair.x(), pair.z());
        }));
        List<Area> here = ui.areas().stream()
                .filter(area -> area.geometry().closed() && area.geometry().containsPoint(x, z))
                .limit(SearchIndex.Kind.AREA.most)
                .toList();
        if (here.isEmpty()) return;
        head("search_here");
        for (Area area : here) row(areaResult(area, 0, 0));
    }

    private void listFound(String query) {
        List<SearchIndex.Entry> entries = new ArrayList<>();
        for (Area area : ui.areas()) entries.add(new SearchIndex.Entry(SearchIndex.Kind.AREA, area.name(), area));
        for (WaypointAccess.Point point : points)
            entries.add(new SearchIndex.Entry(SearchIndex.Kind.WAYPOINT, point.name(), point));
        for (Result action : actions())
            entries.add(new SearchIndex.Entry(SearchIndex.Kind.ACTION, action.name(), action));
        // Both parts of the tutorial are also found by what a lost player would type.
        List<Result> tutorials = new ArrayList<>();
        for (Tutorial.Part part : Tutorial.Part.values()) {
            Result tutorial = tutorialResult(part);
            tutorials.add(tutorial);
            entries.add(new SearchIndex.Entry(SearchIndex.Kind.ACTION, tutorial.name(), tutorial));
            String words = part == Tutorial.Part.BASICS
                    ? text("tutorial_words")
                    : text("tutorial_words") + " " + text("tutorial_tools_words");
            for (String word : words.split(" "))
                entries.add(new SearchIndex.Entry(SearchIndex.Kind.ACTION, word, tutorial));
        }
        Set<Result> offered = new HashSet<>();
        SearchIndex.Kind kind = null;
        for (SearchIndex.Match match : SearchIndex.search(query, entries)) {
            SearchIndex.Entry entry = match.entry();
            boolean synonym = false;
            if (entry.value() instanceof Result tutorial && tutorials.contains(tutorial)) {
                if (!offered.add(tutorial)) continue;
                synonym = !entry.name().equals(tutorial.name());
            }
            if (entry.kind() != kind) {
                kind = entry.kind();
                head(
                        switch (kind) {
                            case AREA -> "search_areas";
                            case WAYPOINT -> "search_points";
                            case ACTION -> "search_actions";
                        });
            }
            row(
                    switch (kind) {
                        case AREA -> areaResult((Area) entry.value(), match.start(), match.length());
                        case WAYPOINT ->
                            pointResult((WaypointAccess.Point) entry.value(), match.start(), match.length());
                        case ACTION -> {
                            Result action = (Result) entry.value();
                            yield new Result(
                                    action.item(),
                                    null,
                                    null,
                                    action.name(),
                                    synonym ? 0 : match.start(),
                                    synonym ? 0 : match.length(),
                                    action.note(),
                                    action.run());
                        }
                    });
        }
        if (kind != null) return;
        lines.add(new Line(Type.TEXT, text("search_nothing"), List.of()));
        List<String> names = entries.stream()
                .filter(entry -> entry.kind() != SearchIndex.Kind.ACTION)
                .map(SearchIndex.Entry::name)
                .toList();
        SearchIndex.suggest(query, names).ifPresent(name -> {
            Result meant = result(null, name, "", () -> {
                searchField.setValue(name);
                searchField.moveCursorToEnd(false);
                rebuild();
            });
            lines.add(new Line(Type.TEXT, text("search_maybe", name), List.of(meant)));
        });
    }

    private Result pointResult(WaypointAccess.Point point, int from, int length) {
        double scale = ui.waypoints.dimensionScale();
        int x = WaypointAccess.mapBlock(point.x(), scale), z = WaypointAccess.mapBlock(point.z(), scale);
        return new Result(null, null, point, point.name(), from, length, x + ", " + z, () -> {
            ui.windows.cancelDialog();
            moveMap(x + .5, z + .5);
        });
    }

    private Result tutorialResult(Tutorial.Part part) {
        String name = part == Tutorial.Part.BASICS ? text("tutorial_again") : text("tutorial_again_tools");
        return result(Item.BOOK, name, "", () -> {
            ui.windows.cancelDialog();
            ui.tutorial.start(part);
        });
    }

    /** The tools and windows that can be found by name; each does what its slot of the hotbar does. */
    private List<Result> actions() {
        List<Result> actions = new ArrayList<>();
        actions.add(result(
                Item.BOOK, text("search_import"), text("search_from_file"), () -> press(ui.hotbar.exchangeButton)));
        if (ui.state.phase() == SelectionState.Phase.SELECTED)
            actions.add(result(
                    Item.PAINT,
                    text("search_export"),
                    text("search_this_frame"),
                    () -> press(ui.hotbar.selectionExportButton)));
        actions.add(result(Item.ROPE, text("tool_contour"), "", () -> press(ui.hotbar.polygonModeButton)));
        actions.add(result(Item.RULER, text("tool_ruler"), "", () -> press(ui.hotbar.rulerButton)));
        actions.add(result(Item.MAP, text("tool_areas"), "", () -> press(ui.hotbar.areasButton)));
        if (ui.waypoints != null)
            actions.add(result(Item.BANNER, text("tool_waypoints"), "", () -> press(ui.hotbar.pointsButton)));
        actions.add(result(Item.LEVER, text("tool_settings"), "", () -> press(ui.hotbar.settingsButton)));
        if (hiddenAreas() > 0) actions.add(showHiddenResult());
        return actions;
    }

    /** A slot's own action, which closes the box first. */
    private void press(SkinButton slot) {
        slot.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
    }

    private long hiddenAreas() {
        return ui.areas().stream()
                .filter(area -> !ui.areasWindow.shownOnMap(area))
                .count();
    }

    private Result showHiddenResult() {
        return result(Item.EYE, text("search_show_hidden"), text("search_hidden_count", hiddenAreas()), () -> {
            List<Area> areas =
                    ui.areas().stream().map(area -> area.withVisible(true)).toList();
            List<Group> groups = ui.groups().stream()
                    .map(group -> new Group(group.id(), group.name(), true, group.icon(), group.minimap()))
                    .toList();
            ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, groups), "show_hidden");
            ui.windows.cancelDialog();
        });
    }

    /** Takes the map to the area and opens its menu over it. */
    private void openMenu(Area area) {
        opened(area.id());
        ui.windows.cancelDialog();
        ui.areasWindow.moveMapTo(area);
        ui.actionMenu.openFor(area);
        ui.updateVisibility();
    }

    /** Opens the areas window at the area and takes the map there. */
    private void openArea(Area area) {
        opened(area.id());
        ui.windows.openDialog(Dialog.AREAS);
        if (ui.dialog != Dialog.AREAS) return;
        ui.areasWindow.checkOnly(area);
        ui.areasWindow.scrollTo(area);
        ui.areasWindow.syncNameField();
        ui.areasWindow.moveMapTo(area);
    }

    private void moveMap(double x, double z) {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame != null) ui.bridge.exactselection$moveCamera(x, z, frame.scale());
    }

    private static int height(Line line) {
        return switch (line.type()) {
            case HEAD -> HEAD;
            case ROW -> ROW;
            case CHIPS -> CHIPS;
            case TEXT -> TEXT;
        };
    }

    private int contentHeight(int from) {
        int height = 0;
        for (Line line : lines.subList(from, lines.size())) height += height(line);
        return height;
    }

    /** A low screen has no room to spare above the box. */
    private int boxTop() {
        return ui.screen.height < 260 ? 8 : TOP;
    }

    /** The height left for the lines above the hotbar. */
    private int room() {
        return Math.max(ROW + HEAD, ui.screen.height - boxTop() - HOTBAR - ABOVE - BELOW);
    }

    /** Past the last line that shows when {@code from} is first: a heading is never left without its rows. */
    private int end(int from) {
        int end = from, height = 0;
        while (end < lines.size() && height + height(lines.get(end)) <= room()) height += height(lines.get(end++));
        while (end > from && end < lines.size() && lines.get(end - 1).type() == Type.HEAD) end--;
        return end;
    }

    /** The first line shown when the list is at its end. */
    private int lastScroll() {
        int from = 0;
        while (from < lines.size() - 1 && end(from) < lines.size()) from++;
        return from;
    }

    /** Scrolls so the chosen line shows, with its section's heading above it where that fits. */
    private void reveal() {
        int index = 0, seen = 0;
        for (; index < lines.size(); index++) {
            seen += lines.get(index).results().size();
            if (seen > searchChosen) break;
        }
        int first = index > 0 && lines.get(index - 1).type() == Type.HEAD ? index - 1 : index;
        searchScroll = Math.min(searchScroll, first);
        while (searchScroll < index && index >= end(searchScroll)) searchScroll++;
    }

    /** Where a line stands, or null when it is scrolled out. */
    private Rect lineRect(Rect r, int index) {
        if (index < searchScroll || index >= end(searchScroll)) return null;
        int y = r.y() + ABOVE;
        for (int i = searchScroll; i < index; i++) y += height(lines.get(i));
        return new Rect(r.x() + 8, y, r.width() - 16, height(lines.get(index)));
    }

    private Rect chipRect(Rect line, Line chips, int index) {
        int x = line.x();
        for (int i = 0; i < index; i++)
            x += chipWidth(ui.mc.font, chips.results().get(i)) + 4;
        return new Rect(x, line.y() + 2, chipWidth(ui.mc.font, chips.results().get(index)), 18);
    }

    /** Where the choice at {@code index} of {@link #searchChoices} stands; null when it is scrolled out. */
    Rect choiceRect(int index) {
        Rect r = ui.windows.dialogRect();
        int seen = 0;
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            int inLine = line.results().size();
            if (index < seen + inLine) {
                Rect at = lineRect(r, i);
                return at == null || line.type() != Type.CHIPS ? at : chipRect(at, line, index - seen);
            }
            seen += inLine;
        }
        return null;
    }

    private Result resultAt(Rect r, double x, double y) {
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            Rect at = lineRect(r, i);
            if (at == null) continue;
            if (line.type() == Type.CHIPS) {
                for (int j = 0; j < line.results().size(); j++)
                    if (chipRect(at, line, j).contains(x, y))
                        return line.results().get(j);
            } else if (!line.results().isEmpty() && at.contains(x, y))
                return line.results().get(0);
        }
        return null;
    }

    private void renderLines(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        Result chosen = searchChosen < searchChoices.size() ? searchChoices.get(searchChosen) : null;
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            Rect at = lineRect(r, i);
            if (at == null) continue;
            switch (line.type()) {
                case HEAD -> g.text(font, line.text(), at.x(), at.y() + 6, Skin.MUTED, false);
                case ROW ->
                    renderRow(g, at, line.results().get(0), line.results().get(0) == chosen);
                case CHIPS -> {
                    for (int j = 0; j < line.results().size(); j++) {
                        Result chip = line.results().get(j);
                        Rect c = chipRect(at, line, j);
                        Skin.row(
                                g,
                                c.x(),
                                c.y(),
                                c.width(),
                                c.height(),
                                chip == chosen,
                                c.contains(ui.lastMouseX, ui.lastMouseY));
                        chip.item().draw(g, c.x() + 4, c.y() + 1);
                        g.text(
                                font,
                                Skin.fit(font, chip.name(), c.width() - 28),
                                c.x() + 23,
                                c.y() + 5,
                                chip == chosen ? Skin.CHOSEN_TEXT : Skin.TEXT,
                                true);
                    }
                }
                case TEXT -> {
                    g.text(font, Skin.fit(font, line.text(), at.width()), at.x(), at.y() + 2, Skin.TEXT, true);
                    if (!line.results().isEmpty()) underline(g, at, line);
                }
            }
        }
    }

    /** The name offered instead of what was typed, in gold and underlined. */
    private void underline(GuiGraphicsExtractor g, Rect at, Line line) {
        Font font = ui.mc.font;
        String name = line.results().get(0).name();
        int from = line.text().indexOf(name);
        if (from < 0) return;
        int x = at.x() + font.width(line.text().substring(0, from));
        g.text(font, name, x, at.y() + 2, Skin.GOLD, true);
        g.fill(x, at.y() + 11, x + font.width(name), at.y() + 12, Skin.GOLD);
    }

    private void renderRow(GuiGraphicsExtractor g, Rect at, Result result, boolean chosen) {
        Font font = ui.mc.font;
        Skin.row(g, at.x(), at.y(), at.width(), ROW - 1, chosen, at.contains(ui.lastMouseX, ui.lastMouseY));
        Rect slot = new Rect(at.x() + 2, at.y() + 1, 18, 18);
        Skin.slot(g, slot.x(), slot.y(), slot.width(), slot.height(), false);
        if (result.area() != null) ui.areasWindow.shape(g, result.area(), slot, 3);
        else if (result.point() != null)
            Item.BANNER.draw(
                    g,
                    slot.x() + 1,
                    slot.y() + 1,
                    Item.SIZE,
                    ui.waypoints.colorRgb(result.point().color()),
                    result.point().disabled() ? .45f : 1);
        else result.item().draw(g, slot.x() + 1, slot.y() + 1);
        int right = at.right() - 5;
        if (chosen) {
            right -= Skin.capWidth(font, "Enter");
            Skin.cap(g, font, "Enter", right, at.y() + 4);
            right -= 6;
        }
        String note = Skin.fit(font, result.note(), at.width() / 2);
        right -= font.width(note);
        g.text(font, note, right, at.y() + 7, chosen ? Skin.CHOSEN_MUTED : Skin.MUTED, true);
        // The name, with what was typed in gold.
        int x = at.x() + 26, color = chosen ? Skin.CHOSEN_TEXT : Skin.TEXT;
        String name = Skin.fit(font, result.name(), right - 4 - x);
        int from = Math.min(result.from(), name.length()), to = Math.min(from + result.length(), name.length());
        String before = name.substring(0, from), found = name.substring(from, to), after = name.substring(to);
        g.text(font, before, x, at.y() + 7, color, true);
        g.text(font, found, x + font.width(before), at.y() + 7, Skin.GOLD, true);
        g.text(font, after, x + font.width(before) + font.width(found), at.y() + 7, color, true);
    }

    private void renderFooter(GuiGraphicsExtractor g, Rect r) {
        int x = r.x() + 8, y = r.bottom() - 20;
        x = key(g, "↑↓", "hint_choose", x, y);
        if (searchChosen < searchChoices.size()
                && searchChoices.get(searchChosen).area() != null) x = key(g, text("cap_right"), "hint_actions", x, y);
        key(g, "Esc", "hint_close", x, y);
    }

    /** A key's cap with what it does; returns where the next one starts. */
    private int key(GuiGraphicsExtractor g, String cap, String action, int x, int y) {
        Font font = ui.mc.font;
        Skin.cap(g, font, cap, x, y);
        x += Skin.capWidth(font, cap) + 4;
        g.text(font, ui.tr(action), x, y + 3, Skin.MUTED, true);
        return x + font.width(ui.tr(action)) + 12;
    }
}
