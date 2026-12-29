package com.opsdesk.kb.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.RefLookup;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.common.util.FullText;
import com.opsdesk.common.web.PageParams;
import com.opsdesk.common.web.PageResponse;
import com.opsdesk.kb.api.KbArticleSummaryDto;
import com.opsdesk.kb.dto.KbArticleActions;
import com.opsdesk.kb.dto.KbArticleDetailDto;
import com.opsdesk.kb.dto.KbArticleRevisionDto;
import com.opsdesk.kb.dto.KbSearchParams;
import com.opsdesk.security.AppUser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reading the knowledge base. Every query carries the visibility condition of {@link KbVisibility}, so an article the
 * viewer may not read is never selected, counted or ranked; a single article the viewer may not read answers 404.
 */
@Service
public class KbQueryService {

    public static final int RELATED_LIMIT = 5;

    private static final String HEADLINE_OPTIONS = "StartSel=" + ExcerptCleaner.START + ", StopSel=" + ExcerptCleaner.STOP
            + ", MaxFragments=1, MinWords=12, MaxWords=32, ShortWord=2";
    private static final Map<String, String> SORTS = sorts();

    private final JdbcClient jdbc;
    private final KbArticleAssembler assembler;
    private final RefLookup refs;

    public KbQueryService(JdbcClient jdbc, KbArticleAssembler assembler, RefLookup refs) {
        this.jdbc = jdbc;
        this.assembler = assembler;
        this.refs = refs;
    }

    private static Map<String, String> sorts() {
        Map<String, String> sorts = new LinkedHashMap<>();
        sorts.put("updatedAt", "a.updated_at");
        sorts.put("publishedAt", "a.published_at");
        sorts.put("title", "lower(a.title)");
        sorts.put("helpful", "a.helpful_count");
        return sorts;
    }

    private record Hit(KbArticleRow row, Double score) {}

    // ---- list and search ----------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<KbArticleSummaryDto> search(KbSearchParams params, AppUser user) {
        KbViewer viewer = KbViewer.of(user);

        String text = params.getQ() == null ? "" : params.getQ().trim();
        Optional<String> tsquery = text.isEmpty() ? Optional.empty() : FullText.prefixAnd(text);
        boolean ranked = tsquery.isPresent();

        String requestedSort = params.getSort() == null ? "" : params.getSort().trim();
        boolean relevanceRequested = requestedSort.toLowerCase(Locale.ROOT).startsWith("relevance");
        boolean byRelevance = ranked && (requestedSort.isEmpty() || relevanceRequested);
        PageParams paging = PageParams.parse(params.getPage(), params.getSize(),
                requestedSort.isEmpty() || relevanceRequested ? null : requestedSort, SORTS, "updatedAt", false);

        if (!text.isEmpty() && !ranked) {
            return PageResponse.empty(paging.page(), paging.size()); // nothing but punctuation: nothing can match
        }
        String tag = null;
        if (params.getTag() != null && !params.getTag().isBlank()) {
            tag = TagNormalizer.one(params.getTag());
            if (tag.isEmpty()) {
                return PageResponse.empty(paging.page(), paging.size());
            }
        }

        KbVisibility.Filter visibility = KbVisibility.filter(viewer, "a");
        StringBuilder where = new StringBuilder(" WHERE ").append(visibility.sql());
        Map<String, Object> binds = new HashMap<>(visibility.params());
        if (ranked) {
            where.append(" AND a.search_vector @@ to_tsquery('english', :tsquery)");
            binds.put("tsquery", tsquery.get());
        }
        if (params.getCategoryId() != null) {
            where.append(" AND a.category_id = :category");
            binds.put("category", params.getCategoryId());
        }
        if (tag != null) {
            where.append(" AND EXISTS (SELECT 1 FROM kb_article_tags t WHERE t.article_id = a.id AND t.tag = :tag)");
            binds.put("tag", tag);
        }
        if (params.getStatus() != null) {
            where.append(" AND a.status = :status");
            binds.put("status", params.getStatus().name());
        }
        if (params.getAudience() != null) {
            where.append(" AND a.audience = :audience");
            binds.put("audience", params.getAudience().name());
        }
        if (Boolean.TRUE.equals(params.getMine())) {
            where.append(" AND a.author_id = :me");
            binds.put("me", viewer.id());
        }

