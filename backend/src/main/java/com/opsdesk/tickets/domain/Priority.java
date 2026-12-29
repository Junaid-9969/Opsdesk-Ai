package com.opsdesk.tickets.domain;

/** Derived from impact and urgency by {@link PriorityMatrix}; an agent may override it with a reason. */
public enum Priority {
    CRITICAL(0),
    HIGH(1),
    MEDIUM(2),
    LOW(3);

    private final int rank;

    Priority(int rank) {
        this.rank = rank;
    }

    /** 0 = most urgent. Handy for sorting in Java; SQL uses {@link TicketSql#PRIORITY_RANK}. */
    public int rank() {
        return rank;
    }
}
