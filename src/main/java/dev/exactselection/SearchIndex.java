package dev.exactselection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Finds areas, waypoints and actions by a part of their names; needs nothing from Minecraft. */
final class SearchIndex {
    enum Kind {
        AREA(5),
        WAYPOINT(5),
        ACTION(4);

        /** How many of a kind the box shows. */
        final int most;

        Kind(int most) {
            this.most = most;
        }
    }

    /** Something to find; {@code value} is what the caller does with it. */
    record Entry(Kind kind, String name, Object value) {}

    /** An entry whose name has the query at {@code start}, {@code length} characters of it. */
    record Match(Entry entry, int start, int length) {}

    private SearchIndex() {}

    /** Lower case with "ё" as "е", letter for letter, so a place found in it is the same place in the name. */
    static String fold(String text) {
        char[] folded = text.toCharArray();
        for (int i = 0; i < folded.length; i++) {
            char c = Character.toLowerCase(folded[i]);
            folded[i] = c == 'ё' ? 'е' : c;
        }
        return new String(folded);
    }

    /**
     * Areas, then waypoints, then actions. Within a kind, names that begin with the query come first, then those with a
     * word that does, then the rest; equals by name.
     */
    static List<Match> search(String query, List<Entry> entries) {
        String wanted = fold(query.strip());
        if (wanted.isEmpty()) return List.of();
        record Ranked(Match match, int rank, String name) {}
        Map<Kind, List<Ranked>> found = new EnumMap<>(Kind.class);
        for (Entry entry : entries) {
            String name = fold(entry.name());
            int start = name.indexOf(wanted), rank = 2;
            if (start == 0) rank = 0;
            else
                for (int at = start; at > 0; at = name.indexOf(wanted, at + 1))
                    if (!Character.isLetterOrDigit(name.charAt(at - 1))) {
                        start = at;
                        rank = 1;
                        break;
                    }
            if (start >= 0)
                found.computeIfAbsent(entry.kind(), kind -> new ArrayList<>())
                        .add(new Ranked(new Match(entry, start, wanted.length()), rank, name));
        }
        List<Match> matches = new ArrayList<>();
        found.forEach((kind, ranked) -> ranked.stream()
                .sorted(Comparator.comparingInt(Ranked::rank).thenComparing(Ranked::name))
                .limit(kind.most)
                .forEach(one -> matches.add(one.match())));
        return matches;
    }

    /** The name the query was probably meant to be: at most two letters off, and no more than a third of the query. */
    static Optional<String> suggest(String query, List<String> names) {
        String wanted = fold(query.strip());
        int allowed = Math.min(2, wanted.length() / 3);
        String best = null;
        int closest = allowed + 1;
        for (String name : names) {
            int distance = distance(wanted, fold(name));
            if (distance < closest) {
                closest = distance;
                best = name;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Levenshtein's: letters to add, remove or change to turn one text into the other. */
    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j < row.length; j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int above = row[j];
                row[j] = a.charAt(i - 1) == b.charAt(j - 1)
                        ? diagonal
                        : 1 + Math.min(diagonal, Math.min(above, row[j - 1]));
                diagonal = above;
            }
        }
        return row[b.length()];
    }
}
