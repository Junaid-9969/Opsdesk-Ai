package com.opsdesk.kb.service;

import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.ref.CategoryRef;
import com.opsdesk.common.ref.RefLookup;
import com.opsdesk.common.ref.UserRef;
import com.opsdesk.kb.api.KbArticleSummaryDto;
import com.opsdesk.security.AppUser;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Turns article rows into summaries. Tags, authors and categories of a whole page are loaded in three queries. */
@Component
class KbArticleAssembler {

    private final JdbcClient jdbc;
    private final RefLookup refs;

    KbArticleAssembler(JdbcClient jdbc, RefLookup refs) {
        this.jdbc = jdbc;
        this.refs = refs;
    }

    /**
     * @param scores   relevance by article id (search and recommendations), may be empty
     * @param excerpts plain-text excerpts by article id (search), may be empty
     * @param viewer   decides whether author e-mail addresses are included
     */
    List<KbArticleSummaryDto> summaries(List<KbArticleRow> rows, Map<UUID, Double> scores, Map<UUID, String> excerpts,
                                        AppUser viewer) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<UUID> ids = new HashSet<>();
        Set<UUID> authorIds = new HashSet<>();
        Set<UUID> categoryIds = new HashSet<>();
        for (KbArticleRow row : rows) {
            ids.add(row.id());
            authorIds.add(row.authorId());
            if (row.categoryId() != null) {
                categoryIds.add(row.categoryId());
            }
        }
        Map<UUID, List<String>> tags = tags(ids);
        Map<UUID, UserRef> authors = refs.users(authorIds, viewer);
        Map<UUID, CategoryRef> categories = refs.categories(categoryIds);
        List<KbArticleSummaryDto> result = new ArrayList<>(rows.size());
        for (KbArticleRow row : rows) {
            result.add(new KbArticleSummaryDto(
                    row.id(),
                    row.title(),
                    row.summary(),
                    excerpts.get(row.id()),
                    row.categoryId() == null ? null : categories.get(row.categoryId()),
                    tags.getOrDefault(row.id(), List.of()),
                    row.status(),
                    row.audience(),
                    Objects.requireNonNull(authors.get(row.authorId()), "author of article " + row.id()),
                    row.createdAt(),
                    row.updatedAt(),
                    row.publishedAt(),
                    row.helpfulCount(),
                    row.notHelpfulCount(),
                    scores.get(row.id())));
        }
        return result;
    }

    Map<UUID, List<String>> tags(Collection<UUID> articleIds) {
        Map<UUID, List<String>> result = new HashMap<>();
        if (Jdbc.isEmpty(articleIds)) {
            return result;
        }
        jdbc.sql("SELECT article_id, tag FROM kb_article_tags WHERE article_id IN (:ids) ORDER BY tag")
                .param("ids", articleIds)
                .query((rs, rowNum) -> Map.entry(Jdbc.uuid(rs, "article_id"), rs.getString("tag")))
                .list()
                .forEach(entry -> result.computeIfAbsent(entry.getKey(), key -> new ArrayList<>()).add(entry.getValue()));
        return result;
    }
}
