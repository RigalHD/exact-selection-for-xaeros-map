package dev.exactselection;

import java.io.IOException;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Optional Minimap integration stays out of the controller's class signatures. */
public interface WaypointAccess {
    int COLOR_COUNT = 16;

    /** A waypoint on the World Map's own list, at a point of the viewed map. */
    record Mark(
            double x,
            double z,
            int color,
            String symbol,
            boolean death,
            boolean global,
            boolean temporary,
            boolean disabled) {}

    /**
     * What the World Map draws now: its marks, whether they have pins, the size of a pin's pixel in interface pixels
     * and Xaero's own waypoint size setting.
     */
    record Marks(List<Mark> list, boolean backgrounds, double size, double setting) {
        static final Marks NONE = new Marks(List.of(), false, 1, 1);
    }

    /** The marks of the map drawn at {@code scale} screen pixels per block. */
    default Marks marks(double scale) {
        return Marks.NONE;
    }

    /** Xaero's rules for which of its waypoints the map draws at a zoom. */
    static boolean drawn(Mark mark, boolean deathpoints, boolean disabledShown, double zoom, double localZoom) {
        return (!mark.death() || deathpoints)
                && (mark.global() || zoom >= localZoom)
                && (!mark.disabled() || disabledShown);
    }

    record Point(
            Object identity,
            int x,
            int y,
            int z,
            String name,
            boolean disabled,
            boolean editable,
            int color,
            String symbol,
            int visibility,
            String initials,
            int type,
            int yaw,
            boolean rotation,
            boolean yIncluded,
            boolean global,
            String purpose,
            boolean temporary,
            boolean destination,
            boolean serverWaypoint,
            long createdAt,
            Object worldIdentity,
            Object setIdentity) {
        public Point(Object identity, int x, int y, int z, String name, boolean disabled, boolean editable) {
            this(
                    identity, x, y, z, name, disabled, editable, 0, "", 0, "", 0, 0, false, true, false, "", false,
                    false, false, 0, null, null);
        }

        public Point with(String newName, int newColor) {
            return new Point(
                    identity,
                    x,
                    y,
                    z,
                    newName,
                    disabled,
                    editable,
                    newColor,
                    symbol,
                    visibility,
                    initials,
                    type,
                    yaw,
                    rotation,
                    yIncluded,
                    global,
                    purpose,
                    temporary,
                    destination,
                    serverWaypoint,
                    createdAt,
                    worldIdentity,
                    setIdentity);
        }

        /** The same waypoint with Xaero's own switch that hides it on or off. */
        public Point withDisabled(boolean hidden) {
            return new Point(
                    identity,
                    x,
                    y,
                    z,
                    name,
                    hidden,
                    editable,
                    color,
                    symbol,
                    visibility,
                    initials,
                    type,
                    yaw,
                    rotation,
                    yIncluded,
                    global,
                    purpose,
                    temporary,
                    destination,
                    serverWaypoint,
                    createdAt,
                    worldIdentity,
                    setIdentity);
        }

        public Point withOwner(Object world, Object set) {
            return new Point(
                    identity,
                    x,
                    y,
                    z,
                    name,
                    disabled,
                    editable,
                    color,
                    symbol,
                    visibility,
                    initials,
                    type,
                    yaw,
                    rotation,
                    yIncluded,
                    global,
                    purpose,
                    temporary,
                    destination,
                    serverWaypoint,
                    createdAt,
                    world,
                    set);
        }
    }

    record Snapshot(Object world, Object set, String setName, List<Point> points, List<Point> setPoints) {
        public Snapshot {
            points = List.copyOf(points);
            setPoints = List.copyOf(setPoints);
        }

        public Snapshot(Object world, Object set, String setName, List<Point> points) {
            this(world, set, setName, points, List.of());
        }
    }

    Snapshot select(MapBridge.Context context, AreaGeometry geometry);

    Snapshot all(MapBridge.Context context);
    /**
     * Xaero's division from waypoint coordinates to map blocks; 1 when the waypoints belong to the viewed dimension.
     */
    default double dimensionScale() {
        return 1;
    }
    /** The map block where Xaero draws a waypoint coordinate. */
    static int mapBlock(int coordinate, double scale) {
        return scale == 1 ? coordinate : (int) Math.floor(coordinate / scale);
    }

    void edit(Snapshot snapshot, List<Point> from, List<Point> to) throws IOException;

    int colorRgb(int index);

    /** Xaero's name of the color; its number where this Minimap gives none. */
    default Component colorName(int index) {
        return Component.literal(Integer.toString(index + 1));
    }

    Snapshot captureSet(Snapshot snapshot);

    void delete(Snapshot snapshot) throws IOException;

    void restore(Snapshot snapshot) throws IOException;

    Point create(MapBridge.Context context, int x, int y, int z, String name) throws IOException;

    Point recreate(MapBridge.Context context, Point point) throws IOException;

    void removeCreated(MapBridge.Context context, Point point) throws IOException;
}
