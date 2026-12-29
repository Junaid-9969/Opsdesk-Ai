package com.opsdesk.kb.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExcerptCleanerTest {

    @Test
    void theSearchMarkersAreRemoved() {
        assertEquals("VPN client drops when the laptop wakes",
                ExcerptCleaner.clean("«VPN» client drops when the laptop wakes"));
        assertEquals("a b", ExcerptCleaner.clean(ExcerptCleaner.START + "a" + ExcerptCleaner.STOP + " b"));
    }

    @Test
    void htmlIsNeverPassedThrough() {
        String cleaned = ExcerptCleaner.clean("<script>alert(1)</script> «VPN» fails <b>often</b>");
        assertEquals("alert(1) VPN fails often", cleaned);
        assertFalse(cleaned.contains("<"));
        assertFalse(cleaned.contains(">"));
    }

    @Test
    void anUnclosedTagSwallowsTheRestInsteadOfLeakingIt() {
        assertEquals("text", ExcerptCleaner.clean("text <img src=x onerror=alert(1)"));
        assertEquals("before", ExcerptCleaner.clean("before <!-- hidden"));
    }

    @Test
    void strayAngleBracketsAreRemoved() {
        assertEquals("a b c", ExcerptCleaner.clean("a < b > c"));
        assertEquals("1 2", ExcerptCleaner.clean("1 < 2"));
    }

    @Test
    void markdownSyntaxIsReducedToItsText() {
        String markdown = "## Fixing the VPN\n\n* Restart the **client**\n* See [the guide](https://x.example/a?b=1) now\n1. Open `settings`";
        assertEquals("Fixing the VPN Restart the client See the guide now Open settings", ExcerptCleaner.clean(markdown));
    }

    @Test
    void imagesQuotesAndCodeFencesLoseTheirSyntax() {
        assertEquals("logo text", ExcerptCleaner.clean("![logo](a.png) text"));
        assertEquals("quoted line", ExcerptCleaner.clean("> quoted line"));
        assertEquals("sudo restart", ExcerptCleaner.clean("```bash\nsudo restart\n```"));
    }

    @Test
    void underscoresInsideWordsAndStarsInFormulasSurvive() {
        assertEquals("Set RESET_PASSWORD to true", ExcerptCleaner.clean("Set RESET_PASSWORD to true"));
        assertEquals("2*3 is 6", ExcerptCleaner.clean("2*3 is 6"));
        assertEquals("init and bold and gone", ExcerptCleaner.clean("__init__ and **bold** and ~~gone~~"));
    }

    @Test
    void whitespaceIsCollapsedAndTheResultTrimmed() {
        assertEquals("one two three", ExcerptCleaner.clean("  one\n\n two\t\tthree \n"));
    }

    @Test
    void nothingLeftMeansNull() {
        assertNull(ExcerptCleaner.clean(null));
        assertNull(ExcerptCleaner.clean(""));
        assertNull(ExcerptCleaner.clean("   \n "));
        assertNull(ExcerptCleaner.clean("«» ** `` <b></b>"));
    }

    @Test
    void longExcerptsAreCutWithAnEllipsisAndNeverSplitAnEmoji() {
        String long300 = "word ".repeat(100);
        String cut = ExcerptCleaner.clean(long300);
        assertTrue(cut.length() <= ExcerptCleaner.MAX_LENGTH, "length " + cut.length());
        assertTrue(cut.endsWith("…"));

        String emoji = "😀".repeat(200);
        String cutEmoji = ExcerptCleaner.clean(emoji);
        assertTrue(cutEmoji.length() <= ExcerptCleaner.MAX_LENGTH);
        String withoutEllipsis = cutEmoji.substring(0, cutEmoji.length() - 1);
        assertEquals(withoutEllipsis.codePointCount(0, withoutEllipsis.length()) * 2, withoutEllipsis.length(),
                "a surrogate pair was cut in half");
    }
}
