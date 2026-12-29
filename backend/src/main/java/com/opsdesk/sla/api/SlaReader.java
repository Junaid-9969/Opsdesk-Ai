package com.opsdesk.sla.api;

import java.util.Optional;
import java.util.UUID;

/**
 * What the tickets module needs from the SLA module. Implemented by the SLA module.
 * (List screens do not use this: they join ticket_sla in SQL with {@code TicketSql.SLA_STATE}.)
 */
public interface SlaReader {

    /** The SLA summary of one ticket as of now, or empty when the ticket has no SLA row. */
    Optional<SlaSummaryDto> summaryFor(UUID ticketId);
}
