package dev.exactselection;

import static dev.exactselection.ModLog.LOG;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.SavedAreaStore.Area;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/**
 * The first steps and then the tools, tried on the player's own map: a card says what to do and an arrow shows where;
 * once it is done, the next step follows. Apart from the offer it blocks nothing and presses nothing for the player.
 * This class follows the steps; {@link TutorialCard} shows them.
 */
final class Tutorial extends UiPart {
    /** The two halves; between them the player chooses whether to go on. */
    enum Part {
        BASICS,
        TOOLS
    }

    /** REST ends the basics and KEYS the tools: cards rather than steps, with no number. */
    enum Step {
        SELECT(Part.BASICS),
        ADJUST(Part.BASICS),
        MENU(Part.BASICS),
        SAVE(Part.BASICS),
        LIST(Part.BASICS),
        REST(null),
        CONTOUR(Part.TOOLS),
        RULER(Part.TOOLS),
        BRUSH(Part.TOOLS),
        PICTURE(Part.TOOLS),
        SEARCH(Part.TOOLS),
        CHUNKS(Part.TOOLS),
        KEYS(null);

        final Part part;

        Step(Part part) {
            this.part = part;
        }
    }

    /** What keys do: their caps, shown side by side, and a word for it. */
    record Key(List<String> caps, Component word) {}

    /** What a card says. */
    record Content(Item icon, Component title, Component words, List<Key> keys) {}

    /** How long a step that was taken shows its check before the next one. */
    private static final long DONE_MILLIS = 600;

    SkinButton tutorialStart,
            tutorialLater,
            tutorialClose,
            tutorialNext,
            tutorialDone,
            tutorialRemove,
            tutorialTry,
            tutorialEnough;

    /** The step being taken; null while the tutorial does not run. */
    Step step;
    /** The steps of the part being taken that can be taken at all, which the card counts. */
    List<Step> path = List.of();
    /** When the step was taken; 0 while it waits. */
    long doneAt;
    /** Where the card is, null while it is not shown. */
    Rect rect;

    // What the step starts from: only what happens after it counts.
    private SelectionState.Snapshot before;
    private Set<String> areasBefore = Set.of();
    private Dialog dialogBefore;
    private GridPoint rulerBefore;
    private int clicksBefore;
    private boolean chunksBefore;
    // What has happened during the step.
    private boolean dragged, opened, chunksToggled;

    /** The contour step's second half: the contour is closed and waits to be saved. */
    private boolean contourClosed;

    /** The areas saved in the tutorial, which its last cards offer to remove. */
    private final Set<String> practiceIds = new HashSet<>();

    private boolean broken;
    private final TutorialCard card;

    Tutorial(ExactSelectionController ui) {
        super(ui);
        card = new TutorialCard(this);
    }

    void createButtons() {
        tutorialStart = button(Skin.Kind.PRIMARY, "tutorial_start", this::accept);
        tutorialLater = button(Skin.Kind.NORMAL, "tutorial_later", this::decline);
        tutorialNext = button(Skin.Kind.NORMAL, "tutorial_next", () -> begin(after(step), true));
        tutorialDone = button(Skin.Kind.PRIMARY, "tutorial_done", this::stop);
        tutorialRemove = button(Skin.Kind.DANGER, "tutorial_remove", this::removePractice);
        tutorialTry = button(Skin.Kind.PRIMARY, "tutorial_try", this::tryTools);
        tutorialEnough = button(Skin.Kind.NORMAL, "tutorial_enough", this::stop);
        tutorialClose = new SkinButton(SkinButton.Look.PLAIN, null, ui.tr("close"), b -> {
            if (step == null) decline();
            else stop();
        });
        tutorialClose.glyph = PixelIcons.CLOSE;
        // Shown only where the card lays them: a new widget counts as visible.
        for (SkinButton button : buttons()) button.visible = false;
    }

    /** A button of the card, which the card itself places, draws and presses. */
    private SkinButton button(Skin.Kind kind, String key, Runnable action) {
        return SkinButton.of(kind, null, ui.tr(key), b -> action.run());
    }

    List<SkinButton> buttons() {
        return List.of(
                tutorialStart,
                tutorialLater,
                tutorialClose,
                tutorialNext,
                tutorialDone,
                tutorialRemove,
                tutorialTry,
                tutorialEnough);
    }

