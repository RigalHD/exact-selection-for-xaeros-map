package dev.exactselection;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.SelectionState.Phase;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.sounds.SoundSource;
import xaero.map.controls.ControlsRegister;
import xaero.map.gui.GuiMap;

/** Drives the real game by real input events, checks the mod's state after each step and saves screenshots. */
public class MapUiGameTest implements FabricClientGameTest {
    ClientGameTestContext c;
    TestInput in;
    int passed;
    final List<String> failures = new ArrayList<>();

    interface Step {
        void run() throws Exception;
    }

    ExactSelectionController ui() {
        try {
            Field current = ExactSelectionController.class.getDeclaredField("current");
            current.setAccessible(true);
            return (ExactSelectionController) current.get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    Object field(String name) throws Exception {
        List<Object> holders = new ArrayList<>(List.of(ui()));
        for (Field part : ExactSelectionController.class.getDeclaredFields()) {
            if (!UiPart.class.isAssignableFrom(part.getType())) continue;
            part.setAccessible(true);
            holders.add(part.get(ui()));
            if (part.get(ui()) instanceof SettingsWindow settings) holders.add(settings.controls);
        }
        for (Object holder : holders) {
            try {
                Field f = holder.getClass().getDeclaredField(name);
                f.setAccessible(true);
                return f.get(holder);
            } catch (NoSuchFieldException absent) {
            }
        }
        throw new NoSuchFieldException(name);
    }

    AbstractWidget w(String name) throws Exception {
        return (AbstractWidget) field(name);
    }

    void check(boolean ok, String what) {
        if (ok) {
            passed++;
            System.out.println("E2E: ok   " + what);
            return;
        }
        String detail = "";
        try {
            detail = " [window=" + ui().dialog + " message='" + ui().message + "' phase="
                    + ui().state.phase() + "]";
        } catch (RuntimeException ignored) {
        }
        failures.add(what + detail);
        System.out.println("E2E: FAIL " + what + detail);
    }

    void pause() {
        // Longer than the mod's 500 ms double-click window, and Minecraft's 250 ms one.
        try {
            Thread.sleep(560);
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    void at(double x, double y) {
        // The game lowers the GUI scale when the window is too small for it.
        double scale = c.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
        in.setCursorPos(x * scale, y * scale);
        c.waitTick();
    }

    void click(double x, double y) {
        at(x, y);
        in.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        pause();
    }

    void doubleClick(double x, double y) {
        at(x, y);
        in.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        in.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        pause();
    }

    void rightClick(double x, double y) {
        at(x, y);
        in.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        pause();
    }

    void drag(double x1, double y1, double x2, double y2) {
        at(x1, y1);
        in.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTick();
        at((x1 + x2) / 2, (y1 + y2) / 2);
        c.waitTick();
        at(x2, y2);
        c.waitTick();
        in.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTick();
        pause();
    }

    void press(String name) throws Exception {
        AbstractWidget x = w(name);
        if (!x.visible || !x.active) {
            check(false, "Cannot press " + name + " visible=" + x.visible + " active=" + x.active);
            return;
        }
        click(x.getX() + x.getWidth() / 2.0, x.getY() + x.getHeight() / 2.0);
    }

    void clickWidget(AbstractWidget x) {
        click(x.getX() + x.getWidth() / 2.0, x.getY() + x.getHeight() / 2.0);
    }

    void key(int code) {
        in.pressKey(code);
    }

    /**
     * A key with modifiers as the window reports them; TestInput always reports none. Since 26.3 shortcuts such as Cmd+A
     * read SDL's keycode, which for letters is taken from the U.S. layout so the result does not depend on the layout
     * the system has on.
     */
    void keyMods(int code, int mods) {
        c.runOnClient(mc -> {
            try {
                Method press =
                        KeyboardHandler.class.getDeclaredMethod("keyPress", long.class, int.class, KeyEvent.class);
                press.setAccessible(true);
                long window = mc.getWindow().handle();
                // spotless:off
                //? if >=26.3 {
                int keycode = code >= InputConstants.KEY_A && code <= InputConstants.KEY_Z
                        ? 'a' + code - InputConstants.KEY_A
                        : org.lwjgl.sdl.SDLKeyboard.SDL_GetKeyFromScancode(code, (short) 0, false);
                KeyEvent event = new KeyEvent(code, keycode, mods);
                //?} else {
                /*KeyEvent event = new KeyEvent(code, 0, mods);
                *///?}
                // spotless:on
                press.invoke(mc.keyboardHandler, window, InputConstants.PRESS, event);
                press.invoke(mc.keyboardHandler, window, InputConstants.RELEASE, event);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
        c.waitTick();
    }

    /** The edit shortcut of the system: Cmd+key on macOS, Ctrl+key elsewhere, as text fields read it. */
    void cmd(int code) {
        keyMods(code, InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER);
    }

    void cmdShift(int code) {
        keyMods(code, InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER | InputConstants.MOD_SHIFT);
    }

    void pressMods(int mods) {
        c.runOnClient(mc -> {
            try {
                Method button =
                        MouseHandler.class.getDeclaredMethod("onButton", long.class, MouseButtonInfo.class, int.class);
                button.setAccessible(true);
                long window = mc.getWindow().handle();
                MouseButtonInfo info = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, mods);
                button.invoke(mc.mouseHandler, window, info, InputConstants.PRESS);
                button.invoke(mc.mouseHandler, window, info, InputConstants.RELEASE);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        });
        c.waitTick();
    }

    void clickMods(double x, double y, int mods) {
        at(x, y);
        pressMods(mods);
        pause();
    }

    void rowMods(int index, int mods) {
        Rect row = ui().areasWindow.rowRect(index);
        clickMods(row.x() + 40, row.y() + 9, mods);
    }

    void typeInto(EditBox field, String text) {
        cmd(InputConstants.KEY_A);
        in.typeChars(text);
        c.waitTick();
    }

    void shot(String name) {
        c.waitTick();
        c.takeScreenshot(name);
    }

    void selectRect(double x1, double y1, double x2, double y2) {
        click(x1, y1);
        at(x2, y2);
        click(x2, y2);
    }

    MapBridge.Frame frame() {
        return c.computeOnClient(mc -> ui().bridge.exactselection$frame());
    }

    List<WaypointAccess.Point> points() {
        return c.computeOnClient(mc -> ui().waypoints.all(ui().context).points());
    }

    double sx(long worldX) {
        return frame().screenX(worldX);
    }

    double sy(long worldZ) {
        return frame().screenY(worldZ);
    }

    int[] rect() {
        Rect r = ui().windows.dialogRect();
        return new int[] {r.x(), r.y(), r.width(), r.height()};
    }

    /** A click on the row of the area at {@code index} of the Areas window's list. */
    void row(int index) {
        click(ui().areasWindow.rowRect(index));
    }

    void click(Rect r) {
        click(r.x() + r.width() / 2.0, r.y() + r.height() / 2.0);
    }

    /** A click on the entry of the open drop-down at {@code index}. */
    void choose(int index) {
        check(ui().dropdown.isOpen(), "a list opened");
        click(ui().dropdown.choiceRect(index));
    }

    /** Holds the left button on a row and moves it to the tab of a group, taking a picture on the way. */
    void dragToTab(int row, String tab, String picture) {
        ExactSelectionController ui = ui();
        Rect from = ui.areasWindow.rowRect(row);
        Rect to = ui.areasWindow.tabRect(ui.areasWindow.tabs().indexOf(tab));
        at(from.x() + 40, from.y() + 9);
        in.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTick();
        at(to.x() + 15, to.y() + 40);
        c.waitTick();
        at(to.x() + 15, to.y() + 12);
        c.waitTicks(2);
        if (picture != null) shot(picture);
        in.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        pause();
    }

    /** Whether ES_SECTIONS, a comma-separated list of parts of section names, asks for one of these sections. */
    static boolean wanted(String... names) {
        String only = System.getenv("ES_SECTIONS");
        if (only == null || only.isBlank()) return true;
        for (String part : only.split(","))
            for (String name : names) if (!part.isBlank() && name.contains(part.strip())) return true;
        return false;
    }

    void section(String name, Step step) {
        // Every later section of the first scenario needs the tool this one turns on.
        if (!name.equals("tool on") && !wanted(name)) return;
        System.out.println("E2E: == " + name);
        // The sections expect changes to wait for Save; the one on the areas window switches lamps itself.
        c.runOnClient(mc -> ui().autosave.set(false, ModSettings.Field.values()));
        try {
            step.run();
        } catch (Throwable t) {
            check(false, name + " threw " + t);
            t.printStackTrace(System.out);
        }
        cleanup();
    }

    /** Back to the bare map with the tool on and nothing selected. */
    void cleanup() {
        for (int i = 0; i < 6 && ui().dialog != Dialog.NONE; i++) key(InputConstants.KEY_ESCAPE);
        c.runOnClient(mc -> {
            ExactSelectionController ui = ui();
            if (!ui.enabled()) return;
            ui.actionMenu.close();
            ui.rulerTool.setRulerMode(false);
            ui.polygonTool.discardDraft();
            ui.polygonTool.mode = false;
            ui.toasts.shown.clear();
            ui.reset();
        });
        c.waitTick();
        pause();
    }

    /** The open screen; it lives in Gui since 26.2. */
    static Screen screen(Minecraft mc) {
        // spotless:off
        //? if >=26.2 {
        return mc.gui.screen();
        //?} else {
        /*return mc.screen;
        *///?}
        // spotless:on
    }

    /** Waits until the world around the player is drawn; Fabric API renamed the world's context twice. */
    static void waitForChunks(TestSingleplayerContext world) {
        // spotless:off
        //? if >=26.2 {
        world.getConnection().waitForChunksRender();
        //?} else if >=26.1 {
        /*world.getClientLevel().waitForChunksRender();
        *///?} else {
        /*world.getClientWorld().waitForChunksRender();
        *///?}
        // spotless:on
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        c = context;
        in = c.getInput();
        if (!wanted(
                "tool on",
                "selection",
                "panel",
                "right-click menu and new area",
                "areas window",
                "groups",
                "transfer",
                "long list",
                "contour",
                "contour cancel",
                "ruler",
                "zone menu and snapping",
                "waypoints",
                "search",
                "windows and plate",
                "brush",
                "tutorial",
                "export",
                "close and reopen",
                "resize",
                "russian")) return;
        c.runOnClient(mc ->
                mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0));
        try (TestSingleplayerContext world = c.worldBuilder().create()) {
            waitForChunks(world);
            in.resizeWindow(1600, 900);
            c.runOnClient(mc -> {
                mc.options.guiScale().set(2);
                mc.resizeGui();
            });
            c.waitTicks(10);
            in.pressKey(ControlsRegister.keyOpenMap);
            c.waitForScreen(GuiMap.class);
            c.waitTicks(30);
            declineTutorial();
            section("tool on", this::toolOn);
            section("selection", this::selection);
            section("panel", this::panel);
            section("right-click menu and new area", this::menuAndNewArea);
            section("areas window", this::areasWindow);
            section("groups", this::groups);
            section("transfer", this::transfer);
            section("long list", this::longList);
            section("contour", this::contour);
            section("contour cancel", this::contourCancel);
            section("ruler", this::ruler);
            section("zone menu and snapping", this::zones);
            section("waypoints", this::waypoints);
            section("search", this::search);
            section("windows and plate", this::windowsAndPlate);
            section("brush", () -> brush(world));
            section("tutorial", () -> tutorial(world));
            section("export", this::export);
            section("export match", () -> photoMatch(world));
            section("close and reopen", this::reopen);
            section("resize", this::resize);
            section("russian", this::russian);
            in.resizeWindow(1600, 900);
        }
        System.out.println("E2E: RESULT passed=" + passed + " failed=" + failures.size());
        for (String failure : failures) System.out.println("E2E: FAILED: " + failure);
    }

    void toolOn() throws Exception {
        ExactSelectionController ui = ui();
        check(!ui.enabled(), "the tool starts off");
        press("toggle");
        check(ui.enabled(), "the toggle turns the tool on");
        check(
                w("areasButton").visible && w("undo").visible && w("polygonModeButton").visible,
                "the hotbar's buttons show");
        check(
                ui.hotbar.strip != null && !ui.field(ExactSelectionController.DialogField.WIDTH).visible,
                "the hints show and no coordinate fields do");
        shot("01_tool_on");
        key(InputConstants.KEY_N);
        check(ui.chunks, "N switches to chunks");
        shot("01b_chunks");
        selectRect(420, 120, 520, 220);
        SelectionBounds b = ui.state.bounds();
        check(
                b != null
                        && ui.state.phase() == Phase.SELECTED
                        && Math.floorMod(b.minX(), 16) == 0
                        && Math.floorMod(b.maxX() + 1, 16) == 0,
                "a selection in chunks snaps to chunks");
        shot("01c_chunk_selection");
        c.runOnClient(mc -> ui.reset());
        key(InputConstants.KEY_N);
        check(!ui.chunks, "N switches back to blocks");
    }

    /** Exact numbers on the map: opened by a double click on a size, typed, stepped and dragged. */
    void exactNumbers() throws Exception {
        ExactSelectionController ui = ui();
        SelectionBounds b = ui.state.bounds();
        double top = sy(b.minZ()) - 14, middle = (sx(b.minX()) + sx(b.maxX() + 1L)) / 2;
        doubleClick(middle, top);
        check(ui.dialog == Dialog.EXACT, "a double click on the width opens the exact numbers");
        check(b.equals(ui.state.bounds()), "the clicks on the label start no selection");
        shot("04b_exact");
        EditBox width = ui.field(ExactSelectionController.DialogField.WIDTH);
        clickWidget(width);
        cmd(InputConstants.KEY_A);
        in.typeChars("40");
        key(InputConstants.KEY_RETURN);
        check(ui.state.bounds().width() == 40 && ui.state.bounds().minX() == b.minX(), "Enter applies the width");
        EditBox corner = ui.field(ExactSelectionController.DialogField.CORNER_B);
        clickWidget(corner);
        cmd(InputConstants.KEY_A);
        in.typeChars("nonsense");
        key(InputConstants.KEY_RETURN);
        check(ui.state.bounds().width() == 40, "a refused corner leaves the frame");
        shot("04c_refused");
        click(ui.exactNumbers.anchorCell(0));
        clickWidget(ui.exactNumbers.moveRight);
        check(ui.state.bounds().minX() == b.minX() + 1, "an arrow on the map moves by the step");
        Rect numbers = ui.windows.dialogRect();
        click(numbers.x() + 20, ui.exactNumbers.centerCreate.getY() + 9);
        check(
                c.computeOnClient(mc -> mc.keyboardHandler.getClipboard()).split(" ").length == 2,
                "a click on the line with the center copies it");
        key(InputConstants.KEY_ESCAPE);
        cmd(InputConstants.KEY_Z);
        cmd(InputConstants.KEY_Z);
        check(b.equals(ui.state.bounds()), "undo takes both changes back");
    }

    void selection() throws Exception {
        ExactSelectionController ui = ui();
        click(400, 120);
        check(ui.state.phase() == Phase.PREVIEW, "the first click starts a selection");
        SelectionBounds first = ui.state.bounds();
        at(560, 300);
        c.waitTicks(2);
        SelectionBounds hover = ui.state.bounds();
        check(hover.x2() != first.x2() && hover.z2() != first.z2(), "the second corner follows the pointer");
        shot("02_preview");
        key(InputConstants.KEY_ESCAPE);
        check(ui.state.phase() == Phase.READY && ui.state.bounds() == null, "Esc drops the preview");
        selectRect(400, 120, 560, 300);
        check(ui.state.phase() == Phase.SELECTED, "the second click finishes it");
        shot("03_selected");
        SelectionBounds done = ui.state.bounds();
        cmd(InputConstants.KEY_Z);
        check(ui.state.bounds() == null, "Cmd+Z undoes the selection");
        cmdShift(InputConstants.KEY_Z);
        check(done.equals(ui.state.bounds()), "Cmd+Shift+Z brings it back");
        cmd(InputConstants.KEY_Z);
        cmd(InputConstants.KEY_Y);
        check(done.equals(ui.state.bounds()), "Cmd+Y brings it back");

        double right = sx(done.maxX() + 1L), bottom = sy(done.maxZ() + 1L);
        drag(right, bottom, right + 40, bottom + 24);
        SelectionBounds resized = ui.state.bounds();
        check(
                resized.maxX() > done.maxX() && resized.maxZ() > done.maxZ() && resized.minX() == done.minX(),
                "the corner handle resizes");
        check(ui.gesture == null, "the resize gesture ended");
        double cx = (sx(resized.minX()) + sx(resized.maxX() + 1L)) / 2,
                cy = (sy(resized.minZ()) + sy(resized.maxZ() + 1L)) / 2;
        drag(cx, cy, cx + 30, cy + 16);
        SelectionBounds moved = ui.state.bounds();
        check(
                moved.minX() > resized.minX() && moved.width() == resized.width() && moved.length() == resized.length(),
                "a drag inside moves it");
        at(cx + 30, cy + 16);
        in.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTick();
        at(cx + 31, cy + 16);
        in.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTick();
        pause();
        check(moved.equals(ui.state.bounds()), "a one-pixel jitter stays a click");
        cmd(InputConstants.KEY_Z);
        check(resized.equals(ui.state.bounds()), "undo takes back the move");
        cmdShift(InputConstants.KEY_Z);
        check(moved.equals(ui.state.bounds()), "redo repeats the move");
        shot("03b_moved");
    }

    void panel() throws Exception {
        ExactSelectionController ui = ui();
        selectRect(400, 120, 560, 300);
        SelectionBounds b = ui.state.bounds();
        shot("04_tooltip");
        Rect line = ui.selectionTip.rowRect("tip_corner_a");
        check(line != null, "the tooltip lists corner A");
        click(line.x() + line.width() / 2.0, line.y() + 5);
        check(
                (b.x1() + " " + b.z1()).equals(c.computeOnClient(mc -> mc.keyboardHandler.getClipboard())),
                "a click on a line copies its value");
        check(b.equals(ui.state.bounds()), "the tooltip keeps the click from the map");
        shot("05_copied");
        exactNumbers();
        key(InputConstants.KEY_2);
        check(ui.polygonTool.mode, "2 picks the contour");
        key(InputConstants.KEY_3);
        check(ui.rulerTool.mode && !ui.polygonTool.mode, "3 picks the ruler");
        key(InputConstants.KEY_1);
        check(!ui.rulerTool.mode && !ui.polygonTool.mode, "1 goes back to the frame");
        key(InputConstants.KEY_4);
        check(ui.dialog == Dialog.AREAS, "4 opens Areas");
        key(InputConstants.KEY_ESCAPE);
        boolean snapping = ui.uiState.snap;
        clickWidget(ui.hotbar.snapButton);
        check(ui.uiState.snap != snapping, "the magnet switches snapping");
        clickWidget(ui.hotbar.snapButton);
        c.runOnClient(mc -> ui.focus(null));
        key(InputConstants.KEY_TAB);
        Object one = ui.screen.getFocused();
        check(one instanceof AbstractWidget a && a.visible && a.active, "Tab focuses a visible widget");
        key(InputConstants.KEY_TAB);
        Object two = ui.screen.getFocused();
        check(two instanceof AbstractWidget a && a.visible && a.active && two != one, "Tab moves on");
        keyMods(InputConstants.KEY_TAB, InputConstants.MOD_SHIFT);
        check(ui.screen.getFocused() == one, "Shift+Tab moves back");
        c.runOnClient(mc -> ui.focus(null));
        key(InputConstants.KEY_ESCAPE);
        check(ui.state.bounds() == null, "Esc drops the selection");
        cmd(InputConstants.KEY_Z);
        check(b.equals(ui.state.bounds()), "undo brings a cleared selection back");
        key(InputConstants.KEY_RETURN);
        check(ui.dialog == Dialog.AREA_NAME, "Enter saves a finished selection");
        key(InputConstants.KEY_ESCAPE);
    }

    void menuAndNewArea() throws Exception {
        ExactSelectionController ui = ui();
        selectRect(400, 120, 560, 300);
        SelectionBounds b = ui.state.bounds();
        rightClick(480, 210);
        check(ui.actionMenu.open && w("menuSave").visible, "a right click opens the menu");
        check(
                w("menuPlace").visible && w("menuPicture").visible && w("menuCenter").visible,
                "the menu lists the actions");
        shot("06_menu");
        key(InputConstants.KEY_ESCAPE);
        rightClick(480, 210);
        key(InputConstants.KEY_DOWN);
        key(InputConstants.KEY_DOWN);
        c.waitTicks(2);
        shot("06b_menu_keys");
        key(InputConstants.KEY_RETURN);
        check(ui.dialog == Dialog.EXACT, "the arrows light a row and Enter runs it: " + ui.dialog);
        key(InputConstants.KEY_ESCAPE);
        rightClick(480, 210);
        key(InputConstants.KEY_4);
        pause();
        check(ui.dialog == Dialog.AREAS && !ui.actionMenu.open, "a digit is the hotbar's and closes the menu");
        key(InputConstants.KEY_ESCAPE);
        rightClick(480, 210);
        key(InputConstants.KEY_ESCAPE);
        check(!ui.actionMenu.open && b.equals(ui.state.bounds()), "Esc closes only the menu");
        check(!w("menuSave").visible, "the menu's rows went away with it");
        rightClick(480, 210);
        click(750, 400);
        check(!ui.actionMenu.open && b.equals(ui.state.bounds()), "a click elsewhere closes only the menu");
        rightClick(480, 210);
        in.scroll(1);
        c.waitTicks(40);
        check(!ui.actionMenu.open, "zooming closes the menu");
        // The zoom moved the map: find the selection again.
        rightClick((sx(b.minX()) + sx(b.maxX() + 1L)) / 2, (sy(b.minZ()) + sy(b.maxZ() + 1L)) / 2);
        press("menuPlace");
        check(
                ui.dialog == Dialog.EXACT
                        && ui.screen.getFocused() == ui.field(ExactSelectionController.DialogField.WIDTH),
                "Size and position opens the exact numbers on the width");
        shot("06b_size");
        // With no field focused the arrows move the selection.
        c.runOnClient(mc -> ui.focus(null));
        for (int i = 0; i < 7; i++) key(InputConstants.KEY_RIGHT);
        check(ui.state.bounds().minX() == b.minX() + 7, "the arrow keys move the selection");
        key(InputConstants.KEY_ESCAPE);
        check(ui.dialog == Dialog.NONE, "Esc closes them");
        rightClick((sx(b.minX() + 7L) + sx(b.maxX() + 8L)) / 2, (sy(b.minZ()) + sy(b.maxZ() + 1L)) / 2);
        press("menuSave");
        check(ui.dialog == Dialog.AREA_NAME, "Save opens the name window");
        EditBox name = ui.field(ExactSelectionController.DialogField.NEW_AREA);
        check(name.visible && ui.screen.getFocused() == name, "the name field is shown and focused");
        shot("07_new_area");
        Rect window = ui.windows.dialogRect();
        click(ColorPick.dyeRect(window.x() + 8, window.y() + 79, 5));
        check(ui.newAreaWindow.newAreaColor == AreaPalette.COLORS[5], "a dye picks the color");
        check(ui.dialog == Dialog.AREA_NAME, "a dye keeps the window open");
        // A third along the hue bar and the top right of the square: a color of one's own, at once on the map.
        click(window.x() + 10 + 71, window.y() + 199);
        click(window.x() + 222, window.y() + 125);
        check(ui.newAreaWindow.newAreaColor != AreaPalette.COLORS[5], "the square picks any color");
        click(window.x() + 129, window.y() + window.height() - 49);
        check(ui.newAreaWindow.newAreaOpacity == 50, "the slider sets the fill");
        shot("07a_own_color");
        click(ColorPick.dyeRect(window.x() + 8, window.y() + 79, 5));
        press("newAreaGroup");
        check(ui.dropdown.isOpen(), "the group list opens");
        key(InputConstants.KEY_ESCAPE);
        clickWidget(name);
        cmd(InputConstants.KEY_A);
        key(InputConstants.KEY_BACKSPACE);
        check(!w("modalApply").active, "an empty name cannot be saved");
        shot("07b_empty_name");
        in.typeChars("Alpha");
        c.waitTick();
        check(w("modalApply").active, "typing a name enables Create");
        key(InputConstants.KEY_RETURN);
        check(
                ui.dialog == Dialog.NONE
                        && ui.areas().size() == 1
                        && ui.areas().get(0).name().equals("Alpha"),
                "Enter saves the area");
        check(ui.areas().get(0).color() == AreaPalette.COLORS[5], "the area has the chosen color");
        check(ui.state.bounds() == null, "saving clears the selection");
        shot("08_saved");
    }

    void areasWindow() throws Exception {
        ExactSelectionController ui = ui();
        press("areasButton");
        check(ui.dialog == Dialog.AREAS, "the chest opens Areas");
        check(w("areaSearch").visible && w("saveSelectionButton").visible, "the window's widgets show");
        check(!w("editShapeButton").visible, "nothing is checked at first");
        shot("09_areas");
        row(0);
        check(
                ui.areasWindow.selectedAreaIds.size() == 1 && w("editShapeButton").active && w("deleteButton").active,
                "a row click checks the area");
        shot("10_area_row");
        EditBox name = ui.field(ExactSelectionController.DialogField.AREA_NAME);
        clickWidget(name);
        check(ui.screen.getFocused() == name, "a click focuses the name");
        typeInto(name, "Renamed");
        key(InputConstants.KEY_RETURN);
        check(ui.areas().get(0).name().equals("Renamed"), "Enter saves the new name");
        Rect window = ui.windows.dialogRect();
        Rect dye = ColorPick.dyeRect(window.x() + 8, ui.areasWindow.dyesTop(window), 9);
        rightClick(dye.x() + 9, dye.y() + 9);
        check(ui.colorPick.isOpen(), "a right click on a dye opens the own color popup");
        shot("11_color");
        key(InputConstants.KEY_ESCAPE);
        check(!ui.colorPick.isOpen() && ui.dialog == Dialog.AREAS, "Esc closes the popup alone");
        click(dye);
        check(w("areaSaveChanges").visible && w("areaSaveChanges").active, "changes wait for Save");
        Rect track = ui.areasWindow.sliderTrack(ui.windows.dialogRect());
        click(track.x() + track.width() / 2.0, track.y() + 7);
        shot("12_pending");
        press("areaSaveChanges");
        check(ui.areas().get(0).color() == AreaPalette.COLORS[9], "Save writes the color");
        check(
                ui.areas().get(0).opacity() == 50,
                "Save writes the fill: " + ui.areas().get(0).opacity());
        click(ui.areasWindow.shapeRect());
        check(ui.dropdown.isOpen(), "the picture offers the values to copy");
        shot("12b_copy");
        key(InputConstants.KEY_ESCAPE);
        at(ui.areasWindow.shapeRect().x() + 30, ui.areasWindow.shapeRect().y() + 30);
        c.waitTicks(2);
        shot("12c_details");
        press("settingsButton");
        check(ui.dialog == Dialog.SETTINGS && w("autosaveNames").visible, "the lever opens the settings");
        shot("13_settings");
        press("autosaveNames");
        press("roundUp");
        press("autosaveNames");
        press("roundDown");
        press("keyRuler");
        key(InputConstants.KEY_J);
        check(ToolKeys.RULER.saveString().equals("key.keyboard.r"), "a key that the tool already uses is refused");
        press("keyRuler");
        key(InputConstants.KEY_H);
        check(ToolKeys.RULER.saveString().equals("key.keyboard.h"), "a free key is taken");
        shot("13b_settings_key");
        press("keyRuler");
        key(InputConstants.KEY_R);
        check(ToolKeys.RULER.saveString().equals("key.keyboard.r"), "and given back");
        press("areaMapVisibility");
        check(!ui.areaStore.state().showOnMap(), "the Map lamp turns the overlay off");
        press("areaMapVisibility");
        check(ui.areaStore.state().showOnMap(), "and on");
        press("areaNames");
        check(!ui.areaStore.state().showNames(), "the Names lamp works");
        press("areaNames");
        press("areaMinimapVisibility");
        boolean minimap = ui.areaStore.state().showOnMinimap();
        press("areaMinimapVisibility");
        check(ui.areaStore.state().showOnMinimap() != minimap, "the Minimap lamp works");
        key(InputConstants.KEY_ESCAPE);
        check(ui.dialog == Dialog.NONE, "Esc closes the settings");
        press("areasButton");
        row(0);
        click(ui.areasWindow.eyeRect(0));
        check(!ui.areas().get(0).visible(), "the eye hides the area");
        cmd(InputConstants.KEY_Z);
        check(ui.areas().get(0).visible(), "undo brings it back");
        cmdShift(InputConstants.KEY_Z);
        check(!ui.areas().get(0).visible(), "redo repeats it");
        click(ui.areasWindow.eyeRect(0));
        check(ui.areas().get(0).visible(), "the eye shows it again");
        press("deleteButton");
        check(ui.areas().isEmpty() && !ui.toasts.shown.isEmpty(), "Delete removes at once and offers Undo");
        shot("15_empty");
        cmd(InputConstants.KEY_Z);
        check(ui.areas().size() == 1, "Cmd+Z restores the deleted area");
        EditBox search = ui.areasWindow.areaSearch;
        clickWidget(search);
        in.typeChars("zzz");
        c.waitTick();
        check(ui.areasWindow.displayedAreas().isEmpty(), "the search filters the list");
        shot("16_search");
        cmd(InputConstants.KEY_A);
        key(InputConstants.KEY_BACKSPACE);
        check(ui.areasWindow.displayedAreas().size() == 1, "clearing the search brings it back");
        press("areaSortButton");
        shot("16b_order");
        choose(1);
        check(ui.areasWindow.areaSort.ordinal() == 1, "the order is chosen from the list");
        press("areaSortButton");
        choose(0);
        c.runOnClient(mc -> ui.focus(null));
        // Plain double click shows the area on the map.
        row(0);
        ui.areasWindow.selectedAreaIds.clear();
        c.waitTicks(12);
        Rect first = ui.areasWindow.rowRect(0);
        at(first.x() + 40, first.y() + 9);
        in.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTick();
        in.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        c.waitTicks(3);
        check(ui.dialog == Dialog.NONE, "a double click on a row closes the window to show the area");
        shot("17_shown");
        c.waitTicks(20);
        press("areasButton");
        row(0);
        press("editShapeButton");
        check(
                ui.dialog == Dialog.NONE && ui.state.source() != null && ui.state.bounds() != null,
                "Edit loads the area");
        shot("18_editing");
    }

    void groups() throws Exception {
        ExactSelectionController ui = ui();
        press("areasButton");
        row(0);
        press("newGroupTab");
        check(ui.dialog == Dialog.GROUP && ui.groups().isEmpty(), "\"+\" opens a draft of a group");
        shot("19_group_draft");
        key(InputConstants.KEY_ESCAPE);
        check(ui.dialog == Dialog.AREAS && ui.groups().isEmpty(), "cancelling it changes nothing");
        press("newGroupTab");
        EditBox name = ui.field(ExactSelectionController.DialogField.GROUP_NAME);
        check(name.visible && ui.screen.getFocused() == name, "the group's name is focused");
        shot("20_groups");
        in.typeChars("Town");
        c.waitTick();
        key(InputConstants.KEY_RETURN);
        check(
                ui.dialog == Dialog.AREAS
                        && ui.groups().size() == 1
                        && ui.groups().get(0).name().equals("Town"),
                "typing replaces the name and Enter saves the group");
        check(ui.areasWindow.tab.equals(ui.groups().get(0).id()), "and opens its tab");
        shot("20b_group_made");
        press("editGroupButton");
        check(ui.dialog == Dialog.GROUP, "the tab's button opens the group");
        clickWidget(name);
        typeInto(name, "City");
        shot("21_group_name");
        click(ui.groupsWindow.iconRect(2));
        check(ui.groups().get(0).icon().equals("piston"), "a click on a picture takes it");
        press("groupVisibility");
        check(!ui.groups().get(0).visible(), "the lamp hides the group on the map");
        press("groupMinimapVisibility");
        check(!ui.groups().get(0).minimap(), "and on the minimap");
        shot("22_group_hidden");
        press("groupVisibility");
        press("groupMinimapVisibility");
        check(ui.groups().get(0).visible() && ui.groups().get(0).minimap(), "both switch back on");
        key(InputConstants.KEY_ESCAPE);
        check(ui.dialog == Dialog.AREAS, "Esc returns to Areas");
        check(ui.groups().get(0).name().equals("City"), "leaving the window saved the typed name");
        click(ui.areasWindow.tabRect(0));
        press("groupAssign");
        Rect feather = ui.dropdown.editRect(0);
        at(feather.x() + 9, feather.y() + 9);
        c.waitTicks(3);
        shot("23b_feather");
        click(feather);
        check(ui.dialog == Dialog.GROUP, "the feather in the list opens the group");
        key(InputConstants.KEY_ESCAPE);
        press("groupAssign");
        shot("23_assign");
        choose(0);
        press("areaSaveChanges");
        check(ui.groups().get(0).id().equals(ui.areas().get(0).groupId()), "the area joined the group");
        shot("24_grouped");
        dragToTab(0, AreasWindow.UNGROUPED, "24b_drag_out");
        check(ui.areas().get(0).groupId() == null, "dragging onto the tab without a group takes the area out");
        dragToTab(0, ui.groups().get(0).id(), "24c_drag_in");
        check(ui.groups().get(0).id().equals(ui.areas().get(0).groupId()), "dragging onto a group's tab adds it");
        dragToTab(0, AreasWindow.NEW_GROUP, null);
        check(ui.dialog == Dialog.GROUP && ui.groups().size() == 1, "dragging onto \"+\" opens a draft");
        shot("24c_draft_areas");
        key(InputConstants.KEY_ESCAPE);
        click(ui.areasWindow.tabRect(1));
        check(ui.areasWindow.displayedAreas().size() == 1, "the group's tab lists its area");
        shot("24d_group_tab");
        click(ui.areasWindow.tabRect(0));
        Rect tab = ui.areasWindow.tabRect(1);
        rightClick(tab.x() + 15, tab.y() + 12);
        check(ui.dialog == Dialog.GROUP, "a right click on the tab opens the group's window");
        press("groupExport");
        check(fileToast(ui), "exporting the group reports it");
        shot("25_group_file");
        press("groupDelete");
        check(
                ui.dialog == Dialog.AREAS
                        && ui.groups().isEmpty()
                        && ui.areas().get(0).groupId() == null,
                "Delete removes the group, not the area");
        cmd(InputConstants.KEY_Z);
        check(ui.groups().size() == 1, "undo restores the group");
        c.runOnClient(mc -> ui.toasts.shown.clear());
    }

    void transfer() throws Exception {
        ExactSelectionController ui = ui();
        press("areasButton");
        row(0);
        press("areaImport");
        press("exportEverything");
        check(fileToast(ui), "exporting areas reports it");
        shot("26_area_file");
        check(ui.dialog == Dialog.IMPORT, "Import opens");
        shot("27_import");
        // The window is docked: the wheel and the right button still work on the map beside it.
        double wide = sx(100) - sx(0);
        at(600, 200);
        in.scroll(1);
        c.waitTicks(40);
        check(sx(100) - sx(0) > wide, "the wheel zooms the map beside the window");
        double origin = sx(0);
        at(600, 200);
        in.holdMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        c.waitTick();
        at(650, 200);
        c.waitTicks(2);
        in.releaseMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        c.waitTick();
        pause();
        check(sx(0) > origin + 20, "the right button moves the map beside the window");
        check(ui.dialog == Dialog.IMPORT && !ui.actionMenu.open, "the window stays open");
        shot("27b_map_moved");
        at(600, 200);
        in.scroll(-1);
        c.waitTicks(40);
        // The file just written holds what is already here; with the areas gone it has them all to add.
        int areasBefore = ui.areas().size();
        check(!ui.transferWindow.importAdd.active, "a file of areas that are all here adds nothing");
        key(InputConstants.KEY_ESCAPE);
        cmd(InputConstants.KEY_A);
        key(InputConstants.KEY_DELETE);
        check(ui.areas().isEmpty(), "the areas are gone");
        press("emptyImport");
        c.waitFor(mc -> ui.transferWindow.chosenFile() != null, 200);
        c.waitTick();
        check(ui.transferWindow.importAdd.active, "they can be added back");
        shot("27c_import_new");
        press("importAdd");
        c.waitTick();
        shot("28_imported");
        check(ui.areas().size() == areasBefore, "importing brings the areas back: " + ui.message);
        check(ui.dialog == Dialog.AREAS, "back to Areas");
        c.runOnClient(mc -> ui.toasts.shown.clear());
    }

    void longList() throws Exception {
        ExactSelectionController ui = ui();
        c.runOnClient(mc -> {
            List<SavedAreaStore.Area> areas = new ArrayList<>(ui.areas());
            for (int i = 0; i < 40; i++)
                areas.add(SavedAreaStore.create(
                        "Zone " + i,
                        new SelectionBounds(1000 + i * 20, 1000, 1010 + i * 20, 1010),
                        0x336699,
                        25,
                        null));
            ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, ui.groups()), "area_save");
        });
        press("areasButton");
        at(rect()[0] + 60, rect()[1] + 100);
        in.scroll(-1);
        c.waitTick();
        check(ui.areasWindow.areaScroll == 1, "the wheel scrolls the list");
        in.scroll(1);
        c.waitTick();
        in.scroll(1);
        c.waitTick();
        check(ui.areasWindow.areaScroll == 0, "the list stops at the top");
        for (int i = 0; i < 60; i++) {
            in.scroll(-1);
        }
        c.waitTick();
        int end = ui.areasWindow.areaScroll;
        check(
                end == ui.areasWindow.displayedAreas().size() - ui.areasWindow.rows(),
                "the list stops at the end: " + end);
        shot("29_long_list");
        for (int i = 0; i < 60; i++) {
            in.scroll(1);
        }
        c.waitTick();
        press("areaSelectAll");
        check(ui.areasWindow.selectedAreaIds.size() == ui.areas().size(), "All checks every area");
        press("areaClearSelection");
        check(ui.areasWindow.selectedAreaIds.isEmpty(), "None clears them");
        row(0);
        rowMods(4, InputConstants.MOD_SHIFT);
        check(ui.areasWindow.selectedAreaIds.size() == 5, "Shift+click checks a range");
        rowMods(2, InputConstants.MOD_SUPER);
        check(ui.areasWindow.selectedAreaIds.size() == 4, "Cmd+click unchecks one");
        shot("30_range");
        press("deleteButton");
        check(
                ui.areas().size() == 37,
                "Delete removes the checked ones: " + ui.areas().size());
        cmd(InputConstants.KEY_Z);
        check(ui.areas().size() == 41, "undo restores them all: " + ui.areas().size());
        key(InputConstants.KEY_ESCAPE);
        c.runOnClient(mc -> {
            List<SavedAreaStore.Area> keep = ui.areas().stream()
                    .filter(a -> !a.name().startsWith("Zone "))
                    .toList();
            ui.areaEdits.changeAreas(ui.areaEdits.areaState(keep, ui.groups()), "area_delete");
        });
        check(ui.areas().size() == 1, "test zones removed");
    }

    void contour() throws Exception {
        ExactSelectionController ui = ui();
        key(InputConstants.KEY_O);
        check(ui.polygonTool.mode, "O turns the Polygon tool on");
        shot("31_polygon_on");
        click(400, 100);
        click(560, 110);
        click(600, 260);
        click(420, 280);
        check(ui.polygonTool.draft.size() == 4, "four clicks make four vertices");
        at(500, 340);
        c.waitTick();
        shot("32_contour");
        cmd(InputConstants.KEY_Z);
        check(ui.polygonTool.draft.size() == 3, "Cmd+Z takes back a vertex");
        cmdShift(InputConstants.KEY_Z);
        check(ui.polygonTool.draft.size() == 4, "Cmd+Shift+Z returns it");
        key(InputConstants.KEY_BACKSPACE);
        check(ui.polygonTool.draft.size() == 3, "Backspace removes the last vertex");
        click(420, 280);
        check(ui.polygonTool.draft.size() == 4, "a click adds it again");
        double midX = (sx(ui.polygonTool.draft.get(0).x())
                        + sx(ui.polygonTool.draft.get(1).x()))
                / 2;
        double midZ = (sy(ui.polygonTool.draft.get(0).z())
                        + sy(ui.polygonTool.draft.get(1).z()))
                / 2;
        click(midX, midZ);
        check(ui.polygonTool.draft.size() == 4, "a click on a side only shows the controls");
        doubleClick(midX, midZ);
        check(ui.polygonTool.draft.size() == 5, "a double click on a side adds a vertex");
        GridPoint third = ui.polygonTool.draft.get(3);
        drag(sx(third.x()), sy(third.z()), sx(third.x()) + 20, sy(third.z()) + 20);
        check(
                !ui.polygonTool.draft.get(3).equals(third) && ui.polygonTool.draft.size() == 5,
                "dragging moves a vertex");
        cmd(InputConstants.KEY_Z);
        check(ui.polygonTool.draft.get(3).equals(third), "undo returns the vertex");
        shot("33_contour_edited");
        GridPoint start = ui.polygonTool.draft.get(0);
        click(sx(start.x()), sy(start.z()));
        check(
                ui.state.geometry() instanceof PolygonGeometry
                        && ui.state.phase() == Phase.SELECTED
                        && ui.polygonTool.draft.isEmpty(),
                "a click on the first vertex closes the contour");
        shot("34_polygon");
        int vertices = ui.state.geometry().vertices().size();
        GridPoint a = ui.state.geometry().vertices().get(0),
                b = ui.state.geometry().vertices().get(1);
        doubleClick((sx(a.x()) + sx(b.x())) / 2, (sy(a.z()) + sy(b.z())) / 2);
        check(
                ui.state.geometry().vertices().size() == vertices + 1,
                "a double click on a side of the polygon adds a vertex");
        GridPoint added = ui.state.geometry().vertices().get(1);
        at(sx(added.x()), sy(added.z()));
        pressMods(InputConstants.MOD_SUPER);
        pressMods(InputConstants.MOD_SUPER);
        pause();
        check(ui.state.geometry().vertices().size() == vertices, "Cmd + double click deletes a vertex");
        key(InputConstants.KEY_ESCAPE);
        check(!ui.polygonTool.mode || ui.state.geometry() != null, "Esc steps back");
        if (ui.polygonTool.mode) key(InputConstants.KEY_O);
        check(!ui.polygonTool.mode, "the Polygon tool is off");
        if (ui.state.geometry() == null) {
            cmd(InputConstants.KEY_Z);
        }
        check(
                ui.state.geometry() instanceof PolygonGeometry,
                "the polygon is still there or back: " + ui.state.geometry());
        AreaGeometry shape = ui.state.geometry();
        rightClick(500, 190);
        check(ui.actionMenu.open, "a right click on the polygon opens the menu");
        shot("35_polygon_menu");
        press("menuSave");
        EditBox name = ui.field(ExactSelectionController.DialogField.NEW_AREA);
        typeInto(name, "Poly");
        key(InputConstants.KEY_RETURN);
        check(
                ui.areas().stream()
                        .anyMatch(area ->
                                area.name().equals("Poly") && area.geometry().equals(shape)),
                "the polygon is saved as an area");
        shot("36_polygon_saved");
    }

    void contourCancel() throws Exception {
        ExactSelectionController ui = ui();
        key(InputConstants.KEY_O);
        click(600, 300);
        click(700, 300);
        click(700, 400);
        key(InputConstants.KEY_ESCAPE);
        check(!ui.polygonTool.mode && ui.polygonTool.draft.isEmpty(), "Esc leaves the Polygon tool");
        cmd(InputConstants.KEY_Z);
        check(ui.polygonTool.mode && ui.polygonTool.draft.size() == 3, "undo brings the dropped contour back");
        shot("37_contour_back");
        key(InputConstants.KEY_RETURN);
        check(ui.state.geometry() instanceof PolygonGeometry, "Enter closes the contour");
    }

    void ruler() throws Exception {
        ExactSelectionController ui = ui();
        key(InputConstants.KEY_R);
        check(ui.rulerTool.mode, "R turns the ruler on");
        shot("38_ruler_on");
        click(600, 60);
        check(ui.rulerTool.pointA != null && ui.rulerTool.pointB == null, "the first click sets A");
        at(700, 120);
        c.waitTick();
        shot("39_ruler_following");
        click(700, 120);
        check(ui.rulerTool.pointB != null, "the second click sets B");
        check(ui.hotbar.canSave(), "a measured line can be saved");
        clickMods(740, 200, InputConstants.MOD_SUPER);
        shot("40_route");
        GridPoint end = ui.rulerTool.pointB;
        key(InputConstants.KEY_BACKSPACE);
        check(!end.equals(ui.rulerTool.pointB), "Backspace takes back a route point");
        clickMods(740, 200, InputConstants.MOD_SUPER);
        key(InputConstants.KEY_RETURN);
        check(ui.dialog == Dialog.AREA_NAME && ui.newAreaWindow.routeToSave != null, "Save names the route");
        check(ui.windows.dialogRect().height() % 90 == 88, "a route has no fill row");
        shot("41_route_name");
        key(InputConstants.KEY_RETURN);
        check(ui.areas().stream().anyMatch(a -> !a.geometry().closed()), "the route is saved");
        check(ui.rulerTool.mode && ui.rulerTool.pointA == null, "the ruler is clear for the next one");
        shot("42_route_saved");
        click(600, 300);
        key(InputConstants.KEY_ESCAPE);
        check(ui.rulerTool.mode && ui.rulerTool.pointA == null, "Esc clears the measurement first");
        key(InputConstants.KEY_ESCAPE);
        check(!ui.rulerTool.mode, "Esc then leaves the ruler");
    }

    void zones() throws Exception {
        ExactSelectionController ui = ui();
        SavedAreaStore.Area poly = ui.areas().stream()
                .filter(a -> a.name().equals("Poly"))
                .findFirst()
                .orElseThrow();
        GridPoint vertex = poly.geometry().vertices().get(0);
        at(sx(vertex.x()) + 40, sy(vertex.z()) - 2);
        at(
                (sx(poly.bounds().minX()) + sx(poly.bounds().maxX())) / 2,
                (sy(poly.bounds().minZ()) + sy(poly.bounds().maxZ())) / 2);
        c.waitTick();
        shot("43_zone_hover_tool_on");
        double px = (sx(poly.bounds().minX()) + sx(poly.bounds().maxX())) / 2,
                py = (sy(poly.bounds().minZ()) + sy(poly.bounds().maxZ())) / 2;
        rightClick(px, py);
        check(ui.actionMenu.open && w("menuBorders").visible, "a right click on a zone opens its menu");
        shot("44_zone_menu");
        press("menuHide");
        check(!ui.areasWindow.area(poly.id()).visible(), "Hide hides the zone");
        cmd(InputConstants.KEY_Z);
        check(ui.areasWindow.area(poly.id()).visible(), "undo shows it again");
        key(InputConstants.KEY_O);
        click(sx(vertex.x()) + 1, sy(vertex.z()) + 1);
        check(
                ui.polygonTool.draft.size() == 1 && ui.polygonTool.draft.get(0).equals(vertex),
                "a vertex snaps to a zone's vertex");
        shot("45_snapped");
        cmd(InputConstants.KEY_Z);
        clickMods(sx(vertex.x()) + 2, sy(vertex.z()) + 2, InputConstants.MOD_ALT);
        check(
                ui.polygonTool.draft.size() == 1 && !ui.polygonTool.draft.get(0).equals(vertex),
                "Alt turns snapping off");
        key(InputConstants.KEY_ESCAPE);
        click(px, py);
        check(ui.state.phase() == Phase.PREVIEW, "a press on a zone starts a selection");
        key(InputConstants.KEY_ESCAPE);
        rightClick(px, py);
        press("menuBorders");
        check(
                ui.state.source() != null && poly.geometry().equals(ui.state.geometry()),
                "Edit from the menu loads the zone");
        shot("46_zone_edit");
    }

    void waypoints() throws Exception {
        ExactSelectionController ui = ui();
        check(ui.waypoints != null, "the Minimap bridge loaded");
        check(points() != null, "the real Minimap answers");
        int before = points().size();
        selectRect(600, 280, 720, 400);
        double cx = 660, cy = 340;
        rightClick(cx, cy);
        press("menuCenter");
        check(ui.dialog == Dialog.NONE && points().size() == before + 1, "the menu makes a real waypoint at once");
        shot("48_created");
        cmd(InputConstants.KEY_Z);
        check(points().size() == before, "undo removes it (removeCreated)");
        cmdShift(InputConstants.KEY_Z);
        check(points().size() == before + 1, "redo creates it again (recreate)");
        c.runOnClient(mc -> ui.updateSelection());
        c.waitTick();
        shot("49_points_button");
        press("pointsButton");
        check(ui.dialog == Dialog.WAYPOINTS, "the waypoint window opens");
        check(ui.waypointsWindow.chosenPoints.isEmpty(), "the slot opens the whole set, nothing chosen");
        key(InputConstants.KEY_ESCAPE);
        rightClick(cx, cy);
        press("menuWaypoints");
        check(
                ui.waypointsWindow.chosenPoints.size() == 1 && w("pointDelete").active,
                "from the menu a waypoint in the selection opens chosen");
        shot("50_points");
        WaypointsWindow window = ui.waypointsWindow;
        cmd(InputConstants.KEY_A);
        check(window.chosenPoints.size() == window.filteredPoints().size(), "Ctrl+A chooses the list");
        click(window.rowRect(0));
        check(window.chosenPoints.size() == 1, "a click chooses its row alone");
        press("pointRename");
        EditBox rename = ui.field(ExactSelectionController.DialogField.RENAME);
        check(rename.visible && ui.screen.getFocused() == rename, "Name opens its field in the row of the buttons");
        shot("50b_renaming");
        cmd(InputConstants.KEY_A);
        in.typeChars("Renamed point");
        key(InputConstants.KEY_RETURN);
        check(points().stream().anyMatch(p -> p.name().equals("Renamed point")), "Enter renames the real waypoint");
        check(!rename.visible && w("pointRename").visible, "the buttons come back");
        shot("51_renamed");
        click(window.dyeRect(3));
        check(ui.dialog == Dialog.WAYPOINTS, "a dye keeps the window");
        check(points().stream().anyMatch(p -> p.color() == 3), "the real waypoint has the color");
        press("pointHide");
        check(points().stream().anyMatch(WaypointAccess.Point::disabled), "Hide switches the real waypoint off");
        shot("52_point_hidden");
        press("pointHide");
        check(points().stream().noneMatch(WaypointAccess.Point::disabled), "Show switches it on again");
        press("pointVisibility");
        choose(2);
        check(window.filteredPoints().isEmpty(), "the list of hidden waypoints is empty");
        press("pointVisibility");
        choose(0);
        press("pointColor");
        shot("52b_color_list");
        choose(1);
        check(window.filteredPoints().size() == 1, "the color filter keeps the waypoint of that color");
        press("pointColor");
        choose(0);
        key(InputConstants.KEY_DELETE);
        System.out.println("E2E: after delete window=" + ui.dialog + " message=" + ui.message);
        check(points().size() == before, "Delete removes the real waypoint");
        shot("53_deleted");
        cmd(InputConstants.KEY_Z);
        check(points().size() == before + 1, "undo restores it (restore)");
        check(window.filteredPoints().size() == 1, "the window's list shows the restored waypoint");
        check(window.chosenPoints.isEmpty() && !w("pointDelete").active, "the restored waypoint comes back unchosen");
        shot("54_restored");
        if (ui.dialog != Dialog.NONE) key(InputConstants.KEY_ESCAPE);
        cmdShift(InputConstants.KEY_Z);
        check(points().size() == before, "redo deletes it again");
        press("pointsButton");
        check(ui.dialog == Dialog.WAYPOINTS, "the window opens again");
        cmd(InputConstants.KEY_Z);
        check(points().size() == before + 1 && window.filteredPoints().size() == 1, "undo inside the window shows it");
        cmdShift(InputConstants.KEY_Z);
        check(points().size() == before && window.filteredPoints().isEmpty(), "redo inside the window hides it");
        key(InputConstants.KEY_ESCAPE);
    }

    void export() throws Exception {
        ExactSelectionController ui = ui();
        selectRect(300, 120, 500, 300);
        SelectionBounds framed = c.computeOnClient(mc -> ui.state.bounds());
        press("selectionExportButton");
        check(ui.dialog == Dialog.EXPORT, "Export opens");
        shot("55_export");
        press("time");
        press("time");
        press("time");
        press("scale");
        press("labels");
        press("labels");
        int scale = c.computeOnClient(mc -> ui.mapExport.windowScale);
        key(InputConstants.KEY_M);
        check(ui.mapExport.windowScale != scale, "M takes the next scale");
        Rect four = c.computeOnClient(mc -> ui.mapExport.valueRect(MapExport.Choice.SCALE, 2));
        click(four.x() + 4, four.y() + 4);
        check(ui.mapExport.windowScale == 4, "a click on a scale takes it: " + ui.mapExport.windowScale);
        key(InputConstants.KEY_RETURN);
        check(ui.mapExport.exportRunning || fileToast(ui), "the export started");
        c.waitFor(mc -> !ui.mapExport.exportRunning, 1200);
        check(fileToast(ui), "a message offers to open the PNG, message=" + ui.message);
        java.nio.file.Path folder = c.computeOnClient(mc -> ui.mapExport.folder());
        try (var files = java.nio.file.Files.list(folder)) {
            check(files.anyMatch(f -> f.toString().endsWith(".png")), "the PNG exists in " + folder);
        }
        c.waitTick();
        check(ui.dialog == Dialog.NONE, "the viewfinder closes once the picture is written");
        shot("56_exported");
        viewfinderShots(ui, framed);
        frameDrags(ui);
    }

    /** The picture's frame dragged by hand and shot, at a large and at a small screen. */
    private void frameDrags(ExactSelectionController ui) throws Exception {
        for (int[] size : new int[][] {SIZES[0], SIZES[3]}) {
            size(size);
            clearScreen();
            // Over the explored part, wherever an earlier section left the map.
            c.runOnClient(mc -> ui.bridge.exactselection$moveCamera(0, 0, 3));
            c.waitTicks(40);
            int w = ui.screen.width, h = ui.screen.height;
            String name = "56_frame_" + w + "x" + h + "_";
            selectRect(w * .3, h * .25, w * .5, h * .55);
            SelectionBounds selected = c.computeOnClient(mc -> ui.state.bounds());
            press("selectionExportButton");
            check(ui.dialog == Dialog.EXPORT, "the viewfinder opens at " + w);
            shot(name + "1_before");
            String first = c.computeOnClient(mc -> ui.mapExport.sizeText().getString());

            // The corner, held so the frame shows without its choices.
            Rect frame = c.computeOnClient(mc -> ui.mapExport.shownView());
            at(frame.right() + 6, frame.bottom() + 6);
            in.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            c.waitTick();
            at(frame.right() + 46, frame.bottom() + 26);
            c.waitTicks(3);
            shot(name + "2_held");
            check(!w("scale").visible, "the choices are put away while the frame is held");
            in.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            pause();
            String grown = c.computeOnClient(mc -> ui.mapExport.sizeText().getString());
            check(!grown.equals(first), "the corner changes the size: " + first + " to " + grown);

            Rect moved = c.computeOnClient(mc -> ui.mapExport.shownView());
            double midX = moved.x() + moved.width() / 2.0, midY = moved.y() + moved.height() / 2.0;
            drag(moved.x() - 6, midY, moved.x() - 26, midY);
            moved = c.computeOnClient(mc -> ui.mapExport.shownView());
            midX = moved.x() + moved.width() / 2.0;
            drag(midX, midY, midX + 20, midY + 10);
            at(midX + 20, midY + 10);
            c.waitTicks(3);
            shot(name + "3_after");
            check(
                    c.computeOnClient(mc -> ui.state.bounds()).equals(selected),
                    "dragging the frame leaves the selection alone");

            String written = c.computeOnClient(mc -> ui.mapExport.sizeText().getString());
            java.nio.file.Path folder = c.computeOnClient(mc -> ui.mapExport.folder());
            Set<java.nio.file.Path> old = pictures(folder);
            key(InputConstants.KEY_RETURN);
            c.waitFor(mc -> !ui.mapExport.exportRunning, 1200);
            c.waitTick();
            Set<java.nio.file.Path> fresh = pictures(folder);
            fresh.removeAll(old);
            check(fresh.size() == 1, "the dragged frame is shot: " + fresh);
            if (fresh.size() == 1) {
                var image = javax.imageio.ImageIO.read(fresh.iterator().next().toFile());
                String[] sides = written.split("×");
                check(
                        image.getWidth() == Integer.parseInt(sides[0].replaceAll("\\D", ""))
                                && image.getHeight() == Integer.parseInt(sides[1].replaceAll("\\D", "")),
                        "the PNG is " + image.getWidth() + " x " + image.getHeight() + ", promised " + written);
            }
        }
        size(SIZES[0]);
        clearScreen();
    }

    /**
     * The file against the viewfinder: the same colors at day, night and dusk in every choice of light, names and
     * outlines at three scales and two zooms, and the font under a server's resource pack.
     */
    void photoMatch(TestSingleplayerContext world) throws Exception {
        ExactSelectionController ui = ui();
        size(SIZES[0]);
        clearScreen();
        c.runOnClient(mc -> ui.bridge.exactselection$moveCamera(0, 0, 3));
        c.waitTicks(40);
        SavedAreaStore.State kept = c.computeOnClient(mc -> ui.areaStore.state());
        var house = SavedAreaStore.create("NewSide+ Дом", new SelectionBounds(-60, -20, -21, 9), 0xFF5573, 50, null);
        var store = SavedAreaStore.create(
                "Склад",
                new PolygonGeometry(List.of(
                        new GridPoint(10, -10),
                        new GridPoint(76, -10),
                        new GridPoint(76, 15),
                        new GridPoint(40, 15),
                        new GridPoint(40, 50),
                        new GridPoint(10, 50))),
                0x80C71F,
                40,
                null);
        var road = SavedAreaStore.create(
                "Дорога",
                new PolylineGeometry(List.of(new GridPoint(-75, 30), new GridPoint(-10, 30), new GridPoint(-10, 55))),
                0x3AB3DA,
                100,
                null);
        c.runOnClient(mc -> {
            ui.areaStore.replace(new SavedAreaStore.State(List.of(house, store, road), List.of()));
            ui.state.set(new SelectionBounds(-80, -40, 79, 59));
        });
        ExportPreferences choices = ui.mapExport.preferences;
        ExportPreferences.Time chosen = choices.time;
        int scale = choices.scale;
        choices.scale = 4;
        int[][] points = {
            {-70, -30}, {-45, -30}, {0, -30}, {50, -30}, {-40, 3}, {70, -4}, {-18, 15}, {0, 45}, {-60, 45}, {65, 45}
        };
        java.util.Map<String, Integer> light = new java.util.HashMap<>();
        for (String[] hour : new String[][] {{"day", "6000"}, {"night", "18000"}, {"dusk", "12800"}}) {
            world.getServer().runCommand("time set " + hour[1]);
            c.waitTicks(40);
            for (ExportPreferences.Time time : ExportPreferences.Time.values()) {
                c.runOnClient(mc -> choices.time = time);
                press("selectionExportButton");
                // Away from the frame: Xaero lights up the block under the pointer.
                at(60, ui.screen.height - 90);
                c.waitTicks(3);
                String name = "59_match_" + hour[0] + "_" + time.name().toLowerCase(java.util.Locale.ROOT);
                c.waitTick();
                var seen = javax.imageio.ImageIO.read(c.takeScreenshot(name).toFile());
                MapBridge.Frame frame = frame();
                var image = shoot(ui, name);
                int worst = 0;
                for (int[] point : points) {
                    int onScreen = seen.getRGB((int) (frame.screenX(point[0] + .5) * frame.guiScale()), (int)
                            (frame.screenY(point[1] + .5) * frame.guiScale()));
                    int inFile = image.getRGB((point[0] + 80) * 4 + 2, (point[1] + 40) * 4 + 2);
                    for (int shift = 0; shift <= 16; shift += 8)
                        worst = Math.max(worst, Math.abs((onScreen >> shift & 255) - (inFile >> shift & 255)));
                }
                check(worst <= 6, "the file looks as the viewfinder did, " + name + ": " + worst);
                light.put(hour[0] + " " + time, image.getRGB(2, 2) >> 8 & 255);
            }
        }
        System.out.println("E2E: light " + light);
        check(light.get("night NOW") < light.get("night DAY"), "night is darker than day: " + light);
        check(light.get("night NOW").equals(light.get("night NIGHT")), "now at night is Xaero's night: " + light);
        check(light.get("day NOW").equals(light.get("day DAY")), "now at noon is Xaero's day: " + light);
        world.getServer().runCommand("time set 6000");
        c.runOnClient(mc -> choices.time = ExportPreferences.Time.NOW);
        c.waitTicks(40);

        for (double zoom : new double[] {3, 6}) {
            c.runOnClient(mc -> ui.bridge.exactselection$moveCamera(0, 0, zoom));
            c.waitTicks(40);
            for (int pixels : new int[] {1, 4, 8}) {
                c.runOnClient(mc -> choices.scale = pixels);
                press("selectionExportButton");
                at(60, ui.screen.height - 90);
                c.waitTicks(3);
                String name = "59_names_z" + (int) zoom + "_x" + pixels;
                shot(name);
                shoot(ui, name);
            }
        }
        c.runOnClient(mc -> {
            ui.bridge.exactselection$moveCamera(0, 0, 3);
            choices.scale = 4;
        });
        c.waitTicks(40);
        waypointMatch(ui);
        // What the choices hide is gone outside the frame as well.
        press("selectionExportButton");
        press("fill");
        shot("59_no_fill");
        press("areas");
        shot("59_no_areas");
        press("areas");
        press("fill");
        key(InputConstants.KEY_ESCAPE);

        serverPack(ui, true);
        press("selectionExportButton");
        check(w("labels").active, "names are offered under a server's pack");
        PixelFont font = pixelFont(ui);
        check(font != null && font.supports("NewSide+ Дом \ue600"), "the game's font with the pack's glyph");
        at(60, ui.screen.height - 90);
        shot("59_server_pack");
        shoot(ui, "59_server_pack");
        serverPack(ui, false);
        press("selectionExportButton");
        font = pixelFont(ui);
        check(font != null && !font.supports("\ue600"), "a changed pack is read at the next opening");
        key(InputConstants.KEY_ESCAPE);

        c.runOnClient(mc -> {
            ui.areaStore.replace(kept);
            choices.time = chosen;
            choices.scale = scale;
            ui.reset();
        });
        clearScreen();
    }

    /** Three real waypoints: their pins stand in the file as under the viewfinder, and in neither when off. */
    private void waypointMatch(ExactSelectionController ui) throws Exception {
        var added = c.computeOnClient(mc -> {
            var set = xaero.map.mods.SupportMods.xaeroMinimap.getWaypointWorld().getCurrentWaypointSet();
            var color = xaero.hud.minimap.waypoint.WaypointColor.class;
            var list = List.of(
                    new xaero.common.minimap.waypoints.Waypoint(-50, 70, 35, "Дом", "Д", Enum.valueOf(color, "RED")),
                    new xaero.common.minimap.waypoints.Waypoint(0, 70, -10, "Base", "AB", Enum.valueOf(color, "BLUE")),
                    new xaero.common.minimap.waypoints.Waypoint(60, 70, 35, "Gold", "G", Enum.valueOf(color, "GOLD")));
            list.forEach(set::add);
            xaero.map.mods.SupportMods.xaeroMinimap.requestWaypointsRefresh();
            return list;
        });
        c.waitTicks(40);
        press("selectionExportButton");
        at(60, ui.screen.height - 90);
        c.waitTicks(3);
        var seen = javax.imageio.ImageIO.read(c.takeScreenshot("59_waypoints").toFile());
        MapBridge.Frame frame = frame();
        var marks = c.computeOnClient(mc -> ui.waypoints.marks(frame.scale()));
        var image = shoot(ui, "59_waypoints");
        check(marks.list().size() >= 3, "the map's waypoints are listed: " + marks);
        long unit = Math.max(1, Math.round(4 * frame.guiScale() / frame.scale()));
        int[][] places = new int[3][];
        int pins = 0;
        for (var mark : marks.list()) {
            if (Math.abs(mark.x()) > 80
                    || Math.abs(mark.z()) > 40
                    || !List.of("Д", "AB", "G").contains(mark.symbol())) continue;
            // A spot of the pin above its letters.
            double right = -10, down = -40, screen = marks.size() * frame.guiScale(), file = marks.size() * unit;
            int[] at = {
                (int) (frame.screenX(mark.x()) * frame.guiScale() + right * screen),
                (int) (frame.screenY(mark.z()) * frame.guiScale() + down * screen),
                (int) ((mark.x() + 80) * 4 + right * file),
                (int) ((mark.z() + 40) * 4 + down * file)
            };
            places[pins++] = at;
            int inFile = image.getRGB(at[2], at[3]);
            check(
                    apart(inFile, seen.getRGB(at[0], at[1])) <= 6 && apart(inFile, mark.color()) <= 6,
                    "the pin " + mark.symbol() + " is in the file as on the map: " + Integer.toHexString(inFile));
        }
        check(pins == 3, "all three pins were compared: " + pins);
        press("selectionExportButton");
        press("waypointPins");
        at(60, ui.screen.height - 90);
        c.waitTicks(3);
        var bare =
                javax.imageio.ImageIO.read(c.takeScreenshot("59_no_waypoints").toFile());
        var without = shoot(ui, "59_no_waypoints");
        for (int i = 0; i < pins; i++) {
            int[] at = places[i];
            check(
                    apart(without.getRGB(at[2], at[3]), bare.getRGB(at[0], at[1])) <= 6
                            && apart(without.getRGB(at[2], at[3]), image.getRGB(at[2], at[3])) > 20,
                    "switched off, the pin is in neither: " + i);
        }
        press("selectionExportButton");
        press("waypointPins");
        key(InputConstants.KEY_ESCAPE);
        c.runOnClient(mc -> {
            var set = xaero.map.mods.SupportMods.xaeroMinimap.getWaypointWorld().getCurrentWaypointSet();
            added.forEach(set::remove);
            xaero.map.mods.SupportMods.xaeroMinimap.requestWaypointsRefresh();
        });
        c.waitTicks(10);
    }

    private static int apart(int a, int b) {
        int worst = 0;
        for (int shift = 0; shift <= 16; shift += 8)
            worst = Math.max(worst, Math.abs((a >> shift & 255) - (b >> shift & 255)));
        return worst;
    }

    /** Shoots the open viewfinder and keeps a copy of the file beside the screenshots. */
    private java.awt.image.BufferedImage shoot(ExactSelectionController ui, String name) throws Exception {
        java.nio.file.Path folder = c.computeOnClient(mc -> ui.mapExport.folder());
        java.nio.file.Files.createDirectories(folder);
        Set<java.nio.file.Path> old = pictures(folder);
        key(InputConstants.KEY_RETURN);
        c.waitFor(mc -> !ui.mapExport.exportRunning, 1200);
        c.waitTick();
        Set<java.nio.file.Path> fresh = pictures(folder);
        fresh.removeAll(old);
        java.nio.file.Path file = fresh.iterator().next();
        java.nio.file.Path kept =
                c.computeOnClient(mc -> mc.gameDirectory.toPath().resolve("screenshots"));
        java.nio.file.Files.copy(
                file, kept.resolve(name + "_file.png"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return javax.imageio.ImageIO.read(file.toFile());
    }

    /** A pack like the one that broke the names: the default font is one picture of another namespace. */
    private void serverPack(ExactSelectionController ui, boolean on) throws Exception {
        java.nio.file.Path root =
                c.computeOnClient(mc -> mc.gameDirectory.toPath().resolve("resourcepacks/es-server"));
        java.nio.file.Files.createDirectories(root.resolve("assets/minecraft/font"));
        java.nio.file.Files.createDirectories(root.resolve("assets/breadland/textures/font"));
        java.nio.file.Files.writeString(
                root.resolve("pack.mcmeta"),
                "{\"pack\":{\"description\":\"test\",\"min_format\":65,\"max_format\":999}}");
        java.nio.file.Files.writeString(
                root.resolve("assets/minecraft/font/default.json"),
                "{\"providers\":[{\"type\":\"bitmap\",\"file\":\"breadland:font/season6.png\","
                        + "\"height\":42,\"ascent\":8,\"chars\":[\"\\ue600\"]}]}");
        var picture = new java.awt.image.BufferedImage(42, 42, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 42; i++) picture.setRGB(i, i, -1);
        javax.imageio.ImageIO.write(
                picture,
                "png",
                root.resolve("assets/breadland/textures/font/season6.png").toFile());
        c.runOnClient(mc -> {
            var packs = mc.getResourcePackRepository();
            packs.reload();
            if (on) packs.addPack("file/es-server");
            else packs.removePack("file/es-server");
            mc.reloadResourcePacks();
        });
        c.waitFor(mc -> mc.gui.overlay() == null, 2400);
        c.waitTicks(10);
    }

    private PixelFont pixelFont(ExactSelectionController ui) {
        return c.computeOnClient(mc -> {
            try {
                var field = MapExport.class.getDeclaredField("pixelFont");
                field.setAccessible(true);
                return (PixelFont) field.get(ui.mapExport);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static Set<java.nio.file.Path> pictures(java.nio.file.Path folder) throws java.io.IOException {
        try (var files = java.nio.file.Files.list(folder)) {
            return files.filter(f -> f.toString().endsWith(".png")).collect(java.util.stream.Collectors.toSet());
        }
    }

    /** A polygon, and a selection larger than the screen, whose corners keep to the screen's edges. */
    private void viewfinderShots(ExactSelectionController ui, SelectionBounds framed) throws Exception {
        c.runOnClient(mc -> ui.state.load(
                new PolygonGeometry(List.of(new GridPoint(10, 10), new GridPoint(110, 20), new GridPoint(40, 100))),
                null));
        c.waitTick();
        press("selectionExportButton");
        check(ui.dialog == Dialog.EXPORT, "Export opens for a polygon");
        shot("57_export_polygon");
        key(InputConstants.KEY_ESCAPE);
        c.runOnClient(mc -> ui.state.set(new SelectionBounds(-600, -400, 600, 400)));
        c.waitTick();
        press("selectionExportButton");
        shot("58_export_large");
        key(InputConstants.KEY_ESCAPE);
        // A screen of 480x270, where the choices may have no room beside the frame.
        c.runOnClient(mc -> ui.state.set(framed));
        in.resizeWindow(1920, 1080);
        c.runOnClient(mc -> {
            mc.options.guiScale().set(4);
            mc.resizeGui();
        });
        c.waitTicks(5);
        press("selectionExportButton");
        check(
                c.computeOnClient(mc -> ui.mapExport.optionsRect().bottom() <= ui.screen.height),
                "the choices fit 480x270");
        c.runOnClient(mc -> {
            ui.toasts.shown.clear();
            ui.toasts.show(
                    Item.PAINT,
                    net.minecraft.network.chat.Component.translatable("exactselection.toast_picture_saved"),
                    net.minecraft.network.chat.Component.literal("272 × 248"),
                    net.minecraft.network.chat.Component.translatable("exactselection.toast_open"),
                    () -> {});
        });
        c.waitTick();
        check(
                c.computeOnClient(mc -> {
                    Rect message = ui.toasts.rect(0), size = ui.mapExport.sizeRect();
                    return message.bottom() <= size.y() || message.x() >= size.right() || message.y() >= size.bottom();
                }),
                "a message leaves the picture's size in sight");
        check(
                c.computeOnClient(mc -> {
                    Rect options = ui.mapExport.optionsRect();
                    int frame = ui.mapExport.shownView().bottom() + 6;
                    for (var line : java.util.List.of(ui.mapExport.openFolder, ui.mapExport.pick))
                        if (line.getY() < frame
                                || line.getX() < options.right()
                                        && line.getX() + line.getWidth() > options.x()
                                        && line.getY() < options.bottom()
                                        && line.getY() + line.getHeight() > options.y()) return false;
                    return true;
                }),
                "the folder's lines clear the frame and the choices");
        shot("59_export_480x270");
        key(InputConstants.KEY_ESCAPE);
        in.resizeWindow(1600, 900);
        c.runOnClient(mc -> {
            mc.options.guiScale().set(2);
            mc.resizeGui();
        });
        c.waitTicks(3);
        c.runOnClient(mc -> ui.state.reset());
        c.waitTick();
    }

    private static boolean fileToast(ExactSelectionController ui) {
        return ui.toasts.shown.stream().anyMatch(toast -> toast.action != null);
    }

    void reopen() throws Exception {
        ExactSelectionController ui = ui();
        selectRect(400, 120, 560, 300);
        SelectionBounds b = ui.state.bounds();
        press("areasButton");
        if (!ui.areaStore.state().showOnMinimap()) {
            press("settingsButton");
            press("areaMinimapVisibility");
            press("areasButton");
        }
        check(ui.areaStore.state().showOnMinimap(), "the Minimap switch is on");
        key(InputConstants.KEY_ESCAPE);
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitFor(mc -> screen(mc) == null);
        c.waitTicks(5);
        shot("57_world_minimap");
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitForScreen(GuiMap.class);
        c.waitTicks(10);
        check(ui() == ui && ui.enabled() && b.equals(ui.state.bounds()), "the selection survives closing the map");
        check(w("areasButton").visible, "the panel is back");
        shot("58_reopened");
        cmd(InputConstants.KEY_Z);
        check(!ui.areaStore.state().showOnMinimap(), "the history survives: undo takes back the Minimap switch");
        cmd(InputConstants.KEY_Z);
        check(ui.state.bounds() == null, "and then the selection");
        key(InputConstants.KEY_O);
        click(420, 120);
        click(520, 140);
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitFor(mc -> screen(mc) == null);
        c.waitTicks(5);
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitForScreen(GuiMap.class);
        c.waitTicks(10);
        check(ui.polygonTool.mode && ui.polygonTool.draft.size() == 2, "a contour survives closing the map");
        shot("59_contour_reopened");
        // Tool off: hover and the toggle.
        key(InputConstants.KEY_ESCAPE);
        c.runOnClient(mc -> ui.reset());
        press("toggle");
        check(!ui.enabled(), "the toggle turns the tool off");
        SavedAreaStore.Area poly = ui.areas().stream()
                .filter(a -> a.name().equals("Poly"))
                .findFirst()
                .orElse(null);
        if (poly != null)
            at(
                    (sx(poly.bounds().minX()) + sx(poly.bounds().maxX())) / 2,
                    (sy(poly.bounds().minZ()) + sy(poly.bounds().maxZ())) / 2);
        c.waitTick();
        shot("60_tool_off_hover");
        press("toggle");
        check(ui.enabled(), "and on again");
    }

    /** Windows move by their titles and are remembered, the hotbar stays, the plate leaves the shape. */
    void windowsAndPlate() throws Exception {
        ExactSelectionController ui = ui();
        // A shape drawn where the plate stands sends it to the other corner.
        click(30, 45);
        at(260, 220);
        click(260, 220);
        c.waitTicks(5);
        SelectionBounds b = ui.state.bounds();
        Rect shape = new Rect(30, 45, 230, 175);
        Rect plate = ui.selectionTip.rect;
        check(b != null && plate != null && !plate.overlaps(shape), "the plate leaves the shape: " + plate);
        shot("95_plate_away");
        c.runOnClient(mc -> ui.reset());

        int bar = ui.hotbar.slots.get(0).getX();
        press("exchangeButton");
        check(ui.hotbar.slots.get(0).getX() == bar, "the hotbar stays put beside a window on a wide screen");
        Rect first = ui.windows.dialogRect();
        drag(first.x() + 40, first.y() + 10, first.x() + 140, first.y() + 40);
        Rect moved = ui.windows.dialogRect();
        check(
                moved.x() == first.x() + 100 && moved.y() == first.y() + 30,
                "a window is dragged by its title: " + first + " to " + moved);
        key(InputConstants.KEY_ESCAPE);
        press("exchangeButton");
        check(ui.windows.dialogRect().equals(moved), "and opens where it was left");
        shot("95_window_moved");

        // A file put into the folder while the window is open appears in the list.
        int listed = ui.transferWindow.importFiles.size();
        c.runOnClient(mc -> {
            try {
                var folder = AreaTransfer.folder(ui.areaStore.root());
                java.nio.file.Files.createDirectories(folder);
                var area = SavedAreaStore.create("Из папки", new SelectionBounds(0, 0, 9, 9), 0x123456, 25, null);
                AreaTransfer.export(folder, "Новый-файл", List.of(area), List.of());
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        pause();
        pause();
        c.waitTicks(3);
        check(ui.transferWindow.importFiles.size() == listed + 1, "a new file appears in the open window");
        clickWidget(ui.windows.close);
        check(ui.dialog == Dialog.NONE, "the cross closes the window");
        c.runOnClient(mc -> ui.uiState.places.clear());

        // The waypoint window says where it looks.
        c.runOnClient(mc -> ui.reset());
        selectRect(400, 120, 560, 300);
        SelectionBounds inside = ui.state.bounds();
        c.runOnClient(mc -> {
            ui.exactNumbers.createWaypoint(inside.x1() - 200, 70, inside.z1(), "Дальний двор");
            ui.toasts.shown.clear();
            ui.waypointsWindow.openWaypointsInside();
        });
        c.waitTicks(2);
        c.runOnClient(mc -> ui.setDialogValue(ExactSelectionController.DialogField.POINT_SEARCH, "Дальний"));
        c.waitTicks(3);
        check(w("searchEverywhere").visible && w("showOutside").visible, "a search inside says what is outside");
        shot("95_search_inside");
        press("showOutside");
        check(!w("showOutside").visible && !w("searchEverywhere").visible, "and takes it there");
        check(
                ui.field(ExactSelectionController.DialogField.POINT_SEARCH)
                        .getValue()
                        .equals("Дальний"),
                "keeping the searched text");
        shot("95_search_everywhere");
        key(InputConstants.KEY_ESCAPE);
        cmd(InputConstants.KEY_Z);

        // On a narrow screen the hotbar makes way for a window.
        in.resizeWindow(854, 480);
        c.waitTicks(10);
        ExactSelectionController small = ui();
        int centred = small.hotbar.slots.get(0).getX();
        press("exchangeButton");
        Rect window = small.windows.dialogRect();
        check(
                small.hotbar.slots.get(0).getX() != centred || !small.hotbar.slots.get(0).visible,
                "the hotbar makes way on a narrow screen: " + window);
        shot("95_narrow");
        key(InputConstants.KEY_ESCAPE);
        in.resizeWindow(1600, 900);
        c.waitTicks(10);
    }

    /** The block clicked in the middle of its square. */
    private void clickBlock(int x, int z) {
        click(sx(x) + (sx(x + 1L) - sx(x)) / 2, sy(z) + (sy(z + 1L) - sy(z)) / 2);
    }

    /** A click of the brush, once it has read the map; prints how long that took. */
    private void brushClick(int x, int z) {
        ExactSelectionController ui = ui();
        long start = System.currentTimeMillis();
        clickBlock(x, z);
        c.waitFor(mc -> ui.brushTool.current() && !ui.brushTool.busy(), 400);
        System.out.println("E2E: brush at " + x + "," + z + " took " + (System.currentTimeMillis() - start) + " ms");
    }

    /** Scrolls by so many notches about the middle of the screen, which keeps it there. */
    private void zoom(int notches) {
        at(ui().screen.width / 2.0, ui().screen.height / 2.0);
        for (int i = 0; i < Math.abs(notches); i++) in.scroll(Integer.signum(notches));
    }

    private double brushArea() {
        ExactSelectionController ui = ui();
        return ui.brushTool.current() ? ui.state.geometry().area() : -1;
    }

    /** The magic brush on a lake with an island, a steep hill under trees and level ground, built for it. */
    void brush(TestSingleplayerContext world) throws Exception {
        ExactSelectionController ui = ui();
        // The sections after this one find the map as it was.
        MapBridge.Frame before = frame();
        // Whatever the earlier sections left, the lake and the hill have to be on screen.
        c.runOnClient(mc -> ui.bridge.exactselection$moveCamera(0, 0, 3));
        c.waitTicks(80);
        // The grass of the flat world is at y -61.
        world.getServer().runCommand("fill 20 -61 -64 64 -61 -28 minecraft:water");
        world.getServer().runCommand("fill 38 -61 -52 46 -61 -44 minecraft:grass_block");
        for (int i = 0; i < 20; i++)
            world.getServer()
                    .runCommand("fill " + (-64 + i) + " " + (-60 + i) + " " + (-54 + i) + " " + (-16 - i) + " "
                            + (-60 + i) + " " + (-6 - i) + " minecraft:stone");
        world.getServer().runCommand("fill -56 -44 -44 -48 -44 -36 minecraft:oak_leaves");
        // Xaero writes changed blocks into its map only while the map is closed.
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitTicks(200);
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitForScreen(GuiMap.class);
        c.waitTicks(20);
        c.waitFor(
                mc -> {
                    var processor = ui.bridge.exactselection$processor();
                    BrushMap lake = BrushReader.read(processor, 30, -50, 1, 1);
                    BrushMap hill = BrushReader.read(processor, -40, -30, 1, 1);
                    return lake.kind[0] == BrushMap.WATER && hill.kind[0] == BrushMap.LAND && hill.height[0] > -50;
                },
                1200);
        c.waitTicks(40);
        key(InputConstants.KEY_0);
        check(ui.dialog == Dialog.BRUSH, "0 opens the brush");
        shot("96_brush_empty");

        brushClick(30, -50);
        check(Math.abs(brushArea() - 45 * 37) < 60, "a click on water takes the lake with its island: " + brushArea());
        shot("96_brush_lake");
        int reach = ui.uiState.brushReach;
        click(numbersTrack().x() + 5, numbersTrack().y() + 6);
        check(ui.uiState.brushReach == reach, "the slider rests after water");

        brushClick(-40, -10);
        double slope = brushArea();
        check(Math.abs(slope - 49 * 49) < 49 * 49 * .15, "a click on a slope takes the whole hill: " + slope);
        shot("96_brush_hill");
        Rect track = numbersTrack();
        drag(track.x() + track.width() / 2.0, track.y() + 6, track.right() + 20, track.y() + 6);
        check(ui.uiState.brushReach == BrushFill.UP_TO_WATER, "the slider reaches its end");
        check(brushArea() > slope * 1.5, "up to the water takes more: " + brushArea());
        shot("96_brush_to_water");
        cmd(InputConstants.KEY_Z);
        check(
                Math.abs(ui.state.geometry().area() - slope) < 1,
                "one undo takes back the whole drag: " + ui.state.geometry().area());
        drag(track.right() - 5, track.y() + 6, track.x() + track.width() / 2.0, track.y() + 6);

        brushClick(0, 40);
        check(brushArea() > 3000, "a click on level ground takes it: " + brushArea());
        shot("96_brush_level");
        AreaGeometry level = ui.state.geometry();
        zoom(-6);
        c.waitTicks(60);
        clickBlock(230, 0);
        c.waitTicks(140);
        check(level.equals(ui.state.geometry()), "a click on unexplored map leaves the selection");
        shot("96_brush_nothing");
        zoom(6);
        c.waitTicks(60);

        brushClick(30, -50);
        AreaGeometry lake = ui.state.geometry();
        key(InputConstants.KEY_RETURN);
        check(ui.dialog == Dialog.AREA_NAME, "Enter saves what the brush took");
        typeInto(ui.field(ExactSelectionController.DialogField.NEW_AREA), "Озеро");
        key(InputConstants.KEY_RETURN);
        check(
                ui.areas().stream()
                        .anyMatch(area ->
                                area.name().equals("Озеро") && area.geometry().equals(lake)),
                "the lake is saved as an area");
        check(ui.dialog == Dialog.BRUSH, "and the brush stays for the next place");
        cmd(InputConstants.KEY_Z);

        c.runOnClient(mc -> ui.reset());
        brushClick(30, -50);
        press("brushEdit");
        check(ui.dialog == Dialog.NONE && ui.polygonTool.mode, "Edit points goes to the contour tool");
        check(lake.equals(ui.state.geometry()), "with the brush's contour");
        key(InputConstants.KEY_ESCAPE);
        if (ui.polygonTool.mode) key(InputConstants.KEY_ESCAPE);

        // Close up the lake runs past the screen; far out its region may have to be read again.
        c.runOnClient(mc -> ui.reset());
        press("brushButton");
        zoom(12);
        c.waitTicks(60);
        click(ui.screen.width - 200, ui.screen.height / 2.0);
        c.waitTicks(5);
        shot("96_brush_close_up");
        zoom(-24);
        c.waitTicks(100);
        brushClick(30, -50);
        check(brushArea() > 1500, "far out the lake is still found: " + brushArea());
        shot("96_brush_far");
        key(InputConstants.KEY_ESCAPE);
        c.runOnClient(mc -> ui.bridge.exactselection$moveCamera(before.cameraX(), before.cameraZ(), before.scale()));
        c.waitTicks(80);
    }

    /** The slider of the brush's window. */
    private Rect numbersTrack() {
        ExactSelectionController ui = ui();
        Rect r = ui.windows.dialogRect();
        return c.computeOnClient(mc -> ui.brushTool.track(r));
    }

    /** A fresh folder has not answered the offer of the tutorial; the other scenarios refuse it first. */
    void declineTutorial() {
        try {
            if (w("tutorialLater").visible) press("tutorialLater");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private void waitStep(Tutorial.Step step) {
        ExactSelectionController ui = ui();
        c.waitFor(mc -> ui.tutorial.step == step, 400);
        c.waitTicks(3);
    }

    /** The offer, both parts of the tutorial taken for real, and pictures of every card at every size. */
    void tutorial(TestSingleplayerContext world) throws Exception {
        ExactSelectionController ui = ui();
        c.runOnClient(mc -> ui.bridge.exactselection$moveCamera(0, 0, 3));
        // A pool for the brush to take, written into Xaero's map while it is closed.
        world.getServer().runCommand("fill 20 -61 -64 64 -61 -28 minecraft:water");
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitTicks(200);
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitForScreen(GuiMap.class);
        c.waitTicks(40);

        clearScreen();
        c.runOnClient(mc -> ui.uiState.tutorialSeen = false);
        c.waitTicks(5);
        check(w("tutorialStart").visible, "a first opening offers the tutorial");
        shot("97_offer");
        click(60, 200);
        check(ui.state.bounds() == null && ui.tutorial.offerShown(), "a click beside the offer does nothing");
        key(InputConstants.KEY_ESCAPE);
        check(!w("tutorialStart").visible && ui.uiState.tutorialSeen, "Esc puts it away");
        check(c.computeOnClient(mc -> screen(mc) instanceof GuiMap), "and leaves the map open");

        int areas = ui.areas().size();
        press("settingsButton");
        shot("97_settings_button");
        press("tutorialButton");
        check(ui.tutorial.step == Tutorial.Step.SELECT && ui.dialog == Dialog.NONE, "the settings start it");
        at(300, 320);
        shot("97_select");
        selectRect(420, 200, 560, 300);
        waitStep(Tutorial.Step.ADJUST);
        shot("97_adjust");
        SelectionBounds b = ui.state.bounds();
        double right = sx(b.maxX() + 1L), bottom = sy(b.maxZ() + 1L);
        drag(right, bottom, right + 30, bottom + 20);
        waitStep(Tutorial.Step.MENU);
        shot("97_menu");

        // Closed and opened again, the tutorial goes on where it was.
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitTicks(10);
        in.pressKey(ControlsRegister.keyOpenMap);
        c.waitForScreen(GuiMap.class);
        c.waitTicks(20);
        check(ui.tutorial.step == Tutorial.Step.MENU && ui.tutorial.rect != null, "it survives closing the map");

        SelectionBounds moved = ui.state.bounds();
        rightClick((sx(moved.minX()) + sx(moved.maxX() + 1L)) / 2, (sy(moved.minZ()) + sy(moved.maxZ() + 1L)) / 2);
        waitStep(Tutorial.Step.SAVE);
        shot("97_save_menu");
        press("menuSave");
        shot("97_save_name");
        key(InputConstants.KEY_RETURN);
        check(ui.areas().size() == areas + 1, "the area is saved on the way");
        waitStep(Tutorial.Step.LIST);
        shot("97_list");
        press("areasButton");
        waitStep(Tutorial.Step.REST);
        check(w("tutorialTry").visible && w("tutorialRemove").visible, "the basics end with a choice");
        shot("97_rest");

        press("tutorialTry");
        check(ui.tutorial.step == Tutorial.Step.CONTOUR && ui.dialog == Dialog.NONE, "the tools follow");
        shot("97_contour");
        key(InputConstants.KEY_2);
        click(200, 250);
        click(300, 250);
        click(250, 330);
        key(InputConstants.KEY_RETURN);
        c.waitTicks(20);
        check(
                ui.tutorial.step == Tutorial.Step.CONTOUR && ui.tutorial.unsavedContour(),
                "a closed contour is asked to be saved");
        shot("97_contour_save");
        Rect inside = c.computeOnClient(mc -> ui.tutorial.target());
        rightClick(inside.x() + inside.width() / 2.0, inside.y() + inside.height() / 2.0);
        check(ui.actionMenu.open, "a right click where the arrow points opens the menu");
        shot("97_contour_save_menu");
        press("menuSave");
        key(InputConstants.KEY_RETURN);
        check(ui.areas().size() == areas + 2, "the contour is saved on the way");
        waitStep(Tutorial.Step.RULER);
        shot("97_ruler");
        key(InputConstants.KEY_3);
        click(200, 340);
        click(330, 380);
        waitStep(Tutorial.Step.BRUSH);
        shot("97_brush");
        key(InputConstants.KEY_0);
        check(ui.dialog == Dialog.BRUSH, "0 opens the brush");
        clickBlock(30, -32);
        waitStep(Tutorial.Step.PICTURE);
        shot("97_picture");
        press("selectionExportButton");
        check(ui.dialog == Dialog.EXPORT, "the viewfinder opens");
        key(InputConstants.KEY_ESCAPE);
        waitStep(Tutorial.Step.SEARCH);
        shot("97_search");
        press("searchButton");
        key(InputConstants.KEY_ESCAPE);
        waitStep(Tutorial.Step.CHUNKS);
        shot("97_chunks_contour");
        key(InputConstants.KEY_ESCAPE);
        check(ui.state.bounds() == null && ui.enabled(), "Esc clears the contour");
        shot("97_chunks");
        press("chunkMode");
        press("chunkMode");
        waitStep(Tutorial.Step.KEYS);
        shot("97_keys");
        press("tutorialRemove");
        check(ui.areas().size() == areas, "only the two practice areas are removed");
        cmd(InputConstants.KEY_Z);
        check(ui.areas().size() == areas + 2, "and one undo brings both back");
        press("tutorialDone");
        check(ui.tutorial.step == null, "Done ends it");
        clearScreen();
        tutorialPictures();
    }

    /** Every card at every check size in both languages. */
    private void tutorialPictures() throws Exception {
        for (String code : new String[] {"ru_ru", "en_us"}) {
            language(code);
            for (int[] at : SIZES) {
                size(at);
                ExactSelectionController ui = ui();
                clearScreen();
                String name = "97_" + code.substring(0, 2) + "_" + ui.screen.width + "x" + ui.screen.height + "_";
                c.runOnClient(mc -> ui.uiState.tutorialSeen = false);
                c.waitTicks(3);
                shot(name + "00_offer");
                c.runOnClient(mc -> ui.uiState.tutorialSeen = true);
                int w = ui.screen.width, h = ui.screen.height;
                press("toggle");
                c.runOnClient(mc -> ui.tutorial.start(Tutorial.Part.BASICS));
                c.waitTicks(15);
                shot(name + "01_enable");
                press("toggle");
                at(w * .25, h * .6);
                c.waitTicks(15);
                shot(name + "02_select");
                selectRect(w * .35, h * .6, w * .55, h * .74);
                waitStep(Tutorial.Step.ADJUST);
                c.waitTicks(12);
                shot(name + "03_adjust");
                press("tutorialNext");
                c.waitTicks(12);
                shot(name + "04_menu");
                SelectionBounds b = ui.state.bounds();
                rightClick((sx(b.minX()) + sx(b.maxX() + 1L)) / 2, (sy(b.minZ()) + sy(b.maxZ() + 1L)) / 2);
                waitStep(Tutorial.Step.SAVE);
                c.waitTicks(12);
                shot(name + "05_save");
                key(InputConstants.KEY_ESCAPE);
                press("tutorialNext");
                c.waitTicks(12);
                shot(name + "06_list");
                press("tutorialNext");
                c.waitTicks(12);
                shot(name + "07_rest");
                press("tutorialTry");
                c.waitTicks(12);
                shot(name + "08_contour");
                key(InputConstants.KEY_2);
                // Low on the right, clear of the card at every size.
                click(w * .8, h * .56);
                click(w * .91, h * .56);
                click(w * .86, h * .72);
                key(InputConstants.KEY_RETURN);
                c.waitTicks(12);
                check(ui.tutorial.unsavedContour(), "the contour waits to be saved at " + w);
                shot(name + "08b_contour_save");
                press("tutorialNext");
                String[] tools = {"09_ruler", "10_brush", "11_picture", "12_search", "13_chunks"};
                for (String tool : tools) {
                    c.waitTicks(12);
                    shot(name + tool);
                    press("tutorialNext");
                }
                c.waitTicks(12);
                check(ui.tutorial.step == Tutorial.Step.KEYS, "the sheet ends the tools");
                shot(name + "14_keys");
                press("tutorialDone");
                clearScreen();
            }
        }
        language("en_us");
        size(SIZES[0]);
        ExactSelectionController ui = ui();
        c.runOnClient(mc -> ui.focus(null));
    }

    void resize() throws Exception {
        ExactSelectionController ui = ui();
        selectRect(400, 120, 560, 300);
        press("areasButton");
        row(0);
        EditBox name = ui.field(ExactSelectionController.DialogField.AREA_NAME);
        clickWidget(name);
        in.typeChars("Typed");
        c.waitTick();
        String typed = ui.field(ExactSelectionController.DialogField.AREA_NAME).getValue();
        in.resizeWindow(1024, 640);
        c.waitTicks(3);
        check(
                ui.field(ExactSelectionController.DialogField.AREA_NAME)
                        .getValue()
                        .equals(typed),
                "a resize keeps typed text");
        Rect fit = ui.windows.dialogRect();
        check(
                ui.dialog == Dialog.AREAS
                        && fit.right() <= ui.screen.width
                        && fit.y() >= 0
                        && fit.bottom() <= ui.screen.height,
                "the window fits after a resize: " + fit);
        shot("61_small_areas");
        cmd(InputConstants.KEY_A);
        key(InputConstants.KEY_BACKSPACE);
        key(InputConstants.KEY_ESCAPE);
        c.waitTick();
        c.runOnClient(mc -> {
            ui.reset();
            ui.message = "";
            ui.toasts.shown.clear();
        });
        c.waitTick();
        selectRect(200, 100, 320, 180);
        for (int[] size : SIZES) {
            size(size);
            Rect bar = ui.hotbar.bar;
            String gui = ui.screen.width + "x" + ui.screen.height;
            check(
                    bar != null && bar.x() >= 0 && bar.right() <= ui.screen.width && bar.bottom() <= ui.screen.height,
                    "the hotbar fits " + gui + ": " + bar);
            Rect tip = ui.selectionTip.rect;
            check(
                    tip != null
                            && tip.x() >= 0
                            && tip.y() >= 0
                            && tip.right() <= ui.screen.width
                            && tip.bottom() <= bar.y(),
                    "the tooltip fits " + gui + ": " + tip);
            shot("62_size_" + gui);
            key(InputConstants.KEY_RETURN);
            Rect window = ui.windows.dialogRect();
            check(
                    ui.dialog == Dialog.AREA_NAME && window.bottom() <= ui.screen.height && window.y() >= 0,
                    "the new area window fits " + gui + ": " + window);
            shot("63_new_" + gui);
            key(InputConstants.KEY_ESCAPE);
            press("settingsButton");
            Rect settings = ui.windows.dialogRect();
            check(
                    ui.dialog == Dialog.SETTINGS && settings.y() >= 0 && settings.bottom() <= ui.screen.height,
                    "the settings fit " + gui + ": " + settings);
            shot("64_settings_" + gui);
            key(InputConstants.KEY_ESCAPE);
        }
        screens();
    }

    /** The window sizes the interface has to fit, as the GUI sees them: 800x450, 640x360, 480x270, 427x240. */
    private static final int[][] SIZES = {{1600, 900, 2}, {1920, 1080, 3}, {1920, 1080, 4}, {854, 480, 2}};

    private void size(int[] size) {
        in.resizeWindow(size[0], size[1]);
        c.runOnClient(mc -> {
            mc.options.guiScale().set(size[2]);
            mc.resizeGui();
        });
        c.waitTicks(5);
    }

    void language(String code) {
        c.runOnClient(mc -> {
            mc.getLanguageManager().setSelected(code);
            mc.options.languageCode = code;
            mc.reloadResourcePacks();
        });
        c.waitFor(mc -> mc.gui.overlay() == null, 2400);
        c.waitTicks(5);
    }

    /** Every window at every check size: what shows stays on the screen and nothing lies over anything else. */
    private void screens() throws Exception {
        ExactSelectionController ui = ui();
        clearScreen();
        SavedAreaStore.State kept = ui.areaStore.state();
        SavedAreaStore.Area port = searchData();
        for (String code : new String[] {"en_us", "ru_ru"}) {
            language(code);
            for (int[] size : SIZES) {
                size(size);
                screensAt(code.substring(0, 2) + "_" + ui.screen.width + "x" + ui.screen.height, port);
            }
        }
        language("en_us");
        size(SIZES[0]);
        clearScreen();
        c.runOnClient(mc -> ui.areaEdits.changeAreas(kept, "area_save"));
    }

    /** Closes whatever is open and puts the tools away. */
    private void clearScreen() {
        ExactSelectionController ui = ui();
        c.runOnClient(mc -> {
            ui.actionMenu.close();
            ui.dropdown.close();
            ui.colorPick.close();
            for (int i = 0; i < 5 && ui.dialog != Dialog.NONE; i++) ui.windows.cancelDialog();
            if (ui.rulerTool.mode) ui.rulerTool.clearRuler();
            ui.reset();
            ui.message = "";
            ui.toasts.shown.clear();
            ui.updateVisibility();
        });
        c.waitTick();
    }

    private void screensAt(String at, SavedAreaStore.Area port) throws Exception {
        ExactSelectionController ui = ui();
        int w = ui.screen.width, h = ui.screen.height;
        clearScreen();
        selectRect(w * .42, h * .2, w * .68, h * .55);
        fits(at + " frame");
        rightClick(w * .55, h * .38);
        fits(at + " menu");
        press("menuPlace");
        pause();
        fits(at + " exact");
        List<String> plates = c.computeOnClient(mc -> {
            List<Rect> frames = new ArrayList<>();
            for (var field : new ExactSelectionController.DialogField[] {
                ExactSelectionController.DialogField.WIDTH,
                ExactSelectionController.DialogField.LENGTH,
                ExactSelectionController.DialogField.CORNER_A,
                ExactSelectionController.DialogField.CORNER_B
            }) {
                SkinField box = (SkinField) ui.field(field);
                frames.add(new Rect(box.getX() - box.lead, box.getY(), box.getWidth() + box.lead, box.getHeight()));
            }
            List<String> found = new ArrayList<>();
            for (int i = 0; i < 4; i++)
                for (int j = i + 1; j < 4; j++)
                    if (frames.get(i).overlaps(frames.get(j))) found.add(frames.get(i) + " / " + frames.get(j));
            return found;
        });
        check(plates.isEmpty(), at + ": the fields' plates do not overlap " + plates);
        clearScreen();
        selectRect(w * .42, h * .2, w * .68, h * .55);
        key(InputConstants.KEY_RETURN);
        fits(at + " new");
        clearScreen();
        press("areasButton");
        fits(at + " areas");
        row(0);
        fits(at + " areas_one");
        cmd(InputConstants.KEY_A);
        pause();
        fits(at + " areas_several");
        clearScreen();
        c.runOnClient(mc -> ui.groupsWindow.openGroup(port.groupId()));
        c.waitTicks(2);
        fits(at + " group");
        c.runOnClient(mc -> ui.groupsWindow.openNew(Set.of(port.id())));
        c.waitTicks(2);
        fits(at + " group_new");
        clearScreen();
        press("pointsButton");
        fits(at + " waypoints");
        clearScreen();
        selectRect(w * .42, h * .2, w * .68, h * .55);
        press("selectionExportButton");
        fits(at + " picture");
        check(
                c.computeOnClient(mc -> {
                    Rect options = ui.mapExport.optionsRect(), frame = ui.mapExport.shownView();
                    return !options.overlaps(frame);
                }),
                at + ": the whole frame shows beside the choices");
        clearScreen();
        press("exchangeButton");
        fits(at + " exchange");
        clearScreen();
        press("brushButton");
        fits(at + " brush");
        click(w * .7, h * .4);
        c.waitTicks(5);
        fits(at + " brush_taken");
        clearScreen();
        press("settingsButton");
        fits(at + " settings");
        clearScreen();
        press("searchButton");
        fits(at + " search");
        searchFor("пор");
        fits(at + " search_found");
        Rect found = c.computeOnClient(mc -> ui.searchWindow.choiceRect(0));
        if (found != null) {
            rightClick(found.x() + 40, found.y() + 8);
            c.waitTicks(20);
            fits(at + " area_menu");
        }
        clearScreen();
        key(InputConstants.KEY_O);
        click(w * .4, h * .2);
        click(w * .7, h * .25);
        click(w * .55, h * .55);
        at(w * .45, h * .5);
        fits(at + " contour");
        key(InputConstants.KEY_ESCAPE);
        key(InputConstants.KEY_O);
        clearScreen();
        key(InputConstants.KEY_R);
        click(w * .4, h * .25);
        click(w * .7, h * .55);
        fits(at + " ruler");
        key(InputConstants.KEY_R);
        clearScreen();
    }

    /** A picture of the screen, and what on it lies outside, over something else, or has its label cut. */
    private void fits(String at) {
        shot("s_" + at.replace(' ', '_'));
        List<String> wrong = c.computeOnClient(mc -> {
            ExactSelectionController ui = ui();
            List<String> found = new ArrayList<>();
            boolean menu = ui.actionMenu.open;
            List<AbstractWidget> shown = ui.widgets.stream()
                    .filter(widget -> widget.visible && (!menu || ui.actionMenu.owns(widget)))
                    .toList();
            Rect window = ui.dialog == Dialog.NONE ? null : ui.windows.dialogRect();
            if (window != null && !inside(window, ui)) found.add("window outside " + window);
            Rect tip = ui.selectionTip.rect;
            if (!menu && window == null && tip != null && !inside(tip, ui)) found.add("tip outside " + tip);
            for (int i = 0; i < shown.size(); i++) {
                AbstractWidget a = shown.get(i);
                Rect r = new Rect(a.getX(), a.getY(), a.getWidth(), a.getHeight());
                String name = a.getMessage().getString() + " " + r;
                if (!inside(r, ui)) found.add("outside: " + name);
                // A button cuts its text once it is wider than the button less its frame and its icon.
                if (a instanceof SkinButton button
                        && (button.look == SkinButton.Look.BUTTON || button.look == SkinButton.Look.LAMP)) {
                    String label = button.getMessage().getString();
                    int room = button.getWidth()
                            - (button.look == SkinButton.Look.LAMP ? 21 : 6)
                            - (button.item == null ? 0 : 17);
                    if (!label.isEmpty() && mc.font.width(label) > room) found.add("cut: " + name);
                }
                for (int j = i + 1; j < shown.size(); j++) {
                    AbstractWidget b = shown.get(j);
                    if (a.getX() < b.getX() + b.getWidth()
                            && b.getX() < a.getX() + a.getWidth()
                            && a.getY() < b.getY() + b.getHeight()
                            && b.getY() < a.getY() + a.getHeight())
                        found.add("over: " + name + " / " + b.getMessage().getString() + " " + b.getX() + "," + b.getY()
                                + " " + b.getWidth() + "x" + b.getHeight());
                }
            }
            return found;
        });
        check(wrong.isEmpty(), at + ": " + wrong);
    }

    private static boolean inside(Rect r, ExactSelectionController ui) {
        return r.x() >= 0 && r.y() >= 0 && r.right() <= ui.screen.width && r.bottom() <= ui.screen.height;
    }

    /** Areas in a group, one of them hidden, and a waypoint, placed in the part of the map that shows. */
    SavedAreaStore.Area searchData() throws Exception {
        ExactSelectionController ui = ui();
        MapBridge.Frame frame = frame();
        int left = (int) frame.worldX(560), top = (int) frame.worldZ(110);
        int right = (int) frame.worldX(690), bottom = (int) frame.worldZ(190);
        int low = (int) frame.worldZ(230), lower = (int) frame.worldZ(300);
        String roads = UUID.randomUUID().toString();
        SavedAreaStore.Area port =
                SavedAreaStore.create("Порт", new SelectionBounds(left, top, right, bottom), 0x3CB4C8, 25, roads);
        c.runOnClient(mc -> {
            List<SavedAreaStore.Area> areas = List.of(
                    port,
                    SavedAreaStore.create("Маяк", new SelectionBounds(left, low, right, lower), 0xE0B84C, 25, null),
                    SavedAreaStore.create(
                                    "Склад", new SelectionBounds(right, low, right + 40, lower), 0x5CB85C, 25, roads)
                            .withVisible(false));
            List<SavedAreaStore.Group> groups =
                    List.of(new SavedAreaStore.Group(roads, "Транспорт", true, "piston", true));
            ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, groups), "area_save");
            if (ui.waypoints.all(ui.context).points().stream()
                    .noneMatch(p -> p.name().equals("Порт"))) ui.exactNumbers.createWaypoint(left, 70, bottom, "Порт");
            ui.toasts.shown.clear();
        });
        c.waitTick();
        return port;
    }

    void searchFor(String text) {
        EditBox box = ui().searchWindow.searchField;
        c.runOnClient(mc -> box.setValue(""));
        in.typeChars(text);
        c.waitTicks(2);
    }

    /** A click on the choice of the search box at {@code index}. */
    void choice(int index) {
        Rect r = c.computeOnClient(mc -> ui().searchWindow.choiceRect(index));
        check(r != null, "choice " + index + " shows");
        if (r != null) click(r);
    }

    /** The search box: by name, by coordinates, with nothing typed and with nothing found. */
    void search() throws Exception {
        ExactSelectionController ui = ui();
        SavedAreaStore.Area port = searchData();
        SearchWindow box = ui.searchWindow;
        // The key and its character arrive as a keyboard sends them.
        in.holdKey(InputConstants.KEY_J);
        in.typeChar('j');
        c.waitTick();
        in.releaseKey(InputConstants.KEY_J);
        pause();
        check(ui.dialog == Dialog.SEARCH, "J opens the search box");
        check(
                box.searchField.getValue().isEmpty() && ui.screen.getFocused() == box.searchField,
                "the field is focused and the key's letter is not in it: '" + box.searchField.getValue() + "'");
        check(w("areasButton").visible && w("searchButton").visible, "the hotbar stays under the box");
        searchFor("пор");
        shot("90_search_found");
        check(
                box.searchChoices.size() >= 2
                        && box.searchChoices.get(0).area() != null
                        && box.searchChoices.get(1).point() != null,
                "an area and a waypoint are found: " + box.searchChoices.size());
        key(InputConstants.KEY_DOWN);
        check(box.searchChosen == 1, "the down arrow moves on");
        key(InputConstants.KEY_UP);
        key(InputConstants.KEY_RETURN);
        c.waitTicks(20);
        check(
                ui.dialog == Dialog.AREAS && ui.areasWindow.selectedAreaIds.equals(Set.of(port.id())),
                "Enter on an area opens the Areas window at it");
        check(Math.abs(frame().cameraX() - port.geometry().bounds().centerX()) < 4, "and takes the map there");
        shot("90b_search_opened");
        key(InputConstants.KEY_ESCAPE);

        press("searchButton");
        searchFor("пор");
        Rect found = box.choiceRect(0);
        rightClick(found.x() + 40, found.y() + 8);
        c.waitTicks(20);
        check(
                ui.dialog == Dialog.NONE && ui.actionMenu.open && w("menuBorders").visible,
                "a right click on a found area opens its menu");
        shot("90c_search_menu");
        key(InputConstants.KEY_ESCAPE);

        press("searchButton");
        check(ui.dialog == Dialog.SEARCH && box.searchField.getValue().isEmpty(), "the slot opens it, empty");
        shot("91_search_start");
        check(box.searchChoices.get(0).name().equals("Порт"), "the area just opened is recent");
        // Recent, the group, what is hidden, the settings, the two parts of the tutorial.
        check(box.searchChoices.size() == 6, "six things to choose: " + box.searchChoices.size());
        choice(2);
        check(
                ui.dialog == Dialog.NONE && ui.areas().stream().allMatch(SavedAreaStore.Area::visible),
                "the hidden areas are shown again");
        cmd(InputConstants.KEY_Z);
        check(ui.areas().stream().filter(area -> !area.visible()).count() == 1, "in one undo step");

        press("searchButton");
        choice(1);
        check(ui.dialog == Dialog.AREAS && ui.areasWindow.tab.equals(port.groupId()), "a group's button opens its tab");
        key(InputConstants.KEY_ESCAPE);

        int x = (int) port.geometry().bounds().centerX(),
                z = (int) port.geometry().bounds().centerZ();
        key(InputConstants.KEY_J);
        searchFor(x + " " + z);
        shot("92_search_place");
        check(
                box.searchChoices.size() == 4 && box.searchChoices.get(3).name().equals("Порт"),
                "coordinates offer three things and name the area there: " + box.searchChoices.size());
        int before = points().size();
        choice(1);
        check(points().size() == before + 1 && ui.dialog == Dialog.NONE, "a waypoint is placed there");
        cmd(InputConstants.KEY_Z);
        check(points().size() == before, "and undone");
        key(InputConstants.KEY_J);
        searchFor(x + " " + z);
        choice(2);
        check(ui.state.phase() == Phase.PREVIEW, "a corner of a selection is put there: " + ui.state.phase());
        key(InputConstants.KEY_J);
        searchFor((x + 30) + " " + (z + 20));
        choice(2);
        SelectionBounds made = ui.state.bounds();
        check(
                ui.state.phase() == Phase.SELECTED && made != null && made.minX() == x && made.maxZ() == z + 20,
                "and the second one ends it: " + made);
        c.runOnClient(mc -> ui.reset());

        key(InputConstants.KEY_J);
        searchFor("Маяг");
        shot("93_search_nothing");
        check(box.searchChoices.size() == 1, "nothing is found, a near name is offered");
        key(InputConstants.KEY_RETURN);
        check(box.searchField.getValue().equals("Маяк"), "Enter takes it");
        key(InputConstants.KEY_ESCAPE);
        check(ui.dialog == Dialog.NONE, "Esc closes the box");
        press("searchButton");
        press("searchButton");
        check(ui.dialog == Dialog.NONE, "and so does its slot");
    }

    void russian() throws Exception {
        ExactSelectionController ui = ui();
        c.runOnClient(mc -> {
            mc.getLanguageManager().setSelected("ru_ru");
            mc.options.languageCode = "ru_ru";
            mc.reloadResourcePacks();
        });
        c.waitFor(mc -> mc.gui.overlay() == null, 2400);
        c.waitTicks(5);
        shot("70_ru_tool_on");
        selectRect(400, 120, 560, 300);
        shot("71_ru_selected");
        rightClick(480, 210);
        shot("72_ru_menu");
        press("menuSave");
        shot("73_ru_new_area");
        key(InputConstants.KEY_ESCAPE);
        press("areasButton");
        row(0);
        shot("74_ru_areas");
        key(InputConstants.KEY_ESCAPE);
        SavedAreaStore.State kept = ui.areaStore.state();
        c.runOnClient(mc -> ui.areaEdits.changeAreas(ui.areaEdits.areaState(List.of(), ui.groups()), "area_delete"));
        press("areasButton");
        check(
                w("saveSelectionButton").visible && !w("areaSearch").visible,
                "an empty list offers to save the waiting selection");
        shot("74b_ru_areas_empty");
        key(InputConstants.KEY_ESCAPE);
        cmd(InputConstants.KEY_Z);
        check(ui.areaStore.state().areas().equals(kept.areas()), "the areas are back");
        searchData();
        selectRect(400, 320, 560, 400);
        key(InputConstants.KEY_J);
        searchFor("пор");
        shot("81_ru_search_found");
        key(InputConstants.KEY_RETURN);
        c.waitTicks(20);
        key(InputConstants.KEY_ESCAPE);
        key(InputConstants.KEY_J);
        shot("82_ru_search_start");
        searchFor("496 -144");
        shot("83_ru_search_place");
        searchFor("Маяг");
        shot("84_ru_search_nothing");
        key(InputConstants.KEY_ESCAPE);
        press("settingsButton");
        shot("75_ru_settings");
        press("areasButton");
        press("newGroupTab");
        shot("76_ru_groups");
        key(InputConstants.KEY_ESCAPE);
        key(InputConstants.KEY_ESCAPE);
        key(InputConstants.KEY_R);
        click(600, 60);
        click(700, 120);
        shot("77_ru_ruler");
        key(InputConstants.KEY_ESCAPE);
        key(InputConstants.KEY_ESCAPE);
        check(ui.enabled(), "still on after the language change");
        in.resizeWindow(854, 480);
        c.waitTicks(3);
        shot("78_ru_small_map");
        press("areasButton");
        shot("79_ru_small_areas");
        key(InputConstants.KEY_ESCAPE);
        press("settingsButton");
        shot("80_ru_small_settings");
        key(InputConstants.KEY_ESCAPE);
        key(InputConstants.KEY_J);
        shot("85_ru_small_search_start");
        searchFor("пор");
        shot("86_ru_small_search_found");
        check(
                ui.windows.dialogRect().bottom() <= w("searchButton").getY(),
                "on a low screen the box ends above the hotbar");
        check(ui.searchWindow.choiceRect(2) != null, "and three lines of what was found show");
        key(InputConstants.KEY_ESCAPE);
    }
}
