package com.opsdesk.tickets.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle states. Which transitions are legal, who may perform them and what they require is defined in
 * {@link TicketWorkflow}; docs/ticket-lifecycle.md shows the diagram.
 */
public enum TicketStatus {
    NEW,
    TRIAGED,
    IN_PROGRESS,
    WAITING_FOR_USER,
    RESOLVED,
    CLOSED,
    REOPENED;

    private static final Set<TicketStatus> OPEN = EnumSet.of(NEW, TRIAGED, IN_PROGRESS, WAITING_FOR_USER, REOPENED);

    /** Work is still expected: every state except RESOLVED and CLOSED. */
    public boolean isOpen() {
        return OPEN.contains(this);
    }

    /** CLOSED tickets can never change state again. */
    public boolean isTerminal() {
        return this == CLOSED;
    }

    /** The open states, e.g. for building SQL {@code IN (...)} lists from one place. */
    public static Set<TicketStatus> openStates() {
        return EnumSet.copyOf(OPEN);
    }
}
