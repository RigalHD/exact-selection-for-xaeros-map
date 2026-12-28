package dev.exactselection;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.world.phys.Vec3;
import xaero.hud.minimap.element.render.over.MinimapElementOverMapRendererHandler;

public final class AreaRenderingCheck {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static double luminance(int rgb) {
        double[] weights = {0.2126, 0.7152, 0.0722};
        double sum = 0;
        for (int i = 0; i < 3; i++) {
            double s = (rgb >> (16 - 8 * i) & 0xFF) / 255.0;
            sum += weights[i] * (s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    public static void main(String[] args) {
        require(
                RenderPipelines.GUI.isCull(),
                "Regression case changed: native GUI no longer culls reverse-facing triangles");
        require(!AreaRenderPipelines.COLOR.isCull(), "Area triangles are still subject to face culling");
        // spotless:off
        //? if >=26.2 {
        require(
                AreaRenderPipelines.COLOR.getPrimitiveTopology()
                        == com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES,
                "Area pipeline has the wrong topology");
        require(
                AreaRenderPipelines.COLOR.getBindGroupLayouts().equals(RenderPipelines.GUI.getBindGroupLayouts()),
                "Area pipeline is missing GUI transform uniforms");
        //?} else {
        /*require(
                AreaRenderPipelines.COLOR.getVertexFormatMode() == com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES,
                "Area pipeline has the wrong topology");
        require(
                AreaRenderPipelines.COLOR.getUniforms().equals(RenderPipelines.GUI.getUniforms()),
                "Area pipeline is missing GUI transform uniforms");
        *///?}
        //? if >=26.3 {
        require(
                AreaRenderPipelines.COLOR.getShaders().equals(RenderPipelines.GUI.getShaders()),
                "Area shader does not match the GUI vertex data");
        //?} else {
        /*require(
                AreaRenderPipelines.COLOR.getVertexShader().equals(RenderPipelines.GUI.getVertexShader()),
                "Area shader does not match the GUI vertex data");
        *///?}
        // spotless:on
        Vec3 center = new Vec3(-29999000.75, 64, 29999000.25);
        for (double angle : new double[] {0, Math.PI / 2, Math.PI, Math.PI * 1.5, 0.33, -1.27}) {
            for (double zoom : new double[] {0.125, 0.5, 1, 2, 8}) {
                for (double[] delta : new double[][] {{0, 0}, {11.25, -53.75}, {-75.5, 22.25}, {99.9, 88.8}}) {
                    PoseStack pose = new PoseStack();
                    double[] partial = new double[2];
                    double sin = Math.sin(angle), cos = Math.cos(angle);
                    MinimapElementOverMapRendererHandler.translatePosition(
                            pose, 100000, 100000, 100000, 100000, sin, cos, delta[0], delta[1], zoom, false, partial);
                    ScreenGeometry.Point point = MinimapAreaOverlay.project(
                            center.x + delta[0], center.z + delta[1], center, sin, cos, zoom);
                    double expectedX = pose.last().pose().m30() + partial[0];
                    double expectedY = pose.last().pose().m31() + partial[1];
                    require(
                            Math.abs(point.x() - expectedX) < 1.0E-6 && Math.abs(point.y() - expectedY) < 1.0E-6,
                            "Area projection diverges from native Xaero at angle=" + angle + " zoom=" + zoom);
                }
            }
        }
        List<ScreenGeometry.Point> viewport = MinimapAreaOverlay.viewport(50, 50, true);
        List<ScreenGeometry.Point> covering = List.of(
                new ScreenGeometry.Point(-100, -100),
                new ScreenGeometry.Point(100, -100),
                new ScreenGeometry.Point(100, 100),
                new ScreenGeometry.Point(-100, 100));
        List<ScreenGeometry.Point> clipped = ScreenGeometry.clipPolygon(covering, viewport);
        require(clipped.size() >= 32, "Clipping removed an area enclosing the whole minimap");
        for (var point : clipped)
            require(Math.hypot(point.x(), point.y()) <= 50.0, "Area fill escaped the circular minimap mask");
        // A side a million units long is cut into dashes only where it is on screen: 41 of them across 400 units, a
        // quad of four vertices and two fading edges each.
        GeometryScreenRenderer.Batch dashes = new GeometryScreenRenderer.Batch(new org.joml.Matrix3x2f(), 400, 300);
        dashes.dashed(new ScreenGeometry.Point(-500000, 100), new ScreenGeometry.Point(500000, 100), 0.5, 6, 4, 0, -1);
        GuiRenderState drawn = new GuiRenderState();
        dashes.submit(drawn);
        int[] vertices = {0};
        drawn.forEachElement(
                element -> vertices[0] += ((GeometryScreenRenderer.GeometryState) element).count(),
                GuiRenderState.TraverseRange.ALL);
        require(vertices[0] > 0 && vertices[0] <= 41 * 12, "Dashes are cut off screen: " + vertices[0] + " vertices");
        for (int color : AreaPalette.COLORS) {
            int light = Skin.readable(color);
            require(light >>> 24 == 255 && luminance(light) >= 0.45, "Unreadable label for " + color);
            require(luminance(color) < 0.45 || (light & 0xFFFFFF) == color, "A light color was changed: " + color);
        }
        System.out.println("PASS: non-culling area pipeline, native Xaero projection, and minimap clipping");
    }
}
