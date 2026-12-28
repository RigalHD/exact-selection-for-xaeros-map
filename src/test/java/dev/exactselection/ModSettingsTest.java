package dev.exactselection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.exactselection.ModSettings.Field;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What saves at once: the default without a file, what an older file says and what the lamps write. */
class ModSettingsTest {
    private static List<Field> covered(ModSettings settings) {
        return Arrays.stream(Field.values()).filter(settings::covers).toList();
    }

    private static void write(Path config, String json) throws IOException {
        Path file = config.resolve("xaero-exact-selection/settings.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, json);
    }

    @Test
    void withoutAFileEverythingButTheBordersSavesAtOnce(@TempDir Path config) {
        assertEquals(List.of(Field.NAME, Field.GROUP, Field.COLOR, Field.OPACITY), covered(ModSettings.load(config)));
    }

    @Test
    void anExistingFileIsReadAsBefore(@TempDir Path config) throws IOException {
        write(config, "{\"autosave\":{\"enabled\":false,\"fields\":[\"name\"]}}");
        assertEquals(List.of(), covered(ModSettings.load(config)));
        write(config, "{\"autosave\":{\"enabled\":true,\"fields\":[\"geometry\"]}}");
        assertEquals(List.of(Field.GEOMETRY), covered(ModSettings.load(config)));
    }

    @Test
    void anUnreadableFileSavesNothingAtOnce(@TempDir Path config) throws IOException {
        write(config, "not json");
        assertFalse(ModSettings.load(config).enabled());
    }

    @Test
    void aLampSwitchesItsOwnFieldsAndNoLampSwitchesAutosaveOff(@TempDir Path config) throws IOException {
        // Fields listed while autosave was off do not come back with the first lamp.
        write(config, "{\"autosave\":{\"enabled\":false,\"fields\":[\"name\",\"group\",\"geometry\"]}}");
        ModSettings settings = ModSettings.load(config);
        settings.set(true, Field.COLOR, Field.OPACITY);
        assertEquals(List.of(Field.COLOR, Field.OPACITY), covered(ModSettings.load(config)));
        settings.set(false, Field.COLOR, Field.OPACITY);
        assertFalse(ModSettings.load(config).enabled());
        settings.set(true, Field.GEOMETRY);
        assertTrue(ModSettings.load(config).enabled());
    }

    @Test
    void copiedNumbersAreRoundedAsChosen(@TempDir Path config) {
        ModSettings settings = ModSettings.load(config);
        assertEquals("10393", settings.rounded(10393.6));
        settings.setRounding(ModSettings.Rounding.UP);
        assertEquals("10394", settings.rounded(10393.6));
        assertEquals("10394", settings.rounded(10394.0000000001));
    }
}
