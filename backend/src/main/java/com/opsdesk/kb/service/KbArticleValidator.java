package com.opsdesk.kb.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.limits.Limits;
import com.opsdesk.common.util.Texts;
import com.opsdesk.kb.dto.KbArticleUpsertRequest;
import java.util.List;

/** The input rules of an article that need no database. */
public final class KbArticleValidator {

    public static final int SUMMARY_MAX = 500;
    public static final int CONTENT_MAX = 50_000;
    public static final int CHANGE_NOTE_MAX = 300;

    private KbArticleValidator() {}

    public record Cleaned(String title, String summary, String content, List<String> tags, String changeNote) {}

    public static Cleaned clean(KbArticleUpsertRequest request) {
        String title = Texts.cleanSingleLine(request.title());
        if (title == null || title.length() < Limits.TITLE_MIN || title.length() > Limits.TITLE_MAX) {
            throw ApiException.validation("title",
                    "The title must be between " + Limits.TITLE_MIN + " and " + Limits.TITLE_MAX + " characters.");
        }
        String summary = Texts.cleanSingleLine(request.summary());
        if (summary == null || summary.isEmpty() || summary.length() > SUMMARY_MAX) {
            throw ApiException.validation("summary", "The summary must be between 1 and " + SUMMARY_MAX + " characters.");
        }
        String content = Texts.clean(request.content());
        if (content == null || content.isEmpty() || content.length() > CONTENT_MAX) {
            throw ApiException.validation("content", "The article must be between 1 and " + CONTENT_MAX + " characters.");
        }
        String note = Texts.cleanSingleLine(request.changeNote());
        if (note != null && note.length() > CHANGE_NOTE_MAX) {
            throw ApiException.validation("changeNote", "The change note must be at most " + CHANGE_NOTE_MAX + " characters.");
        }
        return new Cleaned(title, summary, content, TagNormalizer.normalize(request.tags()), note == null || note.isEmpty() ? null : note);
    }
}
