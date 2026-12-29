package com.opsdesk.kb.dto;

import com.opsdesk.common.ref.CategoryRef;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.kb.api.KbArticleSummaryDto;
import com.opsdesk.kb.api.KbAudience;
import com.opsdesk.kb.api.KbStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** {@code KbArticleDetail} in api.models.ts: the summary fields flattened, plus the Markdown content. */
public record KbArticleDetailDto(
        UUID id,
        String title,
        String summary,
        String excerpt,
        CategoryRef category,
        List<String> tags,
        KbStatus status,
        KbAudience audience,
        UserRef author,
        Instant createdAt,
        Instant updatedAt,
        Instant publishedAt,
        int helpfulCount,
        int notHelpfulCount,
        Double rank,
        String content,
        int version,
        List<KbArticleSummaryDto> related,
        String myFeedback,
        KbArticleActions actions) {}
