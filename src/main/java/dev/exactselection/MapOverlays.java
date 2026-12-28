package dev.exactselection;

import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** What the tool draws over the map: saved areas with their names, and the current selection with its handles. */
final class MapOverlays extends UiPart {
    private static final int SELECTION_FILL = 0x12FFFFFF;
    /** Vertices that are fewer pixels apart than this on average are drawn without handles. */
    private static final int CROWDED = 6;
    /** Down to here Xaero writes the coordinates and the biome under the pointer. */
    private static final int TOP_LINES = 28;

    record MapLabel(String text, int x, int y, int color, boolean chosen) {}

    record ScreenPoint(double x, double y) {}

    MapOverlays(ExactSelectionController ui) {
        super(ui);
    }

    void renderSavedAreas(GuiGraphicsExtractor g, MapBridge.Frame frame, List<MapLabel> mapLabels) {
        Map<String, Group> groups = new HashMap<>();
        for (Group group : ui.groups()) groups.put(group.id(), group);
        boolean names = ui.areaStore.state().showNames();
        // The search box and the menu write the name of their area themselves.
        String searched = ui.searchWindow.highlightedArea();
        String unnamed = searched != null ? searched : ui.actionMenu.namedArea();
        // The corners of the areas chosen in the Areas window, drawn over every shape.
        List<ScreenPoint> handles = new ArrayList<>();
        // One draw for all of them, in layer order.
        GeometryScreenRenderer.Batch shapes =
                new GeometryScreenRenderer.Batch(g.pose(), ui.screen.width, ui.screen.height);
        for (Area area : ui.areas()) {
            if (!area.visible()) continue;
            Group group = groups.get(area.groupId());
            if (group != null && !group.visible()) continue;
            AreaGeometry geometry = area.geometry();
            GeometryBounds geometryBounds = geometry.bounds();
            // Cull by screen bounds first: projecting and clipping every triangle of an off-screen polygon is costly.
            if (!onScreen(frame, geometryBounds)) continue;
            // The stored shape of the territory being edited fades behind its live bounds, so old and new are told
            // apart.
            boolean superseded = ui.enabled()
                    && ui.state.phase() == SelectionState.Phase.SELECTED
                    && Objects.equals(area.id(), ui.state.source());
            int rgb = area.color() & 0xFFFFFF;
            int fillAlpha = area.opacity() * 255 / 100 / (superseded ? 3 : 1);
            int fill = (fillAlpha << 24) | rgb, outline = (superseded ? 0x60000000 : 0xFF000000) | rgb;
            int labelColor = Skin.readable(rgb) & (superseded ? 0x99FFFFFF : 0xFFFFFFFF);
            boolean chosen = ui.dialog == ExactSelectionController.Dialog.AREAS
                    && ui.areasWindow.selectedAreaIds.contains(area.id());
            if (!area.vertices().isEmpty()) {
                shapes.add(frame, geometry, fill, outline, chosen ? 2.0 : 1.0);
                if (chosen && !crowded(frame, area.vertices()))
                    for (GridPoint vertex : area.vertices())
                        handles.add(new ScreenPoint(frame.screenX(vertex.x()), frame.screenY(vertex.z())));
                ScreenPoint anchor = geometry.closed()
                        ? polygonLabelAnchor(frame, geometry, geometryBounds)
                        : routeLabelAnchor(frame, geometry);
                if (anchor != null && (names || chosen) && !area.id().equals(unnamed))
                    mapLabels.add(new MapLabel(
                            area.name(),
                            clamp(anchor.x(), 0, ui.screen.width - 1),
                            clamp(anchor.y(), 0, ui.screen.height - 1),
                            labelColor,
                            chosen));
                continue;
            }
            SelectionBounds b = area.bounds();
            double left = frame.screenX(b.minX()), top = frame.screenY(b.minZ());
            double right = frame.screenX((long) b.maxX() + 1), bottom = frame.screenY((long) b.maxZ() + 1);
            int x1 = clamp(left, 0, ui.screen.width), y1 = clamp(top, 0, ui.screen.height);
            int x2 = clamp(right, 0, ui.screen.width), y2 = clamp(bottom, 0, ui.screen.height);
            shapes.add(frame, geometry, fill, outline, chosen ? 2.0 : 1.0);
            if (chosen)
                for (double[] corner : new double[][] {{left, top}, {right, top}, {left, bottom}, {right, bottom}})
                    handles.add(new ScreenPoint(corner[0], corner[1]));
            if ((names || chosen) && !area.id().equals(unnamed) && (x2 - x1) > 50 && (y2 - y1) > 14)
                mapLabels.add(new MapLabel(area.name(), (x1 + x2) / 2, y1 + 9, labelColor, chosen));
        }
        shapes.submit(g);
        for (ScreenPoint handle : handles) {
            if (handle.x() < 0 || handle.x() > ui.screen.width || handle.y() < 0 || handle.y() > ui.screen.height)
                continue;
            int x = (int) Math.round(handle.x()), y = (int) Math.round(handle.y());
            g.fill(x - 3, y - 3, x + 4, y + 4, Skin.GOLD);
            g.fill(x - 2, y - 2, x + 3, y + 3, 0xFF2A2A31);
        }
    }

