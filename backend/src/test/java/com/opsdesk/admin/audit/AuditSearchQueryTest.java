package com.opsdesk.admin.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditSearchQueryTest {

    private static AuditSearchParams params(UUID actor, String action, String type, String entityId, String q,
                                            LocalDate from, LocalDate to) {
        return new AuditSearchParams(actor, action, type, entityId, q, from, to, null, null);
    }

    @Test
    void noFilterGivesNoWhereClause() {
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(params(null, null, null, null, null, null, null));
        assertEquals("", filter.where());
        assertTrue(filter.params().isEmpty());
    }

    @Test
    void blankFiltersAreIgnored() {
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(params(null, "  ", "", " ", "   ", null, null));
        assertEquals("", filter.where());
    }

    @Test
    void everyFilterBecomesABoundConditionAndNoUserTextReachesTheSql() {
        UUID actor = UUID.randomUUID();
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(params(actor, "USER_CREATED", "USER", "abc-123",
                "reset", LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31)));
        String where = filter.where();
        assertTrue(where.startsWith(" WHERE "));
        for (String fragment : new String[] {"a.occurred_at >= :from", "a.occurred_at < :toExclusive",
                "a.actor_id = :actorId", "a.action = :action", "a.entity_type = :entityType",
                "a.entity_id = :entityId", ":q"}) {
            assertTrue(where.contains(fragment), fragment + " missing in " + where);
        }
        for (String userText : new String[] {"USER_CREATED", "abc-123", "reset", actor.toString()}) {
            assertFalse(where.contains(userText), "user text must not be part of the SQL: " + userText);
        }
        assertEquals(actor, filter.params().get("actorId"));
        assertEquals("USER_CREATED", filter.params().get("action"));
        assertEquals("USER", filter.params().get("entityType"));
        assertEquals("abc-123", filter.params().get("entityId"));
    }

    @Test
    void theDayRangeIsInclusiveOfBothEndsInUtc() {
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(params(null, null, null, null, null,
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31)));
        assertEquals(Instant.parse("2026-03-01T00:00:00Z"), ((OffsetDateTime) filter.params().get("from")).toInstant());
        assertEquals(Instant.parse("2026-04-01T00:00:00Z"),
                ((OffsetDateTime) filter.params().get("toExclusive")).toInstant());
    }

    @Test
    void aSingleDayRangeIsAllowed() {
        LocalDate day = LocalDate.of(2026, 3, 1);
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(params(null, null, null, null, null, day, day));
        assertEquals(Instant.parse("2026-03-02T00:00:00Z"),
                ((OffsetDateTime) filter.params().get("toExclusive")).toInstant());
    }

    @Test
    void aReversedRangeIsRejectedOnTheEndDate() {
        ApiException error = assertThrows(ApiException.class, () -> AuditSearchQuery.filter(params(null, null, null,
                null, null, LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1))));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("to", error.fieldErrors().get(0).field());
    }

    @Test
    void actionAndEntityTypeAreUpperCasedAndMustLookLikeNames() {
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(params(null, "user_created", "ticket", null, null,
                null, null));
        assertEquals("USER_CREATED", filter.params().get("action"));
        assertEquals("TICKET", filter.params().get("entityType"));
        assertRejected(params(null, "a;drop table", null, null, null, null, null), "action");
        assertRejected(params(null, "x y", null, null, null, null, null), "action");
        assertRejected(params(null, null, "a-b", null, null, null, null), "entityType");
        assertRejected(params(null, null, null, "x".repeat(65), null, null, null), "entityId");
        assertRejected(params(null, null, null, null, "x".repeat(101), null, null), "q");
    }

    @Test
    void likeWildcardsInTheSearchTextAreEscapedAndTheTextIsLowerCased() {
        AuditSearchQuery.Filter filter = AuditSearchQuery.filter(params(null, null, null, null, "100%_Done", null, null));
        assertEquals("%100\\%\\_done%", filter.params().get("q"));
        assertTrue(filter.where().contains("ESCAPE"));
    }

    // ---- export range -------------------------------------------------------------------------

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 8);

    @Test
    void anExportWithoutDatesCoversTheLastThirtyDaysIncludingToday() {
        AuditSearchQuery.ExportRange range = AuditSearchQuery.exportRange(null, null, TODAY);
        assertEquals(TODAY, range.to());
        assertEquals(TODAY.minusDays(29), range.from());
    }

    @Test
    void aMissingEndMeansTodayAndAMissingStartMeansThirtyDaysBeforeTheEnd() {
        AuditSearchQuery.ExportRange fromOnly = AuditSearchQuery.exportRange(LocalDate.of(2026, 10, 1), null, TODAY);
        assertEquals(LocalDate.of(2026, 10, 1), fromOnly.from());
        assertEquals(TODAY, fromOnly.to());
        AuditSearchQuery.ExportRange toOnly = AuditSearchQuery.exportRange(null, LocalDate.of(2026, 6, 30), TODAY);
        assertEquals(LocalDate.of(2026, 6, 1), toOnly.from());
        assertEquals(LocalDate.of(2026, 6, 30), toOnly.to());
    }

    @Test
    void anExportMayCoverAtMost366Days() {
        LocalDate start = LocalDate.of(2025, 11, 8);
        AuditSearchQuery.ExportRange ok = AuditSearchQuery.exportRange(start, start.plusDays(365), TODAY);
        assertEquals(start.plusDays(365), ok.to());
        ApiException error = assertThrows(ApiException.class,
                () -> AuditSearchQuery.exportRange(start, start.plusDays(366), TODAY));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("from", error.fieldErrors().get(0).field());
    }

    @Test
    void anExportWithAReversedRangeIsRejected() {
        assertThrows(ApiException.class,
                () -> AuditSearchQuery.exportRange(LocalDate.of(2026, 5, 2), LocalDate.of(2026, 5, 1), TODAY));
    }

    private static void assertRejected(AuditSearchParams params, String field) {
        ApiException error = assertThrows(ApiException.class, () -> AuditSearchQuery.filter(params));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals(field, error.fieldErrors().get(0).field());
    }
}
