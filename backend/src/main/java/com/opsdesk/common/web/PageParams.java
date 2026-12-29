package com.opsdesk.common.web;

import com.opsdesk.common.error.ApiException;
import java.util.Locale;
import java.util.Map;

/**
 * Validated paging and sorting parameters for list endpoints.
 *
 * <p>Sorting is whitelisted: the client sends {@code sort=createdAt,desc} and the endpoint passes a map
 * from the public field name to a fixed SQL expression, so client input never reaches the SQL text.
 * Page size is bounded so that no request can ask for an unbounded result.
 */
public record PageParams(int page, int size, String sortField, String sqlColumn, boolean ascending) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    /**
     * @param sortColumns   public field name -> trusted SQL expression, e.g. {@code "createdAt" -> "t.created_at"}
     * @param defaultSort   public field name used when the client sends no sort
     * @param defaultAscending direction used when the client sends no sort
     */
    public static PageParams parse(
            Integer page,
            Integer size,
            String sort,
            Map<String, String> sortColumns,
            String defaultSort,
            boolean defaultAscending) {
        int p = page == null ? 0 : page;
        int s = size == null ? DEFAULT_SIZE : size;
        if (p < 0) {
            throw ApiException.validation("page", "Page must be zero or greater.");
        }
        if (s < 1 || s > MAX_SIZE) {
            throw ApiException.validation("size", "Size must be between 1 and " + MAX_SIZE + ".");
        }
        String field = defaultSort;
        boolean asc = defaultAscending;
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",", 2);
            field = parts[0].trim();
            if (parts.length == 2 && !parts[1].isBlank()) {
                String dir = parts[1].trim().toLowerCase(Locale.ROOT);
                if (!dir.equals("asc") && !dir.equals("desc")) {
                    throw ApiException.validation("sort", "Sort direction must be asc or desc.");
                }
                asc = dir.equals("asc");
            }
        }
        String column = sortColumns.get(field);
        if (column == null) {
            throw ApiException.validation("sort", "Cannot sort by '" + field + "'. Allowed: " + String.join(", ", sortColumns.keySet()) + ".");
        }
        return new PageParams(p, s, field, column, asc);
    }

    public long offset() {
        return (long) page * size;
    }

    /** {@code ORDER BY <column> <dir>, <tieBreaker> <dir>} — the tie breaker keeps paging stable. */
    public String orderBy(String tieBreakerColumn) {
        String dir = ascending ? "ASC" : "DESC";
        return " ORDER BY " + sqlColumn + " " + dir + " NULLS LAST, " + tieBreakerColumn + " " + dir;
    }
}