    /** One saved area drawn over the darkened map, with its name in a gold ring. */
    void renderHighlight(GuiGraphicsExtractor g, MapBridge.Frame frame, Area area) {
        AreaGeometry geometry = area.geometry();
        GeometryBounds bounds = geometry.bounds();
        if (!onScreen(frame, bounds)) return;
        int rgb = area.color() & 0xFFFFFF, fill = geometry.closed() ? area.opacity() * 255 / 100 << 24 | rgb : 0;
        GeometryScreenRenderer.Batch shape =
                new GeometryScreenRenderer.Batch(g.pose(), ui.screen.width, ui.screen.height);
        shape.add(frame, geometry, fill, 0xFF000000 | rgb, 2.0);
        shape.submit(g);
        ScreenPoint anchor =
                geometry.closed() ? polygonLabelAnchor(frame, geometry, bounds) : routeLabelAnchor(frame, geometry);
        // A found area is named however small it looks.
        if (anchor == null)
            anchor = new ScreenPoint(
                    clamp(frame.screenX(bounds.centerX()), 0, ui.screen.width - 1),
                    clamp(frame.screenY(bounds.centerZ()), 0, ui.screen.height - 1));
        g.nextStratum();
        mapLabel(g, area.name(), (int) Math.round(anchor.x()), (int) Math.round(anchor.y()), Skin.readable(rgb), true);
    }

    /** The shape being named, in the color and fill it is about to be saved with, with its name and sizes. */
    void renderPreview(
            GuiGraphicsExtractor g,
            MapBridge.Frame frame,
            AreaGeometry geometry,
            String name,
            int color,
            int opacity,
            List<MapLabel> mapLabels) {
        GeometryBounds bounds = geometry.bounds();
        if (!onScreen(frame, bounds)) return;
        int rgb = color & 0xFFFFFF, fill = geometry.closed() ? opacity * 255 / 100 << 24 | rgb : 0;
        GeometryScreenRenderer.Batch shape =
                new GeometryScreenRenderer.Batch(g.pose(), ui.screen.width, ui.screen.height);
        shape.add(frame, geometry, fill, 0xFF000000 | rgb, 2.0);
        shape.submit(g);
        ScreenPoint anchor =
                geometry.closed() ? polygonLabelAnchor(frame, geometry, bounds) : routeLabelAnchor(frame, geometry);
        if (anchor != null && !name.isEmpty())
            mapLabels.add(new MapLabel(
                    name,
                    clamp(anchor.x(), 0, ui.screen.width - 1),
                    clamp(anchor.y(), 0, ui.screen.height - 1),
                    Skin.readable(rgb),
                    true));
        SelectionBounds b = ui.state.bounds();
        if (!(geometry instanceof RectangleGeometry) || b == null) return;
        int x1 = clamp(frame.screenX(b.minX()), 0, ui.screen.width);
        int y1 = clamp(frame.screenY(b.minZ()), 0, ui.screen.height);
        int x2 = clamp(frame.screenX((long) b.maxX() + 1), 0, ui.screen.width);
        int y2 = clamp(frame.screenY((long) b.maxZ() + 1), 0, ui.screen.height);
        if (x1 < x2 && y1 < y2) renderSizes(g, b, x1, y1, x2, y2);
    }

