package dev.exactselection;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * The switch that turns the tool on, under Xaero's gear: a pixel icon with no button behind it, which rises a pixel and
 * dims under the pointer, as Xaero's own map buttons do.
 */
final class ToolToggle extends Button {
    /** Xaero's tints for its map buttons: under the pointer and unavailable. */
    private static final int HOVER = 0xFFE6E6E6, INACTIVE = 0xFF404040;
    /** A piece of the map in a selection frame: in color while the tool is on, grey while it is off. */
    private static final Identifier ON = Skin.sprite("item/tool"), OFF = Skin.sprite("item/tool_off");

    private final ExactSelectionController ui;

    ToolToggle(ExactSelectionController ui) {
        super(0, 0, 0, 0, Component.empty(), button -> ui.toggle(), DEFAULT_NARRATION);
        this.ui = ui;
        setTooltip(Tooltip.create(ui.tr("title")));
    }

    @Override
    // spotless:off
    //? if >=26.1 {
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
    //?} else {
    /*protected void renderContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
    *///?}
    // spotless:on
        boolean on = ui.enabled(), raised = active && isHovered();
        g.blitSprite(
                RenderPipelines.GUI_TEXTURED,
                on ? ON : OFF,
                getX() + (getWidth() - Item.SIZE) / 2,
                getY() + (getHeight() - Item.SIZE) / 2 - (raised ? 1 : 0),
                Item.SIZE,
                Item.SIZE,
                !active ? INACTIVE : raised ? HOVER : -1);
    }
}
