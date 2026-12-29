package com.opsdesk.kb.dto;

import com.opsdesk.kb.api.KbAudience;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Body of create and update. The sizes here only stop absurd payloads early; the exact rules (trimmed lengths, tag
 * normalisation) are applied by {@code KbArticleValidator}.
 *
 * <p>{@code baseVersion} is the version of the article the editor started from. When it is sent and the article has
 * moved on, the update is refused with 409 instead of silently overwriting somebody else's changes.
 */
public record KbArticleUpsertRequest(
        @NotNull(message = "Enter a title.") @Size(max = 1_000, message = "The title is too long.") String title,
        @NotNull(message = "Enter a summary.") @Size(max = 5_000, message = "The summary is too long.") String summary,
        @NotNull(message = "Write the article.") @Size(max = 200_000, message = "The article is too long.") String content,
        UUID categoryId,
        @Size(max = 100, message = "Too many tags.") List<String> tags,
        @NotNull(message = "Choose who can read the article.") KbAudience audience,
        @Size(max = 5_000, message = "The change note is too long.") String changeNote,
        @Positive(message = "The version must be a positive number.") Integer baseVersion) {}