    boolean onScreen(MapBridge.Frame frame, GeometryBounds bounds) {
        return frame.screenX(bounds.maxX()) > 0
                && frame.screenX(bounds.minX()) < ui.screen.width
                && frame.screenY(bounds.maxZ()) > 0
                && frame.screenY(bounds.minZ()) < ui.screen.height;
    }

    /** A route's name sits on its middle segment, once the route is long enough on screen to carry one. */
    private ScreenPoint routeLabelAnchor(MapBridge.Frame frame, AreaGeometry route) {
        if (route.perimeter() * frame.scale() / frame.guiScale() <= 50) return null;
        int middle = (route.vertices().size() - 1) / 2;
        GridPoint a = route.vertices().get(middle), b = route.vertices().get(middle + 1);
        return new ScreenPoint(
                (frame.screenX(a.x()) + frame.screenX(b.x())) / 2, (frame.screenY(a.z()) + frame.screenY(b.z())) / 2);
    }

    private ScreenPoint polygonLabelAnchor(MapBridge.Frame frame, AreaGeometry geometry, GeometryBounds bounds) {
        double left = frame.screenX(bounds.minX()), right = frame.screenX(bounds.maxX());
        double top = frame.screenY(bounds.minZ()), bottom = frame.screenY(bounds.maxZ());
        // Same minimum visible size as rectangle labels, so zoomed-out maps are not covered by names.
        if (clamp(right, 0, ui.screen.width) - clamp(left, 0, ui.screen.width) <= 50
                || clamp(bottom, 0, ui.screen.height) - clamp(top, 0, ui.screen.height) <= 14) return null;
        double bestArea = 0;
        ScreenPoint best = null;
        for (List<GridPoint> triangle : geometry.triangulate()) {
            List<ScreenPoint> visible = new ArrayList<>(3);
            int within = 0;
            double x0 = Double.POSITIVE_INFINITY, y0 = x0, x1 = Double.NEGATIVE_INFINITY, y1 = x1;
            for (GridPoint point : triangle) {
                double x = frame.screenX(point.x()), y = frame.screenY(point.z());
                visible.add(new ScreenPoint(x, y));
                if (x >= 0 && x <= ui.screen.width && y >= 0 && y <= ui.screen.height) within++;
                x0 = Math.min(x0, x);
                y0 = Math.min(y0, y);
                x1 = Math.max(x1, x);
                y1 = Math.max(y1, y);
            }
            if (x1 < 0 || x0 > ui.screen.width || y1 < 0 || y0 > ui.screen.height) continue;
            // Only a triangle that sticks out needs cutting.
            for (int edge = 0; within < 3 && edge < 4 && !visible.isEmpty(); edge++)
                visible = clipLabelPolygon(visible, edge);
            if (visible.size() < 3) continue;
            double twiceArea = 0, centerX = 0, centerY = 0;
            for (int i = 0; i < visible.size(); i++) {
                ScreenPoint a = visible.get(i), b = visible.get((i + 1) % visible.size());
                double cross = a.x() * b.y() - b.x() * a.y();
                twiceArea += cross;
                centerX += (a.x() + b.x()) * cross;
                centerY += (a.y() + b.y()) * cross;
            }
            double area = Math.abs(twiceArea) / 2.0;
            if (area > bestArea && Math.abs(twiceArea) > 1.0E-9) {
                bestArea = area;
                best = new ScreenPoint(centerX / (3 * twiceArea), centerY / (3 * twiceArea));
            }
        }
        return best;
    }

