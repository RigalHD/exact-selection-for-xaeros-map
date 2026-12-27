package dev.exactselection;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Shows every piece of the dark inventory on one screen, so a change of the look is seen in one picture. */
public class SkinGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        context.getInput().resizeWindow(1600, 900);
        context.runOnClient(mc -> {
            mc.options.guiScale().set(2);
            mc.resizeGui();
            Platform.setScreen(mc, new Gallery());
        });
        context.waitTicks(5);
        context.takeScreenshot("skin_gallery");
        // The game checks that every scenario ends where it began.
        context.runOnClient(mc -> Platform.setScreen(mc, new TitleScreen()));
        System.out.println("E2E: RESULT passed=1 failed=0");
    }

    private static final class Gallery extends Screen {
        Gallery() {
            super(Component.literal("Gallery"));
        }

        private <T extends AbstractWidget> T place(T widget, int x, int y, int width, int height) {
            widget.setRectangle(width, height, x, y);
            return addRenderableWidget(widget);
        }

        @Override
        protected void init() {
            int x = 40, y = 60;
            for (Skin.Kind kind : Skin.Kind.values()) {
                SkinButton button = SkinButton.of(kind, null, Component.literal("Сохранить"), b -> {});
                button.active = kind != Skin.Kind.OFF;
                place(button, x, y, 70, Skin.BUTTON_HEIGHT);
                x += 74;
            }
            x = 40;
            y += 26;
            place(SkinButton.of(Skin.Kind.NORMAL, Item.FEATHER, Component.literal("Границы"), b -> {}), x, y, 80, 20);
            place(SkinButton.of(Skin.Kind.DANGER, Item.LAVA, Component.literal("Удалить"), b -> {}), x + 84, y, 80, 20);
            SkinButton cut =
                    SkinButton.of(Skin.Kind.NORMAL, null, Component.literal("Очень длинное название"), b -> {});
            place(cut, x + 168, y, 80, 20);
            place(
                    new SkinButton(SkinButton.Look.DROPDOWN, Item.EMERALD, Component.literal("Город"), b -> {}),
                    x + 252,
                    y,
                    100,
                    18);
            y += 26;
            SkinButton on = new SkinButton(SkinButton.Look.LAMP, null, Component.literal("На карте"), b -> {});
            on.on = true;
            place(on, x, y, 90, 18);
            place(
                    new SkinButton(SkinButton.Look.LAMP, null, Component.literal("На миникарте"), b -> {}),
                    x + 94,
                    y,
                    100,
                    18);
            SkinField field = place(new SkinField(font, Component.literal("Имя")), x + 200, y, 100, 18);
            field.setValue("Старый квартал");
            SkinField focused = place(new SkinField(font, Component.literal("Поиск")), x + 306, y, 80, 18);
            focused.setHint(Component.literal("Поиск").withColor(Skin.PLACEHOLDER));
            setInitialFocus(focused);
            y += 26;
            SkinSlider slider = place(new SkinSlider(Component.literal("Заливка"), p -> {}, () -> {}), x, y, 150, 18);
            slider.show(35);
            slider.color = 0xFF6BB5;
            y += 26;
            int i = 0;
            for (int color : AreaPalette.COLORS) {
                SkinButton dye = new SkinButton(SkinButton.Look.SLOT, Item.DYE, Component.empty(), b -> {});
                dye.itemColor = color;
                dye.on = i == 3;
                place(dye, x + i % 12 * 18, y + i / 12 * 18, 18, 18);
                i++;
            }
            y += 44;
            i = 0;
            for (Item item : Item.values()) {
                SkinButton slot = new SkinButton(SkinButton.Look.HOTBAR, item, Component.empty(), b -> {});
                slot.on = i == 1;
                slot.active = i != 4;
                slot.digit = i < 9 ? Integer.toString(i + 1) : "";
                place(slot, x + i % 14 * 20, y + i / 14 * 24, 20, 20);
                i++;
            }
            String[][] glyphs = {
                PixelIcons.UNDO,
                PixelIcons.REDO,
                PixelIcons.MAGNET,
                PixelIcons.PLUS,
                PixelIcons.CHECK,
                PixelIcons.UP,
                PixelIcons.DOWN,
                PixelIcons.LEFT,
                PixelIcons.RIGHT,
                PixelIcons.COPY
            };
            for (i = 0; i < glyphs.length; i++) {
                SkinButton slot = new SkinButton(SkinButton.Look.HOTBAR, null, Component.empty(), b -> {});
                slot.glyph = glyphs[i];
                slot.active = i != 1;
                if (i == 2) slot.glyphColor = 0xFFFF6B6B;
                place(slot, x + i * 20, y + 50, 20, 20);
            }
        }

        private void pieces(GuiGraphicsExtractor g) {
            g.fill(0, 0, width, height, 0xFF6A8F4E);
            Skin.window(g, 30, 30, 420, 260);
            g.text(font, "Тёмный «Инвентарь»", 38, 40, Skin.TITLE, true);
            for (int i = 0; i < 3; i++) {
                Skin.row(g, 470, 30 + i * 20, 150, Skin.ROW_HEIGHT, i == 1, i == 2);
                Item.MAP.draw(g, 472, 31 + i * 20);
                g.text(font, "Старый квартал", 492, 36 + i * 20, i == 1 ? Skin.CHOSEN_TEXT : Skin.TEXT, false);
            }
            Skin.scrollbar(g, 624, 30, 119, 0.5, 0.4);
            Skin.Tip tip = new Skin.Tip(
                    Component.literal("Выделение 128 × 96"),
                    Skin.AQUA,
                    List.of(
                            Skin.Tip.Line.value(Component.literal("Площадь"), "12 288"),
                            Skin.Tip.Line.value(Component.literal("Периметр"), "448"),
                            Skin.Tip.Line.GAP,
                            Skin.Tip.Line.note(Component.literal("Enter — сохранить"), Skin.GREEN)));
            tip.draw(g, font, 470, 160, tip.width(font), -2);
            Skin.mapLabel(g, font, "Порт", 520, 240, 0xFF8CC0FF, false);
            Skin.mapLabel(g, font, "Рынок", 580, 240, 0xFFFF8FC8, true);
            Skin.hints(
                    g,
                    font,
                    Component.literal("Рамка"),
                    List.of(
                            new Skin.Hint("Enter", Component.literal("сохранить")),
                            new Skin.Hint("ПКМ", Component.literal("действия")),
                            new Skin.Hint("J", Component.literal("поиск"))),
                    width / 2,
                    330);
        }

        // spotless:off
        //? if >=26.1 {
        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            pieces(g);
            super.extractRenderState(g, mouseX, mouseY, delta);
        }
        //?} else {
        /*@Override
        public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            pieces(g);
            super.render(g, mouseX, mouseY, delta);
        }
        *///?}
        // spotless:on
    }
}
