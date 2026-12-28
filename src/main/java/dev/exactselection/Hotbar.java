package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.SavedAreaStore.Area;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

/**
 * The tool's hotbar at the bottom of the map, the strip of key hints above it, which also shows messages, and the
 * switch under Xaero's gear.
 */
final class Hotbar extends UiPart {
    /** Widths of the three groups: undo and redo, the ten slots, the units and snapping. */
    private static final int HISTORY = 42, TOOLS = 202, UNITS = 42, GROUP_GAP = 7;
    /** A screen narrower than this shows the tools without the units and snapping. */
    private static final int NARROW = 320;

    private static final int HEIGHT = 22, FROM_BOTTOM = 38, HINTS_FROM_BOTTOM = 64, HINT_HEIGHT = 18;
    /** The room the hotbar needs beside a window it cannot stay under, and the gap it keeps from any window. */
    private static final int BESIDE = 314, MARGIN = 8;

    private static final int GROUP_EDGE = 0xFF0B0B0D, CURRENT = 0xFFF2F2F2, STRIP = 0xB80A0A0C;
    private static final long MESSAGE_MILLIS = 5000;
    /** As wide as the game lets a tooltip's line be. */
    private static final int TIP_WIDTH = 170;

    Button toggle;
    SkinButton undo, redo, frameButton, polygonModeButton, rulerButton, areasButton, pointsButton;
    SkinButton selectionExportButton, exchangeButton, settingsButton, searchButton, brushButton, chunkMode, snapButton;
    /** The ten tools in the order of their number keys, the last being 0. */
    final List<SkinButton> slots = new ArrayList<>();

    /** The hotbar and the strip above it; null while they are not shown. */
    Rect bar, strip;

    /** What the tooltip of each of its buttons says. */
    final Map<AbstractWidget, Component> tips = new LinkedHashMap<>();

    /** The middle of the hotbar and the strip, and the widest the strip may be. */
    private int middle, widest;

    /** The message in the strip and when it appeared. */
    private String messageText = "";

    private long messageShownAt;

    Hotbar(ExactSelectionController ui) {
        super(ui);
    }

    void createWidgets() {
        toggle = new ToolToggle(ui);
        ui.widgets.add(toggle);
        // Centred under Xaero's gear, which is drawn over columns 7 to 21.
        place(toggle, 4, 30, 21, 16);
        slots.clear();
        tips.clear();
        undo = glyph(PixelIcons.UNDO, ui::undo);
        redo = glyph(PixelIcons.REDO, ui::redo);
        frameButton = slot(Item.FRAME, "tool_frame", "tool_frame_hint", () -> {
            closeWindow();
            if (ui.polygonTool.mode) ui.polygonTool.togglePolygonMode();
            if (ui.rulerTool.mode) {
                ui.rulerTool.setRulerMode(false);
                ui.message = "";
            }
        });
        polygonModeButton = slot(Item.ROPE, "tool_contour", "tool_contour_hint", () -> {
            // Over a window the slot goes to its tool; pressed again on the map it leaves the tool.
            if (!closeWindow() || !ui.polygonTool.mode) ui.polygonTool.togglePolygonMode();
        });
        rulerButton = slot(Item.RULER, "tool_ruler", "tool_ruler_hint", () -> {
            if (!closeWindow() || !ui.rulerTool.mode) ui.rulerTool.toggleRulerMode();
        });
        areasButton = slot(Item.MAP, "tool_areas", "tool_areas_hint", this::openAreas);
        pointsButton = slot(Item.BANNER, "tool_waypoints", "tool_waypoints_hint", () -> {
            boolean open = ui.dialog == Dialog.WAYPOINTS;
            closeWindow();
            if (!open) ui.waypointsWindow.openWaypoints();
        });
        selectionExportButton = slot(Item.PAINT, "tool_picture", "tool_picture_hint", () -> {
            boolean open = ui.dialog == Dialog.EXPORT;
            closeWindow();
            if (!open) ui.mapExport.exportFromHotbar();
        });
        exchangeButton = slot(Item.BOOK, "tool_exchange", "tool_exchange_hint", () -> {
            boolean open = ui.dialog == Dialog.IMPORT;
            closeWindow();
            if (!open) ui.transferWindow.openImport(Dialog.NONE);
        });
        settingsButton = slot(Item.LEVER, "tool_settings", "tool_settings_hint", () -> {
            boolean open = ui.dialog == Dialog.SETTINGS;
            closeWindow();
            if (!open) ui.windows.openDialog(Dialog.SETTINGS);
        });
        searchButton = slot(Item.SPY, "tool_search", "tool_search_hint", () -> {
            boolean open = ui.dialog == Dialog.SEARCH;
            closeWindow();
            if (!open) ui.searchWindow.openSearch();
        });
        brushButton = slot(Item.BRUSH, "tool_brush", "tool_brush_hint", () -> {
            boolean open = ui.dialog == Dialog.BRUSH;
            closeWindow();
            if (!open) ui.brushTool.open();
        });
        chunkMode = add(new SkinButton(SkinButton.Look.HOTBAR, Item.GRASS, Component.empty(), b -> ui.toggleChunks()));
        snapButton = glyph(PixelIcons.MAGNET, () -> {
            ui.uiState.snap = !ui.uiState.snap;
            ui.uiState.save();
            ui.say(ui.uiState.snap ? "snap_on" : "snap_off");
        });
    }