    private List<ScreenPoint> clipLabelPolygon(List<ScreenPoint> input, int edge) {
        double boundary = edge == 0 ? 0 : edge == 1 ? ui.screen.width : edge == 2 ? 0 : ui.screen.height;
        List<ScreenPoint> output = new ArrayList<>();
        ScreenPoint previous = input.getLast();
        boolean previousInside = insideLabelBoundary(previous, edge, boundary);
        for (ScreenPoint current : input) {
            boolean currentInside = insideLabelBoundary(current, edge, boundary);
            if (currentInside != previousInside) {
                double t = edge < 2
                        ? (boundary - previous.x()) / (current.x() - previous.x())
                        : (boundary - previous.y()) / (current.y() - previous.y());
                output.add(
                        edge < 2
                                ? new ScreenPoint(boundary, previous.y() + (current.y() - previous.y()) * t)
                                : new ScreenPoint(previous.x() + (current.x() - previous.x()) * t, boundary));
            }
            if (currentInside) output.add(current);
            previous = current;
            previousInside = currentInside;
        }
        return output;
    }

    private static boolean insideLabelBoundary(ScreenPoint point, int edge, double boundary) {
        return switch (edge) {
            case 0 -> point.x() >= boundary;
            case 1 -> point.x() <= boundary;
            case 2 -> point.y() >= boundary;
            default -> point.y() <= boundary;
        };
    }

    /**
     * The waypoints inside the selection as banners over their points; with the waypoint window open the chosen
     * ones, inside the frame or not, stand larger.
     */
    void renderBanners(GuiGraphicsExtractor g, MapBridge.Frame frame) {
        if (ui.waypoints == null) return;
        List<WaypointAccess.Point> chosen = ui.dialog == ExactSelectionController.Dialog.WAYPOINTS
                ? ui.waypointsWindow.filteredChosenPoints()
                : List.of();
        if (ui.selected != null) {
            Set<Object> large =
                    chosen.stream().map(WaypointAccess.Point::identity).collect(Collectors.toSet());
            for (WaypointAccess.Point point : ui.selected.points())
                if (!large.contains(point.identity())) banner(g, frame, point, Item.SIZE);
        }
        for (WaypointAccess.Point point : chosen) banner(g, frame, point, 2 * Item.SIZE);
    }

    private void banner(GuiGraphicsExtractor g, MapBridge.Frame frame, WaypointAccess.Point point, int size) {
        double scale = ui.waypoints.dimensionScale();
        int x = (int) Math.round(frame.screenX(WaypointAccess.mapBlock(point.x(), scale) + 0.5)) - size / 2;
        int y = (int) Math.round(frame.screenY(WaypointAccess.mapBlock(point.z(), scale) + 0.5)) - size;
        if (x + size < 0 || x > ui.screen.width || y + size < 0 || y > ui.screen.height) return;
        Item.BANNER.draw(g, x, y, size, ui.waypoints.colorRgb(point.color()), point.disabled() ? .5f : 1);
    }

    void renderBounds(GuiGraphicsExtractor g, MapBridge.Frame frame, double mouseX, double mouseY) {
        SelectionBounds b = ui.state.bounds();
        AreaGeometry geometry = ui.state.geometry();
        boolean polygon = geometry instanceof PolygonGeometry;
        double left = frame.screenX(b.minX()), top = frame.screenY(b.minZ());
        double right = frame.screenX((long) b.maxX() + 1), bottom = frame.screenY((long) b.maxZ() + 1);
        int x1 = clamp(left, 0, ui.screen.width), y1 = clamp(top, 0, ui.screen.height);
        int x2 = clamp(right, 0, ui.screen.width), y2 = clamp(bottom, 0, ui.screen.height);
        GeometryScreenRenderer.Batch shape =
                new GeometryScreenRenderer.Batch(g.pose(), ui.screen.width, ui.screen.height);
        shape.add(frame, geometry, SELECTION_FILL, 0, 0);
        selectionOutline(shape, frame, geometry);
        shape.submit(g);
        if (left < ui.screen.width && right > 0 && top < ui.screen.height && bottom > 0 && x1 == x2 && y1 == y2) {
            int markerX = clamp((left + right) / 2, 0, ui.screen.width - 1);
            int markerY = clamp((top + bottom) / 2, 0, ui.screen.height - 1);
            g.fill(markerX, markerY, markerX + 1, markerY + 1, Skin.GOLD);
        }
        if (polygon) renderVertices(g, frame, geometry.vertices(), mouseX, mouseY);
        else {
            renderHandles(g, frame, b, mouseX, mouseY);
            if (ui.dialog == ExactSelectionController.Dialog.EXACT) renderCorners(g, frame, b);
            if (x1 < x2 && y1 < y2) renderSizes(g, b, x1, y1, x2, y2);
        }
        Area editing = ui.areasWindow.editedArea();
        // Above the frame and its size; where that would cover Xaero's coordinates at the top, below the frame's top.
        if (editing != null && x1 < x2 && y1 < y2)
            mapLabel(
                    g,
                    ui.tr("editing_area", editing.name()).getString(),
                    (x1 + x2) / 2,
                    y1 - 34 > TOP_LINES ? y1 - 29 : y1 + 30,
                    Skin.GOLD,
                    false);
    }

