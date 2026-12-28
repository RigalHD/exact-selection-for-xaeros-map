package dev.exactselection;

import static dev.exactselection.ModLog.LOG;

import dev.exactselection.SavedAreaStore.Group;
import dev.exactselection.mixin.MapSaveLoadAccessor;
import dev.exactselection.mixin.PNGExporterAccessor;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import xaero.map.MapProcessor;
import xaero.map.file.MapSaveLoad;
import xaero.map.file.export.PNGExportResult;
import xaero.map.gui.MapTileSelection;
import xaero.map.world.MapWorld;

/**
 * Exports a part of the map to PNG: Xaero renders whole chunks on the client thread, then the image is cropped to the
 * shape, enlarged and overlaid with saved areas in the background.
 */
public final class AreaExportService {
    public record Result(Path file, int width, int height) {}
    /** The area exceeds {@link #MAX_PIXELS}; the user can act on this, unlike other export failures. */
    public static final class TooLargeException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        TooLargeException(String message) {
            super(message);
        }
    }
    /** Xaero has no map of the area because nobody explored it; the user can act on this too. */
    public static final class UnexploredException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        UnexploredException() {
            super("The area has not been explored");
        }
    }
    /**
     * What the export window chose: target folder and file name, Xaero's map brightness, image pixels per block,
     * the saved areas with their names and fill, the game's pixel font (null draws names with a plain system font)
     * the map's own zoom in interface pixels per block, which sizes and places them as on screen, and the waypoint
     * marks (null: none).
     */
    public record Options(
            Path folder,
            String fileName,
            float brightness,
            int scale,
            boolean labels,
            boolean areas,
            boolean fill,
            PixelFont font,
            double guiPerBlock,
            WaypointPainter waypoints) {}

    public static final long MAX_PIXELS = 8_000_000L;
    /** Upper bound for the scaled output image, which is held in memory as 4 bytes per pixel. */
    public static final long MAX_OUTPUT_PIXELS = 16_000_000L;

    private AreaExportService() {}

    /**
     * Renders the native Xaero image on the client thread, then crops, composes and writes the PNG in the
     * background so a large export does not freeze the game. Validation and native rendering errors are thrown
     * directly; later failures complete the returned future exceptionally.
     */
    public static CompletableFuture<Result> export(
            MapProcessor processor,
            MapBridge.Context context,
            AreaGeometry territory,
            List<SavedAreaStore.Area> overlays,
            List<Group> groups,
            Options options)
            throws Exception {
        RawJob job = renderNative(processor, context, territory, overlays, groups, options);
        try {
            return CompletableFuture.supplyAsync(
                    () -> {
                        try {
                            return finish(job);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    },
                    Util.backgroundExecutor());
        } catch (RuntimeException rejected) {
            cleanUp(rejected, job.jobDirectory());
            throw rejected;
        }
    }

    /** A native Xaero image in its own job directory, waiting to be cropped and composed. */
    record RawJob(
            Path jobDirectory,
            Path exportRoot,
            String id,
            long rawWidth,
            long rawHeight,
            int cropX,
            int cropZ,
            int width,
            int height,
            AreaGeometry territory,
            List<SavedAreaStore.Area> overlays,
            List<Group> groups,
            Options options) {}

    /** Whether a shape of these bounds can be exported at {@code scale} image pixels per block. */
    public static boolean fits(GeometryBounds bounds, int scale) {
        long width = bounds.width(), height = bounds.length();
        return width * height <= MAX_PIXELS
                && rawPixels(bounds) <= MAX_PIXELS
                && width * scale * height * scale <= MAX_OUTPUT_PIXELS;
    }

    /** Xaero renders whole chunks: the size of the image it makes for these bounds, which has the same limit. */
    static long rawPixels(GeometryBounds bounds) {
        long chunksX = Math.floorDiv(bounds.maxX() - 1, 16L) - Math.floorDiv(bounds.minX(), 16L) + 1;
        long chunksZ = Math.floorDiv(bounds.maxZ() - 1, 16L) - Math.floorDiv(bounds.minZ(), 16L) + 1;
        return chunksX * 16 * chunksZ * 16;
    }

    /** Xaero's own export folder, where the window starts unless the user chose another one; null when not ready. */
    public static Path defaultFolder(MapProcessor processor) {
        if (processor == null) return null;
        try {
            var exporter = ((MapSaveLoadAccessor) processor.getMapSaveLoad()).exactselection$getPngExporter();
            Path folder = ((PNGExporterAccessor) exporter).exactselection$getDestinationPath();
            return folder == null ? null : folder.toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            return null;
        }
    }

    // The override scope is only opened and closed around Xaero's export; nothing in the block names it.
    @SuppressWarnings("try")
    private static RawJob renderNative(
            MapProcessor processor,
            MapBridge.Context context,
            AreaGeometry territory,
            List<SavedAreaStore.Area> overlays,
            List<Group> groups,
            Options options)
            throws Exception {
        if (!Minecraft.getInstance().isSameThread())
            throw new IllegalStateException("Map export must run on the client thread");
        if (processor == null || context == null || territory == null)
            throw new IllegalArgumentException("Missing map or area context");
        MapWorld world = processor.getMapWorld();
        if (world == null
                || world != context.world()
                || !processor.isMapWorldUsable()
                || world.getCurrentDimension() == null
                || !Objects.equals(world.getCurrentDimensionId(), context.dimension())
                || !Objects.equals(world.getCurrentDimension().getCurrentMultiworld(), context.subworld()))
            throw new IllegalStateException("The viewed map context changed");

        GeometryBounds bounds = territory.bounds();
        long width = bounds.width(), height = bounds.length();
        long pixels = Math.multiplyExact(width, height);
        if (width < 1 || height < 1 || pixels > MAX_PIXELS || !fits(bounds, options.scale()))
            throw new TooLargeException("Area is too large to export safely");
        long minChunkX = Math.floorDiv(bounds.minX(), 16L);
        long minChunkZ = Math.floorDiv(bounds.minZ(), 16L);
        long maxChunkX = Math.floorDiv(bounds.maxX() - 1, 16L);
        long maxChunkZ = Math.floorDiv(bounds.maxZ() - 1, 16L);
        long rawWidth = Math.multiplyExact(maxChunkX - minChunkX + 1, 16L);
        long rawHeight = Math.multiplyExact(maxChunkZ - minChunkZ + 1, 16L);
        if (Math.multiplyExact(rawWidth, rawHeight) > MAX_PIXELS)
            throw new TooLargeException("Chunk-aligned export would exceed the safe image size");

        MapSaveLoad saveLoad = processor.getMapSaveLoad();
        MapSaveLoadAccessor saveLoadAccess = (MapSaveLoadAccessor) saveLoad;
        if (saveLoadAccess.exactselection$isExporting())
            throw new IllegalStateException("Xaero is already exporting a map");
        var mapExporter = saveLoadAccess.exactselection$getPngExporter();
        PNGExporterAccessor exporterAccess = (PNGExporterAccessor) mapExporter;
        Path previousDestination = exporterAccess.exactselection$getDestinationPath();
        Path exportRoot = Objects.requireNonNull(previousDestination, "Xaero export directory is not ready")
                .toAbsolutePath()
                .normalize();
        Files.createDirectories(exportRoot);
        removeLeftoverJobs(exportRoot);
        String id = UUID.randomUUID().toString();
        Path jobDirectory = exportRoot.resolve(".raw-" + id);
        Files.createDirectories(jobDirectory);
        saveLoadAccess.exactselection$setExporting(true);
        try {
            exporterAccess.exactselection$setDestinationPath(jobDirectory);
            MapTileSelection selection = new MapTileSelection(Math.toIntExact(minChunkX), Math.toIntExact(minChunkZ));
            selection.setEnd(Math.toIntExact(maxChunkX), Math.toIntExact(maxChunkZ));
            PNGExportResult nativeResult;
            try (AreaExportConfigOverride.Scope ignored = AreaExportConfigOverride.begin(
                    new AreaExportConfigOverride.Values(false, 0, false, options.brightness()))) {
                nativeResult = mapExporter.export(
                        processor,
                        processor.worldBiomeRegistry,
                        processor.getWorldDimensionTypeRegistry(),
                        selection,
                        saveLoad.getOldFormatSupport());
            }
            if (nativeResult != null && nativeResult.getType().name().equals("EMPTY")) throw new UnexploredException();
            if (nativeResult == null || !nativeResult.getType().isSuccess())
                throw new IOException("Xaero map rendering failed: "
                        + (nativeResult == null
                                ? "no result"
                                : nativeResult.getType().name()));
            return new RawJob(
                    jobDirectory,
                    exportRoot,
                    id,
                    rawWidth,
                    rawHeight,
                    Math.toIntExact(bounds.minX() - minChunkX * 16L),
                    Math.toIntExact(bounds.minZ() - minChunkZ * 16L),
                    Math.toIntExact(width),
                    Math.toIntExact(height),
                    territory,
                    overlays,
                    groups,
                    options);
        } catch (Throwable failure) {
            cleanUp(failure, jobDirectory);
            throw failure;
        } finally {
            exporterAccess.exactselection$setDestinationPath(previousDestination);
            saveLoadAccess.exactselection$setExporting(false);
        }
    }

    /** Job folders left by a game that stopped mid-export; only one export runs at a time, so none of them is live. */
    static void removeLeftoverJobs(Path exportRoot) {
        try (var entries = Files.list(exportRoot)) {
            for (Path entry : entries.filter(
                            path -> path.getFileName().toString().startsWith(".raw-"))
                    .toList()) deleteOwnedTree(entry);
        } catch (IOException | UncheckedIOException e) {
            LOG.warn("Could not remove the temporary files of an earlier export in {}", exportRoot, e);
        }
    }

    /** Off the client thread: everything here only touches the job's own files and immutable area data. */
    static Result finish(RawJob job) throws IOException {
        Path folder = job.options().folder();
        Files.createDirectories(folder);
        Path finalPath = uniqueFile(folder, job.options().fileName());
        Path tempFinal = folder.resolve(".ExactSelection-" + job.id() + ".tmp");
        try {
            List<Path> rawFiles;
            try (var paths = Files.walk(job.jobDirectory())) {
                rawFiles = paths.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName()
                                .toString()
                                .toLowerCase(Locale.ROOT)
                                .endsWith(".png"))
                        .toList();
            }
            if (rawFiles.size() != 1)
                throw new IOException("Expected one rendered map image, found " + rawFiles.size());
            BufferedImage raw = ImageIO.read(rawFiles.get(0).toFile());
            if (raw == null || raw.getWidth() != job.rawWidth() || raw.getHeight() != job.rawHeight())
                throw new IOException("Xaero returned an unexpected image size");
            BufferedImage output = compose(
                    raw,
                    job.cropX(),
                    job.cropZ(),
                    job.width(),
                    job.height(),
                    job.territory(),
                    job.options().areas() ? job.overlays() : List.of(),
                    job.groups(),
                    job.options());
            if (!ImageIO.write(output, "png", tempFinal.toFile())) throw new IOException("PNG writer is unavailable");
            try {
                Files.move(tempFinal, finalPath, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFinal, finalPath);
            }
            // The PNG is complete; leftover temporary files must not turn this into a failed export.
            cleanUp(null, tempFinal, job.jobDirectory());
            return new Result(finalPath, output.getWidth(), output.getHeight());
        } catch (Throwable failure) {
            cleanUp(failure, tempFinal, job.jobDirectory());
            throw failure;
        }
    }

    /** Best-effort removal: errors are attached to the export failure, or only logged when the export succeeded. */
    private static void cleanUp(Throwable failure, Path... paths) {
        for (Path path : paths) {
            try {
                deleteOwnedTree(path);
            } catch (IOException | UncheckedIOException e) {
                if (failure != null) failure.addSuppressed(e);
                else LOG.warn("Exported map is ready, but temporary files could not be removed: {}", path, e);
            }
        }
    }

    private static Path uniqueFile(Path folder, String name) {
        String base = name.endsWith(".png") ? name.substring(0, name.length() - 4) : name;
        Path file = folder.resolve(base + ".png");
        for (int i = 2; Files.exists(file); i++) file = folder.resolve(base + "-" + i + ".png");
        return file;
    }

    /**
     * Draws the map like the in-game World Map: Xaero's pixels enlarged without smoothing, then each visible area
     * with its outline, then the names, above all fills, and the waypoints over everything. Lines, letters and plates
     * are as large against the map as they are on screen.
     */
    private static BufferedImage compose(
            BufferedImage raw,
            int cropX,
            int cropZ,
            int width,
            int height,
            AreaGeometry territory,
            List<SavedAreaStore.Area> areas,
            List<Group> groups,
            Options options) {
        int scale = options.scale();
        // Image pixels in one interface pixel: whole, so that letters and lines stay sharp.
        int unit = (int) Math.max(1, Math.round(scale / options.guiPerBlock()));
        BufferedImage image = new BufferedImage(width * scale, height * scale, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            Map<String, Boolean> groupVisibility = new HashMap<>();
            for (Group group : groups) groupVisibility.put(group.id(), group.visible());
            // Hard pixel edges, as on the in-game map.
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            long originX = territory.bounds().minX(),
                    originZ = territory.bounds().minZ();
            Path2D.Double clip = path(territory, originX, originZ, scale);
            graphics.clip(clip);
            graphics.drawImage(
                    raw, -cropX * scale, -cropZ * scale, raw.getWidth() * scale, raw.getHeight() * scale, null);
            List<SavedAreaStore.Area> named = new ArrayList<>();
            for (SavedAreaStore.Area area : areas) {
                if (!area.visible() || !groupVisibility.getOrDefault(area.groupId(), true)) continue;
                AreaGeometry geometry = area.geometry();
                if (!geometry.bounds().intersectsPositiveArea(territory.bounds())) continue;
                named.add(area);
                Path2D.Double areaPath = path(geometry, originX, originZ, scale);
                graphics.setColor(new Color(area.color() & 0xFFFFFF));
                graphics.setStroke(new BasicStroke(unit, BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER));
                // A route is only its line.
                if (geometry.closed() && options.fill()) {
                    graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, area.opacity() / 100.0f));
                    graphics.fill(areaPath);
                    graphics.setComposite(AlphaComposite.SrcOver);
                }
                graphics.draw(areaPath);
            }
            if (options.labels()) {
                // A name near the edge of a polygon may reach past it, like one on the map.
                graphics.setClip(null);
                for (SavedAreaStore.Area area : named) {
                    MapOverlays.ScreenPoint at =
                            LabelAnchor.inPicture(territory, area.geometry(), options.guiPerBlock());
                    if (at == null) continue;
                    double pixels = scale / options.guiPerBlock();
                    drawAreaLabel(graphics, image, area, at.x() * pixels, at.y() * pixels, options.font(), unit);
                }
            }
            if (options.waypoints() != null) {
                // A rectangle's picture is cut at its edge alone; a contour cuts a mark as it cuts the map.
                graphics.setClip(territory instanceof RectangleGeometry ? null : clip);
                options.waypoints()
                        .paint(graphics, originX, originZ, scale, unit, options.brightness(), options.font());
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    /**
     * The in-game map label around a point: the name in the area's color with Minecraft's drop shadow on a dark
     * plate, moved as far as it takes to lie inside the picture.
     */
    private static void drawAreaLabel(
            Graphics2D graphics,
            BufferedImage image,
            SavedAreaStore.Area area,
            double x,
            double y,
            PixelFont font,
            int unit) {
        String name = area.name();
        boolean pixel = font != null && font.supports(name);
        Font fallback = new Font(Font.SANS_SERIF, Font.PLAIN, 8 * unit);
        // The game counts the gap after the last letter in a name's width.
        int textWidth = pixel
                ? (font.width(name) + 1) * unit
                : graphics.getFontMetrics(fallback).stringWidth(name);
        int boxWidth = textWidth + 2 * Skin.LABEL_PAD * unit, boxHeight = Skin.LABEL_HEIGHT * unit;
        int left = (int) Math.round(x) - boxWidth / 2, top = (int) Math.round(y) - Skin.LABEL_RISE * unit;
        left = Math.max(0, Math.min(image.getWidth() - boxWidth, left));
        top = Math.max(0, Math.min(image.getHeight() - boxHeight, top));
        graphics.setColor(new Color(Skin.LABEL_PLATE, true));
        graphics.fillRect(left, top, boxWidth, boxHeight);
        int color = Skin.readable(area.color());
        int textX = left + Skin.LABEL_PAD * unit, textY = top + Skin.LABEL_TEXT_TOP * unit;
        if (pixel) {
            font.draw(graphics, name, textX, textY, unit, color);
        } else {
            graphics.setFont(fallback);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            int baseline = textY + graphics.getFontMetrics().getAscent();
            graphics.setColor(new Color((color & 0xFCFCFC) >> 2));
            graphics.drawString(name, textX + unit, baseline + unit);
            graphics.setColor(new Color(color));
            graphics.drawString(name, textX, baseline);
        }
    }

    private static Path2D.Double path(AreaGeometry geometry, long originX, long originZ, int scale) {
        List<GridPoint> vertices = geometry.vertices();
        Path2D.Double path = new Path2D.Double(Path2D.WIND_NON_ZERO, vertices.size());
        GridPoint first = vertices.get(0);
        path.moveTo((first.x() - originX) * (double) scale, (first.z() - originZ) * (double) scale);
        for (int i = 1; i < vertices.size(); i++) {
            GridPoint point = vertices.get(i);
            path.lineTo((point.x() - originX) * (double) scale, (point.z() - originZ) * (double) scale);
        }
        if (geometry.closed()) path.closePath();
        return path;
    }

    private static void deleteOwnedTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        IOException first = null;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    if (first == null) first = e;
                    else first.addSuppressed(e);
                }
            }
        }
        if (first != null) throw first;
    }
}