    private SkinButton add(SkinButton button) {
        ui.widgets.add(button);
        return button;
    }

    private SkinButton glyph(String[] glyph, Runnable action) {
        SkinButton button = new SkinButton(SkinButton.Look.HOTBAR, null, Component.empty(), b -> action.run());
        button.glyph = glyph;
        return add(button);
    }

    private SkinButton slot(Item item, String name, String about, Runnable action) {
        SkinButton button = new SkinButton(SkinButton.Look.HOTBAR, item, ui.tr(name), b -> action.run());
        slots.add(button);
        button.digit = Integer.toString(slots.size() % 10);
        button.about = about;
        return add(button);
    }

    /** Closes the open window, and the one it returns to; false when none was open. */
    private boolean closeWindow() {
        if (ui.dialog == Dialog.NONE) return false;
        for (int i = 0; i < 4 && ui.dialog != Dialog.NONE; i++) ui.windows.cancelDialog();
        return true;
    }

    /** The Areas window; pressed again it closes. */
    private void openAreas() {
        boolean open = ui.dialog == Dialog.AREAS;
        closeWindow();
        if (!open) ui.windows.openDialog(Dialog.AREAS);
    }

    /** Whether Enter or the right-click menu can save what is on the map now. */
    boolean canSave() {
        if (!ui.enabled() || ui.loadFailed) return false;
        if (ui.rulerTool.mode) return ui.rulerTool.routeReady();
        Area editing = ui.areasWindow.editedArea();
        return ui.state.phase() == SelectionState.Phase.SELECTED
                && ui.polygonTool.draft.isEmpty()
                && !ui.holding()
                && (editing == null || !editing.geometry().equals(ui.state.geometry()));
    }

    /** Saves the ruler's line as a route, the edited area's new borders, or the selection as a new area. */
    void quickSave() {
        if (ui.rulerTool.mode) ui.rulerTool.saveRoute();
        else if (ui.areasWindow.editedArea() != null) ui.areasWindow.applyEditedArea();
        // The brush takes one place after another: its window comes back.
        else ui.newAreaWindow.openAreaNameDialog(ui.dialog == Dialog.BRUSH ? Dialog.BRUSH : Dialog.NONE);
    }

    /** Places the hotbar and sets what its slots show and allow; it runs after every event and every frame. */
    void update() {
        Rect window = ui.windows.obstacle();
        boolean main = stand(window) && ui.enabled();
        layout(main);
        // A window dragged over the switch keeps its own clicks and picture.
        toggle.visible = window == null || !window.overlaps(new Rect(4, 30, 21, 16));
        // Off and without a map frame, there is nothing to turn the tool on for.
        toggle.active = ui.enabled() || ui.bridge.exactselection$frame() != null;
        ui.show(main, undo, redo);
        for (SkinButton slot : slots) slot.visible = main;
        // A screen too narrow for the whole hotbar keeps the tools.
        ui.show(main && ui.screen.width >= NARROW, chunkMode, snapButton);
        updateActions();
        updateCurrent();
        updateTooltips();
    }

