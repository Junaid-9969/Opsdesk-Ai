package com.opsdesk.sla.listener;

import com.opsdesk.sla.service.SlaEngine;
import com.opsdesk.tickets.event.TicketCommentAddedEvent;
import com.opsdesk.tickets.event.TicketCreatedEvent;
import com.opsdesk.tickets.event.TicketPriorityChangedEvent;
import com.opsdesk.tickets.event.TicketStatusChangedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The SLA module's reactions to ticket changes. {@code @EventListener} runs synchronously inside the transaction of the
 * change, so a ticket and its clocks are saved, or rolled back, together.
 */
@Component
public class SlaEventListener {

    private final SlaEngine engine;

    public SlaEventListener(SlaEngine engine) {
        this.engine = engine;
    }

    @EventListener
    public void onCreated(TicketCreatedEvent event) {
        engine.ticketCreated(event);
    }

    @EventListener
    public void onStatusChanged(TicketStatusChangedEvent event) {
        engine.statusChanged(event);
    }

    @EventListener
    public void onPriorityChanged(TicketPriorityChangedEvent event) {
        engine.priorityChanged(event);
    }

    @EventListener
    public void onCommentAdded(TicketCommentAddedEvent event) {
        engine.commentAdded(event);
    }
}