    /** A polygon's own outline inside the viewfinder: the picture keeps only what is within it. */
    void renderTargetOutline(GuiGraphicsExtractor g, MapBridge.Frame frame, AreaGeometry geometry) {
        GeometryScreenRenderer.Batch shape =
                new GeometryScreenRenderer.Batch(g.pose(), ui.screen.width, ui.screen.height);
        selectionOutline(shape, frame, geometry);
        shape.submit(g);
    }

    /** The shapes a file would add: gold dashes over a faint gold fill. */
    void renderIncoming(GuiGraphicsExtractor g, MapBridge.Frame frame, List<Area> incoming) {
        GeometryScreenRenderer.Batch shapes =
                new GeometryScreenRenderer.Batch(g.pose(), ui.screen.width, ui.screen.height);
        for (Area area : incoming) {
            AreaGeometry geometry = area.geometry();
            if (!onScreen(frame, geometry.bounds())) continue;
            if (geometry.closed()) shapes.add(frame, geometry, 0x38F4C95D, 0, 0);
            selectionOutline(shapes, frame, geometry);
        }
        shapes.submit(g);
    }

    /** The sides of the selection: a dark line with gold dashes on it. */
    static void selectionOutline(GeometryScreenRenderer.Batch batch, MapBridge.Frame frame, AreaGeometry geometry) {
        List<GridPoint> corners = geometry.vertices();
        ScreenGeometry.Point[] at = new ScreenGeometry.Point[corners.size()];
        for (int i = 0; i < at.length; i++) at[i] = batch.project(corners.get(i), frame);
        // A route's last point does not join its first.
        int sides = geometry.closed() ? at.length : at.length - 1;
        for (int i = 0; i < sides; i++) batch.line(at[i], at[(i + 1) % at.length], 1.5, 0xFF141014);
        // Over all the dark sides, so that no side covers the dashes of the one before at their corner.
        double along = 0;
        for (int i = 0; i < sides; i++) {
            ScreenGeometry.Point from = at[i], to = at[(i + 1) % at.length];
            // The pattern runs on from side to side: begun anew at each, short sides would look solid.
            batch.dashed(from, to, 0.5, 6, 4, along, Skin.GOLD);
            along += Math.hypot(to.x() - from.x(), to.y() - from.y());
        }
    }

    /** The width above the top side and the length beside the right one; inside the frame with no room outside. */
    private void renderSizes(GuiGraphicsExtractor g, SelectionBounds b, int x1, int y1, int x2, int y2) {
        // The menu's title already shows the size.
        if (ui.actionMenu.open) return;
        Rect[] labels = sizeLabels(b, x1, y1, x2, y2);
        String[] sizes = sizeTexts(b);
        for (int i = 0; i < labels.length; i++)
            Skin.edgeLabel(g, ui.mc.font, sizes[i], labels[i].x() + labels[i].width() / 2, labels[i].y() + 7);
    }

    /** The width and the length; with whole chunks, of a frame that lies on their borders, in chunks too. */
    private String[] sizeTexts(SelectionBounds b) {
        String[] texts = {SelectionTip.formatNumber(b.width()), SelectionTip.formatNumber(b.length())};
        if (!ui.chunks || !b.equals(b.expandedToChunks())) return texts;
        texts[0] += " · " + ui.chunkCount(b.width() / 16).getString();
        texts[1] += " · " + ui.chunkCount(b.length() / 16).getString();
        return texts;
    }

