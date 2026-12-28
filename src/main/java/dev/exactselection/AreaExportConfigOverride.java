package dev.exactselection;

import xaero.lib.common.config.option.ConfigOption;
import xaero.map.config.primary.option.WorldMapPrimaryClientConfigOptions;

/** Xaero's export settings for the duration of one export of ours, without changing what the user has set. */
public final class AreaExportConfigOverride {
    public record Values(boolean multipleImages, int scaleDownSquare, boolean highlights, float brightness) {}

    private static final ThreadLocal<Values> ACTIVE = new ThreadLocal<>();

    private AreaExportConfigOverride() {}

    public static Scope begin(Values values) {
        Values previous = ACTIVE.get();
        ACTIVE.set(values);
        return () -> {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        };
    }

    public static Object override(ConfigOption<?> option, Object original) {
        Values values = ACTIVE.get();
        if (values == null) return original;
        if (option == WorldMapPrimaryClientConfigOptions.EXPORT_MULTIPLE_IMAGES) return values.multipleImages();
        if (option == WorldMapPrimaryClientConfigOptions.EXPORT_SCALE_DOWN_SQUARE) return values.scaleDownSquare();
        if (option == WorldMapPrimaryClientConfigOptions.EXPORT_HIGHLIGHTS) return values.highlights();
        return original;
    }

    /** The map brightness our export asks for in place of the one Xaero worked out. */
    public static float brightness(float original) {
        Values values = ACTIVE.get();
        return values == null ? original : values.brightness();
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
