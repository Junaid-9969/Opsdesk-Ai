package com.opsdesk.kb.service;

import com.opsdesk.audit.AuditAction;
import com.opsdesk.audit.AuditEntityType;
import com.opsdesk.audit.AuditService;
import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.util.Texts;
import com.opsdesk.kb.api.KbStatus;
import com.opsdesk.kb.dto.KbArticleDetailDto;
import com.opsdesk.kb.dto.KbArticleUpsertRequest;
import com.opsdesk.kb.service.KbLifecycle.Action;
import com.opsdesk.security.AppUser;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writing the knowledge base. Every write first locks the article row ({@code FOR UPDATE}), so two people editing,
 * publishing or voting at the same moment are handled one after the other and the revision numbers never collide.
 * The article text itself never goes into the audit trail, only which fields changed.
 */
@Service
public class KbCommandService {

    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;
    private final KbQueryService queries;
    private final KbArticleAssembler assembler;

    public KbCommandService(JdbcClient jdbc, AuditService audit, Clock clock, KbQueryService queries,
                            KbArticleAssembler assembler) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
        this.queries = queries;
        this.assembler = assembler;
    }

    // ---- create and edit ----------------------------------------------------------------------

    @Transactional
    public KbArticleDetailDto create(KbArticleUpsertRequest request, AppUser user) {
        KbViewer viewer = KbViewer.of(user);
        if (!viewer.edit()) {
            throw ApiException.forbidden("You cannot write knowledge-base articles.");
        }
        KbArticleValidator.Cleaned cleaned = KbArticleValidator.clean(request);
        checkCategory(request.categoryId(), null);

        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        jdbc.sql("""
                        INSERT INTO knowledge_articles (id, title, summary, content, category_id, status, audience, author_id,
                            current_version, helpful_count, not_helpful_count, created_at, updated_at, published_at, version)
                        VALUES (:id, :title, :summary, :content, :category, 'DRAFT', :audience, :author,
                            1, 0, 0, :now, :now, NULL, 0)
                        """)
                .param("id", id)
                .param("title", cleaned.title())
                .param("summary", cleaned.summary())
                .param("content", cleaned.content())
                .param("category", request.categoryId())
                .param("audience", request.audience().name())
                .param("author", viewer.id())
                .param("now", Jdbc.ts(now))
                .update();
        insertTags(id, cleaned.tags());
        insertRevision(id, 1, cleaned.title(), cleaned.summary(), cleaned.content(),
                cleaned.changeNote() == null ? "Created" : cleaned.changeNote(), viewer.id(), now);

        Map<String, String> details = new LinkedHashMap<>();
        details.put("title", cleaned.title());
        details.put("audience", request.audience().name());
        details.put("category", categoryName(request.categoryId()));
        details.put("tags", String.join(", ", cleaned.tags()));
        audit.record(AuditAction.KB_ARTICLE_CREATED, AuditEntityType.KB_ARTICLE, id,
                "Article '" + Texts.truncate(cleaned.title(), 80) + "' created as a draft", details);
        return queries.get(id, user);
    }

    @Transactional
    public KbArticleDetailDto update(UUID id, KbArticleUpsertRequest request, AppUser user) {
        KbViewer viewer = KbViewer.of(user);
        KbArticleRow current = lock(id, viewer);
        if (current.status() == KbStatus.ARCHIVED) {
            throw ApiException.businessRule("An archived article cannot be edited. Unpublish it first.");
        }
        if (!KbLifecycle.canEdit(viewer, current.status(), current.authorId())) {
            throw ApiException.forbidden("You can only edit your own articles.");
        }
        KbArticleValidator.Cleaned cleaned = KbArticleValidator.clean(request);
        if (request.baseVersion() != null && request.baseVersion() != current.currentVersion()) {
            throw ApiException.conflict("Somebody else changed this article while you were editing it (it is now at version "
                    + current.currentVersion() + "). Reload the article and apply your changes again.");
        }
        if (request.audience() != current.audience() && !KbLifecycle.mayChangeAudience(viewer, current.status())) {
            throw ApiException.forbidden("Only publishers can change who can read a published article.");
        }
        checkCategory(request.categoryId(), current.categoryId());

        List<String> currentTags = assembler.tags(List.of(id)).getOrDefault(id, List.of());
        Map<String, String> changes = new LinkedHashMap<>();
        if (!current.title().equals(cleaned.title())) {
            changes.put("title", Texts.truncate(current.title(), 60) + " -> " + Texts.truncate(cleaned.title(), 60));
        }
        if (!current.summary().equals(cleaned.summary())) {
            changes.put("summary", "changed");
        }
        if (!Objects.equals(current.content(), cleaned.content())) {
            changes.put("content", "changed");
        }
        if (!Objects.equals(current.categoryId(), request.categoryId())) {
            changes.put("category", categoryName(current.categoryId()) + " -> " + categoryName(request.categoryId()));
        }
        if (current.audience() != request.audience()) {
            changes.put("audience", current.audience() + " -> " + request.audience());
        }
        if (!currentTags.equals(cleaned.tags().stream().sorted().toList())) {
            changes.put("tags", String.join(", ", currentTags) + " -> " + String.join(", ", cleaned.tags()));
        }
        if (changes.isEmpty()) {
            return queries.get(id, user); // nothing changed: no new version, no noise in the history
        }

        int next = current.currentVersion() + 1;
        Instant now = clock.instant();
        jdbc.sql("""
                        UPDATE knowledge_articles
                           SET title = :title, summary = :summary, content = :content, category_id = :category,
                               audience = :audience, current_version = :next, updated_at = :now, version = version + 1
                         WHERE id = :id
                        """)
                .param("id", id)
                .param("title", cleaned.title())
                .param("summary", cleaned.summary())
                .param("content", cleaned.content())
                .param("category", request.categoryId())
                .param("audience", request.audience().name())
                .param("next", next)
                .param("now", Jdbc.ts(now))
                .update();
        syncTags(id, currentTags, cleaned.tags());
        insertRevision(id, next, cleaned.title(), cleaned.summary(), cleaned.content(), cleaned.changeNote(), viewer.id(), now);

        changes.put("version", current.currentVersion() + " -> " + next);
        audit.record(AuditAction.KB_ARTICLE_UPDATED, AuditEntityType.KB_ARTICLE, id,
                "Article '" + Texts.truncate(cleaned.title(), 80) + "' updated", changes);
        return queries.get(id, user);
    }

    // ---- publishing, archiving, deleting ------------------------------------------------------

    @Transactional
    public KbArticleDetailDto publish(UUID id, AppUser user) {
        return transition(id, user, Action.PUBLISH);
    }

    @Transactional
    public KbArticleDetailDto unpublish(UUID id, AppUser user) {
        return transition(id, user, Action.UNPUBLISH);
    }

    @Transactional
    public KbArticleDetailDto archive(UUID id, AppUser user) {
        return transition(id, user, Action.ARCHIVE);
    }

    private KbArticleDetailDto transition(UUID id, AppUser user, Action action) {
        KbViewer viewer = KbViewer.of(user);
        KbArticleRow row = lock(id, viewer);
        KbStatus next = KbLifecycle.apply(row.status(), action);
        boolean allowed = action == Action.ARCHIVE
                ? KbLifecycle.canArchive(viewer, row.status(), row.authorId())
                : KbLifecycle.canPublish(viewer);
        if (!allowed) {
            throw ApiException.forbidden(action == Action.ARCHIVE
                    ? "You can only archive your own articles."
                    : "Only publishers can publish or unpublish articles.");
        }
        Instant now = clock.instant();
        Instant publishedAt = switch (action) {
            case PUBLISH -> now;
            case UNPUBLISH -> null;
            case ARCHIVE -> row.publishedAt();
        };
        jdbc.sql("""
                        UPDATE knowledge_articles
                           SET status = :status, published_at = :publishedAt, updated_at = :now, version = version + 1
                         WHERE id = :id
                        """)
                .param("id", id)
                .param("status", next.name())
                .param("publishedAt", publishedAt == null ? null : Jdbc.ts(publishedAt))
                .param("now", Jdbc.ts(now))
                .update();

        String auditAction = switch (action) {
            case PUBLISH -> AuditAction.KB_ARTICLE_PUBLISHED;
            case UNPUBLISH -> AuditAction.KB_ARTICLE_UNPUBLISHED;
            case ARCHIVE -> AuditAction.KB_ARTICLE_ARCHIVED;
        };
        Map<String, String> details = new LinkedHashMap<>();
        details.put("status", row.status() + " -> " + next);
        details.put("audience", row.audience().name());
        audit.record(auditAction, AuditEntityType.KB_ARTICLE, id,
                "Article '" + Texts.truncate(row.title(), 80) + "' " + verb(action), details);
        return queries.get(id, user);
    }

    private static String verb(Action action) {
        return switch (action) {
            case PUBLISH -> "published";
            case UNPUBLISH -> "moved back to draft";
            case ARCHIVE -> "archived";
        };
    }

    @Transactional
    public void delete(UUID id, AppUser user) {
        KbViewer viewer = KbViewer.of(user);
        KbArticleRow row = lock(id, viewer);
        if (!KbLifecycle.canDelete(viewer, row.status(), row.authorId())) {
            throw ApiException.forbidden(row.status() == KbStatus.DRAFT
                    ? "You can only delete your own drafts."
                    : "Only publishers can delete a published or archived article. Archive it instead.");
        }
        jdbc.sql("DELETE FROM knowledge_articles WHERE id = :id").param("id", id).update();
        Map<String, String> details = new LinkedHashMap<>();
        details.put("title", row.title());
        details.put("status", row.status().name());
        details.put("versions", String.valueOf(row.currentVersion()));
        audit.record(AuditAction.KB_ARTICLE_DELETED, AuditEntityType.KB_ARTICLE, id,
                "Article '" + Texts.truncate(row.title(), 80) + "' deleted", details);
    }

    // ---- helpers ------------------------------------------------------------------------------

    /** The article, locked for the rest of the transaction; 404 when it does not exist or the viewer may not read it. */
    private KbArticleRow lock(UUID id, KbViewer viewer) {
        return jdbc.sql("SELECT " + KbArticleRow.COLUMNS_WITH_CONTENT + " FROM knowledge_articles a WHERE a.id = :id FOR UPDATE")
                .param("id", id)
                .query(KbArticleRow::withContent)
                .optional()
                .filter(article -> article.canRead(viewer))
                .orElseThrow(() -> ApiException.notFound("Article"));
    }

    /** A new or changed category must exist and be active; an article may keep a category that was deactivated later. */
    private void checkCategory(UUID categoryId, UUID currentCategoryId) {
        if (categoryId == null) {
            return;
        }
        Boolean active = jdbc.sql("SELECT active FROM ticket_categories WHERE id = :id")
                .param("id", categoryId)
                .query(Boolean.class)
                .optional()
                .orElseThrow(() -> ApiException.validation("categoryId", "The category does not exist."));
        if (!active && !categoryId.equals(currentCategoryId)) {
            throw ApiException.validation("categoryId", "The category is not active.");
        }
    }

    private String categoryName(UUID categoryId) {
        if (categoryId == null) {
            return "none";
        }
        return jdbc.sql("SELECT name FROM ticket_categories WHERE id = :id")
                .param("id", categoryId)
                .query(String.class)
                .optional()
                .orElse("unknown");
    }

    private void insertTags(UUID articleId, List<String> tags) {
        for (String tag : tags) {
            jdbc.sql("INSERT INTO kb_article_tags (article_id, tag) VALUES (:id, :tag) ON CONFLICT DO NOTHING")
                    .param("id", articleId)
                    .param("tag", tag)
                    .update();
        }
    }

    private void syncTags(UUID articleId, List<String> before, List<String> after) {
        List<String> removed = new ArrayList<>(before);
        removed.removeAll(after);
        if (!removed.isEmpty()) {
            jdbc.sql("DELETE FROM kb_article_tags WHERE article_id = :id AND tag IN (:tags)")
                    .param("id", articleId)
                    .param("tags", removed)
                    .update();
        }
        List<String> added = new ArrayList<>(after);
        added.removeAll(before);
        insertTags(articleId, added);
    }

    private void insertRevision(UUID articleId, int version, String title, String summary, String content,
                                String changeNote, UUID editorId, Instant now) {
        jdbc.sql("""
                        INSERT INTO kb_article_revisions (id, article_id, version, title, summary, content, change_note,
                            editor_id, created_at)
                        VALUES (:id, :article, :version, :title, :summary, :content, :note, :editor, :now)
                        """)
                .param("id", UUID.randomUUID())
                .param("article", articleId)
                .param("version", version)
                .param("title", title)
                .param("summary", summary)
                .param("content", content)
                .param("note", changeNote)
                .param("editor", editorId)
                .param("now", Jdbc.ts(now))
                .update();
    }
}
