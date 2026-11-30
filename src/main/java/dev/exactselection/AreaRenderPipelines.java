package dev.exactselection;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * The render pipeline for area fills and outlines on the minimap: the GUI's translucent pipeline without depth test,
 * drawing triangles in either winding.
 */
public final class AreaRenderPipelines {
    public static final RenderPipeline COLOR = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("xaero_exact_selection", "pipeline/area_color"))
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withCull(false)
            .build();

    private AreaRenderPipelines() {}
}