    private void accept() {
        remember();
        start(Part.BASICS);
    }

    void decline() {
        remember();
        ui.toasts.show(Item.BOOK, ui.tr("tutorial_button"), ui.tr("tutorial_where"), null, null);
    }

    /** The offer is answered for good, so that a tutorial left halfway does not ask again. */
    private void remember() {
        ui.uiState.tutorialSeen = true;
        ui.uiState.save();
    }

    /** A part from its beginning, over the bare map. */
    void start(Part part) {
        closeWindows();
        practiceIds.clear();
        begin(part);
    }

    private void tryTools() {
        closeWindows();
        begin(Part.TOOLS);
    }

    private void closeWindows() {
        for (int i = 0; i < 4 && ui.dialog != Dialog.NONE; i++) ui.windows.cancelDialog();
    }

    private void begin(Part part) {
        path = Arrays.stream(Step.values())
                .filter(s -> s.part == part && possible(s))
                .toList();
        begin(path.get(0), true);
    }

    /** Whether the step can be taken here at all: saving may be out of reach, and the brush unsupported. */
    private boolean possible(Step s) {
        return switch (s) {
            case SAVE, LIST -> !cannotSave();
            case BRUSH -> ui.brushTool.supported();
            default -> true;
        };
    }

    private boolean cannotSave() {
        return ui.loadFailed || ui.newAreaWindow.full();
    }

    private void stop() {
        step = null;
        rect = null;
    }

    /** The step that follows, passing over those about a frame while there is none. */
    private Step after(Step from) {
        boolean selected = ui.state.phase() == SelectionState.Phase.SELECTED;
        for (int i = path.indexOf(from) + 1; i < path.size(); i++) {
            Step next = path.get(i);
            boolean framed = next == Step.ADJUST || next == Step.MENU || next == Step.SAVE || next == Step.PICTURE;
            if (selected || !framed) return next;
        }
        return from.part == Part.BASICS ? Step.REST : Step.KEYS;
    }

    private void begin(Step next, boolean fresh) {
        step = next;
        doneAt = 0;
        dragged = opened = chunksToggled = contourClosed = false;
        card.newStep();
        if (fresh) capture();
    }

    private void capture() {
        before = ui.state.snapshot();
        areasBefore = ui.areas().stream().map(Area::id).collect(Collectors.toSet());
        dialogBefore = ui.dialog;
        rulerBefore = ui.rulerTool.pointB;
        clicksBefore = ui.brushTool.clicks;
        chunksBefore = ui.chunks;
    }

    /** Whether what the step asks for has happened since it began. */
    private boolean taken() {
        boolean changed = ui.gesture == null && reshaped();
        return switch (step) {
            case SELECT -> changed;
            case ADJUST -> dragged && changed;
            case MENU -> ui.actionMenu.open && ui.actionMenu.namedArea() == null;
            case SAVE -> added();
            case LIST -> opened(Dialog.AREAS);
            // Where nothing can be saved, closing the contour is all there is to do.
            case CONTOUR ->
                cannotSave()
                        ? changed && ui.polygonTool.mode && ui.state.geometry() instanceof PolygonGeometry
                        : added();
            case RULER -> ui.rulerTool.pointB != null && !ui.rulerTool.pointB.equals(rulerBefore);
            case BRUSH -> ui.brushTool.clicks != clicksBefore && ui.brushTool.current() && !ui.brushTool.busy();
            // The picture need not be taken: looking through the viewfinder is enough.
            case PICTURE -> opened(Dialog.EXPORT) && ui.dialog != Dialog.EXPORT;
            case SEARCH -> opened(Dialog.SEARCH) && ui.dialog != Dialog.SEARCH;
            case CHUNKS -> {
                chunksToggled |= ui.chunks != chunksBefore;
                yield chunksToggled && ui.chunks == chunksBefore;
            }
            case REST, KEYS -> false;
        };
    }

    private boolean reshaped() {
        return ui.state.phase() == SelectionState.Phase.SELECTED
                && !Objects.equals(ui.state.geometry(), before.geometry());
    }

    private boolean added() {
        return ui.areas().stream().anyMatch(area -> !areasBefore.contains(area.id()));
    }

    /** A new area was saved from the map: during the tutorial it is one to practise on. */
    void saved(Area area) {
        if (step != null) practiceIds.add(area.id());
    }

