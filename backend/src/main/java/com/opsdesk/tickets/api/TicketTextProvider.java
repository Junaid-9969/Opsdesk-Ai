package com.opsdesk.tickets.api;

import com.opsdesk.security.AppUser;
import java.util.UUID;

/** Lets the AI module read the text of a ticket the caller may see. Implemented by the tickets module. */
public interface TicketTextProvider {

    /**
     * The text of the ticket.
     *
     * @throws com.opsdesk.common.error.ApiException with {@code NOT_FOUND} when the ticket does not exist or the viewer
     *         may not see it (indistinguishable on purpose)
     */
    TicketText visibleText(UUID ticketId, AppUser viewer);

    /**
     * The ticket with its comments, limited to what the viewer may see.
     *
     * @throws com.opsdesk.common.error.ApiException with {@code NOT_FOUND} as for {@link #visibleText}
     */
    TicketConversation visibleConversation(UUID ticketId, AppUser viewer);
}
