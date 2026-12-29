package com.opsdesk.admin.categories;

import com.opsdesk.common.error.ApiException;
import com.opsdesk.tickets.domain.TicketType;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Category administration rules that need no database. */
public final class CategoryRules {

    private CategoryRules() {}

    /** A category without a ticket type is offered for every type. */
    static boolean covers(boolean active, TicketType categoryType, TicketType type) {
        return active && (categoryType == null || categoryType == type);
    }

    /**
     * Every ticket type that had an active category must keep one. Deactivating the last category of a type, or narrowing
     * "all types" to one type, would leave people unable to raise that kind of ticket.
     *
     * @param otherActiveCoverage for each ticket type, the number of OTHER active categories that accept it
     */
    public static void assertCoverage(boolean activeBefore, TicketType typeBefore, boolean activeAfter,
                                      TicketType typeAfter, Map<TicketType, Long> otherActiveCoverage) {
        for (TicketType type : TicketType.values()) {
            boolean coveredBefore = covers(activeBefore, typeBefore, type);
            boolean coveredAfter = covers(activeAfter, typeAfter, type);
            if (coveredBefore && !coveredAfter && otherActiveCoverage.getOrDefault(type, 0L) == 0) {
                throw ApiException.businessRule("This change would leave no active category for "
                        + type.name().toLowerCase(Locale.ROOT).replace('_', ' ')
                        + " tickets. Add or keep another category for them first.");
            }
        }
    }

    /**
     * New tickets are routed to the default team of their category, so an active category needs an active default team;
     * otherwise tickets would be created that nobody can see.
     */
    public static void assertRoutable(boolean active, UUID defaultTeamId, boolean defaultTeamExists,
                                      boolean defaultTeamActive) {
        if (!active) {
            return;
        }
        if (defaultTeamId == null) {
            throw ApiException.validation("defaultTeamId", "An active category needs a default team.");
        }
        if (!defaultTeamExists) {
            throw ApiException.validation("defaultTeamId", "The default team does not exist.");
        }
        if (!defaultTeamActive) {
            throw ApiException.validation("defaultTeamId", "The default team is not active.");
        }
    }
}
