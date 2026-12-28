package dev.exactselection;

import dev.exactselection.MapOverlays.ScreenPoint;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a saved area's name stands on a screen of a given size: the map, the viewfinder and the PNG picture use the
 * same rules, the last two with the picture's frame for their screen.
 */
final class LabelAnchor {
    private LabelAnchor() {}

    /** The centre of the name's plate, or null where the area looks too small to carry one. */
    static ScreenPoint of(MapBridge.Frame view, AreaGeometry geometry, int width, int height) {
        if (!geometry.closed()) return route(view, geometry);
        if (!(geometry instanceof RectangleGeometry)) return polygon(view, geometry, width, height);
        GeometryBounds b = geometry.bounds();
        int x1 = clamp(view.screenX(b.minX()), 0, width), y1 = clamp(view.screenY(b.minZ()), 0, height);
        int x2 = clamp(view.screenX(b.maxX()), 0, width), y2 = clamp(view.screenY(b.maxZ()), 0, height);
        // A rectangle's name stands under its top side.
        return x2 - x1 > 50 && y2 - y1 > 14 ? new ScreenPoint((x1 + x2) / 2, y1 + 9) : null;
    }

    /**
     * The same for a picture {@code guiPerBlock} interface pixels to the block, as if it were the whole screen:
     * the point is relative to the picture's top left corner. Null also where the picture's shape ends before it.
     */
    static ScreenPoint inPicture(AreaGeometry picture, AreaGeometry area, double guiPerBlock) {
        GeometryBounds b = picture.bounds();
        if (!area.bounds().intersectsPositiveArea(b)) return null;
        int width = (int) Math.round(b.width() * guiPerBlock), height = (int) Math.round(b.length() * guiPerBlock);
        MapBridge.Frame view = new MapBridge.Frame(
                null,
                b.minX() + width / 2 / guiPerBlock,
                b.minZ() + height / 2 / guiPerBlock,
                guiPerBlock,
                1,
                width,
                height);
        ScreenPoint at = of(view, area, width, height);
        if (at == null || !picture.outline().contains(view.worldX(at.x()), view.worldZ(at.y()))) return null;
        return at;
    }

    private static int clamp(double value, int min, int max) {
        return (int) Math.max(min, Math.min(max, Math.floor(value)));
    }

    /** A route's name sits on its middle segment, once the route is long enough on screen to carry one. */
    private static ScreenPoint route(MapBridge.Frame frame, AreaGeometry route) {
        if (route.perimeter() * frame.scale() / frame.guiScale() <= 50) return null;
        int middle = (route.vertices().size() - 1) / 2;
        GridPoint a = route.vertices().get(middle), b = route.vertices().get(middle + 1);
        return new ScreenPoint(
                (frame.screenX(a.x()) + frame.screenX(b.x())) / 2, (frame.screenY(a.z()) + frame.screenY(b.z())) / 2);
    }

    private static ScreenPoint polygon(MapBridge.Frame frame, AreaGeometry geometry, int width, int height) {
        GeometryBounds bounds = geometry.bounds();
        double left = frame.screenX(bounds.minX()), right = frame.screenX(bounds.maxX());
        double top = frame.screenY(bounds.minZ()), bottom = frame.screenY(bounds.maxZ());
        // Same minimum visible size as rectangle labels, so zoomed-out maps are not covered by names.
        if (clamp(right, 0, width) - clamp(left, 0, width) <= 50
                || clamp(bottom, 0, height) - clamp(top, 0, height) <= 14) return null;
        double bestArea = 0;
        ScreenPoint best = null;
        for (List<GridPoint> triangle : geometry.triangulate()) {
            List<ScreenPoint> visible = new ArrayList<>(3);
            int within = 0;
            double x0 = Double.POSITIVE_INFINITY, y0 = x0, x1 = Double.NEGATIVE_INFINITY, y1 = x1;
            for (GridPoint point : triangle) {
                double x = frame.screenX(point.x()), y = frame.screenY(point.z());
                visible.add(new ScreenPoint(x, y));
                if (x >= 0 && x <= width && y >= 0 && y <= height) within++;
                x0 = Math.min(x0, x);
                y0 = Math.min(y0, y);
                x1 = Math.max(x1, x);
                y1 = Math.max(y1, y);
            }
            if (x1 < 0 || x0 > width || y1 < 0 || y0 > height) continue;
            // Only a triangle that sticks out needs cutting.
            for (int edge = 0; within < 3 && edge < 4 && !visible.isEmpty(); edge++)
                visible = clip(visible, edge, width, height);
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

    private static List<ScreenPoint> clip(List<ScreenPoint> input, int edge, int width, int height) {
        double boundary = edge == 0 ? 0 : edge == 1 ? width : edge == 2 ? 0 : height;
        List<ScreenPoint> output = new ArrayList<>();
        ScreenPoint previous = input.getLast();
        boolean previousInside = inside(previous, edge, boundary);
        for (ScreenPoint current : input) {
            boolean currentInside = inside(current, edge, boundary);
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

    private static boolean inside(ScreenPoint point, int edge, double boundary) {
        return switch (edge) {
            case 0 -> point.x() >= boundary;
            case 1 -> point.x() <= boundary;
            case 2 -> point.y() >= boundary;
            default -> point.y() <= boundary;
        };
    }
}
