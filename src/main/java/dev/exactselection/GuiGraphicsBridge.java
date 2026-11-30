package dev.exactselection;

import net.minecraft.client.renderer.state.gui.GuiRenderState;

/** Gives the renderer the GUI render state of a GuiGraphicsExtractor; implemented by GuiGraphicsMixin. */
public interface GuiGraphicsBridge {
    GuiRenderState exactselection$renderState();
}
