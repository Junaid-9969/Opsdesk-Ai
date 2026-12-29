package com.opsdesk.notifications.plan;

import java.util.Set;
import java.util.UUID;

/**
 * The people an event can concern, loaded by the caller so that planning needs no database.
 *
 * @param activeUsers every involved user whose account is active; anybody not in here is never notified
 * @param teamStaff   active agents and team leads of the ticket's team
 * @param teamLeads   active team leads of the ticket's team
 */
public record People(Set<UUID> activeUsers, Set<UUID> teamStaff, Set<UUID> teamLeads) {

    public People {
        activeUsers = Set.copyOf(activeUsers);
        teamStaff = Set.copyOf(teamStaff);
        teamLeads = Set.copyOf(teamLeads);
    }

    public boolean isActive(UUID userId) {
        return userId != null && activeUsers.contains(userId);
    }
}