    private void layout(boolean main) {
        if (!main) {
            bar = null;
            // Beside a window on a narrow screen the strip still carries messages.
            boolean message = ui.enabled() && !ui.windows.modal() && !ui.message.isEmpty();
            strip = message ? stripRect() : null;
            return;
        }
        boolean units = ui.screen.width >= NARROW;
        int width = width();
        int x = middle - width / 2, y = ui.screen.height - FROM_BOTTOM;
        bar = new Rect(x, y, width, HEIGHT);
        place(undo, x + 1, y + 1, 20, 20);
        place(redo, x + 21, y + 1, 20, 20);
        int tools = x + HISTORY + GROUP_GAP;
        for (int i = 0; i < slots.size(); i++) place(slots.get(i), tools + 1 + i * 20, y + 1, 20, 20);
        place(chunkMode, tools + TOOLS + GROUP_GAP + 1, y + 1, 20, 20);
        place(snapButton, tools + TOOLS + GROUP_GAP + 21, y + 1, 20, 20);
        strip = stripRect();
    }

    private void updateActions() {
        boolean contour = !ui.polygonTool.draft.isEmpty();
        boolean idle = ui.enabled() && !ui.holding();
        boolean draftHistory = !ui.polygonTool.draftUndo.isEmpty() || !ui.polygonTool.draftRedo.isEmpty();
        undo.active = (draftHistory ? !ui.polygonTool.draftUndo.isEmpty() : ui.history.canUndo()) || ui.gesture != null;

        redo.active = (!ui.polygonTool.draftRedo.isEmpty() || !contour && ui.history.canRedo()) && ui.gesture == null;
        frameButton.active = idle;
        polygonModeButton.active = idle;
        rulerButton.active = idle && !contour;
        areasButton.active = settingsButton.active = exchangeButton.active = idle && !contour;
        pointsButton.active = idle && !contour && ui.waypoints != null;
        selectionExportButton.active =
                idle && !contour && !ui.dragging && ui.gesture == null && !ui.loadFailed && !ui.mapExport.exportRunning;
        searchButton.active = idle && !contour;
        brushButton.active = idle && !contour && ui.brushTool.supported();
        chunkMode.active = !(ui.state.geometry() instanceof PolygonGeometry) && !contour && !ui.holding();
        chunkMode.item = ui.chunks ? Item.CHUNK : Item.GRASS;
        snapButton.glyphColor = ui.uiState.snap ? Skin.RED : 0xFF8F8C87;
    }

    /** The lit slot: the open window's, otherwise the tool in use. */
    private void updateCurrent() {
        SkinButton current = switch (ui.dialog) {
            case AREAS -> areasButton;
            case SETTINGS -> settingsButton;
            case SEARCH -> searchButton;
            case GROUP -> areasButton;
            case WAYPOINTS -> pointsButton;
            case EXPORT -> selectionExportButton;
            case IMPORT -> exchangeButton;
            case BRUSH -> brushButton;
            default -> ui.rulerTool.mode ? rulerButton : ui.polygonTool.mode ? polygonModeButton : frameButton;
        };
        for (SkinButton slot : slots) slot.on = slot == current;
    }

