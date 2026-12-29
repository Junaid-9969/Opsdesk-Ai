package com.opsdesk.kb.service;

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

    private static List<String> tags(String... raw) {
        return TagNormalizer.normalize(Arrays.asList(raw));
    }

    private static ApiException failure(String... raw) {
        ApiException error = assertThrows(ApiException.class, () -> tags(raw));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("tags", error.fieldErrors().get(0).field());
        return error;
    }

    @Test
    void tagsAreLowerCasedTrimmedAndJoinedWithDashes() {
        assertEquals(List.of("vpn-client", "wifi"), tags("  VPN   Client ", "WiFi"));
    }

    @Test
    void lettersOfAnyLanguageDigitsAndTheAllowedSymbolsStay() {
        assertEquals(List.of("wi-fi", "c#", "c++", "node.js", "reset_password", "été", "пароль", "win11"),
                tags("Wi-Fi", "C#", "C++", "Node.js", "reset_password", "Été", "Пароль", "Win11"));
    }

    @Test
    void separatorsBecomeDashesAndOtherCharactersAreDropped() {
        assertEquals(List.of("network-vpn", "dont", "a-b-c", "x-y"), tags("network/vpn", "don't", "a,b;c", "x | y"));
    }

    @Test
    void dashesAndDotsAtTheEndsAreRemovedAndRepeatedDashesCollapse() {
        assertEquals(List.of("hello", "net", "a-b"), tags("--hello--", ".NET", "a ---  b"));
    }

    @Test
    void blankEntriesAreIgnoredAndDuplicatesAreMergedKeepingTheFirstPosition() {
        assertEquals(List.of("vpn", "mail"), tags("VPN", "  ", "", "Mail", "vpn", " VPN "));
        assertEquals(List.of(), TagNormalizer.normalize(null));
        assertEquals(List.of(), TagNormalizer.normalize(List.of()));
        assertEquals(List.of("a1"), TagNormalizer.normalize(Arrays.asList(null, "A1")));
    }

    @Test
    void tagsOfTwoToThirtyCharactersAreAccepted() {
        assertEquals(List.of("ab"), tags("ab"));
        assertEquals(List.of("a".repeat(30)), tags("A".repeat(30)));
    }

    @Test
    void aTagThatIsTooShortOrTooLongIsRejected() {
        failure("a");
        failure("a".repeat(31));
        failure("!!!");
        failure("--");
    }

    @Test
    void theLengthIsMeasuredAfterNormalising() {
        assertEquals(List.of("ab"), tags("  ab  "));
        failure("a  ", "-b-");
    }

    @Test
    void atMostEightDistinctTagsAreAllowed() {
        List<String> eight = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            eight.add("tag" + i);
        }
        assertEquals(8, TagNormalizer.normalize(eight).size());
        List<String> nine = new ArrayList<>(eight);
        nine.add("tag9");
        failure(nine.toArray(String[]::new));
        List<String> nineWithDuplicate = new ArrayList<>(eight);
        nineWithDuplicate.add("TAG8");
        assertEquals(8, TagNormalizer.normalize(nineWithDuplicate).size());
    }

    @Test
    void theMessageNamesTheOffendingEntryButShortensLongOnes() {
        String message = failure("x").fieldErrors().get(0).message();
        assertTrue(message.contains("\"x\""), message);
        String longMessage = failure("y".repeat(200)).fieldErrors().get(0).message();
        assertTrue(longMessage.length() < 200, longMessage);
        assertTrue(longMessage.contains("…"), longMessage);
    }
}
