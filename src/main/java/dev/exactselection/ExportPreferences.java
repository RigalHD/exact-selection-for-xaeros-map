package dev.exactselection;

import static dev.exactselection.ModLog.LOG;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/**
 * The PNG export window's last choices, shared by all worlds: folder, light, scale, areas, their names and their
 * fill.
 */
final class ExportPreferences {
    static final int[] SCALES = {1, 2, 4, 8};

    /** The light of the picture: as the map has it now, or Xaero's day or night. */
    enum Time {
        NOW,
        DAY,
        NIGHT
    }

    private final Path file;
    /** Empty means Xaero's own export folder. */
    String folder = "";

    Time time = Time.NOW;
    int scale = 4;
    boolean labels = true;
    boolean areas = true;
    boolean fill = true;
    boolean waypoints = true;

    private ExportPreferences(Path file) {
        this.file = file;
    }

    static ExportPreferences load(Path root) {
        ExportPreferences preferences =
                new ExportPreferences(ModFiles.directory(root).resolve("export.json"));
        if (!Files.exists(preferences.file)) return preferences;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(preferences.file, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            preferences.folder = json.has("folder") ? json.get("folder").getAsString() : "";
            // The older files knew only day and night, and day was what they started with.
            String time = json.has("time") ? json.get("time").getAsString() : "";
            preferences.time = Arrays.stream(Time.values())
                    .filter(t -> t.name().equalsIgnoreCase(time))
                    .findFirst()
                    .orElse(json.has("night") && json.get("night").getAsBoolean() ? Time.NIGHT : Time.NOW);
            int scale = json.has("scale") ? json.get("scale").getAsInt() : 4;
            preferences.scale = Arrays.stream(SCALES).anyMatch(s -> s == scale) ? scale : 4;
            preferences.labels = !json.has("labels") || json.get("labels").getAsBoolean();
            preferences.areas = !json.has("areas") || json.get("areas").getAsBoolean();
            String fill = json.has("fill") ? "fill" : "ownFill";
            preferences.fill = !json.has(fill) || json.get(fill).getAsBoolean();
            preferences.waypoints =
                    !json.has("waypoints") || json.get("waypoints").getAsBoolean();
        } catch (Exception e) {
            LOG.warn("Could not read export preferences; using defaults", e);
        }
        return preferences;
    }

    void save() {
        JsonObject json = new JsonObject();
        json.addProperty("folder", folder);
        json.addProperty("time", time.name().toLowerCase(Locale.ROOT));
        json.addProperty("scale", scale);
        json.addProperty("labels", labels);
        json.addProperty("areas", areas);
        json.addProperty("fill", fill);
        json.addProperty("waypoints", waypoints);
        try {
            SavedAreaStore.writeAtomically(file, json.toString());
        } catch (IOException e) {
            LOG.warn("Could not save export preferences", e);
        }
    }
}
