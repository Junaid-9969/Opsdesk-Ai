package com.opsdesk.kb.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.kb.api.KbAudience;
import com.opsdesk.kb.dto.KbArticleUpsertRequest;
import java.util.List;
import org.junit.jupiter.api.Test;

class KbArticleValidatorTest {

    private static KbArticleUpsertRequest request(String title, String summary, String content, List<String> tags, String note) {
        return new KbArticleUpsertRequest(title, summary, content, null, tags, KbAudience.ALL, note, null);
    }

    private static KbArticleUpsertRequest valid() {
        return request("Reset your password", "How to reset it.", "Open the portal.\n\nClick reset.", List.of("Password"), null);
    }

    private static String failingField(KbArticleUpsertRequest request) {
        ApiException error = assertThrows(ApiException.class, () -> KbArticleValidator.clean(request));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals(1, error.fieldErrors().size());
        return error.fieldErrors().get(0).field();
    }

    @Test
    void aValidArticleIsCleaned() {
        KbArticleValidator.Cleaned cleaned = KbArticleValidator.clean(request(
                "  Reset   your\npassword ", " How to\treset it. ", "  Open the portal.\n\nClick reset.  ",
                List.of(" Password ", "SSO login", "password"), "  fixed a typo "));
        assertEquals("Reset your password", cleaned.title());
        assertEquals("How to reset it.", cleaned.summary());
        assertEquals("Open the portal.\n\nClick reset.", cleaned.content());
        assertEquals(List.of("password", "sso-login"), cleaned.tags());
        assertEquals("fixed a typo", cleaned.changeNote());
    }

    @Test
    void aBlankChangeNoteBecomesNullAndMissingTagsBecomeEmpty() {
        KbArticleValidator.Cleaned cleaned = KbArticleValidator.clean(request("Reset your password", "Short", "Body", null, "   "));
        assertNull(cleaned.changeNote());
        assertEquals(List.of(), cleaned.tags());
    }

    @Test
    void invisibleControlCharactersAreRemoved() {
        KbArticleValidator.Cleaned cleaned = KbArticleValidator.clean(
                request("Reset​ your\u0007 password", "Short‮ text", "Body\u0000 text", null, null));
        assertEquals("Reset your password", cleaned.title());
        assertEquals("Short text", cleaned.summary());
        assertEquals("Body text", cleaned.content());
    }

    @Test
    void theTitleNeedsFiveToTwoHundredCharacters() {
        assertEquals("title", failingField(request(null, "s", "c", null, null)));
        assertEquals("title", failingField(request("abcd", "s", "c", null, null)));
        assertEquals("title", failingField(request("   ab   ", "s", "c", null, null)));
        assertEquals("title", failingField(request("a".repeat(201), "s", "c", null, null)));
        assertEquals("abcde", KbArticleValidator.clean(request("abcde", "s", "c", null, null)).title());
        assertEquals(200, KbArticleValidator.clean(request("a".repeat(200), "s", "c", null, null)).title().length());
    }

    @Test
    void theSummaryNeedsOneToFiveHundredCharacters() {
        assertEquals("summary", failingField(request("Valid title", null, "c", null, null)));
        assertEquals("summary", failingField(request("Valid title", "   ", "c", null, null)));
        assertEquals("summary", failingField(request("Valid title", "s".repeat(501), "c", null, null)));
        assertEquals(500, KbArticleValidator.clean(request("Valid title", "s".repeat(500), "c", null, null)).summary().length());
    }

    @Test
    void theContentNeedsOneToFiftyThousandCharacters() {
        assertEquals("content", failingField(request("Valid title", "s", null, null, null)));
        assertEquals("content", failingField(request("Valid title", "s", " \n ", null, null)));
        assertEquals("content", failingField(request("Valid title", "s", "c".repeat(50_001), null, null)));
        assertEquals(50_000, KbArticleValidator.clean(request("Valid title", "s", "c".repeat(50_000), null, null)).content().length());
    }

    @Test
    void theChangeNoteHasThreeHundredCharactersAtMost() {
        assertEquals("changeNote", failingField(request("Valid title", "s", "c", null, "n".repeat(301))));
        assertEquals(300, KbArticleValidator.clean(request("Valid title", "s", "c", null, "n".repeat(300))).changeNote().length());
    }

    @Test
    void tagProblemsAreReportedOnTheTagsField() {
        assertEquals("tags", failingField(request("Valid title", "s", "c", List.of("x"), null)));
    }

    @Test
    void theFirstProblemWinsInFieldOrder() {
        assertEquals("title", failingField(request("a", "", "", List.of("x"), "n".repeat(400))));
        assertEquals(valid().title(), KbArticleValidator.clean(valid()).title());
    }
}