    private void updateTooltips() {
        // Name the stored action only when the button would apply it rather than discard a draft or gesture.
        boolean step = ui.polygonTool.draftUndo.isEmpty() && ui.polygonTool.draftRedo.isEmpty() && ui.gesture == null;
        tips.put(undo, historyTooltip("undo_tooltip", step ? ui.history.undoLabel() : ""));
        tips.put(redo, historyTooltip("redo_tooltip", step && redo.active ? ui.history.redoLabel() : ""));
        for (SkinButton slot : slots) {
            KeyMapping bound = slot == polygonModeButton
                    ? ToolKeys.POLYGON
                    : slot == rulerButton ? ToolKeys.RULER : slot == searchButton ? ToolKeys.SEARCH : null;
            if (slot == pointsButton && ui.waypoints == null) tips.put(slot, ui.tr("minimap_missing"));
            else if (slot == brushButton && !ui.brushTool.supported()) tips.put(slot, ui.tr("brush_unsupported"));
            else tips.put(slot, explained(keyed(slot.getMessage(), slot.digit, bound), slot.about));
        }
        Component units = keyed(stated(ui.chunks ? "units_now_chunks" : "units_now_blocks"), "", ToolKeys.UNITS);
        tips.put(chunkMode, explained(units, ui.chunks ? "units_chunks_about" : "units_blocks_about"));
        Component magnet = stated(ui.uiState.snap ? "snap_on" : "snap_off");
        tips.put(snapButton, explained(magnet, ui.uiState.snap ? "snap_on_about" : "snap_off_about"));
    }

