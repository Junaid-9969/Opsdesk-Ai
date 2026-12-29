package com.opsdesk.tickets.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.limits.Limits;
import org.junit.jupiter.api.Test;

class TicketFieldRulesTest {

    @Test
    void aTitleIsTrimmedAndKeptOnOneLine() {
        assertEquals("Printer on floor 3 jams", TicketFieldRules.title("  Printer on floor 3\n   jams  "));
    }

    @Test
    void aTitleThatIsTooShortAfterCleaningIsRejected() {
        assertField("title", () -> TicketFieldRules.title("   ab   "));
        assertField("title", () -> TicketFieldRules.title(null));
        assertField("title", () -> TicketFieldRules.title("x".repeat(Limits.TITLE_MAX + 1)));
    }

    @Test
    void controlCharactersCannotSmuggleThemselvesIntoATitle() {
        assertEquals("Broken keyboard", TicketFieldRules.title("Broken\u0000 key\u0007board"));
    }

    @Test
    void aDescriptionKeepsItsLineBreaks() {
        assertEquals("First line\nSecond line", TicketFieldRules.description("  First line\nSecond line \n"));
    }

    @Test
    void aDescriptionMustHaveRealContent() {
        assertField("description", () -> TicketFieldRules.description("   short  "));
        assertField("description", () -> TicketFieldRules.description(null));
    }

    @Test
    void aRequiredCommentCannotBeBlank() {
        assertField("body", () -> TicketFieldRules.comment("   \n  "));
        assertField("body", () -> TicketFieldRules.comment(null));
        assertField("body", () -> TicketFieldRules.comment("x".repeat(Limits.COMMENT_MAX + 1)));
        assertEquals("Thanks", TicketFieldRules.comment(" Thanks "));
    }

    @Test
    void anOptionalCommentIsNullWhenBlank() {
        assertNull(TicketFieldRules.optionalComment(null));
        assertNull(TicketFieldRules.optionalComment("  \n "));
        assertEquals("Please send the log", TicketFieldRules.optionalComment(" Please send the log "));
        assertField("comment", () -> TicketFieldRules.optionalComment("x".repeat(Limits.COMMENT_MAX + 1)));
    }

    @Test
    void anOptionalResolutionSummaryIsNullWhenBlankAndLimited() {
        assertNull(TicketFieldRules.optionalResolutionSummary(" "));
        assertField("resolutionSummary",
                () -> TicketFieldRules.optionalResolutionSummary("x".repeat(Limits.RESOLUTION_SUMMARY_MAX + 1)));
    }

    @Test
    void anOptionalReasonIsNullWhenBlankAndLimited() {
        assertNull(TicketFieldRules.optionalReason("   "));
        assertEquals("Business critical", TicketFieldRules.optionalReason(" Business   critical "));
        assertField("reason", () -> TicketFieldRules.optionalReason("x".repeat(Limits.REASON_MAX + 1)));
    }

    private static void assertField(String field, Runnable action) {
        ApiException error = assertThrows(ApiException.class, action::run);
        assertEquals(field, error.fieldErrors().get(0).field());
    }
}
