package com.opsdesk.tickets.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.limits.Limits;
import com.opsdesk.common.util.Texts;

/**
 * Cleans free text from a request and re-checks its length afterwards. Bean Validation on the request records rejects
 * the obviously wrong input; this class decides on the cleaned text (control characters removed, surrounding blanks
 * trimmed, titles on one line), so "   ab   " can never pass as a five-character title.
 */
public final class TicketFieldRules {

    private TicketFieldRules() {}

    public static String title(String raw) {
        String text = Texts.cleanSingleLine(raw);
        if (text == null || text.length() < Limits.TITLE_MIN || text.length() > Limits.TITLE_MAX) {
            throw ApiException.validation("title", "The title must be between " + Limits.TITLE_MIN + " and "
                    + Limits.TITLE_MAX + " characters.");
        }
        return text;
    }

    public static String description(String raw) {
        String text = Texts.clean(raw);
        if (text == null || text.length() < Limits.DESCRIPTION_MIN || text.length() > Limits.DESCRIPTION_MAX) {
            throw ApiException.validation("description", "The description must be between "
                    + Limits.DESCRIPTION_MIN + " and " + Limits.DESCRIPTION_MAX + " characters.");
        }
        return text;
    }

    /** A comment that must exist (field {@code body}). */
    public static String comment(String raw) {
        String text = Texts.clean(raw);
        if (text == null || text.isEmpty() || text.length() > Limits.COMMENT_MAX) {
            throw ApiException.validation("body",
                    "The comment must be between 1 and " + Limits.COMMENT_MAX + " characters.");
        }
        return text;
    }

    /** A comment that may be left out (field {@code comment}); blank becomes null. */
    public static String optionalComment(String raw) {
        String text = Texts.clean(raw);
        if (text == null || text.isEmpty()) {
            return null;
        }
        if (text.length() > Limits.COMMENT_MAX) {
            throw ApiException.validation("comment", "The comment must be at most " + Limits.COMMENT_MAX + " characters.");
        }
        return text;
    }

    public static String optionalResolutionSummary(String raw) {
        String text = Texts.clean(raw);
        if (text == null || text.isEmpty()) {
            return null;
        }
        if (text.length() > Limits.RESOLUTION_SUMMARY_MAX) {
            throw ApiException.validation("resolutionSummary",
                    "The resolution summary must be at most " + Limits.RESOLUTION_SUMMARY_MAX + " characters.");
        }
        return text;
    }

    /** The optional reason for a change; blank becomes null. */
    public static String optionalReason(String raw) {
        String text = Texts.cleanSingleLine(raw);
        if (text == null || text.isEmpty()) {
            return null;
        }
        if (text.length() > Limits.REASON_MAX) {
            throw ApiException.validation("reason", "The reason must be at most " + Limits.REASON_MAX + " characters.");
        }
        return text;
    }
}
