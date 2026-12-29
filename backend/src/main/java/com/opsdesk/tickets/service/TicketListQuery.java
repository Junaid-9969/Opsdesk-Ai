package com.opsdesk.tickets.service;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.jdbc.Jdbc;
import com.opsdesk.common.util.FullText;
import com.opsdesk.common.util.Texts;
import com.opsdesk.common.web.PageParams;
import com.opsdesk.security.AppUser;
import com.opsdesk.security.Permission;
import com.opsdesk.tickets.domain.TicketSql;
import com.opsdesk.tickets.domain.TicketVisibility;
import com.opsdesk.tickets.dto.TicketSearchParams;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the SQL of {@code GET /tickets}. Visibility ({@link TicketVisibility#scope}) is always the first condition and
 * every filter is ANDed to it, so a filter can only narrow what the caller may see. Nothing the client sends is ever
 * concatenated into the SQL text: values are bound parameters, and sorting goes through a fixed whitelist.
 *
 * <p>The page query selects only ids (in order); the read service then loads the summaries of exactly those ids.
 */
public final class TicketListQuery {

    /** The two statements of one list request, with all their parameters. */
    public record Built(String selectSql, String countSql, Map<String, Object> params, PageParams page) {}

    private static final String STATUS_ORDER = "CASE t.status WHEN 'NEW' THEN 0 WHEN 'REOPENED' THEN 1 "
            + "WHEN 'TRIAGED' THEN 2 WHEN 'IN_PROGRESS' THEN 3 WHEN 'WAITING_FOR_USER' THEN 4 "
            + "WHEN 'RESOLVED' THEN 5 ELSE 6 END";

    /** Public sort name to a fixed SQL expression. Priority sorts CRITICAL highest, so {@code desc} lists it first. */
    static final Map<String, String> SORT_COLUMNS;

    static {
        Map<String, String> columns = new LinkedHashMap<>();
        columns.put("createdAt", "t.created_at");
        columns.put("updatedAt", "t.updated_at");
        columns.put("priority", "(3 - (" + TicketSql.PRIORITY_RANK + "))");
        columns.put("status", "(" + STATUS_ORDER + ")");
        columns.put("ticketNumber", "t.ticket_number");
        columns.put("resolutionDueAt", "s.res_due_at");
        SORT_COLUMNS = Collections.unmodifiableMap(columns);
    }

    private static final Pattern TICKET_NUMBER = Pattern.compile("(?i)^ops-?(\\d{1,9})$");
    private static final Pattern DIGITS = Pattern.compile("^\\d{1,9}$");
    private static final String OVERDUE = "(" + TicketSql.IS_OPEN
            + " AND COALESCE(s.res_state, 'NONE') IN ('ON_TRACK', 'AT_RISK', 'BREACHED')"
            + " AND COALESCE(s.res_due_at < :now, FALSE))";

    private TicketListQuery() {}

    public static Built build(AppUser viewer, TicketSearchParams p, Instant now) {
        PageParams page = PageParams.parse(p.page(), p.size(), p.sort(), SORT_COLUMNS, "createdAt", false);
        boolean sortBySla = "resolutionDueAt".equals(page.sortField());
        boolean filtersBySla = !Jdbc.isEmpty(p.slaState()) || p.overdue() != null;
        if ((sortBySla || filtersBySla) && !viewer.has(Permission.SLA_VIEW)) {
            throw ApiException.forbidden("You are not allowed to filter or sort by SLA.");
        }

        Map<String, Object> params = new HashMap<>();
        List<String> where = new ArrayList<>();

        TicketVisibility.Scope visible = TicketVisibility.scope(viewer, "t");
        where.add(visible.sql());
        params.putAll(visible.params());

        addScope(viewer, p.scope(), where, params);

        if (!Jdbc.isEmpty(p.status())) {
            where.add("t.status IN (:status)");
            params.put("status", names(p.status()));
        }
        if (!Jdbc.isEmpty(p.priority())) {
            where.add("t.priority IN (:priority)");
            params.put("priority", names(p.priority()));
        }
        if (p.ticketType() != null) {
            where.add("t.ticket_type = :ticketType");
            params.put("ticketType", p.ticketType().name());
        }
        if (p.categoryId() != null) {
            where.add("t.category_id = :categoryId");
            params.put("categoryId", p.categoryId());
        }
        if (p.teamId() != null) {
            where.add("t.team_id = :teamId");
            params.put("teamId", p.teamId());
        }
        if (p.assigneeId() != null) {
            where.add("t.assignee_id = :assigneeId");
            params.put("assigneeId", p.assigneeId());
        }
        if (p.assignment() == TicketSearchParams.Assignment.UNASSIGNED) {
            where.add("t.assignee_id IS NULL");
        } else if (p.assignment() == TicketSearchParams.Assignment.ASSIGNED) {
            where.add("t.assignee_id IS NOT NULL");
        }
        if (!Jdbc.isEmpty(p.slaState())) {
            where.add("(" + TicketSql.SLA_STATE + ") IN (:slaState)");
            params.put("slaState", names(p.slaState()));
        }
        if (p.overdue() != null) {
            where.add(p.overdue() ? OVERDUE : "NOT " + OVERDUE);
            params.put("now", Jdbc.ts(now));
        }
        if (p.open() != null) {
            where.add(p.open() ? TicketSql.IS_OPEN : "t.status IN ('RESOLVED', 'CLOSED')");
        }
        addCreatedRange(p.createdFrom(), p.createdTo(), where, params);

        boolean relevance = false;
        boolean exactNumberBoost = false;
        String q = Texts.cleanSingleLine(p.q());
        if (q != null && !q.isEmpty()) {
            Matcher number = TICKET_NUMBER.matcher(q);
            if (number.matches()) {
                where.add(numberCondition(number.group(1), params));
            } else {
                Optional<String> tsQuery = FullText.prefixAnd(q);
                if (tsQuery.isEmpty()) {
                    where.add("FALSE"); // only punctuation: nothing can match, which is not the same as "everything"
                } else {
                    params.put("tsq", tsQuery.get());
                    String text = "t.search_vector @@ to_tsquery('english', :tsq)";
                    if (DIGITS.matcher(q).matches()) {
                        where.add("(" + numberCondition(q, params) + " OR " + text + ")");
                        exactNumberBoost = true;
                    } else {
                        where.add(text);
                    }
                    relevance = Texts.isBlank(p.sort());
                }
            }
        }

        boolean needsSla = sortBySla || filtersBySla;
        String from = " FROM tickets t" + (needsSla ? " LEFT JOIN ticket_sla s ON s.ticket_id = t.id" : "")
                + " WHERE " + String.join(" AND ", where);

        String orderBy;
        if (relevance) {
            orderBy = " ORDER BY " + (exactNumberBoost ? "CASE WHEN t.ticket_number = :numExact THEN 1 ELSE 0 END DESC, " : "")
                    + "ts_rank_cd(t.search_vector, to_tsquery('english', :tsq)) DESC, t.created_at DESC, t.id DESC";
        } else {
            orderBy = page.orderBy("t.id");
        }
        params.put("limit", page.size());
        params.put("offset", page.offset());
        return new Built("SELECT t.id" + from + orderBy + " LIMIT :limit OFFSET :offset", "SELECT COUNT(*)" + from,
                params, page);
    }

    /** {@code scope} only narrows the visible tickets further. */
    private static void addScope(AppUser viewer, TicketSearchParams.Scope scope, List<String> where,
                                 Map<String, Object> params) {
        if (scope == null) {
            return;
        }
        switch (scope) {
            case MY_REQUESTS -> {
                where.add("t.requester_id = :viewerId");
                params.put("viewerId", viewer.getId());
            }
            case ASSIGNED_TO_ME -> {
                where.add("t.assignee_id = :viewerId");
                params.put("viewerId", viewer.getId());
            }
            case MY_TEAMS -> {
                if (viewer.getMemberTeamIds().isEmpty()) {
                    where.add("FALSE");
                } else {
                    where.add("t.team_id IN (:viewerTeamIds)");
                    params.put("viewerTeamIds", List.copyOf(viewer.getMemberTeamIds()));
                }
            }
            case ALL -> {
                // no further restriction
            }
        }
    }

    private static void addCreatedRange(LocalDate from, LocalDate to, List<String> where, Map<String, Object> params) {
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.validation("createdTo", "The end date must not be before the start date.");
        }
        if (from != null) {
            where.add("t.created_at >= :createdFrom");
            params.put("createdFrom", Jdbc.ts(from.atStartOfDay(ZoneOffset.UTC).toInstant()));
        }
        if (to != null) {
            where.add("t.created_at < :createdToExclusive");
            params.put("createdToExclusive", Jdbc.ts(to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()));
        }
    }

    /** {@code OPS-000123} is written as 000123 or 123 or OPS-123; a shorter number also matches as a prefix. */
    private static String numberCondition(String digits, Map<String, Object> params) {
        String padded = "OPS-" + "0".repeat(Math.max(0, 6 - digits.length())) + digits;
        params.put("numExact", padded);
        if (digits.length() >= 6) {
            return "t.ticket_number = :numExact";
        }
        params.put("numPrefix", "OPS-" + digits + "%");
        return "(t.ticket_number = :numExact OR t.ticket_number LIKE :numPrefix)";
    }

    private static List<String> names(Collection<? extends Enum<?>> values) {
        return values.stream().map(Enum::name).distinct().toList();
    }
}
