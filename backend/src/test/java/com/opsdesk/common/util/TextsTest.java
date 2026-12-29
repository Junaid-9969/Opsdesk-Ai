package com.opsdesk.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TextsTest {

    @Test
    void emailsAreTrimmedAndLowerCased() {
        assertEquals("jane.doe@example.com", Texts.normalizeEmail("  Jane.Doe@Example.COM "));
        assertNull(Texts.normalizeEmail(null));
    }

    @Test
    void cleanTrimsAndKeepsLineBreaksAndTabs() {
        assertEquals("first\nsecond\tthird", Texts.clean("  first\nsecond\tthird \n"));
        assertEquals("a\r\nb", Texts.clean("a\r\nb"));
        assertNull(Texts.clean(null));
        assertEquals("", Texts.clean("   "));
    }

    @Test
    void cleanRemovesControlCharacters() {
        assertEquals("abc", Texts.clean("a\0b\u0007c"));
        assertEquals("ab", Texts.clean("a\u001Bb"));
    }

    @Test
    void cleanRemovesInvisibleAndDirectionOverrideCharacters() {
        assertEquals("xy", Texts.clean("x​y"));
        assertEquals("evil.exe", Texts.clean("‮evil.exe"));
        assertEquals("ab", Texts.clean("a﻿b"));
        assertEquals("ab", Texts.clean("a⁦b⁩"));
    }

    @Test
    void cleanKeepsJoinersThatEmojiAndPersianTextNeed() {
        String technologist = "👩‍💻"; // woman + zero-width joiner + laptop
        assertEquals(technologist, Texts.clean(technologist));
        String persian = "می‌خواهم"; // contains a zero-width non-joiner
        assertEquals(persian, Texts.clean(persian));
        assertEquals("ab", Texts.clean("a⁠b")); // word joiner is removed
    }

    @Test
    void cleanNormalisesUnicodeToNfc() {
        String decomposed = "café"; // e + combining acute accent
        String composed = "café";
        assertFalse(decomposed.equals(composed));
        assertEquals(composed, Texts.clean(decomposed));
    }

    @Test
    void cleanKeepsOrdinaryNonLatinText() {
        assertEquals("पासवर्ड रीसेट 😀", Texts.clean(" पासवर्ड रीसेट 😀 "));
    }

    @Test
    void cleanSingleLineCollapsesAllWhitespace() {
        assertEquals("a b c", Texts.cleanSingleLine("  a \n\t b\r\n   c  "));
        assertNull(Texts.cleanSingleLine(null));
    }

    @Test
    void isBlankCoversNullEmptyAndWhitespace() {
        assertTrue(Texts.isBlank(null));
        assertTrue(Texts.isBlank(""));
        assertTrue(Texts.isBlank(" \n\t"));
        assertFalse(Texts.isBlank(" x "));
    }

    @Test
    void truncateLeavesShortTextAlone() {
        assertEquals("short", Texts.truncate("short", 5));
        assertEquals("short", Texts.truncate("short", 50));
        assertNull(Texts.truncate(null, 5));
    }

    @Test
    void truncateEndsWithAnEllipsisAndNeverExceedsTheLimit() {
        String result = Texts.truncate("abcdefghij", 6);
        assertEquals("abcde…", result);
        assertEquals(6, result.length());
    }

    @Test
    void truncateHandlesTinyLimits() {
        assertEquals("a", Texts.truncate("abc", 1));
        assertEquals("", Texts.truncate("abc", 0));
    }

    @Test
    void truncateDoesNotSplitASurrogatePair() {
        String text = "ab😀cd"; // ab + grinning face (two chars) + cd
        String result = Texts.truncate(text, 4);
        assertEquals("ab…", result);
        for (int i = 0; i < result.length(); i++) {
            assertFalse(Character.isSurrogate(result.charAt(i)), "lone surrogate at " + i);
        }
    }

    @Test
    void escapeLikeNeutralisesWildcards() {
        assertEquals("50\\%\\_off", Texts.escapeLike("50%_off"));
        assertEquals("a\\\\b", Texts.escapeLike("a\\b"));
        assertEquals("plain", Texts.escapeLike("plain"));
    }

    @Test
    void emailLocalPart() {
        assertEquals("jane.doe", Texts.emailLocalPart("jane.doe@example.com"));
        assertEquals("nodomain", Texts.emailLocalPart("nodomain"));
        assertEquals("", Texts.emailLocalPart(null));
    }
}
