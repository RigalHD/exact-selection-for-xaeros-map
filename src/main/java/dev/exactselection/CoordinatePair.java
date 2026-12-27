package dev.exactselection;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A corner as someone types or pastes it: "334 -180", "x: 334, z: -180" or with the height between, "334 64 -180".
 *
 * @param y the height, or null when none was written
 */
record CoordinatePair(int x, Integer y, int z) {
    private static final String NUMBER = "(-?\\d{1,9})";
    private static final String BETWEEN = "(?:\\s*[,;]\\s*|\\s+)";
    /** The letter a number may carry; a Russian keyboard writes х for x. */
    private static final Pattern TYPED = Pattern.compile(
            "\\s*(?:[xх]\\s*:?\\s*)?" + NUMBER
                    + BETWEEN
                    + "(?:(?:y\\s*:?\\s*)?" + NUMBER + BETWEEN + ")?"
                    + "(?:z\\s*:?\\s*)?" + NUMBER + "\\s*",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    static Optional<CoordinatePair> parse(String typed) {
        // Coordinates copied from a page may carry the typographic minus sign.
        Matcher m = TYPED.matcher(typed.replace('−', '-'));
        if (!m.matches()) return Optional.empty();
        int x = Integer.parseInt(m.group(1)), z = Integer.parseInt(m.group(3));
        if (outside(x) || outside(z)) return Optional.empty();
        return Optional.of(new CoordinatePair(x, m.group(2) == null ? null : Integer.valueOf(m.group(2)), z));
    }

    private static boolean outside(int block) {
        return block < -WorldLimits.MAX || block >= WorldLimits.MAX;
    }
}
