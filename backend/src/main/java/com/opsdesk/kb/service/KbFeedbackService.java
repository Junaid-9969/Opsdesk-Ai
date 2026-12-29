package com.opsdesk.kb.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.kb.api.KbAudience;
import com.opsdesk.kb.api.KbStatus;
import com.opsdesk.kb.dto.KbFeedbackResult;
import com.opsdesk.security.AppUser;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Was this article helpful?" One vote per person and article, changeable and withdrawable. The counters on the article
 * are recomputed from the votes under a row lock on the article, so concurrent votes can never lose each other.
 * Only published articles the voter may read can be voted on; for anything else the answer is 404.
 */
@Service
public class KbFeedbackService {

    private final JdbcClient jdbc;
    private final Clock clock;

    public KbFeedbackService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional
    public KbFeedbackResult vote(UUID articleId, boolean helpful, AppUser user) {
        lockPublished(articleId, KbViewer.of(user));
        var now = Jdbc.ts(clock.instant());
        jdbc.sql("""
                        INSERT INTO kb_feedback (article_id, user_id, helpful, created_at, updated_at)
                        VALUES (:article, :user, :helpful, :now, :now)
                        ON CONFLICT (article_id, user_id) DO UPDATE SET helpful = EXCLUDED.helpful, updated_at = EXCLUDED.updated_at
                        """)
                .param("article", articleId)
                .param("user", user.getId())
                .param("helpful", helpful)
                .param("now", now)
                .update();
        return recount(articleId, user.getId());
    }

    @Transactional
    public KbFeedbackResult withdraw(UUID articleId, AppUser user) {
        lockPublished(articleId, KbViewer.of(user));
        jdbc.sql("DELETE FROM kb_feedback WHERE article_id = :article AND user_id = :user")
                .param("article", articleId)
                .param("user", user.getId())
                .update();
        return recount(articleId, user.getId());
    }

    private void lockPublished(UUID articleId, KbViewer viewer) {
        var row = jdbc.sql("SELECT status, audience, author_id FROM knowledge_articles WHERE id = :id FOR UPDATE")
                .param("id", articleId)
                .query((rs, rowNum) -> new Object[] {
                    Jdbc.enumValue(rs, "status", KbStatus.class),
                    Jdbc.enumValue(rs, "audience", KbAudience.class),
                    Jdbc.uuid(rs, "author_id")})
                .optional()
                .orElseThrow(() -> ApiException.notFound("Article"));
        KbStatus status = (KbStatus) row[0];
        KbAudience audience = (KbAudience) row[1];
        if (status != KbStatus.PUBLISHED || !KbVisibility.canRead(viewer, status, audience, (UUID) row[2])) {
            throw ApiException.notFound("Article");
        }
    }

    private KbFeedbackResult recount(UUID articleId, UUID userId) {
        jdbc.sql("""
                        UPDATE knowledge_articles a
                           SET helpful_count = (SELECT count(*) FROM kb_feedback f WHERE f.article_id = a.id AND f.helpful),
                               not_helpful_count = (SELECT count(*) FROM kb_feedback f WHERE f.article_id = a.id AND NOT f.helpful)
                         WHERE a.id = :id
                        """)
                .param("id", articleId)
                .update();
        int[] counts = jdbc.sql("SELECT helpful_count, not_helpful_count FROM knowledge_articles WHERE id = :id")
                .param("id", articleId)
                .query((rs, rowNum) -> new int[] {rs.getInt("helpful_count"), rs.getInt("not_helpful_count")})
                .single();
        String mine = jdbc.sql("SELECT helpful FROM kb_feedback WHERE article_id = :article AND user_id = :user")
                .param("article", articleId)
                .param("user", userId)
                .query(Boolean.class)
                .optional()
                .map(helpful -> helpful ? "HELPFUL" : "NOT_HELPFUL")
                .orElse(null);
        return new KbFeedbackResult(counts[0], counts[1], mine);
    }
}
