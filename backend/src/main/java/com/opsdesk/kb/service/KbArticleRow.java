package com.opsdesk.kb.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.kb.api.KbAudience;
import com.opsdesk.kb.api.KbStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

/** One row of {@code knowledge_articles}; {@code content} is only filled when the query selected it. */
record KbArticleRow(
        UUID id,
        String title,
        String summary,
        String content,
        UUID categoryId,
        KbStatus status,
        KbAudience audience,
        UUID authorId,
        int currentVersion,
        Instant createdAt,
        Instant updatedAt,
        Instant publishedAt,
        int helpfulCount,
        int notHelpfulCount) {

    /** Columns of the article table aliased {@code a}, without the (large) content. */
    static final String COLUMNS = "a.id, a.title, a.summary, a.category_id, a.status, a.audience, a.author_id, "
            + "a.current_version, a.created_at, a.updated_at, a.published_at, a.helpful_count, a.not_helpful_count";

    static final String COLUMNS_WITH_CONTENT = COLUMNS + ", a.content";

    static KbArticleRow withoutContent(ResultSet rs, int rowNum) throws SQLException {
        return map(rs, null);
    }

    static KbArticleRow withContent(ResultSet rs, int rowNum) throws SQLException {
        return map(rs, rs.getString("content"));
    }

    private static KbArticleRow map(ResultSet rs, String content) throws SQLException {
        return new KbArticleRow(
                Jdbc.uuid(rs, "id"),
                rs.getString("title"),
                rs.getString("summary"),
                content,
                Jdbc.uuid(rs, "category_id"),
                Jdbc.enumValue(rs, "status", KbStatus.class),
                Jdbc.enumValue(rs, "audience", KbAudience.class),
                Jdbc.uuid(rs, "author_id"),
                rs.getInt("current_version"),
                Jdbc.instant(rs, "created_at"),
                Jdbc.instant(rs, "updated_at"),
                Jdbc.instant(rs, "published_at"),
                rs.getInt("helpful_count"),
                rs.getInt("not_helpful_count"));
    }

    boolean canRead(KbViewer viewer) {
        return KbVisibility.canRead(viewer, status, audience, authorId);
    }
}