    /** Where the width and the length stand. */
    private Rect[] sizeLabels(SelectionBounds b, int x1, int y1, int x2, int y2) {
        String[] texts = sizeTexts(b);
        int width = Skin.edgeLabelWidth(ui.mc.font, texts[0]);
        int side = Skin.edgeLabelWidth(ui.mc.font, texts[1]);
        int x = x2 + 8 + side <= ui.screen.width ? x2 + 8 + side / 2 : x2 - 8 - (side + 1) / 2;
        return new Rect[] {
            new Rect((x1 + x2) / 2 - width / 2, (y1 >= 21 ? y1 - 14 : y1 + 14) - 7, width, 14),
            new Rect(x - side / 2, (y1 + y2) / 2 - 7, side, 14)
        };
    }

    /** Whether a size of the finished rectangle stands there. */
    boolean overSizeLabel(MapBridge.Frame frame, double mouseX, double mouseY) {
        for (Rect label : shownSizeLabels(frame)) if (label.contains(mouseX, mouseY)) return true;
        return false;
    }

    /** Where the sizes of the finished rectangle stand; none where no such numbers are shown. */
    Rect[] shownSizeLabels(MapBridge.Frame frame) {
        SelectionBounds b = ui.state.bounds();
        if (b == null
                || ui.state.phase() != SelectionState.Phase.SELECTED
                || ui.state.geometry() instanceof PolygonGeometry
                || !ui.polygonTool.draft.isEmpty()) return new Rect[0];
        int x1 = clamp(frame.screenX(b.minX()), 0, ui.screen.width);
        int y1 = clamp(frame.screenY(b.minZ()), 0, ui.screen.height);
        int x2 = clamp(frame.screenX((long) b.maxX() + 1), 0, ui.screen.width);
        int y2 = clamp(frame.screenY((long) b.maxZ() + 1), 0, ui.screen.height);
        return x1 >= x2 || y1 >= y2 ? new Rect[0] : sizeLabels(b, x1, y1, x2, y2);
    }

    /** Whether the vertices stand so close on the screen that their handles would hide the line itself. */
    private static boolean crowded(MapBridge.Frame frame, List<GridPoint> vertices) {
        double around = 0;
        GridPoint last = vertices.get(vertices.size() - 1);
        for (GridPoint next : vertices) {
            around += Math.abs(frame.screenX(next.x()) - frame.screenX(last.x()))
                    + Math.abs(frame.screenY(next.z()) - frame.screenY(last.z()));
            last = next;
        }
        return around < CROWDED * vertices.size();
    }

    private void renderVertices(
            GuiGraphicsExtractor g, MapBridge.Frame frame, List<GridPoint> vertices, double mouseX, double mouseY) {
        int hovered = ui.polygonTool.hitVertex(frame, vertices, mouseX, mouseY);
        boolean crowded = crowded(frame, vertices);
        for (int i = 0; i < vertices.size(); i++) {
            if (crowded && i != hovered) continue;
            double px = frame.screenX(vertices.get(i).x()),
                    py = frame.screenY(vertices.get(i).z());
            if (px < -5 || px > ui.screen.width + 5 || py < -5 || py > ui.screen.height + 5) continue;
            handle(g, (int) Math.floor(px), (int) Math.floor(py), i == hovered, vertexColor(i, Skin.GOLD));
        }
    }

    /** White for the dragged vertex, red while its position is rejected. */
    int vertexColor(int index, int idle) {
        return ui.gesture instanceof MapGesture.VertexDrag vertex && vertex.index == index
                ? vertex.invalid ? 0xFFFF5573 : -1
                : idle;
    }

    private static int clamp(double value, int min, int max) {
        return (int) Math.max(min, Math.min(max, Math.floor(value)));
    }