        long total = jdbc.sql("SELECT count(*) FROM knowledge_articles a" + where)
                .params(binds)
                .query(Long.class)
                .single();
        if (total == 0 || paging.offset() >= total) {
            return PageResponse.of(List.of(), paging.page(), paging.size(), total);
        }

        String select = "SELECT " + KbArticleRow.COLUMNS
                + (ranked ? ", ts_rank(a.search_vector, to_tsquery('english', :tsquery)) AS score" : "")
                + " FROM knowledge_articles a";
        String order = byRelevance
                ? " ORDER BY score DESC, a.helpful_count DESC, a.updated_at DESC, a.id DESC"
                : paging.orderBy("a.id");
        Map<String, Object> pageBinds = new HashMap<>(binds);
        pageBinds.put("limit", paging.size());
        pageBinds.put("offset", paging.offset());
        List<Hit> hits = jdbc.sql(select + where + order + " LIMIT :limit OFFSET :offset")
                .params(pageBinds)
                .query((rs, rowNum) -> new Hit(KbArticleRow.withoutContent(rs, rowNum),
                        ranked ? round(rs.getDouble("score")) : null))
                .list();

        Map<UUID, Double> scores = new HashMap<>();
        Map<UUID, String> excerpts = ranked ? excerpts(hits.stream().map(hit -> hit.row().id()).toList(), tsquery.get())
                : Map.of();
        for (Hit hit : hits) {
            if (hit.score() != null) {
                scores.put(hit.row().id(), hit.score());
            }
        }
        List<KbArticleSummaryDto> content = assembler.summaries(hits.stream().map(Hit::row).toList(), scores, excerpts, user);
        return PageResponse.of(content, paging.page(), paging.size(), total);
    }

    private static double round(double score) {
        return Math.round(score * 10_000d) / 10_000d;
    }

    /** Excerpts for one page of hits; computed only for those rows, because ts_headline reads the whole text. */
    private Map<UUID, String> excerpts(List<UUID> ids, String tsquery) {
        Map<UUID, String> result = new HashMap<>();
        jdbc.sql("""
                        SELECT a.id, ts_headline('english', a.summary || chr(10) || chr(10) || a.content,
                                                 to_tsquery('english', :tsquery), CAST(:options AS text)) AS headline
                          FROM knowledge_articles a
                         WHERE a.id IN (:ids)
                        """)
                .param("tsquery", tsquery)
                .param("options", HEADLINE_OPTIONS)
                .param("ids", ids)
                .query((rs, rowNum) -> Map.entry(Jdbc.uuid(rs, "id"), Optional.ofNullable(ExcerptCleaner.clean(rs.getString("headline")))))
                .list()
                .forEach(entry -> entry.getValue().ifPresent(excerpt -> result.put(entry.getKey(), excerpt)));
        return result;
    }

    // ---- one article --------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public KbArticleDetailDto get(UUID id, AppUser user) {
        KbViewer viewer = KbViewer.of(user);
        KbArticleRow row = jdbc.sql("SELECT " + KbArticleRow.COLUMNS_WITH_CONTENT + " FROM knowledge_articles a WHERE a.id = :id")
                .param("id", id)
                .query(KbArticleRow::withContent)
                .optional()
                .filter(article -> article.canRead(viewer))
                .orElseThrow(() -> ApiException.notFound("Article"));

        KbArticleSummaryDto summary = assembler.summaries(List.of(row), Map.of(), Map.of(), user).get(0);
        List<KbArticleSummaryDto> related = related(row, summary.tags(), viewer, user);
        String myFeedback = jdbc.sql("SELECT helpful FROM kb_feedback WHERE article_id = :id AND user_id = :me")
                .param("id", id)
                .param("me", viewer.id())
                .query(Boolean.class)
                .optional()
                .map(helpful -> helpful ? "HELPFUL" : "NOT_HELPFUL")
                .orElse(null);
        KbArticleActions actions = new KbArticleActions(
                KbLifecycle.canEdit(viewer, row.status(), row.authorId()),
                KbLifecycle.canPublish(viewer),
                KbLifecycle.canArchive(viewer, row.status(), row.authorId()),
                KbLifecycle.canDelete(viewer, row.status(), row.authorId()));
        return new KbArticleDetailDto(summary.id(), summary.title(), summary.summary(), null, summary.category(),
                summary.tags(), summary.status(), summary.audience(), summary.author(), summary.createdAt(),
                summary.updatedAt(), summary.publishedAt(), summary.helpfulCount(), summary.notHelpfulCount(), null,
                row.content(), row.currentVersion(), related, myFeedback, actions);
    }

    /** Published articles in the same category or with shared tags, the best matches first. */
    private List<KbArticleSummaryDto> related(KbArticleRow article, List<String> tags, KbViewer viewer, AppUser user) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> binds = new HashMap<>();
        StringBuilder score = new StringBuilder("0");
        if (article.categoryId() != null) {
            conditions.add("a.category_id = :category");
            score.append(" + (CASE WHEN a.category_id = :category THEN 1 ELSE 0 END)");
            binds.put("category", article.categoryId());
        }
        if (!tags.isEmpty()) {
            conditions.add("EXISTS (SELECT 1 FROM kb_article_tags t WHERE t.article_id = a.id AND t.tag IN (:tags))");
            score.append(" + (SELECT count(*) FROM kb_article_tags t2 WHERE t2.article_id = a.id AND t2.tag IN (:tags))");
            binds.put("tags", tags);
        }
        if (conditions.isEmpty()) {
            return List.of();
        }
        binds.put("self", article.id());
        List<KbArticleRow> rows = jdbc.sql("SELECT " + KbArticleRow.COLUMNS + " FROM knowledge_articles a WHERE a.id <> :self AND "
                        + KbVisibility.publishedFilter(viewer, "a") + " AND (" + String.join(" OR ", conditions) + ")"
                        + " ORDER BY (" + score + ") DESC, a.helpful_count DESC, a.published_at DESC NULLS LAST, a.id"
                        + " LIMIT " + RELATED_LIMIT)
                .params(binds)
                .query(KbArticleRow::withoutContent)
                .list();
        return assembler.summaries(rows, Map.of(), Map.of(), user);
    }

    // ---- history ------------------------------------------------------------------------------

    /**
     * Older versions can contain text that was removed on purpose, so only the author and publishers see them; anybody
     * else who may read the article gets 403, anybody who may not read it gets 404.
     */
    @Transactional(readOnly = true)
    public List<KbArticleRevisionDto> revisions(UUID id, AppUser user) {
        KbViewer viewer = KbViewer.of(user);
        KbArticleRow row = jdbc.sql("SELECT " + KbArticleRow.COLUMNS + " FROM knowledge_articles a WHERE a.id = :id")
                .param("id", id)
                .query(KbArticleRow::withoutContent)
                .optional()
                .filter(article -> article.canRead(viewer))
                .orElseThrow(() -> ApiException.notFound("Article"));
        if (!KbLifecycle.canSeeHistory(viewer, row.authorId())) {
            throw ApiException.forbidden("Only the author and publishers can see the history of an article.");
        }
        record Revision(int version, String title, String summary, String content, String changeNote, UUID editorId,
                        java.time.Instant createdAt) {}
        List<Revision> revisions = jdbc.sql("""
                        SELECT version, title, summary, content, change_note, editor_id, created_at
                          FROM kb_article_revisions WHERE article_id = :id ORDER BY version DESC
                        """)
                .param("id", id)
                .query((rs, rowNum) -> new Revision(rs.getInt("version"), rs.getString("title"), rs.getString("summary"),
                        rs.getString("content"), rs.getString("change_note"), Jdbc.uuid(rs, "editor_id"),
                        Jdbc.instant(rs, "created_at")))
                .list();
        Map<UUID, UserRef> editors = refs.users(revisions.stream().map(Revision::editorId).distinct().toList(), user);
        return revisions.stream()
                .map(r -> new KbArticleRevisionDto(r.version(), r.title(), r.summary(), r.content(), r.changeNote(),
                        editors.get(r.editorId()), r.createdAt()))
                .toList();
    }
}
