package com.opsdesk.admin.categories;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.common.error.ErrorCode;
import com.opsdesk.tickets.domain.TicketType;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CategoryRulesTest {

    private static final TicketType INCIDENT = TicketType.INCIDENT;
    private static final TicketType REQUEST = TicketType.SERVICE_REQUEST;

    private static Map<TicketType, Long> others(long incident, long request) {
        Map<TicketType, Long> map = new EnumMap<>(TicketType.class);
        map.put(INCIDENT, incident);
        map.put(REQUEST, request);
        return map;
    }

    // ---- coverage -----------------------------------------------------------------------------

    @Test
    void theLastActiveCategoryOfATypeCannotBeDeactivated() {
        ApiException error = assertThrows(ApiException.class,
                () -> CategoryRules.assertCoverage(true, INCIDENT, false, INCIDENT, others(0, 5)));
        assertEquals(ErrorCode.BUSINESS_RULE_VIOLATION, error.code());
        assertTrue(error.getMessage().contains("incident"), error.getMessage());
    }

    @Test
    void aCategoryCanBeDeactivatedWhenAnotherOneCoversTheType() {
        assertDoesNotThrow(() -> CategoryRules.assertCoverage(true, INCIDENT, false, INCIDENT, others(1, 0)));
    }

    @Test
    void deactivatingAnAllTypesCategoryNeedsCoverageForBothTypes() {
        ApiException error = assertThrows(ApiException.class,
                () -> CategoryRules.assertCoverage(true, null, false, null, others(2, 0)));
        assertTrue(error.getMessage().contains("service request"), error.getMessage());
        assertDoesNotThrow(() -> CategoryRules.assertCoverage(true, null, false, null, others(2, 1)));
    }

    @Test
    void narrowingAnAllTypesCategoryChecksTheTypeThatIsDropped() {
        // all types -> incidents only: service requests lose this category
        assertThrows(ApiException.class,
                () -> CategoryRules.assertCoverage(true, null, true, INCIDENT, others(0, 0)));
        assertDoesNotThrow(() -> CategoryRules.assertCoverage(true, null, true, INCIDENT, others(0, 1)));
    }

    @Test
    void wideningOrSwitchingTheTypeOfACategoryNeverLosesCoverageOfTheOldType() {
        assertDoesNotThrow(() -> CategoryRules.assertCoverage(true, INCIDENT, true, null, others(0, 0)));
        // switching INCIDENT -> SERVICE_REQUEST drops incidents
        assertThrows(ApiException.class,
                () -> CategoryRules.assertCoverage(true, INCIDENT, true, REQUEST, others(0, 0)));
    }

    @Test
    void anUnrelatedChangeIsNeverBlockedBySystemsThatAlreadyLackCoverage() {
        // service requests have no active category at all, but this category never covered them
        assertDoesNotThrow(() -> CategoryRules.assertCoverage(true, INCIDENT, true, INCIDENT, others(0, 0)));
    }

    @Test
    void anInactiveCategoryCanChangeFreely() {
        assertDoesNotThrow(() -> CategoryRules.assertCoverage(false, INCIDENT, false, REQUEST, others(0, 0)));
        assertDoesNotThrow(() -> CategoryRules.assertCoverage(false, INCIDENT, true, INCIDENT, others(0, 0)));
    }

    // ---- routing ------------------------------------------------------------------------------

    @Test
    void anActiveCategoryNeedsAnExistingActiveDefaultTeam() {
        UUID team = UUID.randomUUID();
        assertDoesNotThrow(() -> CategoryRules.assertRoutable(true, team, true, true));
        assertRejected(true, null, false, false, "needs a default team");
        assertRejected(true, team, false, false, "does not exist");
        assertRejected(true, team, true, false, "not active");
    }

    @Test
    void anInactiveCategoryNeedsNoTeam() {
        assertDoesNotThrow(() -> CategoryRules.assertRoutable(false, null, false, false));
        assertDoesNotThrow(() -> CategoryRules.assertRoutable(false, UUID.randomUUID(), true, false));
    }

    private static void assertRejected(boolean active, UUID team, boolean exists, boolean teamActive, String part) {
        ApiException error = assertThrows(ApiException.class,
                () -> CategoryRules.assertRoutable(active, team, exists, teamActive));
        assertEquals(ErrorCode.VALIDATION_FAILED, error.code());
        assertEquals("defaultTeamId", error.fieldErrors().get(0).field());
        assertTrue(error.fieldErrors().get(0).message().contains(part), error.fieldErrors().get(0).message());
    }
}
