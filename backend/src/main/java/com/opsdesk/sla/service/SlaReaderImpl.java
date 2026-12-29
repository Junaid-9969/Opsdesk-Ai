package com.opsdesk.sla.service;

import com.opsdesk.sla.api.SlaReader;
import com.opsdesk.sla.api.SlaSummaryDto;
import com.opsdesk.sla.calc.SlaRow;
import com.opsdesk.sla.calc.SlaStateEvaluator;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The SLA summary of one ticket, evaluated as of now so that it is never stale. */
@Service
public class SlaReaderImpl implements SlaReader {

    private final SlaRowRepository rows;
    private final SlaLookup lookup;
    private final JdbcClient jdbc;
    private final Clock clock;

    public SlaReaderImpl(SlaRowRepository rows, SlaLookup lookup, JdbcClient jdbc, Clock clock) {
        this.rows = rows;
        this.lookup = lookup;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SlaSummaryDto> summaryFor(UUID ticketId) {
        Optional<SlaRow> row = rows.find(ticketId, false);
        if (row.isEmpty() || !row.get().hasSla()) {
            return Optional.empty();
        }
        record Facts(boolean responded, boolean resolved) {}
        Facts facts = jdbc.sql("""
                        SELECT first_response_at IS NOT NULL AS responded, status IN ('RESOLVED', 'CLOSED') AS resolved
                          FROM tickets WHERE id = :id
                        """)
                .param("id", ticketId)
                .query((rs, n) -> new Facts(rs.getBoolean("responded"), rs.getBoolean("resolved")))
                .optional()
                .orElse(new Facts(false, false));
        return SlaStateEvaluator.summarize(row.get(), clock.instant(), lookup.schedule(row.get().calendarId),
                facts.responded(), facts.resolved());
    }
}
