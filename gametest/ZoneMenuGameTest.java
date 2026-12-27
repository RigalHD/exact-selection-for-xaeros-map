package dev.exactselection;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.sounds.SoundSource;
import xaero.map.controls.ControlsRegister;
import xaero.map.gui.GuiMap;

public class ZoneMenuGameTest extends MapUiGameTest {
    private String clipboard() {
        return c.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        c = context;
        in = c.getInput();
        if (!wanted("zone menu")) return;
        c.runOnClient(mc ->
                mc.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0));
        String saved = c.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
        try (TestSingleplayerContext w = c.worldBuilder().create()) {
            waitForChunks(w);
            in.resizeWindow(1600, 900);
            c.runOnClient(mc -> {
                mc.options.guiScale().set(2);
                mc.resizeGui();
            });
            c.waitTicks(10);
            in.pressKey(ControlsRegister.keyOpenMap);
            c.waitForScreen(GuiMap.class);
            c.waitTicks(25);
            section("zone menu", this::zoneMenu);
        } finally {
            c.runOnClient(mc -> mc.keyboardHandler.setClipboard(saved == null ? "" : saved));
        }
        System.out.println("E2E: RESULT passed=" + passed + " failed=" + failures.size());
        for (String f : failures) System.out.println("E2E: FAILED: " + f);
    }

    private void zoneMenu() throws Exception {
        ExactSelectionController ui = ui();
        // Copy rounding is remembered between sessions; the checks below expect the default.
        c.runOnClient(mc -> ui.autosave.setRounding(ModSettings.Rounding.DOWN));
        press("toggle");
        // The panel's view is remembered between sessions; the expanded one would cover the route below.
        c.runOnClient(mc -> {
            MapBridge.Frame f = ui.bridge.exactselection$frame();
            int x1 = (int) f.worldX(420), z1 = (int) f.worldZ(120), x2 = (int) f.worldX(540), z2 = (int) f.worldZ(260);
            var group = new SavedAreaStore.Group("g", "Магазины", true);
            var zone = SavedAreaStore.create("Главное здание", new SelectionBounds(x1, z1, x2, z2), 0x8855AA, 25, "g");
            var route = SavedAreaStore.create(
                    "Дорога",
                    new PolylineGeometry(List.of(new GridPoint(x1 - 60, z1), new GridPoint(x1 - 30, z2))),
                    0x55AA55,
                    25,
                    null);
            ui.areaEdits.changeAreas(ui.areaEdits.areaState(List.of(zone, route), List.of(group)), "area_save");
        });
        SavedAreaStore.Area zone = ui.areas().get(0);
        at(480, 190);
        shot("z0_hover");
        rightClick(480, 190);
        check(
                ui.actionWheel.quickMenu
                        && w("quickMenuEdit").visible
                        && w("quickMenuName").visible
                        && w("quickInfoSize").visible,
                "a right click on a zone opens its wheel");
        shot("z1_menu");
        press("quickInfoSize");
        check(
                Long.toString((long) zone.geometry().area()).equals(clipboard()) && ui.actionWheel.quickMenu,
                "a click in the middle copies the area and keeps the wheel: " + clipboard());
        shot("z2_copied");
        press("quickMenuName");
        check(
                ui.dialog == Dialog.AREAS
                        && ui.screen.getFocused() == ui.field(ExactSelectionController.DialogField.AREA_NAME),
                "Name opens the Areas window at the zone's name");
        key(InputConstants.KEY_ESCAPE);
        rightClick(480, 190);
        press("quickMenuGroup");
        check(ui.dialog == Dialog.AREAS && ui.dropdown.isOpen(), "Group opens the list of groups");
        shot("z2b_group");
        key(InputConstants.KEY_ESCAPE);
        key(InputConstants.KEY_ESCAPE);
        rightClick(480, 190);
        press("quickMenuColor");
        check(ui.dialog == Dialog.AREAS && ui.colorPick.isOpen(), "Color opens the popup for a color of one's own");
        shot("z2c_color");
        key(InputConstants.KEY_ESCAPE);
        key(InputConstants.KEY_ESCAPE);
        rightClick(480, 190);
        key(InputConstants.KEY_ESCAPE);
        check(!ui.actionWheel.quickMenu, "Esc closes the wheel");
        SavedAreaStore.Area route = ui.areas().get(1);
        GridPoint a = route.geometry().vertices().get(0),
                b = route.geometry().vertices().get(1);
        rightClick((sx(a.x()) + sx(b.x())) / 2, (sy(a.z()) + sy(b.z())) / 2);
        check(
                ui.actionWheel.quickMenu
                        && w("quickInfoSize").visible
                        && !w("quickMenuEdit").active
                        && !w("quickMenuPicture").active,
                "a route's borders and picture are not offered");
        shot("z3_route");
        press("quickInfoSize");
        check(
                clipboard().equals(String.valueOf((long) route.geometry().perimeter())),
                "a click copies the route's length: " + clipboard());
        key(InputConstants.KEY_ESCAPE);
        c.runOnClient(mc -> {
            mc.getLanguageManager().setSelected("ru_ru");
            mc.options.languageCode = "ru_ru";
            mc.reloadResourcePacks();
        });
        c.waitFor(mc -> mc.gui.overlay() == null, 2400);
        c.waitTicks(5);
        rightClick(480, 190);
        shot("z4_ru");
        key(InputConstants.KEY_ESCAPE);
        rightClick(ui.screen.width - 60, ui.screen.height - 20);
        selectEdge();
    }

    /** Near the corner of the screen the menu must stay on screen. */
    private void selectEdge() throws Exception {
        ExactSelectionController ui = ui();
        c.runOnClient(mc -> {
            MapBridge.Frame f = ui.bridge.exactselection$frame();
            int x1 = (int) f.worldX(ui.screen.width - 150),
                    z1 = (int) f.worldZ(ui.screen.height - 90),
                    x2 = (int) f.worldX(ui.screen.width - 40),
                    z2 = (int) f.worldZ(ui.screen.height - 30);
            var corner = SavedAreaStore.create("В углу", new SelectionBounds(x1, z1, x2, z2), 0xAA5555, 25, null);
            List<SavedAreaStore.Area> all = new java.util.ArrayList<>(ui.areas());
            all.add(corner);
            ui.areaEdits.changeAreas(ui.areaEdits.areaState(all, ui.groups()), "area_save");
        });
        rightClick(ui.screen.width - 50, ui.screen.height - 40);
        var d = w("quickMenuDelete");
        check(
                ui.actionWheel.quickMenu
                        && d.getY() + d.getHeight() <= ui.screen.height
                        && d.getX() + d.getWidth() <= ui.screen.width,
                "the menu stays on screen in a corner");
        shot("z5_corner");
    }
}
