package com.opsdesk.tickets.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class TagNormalizerTest {

    @Test
    void tagsAreLowerCasedTrimmedAndWordsAreJoinedWithDashes() {
        assertEquals(List.of("vpn", "wi-fi", "printer"), TagNormalizer.normalize(List.of(" VPN ", "Wi  Fi", "#Printer")));
    }

    @Test
    void duplicatesAfterNormalisationAreRemovedKeepingTheFirst() {
        assertEquals(List.of("vpn", "email"), TagNormalizer.normalize(List.of("VPN", "email", " vpn ", "#VPN")));
    }

    @Test
    void nullAndBlankEntriesAreIgnored() {
        assertEquals(List.of(), TagNormalizer.normalize(null));
        assertEquals(List.of(), TagNormalizer.normalize(List.of()));
        assertEquals(List.of(), TagNormalizer.normalize(Arrays.asList("", "   ", "#", null)));
    }

    @Test
    void dotsUnderscoresDigitsAndLettersOutsideAsciiAreAllowed() {
        assertEquals(List.of("win_11.2", "café"), TagNormalizer.normalize(List.of("Win_11.2", "Café")));
    }

    @Test
    void aTooShortTagIsRejectedOnTheTagsField() {
        assertRejected(List.of("a"));
    }

    @Test
    void aTooLongTagIsRejected() {
        assertRejected(List.of("x".repeat(31)));
        assertEquals(List.of("x".repeat(30)), TagNormalizer.normalize(List.of("x".repeat(30))));
    }

    @Test
    void forbiddenCharactersAreRejectedInsteadOfBeingStripped() {
        assertRejected(List.of("vpn!"));
        assertRejected(List.of("<script>"));
        assertRejected(List.of("a;b"));
        assertRejected(List.of("-leading"));
    }

    @Test
    void atMostEightDistinctTagsAreAccepted() {
        List<String> eight = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            eight.add("tag-" + i);
        }
        assertEquals(8, TagNormalizer.normalize(eight).size());
        eight.add("tag-8");
        assertRejected(eight);
    }

    @Test
    void nineEntriesThatCollapseToEightDistinctTagsAreAccepted() {
        List<String> entries = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            entries.add("tag-" + i);
        }
        entries.add("TAG-0");
        assertEquals(8, TagNormalizer.normalize(entries).size());
    }

    private static void assertRejected(List<String> tags) {
        ApiException error = assertThrows(ApiException.class, () -> TagNormalizer.normalize(tags));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("tags", error.fieldErrors().get(0).field());
        assertTrue(error.fieldErrors().get(0).message().length() > 5);
    }
}
