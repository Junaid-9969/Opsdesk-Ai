package com.opsdesk.tickets.domain;

/**
 * SQL fragments that several modules need to agree on. All of them assume the tickets table is aliased {@code t}
 * (and the SLA table {@code s} where noted). Fragments are constants, never built from user input.
 */
public final class TicketSql {

    /** 0 = CRITICAL ... 3 = LOW, for ORDER BY. */
    public static final String PRIORITY_RANK =
            "CASE t.priority WHEN 'CRITICAL' THEN 0 WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END";

    /** The ticket still needs work. */
    public static final String IS_OPEN = "t.status NOT IN ('RESOLVED', 'CLOSED')";

    /**
     * The worst state of the two SLA clocks, as one value (BREACHED &gt; AT_RISK &gt; PAUSED &gt; ON_TRACK &gt; MET &gt; NONE).
     * Requires {@code LEFT JOIN ticket_sla s ON s.ticket_id = t.id}. A ticket without an SLA row is NONE.
     */
    public static final String SLA_STATE = """
            CASE
              WHEN s.ticket_id IS NULL THEN 'NONE'
              WHEN s.fr_state = 'BREACHED' OR s.res_state = 'BREACHED' THEN 'BREACHED'
              WHEN s.fr_state = 'AT_RISK' OR s.res_state = 'AT_RISK' THEN 'AT_RISK'
              WHEN s.res_state = 'PAUSED' THEN 'PAUSED'
              WHEN s.fr_state = 'ON_TRACK' OR s.res_state = 'ON_TRACK' THEN 'ON_TRACK'
              WHEN s.fr_state = 'MET' OR s.res_state = 'MET' THEN 'MET'
              ELSE 'NONE'
            END""";

    private TicketSql() {}
}