    /** The tooltip of the button under the pointer, or of the focused one: above the strip, never over its hints. */
    void renderTip(GuiGraphicsExtractor g, double mouseX, double mouseY) {
        AbstractWidget shown = null;
        for (AbstractWidget button : tips.keySet()) {
            if (!button.visible) continue;
            if (button.isMouseOver(mouseX, mouseY) || shown == null && button.isFocused()) shown = button;
        }
        // A grey button does not report the pointer as over it, so the bounds are compared.
        for (AbstractWidget button : tips.keySet())
            if (button.visible
                    && new Rect(button.getX(), button.getY(), button.getWidth(), button.getHeight())
                            .contains(mouseX, mouseY)) shown = button;
        if (shown == null || bar == null) return;
        Font font = ui.mc.font;
        List<FormattedCharSequence> lines = font.split(tips.get(shown), TIP_WIDTH);
        int width = 8;
        for (FormattedCharSequence line : lines) width = Math.max(width, font.width(line) + 8);
        int height = lines.size() * 10 + 6;
        int x = Math.max(4, Math.min(shown.getX() + shown.getWidth() / 2 - width / 2, ui.screen.width - width - 4));
        int y = Math.max(4, (strip == null ? bar.y() : strip.y()) - height - 3);
        Skin.tooltip(g, x, y, width, height);
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), x + 4, y + 4 + i * 10, Skin.TITLE, true);
    }

    /** "Magnet: on", with what follows the colon in gold. */
    private Component stated(String key) {
        String title = ui.tr(key).getString();
        int at = title.indexOf(':') + 1;
        return Component.literal(title.substring(0, at))
                .append(Component.literal(title.substring(at)).withColor(Skin.GOLD & 0xFFFFFF));
    }

    /** A tooltip: the name and under it, in grey, what it does. */
    private Component explained(Component name, String about) {
        return name.copy().append("\n").append(ui.tr(about).copy().withStyle(ChatFormatting.GRAY));
    }

    /** A name with its keys in brackets. */
    private static Component keyed(Component name, String digit, KeyMapping bound) {
        List<String> keys = keys(digit, bound);
        return keys.isEmpty() ? name : name.copy().append(" (" + String.join(", ", keys) + ")");
    }

    /** The keys of a button: its digit and, while one is assigned, its key from the game's controls. */
    static List<String> keys(String digit, KeyMapping bound) {
        List<String> keys = new ArrayList<>();
        if (!digit.isEmpty()) keys.add(digit);
        if (bound != null && !bound.isUnbound())
            keys.add(bound.getTranslatedKeyMessage().getString());
        return keys;
    }

    Component historyTooltip(String key, String label) {
        return label.isEmpty() ? ui.tr(key + "_plain") : ui.tr(key, label);
    }

    /** The name in front of the hints: the tool in use or the area whose borders are edited. */
    Component toolName() {
        if (ui.dialog == Dialog.IMPORT) return ui.tr("tool_exchange");
        if (ui.dialog == Dialog.AREAS) return ui.tr("areas_window");
        if (ui.dialog == Dialog.GROUP) return ui.tr(ui.groupsWindow.drafting() ? "tab_new_group" : "group_title");
        if (ui.dialog == Dialog.EXACT) return ui.tr("exact_title");
        if (ui.dialog == Dialog.BRUSH) return ui.tr("tool_brush");
        if (ui.dialog == Dialog.WAYPOINTS) return ui.tr("tool_waypoints");
        if (ui.dialog == Dialog.SETTINGS) return ui.tr("tool_settings");
        if (ui.dialog == Dialog.EXPORT) return ui.tr(ui.mapExport.exportRunning ? "shot_running" : "tool_picture");
        if (ui.dialog == Dialog.AREA_NAME)
            return ui.tr(ui.newAreaWindow.routeToSave != null ? "route_new_title" : "area_new_title");
        if (ui.rulerTool.mode) return ui.tr("tool_ruler");
        if (ui.polygonTool.mode) return ui.tr("tool_contour");
        Area editing = ui.areasWindow.editedArea();
        return editing == null ? ui.tr("tool_frame") : ui.tr("tool_edit", Skin.fit(ui.mc.font, editing.name(), 110));
    }

    /** What the keys do now. */
    List<Skin.Hint> hints() {
        if (ui.actionMenu.open) return List.of(hint(cap("cap_right"), "hint_actions"), hint("Esc", "hint_close"));
        // One chosen area: Del removes it. Otherwise how to choose several.
        // With nothing listed there is nothing to choose.
        if (ui.dialog == Dialog.AREAS && ui.areas().isEmpty()) return List.of(hint("Esc", "hint_close"));
        if (ui.dialog == Dialog.GROUP && ui.groupsWindow.drafting())
            return List.of(hint("Enter", "hint_save"), hint("Esc", "hint_cancel"));
        if (ui.dialog == Dialog.AREAS)
            return ui.areasWindow.selectedAreaIds.size() == 1
                    ? List.of(hint("Del", "hint_delete"), hint("Esc", "hint_close"))
                    : ui.areasWindow.selectedAreaIds.isEmpty()
                            ? List.of(hint(cap("cap_left"), "hint_pick_on_map"), hint("Esc", "hint_close"))
                            : List.of(hint("Shift", "hint_range"), hint(command(), "hint_one_more"));
        if (ui.dialog == Dialog.AREA_NAME)
            return ui.newAreaWindow.full()
                    ? List.of(hint("Esc", "hint_close"))
                    : List.of(hint("Enter", "hint_save"), hint("Esc", "hint_cancel"));
        if (ui.dialog == Dialog.WAYPOINTS)
            return ui.waypointsWindow.renaming
                    ? List.of(hint("Enter", "hint_save"), hint("Esc", "hint_cancel"))
                    : ui.waypointsWindow.filteredChosenPoints().isEmpty()
                            ? List.of(hint(command() + "+A", "hint_all"), hint("Esc", "hint_close"))
                            : List.of(
                                    hint(command() + "+A", "hint_all"),
                                    hint("F2", "hint_name"),
                                    hint("Del", "hint_delete"));
        if (ui.dialog == Dialog.EXACT) return List.of(hint("Enter", "hint_apply"), hint("Esc", "hint_close"));
        if (ui.dialog == Dialog.BRUSH)
            return List.of(
                    hint(cap("cap_left"), "hint_select"),
                    ui.brushTool.current() && !ui.brushTool.busy()
                            ? hint("Enter", "hint_save")
                            : hint("Esc", "hint_close"));
        if (ui.dialog == Dialog.IMPORT)
            return ui.transferWindow.nothingNew()
                    ? List.of(hint("Esc", "hint_close"))
                    : List.of(hint("Enter", "hint_add"), hint("Esc", "hint_close"));
        if (ui.dialog == Dialog.EXPORT)
            return ui.mapExport.exportRunning
                    ? List.of()
                    : List.of(
                            hint("Enter", "hint_shoot"),
                            hint(cap("cap_left"), "hint_move_frame"),
                            hint("Esc", "hint_back"),
                            // The last goes first on a narrow screen: the folder has its own line by the frame.
                            hint("E", "hint_open_folder"));
        if (ui.dialog != Dialog.NONE) return List.of(hint("Esc", "hint_close"));
        if (ui.rulerTool.mode)
            return ui.rulerTool.pointA == null
                    ? List.of(hint(cap("cap_left"), "hint_first_point"))
                    : List.of(
                            hint("Shift", "hint_along_axis"),
                            hint("Backspace", "hint_remove_point"),
                            hint("Enter", "hint_save_route"));
        boolean selected = ui.state.phase() == SelectionState.Phase.SELECTED;
        if (ui.polygonTool.mode) {
            if (!ui.polygonTool.draft.isEmpty())
                return List.of(
                        hint("Shift", "hint_right_angle"),
                        hint("Backspace", "hint_remove_knot"),
                        hint("Enter", "hint_close_contour"));
            // A contour just closed can be saved; a click starts the next one.
            if (!selected) return List.of(hint(cap("cap_left"), "hint_first_knot"));
            return List.of(hint("Enter", "hint_save"), hint(cap("cap_left"), "hint_first_knot"));
        }
        if (ui.state.phase() == SelectionState.Phase.PREVIEW)
            return List.of(hint(cap("cap_left"), "hint_second_corner"), hint("Esc", "hint_cancel"));
        if (ui.areasWindow.editedArea() != null)
            // Autosaved borders need no key to save them.
            return ui.autosave.covers(ModSettings.Field.GEOMETRY)
                    ? List.of(hint("Esc", "hint_cancel"))
                    : List.of(hint("Enter", "hint_save"), hint("Esc", "hint_cancel"));
        if (selected) return withSearch(hint("Enter", "hint_save"), hint(cap("cap_right"), "hint_actions"));
        return withSearch(hint(cap("cap_left"), "hint_first_corner"));
    }

    /** The hints and, while the search has a key, how to open it. */
    private List<Skin.Hint> withSearch(Skin.Hint... first) {
        List<Skin.Hint> hints = new ArrayList<>(List.of(first));
        if (!ToolKeys.SEARCH.isUnbound())
            hints.add(hint(ToolKeys.SEARCH.getTranslatedKeyMessage().getString(), "hint_search"));
        return hints;
    }

    /** The key held for edit shortcuts: Cmd on macOS. */
    static String command() {
        return InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER == InputConstants.MOD_SUPER ? "Cmd" : "Ctrl";
    }

    private String cap(String key) {
        return ui.tr(key).getString();
    }

    private Skin.Hint hint(String key, String action) {
        return new Skin.Hint(key, ui.tr(action));
    }

    /** The hints that fit {@code width}: the last ones go first, the tool's name stays. */
    static List<Skin.Hint> fitted(Font font, Component name, List<Skin.Hint> hints, int width) {
        List<Skin.Hint> fitted = new ArrayList<>(hints);
        while (!fitted.isEmpty() && Skin.hintsWidth(font, name, fitted) > width) fitted.remove(fitted.size() - 1);
        return fitted;
    }

    private int width() {
        return HISTORY + GROUP_GAP + TOOLS + (ui.screen.width >= NARROW ? GROUP_GAP + UNITS : 0);
    }

    /**
     * Where the hotbar and the strip stand: in the middle of the screen unless {@code window} is in their way, then
     * on the wider side of it. False when there is no room there for the hotbar.
     */
    private boolean stand(Rect window) {
        middle = ui.screen.width / 2;
        widest = ui.screen.width - 60;
        if (window == null) return true;
        Rect kept = new Rect(
                window.x() - MARGIN, window.y() - MARGIN, window.width() + 2 * MARGIN, window.height() + 2 * MARGIN);
        int width = width();
        if (!kept.overlaps(new Rect(middle - width / 2, ui.screen.height - FROM_BOTTOM, width, HEIGHT))) {
            Rect hints = stripRect();
            if (hints == null || !kept.overlaps(hints)) return true;
            // A long strip loses its last hints before anything has to move.
            int gap = window.right() <= middle ? middle - kept.right() : kept.x() - middle;
            if (2 * gap >= width) {
                widest = 2 * gap;
                return true;
            }
        }
        int left = window.x(), right = ui.screen.width - window.right();
        middle = right >= left ? window.right() + right / 2 : left / 2;
        widest = Math.max(left, right) - 10;
        return Math.max(left, right) >= BESIDE;
    }

    /** The message in lines; through the splitter, which the checks can measure. */
    private List<String> messageLines() {
        List<String> lines =
                ui.mc.font.getSplitter().splitLines(ui.message, Math.min(360, widest - 14), Style.EMPTY).stream()
                        .map(FormattedText::getString)
                        .toList();
        return lines.size() > 3 ? lines.subList(0, 3) : lines;
    }

    /** Where the strip sits: a message takes the place of the hints and may need more lines, upwards. */
    private Rect stripRect() {
        Font font = ui.mc.font;
        int width, height = HINT_HEIGHT;
        if (!ui.message.isEmpty()) {
            List<String> lines = messageLines();
            width = lines.stream().mapToInt(font::width).max().orElse(0) + 14;
            height += (lines.size() - 1) * 10;
        } else {
            // The search box names its own keys.
            if (ui.dialog == Dialog.SEARCH) return null;
            // A low screen keeps the room for the map.
            if (ui.screen.height < SelectionTip.LOW_SCREEN) return null;
            Component name = toolName();
            width = Skin.hintsWidth(font, name, fitted(font, name, hints(), widest));
        }
        int y = ui.screen.height - HINTS_FROM_BOTTOM + HINT_HEIGHT - height;
        return new Rect(middle - width / 2, y, width, height);
    }

    /** Every frame with the hotbar on screen: a new message starts its time, an old one goes away. */
    void expireMessage() {
        long now = Util.getMillis();
        if (!ui.message.equals(messageText)) {
            messageText = ui.message;
            messageShownAt = now;
        }
        if (!ui.message.isEmpty() && now - messageShownAt > MESSAGE_MILLIS) {
            ui.message = "";
            messageText = "";
        }
    }

    /** Where the strip shows the hint of {@code key}, or null when the strip does not show it. */
    Rect hintRect(String key) {
        if (strip == null || !ui.message.isEmpty()) return null;
        Font font = ui.mc.font;
        Component name = toolName();
        int x = strip.x() + 7 + font.width(name);
        for (Skin.Hint hint : fitted(font, name, hints(), widest)) {
            int width = Skin.capWidth(font, hint.key()) + 4 + font.width(hint.action());
            if (hint.key().equals(key)) return new Rect(x + 10, strip.y(), width, strip.height());
            x += 10 + width;
        }
        return null;
    }

    boolean over(double x, double y) {
        return bar != null && bar.contains(x, y) || strip != null && strip.contains(x, y);
    }

    /** The groups' backgrounds and the strip, under the slots. */
    void render(GuiGraphicsExtractor g) {
        if (bar != null) {
            g.fill(bar.x(), bar.y(), bar.x() + HISTORY, bar.bottom(), GROUP_EDGE);
            int tools = bar.x() + HISTORY + GROUP_GAP;
            g.fill(tools, bar.y(), tools + TOOLS, bar.bottom(), GROUP_EDGE);
            if (chunkMode.visible) g.fill(bar.right() - UNITS, bar.y(), bar.right(), bar.bottom(), GROUP_EDGE);
        }
        if (strip == null) return;
        Font font = ui.mc.font;
        if (ui.message.isEmpty()) {
            Component name = toolName();
            Skin.hints(g, font, name, fitted(font, name, hints(), widest), middle, strip.y());
            return;
        }
        g.fill(strip.x(), strip.y(), strip.right(), strip.bottom(), STRIP);
        int color = ui.message.equals(ui.errorMessage) ? Skin.RED : Skin.TITLE;
        List<String> lines = messageLines();
        for (int i = 0; i < lines.size(); i++)
            g.centeredText(font, Component.literal(lines.get(i)), middle, strip.y() + 5 + i * 10, color);
    }

    /** The frame of the current slot again, over the neighbors drawn after it. */
    void renderCurrent(GuiGraphicsExtractor g) {
        for (SkinButton slot : slots) {
            if (!slot.on || !slot.visible) continue;
            int x = slot.getX(), y = slot.getY();
            g.outline(x - 1, y - 1, 22, 22, CURRENT);
            g.outline(x - 2, y - 2, 24, 24, CURRENT);
        }
    }
}
