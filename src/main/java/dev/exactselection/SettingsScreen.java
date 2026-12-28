package dev.exactselection;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** The settings shared with the map's window, opened from Mod Menu: what saves at once and how numbers are rounded. */
final class SettingsScreen extends Screen {
    private static final int PANEL_WIDTH = 234, PANEL_HEIGHT = 186;

    private final Screen parent;
    private final ModSettings settings =
            ModSettings.load(FabricLoader.getInstance().getConfigDir());
    private SettingsControls controls;

    SettingsScreen(Screen parent) {
        super(Component.translatable("exactselection.settings_title"));
        this.parent = parent;
    }

    private int left() {
        return (width - PANEL_WIDTH) / 2;
    }

    private int top() {
        return (height - PANEL_HEIGHT) / 2;
    }

    @Override
    protected void init() {
        int x = left() + 8, y = top();
        controls = new SettingsControls(settings, this::addRenderableWidget);
        controls.layout(x, y + 43, x, y + 118);
        controls.update();
        SkinButton done = SkinButton.of(Skin.Kind.NORMAL, null, CommonComponents.GUI_DONE, b -> onClose());
        ExactSelectionController.place(done, x, y + 158, PANEL_WIDTH - 16, 20);
        addRenderableWidget(done);
    }

    private void renderPanel(GuiGraphicsExtractor g) {
        int x = left(), y = top();
        controls.update();
        Skin.window(g, x, y, PANEL_WIDTH, PANEL_HEIGHT);
        g.text(font, title, x + 8, y + 9, Skin.TITLE, true);
        controls.render(g, font, x + 8, y + 31, x + 8, y + 106);
    }

    // spotless:off
    //? if >=26.1 {
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        renderPanel(graphics);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }
    //?} else {
    /*@Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        renderPanel(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
    *///?}
    // spotless:on

    @Override
    public void onClose() {
        Platform.setScreen(minecraft, parent);
    }
}
