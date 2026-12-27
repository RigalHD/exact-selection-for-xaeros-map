package dev.exactselection;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A corner typed or pasted into the A and B fields. */
class CoordinatePairTest {
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "334 -180            | 334 |    | -180",
                "334, -180           | 334 |    | -180",
                "334;-180            | 334 |    | -180",
                "  334   -180        | 334 |    | -180",
                "334, −180           | 334 |    | -180",
                "x 334 z -180        | 334 |    | -180",
                "X:334, Z:-180       | 334 |    | -180",
                "х334 z-180          | 334 |    | -180",
                "334 64 -180         | 334 | 64 | -180",
                "x: 1, y: -60, z: 2  | 1   | -60| 2",
                "-30000000 29999999  | -30000000 | | 29999999"
            })
    void reads(String typed, int x, Integer y, int z) {
        assertEquals(Optional.of(new CoordinatePair(x, y, z)), CoordinatePair.parse(typed));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "''",
                "334",
                "334 -180 5 7",
                "334.5 -180",
                "334 -180 blocks",
                "z 334 x -180",
                "30000000 0",
                "0 -30000001",
                "99999999999 0",
                "334--180"
            })
    void rejects(String typed) {
        assertEquals(Optional.empty(), CoordinatePair.parse(typed));
    }
}
