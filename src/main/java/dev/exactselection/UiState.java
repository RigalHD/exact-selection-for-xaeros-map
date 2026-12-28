package dev.exactselection;

import static dev.exactselection.ModLog.LOG;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the interface remembers between game sessions, shared by all worlds: the units, snapping, the style of the
 * next saved area and the choices of the Size and Move windows.
 */
final class UiState {
    /** Null keeps the state in memory only, as the checks need: they share one folder between controllers. */
    private final Path file;

    boolean chunks;
    /** Whether map points stick to the edges and corners of saved areas. */
    boolean snap = true;

    int newAreaColor = AreaPalette.DEFAULT;
    int newAreaOpacity = 25;
    /** The step of the exact numbers, as a place in their list of steps. */
    int exactStep;
    /** How much land the magic brush takes, {@link BrushFill#USUAL} in the middle. */
    int brushReach = BrushFill.USUAL;
    /** Whether the offer of the tutorial has been answered. */
    boolean tutorialSeen;
    /** Which of the frame's nine points stays when its size is typed; 0 is corner A. */
    int exactAnchor;
    /** Where the player left each window and the tooltip, by name; one that is absent stands at its usual place. */
    final Map<String, int[]> places = new LinkedHashMap<>();
    /** The last colors of one's own, newest first. */
    final List<Integer> recentColors = new ArrayList<>();

    private UiState(Path file) {
        this.file = file;
    }

    /** A state that is never read from or written to disk. */
    static UiState inMemory() {
        UiState state = new UiState(null);
        // The checks of the interface do not want the offer of the tutorial over the map.
        state.tutorialSeen = true;
        return state;
    }

    /** Reads {@code <root>/xaero-exact-selection/ui.json}; a missing or unreadable file gives the defaults. */
    static UiState load(Path root) {
        UiState state = new UiState(ModFiles.directory(root).resolve("ui.json"));
        if (!Files.exists(state.file)) return state;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(state.file, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            if (json.has("chunks")) state.chunks = json.get("chunks").getAsBoolean();
            if (json.has("snap")) state.snap = json.get("snap").getAsBoolean();
            if (json.has("newAreaColor"))
                state.newAreaColor = json.get("newAreaColor").getAsInt() & 0xFFFFFF;
            if (json.has("newAreaOpacity"))
                state.newAreaOpacity =
                        Math.max(0, Math.min(100, json.get("newAreaOpacity").getAsInt()));
            if (json.has("exactStep"))
                state.exactStep = Math.max(0, Math.min(2, json.get("exactStep").getAsInt()));
            if (json.has("tutorialSeen"))
                state.tutorialSeen = json.get("tutorialSeen").getAsBoolean();
            if (json.has("brushReach"))
                state.brushReach =
                        Math.max(0, Math.min(100, json.get("brushReach").getAsInt()));
            if (json.has("exactAnchor"))
                state.exactAnchor =
                        Math.max(0, Math.min(8, json.get("exactAnchor").getAsInt()));
            if (json.has("places"))
                for (var place : json.getAsJsonObject("places").entrySet()) {
                    JsonArray at = place.getValue().getAsJsonArray();
                    state.places.put(
                            place.getKey(),
                            new int[] {at.get(0).getAsInt(), at.get(1).getAsInt()});
                }
            if (json.has("recentColors"))
                for (JsonElement color : json.getAsJsonArray("recentColors"))
                    if (state.recentColors.size() < 4) state.recentColors.add(color.getAsInt() & 0xFFFFFF);
        } catch (Exception e) {
            LOG.warn("Could not read the interface state; using defaults", e);
        }
        return state;
    }

    void save() {
        if (file == null) return;
        JsonObject json = new JsonObject();
        json.addProperty("chunks", chunks);
        json.addProperty("snap", snap);
        json.addProperty("newAreaColor", newAreaColor);
        json.addProperty("newAreaOpacity", newAreaOpacity);
        json.addProperty("exactStep", exactStep);
        json.addProperty("brushReach", brushReach);
        json.addProperty("tutorialSeen", tutorialSeen);
        json.addProperty("exactAnchor", exactAnchor);
        JsonObject left = new JsonObject();
        places.forEach((name, at) -> {
            JsonArray pair = new JsonArray();
            pair.add(at[0]);
            pair.add(at[1]);
            left.add(name, pair);
        });
        json.add("places", left);
        JsonArray recent = new JsonArray();
        recentColors.forEach(recent::add);
        json.add("recentColors", recent);
        try {
            SavedAreaStore.writeAtomically(file, json.toString());
        } catch (IOException e) {
            LOG.warn("Could not save the interface state", e);
        }
    }
}
