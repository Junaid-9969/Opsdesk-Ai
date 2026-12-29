package com.opsdesk.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FullTextTest {

    // ---- prefixAnd -------------------------------------------------------------------------

    @Test
    void everyWordBecomesAPrefixTerm() {
        assertEquals(Optional.of("printer:* & offline:*"), FullText.prefixAnd("Printer offline"));
    }

    @Test
    void aHyphenatedWordAlsoMatchesItsJoinedSpelling() {
        assertEquals(Optional.of("((wi:* & fi:*) | wifi:*)"), FullText.prefixAnd("Wi-Fi"));
    }

    @Test
    void aHyphenatedWordStaysOneOperandNextToOtherWords() {
        // "&" binds tighter than "|" in tsquery, so without the outer parentheses this would match "vpn & wi & fi" OR "wifi"
        assertEquals(Optional.of("vpn:* & ((wi:* & fi:*) | wifi:*)"), FullText.prefixAnd("vpn Wi-Fi"));
    }

    @Test
    void emptyOrUnusableInputGivesNoQuery() {
        assertEquals(Optional.empty(), FullText.prefixAnd(null));
        assertEquals(Optional.empty(), FullText.prefixAnd(""));
        assertEquals(Optional.empty(), FullText.prefixAnd("   "));
        assertEquals(Optional.empty(), FullText.prefixAnd("!!! ??? --- &|"));
    }

    @Test
    void tsqueryOperatorsInTheInputCannotSurvive() {
        Optional<String> query = FullText.prefixAnd("a' | b & !c <-> d:* (e) \\ ;DROP");
        assertEquals(Optional.of("a:* & b:* & c:* & d:* & e:* & drop:*"), query);
        String text = query.orElseThrow();
        assertFalse(text.contains("!"));
        assertFalse(text.contains("<"));
        assertFalse(text.contains("'"));
        assertFalse(text.contains(";"));
    }

    @Test
    void unicodeLettersAreKept() {
        assertEquals(Optional.of("café:* & пароль:*"), FullText.prefixAnd("Café ПАРОЛЬ"));
    }

    @Test
    void onlyTheFirstEightWordsAreUsed() {
        Optional<String> query = FullText.prefixAnd("one two three four five six seven eight nine ten");
        assertEquals(Optional.of("one:* & two:* & three:* & four:* & five:* & six:* & seven:* & eight:*"), query);
    }

    @Test
    void veryLongTokensAreCut() {
        String query = FullText.prefixAnd("x".repeat(100)).orElseThrow();
        assertEquals("x".repeat(40) + ":*", query);
    }

    // ---- anyOf -----------------------------------------------------------------------------

    @Test
    void anyOfPicksTheLongestDistinctTermsFirst() {
        Optional<String> query = FullText.anyOf("Printer keeps going offline when scanning", 3);
        assertEquals(Optional.of("scanning | printer | offline"), query);
    }

    @Test
    void anyOfIgnoresVeryShortWordsAndDuplicates() {
        assertEquals(Optional.of("printer"), FullText.anyOf("my is a printer printer PRINTER", 5));
        assertEquals(Optional.empty(), FullText.anyOf("a b it", 5));
        assertEquals(Optional.empty(), FullText.anyOf(null, 5));
    }

    @Test
    void anyOfAlwaysKeepsAtLeastOneTerm() {
        assertEquals(Optional.of("scanning"), FullText.anyOf("printer scanning", 0));
    }

    @Test
    void anyOfSplitsHyphenatedWordsAndDropsTheTwoLetterFragments() {
        // recommendations work on whole descriptions, where the longer words carry the meaning
        assertEquals(Optional.of("dropping | keeps"), FullText.anyOf("wi-fi keeps dropping", 10));
        for (String term : FullText.anyOf("vpn-client crashes (error 0x80070005)", 10).orElseThrow().split(" \\| ")) {
            assertTrue(term.matches("[\\p{L}\\p{N}]+"), term);
        }
    }

    // ---- tokens ------------------------------------------------------------------------------

    @Test
    void tokensAreLowerCasedDistinctAndOrdered() {
        assertEquals(List.of("wi", "fi", "keeps", "dropping"), FullText.tokens("Wi-Fi keeps dropping, Wi-Fi!"));
        assertEquals(List.of(), FullText.tokens(null));
        assertEquals(List.of(), FullText.tokens("... ---"));
    }
}
