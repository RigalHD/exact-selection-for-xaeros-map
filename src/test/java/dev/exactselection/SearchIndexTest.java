package dev.exactselection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.exactselection.SearchIndex.Entry;
import dev.exactselection.SearchIndex.Kind;
import dev.exactselection.SearchIndex.Match;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** What the search box finds, in what order, and what it offers when it finds nothing. */
class SearchIndexTest {
    private static Entry area(String name) {
        return new Entry(Kind.AREA, name, null);
    }

    private static List<String> names(String query, Entry... entries) {
        return SearchIndex.search(query, List.of(entries)).stream()
                .map(match -> match.entry().name())
                .toList();
    }

    @Test
    void caseDoesNotMatter() {
        assertEquals(List.of("Порт"), names("пОР", area("Порт"), area("Рынок")));
    }

    @Test
    void yoIsReadAsYe() {
        assertEquals(List.of("Пчёлы"), names("пче", area("Пчёлы")));
        assertEquals(List.of("Береза"), names("берё", area("Береза")));
    }

    @Test
    void theStartOfANameComesFirstThenAWordThenTheInside() {
        assertEquals(
                List.of("Порт", "Новый порт", "Импорт"),
                names("пор", area("Импорт"), area("Новый порт"), area("Порт")));
    }

    @Test
    void equalsGoByName() {
        assertEquals(List.of("Дом 1", "Дом 2"), names("дом", area("Дом 2"), area("Дом 1")));
    }

    @Test
    void theFoundPartIsMarked() {
        Match match = SearchIndex.search("порт", List.of(area("Импорт (порт)"))).get(0);
        // A word that begins with the query is preferred to an earlier place inside a word.
        assertEquals(8, match.start());
        assertEquals(4, match.length());
    }

    @Test
    void anEmptyQueryFindsNothing() {
        assertEquals(List.of(), names("  ", area("Порт")));
    }

    @Test
    void spacesAroundTheQueryDoNotCount() {
        assertEquals(List.of("Порт"), names(" порт ", area("Порт")));
    }

    @Test
    void kindsAreKeptApartAndCapped() {
        var entries = IntStream.range(0, 27)
                .mapToObj(i -> new Entry(Kind.values()[i % 3], "x" + (10 + i), null))
                .toList();
        List<Kind> kinds = SearchIndex.search("x", entries).stream()
                .map(match -> match.entry().kind())
                .toList();
        assertEquals(14, kinds.size());
        assertEquals(Kind.AREA, kinds.get(4));
        assertEquals(Kind.WAYPOINT, kinds.get(5));
        assertEquals(Kind.ACTION, kinds.get(10));
    }

    @Test
    void aNameALetterOrTwoAwayIsOffered() {
        List<String> names = List.of("Маяк", "Рынок", "Железная ферма");
        assertEquals(Optional.of("Маяк"), SearchIndex.suggest("маяг", names));
        assertEquals(Optional.of("Железная ферма"), SearchIndex.suggest("жилезная фирма", names));
    }

    @Test
    void aNameTooFarIsNotOffered() {
        List<String> names = List.of("Маяк", "Рынок");
        // Two letters of four are more than a third of them.
        assertEquals(Optional.empty(), SearchIndex.suggest("мяк!", names));
        assertEquals(Optional.empty(), SearchIndex.suggest("ферма", names));
        assertTrue(SearchIndex.suggest("ры", names).isEmpty());
    }
}
