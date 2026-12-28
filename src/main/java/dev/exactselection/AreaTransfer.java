package dev.exactselection;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import dev.exactselection.SavedAreaStore.State;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Area exchange files: the saved-area schema with a format marker, written to and read from one folder. */
final class AreaTransfer {
    static final String FORMAT = "xaero-exact-selection-areas";
    /** A vertex takes about 30 bytes in a file, so 500 areas of 2048 vertices are about 30 MB. */
    static final long MAX_FILE_BYTES = 64L * 1024 * 1024;

    static final class TooLargeException extends IOException {
        private static final long serialVersionUID = 1L;

        TooLargeException() {
            super("Area file is too large");
        }
    }

    record Merge(State state, int added, int skipped, int groupsAdded) {}

    private AreaTransfer() {}

    /** {@code <root>/xaero-exact-selection/exports}: the folder exports go to and imports are listed from. */
    static Path folder(Path root) {
        return ModFiles.directory(root).resolve("exports");
    }

    /** Writes {@code areas} and the groups they use; returns the new file. */
    static Path export(Path folder, String label, List<Area> areas, List<Group> groups) throws IOException {
        Set<String> used = new HashSet<>();
        for (Area area : areas) if (area.groupId() != null) used.add(area.groupId());
        State state = new State(
                areas,
                groups.stream().filter(group -> used.contains(group.id())).toList());
        JsonObject json = SavedAreaStore.encode(state);
        json.addProperty("format", FORMAT);
        json.remove("showOnMap");
        json.remove("showOnMinimap");
        json.remove("showNames");
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT));
        Path file = unique(folder, safe(label) + "-" + stamp);
        SavedAreaStore.writeAtomically(file, json.toString());
        return file;
    }

    /** Exchange files in the folder, newest first; an absent folder has none. */
    static List<Path> list(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (var files = Files.list(folder)) {
            return files.filter(path -> path.getFileName()
                            .toString()
                            .toLowerCase(Locale.ROOT)
                            .endsWith(".json"))
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparing((Path path) -> {
                                try {
                                    return Files.getLastModifiedTime(path).toMillis();
                                } catch (IOException e) {
                                    return 0L;
                                }
                            })
                            .reversed()
                            .thenComparing(Path::toString))
                    .toList();
        }
    }

    /** Reads and validates an exchange file with the same rules as saved-area files. */
    static State read(Path file) throws IOException {
        // Files come from other people.
        if (Files.size(file) > MAX_FILE_BYTES) throw new TooLargeException();
        try {
            JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            if (!json.has("format") || !FORMAT.equals(json.get("format").getAsString()))
                throw new IOException("Not an Exact Selection area file");
            return SavedAreaStore.decode(json);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Invalid area file", e);
        }
    }

    /**
     * What a file would do: {@code added} areas are new, {@code sameName} names those that differ from an area of the
     * same name and group here, {@code skipped} are here already.
     */
    record Preview(int added, List<String> sameName, int skipped) {}

    static Preview preview(State current, State incoming) {
        Sorted sorted = sort(current, incoming);
        return new Preview(
                (int) sorted.areas().stream()
                        .filter(entry -> entry.namesake() == null)
                        .count(),
                sorted.areas().stream()
                        .filter(entry -> entry.namesake() != null)
                        .map(entry -> entry.area().name())
                        .toList(),
                sorted.skipped());
    }

    static Merge merge(State current, State incoming) {
        return merge(current, incoming, false);
    }

    /**
     * Adds {@code incoming} to {@code current}. Groups are matched by name, missing ones are created; areas get new
     * ids, and an area identical in name, shape, color, fill and group to an existing one is skipped. With
     * {@code replaceSameName} an area of the same name and group as one here gives it its shape, color and fill instead:
     * the one here keeps its id and its place among the layers. The result counts both as added.
     */
    static Merge merge(State current, State incoming, boolean replaceSameName) {
        Sorted sorted = sort(current, incoming);
        List<Area> areas = new ArrayList<>(current.areas());
        for (Incoming entry : sorted.areas()) {
            Area area = entry.area();
            if (replaceSameName && entry.namesake() != null)
                areas.replaceAll(here -> here.id().equals(entry.namesake())
                        ? here.withGeometry(area.geometry())
                                .withColor(area.color())
                                .withOpacity(area.opacity())
                        : here);
            else areas.add(area.withId(UUID.randomUUID().toString()));
        }
        return new Merge(
                new State(areas, sorted.groups(), current.showOnMap(), current.showOnMinimap(), current.showNames()),
                sorted.areas().size(),
                sorted.skipped(),
                sorted.groupsAdded());
    }

    /** An area from a file, with the id of the area here that has its name and group but differs from it. */
    private record Incoming(Area area, String namesake) {}

    private record Sorted(List<Group> groups, List<Incoming> areas, int skipped, int groupsAdded) {}

    private static Sorted sort(State current, State incoming) {
        List<Group> groups = new ArrayList<>(current.groups());
        Map<String, String> groupIds = new HashMap<>();
        int groupsAdded = 0;
        for (Group group : incoming.groups()) {
            String groupName = clean(group.name());
            Group existing = groups.stream()
                    .filter(g -> g.name().equalsIgnoreCase(groupName))
                    .findFirst()
                    .orElse(null);
            if (existing == null) {
                existing = new Group(
                        UUID.randomUUID().toString(), groupName, group.visible(), group.icon(), group.minimap());
                groups.add(existing);
                groupsAdded++;
            }
            groupIds.put(group.id(), existing.id());
        }
        // Areas here that are spoken for: the file holds them unchanged, or another of its areas replaces them.
        Set<String> taken = new HashSet<>();
        List<Area> fresh = new ArrayList<>();
        int skipped = 0;
        for (Area incomingArea : incoming.areas()) {
            Area area = incomingArea
                    .withName(clean(incomingArea.name()))
                    .withGroup(incomingArea.groupId() == null ? null : groupIds.get(incomingArea.groupId()));
            Area twin = current.areas().stream()
                    .filter(here -> identical(here, area))
                    .findFirst()
                    .orElse(null);
            if (twin != null) taken.add(twin.id());
            if (twin != null || fresh.stream().anyMatch(other -> identical(other, area))) skipped++;
            else fresh.add(area);
        }
        List<Incoming> areas = new ArrayList<>();
        for (Area area : fresh) {
            String namesake = current.areas().stream()
                    .filter(here -> !taken.contains(here.id())
                            && here.name().equals(area.name())
                            && Objects.equals(here.groupId(), area.groupId()))
                    .map(Area::id)
                    .findFirst()
                    .orElse(null);
            if (namesake != null) taken.add(namesake);
            areas.add(new Incoming(area, namesake));
        }
        return new Sorted(groups, areas, skipped, groupsAdded);
    }

    /** The same name, look, group and outline. */
    private static boolean identical(Area a, Area b) {
        return a.name().equals(b.name())
                && a.color() == b.color()
                && a.opacity() == b.opacity()
                && Objects.equals(a.groupId(), b.groupId())
                // The kind and the outline, not the geometry itself: a rectangle in memory may keep its corners in the
                // order they were drawn.
                && a.geometry().getClass() == b.geometry().getClass()
                && a.geometry().vertices().equals(b.geometry().vertices());
    }

    /** A name from someone else's file without control characters and the game's formatting sign. */
    static String clean(String name) {
        String cleaned = name.replaceAll("[\\p{Cntrl}\u00A7]", "").trim();
        return cleaned.isEmpty() ? "?" : cleaned;
    }

    private static String safe(String label) {
        String cleaned = label.replaceAll("[^\\p{L}\\p{N}._-]+", "_").replaceAll("^_+|_+$", "");
        cleaned = cleaned.isEmpty() ? "areas" : cleaned;
        return cleaned.length() > 40 ? cleaned.substring(0, 40) : cleaned;
    }

    private static Path unique(Path folder, String base) {
        Path file = folder.resolve(base + ".json");
        for (int i = 2; Files.exists(file); i++) file = folder.resolve(base + "-" + i + ".json");
        return file;
    }
}