    /** Whether the window has been opened since the step began. */
    private boolean opened(Dialog window) {
        if (ui.dialog != window) dialogBefore = null;
        else if (dialogBefore != window) opened = true;
        return opened;
    }

    /** Watches the map; it runs after every event and every frame. */
    void update() {
        // Without a tutorial or an offer of one there is nothing to watch.
        if (broken || step == null && rect == null && ui.uiState.tutorialSeen) return;
        try {
            if (step != null && step.part != null) advance();
            card.lay();
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    private void advance() {
        if (doneAt != 0) {
            // What the next step starts from was noted as this one was taken: nothing done since is lost.
            if (Util.getMillis() - doneAt >= DONE_MILLIS) begin(after(step), false);
            return;
        }
        // With the tool off the tutorial waits, and the card asks to turn it on.
        if (!ui.enabled()) return;
        if (ui.gesture instanceof MapGesture.Drag) dragged = true;
        if ((step == Step.ADJUST || step == Step.MENU)
                && ui.gesture == null
                && ui.state.phase() != SelectionState.Phase.SELECTED) {
            begin(Step.SELECT, true);
            return;
        }
        // A new contour begun instead of saving goes back to the step's first half.
        contourClosed = step == Step.CONTOUR
                && !cannotSave()
                && ui.polygonTool.draft.isEmpty()
                && ui.state.geometry() instanceof PolygonGeometry
                && reshaped();
        if (taken()) {
            doneAt = Util.getMillis();
            capture();
        }
    }

    /** The offer, made while nothing of the tool's own is open. */
    boolean offering() {
        return step == null
                && !ui.uiState.tutorialSeen
                && ui.dialog == Dialog.NONE
                && !ui.actionMenu.open
                && ui.bridge.exactselection$frame() != null;
    }

    /** Whether the offer is on the screen, where it takes the clicks, the wheel and Esc. */
    boolean offerShown() {
        return step == null && rect != null;
    }

    /** Whether the running tutorial gives way: to a window in the middle, the viewfinder or the search. */
    boolean aside() {
        return ui.windows.modal() || ui.dialog == Dialog.EXPORT || ui.dialog == Dialog.SEARCH;
    }

    /** Whether the contour step now asks to save what was closed. */
    boolean unsavedContour() {
        return step == Step.CONTOUR && contourClosed;
    }

    /** Whether the card asks to turn the tool on instead of showing its step. */
    boolean asksToEnable() {
        return step != null && step.part != null && !ui.enabled();
    }

    Content content() {
        if (step == null) return content(Item.BOOK, "tutorial_offer", ui.tr("tutorial_offer_text"));
        if (asksToEnable()) return content(Item.FRAME, "tutorial_enable_title", ui.tr("tutorial_enable_text"));
        Hotbar bar = ui.hotbar;
        String command = Hotbar.command(), left = ui.tr("cap_left").getString();
        return switch (step) {
            case SELECT ->
                content(
                        Item.FRAME,
                        "tutorial_select_title",
                        ui.state.phase() == SelectionState.Phase.PREVIEW
                                ? ui.tr("tutorial_select_second")
                                : ui.tr("tutorial_select_first"),
                        key("tutorial_key_frame", bar.frameButton.digit),
                        key("tutorial_key_corner", left));
            case ADJUST ->
                content(
                        Item.FRAME,
                        "tutorial_adjust_title",
                        ui.tr("tutorial_adjust_text"),
                        key("tutorial_key_undo", command + "+Z"));
            case MENU ->
                content(
                        Item.FRAME,
                        "tutorial_menu_title",
                        ui.tr("tutorial_menu_text"),
                        key("hint_actions", ui.tr("cap_right").getString()));
            case SAVE ->
                content(
                        Item.EMERALD,
                        "tutorial_save_title",
                        ui.tr("tutorial_save_text", ui.tr("menu_save")),
                        key("hint_save", "Enter"));
            case LIST ->
                content(
                        Item.MAP,
                        "tutorial_list_title",
                        ui.tr("tutorial_list_text"),
                        key("tutorial_key_areas", bar.areasButton.digit));
            case REST -> content(Item.BOOK, "tutorial_rest_title", ui.tr("tutorial_rest_text"));
            case CONTOUR ->
                unsavedContour()
                        ? content(
                                Item.EMERALD,
                                "tutorial_contour_save_title",
                                ui.tr("tutorial_contour_save_text", ui.tr("menu_save")),
                                key("hint_actions", ui.tr("cap_right").getString()),
                                key("hint_save", "Enter"))
                        : content(
                                Item.ROPE,
                                "tutorial_contour_title",
                                ui.tr("tutorial_contour_text"),
                                key("tutorial_key_contour", bar.polygonModeButton.digit, ToolKeys.POLYGON),
                                key("hint_close_contour", "Enter"),
                                key("hint_remove_knot", "Backspace"));
            case RULER ->
                content(
                        Item.RULER,
                        "tutorial_ruler_title",
                        ui.tr("tutorial_ruler_text"),
                        key("tutorial_key_ruler", bar.rulerButton.digit, ToolKeys.RULER),
                        key("tutorial_key_point", command + "+" + left),
                        key("tutorial_key_route", "Enter"));
            case BRUSH ->
                content(
                        Item.BRUSH,
                        "tutorial_brush_title",
                        ui.tr("tutorial_brush_text", ui.tr("brush_save")),
                        key("tutorial_key_brush", bar.brushButton.digit),
                        key("tutorial_key_outline", left));
            case PICTURE ->
                content(
                        Item.PAINT,
                        "tutorial_picture_title",
                        ui.tr("tutorial_picture_text"),
                        key("tutorial_key_picture", bar.selectionExportButton.digit),
                        key("hint_shoot", "Enter"),
                        key("hint_back", "Esc"));
            case SEARCH ->
                content(
                        Item.SPY,
                        "tutorial_search_title",
                        ui.tr("tutorial_search_text"),
                        key("hint_search", bar.searchButton.digit, ToolKeys.SEARCH));
            case CHUNKS ->
                content(
                        Item.CHUNK,
                        "tutorial_chunks_title",
                        chunksWords(),
                        key("tutorial_key_chunks", "", ToolKeys.UNITS));
            case KEYS ->
                content(
                        Item.BOOK,
                        "tutorial_keys_title",
                        ui.tr("tutorial_keys_note"),
                        key("tutorial_key_tools", "1–0"),
                        key("tutorial_key_contour", "", ToolKeys.POLYGON),
                        key("tutorial_key_ruler", "", ToolKeys.RULER),
                        key("hint_search", "", ToolKeys.SEARCH),
                        key("tutorial_key_chunks", "", ToolKeys.UNITS),
                        key("hint_save", "Enter"),
                        key("tutorial_key_back", "Esc"),
                        key("tutorial_key_undo", command + "+Z"),
                        key("tutorial_key_redo", command + "+Shift+Z"),
                        key("hint_remove_point", "Backspace"),
                        key("tutorial_key_straight", "Shift"),
                        key("tutorial_key_delete", "Del"));
        };
    }

    private Component chunksWords() {
        // The chunk button is grey over a contour: it works with the frame.
        if (ui.state.geometry() instanceof PolygonGeometry) return ui.tr("tutorial_chunks_contour");
        return ToolKeys.UNITS.isUnbound() ? ui.tr("tutorial_chunks_button") : ui.tr("tutorial_chunks_text");
    }

    private Content content(Item icon, String title, Component words, Key... keys) {
        // A contour half drawn keeps the other tools shut.
        if (step != null && step.part == Part.TOOLS && step != Step.CONTOUR && !ui.polygonTool.draft.isEmpty())
            words = ui.tr("tutorial_close_contour");
        // A key nobody has assigned has no cap to show.
        return new Content(
                icon,
                ui.tr(title),
                words,
                Stream.of(keys).filter(key -> !key.caps().isEmpty()).toList());
    }

    private Key key(String word, String cap) {
        return new Key(List.of(cap), ui.tr(word));
    }

    private Key key(String word, String digit, net.minecraft.client.KeyMapping bound) {
        return new Key(Hotbar.keys(digit, bound), ui.tr(word));
    }

    /** What the step speaks of on the screen: a button, or a place of the frame on the map; null when nothing. */
    Rect target() {
        if (step == null || aside()) return null;
        Hotbar bar = ui.hotbar;
        if (asksToEnable()) return at(bar.toggle);
        return switch (step) {
            case SELECT -> at(bar.frameButton);
            case ADJUST -> onFrame(1, 1, 11);
            case MENU -> ui.actionMenu.open ? null : onFrame(.5, .5, 16);
            case SAVE -> saveButton(null);
            case LIST -> at(bar.areasButton);
            case CONTOUR ->
                unsavedContour() ? saveButton(inContour()) : ui.polygonTool.mode ? null : at(bar.polygonModeButton);
            case RULER -> ui.rulerTool.mode ? null : at(bar.rulerButton);
            case BRUSH -> ui.dialog == Dialog.BRUSH ? null : at(bar.brushButton);
            case PICTURE -> at(bar.selectionExportButton);
            case SEARCH -> at(bar.searchButton);
            case CHUNKS -> bar.chunkMode.active ? at(bar.chunkMode) : null;
            case REST, KEYS -> null;
        };
    }

    /** The menu's row or the window's button that saves; with neither open, the place to point at on the map. */
    private Rect saveButton(Rect onMap) {
        if (ui.actionMenu.open) return at(ui.actionMenu.menuSave);
        return ui.dialog == Dialog.AREA_NAME ? at(ui.modalApply) : onMap;
    }

    /** A spot inside the contour, a concave one too: where its name would stand. */
    private Rect inContour() {
        MapBridge.Frame frame = ui.bridge.exactselection$frame();
        AreaGeometry contour = ui.state.geometry();
        if (frame == null || contour == null) return null;
        MapOverlays.ScreenPoint at = LabelAnchor.of(frame, contour, ui.screen.width, ui.screen.height);
        if (at == null) {
            // Too small on screen for a name: the middle of one of its triangles.
            List<GridPoint> corners = contour.triangulate().get(0);
            at = new MapOverlays.ScreenPoint(
                    frame.screenX(
                            corners.stream().mapToLong(GridPoint::x).average().orElseThrow()),
                    frame.screenY(
                            corners.stream().mapToLong(GridPoint::z).average().orElseThrow()));
        }
        if (at.x() < 0 || at.x() > ui.screen.width || at.y() < 0 || at.y() > ui.screen.height) return null;
        return new Rect((int) at.x() - 8, (int) at.y() - 8, 16, 16);
    }

    private static Rect at(AbstractWidget widget) {
        return widget != null && widget.visible
                ? new Rect(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight())
                : null;
    }

    /** A square around a place of the frame, given as parts of its width and height; null off the screen. */
    private Rect onFrame(double across, double down, int size) {
        SelectionBounds b = ui.state.bounds();
        MapBridge.Frame frame = ui.bridge.exactselection$frame();
        if (b == null || frame == null || ui.state.phase() != SelectionState.Phase.SELECTED) return null;
        double left = frame.screenX(b.minX()), right = frame.screenX((long) b.maxX() + 1);
        double top = frame.screenY(b.minZ()), bottom = frame.screenY((long) b.maxZ() + 1);
        int x = (int) (left + (right - left) * across), y = (int) (top + (bottom - top) * down);
        if (x < 0 || x > ui.screen.width || y < 0 || y > ui.screen.height) return null;
        return new Rect(x - size / 2, y - size / 2, size, size);
    }

    /** The areas saved in the tutorial that are still there. */
    List<Area> practice() {
        return ui.areas().stream()
                .filter(area -> practiceIds.contains(area.id()))
                .toList();
    }

    /** Removes only those, as one undo step with the usual message. */
    private void removePractice() {
        ui.areasWindow.deleteFromMap(practice().stream().map(Area::id).collect(Collectors.toSet()));
        practiceIds.clear();
    }

    /** The offer keeps the whole screen; a step's card only its own place. */
    boolean over(double x, double y) {
        return rect != null && (step == null || rect.contains(x, y));
    }

    /** A press on the card stays with it; one beside a step's card goes on as ever. */
    boolean click(double x, double y, boolean left) {
        if (!over(x, y)) return false;
        if (left)
            for (SkinButton button : buttons())
                if (button.visible && at(button).contains(x, y)) {
                    button.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
                    break;
                }
        return true;
    }

    void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (broken || step == null && rect == null) return;
        try {
            g.nextStratum();
            card.render(g);
            for (SkinButton button : buttons())
                if (button.visible) ExactSelectionController.draw(button, g, mouseX, mouseY, delta);
            card.renderCursor(g, mouseX, mouseY);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** A fault of the tutorial must not take the map with it. */
    private void fail(RuntimeException error) {
        broken = true;
        step = null;
        rect = null;
        LOG.error("The tutorial failed and is switched off", error);
    }
}
