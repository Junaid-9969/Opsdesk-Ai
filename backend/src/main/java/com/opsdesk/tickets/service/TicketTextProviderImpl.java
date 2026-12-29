package com.opsdesk.tickets.service;

import com.opsdesk.security.AppUser;
import com.opsdesk.tickets.api.TicketText;
import com.opsdesk.tickets.api.TicketTextProvider;
import com.opsdesk.tickets.domain.Ticket;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The ticket text for other modules, subject to the same visibility rules as the ticket API. */
@Service
@Transactional(readOnly = true)
public class TicketTextProviderImpl implements TicketTextProvider {

    private final TicketReadService reads;

    public TicketTextProviderImpl(TicketReadService reads) {
        this.reads = reads;
    }

    @Override
    public TicketText visibleText(UUID ticketId, AppUser viewer) {
        Ticket ticket = reads.loadVisible(ticketId, viewer);
        return new TicketText(ticket.getId(), ticket.getTitle(), ticket.getDescription());
    }
}
