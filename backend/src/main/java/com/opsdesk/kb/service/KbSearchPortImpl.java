package com.opsdesk.kb.service;

import com.opsdesk.common.util.FullText;
import com.opsdesk.kb.api.KbArticleSummaryDto;
import com.opsdesk.kb.api.KbArticleText;
import com.opsdesk.kb.api.KbSearchPort;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the AI module may read from the knowledge base. Published articles only (never a draft, not even the viewer's
 * own) and staff-only articles only for staff, whoever asks; this is also the complete non-AI fallback for
 * "which articles might help with this ticket".
 */
@Service
public class KbSearchPortImpl implements KbSearchPort {

    static final int MAX_TERMS = 12;
    static final int MAX_LIMIT = 10;

    private final JdbcClient jdbc;
    private final KbArticleAssembler assembler;

    public KbSearchPortImpl(JdbcClient jdbc, KbArticleAssembler assembler) {
        this.jdbc = jdbc;
        this.assembler = assembler;
    }

    @Override
    @Transactional(readOnly = true)
    public List<KbArticleSummaryDto> findRelevant(String text, AppUser viewer, int limit) {
        if (!viewer.has(Permission.KB_VIEW)) {
            return List.of();
        }
        Optional<String> tsquery = FullText.anyOf(text, MAX_TERMS);
        if (tsquery.isEmpty()) {
            return List.of();
        }
        int bounded = Math.max(1, Math.min(limit, MAX_LIMIT));
        record Hit(KbArticleRow row, double score) {}
        List<Hit> hits = jdbc.sql("SELECT " + KbArticleRow.COLUMNS
                        + ", ts_rank(a.search_vector, to_tsquery('english', :tsquery)) AS score"
                        + " FROM knowledge_articles a"
                        + " WHERE " + KbVisibility.publishedFilter(KbViewer.of(viewer), "a")
                        + " AND a.search_vector @@ to_tsquery('english', :tsquery)"
                        + " ORDER BY score DESC, a.helpful_count DESC, a.published_at DESC NULLS LAST, a.id"
                        + " LIMIT :limit")
                .param("tsquery", tsquery.get())
                .param("limit", bounded)
                .query((rs, rowNum) -> new Hit(KbArticleRow.withoutContent(rs, rowNum),
                        Math.round(rs.getDouble("score") * 10_000d) / 10_000d))
                .list();
        Map<UUID, Double> scores = new HashMap<>();
        hits.forEach(hit -> scores.put(hit.row().id(), hit.score()));
        return assembler.summaries(hits.stream().map(Hit::row).toList(), scores, Map.of(), viewer);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<KbArticleText> articleText(UUID articleId, AppUser viewer) {
        if (!viewer.has(Permission.KB_VIEW)) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT a.id, a.title, a.summary, a.content FROM knowledge_articles a WHERE a.id = :id AND "
                        + KbVisibility.publishedFilter(KbViewer.of(viewer), "a"))
                .param("id", articleId)
                .query((rs, rowNum) -> new KbArticleText(com.opsdesk.common.jdbc.Jdbc.uuid(rs, "id"), rs.getString("title"),
                        rs.getString("summary"), rs.getString("content")))
                .optional();
    }
}
