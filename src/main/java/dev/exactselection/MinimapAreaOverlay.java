package dev.exactselection;

import static dev.exactselection.ModLog.LOG;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import dev.exactselection.SavedAreaStore.State;
import dev.exactselection.ScreenGeometry.Point;
import dev.exactselection.ScreenGeometry.Vertex;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import xaero.hud.minimap.element.render.MinimapElementGraphics;
import xaero.hud.minimap.element.render.MinimapElementRendererHandler;
import xaero.lib.client.graphics.util.ImmediateRenderUtil;
import xaero.map.MapProcessor;
import xaero.map.WorldMapSession;
import xaero.map.world.MapDimension;
import xaero.map.world.MapWorld;

/**
 * Saved areas on Xaero's minimap, drawn before its own elements; it reads the areas of the dimension the minimap shows.
 */
public final class MinimapAreaOverlay {
    private static final class StoreHolder {
        private static final SavedAreaStore STORE =
                new SavedAreaStore(FabricLoader.getInstance().getConfigDir());
    }

    private static boolean loadErrorLogged, drawErrorLogged;

    private MinimapAreaOverlay() {}

    private static boolean unsupported;

    /** Draws saved areas on the minimap; an unsupported Minimap version turns the overlay off instead of crashing. */
    public static void render(
            Object handler,
            Object centerObject,
            Object dimensionObject,
            double zoom,
            double ps,
            double pc,
            int halfViewW,
            int halfViewH,
            boolean circle) {
        if (unsupported) return;
        try {
            renderAreas(handler, centerObject, dimensionObject, zoom, ps, pc, halfViewW, halfViewH, circle);
        } catch (LinkageError error) {
            unsupported = true;
            LOG.warn("This Xaero's Minimap version is not supported; areas are not drawn on the minimap", error);
        } catch (RuntimeException error) {
            // Skip this frame rather than break the minimap; the error may be passing, so the overlay stays on.
            if (!drawErrorLogged) {
                drawErrorLogged = true;
                LOG.warn("Could not draw saved areas on the minimap", error);
            }
        }
    }

    private static void renderAreas(
            Object handler,
            Object centerObject,
            Object dimensionObject,
            double zoom,
            double ps,
            double pc,
            int halfViewW,
            int halfViewH,
            boolean circle) {
        if (!(centerObject instanceof Vec3 center) || !(dimensionObject instanceof ResourceKey<?> rawDimension)) return;
        WorldMapSession mapSession = WorldMapSession.getCurrentSession();
        if (mapSession == null) return;
        MapProcessor processor = mapSession.getMapProcessor();
        MapWorld mapWorld = processor.getMapWorld();
        if (mapWorld == null || !processor.isMapWorldUsable()) return;
        @SuppressWarnings("unchecked")
        ResourceKey<Level> dimension = (ResourceKey<Level>) rawDimension;
        MapDimension mapDimension = mapWorld.getDimension(dimension);
        if (mapDimension == null) return;
        SavedAreaStore store = StoreHolder.STORE;
        try {
            store.useContext(new MapBridge.Context(
                    mapWorld, processor.getCurrentWorldId(), dimension, mapDimension.getCurrentMultiworld()));
            loadErrorLogged = false;
        } catch (IOException e) {
            if (!loadErrorLogged) {
                LOG.error("Could not load saved areas for the minimap", e);
                loadErrorLogged = true;
            }
            return;
        }
        State state = store.state();
        if (!state.showOnMinimap() || halfViewW < 1 || halfViewH < 1 || zoom <= 0) return;
        MinimapElementGraphics graphics = ((MinimapElementRendererHandler) handler).getGuiGraphics();
        Matrix4f matrix = graphics.pose().last().pose();
        ScreenGeometry.View view = new ScreenGeometry.View(viewport(halfViewW, halfViewH, circle));
        Map<String, Boolean> groupVisibility = new HashMap<>();
        for (Group group : state.groups()) groupVisibility.put(group.id(), group.minimap());
        List<Area> shown = new ArrayList<>();
        for (Area area : state.areas()) {
            if (!area.visible()) continue;
            if (!groupVisibility.getOrDefault(area.groupId(), true)) continue;
            GeometryBounds bounds = area.geometry().bounds();
            List<Point> boundsCorners = List.of(
                    project(bounds.minX(), bounds.minZ(), center, ps, pc, zoom),
                    project(bounds.maxX(), bounds.minZ(), center, ps, pc, zoom),
                    project(bounds.maxX(), bounds.maxZ(), center, ps, pc, zoom),
                    project(bounds.minX(), bounds.maxZ(), center, ps, pc, zoom));
            if (!outsideView(boundsCorners, halfViewW, halfViewH)) shown.add(area);
        }
        Projection projection = (x, z) -> project(x, z, center, ps, pc, zoom);
        draw(matrix, fills(view, projection, shown));
        draw(matrix, outlines(view, projection, shown));
    }

