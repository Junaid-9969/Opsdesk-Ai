package com.opsdesk.admin.audit;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.util.Texts;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Builds the WHERE clause of audit searches and exports. All values are bound as parameters; the only text that reaches
 * the SQL is fixed in this class. Pure, so it can be tested without a database.
 */
public final class AuditSearchQuery {

    public static final int MAX_EXPORT_DAYS = 366;
    public static final int DEFAULT_EXPORT_DAYS = 30;
    public static final int MAX_EXPORT_ROWS = 100_000;
    public static final int MAX_TEXT_LENGTH = 100;

    private static final Pattern ACTION = Pattern.compile("[A-Za-z0-9_.:-]{1,60}");
    private static final Pattern ENTITY_TYPE = Pattern.compile("[A-Za-z0-9_]{1,40}");

    private AuditSearchQuery() {}

    /** {@code where} is empty or starts with " WHERE "; {@code params} holds the bound values. */
    public record Filter(String where, Map<String, Object> params) {}

    /** The effective calendar range of an export. */
    public record ExportRange(LocalDate from, LocalDate to) {}

    public static Filter filter(AuditSearchParams p) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();

        if (p.from() != null && p.to() != null && p.to().isBefore(p.from())) {
            throw ApiException.validation("to", "The end date must not be before the start date.");
        }
        if (p.from() != null) {
            conditions.add("a.occurred_at >= :from");
            params.put("from", Jdbc.ts(p.from().atStartOfDay(ZoneOffset.UTC).toInstant()));
        }
        if (p.to() != null) {
            conditions.add("a.occurred_at < :toExclusive");
            params.put("toExclusive", Jdbc.ts(p.to().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()));
        }
        if (p.actorId() != null) {
            conditions.add("a.actor_id = :actorId");
            params.put("actorId", p.actorId());
        }
        String action = Texts.cleanSingleLine(p.action());
        if (action != null && !action.isEmpty()) {
            if (!ACTION.matcher(action).matches()) {
                throw ApiException.validation("action", "Use an action name such as USER_CREATED.");
            }
            conditions.add("a.action = :action");
            params.put("action", action.toUpperCase(Locale.ROOT));
        }
        String entityType = Texts.cleanSingleLine(p.entityType());
        if (entityType != null && !entityType.isEmpty()) {
            if (!ENTITY_TYPE.matcher(entityType).matches()) {
                throw ApiException.validation("entityType", "Use an entity type such as TICKET.");
            }
            conditions.add("a.entity_type = :entityType");
            params.put("entityType", entityType.toUpperCase(Locale.ROOT));
        }
        String entityId = Texts.cleanSingleLine(p.entityId());
        if (entityId != null && !entityId.isEmpty()) {
            if (entityId.length() > 64) {
                throw ApiException.validation("entityId", "The identifier is too long.");
            }
            conditions.add("a.entity_id = :entityId");
            params.put("entityId", entityId);
        }
        String q = Texts.cleanSingleLine(p.q());
        if (q != null && !q.isEmpty()) {
            if (q.length() > MAX_TEXT_LENGTH) {
                throw ApiException.validation("q", "The search text can have at most " + MAX_TEXT_LENGTH + " characters.");
            }
            conditions.add("(lower(a.summary) LIKE :q ESCAPE '\\' OR lower(a.actor_email) LIKE :q ESCAPE '\\')");
            params.put("q", "%" + Texts.escapeLike(q.toLowerCase(Locale.ROOT)) + "%");
        }
        return new Filter(conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions), params);
    }

    /**
     * The range an export covers. A missing end means today, a missing start means {@value #DEFAULT_EXPORT_DAYS} days
     * before the end. The range may span at most {@value #MAX_EXPORT_DAYS} days, so a single request can never read the
     * whole trail by accident.
     */
    public static ExportRange exportRange(LocalDate from, LocalDate to, LocalDate today) {
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_EXPORT_DAYS - 1L);
        if (end.isBefore(start)) {
            throw ApiException.validation("to", "The end date must not be before the start date.");
        }
        long days = ChronoUnit.DAYS.between(start, end) + 1;
        if (days > MAX_EXPORT_DAYS) {
            throw ApiException.validation("from", "An export can cover at most " + MAX_EXPORT_DAYS + " days.");
        }
        return new ExportRange(start, end);
    }
}
