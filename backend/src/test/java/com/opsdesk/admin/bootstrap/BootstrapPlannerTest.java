package com.opsdesk.admin.bootstrap;

import static com.opsdesk.admin.bootstrap.BootstrapPlanner.Decision.ADMIN_EXISTS;
import static com.opsdesk.admin.bootstrap.BootstrapPlanner.Decision.CREATE;
import static com.opsdesk.admin.bootstrap.BootstrapPlanner.Decision.EMAIL_TAKEN;
import static com.opsdesk.admin.bootstrap.BootstrapPlanner.Decision.INCOMPLETE;
import static com.opsdesk.admin.bootstrap.BootstrapPlanner.Decision.NOT_CONFIGURED;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BootstrapPlannerTest {

    @Test
    void nothingConfiguredMeansNothingToDoWhateverTheDatabaseHolds() {
        assertEquals(NOT_CONFIGURED, BootstrapPlanner.decide(null, null, 0, false));
        assertEquals(NOT_CONFIGURED, BootstrapPlanner.decide("", "  ", 3, true));
    }

    @Test
    void halfAConfigurationIsReportedAsIncomplete() {
        assertEquals(INCOMPLETE, BootstrapPlanner.decide("admin@example.com", "", 0, false));
        assertEquals(INCOMPLETE, BootstrapPlanner.decide(null, "secret-value", 0, false));
        assertEquals(INCOMPLETE, BootstrapPlanner.decide("admin@example.com", null, 5, false));
    }

    @Test
    void anExistingInstallationIsNeverTouched() {
        assertEquals(ADMIN_EXISTS, BootstrapPlanner.decide("admin@example.com", "secret-value", 1, false));
        assertEquals(ADMIN_EXISTS, BootstrapPlanner.decide("admin@example.com", "secret-value", 4, true));
    }

    @Test
    void anAccountWithTheSameEmailThatIsNotAnAdministratorIsLeftAlone() {
        assertEquals(EMAIL_TAKEN, BootstrapPlanner.decide("admin@example.com", "secret-value", 0, true));
    }

    @Test
    void aFreshSystemWithCompleteConfigurationCreatesTheAdministrator() {
        assertEquals(CREATE, BootstrapPlanner.decide("admin@example.com", "secret-value", 0, false));
    }
}