    /** A name on the map, kept inside the screen. */
    void mapLabel(GuiGraphicsExtractor g, String text, int x, int y, int color, boolean chosen) {
        int half = ui.mc.font.width(text) / 2 + 4;
        x = Math.max(half, Math.min(ui.screen.width - half, x));
        Skin.mapLabel(g, ui.mc.font, text, x, y, color, chosen);
    }

    /** The eight places that resize the rectangle; the one dragged or under the pointer is larger. */
    private void renderHandles(
            GuiGraphicsExtractor g, MapBridge.Frame frame, SelectionBounds b, double mouseX, double mouseY) {
        double left = frame.screenX(b.minX()), right = frame.screenX((long) b.maxX() + 1);
        double top = frame.screenY(b.minZ()), bottom = frame.screenY((long) b.maxZ() + 1);
        MapGesture.Handle hovered =
                ui.gesture instanceof MapGesture.Drag drag ? drag.handle : ui.hitHandle(frame, mouseX, mouseY);
        for (MapGesture.Handle handle : MapGesture.Handle.values()) {
            if (handle == MapGesture.Handle.MOVE) continue;
            int x = (int) (handle.x < 0 ? left : handle.x > 0 ? right : (left + right) / 2);
            int y = (int) (handle.z < 0 ? top : handle.z > 0 ? bottom : (top + bottom) / 2);
            if (x >= -5 && x <= ui.screen.width + 5 && y >= -5 && y <= ui.screen.height + 5)
                handle(g, x, y, handle == hovered, Skin.GOLD);
        }
    }

    /** While the size is edited: the letters of the two typed corners and, filled, the point that stays. */
    private void renderCorners(GuiGraphicsExtractor g, MapBridge.Frame frame, SelectionBounds b) {
        double left = frame.screenX(b.minX()), right = frame.screenX((long) b.maxX() + 1);
        double top = frame.screenY(b.minZ()), bottom = frame.screenY((long) b.maxZ() + 1);
        int across = ui.exactNumbers.anchor % 3, down = ui.exactNumbers.anchor / 3;
        int x = (int) (across == 0 ? left : across == 2 ? right : (left + right) / 2);
        int y = (int) (down == 0 ? top : down == 2 ? bottom : (top + bottom) / 2);
        g.fill(x - 6, y - 6, x + 7, y + 7, 0xFF141014);
        g.fill(x - 4, y - 4, x + 5, y + 5, Skin.GOLD);
        cornerLetter(g, "A", b.x1() <= b.x2() ? left : right, b.z1() <= b.z2() ? top : bottom, b.z1() <= b.z2());
        cornerLetter(g, "B", b.x1() <= b.x2() ? right : left, b.z1() <= b.z2() ? bottom : top, b.z1() > b.z2());
    }

    private void cornerLetter(GuiGraphicsExtractor g, String letter, double x, double y, boolean above) {
        if (x < -7 || x > ui.screen.width + 7 || y < -7 || y > ui.screen.height + 7) return;
        int left = (int) x - 7, top = (int) y + (above ? -21 : 8);
        g.fill(left, top, left + 14, top + 13, Skin.GOLD);
        g.fill(left + 1, top + 1, left + 13, top + 12, 0xFF0D0D10);
        g.text(ui.mc.font, letter, left + 7 - ui.mc.font.width(letter) / 2, top + 3, Skin.GOLD, false);
    }

    /** A handle of the selection: a dark square, 7 wide or 9 when hovered, in a colored frame. */
    private static void handle(GuiGraphicsExtractor g, int x, int y, boolean hovered, int color) {
        int radius = hovered ? 4 : 3;
        g.fill(x - radius, y - radius, x + radius + 1, y + radius + 1, 0xFF2B2B31);
        g.outline(x - radius, y - radius, 2 * radius + 1, 2 * radius + 1, color);
    }

    /** A knot of the contour rope or a point of the ruler: a colored square with a dark edge. */
    static void knot(GuiGraphicsExtractor g, int x, int y, int radius, int color) {
        g.fill(x - radius, y - radius, x + radius + 1, y + radius + 1, 0xFF2A1A0E);
        g.fill(x - radius + 2, y - radius + 2, x + radius - 1, y + radius - 1, color);
    }
}
