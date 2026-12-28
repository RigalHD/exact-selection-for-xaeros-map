package dev.exactselection;

import static dev.exactselection.ModLog.LOG;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;

/**
 * Keeps an unsupported Xaero's Minimap version from crashing the game: the bridge links against Minimap internals,
 * so a renamed class or method surfaces as a LinkageError on first use. After one, waypoint features report
 * "unavailable" (null snapshots) and actions fail with a normal exception that the controller already shows.
 */
final class SafeWaypointAccess implements WaypointAccess {
    private final WaypointAccess delegate;
    private boolean broken, marksBroken;

    private SafeWaypointAccess(WaypointAccess delegate) {
        this.delegate = delegate;
    }

    /** The Minimap bridge, or null when the installed Minimap cannot even load it. */
    static WaypointAccess create(Supplier<WaypointAccess> bridge) {
        try {
            return new SafeWaypointAccess(bridge.get());
        } catch (LinkageError unsupported) {
            log(unsupported);
            return null;
        }
    }

    private static void log(LinkageError error) {
        LOG.warn("This Xaero's Minimap version is not supported; waypoint features are turned off", error);
    }

    private <T> T query(Supplier<T> call, T fallback) {
        if (broken) return fallback;
        try {
            return call.get();
        } catch (LinkageError error) {
            broken = true;
            log(error);
            return fallback;
        }
    }

    /** The list is partly the World Map's: failing to read it must not cost the Minimap's other features. */
    @Override
    public Marks marks(double scale) {
        if (broken || marksBroken) return Marks.NONE;
        try {
            return delegate.marks(scale);
        } catch (LinkageError error) {
            marksBroken = true;
            LOG.warn("This Xaero version is not supported; pictures are taken without waypoints", error);
            return Marks.NONE;
        }
    }

    private interface Action {
        void run() throws IOException;
    }

    private interface Result<T> {
        T get() throws IOException;
    }

    private <T> T action(Result<T> call) throws IOException {
        if (broken) throw new IllegalStateException("Unsupported Xaero's Minimap version");
        try {
            return call.get();
        } catch (LinkageError error) {
            broken = true;
            log(error);
            throw new IllegalStateException("Unsupported Xaero's Minimap version", error);
        }
    }

    private void action(Action call) throws IOException {
        action(() -> {
            call.run();
            return null;
        });
    }

    @Override
    public Snapshot select(MapBridge.Context context, AreaGeometry geometry) {
        return query(() -> delegate.select(context, geometry), null);
    }

    @Override
    public Snapshot all(MapBridge.Context context) {
        return query(() -> delegate.all(context), null);
    }

    @Override
    public double dimensionScale() {
        return query(delegate::dimensionScale, 1.0);
    }

    @Override
    public int colorRgb(int index) {
        return query(() -> delegate.colorRgb(index), 0xFFFFFF);
    }

    @Override
    public Component colorName(int index) {
        return query(() -> delegate.colorName(index), Component.literal(Integer.toString(index + 1)));
    }

    @Override
    public Snapshot captureSet(Snapshot snapshot) {
        return query(() -> delegate.captureSet(snapshot), snapshot);
    }

    @Override
    public void edit(Snapshot snapshot, List<Point> from, List<Point> to) throws IOException {
        action(() -> delegate.edit(snapshot, from, to));
    }

    @Override
    public void delete(Snapshot snapshot) throws IOException {
        action(() -> delegate.delete(snapshot));
    }

    @Override
    public void restore(Snapshot snapshot) throws IOException {
        action(() -> delegate.restore(snapshot));
    }

    @Override
    public Point create(MapBridge.Context context, int x, int y, int z, String name) throws IOException {
        return action(() -> delegate.create(context, x, y, z, name));
    }

    @Override
    public Point recreate(MapBridge.Context context, Point point) throws IOException {
        return action(() -> delegate.recreate(context, point));
    }

    @Override
    public void removeCreated(MapBridge.Context context, Point point) throws IOException {
        action(() -> delegate.removeCreated(context, point));
    }
}