    private interface Projection {
        Point of(long x, long z);
    }

    static Point project(double x, double z, Vec3 center, double ps, double pc, double zoom) {
        double dx = x - center.x;
        double dz = z - center.z;
        return new Point((ps * dx - pc * dz) * zoom, (pc * dx + ps * dz) * zoom);
    }

    static List<Point> viewport(int halfWidth, int halfHeight, boolean circle) {
        List<Point> points = new ArrayList<>();
        if (circle) {
            double radius = Math.max(0, halfWidth - 0.75);
            int segments = Math.max(64, (int) Math.ceil(Math.PI * Math.sqrt(radius)));
            for (int i = 0; i < segments; i++) {
                double angle = 2.0 * Math.PI * i / segments;
                points.add(new Point(Math.cos(angle) * radius, Math.sin(angle) * radius));
            }
        } else {
            points.add(new Point(-halfWidth, -halfHeight));
            points.add(new Point(halfWidth, -halfHeight));
            points.add(new Point(halfWidth, halfHeight));
            points.add(new Point(-halfWidth, halfHeight));
        }
        return points;
    }

    private static boolean outsideView(List<Point> points, int halfWidth, int halfHeight) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (Point point : points) {
            minX = Math.min(minX, point.x());
            maxX = Math.max(maxX, point.x());
            minY = Math.min(minY, point.y());
            maxY = Math.max(maxY, point.y());
        }
        return minX >= halfWidth || maxX <= -halfWidth || minY >= halfHeight || maxY <= -halfHeight;
    }

    private static List<Vertex> fills(ScreenGeometry.View view, Projection projection, List<Area> areas) {
        List<Vertex> vertices = new ArrayList<>();
        double[] at = new double[6];
        for (Area area : areas) {
            int alpha = area.opacity() * 255 / 100;
            if (alpha == 0) continue;
            int color = (alpha << 24) | (area.color() & 0xFFFFFF);
            for (List<GridPoint> triangle : area.geometry().triangulate()) {
                for (int i = 0; i < 3; i++) {
                    Point corner =
                            projection.of(triangle.get(i).x(), triangle.get(i).z());
                    at[2 * i] = corner.x();
                    at[2 * i + 1] = corner.y();
                }
                ScreenGeometry.fill(view, at, color, vertices);
            }
        }
        return vertices;
    }

    private static List<Vertex> outlines(ScreenGeometry.View view, Projection projection, List<Area> areas) {
        List<Vertex> vertices = new ArrayList<>();
        for (Area area : areas) {
            int color = 0xFF000000 | (area.color() & 0xFFFFFF);
            List<GridPoint> corners = area.geometry().vertices();
            Point[] at = new Point[corners.size()];
            for (int i = 0; i < at.length; i++)
                at[i] = projection.of(corners.get(i).x(), corners.get(i).z());
            // A solid core with sides fading out over a minimap pixel, so diagonal sides are smooth, not stepped.
            for (int i = 0; i < (area.geometry().closed() ? at.length : at.length - 1); i++)
                ScreenGeometry.line(view, at[i], at[(i + 1) % at.length], 0.75, 1, color, vertices);
        }
        return vertices;
    }

    /**
     * Writes the vertices into Minecraft's shared buffer and draws them in one step: everything that can fail is
     * computed beforehand, so an error never leaves a half-written buffer for the next draw (the minimap's own).
     */
    private static void draw(Matrix4f matrix, List<Vertex> vertices) {
        if (vertices.isEmpty()) return;
        // spotless:off
        //? if >=26.2 {
        BufferBuilder builder = ImmediateRenderUtil.begin(
                com.mojang.renderpearl.api.pipeline.PrimitiveTopology.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        //?} else {
        /*BufferBuilder builder = com.mojang.blaze3d.vertex.Tesselator.getInstance()
                .begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        *///?}
        // spotless:on
        for (Vertex vertex : vertices)
            builder.addVertex(
                            matrix,
                            (float) vertex.point().x(),
                            (float) vertex.point().y(),
                            0)
                    .setColor(vertex.color());
        MeshData mesh = builder.build();
        if (mesh != null)
            ImmediateRenderUtil.drawImmediateMeshData(mesh, AreaRenderPipelines.COLOR, ImmediateRenderUtil.NO_TEXTURES);
    }
}
