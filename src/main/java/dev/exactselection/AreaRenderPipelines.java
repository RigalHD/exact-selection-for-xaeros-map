package dev.exactselection;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * The render pipeline for area fills and outlines on the minimap: the GUI's translucent pipeline without depth test,
 * drawing triangles in either winding.
 */
public final class AreaRenderPipelines {
    // spotless:off
    //? if >=26.2 {
    public static final RenderPipeline COLOR = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("xaero_exact_selection", "pipeline/area_color"))
            .withPrimitiveTopology(com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES)
            .withCull(false)
            .build();
    //?} else if >=26.1 {
    /*public static final RenderPipeline COLOR = RenderPipeline.builder(RenderPipelines.GUI_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath("xaero_exact_selection", "pipeline/area_color"))
            .withVertexFormat(
                    com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR,
                    com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES)
            .withCull(false)
            .build();
    *///?} else {
    /*public static final RenderPipeline COLOR = RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("xaero_exact_selection", "pipeline/area_color"))
            .withVertexShader("core/gui")
            .withFragmentShader("core/gui")
            .withUniform("DynamicTransforms", com.mojang.blaze3d.shaders.UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", com.mojang.blaze3d.shaders.UniformType.UNIFORM_BUFFER)
            .withVertexFormat(
                    com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR,
                    com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES)
            .withBlend(com.mojang.blaze3d.pipeline.BlendFunction.TRANSLUCENT)
            .withDepthTestFunction(com.mojang.blaze3d.platform.DepthTestFunction.NO_DEPTH_TEST)
            .withDepthWrite(false)
            .withCull(false)
            .build();
    *///?}
    // spotless:on

    private AreaRenderPipelines() {}
}
